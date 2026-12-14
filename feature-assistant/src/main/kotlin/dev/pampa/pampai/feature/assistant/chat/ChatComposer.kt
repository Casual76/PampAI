package dev.pampa.pampai.feature.assistant.chat

import kotlinx.coroutines.launch
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerPill
import dev.antigravity.fluidengine.aiui.chat.FluidComposerVoiceLine
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.graphicsLayer
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.aiui.chat.fluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.rememberFluidListeningGlow
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.runtime.VoiceEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Cio' che il composer ricorda fra una ricomposizione e l'altra: il testo nel campo e la domanda
 * che si sta correggendo. Sta fuori dal composer perche' anche la pagina ci scrive — un
 * suggerimento toccato mentre Aria lavora finisce nel campo, la pressione lunga su una bolla apre
 * "modifica e rinvia", una domanda tolta dalla coda torna qui — e perche' gli screenshot possano
 * costruire un composer con una riga sola.
 *
 * La bozza segue la pagina anche quando dalla cronologia si apre una terza schermata.
 * Di una modifica si salvano solo gli id, senza duplicare il messaggio o gli allegati.
 */
@Stable
internal class ComposerState(text: String = "", source: String = SOURCE_APP) {
  var text by mutableStateOf(text)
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

/** Cosa il composer mostra e non decide lui: la voce che legge, l'impegno, il plugin, le modalita'. */
@Immutable
internal data class ComposerModel(
  val speaking: Boolean = false,
  val preparingVoice: Boolean = false,
  val thinkingAuto: Boolean = true,
  val plugins: List<PluginOption> = emptyList(),
  val plugin: String? = null,
  val deepNext: Boolean = false,
  val temporary: Boolean = false,
)

/**
 * I flussi che il composer legge da se', ciascuno nel posto piu' piccolo possibile: il microfono
 * nel loop di frame dell'alone, le parole parziali nella riga della voce, gli esiti dell'ascolto in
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
)

/**
 * Il campo di Aria. Una sola riga a riposo, più le eventuali pillole per allegati, plugin,
 * modifica in corso o configurazione. Il modello si sceglie dalla barra in alto.
 *
 * Il campo e' sempre usabile. Senza chiavi rispondono i comandi rapidi ("timer di 10 minuti"), che
 * girano sul telefono; il resto finisce nella risposta "nessuna chiave", con la pillola che porta
 * alle impostazioni. Mentre Aria lavora si scrive e si manda lo stesso: la domanda va in coda e
 * parte quando ha finito (accanto all'invio resta lo stop).
 *
 * Il "+" apre il menu degli allegati e delle conversazioni. Il modello si sceglie in alto a destra.
 *
 * @param resampleIntervalMillis ogni quanto, al massimo, la capsula rifa' la propria cattura; zero
 *   e' "quando serve". Sopra un fondale animato lo alza chi anima il fondale.
 */
@Composable
internal fun Composer(
  backdrop: GlassBackdropState,
  state: ChatUiState,
  composer: ComposerState,
  model: ComposerModel = ComposerModel(),
  feeds: ComposerFeeds = remember { ComposerFeeds() },
  actions: ComposerActions = remember { ComposerActions() },
  resampleIntervalMillis: Long = 0L,
) {
  val context = LocalContext.current
  val text = composer.text
  val editing = composer.editing
  val busy = state.anyBusy
  val listening = state.live is AssistantState.Listening
  val transcribing = state.live is AssistantState.Transcribing
  // La riga della voce (e l'alone) ci sono anche mentre trascrive: per il tasto a destra e' ancora
  // "ascolto", e un tocco ferma la trascrizione come prima (la risposta e' di `onStop`, non di `onStopVoice`).
  val voiceActive = listening || transcribing
  val glow = rememberFluidListeningGlow(listening = listening, transcribing = transcribing, level = { feeds.micLevel.value.level })
  val focus = remember { FocusRequester() }
  // Il silenzio iniziale: la barra e' gia' tornata testo, qui si mette il cursore nel campo. Solo
  // con la chat davanti (STARTED): prima l'effetto restava in ascolto anche con l'app dietro, e un
  // silenzio nella sessione del tasto di accensione dava il fuoco al campo dell'app nascosta.
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(lifecycle, feeds.voiceEvents) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      feeds.voiceEvents.collect { if (it is VoiceEvent.InitialSilence) runCatching { focus.requestFocus() } }
    }
  }
  val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(3)) { uris -> uris.forEach(actions.onAttach) }
  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> uris.forEach(actions.onAttach) }
  // La foto intera, non l'anteprima: l'anteprima e' una miniatura di pochi pixel, e una pagina di
  // libro o uno scontrino fotografati cosi' non si leggono. Il file lo riempie l'app della
  // fotocamera (senza permesso della fotocamera per noi) e poi passa dalla via degli allegati,
  // che la rimpicciolisce a una misura buona per il modello.
  var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
  val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
    val uri = cameraUri
    if (saved && uri != null) actions.onAttach(uri)
    cameraUri = null
  }
  // Il menu e il pannello del contesto sono della chat aperta: se cambia (una notifica, «Ultima»), si chiudono.
  // F6b1, giro 2, punto 8 (verifica 2, nota 4): la chat nuova che riceve il suo id al primo invio (da nessun id a un id) e'
  // la stessa chat, e il menu aperto resta. Giro 3, punto 3: ogni altro cambio lo chiude, anche verso una chat nuova.
  val chatSwitch = remember { ChatSwitch() }
  val chatKey = chatSwitch.keyFor(state.conversation?.id)
  var plusPage by remember(composer, chatKey) { mutableStateOf<PlusPage?>(null) }
  // Verifica 1 (chat, rilievo 5): con la tastiera, Tab dal «+» aperto entra nel menu invece di saltarlo fino alla fine.
  val menuFocus = remember { androidx.compose.ui.focus.FocusRequester() }
  var composerRect by remember { mutableStateOf<Rect?>(null) }
  var plusRect by remember { mutableStateOf<Rect?>(null) }
  // F6b1, giro 2, punto 3 (D-B, catture 56 e 57): in orizzontale con la tastiera il campo cresceva sotto la barra in alto.
  // Le righe si contano dal fondo del composer (che sta sopra la tastiera e non dipende dalle righe); il resto della bozza
  // scorre dentro il campo. E i pannelli, con poco spazio sopra il campo, aspettano che la tastiera scenda.
  // F6b1, giro 3, punti 1 e 2 (verifica 3, rilievi 1 e 2): il riferimento e' il fondo del velo della barra, non la riga dei
  // tasti. Il composer sta nell'overlay, che si disegna sotto il velo, e sotto il velo il testo non si legge. Le pillole
  // sopra il campo («Modifico il messaggio», gli allegati con la «×»…) contano: se non c'e' posto, il campo perde righe e
  // le pillole restano.
  val density = LocalDensity.current
  val veilBottom = FluidScreenDefaults.topOverlayInset()
  val fieldLine = MaterialTheme.typography.bodyLarge.lineHeight
  var pillsHeight by remember { mutableIntStateOf(0) }
  val fieldLines by remember(density, veilBottom, fieldLine) {
    derivedStateOf {
      with(density) {
        fieldLinesBelowVeil(
          composerBottom = composerRect?.bottom,
          veilBottom = veilBottom.toPx(),
          pills = pillsHeight.toFloat(),
          fieldPadding = FIELD_VERTICAL_PADDING.toPx(),
          line = if (fieldLine.isSp) fieldLine.toPx() else 0f,
        )
      }
    }
  }
  val openWithRoom = rememberOpenWithRoom { composerRect }
  val chosenPlugin = model.plugins.firstOrNull { it.id == model.plugin }

  // Non si ignora piu' niente: con Aria al lavoro la domanda va in coda (lo decide chi riceve
  // `onSend`), e il campo si svuota solo se e' partita o in coda davvero.
  val sendScope = androidx.compose.runtime.rememberCoroutineScope()
  var preparingSend by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
  var preparation by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  // F12.pampai.6b2 (D-H del collaudo del giro 3): fra la fine della preparazione e il primo stato al lavoro che arriva alla chat
  // passano alcuni fotogrammi, e il tasto tornava microfono per circa 300 ms (Stop, microfono, Stop). Dopo un invio partito il
  // tasto resta Stop finche' la chat non vede Aria al lavoro o un altro stato vivo (un comando rapido gia' finito), al piu'
  // SENT_HOLD_MS. Uno Stop toccato intanto ferma la domanda appena partita, come lo Stop di sempre.
  var sentHold by remember { mutableStateOf(false) }
  var sentLive by remember { mutableStateOf<AssistantState?>(null) }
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
    val liveAtSend = state.live
    preparation = sendScope.launch {
      try {
        val accepted = actions.onSend(query)
        if (accepted) { sentLive = liveAtSend; sentHold = true }
        if (accepted && composer.text == submittedText) composer.sent()
      } finally { preparingSend = false; preparation = null }
    }
  }

  // La strada per le impostazioni resta in vista quando serve: senza chiavi (i comandi rapidi
  // funzionano, il resto no) e con Aria spenta.
  val settingsPill = when {
    !state.hasKeys -> "Aggiungi una chiave"
    state.blockedByConsent -> "Aria è spenta: accendila"
    else -> null
  }
  val hasPills = editing != null || state.attachments.isNotEmpty() || chosenPlugin != null || settingsPill != null
  val hasInput = text.isNotBlank() || state.attachments.isNotEmpty()

  AssistantComposer(
    modifier = Modifier.testTag("aria-composer").onGloballyPositioned { composerRect = it.boundsInRoot() },
    inlineField = true,
    value = text,
    onValueChange = {
      composer.text = it
      if (it.isEmpty() && state.attachments.isEmpty()) composer.source = ComposerState.SOURCE_APP
    },
    backdrop = backdrop,
    action = if (preparingSend || model.preparingVoice || (sentHold && !busy && !hasInput)) FluidComposerAction.Stop else fluidComposerAction(hasInput = hasInput, busy = busy, listening = voiceActive, speaking = model.speaking),
    preparing = preparingSend || model.preparingVoice,
    onSend = { submit() },
    placeholder = when {
      editing != null -> AriaChatStrings.composerEditing
      // Si scrive anche mentre Aria risponde: la prossima domanda si prepara leggendo
      // questa, e con Invio va in coda.
      busy -> AriaChatStrings.composerBusyPlaceholder
      else -> AriaChatStrings.composerPlaceholder
    },
    strings = AriaChatStrings,
    onStop = { if (preparingSend) preparation?.cancel() else actions.onStop() },
    onVoice = actions.onVoice,
    onMicDenied = actions.onMicDenied,
    // Trascrivendo, il tasto "ferma" e' lo stop della domanda (come prima), non la fine dell'ascolto.
    onStopListening = { if (transcribing) actions.onStop() else actions.onStopVoice() },
    onMute = actions.onStopSpeaking,
    pills = if (!hasPills) null else ({
      settingsPill?.let { FluidComposerPill(Icons.Rounded.Key, it, accent = true, removable = false, trailingLink = Icons.Rounded.ChevronRight, onClick = actions.onOpenSettings) }
      if (editing != null) FluidComposerPill(Icons.Rounded.Edit, "Modifico il messaggio", accent = true, onClick = { composer.cancelEditing(state.messages) })
      chosenPlugin?.let { FluidComposerPill(Icons.Rounded.Extension, it.label, accent = true, onClick = { actions.onPlugin(null) }) }
      state.attachments.forEachIndexed { index, attachment -> AttachmentChip(attachment) { actions.onRemoveAttachment(index) } }
    }),
    leading = { controlBackdrop ->
      val reduced = LocalFluidMotionPolicy.current.reducedMotion
      val angle = animateFloatAsState(
        if (plusPage == null) 0f else 45f, animationSpec = if (reduced) snap() else FluidMotion.snappy(),
        label = "Allegati",
      )
      // A menu aperto il «+» ruota e diventa la chiusura: anche TalkBack lo deve dire.
      val plusLabel = if (plusPage == null) PLUS_LABEL else PLUS_CLOSE_LABEL
      // F6b1, giro 2, punto 4 (D-A, catture 49 e 50): ruotando con «Conversazioni» aperta e tornando, il «+» restava un disco
      // senza segno e senza nome per TalkBack. Il contenuto di un tasto di vetro prende l'alfa dell'inchiostro del suo vetro
      // (`contentAlpha`); se quell'alfa resta a zero (engine, report § 18.6.5) il contenuto sparisce. Il nome sta sul tasto
      // che si tocca e il segno si disegna sopra il vetro, non nel suo contenuto.
      // F6b1, giro 3, punto 4 (verifica 3, rilievo 4): nel modo in linea il «+» sta accanto alla capsula, non sopra, e
      // `ChatInputRow` gli passa la pila della pagina, non il materiale della capsula: e' un vetro radice, con la sonda, che
      // gira chiaro o scuro secondo cosa passa dietro.
      // Il segno prende l'inchiostro che il vetro da' al suo contenuto: lo legge il contenuto vuoto del tasto e lo passa qui.
      var glassInk by remember { mutableStateOf(Color.Unspecified) }
      val signInk = glassInk.takeOrElse { LocalContentColor.current }
      Box(contentAlignment = Alignment.Center) {
        FluidGlassIconButton(
          size = 48.dp, backdrop = controlBackdrop,
          modifier = Modifier.onGloballyPositioned { plusRect = it.boundsInRoot() }
            .focusProperties { if (plusPage == PlusPage.Main) next = menuFocus }
            .semantics { contentDescription = plusLabel },
          onClick = { if (plusPage == null) openWithRoom { plusPage = PlusPage.Main } else plusPage = null },
        ) {
          val ink = LocalContentColor.current
          SideEffect { if (glassInk != ink) glassInk = ink }
        }
        Icon(Icons.Rounded.Add, contentDescription = null,
          Modifier.size(22.dp).testTag(PLUS_SIGN_TAG).semantics { plusSignInk = signInk }
            .graphicsLayer { rotationZ = angle.value },
          tint = signInk)
      }
    },
    chips = {
      contextForRing(state)?.let { context ->
        ContextRing(context, composer = { composerRect }, resetKey = chatKey, openWithRoom = openWithRoom)
      }
    },
    voiceLine = { ChatVoiceLine(partial = feeds.partial, transcribing = transcribing, amplitude = { glow.clock.amplitude }, onTap = actions.onCancelVoice, modifier = Modifier.fillMaxWidth()) },
    glow = glow,
    focusRequester = focus,
    maxLines = fieldLines,
    resampleIntervalMillis = resampleIntervalMillis,
    onPillsHeight = { pillsHeight = it },
  )

  ComposerPopover(
    item = plusPage,
    width = 356.dp,
    popoverRadius = PLUS_POPOVER_RADIUS,
    title = if (plusPage == PlusPage.Plugins) "Strumenti" else "Allega o scegli",
    trigger = { plusRect },
    composer = { composerRect },
    onDismiss = { plusPage = null },
  ) { page ->
    PlusMenu(
      page = page, visible = plusPage != null, model = model, isNew = state.isNew,
      onPage = { plusPage = it },
      onCamera = {
        plusPage = null
        runCatching { AttachmentFiles.newCameraUri(context).also { cameraUri = it } }
          .getOrNull()?.let { cameraLauncher.launch(it) }
      },
      onPhotos = {
        plusPage = null
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      },
      onFiles = {
        plusPage = null
        filePicker.launch(arrayOf("application/pdf", "text/*", "image/*"))
      },
      onNewChat = { plusPage = null; actions.onNewChat() },
      onTemporary = { plusPage = null; actions.onToggleTemporary() },
      onPlugin = { id -> plusPage = null; actions.onPlugin(id) },
      firstFocus = menuFocus,
    )
  }
}

/** R38 (P-71) · Il raggio del menu «+» del composer (`aria-icone-vetro.md`). */
internal val PLUS_POPOVER_RADIUS = 32.dp

/** Le righe del campo al massimo, con spazio: come prima del giro 2. */
internal const val COMPOSER_MAX_LINES = 4

/** F12.pampai.6b2 (D-H) · Per quanto, al piu', dopo un invio partito il tasto resta Stop aspettando Aria al lavoro. */
internal const val SENT_HOLD_MS = 1_000L

/** I margini sopra e sotto il testo del campo (`FluidComposerField`: 12 dp per parte). */
internal val FIELD_VERTICAL_PADDING = 24.dp

/**
 * Giro 2, punto 3 · Sopra il campo, con la tastiera aperta, meno di questo spazio libero (dalla barra in alto al composer):
 * un pannello del composer (il «+», il contesto) chiude prima la tastiera e si apre quando e' scesa. Il menu «+» intero e'
 * alto circa 300 dp; sotto i 240 dp diventava una striscia da scorrere (cattura 57). In verticale su un telefono normale
 * con la tastiera ce ne sono piu' di 400, e il pannello si apre subito come prima.
 */
internal val PANEL_ROOM_WITH_KEYBOARD = 240.dp

/** Quanto aspettare, al massimo, che la tastiera scenda prima di aprire comunque il pannello. */
internal const val KEYBOARD_HIDE_TIMEOUT_MS = 600L

/**
 * Giro 2, punto 3, e giro 3, punti 1 e 2 · Quante righe del campo stanno, con le pillole sopra, tutte sotto il velo della
 * barra in alto ([veilBottom], `FluidScreenDefaults.topOverlayInset`), fra 1 e [COMPOSER_MAX_LINES]. Il composer cresce
 * verso l'alto dal suo fondo ([composerBottom]): il campo alto [fieldPadding] piu' [line] per riga, e sopra le pillole,
 * alte [pills] col loro margine (zero senza pillole). Senza posto si scende fino a una riga: il resto della bozza scorre
 * dentro il campo, le pillole non si toccano. Senza misura, le righe di sempre.
 */
internal fun fieldLinesBelowVeil(composerBottom: Float?, veilBottom: Float, pills: Float, fieldPadding: Float, line: Float): Int {
  if (composerBottom == null || line <= 0f) return COMPOSER_MAX_LINES
  return kotlin.math.floor((composerBottom - pills - veilBottom - fieldPadding) / line).toInt().coerceIn(1, COMPOSER_MAX_LINES)
}

/**
 * Giro 2, punto 3 · Apre un pannello del composer con lo spazio vero, come Messaggi su iPhone: con la tastiera aperta e
 * meno di [PANEL_ROOM_WITH_KEYBOARD] fra la barra in alto e il composer, prima chiude la tastiera e poi apre (al piu' dopo
 * [KEYBOARD_HIDE_TIMEOUT_MS]); altrimenti apre subito.
 *
 * Giro 3, punto 5 (verifica 3, rilievo 6) · Una sola apertura alla volta: un tocco nuovo (il «+» e poi l'anello, mentre si
 * aspetta la tastiera) prende il posto dell'attesa di prima, e si apre solo il pannello toccato per ultimo.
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
 * suo primo id al primo invio, cioè da nessun id a un id, e' la stessa chat (giro 2, punto 8). Da un id a nessuno (da una
 * conversazione a una chat nuova) e' un cambio, e chiude menu e pannelli (giro 3, punto 3; verifica 3, rilievo 3). Letto in
 * composizione: per lo stesso id rende sempre lo stesso.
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

/** L'etichetta del «+» chiuso e quella dello stesso tasto a menu aperto. */
internal const val PLUS_LABEL = "Allega o scegli"
internal const val PLUS_CLOSE_LABEL = "Chiudi il menu Allega o scegli"
/** Il segno del «+», disegnato sopra il vetro del tasto (giro 2, punto 4). */
internal const val PLUS_SIGN_TAG = "aria-plus-sign"

/** Il colore del segno del «+» (giro 3, punto 4): l'inchiostro che il vetro del tasto da' al suo contenuto. Lo leggono le prove. */
internal val PlusSignInk = androidx.compose.ui.semantics.SemanticsPropertyKey<Color>("PlusSignInk")
private var androidx.compose.ui.semantics.SemanticsPropertyReceiver.plusSignInk by PlusSignInk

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

@Composable
private fun AttachmentChip(attachment: PendingAttachment, onRemove: () -> Unit) {
  FluidComposerPill(
    icon = if (attachment.kind == AttachmentKind.IMAGE) Icons.Rounded.Image else Icons.Rounded.AttachFile,
    label = attachment.name.take(22),
    onClick = onRemove,
  )
}
