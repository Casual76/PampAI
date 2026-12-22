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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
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
import dev.antigravity.fluidengine.aiui.chat.FluidComposerVoiceLine
import dev.antigravity.fluidengine.aiui.chat.fluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.rememberFluidListeningGlow
import dev.antigravity.fluidengine.editor.FluidEditorSource
import dev.antigravity.fluidengine.editor.FluidImageEditor
import dev.antigravity.fluidengine.editor.FluidImageEditorState
import dev.antigravity.fluidengine.editor.FluidImageEditorStrings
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
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationDialog
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPasteButton
import dev.antigravity.fluidengine.ui.fluid.FluidPasteKind
import dev.antigravity.fluidengine.ui.fluid.FluidPasted
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPasteOffer
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.chat.ComposerActionKind
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.runtime.VoiceEvent
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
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

  /** Una frase uscita dal campo con l'invio, e quello che la accompagnava. */
  class Leaving(val text: String, val source: String, val editing: Edit?)

  /**
   * La frase che sta partendo: il campo è già vuoto, e quello che si scrive intanto è un'altra domanda. Accettata sparisce
   * ([left]), se no torna davanti ([putBack]). Nello stato salvato c'è ancora, come se non fosse uscita.
   */
  var leaving by mutableStateOf<Leaving?>(null)
    private set

  /** Tutto quello che non è ancora stato accettato, con la frase in partenza davanti. */
  val all: String get() = leaving?.text?.ahead(text) ?: text

  /** Cresce quando [startEditing] riscrive il campo: il cursore riparte dalla fine anche se le parole sono le stesse. */
  var rewrites by mutableIntStateOf(0)
    private set

  /** Chiamato prima che [startEditing] riscriva il campo: quello che c'era e veniva da una bolla torna bolla. */
  internal var beforeRewrite: () -> Unit = {}

  /**
   * "Modifica e rinvia": il testo della domanda nel campo, e il composer sa a chi rispondera'. [shared]: porta il testo di
   * un'altra app, e il campo se lo ricorda anche se la modifica si annulla.
   */
  fun startEditing(message: Message, shared: Boolean = false) {
    beforeRewrite()
    rewrites++
    editing = Edit(message.conversationId, message.id)
    text = message.text
    source = if (shared) SOURCE_SHARE else SOURCE_APP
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

  /** Un testo che arriva da fuori si aggiunge a quello gia' scritto, non lo cancella. Con [edit] il campo riprende la modifica. */
  fun fill(value: String, source: String = SOURCE_APP, edit: Edit? = null) {
    if (editing == null) editing = edit
    if (value.isNotBlank()) text = if (text.isBlank()) value else text.trimEnd() + "\n\n" + value
    if (source == SOURCE_SHARE) this.source = SOURCE_SHARE
  }

  /** F12.pampai.6c · Un link incollato col tasto del vassoio: in coda alla bozza, sulla stessa riga. */
  fun appendLink(url: String) {
    text = if (text.isBlank()) url else text.trimEnd() + " " + url
  }

  /** L'invio: prende la frase com'è adesso e svuota il campo. */
  fun leave(): Leaving = Leaving(text, source, editing).also {
    leaving = it
    text = ""
    editing = null
    source = SOURCE_APP
  }

  /** [sentence] e' partita (o e' in coda). Lo spazio che la staccava da quella scritta dopo non serve piu'. */
  fun left(sentence: Leaving) {
    if (leaving !== sentence) return
    leaving = null
    text = text.trimStart()
  }

  /** [sentence] non e' partita: torna davanti a quello scritto intanto, con la sua modifica e la sua provenienza. */
  fun putBack(sentence: Leaving) {
    if (leaving !== sentence) return
    leaving = null
    text = sentence.text.ahead(text)
    editing = sentence.editing ?: editing
    if (sentence.source == SOURCE_SHARE) source = SOURCE_SHARE
  }

  /** La frase in partenza ha un altro posto (una bolla nella sua chat): il campo non la riprende piu'. */
  fun letGo() { leaving = null }

  companion object {
    const val SOURCE_APP = "app"
    const val SOURCE_SHARE = "share"

    val Saver: Saver<ComposerState, Any> = listSaver(
      save = { state ->
        val going = state.leaving
        val edit = going?.editing ?: state.editing
        listOf(state.all, if (going?.source == SOURCE_SHARE) SOURCE_SHARE else state.source, edit?.conversationId?.toString().orEmpty(),
          edit?.messageId?.toString().orEmpty())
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

/** Un testo che torna nel campo, davanti a quello scritto intanto ([later]). */
internal fun String.ahead(later: String): String = when {
  later.isBlank() -> this
  isBlank() -> later
  else -> trimEnd() + "\n\n" + later.trimStart()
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
  /** Il testo di un'altra app che aspetta sopra il campo. */
  val shared: SharedText? = null,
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
 * finita in coda (Aria spenta con le chiavi): allora torna nel campo ([ComposerState.putBack]).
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
  /** Un tocco su «Riassumi», «Traduci» o «Spiega»: manda, e torna falso se non è partita (come [onSend]). */
  val onAsk: suspend (SharedAsk) -> Boolean = { true },
  val onRemoveShared: () -> Unit = {},
)

/** Le sorgenti delle altre app per il «+» (MyCloud Gallery quando espone il contratto, stessa firma). */
internal val DefaultMediaSources: suspend (Context) -> List<FluidMediaSource> = { context -> FluidMediaSources.discover(context) }

/**
 * F12.pampai.6c («ibrido pulito») · Il «+» della chat: lo stato del pannello di `engine-media` che sta al posto della
 * tastiera ([ChatPlusHost], attorno alla schermata) e cio' che il pannello e il [Composer] si passano: le foto che stanno
 * arrivando (P-07, [deliveries]) e la strada per allegare con l'esito ([attach]). Il «+» del composer apre e chiude
 * [panel]; [panelFocus] e' il primo posto del pannello per Tab.
 */
@Stable
internal class ChatPlus internal constructor(
  val panel: FluidAttachmentPanelState,
  private val context: Context,
  private val scope: CoroutineScope,
  private val attachNow: State<suspend (Uri) -> Boolean>,
) {
  private class PendingRemoteLink(val key: String, var cancelled: Boolean = false)

  /** P-07: le foto che stanno arrivando (lettura, riduzione, consegna), con la miniatura che si scioglie. */
  val deliveries = mutableStateListOf<FieldDelivery>()

  /** B2: le foto scelte dalla striscia di Gallery legate al loro allegato reale nel vassoio, in ordine di scelta. */
  private val remoteLinks = mutableStateListOf<Pair<String, PendingAttachment>>()
  private val remotePending = mutableStateListOf<String>()
  private val pendingLink = mutableStateListOf<PendingRemoteLink>()
  private val remoteJobs = mutableMapOf<String, Job>()
  private var knownAttachments: List<PendingAttachment> = emptyList()

  /** Verifica 1 (chat, rilievo 5): Tab dal «+» aperto entra nel pannello invece di saltarlo fino alla fine. */
  val panelFocus = FocusRequester()

  /** Vero quando un [ChatPlusHost] mostra il pannello: senza host [panelFocus] non ha dove andare. */
  internal var hosted by mutableStateOf(false)

  /** Allega [uri]; una foto mostra la sua consegna nel vassoio finche' non arriva l'esito. */
  fun attach(uri: Uri, remoteKey: String? = null, onSettled: (() -> Unit)? = null) {
    if (remoteKey != null && (remoteKey in remotePending || remoteLinks.any { it.first == remoteKey } ||
        pendingLink.any { !it.cancelled && it.key == remoteKey })) return
    val delivery = FieldDelivery(uri, image = isImage(context, uri), remoteKey = remoteKey)
    if (remoteKey != null) remotePending += remoteKey
    if (delivery.image) deliveries += delivery
    val job = scope.launch {
      try {
        val ok = attachNow.value(uri)
        if (remoteKey != null) {
          remotePending.removeAll { it == remoteKey }
          if (ok) pendingLink += PendingRemoteLink(remoteKey)
        }
        delivery.state.finish(ok)
        if (!delivery.image) deliveries -= delivery
      } catch (e: CancellationException) {
        if (remoteKey != null) remotePending.removeAll { it == remoteKey }
        deliveries -= delivery
        throw e
      } catch (_: Exception) {
        if (remoteKey != null) remotePending.removeAll { it == remoteKey }
        delivery.state.finish(false)
        if (!delivery.image) deliveries -= delivery
      } finally {
        if (remoteKey != null && remoteJobs[remoteKey] === delivery.job) remoteJobs.remove(remoteKey)
        onSettled?.invoke()
      }
    }
    delivery.job = job
    if (remoteKey != null) remoteJobs[remoteKey] = job
  }

  /** C4: annulla una consegna in volo toccando la sua X. */
  fun cancelDelivery(delivery: FieldDelivery) {
    delivery.job?.cancel()
    deliveries -= delivery
    delivery.remoteKey?.let { key ->
      remoteJobs.remove(key)
      remotePending.removeAll { it == key }
    }
  }

  /** B2: allinea le spunte della striscia di Gallery agli allegati presenti davvero nel vassoio. */
  fun syncAttachments(attachments: List<PendingAttachment>, onRemoveAttachment: (Int) -> Unit) {
    remoteLinks.removeAll { (_, att) -> attachments.none { it === att } }
    val added = attachments.filter { att ->
      knownAttachments.none { it === att } && remoteLinks.none { it.second === att }
    }
    val toRemove = mutableListOf<Int>()
    added.forEach { att ->
      if (pendingLink.isNotEmpty()) {
        val entry = pendingLink.removeAt(0)
        if (entry.cancelled) {
          val index = attachments.indexOfFirst { it === att }
          if (index >= 0) toRemove += index
        } else {
          remoteLinks += entry.key to att
        }
      }
    }
    knownAttachments = attachments.toList()
    toRemove.sortedDescending().forEach(onRemoveAttachment)
  }

  /** P-06 + B2: il ritaglio sostituisce l'allegato mantenendo la spunta della striscia sulla stessa foto. */
  fun onAttachmentReplaced(old: PendingAttachment, replacement: PendingAttachment) {
    val at = remoteLinks.indexOfFirst { it.second === old }
    if (at >= 0) remoteLinks[at] = remoteLinks[at].first to replacement
    knownAttachments = knownAttachments.map { if (it === old) replacement else it }
  }

  /** B2: le chiavi della striscia di Gallery ancora presenti nel vassoio o in arrivo. */
  fun activeRemoteKeys(attachments: List<PendingAttachment>): List<String> = buildList {
    remoteLinks.forEach { (key, att) -> if (attachments.any { it === att } && key !in this) add(key) }
    remotePending.forEach { key -> if (key !in this) add(key) }
    pendingLink.forEach { entry -> if (!entry.cancelled && entry.key !in this) add(entry.key) }
  }

  /**
   * B2: quanti allegati puo' tenere al piu' la striscia di Gallery senza doppio conteggio: il tetto [MAX_STRIP] meno i soli
   * allegati arrivati fuori dalla striscia (fotocamera, Photo Picker, file, scanner, incolla).
   */
  fun maxStripAttachments(attachments: List<PendingAttachment>): Int {
    val linked = remoteLinks.count { (_, att) -> attachments.any { it === att } }
    val external = (attachments.size - linked).coerceAtLeast(0)
    return (MAX_STRIP - external).coerceAtLeast(0)
  }

  /** B2: togliere una foto dalla striscia annulla la consegna in volo o la toglie davvero dal vassoio. */
  fun removeRemote(key: String, attachments: List<PendingAttachment>, onRemoveAttachment: (Int) -> Unit) {
    remoteJobs.remove(key)?.cancel()
    remotePending.removeAll { it == key }
    deliveries.removeAll { it.remoteKey == key }
    pendingLink.filter { it.key == key }.forEach { it.cancelled = true }
    val linkIndex = remoteLinks.indexOfFirst { it.first == key }
    if (linkIndex >= 0) {
      val (_, linked) = remoteLinks.removeAt(linkIndex)
      val at = attachments.indexOfFirst { it === linked }
      if (at >= 0) onRemoveAttachment(at)
    }
  }

  /** C4 + B2: cambio chat — ferma le consegne in volo e pulisce gli agganci della chat precedente. */
  fun clear() {
    deliveries.toList().forEach { it.job?.cancel() }
    remoteJobs.values.toList().forEach { it.cancel() }
    deliveries.clear()
    remoteJobs.clear()
    remotePending.clear()
    pendingLink.clear()
    remoteLinks.clear()
    knownAttachments = emptyList()
  }
}

/** Il «+» della chat, col pannello chiuso di serie (resta alla rotazione). */
@Composable
internal fun rememberChatPlus(
  actions: ComposerActions,
  panel: FluidAttachmentPanelState = rememberFluidAttachmentPanelState(),
): ChatPlus {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val attach = rememberUpdatedState(actions.attach)
  return remember(panel, context, scope) { ChatPlus(panel, context, scope, attach) }
}

/**
 * F12.pampai.6c («ibrido pulito») · Il posto del pannello del «+» ([PlusPanel]): `FluidAttachmentPanelHost` attorno alla
 * pagina della chat ([content], la `FluidScreen` col [Composer] nel suo `overlay`). Il pannello sta **al posto della
 * tastiera e alla sua altezza**: l'host accorcia la pagina di quanto riserva e ne consuma gli inset in fondo, cosi' il
 * composer (`navigationBarsPadding`, `imePadding`, [ariaBottomClearance]) si posa subito sopra il pannello senza contare
 * due volte la barra di sistema o la tastiera.
 *
 * Qui stanno le fonti (fotocamera col permesso al tocco, Photo Picker, file, scanner, la sorgente di un'altra app cercata la
 * prima volta che si apre) e la pagina del pannello. Il pannello e' della chat aperta: se cambia (una notifica, «Ultima»),
 * si chiude; la chat nuova che riceve il suo id al primo invio e' la stessa chat (F6b1, giro 2, punto 8).
 */
@Composable
internal fun ChatPlusHost(
  plus: ChatPlus,
  state: ChatUiState,
  model: ComposerModel,
  actions: ComposerActions,
  modifier: Modifier = Modifier,
  mediaSources: suspend (Context) -> List<FluidMediaSource> = DefaultMediaSources,
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val panel = plus.panel
  DisposableEffect(plus) {
    plus.hosted = true
    onDispose { plus.hosted = false }
  }
  val chatSwitch = remember { ChatSwitch() }
  val chatKey = chatSwitch.keyFor(state.conversation?.id)
  val firstKey = remember { chatKey }
  LaunchedEffect(chatKey) {
    if (chatKey != firstKey) {
      panel.close()
      plus.clear()
    }
  }
  LaunchedEffect(state.attachments) { plus.syncAttachments(state.attachments, actions.onRemoveAttachment) }
  var page by remember(chatKey) { mutableStateOf(PlusPage.Main) }
  LaunchedEffect(panel.isOpen) { if (!panel.isOpen) page = PlusPage.Main }
  // C1: Indietro chiude il pannello del «+» sulla pagina principale; in PlusPage.Plugins il gestore piu' interno torna a Main.
  FluidBackHandler(enabled = panel.isOpen) { panel.close() }

  val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(3)) { uris -> uris.forEach(plus::attach) }
  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> uris.forEach(plus::attach) }
  // La foto intera, non l'anteprima: il file lo riempie l'app della fotocamera e poi passa dalla via degli allegati, che la
  // rimpicciolisce. Con CAMERA dichiarato (lo scanner) Android chiede il permesso anche per ACTION_IMAGE_CAPTURE.
  var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
  var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
  val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
    val uri = cameraUri
    val path = cameraPath
    cameraUri = null
    cameraPath = null
    if (saved && uri != null) {
      plus.attach(uri, onSettled = { path?.let { File(it).delete() } })
    } else {
      path?.let { File(it).delete() }
    }
  }
  val openCamera: () -> Unit = {
    val capture = runCatching { AttachmentFiles.newCameraCapture(context) }.getOrNull()
    if (capture == null) {
      actions.onNotice(CAMERA_UNAVAILABLE)
    } else {
      cameraUri = capture.uri
      cameraPath = capture.file.absolutePath
      val launched = runCatching { cameraLauncher.launch(capture.uri); true }.getOrDefault(false)
      if (!launched) {
        capture.file.delete()
        cameraUri = null
        cameraPath = null
        actions.onNotice(CAMERA_UNAVAILABLE)
      }
    }
  }
  val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) openCamera() else actions.onNotice(CAMERA_DENIED)
  }
  val scanner = rememberLauncherForActivityResult(FluidScanDocumentContract()) { result -> result?.pdf?.let(plus::attach) }

  // Le sorgenti delle altre app (Gallery): cercate la prima volta che si apre il «+», fuori dal filo principale (C3: mai
  // fissare lista vuota su cancellazione se si richiude il «+» prima del termine).
  var remote by remember { mutableStateOf<List<FluidMediaSource>?>(null) }
  LaunchedEffect(panel.isOpen) {
    if (panel.isOpen && remote == null) {
      remote = try {
        mediaSources(context)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        emptyList()
      }
    }
  }

  FluidAttachmentPanelHost(
    state = panel,
    modifier = modifier.fillMaxSize(),
    panel = {
      PlusPanel(
        page = page,
        model = model,
        isNew = state.isNew,
        attached = plus.activeRemoteKeys(state.attachments),
        maxAttachments = plus.maxStripAttachments(state.attachments),
        remote = remote.orEmpty(),
        firstFocus = plus.panelFocus,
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
        onRemoteMedia = { picked -> plus.attach(picked.uri, remoteKey = picked.item?.key) },
        onRemoveRemote = { key -> plus.removeRemote(key, state.attachments, actions.onRemoveAttachment) },
        onAction = { kind ->
          when (kind) {
            ComposerActionKind.WebSearch -> actions.onWebSearch(!model.webSearch)
            else -> Unit
          }
          panel.close()
        },
        onNewChat = { panel.close(); actions.onNewChat() },
        onTemporary = { panel.close(); actions.onToggleTemporary() },
        onPlugin = { id -> panel.close(); actions.onPlugin(id) },
      )
    },
    content = content,
  )
}

/**
 * Il campo di Aria. Una sola riga a riposo, più le eventuali pillole per allegati, plugin,
 * modifica in corso o configurazione. Il modello si sceglie dalla barra in alto.
 *
 * Il campo e' sempre usabile. Senza chiavi rispondono i comandi rapidi ("timer di 10 minuti"), che
 * girano sul telefono; il resto finisce nella risposta "nessuna chiave", con la pillola che porta
 * alle impostazioni. Mentre Aria lavora si scrive e si manda lo stesso: la domanda va in coda e
 * parte quando ha finito (accanto all'invio resta lo stop).
 *
 * F12.pampai.6c («ibrido pulito») · Il «+» (il suo tasto di vetro, fuori dalla capsula) apre e chiude il pannello di
 * `engine-media` al posto della tastiera ([plus], ospitato da [ChatPlusHost] attorno alla pagina). Nel vassoio sopra il
 * campo: «Aggiungi una chiave» o «Aria è spenta» (G6), «Modifico il messaggio», la pillola «Cerca sul web» (C7), il
 * suggerimento della prima volta, il plugin, il tasto incolla (`FluidPasteButton`, solo con un'immagine o un link negli
 * appunti) e gli allegati con l'anteprima: una foto si ritaglia toccandola (P-06), e mentre arriva mostra la consegna
 * animata (P-07). L'anello del contesto sta nella capsula subito prima di Invio o del microfono.
 *
 * @param resampleIntervalMillis ogni quanto, al massimo, la capsula rifa' la propria cattura; zero
 *   e' "quando serve". Sopra un fondale animato lo alza chi anima il fondale.
 * @param plus il «+» della chat; di serie uno suo, senza pannello da mostrare (le prove del solo composer).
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
  plus: ChatPlus = rememberChatPlus(actions),
) {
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
  // Il pannello del contesto e' della chat aperta: se cambia (una notifica, «Ultima»), si chiude (il pannello del «+» lo
  // chiude il suo host). F6b1, giro 2, punto 8: la chat nuova che riceve il suo id al primo invio e' la stessa chat.
  val chatSwitch = remember { ChatSwitch() }
  val chatKey = chatSwitch.keyFor(state.conversation?.id)
  val panel = plus.panel
  var composerRect by remember { mutableStateOf<Rect?>(null) }
  // F6b1, giro 2, punto 3 (D-B, catture 56 e 57): in orizzontale con la tastiera il campo cresceva sotto la barra in alto.
  // Le righe si contano dal fondo del composer (che sta sopra la tastiera e non dipende dalle righe); il resto della bozza
  // scorre dentro il campo. F6b1, giro 3, punti 1 e 2: il riferimento e' il fondo del velo della barra. Il composer sta
  // nell'overlay, che si disegna sotto il velo, e sotto il velo il testo non si legge. Le pillole sopra il campo contano:
  // se non c'e' posto, il campo perde righe e le pillole restano.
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
  // Giro 3, punto 5 (verifica 3, rilievo 6) · Un pannello alla volta: l'anello che apre il contesto chiude il pannello del «+».
  val openRing: (open: () -> Unit) -> Unit = remember(openWithRoom, panel) { { open -> panel.close(); openWithRoom(open) } }
  val chosenPlugin = model.plugins.firstOrNull { it.id == model.plugin }

  // C7 · Il suggerimento della prima volta: una pillola discreta che presenta «Cosa vuoi fare» nel «+». Si segna come visto
  // appena compare, e resta finche' non si apre il «+», non lo si toglie o non parte una domanda.
  // Aspetta il suo turno: non si impila sopra «Aggiungi una chiave» o «Aria e' spenta», e in orizzontale sul telefono non c'e'
  // posto (toccava i suggerimenti). Finche' non si vede non si segna come visto.
  // Con un testo di un'altra app sopra il campo ci sono già i suoi tasti: aspetta anche allora.
  val shared = model.shared
  val hintFits = state.hasKeys && !state.blockedByConsent && shared == null && LocalConfiguration.current.screenHeightDp >= HINT_MIN_HEIGHT_DP
  var hintArmed by rememberSaveable { mutableStateOf(false) }
  var hintVisible by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(model.actionsHintSeen, hintFits) {
    if (!hintFits) {
      if (hintVisible) { hintVisible = false; hintArmed = true }
    } else if (hintArmed) {
      hintArmed = false
      hintVisible = true
    } else if (!model.actionsHintSeen) {
      hintVisible = true
      actions.onActionsHintShown()
    }
  }
  // Usato il «+» o partita una domanda, non torna piu': nemmeno se era in attesa di riavere il posto (telefono girato).
  fun hintDone() { hintVisible = false; hintArmed = false }
  LaunchedEffect(panel.isOpen) { if (panel.isOpen) hintDone() }

  // P-06: la foto allegata che si sta ritagliando (la sua posizione nel vassoio, salvata alla rotazione).
  var cropping by rememberSaveable { mutableStateOf<Int?>(null) }

  // Non si ignora piu' niente: con Aria al lavoro la domanda va in coda (lo decide chi riceve
  // `onSend`). Il campo si svuota subito; se non e' partita ne' in coda, la frase torna davanti.
  val sendScope = rememberCoroutineScope()
  var preparingSend by remember { mutableStateOf(false) }
  var preparation by remember { mutableStateOf<Job?>(null) }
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
  fun deliver(send: suspend () -> Boolean) {
    if (preparingSend || model.preparingVoice) return
    preparingSend = true
    val liveAtSend = state.live
    // La domanda parte: il pannello del «+» e il suggerimento hanno finito.
    panel.close()
    hintDone()
    val sentence = composer.leave()
    // Parte adesso, con quello che c'e' adesso: allegati e citazione li prende chi riceve `onSend`, nello stesso passo.
    val job = sendScope.launch(start = CoroutineStart.UNDISPATCHED) {
      try {
        if (send()) {
          composer.left(sentence)
          sentLive = liveAtSend
          sentHold = true
        }
      } finally {
        composer.putBack(sentence)
        preparingSend = false
        preparation = null
      }
    }
    if (job.isActive) preparation = job
  }
  fun submit() {
    val query = composer.text.trim()
    if (query.isEmpty() && state.attachments.isEmpty() && shared == null) return
    deliver { actions.onSend(query) }
  }

  // La strada per le impostazioni resta in vista quando serve: senza chiavi (i comandi rapidi
  // funzionano, il resto no) e con Aria spenta.
  val settingsPill = when {
    !state.hasKeys -> "Aggiungi una chiave"
    state.blockedByConsent -> "Aria è spenta: accendila"
    else -> null
  }
  // FluidPasteButton: si offre solo se negli appunti c'e' un'immagine o un link (senza leggerli prima del tocco).
  val pasteImage = rememberFluidPasteOffer(FluidPasteKind.Image)
  val pasteLink = rememberFluidPasteOffer(FluidPasteKind.Link)
  // Una proposta alla volta: con un testo di un'altra app in attesa, i tasti incolla aspettano.
  val offerImage = pasteImage.available && shared == null
  val offerLink = pasteLink.available && shared == null
  val hasPills = editing != null || state.attachments.isNotEmpty() || plus.deliveries.isNotEmpty() || chosenPlugin != null ||
    settingsPill != null || model.webSearch || hintVisible || offerImage || offerLink || shared != null
  val hasInput = text.isNotBlank() || state.attachments.isNotEmpty() || shared != null
  // I tre tasti sul testo in attesa: solo in una chat nuova, col campo vuoto, e se Aria può rispondere (se no c'è [settingsPill]).
  val asks = state.isNew && text.isBlank() && editing == null && settingsPill == null && !voiceActive && !preparingSend && !model.preparingVoice
  // Con poco posto (la tastiera, il telefono in orizzontale) la scheda finirebbe sotto la barra in alto: si accorcia. Il
  // fondo del campo non dipende dalla scheda, quindi la misura non rincorre se stessa.
  val sharedSize by remember(density, veilBottom) {
    derivedStateOf {
      composerRect?.let { with(density) { SharedTextSize.of(it.bottom.toDp().value - veilBottom.value, fontScale) } } ?: SharedTextSize.Full
    }
  }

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
      settingsPill?.let { FluidComposerPill(if (state.hasKeys) Icons.Rounded.PowerSettingsNew else Icons.Rounded.Key, it, accent = true, removable = false, trailingLink = Icons.Rounded.ChevronRight, onClick = actions.onOpenSettings) }
      shared?.let { SharedTextCard(it, asks, sharedSize, onAsk = { ask -> deliver { actions.onAsk(ask) } }, onRemove = actions.onRemoveShared) }
      if (editing != null) FluidComposerPill(Icons.Rounded.Edit, "Modifico il messaggio", accent = true, onClick = { composer.cancelEditing(state.messages) })
      // C7 · «Cerca sul web»: accentata, la X la toglie; parte con la domanda (anche in coda) e poi si spegne.
      if (model.webSearch) FluidComposerPill(Icons.Rounded.TravelExplore, ComposerActionKind.WebSearch.pillLabel, accent = true,
        removeDescription = "Togli «${ComposerActionKind.WebSearch.pillLabel}»", onClick = { actions.onWebSearch(false) },
        modifier = Modifier.testTag(WEB_PILL_TAG))
      if (hintVisible) FluidComposerPill(Icons.Rounded.Lightbulb, ACTIONS_HINT,
        removeDescription = "Togli il suggerimento", onClick = { hintVisible = false }, modifier = Modifier.testTag(ACTIONS_HINT_TAG))
      chosenPlugin?.let { FluidComposerPill(Icons.Rounded.Extension, it.label, accent = true, onClick = { actions.onPlugin(null) }) }
      if (offerImage) FluidPasteButton(FluidPasteKind.Image, onPaste = { pasted ->
        if (pasted is FluidPasted.Image) plus.attach(pasted.uri)
      }, label = "Incolla l'immagine", modifier = Modifier.testTag(PASTE_IMAGE_TAG))
      if (offerLink) FluidPasteButton(FluidPasteKind.Link, onPaste = { pasted ->
        if (pasted is FluidPasted.Link) composer.appendLink(pasted.url)
      }, label = "Incolla il link", modifier = Modifier.testTag(PASTE_LINK_TAG))
      plus.deliveries.forEach { delivery ->
        key(delivery) {
          DeliveryTile(delivery, onCancel = { plus.cancelDelivery(delivery) }) { plus.deliveries -= delivery }
        }
      }
      state.attachments.forEachIndexed { index, attachment ->
        AttachmentTile(attachment, onRemove = { actions.onRemoveAttachment(index) },
          onOpen = if (attachment.kind == AttachmentKind.IMAGE) ({ cropping = index }) else null)
      }
    }),
    leading = { controlBackdrop ->
      val reduced = LocalFluidMotionPolicy.current.reducedMotion
      val open = panel.isOpen
      val angle = animateFloatAsState(
        if (open) 45f else 0f, animationSpec = if (reduced) snap() else FluidMotion.snappy(),
        label = "Allegati",
      )
      // A pannello aperto il «+» ruota e diventa la chiusura: anche TalkBack lo deve dire.
      val plusLabel = if (open) PLUS_CLOSE_LABEL else PLUS_LABEL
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
          modifier = Modifier.testTag(PLUS_TAG)
            // Verifica 1 (chat, rilievo 5): Tab dal «+» aperto entra nel pannello (che sta dopo tutta la pagina). Il fuoco va
            // al primo posto del pannello come un ingresso (`FocusDirection.Enter`), non come «avanti» dentro un gruppo.
            .onPreviewKeyEvent { event ->
              val tab = event.type == KeyEventType.KeyDown && event.key == Key.Tab && !event.isShiftPressed
              if (tab && panel.isOpen && plus.hosted) plus.panelFocus.requestFocus(androidx.compose.ui.focus.FocusDirection.Enter) else false
            }
            .semantics { contentDescription = plusLabel },
          onClick = {
            if (!panel.isOpen) hintVisible = false
            panel.toggle()
          },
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
        ContextRing(context, composer = { composerRect }, resetKey = chatKey, openWithRoom = openRing)
      }
    },
    voiceLine = { ChatVoiceLine(partial = feeds.partial, transcribing = transcribing, amplitude = { glow.clock.amplitude }, onTap = actions.onCancelVoice, modifier = Modifier.fillMaxWidth()) },
    glow = glow,
    focusRequester = focus,
    maxLines = fieldLines,
    resampleIntervalMillis = resampleIntervalMillis,
    onPillsHeight = { pillsHeight = it },
    current = { composer.text },
    rewrites = composer.rewrites,
  )

  cropping?.let { index ->
    val attachment = state.attachments.getOrNull(index)
    if (attachment == null || attachment.kind != AttachmentKind.IMAGE) {
      cropping = null
    } else {
      CropDialog(attachment, onNotice = actions.onNotice, onDismiss = { cropping = null }) { cropped ->
        cropping = null
        if (state.attachments.getOrNull(index) === attachment) {
          plus.onAttachmentReplaced(attachment, cropped)
          actions.onReplaceAttachment(index, cropped)
        }
      }
    }
  }
}

/** C7 · La frase del suggerimento della prima volta, e il suo tag. */
internal const val ACTIONS_HINT = "Novità: nel + trovi «Cosa vuoi fare»"
/** Sotto questa altezza (un telefono in orizzontale) il suggerimento della prima volta aspetta. */
internal const val HINT_MIN_HEIGHT_DP = 480
internal const val ACTIONS_HINT_TAG = "aria-actions-hint"

/** Una foto che sta arrivando nel vassoio (P-07): un tentativo, col suo stato. */
@Stable
internal class FieldDelivery(val uri: Uri, val image: Boolean, val remoteKey: String? = null) {
  val state = FluidDeliveryThumbnailState()
  internal var job: Job? = null
}

private fun isImage(context: Context, uri: Uri): Boolean =
  runCatching { context.contentResolver.getType(uri) }.getOrNull()?.startsWith("image/")
    ?: (uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic"))

/** P-07 · La foto che arriva: la sua miniatura e, sopra, la consegna dell'engine (ferma con «Riduci movimento»). */
@Composable
internal fun DeliveryTile(delivery: FieldDelivery, onCancel: () -> Unit = {}, onFinished: () -> Unit) {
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
    label = "Foto in arrivo", onRemove = onCancel, removeDescription = "Annulla foto in arrivo",
    style = FluidComposerAttachmentStyle.Photo,
    modifier = Modifier.testTag(DELIVERY_TAG),
  ) {
    photo?.let { androidx.compose.foundation.Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    FluidDeliveryThumbnailEffect(delivery.state, photo, MaterialTheme.colorScheme.surfaceContainerHigh, onFinished = onFinished)
  }
}

/**
 * Un allegato nel vassoio: la foto con la sua anteprima (toccata si ritaglia, P-06), il documento col nome. Una foto che non si
 * legge sta come un documento: l'icona e il nome, e non si tocca, perche' non c'e' niente da ritagliare.
 */
@Composable
internal fun AttachmentTile(attachment: PendingAttachment, onRemove: () -> Unit, onOpen: (() -> Unit)?) {
  val photo = rememberAttachmentPhoto(attachment)
  if (photo?.readable == true) {
    FluidComposerAttachment(
      label = attachment.name, onRemove = onRemove, style = FluidComposerAttachmentStyle.Photo,
      removeDescription = "Togli ${attachment.name}",
      onOpen = onOpen, aspectRatio = photo.ratio,
      modifier = Modifier.testTag(ATTACHMENT_TAG),
    ) {
      photo.image?.let { androidx.compose.foundation.Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
  } else {
    FluidComposerAttachment(
      label = attachment.name, onRemove = onRemove, style = FluidComposerAttachmentStyle.File,
      removeDescription = "Togli ${attachment.name}",
      modifier = Modifier.testTag(ATTACHMENT_TAG),
    ) {
      Icon(if (photo == null) Icons.Rounded.Description else Icons.Rounded.BrokenImage, contentDescription = null, modifier = Modifier.align(Alignment.Center))
    }
  }
}

/**
 * P-06 · Il solo ritaglio di una foto allegata: l'editor dell'engine con lo stato `rememberFluidImageCropperState`, a tutto
 * schermo. «Fine» salva il ritaglio in un file nuovo della cache ([exportCrop]) e pulisce i file temporanei: l'originale
 * non si tocca, e l'allegato nel vassoio diventa il ritaglio.
 *
 * B1: il `Dialog` e' una finestra separata sopra l'Activity, quindi ospita il proprio `FluidGlassModalHost` (fornendo
 * `LocalFluidGlassModalHostState`) per non nascondere la conferma «Annullare le modifiche?» dietro il dialogo.
 */
@Composable
internal fun CropDialog(
  attachment: PendingAttachment,
  onNotice: (String) -> Unit = {},
  io: CoroutineDispatcher = Dispatchers.IO,
  onDismiss: () -> Unit,
  onCropped: (PendingAttachment) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var source by remember(attachment) { mutableStateOf<File?>(null) }
  // La foto temporanea ha un solo padrone: chi la crea la cancella, quando il ritaglio si chiude o si annulla a metà scrittura.
  // Un secondo effetto che la leggeva da [source] poteva prenderla prima dell'editor e cancellargliela sotto.
  LaunchedEffect(attachment) {
    var created: File? = null
    try {
      withContext(io) { created = AttachmentFiles.cropSource(context, attachment.bytes) }
      source = created
      if (created != null) awaitCancellation()
      onNotice(CROP_OPEN_FAILED)
      onDismiss()
    } finally {
      created?.delete()
    }
  }
  val readySource = source ?: return
  var cropperRef by remember(readySource) { mutableStateOf<FluidImageEditorState?>(null) }
  var backConfirm by remember(readySource) { mutableStateOf(false) }
  var exporting by remember(readySource) { mutableStateOf(false) }
  val localModal = rememberFluidGlassModalHostState()
  val strings = FluidImageEditorStrings.of(fluidLanguage())
  Dialog(
    onDismissRequest = {
      if (exporting) return@Dialog
      if (backConfirm) {
        backConfirm = false
        return@Dialog
      }
      if (localModal.isPresenting) return@Dialog
      val current = cropperRef
      when {
        current != null && current.aspectPanel -> current.aspectPanel = false
        current != null && current.hasChanges -> backConfirm = true
        else -> onDismiss()
      }
    },
    properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    val localBackdrop = rememberGlassBackdrop()
    val cropper = rememberFluidImageCropperState(FluidEditorSource.uri(Uri.fromFile(readySource)))
    SideEffect { cropperRef = cropper }
    CompositionLocalProvider(LocalFluidGlassModalHostState provides localModal) {
      Box(Modifier.fillMaxSize().testTag(CROP_TAG)) {
        Box(Modifier.fillMaxSize().fluidGlassModalObscured().glassBackdropSource(localBackdrop)) {
          FluidImageEditor(
            state = cropper,
            strings = strings,
            onCancel = { if (!exporting) onDismiss() },
            onDone = {
              if (exporting) return@FluidImageEditor
              exporting = true
              scope.launch {
                val cropped = try {
                  exportCrop(cropper, attachment, AttachmentFiles.newCropFile(context))
                } catch (e: CancellationException) {
                  throw e
                } catch (_: Exception) {
                  null
                } finally {
                  exporting = false
                }
                if (cropped != null) onCropped(cropped) else onNotice(CROP_EXPORT_FAILED)
              }
            },
          )
        }
        FluidConfirmationDialog(
          visible = backConfirm,
          onDismissRequest = { backConfirm = false },
          title = strings.discardTitle,
          actions = listOf(FluidAlertAction(strings.discard, onDismiss, FluidAlertAction.Emphasis.Destructive)),
          cancelLabel = strings.keepEditing,
        )
        FluidGlassModalHost(localModal, localBackdrop)
      }
    }
  }
}

/**
 * P-06 · Il ritaglio di [attachment] fatto in [cropper], salvato in [target] (un file nuovo: l'originale e i suoi byte
 * restano come sono), riletto come allegato pronto con lo stesso nome e ripulito subito dalla cache (C5).
 */
internal suspend fun exportCrop(cropper: FluidImageEditorState, attachment: PendingAttachment, target: File): PendingAttachment = try {
  cropper.export(target, keepLocation = false)
  val bytes = withContext(Dispatchers.IO) { target.readBytes() }
  PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", attachment.name, bytes)
} finally {
  target.delete()
}

/** Le righe che il campo prende comunque, se stanno sotto il velo. */
internal const val COMPOSER_MAX_LINES = 4

/** Le righe del campo al più, quando c'è posto. Oltre, il testo scorre dentro. */
internal const val COMPOSER_ROOMY_LINES = 10

/** F12.pampai.6b2 (D-H) · Per quanto, al piu', dopo un invio partito il tasto resta Stop aspettando Aria al lavoro. */
internal const val SENT_HOLD_MS = 1_000L

/** I margini sopra e sotto il testo del campo (`FluidComposerField`: 12 dp per parte). */
internal val FIELD_VERTICAL_PADDING = 24.dp

/**
 * Giro 2, punto 3 · Sopra il campo, con la tastiera aperta, meno di questo spazio libero (dalla barra in alto al composer):
 * il pannello del contesto chiude prima la tastiera e si apre quando e' scesa. Sotto i 240 dp diventava una striscia da
 * scorrere (cattura 57). In verticale su un telefono normale con la tastiera ce ne sono piu' di 400, e il pannello si apre
 * subito come prima. (Il pannello del «+» prende il posto della tastiera: `FluidAttachmentPanelHost`.)
 */
internal val PANEL_ROOM_WITH_KEYBOARD = 240.dp

/** Quanto aspettare, al massimo, che la tastiera scenda prima di aprire comunque il pannello. */
internal const val KEYBOARD_HIDE_TIMEOUT_MS = 600L

/**
 * Giro 2, punto 3, e giro 3, punti 1 e 2 · Quante righe del campo stanno, con le pillole sopra, tutte sotto il velo della
 * barra in alto ([veilBottom], `FluidScreenDefaults.topOverlayInset`), fra 1 e [COMPOSER_MAX_LINES]; di più, fino a
 * [COMPOSER_ROOMY_LINES], solo finché metà dello spazio sotto il velo resta alla conversazione. Il composer cresce
 * verso l'alto dal suo fondo ([composerBottom]): il campo alto [fieldPadding] piu' [line] per riga, e sopra le pillole,
 * alte [pills] col loro margine (zero senza pillole). Senza posto si scende fino a una riga: il resto della bozza scorre
 * dentro il campo, le pillole non si toccano. Senza misura, le righe di sempre.
 */
internal fun fieldLinesBelowVeil(composerBottom: Float?, veilBottom: Float, pills: Float, fieldPadding: Float, line: Float): Int {
  if (composerBottom == null || line <= 0f) return COMPOSER_MAX_LINES
  fun lines(room: Float) = kotlin.math.floor((room - pills - fieldPadding) / line).toInt()
  val room = composerBottom - veilBottom
  return maxOf(lines(room).coerceIn(1, COMPOSER_MAX_LINES), lines(room / 2).coerceAtMost(COMPOSER_ROOMY_LINES))
}

/**
 * Giro 2, punto 3 · Apre un pannello del composer con lo spazio vero, come Messaggi su iPhone: con la tastiera aperta e
 * meno di [PANEL_ROOM_WITH_KEYBOARD] fra la barra in alto e il composer, prima chiude la tastiera e poi apre (al piu' dopo
 * [KEYBOARD_HIDE_TIMEOUT_MS]); altrimenti apre subito.
 *
 * Giro 3, punto 5 (verifica 3, rilievo 6) · Una sola apertura alla volta: un tocco nuovo prende il posto dell'attesa di
 * prima, e si apre solo il pannello toccato per ultimo.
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

/** L'etichetta del «+» chiuso e quella dello stesso tasto a pannello aperto. */
internal const val PLUS_LABEL = "Allega o scegli"
internal const val PLUS_CLOSE_LABEL = "Chiudi il menu Allega o scegli"
/** Il segno del «+», disegnato sopra il vetro del tasto (giro 2, punto 4). */
internal const val PLUS_SIGN_TAG = "aria-plus-sign"
/** Il tasto di vetro del «+», per le prove. */
internal const val PLUS_TAG = "aria-plus"

/** Il colore del segno del «+» (giro 3, punto 4): l'inchiostro che il vetro del tasto da' al suo contenuto. Lo leggono le prove. */
internal val PlusSignInk = androidx.compose.ui.semantics.SemanticsPropertyKey<Color>("PlusSignInk")
private var androidx.compose.ui.semantics.SemanticsPropertyReceiver.plusSignInk by PlusSignInk

/** La pillola «Cerca sul web» nel vassoio del composer (C7). */
internal const val WEB_PILL_TAG = "aria-web-pill"

/** I tasti incolla del vassoio. */
internal const val PASTE_IMAGE_TAG = "aria-paste-image"
internal const val PASTE_LINK_TAG = "aria-paste-link"

/** Un allegato nel vassoio, e una foto che sta arrivando (P-07). */
internal const val ATTACHMENT_TAG = "aria-attachment"
internal const val DELIVERY_TAG = "aria-delivery"

/** L'editor del solo ritaglio (P-06). */
internal const val CROP_TAG = "aria-crop"

/** Il permesso della fotocamera negato o fotocamera assente. */
internal const val CAMERA_DENIED = "Per scattare una foto consenti la fotocamera nelle impostazioni di Android."
internal const val CAMERA_UNAVAILABLE = "Nessuna fotocamera disponibile su questo dispositivo."
internal const val CROP_OPEN_FAILED = "Impossibile aprire la foto da ritagliare."
internal const val CROP_EXPORT_FAILED = "Impossibile salvare il ritaglio."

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
