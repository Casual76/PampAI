package dev.pampa.pampai.feature.assistant.chat

import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.pampa.pampai.core.assistant.attachments.AttachmentReader
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantHapticTracker
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.feature.assistant.history.ChatRows
import dev.pampa.pampai.feature.assistant.history.chatRows
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.personality.PersonalityUndoResult
import dev.pampa.pampai.core.assistant.memory.SharedMessageProvenance
import dev.pampa.pampai.feature.assistant.memory.MemoryFeedback
import dev.pampa.pampai.core.assistant.remote.RemoteStatus
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.core.assistant.runtime.TurnContext
import dev.pampa.pampai.core.assistant.runtime.LiveTrack
import dev.pampa.pampai.core.assistant.runtime.PageId
import dev.pampa.pampai.core.assistant.runtime.QueuedRequest
import dev.pampa.pampai.core.assistant.runtime.ProviderOverride
import dev.pampa.pampai.core.assistant.runtime.VoiceEvent
import dev.pampa.pampai.core.assistant.service.AlertsOffer
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.SettingUndoResult
import dev.pampa.pampai.core.assistant.today.TodayBriefing
import dev.pampa.pampai.core.assistant.today.TodaySnapshot
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.appPackage
import dev.pampa.pampai.core.assistant.tools.toolApp
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.voice.AriaVoiceLog
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** La sorgente è observeConversations: le chat di soli comandi rapidi non ci sono. */
internal fun recentChats(history: List<Conversation>): List<Conversation> =
  history.asSequence().filterNot { it.temporary }
    .sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAtMillis })
    .take(5).toList()

/** Un plugin scegliibile nel composer: una categoria del catalogo. */
data class PluginOption(val id: String, val label: String, val hint: String)

/** Una domanda che aspetta il suo turno, e parte da sola, o che non è partita: quello che la sua bolla mostra di [request]. */
data class QueuedQuestion(
  val text: String,
  val attachments: List<PendingAttachment> = emptyList(),
  val conversationId: Long? = null,
  val request: AssistantRequest? = null,
  val token: Long = 0L,
  /** Com'è finita una domanda che non è partita, fallita o fermata. Null se è in coda. */
  val ended: AssistantState? = null,
)

data class ChatUiState(
  /** La pagina del runtime: la riconosce anche mentre una chat nuova prende il suo id. */
  val page: PageId? = null,
  val modelSelection: ModelSelection? = null,
  val selection: ModelPickerState = ModelPickerState(),
  val conversation: Conversation? = null,
  val messages: List<Message> = emptyList(),
  val runs: Map<Long, Run> = emptyMap(),
  /** Lo stato vivo del runtime, se sta lavorando proprio su questa conversazione. */
  val live: AssistantState? = null,
  val pending: PendingConfirmation? = null,
  val settings: AiSettings = AiSettings(),
  val keys: Map<ProviderId, KeyState> = emptyMap(),
  val catalogues: Map<ProviderId, ModelCatalogue> = emptyMap(),
  /**
   * Il contatore del contesto: mentre Aria risponde qui, la stima di quello che e' partito; dopo, il conto del servizio
   * salvato con la risposta; con allegati in attesa, la stima della prossima domanda. Null senza servizi.
   */
  val context: ContextEstimate? = null,
  val attachments: List<PendingAttachment> = emptyList(),
  /**
   * La riserva automatica di PampAI (`PampaiSettings.failoverEnabled`): il menu del modello lo
   * dice, perche' con la riserva accesa "chi risponde" puo' non essere il servizio con la spunta.
   */
  val failoverEnabled: Boolean = false,
  /**
   * La chat aperta e' temporanea: la conversazione su disco lo dice, e prima che nasca lo dice la
   * scelta fatta nel menu "+". La barra in cima ci mette il distintivo.
   */
  val temporary: Boolean = false,
  /** Invio già accettato ma senza risposta visibile (attesa di un posto o passaggio fra stati). */
  val busyElsewhere: Boolean = false,
  /** Le domande scritte mentre Aria lavorava, in ordine: partono una alla volta quando finisce. */
  val queued: List<QueuedQuestion> = emptyList(),
  /** Le domande non partite di questa pagina: restano in fondo, ferme, finché la persona non le riprova o le riprende. */
  val unsent: List<QueuedQuestion> = emptyList(),
  /** F12.pampai.6b1 (P-05, § 4.1) · I passi della domanda in corso qui, per `FluidAssistantReasoning`. */
  val liveSteps: List<dev.antigravity.fluidengine.ai.tools.AiStatusStep> = emptyList(),
  /**
   * Correzioni dopo il collaudo sul Tab S9, giro 2 · La domanda in corso qui (o appena finita) avra' il blocco «Ci ho
   * lavorato» ([ChatSteps.storyOf]): senza, la riga di stato se ne va al primo testo e il testo non sale a fine risposta.
   */
  val liveStory: Boolean = false,
  /**
   * Correzioni dopo il collaudo sul Tab S9, giro 2 · Quando la chat ha visto fallire la domanda viva (orologio di parete):
   * l'istante del ritorno di un limite del giorno si conta da qui finche' il run non lo porta. Si calcola una volta, qui, e
   * non in un `remember` della riga: una riga ricomposta da zero (uscita dalla lista e tornata) lo rifaceva da adesso.
   */
  val liveFailedAtMillis: Long? = null,
  /**
   * F12.pampai.6b2-bis (§ 6.8, D-2, D-5, D-6) · La chat aperta e' nata con «Nuova chat da qui»: da quale chat
   * ([dev.pampa.pampai.core.assistant.db.ForkOrigin], il nome di adesso, o quello del ramo se e' stata cancellata). Null se non e'
   * un ramo. La barra ci mette il segno del ramo e «Continuata da».
   */
  val forkOrigin: dev.pampa.pampai.core.assistant.db.ForkOrigin? = null,
  /**
   * Giro 3 (N-E, N-T1) · La chat aperta e' la chat di partenza di un ramo, aperta dal suo segno (o dalla riga in cima): Indietro
   * torna alla copia ([ChatViewModel.backToBranch]) invece di uscire dall'app. Falso se intanto la copia e' stata cancellata.
   */
  val returnsToBranch: Boolean = false,
) {
  /** Almeno una chiave verificata: senza, rispondono solo i comandi rapidi. */
  val hasKeys: Boolean get() = keys.any { it.value.verified }

  /**
   * Aria e' spenta ma le chiavi ci sono: una domanda andrebbe a un servizio senza il consenso che
   * l'interruttore rappresenta. Senza chiavi invece non parte niente verso fuori (i comandi rapidi
   * girano sul telefono, il resto finisce in "nessuna chiave"), e il campo resta usabile.
   */
  val blockedByConsent: Boolean get() = !settings.enabled && hasKeys

  /** Aria sta lavorando, qui o altrove: un invio adesso va in coda. */
  val anyBusy: Boolean get() = live?.isBusy == true || busyElsewhere

  val isNew: Boolean get() = conversation == null

  /** La pagina iniziale: niente da leggere, e niente che aspetta. */
  val isBlank: Boolean get() = messages.isEmpty() && live == null && queued.isEmpty() && unsent.isEmpty()
}

/**
 * Le impostazioni che la chat legge insieme: engine, chiavi, cataloghi e la riserva di PampAI. Gli
 * avvisi sull'archivio non sono piu' qui: li mostra la radice della UI, sopra tutte le pagine.
 */
private data class ChatSettings(
  val settings: AiSettings,
  val keys: Map<ProviderId, KeyState>,
  val catalogues: Map<ProviderId, ModelCatalogue>,
  val failoverEnabled: Boolean,
)

/** Cio' che il composer tiene per se': allegati in attesa, anello del contesto, chat temporanea, coda. */
private data class ComposerInputs(
  val attachments: List<PendingAttachment>,
  val context: ContextEstimate?,
  /** La domanda in corso nell'engine, con la sua stima: vale solo se e' di questa conversazione e sta lavorando. */
  val turn: TurnContext?,
  val temporary: Boolean,
  val busy: Boolean,
)

/** F12.pampai.20a · La nota sotto la card quando il cambio di personalita' non c'e' piu' nella cronologia (accorpato). */
internal const val PERSONALITY_UNDO_GONE = "Questo cambio non c'è più nella cronologia: puoi tornare a una versione dalla pagina."

/**
 * La chat con Aria: la conversazione attiva (quella del runtime), i suoi messaggi e la telemetria,
 * lo stato vivo mentre risponde, gli allegati in attesa, l'anello del contesto. Con la
 * conversazione attiva nulla e' una chat nuova: nasce alla prima domanda, e da quel momento la
 * schermata la segue.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
  @ApplicationContext private val context: Context,
  private val conversations: ConversationsRepository,
  private val memory: MemoryRepository,
  private val runtime: AssistantRuntime,
  private val engine: AssistantEngine,
  private val reader: AttachmentReader,
  private val settingsStore: AiSettingsStore,
  private val keyStore: AiKeyStore,
  private val catalogs: ModelCatalogStore,
  private val pampaiSettings: PampaiSettingsStore,
  private val registryHolder: RegistryHolder,
  remote: RemoteSwitches,
  private val savedStateHandle: SavedStateHandle,
  /** F12.pampai.20a · La cassaforte della personalita', per «Annulla» sulla card «Ho cambiato la mia personalità». */
  private val personality: PersonalityStore = PersonalityStore(InMemoryPersonalityFiles()),
  /** F12.pampai.6d · «Vuoi che ti avvisi quando ho finito?». */
  private val alerts: AlertsOffer = AlertsOffer(context, pampaiSettings),
  /** F12.pampai.7b · Motore «Oggi» pigro (zero modello, zero impatto su DataStartupWiringTest). */
  private val todayBriefing: dagger.Lazy<TodayBriefing>? = null,
) : ViewModel() {

  internal constructor(
    context: Context,
    conversations: ConversationsRepository,
    memory: MemoryRepository,
    runtime: AssistantRuntime,
    engine: AssistantEngine,
    reader: AttachmentReader,
    settingsStore: AiSettingsStore,
    keyStore: AiKeyStore,
    catalogs: ModelCatalogStore,
    pampaiSettings: PampaiSettingsStore,
    registryHolder: RegistryHolder,
    remote: RemoteSwitches,
    personality: PersonalityStore = PersonalityStore(InMemoryPersonalityFiles()),
    alerts: AlertsOffer = AlertsOffer(context, pampaiSettings),
    todayBriefing: dagger.Lazy<TodayBriefing>? = null,
  ) : this(
    context, conversations, memory, runtime, engine, reader,
    settingsStore, keyStore, catalogs, pampaiSettings, registryHolder, remote,
    SavedStateHandle(), personality, alerts, todayBriefing,
  )

  /** Il file di controllo remoto: kill switch e aggiornamenti, per il banner in cima alla chat. */
  val remoteStatus: StateFlow<RemoteStatus> = remote.status.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RemoteStatus())

  /** Il plugin scelto nel composer per la prossima conversazione (o quella aperta). */
  val plugin = MutableStateFlow<String?>(null)

  /** "Pensa piu' a fondo" armato per la prossima domanda. */
  val deepNext = MutableStateFlow(false)

  /**
   * F12.pampai.6c (C7) · La pillola «Cerca sul web» nel campo, per la prossima domanda: la ricerca resta automatica, la
   * pillola la obbliga. Si toglie con la X e sparisce all'invio (anche se la domanda va in coda, dove la porta con se').
   */
  val webSearchNext = MutableStateFlow(false)

  /** F12.pampai.6c (C7) · Accende o toglie la pillola «Cerca sul web». */
  fun setWebSearchNext(on: Boolean) {
    webSearchNext.value = on
  }

  /**
   * La prossima conversazione nasce temporanea.
   *
   * Vive qui e non su disco perche' una chat temporanea, finche' non le si scrive dentro, non
   * esiste: la riga in Room la crea la prima domanda, ed e' la' che il flag si posa. Da quel
   * momento comanda la conversazione, e questo flusso la segue soltanto.
   */
  private val temporaryNext = MutableStateFlow(false)

  /**
   * La provenienza della bozza (F12.pampai.3, C11/R11): «share» finche' la bozza arrivata da «Condividi con Aria» non e'
   * partita. Salvata in [SavedStateHandle] cosi' sopravvive a morte del processo; si spegne quando il testo condiviso e'
   * stato mandato (testo o voce) o il composer e' stato svuotato.
   */
  private var draftSource: String
    get() = savedStateHandle[KEY_DRAFT_SOURCE] ?: SOURCE_APP
    set(value) { savedStateHandle[KEY_DRAFT_SOURCE] = value }

  /** Segna che la bozza corrente arriva da «Condividi con Aria»: senza conferma esplicita niente dopo-turno. */
  fun markNextShare() {
    draftSource = SOURCE_SHARE
  }

  internal fun currentDraftSource(): String = draftSource

  /** Il testo di un'altra app che aspetta sopra il campo. Solo in memoria: nello stato salvato non ci va mai. */
  private val sharedText = MutableStateFlow<SharedText?>(null)
  internal val shared: StateFlow<SharedText?> = sharedText

  /** Quello che è arrivato mentre qui c'era qualcosa da perdere: aspetta la scelta della persona. Solo in memoria. */
  private val incomingShare = MutableStateFlow<IncomingShare?>(null)
  internal val incoming: StateFlow<IncomingShare?> = incomingShare

  /**
   * Un testo o dei file da un'altra app («Condividi con Aria», «Chiedi ad Aria»). Vanno in una chat nuova; se nel campo c'è
   * qualcosa di non inviato, o la chat aperta è temporanea e sparirebbe, prima si chiede ([addIncoming], [openIncoming]). Se si
   * sta già chiedendo, si aggiunge a quello che aspetta.
   */
  internal fun receiveShare(text: String?, files: List<Uri>) {
    val quote = text?.let(SharedText::of)
    if (quote == null && files.isEmpty()) {
      notices.tryEmit(SHARED_NOTHING)
      return
    }
    val unsent = unsentHere()
    val temporary = state.value.temporary && !state.value.isBlank
    val share = IncomingShare(quote, files, unsent = unsent, temporary = temporary)
    val waiting = incomingShare.value
    if (waiting != null || unsent || temporary) incomingShare.value = waiting?.plus(share) ?: share else openInNewChat(share)
  }

  /** Vero se nel campo, o a voce, c'è qualcosa che una chat nuova farebbe perdere. */
  private fun unsentHere(): Boolean = departing != null || field?.let { it.all.isNotBlank() || it.editing != null } == true ||
    pendingAttachments.value.isNotEmpty() || sharedText.value != null || handoffDraft.value != null || landing.any { it.isActive } || dictating()

  /** Vero se la persona sta dettando in questa chat, o la sua voce sta ancora diventando testo. */
  private fun dictating(): Boolean {
    val track = runtime.liveTrack.value
    val live = runtime.state.value
    return preparingVoice.value || track.owner.surface == Surface.APP && track.owner.conversationId == track.app &&
      (live is AssistantState.Listening || live == AssistantState.Transcribing)
  }

  /** «Aggiungi qui»: quello che c'era resta, e quello che arriva si mette accanto. */
  internal fun addIncoming() {
    val share = incomingShare.getAndUpdate { null } ?: return
    share.text?.let { sharedText.value = sharedText.value?.plus(it) ?: it }
    attachShared(share.files)
  }

  /** «Apri una chat nuova»: la persona ha letto che cosa si perde. */
  internal fun openIncoming() {
    incomingShare.getAndUpdate { null }?.let(::openInNewChat)
  }

  /** Il foglio si chiude senza scegliere: qui non cambia niente, e quello che era arrivato si scarta. */
  internal fun discardIncoming() {
    incomingShare.value = null
  }

  private fun openInNewChat(share: IncomingShare) {
    newConversation()
    sharedText.value = share.text
    attachShared(share.files)
  }

  /** Il testo citato porta con sé la sua provenienza, i file no: per loro la ricorda la bozza. */
  private fun attachShared(files: List<Uri>) {
    if (files.isEmpty()) return
    markNextShare()
    // Un file lento può arrivare quando la domanda è già partita: la bozza torna condivisa con lui.
    landing = landing.filter { it.isActive } + files.map { file -> viewModelScope.launch { if (attachNow(file)) markNextShare() } }
  }

  /** I file condivisi che si stanno ancora leggendo: con una chat nuova si perderebbero anche loro. */
  private var landing = emptyList<kotlinx.coroutines.Job>()

  /** La bozza è partita con la provenienza [source]: torna della persona, se nel vassoio non resta un file che può essere di altri. */
  private fun draftLeft(source: String) {
    if (draftSource == source && pendingAttachments.value.isEmpty()) draftSource = SOURCE_APP
  }

  /** Vero se [message] porta il testo di un'altra app: chi lo corregge ha davanti anche parole non sue. */
  internal fun fromAnotherApp(message: Message): Boolean =
    SharedMessageProvenance(context).isShared(message.conversationId, message.id) ||
      (state.value.conversation?.source == SOURCE_SHARE && message.parentId == null)

  internal fun removeShared() {
    sharedText.value = null
  }

  /** «Riassumi», «Traduci» o «Spiega» sul testo in attesa. Una chiamata sola: la lingua si riconosce qui. */
  internal suspend fun askShared(ask: SharedAsk, onStarted: () -> Unit = {}): Boolean {
    val waiting = sharedText.value ?: return false
    val question = withContext(Dispatchers.Default) { ask.question(waiting.text) }
    return sharedText.value === waiting && send(question, onStarted = onStarted)
  }

  /** I plugin fra cui scegliere: le categorie del catalogo, app collegate e aree del telefono. */
  val plugins: StateFlow<List<PluginOption>> = registryHolder.catalog
    // F12.pampai.2a: le altre app collegate sono differite (fuori da `categories`), ma restano plugin sceglibili.
    .map { catalog -> (catalog.categories + catalog.deferredCategories).map { PluginOption(it.id, it.label, it.hint) } }
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  /**
   * F12.pampai.6b3 (§ 4) · L'ultima chat non temporanea **per `updatedAtMillis`**, per «Riprendi l'ultima chat» della pagina
   * vuota. Non la prima della lista: `observeAll` mette prima le fissate. Lo stesso flusso di Room che c'e' gia', senza una
   * query nuova, raccolto solo mentre la pagina vuota lo guarda.
   */
  private val history = conversations.chatRows(runtime)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatRows())
  internal val recent = history.map { it.copy(saved = recentChats(it.saved)) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatRows())
  val unread get() = runtime.replies.unread

  val lastChatId: StateFlow<Long?> = history
    .map { list -> list.saved.maxByOrNull { it.updatedAtMillis }?.id }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  /** F12.pampai.6b3 (§ 4, N-1) · I domini delle app collegate montate, per il suggerimento delle app della pagina vuota. */
  val connectedDomains: StateFlow<List<String>> = registryHolder.catalog
    .map { catalog -> catalog.rawSets.map { it.catalog.domain } }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), registryHolder.catalog.value.rawSets.map { it.catalog.domain })

  val thinkingAuto: StateFlow<Boolean> = pampaiSettings.settings
    .map { it.thinkingAuto }
    .stateIn(viewModelScope, SharingStarted.Eagerly, true)

  /**
   * F12.pampai.6c (C7) · Il suggerimento della prima volta su «Cosa vuoi fare» e' gia' stato mostrato (DataStore,
   * `composer_actions_hint_seen`). Di serie vero finche' le impostazioni non sono lette: il suggerimento non lampeggia.
   */
  val actionsHintSeen: StateFlow<Boolean> = pampaiSettings.settings
    .map { it.composerActionsHintSeen }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, true)

  /** F12.pampai.6c (C7) · Il suggerimento della prima volta e' comparso: non torna piu'. */
  fun markActionsHintSeen() {
    viewModelScope.launch { runCatching { pampaiSettings.markComposerActionsHintSeen() } }
  }

  /** F12.pampai.6b3 (tappa 8, § 3.6–3.7, P-46) · Interruttore «Suggerimenti dopo la risposta», letto reattivamente dalla chat. */
  val followUpsEnabled: StateFlow<Boolean> = pampaiSettings.settings
    .map { it.followUps }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, true)

  /** F12.pampai.7b · Id della conversazione attiva nel runtime (gia' valorizzato al fotogramma 0 prima che Room emetta). */
  internal val activeChatId: StateFlow<Long?> get() = runtime.activeConversationId

  /** F12.pampai.7b · Istantanea delle tessere «Oggi» nella pagina vuota (caricate senza modello). */
  private val _today = MutableStateFlow(TodaySnapshot.EMPTY)
  val today: StateFlow<TodaySnapshot> = _today.asStateFlow()

  /**
   * F12.pampai.7b · Sezioni abilitate per «Oggi» (`null` prima della prima emissione reale di DataStore, cosi'
   * a freddo non parte alcun caricamento ridondante coi default). Alla disattivazione di una sezione pota subito `_today`.
   */
  val todaySections: StateFlow<Set<String>?> = pampaiSettings.settings
    .map<PampaiSettings, Set<String>?> { it.todaySections }
    .distinctUntilChanged()
    .onEach { sections ->
      if (sections != null) {
        _today.update { it.filterSections(sections) }
      }
    }
    .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private val todayGeneration = java.util.concurrent.atomic.AtomicLong(0L)
  private var todayJob: kotlinx.coroutines.Job? = null

  private fun clearToday() {
    todayGeneration.incrementAndGet()
    todayJob?.cancel()
    todayJob = null
    _today.value = TodaySnapshot.EMPTY
  }

  private fun TodaySnapshot.filterSections(allowed: Set<String>): TodaySnapshot {
    if (tiles.isEmpty()) return this
    val kept = tiles.filter { it.section in allowed }
    return when {
      kept.size == tiles.size -> this
      kept.isEmpty() -> TodaySnapshot.EMPTY
      else -> copy(tiles = kept)
    }
  }

  /**
   * F12.pampai.7b · Aggiorna la striscia «Oggi» per la pagina vuota:
   * - incrementa [todayGeneration] e cancella qualunque lettura precedente in volo;
   * - su `locked`, chat temporanea o conversazione gia' attiva (anche sul fotogramma 0 prima che Room emetta)
   *   azzera subito `_today` senza toccare [todayBriefing] (0 chiamate);
   * - pota subito eventuali tessere appartenenti a sezioni appena disattivate prima del ricaricamento asincrono;
   * - pubblica lo snapshot solo se la generazione coincide ancora e la pagina e' ancora vuota/non temporanea.
   */
  fun refreshToday(locked: Boolean, temporary: Boolean, force: Boolean = false) {
    val gen = todayGeneration.incrementAndGet()
    todayJob?.cancel()
    todayJob = null
    val hasActiveConversation = runtime.activeConversationId.value != null || state.value.conversation != null
    val isTemporary = temporary || temporaryNext.value || state.value.conversation?.temporary == true
    if (locked || isTemporary || hasActiveConversation) {
      _today.value = TodaySnapshot.EMPTY
      return
    }
    val sections = todaySections.value
    if (sections != null) {
      if (sections.isEmpty()) {
        _today.value = TodaySnapshot.EMPTY
        return
      }
      _today.update { it.filterSections(sections) }
    }
    val briefing = todayBriefing ?: run {
      _today.value = TodaySnapshot.EMPTY
      return
    }
    todayJob = viewModelScope.launch {
      val snapshot = try {
        briefing.get().load(locked = false, temporary = false, force = force)
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (_: Exception) {
        TodaySnapshot.EMPTY
      }
      if (gen == todayGeneration.get() &&
        runtime.activeConversationId.value == null &&
        state.value.conversation == null &&
        !temporaryNext.value
      ) {
        val allowed = todaySections.value
        _today.value = if (allowed != null) snapshot.filterSections(allowed) else snapshot
      }
    }
  }

  fun setPlugin(id: String?) {
    plugin.value = id
    val conversationId = runtime.activeConversationId.value ?: return
    viewModelScope.launch { conversations.setPlugin(conversationId, id) }
  }

  fun toggleDeepNext() {
    deepNext.value = !deepNext.value
  }

  fun setThinkingAuto(auto: Boolean) {
    viewModelScope.launch { pampaiSettings.setThinkingAuto(auto) }
  }

  private val voicePreparation = VoicePreparation(viewModelScope)
  val preparingVoice = voicePreparation.preparing

  private val pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
  // Le richieste consegnate al campo con la X. Servono anche a togliere dal vassoio le foto di una chat
  // appena cancellata, quando il runtime ha già dimenticato la domanda. Android salva solo i gettoni.
  private var taken = emptyList<QueuedRequest>()
    set(value) {
      field = value
      savedStateHandle[KEY_TAKEN] = value.map { it.token }.toLongArray()
    }
  private val contextEstimate = MutableStateFlow<ContextEstimate?>(null)

  private fun queued(item: dev.pampa.pampai.core.assistant.runtime.QueuedRequest): QueuedQuestion {
    val r = item.request
    return QueuedQuestion(r.question, r.attachments, r.conversationId, r, item.token, item.ended)
  }

  /** Quando rileggere dalla traccia le domande in coda e non partite. */
  private val queue = runtime.liveTrack.map { it.unsent + it.queued }.distinctUntilChanged()
  private val _queuedStarts = MutableStateFlow(0L)
  /** F12.pampai.6b3 (tappa 7, § 2.3) · Cresce quando una domanda in coda parte davvero (mai su X o Stop). */
  val queuedStarts: StateFlow<Long> = _queuedStarts
  // Separate from composerEpoch: hiding/Stop invalidates work without clearing the visible draft.
  @Volatile private var textPreparationGeneration = 0L
  private var chatVisible = false
  /**
   * Chi risponde e quanto ci pensa, dal composer.
   *
   * Scrivono le impostazioni vere, non un'eccezione per questa conversazione: chi cambia modello
   * a meta' chat lo fa perche' ha cambiato idea su quale vuole, non per un messaggio solo.
   */
  fun useProvider(provider: ProviderId) {
    viewModelScope.launch {
      val order = settingsStore.current().chatOrder
      settingsStore.setChatOrder(listOf(provider) + order.filter { it != provider })
    }
  }

  fun setThinking(level: ThinkingLevel) {
    viewModelScope.launch {
      settingsStore.setThinking(level)
      // PA-12: il livello scelto dal composer e' una scelta esplicita dell'utente.
      pampaiSettings.markThinkingExplicit()
    }
  }

  private val conversationFlow = runtime.activeConversationId.flatMapLatest { id ->
    if (id == null) {
      flowOf(Triple<Conversation?, List<Message>, List<Run>>(null, emptyList(), emptyList()))
    } else {
      // Un database che smette di rispondere non fa cadere la chat: mostra il vuoto, l'avviso e' alla radice.
      combine(
        conversations.observeConversation(id),
        conversations.observeMessages(id),
        conversations.observeRuns(id),
        combine(memory.observeNotices(), memory.observePending(), memory.observeMemories()) { n, p, all -> MemoryCards(n, p, all) },
      ) { c, m, r, cards ->
        val synced = m.map { msg -> if (msg.memoryNotices.isEmpty()) msg else msg.copy(memoryNotices = msg.memoryNotices.map(cards::sync)) }
        Triple(c, synced, r)
      }.survivingDatabaseErrors(Triple(null, emptyList(), emptyList()), "chat $id")
    }
  }

  /**
   * Le card della memoria in chat contro lo stato durevole della cassaforte (F12.pampai.3, C10, Sol M9 + Opus P7).
   * Gli avvisi vivi del book valgono per primi; dopo un riavvio il book non li ha piu', e allora:
   * - una domanda («Ricorda / No») che non e' piu' fra quelle in attesa si chiude (ha avuto risposta altrove o e' scaduta);
   * - un «Ho ricordato» il cui ricordo non c'e' piu' (dimenticato dalla pagina Memoria, «Dimentica tutto») perde «Annulla».
   * Con la cassaforte illeggibile (o non ancora aperta) le card restano come sono salvate: non si chiude niente alla cieca.
   */
  private inner class MemoryCards(
    live: List<AiMemoryNotice>,
    pending: List<AiMemoryNotice>,
    memories: List<dev.antigravity.fluidengine.ai.memory.AiMemory>?,
  ) {
    private val byId = live.associateBy { it.id }
    private val pendingIds = pending.mapTo(HashSet()) { it.id }
    private val memoryById = memories?.associateBy { it.id }
    private val durable = memories != null && memory.currentVaultProblem() == null

    fun sync(persisted: PersistedMemoryNotice): PersistedMemoryNotice {
      // N6: le card della personalità vivono nella cassaforte dedicata, non nel book della memoria.
      if (persisted.isPersonality || persisted.isSettingChange) return persisted
      byId[persisted.id]?.let { return PersistedMemoryNotice.from(it, persisted.statusNote) }
      if (!durable) return persisted
      val notice = persisted.toNotice()
      return when {
        notice.asking && persisted.id !in pendingIds -> persisted.copy(stale = true)
        notice.canUndo && memoryById != null -> {
          val current = persisted.memoryId?.let { memoryById[it] }
          when {
            current == null -> persisted.copy(undone = true)
            // R10: se il ricordo e' stato corretto, dopo riavvio «Annulla» verrebbe rifiutato per revisione cambiata.
            current.edited || current.text != persisted.text -> persisted.copy(stale = true)
            else -> persisted
          }
        }
        else -> persisted
      }
    }
  }

  /**
   * F12.pampai.6b2-bis (§ 6.8) · Da quale chat e' nata quella aperta: dalla sua riga e, se la chat di partenza c'e' ancora,
   * dalla sua (un cambio di nome o la cancellazione si vedono subito).
   */
  private val forkOriginFlow = runtime.activeConversationId.flatMapLatest { id ->
    if (id == null) flowOf(null)
    else dev.pampa.pampai.core.assistant.db.ForkOrigin.observe(conversations.observeConversation(id), conversations::observeConversation)
      .survivingDatabaseErrors(null, "ramo $id")
  }

  /**
   * Giro 3 (N-E, N-T1) · Il ritorno alla copia: (la copia, la sua chat di partenza), scritto da [openForkOrigin]. Vale solo
   * finche' la chat aperta e' quella di partenza e la copia c'e' ancora; aprire un'altra chat, o una chat nuova, lo toglie.
   */
  private val branchReturn = MutableStateFlow<Pair<Long, Long>?>(null)

  private val returnsToBranchFlow = combine(branchReturn, runtime.activeConversationId) { back, active -> back?.takeIf { it.second == active } }
    .distinctUntilChanged()
    .flatMapLatest { back ->
      if (back == null) flowOf(false)
      else conversations.observeConversation(back.first).map { it != null }.survivingDatabaseErrors(false, "ritorno al ramo ${back.first}")
    }

  // La riserva passa da qui e non da un flow suo: e' un dettaglio dello stesso menu che mostra
  // chiavi e cataloghi, e `distinctUntilChanged` evita di ricomporre la chat per ogni altra
  // impostazione di PampAI che cambia.
  private val settingsFlow = combine(
    settingsStore.settings,
    keyStore.states,
    catalogs.catalogues,
    pampaiSettings.settings.map { it.failoverEnabled }.distinctUntilChanged(),
  ) { s, k, c, f -> ChatSettings(s, k, c, f) }

  /**
   * Lo stato del runtime che questa chat puo' mostrare, con un freno mentre scrive.
   *
   * Il padrone si legge da `liveTrack`, un valore solo scritto in un colpo: tre flussi separati si
   * potevano vedere a meta' di un cambio. La chat mostra il lavoro vivo solo se e' sulla
   * conversazione aperta: una domanda dell'app finita in un'altra conversazione ("Nuova chat" a
   * meta' risposta) non lascia una bolla nella chat nuova. Il lavoro dell'overlay si vede solo se
   * la sua conversazione e' questa (il gesto "espandi"), e mai il suo ascolto: quello e' della
   * barra dell'overlay.
   *
   * Il freno: ogni token che arriva e' un nuovo `Answering`, e ogni `Answering` ricompone la
   * risposta e la ri-analizza come Markdown. Su un testo lungo sono centinaia di analisi al
   * secondo, e si vede: lo scorrimento scatta e la tastiera arranca. Uno `StateFlow` tiene da se'
   * solo l'ultimo valore mentre chi lo legge e' fermo, e si sta fermi 66 ms soltanto dopo un
   * `Answering`: gli altri stati passano subito.
   */
  private val tracked = combine(runtime.state, runtime.liveTrack) { s, track ->
    val live = track.live ?: s
    (if (owns(track, live)) live else AssistantState.Idle) to track
  }.distinctUntilChanged()
  private val ownedState = tracked.map { it.first }
    .distinctUntilChanged()

  private data class LiveAnswer(
    val state: AssistantState = AssistantState.Idle,
    val steps: List<AiStatusStep> = emptyList(),
    val story: Boolean = false,
    val conversationId: Long? = null,
    val page: PageId? = null,
  )

  // I passi appartengono al turno, anche se si passa da una chat occupata a un'altra occupata.
  private val liveAnswer = run {
    val histories = linkedMapOf<Long?, LiveSteps>()
    tracked.map { (state, track) ->
      // Se il filtro ha nascosto un turno, Idle descrive la pagina visitata. Non chiude i passi del turno nascosto.
      if (!owns(track, state)) return@map LiveAnswer(conversationId = track.app, page = track.page)
      val steps = histories.getOrPut(track.token) { LiveSteps(::toolApp) }
      if (histories.size > 12) histories.remove(histories.keys.first())
      steps.onState(state)
      LiveAnswer(state, if (state.isBusy) steps.steps else emptyList(), state != AssistantState.Idle && steps.story, track.app, track.page)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LiveAnswer())
  }

  /** L'orologio di parete per [ChatUiState.liveFailedAtMillis]: le prove lo cambiano. */
  internal var wallClock: () -> Long = System::currentTimeMillis

  /** Giro 2 · L'ora in cui la domanda viva e' fallita, presa una volta al primo `Failed` (null se non e' fallita). */
  private val liveFailedAtFlow: StateFlow<Long?> = run {
    var seen: AssistantState? = null
    var at: Long? = null
    ownedState.map { state ->
      if (state is AssistantState.Failed) {
        if (state != seen || at == null) at = wallClock()
      } else {
        at = null
      }
      seen = state
      at
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, null)
  }

  /** L'app collegata di uno strumento, per l'icona del passo; null per gli strumenti di PampAI. */
  fun toolApp(name: String): dev.antigravity.fluidengine.ai.orchestrator.AiStatusToolApp? =
    runCatching { registryHolder.catalog.value.toolApp(name) }.getOrNull()

  /** Il pacchetto di un'app collegata dal nome che le tracce salvano. */
  fun appPackage(label: String): String? = runCatching { registryHolder.catalog.value.appPackage(label) }.getOrNull()

  private val throttledState = combine(liveAnswer, runtime.liveTrack) { answer, track ->
    if (answer.page?.isSame(track.page) == true || track.app == answer.conversationId && owns(track, answer.state)) answer else LiveAnswer()
  }.distinctUntilChanged().transform { answer ->
    emit(answer)
    if (answer.state is AssistantState.Answering) delay(66)
  }

  val state: StateFlow<ChatUiState> = combine(
    conversationFlow,
    throttledState,
    runtime.pendingConfirmation,
    settingsFlow,
    combine(
      pendingAttachments,
      combine(contextEstimate, engine.turnContextsByChat, runtime.activeConversationId) { estimate, turns, id -> estimate to id?.let(turns::get) },
      temporaryNext,
      runtime.state.map { it.isBusy }.distinctUntilChanged(),
      queue,
    ) { a, c, t, b, _ -> ComposerInputs(a, c.first, c.second, t, b) },
  ) { (conversation, messages, runs), answer, pending, chat, inputs ->
    // Id della chat, risposta viva e coda arrivano da flussi diversi. Quando una chat nuova prende il suo id, quello che
    // era della pagina resta: senza, per un attimo la pagina si crederebbe vuota e tornerebbe quella iniziale.
    val track = runtime.liveTrack.value
    val selected = track.app
    val here = conversation == null || conversation.id == selected
    val arrived = answer.takeIf { (it.conversationId == selected || it.page?.isSame(track.page) == true) && here } ?: LiveAnswer()
    // Coda, non partite e turno al lavoro si leggono insieme dalla traccia: una domanda sta sempre in un posto solo. La risposta
    // viva passa da un flusso più lento: se è rimasta indietro vale la traccia.
    val now = track.live
    val (live, steps, story) = when {
      arrived.state.isBusy && now == AssistantState.Idle -> LiveAnswer()
      !arrived.state.isBusy && here && now?.isBusy == true && owns(track, now) -> LiveAnswer(now)
      else -> arrived
    }
    ChatUiState(
      page = track.page,
      conversation = conversation,
      messages = messages,
      runs = runs.associateBy { it.messageId },
      live = live.takeIf { it != AssistantState.Idle },
      liveSteps = steps,
      liveStory = story,
      pending = (live as? AssistantState.AwaitingConfirmation)?.confirmation?.takeIf { it == pending },
      settings = chat.settings,
      keys = chat.keys,
      catalogues = chat.catalogues,
      context = inputs.turn?.takeIf { live.isBusy && it.conversationId == conversation?.id }?.estimate ?: inputs.context,
      attachments = inputs.attachments,
      failoverEnabled = chat.failoverEnabled,
      // Prima della prima domanda la conversazione non c'e' ancora: vale la scelta del menu "+".
      temporary = conversation?.temporary ?: inputs.temporary,
      busyElsewhere = (inputs.busy && live == AssistantState.Idle) || track.queued.isNotEmpty(),
      queued = track.queued.map(::queued),
      unsent = track.unsent.map(::queued),
    )
  }.combine(runtime.modelSelection.state) { ui, selection -> ui.copy(modelSelection = runtime.modelSelection, selection = selection) }
    .combine(liveFailedAtFlow) { ui, at -> ui.copy(liveFailedAtMillis = at?.takeIf { ui.live is AssistantState.Failed }) }
    .combine(forkOriginFlow) { ui, origin -> ui.copy(forkOrigin = origin) }
    .combine(returnsToBranchFlow) { ui, back -> ui.copy(returnsToBranch = back) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

  val micLevel = runtime.micLevel
  val lastMode = runtime.lastMode
  val sttState = runtime.sttState

  /** Le parole mentre si parla: le raccoglie solo la riga della voce del composer, non la pagina. */
  val runtimePartial = runtime.partialTranscript

  /**
   * Gli esiti degli ascolti partiti dall'app. Quelli dell'overlay (il tasto di accensione sopra
   * un'altra app) non sono di questa chat: prima un silenzio nella sessione metteva il cursore nel
   * campo dell'app rimasta dietro.
   */
  val voiceEvents: Flow<VoiceEvent> = runtime.voiceEvents.filter { runtime.liveOwner.value.surface == Surface.APP }
  val speaking = runtime.speaking

  /** I fatti della domanda in corso (attese dell'engine, conferme, strumenti), per il riprovo da solo. */
  private val turnFacts = linkedMapOf<Long?, LiveQuestionFacts>()

  /** Quanto dura un secondo del conto del riprovo: le prove lo accorciano. */
  internal var autoRetryPause: suspend (Long) -> Unit = { delay(it) }
  private val retryClock = AutoRetryClock(viewModelScope) { autoRetryPause(it) }

  /**
   * Le domande il cui riprovo da solo e' gia' andato (l'id della domanda): una volta sola per domanda. Giro 1: si segna
   * quando il riprovo scatta davvero, o quando la persona tocca «Annulla»; un conto fermato da una rotazione, dall'app che va
   * dietro o da un'altra conversazione non lo consuma.
   */
  private val retriedQuestions = HashSet<Long>()

  /** F12.pampai.6b1 (§ 6.3) · Il conto del riprovo da solo sotto la risposta fallita, o null. */
  val autoRetry: StateFlow<AutoRetryCountdown?> get() = retryClock.state

  /** «Annulla» sotto il conto del riprovo: la persona non vuole il riprovo, e per questa domanda non riparte. */
  fun cancelAutoRetry() {
    retryClock.state.value?.questionId?.let { retriedQuestions += it }
    retryClock.cancel()
  }

  /**
   * Una risposta appena fallita: se e' un limite che l'engine non ha aspettato (§ 6.3), parte il conto e a zero la stessa
   * strada di «Riprova» ([regenerate]: `strictToolExecution` e tutto il resto). Il messaggio fallito e' gia' su disco:
   * l'engine lo chiude prima di pubblicare `Failed`.
   */
  /**
   * F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 3) · Una risposta appena fallita qui: prima la frase per TalkBack, con i
   * servizi gia' al limite per la domanda ([limitedFor]: la stessa frase della bolla), poi il riprovo da solo
   * ([considerAutoRetry]). Una coroutine sola, cosi' l'ordine resta quello di prima: la frase dell'errore, poi il conto.
   */
  private fun onLiveFailed(failed: AssistantState.Failed, facts: LiveQuestionFacts) {
    val conversationId = runtime.activeConversationId.value
    val waits = facts.engineWaits
    val asked = facts.confirmationAsked
    val tools = facts.tools.toList()
    val failure = AriaFailures.classify(failed)
    viewModelScope.launch {
      // Giro 1 (Opus 6): l'ultima risposta di Aria della conversazione aperta.
      val last = conversationId?.let { id -> runCatching { conversations.observeMessages(id).first() }.getOrNull() }
        ?.lastOrNull { it.role == MessageRole.ASSISTANT }
      announce.tryEmit(AssistantTexts.failure(failure, limitedFor(conversationId, last), inChat = true))
      if (conversationId != null) considerAutoRetry(conversationId, failure, last, waits, asked, tools)
    }
  }

  /**
   * I servizi gia' al limite per la domanda di [answer]: quelli delle sue versioni ([limitedProviders]) e i cambi di servizio
   * per un limite del suo passaggio, appena salvato (l'engine chiude la risposta prima di pubblicare `Failed`).
   */
  private suspend fun limitedFor(conversationId: Long?, answer: Message?): Set<dev.antigravity.fluidengine.ai.provider.ProviderId> {
    val question = answer?.parentId ?: return emptySet()
    val run = conversationId?.let { id -> runCatching { conversations.observeRuns(id).first() }.getOrNull() }
      ?.filter { it.messageId == answer.id }?.maxByOrNull { it.id }
    return limitedProviders.value[question].orEmpty() + AssistantTexts.limited(run?.switches.orEmpty())
  }

  private fun considerAutoRetry(
    conversationId: Long,
    failure: dev.pampa.pampai.core.assistant.chat.AriaFailure,
    last: Message?,
    waits: Int,
    asked: Boolean,
    tools: List<String>,
  ) {
    // Senza un limite da riprovare non serve nemmeno guardare il messaggio.
    if (AutoRetryPolicy.delaySec(failure, waits, acted = false, visible = true, retried = false) == null) return
    run {
      // Giro 1 (Opus 6): l'ultima risposta di Aria, e solo se e' lei quella fallita. Mai una risposta fallita di prima: il
      // conto partirebbe sotto di lei e «Riprova» aprirebbe un ramo nuovo nella conversazione.
      val message = last?.takeIf { it.status == MessageStatus.FAILED } ?: return
      val questionId = message.parentId ?: message.id
      val registry = registryHolder.catalog.value.registry
      val acted = asked || message.receipts.isNotEmpty() || tools.any { registry.find(it)?.isAction == true }
      val visible = chatVisible && runtime.appInForeground && runtime.activeConversationId.value == conversationId
      val seconds = AutoRetryPolicy.delaySec(failure, waits, acted, visible, retried = questionId in retriedQuestions) ?: return
      // Nel frattempo e' ripartito qualcosa (una domanda nuova, «Riprova»): niente conto.
      if (runtime.state.value !is AssistantState.Failed) return
      retryClock.start(message.id, seconds, questionId, onFire = {
        if (chatVisible && runtime.activeConversationId.value == conversationId && !runtime.isBusy) {
          retriedQuestions += questionId
          // Decisione del 10/12: un tick quando Aria riprova.
          emitHaptic(FluidHapticEvent.WaitTick)
          // F12.pampai.6b2, giro 1 di correzioni (nota 6): se la domanda fallita era una variante di «Rigenera ▾», il riprovo
          // rifa' la stessa variante sulla stessa risposta d'origine, non «Di nuovo» sulla fallita.
          val variant = askedVariant?.takeIf { it.questionId == questionId }
          if (variant != null) regenerateNow(variant.source, rewrite = variant.rewrite) else regenerateNow(message)
        }
      })
      // Decisione del 10/12: un tick quando l'attesa comincia, nessuno a ogni secondo. D-4 (10/12): non subito dopo l'errore.
      emitWaitStart()
      // Giro 2 (Sonnet 4, 5): TalkBack lo sente una volta, dopo la frase dell'errore.
      announce.tryEmit(autoRetrySpoken(seconds))
    }
  }

  /**
   * F12.pampai.6b2, giro 1 di correzioni (nota 6 della verifica della logica) · L'ultima variante di «Rigenera ▾» chiesta:
   * la domanda, la risposta d'origine e la variante. Se finisce in un limite e parte il riprovo da solo, il riprovo rifa'
   * **la stessa variante** sulla risposta d'origine (prima mandava «Di nuovo» sulla fallita: arrivava una risposta lunga quanto
   * la prima, che l'utente non aveva chiesto, e N-15 ne toglieva ogni traccia). «Di nuovo», «Riprova» e «Usa ‹servizio›»
   * toccati a mano la dimenticano: li' sceglie l'utente, e «Riprova» resta senza varianti (§ 1.2).
   */
  private data class AskedVariant(val questionId: Long, val source: Message, val rewrite: dev.pampa.pampai.core.assistant.runtime.AnswerRewrite)

  private var askedVariant: AskedVariant? = null

  /** L'orologio dei colpi (monotono), per la regola di D-4: le prove lo cambiano. */
  internal var hapticClock: () -> Long = android.os.SystemClock::uptimeMillis

  /** Quando e' suonato l'ultimo `Error` ([hapticClock]). */
  private var lastErrorAt = Long.MIN_VALUE / 2

  /**
   * F12.pampai.6b2 (D-4 di Alessio, 10/12) · Il tick d'inizio di un'attesa: il conto del riprovo da solo, o un'attesa
   * dell'engine. **Non suona** se un `Error` e' suonato da meno di [ERROR_QUIET_MS]: l'engine fonde solo i colpi di controllo
   * (`FluidHapticPatterns.coalescible`), un esito e un tick continuo passano tutti e due, e il vibratore puo' troncare il
   * primo per suonare il secondo. Un colpo solo, quello d'errore. Il tick di quando Aria riprova resta.
   */
  private fun emitWaitStart() {
    if (hapticClock() - lastErrorAt < ERROR_QUIET_MS) return
    emitHaptic(FluidHapticEvent.WaitTick)
  }

  /**
   * F12.pampai.6b1 (C10, § 7.1) · Il tracker dell'engine vive qui, non nella composizione: dice «una volta» per istanza, e
   * con `Failed` da' `Error` a ogni chiamata. Il primo stato visto quando il ViewModel nasce gli arriva in silenzio, poi
   * solo gli stati che cambiano davvero: tornare dalle impostazioni, ruotare o riaprire l'app non rivibra.
   */
  private val tracker = FluidAssistantHapticTracker()
  private val haptic = MutableSharedFlow<ReplyEvent>(extraBufferCapacity = 32)
  internal val replyEvents: Flow<ReplyEvent> = haptic

  /** Gli eventi aptici della chat: la chat li suona solo in primo piano (`ReplyHaptics`), e chi non c'e' li perde. */
  val hapticEvents: Flow<FluidHapticEvent> = haptic.map { it.event }

  /** Quanti eventi aptici il ViewModel ha emesso da quando e' nato: per le prove («il primo stato non suona»). */
  internal var hapticsEmitted: Int = 0
    private set

  private fun emitHaptic(event: FluidHapticEvent) {
    if (event == FluidHapticEvent.Error) lastErrorAt = hapticClock()
    hapticsEmitted++
    haptic.tryEmit(ReplyEvent(reply.value.id, event))
  }

  private val announce = MutableSharedFlow<String>(extraBufferCapacity = 8)

  /**
   * Giro 2 (Sonnet 5) · Le frasi che TalkBack dice da sola, una volta: «Risposta pronta.», la frase di un errore, il conto del
   * riprovo quando comincia. La chat le annuncia solo in primo piano e solo con TalkBack acceso (`ChatAnnouncer`).
   */
  val announcements: Flow<String> = announce

  /**
   * Quanto aspetta l'engine fra l'ultimo secondo dell'attesa e la nuova richiesta (`AiOrchestrator`: `delay(1_000)` dopo
   * `WaitingRateLimit(…, 1)`). Le prove lo cambiano.
   */
  internal var engineRetryPause: suspend () -> Unit = { delay(1_000L) }

  /**
   * Il testo della risposta che sta arrivando qui (null quando non risponde), senza il freno della lista: per il tick.
   * Correzioni dopo il collaudo (§ «I tick per carattere»): anche il testo finale di `Done` ([replyTextOf]), ma solo dopo uno
   * stato occupato visto in questa visita. Lo pubblica il tracker prima del colpo di fine risposta.
   */
  private val reply = MutableStateFlow(ReplySample(ReplyId(), null))
  internal val replySamples: StateFlow<ReplySample> = reply
  val answeringText: StateFlow<String?> = reply.map { it.text }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  /** «Vibrazione mentre scrive» (DC-1b). */
  val typingHaptics: StateFlow<dev.pampa.pampai.core.assistant.settings.TypingHaptics> = pampaiSettings.settings
    .map { it.typingHaptics }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, dev.pampa.pampai.core.assistant.settings.TypingHaptics.Auto)

  /**
   * F12.pampai.6b1 (§ 5.2) · Il consiglio del modello, una volta: quando la persona non ha mai scelto, non e' gia' comparso e
   * Aria ha gia' dato almeno 5 risposte (lette all'apertura della chat). Comparso, resta per questa visita della chat anche se
   * e' gia' segnato come mostrato; «Scegli» e «No, grazie» lo tolgono per sempre.
   */
  private val answeredOnOpen = MutableStateFlow(0)

  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 5) · La risposta sotto cui il consiglio e' comparso: ci resta finche' non
   * si tocca un suo tasto o non si chiude la chat, e **non passa mai a una risposta nuova** (prima seguiva «l'ultima
   * risposta» e si spostava sotto ogni risposta nuova per tutta la visita). Null: non e' ancora comparso in questa visita.
   */
  private val tipAnchor = MutableStateFlow<Long?>(null)
  private val tipClosed = MutableStateFlow(false)

  /** Giro 1 (Opus 5): mai nelle chat temporanee (quella aperta, o la prossima scelta dal menu «+»). */
  private val temporaryOpen = combine(runtime.activeConversationId, temporaryNext) { id, next -> id to next }
    .flatMapLatest { (id, next) ->
      if (id == null) kotlinx.coroutines.flow.flowOf(next)
      else conversations.observeConversation(id).map { it?.temporary ?: next }
    }
    .distinctUntilChanged()

  val modelTip: StateFlow<Boolean> = combine(settingsStore.settings.map { it.modelStyle }, answeredOnOpen, tipAnchor, tipClosed, temporaryOpen) { choice, answers, anchor, closed, temporary ->
    !closed && !temporary && (anchor != null || dev.antigravity.fluidengine.aiui.chat.FluidModelTip.shouldShow(choice, answers))
  }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, false)

  /** La risposta che tiene il consiglio in questa visita (vedi [tipAnchor]); null finche' non e' comparso. */
  val modelTipAnchor: StateFlow<Long?> = tipAnchor

  /**
   * Il consiglio e' comparso sotto [messageId]: resta legato a lei, e si segna una volta (`tipShown`). La scrittura non si
   * ferma se la chat si chiude subito dopo (un riavvio non deve trovarlo «mai mostrato»).
   */
  fun onModelTipShown(messageId: Long) {
    if (tipAnchor.value != null) return
    tipAnchor.value = messageId
    markTipShown()
  }

  /** «Scegli» o «No, grazie»: il consiglio se ne va per sempre. */
  fun closeModelTip() {
    tipClosed.value = true
    markTipShown()
  }

  /** F12.pampai.6d · La riga delle notifiche in chat, o null se non c'è niente da chiedere ([AlertsOffer]). */
  val alertsRow: StateFlow<AlertsOffer.Row?> = alerts.row.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  /** Al ritorno in PampAI, anche dal dialogo: con le notifiche accese la riga sparisce e l'avanzamento si vede subito. */
  fun refreshAlerts() {
    alerts.refresh()
    runtime.alertsTurnedOn()
  }

  fun onAlertsRowSeen() = saveAlerts { alerts.seen() }

  /** Il «No» della riga, o il rifiuto nel dialogo di Android: PampAI non lo richiede più da sola. */
  fun answerAlerts(answer: AlertsAnswer) = saveAlerts { pampaiSettings.setAlertsAnswer(answer) }

  // Come `markTipShown`: chiudere la chat subito dopo non deve perdere la scelta.
  private fun saveAlerts(write: suspend () -> Unit) {
    viewModelScope.launch(kotlinx.coroutines.NonCancellable) {
      runCatching { write() }.onFailure { Log.w(TAG, "richiesta delle notifiche non salvata", it) }
    }
  }

  private fun markTipShown() {
    viewModelScope.launch(kotlinx.coroutines.NonCancellable) {
      // Giro 2 (N5): rilettura e scrittura sotto il lucchetto della scelta (`ModelStyleEdits`), come `FreeOnlyStartupStep`.
      runCatching { dev.pampa.pampai.core.assistant.settings.ModelStyleEdits.update(settingsStore) { it.copy(tipShown = true) } }
        .onFailure { Log.w(TAG, "consiglio del modello: tipShown non salvato", it) }
    }
  }

  /** «Va bene» della scelta guidata: lo stile con la stessa strada delle impostazioni ([applyModelStyleNow]). */
  fun applyModelStyle(choice: dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice) = viewModelScope.launch {
    dev.pampa.pampai.feature.assistant.settings.applyModelStyleNow(choice, settingsStore, keyStore, catalogs, pampaiSettings)
  }

  /**
   * I «Si'» del foglio della conferma in questa domanda che aspettano la loro azione. Giro 2 (Opus 1): il registro scrive la
   * riga `DISPATCHED` prima di eseguire lo strumento, e la conferma sta dentro lo strumento; quindi la ricevuta dell'azione da
   * confermare c'e' gia' **prima** del «Si'», con un esito provvisorio. Per questo l'aptica guarda solo le ricevute **chiuse**
   * (`ToolReceipt.settled`): il «Si'» si lega alla prima ricevuta di scrittura che si chiude dopo di lui, con qualunque esito,
   * e quella non suona. Ogni «Si'» ricorda le scritture ancora aperte al momento del tocco (fra queste c'e' la sua): se una di
   * loro si chiude, il «Si'» va a lei per prima; un'azione fidata partita dopo il «Si'» non e' fra le candidate e suona.
   * Con due scritture in parallelo nello stesso giro il legame resta un'euristica.
   *
   * F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 1) · Ogni «Si'» ricorda anche l'ora del tocco ([YesTap.atMillis]): uno
   * senza candidate (il raccoglitore non aveva ancora visto la sua scrittura) si lega solo a una scrittura **nata prima** del
   * tocco (`ToolReceipt.createdAtMillis`). Prima si legava alla prossima scrittura qualunque, anche un'azione fidata partita
   * dopo, e la zittiva.
   */
  private val pendingYes = ArrayList<YesTap>()

  /** Un «Si'» del foglio: le scritture aperte al momento del tocco e l'ora del tocco (orologio di parete). */
  private class YesTap(val candidates: Set<String>, val atMillis: Long)

  /** Le scritture della risposta viva ancora senza esito, come le ha viste l'ultima volta il raccoglitore delle ricevute. */
  private var openWrites: Set<String> = emptySet()

  /**
   * Giro 1 (Sonnet 4) · I servizi che sono gia' stati al limite per una domanda (l'id della domanda), dalle risposte fallite e
   * dai cambi di servizio salvati della conversazione aperta, anche delle versioni sorelle che non si vedono. Serve a
   * «Usa ‹servizio›» (che non propone un servizio gia' al limite) e alla frase «X e Y hanno raggiunto il limite» (solo se e'
   * vero).
   *
   * Giro 2 (Opus 3) · Un limite al minuto passa: dalla versione **piu' recente** della domanda che ha incontrato un limite
   * contano tutti (i cambi `RATE_LIMITED` e i fallimenti per limite); dalle versioni prima solo il limite del giorno. Cosi' un
   * limite al minuto di Gemini di dieci minuti fa non toglie «Usa Gemini» per sempre.
   */
  val limitedProviders: StateFlow<Map<Long, Set<dev.antigravity.fluidengine.ai.provider.ProviderId>>> = run {
    val parents = HashMap<Long, Message>()
    runtime.activeConversationId.flatMapLatest { id ->
      // Le risposte lette si tengono solo per la conversazione aperta.
      parents.clear()
      if (id == null) kotlinx.coroutines.flow.flowOf(emptyMap())
      else conversations.observeRuns(id).map { runs -> limitedByQuestion(runs, parents) }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
  }

  private suspend fun limitedByQuestion(runs: List<Run>, parents: HashMap<Long, Message>): Map<Long, Set<dev.antigravity.fluidengine.ai.provider.ProviderId>> {
    // Per ogni domanda le sue versioni che hanno incontrato un limite (o un cambio di servizio per un limite).
    val byQuestion = LinkedHashMap<Long, MutableList<Pair<Run, Message>>>()
    // Giro 1 di correzioni (nota 7): i limiti del giorno dei tentativi che N-15 ha tolto, salvati sulla risposta riuscita.
    val droppedDay = HashMap<Long, MutableSet<dev.antigravity.fluidengine.ai.provider.ProviderId>>()
    for (run in runs) {
      val switchedForLimit = run.switches.any { it.reason == dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED }
      if (!switchedForLimit && run.failure == null && run.dayLimitedBefore.isEmpty()) continue
      // La risposta del run, per la sua domanda e il suo esito: si legge una volta sola quando e' chiusa.
      val message = parents[run.messageId] ?: runCatching { conversations.message(run.messageId) }.getOrNull()?.also {
        if (it.status == MessageStatus.DONE || it.status == MessageStatus.FAILED || it.status == MessageStatus.CANCELLED) parents[run.messageId] = it
      } ?: continue
      val question = message.parentId ?: continue
      if (run.dayLimitedBefore.isNotEmpty()) droppedDay.getOrPut(question) { LinkedHashSet() } += run.dayLimitedBefore
      if (!switchedForLimit && run.failure == null) continue
      byQuestion.getOrPut(question) { ArrayList() } += run to message
    }
    val out = HashMap<Long, Set<dev.antigravity.fluidengine.ai.provider.ProviderId>>()
    droppedDay.forEach { (question, providers) -> out[question] = providers }
    for ((question, versions) in byQuestion) {
      val latest = versions.maxWith(compareBy<Pair<Run, Message>>({ it.first.startedAtMillis }, { it.first.id })).first
      val limited = LinkedHashSet<dev.antigravity.fluidengine.ai.provider.ProviderId>(droppedDay[question].orEmpty())
      for ((run, message) in versions) {
        val recent = run === latest
        if (recent) limited += run.switches.filter { it.reason == dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED }.map { it.from }
        val kind = message.failureKind ?: continue
        val provider = run.failure?.provider ?: run.provider ?: continue
        val failure = AriaFailures.classify(kind, run.failure, provider)
        if (failure.isLimit && (recent || failure.case == dev.pampa.pampai.core.assistant.chat.AriaFailureCase.LIMIT_DAY)) limited += provider
      }
      if (limited.isNotEmpty()) out[question] = limited
    }
    return out
  }

  /**
   * Una scrittura si e' appena chiusa: se un «Si'» la aspettava, si lega a lei e non suona di nuovo. Prima il «Si'» che
   * l'aveva fra le candidate (era aperta al momento del tocco), poi uno senza candidate (il raccoglitore non l'aveva ancora
   * vista aperta).
   */
  private fun bindYes(operation: String, createdAtMillis: Long): Boolean {
    val index = pendingYes.indexOfFirst { operation in it.candidates }.takeIf { it >= 0 }
      ?: pendingYes.indexOfFirst { it.candidates.isEmpty() && createdAtMillis <= it.atMillis }
    if (index < 0) return false
    pendingYes.removeAt(index)
    return true
  }

  init {
    runtime.pageAlive(this, true)
    // Android ha distrutto l'Activity e la ricrea: il testo torna nel campo con lei, quindi non deve restare anche come bolla.
    taken = savedStateHandle.get<LongArray>(KEY_TAKEN)?.toList().orEmpty().mapNotNull(runtime::takeAgain)
    taken.forEach { fillTray(it.request) }
    // F12.pampai.6b1 (§ 5.2): le risposte riuscite, una lettura all'apertura della chat.
    viewModelScope.launch { answeredOnOpen.value = runCatching { conversations.answeredCount() }.getOrDefault(0) }
    // R9: consegna eventuali card memoria rimaste nell'outbox all'apertura della chat, senza dover inviare domande.
    viewModelScope.launch { engine.replayOutboxOnce() }
    viewModelScope.launch {
      runtime.activeConversationId.collect { voicePreparation.cancel() }
    }
    // L'anello del contesto si rifa' quando cambia quello che partirebbe: la conversazione, gli allegati in attesa, il
    // modello scelto, e la fine di ogni domanda (il conto del servizio e' appena stato salvato con la risposta).
    viewModelScope.launch {
      val finished = runtime.state.filter { it is AssistantState.Done || it is AssistantState.Failed || it is AssistantState.Cancelled }
        .map { System.nanoTime() }.onStart { emit(0L) }
      var measuredFor: Long? = null
      val chosen = runtime.activeConversationId.flatMapLatest { id -> runtime.modelSelection.state.map { it.selected(id) }.distinctUntilChanged() }
      combine(runtime.activeConversationId, pendingAttachments, chosen, finished) { id, pending, _, _ -> id to pending }
        .collectLatest { (id, pending) ->
          // Durante il calcolo non lasciare a schermo il valore di un’altra chat.
          if (measuredFor != id) contextEstimate.value = null
          measuredFor = id
          val reading = try { engine.contextFor(id, pending) } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Exception) { null }
          contextEstimate.value = reading
        }
    }
    // F12.pampai.6b1 (§ 6.3): i fatti della domanda in corso, e il riprovo da solo quando fallisce per un limite che l'engine
    // non ha aspettato. Il primo stato visto quando il ViewModel nasce non conta: una risposta fallita prima non riparte.
    viewModelScope.launch {
      var previous: AssistantState? = null
      var previousTrack: LiveTrack? = null
      var first = true
      // Giro 2 (Opus 2): il tick «Aria riprova» di un'attesa dell'engine, quando la richiesta riparte davvero.
      var restartTick: kotlinx.coroutines.Job? = null
      var restartTicked = false
      tracked
        .distinctUntilChangedBy { (state, track) -> Triple(state, track.app, track.token) }
        .collect { (current, track) ->
          // Giro 1 (Opus 8): il primo stato di una conversazione appena aperta (da qualunque strada: cassetto, notifica,
          // overlay, con o senza `reset()`) arriva al tracker in silenzio, come il primo stato quando il ViewModel nasce:
          // tornando in una chat finita o fallita non si rivibra. Una chat nuova che nasce a meta' domanda (da nessun id al
          // suo) e' la stessa conversazione. Giro 2 (Opus 4): anche quando lo `StateFlow` salta lo stato al lavoro e arriva
          // insieme al nuovo id gia' fallito (`NO_KEYS`, che l'engine lancia prima di ogni chiamata): basta che prima, senza
          // id, si vedesse una domanda al lavoro.
          // Il primo id viene assegnato insieme al proprietario, anche se la fine è già in attesa.
          // Dal foglio vuoto si può anche riaprire una risposta altrui ancora in corso.
          val bornHere = previousTrack?.app == null && previousTrack?.owner?.conversationId == null &&
            track.app != null && track.owner.surface == Surface.APP && track.owner.conversationId == track.app &&
            (previous?.isBusy == true || current.isBusy || (previous is AssistantState.Done && current is AssistantState.Done))
          val switched = !first && track.app != previousTrack?.app && !bornHere
          val before = if (switched) null else previous
          restartTick?.cancel()
          restartTick = null
          // Un solo osservatore per testo e fine. Rientrare su Idle → Done e' silenzioso anche
          // quando l'id della chat non cambia. Un secondo Done non interrompe i tick in corso.
          val completedHere = current is AssistantState.Done && before?.isBusy == true
          val text = when {
            current !is AssistantState.Done || completedHere -> replyTextOf(current)
            before is AssistantState.Done -> reply.value.text
            else -> null
          }
          reply.value = reply.value.next(text, switched, newTurn = current.isBusy && before?.isBusy != true)
          // I due colpi dell'attesa li decide waitTicks, non il conto al secondo dell'engine.
          val events = tracker.onState(current).filterNot {
            it == FluidHapticEvent.WaitTick || (it == FluidHapticEvent.ReplyReady && !completedHere)
          }
          if (!first && !switched) {
            events.forEach { emitHaptic(it) }
            // Il tick «Aria riprova» e' gia' suonato quando la richiesta e' ripartita: il primo stato dopo l'attesa non lo
            // ripete. Un'attesa nuova (il conto che risale) suona sempre: e' anche l'inizio di un'altra attesa.
            val leaving = before is AssistantState.WaitingRateLimit && current !is AssistantState.WaitingRateLimit
            // D-4: il tick d'inizio di un'attesa (anche il conto che risale) tace subito dopo un errore; quello di Aria che
            // riprova no.
            if (!(leaving && restartTicked)) waitTicks(before, current).forEach {
              if (current is AssistantState.WaitingRateLimit) emitWaitStart() else emitHaptic(it)
            }
            // L'ultimo secondo dell'attesa: l'engine riprova un secondo dopo senza pubblicare uno stato. Se lo stato e'
            // ancora questo allora, la richiesta e' ripartita: il tick suona li', non col primo testo della risposta.
            restartTicked = false
            if (current is AssistantState.WaitingRateLimit && current.secondsLeft <= 1) {
              restartTick = launch {
                engineRetryPause()
                restartTicked = true
                emitHaptic(FluidHapticEvent.WaitTick)
              }
            }
            // La frase di un errore la dice `onLiveFailed`, coi servizi al limite della domanda (rilievo 3).
            if (current !is AssistantState.Failed) announcementFor(before, current, events)?.let { announce.tryEmit(it) }
          }
          first = false
          previousTrack = track
          if (current.isBusy && before?.isBusy != true) pendingYes.clear()
          val facts = turnFacts.getOrPut(track.token) { LiveQuestionFacts() }
          if (turnFacts.size > 12) turnFacts.remove(turnFacts.keys.first())
          if (owns(track, current)) facts.onState(current)
          if (current.isBusy) retryClock.cancel()
          if (current is AssistantState.Failed && before?.isBusy == true) onLiveFailed(current, facts)
          previous = current
        }
    }
    // F12.pampai.6b1 (R-10) · Un'azione fatta senza foglio (una sveglia, un promemoria, un'«azione fidata»): una ricevuta
    // di una scrittura che si chiude riuscita sulla risposta viva suona `ActionConfirmed`, una volta per azione, salvo se e'
    // quella di un «Si'» del foglio, che ha gia' suonato ([pendingYes]). Si guarda solo mentre c'e' una risposta viva qui; le
    // ricevute che ci sono gia' quando si comincia a guardare non suonano.
    viewModelScope.launch {
      combine(ownedState.map { it != AssistantState.Idle }.distinctUntilChanged(), runtime.activeConversationId) { live, id -> if (live) id else null }
        .distinctUntilChanged()
        .collectLatest { id ->
          openWrites = emptySet()
          if (id == null) return@collectLatest
          // Le operazioni che c'erano gia' (non suonano), quelle gia' viste chiuse almeno una volta, e quelle finite (suonate,
          // o legate a un «Si'» del foglio).
          var baseline: Set<String>? = null
          val settledSeen = HashSet<String>()
          val closed = HashSet<String>()
          runCatching {
            conversations.observeMessages(id).collect { messages ->
              val writes = messages.flatMap { it.receipts }.filter { it.isWrite }.distinctBy { it.operationId }
              val before = baseline
              if (before == null) {
                baseline = writes.mapTo(HashSet()) { it.operationId }
                return@collect
              }
              openWrites = writes.filter { !it.settled && it.operationId !in before }.mapTo(HashSet()) { it.operationId }
              for (receipt in writes) {
                val operation = receipt.operationId
                if (operation in before || operation in closed || !receipt.settled) continue
                if (settledSeen.add(operation) && bindYes(operation, receipt.createdAtMillis)) {
                  // L'azione di un «Si'»: il colpo l'ha gia' dato il «Si'», qualunque sia l'esito.
                  closed += operation
                  continue
                }
                if (receipt.result.outcome in DoneOutcomes) {
                  closed += operation
                  emitHaptic(FluidHapticEvent.ActionConfirmed)
                }
              }
            }
          }
        }
    }
    // Il servizio fa avanzare la coda: la pagina segue lo scorrimento solo alla partenza del proprio turno. Una domanda che non
    // parte diventa una bolla, e qui ci sono il suo colpo e la sua frase per TalkBack.
    viewModelScope.launch {
      var last = runtime.liveTrack.value
      runtime.liveTrack.collect { track ->
        if (track.pageKey != last.pageKey) discardForgotten()
        if (track.queuedStart != null && track.queuedStart != last.queuedStart) _queuedStarts.value++
        val before = last.unsent.map { it.token }
        if (track.page.isSame(last.page)) track.unsent.filter { it.ended !is AssistantState.Cancelled && it.token !in before }.forEach {
          emitHaptic(FluidHapticEvent.Error)
          announce.tryEmit(unsentLine(queued(it)))
        }
        last = track
      }
    }
    // La conversazione attiva puo' cambiare senza passare da qui: il cassetto, un chip
    // [[conversazione:ID]], una notifica. Se quella nuova esiste e non e' temporanea, la chat
    // temporanea di prima e' stata lasciata: si spegne il flag e sparisce. Il controllo su
    // `temporary` e' anche cio' che rende sicura la cancellazione: non tocca mai la temporanea
    // che si sta aprendo, perche' in quel caso non si cancella niente.
    viewModelScope.launch {
      runtime.activeConversationId.collect { id ->
        val opened = id?.let { runCatching { conversations.conversation(it) }.getOrNull() } ?: return@collect
        if (!opened.temporary) {
          temporaryNext.value = false
          engine.dropTemporary()
        }
      }
    }
  }

  val isBusy: Boolean get() = runtime.isBusy


  /**
   * Consegna al servizio anche la domanda in coda. La selezione della chat non ne cambia più il destinatario.
   *
   * @return false se non e' partita ne' e' in coda (vuota, o Aria spenta con le chiavi): il
   *   composer allora tiene il testo.
   */
  suspend fun send(text: String, sourceOverride: String? = null, suggestion: Boolean = false, onStarted: () -> Unit = {}): Boolean {
    // Un suggerimento toccato non l'ha scritto nessuno: se la chat cambia prima che parta, si lascia perdere.
    val mine = if (suggestion) null else Departing()
    return departing(mine) { sendNow(text, sourceOverride, suggestion, mine, onStarted) }
  }

  private suspend fun sendNow(text: String, sourceOverride: String?, suggestion: Boolean, mine: Departing?, onStarted: () -> Unit): Boolean {
    // Una domanda nuova ferma il riprovo da solo della risposta di prima.
    retryClock.cancel()
    val epoch = textPreparationGeneration
    discardForgotten()
    // Un suggerimento lascia nel campo tutti gli allegati ripresi con la X, anche se
    // la persona ha riscritto la domanda o se il suggerimento ha le stesse parole.
    val sending = if (suggestion) emptyList() else takenBack(text)
    val staying = if (suggestion) taken else takenBack(field?.text) - sending.toSet()
    // Tutto com'è adesso, prima di ogni attesa: quello che cambia dopo è della domanda dopo.
    val attachments = trayWithout(staying)
    // Il testo di un'altra app parte con la domanda della persona, come citazione. Un suggerimento parla d'altro.
    val quoted = if (suggestion) null else sharedText.value
    if (text.isBlank() && attachments.isEmpty() && quoted == null) return false
    val question = quoted?.under(text) ?: text
    // Nel campo ci sono solo parole della persona, tranne quando vi è tornato un messaggio con un testo di altri.
    val words = if (sourceOverride == SOURCE_SHARE) "" else text
    val capturedConversation = runtime.activeConversationId.value
    val capturedPlugin = plugin.value
    val capturedTemporary = temporaryNext.value
    // Anche le pillole: sono sue.
    val capturedDeep = deepNext.value && staying.none { it.request.deep }
    val capturedWebSearch = webSearchNext.value && staying.none { it.request.forceWebSearch }
    // R11: se il composer conserva ancora una bozza condivisa (es. voce avviata e annullata), la provenienza resta `share`.
    val capturedSource = if (quoted != null || sourceOverride == SOURCE_SHARE || draftSource == SOURCE_SHARE) SOURCE_SHARE else SOURCE_APP
    val captured = AssistantRequest(
      capturedConversation, question, AskMode.TEXT, attachments, Surface.APP,
      plugin = capturedPlugin, deep = capturedDeep, temporary = capturedTemporary,
      source = capturedSource, shareConfirmed = false, forceWebSearch = capturedWebSearch, words = words,
    )
    mine?.keep(captured, sending)
    runtime.modelSelection.loaded.first { it }
    if (epoch != textPreparationGeneration || runtime.activeConversationId.value != capturedConversation) return false
    if (!stillInTray(attachments) || quoted != null && sharedText.value !== quoted) return false
    if (state.value.blockedByConsent) {
      notices.tryEmit("Aria è spenta: accendila nelle impostazioni.")
      return false
    }
    val request = captured.copy(modelPolicy = selectedPolicy(capturedConversation))
    try { if (!SendAdmission(engine::preflight).admit(request) {
        epoch == textPreparationGeneration && capturedConversation == runtime.activeConversationId.value &&
          stillInTray(attachments) && !state.value.blockedByConsent && (quoted == null || sharedText.value === quoted)
      }) return false }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: Exception) { notices.emit(e.message ?: "Impossibile leggere le immagini; bozza conservata."); return false }
    if (!submitPrepared(request, epoch, sending, onStarted)) return false
    if (quoted != null) sharedText.value = null
    emitHaptic(FluidHapticEvent.Confirm)
    // § 4.2 · Una domanda nuova ferma «Leggi». Il runtime ferma la risposta a voce della stessa chat.
    silenceReading("domanda")
    if (capturedDeep) deepNext.value = false
    // C7: la pillola «Cerca sul web» sparisce all'invio (in coda la porta la domanda).
    if (capturedWebSearch) webSearchNext.value = false
    // Il testo condiviso e' partito (o e' in coda, con la sua provenienza nella richiesta): i turni dopo sono della persona.
    draftLeft(capturedSource)
    return true
  }

  /**
   * Una domanda uscita dal campo e non ancora accettata. Se la persona apre un'altra chat resta in quella da cui partiva, come bolla
   * non inviata ([leaveDeparting]).
   */
  private inner class Departing {
    private val page = runtime.liveTrack.value.pageKey
    private val openings = runtime.openings
    private val temporary = state.value.temporary
    var request: AssistantRequest? = null
      private set
    /** Quelle riprese con la X che partono con lei. */
    var sending: List<QueuedRequest> = emptyList()
      private set
    /** I file che ha preso dal vassoio. */
    var tray: List<PendingAttachment> = emptyList()
      private set
    var inFlight = true

    fun keep(request: AssistantRequest, sending: List<QueuedRequest>, tray: List<PendingAttachment> = request.attachments) {
      this.request = request
      this.sending = sending
      this.tray = tray
    }

    /**
     * Vero se la sua chat è ancora quella aperta, e resta: una temporanea sparisce, e una cancellata non c'è più. Una chat nuova può
     * aver ricevuto intanto il suo id: allora la chiave cambia, ma nessuno ne ha aperta un'altra.
     */
    fun hasItsPage(): Boolean = !temporary && (openings == runtime.openings || page == runtime.liveTrack.value.pageKey)
  }

  private var departing: Departing? = null

  /** Rifiutata con la chat davanti, la domanda è di nuovo nel campo, dove si vede. Se la chat è coperta si aspetta che torni. */
  private suspend fun departing(mine: Departing?, send: suspend () -> Boolean): Boolean {
    if (mine == null) return send()
    departing = mine
    var accepted = false
    try {
      accepted = send()
    } finally {
      mine.inFlight = false
      if (departing === mine && (accepted || chatVisible || mine.request == null)) departing = null
    }
    return accepted
  }

  /** Si lascia la chat con una domanda mandata e non accettata: diventa una bolla, e il campo non la tiene più. */
  private fun leaveDeparting() {
    val mine = departing ?: return
    departing = null
    field?.letGo()
    val request = mine.request ?: return
    leaveField(sent = mine.sending, attachments = mine.tray)
    if (mine.hasItsPage()) runtime.keepUnsent(request)
  }

  /** La chiave provvisoria del runtime basta per la fila. Solo il motore crea una chat, all'inizio del turno. */
  private fun submitPrepared(
    request: AssistantRequest, epoch: Long, sending: List<QueuedRequest>, onStarted: () -> Unit,
    tray: List<PendingAttachment> = request.attachments,
  ): Boolean {
    if (!stillInTray(tray)) return false
    val generation = runtime.requestGeneration
    if (epoch != textPreparationGeneration || !runtime.submitIfCurrent(request, generation, replaceBusy = false)) return false
    leaveField(sent = sending, attachments = tray)
    if (runtime.liveTrack.value.queued.isEmpty()) onStarted()
    return true
  }

  /**
   * La chat va dietro (l'app esce, un'altra pagina, la chat si ricrea). Giro 1 (Opus 1, Sonnet 1): con
   * [changingConfigurations] (rotazione, tema chiaro/scuro, finestra allargata) il conto del riprovo da solo si mette in
   * pausa e riparte quando la chat torna davanti; solo un'uscita vera lo ferma. Verifica 1 (chat, rilievo 1): vale lo
   * stesso per la pagina «Conversazioni» del telefono, che fa le veci del cassetto; sceglierci un'altra chat o «Nuova chat»
   * il conto lo ferma ([open], [newConversation]).
   */
  fun onChatHidden(changingConfigurations: Boolean = false) {
    chatVisible = false
    runtime.chatShown(this, false)
    textPreparationGeneration++
    voicePreparation.cancel()
    if (changingConfigurations) retryClock.hold() else retryClock.cancel()
    // D-3 (10/12): uscendo dall'app o spegnendo lo schermo la lettura si ferma; la rotazione no.
    if (!changingConfigurations) silenceReading("uscita")
    // § 2.3 · Un file che si prepara uscendo dalla chat si annulla.
    if (!changingConfigurations) cancelShare()
  }

  /** La chat torna davanti. Riattiva il conto del riprovo e segna come lette le risposte visibili. */
  fun onChatVisible() {
    chatVisible = true
    if (departing?.inFlight == false) departing = null
    retryClock.resume()
    runtime.chatShown(this, true)
    runtime.liveTrack.value.pageKey?.let { runtime.chatOpened(it) }
  }

  /** Il campo della pagina ([ChatRoute]): la X ci scrive nello stesso passo in cui toglie la bolla. */
  internal var field: ComposerState? = null
    set(value) {
      field = value
      value?.beforeRewrite = { leaveField(rewriting = true) }
    }

  private fun trayWithout(staying: List<QueuedRequest>) = pendingAttachments.value - staying.flatMap { it.request.attachments }.toSet()

  /** Verifica prima del supporto visivo e di nuovo all'invio. Un ritaglio o una rimozione invalidano i vecchi byte. */
  private fun stillInTray(files: List<PendingAttachment>) = pendingAttachments.value.containsAll(files)

  /** Quelle ancora intere: le parole dentro [text], e il testo che citavano sopra il campo. Null: il campo non c'è ancora, e valgono tutte. */
  private fun takenBack(text: String?) = taken.filter {
    val quote = quoteOf(it.request)
    val own = if (quote == null) it.request.question else it.request.words
    text == null || (own.isBlank() || "\n\n$own\n\n" in "\n\n$text\n\n") && (quote == null || quote.text in sharedText.value?.text.orEmpty())
  }

  /** Il testo di un'altra app che [request] cita sotto le parole della persona; null se non si sa separare. */
  private fun quoteOf(request: AssistantRequest): SharedText? =
    if (request.quotes) SharedText.from(request.question, request.words) else null

  /** La cancellazione dal cassetto può precedere il cambio di pagina. Controlla anche prima di ogni invio. */
  private fun discardForgotten() {
    val gone = taken.filter { runtime.takenBack(it.token) == null }
    if (gone.isEmpty()) return
    removeFromTray(gone)
    taken -= gone.toSet()
  }

  private fun removeFromTray(items: List<QueuedRequest>) {
    pendingAttachments.value = trayWithout(items)
    if (items.any { it.request.deep }) deepNext.value = false
    if (items.any { it.request.forceWebSearch }) webSearchNext.value = false
  }

  /** «Riprova» su una domanda non partita: la stessa richiesta, com'era. */
  fun retryUnsent(question: QueuedQuestion) {
    if (state.value.blockedByConsent) {
      notices.tryEmit("Aria è spenta: accendila nelle impostazioni.")
      return
    }
    retryClock.cancel()
    if (!runtime.retry(question.token)) return
    emitHaptic(FluidHapticEvent.Confirm)
    silenceReading("domanda")
    if (runtime.liveTrack.value.queued.isEmpty()) _queuedStarts.value++
  }

  /** La X: la domanda in coda o non partita torna nel campo, per correggerla o per non mandarla, dopo quello che c'è scritto. */
  fun unqueue(question: QueuedQuestion) {
    val composer = field ?: return
    if (pendingAttachments.value.size + question.attachments.size > MAX_ATTACHMENTS) {
      notices.tryEmit("Al massimo $MAX_ATTACHMENTS allegati per messaggio: togline qualcuno e riprova.")
      return
    }
    val item = runtime.unqueue(question.token) ?: return
    val request = item.request
    taken += item
    // Una modifica torna come modifica: le sue foto sono quelle della domanda di prima, e le ricopia il motore.
    val edit = (request.anchor as? Anchor.Edit)?.let { ComposerState.Edit(checkNotNull(request.conversationId), it.replacing) }
    // Le parole tornano nel campo, il testo citato sopra. Se non si sa separare, nel campo ci sono anche parole di altri.
    val quote = quoteOf(request)
    composer.fill(if (quote == null) request.question else request.words,
      if (request.quotes && quote == null) SOURCE_SHARE else SOURCE_APP, edit)
    fillTray(request)
  }

  /** Quello che una domanda ripresa porta con sé oltre al testo. */
  private fun fillTray(request: AssistantRequest) {
    pendingAttachments.value = request.attachments + pendingAttachments.value
    request.plugin?.let { plugin.value = it }
    if (request.deep) deepNext.value = true
    if (request.forceWebSearch) webSearchNext.value = true
    val quote = quoteOf(request)
    if (quote != null) sharedText.value = sharedText.value?.plus(quote) ?: quote
    // C11: una domanda condivisa che torna nel campo resta condivisa. Il testo citato lo dice già da sé.
    if (request.source == SOURCE_SHARE && (quote == null || request.attachments.isNotEmpty())) draftSource = SOURCE_SHARE
  }

  /**
   * Senza invio tornano bolle solo le domande ancora intere. All'invio escono le domande [sent] e le foto usate.
   * Inviando una bozza corretta a mano si scioglie il legame con la vecchia domanda. Se fallisce di nuovo
   * e si tocca la X, la stessa foto appartiene solo alla domanda nuova.
   */
  private fun leaveField(
    sent: List<QueuedRequest>? = null, attachments: List<PendingAttachment> = emptyList(), rewriting: Boolean = false,
  ) {
    if (sent == null) {
      // Una che sta partendo non resta: con «Modifica» va avanti da sola.
      val back = takenBack(if (rewriting) field?.text else field?.all)
      // «Modifica» riscrive il testo ma lascia nel vassoio le foto della bozza corretta.
      // Restano legate alla X anche se «Annulla» poi svuota il campo.
      val kept = taken.filter { rewriting && it !in back && it.request.attachments.isNotEmpty() }
      taken.filterNot { it in kept }.forEach { runtime.leftField(it.token, back = it in back) }
      removeFromTray(back)
      taken = kept
    } else {
      val leaving = taken.filter { item -> item in sent || item.request.attachments.any { it in attachments } }
      leaving.forEach { runtime.leftField(it.token, back = false) }
      taken -= leaving.toSet()
      pendingAttachments.value -= attachments.toSet()
    }
  }

  /** PA-04: un «no» alla richiesta del microfono. La bozza resta; si dice dove consentirlo. */
  fun microphoneDenied() {
    notices.tryEmit(Microphone.DENIED)
  }

  fun startVoice() = startVoice(hasComposerText = false)

  fun startVoice(hasComposerText: Boolean) {
    if (runtime.isBusy) return
    // F12.pampai.6b2, giro 1 di correzioni (nota 11 dell'interfaccia): il microfono e' una domanda nuova. «Ferma» torna
    // «Leggi» subito, col motivo giusto; prima la voce la fermava il runtime e il tasto restava «Ferma» per 1,5 s, poi `fine`.
    silenceReading("domanda")
    // Solo Invio può usare le foto riprese con la X. La trascrizione è una domanda separata.
    discardForgotten()
    val attached = trayWithout(taken)
    val id = runtime.activeConversationId.value
    val policy = selectedPolicy(id)
    val epoch = composerEpoch.value
    // C11: la voce parla sopra una bozza condivisa (e i suoi allegati): la domanda a voce porta la stessa provenienza.
    val source = if (sharedText.value != null) SOURCE_SHARE else draftSource
    fun stillOwned() = epoch == composerEpoch.value && id == runtime.activeConversationId.value &&
      !runtime.isBusy && stillInTray(attached) && !state.value.blockedByConsent
    var admitted = false
    voicePreparation.start(preflight = {
      val request = AssistantRequest(id, "", AskMode.VOICE, attached, modelPolicy = policy, source = source)
      try { admitted = SendAdmission(runtime::preflight).admit(request, ::stillOwned) }
      catch (e: kotlinx.coroutines.CancellationException) { throw e }
      catch (e: Exception) { notices.emit(e.message ?: "Bozza conservata") }
    }, stillOwned = { admitted && stillOwned() }, listen = {
      leaveField(sent = emptyList(), attachments = attached)
      // R11: azzera `draftSource` solo se il composer non trattiene testo condiviso; se resta testo nel campo, resta `share`.
      if (!hasComposerText) draftLeft(source)
      runtime.startListening(id, Surface.APP, attached, temporary = temporaryNext.value, modelPolicy = policy, source = source)
    })
  }

  fun stopVoice() = runtime.stopListening()

  fun cancelVoice() { voicePreparation.cancel(); runtime.cancelListening(Surface.APP) }

  /** I segni della voce che legge, per lo schermo acceso ([ScreenAwake]). */
  internal val voiceSigns get() = runtime.voiceSigns

  /** «Zitta» nel campo: la voce si ferma, anche quella di «Leggi ad alta voce». */
  fun stopSpeaking() {
    runtime.stopSpeaking()
    stopReading("campo")
  }

  // ---- F12.pampai.6b2 (§ 4) · «Leggi ad alta voce» -----------------------------------------------------------------------

  private val readingFlow = MutableStateFlow<Long?>(null)

  /**
   * L'id della risposta che si sta leggendo ad alta voce, o null. Si mette con «Leggi»; si toglie alla fine della voce, con
   * «Ferma» (tasto, menu, «Zitta»), con una domanda nuova, «Rigenera» o una variante, aprendo un'altra conversazione, con
   * «Leggi» su un'altra risposta, uscendo dall'app (D-3; non nella rotazione), o se la voce non parte.
   */
  val reading: StateFlow<Long?> = readingFlow

  /** La voce ha gia' parlato per la lettura di adesso: da qui un silenzio lungo vale come fine. */
  private var readingStarted = false
  private var readingWatch: kotlinx.coroutines.Job? = null
  private var readingEnd: kotlinx.coroutines.Job? = null

  /** Quanto aspettare che la voce parta ([READ_START_MS], [READ_START_CLOUD_MS]): le prove lo cambiano. */
  internal var readingStartWait: suspend (Long) -> Unit = { delay(it) }

  /**
   * Quanto silenzio dopo una frase vale come fine: fra due frasi la voce del telefono (e piu' ancora quella cloud, che sintetizza
   * la frase dopo) torna un attimo a «non parla» [O]. Le prove lo cambiano.
   */
  internal var readingPause: suspend () -> Unit = { delay(if (runtime.readsWithCloud) READ_END_CLOUD_MS else READ_END_MS) }

  /** Quanto aspettare senza segni della voce prima del paracadute ([READ_STALL_MS]): le prove lo cambiano. */
  internal var readingStallWait: suspend (Long) -> Unit = { delay(it) }
  private var readingStall: kotlinx.coroutines.Job? = null

  /**
   * F12.pampai.6b2, giro 1 di correzioni (D-1 del collaudo) · Il paracadute: riparte a ogni segno della voce
   * (`AssistantRuntime.voiceSigns`, `speaking`); se scade con la lettura ancora aperta, la voce si zittisce, il tasto torna
   * «Leggi» e il registro dice `fermata motivo=altra`. Nel collaudo la prima lettura dopo l'avvio era rimasta «Ferma» per piu'
   * di 90 s, senza `fine` ne' `fermata`.
   */
  private fun watchReading() {
    val id = readingFlow.value ?: return
    readingStall?.cancel()
    readingStall = viewModelScope.launch {
      readingStallWait(READ_STALL_MS)
      if (readingFlow.value == id) {
        runtime.stopSpeaking()
        endReading("fermata motivo=altra")
      }
    }
  }

  /**
   * «Leggi»: la risposta con la voce delle impostazioni, senza i blocchi di codice. Una lettura in corso lascia il posto.
   *
   * F12.pampai.6b3 (§ 7, nota 6 della verifica 3 della `.6b2`) · Il testo di «Copia» ([AriaCopy]): su una risposta fermata,
   * fallita o rimasta aperta Room ha il testo grezzo del giro, e un `[[segue:Fa` tagliato in coda si leggeva «segue Fa»; su
   * una riuscita e' `message.text` com'e'.
   */
  fun readAloud(message: Message) {
    stopReading("altra")
    val read = runtime.readAloud(AriaCopy.of(message))
    readingFlow.value = message.id
    readingStarted = false
    AriaVoiceLog.log("inizio risposta=${message.id} frasi=${read.sentences.size} codice_saltato=${read.codeBlocks}")
    watchReading()
    val wait = if (runtime.readsWithCloud) READ_START_CLOUD_MS else READ_START_MS
    readingWatch = viewModelScope.launch {
      readingStartWait(wait)
      // La voce non e' partita (il motore che non si accende, la rete che non risponde): il tasto torna «Leggi».
      if (!readingStarted && readingFlow.value == message.id) endReading("fermata motivo=altra")
    }
  }

  /** «Ferma la lettura», dal tasto o dal menu. */
  fun stopReading() {
    if (readingFlow.value == null) return
    runtime.stopSpeaking()
    stopReading("tasto")
  }

  private fun stopReading(reason: String) {
    if (readingFlow.value == null) return
    endReading("fermata motivo=$reason")
  }

  private fun endReading(line: String) {
    readingWatch?.cancel()
    readingWatch = null
    readingStall?.cancel()
    readingStall = null
    readingEnd?.cancel()
    readingEnd = null
    readingFlow.value = null
    readingStarted = false
    AriaVoiceLog.log(line)
  }

  init {
    // F12.pampai.6b2 (§ 4.2) · La fine di «Leggi»: la voce ha parlato e poi tace per un po' (fra due frasi torna un attimo
    // muta, e quel silenzio breve non e' la fine).
    viewModelScope.launch {
      // Giro 1 di correzioni (D-1): ogni segno della voce rimanda il paracadute.
      runtime.voiceSigns.collect { if (readingFlow.value != null) watchReading() }
    }
    viewModelScope.launch {
      runtime.speaking.collect { speaking ->
        if (readingFlow.value == null) return@collect
        watchReading()
        if (speaking) {
          readingStarted = true
          readingEnd?.cancel()
          readingEnd = null
        } else if (readingStarted) {
          readingEnd?.cancel()
          readingEnd = launch {
            readingPause()
            if (readingFlow.value != null && !runtime.speaking.value) endReading("fine")
          }
        }
      }
    }
  }

  // ---- F12.pampai.6b2 (§ 2.3–2.5, D-1) · «Condividi»: la chat intera come file Markdown --------------------------------

  /** Il file della chat pronto per il selettore di Android: lo apre la pagina, che ha l'attivita'. */
  internal data class SharedChat(val file: java.io.File, val title: String)

  private val sharingFlow = MutableStateFlow(false)

  /** Vero mentre il file si prepara: il tasto «Condividi» e' spento (un secondo tocco non apre due selettori). */
  val sharing: StateFlow<Boolean> = sharingFlow

  /**
   * I file pronti per il selettore, uno per «Condividi». Giro 1 di correzioni (nota 13 dell'interfaccia, nota 9 della logica):
   * un canale e non un `SharedFlow` senza `replay`. Se il file e' pronto mentre l'attivita' si ricrea (una rotazione), nessuno
   * raccoglie: col `SharedFlow` il selettore non si apriva e il tasto tornava acceso senza dire niente; col canale il file
   * aspetta la pagina nuova, che lo apre. Lo legge una pagina sola alla volta.
   */
  private val shareChannel = kotlinx.coroutines.channels.Channel<SharedChat>(kotlinx.coroutines.channels.Channel.BUFFERED)
  internal val shareRequests: kotlinx.coroutines.flow.Flow<SharedChat> = shareChannel.receiveAsFlow()
  private var shareJob: kotlinx.coroutines.Job? = null

  /** L'orologio di «Condividi» (monotono): le prove lo cambiano. */
  internal var shareClock: () -> Long = android.os.SystemClock::uptimeMillis

  /**
   * Quando e' partito l'ultimo file pronto ([shareClock]). [sharing] da solo non basta contro il doppio tocco: con una chat
   * corta il file e' pronto prima del secondo tocco, il tasto e' gia' riacceso e il selettore di Android non copre ancora la
   * pagina. Per [SHARE_GUARD_MILLIS] un altro tocco non fa niente.
   */
  private var sharedAt = Long.MIN_VALUE / 2

  /** I file della chat condivisa (le prove ne mettono uno loro). */
  internal var shareFiles: dev.pampa.pampai.core.assistant.chat.ChatShareFiles = dev.pampa.pampai.core.assistant.chat.ChatShareFiles(context)

  /**
   * «Condividi»: la chat aperta, **tutta**, come file Markdown ([dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport]):
   * la versione che si vede (`observeMessages`, come la lista), scritta su IO in una cartella sua della cache. Qualunque sia
   * la risposta da cui la si tocca. Si annulla uscendo dalla chat (la cartella a meta' non resta).
   */
  fun shareChat() {
    if (sharingFlow.value || shareClock() - sharedAt < SHARE_GUARD_MILLIS) return
    val id = runtime.activeConversationId.value ?: return
    sharingFlow.value = true
    shareJob = viewModelScope.launch {
      try {
        val conversation = conversations.conversation(id) ?: return@launch
        val messages = conversations.observeMessages(id).first()
        val job = coroutineContext[kotlinx.coroutines.Job]
        // F12.pampai.6b2-bis (§ 2.3, D-5) · «Continuata da», anche a chat di partenza cancellata.
        val origin = dev.pampa.pampai.core.assistant.db.ForkOrigin.of(conversation) { conversations.conversation(it) }
        val header = dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport.Header(conversation.title, wallClock(), conversation.temporary, forkedFrom = origin?.title)
        val written = withContext(Dispatchers.IO) { shareFiles.write(id, header, messages, keepGoing = { job?.isActive != false }) }
        if (written == null) {
          if (job?.isActive != false) notices.tryEmit("Non sono riuscita a preparare il file della chat.")
          return@launch
        }
        // § 2.5 · La pulizia un'ora dopo, per quando l'app non si riapre.
        runCatching { dev.pampa.pampai.core.assistant.chat.ChatShareCleanupWorker.schedule(context) }
        if (written.truncated) notices.tryEmit("La chat è troppo lunga: il file si ferma a 5 MB.")
        sharedAt = shareClock()
        shareChannel.trySend(SharedChat(written.file, dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport.title(conversation.title)))
      } finally {
        sharingFlow.value = false
        shareJob = null
      }
    }
  }

  private fun cancelShare() {
    shareJob?.cancel()
    shareJob = null
  }

  /** La voce si ferma per un'uscita dalla lettura che non passa dal runtime (un'altra conversazione, l'app che va dietro). */
  private fun silenceReading(reason: String) {
    if (readingFlow.value == null) return
    runtime.stopSpeaking()
    stopReading(reason)
  }

  fun cancel() {
    val preparing = preparingVoice.value
    textPreparationGeneration++
    voicePreparation.cancel()
    if (!preparing) runtime.cancel()
  }

  fun dismiss() = runtime.reset()

  /** Il «Si'» o il «No» del foglio della conferma: `ActionConfirmed` o `Reject`, come l'overlay dell'engine. */
  fun resolve(id: Long, confirmed: Boolean) {
    if (confirmed) pendingYes += YesTap(openWrites, wallClock())
    emitHaptic(if (confirmed) FluidHapticEvent.ActionConfirmed else FluidHapticEvent.Reject)
    runtime.resolveConfirmation(id, confirmed)
  }

  /** Annulla un ricordo dalla card in chat (funziona anche dopo riavvio) e aggiorna `messages.memoryNoticesJson`. */
  fun undoMemoryNotice(messageId: Long, noticeId: String) = viewModelScope.launch {
    if (memory.currentVaultProblem() != null) {
      notices.tryEmit(MemoryFeedback.READ_ONLY)
      return@launch
    }
    val undone = memory.undo(noticeId)
    if (undone) {
      runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(undone = true, statusNote = null) }
      }
    } else {
      runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(stale = true, statusNote = MemoryFeedback.UNDO_EXPIRED) }
      }
      notices.tryEmit(MemoryFeedback.UNDO_EXPIRED)
    }
  }

  /**
   * F12.pampai.20a · «Annulla» sulla card «Ho cambiato la mia personalità»: torna alla versione di prima di `soul.md` e
   * aggiorna la card salvata in `messages.memoryNoticesJson` (Room v15). Se il cambio e' gia' stato annullato o superato,
   * la card lo dice e perde il tasto.
   */
  fun undoPersonalityNotice(messageId: Long, noticeId: String) = viewModelScope.launch {
    val notice = runCatching { conversations.message(messageId) }.getOrNull()?.memoryNotices?.firstOrNull { it.id == noticeId }
    val versionId = notice?.personalityVersionId ?: return@launch
    when (val result = personality.undoChange(versionId, wallClock())) {
      is PersonalityUndoResult.Undone, PersonalityUndoResult.AlreadyUndone -> runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(undone = true, statusNote = null) }
      }
      is PersonalityUndoResult.Stale -> runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(stale = true, statusNote = result.message) }
      }
      PersonalityUndoResult.NotFound -> runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(stale = true, statusNote = PERSONALITY_UNDO_GONE) }
      }
      is PersonalityUndoResult.Refused -> notices.tryEmit(result.message)
    }
  }

  /**
   * F12.pampai.20b · «Annulla» sulla card «Ho cambiato un'impostazione»: rimette il valore di prima se nel frattempo nessuno
   * l'ha cambiato (se no la card dice «Nel frattempo…»). La card si aggiorna in Room dall'esecutore dei cambi.
   */
  fun undoSettingNotice(messageId: Long, noticeId: String) = viewModelScope.launch {
    when (val result = engine.settingChanges.undoFromCard(messageId, noticeId)) {
      is SettingUndoResult.Failed -> notices.tryEmit(result.message)
      else -> Unit
    }
  }

  /** F12.pampai.20b · «Chiudi» sulla card persistente di un cambio: la card se ne va, il cambio resta. */
  fun dismissSettingNotice(messageId: Long, noticeId: String) = viewModelScope.launch {
    engine.settingChanges.dismissCard(messageId, noticeId)
  }

  /** Risponde Ricorda / No a una card domanda in chat, gestendo R29/R32 (`OutcomeNotFound` / `OutcomeRefused`) e persistendo in Room. */
  fun answerMemoryNotice(messageId: Long, noticeId: String, accept: Boolean) = viewModelScope.launch {
    if (memory.currentVaultProblem() != null) {
      notices.tryEmit(MemoryFeedback.READ_ONLY)
      return@launch
    }
    val outcome = memory.answer(noticeId, accept)
    when (outcome.result) {
      AiMemoryProposalResult.OutcomeRemembered,
      AiMemoryProposalResult.OutcomeUpdated,
      AiMemoryProposalResult.OutcomeKept,
      -> {
        val next = outcome.notice?.let { PersistedMemoryNotice.from(it) }
        runCatching {
          conversations.updateMemoryNotice(messageId, noticeId) { old ->
            next ?: old.copy(
              kind = AiMemoryNotice.KindRemembered,
              memoryId = outcome.memory?.id ?: old.memoryId,
              stale = false,
              declined = false,
              statusNote = null,
            )
          }
        }
      }

      AiMemoryProposalResult.OutcomeDeclined -> {
        runCatching {
          conversations.updateMemoryNotice(messageId, noticeId) { it.copy(declined = true, stale = false, statusNote = null) }
        }
      }

      else -> {
        val feedback = MemoryFeedback.forAnswerOutcome(outcome.result) ?: MemoryFeedback.NOT_ALLOWED
        runCatching {
          conversations.updateMemoryNotice(messageId, noticeId) { it.copy(stale = true, statusNote = feedback) }
        }
        notices.tryEmit(feedback)
      }
    }
  }

  /** L'avviso del database ripartito da zero e' stato letto. I file messi da parte restano. */

  /**
   * Una chat nuova. Il lavoro in corso **non** si ferma: la risposta finisce nella sua
   * conversazione (lo stato vivo resta suo, vedi [throttledState]) e la si ritrova nel cassetto.
   * Prima "Nuova chat" la interrompeva, anche quando era dell'overlay.
   */
  /** Claim only the explicit destination. No submit, queue flush or voice action here. */
  fun acceptHandoff(token: String, target: Long?): Boolean {
    val value = dev.pampa.pampai.feature.assistant.session.DraftHandoffs.consume(token, target) ?: return false
    // Cambiando chat [open] svuota il campo prima di aprire. Se la chat è già questa, quello che c'è scritto resta.
    if (target == null) newConversation() else open(target)
    pendingAttachments.value = pendingAttachments.value + value.attachments
    handoffDraft.value = value.text
    value.policy?.let { policy ->
      handoffPolicy = target to policy
      val epoch = composerEpoch.value
      viewModelScope.launch {
        val temporary = target?.let { conversations.conversation(it)?.temporary } ?: false
        if (composerEpoch.value != epoch || handoffPolicy != (target to policy)) return@launch
        runtime.modelSelection.save(target, policy, temporary = temporary)
        runtime.modelSelection.state.first { it.selected(target) == policy }
        if (handoffPolicy == (target to policy)) handoffPolicy = null
      }
    }
    return true
  }

  // La Home può essere fuori composizione quando si cambia chat dalla pagina Conversazioni.
  // Salviamo la generazione insieme alla bozza per distinguerla anche dopo la morte del processo.
  internal val composerEpoch = MutableStateFlow(savedStateHandle.get<Long>(KEY_COMPOSER_EPOCH) ?: 0L)
  private fun clearComposer() {
    leaveDeparting()
    leaveField()
    textPreparationGeneration++
    voicePreparation.cancel()
    composerEpoch.value++
    savedStateHandle[KEY_COMPOSER_EPOCH] = composerEpoch.value
    pendingAttachments.value = emptyList()
    sharedText.value = null
    incomingShare.value = null
    landing = emptyList()
    handoffDraft.value = null
    handoffPolicy = null
    draftSource = SOURCE_APP
    deepNext.value = false
    webSearchNext.value = false
  }

  internal val handoffDraft = MutableStateFlow<String?>(null)
  private var handoffPolicy: Pair<Long?, dev.pampa.pampai.core.assistant.runtime.ModelPolicy>? = null
  private fun selectedPolicy(id: Long?) = handoffPolicy?.takeIf { it.first == id }?.second ?: runtime.modelSelection.state.value.selected(id)

  fun newConversation() {
    branchReturn.value = null
    searchedFlow.value = null
    retryClock.cancel()
    silenceReading("altra")
    cancelShare()
    // Giro 1 (Opus 5): il consiglio del modello vale per la visita di una chat; `tipShown` e' gia' salvato, quindi non torna.
    tipAnchor.value = null
    val previousId = runtime.activeConversationId.value
    clearComposer()
    plugin.value = null
    deepNext.value = false
    webSearchNext.value = false
    leaveCurrent()
    previousId?.let(engine::closeConversation)
    temporaryNext.value = false
    dropTemporary()
    runtime.selectConversation(null)
    runtime.reset()
  }

  /**
   * Una chat che non resta: fuori dalla cronologia, senza titolo dal modello, senza memoria, e
   * cancellata appena la si lascia. Come una chat nuova in tutto il resto — nasce alla prima
   * domanda, e finche' non arriva non c'e' niente su disco.
   */
  fun newTemporaryConversation() {
    newConversation()
    temporaryNext.value = true
    refreshToday(locked = false, temporary = true)
  }

  /** Dove portare la pagina, aperta da un risultato della ricerca: la chat lo usa una volta ([ChatSearchArrival]). */
  private val searchedFlow = MutableStateFlow<SearchDestination?>(null)
  internal val searched: StateFlow<SearchDestination?> = searchedFlow

  /** Un risultato della ricerca: si apre la sua chat, e la pagina va al messaggio. */
  internal fun open(destination: SearchDestination) {
    open(destination.conversationId)
    if (destination.found != null || destination.notice != null) searchedFlow.value = destination
  }

  internal fun searchArrived(destination: SearchDestination) {
    searchedFlow.compareAndSet(destination, null)
  }

  fun open(conversationId: Long) {
    val target = if (conversationId < 0) runtime.resolveChat(conversationId) ?: return else conversationId
    openConversation(target, keep = null)
  }

  /**
   * [open], e F12.pampai.6b2-bis (§ 6.6): con [keep] la copia temporanea appena nata con «Nuova chat da qui», che lasciare la
   * chat di partenza non deve buttare con le altre temporanee. Solo [newChatFromHere] la passa.
   */
  private fun openConversation(conversationId: Long, keep: Long?) {
    // Giro 3 (N-E) · Ogni apertura toglie il ritorno alla copia; [openForkOrigin] lo rimette dopo.
    branchReturn.value = null
    searchedFlow.value = null
    clearToday()
    val switching = conversationId != runtime.liveTrack.value.pageKey
    if (switching) {
      retryClock.cancel()
      silenceReading("altra")
      cancelShare()
      // Giro 1 (Opus 5): il consiglio del modello vale per la visita di una chat; `tipShown` e' gia' salvato.
      tipAnchor.value = null
    }
    // Aprire un'altra conversazione e' lasciare quella di adesso: se era temporanea, sparisce. Il
    // lavoro in corso invece continua, come per "Nuova chat": aprire nell'app quella dell'overlay
    // (il gesto "espandi", una notifica) la lascia finire, e aprirne un'altra non la interrompe.
    val previousId = runtime.activeConversationId.value
    if (switching) {
      clearComposer()
      leaveCurrent()
      previousId?.let(engine::closeConversation)
      temporaryNext.value = false
      dropTemporary(keep)
    }
    if (switching) plugin.value = null
    runtime.selectConversation(conversationId)
    if (conversationId < 0) return
    val epoch = composerEpoch.value
    viewModelScope.launch {
      val stored = conversations.conversation(conversationId)
      if (runtime.activeConversationId.value != conversationId) return@launch
      // La notifica (o il collegamento) di una chat cancellata nel frattempo: si dice, e si riparte da una pagina nuova.
      if (stored == null && !hasTurns()) {
        runtime.selectConversation(null)
        notices.emit(CHAT_GONE)
      } else if (composerEpoch.value == epoch && plugin.value == null) {
        plugin.value = stored?.plugin
      }
    }
  }

  /** Vero se nella pagina di adesso c'e' una domanda: in corso, in coda o non partita. */
  private fun hasTurns(): Boolean = runtime.liveTrack.value.let { it.token != null || it.queued.isNotEmpty() || it.unsent.isNotEmpty() }

  /**
   * Giro 3 (N-E, N-T1) · Il segno del ramo (o la riga in cima alla conversazione): apre la chat di partenza della copia aperta,
   * e Indietro da li' torna alla copia ([backToBranch]). Niente se la chat di partenza e' stata cancellata (D-5).
   *
   * La navigazione delle chat di oggi non ha una pagina per chat: la chat e' una sola rotta (`Routes.Home` in `PampaiRoot`) che
   * cambia conversazione nel ViewModel, e «Conversazioni» e' la pagina sopra. Il ritorno quindi non e' una voce della pila di
   * navigazione: e' un passo solo, ricordato qui, che vale finche' si resta sulla chat di partenza.
   */
  fun openForkOrigin() {
    val copy = runtime.activeConversationId.value ?: return
    val origin = state.value.forkOrigin?.id ?: return
    openConversation(origin, keep = null)
    branchReturn.value = copy to origin
  }

  /** Giro 3 (N-E) · Indietro dalla chat di partenza: si torna alla copia. Falso (e niente) se non c'e' un ritorno valido. */
  fun backToBranch(): Boolean {
    val (copy, origin) = branchReturn.value ?: return false
    if (runtime.activeConversationId.value != origin || !state.value.returnsToBranch) {
      branchReturn.value = null
      return false
    }
    openConversation(copy, keep = null)
    return true
  }

  /** F12.pampai.6b2-bis (§ 6.7) · «Nuova chat da qui» in corso: un secondo tocco non fa una seconda copia, e la voce e' spenta. */
  private val copyingFlow = MutableStateFlow(false)
  val copying: StateFlow<Boolean> = copyingFlow.asStateFlow()

  /**
   * F12.pampai.6b2-bis (§§ 6.1, 6.7) · **«Nuova chat da qui»**: una chat nuova col ramo mostrato fino a [message] compresa
   * (`ConversationsRepository.copyBranch`), che si apre al posto di questa col campo vuoto e la notifica «Nuova chat: riparti
   * da qui.» (e quanti allegati non c'erano piu'). Solo su una risposta riuscita e non mentre Aria lavora su questa
   * conversazione; una copia alla volta ([copying]). Se non riesce si resta qui, con la notifica dello spazio o quella
   * generale.
   */
  fun newChatFromHere(message: Message) {
    if (copyingFlow.value) return
    val id = runtime.activeConversationId.value ?: return
    if (message.conversationId != id || message.role != MessageRole.ASSISTANT || message.status != MessageStatus.DONE) return
    if (state.value.live?.isBusy == true) return
    copyingFlow.value = true
    viewModelScope.launch {
      try {
        when (val result = conversations.copyBranch(id, message.id, wallClock())) {
          is dev.pampa.pampai.core.assistant.db.CopyResult.Copied -> {
            // Giro 2 · Il modello scelto per la chat di partenza passa alla copia (le chiavi `chat.‹id›` di sempre); se non
            // ce n'e' uno, niente. Un errore qui non toglie la copia: si apre col modello di serie.
            try {
              runtime.modelSelection.copyChoice(id, result.conversationId)
            } catch (e: kotlinx.coroutines.CancellationException) {
              throw e
            } catch (ignored: Exception) {
            }
            // Se nel frattempo si e' andati altrove, la copia c'e' (nel cassetto) ma non si strappa via chi e' altrove. Giro 2
            // (verifica 3, nota 3): nemmeno se intanto e' partita una domanda qui, perche' la risposta arriva in questa chat.
            // In tutti e due i casi la notifica dice che la chat nuova e' pronta fra le chat.
            val opened = runtime.activeConversationId.value == id && state.value.live?.isBusy != true
            if (opened) openConversation(result.conversationId, keep = result.conversationId)
            notices.tryEmit(newChatNotice(result.missingAttachments, opened))
          }
          is dev.pampa.pampai.core.assistant.db.CopyResult.Failed -> notices.tryEmit(
            if (result.reason == dev.pampa.pampai.core.assistant.db.CopyFailure.SPACE) NEW_CHAT_NO_SPACE else NEW_CHAT_FAILED,
          )
        }
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (e: Exception) {
        notices.tryEmit(NEW_CHAT_FAILED)
      } finally {
        copyingFlow.value = false
      }
    }
  }

  /**
   * Cosa si ferma lasciando la chat aperta: solo cio' che non avrebbe senso altrove. L'ascolto
   * dell'app (la domanda che ne uscirebbe finirebbe nella chat lasciata), e una risposta in una
   * chat temporanea, che sta per sparire: cancellarle il pavimento sotto i piedi mentre scrive
   * lascerebbe messaggi orfani.
   */
  private fun leaveCurrent() {
    voicePreparation.cancel()
    val track = runtime.liveTrack.value
    val owner = track.owner
    if (owner.surface != Surface.APP || owner.conversationId != track.app) return
    val live = runtime.state.value
    when {
      live is AssistantState.Listening || live == AssistantState.Transcribing -> runtime.cancelListening(Surface.APP)
      runtime.isBusy && (temporaryNext.value || state.value.temporary) -> runtime.cancel()
    }
  }

  /**
   * La cancellazione delle temporanee: da disco e dalla memoria dell'engine.
   *
   * Sta nelle azioni che lasciano la chat (chat nuova, apertura di un'altra), cosi' avviene
   * *prima* che la prossima possa nascere: nessuna cancellazione in ritardo puo' portarsi via la
   * temporanea appena creata. L'osservatore in `init` copre le uscite che non passano di qui (il
   * cassetto, un chip, una notifica) e per la stessa ragione cancella solo quando la conversazione
   * appena aperta non e' temporanea. Chi chiude l'app e' coperto da [onCleared] e, se il processo
   * muore, dalla pulizia all'avvio in `AssistantRuntime`.
   */
  private fun dropTemporary(keep: Long? = null) {
    viewModelScope.launch { engine.dropTemporary(keep) }
  }

  override fun onCleared() {
    runtime.chatShown(this, false)
    leaveField()
    // Riaperta PampAI prima che questa Activity finisse, la chat aperta e la temporanea sono già della nuova, anche se un dialogo la copre.
    if (runtime.pageAlive(this, false)) return super.onCleared()
    // D4 = B: chiudendo la chat si azzera lo snapshot della memoria di quella conversazione.
    runtime.activeConversationId.value?.let(engine::closeConversation)
    // L'app chiusa per davvero (non un giro di schermo, non le impostazioni sopra la chat): la
    // temporanea aperta se ne va. Nello scope del runtime, che a quest'ora e' l'unico ancora vivo.
    // Non mentre sta rispondendo: cancellarle il pavimento sotto i piedi lascerebbe messaggi
    // orfani, e al prossimo avvio ci pensa il runtime.
    if (!runtime.isBusy) runtime.scope.launch { engine.dropTemporary() }
    super.onCleared()
  }

  /** La scorciatoia "Ultima": riapre la conversazione piu' recente (o ne inizia una, se non ce ne sono). */
  fun openLast() = viewModelScope.launch {
    val last = conversations.latest()
    if (last != null) open(last.id) else newConversation()
  }

  /**
   * Modifica e rinvia: una versione nuova della domanda, sorella di quella di prima, con un ramo
   * suo. Le risposte di prima non si cancellano: restano fra le versioni ("‹ 1/2 ›").
   *
   * Gli allegati li ricopia l'engine dalla domanda di prima, file compresi, e ci aggiunge quelli del vassoio: "cosa c'e' in questa
   * foto?" corretto in "…in questa immagine?" arriva al modello con l'immagine. Con Aria al
   * lavoro va in coda come ogni altro invio.
   *
   * @return come [send]: false se non e' partita ne' e' in coda.
   */
  /**
   * Il tocco su "Aria e' spenta: accendila". Con il consenso gia' dato basta riaccenderla, qui, senza
   * mandare nessuno a cercare l'interruttore in fondo alle impostazioni; senza consenso torna falso e
   * chi chiama apre la pagina del consenso.
   */
  fun turnOnAria(): Boolean {
    if (!state.value.settings.consentAccepted) return false
    viewModelScope.launch { settingsStore.setEnabled(true) }
    return true
  }

  suspend fun editAndResend(message: Message, newText: String, sourceOverride: String? = null, onStarted: () -> Unit = {}): Boolean {
    val mine = Departing()
    return departing(mine) { editNow(message, newText, sourceOverride, mine, onStarted) }
  }

  private suspend fun editNow(message: Message, newText: String, sourceOverride: String?, mine: Departing, onStarted: () -> Unit): Boolean {
    retryClock.cancel()
    val epoch = textPreparationGeneration
    if (message.conversationId != runtime.activeConversationId.value) return false
    // Un testo di un'altra app aggiunto durante la modifica parte con lei.
    val quoted = sharedText.value
    if (newText.isBlank() && quoted == null) return false
    if (state.value.blockedByConsent) {
      notices.tryEmit("Aria è spenta: accendila nelle impostazioni.")
      return false
    }
    val policy = runtime.modelSelection.state.value.selected(message.conversationId)
    discardForgotten()
    val sending = takenBack(newText)
    val staying = takenBack(field?.text) - sending.toSet()
    val capturedWebSearch = webSearchNext.value && staying.none { it.request.forceWebSearch }
    // Le foto di prima le ricopia il motore: dal vassoio partono solo quelle nuove, e il limite vale per tutte insieme.
    val tray = trayWithout(staying)
    val others = sourceOverride == SOURCE_SHARE || fromAnotherApp(message)
    // Come in [send]: un file condiviso aggiunto durante la modifica porta con sé la sua provenienza.
    val capturedSource = if (quoted != null || others || draftSource == SOURCE_SHARE) SOURCE_SHARE else SOURCE_APP
    val captured = AssistantRequest(message.conversationId, quoted?.under(newText) ?: newText, AskMode.TEXT, tray, anchor = Anchor.Edit(message.id),
      modelPolicy = policy, source = capturedSource, forceWebSearch = capturedWebSearch, words = if (others) "" else newText)
    mine.keep(captured, sending)
    val before = if (tray.isEmpty()) emptyList() else conversations.pendingAttachmentsOf(message.id)
    if (!stillInTray(tray)) return false
    val added = tray.filter { new -> before.none { it.bytes.contentEquals(new.bytes) } }
    if (tray.isNotEmpty() && before.size + added.size > MAX_ATTACHMENTS) {
      notices.tryEmit("Al massimo $MAX_ATTACHMENTS allegati per messaggio, compresi quelli che la domanda ha già.")
      return false
    }
    val request = captured.copy(attachments = added)
    mine.keep(request, sending, tray)
    try { if (!SendAdmission(engine::preflight).admit(request) {
        epoch == textPreparationGeneration && message.conversationId == runtime.activeConversationId.value &&
          stillInTray(tray) && !state.value.blockedByConsent && sharedText.value === quoted
      }) return false }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: Exception) { notices.emit(e.message ?: "Bozza conservata"); return false }
    if (!submitPrepared(request, epoch, sending, onStarted, tray)) return false
    if (quoted != null) sharedText.value = null
    emitHaptic(FluidHapticEvent.Confirm)
    if (capturedWebSearch) webSearchNext.value = false
    draftLeft(capturedSource)
    silenceReading("domanda")
    return true
  }

  /**
   * Rigenera la risposta, anche con un altro servizio o modello: una versione nuova, sorella di
   * quella di prima, alla stessa domanda (testo e allegati li rilegge l'engine dal disco).
   *
   * Un [override] che nomina solo la chat porta con se' il profondo di quel servizio dalle
   * impostazioni: altrimenti la domanda difficile rigenerata "con Gemini" andrebbe al modello
   * profondo di default, non a quello che l'utente ha scelto.
   */
  fun regenerate(message: Message, override: ProviderOverride? = null, rewrite: dev.pampa.pampai.core.assistant.runtime.AnswerRewrite? = null): kotlinx.coroutines.Job {
    // Un tocco su «Riprova» (o «Rigenera», «Usa ‹servizio›») ferma il conto del riprovo da solo: parte adesso.
    retryClock.cancel()
    // Giro 1 di correzioni (nota 6): la variante chiesta, per il riprovo da solo; ogni altra scelta la dimentica.
    askedVariant = rewrite?.let { variant ->
      message.parentId?.takeIf { message.role == MessageRole.ASSISTANT }?.let { AskedVariant(it, message, variant) }
    }
    // § 4.2 · «Rigenera» o una variante ferma «Leggi».
    silenceReading("domanda")
    return regenerateNow(message, override, rewrite)
  }

  private fun regenerateNow(message: Message, override: ProviderOverride? = null, rewrite: dev.pampa.pampai.core.assistant.runtime.AnswerRewrite? = null) = viewModelScope.launch {
    val epoch = textPreparationGeneration
    val generation = runtime.requestGeneration
    if (message.conversationId != runtime.activeConversationId.value) return@launch
    if (state.value.blockedByConsent) {
      notices.tryEmit("Aria è spenta: accendila nelle impostazioni.")
      return@launch
    }
    val selected = if (override != null) {
      val id = override.chatModel ?: state.value.settings.chatModel(override.provider)
      id?.let { ModelPolicy(dev.pampa.pampai.core.assistant.runtime.ExactModel(override.provider, it), runtime.modelSelection.state.value.selected(message.conversationId)?.effort) }
    } else runtime.modelSelection.state.value.selected(message.conversationId)
    val completed = override?.copy(chatModel = selected?.identity?.model, deepModel = selected?.identity?.model)
    // La domanda e' il padre della risposta: niente ricerca per posizione nella lista, che dopo un
    // cambio di conversazione a meta' tocco poteva non contenerla piu'.
    val question = if (message.role == MessageRole.USER) message else message.parentId?.let { conversations.message(it) }
    if (question == null || epoch != textPreparationGeneration || message.conversationId != runtime.activeConversationId.value) return@launch

    val sharedOrigin = withContext(Dispatchers.IO) {
      SharedMessageProvenance(context).isShared(message.conversationId, question.id)
    }
    val request = AssistantRequest(
      message.conversationId, question.text, AskMode.TEXT, emptyList(), Surface.APP, completed,
      anchor = Anchor.Regenerate(message.id), modelPolicy = selected,
      retryResearch = override == null && message.role == MessageRole.ASSISTANT && message.status != MessageStatus.DONE,
      source = if (sharedOrigin) SOURCE_SHARE else SOURCE_APP,
      shareConfirmed = false,
      // F12.pampai.6b2 (§ 5.2): la variante e' solo una riga nel contesto in coda; il resto e' «Rigenera» di sempre.
      rewrite = rewrite?.takeIf { message.role == MessageRole.ASSISTANT },
    )
    try {
      SendAdmission(engine::preflight).dispatch(request, {
        epoch == textPreparationGeneration && message.conversationId == runtime.activeConversationId.value &&
          generation == runtime.requestGeneration && !state.value.blockedByConsent
      }) { runtime.submitIfCurrent(request, generation) }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: Exception) { notices.emit(e.message ?: "Immagini incompatibili") }
  }

  /**
   * Le frecce delle versioni: si passa al ramo di [messageId] (una sorella di un messaggio del
   * cammino). Non mentre Aria lavora su questa conversazione: la domanda in corso si attacca alla
   * foglia di adesso, e spostarla sotto i suoi piedi la farebbe finire in un altro ramo.
   */
  fun selectVersion(messageId: Long) = viewModelScope.launch {
    if (state.value.live?.isBusy == true) return@launch
    val conversationId = state.value.conversation?.id ?: runtime.activeConversationId.value ?: return@launch
    runCatching { conversations.selectVersion(conversationId, messageId) }
    // C8: il ramo e' cambiato, il dopo-turno di una risposta rimasta fuori dal ramo attivo non scrive piu' niente.
    runCatching { engine.invalidateAfterTurn(conversationId) }
  }

  /**
   * Avvisi brevi per chi usa la chat (un allegato troppo grande, uno di troppo): prima questi casi
   * finivano nel nulla, e il file scelto semplicemente non compariva.
   */
  val notices = MutableSharedFlow<String>(extraBufferCapacity = 4)

  /** Un file scelto dal picker: immagini rimpicciolite, PDF e testi come documenti. */
  fun attach(uri: Uri) = viewModelScope.launch { attachNow(uri) }

  /**
   * F12.pampai.6c (P-07) · Lo stesso allegato di [attach], aspettato: vero quando e' fra quelli della prossima domanda. Il
   * campo lo usa per chiudere la consegna animata della foto con il suo esito.
   */
  suspend fun attachNow(uri: Uri): Boolean {
    val epoch = composerEpoch.value
    val chatId = runtime.activeConversationId.value
    if (pendingAttachments.value.size >= MAX_ATTACHMENTS) {
      notices.tryEmit("Al massimo $MAX_ATTACHMENTS allegati per messaggio.")
      return false
    }
    val attachment = withContext(Dispatchers.IO) { load(uri) } ?: return false
    if (epoch != composerEpoch.value || (chatId != null && runtime.activeConversationId.value != chatId)) return false
    // Altri file arrivati insieme possono aver riempito il vassoio intanto.
    if (pendingAttachments.value.size >= MAX_ATTACHMENTS) {
      notices.tryEmit("Al massimo $MAX_ATTACHMENTS allegati per messaggio.")
      return false
    }
    pendingAttachments.value = (pendingAttachments.value + attachment).take(MAX_ATTACHMENTS)
    return true
  }

  fun removeAttachment(index: Int) = changeAttachment(index, null)

  /**
   * F12.pampai.6c (P-06) · Il ritaglio [cropped] prende il posto dell'allegato in [index], nello stesso posto del vassoio;
   * gli altri restano. Un indice che non c'e' piu' (l'allegato e' stato tolto nel frattempo) non cambia niente.
   */
  fun replaceAttachment(index: Int, cropped: PendingAttachment) = changeAttachment(index, cropped)

  private fun changeAttachment(index: Int, replacement: PendingAttachment?) {
    val now = pendingAttachments.value
    val old = now.getOrNull(index) ?: return
    // Stesso nome e stessi byte possono appartenere a due domande. Conta l'oggetto entrato nel vassoio con la X.
    val owner = taken.firstOrNull { item -> item.request.attachments.any { it === old } }
    if (owner != null) {
      val changed = runtime.changeHeldAttachment(owner.token, old, replacement) ?: return
      taken = taken.map { if (it === owner) changed else it }
    }
    pendingAttachments.value = now.mapIndexedNotNull { i, attachment -> if (i == index) replacement else attachment }
  }

  private suspend fun load(uri: Uri): PendingAttachment? {
    val resolver = context.contentResolver
    // Un provider che lancia (permesso revocato, URI scaduto) non deve far cadere la chat.
    val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: "application/octet-stream"
    // Giro 1 di correzioni (nota 8): senza `DISPLAY_NAME` l'ultimo pezzo dell'Uri puo' essere un percorso
    // (`primary:Download/Ricette/dispensa.jpg`): ne resta solo il nome, o «allegato».
    val name = AttachmentFiles.shownName(uri, runCatching {
      resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull())
    val size = runCatching {
      resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null }
    }.getOrNull()
    // Prima di leggerlo tutto in memoria: un video da un giga non deve arrivare a readBytes().
    if (size != null && size > MAX_BYTES) {
      notices.tryEmit("\"$name\" è troppo grande: il limite è ${MAX_BYTES / 1024 / 1024} MB.")
      return null
    }
    val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }
      .onFailure { Log.w(TAG, "allegato illeggibile: $uri", it) }
      .getOrNull()
    if (bytes == null) {
      notices.tryEmit("Non riesco a leggere \"$name\".")
      return null
    }
    if (bytes.size > MAX_BYTES) {
      notices.tryEmit("\"$name\" è troppo grande: il limite è ${MAX_BYTES / 1024 / 1024} MB.")
      return null
    }
    return if (mime.startsWith("image/")) {
      PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", name, reader.shrinkImage(bytes))
    } else {
      PendingAttachment(AttachmentKind.DOCUMENT, if (mime == "application/octet-stream" && name.endsWith(".pdf", true)) "application/pdf" else mime, name, bytes)
    }
  }

  companion object {
    private const val TAG = "ChatViewModel"
    private const val SOURCE_APP = "app"
    private const val SOURCE_SHARE = "share"
    private const val KEY_DRAFT_SOURCE = "draft_source"
    private const val KEY_TAKEN = "taken_back"
    private const val KEY_COMPOSER_EPOCH = "composer_epoch"
    private const val CHAT_GONE = "Questa chat non c'è più: è stata eliminata."

    /**
     * F12.pampai.6b1 (decisione di Alessio del 10/12) · I tick di un'attesa per un limite dell'engine: **uno quando l'attesa
     * comincia** e **uno quando Aria riprova** (dall'attesa a un altro stato al lavoro), mai uno a ogni secondo. Il cambio di
     * servizio ha il suo `ProviderSwitched`, uno stop o un errore i loro colpi: niente tick in piu'.
     */
    internal fun waitTicks(before: AssistantState?, current: AssistantState): List<FluidHapticEvent> = when {
      current is AssistantState.WaitingRateLimit && before !is AssistantState.WaitingRateLimit -> listOf(FluidHapticEvent.WaitTick)
      // Giro 2 (Opus 2): il conto che riparte piu' in alto e' un'attesa nuova dopo un riprovo andato a vuoto (l'engine non
      // pubblica uno stato quando riprova). F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 2): la ripresa ha gia' il suo tick
      // (`restartTick`, un secondo dopo `WaitingRateLimit(…, 1)`), quindi dopo una ripresa gia' suonata questo e' l'inizio di
      // un'altra attesa: un tick. Senza ripresa suonata (l'engine che riparte prima del secondo) e' il tick solo dei due.
      // E' la stessa regola di `LiveQuestionFacts` e di `WaitSpeech`.
      current is AssistantState.WaitingRateLimit && before is AssistantState.WaitingRateLimit &&
        current.secondsLeft > before.secondsLeft -> listOf(FluidHapticEvent.WaitTick)
      before is AssistantState.WaitingRateLimit && current !is AssistantState.WaitingRateLimit && current.isBusy &&
        current !is AssistantState.SwitchingProvider -> listOf(FluidHapticEvent.WaitTick)
      else -> emptyList()
    }

    /**
     * Giro 2 (Sonnet 5) · Cosa dice TalkBack da sola quando una domanda finisce: «Risposta pronta.» o la frase dell'errore,
     * la stessa della chat. Null: niente (uno stop, uno stato al lavoro, una risposta senza il colpo di fine).
     */
    internal fun announcementFor(before: AssistantState?, current: AssistantState, events: List<FluidHapticEvent>): String? = when {
      current is AssistantState.Done && FluidHapticEvent.ReplyReady in events -> "Risposta pronta."
      current is AssistantState.Failed && before?.isBusy == true -> AssistantTexts.failure(AriaFailures.classify(current), inChat = true)
      else -> null
    }

    /** F12.pampai.6b2 (§ 4.2) · Quanto si aspetta che la voce del telefono parta, prima di rimettere «Leggi» [O]. */
    internal const val READ_START_MS = 5_000L

    /** Lo stesso con la voce cloud, che sintetizza dalla rete [O]. */
    internal const val READ_START_CLOUD_MS = 15_000L

    /** Il silenzio dopo una frase che vale come fine della lettura, con la voce del telefono [O]. */
    internal const val READ_END_MS = 1_500L

    /** Lo stesso con la voce cloud: la frase dopo si sintetizza in al piu' 4 s (`AriaSpeaker.CLOUD_TIMEOUT_MILLIS`) [O]. */
    internal const val READ_END_CLOUD_MS = 4_500L

    /**
     * Giro 1 di correzioni (D-1) · Il paracadute di «Leggi»: se per tanto la voce non da' segni (nessuna frase che comincia o
     * finisce, nessun cambio di «sta parlando»), la lettura e' finita per forza [O]. 30 s sono una frase di una settantina di
     * parole senza un punto ne' un a capo: le risposte di Aria non ne hanno; la voce cloud ha in piu' al piu' 4 s di sintesi.
     */
    internal const val READ_STALL_MS = 30_000L

    /** D-4 (10/12) · Per quanto, dopo un `Error`, il tick d'inizio di un'attesa non suona. */
    internal const val ERROR_QUIET_MS = 300L

    /** Gli esiti di una scrittura riuscita (`ToolOutcome`). */
    private val DoneOutcomes = setOf(dev.antigravity.fluidengine.ai.tools.ToolOutcome.COMPLETED, dev.antigravity.fluidengine.ai.tools.ToolOutcome.ACCEPTED)
    const val MAX_ATTACHMENTS = 5
    const val MAX_BYTES = 25 * 1024 * 1024

    /**
     * Lo stato vivo e' di questa chat? Il padrone deve lavorare sulla conversazione aperta. Se e'
     * l'app, basta (anche a conversazione non ancora nata: tutte e due nulle). Se e' l'overlay,
     * solo su una conversazione che esiste, e mai con l'ascolto o la trascrizione, che sono della
     * sua barra.
     */
    internal fun owns(track: LiveTrack, state: AssistantState): Boolean {
      val owner = track.owner
      if (owner.conversationId != track.app) return false
      if (owner.surface == Surface.APP) return true
      return owner.conversationId != null &&
        state !is AssistantState.Listening && state != AssistantState.Transcribing && state != AssistantState.HeardNothing
    }
  }
}

/** F12.pampai.6b2-bis (§ 6.7) · La notifica della chat nuova di «Nuova chat da qui», con gli allegati che non c'erano piu'. */
internal fun newChatNotice(missingAttachments: Int, opened: Boolean = true): String {
  val head = if (opened) NEW_CHAT_NOTICE else NEW_CHAT_READY
  return when (missingAttachments) {
    0 -> head
    1 -> "$head 1 allegato non c'era più."
    else -> "$head $missingAttachments allegati non c'erano più."
  }
}

internal const val NEW_CHAT_NOTICE = "Nuova chat: riparti da qui."

/** Giro 2 (verifica 3, nota 3) · La copia e' fatta ma la pagina non la apre (Aria lavora qui, o si e' andati altrove). */
internal const val NEW_CHAT_READY = "La chat nuova è pronta: la trovi fra le chat."
internal const val NEW_CHAT_NO_SPACE = "Non c'è abbastanza spazio per la chat nuova."
internal const val NEW_CHAT_FAILED = "Non sono riuscita a fare la chat nuova."

/** Quanto «Condividi» resta fermo dopo un file pronto: il tempo che il selettore di Android copra la pagina. */
internal const val SHARE_GUARD_MILLIS = 1_000L
