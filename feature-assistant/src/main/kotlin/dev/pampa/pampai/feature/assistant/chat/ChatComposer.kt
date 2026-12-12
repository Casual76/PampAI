package dev.pampa.pampai.feature.assistant.chat

import kotlinx.coroutines.launch

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import dev.antigravity.fluidengine.aiui.chat.FluidComposer
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerPill
import dev.antigravity.fluidengine.aiui.chat.FluidComposerVoiceLine
import dev.antigravity.fluidengine.aiui.chat.FluidGlassRoundButton
import dev.antigravity.fluidengine.aiui.chat.fluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.rememberFluidListeningGlow
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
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
  var plusMenu by remember { mutableStateOf(false) }
  var pluginPage by remember { mutableStateOf(false) }
  var plusRect by remember { mutableStateOf<Rect?>(null) }
  val chosenPlugin = model.plugins.firstOrNull { it.id == model.plugin }

  // Non si ignora piu' niente: con Aria al lavoro la domanda va in coda (lo decide chi riceve
  // `onSend`), e il campo si svuota solo se e' partita o in coda davvero.
  val sendScope = androidx.compose.runtime.rememberCoroutineScope()
  var preparingSend by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
  var preparation by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  fun submit() {
    val submittedText = composer.text
    val query = submittedText.trim()
    if (query.isEmpty() && state.attachments.isEmpty()) return
    if (preparingSend || model.preparingVoice) return
    preparingSend = true
    preparation = sendScope.launch { try { if (actions.onSend(query) && composer.text == submittedText) composer.sent() } finally { preparingSend = false; preparation = null } }
  }

  // La strada per le impostazioni resta in vista quando serve: senza chiavi (i comandi rapidi
  // funzionano, il resto no) e con Aria spenta.
  val settingsPill = when {
    !state.hasKeys -> "Aggiungi una chiave"
    state.blockedByConsent -> "Aria e' spenta: accendila"
    else -> null
  }
  val hasPills = editing != null || state.attachments.isNotEmpty() || chosenPlugin != null || settingsPill != null
  val hasInput = text.isNotBlank() || state.attachments.isNotEmpty()

  AssistantComposer(
    modifier = Modifier.testTag("aria-composer"),
    inlineField = true,
    value = text,
    onValueChange = {
      composer.text = it
      if (it.isEmpty() && state.attachments.isEmpty()) composer.source = ComposerState.SOURCE_APP
    },
    backdrop = backdrop,
    action = if (preparingSend || model.preparingVoice) FluidComposerAction.Stop else fluidComposerAction(hasInput = hasInput, busy = busy, listening = voiceActive, speaking = model.speaking),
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
      FluidGlassRoundButton(
        icon = Icons.Rounded.Add,
        description = "Allega o scegli",
        backdrop = controlBackdrop,
        modifier = Modifier.size(48.dp).onGloballyPositioned { plusRect = it.boundsInRoot() },
        onClick = { pluginPage = false; plusMenu = true },
      )
    },
    chips = {
      contextForRing(state)?.let { context ->
        // Il pop-up nasce dall'anello e cresce sopra di lui, come il menu del "+" dal suo tasto: e' lo stile dei
        // pop-up dell'engine per tutto cio' che nasce da un controllo.
        ContextRing(context)
      }
    },
    voiceLine = { ChatVoiceLine(partial = feeds.partial, transcribing = transcribing, amplitude = { glow.clock.amplitude }, onTap = actions.onCancelVoice, modifier = Modifier.fillMaxWidth()) },
    glow = glow,
    focusRequester = focus,
    maxLines = 4,
    resampleIntervalMillis = resampleIntervalMillis,
  )

  // Il menu del "+": il tasto *diventa* il menu (presentazione `Expand`: parte dal suo
  // rettangolo, cresce con le molle della Fluid-physics, e ci ritorna quando si sceglie).
  // Due pagine: le azioni, e la scelta del plugin.
  FluidGlassModalPortal(
    visible = plusMenu,
    onDismissRequest = { plusMenu = false; pluginPage = false },
    origin = { plusRect },
    presentation = FluidGlassModalPresentation.Expand,
    paneTitle = if (pluginPage) "Plugin" else "Allega",
  ) {
    val scroll = androidx.compose.runtime.key(pluginPage) { rememberScrollState() }
    Column(Modifier.width(264.dp).verticalScroll(scroll).padding(vertical = 4.dp)) {
      if (!pluginPage) {
        MenuSectionLabel("Allegati")
        MenuRow(Icons.Rounded.PhotoCamera, "Fotocamera") { plusMenu = false; runCatching { AttachmentFiles.newCameraUri(context).also { cameraUri = it } }.getOrNull()?.let { cameraLauncher.launch(it) } }
        MenuRow(Icons.Rounded.Image, "Foto") { plusMenu = false; photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        MenuRow(Icons.Rounded.AttachFile, "File") { plusMenu = false; filePicker.launch(arrayOf("application/pdf", "text/*", "image/*")) }
        MenuDivider()
        MenuSectionLabel("Conversazione")
        if (!state.isNew) MenuRow(Icons.Rounded.Edit, "Nuova conversazione") { plusMenu = false; actions.onNewChat() }
        MenuRow(Icons.Rounded.Extension, "Contesto e plugin", detail = chosenPlugin?.label, trailing = Icons.Rounded.ChevronRight) { pluginPage = true }
        // Always starts a separate temporary conversation; never changes storage of this one.
        MenuRow(Icons.Rounded.VisibilityOff, "Nuova chat temporanea", detail = "Non resta in cronologia o in memoria") { actions.onToggleTemporary(); plusMenu = false }
      } else {
        MenuRow(Icons.Rounded.ArrowBack, "Indietro") { pluginPage = false }
        MenuDivider()
        MenuRow(Icons.Rounded.Close, "Nessun plugin", detail = "Aria sceglie da sola", checked = model.plugin == null) { actions.onPlugin(null); plusMenu = false; pluginPage = false }
        model.plugins.forEach { option ->
          MenuRow(Icons.Rounded.Extension, option.label, detail = option.hint.take(48), checked = option.id == model.plugin) { actions.onPlugin(option.id); plusMenu = false; pluginPage = false }
        }
      }
    }
  }

}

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
