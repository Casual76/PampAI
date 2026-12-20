package dev.pampa.pampai.core.assistant.assist.foto

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipt
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.durable.BudgetAttempt
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertNotNull

/**
 * F12.pampai.27a · Il banco dell'invio delle foto: deposito delle chiavi, cataloghi, fabbrica e client Gemini e OpenRouter
 * **veri** dell'engine, con le connessioni portate su un server locale. Nessuna rete esterna e nessuna chiave vera.
 */
internal class FotoKit(databaseFile: File? = null) : AutoCloseable {
  val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val dir = File(context.cacheDir, "foto-${UUID.randomUUID()}").also { it.mkdirs() }
  val db: PampaiDatabase =
    if (databaseFile == null) Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build() else apri(context, databaseFile)
  val server = TinyHttpServer()
  /** Le richieste arrivate, percorso e corpo. */
  val arrivate: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())

  /** La rete c'e' per Android, ma la connessione al servizio non si apre. */
  @Volatile var staccata = false

  private class Cifra : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:")
  }

  val chiavi = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), Cifra())
  val impostazioni = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
  val cataloghi = ModelCatalogStore(File(dir, "models"))
  val preferenze = PampaiSettingsStore(context)
  private val http = AiHttp("prova").also { http ->
    val locale: (URL) -> HttpURLConnection = { url -> URL((if (staccata) CHIUSA else server.base) + url.path).openConnection() as HttpURLConnection }
    AiHttp::class.java.getDeclaredField("openConnection").apply { isAccessible = true }.set(http, locale)
  }
  /** Un client finto al posto di quello vero, per le prove che non riguardano la rete. */
  @Volatile var decora: (ChatProvider) -> ChatProvider = { it }
  val fabbrica = ProviderFactory(http, chiavi, impostazioni, "https://example.invalid", "PampAI prove", cataloghi, decorate = { decora(it) })

  /** Quanto e' avanti l'orologio dei conti (tetto del giorno e attese), in millisecondi. */
  @Volatile var avanti = 0L

  /** Un processo di PampAI sopra gli stessi dati: un altro [Processo] vale come un riavvio. */
  inner class Processo(val ledger: BudgetLedger = BudgetLedger(db)) {
    val budgets = RuntimeBudgetCoordinator(ledger, db) { System.currentTimeMillis() + avanti }
    val tetto = SpendCapCoordinator(preferenze, budgets, { db.durable() }, clock = { System.currentTimeMillis() + avanti })
    /** Room occupata, ma solo per chi legge le ricevute. */
    @Volatile var occupata = false
    /** Come [occupata], ma solo per l'elenco intero: quello da cui il ponte conta i limiti. */
    @Volatile var senzaElenco = false
    private fun elenco() = Throwable().stackTrace.any { it.className.endsWith(".RicevuteFoto") && it.methodName == "all" }
    /** Succede una volta sola, alla prima lettura dopo un elenco perso: il ponte ha contato i limiti e sta per accettare. */
    @Volatile var dopoElencoPerso: (() -> Unit)? = null
    @Volatile private var perso = false
    private fun aperto(): PampaiDatabase {
      check(!occupata) { "occupata" }
      if (senzaElenco && elenco()) { perso = true; error("occupata") }
      if (perso) { perso = false; dopoElencoPerso?.let { dopoElencoPerso = null; it() } }
      return db
    }
    val ricevute = RicevuteFoto(::aperto)
    val modelli = ModelliFoto(preferenze, impostazioni, chiavi, fabbrica, budgets, tetto, ricevute, { db })
    val invio = InvioFoto(modelli, budgets)
    suspend fun riconcilia() = budgets.reconcilePhotos(ricevute)

    private var presi = 0

    /** Accetta, mette in coda e segna `editing`, come fara' l'ospite. A piu' di un minuto l'una dall'altra: qui non si provano i limiti. */
    suspend fun piano(op: String, app: String = GALLERIA, conSelezione: Boolean = false): PianoFoto {
      val piano = modelli.piano(app, op, "impronta-$app-$op", conSelezione)
      val r = AiAssistImageEditReceipt(piano.chiave, app, op, System.currentTimeMillis() + 61_000L * presi++, AiAssistImageEdit.StateAccepted)
      withContext(Dispatchers.IO) {
        ricevute.put(r)
        ricevute.put(r.copy(state = AiAssistImageEdit.StateScheduled))
        ricevute.put(r.copy(state = AiAssistImageEdit.StateEditing, spent = true))
      }
      return piano
    }

    suspend fun chat(servizio: ProviderId = ProviderId.GEMINI) = budgets.foreground(null) {
      requireNotNull(fabbrica.build(servizio, impostazioni.current())).provider
        .complete(ChatRequest(CHAT, listOf(Message.User("domanda inventata")), maxOutputTokens = 40))
    }
  }

  suspend fun gemini(modello: String = LITE, fatturazione: AiKeyBilling = AiKeyBilling.Billing, chiave: String = "chiave-di-prova-gemini") {
    chiavi.set(ProviderId.GEMINI, chiave)
    chiavi.markVerified(ProviderId.GEMINI, 1L)
    fatturazione(fatturazione)
    cataloghi.save(ProviderId.GEMINI, ModelCatalog.gemini(Json.parseToJsonElement(
      setOf(CHAT, LITE, ALTRO, modello).joinToString(",", "[", "]") { """{"name":"models/$it","supportedGenerationMethods":["generateContent"]}""" })))
    impostazioni.setChatModel(ProviderId.GEMINI, CHAT)
    soloGratuiti(false)
    preferenze.setPhotoEditModel(ProviderId.GEMINI, modello)
  }

  suspend fun fatturazione(stato: AiKeyBilling) =
    chiavi.setBilling(ProviderId.GEMINI, stato, requireNotNull(chiavi.fingerprint(ProviderId.GEMINI)))

  suspend fun soloGratuiti(acceso: Boolean) = impostazioni.setModelStyle(AiModelStyleChoice(freeOnly = acceso))

  /** Un modello di foto di OpenRouter col listino [prezzi] (JSON), scelto per le foto, letto a [rinnovato] (null = mai). */
  suspend fun openRouter(prezzi: String, id: String = ROUTER, soloFoto: Boolean = false, rinnovato: Long? = System.currentTimeMillis()) {
    chiavi.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
    chiavi.markVerified(ProviderId.OPENROUTER, 1L)
    val uscite = if (soloFoto) "[\"image\"]" else "[\"image\",\"text\"]"
    val misure = if (soloFoto) ""","supported_parameters":{"input_references":{"max":1},"output_format":{"values":["png"]}}""" else ""
    val catalogo = ModelCatalog.openRouter(Json.parseToJsonElement(
      """{"data":[{"id":"$id","pricing":$prezzi,"architecture":{"input_modalities":["text","image"],"output_modalities":$uscite}$misure}]}"""))
    cataloghi.save(ProviderId.OPENROUTER, catalogo)
    rinnovato?.let { impostazioni.markModelsRefreshed(ProviderId.OPENROUTER, it) }
    preferenze.setPhotoEditModel(ProviderId.OPENROUTER, id)
  }

  fun rispondi(percorso: String, codice: Int = 200, corpo: String, testate: Map<String, String> = emptyMap(), prima: () -> Unit = {}) =
    server.handle(percorso) { richiesta, risposta ->
      arrivate += percorso to String(richiesta.body, Charsets.UTF_8)
      prima()
      risposta.reply(codice, corpo, testate)
    }

  fun geminiRisponde(modello: String = LITE, codice: Int = 200, corpo: String = FOTO_GEMINI, testate: Map<String, String> = emptyMap(), prima: () -> Unit = {}) =
    rispondi(percorso(modello), codice, corpo, testate, prima)

  /** Da adesso Room rifiuta [quando] (la parte di un TRIGGER fra nome e BEGIN), finche' non si [ripara]. */
  suspend fun rompi(quando: String) = sql("CREATE TRIGGER guasto_${++guasti} $quando BEGIN SELECT RAISE(ABORT, 'guasto finto'); END")
  suspend fun ripara() { while (guasti > 0) sql("DROP TRIGGER guasto_${guasti--}") }
  private var guasti = 0
  suspend fun sql(comando: String) = withContext(Dispatchers.IO) { db.openHelper.writableDatabase.execSQL(comando) }

  suspend fun consumi(): List<UsageEventEntity> = db.usageEvents().observeSince(0).first()
  suspend fun conto(piano: PianoFoto): BudgetAttempt? = db.durable().attempt(RicevuteFoto.idTentativo(piano.chiave))

  override fun close() {
    // Le preferenze di PampAI sono un file solo per tutto il processo delle prove.
    runBlocking { preferenze.clearPhotoEditModel(); preferenze.setSpendCapDailyRequests(null) }
    server.close()
    db.close()
    scope.cancel()
    dir.deleteRecursively()
  }

  companion object {
    /** Nessuno ascolta qui. */
    private const val CHIUSA = "http://127.0.0.1:1"
    const val GALLERIA = "app.galleria.finta"
    const val TASTIERA = "app.tastiera.finta"
    const val CHAT = "gemini-3.6-flash"
    const val LITE = "gemini-3.1-flash-lite-image"
    const val ALTRO = "gemini-modello-finto-image"
    const val ROUTER = "finto/modello-foto"
    const val ZERI = """{"prompt":"0","completion":"0","request":"0","image":"0","image_output":"0","image_token":"0","web_search":"0"}"""
    const val PNG = "iVBORw0KGgoAAAANSUhEUgAAABQAAAAUCAYAAACNiR0NAAAAIklEQVR42mP8z8Dwn4GKgImBymDUwFEDRw0cNXDUwKFiIAAcBAImkLiHJgAAAABJRU5ErkJggg=="
    const val FOTO_GEMINI = """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"FRASE-SENTINELLA"},{"inlineData":{"mimeType":"image/png","data":"$PNG"}}]}}],"usageMetadata":{"promptTokenCount":1000,"candidatesTokenCount":1200,"totalTokenCount":2200},"modelVersion":"$LITE"}"""
    const val FOTO_ROUTER = """{"model":"$ROUTER","choices":[{"finish_reason":"stop","message":{"content":"FRASE-SENTINELLA","images":[{"image_url":{"url":"data:image/png;base64,$PNG"}}]}}]"""
    const val CHAT_GEMINI = """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"ciao"}]}}],"usageMetadata":{"promptTokenCount":3,"candidatesTokenCount":2,"totalTokenCount":5}}"""
    private val BYTE: ByteArray = java.util.Base64.getDecoder().decode(PNG)

    fun percorso(modello: String) = "/v1beta/models/$modello:generateContent"
    fun foto(conSelezione: Boolean = false) = FotoDaInviare(BYTE, "image/png", "ISTRUZIONE-SENTINELLA", conSelezione, if (conSelezione) BYTE else null)

    fun apri(context: Context, file: File): PampaiDatabase =
      Room.databaseBuilder(context, PampaiDatabase::class.java, file.absolutePath).build()

    /** Un altro piano per la stessa ricevuta: il primo si usa una volta, e qui si guarda cosa dice il registro. */
    fun gemello(p: PianoFoto) = PianoFoto(p.app, p.opId, p.chiave, p.scelta, p.revisioneConsenso, p.conSelezione)

    /** L'errore dato alle app: senza causa e senza parole del servizio o dell'utente. */
    suspend fun rifiutata(block: suspend () -> Any?): AiAssistError {
      val errore = try { block(); null } catch (e: AiAssistException) { e }
      assertNotNull("doveva rifiutare", errore)
      check(errore!!.cause == null && "SENTINELLA" !in errore.stackTraceToString())
      return errore.error
    }
  }
}
