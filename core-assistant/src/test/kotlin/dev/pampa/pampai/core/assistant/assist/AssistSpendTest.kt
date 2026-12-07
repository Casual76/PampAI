package dev.pampa.pampai.core.assistant.assist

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
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeAttemptBounds
import dev.pampa.pampai.core.assistant.runtime.RuntimeAttemptPolicy
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · La spesa delle domande delle app passa dallo **stesso** `RuntimeBudgetCoordinator` della chat, con la
 * riserva prima del trasporto (§ B.3): il ciclo di vita vero dell'engine, un fornitore OpenAI-compatibile vero e un
 * server HTTP locale finto. Nessuna rete esterna, nessuna chiave vera.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistSpendTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val server = TinyHttpServer()
  private val calls = AtomicInteger()
  private val coordinator = RuntimeBudgetCoordinator(BudgetLedger(db), db)

  @After fun close() {
    scope.cancel()
    server.close()
    db.close()
  }

  private fun provider(base: String = server.base, provider: ProviderId = ProviderId.GROQ) = object : OpenAiCompatProvider(AiHttp("fixture"), base, "chiave-di-prova") {
    override val id = provider
    override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
    override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
  }

  private val ready get() = ReadyProvider(provider(), "modello-esatto", "modello-esatto", "modello-esatto")

  private fun kit() = ExecutorKit(context, db, scope, providers = { listOf(ready) }, budgets = coordinator)

  private val streamOk =
    "data: {\"choices\":[{\"delta\":{\"content\":\"Risposta breve di prova.\"},\"finish_reason\":null}]}\n\n" +
      "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":4,\"total_tokens\":11}}\n\n" +
      "data: [DONE]\n\n"

  private val jsonOk =
    "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Risposta breve di prova.\"},\"finish_reason\":\"stop\"}]," +
      "\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":4,\"total_tokens\":11}}"

  /** Risponde nel formato chiesto: a flusso alle domande delle app, in un pezzo solo al `complete` della chat. */
  private fun answerOk() = server.handle("/chat/completions") { req, r ->
    calls.incrementAndGet()
    if (Regex("\"stream\"\\s*:\\s*true").containsMatchIn(String(req.body, Charsets.UTF_8))) {
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
      r.write(streamOk)
    } else {
      r.reply(200, jsonOk)
    }
  }

  /**
   * Un tetto globale di [requests] richieste. I gettoni non sono il limite: ogni richiesta riserva al piu' 10.000 + 10.000
   * gettoni (i suoi limiti), e il tetto ne tiene 1.000.000.
   */
  private suspend fun cap(requests: Long) {
    coordinator.configure(BudgetCap("global", false, 0, Long.MAX_VALUE, requests, 1_000_000, null))
    coordinator.configureBounds(RuntimeAttemptPolicy { RuntimeAttemptBounds(10_000, 10_000) })
  }

  private suspend fun code(block: suspend () -> Unit): String? = try {
    block()
    null
  } catch (e: AiAssistException) {
    e.error.code
  }

  private fun call() = assistCall(tools = AiAssistRequest.ToolsNone)

  @Test
  fun reservesBeforeTransport() = runBlocking {
    answerOk()
    cap(requests = 1)
    val kit = kit()
    assertEquals(null, code { kit.executor.execute(call(), RecordingSink()) })
    assertEquals("il tetto ferma prima del socket", AiAssistError.LimitReached, code { kit.executor.execute(call(), RecordingSink()) })
    assertEquals(1, calls.get())
    val rows = db.durable().attempts(0, Long.MAX_VALUE)
    assertEquals(1, rows.size)
    assertTrue("la spesa della domanda e' riservata e saldata", rows.single().chargedTokens != null)
  }

  @Test
  fun sharedCapHoldsChatPlusTwoApps() = runBlocking {
    answerOk()
    cap(requests = 2)
    val kit = kit()
    val chat = async(Dispatchers.Default) {
      try {
        coordinator.foreground(null) { provider().complete(ChatRequest("modello-esatto", listOf(Message.User("domanda della chat")), maxOutputTokens = 40)) }
        "ok"
      } catch (e: Exception) {
        if (e is ProviderAdmissionDenied) AiAssistError.LimitReached else throw e
      }
    }
    val apps = (1..2).map { async(Dispatchers.Default) { code { kit.executor.execute(call(), RecordingSink()) } ?: "ok" } }
    val outcomes = (apps + chat).awaitAll()
    assertEquals(outcomes.toString(), 2, outcomes.count { it == "ok" })
    assertEquals(outcomes.toString(), 1, outcomes.count { it == AiAssistError.LimitReached })
    assertEquals("esattamente due chiamate vere con un tetto di due", 2, calls.get())
  }

  @Test
  fun http429IsLimitReached() = runBlocking {
    server.handle("/chat/completions") { _, r ->
      calls.incrementAndGet()
      r.reply(429, "{\"error\":{\"message\":\"rate limit\"}}", mapOf("Retry-After" to "30"))
    }
    val kit = kit()
    assertEquals(AiAssistError.LimitReached, code { kit.executor.execute(call(), RecordingSink()) })
    assertEquals("nessuna attesa ne' riprova", 1, calls.get())
    // Il raffreddamento vale anche per la domanda dopo: si ferma prima del socket.
    assertEquals(AiAssistError.LimitReached, code { kit.executor.execute(call(), RecordingSink()) })
    assertEquals(1, calls.get())
  }

  @Test
  fun cancelKeepsUncertainSpend() = runBlocking {
    val hold = CountDownLatch(1)
    server.handle("/chat/completions") { _, r ->
      calls.incrementAndGet()
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
      r.write("data: {\"choices\":[{\"delta\":{\"content\":\"Un pezzo di risposta\"},\"finish_reason\":null}]}\n\n")
      hold.await(20, TimeUnit.SECONDS)
    }
    cap(requests = 5)
    val kit = kit()
    val job = launch(Dispatchers.Default) { kit.executor.execute(call(), RecordingSink()) }
    withTimeout(15_000) { while (calls.get() == 0) yield() }
    kotlinx.coroutines.delay(300)
    withTimeout(10_000) { job.cancelAndJoin() }
    hold.countDown()
    assertTrue(job.isCancelled)
    assertEquals("annullare non fa ripartire niente", 1, calls.get())
    val row = db.durable().attempts(0, Long.MAX_VALUE).single()
    assertEquals("la spesa interrotta resta contata come incerta", "UNCERTAIN", row.state)
  }

  @Test
  fun deniedAdmissionIsNotCancellation() = runBlocking {
    answerOk()
    cap(requests = 0)
    val kit = kit()
    try {
      kit.executor.execute(call(), RecordingSink())
      fail("il tetto a zero ferma la domanda")
    } catch (e: AiAssistException) {
      assertEquals(AiAssistError.LimitReached, e.error.code)
    }
    assertEquals(0, calls.get())
  }

  /**
   * C6: un 200 a flusso che si chiude subito, senza `[DONE]`, senza testo e senza consumi, ha una spesa incerta: la
   * risposta vuota non fa ripartire una seconda chiamata HTTP.
   */
  @Test
  fun empty200StreamIsNotRetried() = runBlocking {
    server.handle("/chat/completions") { _, r ->
      calls.incrementAndGet()
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
    }
    val kit = kit()
    assertEquals(AiAssistError.Failed, code { kit.executor.execute(call(), RecordingSink()) })
    assertEquals("esattamente una richiesta HTTP", 1, calls.get())
  }

  /** C2: un 429 sul primo fornitore verificato passa al secondo (spesa certamente nulla), una chiamata ciascuno. */
  @Test
  fun http429FailsOverToSecond() = runBlocking {
    val firstCalls = AtomicInteger()
    server.handle("/primo/chat/completions") { _, r ->
      firstCalls.incrementAndGet()
      r.reply(429, "{\"error\":{\"message\":\"rate limit\"}}", mapOf("Retry-After" to "30"))
    }
    server.handle("/secondo/chat/completions") { _, r ->
      calls.incrementAndGet()
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
      r.write(streamOk)
    }
    val first = ReadyProvider(provider("${server.base}/primo", ProviderId.GROQ), "modello-esatto", "modello-esatto", "modello-esatto")
    val second = ReadyProvider(provider("${server.base}/secondo", ProviderId.GEMINI), "modello-esatto", "modello-esatto", "modello-esatto")
    val kit = ExecutorKit(context, db, scope, providers = { listOf(first, second) }, budgets = coordinator)
    val sink = RecordingSink()
    assertEquals(null, code { kit.executor.execute(call(), sink) })
    assertEquals("Risposta breve di prova.", sink.text)
    assertEquals(1, firstCalls.get())
    assertEquals(1, calls.get())
  }
}
