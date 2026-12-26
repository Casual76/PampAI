package dev.pampa.pampai.core.assistant.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.ReminderDao
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * I promemoria quando i dati non sono pronti (correzioni della F12.pampai.1a, Sol M2): all'ora giusta
 * una notifica generica e il worker che rimette le sveglie, il rinvio senza database, «Fatto» senza
 * chiedere niente, il riavvio che passa la mano al worker, e il worker che riprova finche' i dati non
 * ci sono. Tutti i testi dei promemoria sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderDoorsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var database: PampaiDatabase
  private lateinit var repository: ReminderRepository

  private val failed: suspend () -> DataStartupState? = { DataStartupState.Failed("database", "disco pieno (inventato)") }
  private val timedOut: suspend () -> DataStartupState? = { null }
  private val ready: suspend () -> DataStartupState? = { DataStartupState.Ready }
  private val untouchable: () -> ReminderRepository = { error("senza dati il repository non si tocca") }

  /** Un avvio dei dati il cui database fallisce finche' [broken] e' vero. */
  private fun startup(broken: () -> Boolean): DataStartup {
    val step = object : DataStartupStep {
      override val key = "database"
      override val order = 0
      override val once = false

      override suspend fun run() {
        if (broken()) error("disco pieno (inventato)")
      }
    }
    val marks = object : DataStartupMarks {
      override fun isDone(key: String) = false

      override fun markDone(key: String) = Unit
    }
    return DataStartup(setOf(step), marks, Dispatchers.IO)
  }

  private fun factory(startup: DataStartup, rescheduleAll: suspend () -> Unit) = object : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
      ReminderRescheduleWorker(appContext, workerParameters) { ReminderRescheduleWorker.Dependencies(startup, rescheduleAll) }
  }

  @Before
  fun prepara() {
    // Il WorkManager di prova esegue subito il lavoro messo in coda: qui il worker trova i dati sempre
    // non pronti e da' retry, quindi resta in coda, ed e' quello che le prove contano.
    val stillBroken = factory(startup { true }) { error("senza dati non si rimette niente") }
    WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(stillBroken).build())
    database = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repository = ReminderRepository(context, database.reminders())
  }

  @After
  fun chiudi() {
    database.close()
    // WorkManager e' statico: senza questo le prove dopo, anche di altre classi, troverebbero il nostro
    // (quella dell'inizializzazione a richiesta della ricerca non leggerebbe la configurazione dell'app).
    runCatching { WorkManagerTestInitHelper.closeWorkDatabase() }
    WorkManagerImpl.setDelegate(null)
  }

  private fun notifications(): List<Notification> = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

  private fun Notification.text(): String = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

  private fun pendingWorkers(): Int =
    WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderRescheduleWorker.UNIQUE_NAME).get().count { !it.state.isFinished }

  @Test
  fun `all'ora giusta senza dati - notifica generica e worker`() = runBlocking {
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, 7L, failed, untouchable)

    assertEquals(listOf(UNREADABLE_REMINDER_TEXT), notifications().map { it.text() })
    assertEquals(1, pendingWorkers())
  }

  @Test
  fun `avvio dei dati che non finisce in tempo - lo stesso`() = runBlocking {
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_SNOOZED_FIRE, 8L, timedOut, untouchable)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, 9L, timedOut, untouchable)

    assertEquals(listOf(UNREADABLE_REMINDER_TEXT, UNREADABLE_REMINDER_TEXT), notifications().map { it.text() })
    // Uno solo in coda: il secondo non ne aggiunge un altro.
    assertEquals(1, pendingWorkers())
  }

  @Test
  fun `fra 10 min senza dati - la sveglia del rinvio senza database`() = runBlocking {
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_SNOOZE, 7L, failed, untouchable, now = { 1_000_000L })

    assertEquals(1, shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.size)
    val snooze = PendingIntent.getBroadcast(
      context,
      7,
      Intent(context, ReminderReceiver::class.java)
        .setAction(ReminderReceiver.ACTION_SNOOZED_FIRE)
        .setData(reminderIntentUri(PAMPAI_DB_NAME, 7L))
        .putExtra(ReminderReceiver.EXTRA_ID, 7L)
        .putExtra(ReminderReceiver.EXTRA_ARCHIVE, PAMPAI_DB_NAME),
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )
    assertNotNull("la sveglia del rinvio non c'e'", snooze)
  }

  @Test
  fun `fatto non chiede i dati`() = runBlocking {
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_DONE, 7L, { error("«Fatto» non deve aspettare i dati") }, untouchable)

    assertEquals(0, pendingWorkers())
  }

  @Test
  fun `al riavvio il lavoro e' gia' in coda prima di leggere i dati anche se sono pronti`() = runBlocking {
    notificationsOn(true)
    val now = System.currentTimeMillis()
    val entity = repository.add("Prova avvio", now + 60_000L, ReminderRepeat.NONE)
    database.reminders().update(entity.copy(atMillis = now - 500L))
    ReminderScheduler(context) { PAMPAI_DB_NAME }.cancel(entity.id)
    repeat(2) {
      ReminderDoors.onBoot(context, {
        assertEquals(1, pendingWorkers())
        DataStartupState.Ready
      }, { repository })
    }
    assertEquals(1, pendingWorkers())
    assertTrue(alarms().single() - now > 60_000L)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, entity.id, ready, { repository })
    assertTrue(alarms().isEmpty())
    assertEquals(1, notifications().size)
  }

  @Test
  fun `riavvio senza dati - le sveglie le rimette il worker`() = runBlocking {
    ReminderDoors.onBoot(context, failed, untouchable)

    assertEquals(1, pendingWorkers())
  }

  @Test
  fun `con i dati pronti suona col suo testo e passa alla volta dopo`() = runBlocking {
    val entity = repository.add("Annaffiare le piante inventate", System.currentTimeMillis() - 60_000L, ReminderRepeat.DAILY)

    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, entity.id, ready, { repository })

    assertEquals(listOf("Annaffiare le piante inventate"), notifications().map { it.text() })
    assertTrue(repository.get(entity.id)!!.atMillis > entity.atMillis)
    assertEquals(0, pendingWorkers())
  }

  private fun notificationsOn(on: Boolean) {
    if (on) shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(on)
  }

  private fun alarms(): List<Long> = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.map { it.triggerAtMs }

  /** 2.0.1 · G3: suonato a notifiche spente, nessuno l'ha visto: non sparisce dalla pagina. */
  @Test
  fun `notifiche spente - un promemoria resta fra quelli da suonare`() = runBlocking {
    notificationsOn(false)
    val entity = repository.add("Innaffiare il cactus inventato", System.currentTimeMillis() + 60_000L, ReminderRepeat.NONE)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, entity.id, ready, { repository })
    assertEquals(listOf(entity.id), repository.list().map { it.id })
  }

  @Test
  fun `notifiche accese - un promemoria suonato si spegne`() = runBlocking {
    notificationsOn(true)
    val entity = repository.add("Innaffiare il cactus inventato", System.currentTimeMillis() + 60_000L, ReminderRepeat.NONE)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, entity.id, ready, { repository })
    assertEquals(1, notifications().size)
    assertTrue(repository.list().isEmpty())
  }

  /** 2.0.1 · G4: Android ha tolto le sveglie (arresto forzato): riaprendo l'app tornano, e quella scaduta suona. */
  @Test
  fun `all'avvio dell'app le sveglie tolte da Android tornano`() = runBlocking {
    notificationsOn(true)
    val now = System.currentTimeMillis()
    val future = repository.add("Dentista inventato", now + 3 * 3_600_000L, ReminderRepeat.NONE)
    val missed = repository.add("Bolletta inventata", now + 60_000L, ReminderRepeat.NONE)
    database.reminders().update(missed.copy(atMillis = now - 3 * 86_400_000L))
    listOf(future, missed).forEach { ReminderScheduler(context) { PAMPAI_DB_NAME }.cancel(it.id) }
    assertTrue(alarms().isEmpty())

    repository.rescheduleOnAppStart()

    val back = alarms().sorted()
    assertEquals(2, back.size)
    assertTrue("quella persa suona fra pochi secondi: ${back[0] - now}", back[0] - now in 1_000L..30_000L)
    assertEquals(future.atMillis, back[1])
  }

  /** 2.0.1 · G4: se e' la sveglia ad aver acceso il processo, il promemoria non suona due volte. */
  @Test
  fun `all'avvio dell'app un promemoria che sta suonando non suona due volte`() = runBlocking {
    notificationsOn(true)
    val now = System.currentTimeMillis()
    val entity = repository.add("Forno inventato", now + 60_000L, ReminderRepeat.NONE)
    database.reminders().update(entity.copy(atMillis = now - 500L))
    repository.rescheduleOnAppStart()
    assertTrue("di riserva, dopo che il ricevitore ha finito: ${alarms().single() - now}", alarms().single() - now > 60_000L)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, entity.id, ready, { repository })
    assertTrue("suonato: la sveglia di riserva si toglie", alarms().isEmpty())
    assertEquals(1, notifications().size)
  }

  /** Una sveglia doppia, comunque nata, non suona due volte e non fa saltare un giorno a chi si ripete. */
  @Test
  fun `la stessa sveglia due volte di fila suona una volta sola`() = runBlocking {
    notificationsOn(true)
    val now = System.currentTimeMillis()
    for (repeat in listOf(ReminderRepeat.NONE, ReminderRepeat.DAILY)) {
      val entity = repository.add("Doppia inventata $repeat", now - 60_000L, repeat)
      ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, entity.id, ready, { repository })
      cancelReminderNotification(context, entity.id)
      val after = repository.get(entity.id)!!
      ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, entity.id, ready, { repository })
      assertTrue("$repeat: niente seconda notifica", notifications().isEmpty())
      assertEquals("$repeat: niente salto", after.atMillis, repository.get(entity.id)!!.atMillis)
    }
  }

  /**
   * Avvio a freddo acceso dalla sveglia, nell'ordine peggiore: chi rimette le sveglie ha gia' letto l'elenco, e mentre e' fermo
   * il ricevitore suona. Senza la fila la sveglia appena suonata torna in coda.
   */
  @Test
  fun `la rimessa delle sveglie non riporta quella che sta suonando`() = runBlocking {
    notificationsOn(true)
    val now = System.currentTimeMillis()
    val once = repository.add("Una volta inventata", now - 500L, ReminderRepeat.NONE)
    val daily = repository.add("Ogni giorno inventata", now - 500L, ReminderRepeat.DAILY)
    PendingReminders(context).put(daily.id, ReminderReceiver.ACTION_SNOOZED_FIRE, now - 500L)
    val read = CompletableDeferred<Unit>()
    val go = CompletableDeferred<Unit>()
    val real = database.reminders()
    val slow = ReminderRepository(context, object : ReminderDao by real {
      override suspend fun listEnabled() = real.listEnabled().also { read.complete(Unit); go.await() }
    })
    val starting = launch(Dispatchers.IO) { slow.rescheduleOnAppStart() }
    read.await()
    val ringing = launch(Dispatchers.IO) {
      ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, once.id, ready, { repository })
      ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, daily.id, ready, { repository })
      ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_SNOOZED_FIRE, daily.id, ready, { repository })
    }
    kotlinx.coroutines.withTimeoutOrNull(500) { ringing.join() }
    go.complete(Unit)
    starting.join()
    ringing.join()
    assertEquals("resta solo la volta dopo", listOf(repository.get(daily.id)!!.atMillis), alarms())
  }

  /** In Doze una sveglia doppia puo' arrivare molto dopo: non risuona e non fa saltare il giorno dopo. */
  @Test
  fun `una sveglia doppia che arriva tardi non risuona`() = runBlocking {
    notificationsOn(true)
    val now = System.currentTimeMillis()
    val daily = repository.add("Tardi inventata", now + 86_400_000L, ReminderRepeat.DAILY)
    database.reminders().update(daily.copy(lastFiredAtMillis = now - 15 * 60_000L))
    val once = repository.add("Spenta inventata", now, ReminderRepeat.NONE)
    database.reminders().update(once.copy(enabled = false, lastFiredAtMillis = now - 15 * 60_000L))
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, daily.id, ready, { repository })
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, once.id, ready, { repository })
    assertTrue(notifications().isEmpty())
    assertEquals(daily.atMillis, repository.get(daily.id)!!.atMillis)
  }

  @Test
  fun `riaccendere le notifiche ad app viva recupera una sola volta anche tornando dal permesso`() = runBlocking {
    val now = System.currentTimeMillis()
    notificationsOn(false)
    val missed = repository.add("Prova notifiche", now - 3_600_000L, ReminderRepeat.NONE)
    ReminderScheduler(context) { PAMPAI_DB_NAME }.cancel(missed.id)
    repository.rescheduleOnAppStart()
    assertTrue(alarms().isEmpty())
    notificationsOn(true)
    coroutineScope {
      val changes = ReminderNotificationChanges(repository, this)
      changes.onReceive(context, Intent(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED))
      changes.onActivityResumed(android.app.Activity())
    }
    assertTrue(alarms().single() - now in 1_000L..30_000L)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, missed.id, ready, { repository })
    assertEquals(1, notifications().size)
    cancelReminderNotification(context, missed.id)
    coroutineScope {
      ReminderNotificationChanges(repository, this).onReceive(context, Intent(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED)
        .putExtra(NotificationManager.EXTRA_NOTIFICATION_CHANNEL_ID, ReminderReceiver.CHANNEL))
    }
    assertTrue(alarms().isEmpty())
    assertTrue(notifications().isEmpty())
  }

  @Test
  fun `il canale dei promemoria recupera anche la sveglia arrivata a notifiche spente`() = runBlocking {
    notificationsOn(false)
    val missed = repository.add("Prova canale", System.currentTimeMillis() - 3_600_000L, ReminderRepeat.NONE)
    ReminderScheduler(context) { PAMPAI_DB_NAME }.cancel(missed.id)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_FIRE, missed.id, ready, { repository })
    assertTrue(alarms().isEmpty())
    notificationsOn(true)
    suspend fun changed(channel: String) = coroutineScope {
      ReminderNotificationChanges(repository, this).onReceive(context, Intent(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED)
        .putExtra(NotificationManager.EXTRA_NOTIFICATION_CHANNEL_ID, channel))
    }
    changed("altro")
    assertTrue(alarms().isEmpty())
    changed(ReminderReceiver.CHANNEL)
    assertEquals(1, alarms().size)
  }

  @Test
  fun `all'avvio a notifiche spente un promemoria scaduto aspetta`() = runBlocking {
    notificationsOn(false)
    val now = System.currentTimeMillis()
    val entity = repository.add("Posta inventata", now + 60_000L, ReminderRepeat.NONE)
    database.reminders().update(entity.copy(atMillis = now - 3_600_000L))
    ReminderScheduler(context) { PAMPAI_DB_NAME }.cancel(entity.id)
    repository.rescheduleOnAppStart()
    assertTrue(alarms().isEmpty())
    notificationsOn(true)
    repository.rescheduleOnAppStart()
    assertEquals(1, alarms().size)
  }

  @Test
  fun `all'avvio dell'app un rinvio che sta suonando non suona due volte`() = runBlocking {
    notificationsOn(true)
    val now = System.currentTimeMillis()
    val entity = repository.add("Vitamine inventate", now + 86_400_000L, ReminderRepeat.DAILY)
    PendingReminders(context).put(entity.id, ReminderReceiver.ACTION_SNOOZED_FIRE, now - 500L)
    repository.rescheduleOnAppStart()
    assertEquals(2, alarms().size)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_SNOOZED_FIRE, entity.id, ready, { repository })
    assertEquals("resta solo la ripetizione", listOf(entity.atMillis), alarms())
  }

  @Test
  fun `il worker riprova finche' i dati non ci sono, poi rimette le sveglie`() = runBlocking {
    var broken = true
    val reschedules = AtomicInteger()
    val worker = TestListenableWorkerBuilder<ReminderRescheduleWorker>(context)
      .setWorkerFactory(factory(startup { broken }) { reschedules.incrementAndGet() })
      .build()

    assertEquals(ListenableWorker.Result.retry(), worker.doWork())
    assertEquals(0, reschedules.get())

    broken = false
    assertEquals(ListenableWorker.Result.success(), worker.doWork())
    assertEquals(1, reschedules.get())
  }
}
