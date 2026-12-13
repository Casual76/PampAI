package dev.pampa.pampai.feature.assistant.chat

import kotlinx.coroutines.launch
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.em
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBackIosNew
import dev.antigravity.fluidengine.ui.fluid.icons.VisibilityOff
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPriority
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.chat.fluidChatTurn
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScrollKeys
import dev.antigravity.fluidengine.aiui.halo.FluidHaloMood
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureDetailsSheet
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureReport
import dev.antigravity.fluidengine.foundation.EngineCompatibility
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidImageViewer
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassQualityScrollConnection
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassQuality
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import dev.pampa.pampai.core.assistant.db.Attachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.remote.RemoteStatus
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.runtime.ProviderOverride
import java.io.File

/**
 * La chat con Aria: le domande, le risposte con la loro telemetria, e in fondo la barra per
 * continuare. Mentre una risposta arriva la si vede formarsi qui; lo stato vivo viene dal runtime,
 * il testo che resta da Room.
 *
 * F12.pampai.6b1 (§ 1): la pagina e' una `FluidScreen` con la barra dichiarata dell'engine. Il fondale opaco (fondo,
 * luce della voce) e' di PampAI, registrato per primo in [ChatBackdrops.canvas] e passato alla schermata come canvas
 * ereditato; il corpo lo registra la schermata; la barra e il composer (nell'`overlay`) rifrangono la pila dei due.
 */
@Composable
fun ChatRoute(
  bottomInset: Dp,
  backdrops: ChatBackdrops,
  onChip: (AnswerChip) -> Unit,
  onOpenMenu: () -> Unit,
  onOpenSettings: () -> Unit,
  /** La pagina del consenso, per "Aria e' spenta" quando il consenso non c'e' ancora. */
  onOpenConsent: () -> Unit = onOpenSettings,
  /** Apre «Cosa ricordo di te» al tocco su una card memoria in chat. */
  onOpenMemory: () -> Unit = {},
  /** F12.pampai.6b1 (C3) · «Apri le chiavi» sotto un limite del giorno o una chiave rifiutata. */
  onOpenKeys: () -> Unit = onOpenSettings,
  /** F12.pampai.6b1 (§ 5.2) · La sezione dei modelli nelle impostazioni («Scegli a mano» della scelta guidata). */
  onOpenModels: () -> Unit = onOpenSettings,
  /**
   * Verifica 1 (chat, rilievo 1) · Vero quando la chat va dietro alla pagina «Conversazioni» del telefono: come il cassetto
   * del tablet, il riprovo da solo si mette in pausa e riparte tornando con Indietro, invece di fermarsi.
   */
  pausedBehind: () -> Boolean = { false },
  viewModel: ChatViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val draft by viewModel.draft.collectAsStateWithLifecycle()
  val handoffDraft by viewModel.handoffDraft.collectAsStateWithLifecycle()
  val speaking by viewModel.speaking.collectAsStateWithLifecycle()
  val plugins by viewModel.plugins.collectAsStateWithLifecycle()
  val plugin by viewModel.plugin.collectAsStateWithLifecycle()
  val deepNext by viewModel.deepNext.collectAsStateWithLifecycle()
  val thinkingAuto by viewModel.thinkingAuto.collectAsStateWithLifecycle()
  val remote by viewModel.remoteStatus.collectAsStateWithLifecycle()
  val scope = androidx.compose.runtime.rememberCoroutineScope()
  val context = LocalContext.current
  val preparationLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
  val behind by androidx.compose.runtime.rememberUpdatedState(pausedBehind)
  androidx.compose.runtime.DisposableEffect(viewModel, preparationLifecycle, context) {
    // Giro 1 (Opus 1, Sonnet 1): l'app non dichiara `configChanges`, quindi una rotazione (o il tema, o la finestra allargata
    // sul Tab) ricrea l'attivita'. Quella non e' un'uscita dalla chat: il conto del riprovo da solo resta, in pausa.
    val activity = context.findActivity()
    val changing = { activity?.isChangingConfigurations == true || behind() }
    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
      if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) viewModel.onChatHidden(changing())
    }
    preparationLifecycle.lifecycle.addObserver(observer)
    onDispose { preparationLifecycle.lifecycle.removeObserver(observer); viewModel.onChatHidden(changing()) }
  }
  val preparingVoice by viewModel.preparingVoice.collectAsStateWithLifecycle()
  val composerEpoch by viewModel.composerEpoch.collectAsStateWithLifecycle()
  val composer = androidx.compose.runtime.key(composerEpoch) { rememberComposerState(composerEpoch) }
  // L'immagine aperta resta ricordata anche a visualizzatore chiuso: l'uscita del foglio la disegna ancora.
  var viewing by remember { mutableStateOf<Attachment?>(null) }
  var viewerOpen by remember { mutableStateOf(false) }
  var details by remember { mutableStateOf<FluidFailureReport?>(null) }
  val notifications = LocalFluidNotificationHostState.current
  LaunchedEffect(viewModel) {
    viewModel.notices.collect { text ->
      val host = notifications
      if (host != null) host.show(FluidNotification(id = "chat-${System.nanoTime()}", title = "Aria", message = text, durationMillis = 3_500L))
      else android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    }
  }
  // Tornando nella chat, una domanda rimasta in coda mentre l'app era dietro parte adesso: dal
  // secondo piano il service in primo piano non si sarebbe avviato.
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(lifecycle, viewModel) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.onChatVisible() }
  }
  // Un testo da fuori ("Condividi con Aria", una domanda tolta dalla coda) si aggiunge al campo.
  LaunchedEffect(draft) {
    val incoming = draft ?: return@LaunchedEffect
    composer.fill(incoming, viewModel.currentDraftSource())
    viewModel.draft.value = null
  }
  // R11: se la bozza e' stata ripristinata da ComposerState.Saver dopo morte del processo, riallinea il ViewModel.
  LaunchedEffect(composer.source) {
    if (composer.source == ComposerState.SOURCE_SHARE && composer.text.isNotBlank()) viewModel.markNextShare()
  }

  LaunchedEffect(handoffDraft, composer) {
    val incoming = handoffDraft ?: return@LaunchedEffect
    // The handoff already advanced composerEpoch. Append if the user typed before this effect.
    composer.fill(incoming)
    viewModel.handoffDraft.value = null
  }

  // F12.pampai.6b1 (C10, DC-1, DC-1b) · L'aptica della risposta: gli eventi del ViewModel in primo piano e il tick per
  // carattere coi suoi cancelli.
  val typingHaptics by viewModel.typingHaptics.collectAsStateWithLifecycle()
  val currentSpeaking by rememberUpdatedState(speaking)
  ReplyHaptics(
    answering = viewModel.replySamples,
    events = viewModel.replyEvents,
    typing = typingHaptics,
    speaking = { currentSpeaking },
  )
  // Giro 2 (Sonnet 5): TalkBack dice «Risposta pronta.» e la frase di un errore, una volta.
  ChatAnnouncer(viewModel.announcements)

  // Una lista per conversazione: si apre in fondo, e tornando dalle impostazioni resta dov'era.
  val scrollKeys = rememberFluidChatScrollKeys()
  val scrollKey = scrollKeys.keyFor(state.conversation?.id, liveShown = state.live != null)
  val scroll = rememberFluidChatScroll(scrollKey)
  val listState = scroll.list
  // F12.pampai.6b3 (tappa 7, § 2.5, P-45 + P-67): seguito dell'engine (`FluidFollowBottom`) e registro `debug` (`ChatFollow`).
  ChatFollow(scroll)
  val turns = remember(state.messages) { chatTurns(state.messages) }
  val lastTurnAnswerId = remember(turns) { turns.lastOrNull()?.answer?.id }
  val hasTurns = turns.isNotEmpty() || state.live != null
  val followLog by rememberUpdatedState(LocalChatFollowLog.current)
  val currentTurns by rememberUpdatedState(turns)
  val currentLive by rememberUpdatedState(state.live)
  var lastRevealedKey by remember(scrollKey) { mutableStateOf<String?>(null) }
  var revealStartLive by remember(scrollKey) { mutableStateOf<AssistantState?>(null) }
  var revealSawBusy by remember(scrollKey) { mutableStateOf(false) }
  val revealTurn: (String) -> Unit = { key ->
    lastRevealedKey = key
    revealStartLive = currentLive
    revealSawBusy = false
    logRevealTurn(followLog, turnLogNumber(currentTurns, key))
    scroll.revealTurn(key)
  }
  val currentRevealTurn by rememberUpdatedState(revealTurn)
  // Se un invio fallisce o torna a riposo prima di scrivere in Room mentre `revealTurn` attende il turno, annulla l'attesa.
  LaunchedEffect(scrollKey, state.live, turns) {
    val live = state.live
    if (scroll.awaitingTurn.value && live?.isBusy == true) revealSawBusy = true
    val key = lastRevealedKey
    val present = key != null && (turns.any { it.key == key } || (turns.isEmpty() && live != null && live !is AssistantState.Idle && key == turnKey(null)))
    if (scroll.awaitingTurn.value && !present &&
      (((live is AssistantState.Failed || live is AssistantState.Cancelled) && live !== revealStartLive) ||
        (live == null && revealSawBusy))
    ) {
      revealSawBusy = false
      scroll.cancelReveal()
    }
  }
  // F12.pampai.6b3 (§ 2.3) · Una domanda in coda che parte davvero porta in cima il suo turno SOLO se `following` e' vero
  // quando la domanda compare in Room: chi sta rileggendo piu' in alto non viene spostato.
  val queuedStarts by viewModel.queuedStarts.collectAsStateWithLifecycle()
  var seenUserIds by remember(scrollKey) {
    mutableStateOf(state.messages.filter { it.role == MessageRole.USER }.map { it.id }.toSet())
  }
  var handledQueuedStart by remember(scrollKey) { mutableLongStateOf(queuedStarts) }
  var awaitingQueuedQuestion by remember(scrollKey) { mutableStateOf(false) }
  var queuedStartLive by remember(scrollKey) { mutableStateOf<AssistantState?>(null) }
  var queuedSawBusy by remember(scrollKey) { mutableStateOf(false) }
  LaunchedEffect(scrollKey, queuedStarts, state.messages, state.live) {
    if (queuedStarts != handledQueuedStart) {
      handledQueuedStart = queuedStarts
      awaitingQueuedQuestion = true
      queuedStartLive = state.live
      queuedSawBusy = false
    }
    if (awaitingQueuedQuestion && state.live?.isBusy == true) queuedSawBusy = true
    val users = state.messages.filter { it.role == MessageRole.USER }
    val fresh = users.lastOrNull { it.id !in seenUserIds }
    seenUserIds = users.mapTo(HashSet()) { it.id }
    if (awaitingQueuedQuestion) {
      val live = state.live
      if (fresh != null) {
        awaitingQueuedQuestion = false
        queuedSawBusy = false
        if (scroll.following.value) currentRevealTurn(turnKey(fresh.parentId))
      } else if (
        ((live is AssistantState.Failed || live is AssistantState.Cancelled) && live !== queuedStartLive) ||
        (live == null && queuedSawBusy)
      ) {
        awaitingQueuedQuestion = false
        queuedSawBusy = false
      }
    }
  }

  // Giro 3 (N-E, N-T1) · Sulla chat di partenza aperta dal segno del ramo, Indietro torna alla copia (ChatViewModel.backToBranch).
  // Un menu, un foglio o il cassetto aperti sopra registrano il loro Indietro dopo, e passano prima.
  dev.antigravity.fluidengine.ui.fluid.FluidBackHandler(enabled = state.returnsToBranch) { viewModel.backToBranch() }

  // Giro 3 (N-T3) · Dove comincia il campo (in coordinate della radice): la riga delle azioni che si apre sotto di lui fa
  // scorrere la pagina fino a stare sopra (ChatReveal, letta dalle risposte).
  val composerTop = remember { androidx.compose.runtime.mutableFloatStateOf(Float.POSITIVE_INFINITY) }
  val reveal = remember(listState) { ChatReveal(listState) { composerTop.floatValue } }

  val lastUserId = remember(state.messages) { state.messages.lastOrNull { it.role == MessageRole.USER }?.id }
  val expandedAnswer = androidx.compose.runtime.saveable.rememberSaveable(state.conversation?.id, lastUserId) {
    mutableStateOf<Long?>(null)
  }
  // I servizi pronti per "Rigenera con…", nell'ordine dell'utente.
  val readyProviders = remember(state.settings.chatOrder, state.keys) { state.settings.chatOrder.filter { state.keys[it]?.verified == true } }
  // F12.pampai.6b2 (§ 5.1) · «Chiedi a ‹servizio›»: con «Solo modelli gratuiti» acceso solo i servizi con un modello gratuito.
  val askable = remember(readyProviders, state.settings, state.catalogues) { askableProviders(readyProviders, state.settings, state.catalogues) }
  // § 1.2 · «Condividi» c'e' se la chat ha almeno una risposta finita.
  val canShare = remember(state.messages) { state.messages.any { it.role == MessageRole.ASSISTANT && it.status == MessageStatus.DONE && it.text.isNotBlank() } }
  // § 7.1 · La risposta aperta nel foglio «Seleziona testo» (ripiego di P-43). Giro 1 di correzioni (nota 7 dell'interfaccia,
  // D-2): l'id in un `rememberSaveable`, cosi' girando lo schermo il foglio resta aperto sulla stessa risposta.
  var selectingId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Long?>(null) }
  val selecting = remember(selectingId, state.messages) { selectingId?.let { id -> state.messages.firstOrNull { it.id == id } } }
  // § 4.2 · La risposta che si sta leggendo ad alta voce: il suo tasto diventa «Ferma».
  val reading by viewModel.reading.collectAsStateWithLifecycle()
  // § 2.3 · «Condividi» manda la chat intera come file: il selettore di Android si apre quando il file e' pronto.
  val sharing by viewModel.sharing.collectAsStateWithLifecycle()
  // F12.pampai.6b2-bis (§ 6.7) · «Nuova chat da qui» in corso: la voce e' spenta, un secondo tocco non fa niente.
  val copying by viewModel.copying.collectAsStateWithLifecycle()
  // Giro 1 di correzioni (nota 13 dell'interfaccia, nota 9 della logica): un file pronto mentre la pagina si ricrea (una
  // rotazione) aspetta nel canale la pagina nuova, che apre il selettore lo stesso.
  LaunchedEffect(viewModel) {
    viewModel.shareRequests.collect { shared ->
      runCatching { context.startActivity(ChatShare.chooser(context, shared.file, shared.title)) }
    }
  }
  // Le lambda della home cambiano a ogni sua ricomposizione: si legge sempre l'ultima, e le azioni
  // restano lo stesso oggetto (altrimenti ogni item della lista si ricomporrebbe per niente).
  val currentOnChip by rememberUpdatedState(onChip)
  val currentOnOpenSettings by rememberUpdatedState(onOpenSettings)
  val currentOnOpenConsent by rememberUpdatedState(onOpenConsent)
  val currentOnOpenMemory by rememberUpdatedState(onOpenMemory)
  val currentOnOpenKeys by rememberUpdatedState(onOpenKeys)
  val currentComposer by rememberUpdatedState(composer)
  // F12.pampai.6b3 (tappa 8, § 3.6) · I suggerimenti si vedono solo con interruttore acceso e campo vuoto (testo, allegati,
  // microfono): la lambda viene letta via `derivedStateOf` SOLO dentro `AnswerChipRow` dell'ultima risposta, cosi' scrivere
  // nel composer non ricompone la pagina ne' gli item precedenti della lista.
  val followUpsEnabledState = viewModel.followUpsEnabled.collectAsStateWithLifecycle()
  val attachmentsEmptyState = rememberUpdatedState(state.attachments.isEmpty())
  val micOffState = rememberUpdatedState(
    state.live !is AssistantState.Listening && state.live !is AssistantState.Transcribing && !preparingVoice,
  )
  val showFollowUps: () -> Boolean = remember(composer, followUpsEnabledState) {
    { followUpsEnabledState.value && composer.text.isEmpty() && attachmentsEmptyState.value && micOffState.value }
  }
  // Le impostazioni e i cataloghi per «Usa ‹servizio›» (C3): letti quando una risposta fallita li chiede, senza rifare le azioni.
  val currentSettings by rememberUpdatedState(state.settings)
  val currentCatalogues by rememberUpdatedState(state.catalogues)
  // Il conto del riprovo da solo (§ 6.3): ogni item lo legge con un derivedStateOf, cosi' a ogni secondo si ricompone solo
  // la risposta che ce l'ha.
  val autoRetryState = viewModel.autoRetry.collectAsStateWithLifecycle()
  // Giro 1 (Sonnet 4): i servizi gia' al limite per ogni domanda, anche nelle versioni sorelle che non si vedono.
  val limitedState = viewModel.limitedProviders.collectAsStateWithLifecycle()
  // F12.pampai.6b1 (§ 5.2): il consiglio del modello, una volta, e la scelta guidata in un foglio.
  val modelTip by viewModel.modelTip.collectAsStateWithLifecycle()
  val modelTipAnchor by viewModel.modelTipAnchor.collectAsStateWithLifecycle()
  var styleGuide by remember { mutableStateOf(false) }
  val currentOnOpenModels by rememberUpdatedState(onOpenModels)
  // "Rigenera" aspetta finche' Aria lavora (qui o per l'overlay): partirebbe fermandola. Le frecce
  // aspettano solo il lavoro su questa conversazione, che si attacca al ramo di adesso.
  val locked = state.anyBusy
  val versionsLocked = state.live?.isBusy == true
  val answerActions = remember(viewModel, scroll, readyProviders, askable, canShare, locked, versionsLocked, reading, sharing, copying) {
    AnswerActions(
      onResolve = viewModel::resolve,
      onChip = { currentOnChip(it) },
      // F12.pampai.6b3 (§ 2.3, § 2.7 nota 16) · «Rigenera» porta la domanda del turno in cima con `revealTurn`
      // mantenendo intatto il taglio netto (`slotCuts`) della risposta vecchia.
      onRegenerate = { message ->
        val key = regenerateTurnKey(viewModel.state.value.messages, message)
        viewModel.regenerate(message)
        if (!viewModel.state.value.blockedByConsent) currentRevealTurn(key)
      },
      onRegenerateWith = { message, provider ->
        val key = regenerateTurnKey(viewModel.state.value.messages, message)
        viewModel.regenerate(message, ProviderOverride(provider, chatModel = null))
        if (!viewModel.state.value.blockedByConsent) currentRevealTurn(key)
      },
      // .6b2-bis, punto 0 · Su una risposta fermata o fallita, senza i marcatori dei chip del testo grezzo ([AriaCopy]).
      onCopy = { message -> copy(context, AriaCopy.of(message)) },
      // F12.pampai.6b2 (D-1): la chat intera, qualunque sia la risposta da cui si tocca. Il testo di una risposta sola: Copia.
      onShare = { _ -> viewModel.shareChat() },
      onVersion = viewModel::selectVersion,
      onDetails = { details = it },
      onUndoMemory = viewModel::undoMemoryNotice,
      onAnswerMemory = viewModel::answerMemoryNotice,
      onOpenMemory = { currentOnOpenMemory() },
      regenerateWith = askable,
      onCopyPlain = { message -> copy(context, AriaPlainText.of(message.text)) },
      onSelectText = { message -> selectingId = message.id },
      canShare = canShare,
      sharing = sharing,
      reading = reading,
      onRead = viewModel::readAloud,
      onStopReading = viewModel::stopReading,
      // § 5 + § 2.3 · Le varianti fanno una versione nuova nello stesso turno: domanda in cima con `revealTurn`.
      onRewrite = { message, rewrite ->
        val key = regenerateTurnKey(viewModel.state.value.messages, message)
        viewModel.regenerate(message, rewrite = rewrite)
        if (!viewModel.state.value.blockedByConsent) currentRevealTurn(key)
      },
      // .6b2-bis (§ 6.7) · La copia si apre al posto di questa, in fondo come ogni conversazione aperta.
      onNewChatFromHere = viewModel::newChatFromHere,
      copying = copying,
      locked = locked,
      versionsLocked = versionsLocked,
      onOpenKeys = { currentOnOpenKeys() },
      alternativeFor = { failure, tried -> alternativeProvider(failure, readyProviders, tried, currentSettings, currentCatalogues) },
      onCancelAutoRetry = viewModel::cancelAutoRetry,
      runSteps = { run -> ChatSteps.fromRun(run, viewModel::appPackage) },
      // F12.pampai.6b3 (tappa 8, § 3.6) · Con Aria al lavoro (anche per l'overlay) mette il suggerimento nel campo;
      // altrimenti invia la domanda in modo testo portando in cima il turno nuovo con `revealTurn`.
      onFollowUp = { suggestion ->
        if (viewModel.state.value.anyBusy) currentComposer.fill(suggestion)
        else scope.launch {
          val key = turnKey(viewModel.state.value.messages.lastOrNull()?.id)
          viewModel.send(suggestion, onStarted = { currentRevealTurn(key) })
        }
      },
    )
  }
  // A quale risposta appartiene lo stato vivo (vedi [LiveAnchor]).
  val liveAnchor = remember { LiveAnchor() }
  val liveId = liveAnchor.resolve(state.messages, state.live)

  // Il padding in fondo alla lista e' l'area che il composer copre davvero: la sua altezza misurata (cresce con le righe,
  // le pillole, gli allegati). F12.pampai.6b1 (§ 1.4): barra di sistema e 28 dp li mette FluidScreen, la tastiera l'ultimo
  // item della lista (letta nella misura, non in composizione). La qualita' del vetro sullo scorrimento la da' la schermata,
  // anche all'overlay.
  val density = LocalDensity.current
  val composerHeight = remember { mutableIntStateOf(0) }

  // Solo la voce accende il fondale. Il testo scorre su una superficie neutra.
  val mood = if (state.live is AssistantState.Listening) FluidHaloMood.LISTENING else FluidHaloMood.HIDDEN
  val aurora = rememberChatAurora(mood)

  val feeds = remember(viewModel) { ComposerFeeds(micLevel = viewModel.micLevel, partial = viewModel.runtimePartial, voiceEvents = viewModel.voiceEvents) }
  val composerActions = remember(viewModel, composer, scroll) {
    ComposerActions(
      onSend = { text ->
        val edit = composer.editing
        val target = edit?.resolve(viewModel.state.value.messages)
        val source = composer.source.takeIf { composer.text.isNotBlank() }
        when {
          edit == null -> {
            val key = turnKey(viewModel.state.value.messages.lastOrNull()?.id)
            viewModel.send(text, source, onStarted = { currentRevealTurn(key) })
          }
          target != null -> {
            val key = turnKey(target.parentId)
            viewModel.editAndResend(target, text, onStarted = { currentRevealTurn(key) })
          }
          else -> {
            android.widget.Toast.makeText(context, "Messaggio non disponibile. La bozza è rimasta nel campo.", android.widget.Toast.LENGTH_SHORT).show()
            false
          }
        }
      },
      onStop = viewModel::cancel,
      onVoice = { viewModel.startVoice(hasComposerText = composer.text.isNotBlank()) },
      onMicDenied = viewModel::microphoneDenied,
      onStopVoice = viewModel::stopVoice,
      onCancelVoice = viewModel::cancelVoice,
      onStopSpeaking = viewModel::stopSpeaking,
      onAttach = { viewModel.attach(it) },
      onRemoveAttachment = viewModel::removeAttachment,
      // La pillola sopra il composer: senza chiavi porta alle impostazioni; con Aria spenta la
      // riaccende subito se il consenso c'e', altrimenti apre il consenso.
      onOpenSettings = {
        if (state.blockedByConsent) {
          if (!viewModel.turnOnAria()) currentOnOpenConsent()
        } else {
          currentOnOpenSettings()
        }
      },
      onPlugin = viewModel::setPlugin,
      // Acceso: una chat nuova che non restera'. Spento: si esce dalla temporanea, e uscire
      // vuol dire che quella di prima non c'e' piu' — in entrambi i casi si riparte da bianco.
      onToggleTemporary = { viewModel.newTemporaryConversation() },
      onNewChat = viewModel::newConversation,
    )
  }

  // F12.pampai.6b1 (§ 1, G1) · La pagina e' una FluidScreen con la barra dichiarata dell'engine (i tasti di vetro come le
  // altre pagine): il fondale (fondo e luce della voce) resta di PampAI e passa alla schermata come canvas ereditato, che
  // non dipinge il suo e non si rende opaca. La barra e il campo rifrangono la pila canvas + corpo.
  // Il titolo della conversazione si legge nella cronologia.
  val pageTitle = state.conversation?.title.orEmpty()
  val explainTemporary: () -> Unit = {
    val text = TEMPORARY_EXPLANATION
    val host = notifications
    if (host != null) scope.launch { host.show(FluidNotification(id = "chat-temporanea-${System.nanoTime()}", title = "Chat temporanea", message = text, durationMillis = 3_500L)) }
    else android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
  }
  val composerHeightDp = with(density) { composerHeight.intValue.toDp() }

  CompositionLocalProvider(
    LocalFluidCanvasBackdrop provides backdrops.canvas,
    LocalChatAuroraPresent provides aurora.present,
    LocalChatReveal provides reveal,
  ) {
    Box(Modifier.fillMaxSize()) {
      // 1. Il fondale: registrato per primo, opaco, senza un pixel della lista. La sorgente sta PRIMA di fondo e velatura
      //    nella catena, perche' `glassBackdropSource` registra solo i modifier dopo di se' e i figli. A riposo e'
      //    congelato; con l'aurora si rifa' a ogni fotogramma, ed e' l'unica cosa che si rifa': il corpo lo registra la
      //    schermata a parte, e il testo non lo tocca nessuno.
      Box(
        Modifier
          .fillMaxSize()
          .glassBackdropSource(backdrops.canvas, frozen = { !aurora.present })
          .background(MaterialTheme.colorScheme.surfaceContainerLowest),
      ) {
        // L'aurora (ChatAmbient): vive in questa registrazione, mai in quella del corpo.
        ChatAurora(state = aurora, mood = mood, level = { viewModel.micLevel.value.level })
      }
      // 2. La schermata: il corpo trasparente sul fondale, registrato dalla schermata stessa; la barra la disegna l'host.
      //    Finche' una conversazione appena aperta non e' in fondo la lista (e l'overlay, cioe' il composer) non si
      //    disegna: sono uno o due fotogrammi, e senza si vedeva la cima prima del salto.
      FluidScreen(
        title = pageTitle,
        listState = listState,
        horizontalPadding = 24.dp,
        // F12.pampai.6b3 (§ 6, O3, Q-2 A) · Sullo schermo grande una colonna di lettura comoda, non i 760 dp di serie.
        contentMaxWidth = ChatReadingWidth,
        // F12.pampai.6b3 (DC-V1) · I 24 dp sopra ogni turno stanno dentro `fluidChatTurn`, cosi' ogni turno ancorato da
        // `revealTurn` (anche `index > 0` o con riga provenienza) resta sotto la sfocatura progressiva della barra; i 2 dp
        // qui mantengono invariato lo stacco totale di 26 dp tra turni e domande in coda.
        itemSpacing = ChatListItemGap,
        // Solo il composer (+ i 24 dp spostati da `itemSpacing` nei turni per DC-V1, cosi' lo stacco in fondo sopra il
        // composer resta identico): barra di sistema e 28 dp li mette la schermata, la tastiera l'ultimo item della lista.
        extraBottomPadding = composerHeightDp + ChatTurnTopClearance,
        modifier = Modifier
          .drawWithContent { if (scroll.positioned) drawContent() }
          .testTag(CHAT_PAGE_TAG),
        toolbar = {
          button("menu", FluidIcons.ArrowBackIosNew, "Conversazioni", onClick = onOpenMenu, placement = FluidToolbarPlacement.Navigation)
          // Il centro resta libero (aria-minimale): il titolo si mostra solo dove dice qualcosa in piu', una chat temporanea e,
          // dalla .6b2-bis (D-2, D-6), un ramo.
          // Giro 3 (D-3) · Niente sottotitolo qui: `FluidScreen` lo mostra solo mentre il titolo si aggancia, e nella chat non si
          // aggancia mai, quindi «Temporanea» e «Continuata da» non si vedevano. Li dice la riga in cima alla conversazione
          // (ChatOriginRow, ripiego). Con P-82 (R38) il sottotitolo torna qui, `subtitle = chatSubtitle(…)`, e la riga si toglie.
          val fork = state.forkOrigin
          title(if (state.temporary || fork != null) FluidToolbarTitleMode.Inline else FluidToolbarTitleMode.None)
          // C3: la chat temporanea si dice (il sottotitolo e l'occhio); il tocco sull'occhio spiega cosa vuol dire.
          if (state.temporary) button("temporanea", FluidIcons.VisibilityOff, "Chat temporanea, non resta", onClick = explainTemporary)
          // .6b2-bis (§ 6.8) · Il segno del ramo accanto al titolo: apre la chat di partenza; cancellata (D-5), resta spento.
          // `title` dell'engine non ha un posto per un'icona accanto al testo (nota per l'engine): e' un tasto della barra.
          // Giro 3 (N-E) · Da li' Indietro torna alla copia.
          if (fork != null) button("ramo", Icons.AutoMirrored.Rounded.CallSplit, branchButtonLabel(fork), onClick = viewModel::openForkOrigin, enabled = !fork.deleted)
          state.modelSelection?.let { selection ->
            val selected = state.selection.selected(state.conversation?.id)
            item(
              id = "modello", placement = FluidToolbarPlacement.PinnedTrailing,
              priority = FluidToolbarPriority.High, width = if (selected == null) 108.dp else 156.dp,
            ) {
              ExactModelControl(selection, state.conversation?.id, state.catalogues,
                inToolbar = true, onManageModels = { currentOnOpenModels() }, settings = state.settings)
            }
          }
        },
        overlay = { stack ->
          // F12.pampai.6b3 (tappa 7, § 2.4, C2) · La pillola ↓ sopra il campo (stessi margini del composer + altezza misurata + 8 dp).
          ChatJumpButton(
            visible = scroll.positioned && !scroll.following.value && hasTurns,
            backdrop = stack,
            onClick = scroll::jumpToEndAndFollow,
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .navigationBarsPadding()
              .imePadding()
              .padding(bottom = bottomInset + composerHeightDp + 8.dp),
          )
          // Il Composer di oggi, fino alla .6c: ancorato in basso, con il SUO imePadding, e la misura che dice alla lista
          // quanto copre (la tastiera esclusa). Rifrange la pila che la schermata gli passa (canvas + corpo).
          Box(
            Modifier
              .align(Alignment.BottomCenter)
              .navigationBarsPadding()
              .imePadding()
              .padding(bottom = bottomInset)
              // La misura comprende il margine attorno alla capsula: e' quanto della lista copre davvero.
              .onSizeChanged { composerHeight.intValue = it.height }
              .onGloballyPositioned { composerTop.floatValue = it.boundsInRoot().top }
              // F12.pampai.6b3 (§ 6) · Il campo nella stessa colonna della risposta.
              .fluidReadingWidth(ChatReadingWidth)
              .ariaBottomClearance()
              .padding(horizontal = 12.dp, vertical = 8.dp),
          ) {
            Composer(
              backdrop = stack,
              state = state,
              composer = composer,
              model = ComposerModel(
                speaking = speaking,
                preparingVoice = preparingVoice,
                thinkingAuto = thinkingAuto,
                plugins = plugins,
                plugin = plugin,
                deepNext = deepNext,
                temporary = state.temporary,
              ),
              feeds = feeds,
              actions = composerActions,
              // Sopra un fondale animato i vetri ricampionano a intervalli, non a ogni fotogramma.
              resampleIntervalMillis = if (aurora.present) ChatGlassResampleMillis else 0L,
            )
          }
        },
      ) {
        remoteBanner(remote)?.let { banner ->
          item(key = "remoto") {
            ChatBanner(banner.title, banner.message, banner.urgent, action = if (banner.update) "Cerca l'aggiornamento" else null, onAction = onOpenSettings)
          }
        }
        // Giro 3 (D-3) · Ripiego di P-82: «Temporanea», «Continuata da ‹nome›» o tutti e due, in cima alla conversazione.
        val origin = chatSubtitle(state.temporary, state.forkOrigin)
        if (origin != null) {
          item(key = "provenienza") {
            val fork = state.forkOrigin
            ChatOriginRow(
              text = origin,
              spoken = originSpoken(state.temporary, fork),
              branch = fork != null,
              onOpen = if (fork != null && !fork.deleted) viewModel::openForkOrigin else null,
              modifier = Modifier.padding(top = 8.dp),
            )
          }
        }
        if (state.messages.isEmpty() && state.live == null && state.queued.isEmpty()) {
          item(key = "saluto") {
            ChatEmptyPage(viewModel, state, onSuggestion = { suggestion ->
              // Con Aria al lavoro (anche per l'overlay) il suggerimento va nel campo: mandarlo
              // adesso vorrebbe dire metterlo in coda senza che lo si sia scelto davvero.
              if (viewModel.state.value.anyBusy) composer.fill(suggestion)
              else scope.launch { viewModel.send(suggestion, onStarted = { currentRevealTurn(turnKey(null)) }) }
            })
          }
        }
        turns.forEach { turn ->
          // F12.pampai.6b3 (tappa 7, § 2.2, P-45; DC-V1) · Un `fluidChatTurn` per turno (domanda + risposta), con chiave
          // stabile legata al padre della domanda e `ChatTurnTopClearance` in testa cosi' la bolla ancorata e' sempre nitida.
          fluidChatTurn(scroll, key = turn.key) {
            LocalTurnComposeProbe.current?.invoke(turn.key)
            Spacer(Modifier.height(ChatTurnTopClearance))
            turn.question?.let { question ->
              MessageSlot(question, cut = slotCuts(question)) { shown ->
                UserBubble(
                  shown,
                  showEdit = shown.id == lastUserId && shown.version != null,
                  onEdit = { composer.startEditing(shown) },
                  onOpenAttachment = { attachment ->
                    if (attachment.kind == AttachmentKind.IMAGE) {
                      viewing = attachment
                      viewerOpen = true
                    } else {
                      AttachmentFiles.open(context, attachment)
                    }
                  },
                  versionsEnabled = !versionsLocked,
                  onVersion = viewModel::selectVersion,
                )
              }
            }
            if (turn.question != null && turn.answer != null) {
              Spacer(Modifier.height(26.dp))
            }
            turn.answer?.let { answer ->
              // La versione che nasce (la risposta di «Rigenera», ancora da scrivere) taglia; le frecce sfumano (§ 3.1).
              MessageSlot(answer, cut = slotCuts(answer)) { shown ->
                val countdown by remember(shown.id) { derivedStateOf { autoRetryState.value?.takeIf { it.messageId == shown.id } } }
                val isLastAnswer = shown.id == lastTurnAnswerId
                AssistantMessage(
                  message = shown,
                  run = state.runs[shown.id],
                  live = liveFor(shown, state.live, liveId),
                  pending = state.pending,
                  actions = answerActions,
                  expandedAnswer = expandedAnswer,
                  autoRetry = countdown,
                  limited = limitedState.value[shown.parentId].orEmpty(),
                  liveSteps = if (shown.id == liveId) state.liveSteps else emptyList(),
                  liveStory = shown.id == liveId && state.liveStory,
                  failedAtMillis = state.liveFailedAtMillis.takeIf { shown.id == liveId },
                  tip = if (shown.id == modelTipTarget(modelTip, modelTipAnchor, state.messages, state.live)) ({
                    ModelTip(state, onShown = { viewModel.onModelTipShown(shown.id) }, onChoose = { viewModel.closeModelTip(); styleGuide = true }, onDismiss = viewModel::closeModelTip)
                  }) else null,
                  isLastAnswer = isLastAnswer,
                  showFollowUps = if (isLastAnswer) showFollowUps else AlwaysFalse,
                )
              }
            }
          }
        }
        // Una conversazione nuova: la domanda in corso non e' ancora su disco. Stessa chiave `"turn-0"` del primo
        // turno salvato, cosi' quando Room scrive la conversazione l'item resta lo stesso e la lista non salta.
        if (state.messages.isEmpty() && state.live != null) {
          fluidChatTurn(scroll, key = turnKey(null)) {
            Spacer(Modifier.height(ChatTurnTopClearance))
            LiveBubble(
              state.live!!,
              state.pending,
              viewModel::resolve,
              onChip = { currentOnChip(it) },
              steps = state.liveSteps,
              story = state.liveStory,
              failedAtMillis = state.liveFailedAtMillis,
              conversationId = state.conversation?.id,
            )
          }
        }
        state.queued.forEachIndexed { index, question ->
          item(key = "coda-$index") {
            Box(Modifier.padding(top = ChatTurnTopClearance)) {
              QueuedBubble(
                question,
                onCancel = { viewModel.unqueue(question) },
                conversationId = state.conversation?.id,
                index = index,
              )
            }
          }
        }
        // La tastiera si legge nella misura, non in composizione: l'ultimo item e' alto quanto lei (meno la barra di
        // sistema, che la schermata conta gia'). Cosi' la schermata non si ricompone a ogni passo dell'animazione dell'IME,
        // e il seguito insegue il fondo che si allontana quando la tastiera sale.
        item(key = KEYBOARD_ITEM_KEY) {
          Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.exclude(WindowInsets.navigationBars)))
        }
      }
    }
  }
  // Sul nero, come la galleria del telefono (e com'era il visore di prima): `background` e' della 3.0.1.
  FluidImageViewer(visible = viewerOpen, onDismissRequest = { viewerOpen = false }, background = Color.Black) { _ ->
    viewing?.let { attachment ->
      AsyncImage(
        model = File(attachment.path),
        contentDescription = attachment.name,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
  FluidFailureDetailsSheet(report = details, onDismiss = { details = null }, strings = AriaAssistantStrings)
  SelectTextSheet(message = selecting, onDismiss = { selectingId = null })
  ModelStyleGuideSheet(
    visible = styleGuide,
    state = state,
    onDismiss = { styleGuide = false },
    onDone = { choice -> styleGuide = false; viewModel.applyModelStyle(choice) },
    onManual = { styleGuide = false; currentOnOpenModels() },
  )
}

/** Il tag della pagina della chat (la FluidScreen). */
internal const val CHAT_PAGE_TAG = "chat-page"

/** Lambda costante per gli item non ultimi, cosi' non si ricompongono quando cambia la bozza del composer. */
private val AlwaysFalse: () -> Boolean = { false }

/** Solo per le prove (§ 9.8.6): conta le composizioni di ogni turno (`turn.key`) nella pagina vera `ChatRoute`. */
internal val LocalTurnComposeProbe = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

/**
 * F12.pampai.6b3 (§ 6, O3, Q-2 A) · La colonna di lettura della chat sullo schermo grande: circa 70–75 caratteri per riga a
 * `bodyLarge` (la colonna di serie di `FluidScreen`, 760 dp, ne faceva circa 100). La stessa per la risposta e per il campo.
 * Sul telefono non cambia niente: la colonna e' piu' larga dello schermo.
 */
internal val ChatReadingWidth: Dp = 600.dp

/** Aria sopra ogni `fluidChatTurn` (e sopra le bolle in coda) per superare la coda del velo superiore di `FluidScreen` (DC-V1). */
internal val ChatTurnTopClearance: Dp = 24.dp

/** Stacco fra gli item della `LazyColumn`: sommato a [ChatTurnTopClearance] mantiene i 26 dp tra turni consecutivi. */
private val ChatListItemGap: Dp = 2.dp

/**
 * F12.pampai.6b3 (§ 4) · Quale chat apre «Riprendi l'ultima chat»: l'ultima per `updatedAtMillis` ([last]), se c'e', se non
 * e' quella aperta ([open]) e se non si e' in una chat temporanea (aprirne un'altra la butterebbe senza che lo si sia scelto).
 */
internal fun resumeTarget(last: Long?, open: Long?, temporary: Boolean): Long? = last?.takeIf { !temporary && it != open }

/**
 * F12.pampai.6b3 (§ 4, C6) · L'item della pagina vuota: il saluto coi quattro suggerimenti. L'ultima chat e le app collegate
 * si raccolgono solo qui, cioe' solo mentre la pagina e' vuota; nessun titolo ne' ricordo arriva fin qui.
 */
@Composable
internal fun androidx.compose.foundation.lazy.LazyItemScope.ChatEmptyPage(
  viewModel: ChatViewModel,
  state: ChatUiState,
  onSuggestion: (String) -> Unit,
) {
  val lastChat by viewModel.lastChatId.collectAsStateWithLifecycle()
  val domains by viewModel.connectedDomains.collectAsStateWithLifecycle()
  val resume = resumeTarget(lastChat, state.conversation?.id, state.temporary)
  EmptyGreeting(
    domains = domains,
    hasLastChat = resume != null,
    onResumeLast = { resume?.let(viewModel::open) },
    onSuggestion = onSuggestion,
  )
}

/** La chiave dell'ultimo item della lista, alto quanto la tastiera. Senza semantica. */
internal const val KEYBOARD_ITEM_KEY = "tastiera"

/**
 * F12.pampai.6b2-bis (§ 6.8, D-6) · Il sottotitolo della barra: «Temporanea», «Continuata da «‹nome›»», o tutti e due
 * («Temporanea · Continuata da …»). Null senza niente da dire.
 */
internal fun chatSubtitle(temporary: Boolean, fork: dev.pampa.pampai.core.assistant.db.ForkOrigin?): String? =
  listOfNotNull("Temporanea".takeIf { temporary }, fork?.let { continuedFrom(it) }).joinToString(" · ").ifEmpty { null }

/** «Continuata da «‹nome›»» (D-6: al femminile, «la chat»). */
internal fun continuedFrom(fork: dev.pampa.pampai.core.assistant.db.ForkOrigin): String = "Continuata da «${fork.shownTitle}»"

/** Il nome per TalkBack del segno del ramo: apre la chat di partenza, o dice che e' stata cancellata (D-5). */
internal fun branchButtonLabel(fork: dev.pampa.pampai.core.assistant.db.ForkOrigin): String =
  if (fork.deleted) "${continuedFrom(fork)}. $ORIGIN_DELETED" else "${continuedFrom(fork)}: apri la chat di partenza"

/**
 * Giro 3 (D-3) · Come TalkBack legge la riga della provenienza: «Continuata da «‹nome›»», «Temporanea», o «Temporanea,
 * continuata da «‹nome›»».
 *
 * F12.pampai.6b3 (§ 7, nota 5 della verifica 4) · **Senza il titolo**: la barra lo legge gia' (il titolo in linea), e con lui
 * qui TalkBack lo diceva due volte. Con la chat di partenza cancellata la frase lo dice, come il segno della barra
 * ([branchButtonLabel]).
 */
internal fun originSpoken(temporary: Boolean, fork: dev.pampa.pampai.core.assistant.db.ForkOrigin?): String {
  val words = listOfNotNull(
    "temporanea".takeIf { temporary },
    fork?.let { "continuata da «${it.shownTitle}»" },
  ).joinToString(", ").replaceFirstChar { it.uppercaseChar() }
  return if (fork?.deleted == true) "$words. $ORIGIN_DELETED" else words
}

/** La frase della chat di partenza cancellata, per TalkBack (la riga e il segno della barra). */
internal const val ORIGIN_DELETED = "La chat di partenza è stata cancellata."

/** Il nome del tocco sulla riga della provenienza, per TalkBack («Doppio tocco per aprire la chat di partenza»). */
internal const val ORIGIN_OPEN_LABEL = "Apri la chat di partenza"

/** Il tag della riga della provenienza in cima alla conversazione (giro 3, D-3). */
internal const val CHAT_ORIGIN_ROW_TAG = "chat-origin-row"

/** Il tag del segno (il ramo o l'occhio) dentro il testo della riga della provenienza (N-2). */
internal const val CHAT_ORIGIN_MARK_TAG = "chat-origin-mark"

/** Il tag del testo della riga della provenienza. */
internal const val CHAT_ORIGIN_TEXT_TAG = "chat-origin-text"

private const val ORIGIN_MARK_ID = "segno"

/**
 * Giro 3 (D-3) · **Ripiego di P-82.** «Temporanea», «Continuata da ‹nome›» o «Temporanea · Continuata da ‹nome›»: una riga
 * piccola e discreta in cima alla conversazione, sopra il primo messaggio. Il sottotitolo della barra di `FluidScreen` si vede
 * solo mentre il titolo si aggancia (`FluidScreen.kt:2552` e `:2591` dell'engine), e nella chat non si aggancia mai.
 * **Con P-82 (R38) il sottotitolo torna nella barra e questa riga si toglie.**
 *
 * La direzione minimale (`piano.md` § 3.4, `esplorazione/aria-minimale.md`): niente card ne' vetro, il testo sul fondo, al
 * centro, nel colore secondario, col segno del ramo (o l'occhio della temporanea) piccolo davanti, come nella barra.
 * Il tocco fa quello che fa il segno del ramo ([onOpen]: apre la chat di partenza, e Indietro torna qui); senza [onOpen]
 * (solo temporanea, o chat di partenza cancellata, D-5) non si tocca. Per TalkBack e' un'intestazione che si legge [spoken].
 *
 * F12.pampai.6b3 (§ 7):
 * - **un nodo solo** per TalkBack (N-1 della `.6b2`): la frase, l'intestazione e, se si tocca, il ruolo pulsante con
 *   l'azione «Apri la chat di partenza». Il testo che si vede non si legge una seconda volta: la semantica dei figli e quella
 *   di `fluidPressable` (che non ha un'etichetta del tocco) le toglie `clearAndSetSemantics`, che sta **prima** del tocco
 *   nella catena e mette lei il tocco per TalkBack; il tag sta prima ancora, se no si perderebbe anche lui;
 * - **N-2**: il segno sta **dentro il testo** (`InlineTextContent` davanti alla prima parola), cosi' va a capo col testo
 *   invece di restare staccato su una riga sua. La sua misura segue il testo (in `em`), come una lettera.
 */
@Composable
internal fun ChatOriginRow(text: String, spoken: String, branch: Boolean, onOpen: (() -> Unit)?, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val shown = remember(text) {
    androidx.compose.ui.text.buildAnnotatedString {
      appendInlineContent(ORIGIN_MARK_ID, "·")
      append(text)
    }
  }
  val mark = remember(branch, colors.onSurfaceVariant) {
    mapOf(
      ORIGIN_MARK_ID to androidx.compose.foundation.text.InlineTextContent(
        // Il segno di 14 dp al testo di serie (labelMedium, 12 sp) piu' i 6 dp che c'erano fra segno e testo.
        androidx.compose.ui.text.Placeholder(
          width = 1.7.em, height = 1.2.em,
          placeholderVerticalAlign = androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter,
        ),
      ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
          Icon(
            if (branch) Icons.AutoMirrored.Rounded.CallSplit else FluidIcons.VisibilityOff,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxHeight().aspectRatio(1f).testTag(CHAT_ORIGIN_MARK_TAG),
          )
        }
      },
    )
  }
  Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Box(
      Modifier
        .clip(ContinuousCornerShape(FluidRadius.Card))
        .testTag(CHAT_ORIGIN_ROW_TAG)
        .clearAndSetSemantics {
          contentDescription = spoken
          heading()
          if (onOpen != null) {
            role = Role.Button
            onClick(label = ORIGIN_OPEN_LABEL) { onOpen(); true }
          }
        }
        .then(if (onOpen != null) Modifier.fluidPressable(onClick = onOpen, role = Role.Button, haptic = null) else Modifier)
        .heightIn(min = 48.dp)
        .padding(horizontal = 12.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        shown,
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        maxLines = 2,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        inlineContent = mark,
        modifier = Modifier.testTag(CHAT_ORIGIN_TEXT_TAG),
      )
    }
  }
}

/** La frase dell'occhio sbarrato della chat temporanea (C3). */
internal const val TEMPORARY_EXPLANATION = "Questa chat non resta: sparisce quando ne apri un'altra."

/**
 * Quale risposta sta ricevendo lo stato vivo. Lo stato non porta l'id del messaggio: e' l'ultima
 * risposta vista in corso su disco (`PENDING`/`STREAMING`), e resta sua anche dopo che Room l'ha
 * chiusa, finche' il runtime resta sullo stato finale — cosi' la fine della risposta anima fino in
 * fondo invece di spegnersi al primo `DONE` salvato. Si libera quando lo stato vivo non c'e' piu'.
 *
 * Campi semplici: li scrive la composizione con gli stessi ingressi e lo stesso esito.
 */
private class LiveAnchor {
  private var id: Long? = null

  fun resolve(messages: List<Message>, live: AssistantState?): Long? {
    if (live == null) {
      id = null
      return null
    }
    messages.lastOrNull { it.role == MessageRole.ASSISTANT && (it.status == MessageStatus.PENDING || it.status == MessageStatus.STREAMING) }?.let { id = it.id }
    return id
  }
}

/**
 * Lo stato vivo da dare a [message]. A una risposta ancora aperta su disco, tutto. A una gia'
 * chiusa, solo cio' che ne racconta la fine: `Done`, `Failed`, `Cancelled`, e l'ultimo
 * `Answering` (Room puo' chiuderla un attimo prima che il runtime pubblichi `Done`). Mai il
 * lavoro della domanda dopo: quello, finche' la sua risposta non e' su disco, non e' di nessuno.
 */
/**
 * F12.pampai.6b1 (§ 3.1, giro 1) · Il posto di [message] taglia (niente crossfade) quando ci arriva una versione che sta
 * nascendo: la risposta di «Rigenera», ancora `PENDING` o `STREAMING`. Le versioni gia' scritte (le frecce ‹ ›) sfumano.
 */
internal fun slotCuts(message: Message): Boolean =
  message.status == MessageStatus.PENDING || message.status == MessageStatus.STREAMING

/** L'attivita' dietro un contesto (anche dentro un `ContextWrapper`), per sapere se si sta ricreando. */
internal tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
  is android.app.Activity -> this
  is android.content.ContextWrapper -> baseContext.findActivity()
  else -> null
}

private fun liveFor(message: Message, live: AssistantState?, liveId: Long?): AssistantState? {
  if (live == null || message.id != liveId) return null
  val open = message.status == MessageStatus.PENDING || message.status == MessageStatus.STREAMING
  return if (open || live is AssistantState.Answering || !live.isBusy) live else null
}

/**
 * Un avviso in cima alla chat: il file di controllo remoto, il database ripartito da zero. Una
 * card opaca (il vetro nel contenuto qui non serve: e' testo da leggere), con un tasto se c'e'
 * qualcosa da fare.
 */
@Composable
private fun ChatBanner(title: String, message: String, urgent: Boolean, action: String?, onAction: () -> Unit) {
  FluidCard(glass = false) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.height(4.dp))
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (action != null) {
      Spacer(Modifier.height(10.dp))
      FluidButton(text = action, onClick = onAction, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Small)
    }
  }
}

private data class RemoteBanner(val title: String, val message: String, val urgent: Boolean, val update: Boolean)

/**
 * Cosa dire in cima alla chat quando il file di controllo ha qualcosa da dire: Aria ferma, una
 * versione troppo vecchia, un avviso. Prima tutto questo finiva nel log e nessuno lo vedeva.
 */
private fun remoteBanner(status: RemoteStatus): RemoteBanner? = when {
  status.stopped -> RemoteBanner("Aria è in pausa", status.message ?: RemoteSwitches.DEFAULT_STOP, urgent = true, update = true)
  status.compatibility == EngineCompatibility.UPDATE_REQUIRED -> RemoteBanner("Serve un aggiornamento", "Questa versione di PampAI è troppo vecchia: alcune cose potrebbero non funzionare. Aggiorna dal Pampa Store.", urgent = true, update = true)
  status.compatibility == EngineCompatibility.UPDATE_RECOMMENDED -> RemoteBanner("C'è un aggiornamento", status.notice ?: "Una versione nuova di PampAI è pronta nel Pampa Store.", urgent = false, update = true)
  else -> status.notice?.takeIf { it.isNotBlank() }?.let { RemoteBanner("Avviso", it, urgent = false, update = false) }
}


/**
 * Il sistema e la tastiera hanno già consumato i propri margini. Riserviamo ancora 12 dp oltre
 * il più alto dei due bordi di sistema. Con l’IME aperto restano solo gli 8 dp della barra.
 * La lettura avviene nella misura e il margine è incluso nell'altezza che la lista deve lasciare.
 */
@Composable
internal fun Modifier.ariaBottomClearance(): Modifier = windowInsetsPadding(
  WindowInsets.navigationBars.union(WindowInsets.mandatorySystemGestures)
    .only(WindowInsetsSides.Bottom).add(WindowInsets(bottom = 12.dp)),
)

