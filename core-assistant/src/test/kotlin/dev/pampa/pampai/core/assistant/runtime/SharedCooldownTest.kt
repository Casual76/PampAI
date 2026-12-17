package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.*
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.USER_DAILY_CAP_ID
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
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

  @Test fun secondRoundWaitsThenRetries() = exercise(failover = false, remaining = 1)

  /** F12.pampai.27a (C7): un'attesa assurda chiesta dal servizio non ferma le chat per sempre. Le altre non cambiano. */
  @Test fun chatWaitLastsOneDayAtMost() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val now = System.currentTimeMillis()
    val day = 24 * 3_600_000L
    try {
      for ((asked, expected) in listOf("120" to 120_000L, "86400" to day, "86401" to day, "999999999999" to day)) {
        TinyHttpServer().use { server ->
          server.handle("/chat/completions") { _, response -> response.reply(429, "{}", mapOf("Retry-After" to asked)) }
          val ledger = BudgetLedger(db)
          val client = ready(server, ProviderId.GROQ).provider
          val request = ChatRequest("prova:free", listOf(Message.User("prova")), maxOutputTokens = 40)
          db.openHelper.writableDatabase.execSQL("DELETE FROM aria_cooldowns")
          assertTrue(runCatching { RuntimeBudgetCoordinator(ledger, db) { now }.foreground(null) { client.complete(request) } }.isFailure)
          assertEquals(asked, now + expected, db.durable().cooldown("GROQ/configured-account")!!.eligibleAt)
        }
      }
    } finally { db.close() }
  }

  /** La dettatura scrive l'attesa sulla chiave delle chat: vale lo stesso massimo. */
  @Test fun dictationWaitLastsOneDayAtMost() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val now = System.currentTimeMillis()
    val day = 24 * 3_600_000L
    try {
      for ((asked, expected) in listOf(120.0 to 120_000L, 86_400.0 to day, 86_401.0 to day, 1e15 to day)) {
        val ledger = BudgetLedger(db)
        db.openHelper.writableDatabase.execSQL("DELETE FROM aria_cooldowns")
        val error = runCatching {
          RuntimeBudgetCoordinator(ledger, db) { now }.foregroundSpeech(ProviderId.GROQ, "voce-di-prova") { dispatched ->
            dispatched()
            throw AiError.RateLimited(asked, RateLimitInfo.EMPTY, message = "limite finto", httpCode = 429)
          }
        }.exceptionOrNull()
        assertTrue(error is AiError.RateLimited)
        assertEquals("$asked", now + expected, db.durable().cooldown("GROQ/configured-account")!!.eligibleAt)
      }
    } finally { db.close() }
  }

  /** R2: un'attesa scritta con l'orologio avanti, o da una versione di prima, si accorcia quando si legge e da li' scorre. */
  @Test fun farWaitIsReadAsOneDay() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val day = 24 * 3_600_000L
    try {
      TinyHttpServer().use { server ->
        server.handle("/chat/completions") { _, response ->
          response.reply(200, """{"choices":[{"message":{"role":"assistant","content":"ciao"},"finish_reason":"stop"}]}""")
        }
        val client = ready(server, ProviderId.GROQ).provider
        val request = ChatRequest("prova:free", listOf(Message.User("prova")), maxOutputTokens = 40)
        val clock = AtomicLong(System.currentTimeMillis())
        val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db, clock::get)
        val ways = listOf<Pair<String, suspend () -> Any?>>(
          "chat" to { budgets.foreground(null) { client.complete(request) } },
          "dettatura" to { budgets.foregroundSpeech(ProviderId.GROQ, "voce-di-prova") { dispatched -> dispatched(); "testo" } },
        )
        for ((name, ask) in ways) {
          BudgetLedger(db).cooldown("GROQ/configured-account", clock.get() + 365 * day, "OBSERVED_RETRY_ELIGIBILITY")
          val denied = runCatching { ask() }.exceptionOrNull() as ProviderAdmissionDenied
          assertEquals(name, "COOLDOWN", denied.reason)
          if (name == "chat") assertEquals(86_400.0, (denied.cause as AiError.RateLimited).retryAfterSec!!, 0.0)
          clock.addAndGet(day)
          assertNotNull(name, ask())
        }
      }
    } finally { db.close() }
  }

  /** La pulizia finale non prende mai il posto di quello che e' successo: ne' di una risposta, ne' di un annullamento, ne' di un errore. */
  @Test fun failedCleanupKeepsChatOutcome() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
      db.openHelper.writableDatabase.execSQL(
        "CREATE TRIGGER guasto BEFORE DELETE ON aria_foreground BEGIN SELECT RAISE(ABORT, 'guasto finto'); END")
      assertEquals("risposta", budgets.foreground(null) { "risposta" })

      val started = CompletableDeferred<Unit>()
      var seen: Throwable? = null
      val job = launch(Dispatchers.IO) {
        try { budgets.foreground(null) { started.complete(Unit); awaitCancellation() } } catch (t: Throwable) { seen = t; throw t }
      }
      started.await()
      job.cancelAndJoin()
      assertTrue("$seen", job.isCancelled && seen is CancellationException)

      assertEquals("errore vero", runCatching { budgets.foreground(null) { error("errore vero") } }.exceptionOrNull()?.message)
    } finally { db.close() }
  }

  @Test fun imageHelperInheritsChatLimitOnly() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val clock = AtomicLong(System.currentTimeMillis())
    val calls = AtomicInteger()
    try {
      TinyHttpServer().use { server ->
        server.handle("/chat/completions") { _, response ->
          calls.incrementAndGet()
          response.reply(429, "{}", mapOf("Retry-After" to "120"))
        }
        val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db, clock::get)
        val helper = ExactModel(ProviderId.GROQ, "prova:free")
        val client = ready(server, helper.provider).audited("prova", 2, -1, ModelPolicy(helper)) {}.provider
        val request = ChatRequest(helper.model, listOf(Message.User("prova")), maxOutputTokens = 40)
        val first = runCatching { budgets.foreground(null) { client.complete(request) } }.exceptionOrNull()
        assertTrue(first is dev.antigravity.fluidengine.ai.net.AiError.RateLimited)
        clock.addAndGet(45_000)
        suspend fun attempt(purpose: String) = runCatching {
          budgets.foreground(null, purpose) { budgets.helper(helper) { client.complete(request) } }
        }.exceptionOrNull()!!
        val preflight = attempt("preflight")
        assertTrue(preflight is ProviderAdmissionDenied)
        val error = attempt("chat")
        assertTrue(error is AssistantFailure)
        val failure = AssistantFailure.of(error)
        assertEquals(FailureKind.RATE_LIMITED, failure.kind)
        assertEquals(75, failure.retryAfterSec)
        assertEquals(ProviderId.GROQ, failure.provider)
        val usage = dev.pampa.pampai.core.assistant.usage.UsageRepository(db.usageEvents())
        listOf(first, preflight, failure).forEach {
          usage.recordVision(helper.provider, helper.model, null, 10, 2, it)
        }
        assertTrue(db.usageEvents().observeSince(0).first().single().rateLimited)
        assertEquals(1, calls.get())
        assertEquals(1, db.durable().attempts(0, Long.MAX_VALUE).size)
      }
    } finally { db.close() }
  }

  @Test fun threeResumeOnceWithinDailyCap() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val clock = AtomicLong(System.currentTimeMillis())
    val ledger = BudgetLedger(db)
    val calls = AtomicInteger()
    try {
      TinyHttpServer().use { server ->
        server.handle("/chat/completions") { _, response ->
          calls.incrementAndGet()
          response.begin(200, mapOf("Content-Type" to "text/event-stream"))
          response.write("data: {\"choices\":[{\"delta\":{\"content\":\"Riuscita.\"},\"finish_reason\":null}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
        }
        val h = HistoryHarness(context, db, scope, budgetClock = clock::get,
          transports = listOf(ready(server, ProviderId.GROQ)))
        ledger.configure(BudgetCap(USER_DAILY_CAP_ID, false, 0, Long.MAX_VALUE, 3, Long.MAX_VALUE, null))
        ledger.cooldown("GROQ/configured-account", clock.get() + 1_000, "429")
        val chats = List(3) { h.newChat() }
        val jobs = chats.map { id -> async(Dispatchers.IO) {
          h.engine.execute(AssistantRequest(id, "domanda $id", AskMode.TEXT), id)
        } }
        withTimeout(10_000) {
          while (h.published.filterIsInstance<AssistantState.WaitingRateLimit>().map { it.question }.toSet().size < 3 &&
            jobs.none { it.isCompleted }) delay(5)
        }
        assertEquals(0, calls.get())
        clock.addAndGet(1_000)
        val replies = jobs.awaitAll()
        h.settle()
        assertEquals(chats.toSet(), replies.map { it.conversationId }.toSet())
        assertEquals(chats.map { "domanda $it" }.toSet(),
          h.published.filterIsInstance<AssistantState.WaitingRateLimit>().map { it.question }.toSet())
        assertEquals(List(3) { "Riuscita." }, replies.map { it.answer })
        assertNull(h.ask(h.newChat(), "oltre il tetto").answer)
        h.settle()
        assertEquals(3, calls.get())
        val rows = db.durable().attempts(0, Long.MAX_VALUE)
        assertEquals(3, rows.map { it.executionId }.distinct().size)
        assertEquals(3L, rows.sumOf { it.chargedRequests })
      }
    } finally {
      scope.cancel()
      db.close()
    }
  }

  @Test fun titleSkipsServiceCoolingDown() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val ledger = BudgetLedger(db)
    try {
      TinyHttpServer().use { primary -> TinyHttpServer().use { other ->
        primary.handle("/chat/completions") { request, response ->
          if (String(request.body).contains("\"stream\":true")) {
            runBlocking { ledger.cooldown("GROQ/configured-account", System.currentTimeMillis() + 120_000, "429") }
            response.begin(200, mapOf("Content-Type" to "text/event-stream"))
            response.write("data: {\"choices\":[{\"delta\":{\"content\":\"Riuscita.\"},\"finish_reason\":null}]}\n\n" +
              "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
          } else response.reply(200, """{"choices":[{"message":{"role":"assistant","content":"{\"gruppi\":[]}"},"finish_reason":"stop"}]}""")
        }
        other.handle("/chat/completions") { _, response ->
          response.reply(200, """{"choices":[{"message":{"role":"assistant","content":"Titolo di riserva"},"finish_reason":"stop"}]}""")
        }
        val h = HistoryHarness(context, db, scope, transports = listOf(
          ready(primary, ProviderId.GROQ), ready(other, ProviderId.OPENROUTER)))
        val result = h.ask(null, "Come funzionano le maree?")
        h.settle()
        assertEquals("Riuscita.", result.answer)
        assertEquals("Titolo di riserva", h.conversations.conversation(result.conversationId)?.title)
        assertEquals("OPENROUTER", db.durable().attempts(0, Long.MAX_VALUE).single { it.purpose == "title" }.provider)
      } }
    } finally { scope.cancel(); db.close() }
  }

  private fun exercise(failover: Boolean, remaining: Int = 75) = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val firstRound = CompletableDeferred<Unit>()
    val resume = CountDownLatch(1)
    val requests = AtomicInteger()
    val otherCalls = AtomicInteger()
    val backup = AtomicInteger()
    val clock = AtomicLong(System.currentTimeMillis())
    try {
      TinyHttpServer().use { primary -> TinyHttpServer().use { other ->
        primary.handle("/chat/completions") { request, response ->
          if (!String(request.body).contains("\"stream\":true")) {
            otherCalls.incrementAndGet()
            response.reply(200, """{"choices":[{"message":{"role":"assistant","content":"{\"gruppi\":[]}"},"finish_reason":"stop"}]}""")
            return@handle
          }
          val round = requests.incrementAndGet()
          if (round == 1) {
            firstRound.complete(Unit)
            check(resume.await(20, TimeUnit.SECONDS))
            response.begin(200, mapOf("Content-Type" to "text/event-stream"))
            response.write("data: "+"""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"batteria","arguments":"{}"}}]},"finish_reason":null}]}"""+
              "\n\ndata: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}\n\ndata: [DONE]\n\n")
          } else if (round == 2) {
            response.reply(429, "{}", mapOf("Retry-After" to "120"))
          } else {
            response.begin(200, mapOf("Content-Type" to "text/event-stream"))
            response.write("data: {\"choices\":[{\"delta\":{\"content\":\"Riprova riuscita.\"},\"finish_reason\":null}]}\n\n" +
              "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
          }
        }
        other.handle("/chat/completions") { _, response ->
          backup.incrementAndGet()
          response.begin(200, mapOf("Content-Type" to "text/event-stream"))
          response.write("data: {\"choices\":[{\"delta\":{\"content\":\"Risposta di riserva.\"},\"finish_reason\":null}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
        }
        val h = HistoryHarness(context, db, scope, budgetClock = clock::get, transports = listOf(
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
          // Il registro ha salvato 120 secondi. Il giro successivo deve vedere solo il residuo.
          clock.addAndGet((120 - remaining) * 1_000L)
          resume.countDown()
        }
        if (remaining == 1) {
          withTimeout(5_000) {
            while (!second.isCompleted && h.published.none { it is AssistantState.WaitingRateLimit }) delay(5)
          }
          clock.addAndGet(1_000)
        }
        val result = second.await()
        h.settle()
        val attempts = db.durable().attempts(0, Long.MAX_VALUE)
        assertEquals(FailureKind.RATE_LIMITED, limited.failure)
        if (failover) {
          assertEquals("Risposta di riserva.", result.answer)
          assertEquals(1, backup.get())
        } else if (remaining == 1) {
          assertTrue(h.published.contains(AssistantState.WaitingRateLimit("quanta batteria mi resta?", ProviderId.GROQ, 1)))
          assertEquals("Riprova riuscita.", result.answer)
          val usage = withTimeout(5_000) {
            db.usageEvents().observeSince(0).first { rows ->
              rows.any { it.rateLimited } && rows.count { it.kind == "CHAT" && it.error == null } >= 2
            }
          }
          assertEquals(1, usage.count { it.rateLimited })
          assertEquals(0, backup.get())
        } else {
          assertEquals(FailureKind.RATE_LIMITED, result.failure)
          assertEquals(remaining, result.retryAfterSec)
          assertEquals(0, backup.get())
        }
        assertEquals(if (remaining == 1) 3 else 2, requests.get())
        assertEquals(2, attempts.filter { it.purpose == "chat" }.map { it.executionId }.distinct().size)
        assertEquals(requests.get() + backup.get() + otherCalls.get(), attempts.size)
      } }
    } finally {
      resume.countDown()
      scope.cancel()
      db.close()
    }
  }
}
