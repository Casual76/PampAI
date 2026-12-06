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
import androidx.work.testing.WorkManagerTestInitHelper
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.db.archiveStateFile
import dev.pampa.pampai.core.assistant.db.startFreshArchive
import dev.pampa.pampai.core.assistant.di.openDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Quarto giro della F12.pampai.1a (terza verifica di Sol, B5): confine d'archivio anche su
 * PendingIntent, notifiche e ricevitore dei promemoria. Una vecchia sveglia o un vecchio tasto
 * notifica di `pampai.db` non devono mai agire su un promemoria col medesimo ID nell'archivio
 * nuovo (`pampai-2.db`). Tutti i testi sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderArchiveTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val dir: File get() = context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!
  private lateinit var database: PampaiDatabase
  private lateinit var repository: ReminderRepository

  private val ready: suspend () -> DataStartupState? = { DataStartupState.Ready }

  @Before
  fun prepara() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
    File(context.filesDir, "promemoria-in-sospeso.txt").delete()

    val step = object : DataStartupStep {
      override val key = "database"
      override val order = 0
      override val once = false
      override suspend fun run() = error("disco pieno (inventato)")
    }
    val marks = object : DataStartupMarks {
      override fun isDone(key: String) = false
      override fun markDone(key: String) = Unit
    }
    val broken = DataStartup(setOf(step), marks, Dispatchers.IO)
    val factory = object : WorkerFactory() {
      override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
        ReminderRescheduleWorker(appContext, workerParameters) { ReminderRescheduleWorker.Dependencies(broken) { error("non deve partire") } }
    }
    WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(factory).build())
    database = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repository = ReminderRepository(context, database.reminders())
  }

  @After
  fun chiudi() {
    if (::database.isInitialized) database.close()
    runCatching { WorkManagerTestInitHelper.closeWorkDatabase() }
    WorkManagerImpl.setDelegate(null)
  }

  private fun notifications(): List<Notification> = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

  private fun scheduledAlarms() = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms

  @Test
  fun `PendingIntent di sveglie e notifiche portano l'archivio`() {
    startFreshArchive(dir, "rovinato (inventato)", 1_000L)
    val entity = ReminderEntity(id = 1L, text = "Promemoria nuovo inventato", atMillis = 50_000L, repeat = ReminderRepeat.DAILY.name)
    val scheduler = ReminderScheduler(context)

    scheduler.schedule(entity)
    scheduler.scheduleSnooze(entity.id, 60_000L)
    showReminder(context, entity)

    val extraKey = "dev.pampa.pampai.reminder.ARCHIVE"
    val alarmIntents = scheduledAlarms().map { shadowOf(it.operation).savedIntent }
    val fireIntent = alarmIntents.first { it.action == ReminderReceiver.ACTION_FIRE }
    val snoozedIntent = alarmIntents.first { it.action == ReminderReceiver.ACTION_SNOOZED_FIRE }
    assertEquals("ACTION_FIRE senza EXTRA_ARCHIVE", "pampai-2.db", fireIntent.getStringExtra(extraKey))
    assertEquals("ACTION_SNOOZED_FIRE senza EXTRA_ARCHIVE", "pampai-2.db", snoozedIntent.getStringExtra(extraKey))

    val actions = notifications().single().actions.map { shadowOf(it.actionIntent).savedIntent }
    val doneIntent = actions.first { it.action == ReminderReceiver.ACTION_DONE }
    val snoozeIntent = actions.first { it.action == ReminderReceiver.ACTION_SNOOZE }
    assertEquals("ACTION_DONE senza EXTRA_ARCHIVE", "pampai-2.db", doneIntent.getStringExtra(extraKey))
    assertEquals("ACTION_SNOOZE senza EXTRA_ARCHIVE", "pampai-2.db", snoozeIntent.getStringExtra(extraKey))
  }

  @Test
  fun `broadcast legacy su archivio nuovo - ignorati tutti e quattro`() = runBlocking {
    startFreshArchive(dir, "rovinato (inventato)", 1_000L)
    val entity = repository.add("Promemoria dell'archivio nuovo inventato", System.currentTimeMillis() + 3_600_000L, ReminderRepeat.DAILY)
    assertEquals(1L, entity.id)
    // Puliamo la sveglia di add per contare solo gli effetti dei broadcast legacy.
    ReminderScheduler(context).cancel(entity.id)
    shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.clear()
    // Mostriamo una notifica dell'archivio nuovo per verificare che un ACTION_DONE legacy non la cancelli.
    showReminder(context, entity)
    assertEquals(1, notifications().size)

    val daoCalls = AtomicInteger(0)
    val spyRepo: () -> ReminderRepository = {
      daoCalls.incrementAndGet()
      repository
    }

    for (action in listOf(ReminderReceiver.ACTION_FIRE, ReminderReceiver.ACTION_SNOOZED_FIRE, ReminderReceiver.ACTION_SNOOZE, ReminderReceiver.ACTION_DONE)) {
      ReminderDoors.onAlarm(context, action, entity.id, ready, spyRepo)
    }

    assertEquals("un broadcast legacy ha toccato il DAO del nuovo archivio", 0, daoCalls.get())
    assertEquals("la notifica dell'archivio nuovo e' cambiata o sparita", 1, notifications().size)
    assertTrue("salvato un rinvio per il broadcast legacy", PendingReminders(context).all().isEmpty())
    assertTrue("pianificata una sveglia per il broadcast legacy", scheduledAlarms().isEmpty())
  }

  @Test
  fun `EXTRA_ARCHIVE pampai db su pampai-2 - ignorati`() = runBlocking {
    startFreshArchive(dir, "rovinato (inventato)", 1_000L)
    val entity = repository.add("Promemoria dell'archivio nuovo inventato", System.currentTimeMillis() + 3_600_000L, ReminderRepeat.DAILY)
    assertEquals(1L, entity.id)
    ReminderScheduler(context).cancel(entity.id)
    shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.clear()
    showReminder(context, entity, "pampai-2.db")
    assertEquals(1, notifications().size)

    val daoCalls = AtomicInteger(0)
    val spyRepo: () -> ReminderRepository = {
      daoCalls.incrementAndGet()
      repository
    }

    for (action in listOf(ReminderReceiver.ACTION_FIRE, ReminderReceiver.ACTION_SNOOZED_FIRE, ReminderReceiver.ACTION_SNOOZE, ReminderReceiver.ACTION_DONE)) {
      ReminderDoors.onAlarm(
        context = context,
        action = action,
        id = entity.id,
        startup = ready,
        reminders = spyRepo,
        intentArchive = PAMPAI_DB_NAME,
        currentArchive = { "pampai-2.db" },
      )
    }

    assertEquals("un broadcast di pampai.db ha toccato il DAO di pampai-2.db", 0, daoCalls.get())
    assertEquals("la notifica di pampai-2.db e' sparita o cambiata", 1, notifications().size)
    assertTrue(PendingReminders(context).all().isEmpty())
    assertTrue(scheduledAlarms().isEmpty())
  }

  @Test
  fun `EXTRA_ARCHIVE e legacy coerenti - funzionano`() = runBlocking {
    // 1. Legacy (intentArchive == null) su pampai.db continua a funzionare.
    val legacyEntity = repository.add("Promemoria su pampai db inventato", System.currentTimeMillis() - 60_000L, ReminderRepeat.DAILY)
    ReminderDoors.onAlarm(
      context = context,
      action = ReminderReceiver.ACTION_FIRE,
      id = legacyEntity.id,
      startup = ready,
      reminders = { repository },
      intentArchive = null,
      currentArchive = { PAMPAI_DB_NAME },
    )
    assertEquals(listOf("Promemoria su pampai db inventato"), notifications().map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() })

    // 2. EXTRA_ARCHIVE = "pampai-2.db" su "pampai-2.db" funziona.
    context.getSystemService(NotificationManager::class.java).cancelAll()
    startFreshArchive(dir, "rovinato (inventato)", 2_000L)
    val newEntity = repository.add("Promemoria su pampai-2 db inventato", System.currentTimeMillis() - 60_000L, ReminderRepeat.DAILY)
    ReminderDoors.onAlarm(
      context = context,
      action = ReminderReceiver.ACTION_FIRE,
      id = newEntity.id,
      startup = ready,
      reminders = { repository },
      intentArchive = "pampai-2.db",
      currentArchive = { "pampai-2.db" },
    )
    assertEquals(listOf("Promemoria su pampai-2 db inventato"), notifications().map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() })
  }

  @Test
  fun `archivio che cambia durante startup - ricontrollo e ignoro`() = runBlocking {
    var active = PAMPAI_DB_NAME
    val daoCalls = AtomicInteger(0)
    val spyRepo: () -> ReminderRepository = {
      daoCalls.incrementAndGet()
      repository
    }

    ReminderDoors.onAlarm(
      context = context,
      action = ReminderReceiver.ACTION_FIRE,
      id = 1L,
      startup = {
        active = "pampai-2.db"
        DataStartupState.Ready
      },
      reminders = spyRepo,
      intentArchive = PAMPAI_DB_NAME,
      currentArchive = { active },
    )

    assertEquals("il DAO e' stato toccato dopo un cambio d'archivio durante startup", 0, daoCalls.get())
    assertTrue("mostrata una notifica dopo cambio d'archivio durante startup", notifications().isEmpty())
    assertTrue(PendingReminders(context).all().isEmpty())
  }

  @Test
  fun `stato archivio illeggibile - niente DAO ne' PendingReminders`() = runBlocking {
    val daoCalls = AtomicInteger(0)
    val spyRepo: () -> ReminderRepository = {
      daoCalls.incrementAndGet()
      repository
    }

    // Con archivio sconosciuto FIRE mostra notifica generica e accoda il worker senza toccare DAO ne' PendingReminders.
    ReminderDoors.onAlarm(
      context = context,
      action = ReminderReceiver.ACTION_FIRE,
      id = 1L,
      startup = ready,
      reminders = spyRepo,
      intentArchive = PAMPAI_DB_NAME,
      currentArchive = { null },
    )
    // SNOOZE con archivio sconosciuto non scrive in PendingReminders ne' tocca il DAO.
    ReminderDoors.onAlarm(
      context = context,
      action = ReminderReceiver.ACTION_SNOOZE,
      id = 1L,
      startup = ready,
      reminders = spyRepo,
      intentArchive = PAMPAI_DB_NAME,
      currentArchive = { null },
    )

    assertEquals(0, daoCalls.get())
    assertEquals(listOf(UNREADABLE_REMINDER_TEXT), notifications().map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() })
    assertTrue(PendingReminders(context).all().isEmpty())
    assertTrue(scheduledAlarms().isEmpty())
  }

  @Test
  fun `token PendingIntent archivi diversi - isolati`() = runBlocking {
    val oldEntity = ReminderEntity(id = 1L, text = "Promemoria vecchio inventato", atMillis = 50_000L, repeat = ReminderRepeat.DAILY.name)
    val oldScheduler = ReminderScheduler(context) { PAMPAI_DB_NAME }
    oldScheduler.schedule(oldEntity)
    oldScheduler.scheduleSnooze(1L, 60_000L)
    val oldAlarms = scheduledAlarms().map { it.operation }
    val oldFirePi = oldAlarms.first { shadowOf(it).savedIntent.action == ReminderReceiver.ACTION_FIRE }
    val oldSnoozedPi = oldAlarms.first { shadowOf(it).savedIntent.action == ReminderReceiver.ACTION_SNOOZED_FIRE }
    showReminder(context, oldEntity, PAMPAI_DB_NAME)
    val oldActions = notifications().single().actions.map { it.actionIntent }
    val oldDonePi = oldActions.first { shadowOf(it).savedIntent.action == ReminderReceiver.ACTION_DONE }
    val oldSnoozePi = oldActions.first { shadowOf(it).savedIntent.action == ReminderReceiver.ACTION_SNOOZE }

    // Cambio d'archivio e nuovo promemoria con lo stesso ID = 1.
    startFreshArchive(dir, "rovinato (inventato)", 2_000L)
    val newEntity = ReminderEntity(id = 1L, text = "Promemoria nuovo inventato", atMillis = 80_000L, repeat = ReminderRepeat.DAILY.name)
    val newScheduler = ReminderScheduler(context) { "pampai-2.db" }
    newScheduler.schedule(newEntity)
    newScheduler.scheduleSnooze(1L, 90_000L)
    context.getSystemService(NotificationManager::class.java).cancelAll()
    showReminder(context, newEntity, "pampai-2.db")
    val newActions = notifications().single().actions.map { it.actionIntent }
    val newDonePi = newActions.first { shadowOf(it).savedIntent.action == ReminderReceiver.ACTION_DONE }
    val newSnoozePi = newActions.first { shadowOf(it).savedIntent.action == ReminderReceiver.ACTION_SNOOZE }

    // I vecchi token conservano pampai.db (FLAG_UPDATE_CURRENT sul nuovo archivio non li ha riscritti).
    assertEquals(PAMPAI_DB_NAME, shadowOf(oldFirePi).savedIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE))
    assertEquals(PAMPAI_DB_NAME, shadowOf(oldSnoozedPi).savedIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE))
    assertEquals(PAMPAI_DB_NAME, shadowOf(oldDonePi).savedIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE))
    assertEquals(PAMPAI_DB_NAME, shadowOf(oldSnoozePi).savedIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE))
    assertNotEquals(oldSnoozePi, newSnoozePi)
    assertNotEquals(oldDonePi, newDonePi)
    assertEquals("pampai-2.db", shadowOf(newSnoozePi).savedIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE))
    assertEquals("pampai-2.db", shadowOf(newDonePi).savedIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE))

    // Consegna del vecchio token «Fra 10 min»: l'archivio nel token resta pampai.db, quindi e' respinto su pampai-2.db.
    val daoCalls = AtomicInteger(0)
    val oldSnoozeIntent = shadowOf(oldSnoozePi).savedIntent
    ReminderDoors.onAlarm(
      context = context,
      action = oldSnoozeIntent.action,
      id = oldSnoozeIntent.getLongExtra(ReminderReceiver.EXTRA_ID, -1L),
      startup = ready,
      reminders = {
        daoCalls.incrementAndGet()
        repository
      },
      intentArchive = oldSnoozeIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE),
      currentArchive = { "pampai-2.db" },
    )
    assertEquals(0, daoCalls.get())
    assertTrue(PendingReminders(context).all().isEmpty())
  }

  @Test
  fun `schedule stato illeggibile - usa OpenArchives`() {
    startFreshArchive(dir, "rovinato (inventato)", 1_000L)
    val opened = openDatabase(context, DatabaseRecovery(context), now = { 2_000L })
    try {
      // Simula un file stato temporaneamente corrotto mentre Room e' aperto su pampai-2.db.
      archiveStateFile(dir).writeText("riga-rotta-temporanea\n")
      assertEquals("pampai-2.db", currentArchiveName(context))

      val entity = ReminderEntity(id = 1L, text = "Promemoria inventato", atMillis = 50_000L, repeat = ReminderRepeat.DAILY.name)
      ReminderScheduler(context).schedule(entity)

      val fireIntent = scheduledAlarms().map { shadowOf(it.operation).savedIntent }.single()
      assertEquals("pampai-2.db", fireIntent.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE))
    } finally {
      opened.close()
    }
  }

  @Test
  fun `schedule senza archivio - accoda worker`() {
    val entity = ReminderEntity(id = 1L, text = "Promemoria inventato", atMillis = 50_000L, repeat = ReminderRepeat.DAILY.name)
    val scheduler = ReminderScheduler(context) { null }

    scheduler.schedule(entity)
    scheduler.scheduleSnooze(1L, 60_000L)

    assertTrue("emessa una sveglia senza archivio", scheduledAlarms().isEmpty())
    val pendingWorkers = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderRescheduleWorker.UNIQUE_NAME).get().count { !it.state.isFinished }
    assertEquals(1, pendingWorkers)
  }

  @Test
  fun `schedule su pampai db sostituisce sveglia legacy`() {
    val alarms = context.getSystemService(AlarmManager::class.java)
    // Simula sveglia FIRE e SNOOZED_FIRE pre-aggiornamento (senza URI d'archivio).
    val legacyFire = PendingIntent.getBroadcast(
      context,
      1,
      Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE).putExtra(ReminderReceiver.EXTRA_ID, 1L),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val legacySnooze = PendingIntent.getBroadcast(
      context,
      1,
      Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_SNOOZED_FIRE).putExtra(ReminderReceiver.EXTRA_ID, 1L),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, 10_000L, legacyFire)
    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, 20_000L, legacySnooze)
    assertEquals(2, scheduledAlarms().size)

    val entity = ReminderEntity(id = 1L, text = "Promemoria inventato", atMillis = 50_000L, repeat = ReminderRepeat.DAILY.name)
    val scheduler = ReminderScheduler(context) { PAMPAI_DB_NAME }
    scheduler.schedule(entity)
    scheduler.scheduleSnooze(1L, 60_000L)

    // Restano solo le due nuove sveglie con URI e EXTRA_ARCHIVE (nessun duplicato legacy).
    val remaining = scheduledAlarms().map { shadowOf(it.operation).savedIntent }
    assertEquals("duplicati legacy rimasti: $remaining", 2, remaining.size)
    assertTrue(remaining.all { it.getStringExtra(ReminderReceiver.EXTRA_ARCHIVE) == PAMPAI_DB_NAME && it.data == reminderIntentUri(PAMPAI_DB_NAME, 1L) })
  }
}
