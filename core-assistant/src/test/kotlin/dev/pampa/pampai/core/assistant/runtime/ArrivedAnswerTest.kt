package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.*
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.*
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import io.mockk.coEvery
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.27a (R1, R3 e la nota N6) · Una risposta gia' arrivata non si perde perche' Room non scrive il conto o non
 * fa pulizia. Prima della partenza invece un conto che non si scrive ferma tutto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ArrivedAnswerTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
  private val server = TinyHttpServer()
  private val calls = AtomicInteger()
  private val policy = ModelPolicy(ExactModel(ProviderId.GROQ, "prova"))
  private val client = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova") {
    override val id = ProviderId.GROQ
    override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
    override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
  }
  private val request = ChatRequest("prova", listOf(Message.User("prova")), maxOutputTokens = 40)

  @After fun close() { server.close(); db.close() }

  private fun answers(code: Int = 200) = server.handle("/chat/completions") { sent, r ->
    calls.incrementAndGet()
    if (!String(sent.body).contains("\"stream\":true")) {
      r.reply(code, """{"choices":[{"message":{"role":"assistant","content":"ciao"},"finish_reason":"stop"}]}""")
    } else {
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
      r.write("data: {\"choices\":[{\"delta\":{\"content\":\"ciao\"},\"finish_reason\":null}]}\n\n" +
        "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
    }
  }

  /** Da adesso Room rifiuta [what], finche' non si [repair]. */
  private fun breakRoom(what: String) =
    db.openHelper.writableDatabase.execSQL("CREATE TRIGGER guasto BEFORE $what BEGIN SELECT RAISE(ABORT, 'guasto finto'); END")
  private fun repair() = db.openHelper.writableDatabase.execSQL("DROP TRIGGER guasto")
  private suspend fun attempts() = db.durable().attempts(0, Long.MAX_VALUE)

  private suspend fun lease(): JobLease {
    val foundation = DurableFoundation(db)
    val now = System.currentTimeMillis()
    foundation.createJob("lavoro", null, "prova", "DIRECT", "FOREGROUND", "prova", policy, emptyList(), listOf(ResearchStep("lavoro", 0, "", "prova")), 10, now)
    return requireNotNull(foundation.claim("lavoro", "prova", now, 60_000))
  }
  private suspend fun dictate(block: suspend () -> String = { "ciao" }) =
    budgets.foregroundSpeech(ProviderId.GROQ, "voce-di-prova") { dispatched -> dispatched(); calls.incrementAndGet(); block() }

  /** Tutte le strade che pagano una risposta di testo, e quello che danno a chi la chiedeva. */
  private suspend fun ways(): List<Pair<String, suspend () -> String?>> {
    val lease = lease()
    return listOf(
      "chat" to { budgets.foreground(null) { client.complete(request).message.text } },
      "chat a pezzi" to { budgets.foreground(null) { client.stream(request).toList().filterIsInstance<ChatDelta.Text>().joinToString("") { it.text } } },
      "lavoro" to { (budgets.job(lease, "synthesis") { client.complete(request).message.text } as? BudgetExecutionResult.Completed)?.value },
      "dettatura" to { dictate() },
    )
  }

  @Test fun answerArrivesWhenAccountIsNotWritten() = runBlocking {
    answers()
    for ((name, ask) in ways()) {
      val before = attempts().map { it.attemptId }
      breakRoom("UPDATE ON aria_attempts")
      val answer = runCatching { ask() }
      repair()
      assertEquals(name, "ciao", answer.getOrNull())
      // Il conto resta aperto come alla prenotazione: una richiesta fatta, che il tetto del giorno conta.
      val open = attempts().single { it.attemptId !in before }
      assertEquals(name, null to 1L, open.settlementKey to open.chargedRequests)
    }
    assertEquals(4, calls.get())
  }

  /** La stessa regola al contrario: prima della partenza un conto che non si scrive ferma tutto, e un errore resta un errore. */
  @Test fun unwrittenAccountStillStopsTheRest() = runBlocking {
    answers()
    for ((name, ask) in ways()) {
      breakRoom("INSERT ON aria_attempts")
      val stopped = runCatching { ask() }
      repair()
      assertTrue(name, stopped.isFailure || stopped.getOrNull() == null)
    }
    assertEquals("niente e' partito", 0, calls.get())
    answers(code = 500)
    breakRoom("UPDATE ON aria_attempts")
    assertTrue(runCatching { budgets.foreground(null) { client.complete(request) } }.exceptionOrNull() is ProviderObserverFailure)
    assertTrue(runCatching { dictate { error("guasto del servizio") } }.exceptionOrNull() is ProviderObserverFailure)
  }

  @Test fun failedCleanupKeepsDictationAndJobs() = runBlocking {
    val lease = lease()
    breakRoom("DELETE ON aria_foreground")
    assertEquals("ciao", dictate())
    assertEquals(BudgetExecutionResult.Completed("ciao"), budgets.job(lease, "synthesis") { "ciao" })
    assertEquals("errore vero", runCatching { dictate { error("errore vero") } }.exceptionOrNull()?.message)
    assertEquals("errore vero", runCatching { budgets.job(lease, "synthesis") { error("errore vero") } }.exceptionOrNull()?.message)
    budgets.setReserveGuard { Admission(false, "CAP_EXCEEDED") }
    assertEquals("CAP_EXCEEDED", (runCatching { dictate() }.exceptionOrNull() as? ProviderAdmissionDenied)?.reason)
  }

  /** R3: la riga rimasta si toglie appena Room risponde, e intanto non ferma gli aggiornamenti per sempre. Una viva non si tocca. */
  @Test fun leftoverForegroundRowIsRemoved() = runBlocking {
    val lease = lease()
    val ways = listOf<Pair<String, suspend () -> Unit>>(
      "chat" to { budgets.foreground(null) { } },
      "lavoro" to { budgets.job(lease, "synthesis") { } },
      "dettatura" to { dictate() },
      "dettatura rifiutata" to { budgets.setReserveGuard { Admission(false, "CAP_EXCEEDED") }; runCatching { dictate() }; budgets.setReserveGuard(null) },
      "dettatura non liberata" to {
        budgets.setReserveGuard { reserve -> reserve(System.currentTimeMillis()).also { db.openHelper.writableDatabase.execSQL(
          "CREATE TRIGGER guasto2 BEFORE UPDATE ON aria_attempts BEGIN SELECT RAISE(ABORT, 'guasto finto'); END"); error("risposta persa") } }
        runCatching { dictate() }
        budgets.setReserveGuard(null)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER guasto2")
      },
    )
    for ((name, run) in ways) {
      breakRoom("DELETE ON aria_foreground")
      runCatching { run() }
      assertTrue("$name: finche' Room non risponde si aspetta", budgets.hasForeground())
      repair()
      budgets.foreground(null) {
        assertTrue("$name: c'e' una chat viva", budgets.hasForeground())
        assertTrue(db.durable().foregroundExecutions().any { it !in budgets.abandonedForeground() })
      }
      assertFalse(name, budgets.hasForeground())
      assertEquals(name, 0, db.durable().foregroundCount())
    }
  }

  /** A1: all'avvio due lavori puliscono le stesse righe. Quella gia' tolta dall'altro non e' un errore. */
  @Test fun recoveryIgnoresRowsAlreadyGone() = runBlocking {
    val ledger = BudgetLedger(db)
    ledger.setForeground("processo-morto/uno", true)
    val seen = budgets.abandonedForeground().toSet()
    assertFalse(budgets.hasForeground())
    ledger.setForeground("processo-morto/due", true)
    budgets.recoverAbandonedForeground(seen + "processo-morto/due")
    assertEquals(0, db.durable().foregroundCount())
  }

  /** A1, l'altra strada: una chat che sta finendo non si trova mai fra le abbandonate. */
  @Test fun endingChatNeverLooksAbandoned() = runBlocking {
    val started = CompletableDeferred<Unit>()
    val finish = CompletableDeferred<Unit>()
    val chat = launch(Dispatchers.Default) { budgets.foreground(null) { started.complete(Unit); finish.await() } }
    started.await()
    // Chi legge ha gia' il suo turno ma aspetta Room. Intanto la chat finisce.
    val taken = CompletableDeferred<Unit>()
    val free = CompletableDeferred<Unit>()
    val busy = launch(Dispatchers.IO) { db.withTransaction { taken.complete(Unit); free.await() } }
    taken.await()
    val seen = async(Dispatchers.Default) { budgets.abandonedForeground() }
    delay(200)
    finish.complete(Unit)
    delay(200)
    free.complete(Unit)
    assertEquals(emptyList<String>(), seen.await())
    joinAll(chat, busy)
    assertEquals(0, db.durable().foregroundCount())
  }

  /** La descrizione di una foto per una chat e' una risposta pagata come le altre. */
  @Test fun imageDescriptionSurvivesUnwrittenUsage() = runBlocking {
    breakRoom("INSERT ON usage_events")
    UsageRepository(db.usageEvents()).recordVision(ProviderId.GROQ, "prova", null, 1, null, null)
  }

  private fun harness(block: suspend (HistoryHarness) -> Unit) = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      block(HistoryHarness(context, db, scope).also { h ->
        // Come in PampAI, il salvataggio finale e' una transazione di Room: se un pezzo non si scrive, non resta niente.
        coEvery { h.mockFoundation.withLocalTransaction<Any?>(any()) } coAnswers { db.withTransaction { firstArg<suspend () -> Any?>().invoke() } }
        coEvery { h.mockFoundation.withTurnPrivacy<Any?>(any(), any(), any(), any(), any(), any()) } coAnswers {
          db.withTransaction { arg<suspend () -> Any?>(5).invoke() }
        }
      })
    } finally { scope.cancel() }
  }

  /** La risposta della chat e' arrivata e il salvataggio finale non riesce: il testo resta a schermo, e nel turno se si puo'. */
  @Test fun unsavedChatAnswerStaysReadable() = harness { h ->
    for (where in listOf("UPDATE ON messages WHEN NEW.status = 'DONE'", "INSERT ON runs WHEN NEW.outcome = 'ok'", "INSERT ON exchange_records")) {
      val chat = h.newChat()
      breakRoom(where)
      val result = h.ask(chat, "domanda di prova")
      repair()
      h.settle()
      assertEquals(where, FailureKind.UNKNOWN, result.failure)
      assertEquals(where, "Risposta di prova.", (h.published.last() as AssistantState.Failed).partial)
      val saved = db.messages().listByConversation(chat).last()
      assertEquals(where, "FAILED" to "Risposta di prova.", saved.status to saved.text)
      assertFalse("$where: il salvataggio e' tornato indietro tutto", db.runs().listByConversation(chat).any { it.outcome == "ok" })
    }
    // Neanche la chiusura si scrive: il testo si legge lo stesso.
    val chat = h.newChat()
    breakRoom("UPDATE ON messages WHEN NEW.status IN ('DONE', 'FAILED')")
    h.ask(chat, "domanda di prova")
    repair()
    assertEquals("Risposta di prova.", (h.published.last() as AssistantState.Failed).partial)
  }

  /** Un turno coi dati del profilo non si mostra senza il salvataggio: la sua regola di riservatezza non cambia. */
  @Test fun unsavedPrivateAnswerStaysHidden() = harness { h ->
    val item = RetrievedProfile(ProfileItem("p-priv", "cv.grades", "8", "OBSERVATION", "job-1", 1_000L), emptyList(), emptyList())
    h.turnPrivacy = { q -> h.publicTurn(q, profile = listOf(item), block = "dato privato di prova") }
    val chat = h.newChat()
    breakRoom("UPDATE ON messages WHEN NEW.status = 'DONE'")
    h.ask(chat, "domanda di prova")
    repair()
    assertNull((h.published.last() as AssistantState.Failed).partial)
    assertTrue(db.messages().listByConversation(chat).last().text.isNullOrEmpty())
  }

  /** Il testo a meta' si salva per comodita': se non si scrive, la risposta va avanti e si salva intera. */
  @Test fun unwrittenPartialDoesNotStopAnswer() = harness { h ->
    val chat = h.newChat()
    h.streamFlow = { flow {
      emit(HistoryHarness.text("Prima parte, "))
      delay(900)
      emit(HistoryHarness.text("seconda parte."))
      delay(900)
      emit(HistoryHarness.finish())
    } }
    breakRoom("UPDATE ON messages WHEN NEW.status = 'STREAMING'")
    val result = h.ask(chat, "domanda di prova")
    repair()
    assertEquals("Prima parte, seconda parte.", result.answer)
    assertEquals("DONE" to "Prima parte, seconda parte.", db.messages().listByConversation(chat).last().let { it.status to it.text })
  }

  /** Il consumo di una chat si scrive a parte: se non si scrive, la risposta c'e' e PampAI non si chiude. */
  @Test fun wholeChatSurvivesUnwrittenAccounts() = runBlocking {
    answers()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val escaped = CopyOnWriteArrayList<Throwable>()
    val before = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, e -> escaped += e }
    try {
      val h = HistoryHarness(context, db, scope, transports = listOf(ReadyProvider(client, "prova", null, "prova")))
      breakRoom("UPDATE ON aria_attempts")
      db.openHelper.writableDatabase.execSQL(
        "CREATE TRIGGER guasto2 BEFORE INSERT ON usage_events BEGIN SELECT RAISE(ABORT, 'guasto finto'); END")
      val result = h.ask(h.newChat(), "domanda di prova")
      h.settle()
      assertEquals("ciao", result.answer)
      delay(300)
      assertEquals(emptyList<Throwable>(), escaped.toList())
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(before)
      scope.cancel()
    }
  }
}
