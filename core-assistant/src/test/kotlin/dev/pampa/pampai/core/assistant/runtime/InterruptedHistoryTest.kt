package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.CopyResult
import dev.pampa.pampai.core.assistant.db.InterruptedTurn
import dev.pampa.pampai.core.assistant.db.OperationEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.Turn
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.tools.summaryOf
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Revisione del 21/12/2026 · Dopo «Ferma» o un errore, la domanda e la parte di risposta che si vede restano nel discorso
 * col modello, con una nota e con le azioni gia' partite. I turni riservati e gli scambi senza testo restano fuori.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InterruptedHistoryTest {
  private class Review5Timer : AiTool<PampaiToolContext> {
    val seconds = java.util.concurrent.CopyOnWriteArrayList<Int>()
    private val real = dev.pampa.pampai.core.assistant.tools.device.TimerCreaTool()
    override val name = real.name
    override val group = PampaiGroup.ARIA
    override val description = real.description
    override val parameters = real.parameters
    override val isAction = true
    override val needsConfirmation = false
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      val duration = (args["durata"] as? kotlinx.serialization.json.JsonPrimitive)?.content
      val value = dev.pampa.pampai.core.assistant.tools.device.Durations.parseSeconds(duration)
      if (value == null || value !in 1..86400) return real.run(args, ctx)
      ctx.requireActions()?.let { return it }
      seconds += value
      return ToolOutput("inviato", result = ToolResultDetails(ToolOutcome.ACCEPTED))
    }
  }

  private fun review5Harness(name: String, timer: Review5Timer) =
    HistoryHarness(context, database(name), scope, holder = holderOf(timer)).also {
      it.pampai = it.pampai.copy(quickCommands = true)
      it.ai = it.ai.copy(actionsEnabled = true)
    }

  private fun HistoryHarness.review5Propose(vararg durations: String) {
    val remaining = ArrayDeque(durations.toList())
    streamHandler = {
      remaining.removeFirstOrNull()?.let { d -> HistoryHarness.toolCall("timer_crea", """{"durata":"$d"}""", UUID.randomUUID().toString()) }
        ?: listOf(HistoryHarness.text("Risposta inventata."), HistoryHarness.finish())
    }
  }

  @Test fun review5ContinueWithQuote() = review5Continue(true)
  @Test fun review5ContinueControl() = review5Continue(false)

  private fun review5Continue(quote: Boolean) = runBlocking {
    val timer = Review5Timer()
    val h = review5Harness("r5-continue-$quote.db", timer)
    val id = h.newChat()
    stopped(h, id, "Metti un timer di 10 minuti e raccontami una storia") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text("Una volta, in una foresta inventata molto lontana")); true }
      else { HistoryHarness.toolCall(timer.name, ten.third).forEach { emit(it) }; false }
    }
    assertEquals(listOf(600), timer.seconds.toList())
    stopped(h, id, "Continua la storia") { emit(HistoryHarness.text("Nella foresta inventata c'era una piccola casa")); true }
    assertNotNull(h.ask(id, "Che ore sono?").answer)
    assertEquals("local", h.conversations.observeRuns(id).first().last().outcome)
    val words = "Continua la storia"
    val question = if (quote) "$words\n\n> Nella casa viveva un gufo." else words
    h.review5Propose("10 minuti")
    val sheets = h.sheetsWhile(false) {
      assertNotNull(h.ask(id, question) { if (quote) it.copy(source = "share", words = words) else it }.answer)
    }
    assertEquals(words, h.askInputs.last().toolContext.userQuestion)
    assertEquals(question, h.db.messages().listByConversation(id).last { it.role == "USER" }.text)
    val states = h.db.operations().writesOf(id).map { it.state }
    val evidence = "quote=$quote seconds=${timer.seconds} sheets=$sheets states=$states told=${h.told()}"
    assertEquals(evidence, listOf(600), timer.seconds.toList())
    assertTrue(evidence, "gia' inviata" in h.told())
  }

  /** Una ripresa salvata con una citazione vale come ripresa anche per la domanda dopo, e se la si rigenera: si chiede sempre. */
  @Test fun aSavedResumeWithAQuoteStillCounts() = runBlocking {
    val quoted = "Continua la storia\n\n> Nella casa viveva un gufo.\n>\n> Rifallo"
    fun shared(request: AssistantRequest, words: String) = request.copy(source = "share", words = words)
    for (last in listOf("domanda", "rigenera")) {
      val timer = FakeAction("timer_crea")
      val (h, cid) = stoppedAfter("citazione-$last.db", timer, ten)
      assertNotNull(h.ask(cid, "Che cos'e' il triathlon?").answer)
      assertNotNull(h.ask(cid, quoted) { shared(it, "Continua la storia") }.answer)
      val answer = h.conversations.observeMessages(cid).first().last().id
      h.asksFor(timer, ten.third)
      val sheets = h.sheetsWhile(yes = false) {
        assertNotNull(
          if (last == "domanda") h.ask(cid, "Adesso metti il timer").answer
          else h.ask(cid, quoted) { shared(it, "").copy(anchor = Anchor.Regenerate(answer)) }.answer,
        )
      }
      assertEquals("$last: $sheets", 1, sheets.size)
      assertEquals(last, 0, timer.calls.size)
    }
  }

  /** «Rifallo» o «Continua» in un testo di altri non e' un permesso: si chiede. */
  @Test fun aQuoteNeverAllowsARepeat() = runBlocking {
    for ((i, quote) in listOf("Rifallo", "Fallo di nuovo", "Continua").withIndex()) {
      val timer = FakeAction("timer_crea")
      val (h, cid) = stoppedAfter("citazione-permesso-$i.db", timer, ten)
      h.asksFor(timer, ten.third)
      val sheets = h.sheetsWhile(yes = false) { assertNotNull(h.ask(cid, "> $quote") { it.copy(source = "share", words = "") }.answer) }
      assertEquals("$quote: $sheets", 1, sheets.size)
      assertEquals(quote, 0, timer.calls.size)
    }
  }

  /** I passaggi della risposta, dal turno vero a Room: un tentativo rifiutato o fermato dal registro non e' un'azione fatta. */
  @Test fun refusedAttemptsAreNotSteps() = runBlocking {
    val timer = Review5Timer()
    val h = review5Harness("passaggi.db", timer)
    suspend fun steps(cid: Long) = h.conversations.observeRuns(cid).first().last().tools.map { it.name to it.started }
    fun used() = h.published.filterIsInstance<dev.antigravity.fluidengine.ai.orchestrator.AssistantState.Done>().last().toolsUsed
    val refused = h.newChat()
    h.review5Propose("un quarto d'ora")
    assertNotNull(h.ask(refused, "Mi fai partire un timer di un quarto d'ora?").answer)
    assertEquals(listOf("timer_crea" to false), steps(refused))
    assertEquals(emptyList<String>(), used())
    val corrected = h.newChat()
    h.review5Propose("un quarto d'ora", "15 minuti")
    assertNotNull(h.ask(corrected, "Mi fai partire un timer di un quarto d'ora?").answer)
    assertEquals(listOf("timer_crea" to false, "timer_crea" to true), steps(corrected))
    assertEquals(listOf("timer_crea"), used())
    // «Rigenera»: il registro ferma il secondo timer prima dello strumento, che non lascia una traccia sua.
    h.review5Propose("15 minuti")
    val answer = h.conversations.observeMessages(corrected).first().last().id
    assertNotNull(h.ask(corrected, "Rigenera") { it.copy(anchor = Anchor.Regenerate(answer)) }.answer)
    assertEquals(listOf(900), timer.seconds.toList())
    assertEquals(listOf("timer_crea" to false), steps(corrected))
    assertEquals(emptyList<String>(), used())
  }

  @Test fun review5DurationsAndDates() = runBlocking {
    val timer = Review5Timer()
    val h = review5Harness("r5-dates.db", timer)
    for (tail in listOf("1,5 ore", "2 giorni e 3 ore", "10 minuti per mezzodì", "10 minuti per Santo Stefano", "10 minuti per San Valentino", "10 minuti per Ognissanti", "10 minuti per l'Immacolata", "10 minuti per San Silvestro")) {
      val q = "Metti un timer di $tail"
      val before = h.askInputs.size
      assertNotNull(h.ask(h.newChat(), q).answer)
      assertEquals(q, before + 1, h.askInputs.size)
      assertEquals(q, h.askInputs.last().question)
      assertTrue(q, timer.seconds.isEmpty())
    }
    val before = h.askInputs.size
    assertNotNull(h.ask(h.newChat(), "Metti un timer di 1.5 ore per la torta").answer)
    assertEquals(before, h.askInputs.size)
    assertEquals(listOf(5400), timer.seconds.toList())
    h.review5Propose("2 giorni e 3 ore", "1,5 ore")
    val id = h.newChat()
    assertNotNull(h.ask(id, "Avvia il timer per la prova di un'ora e mezza").answer)
    assertEquals(listOf(5400, 5400), timer.seconds.toList())
    assertEquals(listOf("ERROR", "ACCEPTED"), h.db.operations().writesOf(id).map { it.state })
    assertEquals(listOf(ToolOutcome.ACCEPTED), h.conversations.observeMessages(id).first().last().receipts.map { it.result.outcome })
    val answer = h.conversations.observeMessages(id).first().last()
    h.review5Propose("90 minuti")
    assertNotNull(h.ask(id, "Rigenera") { it.copy(anchor = Anchor.Regenerate(answer.id)) }.answer)
    assertEquals("una scrittura valida dopo un rifiuto resta protetta", listOf(5400, 5400), timer.seconds.toList())
  }

  @Test fun review5RegenerateAfterBadArguments() = runBlocking {
    val timer = Review5Timer()
    val h = review5Harness("r5-regen.db", timer)
    val id = h.newChat()
    h.review5Propose("un quarto d'ora")
    assertNotNull(h.ask(id, "Mi fai partire un timer di un quarto d'ora?").answer)
    val answer = h.conversations.observeMessages(id).first().last()
    val row = h.db.operations().writesOf(id).single()
    assertEquals("ERROR", row.state)
    assertTrue(row.resultJson.orEmpty().contains("invalid_arguments"))
    assertTrue(answer.receipts.isEmpty() && timer.seconds.isEmpty())
    h.review5Propose("15 minuti")
    assertNotNull(h.ask(id, "Rigenera") { it.copy(anchor = Anchor.Regenerate(answer.id)) }.answer)
    val states = h.db.operations().writesOf(id).map { it.state }
    assertEquals("states=$states told=${h.told()}", listOf(900), timer.seconds.toList())
  }
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val opened = mutableListOf<PampaiDatabase>()

  @After fun tearDown() {
    scope.cancel()
    opened.forEach { runCatching { it.close() } }
  }

  private fun database(name: String): PampaiDatabase {
    context.deleteDatabase(name)
    return Room.databaseBuilder(context, PampaiDatabase::class.java, name).build().also { opened += it }
  }

  private fun repository(db: PampaiDatabase) = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)

  /** Un'azione inventata: accende una luce che non c'e'. Conta quante volte e' partita. */
  private class FakeLight : AiTool<PampaiToolContext> {
    val runs = AtomicInteger()
    override val name = "luce_finta"
    override val group = PampaiGroup.ARIA
    override val description = "Accende una luce inventata"
    override val parameters = Schema.obj(mapOf("stanza" to Schema.str("la stanza")))
    override val isAction = true
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      runs.incrementAndGet()
      return ToolOutput("fatto", result = ToolResultDetails(ToolOutcome.COMPLETED))
    }
  }

  /** Le notifiche inventate: messaggi scritti da altri. */
  private class FakeNotifications : AiTool<PampaiToolContext> {
    override val name = "notifiche_recenti"
    override val group = PampaiGroup.ARIA
    override val description = "Le notifiche inventate"
    override val parameters = Schema.obj(emptyMap())
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput = ToolOutput("MESSAGGIO-DI-ALTRI")
  }

  /** Dice che cosa sa il turno dei messaggi di altri letti prima (DC-18, N1). */
  private class Probe : AiTool<PampaiToolContext> {
    val seen = mutableListOf<String?>()
    override val name = "sonda_finta"
    override val group = PampaiGroup.ARIA
    override val description = "Una sonda inventata"
    override val parameters = Schema.obj(emptyMap())
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      seen += ctx.priorOthersSource
      return ToolOutput("ok")
    }
  }

  private fun holderOf(vararg tools: AiTool<PampaiToolContext>): RegistryHolder {
    val registry = ToolRegistry<PampaiToolContext>(tools.map { TracedTool(it) }, listOf(PampaiGroup.ARIA))
    return mockk<RegistryHolder>().also {
      every { it.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
    }
  }

  /**
   * Una domanda fermata dall'utente: [stream] torna vero quando la risposta deve restare a meta'. Il testo dev'essere di
   * almeno una frase: il motore non mostra i primissimi caratteri, e quello che non si e' visto resta fuori dal discorso.
   */
  private suspend fun stopped(
    h: HistoryHarness,
    cid: Long,
    question: String,
    configure: (AssistantRequest) -> AssistantRequest = { it },
    stream: suspend FlowCollector<ChatDelta>.(ChatRequest) -> Boolean,
  ) = coroutineScope {
    val shown = CompletableDeferred<Unit>()
    h.streamFlow = { req -> flow { if (stream(req)) { delay(700); shown.complete(Unit); awaitCancellation() } } }
    val job = launch(Dispatchers.IO) { h.ask(cid, question, configure) }
    withTimeout(20_000) { shown.await() }
    job.cancelAndJoin()
    h.settle()
    h.streamFlow = null
  }

  private fun HistoryHarness.sent(): String = streamRequests.last().allText()

  /** L'ultimo risultato di uno strumento, come l'ha letto il modello. */
  private fun HistoryHarness.told(): String = streamRequests.last().messages.filterIsInstance<Message.ToolResult>().last().content

  private val privateItem = RetrievedProfile(ProfileItem("p-fermo", "cv.grades", "8", "OBSERVATION", "job-1", 1_000L), emptyList(), emptyList())

  // ── un'azione gia' fatta e il turno dopo (revisione del 22/12) ─────────────────────────────────────────────────────

  private val room = """{"stanza":"CAMERA-FINTA"}"""

  /** «Accendi la luce e raccontami una storia», fermata a meta' racconto: la luce e' accesa ([light] conta le accensioni). */
  private suspend fun storyStopped(name: String, light: FakeLight, args: String = room, holder: RegistryHolder = holderOf(light)): Pair<HistoryHarness, Long> {
    val h = HistoryHarness(context, database(name), scope, holder = holder)
    val cid = h.newChat()
    stopped(h, cid, "Accendi la luce in CAMERA-FINTA e raccontami una storia") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text("C'era una volta un META-RACCONTO")); true }
      else { HistoryHarness.toolCall("luce_finta", args).forEach { emit(it) }; false }
    }
    assertEquals(1, light.runs.get())
    return h to cid
  }

  /** Il servizio richiede la luce una volta con [args], poi risponde. */
  private fun HistoryHarness.asksForLight(args: String = room) {
    var first = true
    streamHandler = {
      if (first) { first = false; HistoryHarness.toolCall("luce_finta", args, "seconda-${UUID.randomUUID()}") }
      else listOf(HistoryHarness.text("Riprendo la storia."), HistoryHarness.finish())
    }
  }

  /** Una domanda che si ferma a chiedere: risponde [yes], e torna il foglio mostrato. */
  private suspend fun HistoryHarness.askAndAnswer(cid: Long, question: String, yes: Boolean): Pair<String, String?> = coroutineScope {
    val job = launch(Dispatchers.IO) { ask(cid, question) }
    val shown = withTimeout(20_000) { confirmations.current.filterNotNull().first() }
    confirmations.resolve(shown.id, yes)
    job.join()
    settle()
    shown.title to shown.detail
  }

  @Test fun continueDoesNotRepeatAFinishedAction() = runBlocking {
    val light = FakeLight()
    val (h, cid) = storyStopped("continua.db", light)
    // Anche scritta un po' diversa e' la stessa azione.
    for (args in listOf(room, """{"stanza":" camera-finta "}""")) {
      h.asksForLight(args)
      assertNotNull(h.ask(cid, "Continua la storia").answer)
      assertEquals("esecuzioni della luce dopo Continua", 1, light.runs.get())
      val told = h.streamRequests.last().messages.filterIsInstance<Message.ToolResult>().last().content
      assertTrue(told, told.startsWith("[esito: fatto]") && told.contains("gia' fatta") && !told.contains("errore"))
    }
    assertNull("nessuna domanda alla persona", h.confirmations.current.value)
    // Una sola ricevuta, quella di prima.
    assertEquals(1, h.db.operations().writesOf(cid).size)
  }

  /** Fermata di nuovo, e dopo un riavvio: si risale fino alla domanda che aveva acceso la luce. */
  @Test fun continueAfterTwoStopsAndARestart() = runBlocking {
    val light = FakeLight()
    val (h, cid) = storyStopped("continua-due.db", light)
    stopped(h, cid, "Vai avanti") { emit(HistoryHarness.text("E poi il lupo inventato disse una frase lunga")); true }
    val restarted = HistoryHarness(context, h.db, scope, holder = holderOf(light))
    restarted.asksForLight()
    assertNotNull(restarted.ask(cid, "Continua").answer)
    assertEquals(1, light.runs.get())
  }

  @Test fun explicitRepeatWorksWithoutAsking() = runBlocking {
    val light = FakeLight()
    val (h, cid) = storyStopped("di-nuovo.db", light)
    h.asksForLight()
    assertNotNull(h.ask(cid, "Rifallo, grazie").answer)
    assertEquals(2, light.runs.get())
    h.asksForLight("""{"stanza":"CUCINA-FINTA"}""")
    assertNotNull(h.ask(cid, "Accendi la luce in cucina").answer)
    assertEquals("un'altra stanza e' un'altra azione", 3, light.runs.get())
  }

  /** Nel dubbio decide la persona. Un no non si richiede nello stesso turno. */
  @Test fun unclearRepeatAsks() = runBlocking {
    val light = FakeLight()
    val (h, cid) = storyStopped("dubbio.db", light)
    var calls = 0
    h.streamHandler = {
      if (++calls <= 2) HistoryHarness.toolCall("luce_finta", room, "dubbia-$calls")
      else listOf(HistoryHarness.text("Va bene."), HistoryHarness.finish())
    }
    val (title, detail) = h.askAndAnswer(cid, "Raccontami di nuovo la storia", yes = false)
    assertEquals(1, light.runs.get())
    assertEquals(3, calls)
    assertEquals("Fare di nuovo questa azione?", title)
    assertTrue(detail, detail!!.contains("era già partito:\n• luce finta, già fatto") && detail.endsWith("Adesso partirebbe:\n• luce finta"))

    val other = FakeLight()
    val (h2, cid2) = storyStopped("dubbio-si.db", other)
    h2.asksForLight()
    h2.askAndAnswer(cid2, "Accendi la luce in CAMERA-FINTA e raccontami una storia breve", yes = true)
    assertEquals(2, other.runs.get())
  }

  /** Tre promemoria, fermata dopo il primo. «Continua» non rifa' il primo, e gli altri due partono con un foglio per ognuno. */
  @Test fun continueFinishesTheOtherActions() = runBlocking {
    val reminder = FakeAction("promemoria_crea", ToolOutcome.COMPLETED)
    val (h, cid) = stoppedAfter("tre-promemoria.db", reminder, Triple("promemoria_crea", ToolOutcome.COMPLETED.name, """{"titolo":"latte"}"""))
    val sheets = java.util.concurrent.CopyOnWriteArrayList<String>()
    val answering = scope.launch { h.confirmations.current.filterNotNull().collect { sheets += it.detail!!; h.confirmations.resolve(it.id, true) } }
    h.asksFor(reminder, """{"titolo":" Latte "}""", """{"titolo":"pane"}""", """{"titolo":"uova"}""")
    assertNotNull(h.ask(cid, "Continua").answer)
    answering.cancel()
    assertEquals(listOf("""{"titolo":"pane"}""", """{"titolo":"uova"}"""), reminder.calls.toList())
    assertEquals(2, sheets.size)
    // Il testo di un promemoria e' libero: sul foglio non c'e'.
    sheets.forEach { assertTrue(it, it.contains("• un promemoria, già fatto") && it.endsWith("Adesso partirebbe:\n• un promemoria")) }
    val told = h.streamRequests.last().messages.filterIsInstance<Message.ToolResult>().map { it.content }
    assertTrue("$told", told.first().startsWith("[esito: fatto]") && told.first().contains("gia' fatta"))
  }

  /** Dopo lo stop altre domande, e poi «continua»: riprende la cosa interrotta, e l'azione gia' partita non si rifa'. */
  @Test fun questionsInBetweenDoNotLoseTheReceipt() = runBlocking {
    val timer = FakeAction("timer_crea")
    val (h, cid) = stoppedAfter("in-mezzo.db", timer, ten)
    listOf("Che cos'e' il triathlon?", "E il duathlon?").forEach { assertNotNull(h.ask(cid, it).answer) }
    h.asksFor(timer, """{"durata":"10 minuti"}""")
    assertNotNull(h.ask(cid, "Continua").answer)
    assertEquals(0, timer.calls.size)
    assertTrue(h.told(), h.told().contains("gia' inviata"))
    // Con altri argomenti decide la persona, anche al secondo «continua».
    h.asksFor(timer, """{"durata":"5 minuti"}""")
    h.askAndAnswer(cid, "Vai avanti", yes = true)
    assertEquals(1, timer.calls.size)
    // Una richiesta nuova dopo una risposta finita non si ferma.
    assertNotNull(h.ask(cid, "Grazie, e il pentathlon?").answer)
    h.asksFor(timer, """{"durata":"10 minuti"}""")
    assertNotNull(h.ask(cid, "Metti un timer di 10 minuti").answer)
    assertEquals(2, timer.calls.size)
  }

  /** Senza niente di interrotto «continua» non ferma nessuna azione. */
  @Test fun continueWithoutAStopIsFree() = runBlocking {
    val timer = FakeAction("timer_crea")
    val h = HistoryHarness(context, database("senza-stop.db"), scope, holder = holderOf(timer))
    val cid = h.newChat()
    repeat(2) {
      h.asksFor(timer, """{"durata":"10 minuti"}""")
      assertNotNull(h.ask(cid, if (it == 0) "Metti un timer di 10 minuti" else "Continua").answer)
    }
    assertEquals(2, timer.calls.size)
  }

  /** Fermata mentre l'azione era a meta': non si sa com'e' finita. «Continua» non la rifa' e lo dice; poi si chiede. */
  @Test fun unknownOutcomeIsNotRepeatedByItself() = runBlocking {
    val stuck = object : AiTool<PampaiToolContext> by FakeLight() {
      val runs = AtomicInteger()
      val entered = CompletableDeferred<Unit>()
      override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
        if (runs.incrementAndGet() == 1) { entered.complete(Unit); awaitCancellation() }
        return ToolOutput("fatto", result = ToolResultDetails(ToolOutcome.COMPLETED))
      }
      override suspend fun run(args: JsonObject, ctx: PampaiToolContext, execution: dev.antigravity.fluidengine.ai.tools.ToolExecution): ToolOutput = run(args, ctx)
    }
    val h = HistoryHarness(context, database("a-meta.db"), scope, holder = holderOf(stuck))
    val cid = h.newChat()
    h.asksForLight()
    val job = launch(Dispatchers.IO) { h.ask(cid, "Accendi la luce in CAMERA-FINTA") }
    withTimeout(20_000) { stuck.entered.await() }
    job.cancelAndJoin()
    h.settle()
    h.asksForLight()
    assertNotNull(h.ask(cid, "Continua").answer)
    assertEquals(1, stuck.runs.get())
    assertTrue(h.told(), h.told().startsWith("[esito incerto") && h.told().contains("non si sa com'e' finita"))
    h.asksForLight()
    val (_, detail) = h.askAndAnswer(cid, "Accendila", yes = true)
    assertTrue(detail, detail!!.contains("forse era già partito:\n• luce finta, ma non so com'è finito"))
    assertEquals(2, stuck.runs.get())
  }

  // ── lo stesso strumento dopo uno stop: chiede, tranne due casi (seconda revisione del 22/12) ──────────────────────

  /** Uno strumento inventato col nome di uno vero. [sheet]: chiede gia' una sua conferma, come `evento_crea`. */
  private class FakeAction(override val name: String, private val outcome: ToolOutcome = ToolOutcome.ACCEPTED, private val sheet: Boolean = false) : AiTool<PampaiToolContext> {
    val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override val group = PampaiGroup.ARIA
    override val description = "Strumento inventato"
    override val parameters = Schema.obj(mapOf("durata" to Schema.str("durata"), "titolo" to Schema.str("titolo")))
    override val isAction = true
    override val needsConfirmation get() = sheet
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      if (sheet) ctx.confirm(name, "Creare l'evento?", "Domani alle 9")?.let { return it }
      calls += args.toString()
      return ToolOutput("esito inventato", result = ToolResultDetails(outcome))
    }
  }

  /** Una chat con una risposta fermata dopo che erano partite [writes] (strumento, stato, argomenti). */
  private suspend fun stoppedAfter(name: String, tool: FakeAction, vararg writes: Triple<String, String, String>): Pair<HistoryHarness, Long> {
    val db = database(name)
    val h = HistoryHarness(context, db, scope, holder = holderOf(tool))
    val cid = h.newChat()
    val turn = h.conversations.turn(cid, "Metti un timer di 10 minuti e fammi un esempio di esercizio", 2_000)
    writes.forEach { (called, state, args) -> write(db, turn, called, state, args) }
    h.conversations.stop(turn, "Come primo esempio di esercizio puoi provare")
    return h to cid
  }

  private val ten = Triple("timer_crea", ToolOutcome.ACCEPTED.name, """{"durata":"10 minuti"}""")

  /** Il servizio chiama [tool] una volta per ognuno di [args], un giro per volta, poi risponde. */
  private fun HistoryHarness.asksFor(tool: FakeAction, vararg args: String) {
    val left = ArrayDeque(args.toList())
    streamHandler = {
      left.removeFirstOrNull()?.let { HistoryHarness.toolCall(tool.name, it, "c-${UUID.randomUUID()}") }
        ?: listOf(HistoryHarness.text("Ecco una risposta inventata."), HistoryHarness.finish())
    }
  }

  /** Frasi che nominano altro, durate scritte in un altro modo, riprese con una quantita': una domanda, e poi decide la persona. */
  @Test fun anyOtherPhraseAsksFirst() = runBlocking {
    val cases = listOf(
      "Mi fai un altro esempio?" to "10 minuti", "Continua, mi sono perso" to "600 secondi", "Continua per altri 10 minuti" to "10 minuti",
      "Accendilo di nuovo" to "10 minuti", "Metti un altro timer di 5 minuti" to "5 minuti", "Ancora" to "10 min",
      "Riprova" to "10 minuti", "Continua" to "600 secondi", "Non capisco, me lo rispieghi?" to "10 minuti", "Rifallo più semplice" to "10 minuti", "Grazie" to "0:10:00",
    )
    cases.forEachIndexed { n, (question, duration) ->
      val timer = FakeAction("timer_crea")
      val (h, cid) = stoppedAfter("frase-$n.db", timer, ten)
      val yes = n % 2 == 0
      h.asksFor(timer, """{"durata":"$duration"}""")
      val (title, detail) = h.askAndAnswer(cid, question, yes)
      assertEquals(question, if (yes) 1 else 0, timer.calls.size)
      assertEquals("Fare di nuovo questa azione?", title)
      val shown = if (duration == "5 minuti") duration else "10 minuti"
      assertTrue(detail, detail!!.contains("un timer (10 minuti), già inviato") && detail.endsWith("Adesso partirebbe:\n• un timer ($shown)"))
      assertEquals(question, yes, h.told().contains("esito inventato"))
      if (!yes) assertTrue(h.told(), h.told().contains("non partita") && h.told().contains("non ha confermato"))
    }
  }

  /** «Rifallo» parte subito solo se prima dello stop l'azione era una sola. */
  @Test fun redoIsFreeOnlyWithOneAction() = runBlocking {
    val one = FakeAction("timer_crea")
    val (h, cid) = stoppedAfter("rifallo-uno.db", one, ten)
    h.asksFor(one, """{"durata":"10 minuti"}""")
    assertNotNull(h.ask(cid, "Fallo di nuovo").answer)
    assertEquals(1, one.calls.size)

    val two = FakeAction("timer_crea")
    val (h2, cid2) = stoppedAfter("rifallo-due.db", two, ten, Triple("torcia", ToolOutcome.COMPLETED.name, """{"stato":"on"}"""))
    h2.asksFor(two, """{"durata":"10 minuti"}""")
    h2.askAndAnswer(cid2, "Fallo di nuovo", yes = false)
    assertEquals(0, two.calls.size)
  }

  /** Un salto di brano di tre giorni prima: «vai avanti di una traccia» non e' «vai avanti». */
  @Test fun nextTrackDaysLaterAsks() = runBlocking {
    val music = FakeAction("musica_controllo")
    val (h, cid) = stoppedAfter("traccia.db", music, Triple("musica_controllo", ToolOutcome.ACCEPTED.name, """{"durata":"avanti"}"""))
    h.asksFor(music, """{"durata":"avanti"}""")
    h.askAndAnswer(cid, "Vai avanti di una traccia", yes = true)
    assertEquals(1, music.calls.size)
  }

  /** Lo strumento che chiede gia' da se' mostra un foglio solo, con dentro l'avviso; anche se e' fra le azioni fidate. */
  @Test fun aToolWithItsOwnSheetAsksOnce() = runBlocking {
    for (trusted in listOf(emptySet(), setOf("evento_crea"))) {
      val event = FakeAction("evento_crea", ToolOutcome.COMPLETED, sheet = true)
      val (h, cid) = stoppedAfter("evento-${trusted.size}.db", event, Triple("evento_crea", ToolOutcome.COMPLETED.name, """{"titolo":"Dentista"}"""))
      h.ai = h.ai.copy(actionsEnabled = true)
      h.pampai = dev.pampa.pampai.core.assistant.settings.PampaiSettings(quickCommands = false, trustedActions = trusted)
      val sheets = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String?>>()
      val answering = scope.launch { h.confirmations.current.filterNotNull().collect { sheets += it.title to it.detail; h.confirmations.resolve(it.id, true) } }
      h.asksFor(event, """{"titolo":"Oculista"}""")
      assertNotNull(h.ask(cid, "Metti anche l'oculista").answer)
      answering.cancel()
      val (title, detail) = sheets.single()
      assertEquals("Creare l'evento?", title)
      assertTrue(detail, detail!!.startsWith("Domani alle 9\nPrima che la risposta si fermasse era già partito:") && detail.endsWith("• un evento nel calendario, già fatto"))
      assertEquals(1, event.calls.size)
      // Nella domanda dopo tutto torna come prima: il foglio di sempre, o nessuno per un'azione fidata.
      sheets.clear()
      val after = scope.launch { h.confirmations.current.filterNotNull().collect { sheets += it.title to it.detail; h.confirmations.resolve(it.id, true) } }
      h.asksFor(event, """{"titolo":"Pediatra"}""")
      assertNotNull(h.ask(cid, "E il pediatra").answer)
      after.cancel()
      assertEquals(if (trusted.isEmpty()) listOf("Creare l'evento?" to "Domani alle 9") else emptyList<Pair<String, String?>>(), sheets.toList())
      assertEquals(2, event.calls.size)
    }
  }

  /** A voce, da bloccato e da un'altra app il foglio non si puo' mostrare: non parte, Aria lo dice, e chiederlo ancora basta. */
  @Test fun withoutASheetItDoesNotStart() = runBlocking {
    val places = listOf<Pair<String, (AssistantRequest) -> AssistantRequest>>(
      "voce" to { it.copy(mode = AskMode.VOICE) },
      "bloccato" to { it.copy(surface = dev.pampa.pampai.core.assistant.tools.Surface.SESSION, locked = true) },
      "altra app" to { it.copy(fromExternalApp = true) },
    )
    for ((place, configure) in places) {
      val timer = FakeAction("timer_crea")
      val (h, cid) = stoppedAfter("senza-foglio-${place.hashCode()}.db", timer, ten)
      val sheets = AtomicInteger()
      val watching = scope.launch { h.confirmations.current.filterNotNull().collect { sheets.incrementAndGet(); h.confirmations.resolve(it.id, true) } }
      h.asksFor(timer, """{"durata":"10 minuti"}""")
      assertNotNull(place, h.ask(cid, "Metti il timer", configure).answer)
      assertEquals(place, 0, timer.calls.size)
      assertTrue("$place: ${h.told()}", h.told().contains("non partita") && h.told().contains("chieda di nuovo"))
      // «Rifallo» e una seconda richiesta sono ordini chiari anche li'.
      h.asksFor(timer, """{"durata":"10 minuti"}""")
      assertNotNull(place, h.ask(cid, "Metti il timer di 10 minuti", configure).answer)
      assertEquals(place, 1, timer.calls.size)
      assertEquals(place, 0, sheets.get())
      watching.cancel()
    }
  }

  /** Due chiamate diverse nello stesso turno: due domande, ognuna per la sua azione. Un no non torna con la stessa chiamata. */
  @Test fun everyActionOfTheTurnIsAsked() = runBlocking {
    val timer = FakeAction("timer_crea")
    val (h, cid) = stoppedAfter("due-domande.db", timer, ten)
    val sheets = java.util.concurrent.CopyOnWriteArrayList<String>()
    val answering = scope.launch { h.confirmations.current.filterNotNull().collect { sheets += it.detail!!.substringAfter("Adesso partirebbe:"); h.confirmations.resolve(it.id, sheets.size == 2) } }
    h.asksFor(timer, """{"durata":"10 minuti"}""", """{"durata":"10 minuti"}""", """{"durata":"3 minuti"}""")
    assertNotNull(h.ask(cid, "Fammi un altro esempio").answer)
    answering.cancel()
    assertEquals(listOf("\n• un timer (10 minuti)", "\n• un timer (3 minuti)"), sheets.toList())
    assertEquals(listOf("""{"durata":"3 minuti"}"""), timer.calls.toList())
  }

  /** Nella copia di una chat la ricevuta di un'app collegata vale ancora, anche dopo un «continua» finito bene. */
  @Test fun copiedReceiptStillCounts() = runBlocking {
    val playlist = FakeAction("fluidify_playlist_append", ToolOutcome.COMPLETED)
    val (h, cid) = stoppedAfter("copia-ricevuta.db", playlist, Triple("fluidify_playlist_append", ToolOutcome.COMPLETED.name, "{}"))
    val follow = h.conversations.turn(cid, "Continua", 4_000)
    h.conversations.complete(follow.assistantId, "Ecco il resto", emptyList())
    val copy = (h.conversations.copyBranch(cid, follow.assistantId, 10_000) as CopyResult.Copied).conversationId
    h.asksFor(playlist, "{}")
    assertNotNull(h.ask(copy, "Continua").answer)
    assertEquals(0, playlist.calls.size)
    assertTrue(h.told(), h.told().contains("gia' fatta"))
    assertEquals(1, h.db.operations().writesOf(copy).size)
  }

  /** «Modifica e rinvia» di una domanda interrotta: la luce era gia' accesa, e la domanda nuova la nomina ancora. */
  @Test fun editedQuestionAsksBeforeRepeating() = runBlocking {
    val light = FakeLight()
    val (h, cid) = storyStopped("modifica.db", light)
    val question = h.conversations.observeMessages(cid).first().first().id
    h.asksForLight()
    val job = launch(Dispatchers.IO) { h.ask(cid, "Accendi la luce in CAMERA-FINTA e raccontami una fiaba") { it.copy(anchor = Anchor.Edit(question)) } }
    val shown = withTimeout(20_000) { h.confirmations.current.filterNotNull().first() }
    h.confirmations.resolve(shown.id, false)
    job.join()
    assertEquals(1, light.runs.get())
  }

  // ── il comando rapido, «Rigenera» e due si' (terza revisione del 22/12) ─────────────────────────────────────────────

  /** Fa [action] rispondendo [yes] a ogni foglio, e torna i fogli mostrati. */
  private suspend fun HistoryHarness.sheetsWhile(yes: Boolean, action: suspend () -> Unit): List<String> = coroutineScope {
    val sheets = java.util.concurrent.CopyOnWriteArrayList<String>()
    val answering = launch(Dispatchers.IO) { confirmations.current.filterNotNull().collect { sheets += it.detail.orEmpty(); confirmations.resolve(it.id, yes) } }
    try { withTimeout(30_000) { action() } } finally { answering.cancelAndJoin() }
    sheets.toList()
  }

  private val quickTimer = "Metti un timer di 10 minuti"

  /** Il comando rapido dopo uno stop segue la regola del modello: un foglio, e senza un si' non parte. Mai una chiamata all'IA. */
  @Test fun quickCommandAfterAStopAsks() = runBlocking {
    for (yes in listOf(false, true)) {
      val timer = FakeAction("timer_crea")
      val (h, cid) = stoppedAfter("rapido-$yes.db", timer, ten)
      h.pampai = h.pampai.copy(quickCommands = true)
      var answer: String? = null
      val sheets = h.sheetsWhile(yes) { answer = h.ask(cid, quickTimer).answer }
      assertEquals(listOf("Prima che la risposta si fermasse era già partito:\n• un timer (10 minuti), già inviato\nAdesso partirebbe:\n• un timer (10 minuti)"), sheets)
      assertEquals(if (yes) 1 else 0, timer.calls.size)
      if (!yes) assertTrue(answer, answer!!.startsWith("Non è partito"))
      assertTrue(h.streamRequests.isEmpty())
      // Da qui e' tutto come sempre: la risposta e' finita, e il comando dopo parte da solo.
      assertTrue(h.sheetsWhile(yes = false) { assertNotNull(h.ask(cid, "Metti un timer di 5 minuti").answer) }.isEmpty())
      assertEquals(if (yes) 2 else 1, timer.calls.size)
    }
  }

  /** A voce, da bloccato e da un'altra app il foglio non c'e': risponde l'app, dice che non e' partito e perche'. */
  @Test fun quickCommandWithoutASheetIsToldByTheApp() = runBlocking {
    val places = listOf<(AssistantRequest) -> AssistantRequest>(
      { it.copy(mode = AskMode.VOICE) },
      { it.copy(surface = dev.pampa.pampai.core.assistant.tools.Surface.SESSION, locked = true) },
      { it.copy(fromExternalApp = true) },
    )
    places.forEachIndexed { n, configure ->
      val timer = FakeAction("timer_crea")
      val (h, cid) = stoppedAfter("rapido-voce-$n.db", timer, ten)
      h.pampai = h.pampai.copy(quickCommands = true)
      var answer: String? = null
      assertTrue(h.sheetsWhile(yes = true) { answer = h.ask(cid, quickTimer, configure).answer }.isEmpty())
      assertEquals(0, timer.calls.size)
      assertTrue(answer, answer!!.startsWith("Non è partito niente.") && answer!!.contains("era già partito questo comando: un timer (10 minuti)") && answer!!.contains("chiedimelo di nuovo"))
      assertEquals("e' scritto in chat", answer, h.conversations.observeMessages(cid).first().last().text)
      // Chiederlo di nuovo e' un ordine chiaro.
      assertTrue(h.sheetsWhile(yes = true) { assertNotNull(h.ask(cid, quickTimer, configure).answer) }.isEmpty())
      assertEquals(1, timer.calls.size)
      assertTrue(h.streamRequests.isEmpty())
    }
  }

  /** Senza uno stop, o se lo stop aveva lasciato un'altra azione, il comando rapido parte come sempre. */
  @Test fun quickCommandWithoutAStopIsFree() = runBlocking {
    val timer = FakeAction("timer_crea")
    val (h, cid) = stoppedAfter("rapido-altro.db", timer, Triple("torcia", ToolOutcome.COMPLETED.name, """{"stato":"on"}"""))
    h.pampai = h.pampai.copy(quickCommands = true)
    val fresh = h.newChat()
    assertTrue(h.sheetsWhile(yes = false) { listOf(cid, fresh, fresh).forEach { assertNotNull(h.ask(it, quickTimer).answer) } }.isEmpty())
    assertEquals(3, timer.calls.size)
    assertTrue(h.streamRequests.isEmpty())
  }

  /** Un timer per un altro momento non parte adesso: la frase intera arriva al modello. */
  @Test fun aScheduledTimerGoesToTheModel() = runBlocking {
    val timer = FakeAction("timer_crea")
    val h = HistoryHarness(context, database("programmato.db"), scope, holder = holderOf(timer))
    h.pampai = h.pampai.copy(quickCommands = true)
    val cases = listOf("Imposta un timer di 10 minuti per lunedì", "Metti un timer di 5 minuti per le sette", "Imposta un timer di 15 minuti per sabato", "Metti un timer di 10 minuti per domani") +
      listOf("Santo Stefano", "San Valentino", "Ognissanti", "l'Immacolata", "San Silvestro", "mezzodì", "le ventitré", "il 26 dicembre").map { "Metti un timer di 10 minuti per $it" }
    cases.forEach { assertNotNull(h.ask(h.newChat(), it).answer) }
    val sent = h.streamRequests.flatMap { request -> request.messages.filterIsInstance<Message.User>().map { it.text } }
    assertTrue("$sent", cases.all { question -> sent.any { question in it } })
    assertTrue(timer.calls.isEmpty())
  }

  /** Ferma, «Rigenera» finito bene, «Continua»: la versione fermata non e' piu' in vista, ma il suo timer era partito. */
  @Test fun regenerateThenContinueDoesNotRepeat() = runBlocking {
    val timer = FakeAction("timer_crea")
    val h = HistoryHarness(context, database("rigenera-continua.db"), scope, holder = holderOf(timer))
    val cid = h.newChat()
    stopped(h, cid, "Metti un timer di 10 minuti e fammi un esempio di esercizio") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text("Come primo esempio di esercizio puoi provare ...")); true }
      else { HistoryHarness.toolCall(timer.name, ten.third).forEach { emit(it) }; false }
    }
    assertEquals(1, timer.calls.size)
    val stoppedId = h.conversations.observeMessages(cid).first().last().id
    h.asksFor(timer, ten.third)
    assertTrue(h.sheetsWhile(yes = true) { assertNotNull(h.ask(cid, "Metti un timer di 10 minuti e fammi un esempio di esercizio") { it.copy(anchor = Anchor.Regenerate(stoppedId)) }.answer) }.isEmpty())
    assertTrue(h.told(), h.told().contains("gia' inviata"))
    repeat(2) {
      h.asksFor(timer, ten.third)
      assertTrue(h.sheetsWhile(yes = true) { assertNotNull(h.ask(cid, "Continua").answer) }.isEmpty())
      assertTrue(h.told(), h.told().contains("gia' inviata"))
    }
    assertEquals(1, timer.calls.size)
    // Lo stesso in «Nuova chat da qui», dove la versione fermata non si copia.
    val copy = (h.conversations.copyBranch(cid, h.conversations.observeMessages(cid).first()[1].id, 10_000) as CopyResult.Copied).conversationId
    h.asksFor(timer, ten.third)
    assertTrue(h.sheetsWhile(yes = true) { assertNotNull(h.ask(copy, "Continua").answer) }.isEmpty())
    assertEquals(1, timer.calls.size)
    assertTrue(h.told(), h.told().contains("gia' inviata"))
  }

  /**
   * Ferma, «Modifica» finita bene, «Continua». La domanda modificata prende il posto di quella fermata nello stesso punto della
   * chat: «continua» non e' una richiesta nuova, e senza guardarla il timer ripartirebbe da solo.
   */
  @Test fun editThenContinueDoesNotRepeat() = runBlocking {
    val timer = FakeAction("timer_crea")
    val (h, cid) = stoppedAfter("modifica-continua.db", timer, ten)
    val question = h.conversations.observeMessages(cid).first().first().id
    h.asksFor(timer, ten.third)
    assertEquals(1, h.sheetsWhile(yes = false) { assertNotNull(h.ask(cid, "Fammi un esempio di esercizio") { it.copy(anchor = Anchor.Edit(question)) }.answer) }.size)
    val edited = h.conversations.observeMessages(cid).first().last().id
    val copy = (h.conversations.copyBranch(cid, edited, 10_000) as CopyResult.Copied).conversationId
    for (chat in listOf(cid, copy)) {
      h.asksFor(timer, ten.third)
      assertTrue(h.sheetsWhile(yes = true) { assertNotNull(h.ask(chat, "Continua").answer) }.isEmpty())
      assertTrue(h.told(), h.told().contains("gia' inviata"))
    }
    assertEquals(0, timer.calls.size)
    // Subito sotto un «Continua» si chiede ancora; dopo una domanda e risposta qualunque una richiesta nuova parte.
    h.asksFor(timer, ten.third)
    assertEquals(1, h.sheetsWhile(yes = false) { assertNotNull(h.ask(cid, "Adesso metti il timer").answer) }.size)
    assertEquals(0, timer.calls.size)
    assertNotNull(h.ask(copy, "Che cos'e' il triathlon?").answer)
    h.asksFor(timer, ten.third)
    assertTrue(h.sheetsWhile(yes = false) { assertNotNull(h.ask(copy, "Adesso metti il timer").answer) }.isEmpty())
    assertEquals(1, timer.calls.size)
  }

  /** Lo stop era in un altro ramo: qui non c'entra, neanche con «Continua». */
  @Test fun aStopInAnotherBranchDoesNotCount() = runBlocking {
    val timer = FakeAction("timer_crea")
    val h = HistoryHarness(context, database("altro-ramo.db"), scope, holder = holderOf(timer))
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Che cos'e' il triathlon?").answer)
    val first = h.conversations.observeMessages(cid).first().first().id
    val turn = h.conversations.turn(cid, "Metti un timer di 10 minuti e fammi un esempio", 5_000)
    write(h.db, turn, ten.first, ten.second, ten.third)
    h.conversations.stop(turn, "Come primo esempio puoi provare")
    assertNotNull(h.ask(cid, "Che cos'e' il duathlon?") { it.copy(anchor = Anchor.Edit(first)) }.answer)
    h.asksFor(timer, ten.third)
    assertTrue(h.sheetsWhile(yes = false) { assertNotNull(h.ask(cid, "Continua").answer) }.isEmpty())
    assertEquals(1, timer.calls.size)
  }

  /** Dalla quarta revisione: due stop separati da un'altra domanda, e l'app riaperta. «Continua» risale fino al primo, che aveva fatto partire il timer. */
  @Test fun twoStopsWithAQuestionInBetween() = runBlocking {
    val timer = FakeAction("timer_crea")
    val h = HistoryHarness(context, database("due-stop.db"), scope, holder = holderOf(timer))
    h.pampai = h.pampai.copy(quickCommands = true)
    val cid = h.newChat()
    stopped(h, cid, "Metti un timer di 10 minuti e raccontami una storia") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text("Una volta, in una foresta inventata molto lontana")); true }
      else { HistoryHarness.toolCall(timer.name, ten.third).forEach { emit(it) }; false }
    }
    assertNotNull(h.ask(cid, "Che ore sono?").answer)
    stopped(h, cid, "Continua la storia") { emit(HistoryHarness.text("Nella foresta inventata c'era una piccola casa")); true }
    val restarted = HistoryHarness(context, h.db, scope, holder = holderOf(timer))
    restarted.asksFor(timer, ten.third, """{"durata":"5 minuti"}""")
    val sheets = restarted.sheetsWhile(yes = false) { assertNotNull(restarted.ask(cid, "Continua").answer) }
    assertEquals("solo il primo, partito prima dello stop", listOf(ten.third), timer.calls.toList())
    assertEquals("uno, per l'altra durata", 1, sheets.size)
    val told = restarted.streamRequests.last().messages.filterIsInstance<Message.ToolResult>().takeLast(2).map { it.content }
    assertTrue("$told", told.first().contains("gia' inviata") && told.last().contains("non partita"))
  }

  /** Un no per tre minuti e un si' per sette, nella stessa risposta: ognuno vale per la sua azione, anche se il modello insiste. */
  @Test fun eachAnswerCountsForItsOwnAction() = runBlocking {
    val timer = FakeAction("timer_crea")
    val (h, cid) = stoppedAfter("misti.db", timer, ten)
    val three = """{"durata":"3 minuti"}"""
    val seven = """{"durata":"7 minuti"}"""
    h.asksFor(timer, three, seven, three, seven)
    val shown = java.util.concurrent.CopyOnWriteArrayList<String>()
    val answering = scope.launch { h.confirmations.current.filterNotNull().collect { shown += it.detail.orEmpty(); h.confirmations.resolve(it.id, "7 minuti" in it.detail.orEmpty()) } }
    assertNotNull(h.ask(cid, "Metti due timer, uno di tre e uno di sette minuti").answer)
    answering.cancel()
    assertEquals(2, shown.size)
    assertEquals(listOf(seven), timer.calls.toList())
  }

  /** Senza nessuno stop non si aggiunge neanche un foglio, ne' al modello ne' ai comandi rapidi. */
  @Test fun withoutAStopNothingIsAsked() = runBlocking {
    val timer = FakeAction("timer_crea")
    val h = HistoryHarness(context, database("mai-fermata.db"), scope, holder = holderOf(timer))
    val cid = h.newChat()
    val sheets = h.sheetsWhile(yes = false) {
      for (question in listOf("Avvia il timer per la corsa", "Lo fai partire anche per me?", "Riprova per cortesia", "Continua", "Un altro, grazie")) {
        h.asksFor(timer, ten.third)
        assertNotNull(h.ask(cid, question).answer)
      }
      h.pampai = h.pampai.copy(quickCommands = true)
      repeat(3) { assertNotNull(h.ask(cid, "Timer di 10 minuti").answer) }
    }
    assertEquals(8, timer.calls.size)
    assertTrue(sheets.isEmpty())
  }

  /** Due azioni diverse, due si': partono tutte e due. La stessa due volte no. */
  @Test fun twoConfirmedTimersBothStart() = runBlocking {
    val timer = FakeAction("timer_crea")
    val (h, cid) = stoppedAfter("due-si.db", timer, ten)
    h.asksFor(timer, """{"durata":"3 minuti"}""", """{"durata":"7 minuti"}""", """{"durata":"3 minuti"}""")
    val sheets = h.sheetsWhile(yes = true) { assertNotNull(h.ask(cid, "Mettine due, uno di tre minuti e uno di sette").answer) }
    assertEquals(2, sheets.size)
    assertEquals(listOf("""{"durata":"3 minuti"}""", """{"durata":"7 minuti"}"""), timer.calls.toList())
    assertTrue(h.told(), h.told().contains("gia' inviata"))
  }

  /** Dopo una risposta finita bene non cambia niente: la stessa richiesta riparte da sola, come prima. */
  @Test fun finishedAnswersAreNotGuarded() = runBlocking {
    val light = FakeLight()
    val h = HistoryHarness(context, database("finita.db"), scope, holder = holderOf(light))
    val cid = h.newChat()
    repeat(2) {
      h.asksForLight()
      assertNotNull(h.ask(cid, "Accendi la luce in CAMERA-FINTA").answer)
    }
    assertEquals(2, light.runs.get())
  }

  /** La nota va anche a un altro servizio: dice che tipo di azione, non con quali argomenti. */
  @Test fun noteToAnotherProviderHasNoArguments() = runBlocking {
    val light = FakeLight()
    val db = database("altro-servizio.db")
    val h = HistoryHarness(context, db, scope, holder = holderOf(light))
    val cid = h.newChat()
    val partial = "Testo parziale di una storia inventata, abbastanza lungo da essere salvato"
    stopped(h, cid, "Accendi la luce e raccontami una storia") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text(partial)); true }
      else { HistoryHarness.toolCall("luce_finta", """{"stanza":"STANZA-TEST-EXTRA"}""").forEach { emit(it) }; false }
    }
    assertEquals(1, light.runs.get())
    assertEquals("il parziale e' salvato davvero", partial, h.conversations.observeMessages(cid).first().last().text)
    val other = dev.antigravity.fluidengine.ai.provider.ProviderId.defaultOrder.first { it != h.providerId }
    val next = HistoryHarness(context, db, scope, holder = holderOf(light), providerId = other)
    assertNotNull(next.ask(cid, "Continua la storia").answer)
    next.settle()
    // Tutto quello che e' uscito verso quel servizio, non solo l'ultima richiesta.
    val sent = with(next) { (streamRequests + completeRequests).joinToString("\n") { it.allText() } }
    assertTrue(sent, sent.contains(partial) && sent.contains("luce_finta (fatta)"))
    assertFalse("argomento solo dello strumento passato da ${h.providerId} a $other", sent.contains("STANZA-TEST-EXTRA"))
    // Sul telefono invece resta.
    assertTrue(db.operations().writesOf(cid).single().argumentsJson.contains("STANZA-TEST-EXTRA"))
  }

  @Test fun actionDoneBeforeStopIsToldAndNotRepeated() = runBlocking {
    val light = FakeLight()
    val h = HistoryHarness(context, database("fermata-azione.db"), scope, holder = holderOf(light))
    val cid = h.newChat()
    stopped(h, cid, "Accendi la luce in SALA-FINTA e raccontami una storia") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text("C'era una volta un META-RACCONTO")); true }
      else { HistoryHarness.toolCall("luce_finta", """{"stanza":"SALA-FINTA"}""").forEach { emit(it) }; false }
    }
    assertEquals(1, light.runs.get())
    assertNotNull(h.ask(cid, "Continua la storia").answer)
    val sent = h.sent()
    assertTrue(sent, sent.contains("raccontami una storia") && sent.contains("META-RACCONTO"))
    assertTrue("il modello sa che la luce e' gia' accesa: $sent", sent.contains("luce_finta") && sent.contains("(fatta)") && sent.contains("Non rifarle"))
    assertEquals(1, light.runs.get())
  }

  /** Fermata prima di scrivere una parola, ma con l'azione gia' fatta: senza saperlo il modello la rifarebbe. */
  @Test fun actionWithoutTextIsTold() = runBlocking {
    val light = FakeLight()
    val h = HistoryHarness(context, database("fermata-muta.db"), scope, holder = holderOf(light))
    val cid = h.newChat()
    stopped(h, cid, "Accendi la luce in CUCINA-FINTA") { req ->
      if (req.messages.last() is Message.ToolResult) true
      else { HistoryHarness.toolCall("luce_finta", """{"stanza":"CUCINA-FINTA"}""").forEach { emit(it) }; false }
    }
    assertEquals("", h.conversations.observeMessages(cid).first().last().text)
    assertNotNull(h.ask(cid, "Fatto?").answer)
    assertTrue(h.sent(), h.sent().contains("luce_finta (fatta)"))
  }

  @Test fun stoppedWithoutTextStaysOut() = runBlocking {
    val h = HistoryHarness(context, database("fermata-vuota.db"), scope)
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Domanda-prima finta").answer)
    stopped(h, cid, "DOMANDA-SENZA-RISPOSTA") { true }
    assertNotNull(h.ask(cid, "Domanda-dopo finta").answer)
    assertFalse(h.sent(), h.sent().contains("DOMANDA-SENZA-RISPOSTA"))
    assertTrue(h.sent().contains("Domanda-prima finta"))
  }

  /** B-01 · Un turno riservato fermato resta fuori anche se una sua azione era partita. */
  @Test fun reservedTurnStaysOutEvenWithAnAction() = runBlocking {
    val h = HistoryHarness(context, database("fermata-riservata.db"), scope, holder = holderOf(FakeLight()))
    h.turnPrivacy = { q -> if (q.contains("RISERVATA")) h.publicTurn(q, profile = listOf(privateItem), block = "Profilo pertinente: voto finto 8") else h.publicTurn(q) }
    val cid = h.newChat()
    stopped(h, cid, "Domanda RISERVATA sui voti") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text("PEZZO-RISERVATO di una risposta inventata, fermata a meta'")); true }
      else { HistoryHarness.toolCall("luce_finta", """{"stanza":"sala"}""").forEach { emit(it) }; false }
    }
    assertNotNull(h.ask(cid, "Ciao").answer)
    assertFalse(h.sent(), h.sent().contains("RISERVAT"))
    // E nemmeno dopo un riavvio.
    val restarted = HistoryHarness(context, h.db, scope, store = h.store)
    assertNotNull(restarted.ask(cid, "Ciao ancora").answer)
    assertFalse(restarted.sent().contains("RISERVAT"))
  }

  /** L'app chiusa da Android a meta' risposta: il testo su disco torna al modello alla riapertura. */
  @Test fun answerCutByProcessDeathIsRemembered() = runBlocking {
    val db = database("processo-morto.db")
    val repo = repository(db)
    val cid = repo.createConversation("chat finta", 1)
    val turn = repo.startTurn(cid, Anchor.Continue, "Domanda PRIMA-DEL-RIAVVIO", AskMode.TEXT, emptyList(), 2)
    repo.updatePartial(turn.assistantId, "PEZZO-SALVATO")
    val h = HistoryHarness(context, db, scope)
    h.conversations.failStale()
    assertNotNull(h.ask(cid, "Continua").answer)
    assertTrue(h.sent(), h.sent().contains("PRIMA-DEL-RIAVVIO") && h.sent().contains("PEZZO-SALVATO") && h.sent().contains("un errore ha interrotto"))
  }

  @Test fun temporaryChatRemembersWhileOpen() = runBlocking {
    val h = HistoryHarness(context, database("fermata-temporanea.db"), scope)
    val cid = h.conversations.createConversation("temporanea finta", 1_000L, temporary = true)
    stopped(h, cid, "Domanda TEMPORANEA-FINTA") { emit(HistoryHarness.text("PEZZO-TEMPORANEO di una risposta inventata, fermata a")); true }
    assertNotNull(h.ask(cid, "Continua").answer)
    assertTrue(h.sent().contains("TEMPORANEA-FINTA") && h.sent().contains("PEZZO-TEMPORANEO"))
    assertEquals(listOf(cid), h.conversations.deleteTemporary())
    assertTrue(h.conversations.exchanges(cid, null).isEmpty())
  }

  /** «Rigenera» e «Modifica» dopo «Ferma»: il pezzo della versione di prima non torna due volte. */
  @Test fun regenerateAndEditLeaveTheOldPieceOut() = runBlocking {
    val h = HistoryHarness(context, database("fermata-rigenera.db"), scope)
    val cid = h.newChat()
    stopped(h, cid, "Racconta la gita finta") { emit(HistoryHarness.text("PEZZO-VECCHIO di una risposta inventata, fermata a meta'")); true }
    val cut = h.conversations.observeMessages(cid).first().last()
    assertTrue("il pezzo si vedeva davvero", cut.text.contains("PEZZO-VECCHIO"))
    assertNotNull(h.ask(cid, "Racconta la gita finta") { it.copy(anchor = Anchor.Regenerate(cut.id)) }.answer)
    assertFalse(h.sent(), h.sent().contains("PEZZO-VECCHIO"))
    assertNotNull(h.ask(cid, "E poi?").answer)
    assertFalse(h.sent().contains("PEZZO-VECCHIO"))
  }

  /** La storia lunga: gli scambi interrotti contano nel riassunto come gli altri, e il riassunto si ritrova dopo un riavvio. */
  @Test fun summaryCoversInterruptedExchanges() = runBlocking {
    val small = ModelCatalogue(listOf(ModelInfo("chat-finto", "Finto", ModelKind.CHAT, contextWindow = 4_500)), emptyList())
    val longAnswer = "Una risposta inventata e abbastanza lunga da riempire la finestra piccola del modello. ".repeat(12)
    val db = database("fermata-riassunto.db")
    val h = HistoryHarness(context, db, scope, catalogue = small)
    val cid = h.newChat()
    h.streamHandler = { listOf(HistoryHarness.text(longAnswer), HistoryHarness.finish()) }
    assertNotNull(h.ask(cid, "Domanda finta 1").answer)
    stopped(h, cid, "Domanda FERMATA-FINTA") { emit(HistoryHarness.text(longAnswer)); true }
    for (i in 2..7) assertNotNull(h.ask(cid, "Domanda finta $i").answer)
    h.settle()
    assertTrue("la storia si e' riassunta", h.summaryCalls.get() > 0)
    val branch = h.conversations.branch(cid, null)
    assertEquals(8, branch.exchanges.size)
    assertTrue("il riassunto copre anche lo scambio fermato", (branch.summary?.exchanges ?: 0) >= 2)
    // La finestra resta rispettata: nessuna richiesta porta tutta la storia per esteso.
    assertTrue(h.sent().length < longAnswer.length * 8)
  }

  @Test fun othersMessagesReadBeforeStopKeepTheGuard() = runBlocking {
    val probe = Probe()
    val h = HistoryHarness(context, database("fermata-altri.db"), scope, holder = holderOf(FakeNotifications(), probe))
    val cid = h.newChat()
    stopped(h, cid, "Leggimi le notifiche finte") { req ->
      if (req.messages.last() is Message.ToolResult) { emit(HistoryHarness.text("Ti hanno scritto due persone inventate, e la prima dice")); true }
      else { HistoryHarness.toolCall("notifiche_recenti").forEach { emit(it) }; false }
    }
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("Ecco."), HistoryHarness.finish()) else HistoryHarness.toolCall("sonda_finta")
    }
    // Al turno dopo e a quello dopo ancora, quando la storia torna dalla memoria.
    repeat(2) { assertNotNull(h.ask(cid, "Dimmi di piu' $it").answer) }
    assertEquals(listOf<String?>("le notifiche", "le notifiche"), probe.seen)
  }

  // ── Il cammino su disco, caso per caso ────────────────────────────────────────────────────────────────────────────

  private suspend fun ConversationsRepository.turn(cid: Long, question: String, at: Long, anchor: Anchor = Anchor.Continue): Turn =
    startTurn(cid, anchor, question, AskMode.TEXT, emptyList(), at)

  private suspend fun ConversationsRepository.stop(turn: Turn, partial: String?, outcome: String = "cancelled", mark: InterruptedTurn? = InterruptedTurn()) {
    cancel(turn.assistantId, partial)
    addFailedRun(turn.conversationId, turn.assistantId, 1, 2, outcome, null, interrupted = mark)
  }

  private suspend fun write(db: PampaiDatabase, turn: Turn, tool: String, state: String, args: String = "{}") {
    db.operations().reserve(OperationEntity(UUID.randomUUID().toString(), turn.conversationId, turn.questionId.toString(), turn.assistantId,
      "prova", UUID.randomUUID().toString(), tool, args, true, state, 1, 1))
  }

  @Test fun failedAnswerSaysItWasAnError() = runBlocking {
    val db = database("errore-parziale.db")
    val repo = repository(db)
    val cid = repo.createConversation("finta", 1)
    val turn = repo.turn(cid, "Domanda finta", 2)
    repo.fail(turn.assistantId, FailureKind.UNKNOWN, "Mezza risposta")
    repo.addFailedRun(cid, turn.assistantId, 1, 2, "failed", "errore finto", interrupted = InterruptedTurn())
    val exchange = repo.exchanges(cid, null).single()
    assertEquals("Domanda finta", exchange.question)
    assertEquals("Mezza risposta\n\n[Nota dell'app: un errore ha interrotto questa risposta prima della fine.]", exchange.answer)
  }

  /** Le righe delle versioni di prima non hanno il segno: con un testo tornano, senza testo non si sa se erano riservate. */
  @Test fun rowsWithoutMarkNeedText() = runBlocking {
    val db = database("righe-vecchie.db")
    val repo = repository(db)
    val cid = repo.createConversation("finta", 1)
    repo.stop(repo.turn(cid, "Con testo", 2), "Pezzo", mark = null)
    val mute = repo.turn(cid, "Senza testo", 3)
    write(db, mute, "timer_crea", ToolOutcome.COMPLETED.name)
    repo.stop(mute, null, mark = null)
    assertEquals(listOf("Con testo"), repo.exchanges(cid, null).map { it.question })
    // Che cosa avesse letto un turno di prima non si sa: nel dubbio, messaggi di altri.
    assertNotNull(repo.interruptedOthersSource(cid, null))
  }

  @Test fun reservedAndResearchRowsStayOut() = runBlocking {
    val db = database("righe-riservate.db")
    val repo = repository(db)
    val cid = repo.createConversation("finta", 1)
    repo.stop(repo.turn(cid, "Riservata", 2), "Testo che non dovrebbe esserci", outcome = "privacy_invalidated", mark = null)
    val research = repo.turn(cid, "Ricerca nelle fonti", 3)
    repo.associateResearch(research, "lavoro-finto", 3)
    repo.stop(research, "Testo che non dovrebbe esserci")
    assertTrue(repo.exchanges(cid, null).isEmpty())
    assertNull(repo.interruptedOthersSource(cid, null))
  }

  @Test fun actionsAreListedByOutcomeAndCapped() = runBlocking {
    val db = database("azioni-elenco.db")
    val repo = repository(db)
    val cid = repo.createConversation("finta", 1)
    val turn = repo.turn(cid, "Fai tante cose finte", 2)
    write(db, turn, "respinta_finta", ToolOutcome.ERROR.name)
    write(db, turn, "sospesa_finta", "DISPATCHED")
    write(db, turn, "segreta_finta", ToolOutcome.COMPLETED.name, """{"password":"parola-di-prova-inventata"}""")
    repeat(7) { write(db, turn, "azione_finta_$it", ToolOutcome.COMPLETED.name, """{"testo":"${"x".repeat(500)}"}""") }
    repeat(2) { write(db, turn, "segreta_finta", ToolOutcome.COMPLETED.name, """{"n":$it}""") }
    repo.stop(turn, "Pezzo")
    val answer = repo.exchanges(cid, null).single().answer
    assertFalse(answer, answer.contains("respinta_finta") || answer.contains("parola-di-prova") || answer.contains("xxx") || answer.contains("{"))
    assertTrue(answer, answer.contains("sospesa_finta (esito non verificato)") && answer.contains("segreta_finta (fatta), 3 volte") && answer.contains("e altre 3"))
    assertTrue("una nota corta: ${answer.length}", answer.length < 500)
  }

  /** Ricordi, impostazioni e personalita' gia' cambiati: si dice che cosa e' cambiato, non come. */
  @Test fun savedNoticesAreToldWithoutTheirText() = runBlocking {
    val db = database("avvisi-nota.db")
    val repo = repository(db)
    val cid = repo.createConversation("finta", 1)
    val turn = repo.turn(cid, "Ricorda una cosa finta", 2)
    fun card(kind: String, text: String) = dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice(id = UUID.randomUUID().toString(), kind = kind, text = text, atMillis = 1)
    assertTrue(repo.appendMemoryNotices(turn.assistantId, listOf(
      card("SAVED", "RICORDO-INVENTATO"),
      card(dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice.KIND_SETTING_CHANGED, "IMPOSTAZIONE-INVENTATA"),
      card(dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice.KIND_PERSONALITY_UPDATED, "CARATTERE-INVENTATO"),
    )))
    repo.stop(turn, "Pezzo")
    val answer = repo.exchanges(cid, null).single().answer
    assertFalse(answer, answer.contains("INVENTAT"))
    listOf("ricordo salvato", "impostazione cambiata", "personalita' cambiata").forEach { assertTrue(answer, answer.contains(it)) }
  }

  /** B2 · Da telefono bloccato si sa che un'azione e' partita, non quale. */
  @Test fun lockedHistoryHidesTheActions() = runBlocking {
    val db = database("fermata-bloccata.db")
    val repo = repository(db)
    val cid = repo.createConversation("finta", 1)
    val turn = repo.turn(cid, "Scrivi a una persona finta", 2)
    write(db, turn, "messaggio_finto", ToolOutcome.COMPLETED.name, """{"a":"PERSONA-FINTA"}""")
    repo.stop(turn, "Pezzo")
    val locked = repo.branch(cid, null, locked = true).exchanges.single().answer
    assertFalse(locked, locked.contains("messaggio_finto") || locked.contains("PERSONA-FINTA"))
    assertTrue(locked, locked.contains("almeno un'azione") && locked.contains("Pezzo"))
  }

  /** «Nuova chat da qui»: la copia ricorda lo scambio fermato e le sue azioni come la chat di partenza. */
  @Test fun branchCopyKeepsTheInterruptedExchange() = runBlocking {
    val db = database("fermata-copia.db")
    val repo = repository(db)
    val cid = repo.createConversation("finta", 1)
    val turn = repo.turn(cid, "Accendi la luce finta", 2)
    write(db, turn, "luce_finta", ToolOutcome.COMPLETED.name)
    repo.stop(turn, null, mark = InterruptedTurn("una mail"))
    val next = repo.turn(cid, "Fatto?", 3)
    repo.complete(next.assistantId, "Si'.", emptyList())
    val copy = (repo.copyBranch(cid, next.assistantId, 10) as CopyResult.Copied).conversationId
    assertEquals(repo.exchanges(cid, null).map { it.question to it.answer }, repo.exchanges(copy, null).map { it.question to it.answer })
    assertEquals(2, repo.exchanges(copy, null).size)
    assertEquals("una mail", repo.interruptedOthersSource(copy, null))
  }
}
