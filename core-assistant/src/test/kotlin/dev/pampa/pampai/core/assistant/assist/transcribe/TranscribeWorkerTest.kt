package dev.pampa.pampai.core.assistant.assist.transcribe

import android.app.Application
import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionReceipt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · Il lavoro durevole della trascrizione: il ritmo dei giri ([TranscribeWorker.nextDelay]), il lavoro
 * unico con `KEEP`, un giro vero sull'ospite, l'avvio dei dati prima di tutto, la notifica del servizio in primo piano
 * senza titolo, cartella ne' numeri (P-36 § 15, prova 11), il tempo di schermo acceso.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscribeWorkerTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  private fun job(reason: String? = null, state: String = "paused", eligibleAt: Long? = null, finishedAt: Long? = null): AiAssistTranscribeJob {
    val id = AiAssistDictation.newOpId()
    return AiAssistTranscribeJob(NOTES, id, T0, request = null, audio = null, receipt = AiAssistTranscriptionReceipt("USD"),
      state = state, reason = reason, eligibleAt = eligibleAt, finishedAt = finishedAt)
  }

  private fun worker(deps: TranscribeWorker.Dependencies): TranscribeWorker =
    TestListenableWorkerBuilder<TranscribeWorker>(app).setWorkerFactory(object : WorkerFactory() {
      override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
        TranscribeWorker(appContext, workerParameters) { deps }
    }).build()

  @Test fun nextDelayFollowsJobState() {
    assertNull(TranscribeWorker.nextDelay(listOf(job(state = "done", finishedAt = T0)), T0))
    assertEquals(5_000L to false, TranscribeWorker.nextDelay(listOf(job(state = "transcribing")), T0))
    assertEquals(0L to true, TranscribeWorker.nextDelay(listOf(job("waiting_network")), T0))
    assertEquals(60_000L to false, TranscribeWorker.nextDelay(listOf(job("waiting_quota", eligibleAt = T0 + 60_000)), T0))
    assertEquals(30 * 60_000L to false, TranscribeWorker.nextDelay(listOf(job("price_confirm")), T0))
    assertEquals(6 * 3_600_000L to false, TranscribeWorker.nextDelay(listOf(job("uri_lost")), T0))
  }

  @Test fun enqueueIsUniquePerJobWithKeep() {
    WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    TranscribeWorker.enqueue(app, NOTES, "lavoro-uno", 60_000)
    TranscribeWorker.enqueue(app, NOTES, "lavoro-uno", 0)
    TranscribeWorker.enqueue(app, NOTES, "lavoro-due", 60_000)
    val manager = WorkManager.getInstance(app)
    val one = manager.getWorkInfosForUniqueWork("trascrizione-" + PampaiTranscribeTemps.key(NOTES, "lavoro-uno")).get()
    assertEquals(1, one.size)
    assertEquals(1, manager.getWorkInfosForUniqueWork("trascrizione-" + PampaiTranscribeTemps.key(NOTES, "lavoro-due")).get().size)
    assertEquals(2, manager.getWorkInfosByTag(TranscribeWorker.TAG).get().size)
  }

  @Test fun workerRunsHostUntilDone() {
    val kit = TranscribeKit(app)
    try {
      val id = AiAssistDictation.newOpId()
      kit.transcribe(id)
      val worker = worker(TranscribeWorker.Dependencies({ true }, { kit.tx }, { kit.jobs.all() }, { "Pampa Notes" }))
      assertEquals(ListenableWorker.Result.success(), runBlocking { worker.doWork() })
      kit.assertDone(id)
      assertEquals(3, kit.groq.calls.size)
    } finally {
      kit.close()
    }
  }

  @Test fun workerWaitsForDataStartup() {
    var asked = false
    val worker = worker(TranscribeWorker.Dependencies({ false }, { asked = true; null }, { emptyList() }, { "Pampa Notes" }))
    assertEquals(ListenableWorker.Result.retry(), runBlocking { worker.doWork() })
    assertFalse(asked)
  }

  @Config(sdk = [35], qualifiers = "it")
  @Test fun foregroundNoticeHasNoTitleOrNumbers() {
    val notice = TranscribeNotifications.foreground(app, "Pampa Notes")
    val title = notice.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    assertEquals("PampAI trascrive per Pampa Notes", title)
    assertNull(notice.extras.getCharSequence(Notification.EXTRA_TEXT))
    assertFalse(title.any { it.isDigit() })
    assertEquals(0, notice.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
    assertEquals(TranscribeNotifications.CHANNEL_ID, notice.channelId)
    assertTrue(notice.flags and Notification.FLAG_ONGOING_EVENT != 0)
  }

  @Test fun screenTimeCountsOnlyWhileOn() {
    var on = false
    var now = 0L
    val screen = PampaiScreenTime(app.getSharedPreferences("prova-schermo-acceso", Context.MODE_PRIVATE), { on }, { now })
    assertEquals(0L, screen.millis())
    now += 60_000
    assertEquals(0L, screen.millis())
    on = true
    screen.millis()
    now += 10 * 60_000
    assertEquals(10 * 60_000L, screen.millis())
    now += 3_600_000
    assertEquals(25 * 60_000L, screen.millis())
    val again = PampaiScreenTime(app.getSharedPreferences("prova-schermo-acceso", Context.MODE_PRIVATE), { on }, { now })
    assertEquals(25 * 60_000L, again.millis())
  }
}
