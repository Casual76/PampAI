package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.RemoteHost
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.durable.ResearchEvidence
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.ResearchModel
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchRunner
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.ResearchTransport
import dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
 * L'anello del contesto, sul motore vero di PampAI: Room, prompt, orchestratore dell'engine, storia riletta dal disco.
 * Finti solo i servizi (le risposte arrivano da un `ChatProvider` di prova, nessuna rete) e le fonti delle app collegate.
 *
 * Queste prove compilano anche sul codice di prima (usano solo `execute`, `estimateContext`, i passaggi salvati e la riga
 * del contatore): li' cadono, e dicono perche' l'anello segnava 0.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContextRingTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private val gemini = ExactModel(ProviderId.GEMINI, "gemini-3.5-flash")
  private val geminiWindow = 1_048_576

  private class Clock : ResearchClock {
    override fun wall() = System.currentTimeMillis()
    override fun tick() = System.nanoTime() / 1_000_000
  }

  /** Nessuna app collegata: le fonti non rispondono mai, e nessuna domanda di queste prove le chiama. */
  private object NoSources : ResearchTransport {
    override suspend fun hosts(): List<RemoteHost> = emptyList()
    override suspend fun typed(host: RemoteHost) = false
    override suspend fun call(host: RemoteHost, tool: String, args: JsonObject): RemoteResult.Done = error("nessuna fonte nelle prove del contesto")
  }

  /** Un servizio finto: risponde una frase, e dice (o no) quanti token ha usato. */
  private class FakeService(val id: ProviderId) {
    var usage: Usage? = null
    val requests = java.util.Collections.synchronizedList(mutableListOf<ChatRequest>())
    val provider: ChatProvider = mockk<ChatProvider>().also { p ->
      every { p.id } returns id
      coEvery { p.complete(any()) } coAnswers {
        requests += firstArg<ChatRequest>()
        ChatTurn(Message.Assistant("{}"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      }
      every { p.stream(any()) } answers {
        requests += firstArg<ChatRequest>()
        flow {
          emit(ChatDelta.Text("Ecco la risposta di prova."))
          emit(ChatDelta.Finish(FinishReason.STOP, usage, RateLimitInfo.EMPTY))
        }
      }
    }
  }

  private inner class Fixture(
    /** Il modello scelto per la conversazione (il menu del modello). */
    val policy: ModelPolicy,
    /** I servizi nell'ordine delle impostazioni, con i loro cataloghi. */
    private val catalogues: Map<ProviderId, ModelCatalogue?>,
    private val defaultModels: Map<ProviderId, String>,
  ) : AutoCloseable {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val clock = Clock()
    val cache = VerifiedSourceReceiptCache(clock)
    val foundation = DurableFoundation(db, cache)
    val budget = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = cache), db)
    val setup = ResearchSetup(context, foundation, budget)
    val connections = ResearchConnections(context, foundation)
    val sources = ResearchSources(NoSources, foundation, cache, clock, connections)
    val profile = ResearchProfile(foundation, sources, clock, setup)
    val researchModel = object : ResearchModel {
      override suspend fun generate(policy: ModelPolicy, objective: String, evidence: List<ResearchEvidence>, guard: suspend () -> Unit): String = error("nessuna ricerca")
    }
    val runner = ResearchRunner(foundation, sources, budget, researchModel, setup, clock, profile)
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val services = catalogues.keys.associateWith { FakeService(it) }
    private fun ready(id: ProviderId) = ReadyProvider(services.getValue(id).provider, defaultModels.getValue(id), "unused", null, catalogue = catalogues[id])
    /** Il menu del modello: le prove lo cambiano a meta' per vedere la finestra seguire la scelta. */
    val selection = mockk<ModelSelection>(relaxed = true)
    val engine: AssistantEngine

    init {
      val settings = mockk<AiSettingsStore>()
      coEvery { settings.current() } returns AiSettings(enabled = true)
      val appSettings = mockk<dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore>()
      coEvery { appSettings.current() } returns dev.pampa.pampai.core.assistant.settings.PampaiSettings(quickCommands = false)
      val remote = mockk<dev.pampa.pampai.core.assistant.remote.RemoteSwitches>(relaxed = true)
      coEvery { remote.stopMessage() } returns null
      every { selection.state } returns MutableStateFlow(ModelPickerState(last = policy))
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      every { runtime.attach(any(), any()) } returns true
      every { runtime.modelSelection } returns selection
      coEvery { runtime.preflight(any()) } returns Unit
      val factory = mockk<ProviderFactory>()
      coEvery { factory.ordered(any()) } returns catalogues.keys.map { ready(it) }
      coEvery { factory.build(any(), any()) } answers { firstArg<ProviderId>().takeIf { it in services }?.let { ready(it) } }
      engine = AssistantEngine(context, runtime, RegistryHolder(), factory, settings, appSettings, repo, MemoryRepository(db.memories()),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        dev.pampa.pampai.core.assistant.screen.ScreenContextStore(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        remote, mockk(relaxed = true), OperationLedger(db), mockk(relaxed = true), budget, ResearchForeground(runner, setup, profile, connections))
    }

    suspend fun conversation(): Long = repo.createConversation("prova del contesto", 1).also { repo.rename(it, "prova del contesto", auto = true) }

    suspend fun ask(cid: Long, question: String, attachments: List<PendingAttachment> = emptyList()) =
      engine.execute(AssistantRequest(cid, question, AskMode.TEXT, attachments = attachments, modelPolicy = policy), 1).also {
        assertNotNull("la domanda di prova deve avere una risposta (fallita: ${it.failure}, fermata: ${it.cancelled})", it.answer)
      }

    suspend fun lastRun(cid: Long): Run = repo.observeRuns(cid).first().maxBy { it.id }

    override fun close() { db.close() }
  }

  private fun geminiFixture() = Fixture(
    ModelPolicy(gemini),
    mapOf(ProviderId.GEMINI to ModelCatalogue(listOf(ModelInfo(gemini.model, "Gemini Flash", ModelKind.CHAT, contextWindow = geminiWindow,
      supportsVision = true, supportsDocuments = true, visionVerified = true)), emptyList())),
    mapOf(ProviderId.GEMINI to gemini.model),
  )

  /** L'intestazione di un PNG vero (firma e IHDR): basta per sapere quanto e' grande la foto. */
  private fun photo(width: Int = 1600, height: Int = 1200): PendingAttachment {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
    out.write(byteArrayOf(0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52))
    fun int(v: Int) = out.write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()))
    int(width); int(height)
    out.write(byteArrayOf(8, 2, 0, 0, 0, 0, 0, 0, 0))
    out.write(ByteArray(2_000) { (it % 251).toByte() })
    return PendingAttachment(AttachmentKind.IMAGE, "image/png", "foto.png", out.toByteArray())
  }

  /** Un PDF di [pages] pagine: gli oggetti pagina ci sono davvero, il contenuto no. */
  private fun pdf(pages: Int): PendingAttachment {
    val text = buildString {
      append("%PDF-1.4\n")
      append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
      append("2 0 obj << /Type /Pages /Count $pages >> endobj\n")
      repeat(pages) { append("${it + 3} 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >> endobj\n") }
      append("trailer << /Root 1 0 R >>\n%%EOF\n")
    }
    return PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "relazione.pdf", text.toByteArray(Charsets.ISO_8859_1))
  }

  @Test fun `foto allegata - dopo la risposta il contesto salvato e' quello vero del servizio`() = runBlocking {
    geminiFixture().use { f ->
      val cid = f.conversation()
      f.services.getValue(ProviderId.GEMINI).usage = Usage(promptTokens = 12_345, completionTokens = 655, totalTokens = 13_000)
      f.ask(cid, "Cosa c'e' in questa foto?", listOf(photo()))
      val run = f.lastRun(cid)
      println("contesto salvato dopo la foto: ${run.contextTokens} su ${run.contextWindow}")
      // Il servizio ha detto quanto ha letto (12.345) e scritto (655): e' quello che il modello ha visto.
      assertEquals(13_000, run.contextTokens)
      assertEquals(geminiWindow, run.contextWindow)
      // Alla domanda dopo la foto si rimanda: il contatore non puo' dire 0.
      val next = f.engine.estimateContext(cid)!!
      val line = ContextMeter.label(next)
      println("contatore prima della domanda dopo: $line")
      assertFalse("il contatore segna 0: $line", Regex("(^|[^<\\d])0%").containsMatchIn(line))
    }
  }

  @Test fun `pdf e domanda lunga - si contano nella stima, anche quando il pdf si rimanda`() = runBlocking {
    geminiFixture().use { f ->
      // Il servizio non dice quanti token ha usato: resta la stima, e la stima deve contare tutto.
      val base = f.engine.estimateContext(null)!!.tokens
      val cid = f.conversation()
      val question = "Riassumi la relazione allegata punto per punto. " + "Tieni conto di ogni capitolo e di ogni tabella. ".repeat(290)
      val questionTokens = question.length / 4
      val pages = 30
      // Il minimo che un PDF di 30 pagine costa a Gemini: 258 token a pagina (i modelli 3 ne contano di piu').
      val pdfTokens = pages * 258
      f.ask(cid, question, listOf(pdf(pages)))
      val saved = f.lastRun(cid).contextTokens!!
      println("base $base, salvato $saved, domanda ~$questionTokens, pdf >= $pdfTokens")
      assertTrue("la domanda e il PDF non sono nella stima: $saved contro base $base", saved - base >= questionTokens + pdfTokens)
      // La domanda dopo: storia con la domanda lunga, e il PDF che si rimanda.
      val next = f.engine.estimateContext(cid)!!.tokens
      println("prima della domanda dopo: $next")
      assertTrue("il PDF rimandato non e' contato: $next contro base $base", next - base >= questionTokens + pdfTokens)
    }
  }

  @Test fun `chat lunga su Gemini - il contatore non segna 0`() = runBlocking {
    geminiFixture().use { f ->
      val cid = f.conversation()
      repeat(6) { i ->
        val turn = f.repo.startTurn(cid, Anchor.Continue, "Domanda $i: " + "come si organizza un viaggio in treno in Toscana? ".repeat(24), AskMode.TEXT, emptyList(), 10L + i * 10)
        f.repo.complete(turn.assistantId, "Risposta $i: " + "Si parte da Firenze, poi Siena e Lucca, con i regionali. ".repeat(44), emptyList())
      }
      val estimate = f.engine.estimateContext(cid)!!
      val line = ContextMeter.label(estimate)
      println("chat lunga: ${estimate.tokens} token su ${estimate.window}: $line")
      assertTrue("la storia lunga non e' contata: ${estimate.tokens}", estimate.tokens > 4_000)
      assertFalse("il contatore segna 0: $line", Regex("(^|[^<\\d])0%").containsMatchIn(line))
    }
  }

  @Test fun `la finestra e' quella del modello scelto per la conversazione`() = runBlocking {
    val chosen = ExactModel(ProviderId.OPENROUTER, "vendor/modello-32k")
    Fixture(
      ModelPolicy(chosen),
      // Gemini e' il primo servizio delle impostazioni, ma la conversazione usa un modello di OpenRouter da 32k.
      linkedMapOf(
        ProviderId.GEMINI to ModelCatalogue(listOf(ModelInfo(gemini.model, "Gemini", ModelKind.CHAT, contextWindow = geminiWindow)), emptyList()),
        ProviderId.OPENROUTER to ModelCatalogue(listOf(ModelInfo(chosen.model, "Piccolo", ModelKind.CHAT, contextWindow = 32_768)), emptyList()),
      ),
      mapOf(ProviderId.GEMINI to gemini.model, ProviderId.OPENROUTER to "vendor/altro"),
    ).use { f ->
      val cid = f.conversation()
      val estimate = f.engine.estimateContext(cid)!!
      println("finestra mostrata: ${estimate.window}")
      assertEquals(32_768, estimate.window)
    }
  }

  @Test fun `finestra sconosciuta - nessun numero inventato`() = runBlocking {
    val chosen = ExactModel(ProviderId.OPENROUTER, "vendor/fuori-catalogo")
    Fixture(
      ModelPolicy(chosen),
      mapOf(ProviderId.OPENROUTER to ModelCatalogue(listOf(ModelInfo("vendor/altro", "Altro", ModelKind.CHAT, contextWindow = 64_000)), emptyList())),
      mapOf(ProviderId.OPENROUTER to "vendor/altro"),
    ).use { f ->
      val cid = f.conversation()
      val estimate = f.engine.estimateContext(cid)!!
      val line = ContextMeter.label(estimate)
      println("finestra sconosciuta: ${estimate.window}: $line")
      assertNull("una finestra inventata: ${estimate.window}", estimate.window)
      assertTrue(line, line.contains("non nota"))
    }
  }

  @Test fun `router gratuito di OpenRouter - prima della risposta la finestra non si sa, dopo i token sono quelli veri`() = runBlocking {
    val router = ExactModel(ProviderId.OPENROUTER, "openrouter/free")
    Fixture(
      ModelPolicy(router),
      // Il catalogo elenca il router con un numero suo: non e' la finestra del modello che rispondera'.
      mapOf(ProviderId.OPENROUTER to ModelCatalogue(listOf(
        ModelInfo(router.model, "Free Models Router", ModelKind.CHAT, contextWindow = 200_000, free = true),
        ModelInfo("vendor/gratuito:free", "Gratuito", ModelKind.CHAT, contextWindow = 65_536, free = true),
      ), emptyList())),
      mapOf(ProviderId.OPENROUTER to router.model),
    ).use { f ->
      val cid = f.conversation()
      val before = f.engine.estimateContext(cid)!!
      println("router, prima: ${before.window}")
      assertNull("il router non dice quale modello rispondera': ${before.window}", before.window)
      f.services.getValue(ProviderId.OPENROUTER).usage = Usage(promptTokens = 4_321, completionTokens = 79, totalTokens = 4_400)
      f.ask(cid, "Ciao, come stai?")
      val run = f.lastRun(cid)
      println("router, dopo: ${run.contextTokens} su ${run.contextWindow}")
      assertEquals(4_400, run.contextTokens)
      // L'engine 3.0.4 non dice quale modello c'era dietro il router: la finestra resta da dire, non da inventare.
      assertNull(run.contextWindow)
      assertEquals("contesto 4,4k token · finestra del modello non nota", ContextMeter.label(f.engine.contextFor(cid)!!))
    }
  }

  // Le prove qui sotto usano quello che la correzione aggiunge (contextFor, turnContext, toolSpecs): sul codice di
  // prima non compilano, quindi non sono nel giro rosso.

  @Test fun `riaprendo la chat l'anello rilegge il conto del servizio, e con un allegato in attesa torna una stima`() = runBlocking {
    geminiFixture().use { f ->
      val cid = f.conversation()
      f.services.getValue(ProviderId.GEMINI).usage = Usage(promptTokens = 9_000, completionTokens = 500, totalTokens = 9_500)
      f.ask(cid, "Cosa c'e' in questa foto?", listOf(photo()))
      // La domanda appena finita: lo stesso conto che e' su disco, e che la chat ha mostrato al Done.
      val live = f.engine.turnContextsByChat.value.getValue(cid)
      assertEquals(cid, live.conversationId)
      assertEquals(ContextEstimate(9_500, geminiWindow, measured = true, model = gemini.model), live.estimate)
      val reopened = f.engine.contextFor(cid)!!
      assertEquals(live.estimate, reopened)
      assertEquals("contesto 9,5k di 1M · <1%", ContextMeter.label(reopened))
      // Un'altra foto nel composer: la prossima domanda la porta, quindi e' una stima della prossima domanda.
      val withPhoto = f.engine.contextFor(cid, listOf(photo()))!!
      val without = f.engine.estimateContext(cid)!!
      assertFalse(withPhoto.measured)
      assertTrue("la foto in attesa non e' contata: ${withPhoto.tokens} contro ${without.tokens}", withPhoto.tokens - without.tokens >= 1_120)
    }
  }

  @Test fun `una riga salvata prima della correzione non si rilegge, si rifa' la stima`() = runBlocking {
    geminiFixture().use { f ->
      val cid = f.conversation()
      f.ask(cid, "Ciao")
      val leaf = f.repo.activeLeaf(cid)!!
      // Com'erano le righe di prima: una stima piccola, una finestra di ripiego, nessuna indicazione di chi l'ha contata.
      val log = dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog(2, "Ciao", AskMode.TEXT, ProviderId.GEMINI, gemini.model, emptyList(), emptyList(), false, emptyList(), 1, null, 1, "ok", null, null, 0)
      f.repo.addRun(cid, leaf, log, 3, "ok", null, emptyList(), 5, 128_000)
      val shown = f.engine.contextFor(cid)!!
      assertFalse(shown.measured)
      assertEquals(geminiWindow, shown.window)
      assertTrue(shown.tokens > 5)
    }
  }

  @Test fun `cambiato il modello dopo la risposta, conta la finestra del nuovo`() = runBlocking {
    val small = ExactModel(ProviderId.GEMINI, "gemini-3.5-flash-lite")
    Fixture(
      ModelPolicy(gemini),
      mapOf(ProviderId.GEMINI to ModelCatalogue(listOf(
        ModelInfo(gemini.model, "Flash", ModelKind.CHAT, contextWindow = geminiWindow),
        ModelInfo(small.model, "Lite", ModelKind.CHAT, contextWindow = 32_000),
      ), emptyList())),
      mapOf(ProviderId.GEMINI to gemini.model),
    ).use { f ->
      val cid = f.conversation()
      f.services.getValue(ProviderId.GEMINI).usage = Usage(promptTokens = 3_000, completionTokens = 100, totalTokens = 3_100)
      f.ask(cid, "Ciao")
      assertEquals(geminiWindow, f.engine.contextFor(cid)!!.window)
      every { f.selection.state } returns MutableStateFlow(ModelPickerState(last = ModelPolicy(small)))
      val after = f.engine.contextFor(cid)!!
      assertEquals(32_000, after.window)
      assertFalse(after.measured)
    }
  }

  @Test fun `una conversazione nuova offre gia' gli strumenti d'ingresso`() {
    val registry = RegistryHolder().catalog.value.registry
    val specs = ContextMeter.toolSpecs(registry, dev.antigravity.fluidengine.ai.orchestrator.Conversation(1, 0), actionsEnabled = true, deepOffered = true)
    assertTrue(specs.any { it.name == registry.openCategoryTool.name })
    assertTrue(specs.any { it.name == registry.deepTool.name })
    val ready = ReadyProvider(FakeService(ProviderId.GEMINI).provider, gemini.model, "unused", null)
    val tools = ContextMeter.parts("", dev.antigravity.fluidengine.ai.orchestrator.Conversation(1, 0), "", emptyList(), specs, ready).tools
    println("strumenti d'ingresso: $tools token")
    assertTrue(tools > 100)
  }
}
