package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import androidx.compose.material3.Text
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import dev.antigravity.fluidengine.aiui.chat.*
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.imelink.FluidImeLink
import dev.antigravity.fluidengine.imelink.FluidImeLinkHost
import dev.antigravity.fluidengine.ui.fluid.*

/** Shared app/session layout using Fluid fields, glass and actions.
 * Chat puts context inside the field. The system overlay retains its model row.
 * Keep permissions and action selection identical to the engine composer contract.
 */
@Composable
internal fun AssistantComposer(
  value: String,
  onValueChange: (String) -> Unit,
  backdrop: GlassBackdropState,
  action: FluidComposerAction,
  onSend: () -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String = FluidChatStrings().composerPlaceholder,
  strings: FluidChatStrings = FluidChatStrings(),
  onStop: () -> Unit = {},
  onVoice: () -> Unit = {},
  /** PA-04: la richiesta del permesso del microfono ha avuto un «no». */
  onMicDenied: () -> Unit = {},
  onStopListening: () -> Unit = {},
  onMute: () -> Unit = {},
  pills: (@Composable () -> Unit)? = null,
  leading: (@Composable RowScope.(controlBackdrop: GlassBackdropState) -> Unit)? = null,
  chips: (@Composable RowScope.() -> Unit)? = null,
  voiceLine: (@Composable () -> Unit)? = null,
  glow: FluidListeningGlow? = null,
  focusRequester: FocusRequester? = null,
  maxLines: Int = 4,
  requestMicPermission: Boolean = true,
  onBoundsChange: ((Rect) -> Unit)? = null,
  resampleIntervalMillis: Long = 0L,
  shape: Shape = ComposerShape,
  voiceActive: Boolean = action == FluidComposerAction.StopListening,
  preparing: Boolean = false,
  inlineField: Boolean = false,
  /** Falso: [FluidComposerAction.Send] si vede ma e' spento. Per i campi senza microfono, dove col campo vuoto resta Invio. */
  sendEnabled: Boolean = true,
  /**
   * F6b1, giro 3, punto 2 · L'altezza delle pillole sopra il campo, col loro margine, in pixel; zero quando non ci sono. La
   * chat la toglie dallo spazio sotto il velo della barra, prima di contare le righe del campo.
   */
  onPillsHeight: ((Int) -> Unit)? = null,
  /**
   * F12.pampai.8a · Il collegamento del campo con la Fluid Keyboard («modo Aria», P-80): il campo dichiara aspetto e
   * dettatura in sincronia (`dev.pampa.voice=1`) e riceve i comandi della tastiera. Null (la chat) lascia il campo com'era.
   */
  imeLink: FluidImeLink? = null,
  /**
   * F12.pampai.8a · P-78 · Il fascio della dettatura sul campo ([dev.antigravity.fluidengine.aiui.voice.rememberFluidDictationGlowHalo]),
   * disegnato **dentro** la capsula: la luce del campo non esce mai nella fascia della barra della tastiera. Col movimento
   * ridotto il fascio sta fermo (lo fa l'alone stesso).
   */
  dictationHalo: FluidComposerHalo? = null,
  /** Cambia quando il testo arriva da fuori ed è uguale a quello che c'era: si riparte dalla fine lo stesso. */
  rewrites: Int = 0,
) {
  val context = LocalContext.current
  // Il materiale della capsula, pubblicato per i tasti che ci stanno sopra: una lente appoggiata su
  // vetro smerigliato mostra la smerigliatura, non la pagina sotto.
  val composerGlass = rememberGlassBackdrop()
  val controlBackdrop = rememberCombinedGlassBackdrop(backdrop, composerGlass)
  // System-session Compose hosts have no ActivityResultRegistryOwner. Only app hosts request here.
  val micLauncher = if (requestMicPermission) {
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) onVoice() else onMicDenied() }
  } else null
  val inputFocus = focusRequester ?: remember { FocusRequester() }
  val focused = remember { mutableStateOf(false) }
  val inputModifier = Modifier.fillMaxWidth().focusRequester(inputFocus)
    .then(if (inlineField) Modifier.onFocusChanged { focused.value = it.isFocused } else Modifier)
  val requestVoice: () -> Unit = {
    if (!requestMicPermission || Microphone.granted(context)) onVoice()
    else micLauncher?.launch(Manifest.permission.RECORD_AUDIO)
  }

  // Partendo con la freccia la parola in composizione si conferma: la tastiera ne comincia una nuova, e non corregge quella inviata.
  val confirmWord = remember { arrayOf({}) }
  val sendWithArrow = { confirmWord[0](); onSend() }

  // Barra di sistema e chat hanno gli stessi comandi e permessi, con impaginazioni diverse.
  val input: @Composable () -> Unit = {
    if (voiceActive && voiceLine != null) voiceLine()
    else if (imeLink != null) FluidImeLinkHost(imeLink) {
      ComposerField(value, onValueChange, placeholder, onSend, maxLines, inputModifier.testTag(LINKED_FIELD_TAG), imeLink.keyboardOptions(LineKeyboard), confirmWord, rewrites)
    }
    else ComposerField(value, onValueChange, placeholder, onSend, maxLines, inputModifier, LineKeyboard, confirmWord, rewrites)
  }
  val controls: @Composable RowScope.(GlassBackdropState) -> Unit = { buttons ->
    when (action) {
      FluidComposerAction.StopListening -> FluidGlassRoundButton(Icons.Rounded.Stop, strings.voiceStop, buttons, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error, onClick = onStopListening)
      FluidComposerAction.StopAndQueue -> {
        FluidGlassRoundButton(Icons.Rounded.Stop, strings.stop, buttons, modifier = Modifier.size(48.dp), onClick = onStop)
        Spacer(Modifier.width(8.dp))
        FluidGlassRoundButton(Icons.Rounded.ArrowUpward, strings.sendQueued, buttons, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary, onClick = sendWithArrow)
      }
      FluidComposerAction.Stop -> FluidGlassRoundButton(Icons.Rounded.Stop, strings.stop, buttons, modifier = Modifier.size(48.dp), onClick = onStop)
      FluidComposerAction.Mute -> FluidGlassRoundButton(Icons.AutoMirrored.Rounded.VolumeOff, strings.mute, buttons, modifier = Modifier.size(48.dp), onClick = onMute)
      FluidComposerAction.Voice -> FluidGlassRoundButton(
        Icons.Rounded.Mic,
        strings.voiceStart,
        buttons,
        modifier = Modifier.size(48.dp),
        onClick = requestVoice,
      )
      FluidComposerAction.Send -> FluidGlassRoundButton(Icons.Rounded.ArrowUpward, strings.send, buttons, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary, onClick = sendWithArrow)
    }
  }
  val ready = action == FluidComposerAction.Send && sendEnabled || action == FluidComposerAction.StopAndQueue
  val accent = MaterialTheme.colorScheme.primary
  val tintAmount = animateFloatAsState(
    if (inlineField && ready) .16f else 0f,
    animationSpec = if (LocalFluidMotionPolicy.current.reducedMotion) snap() else FluidMotion.crossFade(),
    label = "Bozza inviabile",
  )
  val surface = Modifier
    .onGloballyPositioned { onBoundsChange?.invoke(it.boundsInRoot()) }
    .glassSurface(
      state = backdrop, tint = GlassDefaults.floatingTint(), shape = shape, role = GlassRole.Floating,
      exports = composerGlass, resampleIntervalMillis = resampleIntervalMillis,
    )
    .then(if (inlineField) Modifier.drawWithCache {
      val rim = shape.createOutline(size, layoutDirection, this)
      onDrawBehind {
        val amount = tintAmount.value
        if (amount > 0f) drawOutline(rim, accent, alpha = amount)
      }
    } else Modifier)
  val listening = when {
    dictationHalo != null -> Modifier.dictationHaloInside(dictationHalo, shape)
    glow != null && !LocalFluidMotionPolicy.current.reducedMotion -> Modifier.fluidListeningGlow(glow, shape)
    else -> Modifier
  }

  Column(modifier) {
    if (preparing || pills != null) {
      if (onPillsHeight != null) DisposableEffect(Unit) { onDispose { onPillsHeight(0) } }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        // La misura prima del margine: comprende gli 8 dp fra le pillole e il campo.
        modifier = Modifier
          .then(if (onPillsHeight != null) Modifier.onSizeChanged { onPillsHeight(it.height) } else Modifier)
          .padding(bottom = 8.dp, start = 4.dp),
      ) {
        if (preparing) Text("Preparo la richiesta…", style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        pills?.invoke()
      }
    }
    if (inlineField) {
      // Finché P-70 non è disponibile. Rimane un solo campo anche mentre si apre la tastiera.
      ChatInputRow(
        surface = listening.then(surface), focused = focused.value,
        action = action, ready = ready, enabled = action != FluidComposerAction.Send || sendEnabled,
        backdrop = backdrop, controlBackdrop = controlBackdrop,
        leading = leading, chips = chips, input = input,
        strings = strings, onStop = onStop, onAction = when (action) {
          FluidComposerAction.StopListening -> onStopListening
          FluidComposerAction.Stop -> onStop
          FluidComposerAction.Mute -> onMute
          FluidComposerAction.Voice -> requestVoice
          FluidComposerAction.StopAndQueue, FluidComposerAction.Send -> sendWithArrow
        },
      )
    } else {
      Box(listening) {
        Column(Modifier.fillMaxWidth().then(surface).padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)) {
          input()
          Spacer(Modifier.height(6.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            leading?.invoke(this, controlBackdrop)
            if (leading != null) Spacer(Modifier.width(8.dp))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { chips?.invoke(this) }
            controls(controlBackdrop)
          }
        }
      }
    }
  }
}

/**
 * Il vetro avanza dietro al microfono. I 48 dp del tasto restano sempre nello stesso posto,
 * anche se durante il movimento arriva il primo carattere o la persona comincia a dettare.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatInputRow(
  surface: Modifier,
  focused: Boolean,
  action: FluidComposerAction,
  ready: Boolean,
  enabled: Boolean,
  backdrop: GlassBackdropState,
  controlBackdrop: GlassBackdropState,
  leading: (@Composable RowScope.(GlassBackdropState) -> Unit)?,
  chips: (@Composable RowScope.() -> Unit)?,
  input: @Composable () -> Unit,
  strings: FluidChatStrings,
  onStop: () -> Unit,
  onAction: () -> Unit,
) {
  val mic = action == FluidComposerAction.Voice
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val finalTap = rememberFinalActionTap(action, onAction)
  val keyboard = WindowInsets.isImeVisible
  var dismissed by remember { mutableStateOf(false) }
  var hadKeyboard by remember { mutableStateOf(false) }
  LaunchedEffect(focused, keyboard) {
    if (!focused || keyboard) dismissed = false
    else if (hadKeyboard) dismissed = true
    hadKeyboard = keyboard
  }
  val open = !mic || (focused && !dismissed)
  val join = animateFloatAsState(
    if (open) 1f else 0f, animationSpec = if (reduced) snap() else FluidMotion.standard(),
    label = "Unione campo e microfono",
  )
  // La lente cambia intensità insieme al simbolo. Il bersaglio non cambia identità
  // quando arriva o scompare il primo carattere della bozza.
  val actionLens = animateFloatAsState(
    if (mic || ready) 0f else 1f, animationSpec = if (reduced) snap() else FluidMotion.snappy(),
    label = "Vetro del comando",
  )
  // La comparsa è di tutta la barra. Nessun movimento verticale verso l'area dei gesti.
  val entrance = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(reduced) {
    if (reduced) entrance.snapTo(1f)
    else entrance.animateTo(1f, FluidMotion.fluid())
  }
  Row(
    Modifier.fillMaxWidth().graphicsLayer {
      val amount = if (reduced) 1f else entrance.value
      scaleX = 0.94f + 0.06f * amount
      scaleY = 0.92f + 0.08f * amount
    },
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.Bottom,
  ) {
    leading?.invoke(this, backdrop)
    Box(Modifier.weight(1f)) {
      // Lo sfondo viene misurato dopo il testo. Solo il vetro copre la corsa intera.
      Box(
        Modifier.matchParentSize().layout { measurable, constraints ->
          val gap = (56.dp.toPx() * (1f - join.value).coerceIn(0f, 1f)).roundToInt()
          val glass = measurable.measure(constraints.offset(horizontal = -gap))
          layout(constraints.maxWidth, constraints.maxHeight) { glass.placeRelative(0, 0) }
        }.then(surface),
      )
      Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { input() }
        if (action == FluidComposerAction.StopAndQueue) {
          FluidGlassRoundButton(Icons.Rounded.Stop, strings.stop, controlBackdrop,
            modifier = Modifier.size(48.dp), onClick = onStop)
        }
        chips?.invoke(this)
        // Il campo recupera gli 8 dp fra le due superfici. Il testo non passa mai sotto il tasto.
        Spacer(Modifier.layout { measurable, _ ->
          val gap = (8.dp.toPx() * (1f - join.value).coerceIn(0f, 1f)).roundToInt()
          val placeable = measurable.measure(Constraints.fixed(gap, 0))
          layout(gap, 0) { placeable.placeRelative(0, 0) }
        })
        Box(
          Modifier.finalActionTarget(finalTap, enabled),
          contentAlignment = Alignment.Center,
        ) {
          Box(Modifier.size(if (mic) 48.dp else 34.dp).graphicsLayer {
            alpha = maxOf(1f - join.value * 3f, actionLens.value).coerceIn(0f, 1f)
          }.glassControlSurface(backdrop = if (mic) backdrop else controlBackdrop, shape = FluidCapsuleShape))
          val colors = MaterialTheme.colorScheme
          // Il disco visibile lascia aria nella capsula. L'area di tocco resta 48 dp.
          if (ready) Box(Modifier.size(34.dp).testTag("aria-send-fill").background(colors.primary, FluidCapsuleShape))
          FinalActionSymbol(action, strings, tint = when (action) {
            FluidComposerAction.Voice, FluidComposerAction.Stop, FluidComposerAction.Mute -> colors.onSurface
            FluidComposerAction.Send -> if (enabled) colors.onPrimary else colors.onSurface.copy(alpha = .38f)
            FluidComposerAction.StopAndQueue -> colors.onPrimary
            FluidComposerAction.StopListening -> colors.error
          }, size = if (ready) 18.dp else 20.dp)
        }
      }
    }
  }
}

/** Il tocco del tasto finale: cosa fa ([tap]) e se adesso è uno Stop che ignora ancora i tocchi ([waiting]). */
@Stable
internal class FinalActionTap(val waiting: Boolean, val tap: () -> Unit)

/**
 * Il tasto finale del campo, uguale nella chat e nel pop-up: Invio diventa Stop nello stesso punto, e un secondo tocco
 * abituale, entro STOP_GUARD_MS dall'invio fatto con questo tasto, non annulla la domanda appena partita (verifica 1, chat,
 * rilievo 7).
 */
@Composable
internal fun rememberFinalActionTap(action: FluidComposerAction, onAction: () -> Unit): FinalActionTap {
  val sentAt = remember { longArrayOf(Long.MIN_VALUE / 2) }
  // F6b1, giro 2, punto 7 (verifica 2, nota 5): finche' lo Stop ignora i tocchi deve sembrare non ancora attivo. Un invio
  // col tasto apre la finestra di STOP_GUARD_MS; lo Stop che compare al suo posto e' piu' chiaro fino alla fine.
  var guardStamp by remember { mutableLongStateOf(0L) }
  var guarded by remember { mutableStateOf(false) }
  LaunchedEffect(guardStamp) {
    if (guardStamp == 0L) return@LaunchedEffect
    guarded = true
    delay(STOP_GUARD_MS)
    guarded = false
  }
  val currentAction by rememberUpdatedState(action)
  val currentOnAction by rememberUpdatedState(onAction)
  return FinalActionTap(waiting = guarded && action == FluidComposerAction.Stop) {
    val now = android.os.SystemClock.uptimeMillis()
    when (currentAction) {
      // F12.pampai.6b2 (D-H): lo Stop che prende il posto di Invio e' «in attesa» gia' dal primo fotogramma. Prima lo diventava
      // solo quando l'effetto della guardia partiva, un fotogramma dopo, e si vedeva uno Stop pieno.
      FluidComposerAction.Send, FluidComposerAction.StopAndQueue -> { sentAt[0] = now; guardStamp = now; guarded = true; currentOnAction() }
      FluidComposerAction.Stop -> if (now - sentAt[0] >= STOP_GUARD_MS) currentOnAction()
      else -> currentOnAction()
    }
  }
}

/** I 48 dp del tasto finale: il segno per le prove, il tocco, e più chiaro finché ignora i tocchi. */
@Composable
internal fun Modifier.finalActionTarget(tap: FinalActionTap, enabled: Boolean = true): Modifier =
  size(48.dp).testTag("aria-final-action").fluidPressable(onClick = tap.tap, enabled = enabled, role = Role.Button)
    .semantics { stopWaiting = tap.waiting }
    .graphicsLayer { alpha = if (tap.waiting) STOP_WAITING_ALPHA else 1f }

/** Il simbolo del tasto finale. Nessun doppio comando durante la sostituzione: l'etichetta segue subito la funzione. */
@Composable
internal fun FinalActionSymbol(action: FluidComposerAction, strings: FluidChatStrings, tint: Color, size: Dp) {
  val (icon, label) = when (action) {
    FluidComposerAction.Voice -> Icons.Rounded.Mic to strings.voiceStart
    FluidComposerAction.Send -> Icons.Rounded.ArrowUpward to strings.send
    FluidComposerAction.StopAndQueue -> Icons.Rounded.ArrowUpward to strings.sendQueued
    FluidComposerAction.Stop -> Icons.Rounded.Stop to strings.stop
    FluidComposerAction.StopListening -> Icons.Rounded.Stop to strings.voiceStop
    FluidComposerAction.Mute -> Icons.AutoMirrored.Rounded.VolumeOff to strings.mute
  }
  if (LocalFluidMotionPolicy.current.reducedMotion) Icon(icon, label, Modifier.size(size), tint = tint)
  else FluidSymbol(icon, label, size = size, tint = tint)
}

/**
 * Il campo della chat, della chat dei file e del pop-up. Con la tastiera sullo schermo Invio va a capo e si manda solo con la
 * freccia; con una tastiera vera Invio manda ([hardwareEnterSends]), ma non a metà di una parola.
 *
 * È lo stesso di `FluidComposerField` (testo sul vetro, cursore del colore primario, segnaposto,
 * `fluidNotificationFocusedField`). F12.pampai.8a · Nel pop-up le opzioni della [keyboard] le scrive il modulo del
 * collegamento ([FluidImeLink.keyboardOptions]): aspetto e `dev.pampa.voice=1` in `privateImeOptions`, mai a mano.
 */
@Composable
internal fun ComposerField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  onSend: () -> Unit,
  maxLines: Int,
  modifier: Modifier,
  keyboard: KeyboardOptions,
  /** Il campo ci mette come si conferma la parola che la tastiera sta componendo. */
  confirmWord: Array<() -> Unit>,
  rewrites: Int,
) {
  val scheme = MaterialTheme.colorScheme
  // Come il campo di Compose che prende una stringa, ma con la parola in composizione a portata di mano.
  var edited by remember(rewrites) { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
  // Un testo che arriva da fuori (una bozza, la dettatura, «Modifica») si continua dalla fine, e non ha parole a metà.
  val shown = if (edited.text == value) edited else TextFieldValue(value, TextRange(value.length))
  SideEffect {
    edited = shown
    confirmWord[0] = { edited = edited.copy(composition = null) }
  }
  // Compose non dice niente se una modifica riporta il campo a com'è disegnato: una lettera scritta e cancellata nello stesso
  // fotogramma restava. Con un segno che non si vede, quello disegnato non è mai uguale a quello scritto.
  val drawn = shown.copy(annotatedString = remember(value) { buildAnnotatedString { append(value); addStringAnnotation("disegnato", "", 0, 0) } })
  BasicTextField(
    value = drawn,
    onValueChange = { next ->
      // Rispetto all'ultimo testo scritto, non a quello disegnato: due tasti nello stesso fotogramma contano tutti e due.
      val changed = next.text != edited.text
      edited = next
      if (changed) onValueChange(next.text)
    },
    maxLines = maxLines,
    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
    cursorBrush = SolidColor(scheme.primary),
    keyboardOptions = keyboard,
    modifier = modifier.hardwareEnterSends(
      onSend, composing = { edited.composition != null }, onConfirmWord = { confirmWord[0]() },
    ).fluidNotificationFocusedField().padding(horizontal = 10.dp, vertical = 12.dp),
    decorationBox = { inner ->
      Box {
        if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        inner()
      }
    },
  )
}

/** Alla tastiera sullo schermo non si chiede «Invia»: il suo Invio va a capo. */
internal val LineKeyboard = KeyboardOptions(imeAction = ImeAction.Default)

/** Il segno del campo collegato alla tastiera, per le prove. */
internal const val LINKED_FIELD_TAG = "aria-linked-field"

/**
 * Il fascio della dettatura **dentro** la sagoma della capsula: [halo] disegna sopra il vetro e il contenuto, ritagliato
 * sul contorno, cosi' la luce non esce mai dal campo (P7: nella fascia della barra della tastiera restano solo i colori
 * di `under`).
 */
internal fun Modifier.dictationHaloInside(halo: FluidComposerHalo, shape: Shape): Modifier = drawWithCache {
  val outline = shape.createOutline(size, layoutDirection, this)
  val clip = Path().apply { addOutline(outline) }
  val bounds = when (outline) {
    is Outline.Rounded -> outline.roundRect
    else -> RoundRect(outline.bounds, CornerRadius(size.height / 2f))
  }
  onDrawWithContent {
    drawContent()
    clipPath(clip) { with(halo) { drawOverGlass(bounds) } }
  }
}

/** Quanto, dopo un invio col tasto finale, un tocco sullo Stop comparso al suo posto si ignora. */
internal const val STOP_GUARD_MS = 400L

/** Quanto e' visibile lo Stop mentre ignora i tocchi (giro 2, punto 7): piu' chiaro, come un comando non ancora attivo. */
internal const val STOP_WAITING_ALPHA = 0.45f

/** Vero mentre lo Stop ignora ancora i tocchi; lo leggono le prove. */
internal val StopWaiting = androidx.compose.ui.semantics.SemanticsPropertyKey<Boolean>("StopWaiting")
private var androidx.compose.ui.semantics.SemanticsPropertyReceiver.stopWaiting by StopWaiting
