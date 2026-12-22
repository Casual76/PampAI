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
      assertTrue(told, told.contains("gia' fatta") && told.contains(ToolOutcome.COMPLETED.name))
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
    assertNotNull(h.ask(cid, "Accendila di nuovo").answer)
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
    assertEquals("Ripetere questa azione?", title)
    assertTrue(detail, detail!!.contains("luce finta (CAMERA-FINTA)") && detail.contains("L'avevo già fatta prima che la risposta si fermasse"))

    val other = FakeLight()
    val (h2, cid2) = storyStopped("dubbio-si.db", other)
    h2.asksForLight()
    h2.askAndAnswer(cid2, "Accendi la luce in CAMERA-FINTA e raccontami una storia breve", yes = true)
    assertEquals(2, other.runs.get())
  }

  /** «Continua» con argomenti diversi puo' essere il passo dopo o la stessa cosa detta in un altro modo: si chiede. */
  @Test fun continueWithOtherArgumentsAsks() = runBlocking {
    val light = FakeLight()
    val (h, cid) = storyStopped("continua-altro.db", light)
    h.asksForLight("""{"stanza":"camera da letto"}""")
    val (title, detail) = h.askAndAnswer(cid, "Continua", yes = false)
    assertEquals(1, light.runs.get())
    assertEquals("Fare anche questa azione?", title)
    assertTrue(detail, detail!!.contains("simile"))
  }

  /** Fermata mentre l'azione era a meta': non si sa com'e' finita, e «continua» non basta a rifarla. */
  @Test fun continueAfterAnUnknownOutcomeAsks() = runBlocking {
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
    val (_, detail) = h.askAndAnswer(cid, "Continua", yes = true)
    assertTrue(detail, detail!!.contains("non so com'è finita"))
    assertEquals(2, stuck.runs.get())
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
