package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.AiResponse
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.research.ProviderResearchModel
import dev.pampa.pampai.core.assistant.research.ResearchAttemptBounds
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PA-06 · «Solo modelli gratuiti» **all'invio**, sul `ProviderFactory` vero dell'engine e sul codice vero di PampAI: con
 * l'interruttore acceso nessuna richiesta a pagamento arriva alla rete, in ognuno dei percorsi in cui PampAI rimette un
 * modello suo dopo l'engine (il modello scelto per la conversazione, «Rigenera con…», l'aiuto per le immagini, la ricerca) e
 * nelle riserve di OpenRouter. La «rete» e' un [AiHttp] finto che registra il corpo di ogni richiesta e non manda niente;
 * le chiavi sono finte e non hanno la forma di una chiave vera.
 *
 * Ogni prova guarda anche il caso con l'interruttore spento: la stessa domanda manda davvero il modello a pagamento, cosi'
 * un «nessuna richiesta» non e' vuoto per caso. Rosse sul codice di prima (tranne le riserve, che filtrava gia' l'engine).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FreeOnlyTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  /** La rete finta: registra i corpi e risponde «ok». */
  private class Net {
    val bodies = Collections.synchronizedList(mutableListOf<JsonObject>())
    val http: AiHttp = mockk<AiHttp>().also { http ->
      coEvery { http.postJson(any(), any(), any(), any(), any()) } coAnswers {
        bodies += arg<JsonObject>(2)
        arg<(Int, Map<String, String>) -> Unit>(4).invoke(200, emptyMap())
        AiResponse(200, Json.parseToJsonElement(COMPLETION), emptyMap(), RateLimitInfo.EMPTY)
      }
      every { http.postJsonStream(any(), any(), any(), any(), any(), any()) } answers {
        bodies += arg<JsonObject>(2)
        arg<(Int, Map<String, String>) -> Unit>(5).invoke(200, emptyMap())
        flowOf(CHUNK)
      }
    }

    /** Ogni modello che una richiesta ha nominato: `model` e le riserve di OpenRouter (`models`). */
    fun models(): List<String> = bodies.toList().flatMap { body ->
      listOfNotNull((body["model"] as? JsonPrimitive)?.content) + (body["models"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
    }
  }

  private inner class World(freeOnly: Boolean) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.cacheDir, "free-only-${UUID.randomUUID()}").also { it.mkdirs() }
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    val settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "settings.preferences_pb") }))
    val catalogs = ModelCatalogStore(File(dir, "models"))
    val net = Net()
    val factory = ProviderFactory(net.http, keys, settings, "https://example.invalid", "PampAI prove", catalogs)
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    val quiet = QuietResearch(context, db)
    val budgets = quiet.budgets
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)

    init {
      runBlocking {
        keys.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
        keys.markVerified(ProviderId.OPENROUTER, 1L)
        settings.setEnabled(true)
        settings.setChatOrder(listOf(ProviderId.OPENROUTER))
        settings.setChatModel(ProviderId.OPENROUTER, FREE)
        settings.setModelStyle(AiModelStyleChoice(freeOnly = freeOnly))
        catalogs.save(ProviderId.OPENROUTER, CATALOGUE)
      }
    }

    fun engine(): AssistantEngine {
      val appSettings = mockk<PampaiSettingsStore>()
      coEvery { appSettings.current() } returns PampaiSettings(quickCommands = false)
      val remote = mockk<RemoteSwitches>(relaxed = true)
      coEvery { remote.stopMessage() } returns null
      val selection = mockk<ModelSelection>(relaxed = true)
      every { selection.state } returns MutableStateFlow(ModelPickerState())
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      every { runtime.attach(any(), any()) } returns true
      every { runtime.modelSelection } returns selection
      // Il titolo della conversazione (lanciato a parte, dopo la risposta) non e' di queste prove: uno scope gia' chiuso.
      every { runtime.scope } returns CoroutineScope(Job().apply { cancel() })
      coEvery { runtime.preflight(any()) } returns Unit
      return AssistantEngine(context, runtime, RegistryHolder(), factory, settings, appSettings, repo, MemoryRepository(db.memories()),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        ScreenContextStore(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        remote, mockk(relaxed = true), OperationLedger(db), mockk(relaxed = true), budgets, quiet.foreground)
    }

    suspend fun ask(request: (Long) -> AssistantRequest) = engine().execute(request(repo.createConversation("prova gratuiti", 1)), 1)
    override fun close() {
      db.close()
      scope.cancel()
      dir.deleteRecursively()
    }
  }

  private fun paidSent(net: Net, model: String) = net.models().filter { it == model }

  @Test fun `il modello scelto per la conversazione - a pagamento non parte con l'interruttore acceso`() = runBlocking {
    val chip = ModelPolicy(ExactModel(ProviderId.OPENROUTER, PAID))
    World(freeOnly = true).use { w ->
      val result = w.ask { cid -> AssistantRequest(cid, "ciao", AskMode.TEXT, modelPolicy = chip) }
      assertEquals("nessuna richiesta col modello a pagamento: ${w.net.models()}", emptyList<String>(), paidSent(w.net, PAID))
      assertNull("la domanda non ha una risposta da un modello a pagamento", result.answer)
      assertNotNull(result.failure)
    }
    World(freeOnly = false).use { w ->
      w.ask { cid -> AssistantRequest(cid, "ciao", AskMode.TEXT, modelPolicy = chip) }
      assertTrue("con l'interruttore spento il modello scelto parte: ${w.net.models()}", paidSent(w.net, PAID).isNotEmpty())
    }
  }

  @Test fun `Rigenera con - un modello a pagamento non parte con l'interruttore acceso`() = runBlocking {
    val override = ProviderOverride(ProviderId.OPENROUTER, PAID)
    World(freeOnly = true).use { w ->
      val result = w.ask { cid -> AssistantRequest(cid, "ciao", AskMode.TEXT, override = override) }
      assertEquals("nessuna richiesta col modello a pagamento: ${w.net.models()}", emptyList<String>(), paidSent(w.net, PAID))
      assertNull(result.answer)
    }
    World(freeOnly = false).use { w ->
      w.ask { cid -> AssistantRequest(cid, "ciao", AskMode.TEXT, override = override) }
      assertTrue("con l'interruttore spento «Rigenera con» parte: ${w.net.models()}", paidSent(w.net, PAID).isNotEmpty())
    }
  }

  /**
   * Le riserve di OpenRouter (`models` nella richiesta): con l'interruttore acceso quelle a pagamento non escono, la gratuita
   * si'. Le filtra l'engine quando costruisce il client (`AiFreeOnly.limit`), e la guardia di PampAI lascia passare la
   * richiesta. Non e' una prova rossa: l'engine le filtrava gia'.
   *
   * Senza `AssistantEngine`: in PampAI una domanda con riserve non parte comunque, perche' il conto dei consumi vuole un modello
   * solo per richiesta (`RuntimeBudgetCoordinator`, `MODEL_NOT_ALLOWED`, gia' cosi' su `main`). Qui il client e la guardia.
   */
  @Test fun `le riserve a pagamento non partono con l'interruttore acceso`() = runBlocking {
    suspend fun send(w: World) {
      w.settings.setOpenRouterFallbacks(listOf(PAID, "vendor/altro:free"))
      val ready = w.factory.build(ProviderId.OPENROUTER, w.settings.current()) ?: error("OpenRouter non costruito")
      FreeOnlyGuard(w.settings).wrap(ready).provider
        .stream(ChatRequest(FREE, listOf(Message.User(listOf(ContentPart.Text("ciao")))))).toList()
    }
    World(freeOnly = true).use { w ->
      send(w)
      assertTrue("la richiesta gratuita parte, con la riserva gratuita: ${w.net.models()}",
        w.net.models().containsAll(listOf(FREE, "vendor/altro:free")))
      assertEquals("nessuna riserva a pagamento: ${w.net.models()}", emptyList<String>(), paidSent(w.net, PAID))
    }
    World(freeOnly = false).use { w ->
      send(w)
      assertTrue("con l'interruttore spento la riserva c'e': ${w.net.models()}", paidSent(w.net, PAID).isNotEmpty())
    }
  }

  @Test fun `l'aiuto per le immagini - a pagamento non parte con l'interruttore acceso`() = runBlocking {
    val policy = ModelPolicy(ExactModel(ProviderId.OPENROUTER, FREE), helper = ExactModel(ProviderId.OPENROUTER, PAID_VISION))
    val photo = listOf(ContentPart.Image(ByteArray(64) { it.toByte() }, "image/png"))
    // L'aiuto parte solo dentro una domanda (il conto dei consumi la apre con `foreground`, come `AssistantEngine.execute`).
    World(freeOnly = true).use { w ->
      val selection = ModelSelection(context, w.settings, w.factory, w.keys, w.catalogs, mockk(relaxed = true), w.budgets, mockk(relaxed = true))
      try {
        w.budgets.foreground(policy) { selection.interpretImages(photo, policy) }
        fail("l'aiuto a pagamento non deve descrivere l'immagine")
      } catch (e: AiError.RateLimited) {
        assertTrue(e.freeModelCap)
      }
      assertEquals("nessuna richiesta all'aiuto a pagamento: ${w.net.models()}", emptyList<String>(), paidSent(w.net, PAID_VISION))
    }
    World(freeOnly = false).use { w ->
      val selection = ModelSelection(context, w.settings, w.factory, w.keys, w.catalogs, mockk(relaxed = true), w.budgets, mockk(relaxed = true))
      w.budgets.foreground(policy) { selection.interpretImages(photo, policy) }
      assertTrue("con l'interruttore spento l'aiuto parte: ${w.net.models()}", paidSent(w.net, PAID_VISION).isNotEmpty())
    }
  }

  @Test fun `la ricerca - un modello a pagamento non parte con l'interruttore acceso`() = runBlocking {
    val policy = ModelPolicy(ExactModel(ProviderId.OPENROUTER, PAID))
    World(freeOnly = true).use { w ->
      val research = ProviderResearchModel(w.factory, w.settings, ResearchAttemptBounds(), w.budgets)
      val error = runCatching { research.generate(policy, "obiettivo di prova", emptyList()) {} }.exceptionOrNull()
      assertTrue("la ricerca si ferma col limite dei gratuiti: $error", error is AiError.RateLimited && error.freeModelCap)
      assertEquals("nessuna richiesta col modello a pagamento: ${w.net.models()}", emptyList<String>(), paidSent(w.net, PAID))
    }
    World(freeOnly = false).use { w ->
      val research = ProviderResearchModel(w.factory, w.settings, ResearchAttemptBounds(), w.budgets)
      runCatching { research.generate(policy, "obiettivo di prova", emptyList()) {} }
      assertTrue("con l'interruttore spento la ricerca parte: ${w.net.models()}", paidSent(w.net, PAID).isNotEmpty())
    }
  }

  @Test fun `la regola all'invio - solo OpenRouter, solo con l'interruttore, e la ricerca web si paga`() {
    val on = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = true))
    val off = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = false))
    fun request(model: String, web: Boolean = false) = ChatRequest(model, listOf(Message.User(listOf(ContentPart.Text("ciao")))), webSearch = web)
    assertNotNull(FreeOnly.blocks(on, ProviderId.OPENROUTER, request(PAID), CATALOGUE))
    assertNull(FreeOnly.blocks(on, ProviderId.OPENROUTER, request(FREE), CATALOGUE))
    assertNull(FreeOnly.blocks(on, ProviderId.OPENROUTER, request("openrouter/free"), null))
    // Senza catalogo vale il nome: un modello senza `:free` non parte.
    assertNotNull(FreeOnly.blocks(on, ProviderId.OPENROUTER, request("vendor/sconosciuto"), null))
    assertNotNull("il plugin web di OpenRouter si paga a parte", FreeOnly.blocks(on, ProviderId.OPENROUTER, request(FREE, web = true), CATALOGUE))
    assertNull(FreeOnly.blocks(off, ProviderId.OPENROUTER, request(PAID, web = true), CATALOGUE))
    assertNull("Groq non ha modelli a pagamento accanto ai gratuiti", FreeOnly.blocks(on, ProviderId.GROQ, request("llama-3.3-70b-versatile"), null))
  }

  companion object {
    const val FREE = "vendor/gratuito:free"
    const val PAID = "vendor/costoso"
    const val PAID_VISION = "vendor/costoso-vista"

    val CATALOGUE = ModelCatalogue(listOf(
      ModelInfo(FREE, "Gratuito", ModelKind.CHAT, contextWindow = 65_536, free = true, pricePromptPerM = 0.0, priceCompletionPerM = 0.0),
      ModelInfo("vendor/altro:free", "Altro gratuito", ModelKind.CHAT, contextWindow = 32_768, free = true),
      ModelInfo("openrouter/free", "Free Models Router", ModelKind.CHAT, contextWindow = 200_000, free = true),
      ModelInfo(PAID, "Costoso", ModelKind.CHAT, contextWindow = 128_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0),
      ModelInfo(PAID_VISION, "Costoso che vede", ModelKind.CHAT, contextWindow = 128_000, supportsVision = true, visionVerified = true,
        pricePromptPerM = 1.0, priceCompletionPerM = 4.0),
      ModelInfo("vendor/sconosciuto", "Prezzo sconosciuto", ModelKind.CHAT, contextWindow = 32_768),
    ), emptyList())

    private const val COMPLETION = """{"id":"prova","model":"prova","choices":[{"index":0,"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}],"usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}"""
    private const val CHUNK = """{"id":"prova","model":"prova","choices":[{"index":0,"delta":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""
  }
}
