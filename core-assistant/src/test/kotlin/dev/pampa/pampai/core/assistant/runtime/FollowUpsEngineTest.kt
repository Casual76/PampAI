package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.AiResponse
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AskResult
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.tools.summaryOf
import dev.pampa.pampai.core.assistant.tools.web.ValutaTool
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b3 (tappa 8, § 3.1, § 3.3, § 3.5, § 9.8.1–3) · Sul motore vero ([AssistantEngine.execute] col servizio finto):
 * prompt fermo nella chat, estrazione R38 con `AskInput.followUps` e `strictToolExecution = true`, codice intatto e marcatori
 * fuori dal codice rimossi, tutti i casi bloccati, soglia minima di due e prova diretta di [followUpsApart].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FollowUpsEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var db: PampaiDatabase

  @After fun tearDown() {
    scope.cancel()
    if (::db.isInitialized) runCatching { db.close() }
  }

  private fun harness(name: String, http: AiHttp = AiHttp("test"), holder: RegistryHolder = RegistryHolder()): HistoryHarness {
    context.deleteDatabase(name)
    db = Room.databaseBuilder(context, PampaiDatabase::class.java, name).build()
    return HistoryHarness(context, db, scope, http = http, holder = holder)
  }

  /** Una ricerca sul web finta, col nome di quella vera. */
  private class FakeSearch : AiTool<PampaiToolContext> {
    override val name = "cerca_web"
    override val group = PampaiGroup.ARIA
    override val description = "Ricerca inventata"
    override val parameters = Schema.obj(emptyMap())
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext) = ToolOutput("Una pagina inventata sulle nuvole.")
  }

  private fun searching(): RegistryHolder {
    val registry = ToolRegistry<PampaiToolContext>(listOf(TracedTool(FakeSearch())), listOf(PampaiGroup.ARIA))
    return mockk<RegistryHolder>().also {
      every { it.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
    }
  }

  /** Quanti suggerimenti restano sotto la risposta a [question], in Room e nel `Done`. */
  private suspend fun HistoryHarness.suggestions(chat: Long, question: String, configure: (AssistantRequest) -> AssistantRequest = { it }): Int {
    assertNotNull(question, ask(chat, question, configure).answer)
    val saved = conversations.observeMessages(chat).first().last { it.role == MessageRole.ASSISTANT }.followUps.size
    assertEquals(question, saved, published.filterIsInstance<AssistantState.Done>().last().followUps.size)
    return saved
  }

  private val richAnswer = """
    Ecco la spiegazione di prova.

    ```kotlin
    val nota = "[[segue:Dentro il codice]]"
    ```

    Un paragrafo con [[segue:Nel mezzo]] a metà frase.

    Paragrafo finale.

    [[apri:Meteo]]
    [[segue:Fammi un esempio]]
    [[segue:E per domani?]]
    [[segue:Spiegalo più semplice]]
    [[segue:Quarto suggerimento valido]]
  """.trimIndent()

  @Test fun exchangeRateBlocksFollowUps() = runBlocking {
    val http = mockk<AiHttp>()
    val rate = Json.parseToJsonElement("""{"rates":{"USD":12.34},"date":"2026-01-02"}""")
    coEvery { http.getJson(any(), any()) } returns AiResponse(200, rate, emptyMap(), RateLimitInfo.EMPTY)
    val h = harness("cambio.db", http)
    val cid = h.newChat()
    h.conversations.setLoadedGroups(cid, listOf(PampaiGroup.CALCOLO.id))
    var round = 0
    h.streamHandler = {
      if (round++ == 0) HistoryHarness.toolCall(ValutaTool().name, """{"importo":"10","da":"EUR","a":"USD"}""")
      else listOf(HistoryHarness.text(richAnswer), HistoryHarness.finish())
    }
    assertNotNull(h.ask(cid, "Converti 10 euro in dollari").answer)
    coVerify(exactly = 1) { http.getJson(match { "from=EUR&to=USD" in it }, any()) }
    assertEquals(FollowUpPolicy.COUNT, h.askInputs.last().followUps)
    val saved = h.conversations.observeMessages(cid).first().last { it.role == MessageRole.ASSISTANT }
    val done = h.published.filterIsInstance<AssistantState.Done>().last()
    assertTrue("Seguiti salvati dopo una lettura web", saved.followUps.isEmpty())
    assertTrue("Seguiti mostrati dopo una lettura web", done.followUps.isEmpty())
  }

  /** Una ricerca sul web o un allegato tolgono i suggerimenti alla loro risposta, non a quelle dopo. */
  @Test fun whatWasReadBeforeKeepsTheNextSuggestions() = runBlocking {
    val h = harness("seguiti-dopo-lettura.db", holder = searching())
    val web = h.newChat()
    var round = 0
    h.streamHandler = {
      if (round++ == 0) HistoryHarness.toolCall("cerca_web") else listOf(HistoryHarness.text(richAnswer), HistoryHarness.finish())
    }
    assertEquals("la ricerca", 0, h.suggestions(web, "Cerca sul web le nuvole"))
    assertEquals("la ricerca è girata", listOf("cerca_web"), h.askInputs.last().toolContext.traces.map { it.name })
    assertEquals("dopo la ricerca", FollowUpPolicy.COUNT, h.suggestions(web, "E la pioggia?"))
    val attached = h.newChat()
    val doc = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "nota.pdf", "%PDF-1.4\n1 0 obj\nendobj".toByteArray())
    assertEquals("l'allegato", 0, h.suggestions(attached, "Leggi l'allegato") { it.copy(attachments = listOf(doc)) })
    assertEquals("dopo l'allegato", FollowUpPolicy.COUNT, h.suggestions(attached, "E la pioggia?"))
  }

  /** Un testo condiviso li toglie finché è in vista, non solo alla sua risposta. */
  @Test fun aSharedTextInViewKeepsSuggestionsAway() = runBlocking {
    val h = harness("seguiti-dopo-condiviso.db")
    val cid = h.newChat()
    h.streamHandler = { listOf(HistoryHarness.text(richAnswer), HistoryHarness.finish()) }
    assertEquals("prima", FollowUpPolicy.COUNT, h.suggestions(cid, "Spiegami le nuvole"))
    assertEquals("il testo", 0, h.suggestions(cid, "Riassumi\n\n> Un testo inventato.") { it.copy(source = "share", words = "Riassumi") })
    assertEquals("dopo il testo", 0, h.suggestions(cid, "E la pioggia?"))
  }

  private fun assertNoProseSegue(text: String, label: String) {
    assertTrue("$label: il codice tiene il suo segue: $text", "[[segue:Dentro il codice]]" in text)
    val withoutCode = text.replace("[[segue:Dentro il codice]]", "")
    assertFalse("$label: nessun [[segue: fuori dal codice: $withoutCode", "[[segue:" in withoutCode)
    assertFalse("$label: quello a metà frase sparisce: $withoutCode", "Nel mezzo" in withoutCode)
  }

  /** § 3.1, § 3.3 · Nella stessa chat il prompt di sistema resta identico fra semplice, allegato e condivisione. */
  @Test fun samePromptWithAttachmentAndShare() = runBlocking {
    val h = harness("seguiti-prompt.db")
    val cid = h.newChat()
    h.streamHandler = { listOf(HistoryHarness.text("Risposta inventata numero ${h.streamRequests.size}."), HistoryHarness.finish()) }
    val doc = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "nota-finta.pdf", "%PDF-1.4\n1 0 obj\nendobj".toByteArray())
    assertNotNull(h.ask(cid, "Una domanda semplice").answer)
    assertNotNull(h.ask(cid, "Leggi l'allegato") { it.copy(attachments = listOf(doc)) }.answer)
    assertNotNull(h.ask(cid, "Testo condiviso da un'altra app") { it.copy(source = "share", shareConfirmed = false) }.answer)
    assertNotNull(h.ask(cid, "Un'altra domanda semplice").answer)
    val systems = h.streamRequests.map { (it.messages.first() as Message.System).text }
    assertEquals(4, systems.size)
    assertEquals("lo stesso prompt di sistema in tutta la chat", 1, systems.distinct().size)
    assertTrue(FollowUpPolicy.AVAILABLE)
    assertTrue("sulla R38 la riga c'e' in chat di testo", PromptBuilder.FOLLOW_UPS_LINE in systems.first())
  }

  /**
   * § 9.8.1 · Motore vero: blocco finale `[[apri:Meteo]]` + 4 `[[segue:…]]` + 1 nel codice + 1 a metà frase → Room e `Done`
   * hanno solo `apri` nei chip, i primi 3 seguiti, codice intatto, niente `[[segue:` fuori dal codice, `AskInput.followUps == 3`
   * e `strictToolExecution == true` (conferma E-5 senza aprire `AriaChips.accepts` a `segue`).
   */
  @Test fun engineExtractsThreeFollowUpsCleanText() = runBlocking {
    val h = harness("seguiti-ok.db")
    val cid = h.newChat()
    h.streamHandler = { listOf(HistoryHarness.text(richAnswer), HistoryHarness.finish()) }
    val exec = h.ask(cid, "Spiegami le nuvole")
    assertNotNull(exec.answer)

    val input = h.askInputs.last()
    assertEquals("AskInput.followUps == 3", FollowUpPolicy.COUNT, input.followUps)
    assertTrue("strictToolExecution resta vero", input.strictToolExecution)
    assertEquals(ChipParser.KnownTypes, input.chipTypes)
    assertFalse("E-5: AriaChips.accepts resta stretto senza segue", AriaChips.accepts(AnswerChip("segue", "Fammi un esempio")))

    val saved = h.conversations.observeMessages(cid).first().last { it.role == MessageRole.ASSISTANT }
    val done = h.published.filterIsInstance<AssistantState.Done>().last()
    val expectedChips = listOf(AnswerChip("apri", "Meteo"))
    val expectedFollowUps = listOf("Fammi un esempio", "E per domani?", "Spiegalo più semplice")

    assertEquals(expectedChips, saved.chips)
    assertEquals(expectedFollowUps, saved.followUps.map { it.value })
    assertEquals(expectedChips, done.chips)
    assertEquals(expectedFollowUps, done.followUps.map { it.value })
    assertEquals(saved.text, done.answer)
    assertEquals(saved.text, exec.answer)
    assertNoProseSegue(saved.text, "Room")
    assertNoProseSegue(done.answer, "Done")
    assertFalse("il quarto seguito non resta nel testo", "Quarto suggerimento valido" in saved.text)

    // Anche l'anello del contesto (`estimateContext`) usa lo stesso `AskInput.followUps` e `strictToolExecution = true`.
    h.engine.estimateContext(cid)
    val estOn = h.askInputs.last()
    assertEquals(FollowUpPolicy.COUNT, estOn.followUps)
    assertTrue(estOn.strictToolExecution)
    h.pampai = h.pampai.copy(followUps = false)
    h.engine.estimateContext(cid)
    val estOff = h.askInputs.last()
    assertEquals(0, estOff.followUps)
    assertTrue(estOff.strictToolExecution)
  }

  /**
   * § 9.8.2 · Motore vero sui 7 casi bloccati: lettura esterna (`app_collegate`), allegato, voce, overlay, bloccato,
   * interruttore spento, turno privato → `followUps` vuoti in Room e `Done`, zero `segue` in `chips`, zero `[[segue:` fuori dal
   * codice nel testo salvato; `AskInput.followUps == 0` SOLO a voce, overlay e interruttore spento (`3` negli altri casi).
   */
  @Test fun engineDropsFollowUpsOnBlockedCases() = runBlocking {
    val h = harness("seguiti-bloccati.db")
    val doc = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "nota.pdf", "%PDF-1.4\n1 0 obj\nendobj".toByteArray())

    suspend fun verifyBlocked(
      label: String,
      expectedInputFollowUps: Int,
      setup: () -> Unit = {},
      configure: (AssistantRequest) -> AssistantRequest = { it },
      stream: suspend () -> List<dev.antigravity.fluidengine.ai.provider.ChatDelta> = {
        listOf(HistoryHarness.text(richAnswer), HistoryHarness.finish())
      },
    ) {
      h.pampai = h.pampai.copy(followUps = true)
      h.turnPrivacy = { q -> h.publicTurn(q) }
      setup()
      h.streamHandler = { stream() }
      val cid = h.newChat("caso-$label")
      val beforeDone = h.published.size
      val exec = h.ask(cid, "Domanda per $label", configure)
      assertNotNull("$label deve concludersi", exec.answer)
      val input = h.askInputs.last()
      assertEquals("$label: AskInput.followUps", expectedInputFollowUps, input.followUps)
      assertTrue("$label: strictToolExecution", input.strictToolExecution)
      val saved = h.conversations.observeMessages(cid).first().last { it.role == MessageRole.ASSISTANT }
      val done = h.published.drop(beforeDone).filterIsInstance<AssistantState.Done>().last()
      assertEquals("$label: Room followUps vuoti", emptyList<AnswerChip>(), saved.followUps)
      assertEquals("$label: Done followUps vuoti", emptyList<AnswerChip>(), done.followUps)
      assertTrue("$label: zero segue in Room chips", saved.chips.none { it.id == FollowUpPolicy.FOLLOW_UP_ID })
      assertTrue("$label: zero segue in Done chips", done.chips.none { it.id == FollowUpPolicy.FOLLOW_UP_ID })
      assertNoProseSegue(saved.text, "$label Room")
      assertNoProseSegue(done.answer, "$label Done")
    }

    // 1. Lettura esterna (`app_collegate`)
    var toolRound = 0
    verifyBlocked(
      label = "lettura_esterna",
      expectedInputFollowUps = FollowUpPolicy.COUNT,
      stream = {
        if (toolRound++ == 0) HistoryHarness.toolCall("app_collegate")
        else listOf(HistoryHarness.text(richAnswer), HistoryHarness.finish())
      },
    )
    // 2. Allegato
    verifyBlocked(
      label = "allegato",
      expectedInputFollowUps = FollowUpPolicy.COUNT,
      configure = { it.copy(attachments = listOf(doc)) },
    )
    // 3. Voce
    verifyBlocked(
      label = "voce",
      expectedInputFollowUps = 0,
      configure = { it.copy(mode = AskMode.VOICE) },
    )
    // 4. Overlay
    verifyBlocked(
      label = "overlay",
      expectedInputFollowUps = 0,
      configure = { it.copy(surface = Surface.SESSION) },
    )
    // 5. Telefono bloccato (in app: AskInput.followUps == 3, ma afterTurn li scarta)
    verifyBlocked(
      label = "bloccato",
      expectedInputFollowUps = FollowUpPolicy.COUNT,
      configure = { it.copy(locked = true) },
    )
    // 6. Interruttore spento (AskInput.followUps == 0 e prompt senza FOLLOW_UPS_LINE)
    verifyBlocked(
      label = "spento",
      expectedInputFollowUps = 0,
      setup = { h.pampai = h.pampai.copy(followUps = false) },
    )
    val offSystem = (h.streamRequests.last().messages.first() as Message.System).text
    assertFalse("con interruttore spento niente riga nel prompt", PromptBuilder.FOLLOW_UPS_LINE in offSystem)
    // 7. Turno privato
    val privateItem = RetrievedProfile(ProfileItem("p-priv", "cv.grades", "8", "OBSERVATION", "job-1", 1_000L), emptyList(), emptyList())
    verifyBlocked(
      label = "privato",
      expectedInputFollowUps = FollowUpPolicy.COUNT,
      setup = { h.turnPrivacy = { q -> h.publicTurn(q, profile = listOf(privateItem), block = "dato privato di prova") } },
    )
  }

  /** § 9.8.2 · Prova diretta di [followUpsApart] su un `AskResult` scritto a mano con `segue` in `chips` e nel testo. */
  @Test fun followUpsApartStripsChipsAndProse() {
    val log = AiRequestLog(
      startedAtMillis = 1L, question = "Domanda", mode = AskMode.TEXT, provider = ProviderId.GROQ,
      model = "chat-finto", switchedTo = emptyList(), groups = emptyList(), classifierUsed = false,
      tools = emptyList(), steps = 1, usage = null, durationMillis = 10L, outcome = "ok",
      error = null, rateLimit = null, waitedSeconds = 0,
    )
    val dirty = AskResult(
      answer = "Prima [[segue:Fuori]]\n\n```kotlin\nval a = \"[[segue:In blocco]]\"\n```\n\nInline `[[segue:In linea]]` e [[segue:Altro]].",
      chips = listOf(AnswerChip("apri", "Meteo"), AnswerChip("segue", "Chip spurio")),
      provider = ProviderId.GROQ,
      usage = null,
      toolsUsed = emptyList(),
      log = log,
      tierReached = dev.antigravity.fluidengine.ai.provider.ModelTier.CHAT,
      followUps = listOf(AnswerChip("segue", "Uno valido"), AnswerChip("segue", "Due valido"), AnswerChip("segue", "Apri MiaApp")),
    )
    val allowed = followUpsApart(dirty, before = true, facts = FollowUpPolicy.TurnFacts(), question = "Domanda", appNames = listOf("MiaApp"))
    assertEquals(listOf(AnswerChip("apri", "Meteo")), allowed.chips)
    assertEquals(listOf("Uno valido", "Due valido"), allowed.followUps.map { it.value })
    assertFalse("[[segue:Fuori]]" in allowed.answer)
    assertFalse("[[segue:Altro]]" in allowed.answer)
    assertTrue("blocco codice preservato", "[[segue:In blocco]]" in allowed.answer)
    assertTrue("codice in linea preservato", "`[[segue:In linea]]`" in allowed.answer)

    val blocked = followUpsApart(dirty, before = false, facts = FollowUpPolicy.TurnFacts(), question = "Domanda", appNames = emptyList())
    assertEquals(listOf(AnswerChip("apri", "Meteo")), blocked.chips)
    assertEquals(emptyList<AnswerChip>(), blocked.followUps)
    assertFalse("[[segue:Fuori]]" in blocked.answer)
    assertTrue("[[segue:In blocco]]" in blocked.answer)

    // I `segue` rimossi da `chips` non vengono mai promossi a suggerimenti.
    val onlyDirtyChips = dirty.copy(
      chips = listOf(AnswerChip("segue", "Non promuovere 1"), AnswerChip("segue", "Non promuovere 2")),
      followUps = emptyList(),
    )
    val promotedCheck = followUpsApart(onlyDirtyChips, before = true, facts = FollowUpPolicy.TurnFacts(), question = "Domanda", appNames = emptyList())
    assertEquals(emptyList<AnswerChip>(), promotedCheck.chips)
    assertEquals(emptyList<AnswerChip>(), promotedCheck.followUps)
  }

  /** § 9.8.3 · Uno solo valido dopo `FollowUpPolicy.clean` → `followUps` vuoto sia in Room sia nel `Done`. */
  @Test fun singleValidFollowUpIsDropped() = runBlocking {
    val h = harness("seguiti-uno-solo.db")
    val cid = h.newChat()
    val oneValid = """
      Ecco la risposta.

      [[apri:Meteo]]
      [[segue:Solo questo resta]]
      [[segue:Apri Fluidify]]
    """.trimIndent()
    h.streamHandler = { listOf(HistoryHarness.text(oneValid), HistoryHarness.finish()) }
    assertNotNull(h.ask(cid, "Dimmi qualcosa").answer)
    val saved = h.conversations.observeMessages(cid).first().last { it.role == MessageRole.ASSISTANT }
    val done = h.published.filterIsInstance<AssistantState.Done>().last()
    assertEquals(listOf(AnswerChip("apri", "Meteo")), saved.chips)
    assertEquals(emptyList<AnswerChip>(), saved.followUps)
    assertEquals(emptyList<AnswerChip>(), done.followUps)
  }
}
