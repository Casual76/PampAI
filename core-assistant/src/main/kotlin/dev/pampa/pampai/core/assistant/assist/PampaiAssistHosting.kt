package dev.pampa.pampai.core.assistant.assist

import android.content.Context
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
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistLimits
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.SharedPreferencesAiAssistConsentStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistTranscriber
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileModels
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPages
import dev.pampa.pampai.core.assistant.assist.imports.PampaiAssistChatImporter
import dev.pampa.pampai.core.assistant.memory.MemoryInboxHandle
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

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
  )

  private val hostLazy = lazy {
    build(
      context,
      LazyExecutor(executor, history),
      history,
      readiness::state,
      devBuild = variant.testBuild,
      files = files?.invoke(),
      texts = texts?.invoke(),
      dictation = dictation?.invoke(),
    )
  }

  val host: AiAssistHost by hostLazy

  private val importerLazy = lazy { importer?.invoke() }

  /**
   * F12.pampai.19 · L'archivio delle conversazioni importate, per `negotiate` e `assist_import` del provider: si
   * costruisce alla prima chiamata e non apre il database (PA-22: lo apre la prima scrittura, dopo l'avvio dei dati).
   */
  val chatImporter: AiAssistChatImporter? by importerLazy

  /** L9: l'ospite c'e' gia' (la sua pulizia di quando nasce e' gia' passata). */
  val hostBuilt: Boolean get() = hostLazy.isInitialized()

  /**
   * Sol #3: ripulisce eventuali residui di ammissione sul filo Binder prima di una nuova chiamata del provider,
   * senza mai forzare la costruzione dell'ospite o aprire il database (PA-22).
   */
  fun clearThreadAdmission() {
    if (!hostLazy.isInitialized()) return
    val h = hostLazy.value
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
    private val history: AssistHistoryStore,
  ) : AiAssistExecutor {
    override val untrustedContract: Int get() = AssistExecutor.CONTRACT

    override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) {
      if (call.chat == null && call.history == null) {
        history.markSessionStarted(call.requestId, call.caller.packageName)
      }
      real.get().execute(call, sink)
    }
  }

  companion object {
    /** Il nome dei consensi: quello di serie dell'engine, cosi' le impostazioni di .4a2 li ritrovano. */
    const val CONSENTS = "fluid-ai-assist-consents"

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
    ): AiAssistHost {
      val trackedExecutor = if (history is AssistHistoryStore && executor !is LazyExecutor) {
        object : AiAssistExecutor {
          override val untrustedContract: Int get() = executor.untrustedContract
          override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) {
            if (call.chat == null && call.history == null) {
              history.markSessionStarted(call.requestId, call.caller.packageName)
            }
            executor.execute(call, sink)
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
      )
    }
  }
}
