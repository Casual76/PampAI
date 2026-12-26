package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.speech.Transcriber
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.service.AssistantForegroundService
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.voice.AriaSpeaker
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import dev.pampa.pampai.core.assistant.voice.SttState
import dev.pampa.pampai.core.assistant.voice.VoiceConfirmation
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Con quale servizio e modello rispondere, quando l'utente lo sceglie per una singola domanda
 * (rigenera con...). [deepModel] e' il profondo per quella domanda, se scelto: null = quello delle
 * impostazioni. Una scelta esplicita fissa anche il servizio: nessuna riserva per quella domanda.
 */
data class ProviderOverride(val provider: ProviderId, val chatModel: String?, val deepModel: String? = null)

/** Una domanda da far partire: in quale conversazione (null = nuova), cosa, come e' arrivata, con cosa. */
data class AssistantRequest(
  val conversationId: Long?,
  val question: String,
  val mode: AskMode,
  val attachments: List<PendingAttachment> = emptyList(),
  val surface: Surface = Surface.APP,
  val override: ProviderOverride? = null,
  /**
   * Dove si attacca nell'albero dei messaggi: in fondo al ramo mostrato ([Anchor.Continue]), come
   * versione nuova di una domanda ([Anchor.Edit], "modifica e rinvia") o di una risposta
   * ([Anchor.Regenerate]). Con "rigenera" la domanda (testo e allegati) e' quella salvata.
   */
  val anchor: Anchor = Anchor.Continue,
  /** Il plugin scelto nel composer (id di categoria): si salva sulla conversazione e guida il primo giro. */
  val plugin: String? = null,
  /** "Pensa piu' a fondo": livello profondo e ragionamento alto per questa domanda. */
  val deep: Boolean = false,
  /**
   * Chat temporanea: vale solo quando la conversazione nasce adesso ([conversationId] nullo), ed e'
   * la riga su disco a portarsela dietro per tutte le domande dopo.
   */
  val temporary: Boolean = false,
  /**
   * La domanda e' stata fatta dal telefono bloccato. Deciso quando la si fa, non quando parte:
   * la sessione che si chiude azzera lo stato dello schermo, e una domanda partita un attimo dopo
   * avrebbe avuto tutti gli strumenti e la memoria.
   */
  val locked: Boolean = false,
  val modelPolicy: ModelPolicy? = null,
  val research: dev.pampa.pampai.core.assistant.research.ResearchTask? = null,
  val retryResearch: Boolean = false,
  val profileQuery: dev.pampa.pampai.core.assistant.research.ProfileQuery? = null,
  /** PA-21 / D9 = A: domanda arrivata da un'altra app (spegne memoria nel prompt e dopo-turno). */
  val fromExternalApp: Boolean = false,
  /** Provenienza della conversazione se nasce adesso ("app", "session", "share"). */
  val source: String = "app",
  /** Conferma esplicita dell'utente per una domanda arrivata da «Condividi»: se falso, niente dopo-turno. */
  val shareConfirmed: Boolean = false,
  /**
   * F12.pampai.6b2 (§ 5.2) · La variante di «Rigenera ▾» ([AnswerRewrite]), solo con [Anchor.Regenerate]: una riga nel
   * contesto in coda e la risposta di prima riletta da Room. Modello, livello e `strictToolExecution` restano quelli di
   * «Rigenera».
   */
  val rewrite: AnswerRewrite? = null,
  /**
   * F12.pampai.6c (C7) · La pillola «Cerca sul web» del campo: la ricerca resta automatica, la pillola la obbliga. Una riga
   * nel contesto in coda ([dev.pampa.pampai.core.assistant.prompt.PromptBuilder.buildTurnContext], mai nel prompt di
   * sistema) e il gruppo del web (`cerca_web`, `leggi_pagina`) gia' montato nel primo giro.
   */
  val forceWebSearch: Boolean = false,
  /**
   * Quello che ha scritto o detto la persona. [question] è tutto il messaggio, col testo di un'altra app citato sotto. Chi
   * decide «l'ha chiesto la persona» legge solo queste parole. Se non si sa distinguere, sono vuote: vale tutto come testo di
   * altri.
   */
  val words: String = if (source == "share") "" else question,
) {
  /** Vero se il messaggio porta anche parole che la persona non ha scritto. */
  val quotes: Boolean get() = words != question
}

/** Cosa e' successo a un ascolto che non ha prodotto una domanda: la barra decide cosa fare. */
sealed interface VoiceEvent {
  /** Nessuno ha parlato entro i primi secondi: la barra passa al testo senza dire niente. */
  data object InitialSilence : VoiceEvent

  /** Si e' parlato ma non e' uscito testo: la card lo dice e si chiude. */
  data object HeardNothing : VoiceEvent
}

/** Il runtime è unico. Ogni turno possiede stato, generazione, conferma e lavoro cancellabile. */
@Singleton
class AssistantRuntime @Inject constructor(
  @ApplicationContext private val context: Context,
  private val settingsStore: AiSettingsStore,
  val modelSelection: ModelSelection,
  private val keyStore: AiKeyStore,
  private val gate: PampaiConfirmationGate,
  private val conversations: ConversationsRepository,
  private val stt: DualSttEngine,
  private val speaker: AriaSpeaker,
  private val usage: UsageRepository,
  private val budgets: RuntimeBudgetCoordinator,
  private val notifications: AssistantNotifications,
  voiceConfirmation: VoiceConfirmation,
) {

  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  private val stateFlow = MutableStateFlow<AssistantState>(AssistantState.Idle)
  val state: StateFlow<AssistantState> = stateFlow

  /** Il livello del microfono viaggia per conto suo: cinquanta volte al secondo, e lo leggono solo l'alone e la barra. */
  val micLevel: StateFlow<MicLevel> = stt.micLevel

  /** Lo stato fine dell'ascolto (parziali, parlato, silenzio iniziale): per la barra visualizzatore. */
  val sttState: StateFlow<SttState> = stt.state

  /** Le parole riconosciute mentre si parla (parziali del sistema), prima della trascrizione finale. */
  val partialTranscript: StateFlow<String?> = stt.state
    .map { (it as? SttState.Listening)?.partial ?: (it as? SttState.Transcribing)?.partial }
    .stateIn(scope, SharingStarted.Eagerly, null)

  private val voiceEventsFlow = MutableSharedFlow<VoiceEvent>(extraBufferCapacity = 4)
  val voiceEvents: SharedFlow<VoiceEvent> = voiceEventsFlow

  /** Vero mentre Aria sta leggendo: il tasto per zittirla. */
  val speaking: StateFlow<Boolean> = speaker.speaking

  /** F12.pampai.6b2, giro 1 di correzioni (D-1) · I segni della voce ([AriaSpeaker.signs]): cresce finche' la voce e' viva. */
  val voiceSigns: StateFlow<Long> get() = speaker.signs

  private val activeConversation = MutableStateFlow<Long?>(null)

  /** La conversazione della chat dell'app. */
  val activeConversationId: StateFlow<Long?> = activeConversation

  /**
   * La conversazione dell'overlay di sistema, separata da quella dell'app.
   *
   * Erano la stessa: aprire Aria sopra un'altra app faceva `selectConversation(null)` e, tornando
   * nell'app, la chat che si stava leggendo era sparita dietro una pagina vuota.
   */
  private val sessionConversation = MutableStateFlow<Long?>(null)
  val sessionConversationId: StateFlow<Long?> = sessionConversation

  /** Superficie dell'ultimo ascolto, per indirizzare gli eventi del microfono. */
  private val liveOwnerFlow = MutableStateFlow(LiveOwner(Surface.APP, null))
  val liveOwner: StateFlow<LiveOwner> = liveOwnerFlow

  /** Lo stato e la coda della chat selezionata cambiano insieme, anche alla nascita dell'id Room. */
  private val liveTrackFlow = MutableStateFlow(LiveTrack(null, null, LiveOwner(Surface.APP, null)))
  val liveTrack: StateFlow<LiveTrack> = liveTrackFlow

  private val pendingFlow = MutableStateFlow<PendingConfirmation?>(null)
  val pendingConfirmation: StateFlow<PendingConfirmation?> = pendingFlow
  private val sessionPending = MutableStateFlow<PendingConfirmation?>(null)
  val sessionConfirmation: StateFlow<PendingConfirmation?> = sessionPending

  /** Modalità della domanda nella chat selezionata. */
  private val lastModeFlow = MutableStateFlow(AskMode.TEXT)
  val lastMode: StateFlow<AskMode> = lastModeFlow

  /** Accesa = interruttore attivo e almeno una chiave verificata: la condizione per far partire qualsiasi cosa. */
  val enabled: Flow<Boolean> = combine(settingsStore.settings, keyStore.anyVerified) { s, anyKey -> s.enabled && anyKey }

  val settings: Flow<AiSettings> = settingsStore.settings

  private val apps = OnScreen()
  private val chats = OnScreen()
  private val pages = OnScreen()

  /** Vero mentre almeno un'Activity dell'app e' davanti: decide se la risposta va anche in notifica. */
  val appInForeground: Boolean get() = apps.any

  /** Vero mentre almeno una pagina della chat e' davanti. */
  val chatVisible: Boolean get() = chats.any

  /** L'Activity [owner] e' partita o si e' fermata ([OnScreen]). */
  fun appShown(owner: Any, visible: Boolean) = notifications.appVisible(apps.set(owner, visible))

  /** La pagina della chat [owner] e' comparsa o se n'e' andata ([OnScreen]). */
  fun chatShown(owner: Any, visible: Boolean) {
    chats.set(owner, visible)
  }

  /** La pagina della chat [owner] nasce o finisce, anche se non è davanti. Torna se ne resta un'altra. */
  fun pageAlive(owner: Any, alive: Boolean): Boolean = pages.set(owner, alive)

  /** Generazione, stato, coda, lavoro corrente e ascolto cambiano insieme, sotto questo lucchetto. */
  private val lock = Any()
  // Una notifica rimasta dopo la morte del processo non deve selezionare la prossima bozza.
  private var newKey = -kotlin.random.Random.nextLong(3L, Long.MAX_VALUE / 2)
  // Con la bolla se ne va anche la notifica che la annunciava.
  private val turns = TurnQueue { notifications.cancelResult(it) }
  private var sequence = 0L
  private var appKey = --newKey
  private var sessionKey = -2L
  private var appEpoch = 0L
  private var sessionEpoch = 0L
  private var voiceKey = 0L
  private var voiceSurface = Surface.APP
  private var voiceState: AssistantState = AssistantState.Idle
  private val sessionFlow = MutableStateFlow<AssistantState>(AssistantState.Idle)
  private val sessionTrackFlow = MutableStateFlow(SessionTrack(sessionKey, null, AssistantState.Idle))
  val sessionTrack: StateFlow<SessionTrack> = sessionTrackFlow
  private val popupModel = MutableStateFlow<ModelPolicy?>(null)
  val sessionAttempt: StateFlow<ModelPolicy?> = popupModel
  val sessionState: StateFlow<AssistantState> = sessionFlow
  private val spokenState = MutableStateFlow<AssistantState>(AssistantState.Idle)
  private val spokenConfirmation = MutableStateFlow<PendingConfirmation?>(null)
  // La disdetta della conferma vocale è asincrona. Attendere anche il rilascio del microfono.
  private val microphone = Mutex()
  private var spokenToken = -1L
  private var spokenKey = 0L
  private val activeCount = MutableStateFlow(0)
  val runningCount: StateFlow<Int> = activeCount
  /** Una risposta di chat (non del solo pop-up) è in corso: uscendo adesso un avviso servirebbe. */
  val chatAnswering: Boolean get() = synchronized(lock) { turns.answering(appKey) }

  /** Aria sta lavorando in questa chat, o una sua domanda aspetta: cambiarle ramo la staccherebbe da dove è stata fatta. */
  fun workingOn(conversationId: Long): Boolean = synchronized(lock) { conversationId in turns.keys }

  /** Le notifiche possono essersi appena accese: quella di avanzamento, che Android aveva nascosto, si rimanda. */
  fun alertsTurnedOn() {
    activeCount.value.takeIf { it > 0 }?.let(notifications::updateProgress)
  }

  val replies = ReplyInbox(scope) { appInForeground }

  private fun key(surface: Surface) = if (surface == Surface.SESSION) sessionKey else appKey
  private fun bump(surface: Surface) {
    if (surface == Surface.SESSION) sessionEpoch++ else appEpoch++
  }

  private fun refresh() {
    val app = appKey.takeIf { it > 0 }
    val session = sessionKey.takeIf { it > 0 }
    val turn = turns.visible(appKey)
    val speakingHere = voiceKey == appKey && voiceSurface == Surface.APP && voiceState != AssistantState.Idle
    val current = if (speakingHere) voiceState else turn?.shown ?: AssistantState.Idle
    val owner = LiveOwner(if (speakingHere) Surface.APP else turn?.request?.surface ?: Surface.APP, app)
    val popup = turns.visible(sessionKey)
    val sessionVoice = voiceKey == sessionKey && voiceSurface == Surface.SESSION && voiceState != AssistantState.Idle
    val sessionLive = if (sessionVoice) voiceState else popup?.shown ?: AssistantState.Idle
    activeCount.value = turns.count
    modelSelection.activeAttempt.value = turn?.request?.modelPolicy.takeIf { current.isBusy }
    lastModeFlow.value = if (speakingHere) AskMode.VOICE else turn?.request?.mode ?: AskMode.TEXT
    liveTrackFlow.value = LiveTrack(app, session, owner, current, turns.pending(appKey),
      turn?.takeIf { it.waited }?.token, turn?.token, appKey, turns.newChats(), turns.unsent(appKey), turn?.originalKey, turns.outsideRoom,
      blocksAutoRetry = turn?.blocksAutoRetry == true)
    // Dopo la traccia: chi vede l'id nuovo deve poter già sapere di quale pagina è.
    activeConversation.value = app
    sessionConversation.value = session
    stateFlow.value = current
    popupModel.value = popup?.request?.modelPolicy.takeIf { sessionLive.isBusy }
    sessionTrackFlow.value = SessionTrack(sessionKey, if (sessionVoice) voiceToken else popup?.token, sessionLive)
    sessionFlow.value = sessionLive
    pendingFlow.value = (current as? AssistantState.AwaitingConfirmation)?.confirmation
    sessionPending.value = (sessionLive as? AssistantState.AwaitingConfirmation)?.confirmation
  }

  private fun listen(surface: Surface, id: Long?): Long {
    // Sospendi l'ultimo turno ancora al lavoro. Una lettura già conclusa non deve ripartire.
    if (turns.active(spokenToken)?.state?.isBusy != true) spokenToken = -1L
    spokenConfirmation.value = null
    spokenState.value = AssistantState.Listening(0L)
    bump(surface)
    if (id != null) {
      if (surface == Surface.SESSION) sessionKey = id else appKey = id
    }
    voiceSurface = surface
    voiceKey = key(surface)
    voiceState = AssistantState.Listening(0L)
    voiceRedirect = null
    voiceToken = ++sequence
    liveOwnerFlow.value = LiveOwner(surface, id)
    refresh()
    return voiceToken
  }

  private fun endListening(state: AssistantState = AssistantState.Idle) {
    voiceState = state
    voiceToken = -1L
    val previous = turns.visible(spokenKey)?.takeIf { it.token == spokenToken && !it.stopped }
    spokenState.value = previous?.state ?: AssistantState.Idle
    spokenConfirmation.value = previous?.spokenConfirmation
  }

  private fun finishDictation(token: Long) = synchronized(lock) {
    if (token != voiceToken) return
    spokenToken = -1L
    spokenKey = 0L
    endListening()
    refresh()
  }

  @Volatile private var voiceJob: Job? = null
  private var voiceToken = -1L
  private var voiceRedirect: DictationRedirect? = null

  private class DictationRedirect(
    val token: Long,
    val onResult: (String) -> Unit,
    val onNoSpeech: () -> Unit,
    val onFailure: (AssistantFailure) -> Unit,
    val onCancelled: () -> Unit,
  )

  private val startupCleanup: Job

  init {
    // Manutenzione: senza, consumi e tracce crescevano per sempre.
    scope.launch {
      val now = System.currentTimeMillis()
      runCatching { conversations.compact(now) }
      runCatching { usage.prune(now) }
    }
    // Una chat temporanea non sopravvive al processo. Di solito la cancella chi la lascia (il
    // ChatViewModel), ma un'app uccisa dal sistema mentre la chat era aperta non passa di li':
    // qui, prima che qualunque domanda possa partire, il disco torna pulito. Non serve avvisare
    // l'engine: la sua memoria per processo e' ancora vuota.
    startupCleanup = scope.launch {
      runCatching { conversations.failStale().forEach { modelSelection.forget(it) } }
        .onFailure { Log.w(TAG, "Pulizia delle chat interrotte non riuscita") }
      runCatching { conversations.deleteTemporary().forEach { modelSelection.forget(it) } }
    }
    voiceConfirmation.attach(scope, spokenConfirmation, microphone) { id, yes ->
      synchronized(lock) {
        if (spokenConfirmation.value?.id == id) resolveConfirmation(id, yes)
      }
    }
    // La lettura ad alta voce: frase per frase mentre la risposta scorre, per le domande a voce.
    scope.launch {
      var reading = false
      combine(spokenState, settingsStore.settings) { s, cfg -> s to cfg.speakReplies }.collect { (current, speakReplies) ->
        synchronized(lock) {
          // Un evento già in consegna non deve riavviare una lettura appena interrotta.
          if (current !== spokenState.value) return@collect
          when (current) {
            is AssistantState.Answering -> if (speakReplies) {
              if (!reading) {
                speaker.restart()
                reading = true
              }
              speaker.speakNewSentences(current.partial, final = false)
            }
            is AssistantState.Done -> {
              if (speakReplies) {
                if (!reading) speaker.restart()
                speaker.speakNewSentences(current.answer, final = true)
              }
              reading = false
            }
            is AssistantState.Failed, is AssistantState.Cancelled, is AssistantState.Listening, AssistantState.Idle -> {
              if (reading) speaker.stop()
              reading = false
            }
            else -> Unit
          }
        }
      }
    }
  }

  val isBusy: Boolean get() = stateFlow.value.isBusy || liveTrackFlow.value.queued.isNotEmpty()

  /** Image preflight runs before either composer consumes its draft, and again before DB writes. */
  suspend fun preflight(request: AssistantRequest) {
    startupCleanup.join()
    checkDraftOwnership()
    try { budgets.foreground(request.modelPolicy, "preflight") { preflightAssistantRequest(request, conversations, modelSelection) } }
    catch (e: dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied) { throw RuntimeBudgetRefusal(e.reason, e) }
    catch (e: dev.antigravity.fluidengine.ai.provider.ProviderObserverFailure) { throw RuntimeBudgetRefusal("OBSERVER_STORAGE_FAILURE", e) }
  }

  fun submit(request: AssistantRequest) { enqueue(request) }

  val requestGeneration: Long get() = synchronized(lock) { appEpoch }
  val sessionGeneration: Long get() = synchronized(lock) { sessionEpoch }
  val sessionBusy: Boolean get() = synchronized(lock) {
    turns.reservedBusy || sessionFlow.value.isBusy || voiceState.isBusy
  }

  fun submitIfCurrent(request: AssistantRequest, expectedGeneration: Long, replaceBusy: Boolean = true): Boolean =
    synchronized(lock) {
      val session = request.surface == Surface.SESSION
      if (expectedGeneration != (if (session) sessionEpoch else appEpoch)) return false
      if (!replaceBusy && session && sessionBusy) return false
      enqueue(request)
    }

  private fun enqueue(request: AssistantRequest, expected: Long? = null, takeAttachments: (() -> Boolean)? = null): Boolean {
    val text = request.question.trim()
    if (text.isEmpty() && request.attachments.isEmpty()) return false
    val question = text.ifEmpty { "Guarda l'allegato." }
    // Un messaggio tutto della persona resta tale anche ripulito.
    val words = if (request.quotes) request.words.trim() else question
    val turn = synchronized(lock) {
      if (expected != null) {
        if (expected != voiceToken) return false
        // Da qui la domanda a voce resta alla coda, anche come bolla se Android rifiuta il servizio.
        if (key(request.surface) != voiceKey || takeAttachments?.invoke() == false) {
          endListening()
          refresh()
          return false
        }
        voiceState = AssistantState.Idle
        voiceToken = -1L
      }
      val surface = request.surface
      val target = request.conversationId ?: key(surface).takeIf { it < 0 } ?: --newKey
      if (surface == Surface.SESSION) sessionKey = target else appKey = target
      bump(surface)
      val item = QueuedRequest(request.copy(question = question, words = words,
        modelPolicy = request.modelPolicy ?: modelSelection.state.value.selected(request.conversationId)), ++sequence, target)
      val made = TurnQueue.Turn(target, item)
      turns.offer(made)
      if (voiceKey == target && !voiceState.isBusy) voiceState = AssistantState.Idle
      if (request.mode == AskMode.VOICE) {
        spokenToken = item.token
        spokenKey = target
        spokenConfirmation.value = null
        spokenState.value = made.state
        liveOwnerFlow.value = LiveOwner(surface, request.conversationId)
        speaker.stop()
      } else if (target == spokenKey) {
        spokenToken = -1L
        spokenKey = 0L
        spokenConfirmation.value = null
        spokenState.value = AssistantState.Idle
        speaker.stop()
      }
      refresh()
      made
    }
    try {
      ContextCompat.startForegroundService(context, Intent(context, AssistantForegroundService::class.java))
      return true
    } catch (error: Exception) {
      Log.w(TAG, "il service non è partito", error)
      val bubble = synchronized(lock) {
        // Un servizio già in esecuzione può aver raccolto la domanda prima del rifiuto di Android.
        if (turn.taken) return true
        // submit restituisce false: il campo, o la bolla, possiede ancora la domanda. Quella a voce non ha altro posto: resta bolla.
        turns.refuse(turn, owned = expected == null && turn.returnable)
        refresh()
        turn.key.takeIf { turns.stays(turn.request) }
      }
      notifications.showNotStarted(text, sound = request.surface == Surface.APP, chat = bubble)
      return false
    }
  }

  internal fun takePendingRequest(): QueuedRequest? = synchronized(lock) { turns.take() }

  /** Resta con il turno fino alla pubblicazione dell'errore, anche se la persona cambia pagina. */
  internal fun blockAutoRetry(token: Long) = synchronized(lock) {
    turns.active(token)?.blocksAutoRetry = true
  }

  internal fun publish(token: Long, state: AssistantState): Boolean = synchronized(lock) {
    if (token == voiceToken && token >= 0) {
      if (state.isVoice()) voiceState = state else endListening(state)
    } else {
      val turn = turns.active(token) ?: return false
      turn.state = state
      // Non è in Room e non ci arriverà: diventa una bolla, e l'errore non passa dalla risposta di prima.
      if (state is AssistantState.Failed && turn.lost) turns.keep(turn)
      if (token == spokenToken && !voiceState.isVoice()) spokenState.value = state
    }
    refresh()
    true
  }

  internal fun attach(token: Long, job: Job): Boolean = synchronized(lock) {
    val turn = turns.active(token) ?: return false
    if (turn.job != null) return false
    turn.job = job
    true
  }

  internal fun detach(job: Job) {
    synchronized(lock) {
      turns.detach(job)
      refresh()
    }
  }

  /** Se il servizio non è arrivato ad attach, nessun job chiamerà detach per questo posto. */
  internal fun releaseUnattached(token: Long) {
    synchronized(lock) {
      val turn = turns.active(token) ?: return
      if (!turn.taken || turn.job != null) return
      turn.state = AssistantState.Failed(turn.request.question, FailureKind.UNKNOWN, null, null, null)
      turns.finish(turn)
      refresh()
      if (turns.failedKey(token) != null) scope.launch {
        deliverResult(turn.queued, ExecutionResult(-1, turn.request.question, null, FailureKind.UNKNOWN, false))
      }
    }
  }

  /**
   * La domanda è in Room, anche se intanto è stata fermata: un errore si legge nella sua risposta, e non torna nel campo. Da lì
   * non se ne va più da sola, quindi non può essere anche una bolla.
   */
  internal fun questionSaved(token: Long) {
    synchronized(lock) {
      turns.open(token)?.kept = true
      // Il conto delle domande fuori da Room lo legge la conferma di «Elimina tutto».
      refresh()
    }
  }

  /** Un errore fuori dal turno, prima che la domanda sia in Room. Falso se è già nella chat. */
  internal fun failUnsaved(token: Long): Boolean = synchronized(lock) {
    val turn = turns.active(token)?.takeUnless { it.kept } ?: return false
    publish(token, AssistantState.Failed(turn.request.question, FailureKind.UNKNOWN, null, null, null))
  }

  fun resolveChat(key: Long): Long? = synchronized(lock) { turns.resolve(key) }

  /** Cresce a ogni chat aperta o cominciata, anche se è già quella: chi sta ancora aprendone una sa se la persona ha scelto altro. */
  @Volatile var openings = 0L
    private set

  fun selectConversation(id: Long?) {
    synchronized(lock) {
      openings++
      val target = if (id == null) --newKey else turns.resolve(id) ?: return
      if (target != appKey) {
        if (appKey < 0) turns.leave(appKey)
        appKey = target
        appEpoch++
      }
      chatOpened(target)
      refresh()
    }
  }

  /** La chat è davanti, o non c'è più: niente pallino, e la sua notifica sparisce dalla tendina. */
  fun chatOpened(key: Long) {
    replies.open(key)
    notifications.cancelResult(key)
  }

  fun selectSessionConversation(id: Long?) {
    synchronized(lock) {
      sessionKey = id ?: --newKey
      sessionEpoch++
      refresh()
    }
  }

  /**
   * Comincia la scrittura della domanda in Room: da qui resta nella sua chat. Se «Ferma» o la X sono già arrivate, non si
   * scrive. La riga delle conversazioni da sola non entra in cronologia, serve anche il primo messaggio.
   */
  internal fun preparingConversation(id: Long, token: Long) {
    synchronized(lock) {
      val turn = turns.active(token) ?: throw CancellationException("fermato dall'utente")
      turn.saving = true
      if (turn.newChat) turn.creatingId = id
      refresh()
    }
  }

  internal fun setActiveConversation(id: Long?, surface: Surface, token: Long) {
    synchronized(lock) {
      val old = turns.bind(token, id ?: return) ?: return
      if (spokenKey == old) spokenKey = id
      if (surface == Surface.SESSION && sessionKey == old) sessionKey = id
      if (surface == Surface.APP && appKey == old) appKey = id
      refresh()
    }
  }

  /**
   * La X: toglie dalla chat aperta una domanda in attesa, non partita o appena promossa, e la consegna al campo. Tutto dentro
   * lo stesso lucchetto, così la scrittura in Room non può più cominciare. Null se è già nella chat. Fino a [leftField] la domanda
   * resta legata alla sua chat.
   */
  fun unqueue(token: Long): QueuedRequest? = synchronized(lock) {
    val turn = turns.active(token)
    if (turn != null && turn.key == appKey && turn.returnable && !turn.saving) cancelConversation(appKey, clearQueue = false)
    turns.remove(appKey, token).also { refresh() }
  }

  /** «Riprova»: la stessa domanda, nella stessa chat. Se Android rifiuta il servizio la bolla resta. */
  fun retry(token: Long): Boolean = synchronized(lock) {
    val item = turns.remove(appKey, token) ?: return false
    enqueue(item.request).also { leftField(token, back = !it) }
  }

  /** Una domanda ripresa con la X. Null se il campo l'ha già lasciata, o se la sua chat è stata cancellata. */
  fun takenBack(token: Long): QueuedRequest? = synchronized(lock) { turns.held(token) }

  /** Aggiorna solo la domanda ancora nel campo, conservando anche l'eventuale id assegnato nel frattempo. */
  fun changeHeldAttachment(token: Long, old: PendingAttachment, replacement: PendingAttachment?): QueuedRequest? =
    synchronized(lock) { turns.changeHeldAttachment(token, old, replacement) }

  /** Android ha ricreato l'Activity, e il suo campo ha di nuovo il testo della bolla [token]. */
  fun takeAgain(token: Long): QueuedRequest? = synchronized(lock) { turns.hold(token)?.also { refresh() } }

  /** Il campo lascia la domanda [token]: con [back] torna bolla nella sua chat, se c'è ancora. Altrimenti è partita o è una bozza. */
  fun leftField(token: Long, back: Boolean) = synchronized(lock) {
    turns.release(token, back)
    refresh()
  }

  /** «Elimina» sulla riga «Non inviata» [row] del cassetto: se ne va solo quella domanda. */
  fun deleteUnsent(row: NewChat) = synchronized(lock) {
    turns.drop(row)
    refresh()
  }

  fun cancel() = stop(Surface.APP)
  fun cancelSession() = stop(Surface.SESSION)

  /** Solo il tocco su «Ferma» può fermare una risposta dell'app visibile anche nel pop-up. */
  fun stopSessionTurn(shown: SessionTrack): Boolean = synchronized(lock) {
    val current = sessionTrackFlow.value
    // Basta il turno: una chat nuova cambia chiave appena Room le dà l'id, e il tocco arriva ancora con quella di prima.
    if (shown.token == null || shown.token != current.token || !current.state.isBusy) return false
    if (current.state.isVoice()) cancelListening(Surface.SESSION)
    else {
      bump(Surface.SESSION)
      cancelConversation(sessionKey, clearQueue = false)
    }
    true
  }

  private fun stop(surface: Surface) {
    val target = synchronized(lock) {
      bump(surface)
      key(surface)
    }
    cancelListening(surface)
    synchronized(lock) {
      if (surface == Surface.SESSION && turns.visible(target)?.request?.surface != Surface.SESSION) return
      cancelConversation(target)
    }
  }

  suspend fun cancelBeforeDelete(id: Long) {
    cancelMicrophone(conversationId = id)?.join()
    val job = synchronized(lock) { turns.visible(id)?.job.also { turns.forget(id); cancelConversation(id) } }
    job?.join()
    forgetConversation(id)
  }

  suspend fun cancelAllBeforeDelete() {
    val jobs = synchronized(lock) {
      (listOfNotNull(voiceJob) + turns.keys.mapNotNull { turns.visible(it)?.job }).also { turns.keys.forEach(turns::forget); cancelAll() }
    }
    jobs.forEach { it.join() }
    clearUnsent()
  }

  /** Le domande in coda o non inviate che se ne vanno se Aria cancella la cronologia. */
  internal val unsentInSavedChats: Int get() = synchronized(lock) { turns.outsideRoomInSavedChats }

  /** Le pagine non inviate senza un id di Room hanno una chiave negativa. */
  internal val unsentPageKeys: Set<Long> get() = synchronized(lock) { turns.unsentKeys.filterTo(mutableSetOf()) { it < 0 } }

  internal fun deselectDeleted(chosen: Set<Long>) {
    synchronized(lock) {
      if (appKey in chosen) selectConversation(null)
      if (sessionKey in chosen) selectSessionConversation(null)
    }
  }

  internal fun clearUnsent() = synchronized(lock) {
    turns.unsentKeys.forEach(::chatOpened)
    turns.clearUnsent()
    refresh()
  }

  fun cancelConversation(id: Long) = cancelConversation(id, clearQueue = true)

  private fun cancelConversation(id: Long, clearQueue: Boolean) {
    val job = synchronized(lock) {
      val turn = turns.visible(id)
      val job = turns.stop(id, clearQueue)
      if (turn != null && turn.token == spokenToken) {
        spokenState.value = turn.state
        spokenConfirmation.value = null
      }
      refresh()
      job
    }
    job?.cancel(CancellationException("fermato dall'utente"))
  }

  internal fun forgetConversation(id: Long) {
    synchronized(lock) {
      turns.forget(id)
      chatOpened(id)
      if (voiceKey == id && !voiceState.isBusy) voiceState = AssistantState.Idle
      refresh()
    }
  }

  fun cancelAll() {
    cancelListening()
    synchronized(lock) {
      appEpoch++
      sessionEpoch++
      turns.keys.forEach(::cancelConversation)
    }
  }

  fun reset() = reset(Surface.APP)
  fun reset(surface: Surface) {
    synchronized(lock) {
      val target = key(surface)
      if (voiceKey == target && !voiceState.isBusy) voiceState = AssistantState.Idle
      turns.reset(target)
      refresh()
    }
  }

  /** Il motore usa -1 se non ha salvato il turno. Per gli avvisi serve la chiave della sua pagina. */
  internal suspend fun deliverResult(turn: QueuedRequest, result: ExecutionResult) {
    if (result.cancelled) return
    val addressed = if (result.conversationId <= 0 && result.failure != null && turn.request.isNewHistoryChat) {
      val key = synchronized(lock) { turns.failedKey(turn.token) } ?: return
      result.copy(conversationId = key)
    } else if (result.conversationId <= 0 && result.failure != null && turn.request.conversationId != null) {
      result.copy(conversationId = turn.request.conversationId)
    } else result
    if (notifyResult(turn.request, addressed)) notifications.showResult(addressed, sound = turn.request.surface == Surface.APP)
  }

  internal suspend fun notifyResult(request: AssistantRequest, result: ExecutionResult, inbox: ReplyInbox = replies): Boolean {
    val id = result.conversationId
    if (result.cancelled) return false
    val chat = if (id > 0) conversations.conversation(id) else null
    // Cancellata mentre la domanda era al lavoro: l'avviso aprirebbe una chat che non c'è.
    if (id > 0 && chat == null) return false
    if (request.surface != Surface.APP || (result.answer == null && result.failure == null) || request.temporary) return !appInForeground
    if (chat != null && (chat.temporary ||
        // Una chat di soli comandi non è nel cassetto: senza avviso la sua domanda non inviata non si ritroverebbe.
        (conversations.isUtilityOnly(id) && synchronized(lock) { turns.unsent(id) }.isEmpty()))) return !appInForeground
    return synchronized(lock) {
      if (id <= 0 && turns.unsent(id).none { it.request == request }) return false
      inbox.complete(id, appKey == id && chatVisible, appInForeground, failed = result.failure != null) {
        try {
          notifications.showResult(result)
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          Log.w(TAG, "Notifica della risposta non riuscita")
        }
      }
    }
  }

  private var confirmationId = 0L
  private val answers = mutableMapOf<Long, (Boolean) -> Unit>()

  /** Gli id dei cancelli Fluid sono locali. UI e voce usano lo stesso id univoco di processo. */
  internal suspend fun <T> withTurn(turn: QueuedRequest, block: suspend () -> T): T {
    val local = gate.forTurn()
    return kotlinx.coroutines.withContext(local) {
      val observer = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
        var shown: Long? = null
        try {
          local.gate.current.collect { pending ->
            synchronized(lock) {
              shown?.let(answers::remove)
              val owner = turns.active(turn.token) ?: return@synchronized
              owner.confirmation = pending?.let {
                val id = ++confirmationId
                shown = id
                answers[id] = { yes -> local.gate.resolve(it.id, yes) }
                it.copy(id = id)
              }
              owner.touchOnly = pending != null && local.touchOnly(pending)
              if (turn.token == spokenToken && !voiceState.isVoice()) {
                spokenConfirmation.value = owner.spokenConfirmation
                if (pending != null && owner.touchOnly) scope.launch {
                  speaker.speakNow("${pending.title.trimEnd('?', '.')}? Per dire di sì tocca lo schermo.")
                }
              }
              refresh()
            }
          }
        } finally {
          synchronized(lock) {
            shown?.let(answers::remove)
            if (turn.token == spokenToken) spokenConfirmation.value = null
          }
        }
      }
      try { block() } finally { observer.cancel() }
    }
  }

  fun resolveConfirmation(id: Long, confirmed: Boolean) {
    synchronized(lock) { answers.remove(id) }?.invoke(confirmed)
  }

  /** Zittisce la lettura, senza toccare la domanda. */
  fun stopSpeaking() = speaker.stop()

  /**
   * F12.pampai.6b2 (§ 4.1) · «Leggi ad alta voce» dalla chat: la risposta [markdown] con la voce scelta nelle impostazioni (di
   * serie quella del telefono), senza i blocchi di codice ([PlainText.reading]). Torna quante frasi e quanti blocchi saltati,
   * per il registro `AriaVoce`; [speaking] dice quando parla.
   */
  fun readAloud(markdown: String): dev.pampa.pampai.core.assistant.voice.PlainText.Reading = speaker.readAloud(markdown)

  /** F12.pampai.6b2 (§ 4.2) · La voce cloud e' quella scelta (la sintesi passa dalla rete): la lettura ci mette di piu' a partire. */
  val readsWithCloud: Boolean get() = speaker.usesCloud()

  /**
   * Il tocco sul tasto (o l'invocazione): ascolta con il motore doppio, e fa partire la domanda come
   * se fosse stata scritta. Se nessuno parla nei primi secondi esce [VoiceEvent.InitialSilence] e la
   * barra passa al testo; se si e' parlato senza esito, [VoiceEvent.HeardNothing].
   */
  /**
   * [source]: da dove arriva la bozza (F12.pampai.3, C11). «share» porta la provenienza di «Condividi con Aria» anche
   * sulla domanda a voce, cosi' il dopo-turno non impara da un testo condiviso senza conferma.
   * [takeAttachments] prende le foto dal campo sul filo principale solo con una trascrizione valida e l'ascolto ancora attuale.
   */
  fun startListening(
    conversationId: Long?, surface: Surface = Surface.APP, attachments: List<PendingAttachment> = emptyList(),
    temporary: Boolean = false, locked: Boolean = false, modelPolicy: ModelPolicy? = null, source: String = "app",
    takeAttachments: (() -> Boolean)? = null,
  ) {
    val selectedPolicy = modelPolicy ?: modelSelection.state.value.selected(conversationId)
    var previous: Job? = null
    var token = 0L
    val job = synchronized(lock) {
      if (surface == Surface.SESSION && (turns.reservedBusy || (sessionFlow.value.isBusy && !sessionFlow.value.isVoice()))) return
      previous = voiceJob
      token = listen(surface, conversationId)
      scope.launch(start = CoroutineStart.LAZY) {
        // Un microfono solo: l'ascolto di prima si chiude del tutto (pulizie comprese) prima che
        // questo cominci, cosi' non tocca il motore della voce mentre lavora per quello nuovo.
        previous?.cancelAndJoin()
        try {
          val mirror = launch {
            stt.state.collect { s ->
              when (s) {
                is SttState.Listening -> publish(token, AssistantState.Listening(s.elapsedMillis / 1000 * 1000))
                is SttState.Transcribing -> publish(token, AssistantState.Transcribing)
                else -> Unit
              }
            }
          }
          val result = try {
            microphone.withLock { stt.listen(hint = Transcriber.hint(HINT, emptyList())) }
          } finally {
            mirror.cancel()
          }
          // C-1: se nel frattempo la tastiera ha chiesto di continuare questo ascolto come dettatura nel campo,
          // il risultato va alla bozza e mai come domanda al modello.
          val redirect = synchronized(lock) { voiceRedirect?.takeIf { it.token == token } }
          if (redirect != null) {
            if (result != null && result.text.isNotBlank()) {
              if (isCurrent(token)) {
                redirect.onResult(result.text)
                finishDictation(token)
              }
            } else if (isCurrent(token)) {
              stt.reset()
              redirect.onNoSpeech()
              publish(token, AssistantState.Idle)
            }
          } else {
            when {
              result != null && result.text.isNotBlank() -> {
                val request = AssistantRequest(conversationId, result.text, AskMode.VOICE, attachments, surface,
                  temporary = temporary, locked = locked, modelPolicy = selectedPolicy, source = source, words = result.text)
                if (takeAttachments == null) enqueue(request, expected = token)
                else withContext(Dispatchers.Main.immediate) { enqueue(request, expected = token, takeAttachments = takeAttachments) }
              }
              stt.state.value == SttState.InitialSilence -> if (publish(token, AssistantState.Idle)) {
                stt.reset()
                voiceEventsFlow.tryEmit(VoiceEvent.InitialSilence)
              }
              else -> if (publish(token, AssistantState.HeardNothing)) {
                stt.reset()
                voiceEventsFlow.tryEmit(VoiceEvent.HeardNothing)
              }
            }
          }
        } catch (e: CancellationException) {
          // Chi l'ha fermato ha gia' scritto lo stato (cancel, cancelListening, un ascolto nuovo che
          // aspetta questo): qui resta solo da rimettere a riposo il motore della voce.
          stt.reset()
          synchronized(lock) { voiceRedirect?.takeIf { it.token == token } }?.onCancelled?.invoke()
          throw e
        } catch (e: Throwable) {
          // Un errore qualunque diventa il fallimento giusto (una chiave rifiutata in trascrizione e'
          // `UNAUTHORIZED`, la rete e' `NETWORK`), invece di "sconosciuto": e' la tabella dell'engine,
          // la stessa del failover. Un `AssistantFailure` che c'e' gia' resta com'e'.
          val failure = AssistantFailure.of(e)
          val redirect = synchronized(lock) { voiceRedirect?.takeIf { it.token == token } }
          if (redirect != null) {
            if (isCurrent(token)) {
              stt.reset()
              redirect.onFailure(failure)
              publish(token, AssistantState.Idle)
            }
          } else {
            publish(token, AssistantState.Failed(null, failure.kind, failure.error, failure.retryAfterSec, null))
          }
        }
      }.also { voiceJob = it }
    }
    speaker.stop()
    job.start()
  }

  /**
   * F12.pampai.8a (C-1) · Promuove un ascolto [startListening] gia' aperto su [surface] a dettatura nel campo senza
   * riaprire il microfono: quando la cattura finisce (o fallisce) l'esito va ai richiami di dettatura e **non** diventa
   * una domanda al modello. Torna falso se non c'e' un ascolto attivo su quella superficie.
   */
  fun promoteListeningToDictation(
    surface: Surface = Surface.SESSION,
    onResult: (String) -> Unit,
    onNoSpeech: () -> Unit = {},
    onFailure: (AssistantFailure) -> Unit = {},
    onCancelled: () -> Unit = {},
  ): Boolean = synchronized(lock) {
    val active = voiceJob
    if (active == null || active.isCompleted || voiceToken < 0 || voiceState !is AssistantState.Listening || voiceSurface != surface) {
      return false
    }
    voiceRedirect = DictationRedirect(voiceToken, onResult, onNoSpeech, onFailure, onCancelled)
    true
  }

  /**
   * F12.pampai.8a · La dettatura nel campo (P-80, «modo Aria»): lo **stesso microfono** di [startListening] (stesso
   * [lock], stessa generazione, stesso `voiceJob`, stesso [DualSttEngine]), ma il testo va a [onResult] e **non** diventa
   * una domanda per il modello. Cosi' la Fluid Keyboard (`dev.pampa.voice=1`) e il tasto del campo comandano un ascolto
   * solo, e Perla, campo e tastiera leggono lo stesso [state].
   *
   * - Un turno del modello in corso non si sostituisce in silenzio: torna falso e chi chiama risponde «occupato». Un
   *   ascolto in corso invece si chiude (pulizie comprese) prima che questo cominci, come in [startListening]: chi vuole
   *   continuare lo stesso ascolto controlla lo stato prima di chiamare.
   * - [incognito] (la tastiera lo dice, o il campo chiede `IME_FLAG_NO_PERSONALIZED_LEARNING`) e [locked]: niente
   *   suggerimento del vocabolario alla trascrizione (`hint = null`). La dettatura non scrive mai in cronologia ne' in
   *   memoria.
   * - Tutti i richiami ([onResult], [onNoSpeech], [onFailure]) girano **prima** di pubblicare `Idle`, protetti dal token:
   *   nessuna nuova sessione puo' intrufolarsi nel mezzo (C-2). Su cancellazione esterna gira [onCancelled] (B-1).
   *
   * @return falso se Aria sta lavorando a una domanda: niente microfono aperto.
   */
  fun startDictation(
    surface: Surface = Surface.SESSION,
    locked: Boolean = false,
    incognito: Boolean = false,
    onResult: (String) -> Unit,
    onNoSpeech: () -> Unit = {},
    onFailure: (AssistantFailure) -> Unit = {},
    onCancelled: () -> Unit = {},
  ): Boolean {
    var previous: Job? = null
    var token = 0L
    val job = synchronized(lock) {
      if (surface == Surface.SESSION && (turns.reservedBusy || (sessionFlow.value.isBusy && !sessionFlow.value.isVoice()))) return false
      previous = voiceJob
      token = listen(surface, key(surface).takeIf { it > 0 })
      scope.launch(start = CoroutineStart.LAZY) {
        previous?.cancelAndJoin()
        try {
          val mirror = launch {
            stt.state.collect { s ->
              when (s) {
                is SttState.Listening -> publish(token, AssistantState.Listening(s.elapsedMillis / 1000 * 1000))
                is SttState.Transcribing -> publish(token, AssistantState.Transcribing)
                else -> Unit
              }
            }
          }
          val result = try {
            // In incognito (e a telefono bloccato) nessun suggerimento alla trascrizione: niente vocabolario.
            microphone.withLock { stt.listen(hint = if (incognito || locked) null else Transcriber.hint(HINT, emptyList())) }
          } finally {
            mirror.cancel()
          }
          if (result != null && result.text.isNotBlank()) {
            if (isCurrent(token)) {
              onResult(result.text)
              finishDictation(token)
            }
          } else if (isCurrent(token)) {
            stt.reset()
            onNoSpeech()
            publish(token, AssistantState.Idle)
          }
        } catch (e: CancellationException) {
          stt.reset()
          onCancelled()
          throw e
        } catch (e: Throwable) {
          val failure = AssistantFailure.of(e)
          if (isCurrent(token)) {
            stt.reset()
            onFailure(failure)
            publish(token, AssistantState.Idle)
          }
        }
      }.also { voiceJob = it }
    }
    speaker.stop()
    job.start()
    return true
  }

  private fun isCurrent(token: Long): Boolean = synchronized(lock) { token == voiceToken }

  private fun AssistantState.isVoice(): Boolean = this is AssistantState.Listening || this == AssistantState.Transcribing

  /** Il secondo tocco mentre ascolta: si chiude la cattura e si trascrive quello che c'e'. */
  fun stopListening() = stt.stopNow()

  /**
   * Il tocco sulla barra (o l'overlay che si chiude): si smette di ascoltare senza dire niente, e
   * torna il campo di testo. Solo l'ascolto di adesso, e solo se non e' gia' diventato una domanda:
   * chiudere l'overlay dopo una domanda a voce non tocca niente. Prima restava acceso un "zitto"
   * che, al primo ascolto fermato dopo, faceva sparire lo stato "fermata".
   */
  fun cancelListening(surface: Surface? = null) {
    cancelMicrophone(surface)
  }

  /** Le parole dal vivo sono già nel campo: la dettatura è riuscita, e la risposta letta prima resta zitta. */
  fun takeDictation(surface: Surface) {
    cancelMicrophone(surface, taken = true)
  }

  private fun cancelMicrophone(surface: Surface? = null, conversationId: Long? = null, taken: Boolean = false): Job? {
    val job = synchronized(lock) {
      val current = voiceJob ?: return null
      if (surface != null && surface != voiceSurface) return null
      if (conversationId != null && conversationId != voiceKey) return null
      if (voiceToken < 0 || current.isCompleted) return null
      if (taken) {
        spokenToken = -1L
        spokenKey = 0L
      }
      endListening()
      bump(voiceSurface)
      refresh()
      current
    }
    job.cancel()
    stt.stopNow()
    return job
  }

  private companion object {
    const val TAG = "AssistantRuntime"
    const val HINT = "Domande a un assistente per il telefono e le app Pampa: meteo, autobus, registro scolastico, musica, sveglie, promemoria."
  }
}

/** Chi possiede lo stato vivo del runtime: la superficie della domanda e la sua conversazione. */
data class LiveOwner(val surface: Surface, val conversationId: Long?)

/** Lo stato disegnato nel pop-up e il turno a cui appartiene, anche prima dell'id di Room. */
data class SessionTrack(val key: Long, val token: Long?, val state: AssistantState)

/**
 * Un'istantanea coerente di chi segue cosa: la conversazione della chat dell'app, quella
 * dell'overlay, e il padrone dello stato vivo. Scritta in un colpo solo ([AssistantRuntime.liveTrack]).
 */
data class LiveTrack(
  val app: Long?,
  val session: Long?,
  val owner: LiveOwner,
  val live: AssistantState? = null,
  val queued: List<QueuedRequest> = emptyList(),
  val queuedStart: Long? = null,
  val token: Long? = null,
  val pageKey: Long? = app,
  val newChats: List<NewChat> = emptyList(),
  /** Le domande non partite di questa pagina, in ordine: restano qui finché la persona non decide. */
  val unsent: List<QueuedRequest> = emptyList(),
  /** La chiave che la pagina aveva quando la sua domanda è partita. Una chat nuova la cambia con l'id di Room. */
  val bornAs: Long? = null,
  /** Le domande di qualunque chat che non sono ancora in Room: «Elimina tutto» porta via anche queste. */
  val outsideRoom: Int = 0,
  /** In questo turno e' partito uno strumento che puo' modificare dati. */
  val blocksAutoRetry: Boolean = false,
) {
  val page get() = PageId(pageKey, bornAs)
}

/** Che cosa dice la conferma di «Elimina tutto» delle [count] domande che non sono in una chat salvata. [alone]: non se ne va altro. */
fun unsentLoss(count: Int, alone: Boolean = false): String {
  val also = if (alone) "" else "anche "
  return when (count) {
    0 -> ""
    1 -> "Se ne va ${also}1 domanda in coda o non inviata. "
    else -> "Se ne vanno $also$count domande in coda o non inviate. "
  }
}

/** Una pagina della chat. [isSame] la riconosce anche mentre la chat nuova passa dalla sua chiave all'id di Room. */
data class PageId(val key: Long?, val bornAs: Long?) {
  fun isSame(other: PageId): Boolean = key == other.key || bornAs != null && (bornAs == other.bornAs || bornAs == other.key) ||
    key != null && key == other.bornAs
}

/** Exact shared image admission and preparation; read-only until the caller consumes its draft. */
suspend fun preflightAssistantRequest(
  request: AssistantRequest,
  conversations: ConversationsRepository,
  modelSelection: ModelSelection,
) {
    checkDraftOwnership()
    // N2-2: da bloccato non rileggere mai gli allegati della storia sbloccata durante il preflight.
    val replay = request.conversationId?.takeUnless { request.locked }?.let { conversations.replayContext(it, request.anchor, request.attachments) }
    checkDraftOwnership()
    val parts = (replay?.second ?: request.attachments).map { it.toPart() } + replay?.first.orEmpty().flatMap { it.attachments }
    check(modelSelection.accepts(request.modelPolicy, parts.any { it is dev.antigravity.fluidengine.ai.provider.ContentPart.Image })) { "Scegli un modello con immagini verificate o un supporto visivo esplicito. La bozza è conservata." }
    request.modelPolicy?.takeIf { it.helper != null }?.let { modelSelection.interpretImages(parts, it, request.conversationId) }
  }
