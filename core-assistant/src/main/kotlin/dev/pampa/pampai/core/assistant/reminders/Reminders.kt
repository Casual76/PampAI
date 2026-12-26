package dev.pampa.pampai.core.assistant.reminders

import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.pampa.pampai.core.assistant.R
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.ReminderDao
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.usable
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Come si ripete un promemoria. */
enum class ReminderRepeat(val label: String) {
  NONE("una volta"), DAILY("ogni giorno"), WEEKDAYS("dal lunedì al venerdì"), WEEKLY("ogni settimana");

  companion object {
    /** `null` se non si capisce: un promemoria chiesto per ogni settimana non deve diventare uno solo. */
    fun parse(raw: String?): ReminderRepeat? = when (raw?.lowercase()?.trim()) {
      null, "", "no", "none", "mai", "una volta" -> NONE
      "daily", "giornaliero", "ogni giorno", "tutti i giorni" -> DAILY
      "weekdays", "feriali", "lun-ven", "giorni feriali" -> WEEKDAYS
      "weekly", "settimanale", "ogni settimana" -> WEEKLY
      else -> null
    }

    /** La prossima occorrenza dopo [from] per una ripetizione, alla stessa ora. */
    fun next(repeat: ReminderRepeat, atMillis: Long, from: Long, zone: ZoneId): Long? {
      if (repeat == NONE) return null
      var candidate = ZonedDateTime.ofInstant(Instant.ofEpochMilli(atMillis), zone)
      val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(from), zone)
      repeat(400) {
        candidate = when (repeat) {
          DAILY, WEEKDAYS -> candidate.plusDays(1)
          WEEKLY -> candidate.plusWeeks(1)
          NONE -> return null
        }
        val weekday = candidate.dayOfWeek != DayOfWeek.SATURDAY && candidate.dayOfWeek != DayOfWeek.SUNDAY
        if (candidate.isAfter(now) && (repeat != WEEKDAYS || weekday)) return candidate.toInstant().toEpochMilli()
      }
      return null
    }
  }
}

/**
 * I promemoria di PampAI: una riga in Room e una sveglia esatta di `AlarmManager` che, all'ora,
 * manda una notifica con "Fatto" e "Fra 10 min". Quelli ricorrenti si ripianificano da soli;
 * al riavvio del telefono si rimettono tutti in coda.
 */
@Singleton
class ReminderRepository @Inject constructor(
  @ApplicationContext private val context: Context,
  private val dao: ReminderDao,
) {

  private val scheduler = ReminderScheduler(context)
  private val pending = PendingReminders(context)
  internal val waitingForNotifications = AtomicBoolean()

  fun observeAll(): Flow<List<ReminderEntity>> = dao.observeAll()

  suspend fun list(): List<ReminderEntity> = dao.listEnabled()

  suspend fun get(id: Long): ReminderEntity? = dao.get(id)

  suspend fun add(text: String, atMillis: Long, repeat: ReminderRepeat): ReminderEntity {
    val id = dao.insert(ReminderEntity(text = text, atMillis = atMillis, repeat = repeat.name))
    val entity = dao.get(id)!!
    scheduler.schedule(entity)
    return entity
  }

  suspend fun remove(id: Long): Boolean = reminderLock.withLock {
    val entity = dao.get(id) ?: return@withLock false
    scheduler.cancel(entity.id)
    scheduler.cancelSnooze(entity.id)
    pending.remove(entity.id)
    dao.delete(id)
    true
  }

  /** Sposta un promemoria a un altro momento, tenendo la sua ripetizione (dalla pagina Promemoria). */
  suspend fun reschedule(id: Long, atMillis: Long): Unit = reminderLock.withLock {
    val entity = dao.get(id) ?: return@withLock
    val updated = entity.copy(atMillis = atMillis, enabled = true)
    dao.update(updated)
    scheduler.cancelSnooze(id)
    pending.remove(id, ReminderReceiver.ACTION_SNOOZED_FIRE)
    scheduler.schedule(updated)
  }

  /**
   * "Fra 10 minuti". Per un promemoria che si ripete e' una sveglia a parte, una tantum: l'orario
   * della ripetizione non si tocca. Spostarlo (come si faceva) trascinava con se' le occorrenze
   * successive: un "ogni giorno alle 8" rimandato una volta diventava "ogni giorno alle 8:10".
   * La sveglia a parte va anche fra i promemoria in sospeso ([PendingReminders]): una sveglia sola
   * sparisce con un riavvio.
   */
  suspend fun snooze(id: Long, minutes: Int): Unit = reminderLock.withLock {
    val entity = dao.get(id) ?: return@withLock
    val at = System.currentTimeMillis() + minutes * 60_000L
    if (ReminderRepeat.valueOf(entity.repeat) != ReminderRepeat.NONE && entity.enabled) {
      runCatching { pending.put(entity.id, ReminderReceiver.ACTION_SNOOZED_FIRE, at) }
        .onFailure { Log.w(ReminderReceiver.TAG, "rinvio di ${entity.id} non salvato: resta la sola sveglia", it) }
      scheduler.scheduleSnooze(entity.id, at)
      return@withLock
    }
    val updated = entity.copy(atMillis = at, enabled = true)
    dao.update(updated)
    scheduler.schedule(updated)
  }

  /** E' suonato: quelli ricorrenti passano alla prossima volta, gli altri si spengono. */
  suspend fun fired(id: Long): Unit = reminderLock.withLock {
    val entity = dao.get(id) ?: return@withLock
    val next = ReminderRepeat.next(ReminderRepeat.valueOf(entity.repeat), entity.atMillis, System.currentTimeMillis(), ZoneId.systemDefault())
    val updated = if (next != null) entity.copy(atMillis = next, lastFiredAtMillis = System.currentTimeMillis()) else entity.copy(enabled = false, lastFiredAtMillis = System.currentTimeMillis())
    dao.update(updated)
    // Una sveglia di riserva rimessa all'avvio ([rescheduleAll] con un margine) non deve suonare di nuovo.
    if (next != null) scheduler.schedule(updated) else scheduler.cancel(id)
  }

  /**
   * Rimette tutte le sveglie. Quelle scadute suonano adesso; con [graceMillis] non prima di quel margine dopo la loro ora:
   * all'avvio dell'app puo' essere proprio la sveglia ad aver acceso il processo, e il ricevitore la sta gia' suonando.
   */
  suspend fun rescheduleAll(graceMillis: Long = 0L): Unit = reminderLock.withLock {
    val now = System.currentTimeMillis()
    // All'avvio, a notifiche spente, quelli gia' scaduti restano in attesa: suonare senza farsi vedere non serve (G3).
    val silent = graceMillis > 0L && notificationsOff()
    fun due(atMillis: Long) = if (atMillis > now) atMillis else maxOf(atMillis + graceMillis, now + 5_000L)
    // Scaduto mentre il telefono era spento: suona adesso, poi la logica delle ripetizioni fa il resto.
    dao.listEnabled().filterNot { silent && it.atMillis <= now && it.repeat == ReminderRepeat.NONE.name }
      .forEach { entity -> scheduler.schedule(entity.copy(atMillis = due(entity.atMillis))) }
    // I rinvii in sospeso, anche di un promemoria che non si ripete piu': quello scaduto suona adesso,
    // quello di un promemoria cancellato si toglie, e quelli di un archivio di prima pure.
    pending.forgetOtherArchives()
    pending.all().filter { it.action == ReminderReceiver.ACTION_SNOOZED_FIRE }.forEach { entry ->
      if (dao.get(entry.id) == null) {
        pending.remove(entry.id)
      } else {
        scheduler.scheduleSnooze(entry.id, due(entry.atMillis))
      }
    }
  }

  /**
   * 2.0.1 · G4: a ogni avvio dell'app. Android toglie le sveglie dopo «Forza interruzione», l'ibernazione e la revoca di
   * «Sveglie e promemoria»: prima tornavano solo riavviando il telefono, e la pagina diceva lo stesso «da suonare».
   */
  suspend fun rescheduleOnAppStart() = rescheduleAll(APP_START_GRACE_MILLIS)

  /** Una volta sola, per tutta la vita del processo. */
  fun watchNotifications(app: Application, scope: CoroutineScope) {
    val changes = ReminderNotificationChanges(this, scope)
    app.registerActivityLifecycleCallbacks(changes)
    val filter = IntentFilter(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED).apply {
      addAction(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED)
    }
    ContextCompat.registerReceiver(app, changes, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
  }

  val exactAllowed: Boolean get() = scheduler.exactAllowed

  /** Falso se la notifica di un promemoria non si vedrebbe (notifiche di PampAI o canale «Promemoria» spenti). */
  val canShow: Boolean get() = reminderCanShow(context)

  internal fun notificationsOff(): Boolean {
    if (canShow) return false
    waitingForNotifications.set(true)
    // Il segnale di riattivazione potrebbe essere arrivato appena prima di segnare l'attesa.
    return !canShow
  }
}

/** Anche il rientro dal dialogo del permesso conta, senza aspettare un nuovo avvio. */
internal class ReminderNotificationChanges(
  private val repository: ReminderRepository,
  private val scope: CoroutineScope,
) : BroadcastReceiver(), Application.ActivityLifecycleCallbacks {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED &&
      intent.getStringExtra(NotificationManager.EXTRA_NOTIFICATION_CHANNEL_ID) != ReminderReceiver.CHANNEL) return
    checkNotifications()
  }

  private fun checkNotifications() {
    val waiting = repository.waitingForNotifications
    if (!waiting.get()) return
    scope.launch(Dispatchers.IO) {
      try {
        if (repository.canShow && waiting.compareAndSet(true, false)) repository.rescheduleOnAppStart()
      } catch (e: Exception) {
        waiting.set(true)
        if (e is CancellationException) throw e
        Log.w(ReminderReceiver.TAG, "promemoria in attesa non rimessi in coda", e)
      }
    }
  }

  override fun onActivityResumed(activity: Activity) = checkNotifications()
  override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
  override fun onActivityStarted(activity: Activity) = Unit
  override fun onActivityPaused(activity: Activity) = Unit
  override fun onActivityStopped(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
  override fun onActivityDestroyed(activity: Activity) = Unit
}

/** La sveglia di sistema per un promemoria: esatta se il telefono lo consente, altrimenti "quasi". */
class ReminderScheduler internal constructor(
  private val context: Context,
  private val archive: () -> String?,
) {

  constructor(context: Context) : this(context, { currentArchiveName(context) })

  private val alarms: AlarmManager? get() = context.getSystemService(AlarmManager::class.java)

  val exactAllowed: Boolean get() = Build.VERSION.SDK_INT < 31 || alarms?.canScheduleExactAlarms() == true

  fun schedule(entity: ReminderEntity) {
    val manager = alarms ?: return
    val archiveName = archive()?.takeIf { it.isNotBlank() }
    if (archiveName == null) {
      Log.w(ReminderReceiver.TAG, "sveglia del promemoria ${entity.id} rimandata: archivio in uso non leggibile")
      ReminderRescheduleWorker.enqueue(context)
      return
    }
    if (archiveName == PAMPAI_DB_NAME) cancelLegacy(manager, entity.id, ReminderReceiver.ACTION_FIRE)
    val pending = pendingIntent(entity.id, archiveName = archiveName)
    runCatching {
      if (exactAllowed) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entity.atMillis, pending)
      else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entity.atMillis, pending)
    }.onFailure { Log.w(ReminderReceiver.TAG, "la sveglia del promemoria ${entity.id} non si mette", it) }
  }

  fun cancel(id: Long) {
    cancelAction(id, ReminderReceiver.ACTION_FIRE)
  }

  /** Il rinvio di un promemoria ricorrente: suona una volta, senza toccare la ripetizione. */
  fun scheduleSnooze(id: Long, atMillis: Long) {
    val manager = alarms ?: return
    val archiveName = archive()?.takeIf { it.isNotBlank() }
    if (archiveName == null) {
      Log.w(ReminderReceiver.TAG, "sveglia del rinvio del promemoria $id rimandata: archivio in uso non leggibile")
      ReminderRescheduleWorker.enqueue(context)
      return
    }
    if (archiveName == PAMPAI_DB_NAME) cancelLegacy(manager, id, ReminderReceiver.ACTION_SNOOZED_FIRE)
    val pending = pendingIntent(id, ReminderReceiver.ACTION_SNOOZED_FIRE, archiveName = archiveName)
    runCatching {
      if (exactAllowed) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
      else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
    }.onFailure { Log.w(ReminderReceiver.TAG, "la sveglia del rinvio del promemoria $id non si mette", it) }
  }

  fun cancelSnooze(id: Long) {
    cancelAction(id, ReminderReceiver.ACTION_SNOOZED_FIRE)
  }

  private fun cancelAction(id: Long, action: String) {
    val manager = alarms ?: return
    val archiveName = archive()?.takeIf { it.isNotBlank() }
    if (archiveName != null) {
      existingPendingIntent(id, action, archiveName)?.let {
        manager.cancel(it)
        it.cancel()
      }
    }
    // Cancella anche un eventuale PendingIntent legacy (senza URI d'archivio) su pampai.db.
    if (archiveName == null || archiveName == PAMPAI_DB_NAME) {
      cancelLegacy(manager, id, action)
    }
  }

  /** Toglie un eventuale token legacy (senza URI, di una versione prima di B5) per evitare duplicati su pampai.db. */
  private fun cancelLegacy(manager: AlarmManager, id: Long, action: String) {
    existingPendingIntent(id, action, archiveName = null)?.let {
      manager.cancel(it)
      it.cancel()
    }
  }

  private fun existingPendingIntent(id: Long, action: String, archiveName: String?): PendingIntent? {
    val intent = Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(ReminderReceiver.EXTRA_ID, id)
    if (archiveName != null) {
      intent.setData(reminderIntentUri(archiveName, id)).putExtra(ReminderReceiver.EXTRA_ARCHIVE, archiveName)
    }
    return PendingIntent.getBroadcast(context, id.toInt(), intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
  }

  // L'azione e l'URI d'archivio fanno parte dell'identita' del PendingIntent (`Intent.filterEquals`):
  // rinvio e ripetizione convivono, e due archivi diversi con lo stesso ID hanno token di sistema distinti
  // (FLAG_UPDATE_CURRENT sul nuovo archivio non puo' mai riscrivere gli extra di un token dell'archivio vecchio).
  private fun pendingIntent(
    id: Long,
    action: String = ReminderReceiver.ACTION_FIRE,
    archiveName: String,
  ): PendingIntent {
    val intent = Intent(context, ReminderReceiver::class.java)
      .setAction(action)
      .setData(reminderIntentUri(archiveName, id))
      .putExtra(ReminderReceiver.EXTRA_ID, id)
      .putExtra(ReminderReceiver.EXTRA_ARCHIVE, archiveName)
    return PendingIntent.getBroadcast(
      context,
      id.toInt(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }
}

/** Quanto un ricevitore aspetta l'avvio dei dati: poi passa la mano al worker (un broadcast ha i secondi contati). */
internal const val RECEIVER_WAIT_MILLIS = 8_000L

/** Il permesso «Sveglie e promemoria» ridato (`AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`, da Android 12). */
internal const val EXACT_ALARMS_ALLOWED = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

/** «Fra 10 min». */
internal const val SNOOZE_MINUTES = 10

/**
 * Una sveglia arrivata quando non c'e' niente da suonare: il promemoria e' gia' suonato e spento, o e' gia' passato alla volta
 * dopo. In Doze una sveglia puo' arrivare molti minuti tardi, quindi non conta da quanto e' suonato.
 */
private fun ReminderEntity.nothingDue(nowMillis: Long): Boolean =
  !enabled || (lastFiredAtMillis != null && atMillis > nowMillis + 60_000L)

/**
 * Chi rimette le sveglie e chi le consuma vanno in fila. All'avvio a freddo succedono insieme (e' la sveglia ad accendere il
 * processo): senza, una sveglia appena suonata poteva tornare in coda dalla lettura fatta un attimo prima.
 */
internal val reminderLock = Mutex()

/** All'avvio dell'app una sveglia appena scaduta si rimette a questo margine dalla sua ora (il ricevitore ha 8 secondi). */
internal const val APP_START_GRACE_MILLIS = 2 * 60_000L

/** Vero se la notifica di un promemoria si vede: il permesso, l'app non silenziata e il canale «Promemoria» acceso. */
internal fun reminderCanShow(context: Context): Boolean {
  val channel = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(ReminderReceiver.CHANNEL)
  return AssistantNotifications.allowed(context) && channel?.importance != NotificationManager.IMPORTANCE_NONE
}

/**
 * Quello che fanno i ricevitori dei promemoria, fuori dai ricevitori per poterlo provare. La regola
 * (F12.pampai.1a, correzioni): **un promemoria non si perde** perche' i dati non sono pronti. Se l'avvio
 * dei dati fallisce o non finisce in tempo, o il database non risponde:
 * - all'ora del promemoria si mostra una notifica generica («Hai un promemoria…») e
 *   [ReminderRescheduleWorker] rimette in coda le sveglie appena i dati ci sono: quella scaduta suona di
 *   nuovo, col suo testo, e passa alla volta dopo;
 * - «Fra 10 min» mette la sveglia del rinvio senza il database, e lo annota fra i promemoria in sospeso
 *   ([PendingReminders]): se alla sua ora i dati non ci sono ancora, notifica generica e il rinvio resta
 *   in sospeso finche' il worker non lo rimette; poi suona col suo testo;
 * - «Fatto» non ha bisogno del database;
 * - al riavvio, o dopo un aggiornamento, il worker rimette tutte le sveglie.
 */
internal object ReminderDoors {

  private enum class ArchiveMatch { MATCH, MISMATCH, UNKNOWN }

  private fun matchArchive(intentArchive: String?, current: String?): ArchiveMatch {
    if (current == null) return ArchiveMatch.UNKNOWN
    val expected = intentArchive?.takeIf { it.isNotBlank() } ?: PAMPAI_DB_NAME
    return if (current == expected) ArchiveMatch.MATCH else ArchiveMatch.MISMATCH
  }

  private fun onUnknownArchive(context: Context, action: String?, id: Long) {
    Log.w(ReminderReceiver.TAG, "promemoria $id ($action): stato dell'archivio illeggibile, non tocco DAO ne' PendingReminders")
    if (action == ReminderReceiver.ACTION_FIRE || action == ReminderReceiver.ACTION_SNOOZED_FIRE) {
      showUnreadableReminder(context, id)
      ReminderRescheduleWorker.enqueue(context)
    }
  }

  /**
   * Una sveglia o un tasto della notifica. [startup] e' l'avvio dei dati (null se non e' finito in
   * tempo); [reminders] si chiede solo dopo un avvio usabile. [intentArchive] e' l'archivio annotato
   * nel `PendingIntent` (null per i broadcast di build precedenti, ammessi solo su `pampai.db`).
   * La compatibilita' con [currentArchive] si controlla prima di qualunque effetto e si ricontrolla
   * dopo [startup] (quarto giro, B5).
   */
  suspend fun onAlarm(
    context: Context,
    action: String?,
    id: Long,
    startup: suspend () -> DataStartupState?,
    reminders: () -> ReminderRepository,
    now: () -> Long = System::currentTimeMillis,
    intentArchive: String? = null,
    currentArchive: () -> String? = { currentArchiveName(context) },
  ) {
    val initialArchive = currentArchive()
    when (matchArchive(intentArchive, initialArchive)) {
      ArchiveMatch.MISMATCH -> {
        Log.i(ReminderReceiver.TAG, "promemoria $id ignorato ($action): archivio ${intentArchive ?: "legacy"} diverso da $initialArchive")
        return
      }
      ArchiveMatch.UNKNOWN -> {
        onUnknownArchive(context, action, id)
        return
      }
      ArchiveMatch.MATCH -> Unit
    }
    if (action == ReminderReceiver.ACTION_DONE) {
      cancelReminderNotification(context, id)
      return
    }
    if (action == ReminderReceiver.ACTION_SNOOZE) cancelReminderNotification(context, id)
    try {
      val state = startup()
      val afterArchive = currentArchive()
      when (matchArchive(intentArchive, afterArchive)) {
        ArchiveMatch.MISMATCH -> {
          Log.i(ReminderReceiver.TAG, "promemoria $id ignorato dopo l'avvio ($action): archivio cambiato in $afterArchive")
          return
        }
        ArchiveMatch.UNKNOWN -> {
          onUnknownArchive(context, action, id)
          return
        }
        ArchiveMatch.MATCH -> Unit
      }
      if (state?.usable != true) throw IllegalStateException("dati non pronti: ${state ?: "tempo scaduto"}")
      when (action) {
        ReminderReceiver.ACTION_FIRE -> {
          val entity = reminders().get(id) ?: return
          if (entity.nothingDue(now())) {
            // Una sveglia doppia: non si suona due volte e non si salta un giorno.
            if (entity.enabled) ReminderScheduler(context) { afterArchive }.schedule(entity)
            return
          }
          // 2.0.1 · G3: con le notifiche spente nessuno l'ha visto. Resta fra quelli da suonare, e suona quando si puo'; uno
          // che si ripete va avanti, se no si fermerebbe.
          if (ReminderRepeat.valueOf(entity.repeat) == ReminderRepeat.NONE && reminders().notificationsOff()) {
            Log.w(ReminderReceiver.TAG, "promemoria $id non mostrato: notifiche spente, resta da suonare")
            return
          }
          showReminder(context, entity, afterArchive)
          try {
            reminders().fired(id)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            // Suonato ma non segnato: il worker rimette in coda le sveglie, e questa suona di nuovo
            // (una notifica doppia, non un promemoria perso).
            Log.w(ReminderReceiver.TAG, "promemoria $id suonato ma non segnato: lo rimette in coda il worker", e)
            ReminderRescheduleWorker.enqueue(context)
          }
        }
        // Un rinvio: si suona e basta (la prossima occorrenza di un ricorrente e' gia' in coda), e il
        // rinvio esce dai promemoria in sospeso.
        ReminderReceiver.ACTION_SNOOZED_FIRE -> {
          reminders().get(id)?.let { showReminder(context, it, afterArchive) }
          reminderLock.withLock {
            PendingReminders(context) { afterArchive }.remove(id, ReminderReceiver.ACTION_SNOOZED_FIRE)
            ReminderScheduler(context) { afterArchive }.cancelSnooze(id)
          }
        }
        ReminderReceiver.ACTION_SNOOZE -> reminders().snooze(id, SNOOZE_MINUTES)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val fallbackArchive = currentArchive()
      when (matchArchive(intentArchive, fallbackArchive)) {
        ArchiveMatch.MISMATCH -> {
          Log.i(ReminderReceiver.TAG, "promemoria $id ignorato nel ripiego ($action): archivio cambiato in $fallbackArchive")
          return
        }
        ArchiveMatch.UNKNOWN -> {
          onUnknownArchive(context, action, id)
          return
        }
        ArchiveMatch.MATCH -> Unit
      }
      val pinned = fallbackArchive!!
      Log.w(ReminderReceiver.TAG, "promemoria $id senza dati ($action): ${e.message}")
      when (action) {
        ReminderReceiver.ACTION_FIRE -> {
          showUnreadableReminder(context, id)
          ReminderRescheduleWorker.enqueue(context)
        }
        // Il rinvio resta in sospeso, scaduto: quando i dati tornano il worker lo rimette, e suona col suo testo.
        ReminderReceiver.ACTION_SNOOZED_FIRE -> {
          showUnreadableReminder(context, id)
          keepPending(context, id, now(), pinned)
          ReminderRescheduleWorker.enqueue(context)
        }
        ReminderReceiver.ACTION_SNOOZE -> {
          val at = now() + SNOOZE_MINUTES * 60_000L
          keepPending(context, id, at, pinned)
          ReminderScheduler(context) { pinned }.scheduleSnooze(id, at)
        }
      }
    }
  }

  /** Il rinvio fra i promemoria in sospeso; se il file non si scrive resta la sola sveglia (e il registro lo dice). */
  private fun keepPending(context: Context, id: Long, atMillis: Long, archiveName: String) {
    try {
      PendingReminders(context) { archiveName }.put(id, ReminderReceiver.ACTION_SNOOZED_FIRE, atMillis)
    } catch (e: Exception) {
      Log.w(ReminderReceiver.TAG, "rinvio di $id non salvato fra quelli in sospeso: resta la sola sveglia", e)
    }
  }

  /** Prima salviamo il lavoro: Android puo' chiudere il processo anche a meta' del ripristino. */
  suspend fun onBoot(context: Context, startup: suspend () -> DataStartupState?, reminders: () -> ReminderRepository) {
    val queued = try {
      withTimeoutOrNull(1_000L) { ReminderRescheduleWorker.enqueue(context)?.result?.await() } != null
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(ReminderReceiver.TAG, "lavoro dei promemoria non salvato al riavvio", e)
      false
    }
    if (!queued) ReminderRescheduleWorker.enqueue(context)
    if (startup()?.usable == true) reminders().rescheduleOnAppStart()
  }
}

/**
 * Suona il promemoria (notifica con Fatto / Fra 10 min) e gestisce i due tasti. Puo' far partire il
 * processo da solo: Hilt lo inietta sul filo principale, quindi il repository (che vuole il
 * database) arriva pigro e si usa su IO dopo l'avvio dei dati (PA-22). Se i dati non sono pronti il
 * promemoria non si perde: vedi [ReminderDoors].
 */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {

  @Inject lateinit var dataStartup: DataStartup
  @Inject lateinit var repository: dagger.Lazy<ReminderRepository>

  override fun onReceive(context: Context, intent: Intent) {
    val id = intent.getLongExtra(EXTRA_ID, -1L)
    if (id < 0) return
    val intentArchive = intent.getStringExtra(EXTRA_ARCHIVE)?.takeIf { it.isNotBlank() }
      ?: intent.data?.takeIf { it.scheme == REMINDER_URI_SCHEME }?.authority?.takeIf { it.isNotBlank() }
    val result = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        ReminderDoors.onAlarm(
          context = context,
          action = intent.action,
          id = id,
          startup = { withTimeoutOrNull(RECEIVER_WAIT_MILLIS) { dataStartup.ensureStarted() } },
          reminders = { repository.get() },
          intentArchive = intentArchive,
          currentArchive = { currentArchiveName(context) },
        )
      } catch (e: Throwable) {
        // L'app non cade dentro un ricevitore che l'utente non ha nemmeno aperto.
        Log.w(TAG, "promemoria $id non gestito (${intent.action})", e)
      } finally {
        result.finish()
      }
    }
  }

  companion object {
    const val ACTION_FIRE = "dev.pampa.pampai.reminder.FIRE"
    const val ACTION_DONE = "dev.pampa.pampai.reminder.DONE"
    const val ACTION_SNOOZE = "dev.pampa.pampai.reminder.SNOOZE"
    const val ACTION_SNOOZED_FIRE = "dev.pampa.pampai.reminder.SNOOZED_FIRE"
    const val EXTRA_ID = "dev.pampa.pampai.reminder.ID"
    const val EXTRA_ARCHIVE = "dev.pampa.pampai.reminder.ARCHIVE"
    const val CHANNEL = "promemoria"
    const val TAG = "promemoria"
  }
}

/** Il canale dei promemoria (crearlo di nuovo non cambia niente). */
private fun reminderChannel(manager: NotificationManager) {
  manager.createNotificationChannel(NotificationChannel(ReminderReceiver.CHANNEL, "Promemoria", NotificationManager.IMPORTANCE_HIGH).apply { description = "I promemoria chiesti ad Aria" })
}

private fun launchIntent(context: Context, id: Long): PendingIntent? =
  context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
    PendingIntent.getActivity(context, id.toInt(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  }

internal fun cancelReminderNotification(context: Context, id: Long) {
  context.getSystemService(NotificationManager::class.java)?.cancel(ReminderReceiver.TAG, id.toInt())
}

/** La notifica del promemoria, con «Fatto» e «Fra 10 min» legati all'archivio [archive] anche nell'identita' del PendingIntent. */
internal fun showReminder(context: Context, entity: ReminderEntity, archive: String? = currentArchiveName(context)) {
  val manager = context.getSystemService(NotificationManager::class.java) ?: return
  reminderChannel(manager)
  val resolvedArchive = archive?.takeIf { it.isNotBlank() }
  fun action(action: String, request: Int, archiveName: String): PendingIntent {
    val intent = Intent(context, ReminderReceiver::class.java)
      .setAction(action)
      .setData(reminderIntentUri(archiveName, entity.id))
      .putExtra(ReminderReceiver.EXTRA_ID, entity.id)
      .putExtra(ReminderReceiver.EXTRA_ARCHIVE, archiveName)
    return PendingIntent.getBroadcast(
      context,
      (entity.id * 10 + request).toInt(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }
  val notification = Notification.Builder(context, ReminderReceiver.CHANNEL)
    .setSmallIcon(R.drawable.ic_stat_aria)
    .setContentTitle("Promemoria")
    .setContentText(entity.text)
    .setStyle(Notification.BigTextStyle().bigText(entity.text))
    .setCategory(Notification.CATEGORY_REMINDER)
    .setAutoCancel(true)
    .apply {
      launchIntent(context, entity.id)?.let { setContentIntent(it) }
      if (resolvedArchive != null) {
        addAction(Notification.Action.Builder(null, "Fatto", action(ReminderReceiver.ACTION_DONE, 1, resolvedArchive)).build())
        addAction(Notification.Action.Builder(null, "Fra 10 min", action(ReminderReceiver.ACTION_SNOOZE, 2, resolvedArchive)).build())
      }
    }
    .build()
  runCatching { manager.notify(ReminderReceiver.TAG, entity.id.toInt(), notification) }
}

internal const val REMINDER_URI_SCHEME = "pampai-reminder"

/**
 * URI che entra nell'identita' del `PendingIntent` (`Intent.filterEquals`): due archivi diversi con lo
 * stesso ID e la stessa azione hanno token di sistema distinti e non possono riscriversi gli extra.
 */
internal fun reminderIntentUri(archive: String, id: Long): Uri =
  Uri.Builder().scheme(REMINDER_URI_SCHEME).authority(archive).appendPath(id.toString()).build()

/**
 * La notifica di un promemoria che non si legge (i dati non sono pronti): all'ora giusta, senza il
 * testo. Ha lo stesso posto di quella vera, che la sostituisce quando il worker la fa suonare.
 */
internal fun showUnreadableReminder(context: Context, id: Long) {
  val manager = context.getSystemService(NotificationManager::class.java) ?: return
  reminderChannel(manager)
  val text = UNREADABLE_REMINDER_TEXT
  val notification = Notification.Builder(context, ReminderReceiver.CHANNEL)
    .setSmallIcon(R.drawable.ic_stat_aria)
    .setContentTitle("Promemoria")
    .setContentText(text)
    .setStyle(Notification.BigTextStyle().bigText(text))
    .setCategory(Notification.CATEGORY_REMINDER)
    .setAutoCancel(true)
    .apply { launchIntent(context, id)?.let { setContentIntent(it) } }
    .build()
  runCatching { manager.notify(ReminderReceiver.TAG, id.toInt(), notification) }
}

internal const val UNREADABLE_REMINDER_TEXT = "Hai un promemoria ma non riesco a leggerlo adesso: apri PampAI."

/**
 * Al riavvio (e dopo un aggiornamento dell'app) le sveglie di sistema spariscono: si rimettono. Dopo
 * un aggiornamento e' spesso la prima porta del processo, e la migrazione del database parte da qui:
 * per questo prima l'avvio dei dati (su IO), e il repository pigro. Se i dati non sono pronti, le
 * rimette [ReminderRescheduleWorker] appena lo sono.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

  @Inject lateinit var dataStartup: DataStartup
  @Inject lateinit var reminders: dagger.Lazy<ReminderRepository>

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED || intent.action == "android.intent.action.QUICKBOOT_POWERON" ||
      intent.action == EXACT_ALARMS_ALLOWED) {
      val result = goAsync()
      CoroutineScope(Dispatchers.IO).launch {
        try {
          ReminderDoors.onBoot(context, startup = { withTimeoutOrNull(RECEIVER_WAIT_MILLIS) { dataStartup.ensureStarted() } }, reminders = { reminders.get() })
        } catch (e: Throwable) {
          Log.w(ReminderReceiver.TAG, "riavvio dei promemoria non gestito", e)
        } finally {
          result.finish()
        }
      }
    }
  }
}

/**
 * Rimette in coda le sveglie dei promemoria quando un ricevitore non ha potuto (i dati non erano pronti,
 * o il database non rispondeva). Riprova con attese crescenti finche' l'avvio dei dati non e' usabile:
 * un promemoria non si perde perche' il primo tentativo e' caduto nel momento sbagliato.
 *
 * WorkManager lo costruisce da solo (la factory dell'app conosce solo il worker della ricerca e per gli
 * altri restituisce null): l'avvio dei dati e il repository arrivano da Hilt, il repository pigro.
 */
class ReminderRescheduleWorker internal constructor(
  context: Context,
  params: WorkerParameters,
  private val dependencies: (() -> Dependencies)?,
) : CoroutineWorker(context, params) {

  /** Il costruttore che usa WorkManager. */
  constructor(context: Context, params: WorkerParameters) : this(context, params, null)

  internal class Dependencies(val startup: DataStartup, val rescheduleAll: suspend () -> Unit)

  override suspend fun doWork(): Result {
    val deps = dependencies?.invoke() ?: fromHilt()
    if (!deps.startup.ensureStarted().usable) return Result.retry()
    return try {
      deps.rescheduleAll()
      Result.success()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(ReminderReceiver.TAG, "sveglie dei promemoria non rimesse: si riprova", e)
      Result.retry()
    }
  }

  private fun fromHilt(): Dependencies {
    val entry = EntryPointAccessors.fromApplication(applicationContext, ReminderWorkerEntryPoint::class.java)
    return Dependencies(entry.dataStartup()) { entry.reminders().get().rescheduleOnAppStart() }
  }

  companion object {
    const val UNIQUE_NAME = "promemoria-rimetti-in-coda"

    /** Uno solo in coda: se c'e' gia' (anche in attesa di riprovare), basta quello. */
    fun enqueue(context: Context): Operation? =
      runCatching {
        val request = OneTimeWorkRequestBuilder<ReminderRescheduleWorker>()
          .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
          .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
      }.onFailure { Log.w(ReminderReceiver.TAG, "il worker dei promemoria non si mette in coda", it) }.getOrNull()
  }
}

/** Quello che il worker dei promemoria prende dal grafo: niente che apra il database prima dell'avvio dei dati. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderWorkerEntryPoint {
  fun dataStartup(): DataStartup
  fun reminders(): dagger.Lazy<ReminderRepository>
}

/** Per i test JVM: quale sarebbe la prossima occorrenza, senza Android. */
internal fun nextOccurrenceForTest(repeat: ReminderRepeat, atMillis: Long, from: Long, zone: ZoneId): Long? = ReminderRepeat.next(repeat, atMillis, from, zone)
