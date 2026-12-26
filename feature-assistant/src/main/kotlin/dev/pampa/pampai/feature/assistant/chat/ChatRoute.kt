package dev.pampa.pampai.feature.assistant.chat

import kotlinx.coroutines.launch
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.exclude
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTopVeilWithIme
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
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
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
import androidx.lifecycle.compose.LifecycleEventEffect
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
import dev.antigravity.fluidengine.ui.fluid.fluidNotificationAvoidance
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidImageViewer
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationDelivery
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
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.startup.PhoneTransferStep
import dev.pampa.pampai.feature.assistant.consent.deviceWord
import dev.pampa.pampai.feature.assistant.theme.PampaiReadingWidth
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
  /** F12.pampai.20a · «Personalità» sulla card «Ho cambiato la mia personalità». */
  onOpenPersonality: () -> Unit = {},
  /** F12.pampai.20b · «Cronologia» sulla card «Ho cambiato un'impostazione»: apre «Cosa ho cambiato». */
  onOpenSettingChanges: () -> Unit = {},
  /** F12.pampai.6b1 (C3) · «Apri le chiavi» sotto un limite del giorno o una chiave rifiutata. */
  onOpenKeys: () -> Unit = onOpenSettings,
  /** F12.pampai.6b1 (§ 5.2) · La sezione dei modelli nelle impostazioni («Scegli a mano» della scelta guidata). */
  onOpenModels: () -> Unit = onOpenSettings,
  /** «Cerca l'aggiornamento» nell'avviso in alto: la pagina «Informazioni», dove l'aggiornamento c'e' davvero. */
  onOpenUpdate: () -> Unit = onOpenSettings,
  /**
   * Verifica 1 (chat, rilievo 1) · Vero quando la chat va dietro alla pagina «Conversazioni» del telefono: come il cassetto
   * del tablet, il riprovo da solo si mette in pausa e riparte tornando con Indietro, invece di fermarsi.
   */
  pausedBehind: () -> Boolean = { false },
  viewModel: ChatViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shared by viewModel.shared.collectAsStateWithLifecycle()
  val handoffDraft by viewModel.handoffDraft.collectAsStateWithLifecycle()
  val speaking by viewModel.speaking.collectAsStateWithLifecycle()
  val plugins by viewModel.plugins.collectAsStateWithLifecycle()
  val plugin by viewModel.plugin.collectAsStateWithLifecycle()
  val deepNext by viewModel.deepNext.collectAsStateWithLifecycle()
  val thinkingAuto by viewModel.thinkingAuto.collectAsStateWithLifecycle()
  // F12.pampai.6c (C7): la pillola «Cerca sul web» e il suggerimento della prima volta su «Cosa vuoi fare».
  val webSearch by viewModel.webSearchNext.collectAsStateWithLifecycle()
  val actionsHintSeen by viewModel.actionsHintSeen.collectAsStateWithLifecycle()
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
  val cleanupNotice by viewModel.cleanupNotice.collectAsStateWithLifecycle()
  LaunchedEffect(cleanupNotice) {
    val text = cleanupNotice ?: return@LaunchedEffect
    val host = notifications
    if (host != null) host.show(FluidNotification(id = "pulizia", title = "Aria", message = text, durationMillis = 8_000L))
    else android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()
    viewModel.cleanupNoticeShown()
  }
  val device = deviceWord()
  LaunchedEffect(notifications) {
    val host = notifications ?: return@LaunchedEffect
    PhoneTransferStep.showIfPending(context) {
      host.show(FluidNotification(
        id = "telefono-nuovo", title = device.replaceFirstChar { it.uppercase() } + " nuovo",
        message = "Le chat ci sono. Vanno rimessi la chiave, la personalità e i ricordi più recenti.",
        durationMillis = 8_000L,
      )) == FluidNotificationDelivery.Presented
    }
  }
  // La visibilità decide la consegna degli avvisi. La coda prosegue nel servizio.
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(lifecycle, viewModel) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.onChatVisible() }
  }
  androidx.compose.runtime.SideEffect { viewModel.field = composer }
  // R11: se la bozza e' stata ripristinata da ComposerState.Saver dopo morte del processo, riallinea il ViewModel.
  LaunchedEffect(composer.source) {
    if (composer.source == ComposerState.SOURCE_SHARE && composer.text.isNotBlank()) viewModel.markNextShare()
  }

  LaunchedEffect(handoffDraft, composer) {
    val incoming = handoffDraft ?: return@LaunchedEffect
    // The handoff already advanced composerEpoch. Append if the user typed before this effect.
    if (composerEpoch == viewModel.composerEpoch.value && viewModel.handoffDraft.compareAndSet(incoming, null)) composer.fill(incoming)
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
  ScreenAwake(listening = state.live is AssistantState.Listening, speaking = speaking, signs = { viewModel.voiceSigns })
  // Giro 2 (Sonnet 5): TalkBack dice «Risposta pronta.» e la frase di un errore, una volta.
  ChatAnnouncer(viewModel.announcements)

  // Una lista per conversazione: si apre in fondo, e tornando dalle impostazioni resta dov'era.
  val scrollKeys = rememberFluidChatScrollKeys()
  val scrollKey = remember(scrollKeys) { ChatPageKeys(scrollKeys) }.keyFor(state)
  val scroll = rememberFluidChatScroll(scrollKey)
  val listState = scroll.list
  // F12.pampai.6b3 (tappa 7, § 2.5, P-45 + P-67): seguito dell'engine (`FluidFollowBottom`) e registro `debug` (`ChatFollow`).
  val emptyHome = state.conversation == null && state.isBlank
  if (emptyHome) {
    // Il saluto apre la pagina. Il seguito del fondo comincia con la prima domanda.
    LaunchedEffect(scroll) { scroll.positioned = true }
  } else ChatFollow(scroll)
  val turns = remember(state.messages) { chatTurns(state.messages) }
  // Da un risultato della ricerca la chat si apre sul messaggio trovato, che si illumina per un attimo.
  val spotlight = rememberChatSpotlight(scrollKey)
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
  // F12.pampai.6d · «Vuoi che ti avvisi quando ho finito?», al ritorno in PampAI e mai a schermo bloccato.
  val alertsRow by viewModel.alertsRow.collectAsStateWithLifecycle()
  val screenLocked = rememberLocked()
  val alertsTurn = alertsPlace(alertsRow.takeUnless { screenLocked }, state, turns)
  val requestAlerts = rememberAlertsRequest { viewModel.answerAlerts(AlertsAnswer.Denied) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    viewModel.refreshAlerts()
    // Quello che è arrivato in pausa, con un dialogo sopra, adesso è sotto gli occhi.
    viewModel.onChatVisible()
  }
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

  val searched by viewModel.searched.collectAsStateWithLifecycle()
  val banner = remoteBanner(remote)
  // Giro 3 (N-T3) · Dove comincia il campo (in coordinate della radice): la riga delle azioni che si apre sotto di lui fa
  // scorrere la pagina fino a stare sopra (ChatReveal, letta dalle risposte).
  val composerTop = remember { androidx.compose.runtime.mutableFloatStateOf(Float.POSITIVE_INFINITY) }
  val veilBottom = with(LocalDensity.current) { FluidScreenDefaults.topOverlayInset().toPx() }
  ChatSearchArrival(
    destination = searched,
    conversationId = state.conversation?.id,
    scroll = scroll,
    spotlight = spotlight,
    turns = turns,
    itemsBefore = if (banner == null) 0 else 1,
    answering = state.live?.isBusy == true,
    top = { veilBottom },
    bottom = { composerTop.floatValue },
    onArrived = { searched?.let(viewModel::searchArrived) },
    onNotice = { viewModel.notices.tryEmit(it) },
  )
  // F12.pampai.6c (C10, il campo) · La domanda che passa dal campo alla bolla con un movimento solo.
  val rise = remember { FieldRise() }
  LaunchedEffect(scrollKey) { rise.disarm() }
  val reveal = remember(listState) { ChatReveal(listState) { composerTop.floatValue } }
  val alertsCard: @Composable () -> Unit = {
    AlertsOfferCard(
      onYes = requestAlerts,
      onNo = { viewModel.answerAlerts(AlertsAnswer.No) },
      fieldTop = { composerTop.floatValue },
      onSeen = viewModel::onAlertsRowSeen,
    )
  }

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
  val currentOnOpenPersonality by rememberUpdatedState(onOpenPersonality)
  val currentOnOpenSettingChanges by rememberUpdatedState(onOpenSettingChanges)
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
      onUndoPersonality = viewModel::undoPersonalityNotice,
      onOpenPersonality = { currentOnOpenPersonality() },
      onUndoSetting = viewModel::undoSettingNotice,
      onDismissSetting = viewModel::dismissSettingNotice,
      onOpenSettingChanges = { currentOnOpenSettingChanges() },
      regenerateWith = askable,
      onCopyPlain = { message -> copy(context, AriaPlainText.of(message.text)) },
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
      onOpenModels = { currentOnOpenModels() },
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
          viewModel.send(suggestion, suggestion = true, onStarted = { currentRevealTurn(key) })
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
  val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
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
        rise.sending(viewModel.state.value) {
          when {
            edit == null -> {
              val key = turnKey(viewModel.state.value.messages.lastOrNull()?.id)
              viewModel.send(text, source, onStarted = { currentRevealTurn(key) })
            }
            target != null -> {
              val key = turnKey(target.parentId)
              viewModel.editAndResend(target, text, source, onStarted = { currentRevealTurn(key) })
            }
            else -> {
              android.widget.Toast.makeText(context, "Messaggio non disponibile. La bozza è rimasta nel campo.", android.widget.Toast.LENGTH_SHORT).show()
              false
            }
          }
        }
      },
      onAsk = { ask ->
        val now = viewModel.state.value
        val key = turnKey(now.messages.lastOrNull()?.id)
        rise.sending(now) { viewModel.askShared(ask, onStarted = { currentRevealTurn(key) }) }
      },
      onRemoveShared = viewModel::removeShared,
      onStop = viewModel::cancel,
      onVoice = { viewModel.startVoice(hasComposerText = composer.text.isNotBlank()) },
      onMicDenied = viewModel::microphoneDenied,
      onStopVoice = viewModel::stopVoice,
      onCancelVoice = viewModel::cancelVoice,
      onStopSpeaking = viewModel::stopSpeaking,
      onAttach = { viewModel.attach(it) },
      // F12.pampai.6c (P-07): l'allegato con il suo esito, per la consegna animata.
      attach = { viewModel.attachNow(it) },
      camera = viewModel.camera,
      onRemoveAttachment = viewModel::removeAttachment,
      // F12.pampai.6c (P-06): il ritaglio prende il posto della foto allegata.
      onReplaceAttachment = viewModel::replaceAttachment,
      // F12.pampai.6c (C7): la pillola «Cerca sul web» e il suggerimento della prima volta.
      onWebSearch = viewModel::setWebSearchNext,
      onActionsHintShown = viewModel::markActionsHintSeen,
      onNotice = { viewModel.notices.tryEmit(it) },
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
  // F12.pampai.6c («ibrido pulito») · Il «+» del composer apre il pannello di engine-media al posto della tastiera
  // ([ChatPlusHost] attorno alla pagina).
  val plus = rememberChatPlus(composerActions)
  val composerModel = ComposerModel(
    speaking = speaking,
    preparingVoice = preparingVoice,
    thinkingAuto = thinkingAuto,
    plugins = plugins,
    plugin = plugin,
    deepNext = deepNext,
    temporary = state.temporary,
    webSearch = webSearch,
    actionsHintSeen = actionsHintSeen,
    shared = shared,
  )
  // Col pannello aperto la pagina finisce sopra di lui, che ne consuma gli inset in fondo (la barra di sistema compresa):
  // il composer e la pillola ↓ (`navigationBarsPadding`, `imePadding`) gia' lo sanno, il margine della lista no
  // (`FluidScreenDefaults.bottomContentPadding` conta la barra di sistema com'e'). Quella parte si toglie qui; letta in un
  // `derivedStateOf`, la molla del pannello ricompone la pagina solo nei pochi fotogrammi in cui copre la barra.
  var consumedBelow by remember { mutableStateOf<WindowInsets?>(null) }
  val navigationBars = WindowInsets.navigationBars
  val panelOverNavigation by remember(navigationBars, density) {
    derivedStateOf {
      with(density) { minOf(consumedBelow?.getBottom(density) ?: 0, navigationBars.getBottom(density)).toDp() }
    }
  }

  // F12.pampai.6b1 (§ 1, G1) · La pagina e' una FluidScreen con la barra dichiarata dell'engine (i tasti di vetro come le
  // altre pagine): il fondale (fondo e luce della voce) resta di PampAI e passa alla schermata come canvas ereditato, che
  // non dipinge il suo e non si rende opaca. La barra e il campo rifrangono la pila canvas + corpo.
  // Il titolo della conversazione si legge nella cronologia.
  val pageTitle = state.conversation?.title.orEmpty()
  val fork = state.forkOrigin
  val barTitle = pageTitle.ifBlank { if (state.temporary && fork == null) "Temporanea" else "" }
  val barSubtitle = if (pageTitle.isBlank() && state.temporary && fork == null) null else chatSubtitle(state.temporary, fork)
  val explainTemporary: () -> Unit = {
    val text = TEMPORARY_EXPLANATION
    val host = notifications
    if (host != null) scope.launch { host.show(FluidNotification(id = "chat-temporanea-${System.nanoTime()}", title = "Chat temporanea", message = text, durationMillis = 3_500L)) }
    else android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
  }
  CompositionLocalProvider(
    LocalFluidCanvasBackdrop provides backdrops.canvas,
    LocalChatAuroraPresent provides aurora.present,
    LocalChatReveal provides reveal,
  ) {
    val composerHeightDp = with(density) { composerHeight.intValue.toDp() }
    // F12.pampai.6c («ibrido pulito») · Il pannello del «+» (engine-media) al posto della tastiera, attorno a tutta la pagina.
    ChatPlusHost(plus = plus, state = state, model = composerModel, actions = composerActions) {
    Box(Modifier.fillMaxSize().onConsumedWindowInsetsChanged { consumedBelow = it }) {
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
        title = barTitle,
        subtitle = barSubtitle,
        listState = listState,
        horizontalPadding = 24.dp,
        // F12.pampai.6b3 (§ 6, O3, Q-2 A) · Sullo schermo grande una colonna di lettura comoda, non i 760 dp di serie.
        contentMaxWidth = PampaiReadingWidth,
        // F12.pampai.6b3 (DC-V1) · I 24 dp sopra ogni turno stanno dentro `fluidChatTurn`, cosi' ogni turno ancorato da
        // `revealTurn` (anche `index > 0`) resta sotto la sfocatura progressiva della barra; i 2 dp
        // qui mantengono invariato lo stacco totale di 26 dp tra turni e domande in coda.
        itemSpacing = ChatListItemGap,
        // Solo il composer (+ i 24 dp spostati da `itemSpacing` nei turni per DC-V1, cosi' lo stacco in fondo sopra il
        // composer resta identico): barra di sistema e 28 dp li mette la schermata, la tastiera l'ultimo item della lista.
        // F12.pampai.6c: col pannello del «+» aperto la barra di sistema sta sotto il pannello, e non si conta.
        extraBottomPadding = composerHeightDp + ChatTurnTopClearance - panelOverNavigation,
        // R38 (P-77 a) · Con tastiera aperta e spazio stretto (telefono in orizzontale o split-screen) la coda del velo
        // superiore si accorcia alla riga dei tasti (9,2 dp) lasciando nitidi composer e pillole; in verticale resta intero.
        topVeilWithIme = FluidTopVeilWithIme.controlRowWhenTight(ChatTopVeilMinRoom),
        modifier = Modifier
          .drawWithContent { if (scroll.positioned) drawContent() }
          .drawWithContent { if (!spotlight.aiming) drawContent() }
          .testTag(CHAT_PAGE_TAG),
        toolbar = {
          button("menu", FluidIcons.ArrowBackIosNew, "Conversazioni", onClick = onOpenMenu, placement = FluidToolbarPlacement.Navigation)
          // Il centro resta libero (aria-minimale): il titolo si mostra solo dove dice qualcosa in piu', una chat temporanea e,
          // dalla .6b2-bis (D-2, D-6), un ramo. Con R38 (P-82) «Temporanea» e «Continuata da» stanno direttamente nel
          // sottotitolo in linea della barra, visibile anche senza titolo agganciato, al 200 % e in RTL.
          title(
            mode = if (state.temporary || fork != null) FluidToolbarTitleMode.Inline else FluidToolbarTitleMode.None,
            inlineSubtitle = true,
          )
          // C3: la chat temporanea si dice (il sottotitolo e l'occhio); il tocco sull'occhio spiega cosa vuol dire.
          if (state.temporary) button("temporanea", FluidIcons.VisibilityOff, "Chat temporanea, non resta", onClick = explainTemporary)
          // .6b2-bis (§ 6.8) · Il segno del ramo accanto al titolo: apre la chat di partenza; cancellata (D-5), resta spento.
          // Giro 3 (N-E) · Da li' Indietro torna alla copia.
          if (fork != null) button("ramo", Icons.AutoMirrored.Rounded.CallSplit, branchButtonLabel(fork), onClick = viewModel::openForkOrigin, enabled = !fork.deleted)
          state.modelSelection?.let { selection ->
            val selected = state.selection.selected(state.conversation?.id)
            item(
              id = "modello", placement = FluidToolbarPlacement.PinnedTrailing,
              priority = FluidToolbarPriority.High,
              // Con un titolo in barra (temporanea, ramo) lo spazio in piu' serve a lui.
              width = modelChipWidth(named = selected != null, fontScale = if (state.temporary || fork != null) 1f else density.fontScale, screenWidthDp = screenWidthDp),
            ) {
              ExactModelControl(selection, state.conversation?.id, state.catalogues,
                inToolbar = true, onManageModels = { currentOnOpenModels() }, onOpenKeys = { currentOnOpenKeys() }, settings = state.settings)
            }
          }
        },
        overlay = { stack ->
          LocalTopOverlayInsetProbe.current?.let { it(FluidScreenDefaults.topOverlayInset()) }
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
          // Il composer aria-minimale: ancorato in basso, con il SUO imePadding, e la misura che dice alla lista quanto copre
          // (la tastiera esclusa). Rifrange la pila che la schermata gli passa (canvas + corpo). F12.pampai.6c: col pannello
          // del «+» aperto l'host ha gia' consumato gli inset in fondo, e il composer si posa subito sopra il pannello.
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
              .ariaBottomClearance()
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .fluidReadingWidth(PampaiReadingWidth)
              // «Aria ha risposto in …» si posa sopra il campo: l'host degli avvisi sta alla radice e non lo vede da sé.
              .fluidNotificationAvoidance(),
          ) {
            Composer(
              backdrop = stack,
              state = state,
              composer = composer,
              model = composerModel,
              feeds = feeds,
              actions = composerActions,
              // Sopra un fondale animato i vetri ricampionano a intervalli, non a ogni fotogramma.
              resampleIntervalMillis = if (aurora.present) ChatGlassResampleMillis else 0L,
              plus = plus,
            )
          }
        },
      ) {
        banner?.let { banner ->
          item(key = "remoto") {
            ChatBanner(banner.title, banner.message, banner.urgent, action = if (banner.update) "Cerca l'aggiornamento" else null, onAction = onOpenUpdate)
          }
        }
        if (state.isBlank) {
          item(key = "saluto") {
            ChatEmptyPage(viewModel, state, onAll = onOpenMenu, notice = alertsCard.takeIf { alertsTurn == ALERTS_EMPTY_PAGE }, onSuggestion = { suggestion ->
              // Con Aria al lavoro (anche per l'overlay) il suggerimento va nel campo: mandarlo
              // adesso vorrebbe dire metterlo in coda senza che lo si sia scelto davvero.
              if (viewModel.state.value.anyBusy) composer.fill(suggestion)
              else scope.launch { viewModel.send(suggestion, suggestion = true, onStarted = { currentRevealTurn(turnKey(null)) }) }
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
                val flight = remember(shown.id) { rise.savedFlight(shown.id) }
                Box(Modifier.fieldRise(flight)) {
                UserBubble(
                  shown,
                  modifier = Modifier.spotlight(spotlight, shown.id, lineOnly = true),
                  expanded = spotlight.questionOpen(shown.id),
                  onExpandedChange = { spotlight.onQuestionOpen(shown.id, it) },
                  showEdit = shown.id == lastUserId && shown.version != null,
                  onEdit = { composer.startEditing(shown, viewModel.fromAnotherApp(shown)) },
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
                  modifier = Modifier.spotlight(spotlight, shown.id),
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
            if (alertsTurn == turn.key) Box(Modifier.padding(top = AlertsRowGap)) { alertsCard() }
          }
        }
        // Una conversazione nuova: la domanda in corso non e' ancora su disco. Stessa chiave `"turn-0"` del primo
        // turno salvato, cosi' quando Room scrive la conversazione l'item resta lo stesso e la lista non salta.
        if (state.messages.isEmpty() && state.live != null) {
          fluidChatTurn(scroll, key = turnKey(null)) {
            Spacer(Modifier.height(ChatTurnTopClearance))
            val flight = remember { rise.liveFlight() }
            LiveBubble(
              state.live!!,
              state.pending,
              viewModel::resolve,
              onChip = { currentOnChip(it) },
              steps = state.liveSteps,
              story = state.liveStory,
              failedAtMillis = state.liveFailedAtMillis,
              conversationId = state.conversation?.id,
              // Sale la domanda, come nelle chat salvate. Lo stato di Aria si vede subito: la pagina non è mai vuota.
              questionModifier = Modifier.fieldRise(flight),
            )
            if (alertsTurn != null) Box(Modifier.padding(top = AlertsRowGap)) { alertsCard() }
          }
        }
        if (state.queued.isNotEmpty() && state.live?.isBusy != true) {
          item(key = "attesa-chat") {
            Text("Aria inizierà appena finirà di rispondere in una delle altre chat.",
              style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        (state.unsent + state.queued).sortedBy { it.token }.forEachIndexed { index, question ->
          item(key = "coda-${question.token}") {
            val rising = remember(question.token) { rise.claimQueued(state.queued.indexOf(question)) }
            Box(Modifier.padding(top = ChatTurnTopClearance).fieldRise(rising)) {
              QueuedBubble(
                question,
                onCancel = { viewModel.unqueue(question) },
                onRetry = { viewModel.retryUnsent(question) },
                conversationId = state.conversation?.id,
                index = index,
              )
            }
          }
        }
        // La tastiera si legge nella misura, non in composizione: l'ultimo item e' alto quanto lei (meno la barra di
        // sistema, che la schermata conta gia'). Cosi' la schermata non si ricompone a ogni passo dell'animazione dell'IME,
        // e il seguito insegue il fondo che si allontana quando la tastiera sale. F12.pampai.6c: col pannello del «+» aperto
        // l'host ha consumato la tastiera, e l'item resta a zero.
        item(key = KEYBOARD_ITEM_KEY) {
          Spacer(Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)))
        }
      }
    }
    }
  }
  val incoming by viewModel.incoming.collectAsStateWithLifecycle()
  IncomingShareSheet(incoming, onAdd = viewModel::addIncoming, onOpen = viewModel::openIncoming, onDismiss = viewModel::discardIncoming)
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
  ModelStyleGuideSheet(
    visible = styleGuide,
    state = state,
    onDismiss = { styleGuide = false },
    onDone = { choice -> styleGuide = false; viewModel.applyModelStyle(choice) },
    onManual = { styleGuide = false; currentOnOpenModels() },
  )
}

/**
 * La larghezza del chip del modello nella barra: cresce col testo, cosi' il nome si legge anche al 200 %, e lascia sempre il
 * posto al tasto indietro (48 dp) e ai margini.
 */
internal fun modelChipWidth(named: Boolean, fontScale: Float, screenWidthDp: Int): Dp {
  val base = if (named) 156f else 108f
  return (base * (1f + (fontScale - 1f).coerceAtLeast(0f) * 0.6f)).coerceAtMost((screenWidthDp - 96f).coerceAtLeast(base)).dp
}

/** Il tag della pagina della chat (la FluidScreen). */
internal const val CHAT_PAGE_TAG = "chat-page"

/** C10 · Un invio dal campo: la bolla di questa domanda (o quella in coda, con Aria al lavoro) salira' dal campo. */
private suspend fun FieldRise.sending(now: ChatUiState, send: suspend () -> Boolean): Boolean {
  arm(now.messages.filter { it.role == MessageRole.USER }.mapTo(HashSet()) { it.id }, if (now.anyBusy) now.queued.size else null)
  val accepted = try {
    send()
  } catch (e: kotlinx.coroutines.CancellationException) {
    disarm()
    throw e
  }
  if (!accepted) disarm()
  return accepted
}

/** Lambda costante per gli item non ultimi, cosi' non si ricompongono quando cambia la bozza del composer. */
private val AlwaysFalse: () -> Boolean = { false }

/** Solo per le prove (§ 9.8.6): conta le composizioni di ogni turno (`turn.key`) nella pagina vera `ChatRoute`. */
internal val LocalTurnComposeProbe = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Solo per le prove (R38 · P-77 a): osserva `FluidScreenDefaults.topOverlayInset()` reale dentro l'overlay di `ChatRoute`. */
internal val LocalTopOverlayInsetProbe = androidx.compose.runtime.staticCompositionLocalOf<((Dp) -> Unit)?> { null }

/**
 * R38 (P-77 a) · Spazio minimo richiesto fra la fine del velo superiore intero e la tastiera per tenerlo intero: copre
 * il composer (fino a 4 righe) + pillola «Modifico il messaggio» / allegati + margine. In verticale (~440 dp liberi) il
 * velo resta intero; in orizzontale (~50–150 dp liberi) si accorcia alla riga dei tasti senza riallocazioni mentre si scrive.
 */
internal val ChatTopVeilMinRoom: Dp = 220.dp

/** Aria sopra ogni `fluidChatTurn` (e sopra le bolle in coda) per superare la coda del velo superiore di `FluidScreen` (DC-V1). */
internal val ChatTurnTopClearance: Dp = 24.dp

/** Lo stacco fra la risposta e la riga delle notifiche. */
private val AlertsRowGap: Dp = 16.dp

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
  onAll: () -> Unit = {},
  /** F12.pampai.6d · La riga delle notifiche, fra il saluto e le recenti: in fondo non si vedrebbe. */
  notice: (@Composable () -> Unit)? = null,
  onSuggestion: (String) -> Unit,
) {
  val lastChat by viewModel.lastChatId.collectAsStateWithLifecycle()
  val domains by viewModel.connectedDomains.collectAsStateWithLifecycle()
  val locked = rememberLocked()
  val activeChatId by viewModel.activeChatId.collectAsStateWithLifecycle()
  val today by viewModel.today.collectAsStateWithLifecycle()
  val todaySections by viewModel.todaySections.collectAsStateWithLifecycle()
  var resumedOnce by remember { mutableStateOf(false) }
  var resumeTick by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    if (resumedOnce) resumeTick++ else resumedOnce = true
  }
  LaunchedEffect(locked, state.temporary, todaySections, domains, activeChatId, state.conversation?.id, resumeTick) {
    if (locked || state.temporary || activeChatId != null || state.conversation != null) {
      viewModel.refreshToday(locked = locked, temporary = state.temporary)
    } else if (todaySections != null) {
      viewModel.refreshToday(locked = false, temporary = false)
    }
  }
  val history by viewModel.recent.collectAsStateWithLifecycle()
  val showRecent = state.conversation == null && !state.temporary && !locked &&
    (history.saved.isNotEmpty() || history.pending.isNotEmpty())
  val showToday = activeChatId == null && state.conversation == null && !state.temporary && !locked && today.tiles.isNotEmpty()
  val resume = resumeTarget(lastChat, state.conversation?.id, state.temporary).takeUnless { locked }
  // Un testo di un'altra app ha già i suoi tasti sopra il campo: tutto il resto aspetta.
  val shared by viewModel.shared.collectAsStateWithLifecycle()
  if (shared != null) {
    LoneGreeting()
    return
  }
  EmptyGreeting(
    domains = domains,
    hasLastChat = resume != null,
    hasRecent = showRecent || showToday,
    onResumeLast = { resume?.let(viewModel::open) },
    onSuggestion = onSuggestion,
  )
  if (showToday) {
    TodayStrip(snapshot = today, onTileClick = { onSuggestion(it.openPrompt) })
  }
  notice?.let { Box(Modifier.padding(bottom = 16.dp)) { it() } }
  if (showRecent) {
    val unread by viewModel.unread.collectAsStateWithLifecycle()
    dev.pampa.pampai.feature.assistant.history.RecentChats(history, unread, viewModel::open, onAll)
  }
}

@Composable
internal fun rememberLocked(): Boolean {
  val context = LocalContext.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val keyguard = remember(context) { context.getSystemService(android.app.KeyguardManager::class.java) }
  fun lockedNow() = keyguard?.isDeviceLocked == true || keyguard?.isKeyguardLocked == true
  var locked by remember(context) { mutableStateOf(lockedNow()) }
  androidx.compose.runtime.DisposableEffect(lifecycle, keyguard) {
    val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> locked = lockedNow() }
    lifecycle.addObserver(observer)
    onDispose { lifecycle.removeObserver(observer) }
  }
  return locked
}

internal fun replyNotice(
  chats: List<dev.pampa.pampai.feature.assistant.history.ReplyTitle>,
  open: (Long) -> Unit,
  all: () -> Unit,
  failed: Set<Long> = emptySet(),
): FluidNotification {
  val one = chats.singleOrNull()
  val failures = chats.count { it.id in failed }
  val successes = chats.size - failures
  val target = if (one != null) "«${one.title}»" else "${chats.size} chat"
  val message = when {
    failures == 0 -> "Aria ha risposto in $target"
    successes == 0 -> "Aria non è riuscita a rispondere in $target"
    else -> {
      val answered = if (successes == 1) "una chat" else "$successes chat"
      val missed = if (failures == 1) "un’altra" else "altre $failures"
      "Aria ha risposto in $answered e non è riuscita a rispondere in $missed"
    }
  }
  val action = dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction(
    if (one == null) "Tutte le chat" else "Apri", { if (one == null) all() else open(one.id) })
  return FluidNotification(id = "risposte-${System.nanoTime()}", title = "", message = message,
    durationMillis = 4_000L, inlineActions = listOf(action), replaceGroup = "risposte")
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

/** La frase della chat di partenza cancellata, per TalkBack (il segno della barra). */
internal const val ORIGIN_DELETED = "La chat di partenza è stata cancellata."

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

