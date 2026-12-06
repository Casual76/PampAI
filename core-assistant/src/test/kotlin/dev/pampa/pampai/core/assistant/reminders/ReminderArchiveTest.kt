package dev.pampa.pampai.core.assistant.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.db.startFreshArchive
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
    database.close()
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
}
