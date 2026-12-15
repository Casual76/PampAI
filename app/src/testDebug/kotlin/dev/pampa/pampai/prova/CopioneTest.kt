package dev.pampa.pampai.prova

import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.pampa.pampai.core.assistant.debug.ProviderDecorator
import dev.pampa.pampai.core.assistant.debug.chained
import dev.pampa.pampai.debug.FaultInjector
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsViewModel
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PA-18 · Il servizio IA finto «a copione» delle build di prova: risponde dal copione (testo; uno strumento di lettura e
 * poi la risposta; un errore) senza rete e senza chiavi, si comanda col ricevitore protetto da `DUMP`, e sta nella `debug`
 * (qui, il manifest fuso della `debug`) e nella `prova`. L'assenza nella release e la presenza nella `prova` le controlla la
 * verifica degli APK (manifest fusi e classi). Chiavi finte senza la forma di una chiave vera.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CopioneTest {

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var dir: File
  private lateinit var keys: AiKeyStore
  private lateinit var settings: AiSettingsStore
  private lateinit var catalogs: ModelCatalogStore
  private lateinit var state: CopioneState

  /** Il client vero: ogni chiamata e' un errore della prova (mockk senza risposte). Solo l'id. */
  private val real: ChatProvider = mockk<ChatProvider>().also { every { it.id } returns ProviderId.GROQ }

  @Before fun prepara() {
    dir = Files.createTempDirectory("copione").toFile()
    keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    catalogs = ModelCatalogStore(File(dir, "models"))
    state = CopioneState(context.getSharedPreferences("copione-${dir.name}", Context.MODE_PRIVATE))
  }

  @After fun chiudi() = scope.cancel()

  private fun scripted(copione: Copione, saved: ModelCatalogue? = null) = ScriptedProvider(real, copione) { saved }

  private fun ask(tools: List<String> = emptyList(), vararg messages: Message) = ChatRequest(
    model = AiDefaults.GROQ_CHAT,
    messages = listOf(Message.User("Ciao Aria")) + messages,
    tools = tools.map { ToolSpec(it, "prova", JsonObject(emptyMap())) },
  )

  private fun streamed(provider: ChatProvider, request: ChatRequest) = runBlocking { provider.stream(request).toList() }

  @Test fun `testo - una risposta, anche a pezzi nello stream, senza toccare il client vero`() = runBlocking {
    val provider = scripted(Copione.TESTO)
    val turn = provider.complete(ask())
    assertEquals(ScriptedProvider.TEXT, turn.message.text)
    assertEquals(FinishReason.STOP, turn.finishReason)

    val deltas = streamed(provider, ask())
    assertEquals(ScriptedProvider.TEXT, deltas.filterIsInstance<ChatDelta.Text>().joinToString("") { it.text })
    assertEquals(FinishReason.STOP, (deltas.last() as ChatDelta.Finish).reason)
    verify(exactly = 0) { real.stream(any()) }
  }

  @Test fun `strumento - prima la chiamata a uno strumento di lettura, poi la risposta con quello che ha letto`() = runBlocking {
    val provider = scripted(Copione.STRUMENTO)
    val first = provider.complete(ask(listOf("calcola", "aiuto", "memoria_elenco")))
    assertEquals(FinishReason.TOOL_CALLS, first.finishReason)
    assertEquals("aiuto", first.message.toolCalls.single().name)
    assertEquals(JsonObject(emptyMap()), first.message.toolCalls.single().arguments)

    val parts = streamed(provider, ask(listOf("aiuto"))).filterIsInstance<ChatDelta.ToolCallPart>()
    assertEquals("aiuto", parts.single().name)

    val call = first.message.toolCalls.single()
    val second = provider.complete(ask(listOf("aiuto"), first.message, Message.ToolResult(call.id, "aiuto", "Posso ricordare, cercare, aprire app.")))
    assertEquals(FinishReason.STOP, second.finishReason)
    assertTrue(second.message.text, second.message.text!!.contains("aiuto") && second.message.text!!.contains("Posso ricordare"))
  }

  @Test fun `strumento - senza uno strumento di lettura offerto lo dice, non ne inventa uno`() = runBlocking {
    val turn = scripted(Copione.STRUMENTO).complete(ask(listOf("evento_crea")))
    assertTrue(turn.message.toolCalls.isEmpty())
    assertTrue(turn.message.text, turn.message.text!!.contains("nessuno strumento"))
  }

  @Test fun `errore - un 503 del servizio, nella risposta intera e nello stream`() {
    val provider = scripted(Copione.ERRORE)
    try {
      runBlocking { provider.complete(ask()) }
      fail("doveva essere un errore")
    } catch (e: AiError.Server) {
      assertEquals(503, e.code)
    }
    try {
      streamed(provider, ask())
      fail("doveva essere un errore")
    } catch (e: AiError.Server) {
      assertEquals(503, e.code)
    }
  }

  @Test fun titleSkipsScriptAndCounter() = runBlocking {
    val request = ask().copy(messages = listOf(
      Message.System("Scrivi un titolo di 3-6 parole, in italiano, senza punteggiatura finale e senza virgolette, per questa conversazione. Rispondi solo con il titolo."),
      Message.User("Domanda: Prova\nRisposta: Testo"),
    ), maxOutputTokens = 24)
    for (script in Copione.entries) {
      state.copione = script
      val provider = CopioneAi(state) { null }.decorate(real)
      val title = provider.complete(request).message.text
      assertEquals(script.wire.replace('_', ' ').replaceFirstChar { it.uppercase() }, title)
      assertEquals(title, streamed(provider, request).filterIsInstance<ChatDelta.Text>().joinToString("") { it.text })
      assertEquals(0, state.calls)
    }
  }

  @Test fun `il router riceve sempre un JSON vuoto, anche col copione errore`() = runBlocking {
    for (copione in Copione.entries) {
      val turn = scripted(copione).complete(ask().copy(jsonSchema = JsonObject(emptyMap())))
      assertEquals(copione.name, "{}", turn.message.text)
    }
  }

  @Test fun `i modelli - quelli salvati se ci sono, altrimenti quelli di serie, mai dalla rete`() = runBlocking {
    val saved = ModelCatalogue(listOf(ModelInfo("vendor/salvato", "Salvato", ModelKind.CHAT)), emptyList())
    assertSame(saved, scripted(Copione.TESTO, saved).listModels())
    val defaults = scripted(Copione.TESTO).listModels()
    assertTrue(defaults.chat.any { it.id == AiDefaults.GROQ_CHAT })
  }

  @Test fun `col ProviderFactory vero - senza chiavi vere e senza rete, la risposta del copione`() = runBlocking {
    val http = mockk<AiHttp>()
    val copione = CopioneAi(state) { catalogs.load(it) }
    val factory = ProviderFactory(http, keys, settings, "https://example.invalid", "PampAI prove", catalogs,
      decorate = setOf<ProviderDecorator>(FaultInjector(), copione).chained())
    // Senza copione: nessuna chiave, nessun client.
    assertNull(factory.build(ProviderId.GROQ, settings.current()))

    val on = CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, EngineCopioneKeys(keys), settings)
    assertTrue(on.text, on.ok)
    val ready = factory.build(ProviderId.GROQ, settings.current()) ?: error("con la chiave finta il client c'e'")
    assertEquals(ScriptedProvider.TEXT, ready.provider.complete(ask()).message.text)
    verify { http wasNot Called }

    CopioneReceiver.process(CopioneReceiver.Command.Off, state, EngineCopioneKeys(keys), settings)
    assertNull("spento, la chiave finta se ne va con lui", factory.build(ProviderId.GROQ, settings.current()))
  }

  @Test fun `il copione sta sotto all'iniettore di guasti`() {
    val seen = mutableListOf<String>()
    val outer = object : ProviderDecorator {
      override fun decorate(provider: ChatProvider): ChatProvider = provider.also { seen += "guasti sopra ${it::class.simpleName}" }
    }
    state.copione = Copione.TESTO
    val chained = setOf(outer, CopioneAi(state) { null }).chained()
    chained(real)
    assertEquals(listOf("guasti sopra ScriptedProvider"), seen)
    state.copione = null
    assertSame("spento, il client resta quello vero", real, CopioneAi(state) { null }.decorate(real))
  }

  @Test fun `il ricevitore - la chiave finta solo se non ce n'e' nessuna, e via allo spegnimento`() = runBlocking {
    val on = CopioneReceiver.process(CopioneReceiver.Command.On(Copione.STRUMENTO), state, EngineCopioneKeys(keys), settings)
    assertTrue(on.text.contains("chiave finta salvata per groq"))
    assertTrue("segnata come verificata", keys.currentStates()[ProviderId.GROQ]?.verified == true)

    val status = CopioneReceiver.process(CopioneReceiver.Command.Status, state, EngineCopioneKeys(keys), settings)
    assertEquals(
      "copione strumento · chiavi: groq finta, gemini assente, openrouter assente, mistral assente · Aria spenta, consenso non dato",
      status.text,
    )
    assertFalse("mai il valore", status.text.contains(CopioneReceiver.FAKE_KEY))

    val off = CopioneReceiver.process(CopioneReceiver.Command.Off, state, EngineCopioneKeys(keys), settings)
    assertTrue(off.text, off.text.contains("chiave finta tolta"))
    assertNull(keys.key(ProviderId.GROQ))
    assertNull(state.copione)
  }

  @Test fun `il ricevitore - una chiave che c'e' non si tocca, ne' accendendo ne' spegnendo`() = runBlocking {
    keys.set(ProviderId.GEMINI, "chiave-di-prova-gemini")
    keys.markVerified(ProviderId.GEMINI, 1L)
    CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, EngineCopioneKeys(keys), settings)
    assertNull("niente chiave finta", keys.key(ProviderId.GROQ))
    CopioneReceiver.process(CopioneReceiver.Command.Off, state, EngineCopioneKeys(keys), settings)
    assertEquals("chiave-di-prova-gemini", keys.key(ProviderId.GEMINI))
  }

  @Test fun `il ricevitore - una chiave messa a mano al posto di quella finta resta allo spegnimento`() = runBlocking {
    CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, EngineCopioneKeys(keys), settings)
    keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
    CopioneReceiver.process(CopioneReceiver.Command.Off, state, EngineCopioneKeys(keys), settings)
    assertEquals("chiave-di-prova-groq", keys.key(ProviderId.GROQ))
  }

  @Test fun `il ricevitore - un comando sconosciuto non cambia niente`() = runBlocking {
    val summary = CopioneReceiver.process(CopioneReceiver.Command.of(null, "a caso"), state, EngineCopioneKeys(keys), settings)
    assertFalse(summary.text, summary.ok)
    assertNull(state.copione)
    assertEquals(CopioneReceiver.Command.Status, CopioneReceiver.Command.of("status", null))
    assertEquals(CopioneReceiver.Command.Off, CopioneReceiver.Command.of(null, " Spento "))
  }

  @Test fun `nella debug il ricevitore c'e', esportato solo a chi ha DUMP`() {
    val info = context.packageManager.getReceiverInfo(ComponentName(context, CopioneReceiver::class.java), 0)
    assertTrue(info.exported)
    assertEquals("android.permission.DUMP", info.permission)
  }

  @Test fun `C2 - transcribe col copione acceso non tocca il client vero, e con errore da' 503`() = runBlocking {
    val wav = File(dir, "prova.wav").apply { writeBytes(ByteArray(32) { 1 }) }
    val options = TranscribeOptions(AiDefaults.GROQ_STT, "it", null)
    val testo = scripted(Copione.TESTO).transcribe(wav, "audio/wav", options)
    assertTrue("testo finto non vuoto", testo.text.isNotBlank())
    val strumento = scripted(Copione.STRUMENTO).transcribe(wav, "audio/wav", options)
    assertTrue("testo finto non vuoto", strumento.text.isNotBlank())
    try {
      scripted(Copione.ERRORE).transcribe(wav, "audio/wav", options)
      fail("con copione errore la trascrizione deve rispondere 503")
    } catch (e: AiError.Server) {
      assertEquals(503, e.code)
    }
  }

  @Test fun `C8 - CLI accetta op=off e op=on con copione in modo coerente`() {
    assertEquals(CopioneReceiver.Command.Off, CopioneReceiver.Command.of("off", null))
    assertEquals(CopioneReceiver.Command.Off, CopioneReceiver.Command.of(" OFF ", null))
    assertEquals(CopioneReceiver.Command.On(Copione.TESTO), CopioneReceiver.Command.of("on", "testo"))
    assertEquals(CopioneReceiver.Command.On(Copione.STRUMENTO), CopioneReceiver.Command.of("on", "strumento"))
    assertEquals(CopioneReceiver.Command.On(Copione.ERRORE), CopioneReceiver.Command.of("on", "errore"))
    assertTrue(CopioneReceiver.Command.of("on", null) is CopioneReceiver.Command.Invalid)
  }

  @Test fun `C8 - chiave reale non verificata non viene sovrascritta, la finta va su un altro servizio libero e off pulisce solo lei`() = runBlocking {
    keys.set(ProviderId.GROQ, "chiave-di-prova-groq-non-verificata")
    val on = CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, EngineCopioneKeys(keys), settings)
    assertTrue(on.text, on.ok)
    assertEquals("la chiave reale non verificata su Groq non deve mai essere sovrascritta",
      "chiave-di-prova-groq-non-verificata", keys.key(ProviderId.GROQ))
    assertTrue("deve esserci almeno un servizio verificato con la chiave finta per ProviderFactory.ordered",
      keys.currentStates().values.any { it.verified })
    assertEquals(CopioneReceiver.FAKE_KEY, keys.key(ProviderId.GEMINI))

    CopioneReceiver.process(CopioneReceiver.Command.Off, state, EngineCopioneKeys(keys), settings)
    assertEquals("off non deve toccare la chiave reale", "chiave-di-prova-groq-non-verificata", keys.key(ProviderId.GROQ))
    assertNull("off deve togliere la chiave finta dal servizio libero usato", keys.key(ProviderId.GEMINI))
  }

  @Test fun `C8 - crash tra fakeKeyOurs e saveFake lascia off in grado di pulire la sentinella senza toccare chiavi reali`() = runBlocking {
    val realKeys = EngineCopioneKeys(keys)
    var fakeKeyOursDuringSave: Boolean? = null
    val crashingKeys = object : CopioneKeys by realKeys {
      override suspend fun saveFake(provider: ProviderId) {
        fakeKeyOursDuringSave = state.fakeKeyOurs
        realKeys.saveFake(provider)
        throw RuntimeException("crash simulato subito dopo saveFake")
      }
    }
    runCatching { CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, crashingKeys, settings) }
    assertEquals("fakeKeyOurs deve essere gia' true prima di scrivere la sentinella", true, fakeKeyOursDuringSave)

    CopioneReceiver.process(CopioneReceiver.Command.Off, state, realKeys, settings)
    assertNull("dopo un crash seguito da off la sentinella deve sparire dallo store", keys.key(ProviderId.GROQ))
  }

  @Test fun `C8 - off rimuove la chiave finta prima di spegnere il copione`() = runBlocking {
    val realKeys = EngineCopioneKeys(keys)
    CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, realKeys, settings)
    var copioneDuringRemove: Copione? = null
    val observingKeys = object : CopioneKeys by realKeys {
      override suspend fun removeFake(provider: ProviderId): Boolean {
        copioneDuringRemove = state.copione
        return realKeys.removeFake(provider)
      }
    }
    CopioneReceiver.process(CopioneReceiver.Command.Off, state, observingKeys, settings)
    assertEquals("il copione deve restare acceso finche' la sentinella non e' stata rimossa", Copione.TESTO, copioneDuringRemove)
    assertNull(state.copione)
    assertNull(keys.key(ProviderId.GROQ))
  }

  @Test fun `V3 - secondo on dopo crash tra set e markVerified riusa il primo servizio e off pulisce tutto`() = runBlocking {
    val realKeys = EngineCopioneKeys(keys)
    // Crash simulato: set(GROQ, FAKE_KEY) riesce ma markVerified viene interrotto.
    val crashingBetweenSetAndVerify = object : CopioneKeys by realKeys {
      override suspend fun saveFake(provider: ProviderId) {
        keys.set(provider, CopioneReceiver.FAKE_KEY)
        throw RuntimeException("crash simulato tra set e markVerified")
      }
    }
    runCatching { CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, crashingBetweenSetAndVerify, settings) }
    assertEquals(CopioneReceiver.FAKE_KEY, keys.key(ProviderId.GROQ))
    assertEquals(false, keys.currentStates()[ProviderId.GROQ]?.verified)

    // Secondo on al riavvio: deve riutilizzare GROQ senza occupare GEMINI.
    val secondOn = CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, realKeys, settings)
    assertTrue(secondOn.text, secondOn.ok)
    assertEquals(CopioneReceiver.FAKE_KEY, keys.key(ProviderId.GROQ))
    assertEquals(true, keys.currentStates()[ProviderId.GROQ]?.verified)
    assertNull("non deve occupare un secondo servizio", keys.key(ProviderId.GEMINI))

    // Off rimuove tutto senza lasciare sentinelle orfane.
    CopioneReceiver.process(CopioneReceiver.Command.Off, state, realKeys, settings)
    for (p in ProviderId.entries) {
      assertNull("sentinella rimasta su ${p.id}", keys.key(p))
    }
  }

  @Test fun `V3b - UI saveAndVerify concorrente con off conserva chiave reale`() = runBlocking {
    val realKeys = EngineCopioneKeys(keys)
    val verifier = mockk<AiKeyVerifier>(relaxed = true)
    coEvery { verifier.verify(any()) } returns VerifyResult.Invalid
    val vm = AssistantSettingsViewModel(
      settingsStore = settings,
      keyStore = keys,
      verifier = verifier,
      catalogs = catalogs,
      diagnostics = mockk(relaxed = true),
      pampaiStore = mockk(relaxed = true),
      registryHolder = mockk(relaxed = true),
      remoteCatalogs = mockk(relaxed = true),
      engineStore = mockk(relaxed = true),
    )

    // Accende il copione (scrive FAKE_KEY su GROQ).
    CopioneReceiver.process(CopioneReceiver.Command.On(Copione.TESTO), state, realKeys, settings)
    assertEquals(CopioneReceiver.FAKE_KEY, keys.key(ProviderId.GROQ))

    // Sospende off dentro removeFake (sotto KeyStoreWriteLock.mutex) mentre la UI prova a salvare una chiave reale.
    val inRemoveFake = CompletableDeferred<Unit>()
    val releaseRemoveFake = CompletableDeferred<Unit>()
    val pausingKeys = object : CopioneKeys by realKeys {
      override suspend fun removeFake(provider: ProviderId): Boolean {
        if (provider == ProviderId.GROQ) {
          inRemoveFake.complete(Unit)
          releaseRemoveFake.await()
        }
        return realKeys.removeFake(provider)
      }
    }
    val offJob = async(Dispatchers.Default) {
      CopioneReceiver.process(CopioneReceiver.Command.Off, state, pausingKeys, settings)
    }
    try {
      withTimeout(5_000) { inRemoveFake.await() }
      val uiJob = async(Dispatchers.Default) {
        vm.saveAndVerify(ProviderId.GROQ, "chiave-reale-ui-di-prova")
      }
      delay(60)
      assertFalse("saveAndVerify deve aspettare KeyStoreWriteLock prima di scrivere", uiJob.isCompleted)
      assertEquals(CopioneReceiver.FAKE_KEY, keys.key(ProviderId.GROQ))

      releaseRemoveFake.complete(Unit)
      withTimeout(5_000) { offJob.await() }
      withTimeout(5_000) { uiJob.await() }

      assertEquals("la chiave reale salvata dalla UI durante off non deve andare persa", "chiave-reale-ui-di-prova", keys.key(ProviderId.GROQ))
      assertNull(state.copione)
    } finally {
      releaseRemoveFake.complete(Unit)
    }
  }
}
