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
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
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
 * «Fra 10 min» quando i dati non sono pronti (secondo giro della F12.pampai.1a, Sol N9): il rinvio
 * resta da qualche parte di durevole, e quando i dati tornano il promemoria arriva col suo testo, una
 * tantum o ricorrente. Prima il rinvio era solo una sveglia: se alla sua ora i dati non c'erano ancora,
 * la notifica generica era l'ultima cosa che si vedeva, perche' il worker rimetteva solo le sveglie dei
 * promemoria attivi. Tutti i testi sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderSnoozeTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var database: PampaiDatabase
  private lateinit var repository: ReminderRepository

  private val failed: suspend () -> DataStartupState? = { DataStartupState.Failed("database", "disco pieno (inventato)") }
  private val ready: suspend () -> DataStartupState? = { DataStartupState.Ready }
  private val untouchable: () -> ReminderRepository = { error("senza dati il repository non si tocca") }

  @Before
  fun prepara() {
    // Come in ReminderDoorsTest: il worker messo in coda trova i dati sempre rotti e resta in coda.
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
        ReminderRescheduleWorker(appContext, workerParameters) { ReminderRescheduleWorker.Dependencies(broken) { error("senza dati non si rimette niente") } }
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

  private fun notifications(): List<String> =
    shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() }

  /** Le sveglie del rinvio in coda per [id]. */
  private fun snoozeAlarms(id: Long): Int = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.count { alarm ->
    val intent = alarm.operation?.let { shadowOf(it).savedIntent }
    intent?.action == ReminderReceiver.ACTION_SNOOZED_FIRE && intent.getLongExtra(ReminderReceiver.EXTRA_ID, -1L) == id
  }

  /**
   * La scena: il promemoria e' suonato; «Fra 10 min» senza dati; alla sua ora (la sveglia scatta e
   * sparisce) i dati non ci sono ancora; poi i dati tornano e il worker rimette le sveglie. Ci deve
   * essere di nuovo la sveglia del rinvio, e alla sua ora il promemoria col suo testo.
   */
  private fun snoozedWhileDataIsDown(text: String, repeat: ReminderRepeat) = runBlocking {
    val entity = repository.add(text, System.currentTimeMillis() - 60_000L, repeat)
    repository.fired(entity.id)
    val id = entity.id

    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_SNOOZE, id, failed, untouchable)
    assertEquals("la sveglia del rinvio", 1, snoozeAlarms(id))
    // La sveglia scatta: il sistema la toglie.
    ReminderScheduler(context).cancelSnooze(id)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_SNOOZED_FIRE, id, failed, untouchable)
    assertEquals(listOf(UNREADABLE_REMINDER_TEXT), notifications())

    // I dati tornano: il worker rimette le sveglie.
    repository.rescheduleAll()
    assertEquals("il rinvio si e' perso quando i dati sono tornati", 1, snoozeAlarms(id))

    ReminderScheduler(context).cancelSnooze(id)
    ReminderDoors.onAlarm(context, ReminderReceiver.ACTION_SNOOZED_FIRE, id, ready, { repository })
    assertTrue(notifications().toString(), text in notifications())
  }

  @Test
  fun `rinvio senza dati, una tantum - arriva col testo`() = snoozedWhileDataIsDown("Ritirare il pacco inventato", ReminderRepeat.NONE)

  @Test
  fun `rinvio senza dati, ricorrente - arriva col testo`() = snoozedWhileDataIsDown("Annaffiare le piante inventate", ReminderRepeat.DAILY)
}
