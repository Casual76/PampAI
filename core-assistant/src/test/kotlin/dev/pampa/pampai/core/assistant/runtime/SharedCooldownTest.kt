package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.*
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La prima chat riceve un 429 fra il primo giro e il risultato dello strumento della seconda. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SharedCooldownTest {
  private fun ready(server: TinyHttpServer, service: ProviderId): ReadyProvider {
    val provider = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova") {
      override val id = service
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
    }
    return ReadyProvider(provider, "prova:free", null, "prova:free")
  }

  @Test fun secondRoundGetsRemainingWait() = exercise(failover = false)

  @Test fun secondRoundUsesBackupService() = exercise(failover = true)

  private fun exercise(failover: Boolean) = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val firstRound = CompletableDeferred<Unit>()
    val resume = CountDownLatch(1)
    val requests = AtomicInteger()
    val otherCalls = AtomicInteger()
    val backup = AtomicInteger()
    try {
      TinyHttpServer().use { primary -> TinyHttpServer().use { other ->
        primary.handle("/chat/completions") { request, response ->
          if (!String(request.body).contains("\"stream\":true")) {
            otherCalls.incrementAndGet()
            response.reply(200, """{"choices":[{"message":{"role":"assistant","content":"{\"gruppi\":[]}"},"finish_reason":"stop"}]}""")
            return@handle
          }
          if (requests.incrementAndGet() == 1) {
            firstRound.complete(Unit)
            check(resume.await(20, TimeUnit.SECONDS))
            response.begin(200, mapOf("Content-Type" to "text/event-stream"))
            response.write("data: "+"""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"batteria","arguments":"{}"}}]},"finish_reason":null}]}"""+
              "\n\ndata: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}\n\ndata: [DONE]\n\n")
          } else response.reply(429, "{}", mapOf("Retry-After" to "120"))
        }
        other.handle("/chat/completions") { _, response ->
          backup.incrementAndGet()
          response.begin(200, mapOf("Content-Type" to "text/event-stream"))
          response.write("data: {\"choices\":[{\"delta\":{\"content\":\"Risposta di riserva.\"},\"finish_reason\":null}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
        }
        val h = HistoryHarness(context, db, scope, transports = listOf(
          ready(primary, ProviderId.GROQ), ready(other, ProviderId.OPENROUTER)))
        h.pampai = h.pampai.copy(failoverEnabled = failover)
        val a = h.newChat()
        val b = h.newChat()
        val second = async(Dispatchers.IO) {
          h.engine.execute(AssistantRequest(b, "quanta batteria mi resta?", AskMode.TEXT), b)
        }
        withTimeout(15_000) { firstRound.await() }
        val first = async(Dispatchers.IO) {
          h.engine.execute(AssistantRequest(a, "domanda di prova", AskMode.TEXT,
            override = ProviderOverride(ProviderId.GROQ, null)), a)
        }
        val limited = try {
          first.await().also { assertFalse(second.isCompleted) }
        } finally {
          resume.countDown()
        }
        val result = second.await()
        h.settle()
        val attempts = db.durable().attempts(0, Long.MAX_VALUE)
        val errors = org.robolectric.shadows.ShadowLog.getLogs().mapNotNull { it.throwable }.map { it.toString() }
        assertEquals("richieste $requests, tentativi $attempts, errori $errors", FailureKind.RATE_LIMITED, limited.failure)
        if (failover) {
          assertEquals("esito $result, errori $errors", "Risposta di riserva.", result.answer)
          assertEquals(1, backup.get())
        } else {
          assertEquals(FailureKind.RATE_LIMITED, result.failure)
          assertTrue(result.retryAfterSec in 100..120)
          assertEquals(0, backup.get())
        }
        assertEquals(2, requests.get())
        assertEquals(2, attempts.map { it.executionId }.distinct().size)
        assertEquals(2 + backup.get() + otherCalls.get(), attempts.size)
      } }
    } finally {
      resume.countDown()
      scope.cancel()
      db.close()
    }
  }
}
