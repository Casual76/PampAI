package dev.pampa.pampai.core.assistant.assist.foto

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBitmapImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWork
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWorkResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRaster
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistReadiness
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.FOTO_GEMINI
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.LITE
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.percorso
import dev.pampa.pampai.core.assistant.assist.transcribe.NOTES
import dev.pampa.pampai.core.assistant.assist.transcribe.PampaiKeyStates
import dev.pampa.pampai.core.assistant.assist.transcribe.PampaiResultIndex
import dev.pampa.pampai.core.assistant.assist.transcribe.PampaiTranscribeJobs
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeParts
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Base64
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities

internal const val GALLERY = "dev.pampa.mycloudgallery"
internal const val KEYBOARD = AiAssistPolicy.KeyboardPackage

/** Il codice con cui la porta rifiuta subito una richiesta, o null se l'ha presa. */
internal fun JsonObject.rifiuto(): String? = (this["error"] as? JsonPrimitive)?.content

/** La porta vera dell'ospite. Chi chiama lo dice la prova, come il sistema lo direbbe dall'uid. */
class FotoGate : AiAssistHostProvider() {
  override fun host(): AiAssistHost = ospite!!
  override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
  override fun packagesForUid(uid: Int): Array<String> = arrayOf(chiama)
  override fun toolsAuthorityOf(packageName: String): String? = null
  override fun labelOf(packageName: String): String = packageName

  companion object {
    @Volatile var ospite: AiAssistHost? = null
    @Volatile var chiama: String = GALLERY
  }
}

/**
 * F12.pampai.27a · PampAI intera sul banco: l'ospite vero dell'engine montato da [PampaiAssistHosting], la porta vera del
 * provider, Room, i client Gemini e OpenRouter veri dell'engine verso un server locale ([FotoKit]). Finti solo il foglio del
 * sì, il lavoro di Android, la rete che Android dichiara ([rete]), le app che chiamano e il tempo.
 *
 * **Due orologi.** Le attese del ponte (lettura, sì, coda, invio, consegna) scorrono solo quando la prova [avanza]; disco e
 * rete sono veri, e li si aspetta con [finche]. Il corpo di una prova gira in [prova], fuori dal filo principale come le
 * chiamate vere delle app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class OspiteKit(database: File? = null, val risultati: File? = null) : AutoCloseable {
  val foto = FotoKit(database)
  val context: Context get() = foto.context
  val scheduler = TestCoroutineScheduler()
  private val banco = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
  private val inizio = System.currentTimeMillis()
  fun ora(): Long = inizio + scheduler.currentTime
  private val radice = File(context.cacheDir, "ospite-${UUID.randomUUID()}").also { it.mkdirs() }
  val cartella: File = risultati ?: File(radice, "risultati")
  val ingressi = File(context.noBackupFilesDir, "image-edit/in").also { it.deleteRecursively() }
  val sorgenti = Sorgenti()
  private val vivi = mutableListOf<Pampai>()
  private val gate: FotoGate = Robolectric.buildContentProvider(FotoGate::class.java).create(ProviderInfo().apply {
    authority = "${context.packageName}.ai.assist.foto-${UUID.randomUUID()}"
    name = FotoGate::class.java.name
    packageName = context.packageName
    exported = true
  }).get()

  init {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    rete()
  }

  /** La rete del telefono come la dice Android. Se non [arriva] e' un Wi-Fi collegato che non porta a Internet. */
  fun rete(collegata: Boolean = true, arriva: Boolean = true) {
    val manager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
    shadowOf(manager).setDefaultNetworkActive(collegata)
    if (!collegata) return
    val dice = ShadowNetworkCapabilities.newInstance()
    val capacita = listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED,
      NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
    (if (arriva) capacita + NetworkCapabilities.NET_CAPABILITY_VALIDATED else capacita).forEach { shadowOf(dice).addCapability(it) }
    shadowOf(manager).setNetworkCapabilities(requireNotNull(manager.activeNetwork), dice)
  }

  fun prova(blocco: suspend OspiteKit.() -> Unit) = runBlocking(banco) { blocco() }

  /** Un file offerto da un'app: come in Gallery si apre una volta sola, e l'indirizzo scade dopo 60 secondi. */
  inner class Sorgenti : AiAssistFileReader {
    private inner class Offerta(val app: String, val scade: Long, val flusso: () -> InputStream)
    private val offerte = ConcurrentHashMap<String, Offerta>()
    val aperte: MutableList<String> = Collections.synchronizedList(mutableListOf())
    val chiuse: MutableList<String> = Collections.synchronizedList(mutableListOf())
    /** Succede una volta sola, quando il ponte ha gia' chiesto cosa si puo' fare e sta per accettare. */
    @Volatile var allaPorta: (() -> Unit)? = null

    fun offri(app: String, flusso: () -> InputStream): String =
      "content://$app.ai.attach/f/${UUID.randomUUID()}".also { offerte[it] = Offerta(app, scheduler.currentTime + 60_000, flusso) }

    override fun providerOwner(authority: String): String? {
      allaPorta?.let { allaPorta = null; it() }
      return authority.removeSuffix(".ai.attach").takeIf { it != authority }
    }

    override fun open(uri: String): AiAssistIncoming {
      aperte += uri
      val offerta = offerte.remove(uri)?.takeIf { scheduler.currentTime < it.scade } ?: throw FileNotFoundException()
      val flusso = offerta.flusso()
      return object : AiAssistIncoming {
        override val stream = flusso
        override fun checkError() = Unit
        override fun close() { chiuse += uri; flusso.close() }
      }
    }
  }

  /** Il foglio finto. [subito]: l'utente risponde appena lo vede; null: risponde la prova con [Pampai.rispondi]. */
  inner class Foglio : PresentatoreFoto {
    val domande: MutableList<DomandaFoto> = Collections.synchronizedList(mutableListOf())
    val ritirate: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile var raggiungibile = true
    @Volatile var subito: Boolean? = true
    /** Succede una volta sola, alla chiusura della domanda: l'utente ha gia' risposto e il ponte non lo sa ancora. */
    @Volatile var allaChiusura: (() -> Unit)? = null
    lateinit var rispondi: (String, Boolean) -> Unit

    override fun raggiungibile() = raggiungibile
    override fun mostra(domanda: DomandaFoto): Boolean {
      domande += domanda
      subito?.let { rispondi(domanda.gettone, it) }
      return true
    }
    override fun ritira(domanda: DomandaFoto) {
      ritirate += domanda.gettone
      allaChiusura?.let { allaChiusura = null; it() }
    }
  }

  /** Il lavoro di Android finto: si puo' rifiutare ([accetta]) o non far partire ([parte]). */
  inner class Lavoro : AiAssistImageEditWork {
    val chiesti: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())
    @Volatile var accetta = true
    @Volatile var parte = true
    lateinit var avvia: (String, String) -> Unit

    override fun enqueue(packageName: String, opId: String): Boolean {
      chiesti += packageName to opId
      if (accetta && parte) avvia(packageName, opId)
      return accetta
    }
  }

  /** Il canale di ritorno di un'app: tiene gli eventi che riceve, e puo' morire. */
  class Ascolto : Binder() {
    private val arrivati: MutableList<JsonObject> = Collections.synchronizedList(mutableListOf())
    private var morte: IBinder.DeathRecipient? = null
    fun eventi(): List<JsonObject> = synchronized(arrivati) { arrivati.toList() }
    fun tipi(): List<String> = eventi().map { (it["type"] as JsonPrimitive).content }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
      data.setDataPosition(0)
      data.readInt()
      arrivati += (Json.parseToJsonElement(data.readString()!!).jsonObject["events"] as JsonArray).map { it.jsonObject }
      return true
    }
    override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) { morte = recipient }
    fun muori() = morte!!.binderDied()
  }

  /** Il codec vero, con un punto dove la prova puo' infilarsi una volta sola. Il primo giro prepara l'invio, il secondo ricompone. */
  class Intreccio : AiAssistImageCodec {
    @Volatile var allaLettura: (() -> Unit)? = null
    @Volatile var allaScrittura: (() -> Unit)? = null

    override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
      allaLettura?.let { allaLettura = null; it() }
      return AiAssistBitmapImageCodec.decode(bytes, maxPixels)
    }
    override fun encode(raster: AiAssistRaster, mime: String, quality: Int): ByteArray {
      allaScrittura?.let { allaScrittura = null; it() }
      return AiAssistBitmapImageCodec.encode(raster, mime, quality)
    }
  }

  /** Un processo di PampAI. Un altro sopra gli stessi dati vale come un riavvio: quello di prima si [spegni]. */
  inner class Pampai(val p: FotoKit.Processo, private val codec: AiAssistImageCodec) {
    val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
    val foglio = Foglio()
    val lavoro = Lavoro()
    val rinnovi: MutableList<Pair<ProviderId, Boolean>> = Collections.synchronizedList(mutableListOf())
    @Volatile var salvaConsensiOk: Boolean = true
    val indice = PampaiResultIndex({ foto.db })
    val registro = AiAssistResultRegistry("${context.packageName}.ai.result", cartella, indice, uidOf = UID::get, clock = ::ora)
    private fun trascrizione(): TranscribeParts {
      val lavori = PampaiTranscribeJobs({ foto.db })
      return TranscribeParts(AiAssistTranscriptionHost(lavori, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)),
        registro, lavori, PampaiKeyStates({ foto.db }), { foto.db }, cloud = mockk(relaxed = true))
    }
    val storia = AssistHistoryStore({ foto.db.assistHistory() }, Dispatchers.IO, {})
    val hosting = PampaiAssistHosting(
      context, dagger.Lazy { error("esecutore") }, storia, AssistReadiness(MutableStateFlow(DataStartupState.Ready), MutableStateFlow(true)),
      PampaiVariant.Release, dagger.Lazy { error("memoria") }, { true }, texts = { AiAssistTextChats(AssistChatStore({ foto.db })) },
      transcriptionFactory = ::trascrizione,
      photosFactory = {
        OspiteFoto.crea(context, { foto.db }, p.ricevute, p.modelli, p.invio, indice, foglio, { servizio, forza -> rinnovi += servizio to forza },
          reader = sorgenti, work = lavoro, codec = codec, scope = scope,
          clock = { scheduler.currentTime }, wallClock = ::ora, io = Dispatchers.IO,
          salvaConsensi = { salvaConsensiOk && context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().commit() })
      },
    )
    val host: AiAssistHost = hosting.host
    val ponte get() = requireNotNull(hosting.photos).host
    val conferme get() = requireNotNull(hosting.photos).conferme
    val esiti: MutableList<AiAssistImageEditWorkResult> = Collections.synchronizedList(mutableListOf())

    init {
      foglio.rispondi = { gettone, si -> scope.launch { conferme.rispondi(gettone, si) } }
      lavoro.avvia = { app, opId -> scope.launch { esiti += ponte.runWork(app, opId) } }
    }

    /** La risposta dell'utente alla domanda numero [quale]. */
    fun rispondi(si: Boolean, quale: Int = foglio.domande.lastIndex): Boolean = conferme.rispondi(foglio.domande[quale].gettone, si)
    fun spegni() = scope.cancel()
    fun ricevuta(opId: String): AiAssistImageEditReceipt? = p.ricevute.all().singleOrNull { it.opId == opId }
    suspend fun senzaStoria(): Boolean { storia.flush(); return foto.db.assistHistory().listAll().isEmpty() }
  }

  /** Accende PampAI (conti in pari e ospite montato, come all'avvio vero) e la collega alla porta. */
  suspend fun accendi(codec: AiAssistImageCodec = AiAssistBitmapImageCodec, ledger: BudgetLedger = BudgetLedger(foto.db),
    conti: suspend (FotoKit.Processo) -> Unit = { it.riconcilia() }): Pampai {
    val p = foto.Processo(ledger).also { conti(it) }
    return Pampai(p, codec).also { vivi += it; FotoGate.ospite = it.host }
  }

  /** Come [accendi], con Gemini pronto a rispondere e il sì di tutte e due le app gia' dato. */
  suspend fun pronta(codec: AiAssistImageCodec = AiAssistBitmapImageCodec, ledger: BudgetLedger = BudgetLedger(foto.db)): Pampai {
    foto.gemini()
    foto.geminiRisponde()
    return accendi(codec, ledger).also { p -> listOf(GALLERY, KEYBOARD).forEach { consenti(p, it) } }
  }

  fun consenti(p: Pampai, app: String) {
    p.host.setAppConsent(app, AiAssistConsentState.Allowed)
    p.host.setNeedConsent(app, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
  }

  fun chiama(metodo: String, json: String, app: String = GALLERY, ritorno: IBinder? = null): JsonObject {
    FotoGate.chiama = app
    val extra = Bundle().apply { putString("json", json); ritorno?.let { putBinder("callback", it) } }
    return Json.parseToJsonElement(gate.call(metodo, null, extra)!!.getString("json")!!).jsonObject
  }

  /** `image_edit` come lo manda un'app. [maschera] e [origine] null: il campo non c'e'. [zona]: il descrittore scritto a mano. */
  fun modifica(
    opId: String, app: String = GALLERY, immagine: ByteArray = PICCOLA, larga: Int = 40, alta: Int = 30, maschera: ByteArray? = null,
    nonFidata: Boolean = false, origine: String? = "foreground", istruzione: String = ISTRUZIONE, zona: String? = null,
    mime: String = "image/png", ritorno: IBinder? = null, flusso: () -> InputStream = { ByteArrayInputStream(immagine) },
    largaMaschera: Int = larga, altaMaschera: Int = alta,
  ): JsonObject {
    val uri = sorgenti.offri(app, flusso)
    val mask = zona ?: maschera?.let {
      file(sorgenti.offri(app) { ByteArrayInputStream(it) }, it.size, largaMaschera, altaMaschera).dropLast(1) + ""","origin":"brush"}"""
    }
    return chiama("image_edit", """{"protocol":5,"opId":"$opId","history":"none","lang":"it","untrusted":$nonFidata""" +
      (origine?.let { ""","origin":"$it"""" } ?: "") + ""","imageEdit":{"instruction":"$istruzione","image":${file(uri, immagine.size, larga, alta, mime)}""" +
      (mask?.let { ""","mask":$it""" } ?: "") + ""","output":{"mime":"same"}}}""", app, ritorno)
  }

  /** Come [modifica], e controlla che PampAI l'abbia presa. */
  fun presa(app: String = GALLERY, opId: String = AiAssistImageEdit.newOpId(), nonFidata: Boolean = false, maschera: ByteArray? = null,
    immagine: ByteArray = PICCOLA, larga: Int = 40, alta: Int = 30, origine: String? = "foreground"): String {
    val risposta = modifica(opId, app, immagine, larga, alta, maschera, nonFidata, origine)
    check(risposta["requestId"] != null && risposta["error"] == null) { "non presa: $risposta" }
    return opId
  }

  fun file(uri: String, peso: Int, larga: Int, alta: Int, mime: String = "image/png") =
    """{"uri":"$uri","mime":"$mime","size":$peso,"width":$larga,"height":$alta}"""

  fun stato(opId: String, app: String = GALLERY) = Stato(chiama("image_edit_status", """{"protocol":5,"opId":"$opId"}""", app))
  fun annulla(opId: String, app: String = GALLERY) = Stato(chiama("image_edit_cancel", """{"protocol":5,"opId":"$opId"}""", app))
  fun rilascia(opId: String, app: String = GALLERY) = chiama("image_edit_release", """{"protocol":5,"opId":"$opId"}""", app)

  /** Il blocco `imageEdit` di `assist_scope`. */
  fun scope(app: String = GALLERY): JsonObject? = chiama("assist_scope", """{"protocol":5}""", app)["imageEdit"] as? JsonObject

  /** I byte della copia, letti dal registro come li leggerebbe l'app. */
  fun copia(p: Pampai, opId: String, app: String = GALLERY): ByteArray =
    p.registro.open(requireNotNull(stato(opId, app).risultato) { "nessuna copia" }, UID.getValue(app)).readBytes()

  /** L'indirizzo gia' dato a un'app si apre ancora? Come lo aprirebbe lei, senza chiedere prima lo stato. */
  fun apre(p: Pampai, indirizzo: String, app: String = GALLERY): Boolean =
    runCatching { p.registro.open(indirizzo, UID.getValue(app)).readBytes() }.isSuccess

  /** Lascia lavorare disco e rete, col tempo del ponte fermo, finche' [condizione] e' vera. */
  fun finche(cosa: String, condizione: () -> Boolean) {
    val fine = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
    while (true) {
      scheduler.runCurrent()
      if (condizione()) return
      check(System.nanoTime() < fine) { "mai successo: $cosa" }
      Thread.sleep(2)
    }
  }

  fun finita(opId: String, app: String = GALLERY): Stato {
    finche("fine della modifica") { stato(opId, app).let { it.risultato != null || it.errore != null } }
    return stato(opId, app)
  }

  fun fase(opId: String, fase: String, app: String = GALLERY) = finche("fase $fase") { stato(opId, app).fase == fase }

  /** Fa scorrere il tempo del ponte. Quello che doveva finire prima va aspettato con [finche], prima. */
  fun avanza(millis: Long) { scheduler.advanceTimeBy(millis); scheduler.runCurrent() }

  /** L'orologio arriva esattamente li', ma quello che scade in quell'istante non e' ancora successo. */
  fun allIstante(millis: Long) = scheduler.advanceTimeBy(millis)

  /** Da adesso il servizio tiene ferma la risposta finche' la prova non la [Fermo.lascia]. */
  fun servizioFermo(codice: Int = 200, corpo: String = FOTO_GEMINI, testate: Map<String, String> = emptyMap()): Fermo = Fermo().also { f ->
    foto.geminiRisponde(codice = codice, corpo = corpo, testate = testate) { f.entrate.countDown(); f.via.await(30, TimeUnit.SECONDS) }
  }

  inner class Fermo {
    internal val entrate = CountDownLatch(1)
    internal val via = CountDownLatch(1)
    fun partita() = finche("richiesta arrivata al servizio") { entrate.count == 0L }
    fun lascia() = via.countDown()
  }

  /** Il servizio restituisce la foto che riceve, della stessa misura, tutta di [colore]. */
  fun servizioRimanda(colore: Int) = foto.server.handle(percorso(LITE)) { richiesta, risposta ->
    val corpo = String(richiesta.body, Charsets.UTF_8)
    foto.arrivate += percorso(LITE) to corpo
    val r = leggi(inviata(corpo))
    val dati = Base64.getEncoder().encodeToString(png(r.width, r.height) { _, _ -> colore })
    risposta.reply(200, """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"inlineData":{"mimeType":"image/png","data":"$dati"}}]}}]}""")
  }

  override fun close() {
    vivi.forEach { it.spegni() }
    FotoGate.ospite = null
    FotoGate.chiama = GALLERY
    foto.close()
    banco.close()
    radice.deleteRecursively()
    ingressi.deleteRecursively()
  }

  /** Lo stato di una modifica, letto dal filo. */
  class Stato(val json: JsonObject) {
    private fun JsonObject.testo(chiave: String) = (this[chiave] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private val fallita = json["failure"] as? JsonObject
    val fase = json.testo("phase")
    val conosciuta = json["known"]?.toString() == "true"
    val spesa = json["spent"]?.toString() == "true"
    val inAttesa = json["awaitingConfirmation"]?.toString() == "true"
    /** Anche un rifiuto della domanda stessa (`error`). */
    val errore = fallita?.testo("error") ?: json.testo("error")
    val motivo = fallita?.testo("reason") ?: json.testo("reason")
    val attesa = fallita?.get("retryAfterMillis")?.toString()?.toLongOrNull()
    val risultato = ((json["done"] as? JsonObject)?.get("result") as? JsonObject)?.let { it.testo("id") ?: it.testo("resultId") }
    val ricevuta = (json["done"] as? JsonObject)?.get("receipt") as? JsonObject
    /** Errore, motivo e spesa insieme: quello che l'app dice all'utente. */
    val esito get() = Triple(errore, motivo, spesa)
    override fun toString() = json.toString()
  }

  companion object {
    val UID = mapOf(GALLERY to 10_300, KEYBOARD to 10_200, NOTES to 10_400)
    const val ISTRUZIONE = "ISTRUZIONE-SENTINELLA togli la persona"

    fun png(larga: Int, alta: Int, colore: (x: Int, y: Int) -> Int): ByteArray =
      AiAssistBitmapImageCodec.encode(AiAssistRaster(larga, alta, IntArray(larga * alta) { colore(it % larga, it / larga) }), "image/png")

    /** Un disegno che cambia da pixel a pixel: un pixel fuori posto si vede. */
    fun disegno(x: Int, y: Int) = (0xFF shl 24) or (((x * 7) and 0xFF) shl 16) or (((y * 5) and 0xFF) shl 8) or ((x + y) and 0xFF)

    val PICCOLA: ByteArray by lazy { png(40, 30, ::disegno) }

    fun leggi(bytes: ByteArray): AiAssistRaster = AiAssistBitmapImageCodec.decode(bytes, Long.MAX_VALUE)

    /** La prima foto dentro una richiesta per Gemini. */
    fun inviata(corpo: String): ByteArray {
      val parti = ((Json.parseToJsonElement(corpo).jsonObject["contents"] as JsonArray)[0].jsonObject["parts"] as JsonArray).map { it.jsonObject }
      val foto = parti.firstNotNullOf { it["inlineData"] as? JsonObject }
      return Base64.getDecoder().decode((foto["data"] as JsonPrimitive).content)
    }

    /** Il testo mandato al modello, che sia Gemini o OpenRouter. */
    fun testo(corpo: String): String {
      fun cerca(e: JsonElement): List<String> = when (e) {
        is JsonObject -> e.values.flatMap(::cerca)
        is JsonArray -> e.flatMap(::cerca)
        is JsonPrimitive -> listOfNotNull(e.content.takeIf { e.isString && ISTRUZIONE in it })
      }
      return cerca(Json.parseToJsonElement(corpo)).single()
    }
  }
}
