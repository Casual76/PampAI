package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistContentFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistory
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostPart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistLimits
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.SharedPreferencesAiAssistConsentStore
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistTranscriber
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileModels
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPages
import dev.pampa.pampai.core.assistant.assist.foto.FotoParts
import dev.pampa.pampai.core.assistant.assist.foto.InvioFoto
import dev.pampa.pampai.core.assistant.assist.foto.ModelliFoto
import dev.pampa.pampai.core.assistant.assist.foto.OspiteFoto
import dev.pampa.pampai.core.assistant.assist.foto.PresentatoreFoto
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.assist.imports.PampaiAssistChatImporter
import dev.pampa.pampai.core.assistant.assist.transcribe.PampaiCorrections
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeParts
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeWiring
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.memory.MemoryInboxHandle
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.usable
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * F12.pampai.4a1 · L'ospite dell'assistenza di PampAI, **uno per processo** (il processo principale): l'`AiAssistHost`
 * dell'engine con l'esecutore effimero ([AssistExecutor]), i consensi in `SharedPreferences`, la tabella delle app di
 * serie (`devBuild` solo nelle build di prova `debug` e `prova`), i limiti di serie, la prontezza ([AssistReadiness]) e
 * il registro «Dalle app» ([AssistHistoryStore]). F12.pampai.4b: i file e le chat del protocollo 4
 * (`AiAssistFileHost`: il registro `assist_chats`, l'archivio delle copie di PampAI, il taglio di PdfBox, il lettore
 * degli indirizzi dell'engine, il modello dei file). F12.pampai.4c: il protocollo 5 completo — chat di testo
 * (`AiAssistTextChats` sullo stesso [AssistChatStore]) e dettatura (`AiAssistDictationHost`: [PampaiAssistTranscriber],
 * [PampaiAssistAudioTemps], [PampaiAssistDictationReceipts]). F12.pampai.19: l'archivio delle conversazioni importate
 * (`assist_import`, P-04: [PampaiAssistChatImporter]) per il provider ([chatImporter]).
 *
 * Costruirlo non apre il database ne' costruisce l'esecutore: il primo `assist_ask` lo fa ([dagger.Lazy]); le parti dei
 * file, delle chat di testo e della dettatura nascono solo con l'ospite, e i registri non toccano il database prima
 * dell'avvio dei dati (PA-22).
 */
@Singleton
class PampaiAssistHosting internal constructor(
  private val context: Context,
  private val executor: dagger.Lazy<AssistExecutor>,
  private val history: AssistHistoryStore,
  private val readiness: AssistReadiness,
  private val variant: PampaiVariant,
  private val memoryInbox: dagger.Lazy<MemoryInboxHandle>,
  private val dataUsable: () -> Boolean,
  /** F12.pampai.4b: le parti di PampAI per i file (protocollo 4), costruite solo con l'ospite; null: solo la 3. */
  private val files: (() -> AiAssistFileHost)? = null,
  /** F12.pampai.4c: le chat di testo (protocollo 5), costruite solo con l'ospite; null: niente 5. */
  private val texts: (() -> AiAssistTextChats)? = null,
  /** F12.pampai.4c: la dettatura (protocollo 5), costruita solo con l'ospite; null: niente dettatura. */
  private val dictation: (() -> AiAssistDictationHost)? = null,
  /** F12.pampai.19: l'archivio delle conversazioni importate (`assist_import`), costruito alla prima chiamata; null: niente import. */
  private val importer: (() -> AiAssistChatImporter)? = null,
  /**
   * F12.pampai.5a: la trascrizione lunga (`assist_transcribe` v1, P-36a), costruita con l'ospite **solo a dati usabili**
   * (se non sono pronti, si riprova al prossimo accesso).
   */
  private val transcriptionFactory: (() -> TranscribeParts?)? = null,
  private val corrections: dagger.Lazy<PampaiCorrections>? = null,
  /**
   * F12.pampai.27a: la modifica delle foto (`assist_image_edit` v1, P-32), solo nell'ospite definitivo e dopo la trascrizione,
   * che alla nascita rilegge le copie pronte da consegnare.
   */
  private val photosFactory: (() -> FotoParts?)? = null,
  private val photosWithParts: ((TranscribeParts) -> FotoParts?)? = null,
) {
  @Inject constructor(
    @ApplicationContext context: Context,
    executor: dagger.Lazy<AssistExecutor>,
    history: AssistHistoryStore,
    readiness: AssistReadiness,
    variant: PampaiVariant,
    memoryInbox: dagger.Lazy<MemoryInboxHandle>,
    dataStartup: DataStartup,
    chats: dagger.Lazy<AssistChatStore>,
    storage: dagger.Lazy<PampaiAssistFileStorage>,
    pdfPages: dagger.Lazy<PdfBoxAssistPdfPages>,
    fileModels: dagger.Lazy<PampaiAssistFileModels>,
    transcriber: dagger.Lazy<PampaiAssistTranscriber>,
    audioTemps: dagger.Lazy<PampaiAssistAudioTemps>,
    dictationReceipts: dagger.Lazy<PampaiAssistDictationReceipts>,
    importer: dagger.Lazy<PampaiAssistChatImporter>,
    // F12.pampai.5a: null (le prove di prima) vuol dire niente trascrizione lunga.
    database: dagger.Lazy<PampaiDatabase>? = null,
    providerFactory: dagger.Lazy<ProviderFactory>? = null,
    settingsStore: dagger.Lazy<AiSettingsStore>? = null,
    keyStore: dagger.Lazy<AiKeyStore>? = null,
    corrections: dagger.Lazy<PampaiCorrections>? = null,
    // F12.pampai.27a: null (le prove di prima) vuol dire niente modifica delle foto.
    photoReceipts: dagger.Lazy<RicevuteFoto>? = null,
    photoModels: dagger.Lazy<ModelliFoto>? = null,
    photoSender: dagger.Lazy<InvioFoto>? = null,
    photoPresenter: dagger.Lazy<PresentatoreFoto>? = null,
    keyVerifier: dagger.Lazy<AiKeyVerifier>? = null,
  ) : this(
    context, executor, history, readiness, variant, memoryInbox, { dataStartup.usable },
    files = {
      AiAssistFileHost(
        chats = chats.get(),
        storage = storage.get(),
        pdfPages = pdfPages.get(),
        reader = AiAssistContentFileReader(context),
        models = fileModels.get(),
        openActivity = true,
      )
    },
    texts = { AiAssistTextChats(chats.get()) },
    dictation = {
      AiAssistDictationHost(
        transcriber = transcriber.get(),
        reader = AiAssistContentFileReader(context),
        temps = audioTemps.get(),
        receipts = dictationReceipts.get(),
      )
    },
    importer = { importer.get() },
    corrections = corrections,
    transcriptionFactory = if (database == null || providerFactory == null || settingsStore == null || keyStore == null) null
    else transcriptionFactoryOf(context, variant, dataStartup, database, providerFactory, settingsStore, keyStore),
    photosWithParts = if (database == null || photoReceipts == null || photoModels == null ||
      photoSender == null || photoPresenter == null || keyVerifier == null
    ) {
      null
    } else {
      photosFactoryOf(context, dataStartup, database, photoReceipts, photoModels, photoSender, photoPresenter, keyVerifier)
    },
  )

  private class Graph(val host: AiAssistHost, val parts: TranscribeParts?, val photos: FotoParts?, val provisional: Boolean)
  @Volatile private var graph: Graph? = null

  // Solo il grafo nato prima dei dati è sostituibile. Anche chi ne conserva un riferimento
  // durante il cambio lo vede sempre non pronto e non può avviarci sessioni o dettature.
  private fun current(): Graph {
    graph?.let { if (!it.provisional || !dataUsable()) return it }
    return synchronized(this) {
      val provisional = transcriptionFactory != null && !dataUsable()
      graph?.let { if (!it.provisional || provisional) return@synchronized it }
      fun make(parts: TranscribeParts?): Graph {
        // Senza il registro dei risultati non c'e' dove consegnare una foto.
        val photos = if (parts == null) null else try {
          photosWithParts?.invoke(parts) ?: photosFactory?.invoke()
        } catch (e: Exception) {
          Log.w(TAG, "foto non disponibili fino al prossimo avvio: ${e.javaClass.simpleName}")
          null
        }
        val host = build(
          context, LazyExecutor(executor), history,
          ready = if (provisional) ({ ReadyState(false, "PampAI si sta avviando") }) else readiness::state,
          devBuild = variant.testBuild, files = files?.invoke(), texts = texts?.invoke(),
          dictation = dictation?.invoke(), results = parts?.registry, parts = listOfNotNull(
            parts?.host, if (provisional) null else corrections?.get()?.part(), photos?.host,
          ),
        )
        photos?.finisciRevoche(host)
        return Graph(host, parts, photos, provisional)
      }
      fun complete() = transcriptionFactory?.invoke()?.let(::make)
      val built = if (provisional || transcriptionFactory == null) null else try {
        if (onMainThread()) runBlocking(Dispatchers.IO) { complete() } else complete()
      } catch (e: Exception) {
        Log.w(TAG, "trascrizione sospesa fino al prossimo avvio: ${e.javaClass.simpleName}")
        null
      }
      (built ?: make(null)).also { graph = it }
    }
  }

  val host: AiAssistHost get() = current().host
  val transcription: AiAssistTranscriptionHost? get() = current().parts?.host
  val transcriptionParts: TranscribeParts? get() = current().parts

  /** F12.pampai.27a: la modifica delle foto; null finche' non si offre. */
  val photos: FotoParts? get() = current().photos

  /** F12.pampai.27a: i pezzi foto solo se il grafo definitivo e' gia' nato (non forza mai la costruzione ne' apre Room). */
  val photosIfBuilt: FotoParts? get() = graph?.photos

  /** F12.pampai.5a: i lavori di trascrizione, per il ritmo del lavoratore (vuoto senza trascrizione). */
  fun transcriptionJobs(): List<AiAssistTranscribeJob> = transcriptionParts?.jobs?.all().orEmpty()

  /** F12.pampai.5a: il nome di un'app dalla tabella delle app (per le notifiche: solo il nome). */
  fun appLabel(packageName: String): String = labelOf(variant.testBuild, packageName)

  private val importerLazy = lazy { importer?.invoke() }

  /**
   * F12.pampai.19 · L'archivio delle conversazioni importate, per `negotiate` e `assist_import` del provider: si
   * costruisce alla prima chiamata e non apre il database (PA-22: lo apre la prima scrittura, dopo l'avvio dei dati).
   */
  val chatImporter: AiAssistChatImporter? by importerLazy

  /** L9: l'ospite c'e' gia' (la sua pulizia di quando nasce e' gia' passata). */
  val hostBuilt: Boolean get() = graph != null

  /**
   * Sol #3: ripulisce eventuali residui di ammissione sul filo Binder prima di una nuova chiamata del provider,
   * senza mai forzare la costruzione dell'ospite o aprire il database (PA-22).
   */
  fun clearThreadAdmission() {
    val h = graph?.host ?: return
    (h.files?.chats as? AssistChatStore)?.clearThreadAdmission()
    (h.texts?.chats as? AssistChatStore)?.clearThreadAdmission()
  }

  /**
   * Le chiamate della memoria delle altre app (`memory_*`): vanno alla cassetta dei ricordi di PampAI. C12 (PA-22): prima
   * che l'avvio dei dati sia usabile (o dopo un avvio fallito) la cassetta non si apre, e con lei il database: l'app riceve
   * «non consentito», come quando la memoria e' spenta.
   */
  suspend fun memory(method: String, json: String, caller: AiMemoryCaller): String {
    if (!dataUsable()) return AiMemoryProposalResult(AiMemoryProposalResult.OutcomeNotAllowed).toJson()
    return memoryInbox.get().handle(method, json, caller)
  }

  /** L'esecutore vero alla prima domanda; il contratto si dichiara subito (l'ospite lo legge alla negoziazione). */
  private class LazyExecutor(
    private val real: dagger.Lazy<AssistExecutor>,
  ) : AiAssistExecutor {
    override val untrustedContract: Int get() = AssistExecutor.CONTRACT

    override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) {
      real.get().execute(call, sink)
    }
  }

  companion object {
    /** Il nome dei consensi: quello di serie dell'engine, cosi' le impostazioni di .4a2 li ritrovano. */
    const val CONSENTS = "fluid-ai-assist-consents"
    private const val TAG = "PampaiAssist"

    /** F12.pampai.5a: la nascita dei pezzi della trascrizione lunga, chiamata con l'ospite. */
    private fun transcriptionFactoryOf(
      context: Context,
      variant: PampaiVariant,
      dataStartup: DataStartup,
      database: dagger.Lazy<PampaiDatabase>,
      providerFactory: dagger.Lazy<ProviderFactory>,
      settingsStore: dagger.Lazy<AiSettingsStore>,
      keyStore: dagger.Lazy<AiKeyStore>,
    ): () -> TranscribeParts? = factory@{
      if (!dataStartup.usable) return@factory null
      kotlin.runCatching {
        TranscribeWiring.create(
          context,
          db = { database.get() },
          providers = { providerFactory.get() },
          settings = { settingsStore.get() },
          keys = { keyStore.get() },
          usable = { dataStartup.usable },
          labelOf = { labelOf(variant.testBuild, it) },
        )
      }.onFailure { Log.w(TAG, "trascrizione lunga non disponibile: ${it.javaClass.simpleName}") }.getOrNull()
    }

    private fun onMainThread(): Boolean = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()

    /** F12.pampai.27a: costruzione pigra di [OspiteFoto] sul grafo definitivo dopo [TranscribeParts]. */
    private fun photosFactoryOf(
      context: Context,
      dataStartup: DataStartup,
      database: dagger.Lazy<PampaiDatabase>,
      receipts: dagger.Lazy<RicevuteFoto>,
      models: dagger.Lazy<ModelliFoto>,
      sender: dagger.Lazy<InvioFoto>,
      presenter: dagger.Lazy<PresentatoreFoto>,
      verifier: dagger.Lazy<AiKeyVerifier>,
    ): (TranscribeParts) -> FotoParts? = factory@{ parts ->
      if (!dataStartup.usable) return@factory null
      OspiteFoto.crea(
        context = context,
        db = database::get,
        ricevute = receipts.get(),
        modelli = models.get(),
        invio = sender.get(),
        indice = parts.index,
        presentatore = presenter.get(),
        rinnova = { servizio, forza -> verifier.get().refreshIfStale(servizio, force = forza) },
      )
    }

    fun labelOf(devBuild: Boolean, packageName: String): String =
      AiAssistPolicy(devBuild = devBuild).entryFor(packageName)?.name ?: "un'app Pampa"

    fun build(
      context: Context,
      executor: AiAssistExecutor,
      history: AiAssistHistory?,
      ready: () -> ReadyState,
      devBuild: Boolean,
      files: AiAssistFileHost? = null,
      wallClock: () -> Long = System::currentTimeMillis,
      texts: AiAssistTextChats? = null,
      dictation: AiAssistDictationHost? = null,
      results: AiAssistResultRegistry? = null,
      parts: List<AiAssistHostPart> = emptyList(),
    ): AiAssistHost {
      val trackedExecutor = if (history is AssistHistoryStore) {
        object : AiAssistExecutor {
          override val untrustedContract: Int get() = executor.untrustedContract
          override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) {
            if (call.chat == null && call.history == null) {
              history.markSessionStarted(call.requestId, call.caller.packageName)
            }
            // Anche prima della costruzione lazy. Un eventuale errore della misura non ripete mai execute.
            val tracked = history.timings.start(call, sink)
            try {
              executor.execute(call, tracked)
            } catch (e: CancellationException) {
              if (tracked is TimedAssistSink) history.timings.cancel(tracked.timing)
              throw e
            }
          }
        }
      } else {
        executor
      }
      val chatStore = (files?.chats as? AssistChatStore) ?: (texts?.chats as? AssistChatStore)
      val textStore = (texts?.chats as? AssistChatStore)?.takeIf { it !== chatStore }
      val trackedReady: () -> ReadyState = if (chatStore != null || textStore != null) {
        {
          val state = ready()
          chatStore?.refreshAdmissionOnThread(state.ready)
          textStore?.refreshAdmissionOnThread(state.ready)
          state
        }
      } else {
        ready
      }
      val trackedFiles = if (files != null && chatStore != null) {
        val baseReader = files.reader
        val trackedReader = object : AiAssistFileReader by baseReader {
          override fun providerOwner(authority: String): String? = baseReader.providerOwner(authority)?.also { owner ->
            chatStore.markAdmissionStart(owner)
          }
        }
        AiAssistFileHost(files.chats, files.storage, files.pdfPages, trackedReader, files.models, files.openActivity)
      } else {
        files
      }
      return AiAssistHost(
        executor = trackedExecutor,
        consents = SharedPreferencesAiAssistConsentStore(context.applicationContext, CONSENTS),
        policy = AiAssistPolicy(devBuild = devBuild),
        limits = AiAssistLimits(),
        ready = trackedReady,
        history = history,
        wallClock = wallClock,
        files = trackedFiles,
        texts = texts,
        dictation = dictation,
        results = results,
        parts = parts,
      )
    }
  }
}
