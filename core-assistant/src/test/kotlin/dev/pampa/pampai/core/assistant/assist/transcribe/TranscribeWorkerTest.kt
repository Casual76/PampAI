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
import androidx.room.Room
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistReadiness
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.AssistFileCleanup
import dev.pampa.pampai.core.assistant.assist.files.AssistFileCleanupStartupStep
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPages
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DatabaseStartupStep
import dev.pampa.pampai.core.assistant.startup.usable
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipt
import dev.pampa.pampai.core.assistant.assist.AssistExecutor
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · Il lavoro durevole della trascrizione: il ritmo dei giri ([TranscribeWorker.plan]), il lavoro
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

  @Test fun offlineDoesNotDelayLocalWork() {
    val pause = job("price_confirm").copy(audioReleased = true, pauseScreenMillis = 0)
    val rows = listOf(job("waiting_network"), pause, job(state = "queued"))
    val plan = TranscribeWorker.plan(rows, T0, 3_540_000)
    assertEquals(listOf(5_000L, 0L, 60_000L), plan.map { it.delay })
    assertEquals(listOf(false, true, false), plan.map { it.network })
    assertTrue(TranscribeWorker.plan(listOf(pause.copy(read = true)), T0, 3_540_000).isEmpty())
  }

  @Test fun wakeBypassesDelayedAndOfflineWork() {
    WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    TranscribeWorker.enqueue(app, NOTES, "lavoro-uno", 6 * 3_600_000)
    TranscribeWorker.schedule(app, NOTES, "lavoro-uno", 0, true)
    TranscribeWorker.enqueue(app, NOTES, "lavoro-due", 5_000)
    TranscribeWorker.enqueue(app, NOTES, "lavoro-uno", 0)
    val infos = WorkManager.getInstance(app).getWorkInfosByTag(TranscribeWorker.TAG).get()
    assertEquals(4, infos.size)
    val soon = infos.single { it.initialDelayMillis == 5_000L }
    assertEquals(androidx.work.WorkInfo.State.ENQUEUED, soon.state)
    assertEquals(androidx.work.NetworkType.NOT_REQUIRED, soon.constraints.requiredNetworkType)
    assertTrue(infos.any { "subito" in it.tags })
  }

  @Test fun threeRoundsKeepOneReadyWake() {
    WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    val kit = TranscribeKit(app)
    try {
      val rows = listOf(job(state = "transcribing").copy(audioReleased = true, expiresAt = Long.MAX_VALUE))
      val deps = TranscribeWorker.Dependencies({ true }, { kit.tx }, { rows }, { "Pampa Notes" })
      repeat(3) {
        assertEquals(ListenableWorker.Result.success(), runBlocking { worker(deps).doWork() })
      }
      val manager = WorkManager.getInstance(app)
      val name = "trascrizione-" + PampaiTranscribeTemps.key(NOTES, rows.single().jobId) + "-pronto"
      val pending = manager.getWorkInfosForUniqueWork(name).get().single()
      assertEquals(5_000L, pending.initialDelayMillis)
      assertEquals(pending.id, manager.getWorkInfosByTag(TranscribeWorker.TAG).get().single().id)
    } finally { kit.close() }
  }

  @Test fun busySenderNeedsNoFiveSecondLoop() = runBlocking {
    WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    val kit = TranscribeKit(app)
    val sending = CompletableDeferred<Unit>()
    val resume = CompletableDeferred<Unit>()
    try {
      kit.now.set(System.currentTimeMillis())
      kit.groq.handler = { _, options ->
        sending.complete(Unit)
        resume.await()
        FakeStt.words("prova", options.language)
      }
      val id = AiAssistDictation.newOpId()
      kit.transcribe(id)
      var labels = 0
      val deps = TranscribeWorker.Dependencies({ true }, { kit.tx }, { kit.jobs.all() }, { labels++; "Pampa Notes" })
      val first = async { worker(deps).doWork() }
      try {
        withTimeout(10_000) { sending.await() }
        repeat(3) { assertEquals(ListenableWorker.Result.success(), worker(deps).doWork()) }
        assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(TranscribeWorker.TAG).get().isEmpty())
        assertEquals(1, labels)
      } finally {
        resume.complete(Unit)
        first.await()
      }
      kit.assertDone(id)
    } finally { kit.close() }
  }

  @Test fun appCapWakesWorkerWithoutClearingPause() = runBlocking {
    val kit = TranscribeKit(app)
    try {
      kit.now.set(System.currentTimeMillis())
      kit.services = listOf(kit.mistral)
      kit.observed(kit.mistral, 600)
      val settings = TranscriptionSettings({ kit.db }, { kit.parts }, { "Pampa Notes" })
      settings.setCap(NOTES, null, 30_000)
      val id = AiAssistDictation.newOpId()
      kit.transcribe(id, extra = ""","timestamps":"segment"""")
      settings.setCap(NOTES, null, 10)
      kit.drive()
      assertEquals("budget", kit.jobs.get(NOTES, id)?.reason)
      assertTrue(kit.mistral.calls.isEmpty())
      kit.scheduled.clear()
      settings.setCap(NOTES, null, 20_000)
      assertEquals(listOf(0L), kit.scheduled)
      assertEquals("budget", kit.jobs.get(NOTES, id)?.reason)
      val deps = TranscribeWorker.Dependencies({ true }, { kit.tx }, { kit.jobs.all() }, { "Pampa Notes" })
      assertEquals(ListenableWorker.Result.success(), worker(deps).doWork())
      kit.assertDone(id)
    } finally { kit.close() }
  }

  @Test fun pausedJobsSkipForeground() {
    val kit = TranscribeKit(app)
    try {
      kit.now.set(System.currentTimeMillis())
      kit.services = listOf(kit.mistral)
      kit.transcribe(extra = ""","timestamps":"segment"""")
      kit.drive()
      val paused = kit.jobs.all().single()
      assertEquals("price_confirm", paused.reason)
      assertTrue(paused.audioReleased)
      var labels = 0
      var reconciled = false
      val deps = TranscribeWorker.Dependencies({ true }, { kit.tx }, { kit.jobs.all() },
        { labels++; "Pampa Notes" }, { reconciled = true; 0L })
      assertEquals(ListenableWorker.Result.success(), runBlocking { worker(deps).doWork() })
      assertTrue(reconciled)
      assertEquals(0, labels)
    } finally { kit.close() }
  }

  @Test fun workerRetriesFailedReread() {
    val kit = TranscribeKit(app)
    try {
      kit.lost = true
      kit.transcribe()
      var reads = 0
      val worker = worker(TranscribeWorker.Dependencies({ true }, { kit.tx },
        { if (++reads == 2) error("lettura") else kit.jobs.all() }, { "Pampa Notes" }))
      assertEquals(ListenableWorker.Result.retry(), runBlocking { worker.doWork() })
      assertEquals(2, reads)
    } finally { kit.close() }
  }

  @Test fun periodicSweepRetiresLastResult() {
    val kit = TranscribeKit(app)
    try {
      val id = AiAssistDictation.newOpId()
      kit.transcribe(id)
      kit.drive()
      kit.result(kit.status(id))
      val deps = TranscribeWorker.Dependencies({ true }, { kit.tx }, { kit.jobs.all() }, { "Pampa Notes" })
      kit.now.addAndGet(7 * 86_400_000L)
      assertEquals(ListenableWorker.Result.success(), runBlocking { worker(deps).doWork() })
      val row = kit.jobs.get(NOTES, id)!!
      assertTrue(row.released)
      assertNull(row.request)
      assertTrue(row.segments.isEmpty() && kit.index.all().isEmpty())
      assertTrue(kit.db.transcribeJobs().pieces(NOTES, id, row.createdAt).isEmpty())
      kit.now.addAndGet(23 * 86_400_000L)
      assertEquals(ListenableWorker.Result.success(), runBlocking { worker(deps).doWork() })
      assertNull(kit.jobs.get(NOTES, id))
    } finally { kit.close() }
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

  @Test fun startupCleanupDoesNotFreezeTheGraph() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    try {
      lateinit var hosting: PampaiAssistHosting
      val chats = AssistChatStore({ db })
      val storage = PampaiAssistFileStorage(app, chats)
      val audio = PampaiAssistAudioTemps(app)
      val receipts = PampaiAssistDictationReceipts({ db })
      val cleanup = AssistFileCleanupStartupStep(
        { AssistFileCleanup(hosting, chats, storage, audio, receipts) }, { chats }, { receipts })
      val startup = DataStartup(setOf(DatabaseStartupStep { db }, cleanup), mockk(relaxed = true), Dispatchers.IO)
      hosting = PampaiAssistHosting(
        app, dagger.Lazy { error("esecutore") }, AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {}),
        AssistReadiness(startup.state, MutableStateFlow(true)), PampaiVariant.Release,
        dagger.Lazy { error("memoria") }, startup, dagger.Lazy { chats }, dagger.Lazy { storage },
        dagger.Lazy { PdfBoxAssistPdfPages(app) }, dagger.Lazy { mockk(relaxed = true) },
        dagger.Lazy { mockk(relaxed = true) }, dagger.Lazy { audio }, dagger.Lazy { receipts },
        dagger.Lazy { error("importazione") }, dagger.Lazy { db }, dagger.Lazy { mockk(relaxed = true) },
        dagger.Lazy { mockk(relaxed = true) }, dagger.Lazy { mockk(relaxed = true) })
      assertTrue(startup.ensureStarted().usable)
      assertFalse(hosting.hostBuilt)
      val worker = worker(TranscribeWorker.Dependencies({ startup.ensureStarted().usable }, { hosting.transcription },
        hosting::transcriptionJobs, hosting::appLabel))
      assertEquals(ListenableWorker.Result.success(), worker.doWork())
      val graph = withContext(Dispatchers.IO) { checkNotNull(hosting.transcriptionParts) }
      assertTrue(hosting.host.parts.contains(graph.host))
      assertTrue(hosting.host.results === graph.registry)
    } finally { db.close() }
  }

  @Test fun hostUpgradesAfterDataStartup() {
    val kit = TranscribeKit(app)
    try {
      var ready = false
      val hosting = dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting(
        app, dagger.Lazy { error("esecutore") }, io.mockk.mockk(relaxed = true), io.mockk.mockk(relaxed = true),
        dev.pampa.pampai.core.assistant.variant.PampaiVariant.Release, dagger.Lazy { error("memoria") }, { ready },
        texts = { kit.host.texts!! }, transcriptionFactory = { if (ready) kit.parts else null })
      assertNull(hosting.transcription)
      ready = true
      assertTrue(hosting.host.parts.contains(kit.tx))
      assertTrue(hosting.transcriptionParts === kit.parts)
    } finally { kit.close() }
  }

  @Test fun failedFactoryKeepsSessionAndDictation() {
    val kit = TranscribeKit(app)
    val executor = mockk<AssistExecutor>()
    val started = java.util.concurrent.CountDownLatch(1)
    coEvery { executor.execute(any(), any()) } coAnswers {
      started.countDown()
      awaitCancellation()
    }
    val dictation = AiAssistDictationHost(mockk(), mockk(), mockk(relaxed = true))
    var attempts = 0
    val hosting = PampaiAssistHosting(app, dagger.Lazy { executor }, mockk(relaxed = true),
      AssistReadiness(MutableStateFlow(DataStartupState.Ready), MutableStateFlow(true)),
      PampaiVariant.Release, dagger.Lazy { error("memoria") }, { true },
      texts = { kit.host.texts!! }, dictation = { dictation },
      transcriptionFactory = { if (++attempts == 1) null else kit.parts })
    val first = hosting.host
    try {
      TranscribeGate.current = first
      val send = AiAssistDictation.newOpId()
      val ask = """{"protocol":5,"history":"none","sendId":"$send","task":{"kind":"answer","input":"Domanda di prova"},"tools":"none","lang":"it","timeoutMillis":20000}"""
      val reply = kit.call("assist_ask", ask)
      val id = checkNotNull(reply.str("requestId")) { reply.error().orEmpty() }
      assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS))
      val receipt = AiAssistDictationReceipt("dettatura", System.currentTimeMillis(), true, false)
      dictation.receipts.put(receipt)
      TranscribeGate.current = hosting.host
      assertEquals(receipt, dictation.receipts.get(receipt.key))
      assertEquals(id, kit.call("assist_ask", ask).str("requestId"))
      assertEquals("true", kit.call("assist_cancel", """{"requestId":"$id"}""").str("cancelled"))
      assertTrue(hosting.host === first)
      assertNull(hosting.transcription)
      assertEquals(1, attempts)
      coVerify(exactly = 1) { executor.execute(any(), any()) }
    } finally {
      first.cancelAll()
      kit.close()
    }
  }

  @Test fun absentHostMustRetry() {
    val worker = worker(TranscribeWorker.Dependencies({ true }, { null }, { listOf(job()) }, { "Pampa Notes" }))
    assertEquals(ListenableWorker.Result.retry(), runBlocking { worker.doWork() })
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

  @Test fun networkWorkerRetriesIfStillOffline() {
    WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    val kit = TranscribeKit(app)
    try {
      val rows = listOf(job("waiting_network").copy(audioReleased = true, expiresAt = Long.MAX_VALUE))
      val deps = TranscribeWorker.Dependencies({ true }, { kit.tx }, { rows }, { "Pampa Notes" })
      val worker = TestListenableWorkerBuilder<TranscribeWorker>(app)
        .setTags(listOf("rete"))
        .setInputData(androidx.work.workDataOf("app" to NOTES, "lavoro" to PampaiTranscribeTemps.key(NOTES, rows.single().jobId)))
        .setWorkerFactory(object : WorkerFactory() {
          override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
            TranscribeWorker(appContext, workerParameters) { deps }
        }).build()
      assertEquals(ListenableWorker.Result.retry(), runBlocking { worker.doWork() })
    } finally { kit.close() }
  }

  @Test fun screenGapIsBoundedAndSkipsReboot() {
    val prefs = app.getSharedPreferences("intervalli", Context.MODE_PRIVATE)
    var elapsed = 0L
    var awake = 0L
    fun restart(boot: Int) = PampaiScreenTime(prefs, { true }, { elapsed }, { awake }, boot).millis()
    assertEquals(0L, restart(1))
    elapsed += 3_600_000
    awake += 60_000
    assertEquals(60_000L, restart(1))
    elapsed += 3_600_000
    awake += 3_600_000
    assertEquals(16 * 60_000L, restart(1))
    elapsed += 60_000
    awake += 60_000
    assertEquals(16 * 60_000L, restart(2))
    assertEquals(16 * 60_000L, restart(2))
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
    assertEquals(70 * 60_000L, screen.millis())
    now += 86_400_000 // nessun osservatore vivo durante la notte
    on = false
    val again = PampaiScreenTime(app.getSharedPreferences("prova-schermo-acceso", Context.MODE_PRIVATE), { on }, { now })
    assertEquals(70 * 60_000L, again.millis())
  }
}
