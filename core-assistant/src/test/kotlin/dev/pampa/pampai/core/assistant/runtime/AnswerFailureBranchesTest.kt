package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.AiResponse
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.SwitchReason
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (R1 del verbale di verifica di D1) · I rami d'errore di `AssistantEngine.answer` provati col codice vero:
 * `AssistantEngine.execute`, Room in memoria e una rete finta che risponde come il servizio. Quattro casi: il 429, il 401,
 * un errore generico e una risposta del modello fermata a meta'. Per ognuno si guarda il risultato, l'ultimo stato
 * pubblicato e la riga salvata su disco, **com'erano prima della divisione di `answer`** (le prove non cambiano il codice).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AnswerFailureBranchesTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  /** Cosa risponde il servizio: [stream] decide il flusso della risposta, [status] e' il codice HTTP che si vede. */
  private class Service(val status: Int, val stream: () -> Flow<String>) {
    val urls = Collections.synchronizedList(mutableListOf<String>())
    /** L'ultima richiesta in streaming: dice quali strumenti sono stati offerti al modello. */
    @Volatile var sent: JsonObject? = null
    val http: AiHttp = mockk<AiHttp>().also { http ->
      coEvery { http.postJson(any(), any(), any(), any(), any()) } coAnswers {
        urls += arg<String>(0)
        arg<(Int, Map<String, String>) -> Unit>(4).invoke(status, emptyMap())
        if (status != 200) throw errorFor(status)
        AiResponse(200, Json.parseToJsonElement(COMPLETION), emptyMap(), RateLimitInfo.EMPTY)
      }
      every { http.postJsonStream(any(), any(), any(), any(), any(), any()) } answers {
        urls += arg<String>(0)
        sent = arg<JsonObject>(2)
        arg<(Int, Map<String, String>) -> Unit>(5).invoke(status, emptyMap())
        stream()
      }
      val internalStream = AiHttp::class.java.declaredMethods
        .firstOrNull { it.name.startsWith("postJsonStream") && it.parameterCount == 7 }
      if (internalStream != null) {
        every {
          internalStream.invoke(
            http, any<String>(), any<Map<String, String>>(), any<JsonObject>(), anyNullable<Int>(),
            any<(Map<String, String>) -> Unit>(), any<(Int, Map<String, String>) -> Unit>(), any<() -> Unit>(),
          )
        } answers {
          urls += arg<String>(0)
          sent = arg<JsonObject>(2)
          arg<(Int, Map<String, String>) -> Unit>(5).invoke(status, emptyMap())
          stream()
        }
      }
    }
  }

  private inner class World(service: Service) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.cacheDir, "answer-failures-${UUID.randomUUID()}").also { it.mkdirs() }
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    val settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "settings.preferences_pb") }))
    val catalogs = ModelCatalogStore(File(dir, "models"))
    val factory = ProviderFactory(service.http, keys, settings, "https://example.invalid", "PampAI prove", catalogs)
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    val quiet = QuietResearch(context, db)
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)

    /** Gli stati che l'engine ha pubblicato al runtime, nell'ordine; e il lavoro della domanda (per fermarla come l'utente). */
    val states = Collections.synchronizedList(mutableListOf<AssistantState>())
    @Volatile var questionJob: Job? = null

    init {
      runBlocking {
        keys.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
        keys.markVerified(ProviderId.OPENROUTER, 1L)
        settings.setEnabled(true)
        settings.setChatOrder(listOf(ProviderId.OPENROUTER))
        settings.setChatModel(ProviderId.OPENROUTER, FreeOnlyTest.FREE)
        settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
        catalogs.save(ProviderId.OPENROUTER, FreeOnlyTest.CATALOGUE)
      }
    }

    fun engine(appSettings: PampaiSettingsStore = mockk<PampaiSettingsStore>().also { coEvery { it.current() } returns PampaiSettings(quickCommands = false) }): AssistantEngine {
      val remote = mockk<RemoteSwitches>(relaxed = true)
      coEvery { remote.stopMessage() } returns null
      val selection = mockk<ModelSelection>(relaxed = true)
      every { selection.state } returns MutableStateFlow(ModelPickerState())
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      every { runtime.attach(any(), any()) } answers { questionJob = secondArg(); true }
      every { runtime.publish(any(), any()) } answers { states += secondArg<AssistantState>(); true }
      every { runtime.modelSelection } returns selection
      every { runtime.scope } returns CoroutineScope(Job().apply { cancel() })
      coEvery { runtime.preflight(any()) } returns Unit
      return AssistantEngine(context, runtime, RegistryHolder(), factory, settings, appSettings, repo, MemoryRepository(db.memories()),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        ScreenContextStore(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        remote, mockk(relaxed = true), OperationLedger(db), mockk(relaxed = true), quiet.budgets, quiet.foreground)
    }

    suspend fun conversation(): Long = repo.createConversation("prova errori", 1)
    fun request(cid: Long) = AssistantRequest(cid, "ciao", AskMode.TEXT)

    /** Il messaggio della risposta salvato su disco (l'ultimo dell'assistente) e la sua riga di `runs`. */
    suspend fun savedAnswer(cid: Long) = repo.observeMessages(cid).first().last { it.role == dev.pampa.pampai.core.assistant.db.MessageRole.ASSISTANT }
    suspend fun savedRun(cid: Long, messageId: Long) = repo.observeRuns(cid).first().single { it.messageId == messageId }

    override fun close() {
      db.close()
      scope.cancel()
      dir.deleteRecursively()
    }
  }

  @Test fun `429 - limite al minuto salvato e mostrato`() = runBlocking {
    World(Service(429) { flow { throw errorFor(429) } }.also { service = it }).use { w ->
      val cid = w.conversation()
      val result = withTimeout(60_000) { w.engine().execute(w.request(cid), 1) }
      assertNull(result.answer)
      assertEquals(FailureKind.RATE_LIMITED, result.failure)
      assertEquals(false, result.cancelled)
      assertEquals(ProviderId.OPENROUTER, result.provider)
      // 600 s di attesa sono piu' del massimo che l'engine aspetta da solo (60 s): fallisce subito, senza riprovare.
      assertEquals(AriaFailureCase.LIMIT_SHORT, result.failureCase)
      assertEquals(600, result.retryAfterSec)
      assertTrue("il servizio e' stato chiamato", service.urls.isNotEmpty())
      val last = w.states.last()
      assertTrue("l'ultimo stato e' Failed: $last", last is AssistantState.Failed)
      assertEquals(FailureKind.RATE_LIMITED, (last as AssistantState.Failed).kind)
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.FAILED, saved.status)
      assertEquals(FailureKind.RATE_LIMITED, saved.failureKind)
      val run = w.savedRun(cid, saved.id)
      assertEquals("failed", run.outcome)
      assertEquals(429, run.failure?.httpCode)
    }
  }

  @Test fun `401 - chiave rifiutata salvata e mostrata`() = runBlocking {
    World(Service(401) { flow { throw errorFor(401) } }.also { service = it }).use { w ->
      val cid = w.conversation()
      val result = withTimeout(60_000) { w.engine().execute(w.request(cid), 1) }
      assertNull(result.answer)
      assertEquals(FailureKind.UNAUTHORIZED, result.failure)
      assertEquals(AriaFailureCase.KEY_REFUSED, result.failureCase)
      assertEquals(false, result.cancelled)
      val last = w.states.last()
      assertTrue("l'ultimo stato e' Failed: $last", last is AssistantState.Failed)
      assertEquals(FailureKind.UNAUTHORIZED, (last as AssistantState.Failed).kind)
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.FAILED, saved.status)
      assertEquals(FailureKind.UNAUTHORIZED, saved.failureKind)
      val run = w.savedRun(cid, saved.id)
      assertEquals("failed", run.outcome)
      assertEquals(401, run.failure?.httpCode)
    }
  }

  @Test fun `errore generico - qualcosa e' andato storto`() = runBlocking {
    // Un difetto dopo l'avvio del turno: la lettura delle impostazioni dell'app lancia la seconda volta.
    World(Service(200) { flow { emit(PARTIAL) ; awaitCancellation() } }.also { service = it }).use { w ->
      val cid = w.conversation()
      var calls = 0
      val appSettings = mockk<PampaiSettingsStore>()
      coEvery { appSettings.current() } answers {
        if (++calls > 1) throw IllegalStateException("difetto di prova") else PampaiSettings(quickCommands = false)
      }
      val result = withTimeout(60_000) { w.engine(appSettings).execute(w.request(cid), 1) }
      assertNull(result.answer)
      assertEquals(FailureKind.UNKNOWN, result.failure)
      assertEquals(false, result.cancelled)
      assertTrue("l'errore e' passato da una seconda lettura: $calls", calls > 1)
      val last = w.states.last()
      assertTrue("l'ultimo stato e' Failed: $last", last is AssistantState.Failed)
      assertEquals(FailureKind.UNKNOWN, (last as AssistantState.Failed).kind)
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.FAILED, saved.status)
      assertEquals(FailureKind.UNKNOWN, saved.failureKind)
      assertEquals("failed", w.savedRun(cid, saved.id).outcome)
    }
  }

  @Test fun `risposta fermata a meta - resta il parziale`() = runBlocking {
    World(Service(200) { flow { emit(PARTIAL); awaitCancellation() } }.also { service = it }).use { w ->
      val cid = w.conversation()
      val pending = async(Dispatchers.IO) { w.engine().execute(w.request(cid), 1) }
      // Aspetta che il primo pezzo di testo sia arrivato allo stato, poi ferma la domanda come il tasto «Ferma».
      withTimeout(30_000) {
        while (w.states.none { it is AssistantState.Answering && it.partial.isNotBlank() }) delay(20)
      }
      w.questionJob!!.cancel()
      val result = withTimeout(30_000) { pending.await() }
      assertNull(result.answer)
      assertNull(result.failure)
      assertEquals(true, result.cancelled)
      val last = w.states.last()
      assertTrue("l'ultimo stato e' Cancelled: $last", last is AssistantState.Cancelled)
      assertTrue("il parziale e' nello stato: $last", (last as AssistantState.Cancelled).partial.orEmpty().contains("pezzo"))
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.CANCELLED, saved.status)
      assertTrue("il parziale e' su disco: '${saved.text}'", saved.text.contains("pezzo"))
      assertEquals("cancelled", w.savedRun(cid, saved.id).outcome)
    }
  }

  /**
   * 2.0.2 · Il modello scrive due parole, chiama uno strumento e poi non risponde. Le due parole a schermo non ci sono gia'
   * piu': non devono restare nella chat salvata accanto all'errore, ne' tornare al modello come una risposta.
   */
  @Test fun `testo ritirato - non resta accanto all'errore`() {
    // Il salvataggio ogni 300 ms a volte arriva in tempo a svuotare la riga da solo: vale il giro in cui le parole c'erano ancora.
    assertTrue("le parole non erano mai rimaste su disco fino all'errore", (1..6).any { withdrawnText() })
  }

  /** Vero se le parole erano ancora in Room quando la risposta e' stata segnata come fallita. */
  private fun withdrawnText(): Boolean = runBlocking {
    val calls = java.util.concurrent.atomic.AtomicInteger()
    World(Service(200) {
      flow {
        if (calls.incrementAndGet() == 1) {
          emit(chunk("Controllo subito quello che mi hai chiesto."))
          // Piu' di un giro del salvataggio parziale (300 ms): le parole sono gia' su disco.
          delay(1_000)
          emit(TOOL_CALL)
          emit(TOOL_STOP)
        } else emit(STOP)
      }
    }.also { service = it }).use { w ->
      val sql = w.db.openHelper.writableDatabase
      sql.execSQL("CREATE TABLE prima_dell_errore(text TEXT)")
      sql.execSQL("CREATE TRIGGER segna BEFORE UPDATE OF status ON messages WHEN NEW.status = 'FAILED' BEGIN INSERT INTO prima_dell_errore VALUES(OLD.text); END")
      val cid = w.conversation()
      val result = withTimeout(60_000) { w.engine().execute(w.request(cid), 1) }
      assertTrue("le parole si erano viste", w.states.any { it is AssistantState.Answering && "Controllo" in it.partial })
      assertNull(result.answer)
      assertEquals(FailureKind.PROVIDER, result.failure)
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.FAILED, saved.status)
      assertEquals(SwitchReason.EMPTY_ANSWER, w.savedRun(cid, saved.id).failure?.reason)
      assertEquals("", saved.text)
      assertNull((w.states.last() as AssistantState.Failed).partial)
      sql.query("SELECT text FROM prima_dell_errore").use { it.moveToFirst() && "Controllo" in it.getString(0).orEmpty() }
    }
  }

  /**
   * F12.pampai.6b2 (§ 3.2, § 9.2.5) · Dal motore vero: il servizio finto scrive nello stesso testo il blocco Python con
   * `np.array([[1, 2]])` e il marcatore `[[apri:Meteo]]` in fondo. In Room il codice e' intero, il chip c'e', il marcatore no,
   * e il `Done` ha lo stesso testo di Room. Senza la riparazione `ChipParser` salvava `np.array()`.
   */
  @Test fun codeAnswerKeepsDoubleBrackets() = runBlocking {
    val text = "Ecco, con `np.array([[1, 2]])`:\n\n```python\nx = np.array([[1, 2]])\nfirst = grid[[0]]\n\n\ndef f():\n    return x\n```\n\nFatto. [[apri:Meteo]]"
    World(Service(200) { flow { emit(chunk(text)); emit(STOP) } }.also { service = it }).use { w ->
      val cid = w.conversation()
      val result = withTimeout(60_000) { w.engine().execute(w.request(cid), 1) }
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.DONE, saved.status)
      listOf("`np.array([[1, 2]])`", "x = np.array([[1, 2]])", "first = grid[[0]]", "    return x\n```").forEach {
        assertTrue("$it in Room: ${saved.text}", it in saved.text)
      }
      assertTrue("le due righe vuote del blocco restano", "grid[[0]]\n\n\ndef f():" in saved.text)
      assertTrue("il marcatore del chip no", "[[apri:" !in saved.text)
      assertEquals(listOf(dev.antigravity.fluidengine.ai.orchestrator.AnswerChip("apri", "Meteo")), saved.chips)
      val done = w.states.last() as AssistantState.Done
      assertEquals(saved.text, done.answer)
      assertEquals(saved.text, result.answer)
    }
  }

  /**
   * Giro 1 di correzioni della `.6b2` (rilievo 4 della logica, nota 9 dell'interfaccia) · N-15 dal motore vero: la domanda
   * fallisce senza testo (un difetto dopo l'avvio del turno), poi «Riprova» (`Anchor.Regenerate`) riesce. In Room resta una
   * risposta sola, senza frecce (`version == null`): il tentativo vuoto l'ha tolto `pruneFailedAttempts` dopo `commitTurn`.
   * Se si toglie quella chiamata, la risposta si mostra «2/2» e la prova cade.
   */
  @Test fun failedThenRetryLeavesOneVersion() = runBlocking {
    World(Service(200) { flow { emit(chunk("Risposta di prova dopo il riprovo.")); emit(STOP) } }.also { service = it }).use { w ->
      val cid = w.conversation()
      var calls = 0
      val broken = mockk<PampaiSettingsStore>()
      coEvery { broken.current() } answers {
        if (++calls > 1) throw IllegalStateException("difetto di prova") else PampaiSettings(quickCommands = false)
      }
      val failed = withTimeout(60_000) { w.engine(broken).execute(w.request(cid), 1) }
      assertEquals(FailureKind.UNKNOWN, failed.failure)
      val attempt = w.savedAnswer(cid)
      assertEquals(MessageStatus.FAILED, attempt.status)
      assertTrue("il tentativo non ha testo: '${attempt.text}'", attempt.text.isBlank())
      val retried = withTimeout(60_000) {
        w.engine().execute(w.request(cid).copy(anchor = dev.pampa.pampai.core.assistant.db.Anchor.Regenerate(attempt.id)), 2)
      }
      assertEquals("Risposta di prova dopo il riprovo.", retried.answer)
      val answers = w.repo.observeMessages(cid).first().filter { it.role == dev.pampa.pampai.core.assistant.db.MessageRole.ASSISTANT }
      assertEquals("una risposta sola: $answers", 1, answers.size)
      assertNull("nessuna freccia «2/2»", answers.single().version)
      assertNull("il tentativo vuoto non c'e' piu'", w.repo.message(attempt.id))
      assertTrue(w.repo.observeRuns(cid).first().none { it.messageId == attempt.id })
    }
  }

  /**
   * 2.0.2 (R39.5) · Un'azione arrivata in una risposta incompleta non parte, e non resta il testo che l'annunciava (una risposta
   * di solo testo tagliata resta invece la risposta, come prima): [attempts] chiamate al servizio, l'errore atteso, niente testo.
   * [text] ha almeno 24 lettere (sotto, l'engine non lo mostra) e si ferma un secondo, cosi' le parole sono gia' su disco; [end] arriva tutto insieme e il flusso si chiude subito.
   * E' il caso stretto: fra `Working` e l'errore non passa niente, e chi raccoglie lo stato ha ancora in mano `Answering`.
   * Passa solo se il motore legge `live.value` al momento dell'errore.
   */
  private fun incomplete(text: String?, end: () -> List<String>, attempts: Int, kind: FailureKind, reason: SwitchReason?) = runBlocking {
    World(Service(200) { flow { text?.let { emit(chunk(it)); delay(1_000) }; end().forEach { emit(it) } } }.also { service = it }).use { w ->
      val cid = w.conversation()
      val result = withTimeout(60_000) { w.engine().execute(w.request(cid), 1) }
      if (text != null) assertTrue("le parole si erano viste", w.states.any { it is AssistantState.Answering && text in it.partial })
      assertNull(result.answer)
      assertEquals(kind, result.failure)
      assertEquals("chiamate: ${service.urls}", attempts, service.urls.count { "chat/completions" in it })
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.FAILED, saved.status)
      assertEquals("il testo mostrato si ritira", "", saved.text)
      assertNull((w.states.last() as AssistantState.Failed).partial)
      val run = w.savedRun(cid, saved.id)
      assertEquals(reason, run.failure?.reason)
      assertTrue("nessuno strumento e' partito: ${run.tools}", run.tools.isEmpty())
      assertEquals("niente torna al modello", false, w.repo.replaysInterrupted(saved.id))
    }
  }

  @Test fun `chiamata tagliata due volte - via anche il testo prima della chiamata`() =
    incomplete("Metto subito la sveglia per domani mattina alle", { listOf(TOOL_CALL, finish("length")) }, 2, FailureKind.PROVIDER, SwitchReason.EMPTY_ANSWER)

  @Test fun `chiamata tagliata due volte - lo strumento non parte`() =
    incomplete(null, { listOf(TOOL_CALL, finish("length")) }, 2, FailureKind.PROVIDER, SwitchReason.EMPTY_ANSWER)

  @Test fun `chiamata bloccata - nessuna riprova e niente testo`() =
    incomplete("Ecco come si fa, un passaggio alla volta:", { listOf(TOOL_CALL, finish("content_filter")) }, 1, FailureKind.BLOCKED, null)

  /** Lo strumento offerto ha dei parametri e il suo `arguments` non arriva mai: niente azione, niente riprova. */
  @Test fun `flusso chiuso dopo il nome dello strumento - nessuna riprova`() =
    incomplete("Controllo subito quello che mi hai chiesto.", { listOf(call(offeredTool(), null)) }, 1, FailureKind.PROVIDER, SwitchReason.PARSE)

  /** Il primo strumento con dei parametri fra quelli mandati al modello in questa richiesta: l'engine controlla solo quelli. */
  private fun offeredTool(): String = service.sent!!.getValue("tools").jsonArray.map { it.jsonObject.getValue("function").jsonObject }
    .first { it["parameters"]?.jsonObject?.get("properties")?.jsonObject.orEmpty().isNotEmpty() }.getValue("name").jsonPrimitive.content

  /** Il caso che non deve cambiare: gli argomenti ci sono tutti, manca solo la conferma. Lo strumento parte e la risposta arriva. */
  @Test fun `flusso chiuso con gli argomenti completi - lo strumento parte`() = runBlocking {
    val calls = java.util.concurrent.atomic.AtomicInteger()
    World(Service(200) {
      flow {
        if (calls.incrementAndGet() == 1) emit(call("calcola", """{"espressione":"2+2"}"""))
        else { emit(chunk("Fa 4.")); emit(STOP) }
      }
    }.also { service = it }).use { w ->
      val cid = w.conversation()
      val result = withTimeout(60_000) { w.engine().execute(w.request(cid), 1) }
      assertEquals("Fa 4.", result.answer)
      val saved = w.savedAnswer(cid)
      assertEquals(MessageStatus.DONE, saved.status)
      assertEquals(listOf("calcola"), w.savedRun(cid, saved.id).tools.map { it.name })
    }
  }

  // La rete finta che la prova in corso ha messo su (le prove girano una alla volta, ognuna ne ha una sua).
  private lateinit var service: Service

  companion object {
    private const val COMPLETION = """{"id":"prova","model":"prova","choices":[{"index":0,"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""
    private const val PARTIAL = """{"id":"prova","model":"prova","choices":[{"index":0,"delta":{"role":"assistant","content":"un pezzo di risposta lungo piu di ventiquattro lettere"}}]}"""
    private const val TOOL_CALL = """{"id":"prova","model":"prova","choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"strumento_di_prova","arguments":"{}"}}]}}]}"""
    private const val TOOL_STOP = """{"id":"prova","model":"prova","choices":[{"index":0,"delta":{},"finish_reason":"tool_calls"}]}"""
    private const val STOP = """{"id":"prova","model":"prova","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}"""

    fun finish(reason: String) = """{"id":"prova","model":"prova","choices":[{"index":0,"delta":{},"finish_reason":"$reason"}]}"""

    /** Il pezzo di stream con uno strumento; [arguments] null = il servizio ha mandato solo il nome. */
    fun call(name: String, arguments: String?): String = kotlinx.serialization.json.buildJsonObject {
      put("id", kotlinx.serialization.json.JsonPrimitive("prova"))
      put("model", kotlinx.serialization.json.JsonPrimitive("prova"))
      put("choices", kotlinx.serialization.json.buildJsonArray {
        add(kotlinx.serialization.json.buildJsonObject {
          put("index", kotlinx.serialization.json.JsonPrimitive(0))
          put("delta", kotlinx.serialization.json.buildJsonObject {
            put("tool_calls", kotlinx.serialization.json.buildJsonArray {
              add(kotlinx.serialization.json.buildJsonObject {
                put("index", kotlinx.serialization.json.JsonPrimitive(0))
                put("id", kotlinx.serialization.json.JsonPrimitive("c1"))
                put("type", kotlinx.serialization.json.JsonPrimitive("function"))
                put("function", kotlinx.serialization.json.buildJsonObject {
                  put("name", kotlinx.serialization.json.JsonPrimitive(name))
                  arguments?.let { put("arguments", kotlinx.serialization.json.JsonPrimitive(it)) }
                })
              })
            })
          })
        })
      })
    }.toString()

    /** Un pezzo dello stream con [content] (le virgolette e gli a capo scritti come JSON). */
    fun chunk(content: String): String = kotlinx.serialization.json.buildJsonObject {
      put("id", kotlinx.serialization.json.JsonPrimitive("prova"))
      put("model", kotlinx.serialization.json.JsonPrimitive("prova"))
      put("choices", kotlinx.serialization.json.buildJsonArray {
        add(kotlinx.serialization.json.buildJsonObject {
          put("index", kotlinx.serialization.json.JsonPrimitive(0))
          put("delta", kotlinx.serialization.json.buildJsonObject {
            put("role", kotlinx.serialization.json.JsonPrimitive("assistant"))
            put("content", kotlinx.serialization.json.JsonPrimitive(content))
          })
        })
      })
    }.toString()

    fun errorFor(status: Int): AiError = when (status) {
      429 -> AiError.RateLimited(retryAfterSec = 600.0, rateLimit = RateLimitInfo.EMPTY, message = "Rate limit exceeded: free-models-per-min", httpCode = 429)
      401 -> AiError.Unauthorized("User not found.", httpCode = 401)
      else -> error("codice non previsto: $status")
    }
  }
}
