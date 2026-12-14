package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerPill
import dev.antigravity.fluidengine.aiui.chat.FluidComposerState
import dev.antigravity.fluidengine.aiui.chat.FluidComposerVoiceLine
import dev.antigravity.fluidengine.aiui.chat.fluidAssistantField
import dev.antigravity.fluidengine.aiui.chat.fluidComposerAction
import dev.antigravity.fluidengine.editor.FluidEditorSource
import dev.antigravity.fluidengine.editor.FluidImageEditor
import dev.antigravity.fluidengine.editor.FluidImageEditorState
import dev.antigravity.fluidengine.editor.rememberFluidImageCropperState
import dev.antigravity.fluidengine.media.FluidAttachmentPanelHost
import dev.antigravity.fluidengine.media.FluidAttachmentPanelState
import dev.antigravity.fluidengine.media.FluidDeliveryThumbnailEffect
import dev.antigravity.fluidengine.media.FluidDeliveryThumbnailState
import dev.antigravity.fluidengine.media.FluidMediaSource
import dev.antigravity.fluidengine.media.FluidMediaSources
import dev.antigravity.fluidengine.media.rememberFluidAttachmentPanelState
import dev.antigravity.fluidengine.scan.FluidScanDocumentContract
import dev.antigravity.fluidengine.scan.FluidScanOutput
import dev.antigravity.fluidengine.scan.FluidScanRequest
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPasteButton
import dev.antigravity.fluidengine.ui.fluid.FluidPasteKind
import dev.antigravity.fluidengine.ui.fluid.FluidPasted
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchFieldDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPasteOffer
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.chat.ComposerActionKind
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.runtime.VoiceEvent
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Cio' che il composer ricorda fra una ricomposizione e l'altra: il testo nel campo e la domanda
 * che si sta correggendo. Sta fuori dal composer perche' anche la pagina ci scrive — un
 * suggerimento toccato mentre Aria lavora finisce nel campo, la pressione lunga su una bolla apre
 * "modifica e rinvia", una domanda tolta dalla coda torna qui — e perche' gli screenshot possano
 * costruire un composer con una riga sola.
 *
 * La bozza segue la pagina anche quando dalla cronologia si apre una terza schermata.
 * Di una modifica si salvano solo gli id, senza duplicare il messaggio o gli allegati.
 *
 * F12.pampai.6c · Il testo vive nell'[input] dell'engine (`FluidComposerState`), quello che legge e scrive il campo
 * `fluidAssistantField`: [text] e' lo stesso valore.
 */
@Stable
internal class ComposerState(text: String = "", source: String = SOURCE_APP) {
  /** Il testo del campo dell'engine. */
  val input = FluidComposerState(text)

  var text: String
    get() = input.text
    set(value) { input.text = value }

  /** R11: la provenienza della bozza (`app` o `share`), salvata insieme al testo nel Saver. */
  var source by mutableStateOf(source)
  data class Edit(val conversationId: Long, val messageId: Long) {
    fun resolve(messages: List<Message>): Message? = messages.firstOrNull {
      it.conversationId == conversationId && it.id == messageId &&
        it.role == dev.pampa.pampai.core.assistant.db.MessageRole.USER
    }
  }

  var editing by mutableStateOf<Edit?>(null)
    private set

  /** "Modifica e rinvia": il testo della domanda nel campo, e il composer sa a chi rispondera'. */
  fun startEditing(message: Message) {
    editing = Edit(message.conversationId, message.id)
    text = message.text
    source = SOURCE_APP
  }

  /** Niente correzione: se il campo e' ancora la domanda di prima si svuota, se l'ha cambiata resta. */
  fun cancelEditing(messages: List<Message>) {
    val original = editing?.resolve(messages)?.text
    editing = null
    if (text == original) {
      text = ""
      source = SOURCE_APP
    }
  }

  /** Un testo che arriva da fuori si aggiunge a quello gia' scritto, non lo cancella. */
  fun fill(value: String, source: String = SOURCE_APP) {
    text = if (text.isBlank()) value else text.trimEnd() + "\n\n" + value
    if (source == SOURCE_SHARE) this.source = SOURCE_SHARE
  }

  /** F12.pampai.6c · Un link incollato col tasto del campo: in coda alla bozza, sulla stessa riga. */
  fun appendLink(url: String) {
    text = if (text.isBlank()) url else text.trimEnd() + " " + url
  }

  /** La domanda e' partita (o e' in coda): campo vuoto, nessuna correzione in corso. */
  fun sent() {
    text = ""
    editing = null
    source = SOURCE_APP
  }

  companion object {
    const val SOURCE_APP = "app"
    const val SOURCE_SHARE = "share"

    val Saver: Saver<ComposerState, Any> = listSaver(
      save = { state ->
        listOf(state.text, state.source, state.editing?.conversationId?.toString().orEmpty(),
          state.editing?.messageId?.toString().orEmpty())
      },
      restore = { saved ->
        ComposerState(saved.getOrElse(0) { "" }, saved.getOrElse(1) { SOURCE_APP }).apply {
          val chatId = saved.getOrNull(2)?.toLongOrNull()
          val messageId = saved.getOrNull(3)?.toLongOrNull()
          if (chatId != null && messageId != null) editing = Edit(chatId, messageId)
        }
      },
    )
  }
}

@Composable
internal fun rememberComposerState(vararg inputs: Any?): ComposerState = rememberSaveable(*inputs, saver = ComposerState.Saver) { ComposerState() }

/**
 * Cosa il composer mostra e non decide lui: la voce che legge, l'impegno, il plugin, le modalita'.
 *
 * F12.pampai.6c (C7) · [webSearch] e' la pillola «Cerca sul web» accesa; [actionsHintSeen] dice se il suggerimento della
 * prima volta su «Cosa vuoi fare» e' gia' stato mostrato.
 */
@Immutable
internal data class ComposerModel(
  val speaking: Boolean = false,
  val preparingVoice: Boolean = false,
  val thinkingAuto: Boolean = true,
  val plugins: List<PluginOption> = emptyList(),
  val plugin: String? = null,
  val deepNext: Boolean = false,
  val temporary: Boolean = false,
  val webSearch: Boolean = false,
  val actionsHintSeen: Boolean = true,
)

/**
 * I flussi che il composer legge da se', ciascuno nel posto piu' piccolo possibile: il microfono
 * nel disegno dell'alone, le parole parziali nella riga della voce, gli esiti dell'ascolto in
 * un effetto legato al ciclo di vita. Nessuno ricompone la pagina.
 */
@Stable
internal class ComposerFeeds(
  val micLevel: StateFlow<MicLevel> = MutableStateFlow(MicLevel()),
  val partial: StateFlow<String?> = MutableStateFlow(null),
  val voiceEvents: Flow<VoiceEvent> = emptyFlow(),
)

/**
 * Cosa fa il composer quando lo si tocca. [onSend] torna false se la domanda non e' partita ne' e'
 * finita in coda (Aria spenta con le chiavi): allora il testo resta nel campo.
 *
 * F12.pampai.6c · [attach] allega e dice se l'allegato e' arrivato (la consegna animata, P-07, finisce con l'esito);
 * [onReplaceAttachment] mette il ritaglio (P-06) al posto dell'allegato; [onWebSearch] accende o toglie la pillola
 * «Cerca sul web» (C7); [onActionsHintShown] segna il suggerimento della prima volta; [onNotice] dice una frase breve.
 */
@Stable
internal class ComposerActions(
  val onSend: suspend (String) -> Boolean = { true },
  val onStop: () -> Unit = {},
  val onVoice: () -> Unit = {},
  val onMicDenied: () -> Unit = {},
  val onStopVoice: () -> Unit = {},
  val onCancelVoice: () -> Unit = {},
  val onStopSpeaking: () -> Unit = {},
  val onAttach: (Uri) -> Unit = {},
  val onRemoveAttachment: (Int) -> Unit = {},
  val onOpenSettings: () -> Unit = {},
  val onPlugin: (String?) -> Unit = {},
  val onToggleTemporary: () -> Unit = {},
  val onNewChat: () -> Unit = {},
  val attach: suspend (Uri) -> Boolean = { onAttach(it); true },
  val onReplaceAttachment: (Int, PendingAttachment) -> Unit = { _, _ -> },
  val onWebSearch: (Boolean) -> Unit = {},
  val onActionsHintShown: () -> Unit = {},
  val onNotice: (String) -> Unit = {},
)

/**
 * F12.pampai.6c · Dove sta il campo, in coordinate della radice: la pagina ci posa sopra la pillola ↓ e la riga delle
 * azioni che si apre sotto. Letto in misura e in disegno, non ricompone la pagina.
 */
@Stable
internal class ChatFieldMetrics {
  /** Il bordo alto del vetro del campo (circa), o +infinito finche' non e' misurato. */
  var top by mutableFloatStateOf(Float.POSITIVE_INFINITY)
    internal set

  /** Il vetro del campo (circa: il vassoio, il «+» e l'anello), per i pannelli che nascono dal campo. */
  var bounds by mutableStateOf<Rect?>(null)
    internal set

  /**
   * Il fondo del velo della barra in alto (`FluidScreenDefaults.topOverlayInset`), letto **dentro** la schermata (nel suo
   * `overlay`, con [readVeil]): fuori dalla schermata il velo non c'e'. Finche' non arriva, quello letto dal campo.
   */
  var veilBottom by mutableStateOf(androidx.compose.ui.unit.Dp.Unspecified)
    internal set

  /** Le righe che il campo chiede all'engine (`maxLines`): lo leggono le prove. */
  var lines by mutableIntStateOf(COMPOSER_MAX_LINES)
    internal set
}

/** F12.pampai.6c · Da chiamare nell'`overlay` della schermata del campo: il fondo del suo velo per le righe del campo. */
@Composable
internal fun ChatFieldMetrics.readVeil() {
  val veil = FluidScreenDefaults.topOverlayInset()
  androidx.compose.runtime.SideEffect { if (veilBottom != veil) veilBottom = veil }
}

/** Le sorgenti delle altre app per il «+» (MyCloud Gallery quando espone il contratto, stessa firma). */
internal val DefaultMediaSources: suspend (Context) -> List<FluidMediaSource> = { context -> FluidMediaSources.discover(context) }

/**
 * Il campo di Aria (F12.pampai.6c): il campo dell'engine `fluidAssistantField` dentro `FluidScreen(search = …)`, che a
 * riposo e' una riga e cresce sopra la tastiera; col «+» del pannello allegati di `engine-media` al posto della tastiera
 * ([FluidAttachmentPanelHost]); l'anello del contesto nello slot prima del tasto finale (P-70, `beforeTrailing`); il
 * modello resta nella barra in alto (§ 3.4).
 *
 * Il campo e' sempre usabile. Senza chiavi rispondono i comandi rapidi ("timer di 10 minuti"), che girano sul telefono; il
 * resto finisce nella risposta "nessuna chiave", con la pillola che porta alle impostazioni (G6). Mentre Aria lavora si
 * scrive e si manda lo stesso: la domanda va in coda e parte quando ha finito; il tasto a destra resta lo stop.
 *
 * Dentro il vassoio sopra il testo: «Aggiungi una chiave» o «Aria è spenta», «Modifico il messaggio», la pillola «Cerca sul
 * web» (C7), il plugin, il tasto incolla (`FluidPasteButton`, solo con un'immagine o un link negli appunti) e gli
 * allegati con l'anteprima: una foto si ritaglia toccandola (P-06), e mentre arriva mostra la consegna animata (P-07).
 *
 * [screen] e' la pagina: riceve la [FluidSearchSpec] del campo da passare a `FluidScreen(search = …)`.
 *
 * @param mediaSources le sorgenti delle altre app, cercate la prima volta che si apre il «+».
 * @param metrics dove scrivere il posto del campo.
 */
@Composable
internal fun ChatField(
  state: ChatUiState,
  composer: ComposerState,
  model: ComposerModel = ComposerModel(),
  feeds: ComposerFeeds = remember { ComposerFeeds() },
  actions: ComposerActions = remember { ComposerActions() },
  mediaSources: suspend (Context) -> List<FluidMediaSource> = DefaultMediaSources,
  metrics: ChatFieldMetrics = remember { ChatFieldMetrics() },
  panel: FluidAttachmentPanelState = rememberFluidAttachmentPanelState(),
  screen: @Composable (FluidSearchSpec) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val editing = composer.editing
  val busy = state.anyBusy
  val listening = state.live is AssistantState.Listening
  val transcribing = state.live is AssistantState.Transcribing
  // La riga della voce (e l'alone) ci sono anche mentre trascrive: per il tasto a destra e' ancora
  // "ascolto", e un tocco ferma la trascrizione come prima (la risposta e' di `onStop`, non di `onStopVoice`).
  val voiceActive = listening || transcribing
  // L'apertura del campo (col fuoco e la tastiera) la tiene la chat: il silenzio iniziale della voce lo apre.
  var active by rememberSaveable { mutableStateOf(false) }
  // Il silenzio iniziale: la barra e' gia' tornata testo, qui si apre il campo. Solo con la chat davanti (STARTED): prima
  // l'effetto restava in ascolto anche con l'app dietro, e un silenzio nella sessione apriva il campo dell'app nascosta.
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(lifecycle, feeds.voiceEvents) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      feeds.voiceEvents.collect { if (it is VoiceEvent.InitialSilence) active = true }
    }
  }
  // R11: la bozza vuota e senza allegati torna «app», come col campo di prima (il campo dell'engine scrive il testo da se').
  val attachmentsEmpty by rememberUpdatedState(state.attachments.isEmpty())
  LaunchedEffect(composer) {
    snapshotFlow { composer.text }.collect { if (it.isEmpty() && attachmentsEmpty) composer.source = ComposerState.SOURCE_APP }
  }

  // Il pannello e il contesto sono della chat aperta: se cambia (una notifica, «Ultima»), si chiudono.
  // F6b1, giro 2, punto 8: la chat nuova che riceve il suo id al primo invio e' la stessa chat.
  val chatSwitch = remember { ChatSwitch() }
  val chatKey = chatSwitch.keyFor(state.conversation?.id)
  val firstKey = remember { chatKey }
  LaunchedEffect(chatKey) { if (chatKey != firstKey) panel.close() }
  var page by remember(composer, chatKey) { mutableStateOf(PlusPage.Main) }
  LaunchedEffect(panel.isOpen) { if (!panel.isOpen) page = PlusPage.Main }

  // P-07: le foto che stanno arrivando (lettura, riduzione, consegna), con la miniatura che si scioglie.
  val deliveries = remember { mutableStateListOf<FieldDelivery>() }
  val attachTracked: (Uri) -> Unit = remember(actions, context) {
    { uri ->
      val delivery = FieldDelivery(uri, image = isImage(context, uri))
      if (delivery.image) deliveries += delivery
      scope.launch {
        val ok = runCatching { actions.attach(uri) }.getOrDefault(false)
        delivery.state.finish(ok)
        if (!delivery.image) deliveries -= delivery
      }
    }
  }
  val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(3)) { uris -> uris.forEach(attachTracked) }
  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> uris.forEach(attachTracked) }
  // La foto intera, non l'anteprima: il file lo riempie l'app della fotocamera e poi passa dalla via degli allegati, che la
  // rimpicciolisce. Con CAMERA dichiarato (lo scanner) Android chiede il permesso anche per ACTION_IMAGE_CAPTURE.
  var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
  val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
    val uri = cameraUri
    if (saved && uri != null) attachTracked(uri)
    cameraUri = null
  }
  val openCamera: () -> Unit = {
    runCatching { AttachmentFiles.newCameraUri(context).also { cameraUri = it } }.getOrNull()?.let { runCatching { cameraLauncher.launch(it) } }
  }
  val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) openCamera() else actions.onNotice(CAMERA_DENIED)
  }
  val scanner = rememberLauncherForActivityResult(FluidScanDocumentContract()) { result -> result?.pdf?.let(attachTracked) }
  val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) actions.onVoice() else actions.onMicDenied()
  }
  // PA-04: il permesso del microfono lo chiede PampAI, col suo «no» ([ComposerActions.onMicDenied]).
  val requestVoice: () -> Unit = {
    if (Microphone.granted(context)) actions.onVoice() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
  }

  // Le sorgenti delle altre app (Gallery): cercate la prima volta che si apre il «+», fuori dal filo principale.
  var remote by remember { mutableStateOf<List<FluidMediaSource>?>(null) }
  LaunchedEffect(panel.isOpen) {
    if (panel.isOpen && remote == null) remote = runCatching { mediaSources(context) }.getOrDefault(emptyList())
  }

  // P-06: la foto allegata che si sta ritagliando (la sua posizione nel vassoio).
  var cropping by remember { mutableStateOf<Int?>(null) }

  // C7 · Il suggerimento della prima volta: una pillola discreta che presenta «Cosa vuoi fare» nel «+». Si segna come visto
  // appena compare, e resta finche' non si apre il «+», non lo si toglie o non parte una domanda.
  var hintVisible by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(model.actionsHintSeen) {
    if (!model.actionsHintSeen) {
      hintVisible = true
      actions.onActionsHintShown()
    }
  }

  // Non si ignora piu' niente: con Aria al lavoro la domanda va in coda (lo decide chi riceve `onSend`), e il campo si
  // svuota solo se e' partita o in coda davvero.
  var preparingSend by remember { mutableStateOf(false) }
  var preparation by remember { mutableStateOf<Job?>(null) }
  // F12.pampai.6b2 (D-H): dopo un invio partito il tasto resta Stop finche' la chat non vede Aria al lavoro, al piu'
  // SENT_HOLD_MS. Uno Stop toccato intanto ferma la domanda appena partita, come lo Stop di sempre.
  var sentHold by remember { mutableStateOf(false) }
  var sentLive by remember { mutableStateOf<AssistantState?>(null) }
  // Verifica 1 (chat, rilievo 7): un secondo tocco abituale sullo Stop comparso al posto di Invio non annulla la domanda.
  val sentAt = remember { longArrayOf(Long.MIN_VALUE / 2) }
  LaunchedEffect(sentHold, busy, state.live) {
    if (!sentHold) return@LaunchedEffect
    if (busy || state.live != sentLive) {
      sentHold = false
      return@LaunchedEffect
    }
    kotlinx.coroutines.delay(SENT_HOLD_MS)
    sentHold = false
  }
  fun submit() {
    val submittedText = composer.text
    val query = submittedText.trim()
    if (query.isEmpty() && state.attachments.isEmpty()) return
    if (preparingSend || model.preparingVoice) return
    preparingSend = true
    sentAt[0] = android.os.SystemClock.uptimeMillis()
    val liveAtSend = state.live
    panel.close()
    hintVisible = false
    preparation = scope.launch {
      try {
        val accepted = actions.onSend(query)
        if (accepted) { sentLive = liveAtSend; sentHold = true }
        if (accepted && composer.text == submittedText) composer.sent()
      } finally { preparingSend = false; preparation = null }
    }
  }
  val stop: () -> Unit = {
    if (android.os.SystemClock.uptimeMillis() - sentAt[0] >= STOP_GUARD_MS) {
      if (preparingSend) preparation?.cancel() else actions.onStop()
    }
  }

  // La strada per le impostazioni resta in vista quando serve (G6): senza chiavi e con Aria spenta.
  val settingsPill = when {
    !state.hasKeys -> "Aggiungi una chiave"
    state.blockedByConsent -> "Aria è spenta: accendila"
    else -> null
  }
  val chosenPlugin = model.plugins.firstOrNull { it.id == model.plugin }
  val pasteImage = rememberFluidPasteOffer(FluidPasteKind.Image)
  val pasteLink = rememberFluidPasteOffer(FluidPasteKind.Link)
  val preparing = preparingSend || model.preparingVoice
  val hasPills = hintVisible || preparing || editing != null || state.attachments.isNotEmpty() || deliveries.isNotEmpty() ||
    chosenPlugin != null || settingsPill != null || model.webSearch || pasteImage.available || pasteLink.available
  val hasInput = composer.text.isNotBlank() || state.attachments.isNotEmpty()

  // Le righe del campo: tutte sotto il velo della barra (giro 3, punti 1 e 2), fra 1 e COMPOSER_MAX_LINES.
  val density = LocalDensity.current
  val ownVeil = FluidScreenDefaults.topOverlayInset()
  val veilBottom = metrics.veilBottom.takeIf { it != androidx.compose.ui.unit.Dp.Unspecified } ?: ownVeil
  val fieldLine = MaterialTheme.typography.bodyLarge.lineHeight
  var pillsHeight by remember { mutableIntStateOf(0) }
  var plusRect by remember { mutableStateOf<Rect?>(null) }
  var trayRect by remember { mutableStateOf<Rect?>(null) }
  var ringRect by remember { mutableStateOf<Rect?>(null) }
  val fieldLines by remember(density, veilBottom, fieldLine) {
    derivedStateOf {
      with(density) {
        fieldLinesBelowVeil(
          composerBottom = plusRect?.bottom?.plus(FIELD_EDGE.toPx()),
          veilBottom = veilBottom.toPx(),
          pills = pillsHeight.toFloat(),
          fieldPadding = FIELD_VERTICAL_PADDING.toPx(),
          line = if (fieldLine.isSp) fieldLine.toPx() else 0f,
        )
      }
    }
  }
  androidx.compose.runtime.SideEffect { if (metrics.lines != fieldLines) metrics.lines = fieldLines }
  val edge = with(density) { FIELD_EDGE.toPx() }
  LaunchedEffect(metrics, edge) {
    snapshotFlow { listOfNotNull(trayRect, plusRect, ringRect) }.collect { parts ->
      if (parts.isEmpty()) return@collect
      val box = parts.reduce { a, b -> Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
      val glass = Rect(box.left - edge, box.top - edge, box.right + edge, box.bottom + edge)
      metrics.bounds = glass
      metrics.top = glass.top
    }
  }
  val openWithRoom = rememberOpenWithRoom { metrics.bounds }

  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val spec = fluidAssistantField(
    state = composer.input,
    action = if (preparing || (sentHold && !busy && !hasInput)) FluidComposerAction.Stop
      else fluidComposerAction(hasInput = hasInput, busy = busy, listening = voiceActive, speaking = model.speaking),
    onSend = { submit() },
    onStop = stop,
    onVoice = requestVoice,
    // Trascrivendo, il tasto "ferma" e' lo stop della domanda (come prima), non la fine dell'ascolto.
    onStopListening = { if (transcribing) actions.onStop() else actions.onStopVoice() },
    onMute = actions.onStopSpeaking,
    prompt = when {
      editing != null -> AriaChatStrings.composerEditing
      // Si scrive anche mentre Aria risponde: la prossima domanda si prepara leggendo questa, e con Invio va in coda.
      busy -> AriaChatStrings.composerBusyPlaceholder
      else -> AriaChatStrings.composerPlaceholder
    },
    strings = AriaChatStrings,
    leading = {
      val angle by animateFloatAsState(
        if (panel.isOpen) 45f else 0f, animationSpec = if (reduced) snap() else FluidMotion.snappy(), label = "Allegati",
      )
      // A pannello aperto il «+» ruota e diventa la chiusura: anche TalkBack lo deve dire.
      val label = if (panel.isOpen) PLUS_CLOSE_LABEL else PLUS_LABEL
      FluidCapsuleAction(
        FluidIcons.Add, label,
        onClick = { if (panel.isOpen) panel.close() else { hintVisible = false; panel.open() } },
        modifier = Modifier.testTag(PLUS_TAG).onGloballyPositioned { plusRect = it.boundsInRoot() }
          .graphicsLayer { rotationZ = angle },
        size = FluidSearchFieldDefaults.ActionSize,
      )
    },
    pills = if (!hasPills) null else ({
      // Una fila sola dentro il vassoio dell'engine (che la fa scorrere): la sua misura dice quanto e' alto il vassoio.
      androidx.compose.foundation.layout.Row(
        Modifier.onSizeChanged { pillsHeight = it.height + with(density) { TRAY_GAP.roundToPx() } }
          .onGloballyPositioned { trayRect = it.boundsInRoot() },
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
      DisposableEffect(Unit) { onDispose { pillsHeight = 0; trayRect = null } }
      if (hintVisible) FluidComposerPill(Icons.Rounded.Lightbulb, ACTIONS_HINT,
        removeDescription = "Togli il suggerimento", onClick = { hintVisible = false }, modifier = Modifier.testTag(ACTIONS_HINT_TAG))
      if (preparing) Text("Preparo la richiesta…", style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
      settingsPill?.let { FluidComposerPill(Icons.Rounded.Key, it, accent = true, removable = false, trailingLink = Icons.Rounded.ChevronRight, onClick = actions.onOpenSettings) }
      if (editing != null) FluidComposerPill(Icons.Rounded.Edit, "Modifico il messaggio", accent = true, onClick = { composer.cancelEditing(state.messages) })
      if (model.webSearch) FluidComposerPill(Icons.Rounded.TravelExplore, ComposerActionKind.WebSearch.pillLabel, accent = true,
        removeDescription = "Togli «${ComposerActionKind.WebSearch.pillLabel}»", onClick = { actions.onWebSearch(false) },
        modifier = Modifier.testTag(WEB_PILL_TAG))
      chosenPlugin?.let { FluidComposerPill(Icons.Rounded.Extension, it.label, accent = true, onClick = { actions.onPlugin(null) }) }
      if (pasteImage.available) FluidPasteButton(FluidPasteKind.Image, onPaste = { pasted ->
        if (pasted is FluidPasted.Image) attachTracked(pasted.uri)
      }, label = "Incolla l'immagine", modifier = Modifier.testTag(PASTE_IMAGE_TAG))
      if (pasteLink.available) FluidPasteButton(FluidPasteKind.Link, onPaste = { pasted ->
        if (pasted is FluidPasted.Link) composer.appendLink(pasted.url)
      }, label = "Incolla il link", modifier = Modifier.testTag(PASTE_LINK_TAG))
      deliveries.forEach { delivery -> DeliveryTile(delivery) { deliveries -= delivery } }
      state.attachments.forEachIndexed { index, attachment ->
        AttachmentTile(attachment, onRemove = { actions.onRemoveAttachment(index) },
          onOpen = if (attachment.kind == AttachmentKind.IMAGE) ({ cropping = index }) else null)
      }
      }
    }),
    voiceLine = { ChatVoiceLine(partial = feeds.partial, transcribing = transcribing, amplitude = { feeds.micLevel.value.level }, onTap = actions.onCancelVoice, modifier = Modifier.fillMaxWidth()) },
    voiceActive = voiceActive,
    level = { feeds.micLevel.value.level },
    // Il fondo resta neutro a riposo e mentre Aria scrive (aria-minimale): l'alone c'e' solo per la voce.
    halo = voiceActive,
    maxLines = fieldLines,
    requestMicPermission = false,
    active = active,
    onActiveChange = { active = it },
    beforeTrailing = contextForRing(state)?.let { context ->
      {
        // P-70: l'anello ha il suo bersaglio da 48 dp prima del tasto finale; non invia e la bozza resta.
        Box(Modifier.onGloballyPositioned { ringRect = it.boundsInRoot() }) {
          DisposableEffect(Unit) { onDispose { ringRect = null } }
          ContextRing(context, composer = { metrics.bounds }, resetKey = chatKey, openWithRoom = openWithRoom)
        }
      }
    },
  )

  FluidAttachmentPanelHost(
    state = panel,
    modifier = Modifier.fillMaxSize(),
    panel = {
      PlusPanel(
        page = page,
        model = model,
        isNew = state.isNew,
        attached = state.attachments.map { it.name },
        remote = remote.orEmpty(),
        onPage = { page = it },
        onCamera = {
          panel.close()
          if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera()
          else runCatching { cameraPermission.launch(Manifest.permission.CAMERA) }
        },
        onPhotos = {
          panel.close()
          runCatching { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        },
        onFiles = {
          panel.close()
          runCatching { filePicker.launch(arrayOf("application/pdf", "text/*", "image/*")) }
        },
        onScan = {
          panel.close()
          runCatching { scanner.launch(FluidScanRequest(output = FluidScanOutput.Pdf)) }
        },
        onRemoteMedia = { picked -> attachTracked(picked.uri) },
        onAction = { kind ->
          when (kind) {
            ComposerActionKind.WebSearch -> actions.onWebSearch(true)
            else -> Unit
          }
          panel.close()
        },
        onNewChat = { panel.close(); actions.onNewChat() },
        onTemporary = { panel.close(); actions.onToggleTemporary() },
        onPlugin = { id -> panel.close(); actions.onPlugin(id) },
      )
    },
  ) {
    screen(spec)
  }

  cropping?.let { index ->
    val attachment = state.attachments.getOrNull(index)
    if (attachment == null || attachment.kind != AttachmentKind.IMAGE) {
      cropping = null
    } else {
      CropDialog(attachment, onDismiss = { cropping = null }) { cropped ->
        cropping = null
        if (state.attachments.getOrNull(index) === attachment) actions.onReplaceAttachment(index, cropped)
      }
    }
  }
}

/** Il segno del campo: quanto sporge il vetro attorno ai suoi comandi, per la misura del posto del campo. */
internal val FIELD_EDGE = 6.dp

/** Lo spazio fra il vassoio e il testo, contato con le pillole per le righe del campo. */
internal val TRAY_GAP = 8.dp

/** C7 · La frase del suggerimento della prima volta, e il suo tag. */
internal const val ACTIONS_HINT = "Novità: nel + trovi «Cosa vuoi fare»"
internal const val ACTIONS_HINT_TAG = "aria-actions-hint"

/** Una foto che sta arrivando nel vassoio (P-07): un tentativo, col suo stato. */
@Stable
internal class FieldDelivery(val uri: Uri, val image: Boolean) {
  val state = FluidDeliveryThumbnailState()
}

private fun isImage(context: Context, uri: Uri): Boolean =
  runCatching { context.contentResolver.getType(uri) }.getOrNull()?.startsWith("image/")
    ?: (uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic"))

/** P-07 · La foto che arriva: la sua miniatura e, sopra, la consegna dell'engine (ferma con «Riduci movimento»). */
@Composable
internal fun DeliveryTile(delivery: FieldDelivery, onFinished: () -> Unit) {
  val context = LocalContext.current
  var photo by remember(delivery) { mutableStateOf<ImageBitmap?>(null) }
  LaunchedEffect(delivery) {
    photo = withContext(Dispatchers.IO) {
      runCatching {
        context.contentResolver.openInputStream(delivery.uri)?.use { input ->
          BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
        }
      }.getOrNull()
    }
  }
  FluidComposerAttachment(
    label = "Foto in arrivo", onRemove = {}, style = FluidComposerAttachmentStyle.Photo,
    modifier = Modifier.testTag(DELIVERY_TAG),
  ) {
    photo?.let { androidx.compose.foundation.Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    FluidDeliveryThumbnailEffect(delivery.state, photo, MaterialTheme.colorScheme.surfaceContainerHigh, onFinished = onFinished)
  }
}

/** Un allegato nel vassoio: la foto con la sua anteprima (toccata si ritaglia, P-06), il documento col nome. */
@Composable
private fun AttachmentTile(attachment: PendingAttachment, onRemove: () -> Unit, onOpen: (() -> Unit)?) {
  if (attachment.kind == AttachmentKind.IMAGE) {
    val bitmap = remember(attachment) {
      runCatching {
        BitmapFactory.decodeByteArray(attachment.bytes, 0, attachment.bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
      }.getOrNull()
    }
    val ratio = bitmap?.let { (it.width.toFloat() / it.height.coerceAtLeast(1)).coerceIn(0.75f, 2f) }
    FluidComposerAttachment(
      label = attachment.name.take(40), onRemove = onRemove, style = FluidComposerAttachmentStyle.Photo,
      removeDescription = "Togli ${attachment.name.take(40)}",
      onOpen = onOpen, aspectRatio = ratio,
      modifier = Modifier.testTag(ATTACHMENT_TAG).semantics { contentDescription = attachment.name.take(40) },
    ) {
      bitmap?.let { androidx.compose.foundation.Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
  } else {
    FluidComposerAttachment(
      label = attachment.name.take(40), onRemove = onRemove, style = FluidComposerAttachmentStyle.File,
      removeDescription = "Togli ${attachment.name.take(40)}",
      modifier = Modifier.testTag(ATTACHMENT_TAG),
    ) {
      Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.align(Alignment.Center))
    }
  }
}

/**
 * P-06 · Il solo ritaglio di una foto allegata: l'editor dell'engine con lo stato `rememberFluidImageCropperState`, a tutto
 * schermo. «Fine» salva il ritaglio in un file nuovo della cache ([exportCrop]): l'originale non si tocca, e l'allegato
 * nel vassoio diventa il ritaglio.
 */
@Composable
private fun CropDialog(attachment: PendingAttachment, onDismiss: () -> Unit, onCropped: (PendingAttachment) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val source = remember(attachment) { AttachmentFiles.cropSource(context, attachment.bytes) }
  if (source == null) {
    LaunchedEffect(Unit) { onDismiss() }
    return
  }
  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val cropper = rememberFluidImageCropperState(FluidEditorSource.uri(Uri.fromFile(source)))
    Box(Modifier.fillMaxSize().testTag(CROP_TAG)) {
      FluidImageEditor(
        state = cropper,
        onCancel = onDismiss,
        onDone = {
          scope.launch {
            val cropped = runCatching { exportCrop(cropper, attachment, AttachmentFiles.newCropFile(context)) }.getOrNull()
            if (cropped != null) onCropped(cropped) else onDismiss()
          }
        },
      )
    }
  }
}

/**
 * P-06 · Il ritaglio di [attachment] fatto in [cropper], salvato in [target] (un file nuovo: l'originale e i suoi byte
 * restano come sono) e riletto come allegato pronto, con lo stesso nome.
 */
internal suspend fun exportCrop(cropper: FluidImageEditorState, attachment: PendingAttachment, target: File): PendingAttachment {
  cropper.export(target, keepLocation = false)
  val bytes = withContext(Dispatchers.IO) { target.readBytes() }
  return PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", attachment.name, bytes)
}

/** R38 (P-71) · Il raggio del menu «+» del composer di prima (`aria-icone-vetro.md`); resta per i pannelli del campo. */
internal val PLUS_POPOVER_RADIUS = 32.dp

/** Le righe del campo al massimo, con spazio: come prima del giro 2. */
internal const val COMPOSER_MAX_LINES = 4

/** F12.pampai.6b2 (D-H) · Per quanto, al piu', dopo un invio partito il tasto resta Stop aspettando Aria al lavoro. */
internal const val SENT_HOLD_MS = 1_000L

/** I margini sopra e sotto il testo del campo. */
internal val FIELD_VERTICAL_PADDING = 24.dp

/**
 * Giro 2, punto 3 · Sopra il campo, con la tastiera aperta, meno di questo spazio libero (dalla barra in alto al campo): un
 * pannello del campo (il contesto) chiude prima la tastiera e si apre quando e' scesa.
 */
internal val PANEL_ROOM_WITH_KEYBOARD = 240.dp

/** Quanto aspettare, al massimo, che la tastiera scenda prima di aprire comunque il pannello. */
internal const val KEYBOARD_HIDE_TIMEOUT_MS = 600L

/**
 * Giro 2, punto 3, e giro 3, punti 1 e 2 · Quante righe del campo stanno, con le pillole sopra, tutte sotto il velo della
 * barra in alto ([veilBottom], `FluidScreenDefaults.topOverlayInset`), fra 1 e [COMPOSER_MAX_LINES]. Il campo cresce verso
 * l'alto dal suo fondo ([composerBottom]): il campo alto [fieldPadding] piu' [line] per riga, e sopra le pillole, alte
 * [pills] (zero senza pillole). Senza posto si scende fino a una riga: il resto della bozza scorre dentro il campo, le
 * pillole non si toccano. Senza misura, le righe di sempre.
 */
internal fun fieldLinesBelowVeil(composerBottom: Float?, veilBottom: Float, pills: Float, fieldPadding: Float, line: Float): Int {
  if (composerBottom == null || line <= 0f) return COMPOSER_MAX_LINES
  return kotlin.math.floor((composerBottom - pills - veilBottom - fieldPadding) / line).toInt().coerceIn(1, COMPOSER_MAX_LINES)
}

/**
 * Giro 2, punto 3 · Apre un pannello del campo con lo spazio vero, come Messaggi su iPhone: con la tastiera aperta e meno
 * di [PANEL_ROOM_WITH_KEYBOARD] fra la barra in alto e il campo, prima chiude la tastiera e poi apre (al piu' dopo
 * [KEYBOARD_HIDE_TIMEOUT_MS]); altrimenti apre subito. Una sola apertura alla volta: l'ultimo tocco vince.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun rememberOpenWithRoom(composer: () -> Rect?): (open: () -> Unit) -> Unit {
  val keyboard = LocalSoftwareKeyboardController.current
  val imeVisible = rememberUpdatedState(WindowInsets.isImeVisible)
  val density = LocalDensity.current
  val bar = FluidScreenDefaults.topBarHeight()
  val currentComposer by rememberUpdatedState(composer)
  val scope = rememberCoroutineScope()
  return remember(keyboard, density, bar, scope) {
    var waiting: Job? = null
    val openWithRoom: (open: () -> Unit) -> Unit = { open ->
      waiting?.cancel()
      waiting = null
      val top = currentComposer()?.top
      val room = top?.let { it - with(density) { bar.toPx() } }
      if (!imeVisible.value || room == null || room >= with(density) { PANEL_ROOM_WITH_KEYBOARD.toPx() }) {
        open()
      } else {
        keyboard?.hide()
        waiting = scope.launch {
          withTimeoutOrNull(KEYBOARD_HIDE_TIMEOUT_MS) { snapshotFlow { imeVisible.value }.first { !it } }
          open()
        }
      }
    }
    openWithRoom
  }
}

/**
 * Il numero di cambi di chat visti dal composer. Cresce a ogni cambio, tranne uno: la chat nuova (nessun id) che riceve il
 * suo primo id al primo invio e' la stessa chat (giro 2, punto 8). Da un id a nessuno e' un cambio (giro 3, punto 3).
 */
internal class ChatSwitch {
  private var started = false
  private var last: Long? = null
  private var switches = 0

  fun keyFor(id: Long?): Int {
    val firstId = last == null && id != null
    if (started && id != last && !firstId) switches++
    started = true
    last = id
    return switches
  }
}

/** L'etichetta del «+» chiuso e quella dello stesso tasto a pannello aperto. */
internal const val PLUS_LABEL = "Allega o scegli"
internal const val PLUS_CLOSE_LABEL = "Chiudi il menu Allega o scegli"

/** Il «+» del campo, per le prove. */
internal const val PLUS_TAG = "aria-plus"

/** La pillola «Cerca sul web» nel vassoio del campo (C7). */
internal const val WEB_PILL_TAG = "aria-web-pill"

/** I tasti incolla del vassoio. */
internal const val PASTE_IMAGE_TAG = "aria-paste-image"
internal const val PASTE_LINK_TAG = "aria-paste-link"

/** Un allegato nel vassoio, e una foto che sta arrivando (P-07). */
internal const val ATTACHMENT_TAG = "aria-attachment"
internal const val DELIVERY_TAG = "aria-delivery"

/** L'editor del solo ritaglio (P-06). */
internal const val CROP_TAG = "aria-crop"

/** Il permesso della fotocamera negato. */
internal const val CAMERA_DENIED = "Per scattare una foto consenti la fotocamera nelle impostazioni di Android."

/**
 * La riga della voce della chat: le parole parziali si raccolgono **qui**, non in cima alla pagina.
 * Il riconoscitore riemette la frase piu' volte al secondo, e raccolte nella pagina ricomponevano
 * la chat intera a ogni parola; qui ricompongono solo questa riga.
 */
@Composable
private fun ChatVoiceLine(partial: StateFlow<String?>, transcribing: Boolean, amplitude: () -> Float, onTap: () -> Unit, modifier: Modifier = Modifier) {
  val words by partial.collectAsStateWithLifecycle()
  FluidComposerVoiceLine(partial = words, transcribing = transcribing, amplitude = amplitude, onTap = onTap, modifier = modifier, strings = AriaAssistantStrings)
}
