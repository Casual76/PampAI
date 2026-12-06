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
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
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
