package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.chat.ComposerActionKind
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.prompt.PromptContext
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.web.CercaWebTool
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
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
 * F12.pampai.6c (C7) · La pillola «Cerca sul web»: una riga sola nel contesto in coda (il prompt di sistema resta quello
 * di prima, byte per byte), il gruppo del web montato nel primo giro, la ricerca automatica intatta senza pillola, e con
 * «Solo modelli gratuiti» (PA-06) nessuna richiesta a pagamento: il plugin web di OpenRouter si ferma prima dell'invio e
 * la ricerca ripiega sul motore pubblico. Dati inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ForceWebSearchTest {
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

  private fun sample(force: Boolean) = PromptContext(
    nowLabel = "2026-12-14 (lun), lunedì 14 dicembre 2026, ore 10:00, fuso Europe/Rome",
    language = "it",
    memoryBlock = "- abita a Borgo di Prova",
    connectedApps = "- Casa: le aree di prova",
    surface = Surface.APP,
    mode = AskMode.TEXT,
    actionsEnabled = true,
    loadedCategories = listOf("web"),
    maxSteps = 8,
    screenNote = null,
    attachmentsNote = null,
    conversationTitle = "Una gita inventata",
    forceWebSearch = force,
  )

  private fun lastUser(request: ChatRequest) = (request.messages.last { it is Message.User } as Message.User).text
  private fun ChatRequest.toolNames() = tools.map { it.name }

  @Test fun forceWebSearchAddsTurnContextLineOnly() {
    val off = sample(force = false)
    val on = sample(force = true)
    assertEquals("il prompt di sistema non cambia di un byte", PromptBuilder.buildSystem(off), PromptBuilder.buildSystem(on))
    assertFalse(PromptBuilder.buildSystem(on).contains(PromptBuilder.FORCE_WEB_SEARCH_LINE))
    val without = PromptBuilder.buildTurnContext(off)
    val with = PromptBuilder.buildTurnContext(on)
    assertFalse(without.contains(PromptBuilder.FORCE_WEB_SEARCH_LINE))
    val line = with.lines().indexOf(PromptBuilder.FORCE_WEB_SEARCH_LINE)
    val memory = with.lines().indexOf(PromptBuilder.MEMORY_HEADER)
    assertTrue("la riga c'e': $with", line >= 0)
    assertTrue("la riga sta prima dei ricordi: $with", memory > line)
    // Una riga in piu' e basta: tolta, il contesto e' quello senza pillola.
    assertEquals(without, with.lines().filterNot { it == PromptBuilder.FORCE_WEB_SEARCH_LINE }.joinToString("\n"))
    // Nella storia la riga resta (dice perche' quella risposta ha cercato), i ricordi no.
    assertTrue(PromptBuilder.strippedTurnContext(on).contains(PromptBuilder.FORCE_WEB_SEARCH_LINE))
    assertFalse(PromptBuilder.strippedTurnContext(on).contains(PromptBuilder.MEMORY_HEADER))
  }

  @Test fun forceWebSearchPreloadsWebTools() = runBlocking {
    val h = HistoryHarness(context, database("pillola-web.db"), scope)
    val question = "quanto e' alto il Monte Bianco adesso"
    assertNotNull(h.ask(h.newChat("senza"), question).answer)
    val plain = h.streamRequests.single()
    assertNotNull(h.ask(h.newChat("con"), question) { it.copy(forceWebSearch = true) }.answer)
    val forced = h.streamRequests.last()
    assertTrue("cerca_web montato nel primo giro: ${forced.toolNames()}", "cerca_web" in forced.toolNames())
    assertTrue("leggi_pagina con lui: ${forced.toolNames()}", "leggi_pagina" in forced.toolNames())
    assertTrue(PampaiGroup.WEB in h.askInputs.last().preselectedGroups.orEmpty())
    assertTrue(lastUser(forced).contains(PromptBuilder.FORCE_WEB_SEARCH_LINE))
    assertFalse(lastUser(plain).contains(PromptBuilder.FORCE_WEB_SEARCH_LINE))
    // Il prompt di sistema e' lo stesso con e senza pillola.
    assertEquals((plain.messages.first() as Message.System).text, (forced.messages.first() as Message.System).text)
    // PA-03: la validazione stretta resta accesa.
    assertTrue(h.askInputs.all { it.strictToolExecution })
  }

  @Test fun autoWebSearchStillWorksWithoutPill() = runBlocking {
    val h = HistoryHarness(context, database("web-automatico.db"), scope)
    assertNotNull(h.ask(h.newChat(), "cerca su wikipedia chi era Galileo Galilei").answer)
    val request = h.streamRequests.single()
    assertTrue("la ricerca automatica di prima: ${request.toolNames()}", "cerca_web" in request.toolNames())
    assertFalse(lastUser(request).contains(PromptBuilder.FORCE_WEB_SEARCH_LINE))
    assertTrue(h.askInputs.all { it.strictToolExecution })
  }

  @Test fun forceWebSearchFreeOnlyFallsBackToPublicWeb() = runBlocking {
    val page = """<html><body><div class="result"><a class="result__a" href="https://esempio.invalid/monte">Monte di prova</a>
      <div class="result__snippet">Una pagina inventata per la prova.</div></div></body></html>"""
    val fetched = AtomicInteger()
    val tool = CercaWebTool { fetched.incrementAndGet(); Jsoup.parse(page) }
    val sent = AtomicInteger()
    val inner = mockk<ChatProvider>()
    every { inner.id } returns ProviderId.OPENROUTER
    coEvery { inner.complete(any()) } answers { sent.incrementAndGet(); error("nessuna richiesta deve partire") }
    val settings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
    val guard = FreeOnlyGuard({ settings }, { null }, { 1_000L })
    val ready = guard.wrap(ReadyProvider(inner, "vendor/gratis:free", null, "vendor/gratis:free", "vendor/gratis:free", null))
    val ctx = mockk<PampaiToolContext>(relaxed = true).also { c ->
      every { c.provider } returns ready
      every { c.webSearchViaProvider } returns true
    }
    val out = tool.run(JsonObject(mapOf("domanda" to JsonPrimitive("altezza del Monte di prova"))), ctx)
    assertEquals("0 richieste a OpenRouter col plugin web a pagamento", 0, sent.get())
    assertEquals("il motore pubblico risponde", 1, fetched.get())
    assertFalse("non e' un errore: $out", out.isError)
    assertTrue(out.text.contains("Monte di prova"))

    // Un tentativo rifiutato prima del trasporto (P-37) non annulla la ricerca: ripiega lo stesso.
    val denied = mockk<ChatProvider>()
    every { denied.id } returns ProviderId.GEMINI
    coEvery { denied.complete(any()) } throws ProviderAdmissionDenied("selection_changed")
    val deniedCtx = mockk<PampaiToolContext>(relaxed = true).also { c ->
      every { c.provider } returns ReadyProvider(denied, "gemini-di-prova", null, "gemini-di-prova", "gemini-di-prova", null)
      every { c.webSearchViaProvider } returns true
    }
    val again = tool.run(JsonObject(mapOf("domanda" to JsonPrimitive("altezza del Monte di prova"))), deniedCtx)
    assertFalse("ripiego, non annullamento: $again", again.isError)
    assertEquals(2, fetched.get())
  }

  @Test fun composerActionsHaveNoThinkMore() {
    assertEquals("oggi solo «Cerca sul web»", listOf(ComposerActionKind.WebSearch), ComposerActionKind.available)
    assertEquals(setOf(".21a", ".21b", ".25", ".26"), ComposerActionKind.entries.filterNot { it.shipped }.map { it.phase }.toSet())
    // DC-3: nessuna azione del campo per pensare di piu'.
    assertTrue(ComposerActionKind.entries.none { it.label.contains("Pensa", ignoreCase = true) || it.id.contains("pensa") })
    assertEquals(ComposerActionKind.WebSearch, ComposerActionKind.of("cerca-web"))
  }

  @Test fun groqWebSearchWorksWithModelPolicy() = runBlocking {
    val h = HistoryHarness(context, database("groq-web-policy.db"), scope, providerId = ProviderId.GROQ, chatModel = "llama-3.3-70b-versatile")
    coEvery { h.remote.isEnabled(dev.pampa.pampai.core.assistant.remote.PampaiFlags.WebSearch) } returns true
    val citations = listOf(
      dev.antigravity.fluidengine.ai.provider.Citation("https://www.wikipedia.org/wiki/Firenze", "Firenze - Wikipedia"),
      dev.antigravity.fluidengine.ai.provider.Citation("https://vertexaisearch.cloud.google.com/grounding-api-redirect/prova", "ansa.it"),
      dev.antigravity.fluidengine.ai.provider.Citation("https://openfreemap.org/", "OpenFreeMap"),
    )
    h.webSearchHandler = { req ->
      // Simula GroqProvider.effectiveRequest (P-41): il trasporto usa GroqProvider.SEARCH_MODEL.
      req.beforeDispatch(
        dev.antigravity.fluidengine.ai.provider.ProviderDispatch(
          provider = ProviderId.GROQ,
          model = dev.antigravity.fluidengine.ai.provider.GroqProvider.SEARCH_MODEL,
          resolved = dev.antigravity.fluidengine.ai.provider.ReasoningLevel.NONE,
          effective = "none",
          support = "exact",
        ),
      )
      dev.antigravity.fluidengine.ai.provider.ChatTurn(
        message = Message.Assistant("Firenze e' il capoluogo della Toscana."),
        finishReason = dev.antigravity.fluidengine.ai.provider.FinishReason.STOP,
        usage = dev.antigravity.fluidengine.ai.provider.Usage(10, 10, 20),
        rateLimit = dev.antigravity.fluidengine.ai.net.RateLimitInfo.EMPTY,
        citations = citations,
      )
    }
    var round = 0
    h.streamHandler = {
      round++
      if (round == 1) {
        listOf(
          dev.antigravity.fluidengine.ai.provider.ChatDelta.ToolCallPart(0, "call-web", "cerca_web", """{"domanda":"Firenze"}"""),
          dev.antigravity.fluidengine.ai.provider.ChatDelta.Finish(
            dev.antigravity.fluidengine.ai.provider.FinishReason.TOOL_CALLS,
            dev.antigravity.fluidengine.ai.provider.Usage(10, 10, 20),
            dev.antigravity.fluidengine.ai.net.RateLimitInfo.EMPTY,
          ),
        )
      } else {
        listOf(
          dev.antigravity.fluidengine.ai.provider.ChatDelta.Text("Ecco le informazioni su Firenze."),
          dev.antigravity.fluidengine.ai.provider.ChatDelta.Finish(
            dev.antigravity.fluidengine.ai.provider.FinishReason.STOP,
            dev.antigravity.fluidengine.ai.provider.Usage(10, 10, 20),
            dev.antigravity.fluidengine.ai.net.RateLimitInfo.EMPTY,
          ),
        )
      }
    }
    val cid = h.newChat("groq-web")
    val policy = ModelPolicy(ExactModel(ProviderId.GROQ, "llama-3.3-70b-versatile"))
    val res = h.ask(cid, "Cerca Firenze sul web") { it.copy(forceWebSearch = true, modelPolicy = policy) }
    assertEquals("Ecco le informazioni su Firenze.", res.answer)
    assertTrue("cerca_web ha chiamato il provider con webSearch=true", h.completeRequests.any { it.webSearch })
    val answerId = h.conversations.activeLeaf(cid)!!
    val saved = h.conversations.runFor(cid, answerId)!!
    assertEquals(listOf("wikipedia.org", "ansa.it", "openfreemap.org"), saved.sources.web.map { it.domain })
  }

  private val ToolOutput.isError: Boolean get() = result?.outcome == ToolOutcome.ERROR
}
