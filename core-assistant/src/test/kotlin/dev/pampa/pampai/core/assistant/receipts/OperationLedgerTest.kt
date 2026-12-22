package dev.pampa.pampai.core.assistant.receipts

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.*
import dev.pampa.pampai.core.assistant.db.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OperationLedgerTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private fun call(id: String = "call") = ToolCall(id, "evento_crea", buildJsonObject { put("titolo", "Prova") })
  private fun open(name: String) = Room.databaseBuilder(context, PampaiDatabase::class.java, name).build()
  private suspend fun blocked(block: suspend () -> Unit): PreviousOperationRequiresDecision {
    try { block() } catch (e: PreviousOperationRequiresDecision) { return e }
    throw AssertionError("Duplicate write was dispatched")
  }

  @Test fun cancelledWriteSurvivesReopen() = runBlocking {
    val name = "cancel.db"
    context.getDatabasePath(name).parentFile?.mkdirs()
    var db = open(name)
    fun repository() = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val repo = repository()
    val c = repo.createConversation("write", 1)
    val original = repo.startTurn(c, Anchor.Continue, "create", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, emptyList(), 2)
    repo.complete(original.assistantId, "old", emptyList())
    val turn = repo.startTurn(c, Anchor.Regenerate(original.assistantId), "", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, emptyList(), 3)
    val execution = OperationLedger(db).attempt(c, turn.questionId.toString(), turn.assistantId, { true }).prepare(call())
    var effects = 1 // external side effect occurred; cancellation arrived before acknowledgement/text
    repo.discardVersion(turn)
    db.close()
    db = open(name)
    try {
      assertEquals(MessageStatus.CANCELLED, repository().message(turn.assistantId)!!.status)
      assertEquals(execution.operationId, repository().message(turn.assistantId)!!.receipts.single().operationId)
      blocked { OperationLedger(db).attempt(c, turn.questionId.toString(), turn.assistantId + 1, { true }).prepare(call("retry")); effects++ }
      assertEquals(1, effects)
      assertEquals(ToolOutcome.UNCERTAIN, db.operations().get(execution.operationId)!!.toReceipt().result.outcome)
    } finally { db.close(); context.deleteDatabase(name) }
  }

  @Test fun `process interruption after durable reservation never dispatches a second write`() = runBlocking {
    val name = "ledger-death-${System.nanoTime()}.db"
    var db = open(name)
    val execution = OperationLedger(db).attempt(1, "10", 11, { true }).prepare(call())
    db.close() // no onOutput: simulated process death after dispatch, before acknowledgement
    db = open(name)
    try {
      val e = blocked { OperationLedger(db).attempt(1, "10", 12, { true }).prepare(call("regenerated-call")) }
      assertEquals(execution.operationId, e.previous.operationId)
      assertEquals(ToolOutcome.UNCERTAIN, e.previous.toReceipt().result.outcome)
      assertEquals("DISPATCHED", e.previous.state)
    } finally { db.close(); context.deleteDatabase(name) }
  }

  /** F12.pampai.6b1 giro 2 · La riga `DISPATCHED` e' una ricevuta non ancora chiusa: l'aptica aspetta l'esito. */
  @Test fun dispatchedReceiptIsNotSettled() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val attempt = OperationLedger(db).attempt(1, "question-1", 2, { true })
      val execution = attempt.prepare(call())
      assertFalse(db.operations().get(execution.operationId)!!.toReceipt().settled)
      attempt.onOutput(call(), execution, ClockReceipts.timer(60, "Test"))
      assertTrue(db.operations().get(execution.operationId)!!.toReceipt().settled)
    } finally { db.close() }
  }

  /** «Rigenera» dopo argomenti rifiutati: quelli corretti partono. Si salta solo quella riga, e ogni altra continua a fermare. */
  @Test fun refusedArgumentsDoNotBlockTheCorrectedCall() = runBlocking {
    val refused = dev.pampa.pampai.core.assistant.tools.badArguments("durata non chiara")
    val impossible = dev.pampa.pampai.core.assistant.tools.notPossible("manca l'app")
    val sent = ClockReceipts.timer(60, "Test")
    fun timer(minutes: Int) = ToolCall("c-$minutes", "timer_crea", buildJsonObject { put("durata", "$minutes minuti") })
    // Gli esiti del primo tentativo, uno per scrittura (null: mai arrivato), e se poi una quinta scrittura parte.
    val cases = listOf(
      listOf(refused) to true, listOf(refused, refused) to true, listOf(refused, sent) to false, listOf(refused, refused, null) to false,
      listOf(refused, CalendarReceipts.uncertain("timeout")) to false, listOf(impossible) to false, listOf(refused, impossible) to false, listOf(sent) to false,
    )
    for ((n, case) in cases.withIndex()) {
      val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
      try {
        val first = OperationLedger(db).attempt(1, "q", 2, { true })
        case.first.forEachIndexed { i, output -> first.prepare(timer(i)).let { ex -> if (output != null) first.onOutput(timer(i), ex, output) } }
        val again = OperationLedger(db).attempt(1, "q", 3, { true })
        if (case.second) again.prepare(timer(9)) else blocked { again.prepare(timer(9)) }
        assertEquals("caso $n", case.first.size + (if (case.second) 1 else 0), db.operations().writesOf(1).size)
      } finally { db.close() }
    }
  }

  /** Gli stessi argomenti già rifiutati non si riprovano, e una riga che non si legge non è un rifiuto. */
  @Test fun aRefusalMustBeReadableAndDifferent() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val first = OperationLedger(db).attempt(1, "q", 2, { true })
      val execution = first.prepare(call())
      first.onOutput(call(), execution, dev.pampa.pampai.core.assistant.tools.badArguments("titolo non chiaro"))
      blocked { OperationLedger(db).attempt(1, "q", 3, { true }).prepare(call("uguale")) }
      val other = ToolCall("altra", "evento_crea", buildJsonObject { put("titolo", "Prova corretta") })
      for (broken in listOf("{rotto", null)) {
        db.operations().finish(execution.operationId, "ERROR", "errore", broken, 5)
        blocked { OperationLedger(db).attempt(1, "q", 4, { true }).prepare(other) }
      }
    } finally { db.close() }
  }

  @Test fun `retry is blocked but identical intentional next user request dispatches`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      val first = ledger.attempt(1, "question-1", 2, { true })
      val execution = first.prepare(call())
      first.onOutput(call(), execution, ClockReceipts.timer(60, "Test"))
      blocked { ledger.attempt(1, "question-1", 3, { true }).prepare(call("retry")) }
      val second = ledger.attempt(1, "question-2", 5, { true }).prepare(call("intentional"))
      assertNotEquals(execution.operationId, second.operationId)
      assertEquals(ToolOutcome.ACCEPTED, db.operations().get(execution.operationId)!!.toReceipt().result.outcome)
    } finally { db.close() }
  }

  @Test fun `uncertain result reconciles by readback before blocking retry and preserves original receipt`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      val attempt = ledger.attempt(1, "q", 2, { true })
      val ex = attempt.prepare(call())
      attempt.onOutput(call(), ex, CalendarReceipts.uncertain("timeout"))
      var reads = 0
      val retry = ledger.attempt(1, "q", 3, { true }) {
        reads++
        ToolOutput("riletto", result = ToolResultDetails(ToolOutcome.COMPLETED, entities = listOf(ToolEntityRef("android.calendar", "event", "42"))))
      }
      val blocked = blocked { retry.prepare(call("retry")) }
      assertEquals(1, reads)
      assertEquals(ToolOutcome.COMPLETED, blocked.previous.toReceipt().result.outcome)
      retry.onOutput(call(), null, ToolOutput.error("blocked"))
      assertEquals("riletto", db.operations().get(ex.operationId)!!.outputText)
    } finally { db.close() }
  }

  @Test fun `repeated model tool call in same request cannot dispatch duplicate action`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val attempt = OperationLedger(db).attempt(1, "q", 2, { true })
      val first = attempt.prepare(call("1"))
      assertEquals(first.operationId, blocked { attempt.prepare(call("2")) }.previous.operationId)
    } finally { db.close() }
  }

  @Test fun `legacy output cannot certify write completion and full typed output persists`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val attempt = OperationLedger(db).attempt(1, "q", 2, { true })
      val ex = attempt.prepare(call())
      attempt.onOutput(call(), ex, ToolOutput("fatto"))
      assertEquals(ToolOutcome.UNCERTAIN, db.operations().get(ex.operationId)!!.toReceipt().result.outcome)
      val text = "evidence".repeat(2000)
      val details = ToolResultDetails(ToolOutcome.PARTIAL, data = buildJsonObject { put("full", text) },
        sources = listOf(ToolSourceRef("test", account = "account")), coverage = ToolCoverage(false),
        freshness = ToolFreshness(123L), pagination = ToolPagination("cursor", true, 100))
      attempt.onOutput(call(), ex, ToolOutput(text, result = details))
      val saved = db.operations().get(ex.operationId)!!.toReceipt()
      assertEquals(text, saved.text); assertEquals(details, saved.result)
    } finally { db.close() }
  }

  @Test fun `regeneration with different model arguments cannot replay an interrupted write`() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      val first = ledger.attempt(1, "q", 2, { true }).prepare(call())
      val changed = ToolCall("different", "timer_crea", buildJsonObject { put("durata", "dieci minuti") })
      assertEquals(first.operationId, blocked { ledger.attempt(1, "q", 3, { true }).prepare(changed) }.previous.operationId)
    } finally { db.close() }
  }

  /**
   * Dopo una risposta interrotta (seconda revisione del 22/12): la tabella delle ripetizioni, sul registro. Conta lo
   * strumento, non gli argomenti: chiedono anche quelli diversi, che prima partivano da soli. Con «continua» la stessa
   * azione non riparte e non si chiede, neanche se l'esito di prima e' incerto; una con altri argomenti si chiede.
   */
  @Test fun interruptedWritesAreCheckedByWish() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      suspend fun before(lineage: String, output: ToolOutput?) {
        val attempt = ledger.attempt(1, lineage, 2, { true })
        val execution = attempt.prepare(call())
        output?.let { attempt.onOutput(call(), execution, it) }
      }
      val done = ToolOutput("fatto", result = ToolResultDetails(ToolOutcome.COMPLETED))
      before("fatta", done)
      before("respinta", ToolOutput("no", result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError("confirmation_not_granted", "no"))))
      before("sospesa", null)
      var asked = 0
      var turn = 100
      suspend fun next(lineage: String, wish: RepeatWish, yes: Boolean = false, call: ToolCall = call()): Boolean {
        asked = 0
        val attempt = ledger.attempt(1, "dopo-${++turn}", turn.toLong(), { true }, InterruptedBefore(setOf(lineage), wish))
        return try { attempt.prepare(call) { asked++; yes }; true } catch (_: PreviousOperationRequiresDecision) { false }
      }
      assertFalse("continua: la ricevuta", next("fatta", RepeatWish.CONTINUE)); assertEquals(0, asked)
      assertTrue("di nuovo: riparte", next("fatta", RepeatWish.AGAIN)); assertEquals(0, asked)
      assertFalse("dubbio, no", next("fatta", RepeatWish.UNCLEAR)); assertEquals(1, asked)
      assertTrue("dubbio, si'", next("fatta", RepeatWish.UNCLEAR, yes = true)); assertEquals(1, asked)
      assertTrue("respinta: non era partita", next("respinta", RepeatWish.CONTINUE)); assertEquals(0, asked)
      assertFalse("sospesa: non riparte", next("sospesa", RepeatWish.CONTINUE)); assertEquals(0, asked)
      assertFalse("sospesa: negli altri casi si chiede", next("sospesa", RepeatWish.UNCLEAR)); assertEquals(1, asked)
      assertTrue("un'altra domanda non c'entra", next("mai-vista", RepeatWish.CONTINUE)); assertEquals(0, asked)
      val other = ToolCall("altro", "evento_crea", buildJsonObject { put("titolo", "Un altro") })
      assertFalse("argomenti diversi: si chiede", next("fatta", RepeatWish.UNCLEAR, call = other)); assertEquals(1, asked)
      assertFalse("argomenti diversi e «continua»: si chiede", next("fatta", RepeatWish.CONTINUE, call = other)); assertEquals(1, asked)
      assertTrue("e con un si' parte", next("fatta", RepeatWish.CONTINUE, yes = true, call = other)); assertEquals(1, asked)
      assertTrue("un altro strumento non c'entra", next("fatta", RepeatWish.UNCLEAR, call = ToolCall("volume", "volume", buildJsonObject { })))
      assertEquals(0, asked)
      val spelled = ToolCall("scritto", "evento_crea", buildJsonObject { put("titolo", " PROVA "); put("note", "") })
      assertFalse("la stessa scritta diversa", next("fatta", RepeatWish.CONTINUE, call = spelled)); assertEquals(0, asked)

      // «Rifallo» vale per una volta: la seconda azione dello stesso strumento chiede.
      val redo = ledger.attempt(1, "rifatta", 200, { true }, InterruptedBefore(setOf("fatta"), RepeatWish.AGAIN))
      asked = 0
      redo.prepare(call()) { asked++; true }
      assertEquals(0, asked)
      blocked { redo.prepare(other) { asked++; false } }
      assertEquals(1, asked)

      // Con due azioni «rifallo» non dice quale: si chiede.
      ledger.attempt(1, "fatta-bis", 3, { true }).let { it.onOutput(other, it.prepare(other), done) }
      val two = ledger.attempt(1, "dopo-due", 300, { true }, InterruptedBefore(setOf("fatta", "fatta-bis"), RepeatWish.AGAIN))
      asked = 0
      two.prepare(call()) { asked++; true }
      assertEquals(1, asked)
      // Confermata una volta, la seconda chiamata uguale nello stesso turno la ferma la regola di sempre, senza richiedere.
      blocked { two.prepare(call("ancora")) { asked++; true } }
      assertEquals(1, asked)
    } finally { db.close() }
  }

  /** Un si' vale per la sua azione: due diverse partono tutte e due, la stessa due volte no. «Rigenera» non ne fa ripartire nessuna. */
  @Test fun everyYesStartsItsOwnAction() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      ledger.attempt(1, "prima", 2, { true }).prepare(call())
      fun timer(minutes: Int, id: String = "t-$minutes") = ToolCall(id, "evento_crea", buildJsonObject { put("durata", "$minutes minuti") })
      var asked = 0
      fun attempt(message: Long) = ledger.attempt(1, "dopo", message, { true }, InterruptedBefore(setOf("prima"), RepeatWish.UNCLEAR))
      val answer = attempt(4)
      for (minutes in listOf(3, 7)) answer.prepare(timer(minutes)) { asked++; true }.let { answer.onOutput(timer(minutes), it, ClockReceipts.timer(minutes * 60, null)) }
      assertEquals(2, asked)
      blocked { answer.prepare(timer(3, "ancora")) { asked++; true } }
      assertEquals("la stessa non si richiede", 2, asked)
      val again = attempt(5)
      for (minutes in listOf(3, 7)) blocked { again.prepare(timer(minutes)) { asked++; true } }
      assertEquals(2, asked)
      // Una terza, nuova: chiede, e col suo si' parte anche in un altro tentativo.
      again.prepare(timer(9)) { asked++; true }
      assertEquals(3, asked)
      assertEquals(3, db.operations().writesOf(1).count { it.lineageId == "dopo" })
    } finally { db.close() }
  }

  /** «Era gia' partito» solo se si sa: una scrittura senza esito forse non e' mai partita. */
  @Test fun anUnknownStartIsSaidAsAMaybe() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      suspend fun refused(lineage: String): String =
        blocked { ledger.attempt(1, "dopo-$lineage", 9, { true }, InterruptedBefore(setOf(lineage), RepeatWish.UNCLEAR)).prepare(call("dopo")) { false } }.message!!
      ledger.attempt(1, "sospesa", 2, { true }).prepare(call())
      ledger.attempt(1, "inviata", 3, { true }).let { it.onOutput(call(), it.prepare(call()), ClockReceipts.timer(60, null)) }
      assertTrue(refused("sospesa"), refused("sospesa").contains("forse era gia' partito"))
      assertTrue(refused("inviata"), refused("inviata").contains("era gia' partito") && !refused("inviata").contains("forse"))
    } finally { db.close() }
  }

  /** Due chiamate uguali partite insieme: una domanda, un'azione. */
  @Test fun parallelRepeatsAskOnceAndRunOnce() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      ledger.attempt(1, "prima", 2, { true }).prepare(call())
      val attempt = ledger.attempt(1, "dopo", 4, { true }, InterruptedBefore(setOf("prima"), RepeatWish.UNCLEAR))
      val asked = java.util.concurrent.atomic.AtomicInteger()
      val sent = (1..4).map { n ->
        async(Dispatchers.IO) { runCatching { attempt.prepare(call("insieme-$n")) { asked.incrementAndGet(); delay(50); true } }.isSuccess }
      }.awaitAll()
      assertEquals(1, asked.get())
      assertEquals(1, sent.count { it })
      assertEquals(1, db.operations().writesOf(1).count { it.lineageId == "dopo" })
    } finally { db.close() }
  }

  /** Un esito incerto che si riesce a rileggere e' concluso: niente domanda. */
  @Test fun interruptedUncertainWriteIsReadBackFirst() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      ledger.attempt(1, "prima", 2, { true }).prepare(call())
      val attempt = ledger.attempt(1, "dopo", 4, { true }, InterruptedBefore(setOf("prima"), RepeatWish.CONTINUE)) {
        ToolOutput("riletto", result = ToolResultDetails(ToolOutcome.COMPLETED))
      }
      val e = blocked { attempt.prepare(call("continua")) { fail("non si chiede"); true } }
      assertEquals(ToolOutcome.COMPLETED, e.previous.toReceipt().result.outcome)
      assertFalse(e.message!!, e.message!!.contains("Prova"))
    } finally { db.close() }
  }

  /** Che cosa legge il modello: l'esito di prima con le sue parole, oppure «non partita». Mai un errore che dice «fatta». */
  @Test fun theModelReadsACoherentOutcome() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      suspend fun continuing(state: ToolOutcome?, asked: ToolCall = call("continua")): String {
        val lineage = "prima-$state-${asked.id}"
        ledger.attempt(1, lineage, 2, { true }).let { first ->
          val execution = first.prepare(call())
          state?.let { first.onOutput(call(), execution, ToolOutput("esito", result = ToolResultDetails(it))) }
        }
        val e = blocked { ledger.attempt(1, "dopo-$lineage", 4, { true }, InterruptedBefore(setOf(lineage), RepeatWish.CONTINUE)).prepare(asked) }
        return e.output.modelText(4_000)
      }
      val other = ToolCall("altra", "evento_crea", buildJsonObject { put("titolo", "Un altro") })
      val done = continuing(ToolOutcome.COMPLETED)
      val sent = continuing(ToolOutcome.ACCEPTED)
      val unknown = continuing(null)
      val different = continuing(ToolOutcome.COMPLETED, other)
      assertTrue(done, done.startsWith("[esito: fatto]") && done.contains("gia' fatta"))
      assertTrue(sent, sent.startsWith("[esito: accettato") && sent.contains("gia' inviata") && !sent.contains("gia' fatta"))
      assertTrue(unknown, unknown.startsWith("[esito incerto") && unknown.contains("non si sa com'e' finita"))
      assertTrue(different, different.startsWith("[esito: errore") && different.contains("non partita") && !different.contains("gia' fatta"))
      listOf(done, sent, unknown).forEach { assertFalse(it, it.contains("errore")) }
      // La stessa regola per «Rigenera»: la stessa azione ha la sua ricevuta, un'altra non parte.
      val again = blocked { ledger.attempt(1, "prima-COMPLETED-continua", 9, { true }).prepare(call("rigenera")) }.output.modelText(4_000)
      val changed = blocked { ledger.attempt(1, "prima-COMPLETED-continua", 10, { true }).prepare(other) }.output.modelText(4_000)
      assertTrue(again, again.startsWith("[esito: fatto]"))
      assertTrue(changed, changed.startsWith("[esito: errore") && changed.contains("non partita"))
    } finally { db.close() }
  }

  @Test fun `timer dispatch receipt never invents countdown completion or entity ID`() {
    val receipt = ClockReceipts.timer(90, "Pasta").result!!
    assertEquals(ToolOutcome.ACCEPTED, receipt.outcome)
    assertEquals(90, receipt.data!!["requestedDurationSeconds"]!!.jsonPrimitive.int)
    assertEquals("Pasta", receipt.data!!["title"]!!.jsonPrimitive.content)
    assertTrue(receipt.entities.isEmpty())
    assertNull(receipt.data!!["endsAt"])
  }
}
