package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.memory.AiMemoryPrompt
import dev.antigravity.fluidengine.ai.memory.AiMemoryPromptBudget
import dev.antigravity.fluidengine.ai.memory.AiMemorySignals
import dev.antigravity.fluidengine.ai.memory.AiMemoryTurn
import dev.antigravity.fluidengine.ai.orchestrator.ProviderSwitch
import dev.antigravity.fluidengine.ai.orchestrator.SwitchReason
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.db.RunImageInterpretation
import dev.pampa.pampai.core.assistant.db.EarlierReadings
import dev.pampa.pampai.core.assistant.db.FailureDetail
import dev.pampa.pampai.core.assistant.db.InterruptedTurn
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.receipts.ReceiptActions
import dev.pampa.pampai.core.assistant.receipts.InterruptedBefore
import dev.pampa.pampai.core.assistant.receipts.LedgerAttempt
import dev.pampa.pampai.core.assistant.receipts.RepeatWish
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolError
import android.app.KeyguardManager
import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestrator
import dev.antigravity.fluidengine.ai.orchestrator.AiUsageSink
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestratorConfig
import dev.antigravity.fluidengine.ai.orchestrator.AskInput
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.Conversation
import dev.antigravity.fluidengine.ai.orchestrator.Exchange
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.antigravity.fluidengine.ai.provider.displayName
import dev.antigravity.fluidengine.ai.tools.ToolArgumentValidator
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
import dev.antigravity.fluidengine.ai.tools.resolvedCategory
import dev.pampa.pampai.core.assistant.attachments.AttachmentReader
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.Turn
import dev.pampa.pampai.core.assistant.memory.MemoryExtractorFactory
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.memory.MemoryExtractorGate
import dev.pampa.pampai.core.assistant.memory.MemoryProvenance
import dev.pampa.pampai.core.assistant.memory.MemoryRoomSync
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import dev.pampa.pampai.core.assistant.memory.SharedMessageProvenance
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityProvenance
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.personality.PersonalityText
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.core.assistant.prompt.PreRouter
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.prompt.PromptContext
import dev.pampa.pampai.core.assistant.prompt.QuickCommands
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.remote.PampaiFlags
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.ConversationCleanup
import dev.pampa.pampai.core.assistant.settings.InMemorySettingChangesFiles
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.settings.SettingChangesStore
import dev.pampa.pampai.core.assistant.settings.SettingPorts
import dev.pampa.pampai.core.assistant.settings.SettingUndoPhrases
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.EarlierMessages
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.device.AppLauncher
import dev.pampa.pampai.core.assistant.tools.web.canOfferLink
import dev.pampa.pampai.core.assistant.tools.web.firstOfOthers
import dev.pampa.pampai.core.assistant.tools.web.othersTextInView
import dev.pampa.pampai.core.assistant.tools.web.readSource
import dev.pampa.pampai.core.assistant.tools.web.sourceOf
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** L'esito di una domanda risolta da un comando rapido, senza modello: la UI lo mostra come tale. */
const val LOCAL_OUTCOME = "local"

/** L'esito di una domanda fermata dal kill switch remoto. */
const val STOPPED_OUTCOME = "sospesa"

/**
 * L'esito del passaggio di una risposta della ricerca nelle fonti (`ConversationsRepository.acceptResearch`). Giro 1 di
 * correzioni della `.6b2` (rilievo 4): una costante sola per chi lo scrive e per chi lo legge (la chat toglie le varianti di
 * «Rigenera ▾» e mostra i passi della ricerca); prima la chat aveva due copie sue della stessa stringa.
 */
const val RESEARCH_OUTCOME = "research"

private const val TAG = "AssistantEngine"

/** Il titolo provvisorio di una chat nata da un testo di un'altra app, senza parole della persona. */
const val SHARED_TITLE = "Testo da un'altra app"

/** Oltre, la domanda (col testo che cita) e' materiale da leggere: si parte dal livello profondo, come con un allegato. */
private const val LONG_QUESTION = 400

/** Gli strumenti che nei loro risultati riportano indirizzi gia' letti, aperti o confermati. */
private val ADDRESS_TOOLS = setOf("leggi_pagina", "wikipedia", "apri_url")

/**
 * Com'e' finita una domanda, per la notifica e per chi ha chiamato.
 *
 * F12.pampai.6b1 (C3): un fallimento porta anche il servizio, l'attesa detta dal servizio, il tetto dei gratuiti di
 * OpenRouter e il caso di [dev.pampa.pampai.core.assistant.chat.AriaFailures.classify], cosi' la notifica dice la stessa
 * frase della chat. **Mai** il messaggio del servizio.
 */
data class ExecutionResult(
  val conversationId: Long,
  val question: String,
  val answer: String?,
  val failure: FailureKind?,
  val cancelled: Boolean,
  val provider: ProviderId? = null,
  val retryAfterSec: Int? = null,
  val freeModelCap: Boolean = false,
  val failureCase: dev.pampa.pampai.core.assistant.chat.AriaFailureCase? = null,
) {
  /** Il fallimento classificato, per la frase; null se la domanda non e' fallita. */
  fun ariaFailure(): dev.pampa.pampai.core.assistant.chat.AriaFailure? {
    val kind = failure ?: return null
    val case = failureCase ?: dev.pampa.pampai.core.assistant.chat.AriaFailures.classify(kind, retryAfterSec, provider, freeModelCap = freeModelCap).case
    return dev.pampa.pampai.core.assistant.chat.AriaFailure(kind, case, provider, retryAfterSec)
  }
}

/**
 * Una domanda dall'inizio alla fine: la conversazione su disco, gli allegati, il contesto dei tool,
 * il prompt, il pre-router, l'orchestratore dell'engine sul catalogo di adesso, e ogni passo
 * scritto in Room man mano — cosi' un processo che muore lascia una domanda "fallita" e non un
 * buco, e chi riapre l'app trova la risposta o il lavoro in corso.
 */
@Singleton
class AssistantEngine @Inject constructor(
  @ApplicationContext private val context: Context,
  private val runtime: AssistantRuntime,
  private val registryHolder: RegistryHolder,
  private val providers: ProviderFactory,
  private val settingsStore: AiSettingsStore,
  private val pampaiSettings: PampaiSettingsStore,
  private val conversations: ConversationsRepository,
  private val memory: MemoryRepository,
  private val attachments: AttachmentReader,
  private val gate: PampaiConfirmationGate,
  private val diagnostics: AiDiagnosticsLog,
  private val usage: UsageRepository,
  private val http: AiHttp,
  private val screen: ScreenContextStore,
  private val permissions: PermissionGate,
  private val reminders: ReminderRepository,
  private val fluidify: FluidifyClient,
  private val remote: RemoteSwitches,
  private val models: ModelsMaintenance,
  private val operationLedger: OperationLedger,
  private val receiptActions: ReceiptActions,
  private val budgets: RuntimeBudgetCoordinator,
  private val research: dev.pampa.pampai.core.assistant.research.ResearchForeground,
  /** «Solo modelli gratuiti» sul modello effettivo di ogni domanda, subito prima dell'invio (PA-06). */
  private val freeOnly: FreeOnlyGuard = FreeOnlyGuard(settingsStore),
  /** La variante della build (`debug`/`prova` vs `release`), passata al contesto degli strumenti (PA-24). */
  private val variant: PampaiVariant = PampaiVariant.Release,
  /** Estrattore dopo-turno della memoria sul modello del router protetto da FreeOnlyGuard (F12.pampai.3). */
  private val extractorFactory: MemoryExtractorFactory = MemoryExtractorFactory(providers, settingsStore, freeOnly, usage),
  /**
   * F12.pampai.20a · La personalita' di Aria (`soul.md`): nel prompt di sistema dopo la base, e la cassaforte di
   * `aggiorna_personalita`. Nelle prove di serie una in memoria col testo di partenza.
   */
  val personality: PersonalityStore = PersonalityStore(InMemoryPersonalityFiles()),
  /**
   * F12.pampai.20b · Chi applica e annulla i cambi di `imposta` (e l'«annulla» detto subito dopo). Nelle prove di serie uno
   * sugli store dell'engine con la cronologia in memoria e le porte spente.
   */
  val settingChanges: SettingChangeExecutor = SettingChangeExecutor(
    pampaiSettings, settingsStore, EngineSettingsStore(context), personality, SettingChangesStore(InMemorySettingChangesFiles()),
    conversations, SettingPorts.None, System::currentTimeMillis, { java.util.UUID.randomUUID().toString() },
  ),
) {

  init {
    // F12.pampai.20b · Cancellare chat da `imposta` pulisce anche la memoria del processo e la chat aperta, come la pagina
    // «Conversazioni».
    settingChanges.cleanup = EngineConversationCleanup()
  }

  /**
   * F12.pampai.20a · La versione del prompt e l'impronta di `soul.md` dell'ultima domanda (`20a.1·3f9c0a1b2c3d`), per la
   * diagnostica (.15): dice quale prompt e quale personalita' c'erano senza scriverne il testo. Niente Room.
   */
  @Volatile var promptStamp: String? = null
    private set

  internal fun screenNote(request: AssistantRequest): String? = screenNoteOf(screen.current, request) { pkg ->
    pkg?.let { runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(it, 0)).toString() }.getOrNull() }
  }

  /**
   * Una conversazione in memoria e la foglia su cui finisce la sua storia. Con le versioni la
   * storia dipende dal ramo: la copia in memoria vale solo se la domanda nuova si attacca proprio a
   * quella foglia, altrimenti si ricostruisce dal disco (il cammino sopra la domanda).
   */
  private class CachedConversation(
    /**
     * F12.pampai.2a · L'ancora del ramo: la risposta su cui finisce questa storia. La domanda dopo riusa la conversazione in
     * memoria (coi messaggi com'erano partiti, il riassunto e `lastToolNames`, per la cache dei fornitori) solo se si
     * attacca proprio qui; altrimenti la ricostruisce da Room col ramo esatto.
     */
    val leafId: Long?,
    val conversation: Conversation,
    val policy: ModelPolicy? = null,
    /**
     * C7: l'ultimo scambio di questa storia e' di un turno verificato sicuro (pubblico, senza letture esterne, senza
     * allegati, non condiviso senza conferma). Solo allora la sua risposta puo' accompagnare il dopo-turno dopo.
     */
    val lastTurnSafe: Boolean = false,
  )

  /** Le conversazioni in memoria per processo: il traffico tool dell'ultima domanda vive qui, non su disco. */
  private val memoryConversations = ConcurrentHashMap<Long, CachedConversation>()

  /**
   * D4 = B stretto (C3/C9): i ricordi gia' entrati nel prompt di una conversazione aperta, separati dalla cache della
   * storia e legati alla [generation] della sessione. Chiudere la conversazione fa crescere la generazione: un turno
   * partito prima non puo' piu' riscrivere la sessione di una chat gia' chiusa.
   */
  private class SessionMemories(val generation: Long, val shown: Map<String, AiMemory>)

  private val sessionMemories = ConcurrentHashMap<Long, SessionMemories>()
  private val sessionGenerations = ConcurrentHashMap<Long, Long>()

  private fun generationOf(conversationId: Long): Long = sessionGenerations[conversationId] ?: 0L

  @Synchronized private fun closeSession(conversationId: Long) {
    sessionGenerations.merge(conversationId, 1L, Long::plus)
    memoryConversations.remove(conversationId)
    sessionMemories.remove(conversationId)
  }

  /** C8: un dopo-turno in corso per il messaggio [messageId]. */
  private class AfterTurnRun(val messageId: Long, val job: Job)

  private val afterTurnRuns = ConcurrentHashMap<Long, MutableSet<AfterTurnRun>>()

  /** C8/R9: gli avvisi rimasti a meta' da un processo di prima si consegnano una volta sola a successo ottenuto. */
  private val outboxReplayed = java.util.concurrent.atomic.AtomicBoolean(false)
  private val outboxReplayMutex = Mutex()
  /** R11: id dei messaggi utente arrivati da «Condividi» senza conferma (SharedPreferences, schema Room v8 intatto). */
  private val shareProvenance = SharedMessageProvenance(context)

  private val titles = ConcurrentHashMap<Long, Job>()
  private val turnContexts = MutableStateFlow<Map<Long, TurnContext>>(emptyMap())

  private fun updateReading(id: Long, estimate: ContextEstimate) {
    turnContexts.update { existing ->
      // I quattro turni attivi e qualche lettura appena conclusa. Riaprendo si rilegge comunque Room.
      val next = (existing - id) + (id to TurnContext(id, estimate))
      if (next.size <= 12) next else next - next.keys.first()
    }
  }

  /** Solo per le prove: osserva l'[AskInput] preparato per l'orchestratore (`followUps`, `strictToolExecution`). */
  internal var observeAskInput: ((AskInput<PampaiToolContext>) -> Unit)? = null

  /**
   * Il contesto della domanda in corso, per l'anello della chat: la stima di quello che parte, appena prima di
   * mandarlo, e a risposta salvata il conto finale (quello del servizio, se l'ha dato). Resta l'ultimo finche' non
   * parte un'altra domanda: la chat lo guarda solo mentre la sua conversazione sta lavorando.
   */
  val turnContextsByChat: kotlinx.coroutines.flow.StateFlow<Map<Long, TurnContext>> = turnContexts

  /**
   * Il lavoro gira sotto un [Job] figlio: e' quello che [AssistantRuntime.cancel] ferma. Fermarlo non
   * cancella chi ha chiamato — il service deve ancora chiudere la notifica e fermarsi.
   *
   * [token] e' la generazione della domanda ([AssistantRuntime.takePendingRequest]): una domanda
   * fermata fra l'accodamento e l'arrivo al service non parte nemmeno.
   */
  internal suspend fun execute(request: AssistantRequest, token: Long): ExecutionResult {
    val job = Job(currentCoroutineContext()[Job])
    if (!runtime.attach(token, job)) {
      job.cancel()
      return ExecutionResult(request.conversationId ?: -1L, request.question, null, null, cancelled = true)
    }
    return try {
      withContext(job) { budgets.foreground(request.modelPolicy) { run(request, token) } }
    } catch (e: CancellationException) {
      currentCoroutineContext().ensureActive()
      ExecutionResult(request.conversationId ?: -1L, request.question, null, null, cancelled = true)
    } catch (e: Exception) {
      // Il registro dei consumi può non scriversi, prima ancora che la domanda cominci.
      if (!runtime.failUnsaved(token)) throw e
      ExecutionResult(-1L, request.question, null, FailureKind.UNKNOWN, cancelled = false)
    } finally {
      job.complete()
      runtime.detach(job)
    }
  }

  /**
   * Lo stato di questa domanda vive in un flusso suo: l'orchestratore scrive li', il disco legge li'
   * il testo parziale, e al runtime passa solo finche' la domanda e' quella di adesso
   * ([AssistantRuntime.publish]). Il passaggio e' sincrono (Unconfined, partito subito): ogni stato
   * arriva al runtime prima che l'orchestratore faccia il passo dopo, come quando ci scriveva
   * direttamente — e una conferma chiesta da uno strumento trova gia' lo stato del suo giro.
   */
  private suspend fun run(request: AssistantRequest, token: Long): ExecutionResult = coroutineScope {
    val live = MutableStateFlow<AssistantState>(AssistantState.Working(request.question, 0, 1, "thinking", 0, ProviderId.defaultOrder.first()))
    val forwarder = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) { live.collect { runtime.publish(token, it) } }
    try {
      answer(request, token, live)
    } finally {
      forwarder.cancel()
      // L'ultimo stato (Done, Failed, Cancelled) arriva comunque, anche se il passaggio era a meta'.
      runtime.publish(token, live.value)
    }
  }

  /**
   * F12.pampai.6b1 (D1, collaudo sull'emulatore) · Lo stato di una domanda che le fasi di [answer] e i suoi rami d'errore
   * si passano. Prima erano le variabili locali di un metodo solo: compilato, il suo `invokeSuspend` arrivava a quasi
   * 200.000 unita' di codice dex (899 registri, 1.067 blocchi catch) e l'interprete di ART cadeva («Unexpected
   * instruction») alla prima risposta d'errore HTTP. Ora ogni fase e' un metodo suo, piccolo, e qui restano solo i valori
   * che piu' fasi, o i rami d'errore, devono vedere. Il controllo della build (`verificaMetodiDex*` in `app/build.gradle`)
   * tiene d'occhio che nessun metodo torni cosi' grande.
   */
  private class AnswerRun(
    val live: MutableStateFlow<AssistantState>,
    val now: Long,
    val locked: Boolean,
    /**
     * Da bloccato un catalogo ridotto (LockscreenPolicy): strumenti ammessi, router senza gruppi vuoti, niente app
     * collegate. Da qui in poi tutto passa da questo catalogo.
     */
    val catalog: MountedCatalog,
    var request: AssistantRequest,
  ) {
    val anchor: Anchor = request.anchor
    val registry: ToolRegistry<PampaiToolContext> = catalog.registry
    /** La domanda: per «Rigenera» quella su disco ([beginTurn]). */
    var question: String = request.question
    /** Le parole della persona dentro [question] ([AssistantRequest.words]): chi decide che cosa ha chiesto legge queste. */
    var words: String = request.words
    val quotes: Boolean get() = words != question
    var savedConversationId: Long? = null
    var sessionGeneration = 0L
    var turn: Turn? = null
    var persister: Job? = null
    var used: Conversation? = null
    var traced: PampaiToolContext? = null
    var estimate: ContextEstimate? = null
    /** F12.pampai.2a: quanti scambi aveva la storia prima di questo turno: un turno che non si salva non lascia il suo in RAM. */
    var turnBase = -1
    /** F12.pampai.27a: la risposta gia' arrivata (e pagata): se poi non si salva, il testo non si butta. */
    var arrived: String? = null
    var summaryBefore: dev.antigravity.fluidengine.ai.orchestrator.HistorySummary? = null
    var researchPrivate = false
    var sourcedMemoryFenced = false
    var privacy: dev.pampa.pampai.core.assistant.research.TurnPrivacy? = null
    val imageInterpretations: MutableList<RunImageInterpretation> = java.util.Collections.synchronizedList(mutableListOf())
    val recordInterpretation: (RunImageInterpretation) -> Unit = { imageInterpretations.add(it); Unit }

    /** Il turno sta dietro la cortina della privacy (profilo o ricerca, ricordi con una fonte): niente parziali, niente cache. */
    val fenced: Boolean get() = privacy?.requiresPrivacyFence == true || researchPrivate || sourcedMemoryFenced
  }

  /** L'inizio di una domanda ([beginTurn]): la conversazione su disco, il turno, la sessione e le ricevute. */
  private class BegunTurn(
    val token: Long,
    val conversationId: Long,
    /** C9: la generazione della sessione quando il turno parte (una chiusura durante lo stream la fa crescere). */
    val sessionGeneration: Long,
    val started: Turn,
    /** La domanda porta il testo di un'altra app, non confermato (C11/R11): anche corretta o rigenerata. */
    val shared: Boolean,
    val toolAttempt: LedgerAttempt,
    val guard: RepeatGuard,
  ) {
    val messageId: Long get() = started.assistantId
  }

  /** I servizi, la privacy del turno e la storia su cui parte la domanda ([prepareHistory]). */
  private class TurnHistory(
    val turnPrivacy: dev.pampa.pampai.core.assistant.research.TurnPrivacy,
    val parts: List<ContentPart>,
    val dispatchAttempt: String,
    val ordered: List<ReadyProvider>,
    val first: ReadyProvider,
    val conversation: Conversation,
    val previousAnswer: String?,
    val zone: ZoneId,
  )

  /** La conversazione su disco, la guardia della condivisione, il contesto degli strumenti e il plugin ([prepareTools]). */
  private class TurnTools(
    val stored: dev.pampa.pampai.core.assistant.db.Conversation?,
    val isShareUnconfirmed: Boolean,
    val toolContext: PampaiToolContext,
    val pluginCategory: AiToolCategory?,
    val pluginGroups: List<AiToolGroup>,
  )

  /** La richiesta pronta per l'orchestratore ([prepareAsk]) e cio' che serve dopo, per salvarla. */
  private class PreparedAsk(
    val storedKnowledgeAllowed: Boolean,
    val memoryUsed: Boolean,
    val memorySnapshot: SessionMemoryResult,
    val sourcedInPrompt: List<AiMemory>,
    val orchestrator: AiOrchestrator<PampaiToolContext>,
    val input: AskInput<PampaiToolContext>,
    val stagedReads: MutableList<Triple<ToolCall, ToolExecution?, ToolOutput>>,
    val turnContextText: String,
    val strippedTurnContextText: String,
    val followUpsBefore: Boolean,
  )

  /**
   * Una domanda dall'inizio alla fine. F12.pampai.6b1 (D1): qui restano solo il `try`, i tre rami d'errore e il `finally`;
   * il lavoro sta in [answerTurn] e nelle sue fasi, gli errori in [onAnswerCancelled], [onAnswerFailure] e
   * [onAnswerError]. Il comportamento e' quello di prima, riga per riga.
   */
  private suspend fun answer(original: AssistantRequest, token: Long, live: MutableStateFlow<AssistantState>): ExecutionResult = coroutineScope {
    val now = System.currentTimeMillis()
    val locked = original.surface == Surface.SESSION && (original.locked || screen.current?.lockscreen == true)
    // Da bloccato un catalogo ridotto (LockscreenPolicy): strumenti ammessi, router senza gruppi
    // vuoti, niente app collegate. Da qui in poi tutto passa da questo catalogo.
    val run = AnswerRun(live, now, locked, registryHolder.catalog.value.let { if (locked) it.lockscreen else it }, original)
    // Tutto cio' che scrive sta dentro il try: un errore del disco o di un allegato finisce in uno
    // stato Failed, non in un'eccezione che nessuno raccoglie.
    try {
      answerTurn(run, token, this)
    } catch (e: CancellationException) {
      onAnswerCancelled(run, token, e)
    } catch (e: AssistantFailure) {
      onAnswerFailure(run, e)
    } catch (e: Throwable) {
      onAnswerError(run, e)
    } finally {
      if (run.turnBase >= 0) run.used?.let { dropUncommitted(it, run.turnBase, run.summaryBefore) }
      runAfterTurn(run)
    }
  }

  /**
   * F12.pampai.20b · I passi lasciati da `imposta` per dopo la risposta (cancellare la chat in corso o tutta la cronologia),
   * a risposta gia' salvata e pubblicata: sempre fino in fondo, anche se la domanda e' stata fermata.
   */
  private suspend fun runAfterTurn(run: AnswerRun) {
    val steps = run.traced?.drainAfterTurn().orEmpty()
    if (steps.isEmpty()) return
    withContext(NonCancellable) { steps.forEach { step -> runCatching { step() } } }
  }

  /**
   * F12.pampai.20b · «annulla» subito dopo un cambio di impostazione (a voce o scritto): l'«Annulla» vero, qui, senza modello.
   * Null se la domanda non e' un annulla puro, se il contesto non lo permette o se non c'e' niente da annullare: allora la
   * domanda prosegue come sempre.
   */
  private suspend fun voiceUndo(run: AnswerRun, turn: Turn): String? {
    val request = run.request
    if (run.locked || request.fromExternalApp || request.surface == Surface.ASSIST || request.temporary ||
      request.rewrite != null || run.anchor is Anchor.Regenerate
    ) return null
    if (request.attachments.isNotEmpty() || run.quotes || !SettingUndoPhrases.matches(run.words)) return null
    if (conversations.conversation(turn.conversationId)?.temporary == true) return null
    return settingChanges.voiceUndo(turn.conversationId, turn.historyLeafId, turn.questionId)?.reply
  }

  /** F12.pampai.20b · Le cancellazioni di `imposta`, come la pagina «Conversazioni»: la chat aperta, la memoria del processo, Room. */
  private inner class EngineConversationCleanup : ConversationCleanup {
    override suspend fun deleteConversation(id: Long) {
      if (runtime.activeConversationId.value == id) runtime.selectConversation(null)
      if (runtime.sessionConversationId.value == id) runtime.selectSessionConversation(null)
      forget(id)
      conversations.delete(id)
    }

    override fun unsentQuestions(): Int = runtime.unsentInSavedChats

    override suspend fun historyIds() = conversations.allIds() + runtime.unsentPageKeys

    override suspend fun deleteAll(chosen: Set<Long>) {
      runtime.deselectDeleted(chosen)
      val saved = chosen.filterTo(mutableSetOf()) { it > 0 }
      saved.forEach { forget(it) }
      chosen.filter { it < 0 }.forEach { runtime.forgetConversation(it) }
      conversations.deleteAll(saved)
    }
  }

  /** Il lavoro di [answer], una fase dopo l'altra, fino al risultato. Le eccezioni le raccoglie [answer]. */
  private suspend fun answerTurn(run: AnswerRun, token: Long, scope: CoroutineScope): ExecutionResult {
    val begun = beginTurn(run, token)
    val started = begun.started
    val request = run.request
    val saver = launchPartialSaver(run, begun.messageId, scope)
    run.persister = saver

    // Il kill switch remoto: una build che fa danni si ferma qui, con una frase che dice perche'.
    remote.stopMessage()?.let { message ->
      saver.cancelAndJoin()
      return answerLocally(request, started, run.live, run.now, message, toolsUsed = emptyList(), traces = emptyList(), outcome = STOPPED_OUTCOME)
    }
    // F12.pampai.20b · «annulla» dopo un cambio di impostazione: prima dei comandi rapidi e del modello.
    voiceUndo(run, started)?.let { reply ->
      saver.cancelAndJoin()
      return answerLocally(request, started, run.live, run.now, reply, toolsUsed = emptyList(), traces = emptyList())
    }
    val settings = settingsStore.current()
    // Il comando rapido prima di tutto, anche prima dei servizi: "timer di 10 minuti" non ha
    // bisogno di un modello, e deve funzionare pure senza chiavi e senza rete.
    // Una domanda nuova o corretta ("modifica e rinvia"), non un "rigenera", che chiede il modello. Con un testo citato non
    // e' piu' un comando, come con un allegato.
    if (request.attachments.isEmpty() && !run.quotes && run.anchor !is Anchor.Regenerate && request.override == null && pampaiSettings.current().quickCommands) {
      val quick = runQuick(request, started, run.live, settings.actionsEnabled, run.registry, run.now, begun) { run.traced = it }
      if (quick != null) {
        saver.cancelAndJoin()
        return quick
      }
    }
    if (!run.locked && request.attachments.isEmpty() && !run.quotes) {
      answerResearch(run, begun, saver)?.let { return it }
    }
    val history = prepareHistory(run, begun, settings)
    val tools = prepareTools(run, begun, history, settings)
    val ask = prepareAsk(run, begun, history, tools, settings)
    val turnPrivacy = history.turnPrivacy
    val conversation = history.conversation
    // A captured public turn can stream; a turn with possible private acquisition or sourced memories buffers output.
    val progress = if (turnPrivacy.requiresPrivacyFence || ask.sourcedInPrompt.isNotEmpty()) MutableStateFlow(run.live.value) else run.live
    run.turnBase = conversation.exchanges.size
    run.summaryBefore = conversation.summary
    // P-09: l'anello parte dal primo giro vero (dopo router, precaricamento, riassunto e ripieghi degli allegati).
    val asked = withContext(turnPrivacy + begun.guard) {
      ask.orchestrator.askWithRequestPreview(ask.input, progress) { preview ->
        val prepared = ContextMeter.fromPreview(preview, history.first, history.ordered)
        run.estimate = prepared
        updateReading(begun.conversationId, prepared)
      }
    }
    // F12.pampai.6b3 (tappa 8, § 3.5, P-46) + R38 (P-60): `ChipParser` dell'engine preserva gia' i `[[…]]` nel codice;
    // qui separiamo i suggerimenti di seguito e ripuliamo sempre `segue` da chip e testo.
    val result = applyFollowUps(run, history, tools, ask, asked)
    run.arrived = result.answer
    // PA-09 / D4 = B / C3: il blocco dei ricordi esce subito dallo scambio salvato, prima di Room e prima della cache in
    // memoria: non torna nei turni dopo (una revoca o un'esclusione spariscono da tutti i messaggi), non finisce su disco
    // ne' nel riassunto.
    stripTurnMemory(conversation, run.turnBase, ask.turnContextText, ask.strippedTurnContextText)
    turnPrivacy.check()
    if (ask.sourcedInPrompt.isNotEmpty() && !memory.verifySourcedLive(ask.sourcedInPrompt)) {
      throw dev.pampa.pampai.core.assistant.research.TurnPrivacyInvalidated()
    }
    // Aspettarlo, non solo fermarlo: `cancel()` torna prima che la sua ultima scrittura sia finita.
    saver.cancelAndJoin()
    val finished = System.currentTimeMillis()
    val context = ContextMeter.fromResult(result, run.estimate)
    commitTurn(run, begun, history, tools, ask, result, finished, context)
    // Lo scambio e' su disco: da qui un errore non lo toglie piu' dalla conversazione in memoria.
    run.turnBase = -1
    pruneFailedAttempts(run, begun)
    currentCoroutineContext().ensureActive()
    return finishTurn(run, begun, history, tools, ask, result, finished, context)
  }

  /**
   * L'inizio: le guardie sulle immagini, la conversazione su disco (nuova se serve), il turno, la provenienza di una
   * condivisione e le ricevute degli strumenti. Per «Rigenera» la domanda e gli allegati diventano quelli su disco.
   */
  private suspend fun beginTurn(run: AnswerRun, token: Long): BegunTurn {
    val anchor = run.anchor
    val registry = run.registry
    val request = run.request
    val question = run.question
    // Guard current and replayed images before any user/assistant row is consumed (N2-2: propaga `locked`).
    preflight(if (run.locked && !request.locked) request.copy(locked = true) else request)
    replayOutboxOnce()
    val conversationId = request.conversationId?.takeIf { conversations.conversation(it) != null }
      // La temporanea si decide qui, alla nascita: dalla domanda dopo e' la riga su disco a dirlo.
      ?: conversations.createConversation(
        // Il titolo provvisorio e' delle parole della persona, non del testo che cita.
        if (run.quotes) run.words.ifBlank { SHARED_TITLE } else question,
        run.now,
        source = when {
          request.source != "app" -> request.source
          request.surface == Surface.SESSION -> "session"
          else -> "app"
        },
        temporary = request.temporary,
      )
    if (!request.isNewHistoryChat) run.savedConversationId = conversationId
    turnContexts.update { it - conversationId }
    // C9: la generazione della sessione quando il turno parte (una chiusura durante lo stream la fa crescere).
    val sessionGeneration = generationOf(conversationId)
    run.sessionGeneration = sessionGeneration
    request.modelPolicy?.let { runtime.modelSelection.bindConversation(conversationId, it, request.temporary || conversations.conversation(conversationId)?.temporary == true) }
    // Solo la nuova pagina in cronologia segue la chiave provvisoria fino al primo messaggio.
    if (!request.isNewHistoryChat) runtime.setActiveConversation(conversationId, request.surface, token)
    runtime.preparingConversation(conversationId, token)
    // La scrittura va fino in fondo anche dopo «Ferma»: la domanda non è più del campo, e la risposta aperta va chiusa.
    // Anche l'id della chat nuova si dà qui dentro: all'uscita l'annullamento può già scattare.
    val started = withContext(NonCancellable) {
      conversations.startTurn(conversationId, anchor, question, request.mode, request.attachments, run.now).also {
        run.turn = it
        runtime.questionSaved(token)
        if (request.isNewHistoryChat) {
          run.savedConversationId = conversationId
          runtime.setActiveConversation(conversationId, request.surface, token)
        }
      }
    }
    currentCoroutineContext().ensureActive()
    // R11: salva su disco la provenienza `share` della domanda (e la propaga anche su «Modifica e rinvia» di un
    // messaggio condiviso) per preservarla su «Rigenera» e «Modifica e rinvia» anche dopo riavvio.
    val savedShared = when (anchor) {
      is Anchor.Edit -> conversations.isSharedQuestion(conversationId, anchor.replacing)
      is Anchor.Regenerate -> conversations.isSharedQuestion(conversationId, started.questionId)
      Anchor.Continue -> false
    }
    val shared = !request.shareConfirmed && (request.source == "share" || savedShared)
    if (shared && anchor !is Anchor.Regenerate) {
      withContext(Dispatchers.IO) { shareProvenance.markShared(conversationId, started.questionId) }
    }
    // C8: una modifica o una rigenerazione cambia il ramo attivo: i dopo-turno rimasti sul ramo vecchio si fermano.
    if (anchor is Anchor.Edit || anchor is Anchor.Regenerate) invalidateAfterTurn(conversationId)
    // Rigenera e modifica: la domanda e i suoi allegati sono quelli su disco (per "modifica" gli
    // allegati ricopiati sul messaggio nuovo), non cio' che la UI si e' ricordata di passare.
    if (anchor is Anchor.Regenerate) conversations.message(started.questionId)?.text?.let {
      run.question = it
      run.words = it
    }
    // Di un messaggio salvato con un testo di altri non si sa quali parole erano della persona: vale tutto come testo di altri.
    if (savedShared || anchor is Anchor.Regenerate && request.source == "share") run.words = ""
    val attached = if (anchor !is Anchor.Continue) conversations.pendingAttachmentsOf(started.questionId) else request.attachments
    run.request = request.copy(question = run.question, attachments = attached, words = run.words)
    // Dopo una risposta interrotta il registro guarda anche le azioni gia' partite li'. Le parole della persona si leggono una
    // volta sola: decidono se rifarle e fin dove cercarle. Nei messaggi salvati basta che uno possa essere una ripresa.
    val wish = RepeatWishes.of(run.words)
    val interrupted = conversations.interruptedBefore(started, resuming = wish == RepeatWish.CONTINUE, RepeatWishes::mayResume)
      .takeIf { it.isNotEmpty() }
      ?.let { InterruptedBefore(it, wish) }
    val toolAttempt = operationLedger.attempt(started.conversationId, started.questionId.toString(), started.assistantId, isWrite = { SourceBridgePolicy.actionFor(it, registry.find(it)?.isAction == true) }, interrupted = interrupted, reconcile = receiptActions::reconcile)
    // A voce, da bloccato o da un'altra app il foglio di una ripetizione non si puo' mostrare.
    val canAsk = request.mode != AskMode.VOICE && !run.locked && !request.fromExternalApp && request.surface != Surface.ASSIST
    return BegunTurn(token, conversationId, sessionGeneration, started, shared, toolAttempt, RepeatGuard(toolAttempt, canAsk))
  }

  /**
   * Il testo parziale finisce su disco ogni 300 ms: chi riapre l'app a meta' lo trova. Quando
   * l'orchestratore torna a lavorare dopo aver gia' scritto (un nuovo tentativo dopo uno stream
   * rotto, un cambio di servizio, uno strumento dopo un preambolo) il parziale si svuota: la
   * risposta che arriva riparte da zero, e prima il testo del tentativo fallito restava a schermo
   * sotto "Penso..." per decine di secondi, poi sostituito da un altro.
   */
  @OptIn(FlowPreview::class)
  private fun launchPartialSaver(run: AnswerRun, messageId: Long, scope: CoroutineScope): Job = scope.launch(Dispatchers.IO) {
    run.live
      .mapNotNull { state ->
        when (state) {
          is AssistantState.Answering -> state.partial
          is AssistantState.Working, is AssistantState.SwitchingProvider, is AssistantState.WaitingRateLimit -> ""
          else -> null
        }
      }
      .distinctUntilChanged()
      .sample(300)
      .collect {
        try {
          if (!run.fenced) conversations.updatePartial(messageId, it)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          // Una comodita' che non si scrive non ferma la risposta che sta arrivando. Al prossimo pezzo si riprova.
          Log.w(TAG, "testo parziale non scritto: ${e.javaClass.simpleName}")
        }
      }
  }

  /**
   * La ricerca nelle fonti: se la domanda ne chiede una (o «Riprova» ne riprende una), risponde lei e il modello della chat
   * non parte. Torna null se la domanda non e' una ricerca.
   */
  private suspend fun answerResearch(run: AnswerRun, begun: BegunTurn, saver: Job): ExecutionResult? {
    val anchor = run.anchor
    val request = run.request
    val question = run.words
    val conversationId = begun.conversationId
    val started = begun.started
    val now = run.now
    val selectedTask = research.select(question, request.research, request.deep)
    val resumeId = if (request.retryResearch && anchor is Anchor.Regenerate && request.override == null)
      conversations.researchRetry(conversationId, anchor.replacing, started.questionId) else null
    request.research?.resumeJobId?.let { check(it == resumeId) { "TURN_ASSOCIATION_REQUIRED" } }
    check(resumeId == null || selectedTask != null) { "SOURCE_SCOPE_CHANGED" }
    val task = selectedTask?.copy(resumeJobId = resumeId) ?: return null
    run.researchPrivate = true
    memoryConversations.remove(conversationId)
    val answer = research.answer(conversationId, question, request.temporary || conversations.conversation(conversationId)?.temporary == true, request.modelPolicy, task) { jobId ->
      conversations.associateResearch(started, jobId, now)
    }
    saver.cancelAndJoin()
    val finished = System.currentTimeMillis()
    conversations.acceptResearch(started, answer, now, finished)
    pruneFailedAttempts(run, begun)
    // Publish only after the Room transaction commits. Research never enters the replay cache/title path.
    memoryConversations.remove(conversationId)
    run.live.value = AssistantState.Done(question = question, answer = answer.text, chips = emptyList(),
      provider = answer.policy.identity.provider, mode = request.mode, usage = null,
      toolsUsed = task.reads.map { it.tool }, durationMillis = finished - now)
    return ExecutionResult(conversationId, question, answer.text, null, cancelled = false)
  }

  /**
   * La privacy del turno, i servizi in ordine e la storia su cui parte la domanda: quella in memoria se finisce proprio
   * dove si attacca la domanda, altrimenti riletta dal disco; con un aiuto per le immagini, le immagini convertite.
   */
  private suspend fun prepareHistory(
    run: AnswerRun,
    begun: BegunTurn,
    settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
  ): TurnHistory {
    val request = run.request
    val question = run.question
    val conversationId = begun.conversationId
    val started = begun.started
    val temporaryConversation = request.temporary || conversations.conversation(conversationId)?.temporary == true
    val plannedProfileQuery = dev.pampa.pampai.core.assistant.research.ResearchQuestionPlanner.profileQuery(run.words)
    val profileQuery = plannedProfileQuery?.let { planned -> request.profileQuery?.let { supplied ->
      supplied.copy(fields = supplied.fields.filter { it in planned.fields })
    } ?: planned }?.takeIf { it.fields.isNotEmpty() }
    val turnPrivacy = research.captureTurn(run.words, profileQuery, !run.locked && !temporaryConversation)
    run.privacy = turnPrivacy
    var parts = request.attachments.map { it.toPart() }
    val dispatchAttempt = java.util.UUID.randomUUID().toString()
    val ordered = orderedProviders(request, settings, parts).map { research.guarded(it.audited(dispatchAttempt, conversationId, begun.messageId, request.modelPolicy, conversations::recordDispatch), turnPrivacy) }
    if (ordered.isEmpty()) throw AssistantFailure(FailureKind.NO_KEYS, null)
    val first = ordered.first()
    run.live.value = AssistantState.Classifying(question, first.provider.id)

    // La storia in memoria vale se finisce proprio dove si attacca la domanda; altrimenti (un
    // "rigenera", una versione diversa, un processo nuovo) si rilegge il cammino dal disco.
    // F12.pampai.2a: col ramo giusto si riusa la conversazione in memoria (i messaggi com'erano partiti, il riassunto,
    // `lastToolNames`): la richiesta nuova comincia con quella di prima e i fornitori la riprendono dalla cache.
    val existingCache = memoryConversations[conversationId]
    val conversation = if (run.locked) {
      // B2: da bloccato la storia resta solo domanda e risposta, senza allegati sbloccati, traffico strumenti ne' riassunti.
      rebuild(conversationId, started.questionId, run.now, run.registry, locked = true)
    } else {
      // B1/NB-04/NB-07: copia dei contenitori della `Conversation` in cache cosi' la copia viva non viene mai mutata sul posto
      // durante il turno (niente leak su errori/cancellazioni fenced, niente gare con `estimateContext`, catalogo sempre allineato).
      existingCache?.takeIf { it.leafId != null && it.leafId == started.historyLeafId }?.let { copyConversation(it.conversation, run.registry) }
        ?: rebuild(conversationId, started.questionId, run.now, run.registry)
    }
    if (request.modelPolicy?.helper != null) {
      val helperPolicy = request.modelPolicy!!
      parts = runtime.modelSelection.interpretImages(parts, helperPolicy, started.conversationId, run.recordInterpretation)
      val converted = conversation.exchanges.map { ex ->
        val convertedAttachments = runtime.modelSelection.interpretImages(ex.attachments, helperPolicy, started.conversationId, run.recordInterpretation)
        // N2: con `longHistory = true`, `HistoryCompactor.replayOf` usa `ex.messages`: converti anche le immagini dentro `Message.User`.
        val convertedMessages = ex.messages.map { message ->
          if (message is Message.User && message.parts.any { it is ContentPart.Image }) {
            Message.User(runtime.modelSelection.interpretImages(message.parts, helperPolicy, started.conversationId, run.recordInterpretation))
          } else {
            message
          }
        }
        ex.copy(attachments = convertedAttachments, messages = convertedMessages)
      }
      conversation.exchanges.clear()
      conversation.exchanges.addAll(converted)
    }
    // Catturato PRIMA che `orchestrator.ask` aggiunga lo scambio di questo turno: solo contesto per il dopo-turno.
    // C7: solo se il turno di prima, su questo stesso ramo, e' verificato sicuro in questo processo; nel dubbio
    // (storia riletta da Room, ramo diverso, letture esterne, allegati, condivisione) niente.
    val previousAnswer = existingCache
      ?.takeIf { it.leafId == started.historyLeafId && it.lastTurnSafe }
      ?.let { conversation.exchanges.lastOrNull()?.answer }
      ?.takeUnless { AiMemoryPolicy.looksSecret(it) }
    run.used = conversation
    conversation.lastActivityMillis = run.now
    val zone = ZoneId.systemDefault()
    return TurnHistory(turnPrivacy, parts, dispatchAttempt, ordered, first, conversation, previousAnswer, zone)
  }

  /** La conversazione su disco, la guardia della condivisione, il contesto degli strumenti e il plugin della domanda. */
  private suspend fun prepareTools(
    run: AnswerRun,
    begun: BegunTurn,
    history: TurnHistory,
    settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
  ): TurnTools {
    val anchor = run.anchor
    val request = run.request
    val registry = run.registry
    val catalog = run.catalog
    val conversationId = begun.conversationId
    val started = begun.started
    val first = history.first
    // Letta prima del contesto dei tool: e' lei a dire se questa e' una chat temporanea, e il
    // tool `ricorda` deve saperlo senza tornare su disco a ogni chiamata.
    val stored = conversations.conversation(conversationId)
    // C11/R11: la guardia protegge il turno condiviso non confermato, «Modifica e rinvia» su quel messaggio e la
    // sua rigenerazione (anche dopo riavvio o interruzione prima del marcatore sulla prima domanda di una chat share).
    val isShareUnconfirmed = begun.shared
    val priorToolNames = history.conversation.exchanges.flatMap { exchange ->
      exchange.messages.filterIsInstance<dev.antigravity.fluidengine.ai.provider.Message.ToolResult>().map { it.name }
    }
    val earlier = conversations.earlierReadings(conversationId, started.questionId)
    val priorOthersSource = PersonalityProvenance.priorOthersLabel(priorToolNames) ?: earlier.interruptedOthers
      ?: PersonalityProvenance.SHARED_TEXT.takeIf { earlier.shared }
    val toolContext = PampaiToolContext(
      app = context, zone = history.zone, locale = Locale.getDefault(), now = System::currentTimeMillis,
      surface = request.surface, mode = request.mode, actionsEnabled = settings.actionsEnabled,
      gate = gate, memory = memory, conversations = conversations, settings = pampaiSettings, http = http,
      provider = first, deepCapabilities = first.capabilities(first.model(ModelTier.DEEP)),
      conversationId = conversationId, capabilitiesSummary = { catalog.capabilities },
      screen = screen.takeIf { request.surface == Surface.SESSION },
      permissions = permissions, reminders = reminders, fluidify = fluidify, usage = usage, aiSettings = settingsStore,
      connectedPackages = { catalog.connectedPackages },
      temporary = stored?.temporary == true || request.temporary,
      // F12.pampai.20b + F12.pampai.7a (P-41): il kill switch remoto vince sempre, poi la preferenza «Ricerca sul web del
      // servizio». Su Groq `browser_search` usa `GroqProvider.SEARCH_MODEL` (ammesso da DispatchAudit e RuntimeBudgetCoordinator
      // solo per `webSearch = true` sullo stesso provider).
      webSearchViaProvider = remote.isEnabled(PampaiFlags.WebSearch) && pampaiSettings.current().webSearchViaProvider,
      variant = variant,
      userQuestion = run.words,
      quotedText = if (run.quotes) run.question else "",
      locked = run.locked,
      fromExternalApp = request.fromExternalApp,
      untrustedInput = isShareUnconfirmed,
      // F12.pampai.20a: `aggiorna_personalita` scrive nella cassaforte e mette la card sul messaggio della risposta.
      // `rewrite` resta legato a `request.rewrite != null` (le varianti «Rigenera ▾»): «Riprova» su una risposta fallita
      // usa `Anchor.Regenerate` con `rewrite == null` e deve poter completare anche una richiesta di cambio personalità.
      personality = personality,
      messageId = begun.messageId,
      rewrite = request.rewrite != null,
      priorOthersSource = priorOthersSource,
      settingChanges = settingChanges.takeUnless { request.fromExternalApp },
      attachedContent = history.parts.isNotEmpty() || history.conversation.exchanges.any { it.attachments.isNotEmpty() },
      earlier = earlierMessages(history, earlier, priorToolNames),
    )
    run.traced = toolContext

    // Il plugin: scelto adesso nel composer, o gia' sulla conversazione. Si salva, e i suoi
    // strumenti entrano nel primo giro senza passare dal router.
    val pluginId = request.plugin ?: stored?.plugin
    if (request.plugin != null && stored != null && stored.plugin != request.plugin) conversations.setPlugin(conversationId, request.plugin)
    // F12.pampai.2a: un plugin su un'altra app (differita, fuori da `categories`) funziona lo stesso.
    val pluginCategory = pluginId?.let { id -> pluginCategoryOf(registry, id) }
    val pluginGroups = pluginCategory?.let { category ->
      registry.topGroupsOf(category).let { top -> top.filter { it.loadsWithCategory }.ifEmpty { top.take(3) } }
    }.orEmpty()
    if (pluginCategory != null && pluginGroups.isNotEmpty()) {
      history.conversation.touch(pluginGroups)
      history.conversation.loadedCategories += pluginCategory
    }
    return TurnTools(stored, isShareUnconfirmed, toolContext, pluginCategory, pluginGroups)
  }

  /**
   * Quello che i messaggi di prima ancora in vista hanno letto e gli indirizzi che vi sono comparsi. Le letture vengono dai
   * passaggi salvati; [toolNames] (gli strumenti della storia) copre quelli alleggeriti dalla manutenzione.
   */
  private fun earlierMessages(history: TurnHistory, earlier: EarlierReadings, toolNames: List<String>): EarlierMessages {
    val saved = earlier.tools.mapTo(HashSet()) { it.name }
    val tools = toolNames.filter { it !in saved }.map { PampaiToolTrace(it, "", 0L, ok = true, chars = 0, preview = "") } + earlier.tools
    val exchanges = history.conversation.exchanges
    return EarlierMessages(
      readSource = firstOfOthers(listOfNotNull(sourceOf(tools) { ProfileFieldLabels.appLabel(context, it) }) + earlier.interruptedSources),
      shared = earlier.shared,
      attached = history.parts.isEmpty() && exchanges.any { it.attachments.isNotEmpty() },
      texts = exchanges.map { it.question } +
        exchanges.flatMap { it.messages }.filterIsInstance<Message.ToolResult>().filter { it.name in ADDRESS_TOOLS }.map { it.content },
      addresses = earlier.addresses,
    )
  }

  /**
   * I ricordi del turno, il prompt di sistema e il contesto in coda alla domanda, il pre-router, il livello di
   * ragionamento e l'[AskInput] per l'orchestratore.
   */
  private suspend fun prepareAsk(
    run: AnswerRun,
    begun: BegunTurn,
    history: TurnHistory,
    tools: TurnTools,
    settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
  ): PreparedAsk {
    val request = run.request
    val question = run.question
    val words = run.words
    val locked = run.locked
    val catalog = run.catalog
    val registry = run.registry
    val conversationId = begun.conversationId
    val conversation = history.conversation
    val parts = history.parts
    val first = history.first
    val stored = tools.stored
    val storedKnowledgeAllowed = dev.pampa.pampai.core.assistant.research.ResearchQuestionPlanner.storedKnowledgeAllowed(words)
    val session = sessionMemories[conversationId]?.takeIf { it.generation == begun.sessionGeneration }
    val memoryUsed = !(locked || request.fromExternalApp || !storedKnowledgeAllowed)
    val memorySnapshot = if (!memoryUsed) {
      SessionMemoryResult("", emptyList(), session?.shown.orEmpty())
    } else {
      resolveSessionMemory(session, words, history.zone, run.now)
    }
    // C2/R2: un fatto della ricerca gia' nel prompt della memoria non entra due volte; e quando la cassaforte e'
    // pronta, `aria_profile` non reinserisce fatti assenti, sostituiti o corretti diversamente nel book vivo.
    val liveBookMemories = if (memoryUsed && memory.bookReady()) memory.listAiMemories() else null
    val profileBlock = history.turnPrivacy.promptBlockWithout { item ->
      memorySnapshot.memories.any { MemoryRoomSync.linked(it, item) } ||
        (liveBookMemories != null && liveBookMemories.none { m ->
          MemoryRoomSync.linked(m, item) && (!m.edited || m.text == MemoryRoomSync.researchText(item.field, item.value))
        })
    }
    val followUpsEnabled = followUpsBefore(request.surface, request.mode)
    // F12.pampai.20a: `soul.md` dopo la base; mai per un'altra app (PA-21); da bloccato solo «Il mio carattere» (le altre
    // sezioni possono parlare dell'utente, e chi parla potrebbe non essere lui).
    val external = request.fromExternalApp || request.surface == Surface.ASSIST
    val soul = if (external) "" else personality.currentSoulForPrompt().let { if (locked) PersonalityText.characterOnly(it) else it }
    val temporaryChat = stored?.temporary == true || request.temporary
    promptStamp = PromptBuilder.PROMPT_VERSION + "·" + PromptBuilder.promptFingerprint(soul)
    // F12.pampai.2a: il prompt di sistema resta fermo per tutta la conversazione; l'ora, lo schermo, gli allegati, le
    // categorie e gli strumenti aperti, il titolo, il plugin, la chat temporanea, il telefono bloccato e i ricordi vanno
    // nel contesto in coda alla domanda (`AskInput.turnContext`), i ricordi per ultimi.
    val promptContext = PromptContext(
      nowLabel = nowLabel(history.zone),
      language = "it",
      // La memoria parla del proprietario: dal telefono bloccato, da altra app (PA-21 / D9=A) o se esclusa non entra.
      memoryBlock = if (!memoryUsed) ""
        else listOf(memorySnapshot.text, profileBlock).filter { it.isNotBlank() }.joinToString("\n"),
      connectedApps = catalog.summary,
      surface = request.surface,
      mode = request.mode,
      actionsEnabled = settings.actionsEnabled,
      loadedCategories = conversation.loadedCategories.filter { it in registry.categories || it in registry.deferredCategories }.map { it.id },
      maxSteps = config(request.surface).maxRounds,
      screenNote = screenNote(request),
      attachmentsNote = parts.takeIf { it.isNotEmpty() }?.let { list -> "l'utente ha allegato " + list.joinToString(", ") { it.displayName ?: "testo" } },
      // B2/NB-09: da bloccato il titolo auto-generato puo' citare un'app collegata o un dato personale: mai nel contesto.
      conversationTitle = if (locked) null else stored?.title?.takeIf { stored.autoTitled },
      pluginLabel = tools.pluginCategory?.label,
      temporary = stored?.temporary == true,
      lockscreen = locked,
      // Da bloccato nessuna app collegata, ne' nel prompt ne' in coda.
      reachableApps = if (locked) emptyList() else catalog.reachableApps,
      loadedTools = conversation.loadedTools.filter { registry.find(it) != null },
      // F12.pampai.6b2 (§ 5.2, § 5.3): la variante di «Rigenera ▾» e la risposta da riscrivere, in coda.
      rewrite = request.rewrite,
      rewriteSource = rewriteSourceFor(run, begun),
      // F12.pampai.6b3 (tappa 8, § 3.3, § 3.5): lo stesso valore booleano della domanda in `AskInput.followUps`.
      followUps = followUpsEnabled,
      // F12.pampai.6c (C7): la pillola «Cerca sul web», solo in coda.
      forceWebSearch = request.forceWebSearch,
      // F12.pampai.20a: la personalita' e la riga del suo strumento (mai da bloccato, in una temporanea o da un'altra app).
      soulBlock = soul,
      personalityTool = !external && !locked && !temporaryChat,
      settingsTool = !external && !locked && !temporaryChat,
    )
    val prompt = PromptBuilder.buildSystem(promptContext)
    val turnContextText = PromptBuilder.buildTurnContext(promptContext)
    // F12.pampai.6b2 (§ 5.3): il contesto che resta nella storia si ricostruisce senza ricordi e senza la risposta da
    // riscrivere; senza variante e' identico a `stripMemoryFromTurnContext(turnContextText)` (RewritePromptTest).
    val strippedTurnContextText = PromptBuilder.strippedTurnContext(promptContext)
    val pre = PreRouter(catalog.preRules).decide(words, settings.actionsEnabled, parts.isNotEmpty() || question.length > LONG_QUESTION)
    // Da bloccato solo i gruppi che il catalogo ridotto ha davvero: un gruppo tolto non si apre
    // passando dal pre-router.
    val preGroups = if (locked) pre.groups.filterTo(LinkedHashSet()) { it in registry.groups } else pre.groups
    val deep = pre.deep || request.deep
    // PA-12: la scelta della conversazione > un livello esplicito dell'utente > lo stile > l'euristica di PampAI (alto
    // quando la domanda e' profonda, basso su una domanda secca da strumento, medio nel mezzo).
    val pampai = pampaiSettings.current()
    val thinking = ThinkingPolicy.resolve(
      conversation = request.modelPolicy?.effort,
      choice = pampai.thinkingChoice,
      thinkingAuto = pampai.thinkingAuto,
      fixed = settings.thinking,
      style = settings.modelStyle,
    ) { ThinkingPolicy.heuristic(deep, pre.confident, parts.isNotEmpty(), question) }
    val requestRegistry = if (first.catalogue?.chat(first.chatModel)?.supportsTools == false ||
      dev.pampa.pampai.core.assistant.research.ResearchQuestionPlanner.onlyProvidedContent(words))
      ToolRegistry<PampaiToolContext>(emptyList(), emptyList()) else registry
    // Il conto a fine risposta viene dall'engine (`AskResult.lastCallUsage`, F12.pampai.2a): qui solo i consumi.
    val usageSink = AiUsageSink { event -> usage.onTurn(event) }
    // F12.pampai.2a: con le altre app differite la ricerca dei tool (il precaricamento BM25) fa da router anche per casa,
    // senza la chiamata al router remoto; senza app collegate resta il router di casa.
    val skipRouter = requestRegistry.searchable
    // F12.pampai.6c (C7): con la pillola «Cerca sul web» il gruppo del web entra nel primo giro come quello di un plugin.
    val forcedGroups = tools.pluginGroups + forcedWebGroups(request.forceWebSearch, requestRegistry)
    val groups = initialGroups(pre, preGroups, forcedGroups.distinct(), skipRouter, requestRegistry)
    val orchestrator = AiOrchestrator(begun.guard.guarded(requestRegistry), catalog.router, diagnostics, config = config(request.surface), usageSink = usageSink)
    val stagedReads = java.util.Collections.synchronizedList(mutableListOf<Triple<ToolCall, ToolExecution?, ToolOutput>>())
    // C3/R4: i ricordi con una fonte (prove, app, ricerca) nel prompt devono restare vivi e con grant abilitati in
    // `aria_grants` a ogni invio, dopo lo stream e fino al commit della risposta.
    val sourcedInPrompt = memorySnapshot.memories.filter { isSourced(it) }
    if (sourcedInPrompt.isNotEmpty()) {
      run.sourcedMemoryFenced = true
      if (!memory.verifySourcedLive(sourcedInPrompt)) throw dev.pampa.pampai.core.assistant.research.TurnPrivacyInvalidated()
    }
    val input = askInput(
      run, begun, history, tools, settings.copy(thinking = thinking), prompt, sourcedInPrompt, groups, deep, skipRouter,
      turnContextText, stagedReads, pinProvider = request.modelPolicy != null || request.override != null || !pampai.failoverEnabled,
      followUps = if (followUpsEnabled) FollowUpPolicy.COUNT else 0,
    )
    return PreparedAsk(storedKnowledgeAllowed, memoryUsed, memorySnapshot, sourcedInPrompt, orchestrator, input, stagedReads, turnContextText, strippedTurnContextText, followUpsEnabled)
  }

  /** L'[AskInput] della domanda, con i ganci delle ricevute degli strumenti e delle immagini. */
  private fun askInput(
    run: AnswerRun,
    begun: BegunTurn,
    history: TurnHistory,
    tools: TurnTools,
    settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
    prompt: String,
    sourcedInPrompt: List<AiMemory>,
    groups: InitialGroups,
    deep: Boolean,
    skipRouter: Boolean,
    turnContextText: String,
    stagedReads: MutableList<Triple<ToolCall, ToolExecution?, ToolOutput>>,
    pinProvider: Boolean,
    followUps: Int,
  ): AskInput<PampaiToolContext> {
    val request = run.request
    val registry = run.registry
    val conversationId = begun.conversationId
    val toolAttempt = begun.toolAttempt
    val ordered = history.ordered
    return AskInput(
      question = run.question,
      mode = request.mode,
      language = "it",
      settings = settings,
      providers = if (sourcedInPrompt.isEmpty()) ordered else ordered.map { memoryFenced(it, sourcedInPrompt) },
      toolContext = tools.toolContext,
      systemPrompt = prompt,
      conversation = history.conversation,
      actionsEnabled = settings.actionsEnabled,
      preselectedGroups = groups.preselected,
      routerHint = groups.routerHint,
      deepRequested = deep,
      chipFilter = { chip -> AriaChips.accepts(chip) && (chip.id != AriaChips.URL || canOfferLink(tools.toolContext, chip.value.orEmpty())) },
      attachmentFallback = { part -> attachments.fallbackText(part) },
      attachments = history.parts,
      // Il servizio scelto resta quello: si cambia solo con la riserva automatica accesa, e mai
      // quando l'utente l'ha scelto lui per questa domanda ("rigenera con...").
      pinProvider = pinProvider,
      prepareToolExecution = { call ->
        val tool = registry.find(call.name)
        val action = SourceBridgePolicy.actionFor(call.name, tool?.isAction == true)
        // Lo stato visibile dice solo il primo nome del gruppo. Qui passa ogni chiamata, anche se poi va in timeout.
        if (action || call.name in PampaiToolContext.CHANGES_WITHOUT_ACTIONS) runtime.blockAutoRetry(begun.token)
        if (action) begun.guard.prepare(call, tool, tools.toolContext)
        else ToolExecution(java.util.UUID.randomUUID().toString())
      },
      onToolOutput = { call, execution, output ->
        if (SourceBridgePolicy.actionFor(call.name, registry.find(call.name)?.isAction == true)) toolAttempt.onOutput(call, execution, output)
        else stagedReads += Triple(call, execution, output)
      },
      prepareToolParts = { dynamic -> runtime.modelSelection.prepareParts(dynamic, request.modelPolicy, conversationId, run.recordInterpretation) },
      onModelUnavailable = { provider, model -> models.modelUnavailable(provider, model, runtime.scope) },
      // PA-03: un argomento che lo schema dello strumento non ammette non lo fa partire; il modello riceve l'errore.
      strictToolExecution = true,
      skipRouter = skipRouter,
      turnContext = turnContextText,
      followUps = followUps,
    ).also { observeAskInput?.invoke(it) }
  }

  /** Il salvataggio della risposta in Room, tutto nella transazione della privacy del turno. */
  private suspend fun commitTurn(
    run: AnswerRun,
    begun: BegunTurn,
    history: TurnHistory,
    tools: TurnTools,
    ask: PreparedAsk,
    result: dev.antigravity.fluidengine.ai.orchestrator.AskResult,
    finished: Long,
    context: ContextEstimate?,
  ) {
    val turnPrivacy = history.turnPrivacy
    val conversation = history.conversation
    val conversationId = begun.conversationId
    val messageId = begun.messageId
    val started = begun.started
    val locked = run.locked
    val turnBase = run.turnBase
    val summaryBefore = run.summaryBefore
    val sourcedInPrompt = ask.sourcedInPrompt
    val stagedReads = ask.stagedReads
    turnPrivacy.commit {
      if (sourcedInPrompt.isNotEmpty() && !memory.verifySourcedLiveNoOpen(sourcedInPrompt)) {
        throw dev.pampa.pampai.core.assistant.research.TurnPrivacyInvalidated()
      }
      synchronized(stagedReads) { stagedReads.toList() }.forEach { (call, execution, output) -> execution?.let {
        conversations.acceptRead(conversationId, started.questionId.toString(), messageId, history.dispatchAttempt, call, it, output, finished)
      } }
      conversations.complete(messageId, result.answer, result.chips, result.followUps)
      conversations.addRun(conversationId, messageId, result.log, finished, if (turnPrivacy.privateTurn) "private" else "ok", null, shownTools(run, tools.toolContext, result), context?.tokens, context?.window, run.imageInterpretations.toList(),
        contextMeasured = context?.measured, contextModel = context?.model, sources = tools.toolContext.answerSources)
      conversations.touch(conversationId, finished, result.provider)
      // B2: da bloccato non sovrascrivere gruppi, strumenti caricati o riassunti della conversazione sbloccata.
      if (!locked) {
        conversations.setLoadedGroups(conversationId, conversation.loadedGroups.map { it.id })
        conversations.setLoadedTools(conversationId, conversation.loadedTools.toList())
      }
      // F12.pampai.2a: lo scambio com'e' partito (senza ricordi, allegati per riferimento) e il riassunto del ramo.
      // Mai per un turno privato: resta fuori dal replay e dal riassunto.
      if (!turnPrivacy.privateTurn && conversation.exchanges.size > turnBase) {
        conversations.saveExchange(conversationId, started.questionId, messageId, conversation.exchanges.last())
        if (!locked) {
          val summary = conversation.summary
          if (summary != null && summary != summaryBefore && dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor.covered(conversation) > 0) {
            conversations.saveBranchSummary(conversationId, messageId, summary, conversation.exchanges)
          }
        }
      }
    } // Room must finish committing before either runtime publication or cache acceptance.
  }

  /**
   * F12.pampai.6b3 (tappa 8, § 3.5, P-46) · Separa e filtra i suggerimenti di seguito prima di [commitTurn], aggiornando
   * lo scambio in memoria (`conversation.exchanges[base]`): su ogni superficie toglie `segue` da `result.chips` e
   * `[[segue:…]]` fuori dal codice dal testo, e conserva i suggerimenti filtrati solo quando [FollowUpPolicy.afterTurn]
   * lo consente. In funzione propria (fuori dalle fasi di `answerTurn`) per la guardia dex.
   */
  private fun applyFollowUps(
    run: AnswerRun,
    history: TurnHistory,
    tools: TurnTools,
    ask: PreparedAsk,
    result: dev.antigravity.fluidengine.ai.orchestrator.AskResult,
  ): dev.antigravity.fluidengine.ai.orchestrator.AskResult {
    val facts = FollowUpPolicy.TurnFacts(
      locked = run.locked || run.request.locked || screen.current?.lockscreen == true || deviceLocked(),
      externalReads = readsExternal(tools.toolContext, result),
      attachments = run.request.attachments.isNotEmpty() || history.parts.isNotEmpty(),
      shareUnconfirmed = tools.isShareUnconfirmed || tools.toolContext.earlier.shared,
      fromExternalApp = run.request.fromExternalApp,
      privateTurn = history.turnPrivacy.privateTurn,
      done = true,
    )
    val appNames = run.catalog.rawSets.map { it.catalog.appLabel }
    val clean = followUpsApart(result, ask.followUpsBefore, facts, run.question, appNames)
    val exchange = history.conversation.exchanges.getOrNull(run.turnBase)
    if (exchange != null && (clean.answer != result.answer || clean.chips != result.chips || clean.followUps != result.followUps)) {
      history.conversation.exchanges[run.turnBase] = exchange.copy(
        answer = if (exchange.answer == result.answer) clean.answer else exchange.answer,
        chips = clean.chips,
        followUps = clean.followUps,
      )
    }
    return clean
  }

  /**
   * F12.pampai.6b2 (§ 5.3) · La risposta di prima per una variante di «Rigenera ▾»: dal testo salvato in Room
   * ([ConversationsRepository.rewriteSourceOf]), mai dalla UI. Null senza variante, per un turno privato o di ricerca, o
   * per uno scambio col sigillo: allora va solo la riga della variante.
   */
  private suspend fun rewriteSourceFor(run: AnswerRun, begun: BegunTurn): String? {
    if (run.request.rewrite == null) return null
    val anchor = run.anchor as? Anchor.Regenerate ?: return null
    return try {
      conversations.rewriteSourceOf(begun.conversationId, anchor.replacing)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      null
    }
  }

  /**
   * F12.pampai.6b2 (N-15) · «Riprova» (o il riprovo da solo) riuscito: i tentativi falliti senza testo della stessa domanda
   * se ne vanno prima del `Done`, cosi' la risposta non si mostra «2/2» ([ConversationsRepository.dropEmptyFailedSiblings]).
   * Un errore qui non tocca la risposta, gia' salvata.
   */
  private suspend fun pruneFailedAttempts(run: AnswerRun, begun: BegunTurn) {
    if (run.anchor !is Anchor.Regenerate) return
    try {
      conversations.dropEmptyFailedSiblings(begun.conversationId, begun.messageId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "tentativi falliti non tolti", e)
    }
  }

  /**
   * C11 · Il turno ha letto qualcosa scritto da altri (web, schermo, notifiche, un'altra app): la lista unica dei lettori
   * esterni (MemoryProvenance), le app di mezzo e gli strumenti usati. F12.pampai.6b3 (§ 3.1): in una funzione sua, perche' la
   * usano i ricordi del dopo-turno e (dalla tappa 8) i suggerimenti di seguito.
   */
  private fun readsExternal(toolContext: PampaiToolContext, result: dev.antigravity.fluidengine.ai.orchestrator.AskResult): Boolean =
    toolContext.traces.any { MemoryProvenance.readsExternal(it.name, it.app) } ||
      result.toolsUsed.any { MemoryProvenance.readsExternal(it) } ||
      result.log.tools.any { MemoryProvenance.readsExternal(it.name) }

  /** Le tracce da salvare. Senza, restano gli strumenti che conta l'orchestratore, col segno di quelli che non hanno girato. */
  private fun shownTools(run: AnswerRun, ctx: PampaiToolContext, result: dev.antigravity.fluidengine.ai.orchestrator.AskResult): List<PampaiToolTrace> =
    ctx.traces.ifEmpty {
      result.log.tools.map { PampaiToolTrace(it.name, "", it.millis, it.ok, it.chars, "", started = worked(it.name, emptyList(), run.registry)) }
    }

  /** Falso se in questa risposta [name] non ha fatto niente. Un'azione senza traccia non ha girato: l'ha fermata il registro. */
  private fun worked(name: String, traces: List<PampaiToolTrace>, registry: ToolRegistry<PampaiToolContext>): Boolean {
    val own = traces.filter { it.name == name }
    return if (own.isEmpty()) !SourceBridgePolicy.actionFor(name, registry.find(name)?.isAction == true) else own.any { it.started }
  }

  /**
   * F12.pampai.6b3 (§ 3.1, § 3.3) · I suggerimenti di seguito si chiedono in questa domanda (la riga del prompt di sistema,
   * e dalla tappa 8 `AskInput.followUps`)? Solo coi fatti stabili per la conversazione: l'interruttore, la superficie, il modo.
   * Sulla R36 sempre no (`FollowUpPolicy.AVAILABLE`), quindi il prompt resta quello di prima, e l'impostazione non si legge
   * nemmeno (l'anello del contesto non leggeva le impostazioni di PampAI, e non comincia adesso).
   */
  private suspend fun followUpsBefore(surface: Surface, mode: AskMode): Boolean =
    FollowUpPolicy.AVAILABLE && FollowUpPolicy.beforeTurn(pampaiSettings.current().followUps, surface, mode)

  /**
   * Dopo il salvataggio: gli avvisi della memoria, il conto del contesto, la cache in memoria, lo stato `Done`, il
   * dopo-turno della memoria e il titolo.
   */
  private suspend fun finishTurn(
    run: AnswerRun,
    begun: BegunTurn,
    history: TurnHistory,
    tools: TurnTools,
    ask: PreparedAsk,
    result: dev.antigravity.fluidengine.ai.orchestrator.AskResult,
    finished: Long,
    context: ContextEstimate?,
  ): ExecutionResult {
    val request = run.request
    val question = run.question
    val locked = run.locked
    val conversationId = begun.conversationId
    val messageId = begun.messageId
    val sessionGeneration = begun.sessionGeneration
    val turnPrivacy = history.turnPrivacy
    val conversation = history.conversation
    val ordered = history.ordered
    val stored = tools.stored
    val toolContext = tools.toolContext
    val isShareUnconfirmed = tools.isShareUnconfirmed
    val toolNotices = toolContext.memoryNotices
    if (toolNotices.isNotEmpty()) {
      runCatching {
        conversations.appendMemoryNotices(messageId, toolNotices.map { PersistedMemoryNotice.from(it) })
      }
    }
    // Prima del Done: l'anello passa dalla stima al conto del servizio senza mostrare un numero di mezzo.
    context?.let { updateReading(conversationId, it) }
    val isTemporary = stored?.temporary == true || request.temporary
    // C11: la lista unica dei lettori esterni (MemoryProvenance), le app di mezzo e gli strumenti usati.
    val hasExternalReads = readsExternal(toolContext, result)
    val onlyProvided = dev.pampa.pampai.core.assistant.research.ResearchQuestionPlanner.onlyProvidedContent(run.words)
    // C7/R4: la provenienza verificata di questo turno, per la risposta di prima del dopo-turno che verra'.
    // Se il turno ha usato ricordi di fonte nel prompt generico (`sourcedInPrompt`), la risposta non va all'estrattore. Nemmeno
    // se aveva davanti un testo di altri o un allegato, anche di un messaggio di prima.
    val turnSafe = !turnPrivacy.privateTurn && !hasExternalReads && !toolContext.attachedContent && !othersTextInView(toolContext) &&
      !locked && !request.fromExternalApp && !isTemporary && !onlyProvided && ask.sourcedInPrompt.isEmpty()
    if (turnPrivacy.privateTurn || locked) {
      // Un turno privato o da bloccato non resta nella storia in memoria (B2: non sovrascrive la storia sbloccata).
      memoryConversations.remove(conversationId)
    } else synchronized(this) {
      if (generationOf(conversationId) != sessionGeneration) return@synchronized
      // NB-10: libera i byte degli allegati degli scambi non ultimi dalla cache RAM (come fa il caricamento da Room).
      releaseOldAttachments(conversation)
      memoryConversations[conversationId] = CachedConversation(
        leafId = messageId,
        conversation = conversation,
        policy = request.modelPolicy,
        lastTurnSafe = turnSafe,
      )
      if (ask.memoryUsed) sessionMemories[conversationId] = SessionMemories(sessionGeneration, ask.memorySnapshot.shown)
    }
    run.live.value = AssistantState.Done(
      question = question, answer = result.answer, chips = result.chips, provider = result.provider, mode = request.mode,
      usage = result.usage, toolsUsed = result.toolsUsed.filter { worked(it, toolContext.traces, run.registry) },
      durationMillis = result.log.durationMillis, tierReached = result.tierReached,
      switches = result.log.switches, followUps = result.followUps,
    )
    // Dopo-turno memoria: solo fuori da tutte le guardie tassative, asincrono su IO, mai bloccante, mai in diagnostica.
    val canExtractAfterTurn = !isTemporary &&
      !toolContext.deletesCurrentConversation &&
      !locked &&
      !turnPrivacy.privateTurn &&
      !isShareUnconfirmed &&
      ask.storedKnowledgeAllowed &&
      !onlyProvided &&
      !request.fromExternalApp &&
      !hasExternalReads &&
      !deviceLocked() &&
      AiMemorySignals.mayCarryFacts(run.words)
    if (canExtractAfterTurn) {
      val memoryTurn = AiMemoryTurn(
        conversationId = conversationId,
        userText = run.words,
        previousAnswer = history.previousAnswer,
        atMillis = finished,
        temporary = false,
        locked = false,
        storedKnowledgeAllowed = true,
        privateProvenance = false,
        untrustedInput = false,
        readExternal = false,
        language = "it",
      )
      val preferred = ordered.firstOrNull { it.provider.id == result.provider } ?: ordered.firstOrNull()
      launchAfterTurn(conversationId, messageId, memoryTurn, preferred, history.zone)
    }
    // Temporary conversations do not need a title in persistent history. Una chat «solo comandi rapidi» (UtilityChats) non
    // passa di qui: il titolo arriva con la prima risposta del modello, che la porta in cronologia.
    if (!locked && !turnPrivacy.privateTurn && !toolContext.deletesCurrentConversation && stored != null && !stored.autoTitled && !stored.temporary) {
      // Prima chi ha appena risposto: se il primo della lista era al limite per la domanda,
      // lo e' anche per il titolo, e chiederglielo lo stesso vuol dire non avere il titolo.
      val forTitle = ordered.sortedBy { it.provider.id != result.provider }
      launchTitle(conversationId, request.modelPolicy, run.words, result.answer, forTitle)
    }
    return ExecutionResult(conversationId, question, result.answer, null, cancelled = false)
  }

  /**
   * Il ramo di [answer] per una [CancellationException]: la privacy del turno invalidata, un servizio non ammesso dal
   * budget o un errore di chi osserva, oppure la domanda fermata (dall'utente o dal service che chiude).
   */
  private suspend fun onAnswerCancelled(run: AnswerRun, token: Long, e: CancellationException): ExecutionResult {
    val live = run.live
    val registry = run.registry
    if (e is dev.pampa.pampai.core.assistant.research.TurnPrivacyInvalidated) {
      withContext(NonCancellable) {
        run.persister?.cancelAndJoin()
        run.savedConversationId?.let { memoryConversations.remove(it) }
        run.turn?.let { started ->
          // Retain the turn and all actual/uncertain write receipts; never retain rejected text.
          conversations.fail(started.assistantId, FailureKind.UNKNOWN, null)
          conversations.addFailedRun(started.conversationId, started.assistantId, run.now, System.currentTimeMillis(),
            "privacy_invalidated", "TURN_PRIVACY_INVALIDATED", run.traced?.traces.orEmpty().filter { SourceBridgePolicy.actionFor(it.name, registry.find(it.name)?.isAction == true) },
            imageInterpretations = run.imageInterpretations.toList())
        }
      }
      live.value = AssistantState.Failed(run.question, FailureKind.UNKNOWN, null, null, null)
      return ExecutionResult(run.savedConversationId ?: -1L, run.question, null, FailureKind.UNKNOWN, cancelled = false)
    }
    if (e is dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied || e is dev.antigravity.fluidengine.ai.provider.ProviderObserverFailure) {
      withContext(NonCancellable) { run.persister?.cancelAndJoin() }
      val fenced = run.fenced
      run.used?.let { dropUncommitted(it, run.turnBase, run.summaryBefore) }
      if (fenced) run.savedConversationId?.let { memoryConversations.remove(it) }
      val partial = if (fenced) null else (live.value as? AssistantState.Answering)?.partial
      run.turn?.let { closeFailed(run.sessionGeneration, it, FailureKind.UNKNOWN, partial, run.now, e.message, run.traced, run.used.takeUnless { fenced || run.locked }, imageInterpretations = run.imageInterpretations.toList(), interrupted = interruptedMark(run)) }
      live.value = AssistantState.Failed(run.question, FailureKind.UNKNOWN, null, null, partial)
      return ExecutionResult(run.savedConversationId ?: -1L, run.question, null, FailureKind.UNKNOWN, cancelled = false)
    }
    // Il parziale di questa domanda, dal suo flusso: quello del runtime puo' essere gia' di un'altra.
    val fencedCancel = run.fenced
    run.used?.let { dropUncommitted(it, run.turnBase, run.summaryBefore) }
    if (fencedCancel) run.savedConversationId?.let { memoryConversations.remove(it) }
    val partial = if (fencedCancel) null else (live.value as? AssistantState.Answering)?.partial
    withContext(NonCancellable) {
      run.persister?.cancelAndJoin()
      run.turn?.let { started ->
        runCatching {
          if (closeCancelledTurn(conversations, started, partial,
              run.now, System.currentTimeMillis(), run.traced?.traces.orEmpty().filter { SourceBridgePolicy.actionFor(it.name, registry.find(it.name)?.isAction == true) }, run.imageInterpretations.toList(),
              interruptedMark(run))) {
            if (!fencedCancel && !run.locked) keepCached(started, run.used, run.sessionGeneration)
          }
        }.onFailure { Log.w(TAG, "chiusura della domanda fermata non riuscita", it) }
      }
    }
    // Se l'ha fermata l'utente la generazione e' gia' cresciuta e questo non passa: "fermata"
    // l'ha scritto lui, subito. Passa quando a fermarla e' stato altro (il service che chiude).
    live.value = AssistantState.Cancelled(run.question, partial)
    return ExecutionResult(run.savedConversationId ?: -1L, run.question, null, null, cancelled = true)
  }

  /** Il ramo di [answer] per un [AssistantFailure] (limiti, chiavi, rete, servizio): la frase giusta e il caso per la notifica. */
  private suspend fun onAnswerFailure(run: AnswerRun, e: AssistantFailure): ExecutionResult {
    val fencedFail = run.fenced
    run.used?.let { dropUncommitted(it, run.turnBase, run.summaryBefore) }
    if (fencedFail) run.savedConversationId?.let { memoryConversations.remove(it) }
    // 2.0.2: su disco resta solo il testo che c'e' ancora a schermo. Il salvataggio ogni 300 ms si ferma qui sotto, e un testo
    // ritirato un attimo prima (un preambolo, una risposta tagliata) restava nella chat accanto all'errore. Una risposta vuota,
    // incompleta o bloccata non ha un testo da tenere (engine R39.5): nemmeno il preambolo di un'azione arrivata a meta' (PARSE),
    // che e' ancora a schermo quando il flusso si chiude. Vuoto = si toglie, null = non si tocca (turno riservato).
    val partial = when {
      fencedFail -> null
      e.reason == SwitchReason.EMPTY_ANSWER || e.reason == SwitchReason.PARSE || e.kind == FailureKind.BLOCKED -> ""
      else -> (run.live.value as? AssistantState.Answering)?.partial.orEmpty()
    }
    withContext(NonCancellable) { run.persister?.cancelAndJoin() }
    // Correzioni dopo il collaudo (riga 3): l'istante in cui le domande tornano (l'ora del fallimento piu' l'attesa detta dal
    // servizio), salvato col run: la frase del limite del giorno lo rilegge uguale da viva e salvata.
    val waitSec = dev.pampa.pampai.core.assistant.chat.AriaFailures.classify(e.kind, e.retryAfterSec, e.provider, e.error).retryAfterSec
    val detail = FailureDetail(e.provider, e.reason, e.error?.httpCode, e.error?.providerMessage,
      retryAtMillis = waitSec?.let { System.currentTimeMillis() + it * 1_000L })
    run.turn?.let { started -> closeFailed(run.sessionGeneration, started, e.kind, partial, run.now, e.error?.message ?: e.kind.name, run.traced, run.used.takeUnless { fencedFail || run.locked }, detail, e.switches, run.imageInterpretations.toList(), interruptedMark(run)) }
    run.live.value = AssistantState.Failed(run.question, e.kind, e.error, e.retryAfterSec, partial?.ifBlank { null }, provider = e.provider, reason = e.reason)
    // C3: il caso si sceglie qui, dove c'e' ancora l'errore del servizio; nel risultato va solo il caso, mai il testo.
    val classified = dev.pampa.pampai.core.assistant.chat.AriaFailures.classify(e.kind, e.retryAfterSec, e.provider, e.error)
    return ExecutionResult(run.savedConversationId ?: -1L, run.question, null, e.kind, cancelled = false,
      provider = e.provider, retryAfterSec = classified.retryAfterSec,
      freeModelCap = (e.error as? AiError.RateLimited)?.freeModelCap == true, failureCase = classified.case)
  }

  /** Il ramo di [answer] per ogni altro errore (il disco, un allegato, un difetto): «Qualcosa e' andato storto». */
  private suspend fun onAnswerError(run: AnswerRun, e: Throwable): ExecutionResult {
    val fencedErr = run.fenced
    // La risposta era arrivata e Room non l'ha salvata: il testo resta a schermo e, se adesso si scrive, nel turno fallito.
    // Mai per un turno riservato (dati del Profilo, ricerca nelle fonti, un ricordo con una fonte): si mostra solo a
    // salvataggio fatto, che ne ricontrolla il permesso. Una domanda da telefono bloccato non lo e': scorreva gia' a schermo.
    val arrived = run.arrived.takeUnless { fencedErr }
    run.used?.let { dropUncommitted(it, run.turnBase, run.summaryBefore) }
    if (fencedErr) run.savedConversationId?.let { memoryConversations.remove(it) }
    Log.w(TAG, "domanda fallita", e)
    withContext(NonCancellable) { run.persister?.cancelAndJoin() }
    run.turn?.let { started -> closeFailed(run.sessionGeneration, started, FailureKind.UNKNOWN, arrived, run.now, e.message ?: e::class.simpleName, run.traced, run.used.takeUnless { fencedErr || run.locked }, imageInterpretations = run.imageInterpretations.toList(), interrupted = interruptedMark(run)) }
    run.live.value = AssistantState.Failed(run.question, FailureKind.UNKNOWN, e as? AiError, null, arrived)
    return ExecutionResult(run.savedConversationId ?: -1L, run.question, null, FailureKind.UNKNOWN, cancelled = false)
  }

  /**
   * Una risposta fallita su disco: stato, passaggio, conversazione toccata. Anche questo puo'
   * fallire (e' il disco, spesso, il motivo): allora resta la riga del log, e lo stato Failed arriva
   * lo stesso.
   */
  private suspend fun closeFailed(
    sessionGeneration: Long,
    turn: Turn,
    kind: FailureKind,
    partial: String?,
    startedAt: Long,
    error: String?,
    traced: PampaiToolContext?,
    used: Conversation?,
    detail: FailureDetail? = null,
    switches: List<ProviderSwitch> = emptyList(),
    imageInterpretations: List<RunImageInterpretation> = emptyList(),
    interrupted: InterruptedTurn? = null,
  ) {
    runCatching {
      conversations.fail(turn.assistantId, kind, partial)
      conversations.addFailedRun(turn.conversationId, turn.assistantId, startedAt, System.currentTimeMillis(), "failed", error, traced?.traces.orEmpty().filter { SourceBridgePolicy.actionFor(it.name, registryHolder.catalog.value.registry.find(it.name)?.isAction == true) }, detail, switches, imageInterpretations, interrupted = interrupted)
      conversations.touch(turn.conversationId, System.currentTimeMillis(), null)
      keepCached(turn, used, sessionGeneration)
    }.onFailure { Log.w(TAG, "chiusura della domanda fallita non riuscita", it) }
  }

  /**
   * Il segno di un turno fermato o fallito che non era riservato, con la fonte dei messaggi di altri che aveva letto
   * (DC-18, N1): la storia riletta di quel turno non ha il traffico degli strumenti. Null per un turno riservato.
   */
  private fun interruptedMark(run: AnswerRun): InterruptedTurn? {
    if (run.fenced) return null
    val ctx = run.traced ?: return InterruptedTurn()
    val reading = PersonalityProvenance.classify(ctx.traces, ctx.untrustedInput, ctx.priorOthersSource) {
      ProfileFieldLabels.appLabel(context, it)
    }
    return InterruptedTurn(reading.label.takeIf { reading.kind == PersonalityProvenance.Kind.OTHERS_MESSAGES }, readSource(ctx)?.label)
  }

  /**
   * Una risposta finita male non aggiunge niente alla storia in memoria (l'orchestratore scrive lo scambio solo quando
   * riesce). Se il modello deve ricordarla ([ConversationsRepository.replaysInterrupted]: ha un testo, o un'azione gia'
   * partita) la storia in memoria si lascia, e la domanda dopo la rilegge dal disco con la nota; altrimenti vale anche per
   * la foglia nuova, e la domanda dopo, che si attacca li', non la ricostruisce.
   */
  private suspend fun keepCached(turn: Turn, used: Conversation?, sessionGeneration: Long) {
    val replayed = conversations.replaysInterrupted(turn.assistantId)
    synchronized(this) {
      if (generationOf(turn.conversationId) != sessionGeneration) return
      if (replayed) {
        memoryConversations.remove(turn.conversationId)
        return
      }
      if (used == null) return
      val prev = memoryConversations[turn.conversationId]
      memoryConversations[turn.conversationId] = CachedConversation(
        leafId = turn.assistantId,
        conversation = used,
        policy = prev?.policy,
        // R4 (Neon P4): conserva `lastTurnSafe` solo se questo turno si attaccava proprio alla foglia di `prev`.
        lastTurnSafe = prev != null && prev.leafId == turn.historyLeafId && prev.lastTurnSafe,
      )
    }
  }

  /**
   * Un comando rapido ([QuickCommands]): lo strumento gira qui, senza orchestratore, e la risposta
   * e' una frase fatta. Torna `null` se la domanda non e' un comando o lo strumento non e' riuscito
   * in modo pulito: allora la domanda prosegue verso il modello, che sa spiegare l'errore.
   */
  private suspend fun runQuick(
    request: AssistantRequest,
    turn: Turn,
    live: MutableStateFlow<AssistantState>,
    actionsEnabled: Boolean,
    registry: ToolRegistry<PampaiToolContext>,
    startedAt: Long,
    begun: BegunTurn,
    onContext: (PampaiToolContext) -> Unit,
  ): ExecutionResult? {
    val match = QuickCommands.match(request.words, java.time.LocalTime.now()) { AppLauncher.isCalled(context, it) } ?: return null
    val tool = match.tool?.let { name -> registry.find(name) ?: return null }
    // Dal telefono bloccato solo quello che non tocca dati personali: aprire un'app no.
    if (request.surface == Surface.SESSION && (request.locked || screen.current?.lockscreen == true) && match.kind == QuickCommands.Kind.OPEN_APP) return null
    val zone = ZoneId.systemDefault()
    val ctx = PampaiToolContext(
      app = context, zone = zone, locale = Locale.getDefault(), now = System::currentTimeMillis,
      surface = request.surface, mode = request.mode, actionsEnabled = actionsEnabled,
      gate = gate, memory = memory, conversations = conversations, settings = pampaiSettings, http = http,
      provider = null, deepCapabilities = ModelCapabilities(vision = false, documents = false),
      conversationId = turn.conversationId,
      permissions = permissions, reminders = reminders, fluidify = fluidify, usage = usage, aiSettings = settingsStore,
      variant = variant,
    )
    onContext(ctx) // cancellation cleanup must own quick-command traces before the first suspension
    val args = buildJsonObject { match.args.forEach { (key, value) -> put(key, value) } }
    // PA-03: come nell'orchestratore, argomenti che lo schema non ammette non fanno partire lo strumento: la domanda passa
    // al modello, che sa chiedere o correggere.
    if (tool != null && ToolArgumentValidator.error(args, tool.parameters) != null) return null
    val call = tool?.let { ToolCall("quick:${turn.questionId}", it.name, args) }
    val toolAttempt = begun.toolAttempt
    var execution: ToolExecution? = null
    val output = if (tool == null || call == null) null else try {
      execution = begun.guard.prepare(call, tool, ctx)
      // Forse e' una ripetizione dopo uno stop, e la persona non ha detto di si': non parte, e lo dice l'app, senza il modello.
      begun.guard.refusal(execution)?.let { return answerLocally(request, turn, live, startedAt, it, emptyList(), ctx.traces) }
      begun.guard.run(tool, args, ctx, execution).also { toolAttempt.onOutput(call, execution, it) }
    } catch (e: CancellationException) {
      if (execution != null && SourceBridgePolicy.actionFor(tool.name, tool.isAction)) withContext(NonCancellable) {
        toolAttempt.onOutput(call, execution, ToolOutput("Invio interrotto; effetto non verificato. Non ripetuto automaticamente.", result = ToolResultDetails(ToolOutcome.UNCERTAIN, error = ToolError("interrupted", "Verificare nella fonte prima di ripetere"))))
      }
      throw e
    } catch (e: Throwable) {
      if (!SourceBridgePolicy.actionFor(tool.name, tool.isAction)) return null
      val uncertain = ToolOutput("Operazione non ripetuta: esito da verificare nella fonte.", result = ToolResultDetails(ToolOutcome.UNCERTAIN, error = ToolError("tool_error", "Non e' sicuro ripetere questa azione automaticamente")))
      toolAttempt.onOutput(call, execution, uncertain)
      uncertain
    }
    // Un'azione riuscita non passa mai al modello (un secondo timer); una non fatta ci passa, e
    // senza nessun servizio da chiamare si risponde con la frase di ripiego.
    var answered = true
    val answer = when (val outcome = if (output != null) QuickCommands.outcome(match, output, ZonedDateTime.now(zone)) else QuickCommands.outcome(match, null as String?, ZonedDateTime.now(zone))) {
      is QuickCommands.Outcome.Answer -> outcome.text
      is QuickCommands.Outcome.NotDone -> if (providers.ordered(ProviderFactory.Kind.CHAT).isEmpty()) outcome.fallback.also { answered = false } else return null
    }
    // Riuscito, e la domanda era tutta li': la chat puo' restare fuori dalla cronologia ([UtilityChats]).
    val done = output?.result?.outcome in setOf(null, ToolOutcome.COMPLETED, ToolOutcome.ACCEPTED) && answered
    return answerLocally(request, turn, live, startedAt, answer, listOfNotNull(match.tool), ctx.traces, quick = done)
  }

  /** Una risposta scritta qui e non dal modello (comando rapido, kill switch): su disco, in memoria, nello stato. */
  private suspend fun answerLocally(
    request: AssistantRequest,
    turn: Turn,
    live: MutableStateFlow<AssistantState>,
    startedAt: Long,
    answer: String,
    toolsUsed: List<String>,
    traces: List<dev.pampa.pampai.core.assistant.tools.PampaiToolTrace>,
    outcome: String = LOCAL_OUTCOME,
    selectedProvider: ProviderId? = null,
    quick: Boolean = false,
  ): ExecutionResult {
    val conversationId = turn.conversationId
    val finished = System.currentTimeMillis()
    // Insieme: la risposta senza il suo passaggio (`local`) sembrerebbe un turno sostanziale, e una chat «solo comandi
    // rapidi» (UtilityChats) lampeggerebbe in cronologia fra le due scritture.
    conversations.atomically {
      conversations.complete(turn.assistantId, answer, emptyList())
      conversations.addFailedRun(conversationId, turn.assistantId, startedAt, finished, outcome, null, traces, quick = quick)
      conversations.touch(conversationId, finished, null)
    }
    // Lo scambio entra anche nella memoria della conversazione: "e allungalo di 5 minuti" deve
    // sapere di quale timer si parla. Solo se quella in memoria e' la storia di questo ramo:
    // altrimenti la prossima domanda la ricostruisce dal disco, dove lo scambio c'e' gia'.
    val provider = selectedProvider ?: providers.ordered(ProviderFactory.Kind.CHAT).firstOrNull()?.provider?.id ?: ProviderId.GROQ
    val cached = memoryConversations[conversationId]
    if (cached != null && cached.leafId == turn.historyLeafId) {
      val next = copyConversation(cached.conversation, registryHolder.catalog.value.registry)
      next.exchanges += Exchange(request.question, answer, emptyList(), provider, finished)
      releaseOldAttachments(next)
      memoryConversations.replace(conversationId, cached, CachedConversation(
        leafId = turn.assistantId,
        conversation = next,
        policy = cached.policy,
        // Una risposta scritta qui (comando rapido, kill switch) non e' un turno verificato per il dopo-turno (C7).
        lastTurnSafe = false,
      ))
    }
    live.value = AssistantState.Done(
      question = request.question, answer = answer, chips = emptyList(), provider = provider, mode = request.mode,
      usage = null, toolsUsed = toolsUsed, durationMillis = finished - startedAt,
    )
    return ExecutionResult(conversationId, request.question, answer, null, cancelled = false)
  }

  /** I provider nell'ordine dell'utente, o quello scelto per questa domanda (rigenera con...). */
  /** Also used by composers before clearing drafts; a chosen helper may perform image interpretation. */
  suspend fun preflight(request: AssistantRequest) = runtime.preflight(request)

  private suspend fun orderedProviders(
    request: AssistantRequest,
    settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
    attachments: List<ContentPart>,
  ): List<ReadyProvider> = chosenProviders(request, settings, attachments).map { (ready, built) ->
    freeOnly.wrap(ready, built = built)
  }

  private suspend fun chosenProviders(
    request: AssistantRequest,
    settings: dev.antigravity.fluidengine.ai.keys.AiSettings,
    attachments: List<ContentPart>,
  ): List<Pair<ReadyProvider, dev.antigravity.fluidengine.ai.keys.AiSettings>> {
    request.modelPolicy?.let { policy ->
      val plain = settings.copy(openRouterFallbacks = emptyList())
      val chosen = providers.build(policy.identity.provider, plain) ?: throw AssistantFailure(FailureKind.NO_KEYS, null)
      return listOf(chosen.pinTo(policy.identity) to plain)
    }
    val override = request.override
    if (override != null) {
      // Una scelta esplicita ("rigenera con...") vince su tutto: l'ha fatta l'utente adesso.
      val chosen = providers.build(override.provider, settings)
      if (chosen != null) {
        val ready = chosen.copy(chatModel = override.chatModel ?: chosen.chatModel, deepModel = override.chatModel ?: chosen.chatModel, classifierModel = override.chatModel ?: chosen.chatModel)
        return listOf(ready to settings)
      }
    }
    return preferReader(providers.ordered(ProviderFactory.Kind.CHAT), attachments).map { it to settings }
  }

  /**
   * Chi sa leggere l'allegato passa davanti.
   *
   * L'orchestratore sa gia' salire dal modello di chat a quello profondo **dello stesso servizio**
   * quando l'allegato lo regge solo il secondo, ma non guarda gli altri servizi. Cosi' uno
   * screenshot mandato con Groq davanti finiva in "non riesco a leggere l'immagine con il modello
   * che sto usando" anche con una chiave Gemini verificata due righe piu' sotto.
   *
   * Sposta un solo servizio, e solo se il primo non regge davvero niente: l'ordine e' una scelta
   * dell'utente, e va rispettata in tutti i casi in cui puo' essere onorata.
   */
  private fun preferReader(ordered: List<ReadyProvider>, attachments: List<ContentPart>): List<ReadyProvider> {
    if (attachments.isEmpty() || ordered.size < 2) return ordered
    fun reads(p: ReadyProvider): Boolean {
      val chat = p.capabilities(p.model(ModelTier.CHAT))
      val deep = p.capabilities(p.model(ModelTier.DEEP))
      return attachments.all { chat.accepts(it) || deep.accepts(it) }
    }
    if (reads(ordered.first())) return ordered
    val index = ordered.indexOfFirst { reads(it) }
    if (index <= 0) return ordered
    return listOf(ordered[index]) + ordered.filterIndexed { i, _ -> i != index }
  }

  private fun config(surface: Surface): AiOrchestratorConfig = when (surface) {
    // Una card sopra un'altra app vive un minuto e mezzo e si legge in tre righe; la chat, con il
    // service dietro, quattro minuti e tutto lo spazio che serve.
    // Le domande delle app non passano da qui (AssistExecutor): se mai arrivassero, i numeri corti della sessione.
    Surface.SESSION, Surface.ASSIST -> AiOrchestratorConfig(maxRounds = 8, maxOpens = 4, toolTimeoutMillis = 90_000L, totalBudgetMillis = 90_000L, finalReserveMillis = 15_000L, toolTextChars = 4_000, maxOutputTokens = 1_200)
    // 4000 token di risposta, non 2000: una spiegazione lunga o un file di codice tagliato a meta'
    // non e' una risposta piu' concisa, e' una risposta rotta.
    Surface.APP -> AiOrchestratorConfig(maxRounds = 12, maxMoreTools = 4, maxOpens = 6, toolTimeoutMillis = 90_000L, totalBudgetMillis = 240_000L, finalReserveMillis = 40_000L, toolTextChars = 4_000, maxOutputTokens = 4_000)
  }

  /**
   * La conversazione in memoria riletta dal disco: gli scambi del cammino sopra [questionId] (con
   * [questionId] nullo, tutto il cammino attivo) e i gruppi aperti.
   */
  private suspend fun rebuild(
    conversationId: Long,
    questionId: Long?,
    now: Long,
    registry: ToolRegistry<PampaiToolContext>,
    locked: Boolean = false,
  ): Conversation {
    val conversation = Conversation(conversationId, now)
    // F12.pampai.2a: tutto il ramo (niente piu' tetto di 8 scambi), coi messaggi com'erano partiti e il loro sigillo, e il
    // riassunto piu' avanzato legato a questo cammino. Da bloccato solo domanda/risposta, senza file ne' riassunti.
    val branch = conversations.branch(conversationId, questionId, locked = locked)
    conversation.exchanges += branch.exchanges
    conversation.summary = branch.summary
    val stored = conversations.conversation(conversationId)
    stored?.loadedGroups?.mapNotNull { registry.group(it) }?.let { groups ->
      conversation.touch(groups)
      groups.forEach { group -> group.resolvedCategory?.let { conversation.loadedCategories += it } }
    }
    // Gli strumenti caricati dalla ricerca: quelli che il catalogo di adesso ha ancora.
    stored?.loadedTools?.filter { registry.find(it) != null }?.let { conversation.loadedTools += it }
    return conversation
  }

  /**
   * B1/NB-04/NB-07 · Copia superficiale dei contenitori di una `Conversation` in cache, filtrata sul catalogo corrente:
   * la copia viva in `memoryConversations` non viene mai mutata durante un turno ne' durante `estimateContext`, e gli
   * strumenti/gruppi di un'app scollegata a caldo spariscono subito.
   */
  private fun copyConversation(source: Conversation, registry: ToolRegistry<PampaiToolContext>): Conversation =
    Conversation(source.id, source.startedAtMillis).apply {
      exchanges += source.exchanges
      lastToolRound = source.lastToolRound
      lastGroups = source.lastGroups.filterTo(LinkedHashSet()) { it in registry.groups }
      // N2-1: conserva anche i built-in (`apri_categoria`, `cerca_strumenti`, ...) per mantenere stabile il prefisso degli schemi.
      lastToolNames = source.lastToolNames.filter { it in ToolRegistry.BUILT_IN || registry.find(it) != null }
      val validGroups = source.loadedGroups.filter { it in registry.groups }
      loadedGroups += validGroups
      val validCategories = (registry.categories + registry.deferredCategories).toSet()
      loadedCategories += source.loadedCategories.filter { it in validCategories }
      loadedTools += source.loadedTools.filter { registry.find(it) != null }
      summary = source.summary
      lastActivityMillis = source.lastActivityMillis
      provider = source.provider
    }

  /** NB-10 · Toglie i byte binari degli allegati dagli scambi non ultimi nella copia in cache RAM (come fa Room). */
  private fun releaseOldAttachments(conversation: Conversation) {
    if (conversation.exchanges.size <= 1) return
    for (index in 0 until conversation.exchanges.lastIndex) {
      val ex = conversation.exchanges[index]
      val hasBinaryMessages = ex.messages.any { m -> m is Message.User && m.parts.any { !it.isText } }
      if (ex.attachments.isEmpty() && !hasBinaryMessages) continue
      val cleanedMessages = if (!hasBinaryMessages) ex.messages else ex.messages.map { message ->
        if (message !is Message.User || message.parts.all { it.isText }) message else Message.User(
          message.parts.map { part ->
            if (part.isText) part else ContentPart.Text(
              dev.antigravity.fluidengine.ai.orchestrator.AiPrompts.attachmentEarlier("it", if (ex.fence != null) null else part.displayName),
            )
          },
        )
      }
      conversation.exchanges[index] = ex.copy(attachments = emptyList(), messages = cleanedMessages)
    }
  }

  /** F12.pampai.2a · I gruppi con cui parte il primo giro: decisi in locale ([preselected]) o suggeriti ([routerHint]). */
  private class InitialGroups(val preselected: Set<AiToolGroup>?, val routerHint: Set<AiToolGroup>)

  /**
   * F12.pampai.2a · Il pre-router e il plugin davanti al router:
   * - verdetto sicuro: i suoi gruppi (con l'app nominata) e quelli del plugin, senza router;
   * - verdetto incerto con [skipRouter]: l'orchestratore aprirebbe tutti i gruppi suggeriti, quindi niente suggerimenti (i
   *   quattro gruppi in gara del pre-router no): il precaricamento BM25 carica solo gli strumenti pertinenti;
   * - verdetto incerto col router di casa: i gruppi del pre-router come suggerimento, solo quelli di casa.
   * L'app nominata ("chiedi a ClasseViva...") e il plugin si aprono sempre subito.
   */
  private fun initialGroups(
    pre: PreRouter.Verdict,
    preGroups: Set<AiToolGroup>,
    pluginGroups: List<AiToolGroup>,
    skipRouter: Boolean,
    registry: ToolRegistry<PampaiToolContext>,
  ): InitialGroups {
    val named = pre.named.filterTo(LinkedHashSet()) { it in registry.groups }
    val fixed = (named + pluginGroups).filterTo(LinkedHashSet()) { it in registry.groups }
    return when {
      pre.confident && preGroups.isNotEmpty() -> InitialGroups(LinkedHashSet(preGroups.filter { it in registry.groups }) + fixed, emptySet())
      skipRouter -> InitialGroups(fixed.takeIf { it.isNotEmpty() }, pluginGroups.filterTo(LinkedHashSet()) { it in registry.groups })
      else -> InitialGroups(fixed.takeIf { it.isNotEmpty() }, (preGroups + pluginGroups).filterTo(LinkedHashSet()) { it in registry.homeGroups })
    }
  }

  /**
   * F12.pampai.6c (C7) · Il gruppo del web (`cerca_web`, `leggi_pagina`) da montare subito quando la domanda porta la
   * pillola «Cerca sul web»; vuoto senza pillola (la ricerca resta automatica, come prima) o se il registro della domanda
   * non lo ha (un modello senza strumenti).
   */
  internal fun forcedWebGroups(force: Boolean, registry: ToolRegistry<PampaiToolContext>): List<AiToolGroup> =
    if (force && PampaiGroup.WEB in registry.groups) listOf(PampaiGroup.WEB) else emptyList()

  /** F12.pampai.2a · La categoria del plugin, fra quelle di casa o delle altre app (differite). */
  private fun pluginCategoryOf(registry: ToolRegistry<PampaiToolContext>, id: String) =
    (registry.categories + registry.deferredCategories).firstOrNull { it.id == id }

  /**
   * F12.pampai.2a (PA-09, D4 = B, C3) · Toglie il blocco dei ricordi dagli scambi nati in questo turno (dopo [base]): la
   * domanda torna nella storia col suo contesto (ora, schermo, allegati), ma senza ricordi. Deterministico
   * ([PromptBuilder.stripMemoryFromTurnContext]).
   */
  private fun stripTurnMemory(conversation: Conversation, base: Int, rawTurnContext: String, strippedTurnContext: String) {
    if (base < 0) return
    for (index in base until conversation.exchanges.size) {
      val exchange = conversation.exchanges[index]
      val clean = PromptBuilder.stripMemory(exchange.messages, rawTurnContext, strippedTurnContext, language = "it")
      if (clean != exchange.messages) conversation.exchanges[index] = exchange.copy(messages = clean)
    }
  }

  /** F12.pampai.2a · Un turno che non si salva non lascia ne' il suo scambio ne' un riassunto non persistito in memoria (NB-A). */
  private fun dropUncommitted(
    conversation: Conversation,
    base: Int,
    previousSummary: dev.antigravity.fluidengine.ai.orchestrator.HistorySummary?,
  ) {
    if (base < 0) return
    while (conversation.exchanges.size > base) conversation.exchanges.removeAt(conversation.exchanges.lastIndex)
    conversation.summary = previousSummary
  }

  /**
   * Un titolo di poche parole dal modello del router: costa nulla ed e' il pattern delle chat vere.
   *
   * Prova i servizi in ordine invece di fermarsi al primo. Su un piano gratuito il primo e' spesso
   * proprio quello che ha appena esaurito i token del minuto, e un titolo mancato lascia in
   * cronologia la domanda troncata a meta' parola.
   */
  private fun launchTitle(id: Long, policy: ModelPolicy?, question: String, answer: String, candidates: List<ReadyProvider>) {
    val job = runtime.scope.launch(start = CoroutineStart.LAZY) {
      try {
        if (conversations.conversation(id)?.autoTitled == false) {
          budgets.foreground(policy, "title") { autoTitle(id, question, answer, candidates) }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Log.w(TAG, "Salvataggio del titolo automatico non riuscito")
      }
    }
    if (titles.putIfAbsent(id, job) == null) {
      job.invokeOnCompletion { titles.remove(id, job) }
      job.start()
    } else job.cancel()
  }

  private suspend fun autoTitle(conversationId: Long, question: String, answer: String, candidates: List<ReadyProvider>) {
    for (ready in candidates) {
      val title = runCatching {
        ready.provider.complete(
          ChatRequest(
            model = ready.model(ModelTier.ROUTER),
            messages = listOf(
              Message.System("Scrivi un titolo di 3-6 parole, in italiano, senza punteggiatura finale e senza virgolette, per questa conversazione. Rispondi solo con il titolo."),
              Message.User((if (question.isBlank()) "" else "Domanda: ${question.take(400)}\n") + "Risposta: ${answer.take(600)}"),
            ),
            reasoning = ReasoningLevel.NONE,
            maxOutputTokens = 24,
            temperature = 0.2,
          ),
        ).message.text?.trim()?.trim('"', '«', '»', '.')?.takeIf { it.isNotBlank() && it.length <= 80 }
      }.onFailure {
        if (it is dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied && it.reason == "COOLDOWN") {
          currentCoroutineContext().ensureActive()
        } else if (it is CancellationException) throw it
        Log.w(TAG, "Richiesta del titolo automatico non riuscita")
      }.getOrNull()
      if (title != null) {
        conversations.rename(conversationId, title, auto = true)
        return
      }
    }
  }

  private fun nowLabel(zone: ZoneId): String {
    val now = ZonedDateTime.now(zone)
    return "${Dates.label(now.toLocalDate())}, ${Dates.longDay(now.dayOfWeek)} ${now.dayOfMonth} ${now.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.ITALIAN)} ${now.year}, ore ${now.format(DateTimeFormatter.ofPattern("HH:mm"))}, fuso ${zone.id}"
  }

  /**
   * L'anello della chat per una conversazione: con allegati in attesa, la stima della prossima domanda con quegli
   * allegati; altrimenti il conto salvato con l'ultima risposta del ramo mostrato (vero, se il servizio l'ha dato),
   * finche' il modello della conversazione e' quello; altrimenti la stima della prossima domanda.
   */
  suspend fun contextFor(conversationId: Long?, pending: List<PendingAttachment> = emptyList()): ContextEstimate? {
    if (conversationId != null && pending.isEmpty()) lastReading(conversationId)?.let { return it }
    return estimateContext(conversationId, pending.map { it.toPart() })
  }

  private suspend fun lastReading(conversationId: Long): ContextEstimate? {
    val leaf = conversations.activeLeaf(conversationId) ?: return null
    val run = conversations.runFor(conversationId, leaf) ?: return null
    // Le righe salvate prima di questa versione hanno la stima sbagliata di allora: meglio rifarla.
    val measured = run.contextMeasured ?: return null
    val tokens = run.contextTokens ?: return null
    val policy = runtime.modelSelection.state.value.selected(conversationId)
    if (policy != null && (policy.identity.provider != run.provider || policy.identity.model != (run.chatModel ?: run.deepModel))) return null
    return ContextEstimate(tokens, run.contextWindow, measured, run.contextModel)
  }

  /**
   * La stima della prossima domanda, senza far partire niente: col modello scelto per la conversazione (quello che il
   * menu del modello mostra e che la domanda usera'), la sua storia con gli allegati che si rimandano, gli strumenti
   * come li offre l'orchestratore e gli [attachments] in attesa nel composer.
   *
   * F12.pampai.2a (P-09): e' l'anteprima dell'engine (`AiOrchestrator.previewRequest`) sull'`AskInput` vero, con lo stesso
   * prompt di sistema, lo stesso contesto in coda, la stessa storia (in memoria o riletta), gli stessi gruppi e `skipRouter`:
   * la bozza, il primo invio e il completamento contano la stessa cosa. Dietro un router la finestra resta da dire.
   */
  suspend fun estimateContext(conversationId: Long?, attachments: List<ContentPart> = emptyList()): ContextEstimate? {
    val settings = settingsStore.current()
    val policy = runtime.modelSelection.state.value.selected(conversationId)
    val ready = policy?.let { chosen -> providers.build(chosen.identity.provider, settings.copy(openRouterFallbacks = emptyList()))?.pinTo(chosen.identity) }
      ?: preferReader(providers.ordered(ProviderFactory.Kind.CHAT), attachments).firstOrNull() ?: return null
    val catalog = registryHolder.catalog.value
    val registry = catalog.registry
    val now = System.currentTimeMillis()
    // La storia del ramo mostrato: quella in memoria se finisce li', altrimenti riletta (senza
    // metterla in memoria: e' una stima, la domanda vera decide da se'). Si lavora su una copia, mai sul riferimento vivo.
    val cached = conversationId?.let { memoryConversations[it] }
    val conversation = when {
      conversationId == null -> Conversation(-1L, now)
      cached != null && cached.leafId == conversations.activeLeaf(conversationId) -> copyConversation(cached.conversation, registry)
      else -> rebuild(conversationId, null, now, registry)
    }
    val stored = conversationId?.let { conversations.conversation(it) }
    val pluginCategory = stored?.plugin?.let { id -> pluginCategoryOf(registry, id) }
    val pluginGroups = pluginCategory?.let { category ->
      registry.topGroupsOf(category).let { top -> top.filter { it.loadsWithCategory }.ifEmpty { top.take(3) } }
    }.orEmpty()
    val requestRegistry = if (ready.catalogue?.chat(ready.chatModel)?.supportsTools == false) ToolRegistry<PampaiToolContext>(emptyList(), emptyList()) else registry
    val zone = ZoneId.systemDefault()
    val followUpsEnabled = followUpsBefore(Surface.APP, AskMode.TEXT)
    val promptContext = PromptContext(
      nowLabel = nowLabel(zone),
      language = "it",
      memoryBlock = memory.prompt("").text,
      connectedApps = catalog.summary,
      surface = Surface.APP,
      mode = AskMode.TEXT,
      actionsEnabled = settings.actionsEnabled,
      loadedCategories = (conversation.loadedCategories.map { it.id } + listOfNotNull(pluginCategory?.id)).distinct(),
      maxSteps = config(Surface.APP).maxRounds,
      screenNote = null,
      attachmentsNote = attachments.takeIf { it.isNotEmpty() }?.let { list -> "l'utente ha allegato " + list.joinToString(", ") { it.displayName ?: "testo" } },
      conversationTitle = stored?.title?.takeIf { stored.autoTitled },
      pluginLabel = pluginCategory?.label,
      temporary = stored?.temporary == true,
      reachableApps = catalog.reachableApps,
      loadedTools = conversation.loadedTools.toList(),
      // F12.pampai.6b3 (tappa 8, § 3.3, § 3.5): lo stesso valore della domanda vera, cosi' l'anello conta la stessa riga.
      followUps = followUpsEnabled,
      // F12.pampai.20a: la stessa personalita' e la stessa riga dello strumento della domanda vera, per la stessa stima.
      soulBlock = personality.currentSoulForPrompt(),
      personalityTool = stored?.temporary != true,
      settingsTool = stored?.temporary != true,
    )
    val pre = PreRouter(catalog.preRules).decide("", settings.actionsEnabled, attachments.isNotEmpty())
    val skipRouter = requestRegistry.searchable
    val groups = initialGroups(pre, pre.groups, pluginGroups, skipRouter, requestRegistry)
    val toolContext = PampaiToolContext(
      app = context, zone = zone, locale = Locale.getDefault(), now = System::currentTimeMillis,
      surface = Surface.APP, mode = AskMode.TEXT, actionsEnabled = settings.actionsEnabled,
      gate = gate, memory = memory, conversations = conversations, settings = pampaiSettings, http = http,
      provider = ready, deepCapabilities = ready.capabilities(ready.model(ModelTier.DEEP)),
      conversationId = conversationId ?: -1L,
      permissions = permissions, reminders = reminders, fluidify = fluidify, usage = usage, aiSettings = settingsStore,
      variant = variant,
    )
    val input = AskInput(
      question = "",
      mode = AskMode.TEXT,
      language = "it",
      settings = settings,
      providers = listOf(ready),
      toolContext = toolContext,
      systemPrompt = PromptBuilder.buildSystem(promptContext),
      conversation = conversation,
      actionsEnabled = settings.actionsEnabled,
      preselectedGroups = groups.preselected,
      routerHint = groups.routerHint,
      deepRequested = pre.deep,
      chipFilter = { chip -> AriaChips.accepts(chip) },
      attachmentFallback = { part -> this.attachments.fallbackText(part) },
      attachments = attachments,
      strictToolExecution = true,
      skipRouter = skipRouter,
      turnContext = PromptBuilder.buildTurnContext(promptContext),
      followUps = if (followUpsEnabled) FollowUpPolicy.COUNT else 0,
    ).also { observeAskInput?.invoke(it) }
    val orchestrator = AiOrchestrator(requestRegistry, catalog.router, diagnostics, config = config(Surface.APP))
    // PDF e foto si pesano leggendone l'intestazione, e un ripiego di testo puo' leggere il file: fuori dal thread principale.
    val preview = withContext(Dispatchers.IO) { orchestrator.previewRequest(input) }
    return ContextMeter.fromPreview(preview, ready)
  }

  /**
   * D4 = B (C9): chiude la conversazione in memoria (cambio chat, chiusura della sessione): la sessione dei ricordi si
   * chiude e la sua generazione cresce, cosi' un turno ancora in streaming non la riapre.
   */
  fun closeConversation(conversationId: Long) {
    closeSession(conversationId)
  }

  /**
   * Dimentica la conversazione in memoria: dopo una cancellazione, o una modifica che ne cambia la storia. Ferma anche
   * i dopo-turno ancora in corso per i suoi messaggi (C8).
   */
  fun forget(conversationId: Long) {
    titles.remove(conversationId)?.cancel()
    turnContexts.update { it - conversationId }
    runtime.forgetConversation(conversationId)
    closeSession(conversationId)
    afterTurnRuns.remove(conversationId)?.forEach { it.job.cancel() }
    runtime.modelSelection.forget(conversationId)
  }

  /**
   * C8: ferma i dopo-turno della conversazione [conversationId] il cui messaggio non e' piu' sul ramo attivo (cambio di
   * versione, modifica, rigenerazione, messaggio cancellato). Da chiamare dopo aver cambiato la foglia attiva.
   */
  suspend fun invalidateAfterTurn(conversationId: Long) {
    val runs = afterTurnRuns[conversationId]?.toList().orEmpty()
    for (run in runs) {
      if (!conversations.isOnActivePath(conversationId, run.messageId)) run.job.cancel()
    }
  }

  /** Per le prove (C11, Opus P10): aspetta tutti i dopo-turno partiti finora, invece di un'attesa a tempo. */
  internal suspend fun awaitAfterTurn() {
    afterTurnRuns.values.flatMap { it.toList() }.forEach { it.job.join() }
  }

  private fun deviceLocked(): Boolean =
    runCatching { context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true }.getOrDefault(true)

  /**
   * Il dopo-turno della memoria per [messageId] (C8): tracciato per conversazione, si ferma con [forget] o
   * [invalidateAfterTurn]; il cancello dell'estrattore ricontrolla prima dell'invio (telefono bloccato, C11) e a risposta
   * arrivata (messaggio ancora sul ramo attivo). Da li' in poi la scrittura nella memoria, il registro degli avvisi e le
   * card sul messaggio non si interrompono a meta'.
   */
  private fun launchAfterTurn(conversationId: Long, messageId: Long, memoryTurn: AiMemoryTurn, preferred: ReadyProvider?, zone: ZoneId) {
    val job = runtime.scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
      val outer = currentCoroutineContext().job
      val gate = object : MemoryExtractorGate {
        override suspend fun beforeDispatch() {
          if (!outer.isActive || deviceLocked() || !conversations.isOnActivePath(conversationId, messageId)) {
            throw CancellationException("AFTER_TURN_INVALIDATED")
          }
        }

        override suspend fun afterReply() {
          if (!outer.isActive || !conversations.isOnActivePath(conversationId, messageId)) {
            throw CancellationException("AFTER_TURN_INVALIDATED")
          }
        }

        override suspend fun <T> dispatch(block: suspend () -> T): T = withContext(outer) { block() }
      }
      try {
        val target = extractorFactory.create(preferred, zone = zone, gate = gate) ?: return@launch
        withContext(NonCancellable) {
          val after = budgets.foreground(target.policy, "memory-extract") {
            memory.afterTurn(memoryTurn, target.extractor)
          }
          if (after.notices.isNotEmpty()) {
            // R9: registra l'outbox subito dopo il commit del book (senza query prima), poi consegna sul ramo attivo o annulla.
            deliverNotices(conversationId, messageId, after.notices, outerActive = outer.isActive)
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        // L'estrattore non fallisce mai la risposta e non scrive mai testo di memoria nei log.
      }
    }
    val run = AfterTurnRun(messageId, job)
    afterTurnRuns.computeIfAbsent(conversationId) { ConcurrentHashMap.newKeySet() }.add(run)
    job.invokeOnCompletion { afterTurnRuns[conversationId]?.remove(run) }
    job.start()
  }

  /** R9: annulla subito nel book gli avvisi di un dopo-turno il cui messaggio/ramo non e' piu' attivo. Torna vero solo se la cassaforte era pronta e tutti gli annullamenti sono riusciti. */
  private suspend fun rollbackAfterTurnNotices(notices: List<AiMemoryNotice>): Boolean {
    if (!memory.bookReady()) return false
    var allOk = true
    for (notice in notices) {
      val ok = try {
        when {
          notice.asking -> memory.answer(notice.id, accept = false).result != dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult.OutcomeNotAllowed
          notice.canUndo -> {
            memory.undo(notice.id)
            memory.bookReady()
          }
          else -> true
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        false
      }
      if (!ok) allOk = false
    }
    return allOk
  }

  private suspend fun rollbackPersistedNotices(notices: List<PersistedMemoryNotice>): Boolean {
    if (!memory.bookReady()) return false
    var allOk = true
    for (persisted in notices) {
      val ok = try {
        val notice = persisted.toNotice()
        when {
          notice.asking -> memory.answer(persisted.id, accept = false).result != dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult.OutcomeNotAllowed
          notice.canUndo -> {
            memory.undo(persisted.id)
            memory.bookReady()
          }
          else -> true
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        false
      }
      if (!ok) allOk = false
    }
    return allOk
  }

  /** C8/R9: gli avvisi entrano subito nell'outbox (se fallisce, annulla nel book), poi sul messaggio se sul ramo attivo; se no annulla e pulisce l'outbox solo a rollback riuscito. */
  private suspend fun deliverNotices(
    conversationId: Long,
    messageId: Long,
    rawNotices: List<AiMemoryNotice>,
    outerActive: Boolean = true,
  ) {
    val persisted = rawNotices.map { PersistedMemoryNotice.from(it) }
    try {
      memory.recordOutbox(messageId, persisted)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      rollbackAfterTurnNotices(rawNotices)
      return
    }
    val written = outerActive && conversations.appendMemoryNoticesIfOnActivePath(conversationId, messageId, persisted)
    if (written || rollbackAfterTurnNotices(rawNotices)) {
      memory.clearOutbox(messageId)
    }
  }

  /**
   * C8/R9: gli avvisi rimasti a meta' da un processo morto fra la cassaforte e il messaggio arrivano alle loro card
   * anche all'apertura della chat (senza dover inviare una nuova domanda), solo se il messaggio e' ancora sul ramo
   * attivo; altrimenti annulla nel book e pulisce l'outbox solo a rollback riuscito.
   * Marca completato solo a consegna riuscita, cosi' un errore transitorio consente il ritentativo.
   */
  suspend fun replayOutboxOnce() {
    if (outboxReplayed.get()) return
    outboxReplayMutex.withLock {
      if (outboxReplayed.get()) return
      try {
        var allSettled = true
        for (entry in memory.pendingOutbox()) {
          val written = conversations.appendMemoryNoticesIfOnActivePath(entry.messageId, entry.notices)
          if (written || rollbackPersistedNotices(entry.notices)) {
            memory.clearOutbox(entry.messageId)
          } else {
            allSettled = false
          }
        }
        if (allSettled) outboxReplayed.set(true)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        // Errore transitorio: lascia outboxReplayed = false per ritentare al prossimo giro.
      }
    }
  }

  /** Un ricordo con una fonte (prove, un'app, la ricerca): una revoca lo toglie anche a chat aperta (C3). */
  private fun isSourced(memory: AiMemory): Boolean = !MemoryRepository.isPersonal(memory)

  /**
   * C3/R4: il provider con un controllo prima di ogni invio: i ricordi con una fonte che sono nel prompt devono esserci
   * ancora nella memoria **e** avere tutti i loro grant ancora abilitati in `aria_grants`.
   */
  private fun memoryFenced(ready: ReadyProvider, sourced: List<AiMemory>): ReadyProvider {
    suspend fun check() {
      if (!memory.verifySourcedLive(sourced)) throw dev.pampa.pampai.core.assistant.research.TurnPrivacyInvalidated()
    }
    val original = ready.provider
    fun fencedRequest(request: ChatRequest) = request.copy(beforeDispatch = { wire ->
      check()
      request.beforeDispatch(wire)
    })
    return ready.copy(provider = object : ChatProvider by original {
      override suspend fun complete(request: ChatRequest): ChatTurn {
        check()
        return original.complete(fencedRequest(request))
      }

      override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
        check()
        original.stream(fencedRequest(request)).collect { emit(it) }
      }
    })
  }

  private class SessionMemoryResult(
    val text: String,
    /** I ricordi davvero nel blocco del prompt di questo turno. */
    val memories: List<AiMemory>,
    /** D4 = B: la sessione dopo questo turno. */
    val shown: Map<String, AiMemory>,
  )

  /**
   * Costruisce il blocco ricordi rispettando D4 = B **stretto** (C3, Opus M1):
   * - conversazione nuova o riaperta: ricordi freschi dal book;
   * - conversazione aperta: in piu' restano solo i ricordi **gia' entrati in un prompt** di questa conversazione, nella
   *   copia di adesso se ci sono ancora, oppure se l'utente li ha dimenticati a mano uno per uno ed erano personali.
   *   Una fonte revocata, un'app revocata, un'esclusione o «Dimentica tutto» li tolgono subito.
   */
  private suspend fun resolveSessionMemory(
    session: SessionMemories?,
    question: String,
    zone: ZoneId,
    now: Long,
  ): SessionMemoryResult {
    val fresh = memory.prompt(question)
    if (session == null || session.shown.isEmpty()) {
      return SessionMemoryResult(fresh.text, fresh.memories, fresh.memories.associateBy { it.id })
    }
    val live = memory.listAiMemories().associateBy { it.id }
    val forgottenByHand = memory.manuallyForgottenIds()
    val merged = LinkedHashMap<String, AiMemory>()
    fresh.memories.forEach { merged[it.id] = it }
    val kept = LinkedHashMap<String, AiMemory>()
    for (seen in session.shown.values) {
      val current = live[seen.id] ?: seen.takeIf { it.id in forgottenByHand && MemoryRepository.isPersonal(it) } ?: continue
      if (current.expired(now) || AiMemoryPolicy.looksSecret(current.text)) continue
      if (isSourced(current) && !memory.verifySourcedLive(listOf(current))) continue
      kept[current.id] = current
      merged.putIfAbsent(current.id, current)
    }
    val prompt = if (merged.size == fresh.memories.size) fresh else AiMemoryPrompt.build(merged.values.toList(), AiMemoryPromptBudget(), "it", zone)
    val nextShown = LinkedHashMap(kept).apply { prompt.memories.forEach { put(it.id, it) } }
    return SessionMemoryResult(prompt.text, prompt.memories, nextShown)
  }

  /**
   * Lasciare una chat temporanea la fa sparire: da disco e dalla memoria di questo processo.
   *
   * Le due cose insieme, e in un posto solo, perche' dimenticare l'una senza l'altra e' un buco:
   * SQLite puo' riassegnare l'id appena liberato, e gli scambi rimasti in memoria su quell'id
   * finirebbero nel prompt della prossima conversazione.
   *
   * F12.pampai.6b2-bis (§ 6.6) · Tranne [keep], la copia temporanea appena nata con «Nuova chat da qui» che si sta aprendo; e
   * si dimenticano solo gli id davvero cancellati.
   */
  suspend fun dropTemporary(keep: Long? = null) {
    runCatching { conversations.deleteTemporary(keep) }.getOrDefault(emptyList()).forEach { forget(it) }
  }
}

/** Cosa dire al modello dello schermo sotto la sessione: quale app, cosa c'e' a disposizione, se l'utente l'ha allegato. */
private fun AssistantEngine.screenNoteOf(snapshot: ScreenContextStore.Snapshot?, request: AssistantRequest, appLabel: (String?) -> String?): String? {
  if (request.surface != Surface.SESSION || snapshot == null || !snapshot.available) return null
  val app = appLabel(snapshot.foregroundPackage) ?: snapshot.foregroundPackage
  val attached = request.attachments.any { it.name.startsWith("schermo") }
  return buildString {
    append(if (app != null) "l'utente stava usando $app" else "l'app sotto non e' nota")
    append("; ")
    append(
      when {
        snapshot.lockscreen -> "il telefono e' bloccato: niente lettura dello schermo"
        attached -> "l'utente ha allegato lo schermo (o una porzione) a questo messaggio: guardalo, non serve schermo_guarda"
        snapshot.assistExpected && snapshot.screenshotExpected -> "il testo e lo screenshot dello schermo sono disponibili con i tool schermo_leggi / schermo_guarda (categoria schermo), solo se la domanda riguarda lo schermo"
        snapshot.assistExpected -> "il testo dello schermo e' disponibile con schermo_leggi (categoria schermo), solo se la domanda riguarda lo schermo"
        else -> "lo schermo non e' leggibile (impostazioni dell'assistente)"
      },
    )
  }
}

private val SEGUE_MARKER = Regex("""\[\[\s*segue\s*:[^\]]*]]""", RegexOption.IGNORE_CASE)
private val SEGUE_TRAILING_SPACES = Regex("[ \\t]+\\n")
private val SEGUE_EXTRA_NEWLINES = Regex("\\n{3,}")

/**
 * F12.pampai.6b3 (tappa 8, § 3.5, P-46) · Toglie sempre eventuali `[[segue:…]]` fuori dal codice da [text], lasciando intatti
 * blocchi recintati e spezzoni in linea, e normalizza spazi finali / al piu' due a capo fuori dal codice (come `AriaChips`).
 */
internal fun stripFollowUpMarkers(text: String): String {
  if (!text.contains("[[")) return text
  var removed = false
  val stripped = dev.pampa.pampai.core.assistant.chat.MarkdownCode.mapProse(text) { prose ->
    if (!SEGUE_MARKER.containsMatchIn(prose)) prose
    else {
      removed = true
      prose.replace(SEGUE_MARKER, "")
        .replace(SEGUE_TRAILING_SPACES, "\n")
        .replace(SEGUE_EXTRA_NEWLINES, "\n\n")
    }
  }
  if (!removed) return text
  return dev.pampa.pampai.core.assistant.chat.MarkdownCode.mapProse(stripped) { it.replace(SEGUE_EXTRA_NEWLINES, "\n\n") }.trim()
}

/**
 * F12.pampai.6b3 (tappa 8, § 3.5, P-46) · Funzione dedicata eseguita subito prima di `commitTurn`, su
 * ogni superficie (anche voce, overlay, allegati, bloccato, interruttore spento):
 * 1. toglie sempre eventuali `segue` da `result.chips` (senza mai promuoverli a suggerimenti);
 * 2. toglie sempre eventuali `[[segue:…]]` fuori dal codice dal testo della risposta;
 * 3. calcola `kept` da `result.followUps` solo se [FollowUpPolicy.afterTurn] lo consente.
 */
internal fun followUpsApart(
  result: dev.antigravity.fluidengine.ai.orchestrator.AskResult,
  before: Boolean,
  facts: FollowUpPolicy.TurnFacts,
  question: String,
  appNames: Collection<String>,
): dev.antigravity.fluidengine.ai.orchestrator.AskResult {
  val chips = result.chips.filterNot { it.id == FollowUpPolicy.FOLLOW_UP_ID }
  val answer = stripFollowUpMarkers(result.answer)
  val kept = if (FollowUpPolicy.afterTurn(before, facts)) {
    FollowUpPolicy.clean(result.followUps, question, appNames)
  } else {
    emptyList()
  }
  return result.copy(answer = answer, chips = chips, followUps = kept)
}
