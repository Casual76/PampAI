package dev.pampa.pampai.core.assistant.usage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.pampa.pampai.core.assistant.assist.CALLER
import dev.pampa.pampai.core.assistant.assist.ExecutorKit
import dev.pampa.pampai.core.assistant.assist.RecordingSink
import dev.pampa.pampai.core.assistant.assist.assistCall
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · Consumi per app (`callerApp` in `usage_events`, niente testo, niente scritture con `history = none`)
 * e tetto di spesa AI-06 (avviso all'80% e blocco duro al 100% prima del trasporto per chat e app esterne).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpendCapTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val server = TinyHttpServer()
  private val calls = AtomicInteger()
  private val settings = PampaiSettingsStore(context)
  private val coordinator = RuntimeBudgetCoordinator(BudgetLedger(db), db)
  private val spendCap = SpendCapCoordinator(settings, coordinator, { db.durable() })

  @After fun close() {
    runBlocking { runCatching { spendCap.setDailyRequestCap(null) } }
    scope.cancel()
    server.close()
    db.close()
  }

  private fun provider() = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova") {
    override val id = ProviderId.GROQ
    override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
    override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
  }

  private val ready get() = ReadyProvider(provider(), "modello-esatto", "modello-esatto", "modello-esatto")

  private val streamOk =
    "data: {\"choices\":[{\"delta\":{\"content\":\"Risposta breve di prova.\"},\"finish_reason\":null}]}\n\n" +
      "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}\n\n" +
      "data: [DONE]\n\n"

  private val jsonOk =
    "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Risposta breve di prova.\"},\"finish_reason\":\"stop\"}]," +
      "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}"

  private fun answerOk() = server.handle("/chat/completions") { req, r ->
    calls.incrementAndGet()
    if (Regex("\"stream\"\\s*:\\s*true").containsMatchIn(String(req.body, Charsets.UTF_8))) {
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
      r.write(streamOk)
    } else {
      r.reply(200, jsonOk)
    }
  }

  private fun kit() = ExecutorKit(context, db, scope, providers = { listOf(ready) }, budgets = coordinator)

  private suspend fun chatCall() {
    coordinator.foreground(null) {
      provider().complete(ChatRequest("modello-esatto", listOf(Message.User("domanda chat")), maxOutputTokens = 40))
    }
  }

  @Test
  fun assistWritesCallerAppToUsageEvents() = runBlocking {
    answerOk()
    val kit = kit()
    val secretQuestion = "SENTINELLA-USAGE-DOMANDA-4A2"
    kit.executor.execute(assistCall(text = secretQuestion, tools = AiAssistRequest.ToolsNone), RecordingSink())
    // Attende la scrittura asincrona di AssistUsage.
    val deadline = System.currentTimeMillis() + 3_000L
    val usageRepo = UsageRepository(db.usageEvents())
    var rows = usageRepo.observeSince(0L).first()
    while (rows.isEmpty() && System.currentTimeMillis() < deadline) {
      delay(20)
      rows = usageRepo.observeSince(0L).first()
    }
    assertEquals(1, rows.size)
    assertEquals(CALLER, rows.single().callerApp)
    assertFalse("nessun testo utente nei consumi", rows.single().toString().contains(secretQuestion))

    // Con history = none non scrive niente in usage_events.
    kit.executor.execute(
      assistCall(text = "Effimera", tools = AiAssistRequest.ToolsNone, history = AiAssistRequest.HistoryNone),
      RecordingSink(),
    )
    delay(150)
    val afterNone = usageRepo.observeSince(0L).first()
    assertEquals("history = none non aggiunge righe a usage_events", 1, afterNone.size)
  }

  @Test fun twoChatsCompeteForTheLastRequest() = runBlocking {
    answerOk()
    spendCap.setDailyRequestCap(1)
    val results = List(2) { async(Dispatchers.IO) { runCatching { chatCall() } } }.awaitAll()
    assertEquals(1, results.count { it.isSuccess })
    assertTrue(results.single { it.isFailure }.exceptionOrNull() is dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied)
    assertEquals(1, calls.get())
    assertEquals(SpendCapStatus.Blocked100(1, 1), spendCap.currentStatus())
  }

  @Test
  fun capWarnsAt80Percent() = runBlocking {
    answerOk()
    spendCap.setDailyRequestCap(5)
    assertEquals(SpendCapStatus.Ok(0, 5, 0), spendCap.currentStatus())

    repeat(3) { chatCall() }
    assertEquals(SpendCapStatus.Ok(3, 5, 60), spendCap.currentStatus())

    chatCall()
    assertEquals(SpendCapStatus.Warning80(4, 5, 80), spendCap.currentStatus())
    assertEquals(SpendCapStatus.Warning80(4, 5, 80), spendCap.observeStatus().first())
  }

  @Test
  fun capBlocksAt100PercentBeforeNetwork() = runBlocking {
    answerOk()
    spendCap.setDailyRequestCap(2)
    val kit = kit()

    // 1 dalla chat + 1 da un'app esterna = 2/2 (100%).
    chatCall()
    kit.executor.execute(assistCall(tools = AiAssistRequest.ToolsNone), RecordingSink())
    assertEquals(2, calls.get())
    assertEquals(SpendCapStatus.Blocked100(2, 2), spendCap.currentStatus())

    // Chat bloccata prima della rete.
    try {
      chatCall()
      fail("la chat deve essere fermata al 100%")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("CAP_EXCEEDED", e.reason)
    }
    assertEquals("zero chiamate HTTP extra dalla chat", 2, calls.get())

    // App esterna bloccata prima della rete con LimitReached.
    try {
      kit.executor.execute(assistCall(tools = AiAssistRequest.ToolsNone), RecordingSink())
      fail("l'app esterna deve essere fermata al 100%")
    } catch (e: AiAssistException) {
      assertEquals(AiAssistError.LimitReached, e.error.code)
    }
    assertEquals("zero chiamate HTTP extra dall'app esterna", 2, calls.get())

    // Togliere il tetto riapre le chiamate.
    spendCap.setDailyRequestCap(null)
    assertEquals(SpendCapStatus.None, spendCap.currentStatus())
    chatCall()
    assertEquals(3, calls.get())
  }
}
