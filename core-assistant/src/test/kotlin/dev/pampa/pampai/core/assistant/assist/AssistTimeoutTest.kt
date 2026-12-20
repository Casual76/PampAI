package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.pampa.pampai.core.assistant.assist.AssistHostTest.Gate
import dev.pampa.pampai.core.assistant.assist.AssistTimeout.Step
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tempi brevi solo nelle richieste del banco. Guardie, esecutore, orchestratore e archivio sono quelli veri. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistTimeoutTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val tick = AtomicLong(100)
  private val reads = AtomicInteger()
  private val upserts = AtomicInteger()
  @Volatile private var rejectWrite = false
  private val dao = object : AssistHistoryDao by db.assistHistory() {
    override suspend fun upsert(entity: AssistHistoryEntity) {
      upserts.incrementAndGet()
      check(!rejectWrite) { entity.question }
      db.assistHistory().upsert(entity)
    }
  }
  private val history = AssistHistoryStore({ dao }, Dispatchers.IO, {}, 16, elapsedMillis = {
    reads.incrementAndGet()
    tick.get().also { check(it >= 0) }
  })
  private val model = FakeModel()
  @Volatile private var holdPreparation = false
  private val kit = ExecutorKit(context, db, scope, model = model, providers = {
    if (holdPreparation) awaitCancellation()
    listOf(model.ready)
  })
  private val host = PampaiAssistHosting.build(
    context, kit.executor, history, { ReadyState(true) }, devBuild = true, texts = AiAssistTextChats(AssistChatStore({ db })),
  )
  private lateinit var provider: Gate

  @Before fun mount() {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    Gate.current = host
    provider = Robolectric.buildContentProvider(Gate::class.java).create(ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.tempi"
      name = Gate::class.java.name
      packageName = context.packageName
      exported = true
    }).get()
  }

  @After fun close() {
    host.cancelAll()
    Gate.current = null
    scope.cancel()
    db.close()
  }

  private fun call(method: String, json: String) = Json.parseToJsonElement(
    provider.call(method, null, Bundle().apply { putString("json", json) }).getString("json")!!,
  ).jsonObject

  private fun ask(ms: Int = 2_000, tools: String = "none"): String {
    val result = call(Wire.METHOD_ASK,
      """{"protocol":3,"task":{"kind":"answer","text":"sentinella-domanda"},"tools":"$tools","lang":"it","timeoutMillis":$ms}""")
    return result.getValue("requestId").jsonPrimitive.content
  }

  private suspend fun saved(id: String): AssistHistoryItem = withTimeout(10_000) {
    history.observeAll().first { rows -> rows.any { it.requestId == id } }
    history.flush()
    history.observeItems().first().single { it.entry.requestId == id }
  }

  @Test fun preparationBeforeAnyModelCall() = runBlocking {
    holdPreparation = true
    val item = saved(ask())
    assertEquals(Step.PREPARING, item.timeout?.step)
    assertTrue(model.requests.isEmpty())
    assertEquals(0, model.completes.get())
  }

  @Test fun finishWithoutDataDoesNotClaimModelStartedReplying() = runBlocking {
    val reachedEnd = CompletableDeferred<Unit>()
    kit.model.stream = { listOf(FakeModel.finish()) }
    kit.model.afterStream = {
      tick.set(1_100)
      reachedEnd.complete(Unit)
      awaitCancellation()
    }
    val item = saved(ask())
    assertTrue(reachedEnd.isCompleted)
    assertEquals(AiAssistError.Timeout, item.entry.outcome)
    assertEquals(AssistTimeout(Step.WAITING, 1_000), item.timeout)
    assertEquals(1, kit.model.requests.size)
    assertEquals(0, kit.model.completes.get())
  }

  @Test fun thoughtsAloneAreReasoning() = runBlocking {
    kit.model.stream = { listOf(ChatDelta.Thinking("sentinella-pensiero", summary = true)) }
    kit.model.afterStream = {
      tick.set(1_100)
      awaitCancellation()
    }
    val item = saved(ask())
    assertEquals(AiAssistError.Timeout, item.entry.outcome)
    assertEquals(AssistTimeout(Step.REASONING, 1_000), item.timeout)
    assertFalse("i pensieri non si salvano", item.toString().contains("sentinella-pensiero"))
    assertEquals("", item.entry.answer)
    assertTrue(history.diagnostics.value.isEmpty())
  }

  /** Solo pensieri e poi la fine: non e' una risposta, e non parte una seconda chiamata a pagamento. */
  @Test fun thoughtsThenEndIsNotAnAnswer() = runBlocking {
    kit.model.stream = { listOf(ChatDelta.Thinking("sentinella-pensiero"), FakeModel.finish()) }
    val item = saved(ask(10_000))
    assertEquals(AiAssistError.Failed, item.entry.outcome)
    assertFalse(item.toString().contains("sentinella-pensiero"))
    assertEquals("", item.entry.answer)
    assertEquals(1, kit.model.requests.size)
    assertEquals(0, kit.model.completes.get())
    assertTrue(history.diagnostics.value.isEmpty())
  }

  @Test fun overlappingSilentAndPartial() = runBlocking {
    val entered = CompletableDeferred<Unit>()
    val count = AtomicInteger()
    kit.model.onStream = {
      if (count.incrementAndGet() == 1) {
        tick.set(500)
        entered.complete(Unit)
        awaitCancellation()
      }
    }
    kit.model.stream = { listOf(FakeModel.text("sentinella-risposta")) }
    kit.model.afterStream = {
      tick.set(1_800)
      awaitCancellation()
    }
    val silent = ask(4_000)
    withTimeout(3_500) { entered.await() }
    val partial = ask(1_500)
    val receiving = saved(partial)
    val waiting = saved(silent)
    assertEquals(AiAssistError.Timeout, receiving.entry.outcome)
    assertEquals(AiAssistError.Timeout, waiting.entry.outcome)
    assertEquals(AssistTimeout(Step.RECEIVING, 1_300), receiving.timeout)
    assertEquals(AssistTimeout(Step.WAITING, 1_700), waiting.timeout)
    assertEquals(2, kit.model.requests.size)
    assertEquals(0, kit.model.completes.get())
    assertTrue(history.diagnostics.value.isEmpty())
    assertFalse(receiving.timeout.toString().contains("sentinella"))
    assertEquals(2, db.assistHistory().count())
    assertEquals(2, upserts.get())
    val reopened = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    assertTrue(reopened.observeItems().first().all { it.timeout == null })
    history.delete(silent)
    assertNull(history.timings.forEntry(waiting.entry))
    assertEquals(receiving, history.observeItems().first().single())
    history.deleteApp(CALLER)
    assertTrue(history.observeItems().first().isEmpty())
    assertNull(history.timings.forEntry(receiving.entry))
  }

  @Test fun slowToolAndNextModelCall() = runBlocking {
    kit.model.stream = FakeModel.callThenAnswer(CALLER_READ, "mai attesa")
    val stopped = CompletableDeferred<Unit>()
    kit.apps.callerBridge.beforeReply = {
      tick.set(950)
      try { awaitCancellation() } finally { stopped.complete(Unit) }
    }
    val slow = saved(ask(tools = "caller"))
    assertEquals(AssistTimeout(Step.TOOL_STARTED, 850), slow.timeout)
    withTimeout(5_000) { stopped.await() }
    assertEquals(1, kit.model.requests.size)
    assertEquals(1, kit.apps.callerBridge.runs.size)

    kit.apps.callerBridge.beforeReply = {}
    kit.model.stream = FakeModel.callThenAnswer(CALLER_READ, "mai attesa")
    kit.model.onStream = {
      if (kit.model.requests.size == 3) {
        tick.set(2_000)
        awaitCancellation()
      }
    }
    val next = saved(ask(tools = "caller"))
    assertEquals(AssistTimeout(Step.WAITING_AFTER_TOOL, 1_050), next.timeout)
    assertEquals(3, kit.model.requests.size)
    assertEquals(2, kit.apps.callerBridge.runs.size)
    assertEquals(0, kit.model.completes.get())
    history.clear()
    assertNull(history.timings.forEntry(next.entry))
  }

  @Test fun doneFailureCancelAndClockFailure() = runBlocking {
    val success = saved(ask(10_000))
    assertEquals(AiAssistHistoryEntry.OutcomeDone, success.entry.outcome)
    assertNull(success.timeout)
    kit.model.failAfter = { AiError.Network("sentinella-errore") }
    val error = saved(ask(10_000))
    assertEquals(AiAssistError.Failed, error.entry.outcome)
    assertNull(error.timeout)
    kit.model.failAfter = null
    val entered = CompletableDeferred<Unit>()
    kit.model.onStream = { entered.complete(Unit); awaitCancellation() }
    val cancel = ask(10_000)
    withTimeout(5_000) { entered.await() }
    call("assist_cancel", """{"requestId":"$cancel"}""")
    val cancelled = saved(cancel)
    assertEquals(AiAssistError.Cancelled, cancelled.entry.outcome)
    assertNull(cancelled.timeout)
    // Un secondo record tardivo non trova più una misura, nemmeno se dichiara timeout.
    listOf(success, error, cancelled).forEach {
      assertNull(history.timings.finish(it.entry.copy(outcome = AiAssistError.Timeout)))
    }
    tick.set(-1)
    kit.model.onStream = {}
    val clockFailed = saved(ask(10_000))
    assertEquals(AiAssistHistoryEntry.OutcomeDone, clockFailed.entry.outcome)
    assertEquals(success.entry.answer, clockFailed.entry.answer)
    assertNull(clockFailed.timeout)
    assertEquals(4, kit.model.requests.size)
    assertEquals(0, kit.model.completes.get())
    assertTrue(history.diagnostics.value.isEmpty())
  }

  @Test fun noHistoryNoMeasurement() = runBlocking {
    val stopped = CompletableDeferred<Unit>()
    kit.model.onStream = {
      try { awaitCancellation() } finally { stopped.complete(Unit) }
    }
    val result = call(Wire.METHOD_ASK,
      """{"protocol":5,"history":"none","task":{"kind":"answer","input":"sentinella-effimera"},"tools":"none","lang":"it","timeoutMillis":2000}""")
    assertTrue("richiesta accettata", "requestId" in result)
    withTimeout(6_000) { stopped.await() }
    assertEquals(1, kit.model.requests.size)
    assertEquals(0, kit.model.completes.get())
    assertEquals(0, reads.get())
    assertEquals(0, upserts.get())
    assertTrue(history.all().isEmpty())
    assertTrue(history.diagnostics.value.isEmpty())
  }

  @Test fun unsavedTimeoutOnlyHasArchiveWarning() = runBlocking {
    rejectWrite = true
    kit.model.onStream = { awaitCancellation() }
    val id = ask()
    val warning = withTimeout(6_000) { history.diagnostics.first { it.isNotEmpty() }.single() }
    assertTrue(warning.contains("voce non salvata"))
    assertFalse(warning.contains("sentinella"))
    assertEquals(1, upserts.get())
    history.flush()
    assertTrue(history.observeItems().first().isEmpty())
    assertEquals(0, history.timings.changes.value)
    rejectWrite = false
    history.record(AiAssistHistoryEntry(id, CALLER, CALLER_LABEL, 10, "answer", null, "Prova", 5,
      null, "", emptyList(), AiAssistError.Timeout))
    assertNull(saved(id).timeout)
  }

  @Test fun rejectedArgumentsDoNotStartTool() = runBlocking {
    kit.model.stream = {
      if (kit.model.requests.size > 1) awaitCancellation()
      // R38 intercetta _raw stringa prima di prepare. Con un booleano è il validatore
      // di strictToolExecution a fermare la chiamata. Nessuna delle due deve risultare avviata.
      val unreadable = ChatDelta.ToolCallPart(0, "c-1", CALLER_READ, """{"_raw":"non valido"}""")
      val invalid = ChatDelta.ToolCallPart(1, "c-2", CALLER_READ, """{"_raw":true}""")
      listOf(unreadable, invalid, FakeModel.toolCall(CALLER_READ).last())
    }
    val item = saved(ask(tools = "caller"))
    assertEquals(2, kit.model.requests.size)
    assertTrue(kit.model.sent(1).contains("lo strumento non è partito"))
    assertTrue(kit.model.sent(1).contains("malformed JSON arguments"))
    assertTrue(kit.apps.callerBridge.runs.isEmpty())
    assertEquals(Step.WAITING, item.timeout?.step)
  }

  @Test fun revokingConsentHidesMeasureKeepsRow() = runBlocking {
    val coordinator = AssistRevocationCoordinator({ host }, history, mockk<MemoryRepository>(), {})
    kit.model.onStream = { awaitCancellation() }
    val item = saved(ask())
    assertEquals(Step.WAITING, item.timeout?.step)
    coordinator.changeAppConsent(CALLER, AiAssistConsentState.Denied)
    assertEquals(item.copy(timeout = null), history.observeItems().first().single())
    coordinator.changeAppConsent(CALLER, AiAssistConsentState.Allowed)
    assertNull(history.observeItems().first().single().timeout)
  }
}
