package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiDefaults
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
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.OpenRouterDataPolicy
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.Admission
import dev.pampa.pampai.core.assistant.durable.AttemptReservation
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.research.ProviderResearchModel
import dev.pampa.pampai.core.assistant.research.ResearchAttemptBounds
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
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
    val urls = Collections.synchronizedList(mutableListOf<String>())
    val bodies = Collections.synchronizedList(mutableListOf<JsonObject>())
    val http: AiHttp = mockk<AiHttp>().also { http ->
      coEvery { http.postJson(any(), any(), any(), any(), any()) } coAnswers {
        val url = arg<String>(0)
        urls += url
        bodies += arg<JsonObject>(2)
        arg<(Int, Map<String, String>) -> Unit>(4).invoke(200, emptyMap())
        val json = if (url.contains("/audio/transcriptions")) TRANSCRIPTION else COMPLETION
        AiResponse(200, Json.parseToJsonElement(json), emptyMap(), RateLimitInfo.EMPTY)
      }
      every { http.postJsonStream(any(), any(), any(), any(), any(), any()) } answers {
        urls += arg<String>(0)
        bodies += arg<JsonObject>(2)
        arg<(Int, Map<String, String>) -> Unit>(5).invoke(200, emptyMap())
        flowOf(CHUNK)
      }
      // R36 (P-28): le trascrizioni (OpenRouter, Groq, Gemini) passano da `ProviderWireAttempt` e chiamano l'overload
      // internal di `postJson` col corpo gia' in byte (6 parametri: url, intestazioni, byte, attesa, onResponse, continuazione).
      // R38 aggiunge un secondo overload internal a 7 parametri (con `onErrorBody`), usato da `OpenRouterProvider.transcribe`.
      val bytePosts = AiHttp::class.java.declaredMethods.filter {
        it.name.startsWith("postJson") && !it.name.startsWith("postJsonStream") && !it.name.endsWith("\$default") &&
          it.parameterTypes.getOrNull(2) == ByteArray::class.java
      }
      bytePosts.firstOrNull { it.parameterCount == 6 }?.let { internalPost ->
        every {
          internalPost.invoke(
            http,
            any<String>(),
            any<Map<String, String>>(),
            any<ByteArray>(),
            anyNullable<Int>(),
            any<(Int, Map<String, String>) -> Unit>(),
            any<kotlin.coroutines.Continuation<AiResponse>>(),
          )
        } answers {
          val url = arg<String>(0)
          urls += url
          bodies += Json.parseToJsonElement(arg<ByteArray>(2).toString(Charsets.UTF_8)).jsonObject
          arg<(Int, Map<String, String>) -> Unit>(4).invoke(200, emptyMap())
          val json = if (url.contains("/audio/transcriptions")) TRANSCRIPTION else COMPLETION
          AiResponse(200, Json.parseToJsonElement(json), emptyMap(), RateLimitInfo.EMPTY)
        }
      }
      bytePosts.firstOrNull { it.parameterCount == 7 }?.let { internalPost ->
        every {
          internalPost.invoke(
            http,
            any<String>(),
            any<Map<String, String>>(),
            any<ByteArray>(),
            anyNullable<Int>(),
            any<(Int, Map<String, String>) -> Unit>(),
            any<(JsonElement?) -> Unit>(),
            any<kotlin.coroutines.Continuation<AiResponse>>(),
          )
        } answers {
          val url = arg<String>(0)
          urls += url
          bodies += Json.parseToJsonElement(arg<ByteArray>(2).toString(Charsets.UTF_8)).jsonObject
          arg<(Int, Map<String, String>) -> Unit>(4).invoke(200, emptyMap())
          val json = if (url.contains("/audio/transcriptions")) TRANSCRIPTION else COMPLETION
          AiResponse(200, Json.parseToJsonElement(json), emptyMap(), RateLimitInfo.EMPTY)
        }
      }
      // R35: OpenAiCompatProvider chiama l'overload internal a 7 parametri con `onDone`.
      val internalStream = AiHttp::class.java.declaredMethods
        .firstOrNull { it.name.startsWith("postJsonStream") && it.parameterCount == 7 }
      if (internalStream != null) {
        every {
          internalStream.invoke(
            http,
            any<String>(),
            any<Map<String, String>>(),
            any<JsonObject>(),
            anyNullable<Int>(),
            any<(Map<String, String>) -> Unit>(),
            any<(Int, Map<String, String>) -> Unit>(),
            any<() -> Unit>(),
          )
        } answers {
          urls += arg<String>(0)
          bodies += arg<JsonObject>(2)
          arg<(Int, Map<String, String>) -> Unit>(5).invoke(200, emptyMap())
          arg<() -> Unit>(6).invoke()
          flowOf(CHUNK)
        }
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

  @Test fun paidBlockedInThreeParallelChats() = runBlocking {
    World(freeOnly = true).use { w ->
      val engine = w.engine()
      val paid = ModelPolicy(ExactModel(ProviderId.OPENROUTER, PAID))
      List(3) { i ->
        async(Dispatchers.IO) {
          val id = w.repo.createConversation("chat di prova $i", 1)
          engine.execute(AssistantRequest(id, "prova $i", AskMode.TEXT, modelPolicy = paid), id)
        }
      }.forEach { assertNotNull(it.await().failure) }
      assertTrue(paidSent(w.net, PAID).isEmpty())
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
    withTimeout(10_000) {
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

  @Test fun `C2 - trascrizione vocale OpenRouter come unico STT a pagamento non parte con l'interruttore acceso`() = runBlocking {
    fun wavIn(dir: File): File = File(dir, "voce.wav").apply { writeBytes(ByteArray(32) { 1 }) }

    World(freeOnly = true).use { w ->
      w.settings.setSttOrder(listOf(ProviderId.OPENROUTER))
      val stt = DualSttEngine(context, w.factory, w.keys, mockk(relaxed = true), mockk(relaxed = true), FreeOnlyGuard(w.settings, w.catalogs))
      val wav = wavIn(File(context.cacheDir, "stt-on-${UUID.randomUUID()}").apply { mkdirs() })
      try {
        val text = stt.transcribe(wav, "it", null, 1.5)
        assertNull("con freeOnly acceso OpenRouter STT a pagamento non deve trascrivere", text)
        assertTrue("nessun POST /audio/transcriptions verso OpenRouter: ${w.net.urls}",
          w.net.urls.none { it.contains("/audio/transcriptions") })
      } finally {
        wav.parentFile?.deleteRecursively()
      }
    }

    World(freeOnly = false).use { w ->
      w.settings.setSttOrder(listOf(ProviderId.OPENROUTER))
      val stt = DualSttEngine(context, w.factory, w.keys, mockk(relaxed = true), mockk(relaxed = true), FreeOnlyGuard(w.settings, w.catalogs))
      val wav = wavIn(File(context.cacheDir, "stt-off-${UUID.randomUUID()}").apply { mkdirs() })
      try {
        val text = stt.transcribe(wav, "it", null, 1.5)
        assertEquals("ciao dal cloud", text)
        assertTrue("con freeOnly spento la trascrizione OpenRouter parte",
          w.net.urls.any { it.contains("/audio/transcriptions") })
      } finally {
        wav.parentFile?.deleteRecursively()
      }
    }
  }

  @Test fun `C2 - trascrizione vocale OpenRouter come riserva STT dopo errore Groq non parte con l'interruttore acceso`() = runBlocking {
    World(freeOnly = true).use { w ->
      w.keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
      w.keys.markVerified(ProviderId.GROQ, 1L)
      w.settings.setSttOrder(listOf(ProviderId.GROQ, ProviderId.OPENROUTER))
      coEvery { w.net.http.postMultipart(any(), any(), any(), any(), any(), any(), any()) } throws AiError.Server(503, "groq giu")
      val stt = DualSttEngine(context, w.factory, w.keys, mockk(relaxed = true), mockk(relaxed = true), FreeOnlyGuard(w.settings, w.catalogs))
      val dir = File(context.cacheDir, "stt-fallback-${UUID.randomUUID()}").apply { mkdirs() }
      val wav = File(dir, "voce.wav").apply { writeBytes(ByteArray(32) { 2 }) }
      try {
        val text = stt.transcribe(wav, "it", null, 1.0)
        assertNull("il failover STT verso OpenRouter a pagamento deve fermarsi con freeOnly acceso", text)
        assertTrue("nessun POST /audio/transcriptions verso OpenRouter: ${w.net.urls}",
          w.net.urls.none { it.contains("openrouter.ai") })
      } finally {
        dir.deleteRecursively()
      }
    }
  }

  /** F12.pampai.27a (N7): il microfono della chat salva nei consumi il tipo dell'errore, mai la frase del servizio. */
  @Test fun speechUsageKeepsOnlyErrorKind() = runBlocking {
    World(freeOnly = false).use { w ->
      val voice = mockk<ChatProvider>()
      every { voice.id } returns ProviderId.GROQ
      coEvery { voice.transcribe(any(), any(), any()) } throws AiError.Server(503, "frase finta del servizio")
      val factory = mockk<ProviderFactory>()
      coEvery { factory.ordered(any()) } returns listOf(ReadyProvider(voice, "chat-finto", "voce-finta", null))
      val usage = mockk<dev.pampa.pampai.core.assistant.usage.UsageRepository>(relaxed = true)
      val stt = DualSttEngine(context, factory, w.keys, mockk(relaxed = true), usage, FreeOnlyGuard(w.settings, w.catalogs))
      val dir = File(context.cacheDir, "stt-errore-${UUID.randomUUID()}").apply { mkdirs() }
      try {
        assertNull(stt.transcribe(File(dir, "voce.wav").apply { writeBytes(ByteArray(32) { 2 }) }, "it", null, 1.0))
        io.mockk.verify(exactly = 1) { usage.recordSpeech(any(), any(), any(), any(), "errore del servizio (503)") }
      } finally {
        dir.deleteRecursively()
      }
    }
  }

  @Test fun `C3 - freeOnly acceso durante la sospensione di ledger reserve ferma il POST e rilascia la riserva`() = runBlocking {
    World(freeOnly = false).use { w ->
      val inReserve = CompletableDeferred<Unit>()
      val resumeReserve = CompletableDeferred<Unit>()
      val spiedLedger = object : BudgetLedger(w.db) {
        override suspend fun reserve(request: AttemptReservation, now: Long): Admission {
          val admission = super.reserve(request, now)
          inReserve.complete(Unit)
          resumeReserve.await()
          return admission
        }
      }
      val guard = FreeOnlyGuard(w.settings, w.catalogs)
      val budgets = RuntimeBudgetCoordinator(spiedLedger, w.db, guard)
      val policy = ModelPolicy(ExactModel(ProviderId.OPENROUTER, PAID))
      val ready = w.factory.build(ProviderId.OPENROUTER, w.settings.current().copy(openRouterFallbacks = emptyList()))!!
      val wrapped = guard.wrap(ready)

      val call = async(Dispatchers.Default) {
        runCatching {
          budgets.foreground(policy) {
            wrapped.provider.complete(ChatRequest(PAID, listOf(Message.User(listOf(ContentPart.Text("ciao"))))))
          }
        }
      }
      try {
        withTimeout(5_000) { inReserve.await() }
        w.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
        resumeReserve.complete(Unit)

        val outcome = withTimeout(5_000) { call.await() }
        assertTrue("atteso ProviderAdmissionDenied, avuto: ${outcome.exceptionOrNull()}", outcome.exceptionOrNull() is ProviderAdmissionDenied)
        assertEquals("nessun POST HTTP deve partire dopo l'accensione di freeOnly", emptyList<JsonObject>(), w.net.bodies.toList())
        val attempts = w.db.durable().attempts(0L, Long.MAX_VALUE)
        assertTrue("nessuna riserva deve restare appesa: $attempts",
          attempts.all { it.state == "NOT_DISPATCHED" && it.chargedRequests == 0L && it.chargedTokens == 0L })
      } finally {
        resumeReserve.complete(Unit)
      }
    }
  }

  @Test fun `C3 - turno iniziato con freeOnly spento e riserve a pagamento si ferma quando freeOnly si accende a runtime`() = runBlocking {
    World(freeOnly = false).use { w ->
      w.settings.setOpenRouterFallbacks(listOf(PAID))
      val guard = FreeOnlyGuard(w.settings, w.catalogs)
      val ready = w.factory.build(ProviderId.OPENROUTER, w.settings.current())!!
      val wrapped = guard.wrap(ready)

      // L'utente accende «Solo modelli gratuiti» prima dello step successivo o di autoTitle.
      w.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))

      val completeErr = runCatching {
        wrapped.provider.complete(ChatRequest(FREE, listOf(Message.User(listOf(ContentPart.Text("titolo"))))))
      }.exceptionOrNull()
      assertTrue("complete deve bloccare la riserva a pagamento gia' montata sul client: $completeErr",
        completeErr is AiError.RateLimited && completeErr.freeModelCap)

      val streamErr = runCatching {
        wrapped.provider.stream(ChatRequest(FREE, listOf(Message.User(listOf(ContentPart.Text("step 2")))))).toList()
      }.exceptionOrNull()
      assertTrue("stream deve bloccare la riserva a pagamento gia' montata sul client: $streamErr",
        streamErr is AiError.RateLimited && streamErr.freeModelCap)

      assertEquals("nessun POST HTTP con riserve a pagamento: ${w.net.models()}", emptyList<JsonObject>(), w.net.bodies.toList())
    }
  }

  /** R38 verifica 1 (R-1) · Cambio openRouterDataPolicy con fallback dormiente in DataStore resta ProviderAdmissionDenied. */
  @Test fun dataPolicyChangeWithDormantFallbackStaysDenied() = runBlocking {
    World(freeOnly = true).use { w ->
      w.settings.setOpenRouterFallbacks(listOf(PAID))
      val guard = FreeOnlyGuard(w.settings, w.catalogs)
      val built = w.settings.current().copy(openRouterFallbacks = emptyList())
      val ready = w.factory.build(ProviderId.OPENROUTER, built)!!
      val wrapped = guard.wrap(ready, built = built)

      w.settings.setOpenRouterDataPolicy(OpenRouterDataPolicy.DENY)

      val completeErr = runCatching {
        wrapped.provider.complete(ChatRequest(FREE, listOf(Message.User(listOf(ContentPart.Text("ciao"))))))
      }.exceptionOrNull()
      assertTrue("deve restare ProviderAdmissionDenied(selection_changed), avuto: $completeErr",
        completeErr is ProviderAdmissionDenied && completeErr.reason == "selection_changed")

      val streamErr = runCatching {
        wrapped.provider.stream(ChatRequest(FREE, listOf(Message.User(listOf(ContentPart.Text("ciao")))))).toList()
      }.exceptionOrNull()
      assertTrue("stream deve restare ProviderAdmissionDenied(selection_changed), avuto: $streamErr",
        streamErr is ProviderAdmissionDenied && streamErr.reason == "selection_changed")

      assertEquals("nessun POST HTTP dopo cambio politica dati", emptyList<JsonObject>(), w.net.bodies.toList())
    }
  }

  /** R38 verifica 1 (R-1) · freeOnly acceso e fallback svuotati dopo build() usa i fallback montati in built. */
  @Test fun clearedFallbackAfterBuildStillGivesFreeCap() = runBlocking {
    World(freeOnly = false).use { w ->
      w.settings.setOpenRouterFallbacks(listOf(PAID))
      val guard = FreeOnlyGuard(w.settings, w.catalogs)
      val built = w.settings.current()
      val ready = w.factory.build(ProviderId.OPENROUTER, built)!!
      val wrapped = guard.wrap(ready, built = built)

      w.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
      w.settings.setOpenRouterFallbacks(emptyList())

      val completeErr = runCatching {
        wrapped.provider.complete(ChatRequest(FREE, listOf(Message.User(listOf(ContentPart.Text("titolo"))))))
      }.exceptionOrNull()
      assertTrue("complete deve dare freeModelCap sui fallback montati in built: $completeErr",
        completeErr is AiError.RateLimited && completeErr.freeModelCap)

      val streamErr = runCatching {
        wrapped.provider.stream(ChatRequest(FREE, listOf(Message.User(listOf(ContentPart.Text("step 2")))))).toList()
      }.exceptionOrNull()
      assertTrue("stream deve dare freeModelCap sui fallback montati in built: $streamErr",
        streamErr is AiError.RateLimited && streamErr.freeModelCap)

      assertEquals("nessun POST HTTP con fallback montato a pagamento", emptyList<JsonObject>(), w.net.bodies.toList())
    }
  }

  @Test fun `C3 caso inverso - spegnere freeOnly dopo un catalogo senza gratuiti non trattiene NoFreeModels al turno successivo`() = runBlocking {
    val paidOnly = ModelCatalogue(listOf(
      ModelInfo(PAID, "Solo a pagamento", ModelKind.CHAT, contextWindow = 128_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0),
    ), emptyList())
    World(freeOnly = true).use { w ->
      w.catalogs.save(ProviderId.OPENROUTER, paidOnly)
      w.settings.setChatModel(ProviderId.OPENROUTER, PAID)
      val blocked = w.ask { cid -> AssistantRequest(cid, "primo turno", AskMode.TEXT) }
      assertNull(blocked.answer)
      assertEquals(emptyList<String>(), paidSent(w.net, PAID))

      w.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
      val allowed = w.ask { cid -> AssistantRequest(cid, "secondo turno", AskMode.TEXT) }
      assertNotNull("spento freeOnly, il turno successivo ricostruisce il provider senza NoFreeModels", allowed.answer)
      assertTrue("il modello a pagamento parte ora che freeOnly e' spento", paidSent(w.net, PAID).isNotEmpty())
    }
  }

  @Test fun `V1 - Whisper OpenRouter con tariffa solo audio nel parser R32 resta bloccato con freeOnly`() = runBlocking {
    val fixed = ModelCatalog.openRouter(Json.parseToJsonElement(OPENROUTER_AUDIO_ONLY_JSON))
    // Da R34 il parser dell'engine non segna piu' gratis un Whisper con tariffa audio. La prova tiene il caso peggiore di
    // R32 (un catalogo salvato che lo dice gratis) e controlla che la guardia lo blocchi lo stesso.
    assertTrue("R34: il parser non segna free Whisper con audio>0", fixed.stt.none { it.id == AiDefaults.OPENROUTER_STT && it.free })
    val parsed = fixed.copy(stt = fixed.stt.map { if (it.id == AiDefaults.OPENROUTER_STT) it.copy(free = true) else it })
    assertTrue("precondizione R32: Whisper con audio>0 segnato free nel catalogo", parsed.stt.any { it.id == AiDefaults.OPENROUTER_STT && it.free })
    World(freeOnly = true).use { w ->
      w.catalogs.save(ProviderId.OPENROUTER, parsed)
      w.settings.setSttOrder(listOf(ProviderId.OPENROUTER))
      val stt = DualSttEngine(context, w.factory, w.keys, mockk(relaxed = true), mockk(relaxed = true), FreeOnlyGuard(w.settings, w.catalogs))
      val dir = File(context.cacheDir, "stt-v1-${UUID.randomUUID()}").apply { mkdirs() }
      val wav = File(dir, "voce.wav").apply { writeBytes(ByteArray(32) { 3 }) }
      try {
        val text = stt.transcribe(wav, "it", null, 1.0)
        assertNull("Whisper con tariffa audio deve restare bloccato anche se il catalogo R32 lo marca free", text)
        assertTrue("nessun POST /audio/transcriptions verso OpenRouter: ${w.net.urls}",
          w.net.urls.none { it.contains("/audio/transcriptions") })
      } finally {
        dir.deleteRecursively()
      }
    }
  }

  @Test fun `V2 - freeOnly acceso durante caricamento catalogo su IO ferma complete e stream`() = runBlocking {
    for (streaming in listOf(false, true)) {
      World(freeOnly = false).use { w ->
        val inCatalog = CompletableDeferred<Unit>()
        val releaseCatalog = CompletableDeferred<Unit>()
        var calls = 0
        val guard = FreeOnlyGuard(
          settings = { w.settings.current() },
          catalogue = {
            calls++
            if (calls == 2) {
              inCatalog.complete(Unit)
              releaseCatalog.await()
            }
            CATALOGUE
          },
          clock = System::currentTimeMillis,
        )
        val ready = w.factory.build(ProviderId.OPENROUTER, w.settings.current().copy(openRouterFallbacks = emptyList()))!!.copy(catalogue = null)
        val wrapped = guard.wrap(ready)
        val req = ChatRequest(PAID, listOf(Message.User(listOf(ContentPart.Text("ciao")))))

        val job = async(Dispatchers.Default) {
          runCatching {
            if (streaming) wrapped.provider.stream(req).toList() else wrapped.provider.complete(req)
          }
        }
        try {
          withTimeout(5_000) { inCatalog.await() }
          w.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
          releaseCatalog.complete(Unit)

          val err = withTimeout(5_000) { job.await() }.exceptionOrNull()
          assertTrue("atteso freeModelCap (streaming=$streaming), avuto: $err", err is AiError.RateLimited && err.freeModelCap)
          assertEquals("nessun POST HTTP dopo accensione durante load catalogo (streaming=$streaming)", emptyList<JsonObject>(), w.net.bodies.toList())
        } finally {
          releaseCatalog.complete(Unit)
        }
      }
    }
  }

  @Test fun `V2 - cancellazione durante controllo post-riserva liquida comunque il budget a zero`() = runBlocking {
    World(freeOnly = false).use { w ->
      val inPostCheck = CompletableDeferred<Unit>()
      val never = CompletableDeferred<Unit>()
      var calls = 0
      val guard = FreeOnlyGuard(
        settings = { w.settings.current() },
        catalogue = {
          calls++
          // Prima chiamata prima di reserve; seconda chiamata dentro il controllo post-reserve (dopo reserve).
          if (calls == 2) {
            inPostCheck.complete(Unit)
            never.await()
          }
          CATALOGUE
        },
        clock = System::currentTimeMillis,
      )
      val budgets = RuntimeBudgetCoordinator(BudgetLedger(w.db), w.db, guard)
      val policy = ModelPolicy(ExactModel(ProviderId.OPENROUTER, PAID))
      val ready = w.factory.build(ProviderId.OPENROUTER, w.settings.current().copy(openRouterFallbacks = emptyList()))!!

      val job = async(Dispatchers.Default) {
        budgets.foreground(policy) {
          ready.provider.complete(ChatRequest(PAID, listOf(Message.User(listOf(ContentPart.Text("ciao"))))))
        }
      }
      withTimeout(5_000) { inPostCheck.await() }
      job.cancel()
      withTimeout(5_000) { job.join() }

      assertEquals("nessun POST HTTP dopo cancellazione", emptyList<JsonObject>(), w.net.bodies.toList())
      val attempts = w.db.durable().attempts(0L, Long.MAX_VALUE)
      assertTrue("deve esistere la riserva liquidata: $attempts", attempts.isNotEmpty())
      assertTrue("nessuna riserva deve restare conteggiata dopo cancellazione: $attempts",
        attempts.all { it.state == "NOT_DISPATCHED" && it.chargedRequests == 0L && it.chargedTokens == 0L })
    }
  }

  @Test fun `V2b - cancellazione al ritorno da reserve liquida la riga`() = runBlocking {
    World(freeOnly = false).use { w ->
      val spiedLedger = object : BudgetLedger(w.db) {
        override suspend fun reserve(request: AttemptReservation, now: Long): Admission {
          val admission = super.reserve(request, now)
          assertTrue("precondizione: la riga e' gia' committata in Room", admission.admitted)
          throw CancellationException("cancellazione tra commit Room e ritorno al chiamante")
        }
      }
      val guard = FreeOnlyGuard(w.settings, w.catalogs)
      val budgets = RuntimeBudgetCoordinator(spiedLedger, w.db, guard)
      val policy = ModelPolicy(ExactModel(ProviderId.OPENROUTER, PAID))
      val ready = w.factory.build(ProviderId.OPENROUTER, w.settings.current().copy(openRouterFallbacks = emptyList()))!!

      val err = runCatching {
        budgets.foreground(policy) {
          ready.provider.complete(ChatRequest(PAID, listOf(Message.User(listOf(ContentPart.Text("ciao"))))))
        }
      }.exceptionOrNull()
      assertTrue("attesa CancellationException, avuto: $err", err is CancellationException)
      assertEquals("nessun POST HTTP dopo cancellazione al ritorno da reserve", emptyList<JsonObject>(), w.net.bodies.toList())
      val attempts = w.db.durable().attempts(0L, Long.MAX_VALUE)
      assertTrue("deve esistere la riga committata e poi liquidata: $attempts", attempts.isNotEmpty())
      assertTrue("la riga committata prima della cancellazione deve essere liquidata a zero: $attempts",
        attempts.all { it.state == "NOT_DISPATCHED" && it.chargedRequests == 0L && it.chargedTokens == 0L && it.chargedMoney == 0L })
    }
  }

  companion object {
    const val FREE = "vendor/gratuito:free"
    const val PAID = "vendor/costoso"
    const val PAID_VISION = "vendor/costoso-vista"
    private const val OPENROUTER_AUDIO_ONLY_JSON = """{"data":[{"id":"openai/whisper-large-v3","name":"Whisper Large v3","architecture":{"input_modalities":["audio"],"output_modalities":["transcription"]},"pricing":{"prompt":"0","completion":"0","audio":"0.0001"}}]}"""

    val CATALOGUE = ModelCatalogue(listOf(
      ModelInfo(FREE, "Gratuito", ModelKind.CHAT, contextWindow = 65_536, free = true, pricePromptPerM = 0.0, priceCompletionPerM = 0.0),
      ModelInfo("vendor/altro:free", "Altro gratuito", ModelKind.CHAT, contextWindow = 32_768, free = true),
      ModelInfo("openrouter/free", "Free Models Router", ModelKind.CHAT, contextWindow = 200_000, free = true),
      ModelInfo(PAID, "Costoso", ModelKind.CHAT, contextWindow = 128_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0),
      ModelInfo(PAID_VISION, "Costoso che vede", ModelKind.CHAT, contextWindow = 128_000, supportsVision = true, visionVerified = true,
        pricePromptPerM = 1.0, priceCompletionPerM = 4.0),
      ModelInfo("vendor/sconosciuto", "Prezzo sconosciuto", ModelKind.CHAT, contextWindow = 32_768),
    ), listOf(
      ModelInfo(AiDefaults.OPENROUTER_STT, "Whisper Large v3", ModelKind.STT, free = false, pricePromptPerM = 1.0, priceCompletionPerM = 1.0),
    ))

    private const val COMPLETION = """{"id":"prova","model":"prova","choices":[{"index":0,"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}],"usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}"""
    private const val TRANSCRIPTION = """{"text":"ciao dal cloud"}"""
    private const val CHUNK = """{"id":"prova","model":"prova","choices":[{"index":0,"delta":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""
  }
}
