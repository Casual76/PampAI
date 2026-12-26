package dev.pampa.pampai.feature.assistant.session

import android.graphics.Rect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.imelink.FluidVoiceError
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.bridge.ConnectedApp
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.personality.PersonalityUndoResult
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.settings.SettingUndoResult
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.SessionTrack
import dev.pampa.pampai.core.assistant.runtime.VoiceEvent
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.voice.LiveDictationFormatter
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch

/**
 * Lo stato dell'overlay di sistema, senza ViewModel (nella sessione non c'e' un'Activity a
 * fornirlo): la conversazione della sessione, gli allegati in attesa (lo schermo, un ritaglio), la
 * barra in testo o in voce, la selezione in corso. Una sessione riaperta entro due minuti continua
 * la stessa conversazione; oltre, ne apre una nuova, come fa Gemini.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionController(
  private val runtime: AssistantRuntime,
  private val conversations: ConversationsRepository,
  private val screen: ScreenContextStore,
  private val scope: CoroutineScope,
  /** PA-04: il permesso del microfono. L'overlay non lo puo' chiedere (non c'e' un'Activity): senza, la voce non parte. */
  private val microphoneGranted: () -> Boolean = { true },
  /**
   * F12.pampai.3 (C9): la sessione ha lasciato la conversazione [Long] (riapertura oltre i due minuti, telefono
   * bloccato, cambio di conversazione). Chi la collega chiude lo snapshot della memoria D4 = B di quella chat
   * (`AssistantEngine.closeConversation`), come fa la chat dell'app quando se ne apre un'altra.
   */
  private val onSessionClosed: (Long) -> Unit = {},
  /**
   * F12.pampai.8a · Le app Pampa collegate (`RemoteCatalogs.state`), per le bolle dei suggerimenti sopra il campo. Chi
   * non le passa (le prove di prima) ha un elenco vuoto: il pop-up funziona uguale.
   */
  val connectedApps: StateFlow<List<ConnectedApp>> = MutableStateFlow(emptyList()),
  /** F12.pampai.20a (B1) · La cassaforte della personalità, per «Annulla» dalla card nel pop-up. Null nelle prove che non la toccano. */
  private val personality: PersonalityStore? = null,
  /** F12.pampai.20b · I cambi di impostazione fatti da Aria, per «Annulla» e «Chiudi» dalla card nel pop-up. Null nelle prove. */
  private val settingChanges: SettingChangeExecutor? = null,
) {

  private val voicePreparation = dev.pampa.pampai.feature.assistant.chat.VoicePreparation(scope)
  val preparingVoice = voicePreparation.preparing
  val draft = MutableStateFlow("")
  private var textRevision = 0L
  @Volatile private var draftGeneration = 0L
  /** C-2: serializza bozza, token ed esito della dettatura fra `Dispatchers.Default` (STT) e il filo principale. */
  private val dictationLock = Any()
  private var dictationToken = 0L
  private var dictationIncognito = false
  /** B-4: gancio sincrono dell'overlay per mandare `idle` alla tastiera prima di `host.pause()` / `unbindField`. */
  internal var onHiding: (() -> Unit)? = null

  /** Anche riscrivere le stesse parole crea una bozza nuova. Nascondere il pop-up invece la conserva. */
  internal fun editDraft(text: String) {
    synchronized(dictationLock) {
      if (text == draft.value) return
      textRevision++
      draft.value = text
    }
  }

  fun handoff(id: Long?): String {
    voicePreparation.cancel()
    val policy = modelSelection.state.value.selected(id)
    val value = synchronized(dictationLock) {
      draftGeneration++
      val text = draft.value
      val revision = textRevision
      val files = attachmentsFlow.value
      // Il token può sopravvivere alla sessione. Gli bastano i byte copiati da DraftHandoffs.
      val source = WeakReference(this)
      val originals = WeakReference(files)
      DraftHandoff(id, text, files, policy) {
        source.get()?.finishHandoff(revision, text, originals.get())
      }
    }
    return DraftHandoffs.put(value)
  }

  private fun finishHandoff(revision: Long, text: String, files: List<PendingAttachment>?) {
    synchronized(dictationLock) {
      if (revision == textRevision) draft.compareAndSet(text, "")
      if (files != null) attachmentsFlow.compareAndSet(files, emptyList())
    }
  }

  val modelSelection get() = runtime.modelSelection
  val activeAttempt get() = runtime.sessionAttempt

  /**
   * Le impostazioni dell'IA, per «Solo modelli gratuiti» nel selettore dell'overlay come nella chat (F6b1, giro 2, punto 2).
   * Pigra: comincia a leggerle il primo selettore che le chiede.
   */
  val aiSettings: StateFlow<dev.antigravity.fluidengine.ai.keys.AiSettings> by lazy {
    runtime.settings.stateIn(scope, SharingStarted.Eagerly, dev.antigravity.fluidengine.ai.keys.AiSettings())
  }

  val conversationId: StateFlow<Long?> = runtime.sessionConversationId

  /**
   * Lo stato vivo **della sessione**, con un freno mentre scrive.
   *
   * Il runtime e' uno per tutto il processo: passarlo com'era voleva dire che una risposta chiesta
   * nell'app compariva anche nell'overlay — e sul telefono bloccato. Qui passa solo il lavoro che
   * l'overlay possiede: una domanda partita dalla sessione sulla sua conversazione, o una dell'app
   * sulla stessa conversazione (dopo "Apri in PampAI" le due superfici ne condividono una). Tutto il
   * resto e' `Idle`.
   *
   * Il freno e' quello della chat ([AnsweringThrottleMillis] dopo ogni `Answering`): ogni token e'
   * un `Answering` nuovo, e ognuno ricomporrebbe la card e rianalizzerebbe il Markdown. Gli altri
   * stati passano subito, `Done` compreso.
   */
  internal val track: StateFlow<SessionTrack> by lazy {
    runtime.sessionTrack.transform { shown ->
      emit(shown)
      if (shown.state is AssistantState.Answering) delay(AnsweringThrottleMillis)
    }.stateIn(scope, SharingStarted.Eagerly, runtime.sessionTrack.value)
  }

  val micLevel = runtime.micLevel
  val partial = runtime.partialTranscript
  val pendingConfirmation = runtime.sessionConfirmation
  val speaking = runtime.speaking
  /** I segni della voce che legge, per lo schermo acceso. */
  internal val voiceSigns get() = runtime.voiceSigns
  val screenState = screen.state

  val messages: StateFlow<List<Message>> = conversationId
    .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else conversations.observeMessages(id).survivingDatabaseErrors(emptyList(), "sessione $id") }
    .stateIn(scope, SharingStarted.Eagerly, emptyList())

  val runs: StateFlow<List<Run>> = conversationId
    .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else conversations.observeRuns(id).survivingDatabaseErrors(emptyList(), "sessione $id") }
    .stateIn(scope, SharingStarted.Eagerly, emptyList())

  init {
    // C9: ogni volta che la sessione lascia una conversazione (A -> nessuna, A -> B) se ne chiude lo snapshot D4 = B.
    scope.launch {
      var last: Long? = null
      conversationId.collect { id ->
        val left = last
        if (left != null && id != left) runCatching { onSessionClosed(left) }
        last = id
      }
    }
  }

  private val attachmentsFlow = MutableStateFlow<List<PendingAttachment>>(emptyList())
  val attachments: StateFlow<List<PendingAttachment>> = attachmentsFlow

  /** Vero quando la barra e' un campo di testo (dopo il silenzio, dopo un tocco, o per scelta). */
  val textMode = MutableStateFlow(false)

  /** Vero mentre il dito sta ritagliando lo schermo. */
  val selecting = MutableStateFlow(false)

  /** Un avviso breve sopra la barra (lo schermo che manca, il ritaglio troppo piccolo). */
  val notice = MutableStateFlow<String?>(null)

  /** Un tocco sulla nota la manda via: e' una riga di servizio, non qualcosa da leggere due volte. */
  fun dismissNotice() {
    notice.value = null
  }

  private val lockedFlow = MutableStateFlow(false)

  /**
   * F12.pampai.8a · Il pop-up e' sul telefono bloccato: deciso in [onShow] e acceso anche quando il sistema dice dopo
   * che lo schermo bloccato e' davanti (`ScreenContextStore.setLockscreen`). La UI ci spegne l'aspetto della tastiera
   * (il contratto) e le bolle dei suggerimenti: niente app collegate ne' schermo sul telefono bloccato.
   */
  val lockedState: StateFlow<Boolean> = lockedFlow

  private val dictationFlow = MutableStateFlow(false)

  /** Vero mentre l'ascolto in corso e' una dettatura nel campo ([startDictation]): il testo andra' nella bozza. */
  val dictationActive: StateFlow<Boolean> = dictationFlow

  /**
   * Il pop-up e' una chat temporanea: il campo chiede `IME_FLAG_NO_PERSONALIZED_LEARNING`, che la tastiera tratta come
   * incognito. Oggi il pop-up non ne apre; il segnale e' pronto per quando ci saranno.
   */
  val temporaryChat = MutableStateFlow(false)

  private val outcomeFlow = MutableStateFlow(DictationOutcome(0L, null))

  /**
   * Com'e' finita l'ultima dettatura del campo, per la tastiera (`FluidVoiceLink`): `done` quando il testo e' nella
   * bozza, `error` col suo codice ([DictationOutcome.error]). Uno stato col numero, non un flusso di eventi: si scrive
   * **prima** che il runtime torni a `Idle`, cosi' chi sincronizza la tastiera lo trova sempre prima di mandare `idle`
   * ([SessionVoiceBridge]).
   */
  val dictationOutcome: StateFlow<DictationOutcome> = outcomeFlow

  private fun finishDictationLocked(error: FluidVoiceError?) {
    outcomeFlow.value = DictationOutcome(outcomeFlow.value.serial + 1, error)
    dictationFlow.value = false
  }

  /**
   * Quante volte si e' mostrata: la UI la usa per far ripartire l'entrata (orb → barra).
   *
   * Uno stato di Compose, non un `StateFlow`: un flusso arriva alla composizione solo quando il suo
   * raccoglitore riparte (a ciclo di vita ripreso, un giro di dispatcher dopo), e in quel giro i
   * primi fotogrammi mostravano lo scambio e la capsula della volta prima. Uno stato di snapshot
   * scritto qui, con la notifica mandata subito, e' gia' in mano al Recomposer quando la finestra
   * disegna il suo primo fotogramma.
   */
  var shownStamp by mutableLongStateOf(0L)
    private set

  /**
   * Lo stamp dell'ultima apparizione **partita da nascosta**. Due usi, nell'overlay: finche' la
   * composizione non l'ha raggiunto non si disegna niente (niente fotogrammi della volta prima), e
   * lo scrim riparte da zero solo quando cambia — una seconda pressione a overlay gia' aperto non
   * deve far lampeggiare lo sfondo.
   */
  var freshStamp by mutableLongStateOf(0L)
    private set

  @Volatile private var visible = false
  private var hiddenAt = 0L

  /** L'ultima apparizione e' sul telefono bloccato: le domande di adesso lo portano con se'. */
  @Volatile private var locked = false
  private var eventsJob: Job? = null

  init {
    // F12.pampai.8a (C-6): il sistema puo' dire che lo schermo bloccato e' davanti dopo l'apparizione. Da li' il pop-up
    // si isola del tutto come in `onShow(locked = true)`: ferma turni/ascolti, azzera conversazione, bozza e allegati.
    // Qui, dopo tutti i campi: con un dispatcher immediato il primo giro gira dentro il costruttore.
    scope.launch {
      screen.state.collect { snapshot ->
        if (snapshot.lockscreen && visible) isolateForLockscreen()
      }
    }
  }

  /** C-6: isolamento completo su `onLockscreenShown()` tardiva, uguale a `onShow(locked = true)`. */
  private fun isolateForLockscreen() {
    val alreadyLocked = locked
    locked = true
    lockedFlow.value = true
    if (alreadyLocked) return
    voicePreparation.cancel()
    retryJob?.cancel()
    synchronized(dictationLock) {
      dictationToken++
      draftGeneration++
      dictationFlow.value = false
      dictationIncognito = false
    }
    if (runtime.sessionState.value.isBusy) runtime.cancelSession()
    else runtime.cancelListening(Surface.SESSION)
    runtime.selectSessionConversation(null)
    editDraft("")
    attachmentsFlow.value = emptyList()
    lastSent = null
    notice.value = null
    selecting.value = false
    onHiding?.invoke()
  }

  /**
   * La parte **sincrona** dell'apparizione: tutto cio' che il primo fotogramma deve gia' sapere.
   * Va chiamata prima che la composizione riprenda (vedi `PampaiSession.onShow`); cosa fare dopo —
   * la voce, il campo di testo — lo decide [begin], che puo' dover aspettare le impostazioni.
   *
   * [locked]: il telefono e' bloccato. Allora si parte sempre da una conversazione nuova: chi
   * prende in mano un telefono bloccato non deve ritrovare sullo schermo la domanda di prima.
   *
   * @return lo stamp di questa apparizione, da ripassare a [begin].
   */
  fun onShow(startVoice: Boolean, locked: Boolean = false): Long {
    voicePreparation.cancel()
    retryJob?.cancel()
    val now = System.currentTimeMillis()
    this.locked = locked
    lockedFlow.value = locked
    synchronized(dictationLock) {
      dictationToken++
      dictationFlow.value = false
      dictationIncognito = false
    }
    // Una risposta dell'overlay ancora in corso, chiesta a telefono sbloccato, non si mostra su
    // quello bloccato: si ferma.
    if (locked && runtime.sessionState.value.isBusy) runtime.cancelSession()
    // Riaperta mentre e' ancora a schermo (una seconda pressione) continua sempre.
    val recent = visible || (hiddenAt > 0L && now - hiddenAt < CONTINUE_WINDOW_MILLIS)
    val continues = !locked && recent
    if (!continues) runtime.selectSessionConversation(null)
    synchronized(dictationLock) { draftGeneration++ }
    if (!continues) { editDraft(""); attachmentsFlow.value = emptyList(); lastSent = null }
    notice.value = null
    selecting.value = false
    // Provvisorio: [begin] lo corregge con l'impostazione "parti in testo". Durante l'orb la barra
    // non mostra ne' campo ne' voce, quindi il cambio non si vede.
    textMode.value = !startVoice
    if (!runtime.sessionBusy) runtime.reset(Surface.SESSION)
    eventsJob?.cancel()
    eventsJob = scope.launch {
      runtime.voiceEvents.collect { event ->
        if (runtime.liveOwner.value.surface != Surface.SESSION) return@collect
        when (event) {
          VoiceEvent.InitialSilence -> textMode.value = true
          VoiceEvent.HeardNothing -> {
            notice.value = "Non ho sentito niente."
            textMode.value = true
          }
        }
      }
    }
    val stamp = shownStamp + 1
    if (!visible) freshStamp = stamp
    shownStamp = stamp
    visible = true
    // Le scritture di sopra arrivano alla composizione (e al cancello di disegno dell'overlay)
    // adesso, non al prossimo giro del dispatcher: e' quel giro che lasciava passare i fotogrammi
    // vecchi.
    Snapshot.sendApplyNotifications()
    return stamp
  }

  /**
   * La seconda meta' dell'apparizione, quando si sa se partire in testo. Ignorata se nel frattempo
   * la sessione si e' chiusa o riaperta: il microfono non deve accendersi per un'apparizione che
   * non c'e' piu'.
   */
  fun begin(stamp: Long, startVoice: Boolean, startInText: Boolean) {
    if (!visible || stamp != shownStamp) return
    textMode.value = startInText || !startVoice
    if (startVoice && !startInText) startVoice()
  }

  fun onHide() {
    // R10: nascondere l'overlay chiude lo snapshot D4 della conversazione attiva.
    conversationId.value?.let { runCatching { onSessionClosed(it) } }
    voicePreparation.cancel()
    retryJob?.cancel()
    synchronized(dictationLock) {
      dictationToken++
      draftGeneration++
      dictationFlow.value = false
      dictationIncognito = false
    }
    modelSelection.imageChoiceNeeded.value = false
    hiddenAt = System.currentTimeMillis()
    visible = false
    eventsJob?.cancel()
    eventsJob = null
    runtime.cancelListening(Surface.SESSION)
    // B-4: avvisa sincronamente la tastiera (`idle`) prima che `PampaiSession.onHide()` metta in pausa l'host e stacchi l'IME.
    onHiding?.invoke()
    selecting.value = false
  }

  /** R10: chiamato da `PampaiSession.onDestroy()` per chiudere sempre lo snapshot D4 prima della chiusura. */
  fun onDestroy() {
    visible = false
    conversationId.value?.let { runCatching { onSessionClosed(it) } }
  }

  /** Il tasto indietro: chiude la selezione, poi la tastiera, poi la sessione (torna false). */
  fun onBack(): Boolean {
    if (selecting.value) {
      selecting.value = false
      return true
    }
    return false
  }

  fun ask(text: String) { scope.launch { askPrepared(text) } }

  /**
   * L'ultima domanda mandata da qui, per [retry]: i suoi allegati e l'ultimo messaggio che c'era nella chat ([after]). Quella
   * salvata dopo e' la sua; se non c'e', la domanda non e' arrivata. Null: la chat non si leggeva, e non si sa. Il testo non basta a riconoscerla: si puo' chiedere due
   * volte la stessa cosa. [question]: rifacendo una risposta la domanda non si riscrive, ed e' questa.
   */
  private class Sent(val attachments: List<PendingAttachment>, val after: Long?, val question: Long? = null)

  private var lastSent: Sent? = null
  private var retryJob: Job? = null

  /** L'ultimo messaggio di una chat, 0 se e' vuota; null se il database non risponde. */
  private suspend fun lastMessage(id: Long?): Long? = if (id == null) 0L else try {
    conversations.observeMessages(id).first().maxOfOrNull { it.id } ?: 0L
  } catch (e: kotlinx.coroutines.CancellationException) {
    throw e
  } catch (_: Exception) {
    null
  }

  /**
   * «Riprova» sotto un errore: la stessa domanda, come nella chat. Se e' gia' nella chat si rigenera la sua risposta
   * ([Anchor.Regenerate]): resta la stessa domanda anche per il registro delle operazioni, che non rifa' un'azione gia'
   * partita. Se nella chat non e' arrivata, nessuno strumento e' partito e si manda di nuovo coi suoi allegati.
   *
   * Vale solo per il pop-up in cui si tocca: chiuso o riaperto prima che parta, non parte piu'.
   */
  fun retry() {
    if (!visible || retryJob?.isActive == true || runtime.sessionBusy) return
    val opening = shownStamp
    retryJob = scope.launch { retryNow(opening) }
  }

  private suspend fun retryNow(opening: Long) {
    val runtimeGeneration = runtime.sessionGeneration
    val id = conversationId.value
    // Un ascolto non riuscito non ha una domanda: non e' lui da rifare.
    val failed = (runtime.sessionState.value as? AssistantState.Failed)?.takeIf { it.question != null }
    val sent = lastSent.takeIf { failed != null }
    // Non si sa se la domanda era arrivata: mandarla da capo potrebbe ripetere un'azione, rifare la risposta sbagliata pure.
    if (sent != null && sent.after == null) { notice.value = CANNOT_RETRY; return }
    modelSelection.loaded.first { it }
    val policy = modelSelection.state.value.selected(id)
    val saved = try { if (id == null) emptyList() else conversations.observeMessages(id).first() }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (_: Exception) { notice.value = CANNOT_NOW; return }
    val question = saved.lastOrNull { it.role == MessageRole.USER }?.takeIf { sent?.after == null || it.id > sent.after || it.id == sent.question }
    // Una risposta gia' finita si rifa' solo se e' della domanda appena fallita, e sempre rigenerando: nel dubbio non si ripete.
    val answer = question?.let { q -> saved.lastOrNull { it.role == MessageRole.ASSISTANT && it.parentId == q.id } }
      ?.takeIf { sent != null || it.status != MessageStatus.DONE }
    val request = when {
      question != null && answer != null -> AssistantRequest(id, question.text, AskMode.TEXT, surface = Surface.SESSION, locked = locked,
        modelPolicy = policy, anchor = Anchor.Regenerate(answer.id), retryResearch = true)
      failed != null && sent != null ->
        AssistantRequest(id, failed.question.orEmpty(), AskMode.TEXT, sent.attachments, Surface.SESSION, locked = locked, modelPolicy = policy)
      else -> {
        if (failed != null) notice.value = CANNOT_RETRY
        return
      }
    }
    try { runtime.preflight(request) }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: Exception) { notice.value = e.message ?: CANNOT_NOW; return }
    if (!visible || opening != shownStamp || id != conversationId.value) return
    if (runtime.submitIfCurrent(request, runtimeGeneration, replaceBusy = false)) {
      notice.value = null
      lastSent = Sent(sent?.attachments.orEmpty(), saved.maxOfOrNull { it.id } ?: 0L, question?.id.takeIf { answer != null })
    }
  }

  /** La bozza che sta partendo: finché vale, la voce e la dettatura chieste da fuori non partono e non ne prendono gli allegati. */
  @Volatile private var asking: Long? = null

  suspend fun askPrepared(text: String): Boolean {
    asking = draftGeneration
    try { return askNow(text) } finally { asking = null }
  }

  private suspend fun askNow(text: String): Boolean {
    if (!visible) return false
    val generation = draftGeneration
    val runtimeGeneration = runtime.sessionGeneration
    val attached = attachmentsFlow.value
    val target = conversationId.value
    modelSelection.loaded.first { it }
    val after = lastMessage(target)
    if (!visible || generation != draftGeneration || target != conversationId.value) return false
    val question = text.trim()
    if (question.isEmpty() && attached.isEmpty()) return false
    val policy = modelSelection.state.value.selected(conversationId.value)
    val request = AssistantRequest(conversationId.value, question, AskMode.TEXT, attached, Surface.SESSION, locked = locked, modelPolicy = policy)
    try { runtime.preflight(request) }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: Exception) { notice.value = e.message ?: "Bozza conservata"; return false }
    if (!visible || generation != draftGeneration || target != conversationId.value) return false
    if (!runtime.submitIfCurrent(request, runtimeGeneration, replaceBusy = false)) {
      notice.value = "Invio sospeso. La bozza è conservata."
      return false
    }
    attachmentsFlow.value = attachmentsFlow.value.filter { it !in attached }
    lastSent = Sent(attached, after)
    notice.value = null
    return true
  }

  fun startVoice() {
    if (!visible || runtime.sessionBusy || asking == draftGeneration) return
    if (!microphoneGranted()) {
      // Il «no» al microfono: la voce non parte (finirebbe in «microfono non disponibile»), si torna al testo e lo si dice.
      textMode.value = true
      notice.value = dev.pampa.pampai.feature.assistant.chat.Microphone.DENIED_SESSION
      return
    }
    val generation = draftGeneration
    val attached = attachmentsFlow.value
    val id = conversationId.value
    val policy = modelSelection.state.value.selected(id)
    var admitted = false
    var after: Long? = null
    voicePreparation.start(preflight = {
      after = lastMessage(id)
      try { runtime.preflight(AssistantRequest(id, "", AskMode.VOICE, attached, Surface.SESSION, locked = locked, modelPolicy = policy)); admitted = true }
      catch (e: kotlinx.coroutines.CancellationException) { throw e }
      catch (e: Exception) { notice.value = e.message ?: "Bozza conservata" }
    }, stillOwned = { admitted && visible && generation == draftGeneration && id == conversationId.value && !runtime.sessionBusy }, listen = {
      textMode.value = false
      notice.value = null
      attachmentsFlow.value = attachmentsFlow.value.filter { it !in attached }
      lastSent = Sent(attached, after)
      runtime.startListening(id, Surface.SESSION, attached, locked = locked, modelPolicy = policy)
    })
  }

  fun stopVoice() = runtime.stopListening()

  /** Il tocco sulla barra mentre ascolta: si torna al testo senza dire niente. */
  fun voiceToText() {
    voicePreparation.cancel()
    synchronized(dictationLock) {
      dictationToken++
      draftGeneration++
      dictationFlow.value = false
      dictationIncognito = false
    }
    runtime.cancelListening(Surface.SESSION)
    textMode.value = true
  }

  /**
   * F12.pampai.8a · La dettatura nel campo, **un microfono solo** (P-80, `dev.pampa.voice=1`): la chiede il tasto
   * microfono della Fluid Keyboard (`listen`) o il microfono del campo a tastiera aperta. Il testo va nella bozza, non ad
   * Aria. Se Aria sta gia' ascoltando in modalita' dettatura continua quella ([DictationStartResult.AlreadyListening]);
   * se stava ascoltando una domanda a voce la promuove a dettatura nel campo senza riaprire il microfono (C-1), oppure
   * la riapre senza vocabolario se la tastiera chiede `incognito`. In trascrizione di una domanda torna `Busy` (B-2).
   *
   * @param incognito la tastiera dice incognito, o il campo chiede «non imparare»: niente vocabolario.
   */
  fun startDictation(incognito: Boolean = false): DictationStartResult {
    if (!visible) return DictationStartResult.Hidden
    if (!microphoneGranted()) {
      notice.value = dev.pampa.pampai.feature.assistant.chat.Microphone.DENIED_SESSION
      return DictationStartResult.MicDenied
    }
    // Lo stato di adesso, non quello di [track] (che arriva un giro dopo): un `listen` subito dopo il microfono del campo
    // deve trovare l'ascolto gia' aperto.
    val now = liveState()
    if (now == AssistantState.Transcribing) {
      // B-2: il microfono e' gia' chiuso. Se e' la nostra dettatura la tastiera resta in `processing`, altrimenti `busy`.
      return if (dictationFlow.value) DictationStartResult.AlreadyListening else DictationStartResult.Busy
    }
    if (now is AssistantState.Listening) {
      val reuseDictation = synchronized(dictationLock) { dictationFlow.value && (dictationIncognito || !incognito) }
      if (reuseDictation) return DictationStartResult.AlreadyListening
      // C-1: Aria stava ascoltando una domanda a voce (`startVoice`) e la tastiera manda `listen`. Senza incognito
      // promuoviamo lo stesso ascolto a dettatura nel campo (un solo microfono, zero parole perse, `Stop` → bozza + `done`).
      // Con `incognito == true` l'ascolto vecchio aveva `hint` non nullo, quindi ricadiamo sotto su `startDictation(incognito = true)`.
      if (!dictationFlow.value && !incognito) {
        val (token, generation) = synchronized(dictationLock) {
          val t = ++dictationToken
          dictationIncognito = false
          dictationFlow.value = true
          t to draftGeneration
        }
        val promoted = runtime.promoteListeningToDictation(
          surface = Surface.SESSION,
          onResult = { text -> onDictationResult(token, generation, text) },
          onNoSpeech = { onDictationError(token, generation, FluidVoiceError.NoSpeech) },
          onFailure = { failure -> onDictationError(token, generation, mapVoiceError(failure.kind)) },
          onCancelled = { onDictationCancelled(token) },
        )
        if (promoted) return DictationStartResult.AlreadyListening
        synchronized(dictationLock) { if (token == dictationToken) dictationFlow.value = false }
      }
    } else if (runtime.sessionBusy || preparingVoice.value || asking == draftGeneration) {
      return DictationStartResult.Busy
    }
    notice.value = null
    val (token, generation) = synchronized(dictationLock) {
      val t = ++dictationToken
      dictationIncognito = incognito
      dictationFlow.value = true
      t to draftGeneration
    }
    val started = runtime.startDictation(
      surface = Surface.SESSION,
      locked = locked,
      incognito = incognito,
      onResult = { text -> onDictationResult(token, generation, text) },
      onNoSpeech = { onDictationError(token, generation, FluidVoiceError.NoSpeech) },
      onFailure = { failure -> onDictationError(token, generation, mapVoiceError(failure.kind)) },
      onCancelled = { onDictationCancelled(token) },
    )
    if (!started) {
      synchronized(dictationLock) {
        if (token == dictationToken) {
          dictationFlow.value = false
          dictationIncognito = false
        }
      }
      return DictationStartResult.Busy
    }
    return DictationStartResult.Started
  }

  private fun onDictationResult(token: Long, generation: Long, text: String) {
    synchronized(dictationLock) {
      if (visible && token == dictationToken && generation == draftGeneration) {
        editDraft(LiveDictationFormatter.append(draft.value, text))
        textMode.value = true
        dictationIncognito = false
        finishDictationLocked(null)
      } else if (token == dictationToken) {
        dictationFlow.value = false
        dictationIncognito = false
      }
    }
  }

  private fun onDictationError(token: Long, generation: Long, error: FluidVoiceError) {
    synchronized(dictationLock) {
      if (visible && token == dictationToken && generation == draftGeneration) {
        dictationIncognito = false
        finishDictationLocked(error)
      } else if (token == dictationToken) {
        dictationFlow.value = false
        dictationIncognito = false
      }
    }
  }

  private fun onDictationCancelled(token: Long) {
    synchronized(dictationLock) {
      if (token == dictationToken) {
        dictationFlow.value = false
        dictationIncognito = false
      }
    }
  }

  /**
   * P5 · Il tocco sulle parole dal vivo (`FluidLiveDictationText`): il testo che si vede entra nella bozza **cosi' com'e'**
   * (spazio e maiuscola iniziale, niente punteggiatura di Aria), e ascolto e trascrizione si annullano subito, senza
   * aspettare Whisper e senza mandare niente ad Aria. Vale in ascolto e in trascrizione, per la dettatura e per la voce
   * di Aria. Torna vero se ha scritto: chi chiama manda `done` alla tastiera, anche direttamente da `listening`.
   */
  fun commitLiveDictation(): Boolean {
    val liveText = partial.value
    if (liveText.isNullOrBlank()) return false
    // C-2: controlla lo stato vivo e avanza token/generazione sotto lucchetto cosi' un doppio tocco rapido o un `onResult`
    // in volo da `Dispatchers.Default` non possono mai accodare il testo due volte.
    return synchronized(dictationLock) {
      val now = liveState()
      if (now !is AssistantState.Listening && now != AssistantState.Transcribing) return false
      dictationToken++
      draftGeneration++
      dictationFlow.value = false
      dictationIncognito = false
      voicePreparation.cancel()
      runtime.takeDictation(Surface.SESSION)
      editDraft(LiveDictationFormatter.append(draft.value, liveText))
      textMode.value = true
      true
    }
  }

  /** Lo stato vivo della sessione **adesso** (quello di [track] arriva un giro di dispatcher dopo). */
  fun liveState(): AssistantState = runtime.sessionState.value

  /** `cancel` della tastiera (la ✕): si butta l'ascolto, la bozza resta com'era. */
  fun cancelDictation() {
    voicePreparation.cancel()
    synchronized(dictationLock) {
      dictationToken++
      draftGeneration++
      dictationFlow.value = false
      dictationIncognito = false
    }
    runtime.cancelListening(Surface.SESSION)
  }

  /** Il codice d'errore della tastiera per un fallimento dell'ascolto. */
  fun mapVoiceError(kind: FailureKind): FluidVoiceError = when (kind) {
    FailureKind.MICROPHONE -> if (microphoneGranted()) FluidVoiceError.Busy else FluidVoiceError.MicDenied
    FailureKind.NETWORK, FailureKind.TIMEOUT -> FluidVoiceError.Network
    FailureKind.NO_KEYS, FailureKind.UNAUTHORIZED, FailureKind.RATE_LIMITED, FailureKind.BLOCKED, FailureKind.PROVIDER,
    FailureKind.TRANSCRIPTION, FailureKind.UNKNOWN, FailureKind.MODEL_UNAVAILABLE, FailureKind.CONTEXT_TOO_LONG,
    -> FluidVoiceError.Unavailable
  }

  fun cancel(shown: SessionTrack = track.value) {
    if (!visible) return
    if (!preparingVoice.value && shown.state.isBusy && !runtime.stopSessionTurn(shown)) return
    voicePreparation.cancel()
    synchronized(dictationLock) {
      dictationToken++
      draftGeneration++
      dictationFlow.value = false
      dictationIncognito = false
    }
  }

  fun stopSpeaking() = runtime.stopSpeaking()

  fun resolve(id: Long, confirmed: Boolean) = runtime.resolveConfirmation(id, confirmed)

  /**
   * F12.pampai.20a (B1) · «Annulla» sulla card «Ho cambiato la mia personalità» nel pop-up: riporta `soul.md` com'era e
   * aggiorna la card salvata su Room, esattamente come [dev.pampa.pampai.feature.assistant.chat.ChatViewModel.undoPersonalityNotice].
   */
  fun undoPersonalityNotice(messageId: Long, noticeId: String) = scope.launch {
    val store = personality ?: return@launch
    val notice = runCatching { conversations.message(messageId) }.getOrNull()?.memoryNotices?.firstOrNull { it.id == noticeId }
    val versionId = notice?.personalityVersionId ?: return@launch
    when (val result = store.undoChange(versionId, System.currentTimeMillis())) {
      is PersonalityUndoResult.Undone, PersonalityUndoResult.AlreadyUndone -> runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(undone = true, statusNote = null) }
      }
      is PersonalityUndoResult.Stale -> runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(stale = true, statusNote = result.message) }
      }
      PersonalityUndoResult.NotFound -> runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) {
          it.copy(stale = true, statusNote = dev.pampa.pampai.feature.assistant.chat.PERSONALITY_UNDO_GONE)
        }
      }
      is PersonalityUndoResult.Refused -> this@SessionController.notice.value = result.message
    }
  }

  /** F12.pampai.20b · «Annulla» sulla card «Ho cambiato un'impostazione» nel pop-up, come in chat. */
  fun undoSettingNotice(messageId: Long, noticeId: String) = scope.launch {
    val executor = settingChanges ?: return@launch
    val result = executor.undoFromCard(messageId, noticeId)
    if (result is SettingUndoResult.Failed) this@SessionController.notice.value = result.message
  }

  /** F12.pampai.20b · «Chiudi» sulla card persistente di un cambio nel pop-up. */
  fun dismissSettingNotice(messageId: Long, noticeId: String) = scope.launch {
    settingChanges?.dismissCard(messageId, noticeId)
  }

  /** Toglie proprio quell'allegato: col numero, mentre la fila cambia, se ne potrebbe togliere un altro. */
  fun removeAttachment(attachment: PendingAttachment) {
    attachmentsFlow.value = attachmentsFlow.value.filterNot { it === attachment }
  }

  /** Il tasto "schermo": lo screenshot intero diventa un allegato del prossimo messaggio. */
  fun attachScreen(): Boolean {
    val jpeg = screen.screenshotJpeg() ?: run {
      notice.value = if (screen.current.lockscreen) "Dal blocco schermo non si legge lo schermo." else "Nessuno screenshot: attiva \"Usa screenshot\" nelle impostazioni dell'assistente."
      return false
    }
    replaceScreenAttachment(PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "schermo.jpg", jpeg))
    return true
  }

  /**
   * Il ritaglio col dito, in coordinate della finestra (che coincidono con lo screenshot).
   *
   * Non tocca [textMode]: la barra e' gia' un campo quando non ascolta, e forzare il testo qui
   * apriva la tastiera sopra lo schermo appena ritagliato. Chi vuole scrivere tocca il campo.
   */
  fun attachCrop(rect: Rect): Boolean {
    val jpeg = screen.cropJpeg(rect) ?: run {
      notice.value = if (screen.current.screenshot == null) "Nessuno screenshot da ritagliare: attiva \"Usa screenshot\" nelle impostazioni dell'assistente." else "Ritaglio troppo piccolo."
      return false
    }
    replaceScreenAttachment(PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "schermo-ritaglio.jpg", jpeg))
    return true
  }

  private fun replaceScreenAttachment(attachment: PendingAttachment) {
    attachmentsFlow.value = attachmentsFlow.value.filterNot { it.name.startsWith("schermo") } + attachment
    notice.value = null
  }

  private companion object {
    const val CONTINUE_WINDOW_MILLIS = 120_000L

    /** La chat non si legge o la domanda non parte: fra poco potrebbe riuscire. */
    const val CANNOT_NOW = "Non riesco a riprovare adesso."

    /** Non si sa piu' con che allegati era partita, o se Aria aveva gia' risposto: riprovare da soli potrebbe sbagliare. */
    const val CANNOT_RETRY = "Questa domanda non si può riprovare da qui: scrivila di nuovo."

    /** Lo stesso freno della chat (`ChatViewModel`): circa quindici aggiornamenti al secondo. */
    const val AnsweringThrottleMillis = 66L

    /**
     * Di chi e' lo stato vivo, dal punto di vista dell'overlay. Una domanda della sessione e' sua se
     * lavora sulla sua conversazione, o su nessuna ancora (la conversazione nuova non e' nata); una
     * dell'app solo se la conversazione e' la stessa, e nota.
     *
     * Il "nessuna ancora" vale anche contro una conversazione della sessione gia' nota: quando la
     * conversazione nasce il runtime scrive prima quella della sessione e poi il padrone, e in mezzo
     * — un attimo, ma un raccoglitore ci puo' cadere — la coppia e' (nuova, padrone senza id). Uno
     * `Idle` li' toglieva la card e la rifaceva entrare.
     */
  }
}

/** F12.pampai.8a · Com'e' andata la richiesta di dettatura ([SessionController.startDictation]). */
enum class DictationStartResult {
  /** Il microfono si e' aperto per il campo. */
  Started,

  /** Aria stava gia' ascoltando: l'ascolto continua quello, nessun secondo microfono. */
  AlreadyListening,

  /** Manca il permesso del microfono: l'overlay non lo puo' chiedere. */
  MicDenied,

  /** Aria sta lavorando a una domanda: la dettatura non la sostituisce. */
  Busy,

  /** Il pop-up non e' a schermo. */
  Hidden,
}

/**
 * F12.pampai.8a · La fine di una dettatura del campo: [serial] cresce a ogni fine; [error] null vuol dire che il testo e'
 * nella bozza (`done` per la tastiera), altrimenti il codice dell'errore.
 */
data class DictationOutcome(val serial: Long, val error: FluidVoiceError?)
