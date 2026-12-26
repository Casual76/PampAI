package dev.pampa.pampai.feature.assistant.session

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlow
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowEdge
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowLayer
import dev.antigravity.fluidengine.imelink.FluidVoiceCanvas
import dev.antigravity.fluidengine.imelink.rememberFluidImeLink
import dev.antigravity.fluidengine.imelink.rememberFluidVoiceLink
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationText
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidOutsideTouch
import dev.antigravity.fluidengine.ui.fluid.FluidPresentationMode
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.feature.assistant.chat.ATTACHMENT_TAG
import dev.pampa.pampai.feature.assistant.chat.AriaSessionMark
import dev.pampa.pampai.feature.assistant.chat.FIELD_VERTICAL_PADDING
import dev.pampa.pampai.feature.assistant.chat.MenuDivider
import dev.pampa.pampai.feature.assistant.chat.MenuRow
import dev.pampa.pampai.feature.assistant.chat.ScreenAwake
import dev.pampa.pampai.feature.assistant.chat.fieldLinesBelowVeil
import dev.pampa.pampai.feature.assistant.chat.modelName
import dev.pampa.pampai.feature.assistant.chat.rememberAttachmentPhoto
import dev.pampa.pampai.feature.assistant.theme.ModelMark
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Cosa l'overlay chiede alla sessione: chiudersi, aprirsi nell'app, aprire le impostazioni dell'assistente, un chip. */
class SessionActions(
  val hide: () -> Unit,
  val expand: (conversationId: Long?) -> Unit,
  val openAssistSettings: () -> Unit,
  val chip: (AnswerChip) -> Unit,
)

/**
 * F12.pampai.8a · Dove sta la finestra del pop-up sullo schermo, per la zona dei tasti della tastiera (K-14,
 * `FluidVoiceCanvas.zoneInWindow`): i bordi della finestra e la misura dello schermo in px. [imeBottom] lo danno solo le
 * prove (al posto di `WindowInsets.ime`, che lì non c'è); sul telefono resta null.
 */
@Immutable
data class SessionWindowGeometry(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
  val screenWidth: Int,
  val screenHeight: Int,
  val imeBottom: Int? = null,
) {
  companion object {
    val Unknown = SessionWindowGeometry(0, 0, 0, 0, 0, 0)

    /** C-4: origine e misura sullo schermo del contenitore Compose (dove valgono `ceiling` e `offset`), non `rootView`. */
    fun of(coordinates: LayoutCoordinates, context: Context): SessionWindowGeometry {
      val origin = coordinates.positionOnScreen()
      val size = coordinates.size
      val left = origin.x.roundToInt()
      val top = origin.y.roundToInt()
      val (width, height) = screenSize(context)
      return SessionWindowGeometry(left, top, left + size.width, top + size.height, width, height)
    }

    private fun screenSize(context: Context): Pair<Int, Int> {
      val wm = context.getSystemService(WindowManager::class.java)
      if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = wm.maximumWindowMetrics.bounds
        return bounds.width() to bounds.height()
      }
      val metrics = DisplayMetrics()
      @Suppress("DEPRECATION")
      wm?.defaultDisplay?.getRealMetrics(metrics) ?: return context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
      return metrics.widthPixels to metrics.heightPixels
    }
  }
}

/** I segni del pop-up per le prove. */
internal object SessionOverlayTags {
  /** La pila dei pezzi sopra la tastiera: bolle o scheda, nota, parole dal vivo, campo. */
  const val Sheet = "aria-session-sheet"
  const val Card = "aria-session-card"
  const val ImeBacking = "aria-session-ime-backing"
  const val Glow = "aria-session-glow"
  const val WordsKeyboard = "aria-live-words-keyboard"
  const val WordsField = "aria-live-words-field"
  const val Open = "aria-session-open"
  const val Menu = "aria-session-menu"

  /** Dove sta il fascio acceso, e il suo tetto (P7). */
  val GlowPlaceKey = SemanticsPropertyKey<GlowPlace>("AriaGlowPlace")
  val GlowCeilingKey = SemanticsPropertyKey<Dp>("AriaGlowCeiling")
}

/**
 * Il pop-up di Aria (F12.pampai.8a), **come «Scrivi a Siri»** dalla 2.0.2 (il riferimento di Alessio, D-112 e DC-25). Non c'è
 * un foglio: c'è la pagina, e davanti a lei pochi pezzi sciolti. La finestra è a tutta altezza e **non si ridimensiona** con la
 * tastiera (`SOFT_INPUT_ADJUST_NOTHING`): copre anche la zona dei tasti, così la Fluid Keyboard in «modo Aria» può lasciarla
 * a PampAI (P-80, K-14). Gli strati, dal fondo:
 *
 * 1. la pagina: lo screenshot, il ritaglio col dito (il tocco chiude), e in basso la nebbia che la sfoca e la colora
 *    ([hazeBase], [hazeColours]) e continua sotto i tasti senza cucitura;
 * 2. la zona della tastiera, che trattiene i tocchi;
 * 3. il fascio della voce (P-78): sotto la tastiera trasparente, spento fino al `top` della zona dei tasti (P7); con la
 *    tastiera coprente nessun fascio di PampAI (P4); a tastiera chiusa dal fondo dello schermo, anche mentre Aria elabora;
 * 4. i pezzi sopra la tastiera: le bolle dei suggerimenti o la scheda della risposta; la nota; le parole dal vivo (ripiego
 *    P4); il campo acceso, con la Perla che apre il menu e la foto allegata dentro;
 * 5. le parole dal vivo nella zona dei tasti (K-14), quando la tastiera la lascia a PampAI;
 * 6. la pagina che vola nel campo quando la si allega.
 *
 * Si chiude toccando la pagina, trascinando giù il campo o la scheda, col tasto indietro e dal menu della Perla.
 *
 * @param testWindow solo per le prove: la finestra e la tastiera al posto di quelle vere.
 */
@Composable
fun PampaiSessionOverlay(controller: SessionController, actions: SessionActions, testWindow: SessionWindowGeometry? = null) {
  val scheme = MaterialTheme.colorScheme
  val dark = scheme.surface.luminance() < 0.5f
  // La luce del pop-up è quella di Aria, uguale sotto i tasti della Fluid Keyboard: un accento preso dallo sfondo del telefono
  // (verde, arancio) ci starebbe sopra come un corpo estraneo. Il resto della tavolozza resta quello del tema.
  val aria = remember(scheme, dark) {
    if (dark) scheme.copy(primary = Color(0xFFC9BCFF), onPrimary = Color(0xFF22174F)) else scheme.copy(primary = Color(0xFF5B3FE8), onPrimary = Color.White)
  }
  val indication = LocalIndication.current
  MaterialTheme(colorScheme = aria, shapes = MaterialTheme.shapes, typography = MaterialTheme.typography) {
    CompositionLocalProvider(LocalIndication provides indication) { SessionPieces(controller, actions, dark, testWindow) }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionPieces(controller: SessionController, actions: SessionActions, darkTheme: Boolean, testWindow: SessionWindowGeometry?) {
  val shown = controller.track.collectAsStateWithLifecycle().value
  val state = shown.state
  val screen by controller.screenState.collectAsStateWithLifecycle()
  val partial by controller.partial.collectAsStateWithLifecycle()
  val pending by controller.pendingConfirmation.collectAsStateWithLifecycle()
  val speaking by controller.speaking.collectAsStateWithLifecycle()
  val conversationId by controller.conversationId.collectAsStateWithLifecycle()
  val messages by controller.messages.collectAsStateWithLifecycle()
  val runs by controller.runs.collectAsStateWithLifecycle()
  val attachments by controller.attachments.collectAsStateWithLifecycle()
  val textMode by controller.textMode.collectAsStateWithLifecycle()
  val selecting by controller.selecting.collectAsStateWithLifecycle()
  val notice by controller.notice.collectAsStateWithLifecycle()
  val locked by controller.lockedState.collectAsStateWithLifecycle()
  val temporary by controller.temporaryChat.collectAsStateWithLifecycle()
  val connected by controller.connectedApps.collectAsStateWithLifecycle()
  val draft by controller.draft.collectAsStateWithLifecycle()
  val preparingVoice by controller.preparingVoice.collectAsStateWithLifecycle()
  // Stati di snapshot, non flussi: al primo fotogramma sono gia' quelli dell'apparizione corrente.
  val openKeys: () -> Unit = { actions.chip(AnswerChip(AriaChips.SETTINGS, "chiavi")) }
  val shownStamp = controller.shownStamp
  val freshStamp = controller.freshStamp
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // «Riduci trasparenza» o contrasto alto: niente pagina sfocata, tinte piene.
  val dense = currentFluidReduceTransparency() || LocalFluidSystemContrast.current >= FluidSystemContrast.High
  val density = LocalDensity.current
  val view = LocalView.current
  val keyboard = LocalSoftwareKeyboardController.current
  val scope = rememberCoroutineScope()

  // --- «Modo Aria»: il campo dichiarato alla Fluid Keyboard e la dettatura unica (P-80) ---
  var rawCanvas by remember { mutableStateOf(FluidVoiceCanvas.Unavailable) }
  val bridge = remember(controller) { SessionVoiceBridge(controller) }
  bridge.onCanvas = { rawCanvas = it }
  val voiceLink = rememberFluidVoiceLink(bridge)
  SideEffect { bridge.link = voiceLink }
  // B-4: chiude sincronamente lo stato voce verso la tastiera in `onHide()` prima di `host.pause()` / `unbindField`.
  DisposableEffect(controller, bridge) {
    val closing = { bridge.onSessionClosing() }
    controller.onHiding = closing
    onDispose {
      closing()
      if (controller.onHiding === closing) controller.onHiding = null
    }
  }
  // A schermo bloccato nessun aspetto (il contratto e' spento), ma `dev.pampa.voice=1` resta: la tastiera non apre un
  // ascolto suo. In una chat temporanea il campo chiede «non imparare».
  val imeLink = rememberFluidImeLink(look = AriaKeyboardLook.lookFor(darkTheme, locked), voice = voiceLink, noPersonalizedLearning = temporary)
  LaunchedEffect(bridge, voiceLink) {
    bridge.link = voiceLink
    combine(controller.track, controller.dictationActive) { s, d -> s.state to d }.collect { (s, d) -> bridge.sync(s, d) }
  }
  LaunchedEffect(bridge, voiceLink) { controller.dictationOutcome.collect { bridge.consumeOutcome() } }
  // A telefono bloccato la pagina di prima non si disegna, non si ritaglia e non si allega.
  val page = screen.screenshot.takeUnless { locked || screen.lockscreen }
  val listening = state is AssistantState.Listening
  ScreenAwake(listening = listening, speaking = speaking, signs = { controller.voiceSigns })
  // Il livello alla tastiera solo in ascolto: il modulo lo limita a 20 al secondo.
  LaunchedEffect(listening, voiceLink) { if (listening) controller.micLevel.collect { bridge.level(it.level) } }

  // --- La zona dei tasti (K-14): dove la tastiera trasparente lascia disegnare e toccare PampAI ---
  var measured by remember { mutableStateOf(SessionWindowGeometry.Unknown) }
  val geometry = testWindow ?: measured
  val testIme = testWindow?.imeBottom
  val imeInsets = WindowInsets.ime
  val barInsets = WindowInsets.navigationBars
  val imeHasHeight by remember(imeInsets, density) { derivedStateOf { imeInsets.getBottom(density) > 0 } }
  val imeVisible = if (testIme != null) testIme > 0 else (WindowInsets.isImeVisible || imeHasHeight)
  // N-2: in incognito, bloccato o chat temporanea la zona non e' mai di PampAI (§ 6.1): parole nel pop-up e fascio tastiera.
  val canvasAllowed = rawCanvas.available && !voiceLink.incognito && !locked && !temporary
  // L'inset animato si legge solo quando serve, cosi' l'apertura della tastiera non ricompone il pop-up a ogni passo.
  val imeBottomPx = if (canvasAllowed) testIme ?: WindowInsets.ime.getBottom(density) else 0
  val canvasZone = if (!canvasAllowed) null else rawCanvas.zoneInWindow(
    geometry.left, geometry.top, geometry.right, geometry.bottom, geometry.screenWidth, geometry.screenHeight, imeBottomPx,
  )
  val plan = SessionVoicePlan.of(state, imeVisible, canvasZone != null, !partial.isNullOrBlank())
  val wordsAbove = plan.words == WordsPlace.AboveField

  // --- La luce ---
  val thinking = plan.processing || preparingVoice || 
    (state.isBusy && !listening && state !is AssistantState.Answering && state !is AssistantState.AwaitingConfirmation)
  val light = rememberSessionLight(
    speed = when { thinking -> SessionLight.ThinkingSpeed; listening -> SessionLight.VoiceSpeed; else -> SessionLight.CalmSpeed },
    still = reducedMotion,
  )
  val glowing = animateFloatAsState(
    when { thinking -> 1f; listening -> 0.85f; else -> 0.70f }, if (reducedMotion) snap() else FluidMotion.gentle(), label = "Alone del campo",
  )

  // --- Come entra e come se ne va ---
  // Una seconda pressione a pop-up aperto non è un'apertura nuova ([SessionController.freshStamp]): niente rientra da capo.
  val fresh = shownStamp == freshStamp
  val enter = remember { Animatable(if (reducedMotion || !fresh) 1f else 0f) }
  val flash = remember { Animatable(if (reducedMotion || !fresh) 0f else 1f) }
  val leave = remember { Animatable(0f) }
  // Quello che c'era già a una seconda pressione è composto al primo giro: ci sta e basta.
  var settled by remember { mutableStateOf(!fresh) }
  LaunchedEffect(Unit) { withFrameNanos { }; settled = false }
  var leaving by remember { mutableStateOf(false) }
  LaunchedEffect(enter) { if (enter.value < 1f) enter.animateTo(1f, FluidMotion.fluid()) }
  LaunchedEffect(flash) { if (flash.value > 0f) flash.animateTo(0f, tween(FlashMillis)) }
  var pull by remember { mutableFloatStateOf(0f) }
  var settling by remember { mutableStateOf<Job?>(null) }
  val dismiss: () -> Unit = {
    if (reducedMotion) actions.hide()
    else if (!leaving) {
      leaving = true
      keyboard?.hide()
      scope.launch {
        leave.animateTo(1f, tween(LeaveMillis, easing = FastOutLinearInEasing))
        // Se intanto il pop-up è stato riaperto, questa chiusura non è più la sua.
        if (controller.shownStamp == shownStamp) actions.hide()
        // Se la finestra non si è chiusa (non dovrebbe), il pop-up non resta invisibile e sordo.
        delay(LeaveGraceMillis)
        leave.snapTo(0f)
        leaving = false
      }
    }
  }
  // Il campo e la scheda si trascinano giù per chiudere. Il testo che scorre dentro ha la precedenza.
  val dragDown = rememberDraggableState { delta ->
    pull = if (pull + delta < 0f) ((pull + delta) * 0.35f).coerceAtLeast(-with(density) { 18.dp.toPx() }) else pull + delta
  }
  val released: (Float) -> Unit = { velocity ->
    val far = with(density) { pull.toDp() }
    val fast = with(density) { velocity.toDp() }
    settling = if (far > 90.dp || (far > 14.dp && fast > 900.dp)) {
      dismiss()
      null
    } else if (reducedMotion) {
      pull = 0f
      null
    } else {
      scope.launch { animate(pull, 0f, velocity, FluidMotion.snappy()) { value, _ -> pull = value } }
    }
  }
  val holdable = Modifier.draggable(
    dragDown, Orientation.Vertical, enabled = !selecting && !leaving,
    onDragStarted = { settling?.cancel() },
    onDragStopped = { released(it) },
  )
  // Il testo della scheda scorre, e uno scorrimento si tiene il dito anche quando non ha niente da scorrere: quello che gli avanza
  // verso il basso porta giù la scheda. Solo se il gesto è cominciato in cima: chi torna su a rileggere non la chiude per sbaglio.
  val letGo by rememberUpdatedState(released)
  val carried = remember {
    object : NestedScrollConnection {
      private var reading = false

      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (pull <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        val back = available.y.coerceAtLeast(-pull)
        pull += back
        return Offset(0f, back)
      }

      override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y != 0f) reading = true
        if (reading || available.y <= 0f) return Offset.Zero
        settling?.cancel()
        pull += available.y
        return Offset(0f, available.y)
      }

      override suspend fun onPreFling(available: Velocity): Velocity {
        reading = false
        if (pull <= 0f) return Velocity.Zero
        letGo(available.y)
        return available
      }
    }
  }

  // --- Dove comincia la nebbia: il bordo alto del campo, letto nel disegno (segue la tastiera senza ricomporre niente) ---
  var menu by remember { mutableStateOf(false) }
  LaunchedEffect(locked) { if (locked) menu = false }
  var fieldHeight by remember { mutableIntStateOf(0) }
  var wordsHeight by remember { mutableIntStateOf(0) }
  var bubblesHeight by remember { mutableIntStateOf(0) }
  var bubblesShown by remember { mutableStateOf(false) }
  // La nebbia sale dietro tutto il menu (il suo vetro scuro sopra una pagina bianca diventa grigio, e le parole piccole si perdono),
  // dietro le parole dal vivo, a metà delle bolle (sotto di loro la pagina non deve disturbare), e quando Aria
  // ascolta o pensa a tastiera chiusa: i tasti se ne sono andati, la luce resta.
  val lift = animateFloatAsState(
    when {
      menu -> with(density) { MenuLift.toPx() }
      wordsAbove -> wordsHeight.toFloat()
      !imeVisible && (thinking || listening) -> with(density) { ThinkingLift.toPx() }
      bubblesShown -> bubblesHeight * 0.5f
      else -> 0f
    },
    if (reducedMotion) snap() else FluidMotion.standard(), label = "Altezza della nebbia",
  )
  val margin = with(density) { PopupMargin.toPx() }
  val fade = with(density) { HazeFade.toPx() }
  val restingOn: () -> Int = { maxOf(testIme ?: imeInsets.getBottom(density), barInsets.getBottom(density)) }
  val hazeTop: (Float) -> Float = { height ->
    val field = height - restingOn() - margin - fieldHeight - lift.value
    // Entra salendo da sotto lo schermo, ed esce scendendo.
    val away = (1f - enter.value).coerceIn(0f, 1f) + leave.value
    field + away * (height - field + fade) + pull
  }

  val backdrop = rememberGlassBackdrop()
  val blind = page == null
  val soft = rememberSoftPage(page, enabled = !dense)
  val under = remember(darkTheme) { (if (darkTheme) AriaKeyboardLook.UnderDark else AriaKeyboardLook.UnderLight).map { Color(it) } }
  // Lo si legge solo nel disegno: la sua dissolvenza non ricompone l'overlay.
  val scrimTarget = when { selecting -> SelectingScrim; darkTheme -> RestScrimDark; else -> 0f }
  val scrim = remember { Animatable(if (fresh) 0f else scrimTarget) }
  LaunchedEffect(scrim, scrimTarget) { if (reducedMotion) scrim.snapTo(scrimTarget) else scrim.animateTo(scrimTarget, FluidMotion.smooth()) }
  var selection by remember { mutableStateOf<Rect?>(null) }
  var cropped by remember { mutableStateOf<Rect?>(null) }
  // Indietro (o il blocco) a metà ritaglio lo annulla: il riquadro sparisce, e alzare il dito non allega niente.
  LaunchedEffect(selecting) { if (!selecting) selection = null }

  // L'ultimo schermo allegato: arriva volando dalla pagina, o dalla porzione scelta.
  val shot = attachments.lastOrNull { it.name.startsWith("schermo") }
  val flight = rememberPageFlight(shot, from = cropped.takeIf { shot?.name == CropName }, enabled = !reducedMotion && page != null)

  var pearlAt by remember { mutableStateOf<Rect?>(null) }

  Box(
    Modifier
      .fillMaxSize()
      .onGloballyPositioned { coords -> if (testWindow == null) measured = SessionWindowGeometry.of(coords, view.context) }
      // Il layer serve al cancello: la lettura di [SessionController.freshStamp] dentro il disegno
      // e' osservata da lui, quindi la scrittura in `onShow` lo invalida subito.
      .graphicsLayer { }
      .drawWithContent { if (shownStamp >= controller.freshStamp) drawContent() },
  ) {
    // 1. La pagina: cio' che il vetro guarda. Lo screenshot e' identico a cio' che c'e' sotto la finestra, ma solo cosi' il
    //    vetro ha qualcosa da rifrangere e la nebbia qualcosa da sfocare; senza, restano le tinte.
    Box(
      Modifier
        .fillMaxSize()
        // Mai congelato. Una registrazione sola per apparizione partiva prima che lo screenshot fosse
        // disegnato, e il vetro non aveva niente da sfocare. Il costo e' piccolo: questo nodo si ridisegna solo quando
        // cambiano screenshot, velo, selezione o il posto del campo, non quando si muove la luce.
        .glassBackdropSource(backdrop)
        // Per chi usa TalkBack la pagina e' il tasto che chiude; per tutti gli altri basta toccarla.
        .semantics {
          contentDescription = "Chiudi Aria"
          role = Role.Button
          onClick { dismiss(); true }
        }
        .pointerInput(page != null) {
          detectTapGestures(onTap = { if (!controller.selecting.value) dismiss() else controller.selecting.value = false })
        }
        .pointerInput(page != null) {
          if (page == null) return@pointerInput
          detectDragGestures(
            onDragStart = { start ->
              controller.selecting.value = true
              selection = Rect(start, Size.Zero)
            },
            onDrag = { change, _ ->
              val current = selection?.takeIf { controller.selecting.value } ?: return@detectDragGestures
              selection = Rect(current.topLeft, change.position)
              change.consume()
            },
            onDragEnd = {
              val rect = selection?.normalized().takeIf { controller.selecting.value }
              selection = null
              controller.selecting.value = false
              if (rect != null) {
                cropped = rect
                controller.attachCrop(android.graphics.Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt()))
              }
            },
            onDragCancel = {
              selection = null
              controller.selecting.value = false
            },
          )
        },
    ) {
      page?.let { ScreenImage(it) }
      if (!selecting) Spacer(Modifier.fillMaxSize().hazeBase(soft, AriaKeyboardLook.sheetColor(darkTheme), dense, hazeTop))
      Spacer(Modifier.fillMaxSize().pageScrim(selection?.normalized(), PageScrimRadius) { scrim.value * (1f - leave.value) })
      selection?.normalized()?.let { rect -> SelectionMarquee(rect) }
    }
    if (!selecting && !dense) {
      // Su un livello suo: se no ogni loro passo ridisegnerebbe tutto il pop-up, e il vetro riprenderebbe lo sfondo ogni volta.
      Spacer(Modifier.fillMaxSize().graphicsLayer { }.hazeColours(light, under, if (darkTheme) BlobDark else BlobLight, hazeTop))
    }

    // 2. La zona della tastiera: prende i tocchi che la tastiera lascia passare (la zona dei tasti in dettatura), che non
    //    devono chiudere il pop-up. Il colore lo mette la nebbia. C-3: sul dispositivo vero resta montata su `WindowInsets.ime`
    //    (altezza 0 a tastiera chiusa) cosi' segue anche la discesa della tastiera.
    if (!selecting && (testIme == null || testIme > 0)) {
      val height = if (testIme != null) Modifier.height(with(density) { testIme.toDp() }) else Modifier.windowInsetsBottomHeight(WindowInsets.ime)
      Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(height)
          .pointerInput(Unit) { detectTapGestures { } }
          .then(if (imeVisible) Modifier.testTag(SessionOverlayTags.ImeBacking) else Modifier),
      )
    }

    // 3. Il fascio della voce di Aria (P-78). Sotto la tastiera trasparente e' spento fino al `top` della zona dei tasti (P7); a
    //    tastiera chiusa sale dal fondo dello schermo, dietro al campo.
    if (!selecting) SessionBeam(plan, controller, darkTheme, reducedMotion,
      ceiling = if (plan.glow == GlowPlace.Keyboard && canvasZone != null) with(density) { canvasZone.topPx.toDp() } else Dp.Unspecified)

    // 4. I pezzi sopra la tastiera. C-3: sul dispositivo vero usano sempre `ime union navigationBars`, cosi' accompagnano senza
    //    salti anche la chiusura.
    val anchor = when {
      testIme != null && testIme > 0 -> Modifier.padding(bottom = with(density) { testIme.toDp() })
      testIme != null -> Modifier.navigationBarsPadding()
      else -> Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
    }
    BoxWithConstraints(
      Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
        .then(anchor).padding(start = PopupSide, end = PopupSide, top = PopupMargin, bottom = PopupMargin),
    ) {
      val availableHeight = maxHeight
      val availableWidth = maxWidth
      val live = state.takeIf { it != AssistantState.Idle }
      val shownMessages = remember(messages, conversationId) { messages.filter { it.conversationId == conversationId } }
      val shownRuns = remember(runs, conversationId) { runs.filter { it.conversationId == conversationId } }
      val exchange = remember(shownMessages, shownRuns, live) { currentExchange(shownMessages, shownRuns, live) }
      val suggestions = remember(screen, connected, locked) { SessionSuggestions.build(screen, connected, locked) }
      // N-3: evita doppioni con `ExchangeHeader` (ora liveRegion) e garantisce annunci anche dal secondo turno.
      val cardShowsStatus = exchange != null && live?.forCard() != null &&
        (live.isBusy || live is AssistantState.Failed || live is AssistantState.Cancelled)
      // D4 · Prima il campo con un rigo e i suoi tasti, poi il resto. Con poco posto (telefono girato, tastiera, testo grande) la
      // foto allegata non sta sopra il testo ma in riga con lui.
      val narrow = availableWidth / density.fontScale < 230.dp
      val more = if (narrow) SessionFollowUpPlaceholderShort else SessionFollowUpPlaceholder
      val rowHeight = maxOf(48.dp, lineHeight(MaterialTheme.typography.bodyLarge) + FIELD_VERTICAL_PADDING)
      val barHeight = SessionFieldInset * 2 + rowHeight
      val tight = barHeight + TrayHeight > availableHeight * 0.62f
      val tray = attachments.isNotEmpty() && !tight
      // Le ultime foto viste: quando la domanda parte servono ancora per il tempo di richiudersi.
      val trayHolds = remember { arrayOf(attachments) }
      if (attachments.isNotEmpty()) trayHolds[0] = attachments
      LaunchedEffect(tray, attachments) {
        if (tray || attachments.isNotEmpty()) return@LaunchedEffect
        delay(TrayLeavesMillis)
        trayHolds[0] = emptyList()
      }
      val fieldNeeds = barHeight + if (tray) TrayHeight else 0.dp
      val aboveBar = Modifier.leaving(fieldNeeds)
      Column(
        Modifier.align(Alignment.BottomCenter).fluidReadingWidth(max = 640.dp).fillMaxWidth()
          .testTag(SessionOverlayTags.Sheet)
          .graphicsLayer {
            val here = enter.value
            alpha = if (selecting) 0f else here.coerceIn(0f, 1f) * (1f - leave.value)
            translationY = (1f - here) * 72.dp.toPx() + leave.value * 96.dp.toPx() + pull
            val size = 0.94f + 0.06f * here - 0.04f * leave.value
            scaleX = size
            scaleY = size
            transformOrigin = TransformOrigin(0.5f, 1f)
            // L'alone e le ombre escono dai pezzi: un livello a parte li taglierebbe.
            compositingStrategy = CompositingStrategy.ModulateAlpha
          }
          .then(
            // Anche mentre se ne va non prende più tocchi: una domanda partita adesso si perderebbe con la finestra.
            if (selecting || leaving) Modifier.pointerInput(Unit) {
              awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
            } else Modifier,
          ),
      ) {
        if (exchange != null) {
          AnswerPiece(backdrop, darkTheme, dense, blind, still = reducedMotion || settled, afterKeys = imeVisible,
            Modifier.weight(1f, fill = false).padding(bottom = PieceGap).then(holdable).nestedScroll(carried)) {
            SessionCard(exchange, live, pending, orb = false, maxHeight = availableHeight,
              backdrop = backdrop, onResolve = controller::resolve, onChip = actions.chip,
              onExpand = { actions.expand(controller.conversationId.value) },
              onUndoPersonality = { messageId, noticeId -> controller.undoPersonalityNotice(messageId, noticeId) },
              onOpenPersonality = { actions.chip(AnswerChip(AriaChips.SETTINGS, "personalita")) },
              settingActions = remember(controller, actions) {
                SessionSettingActions(
                  onUndo = { messageId, noticeId -> controller.undoSettingNotice(messageId, noticeId) },
                  onDismiss = { messageId, noticeId -> controller.dismissSettingNotice(messageId, noticeId) },
                  onOpenHistory = { actions.chip(AnswerChip(AriaChips.SETTINGS, "cambi")) },
                )
              },
              // F12.pampai.7a · L'icona vera nei passi, solo dalle app del ponte verificate; da bloccato niente app/luogo.
              appPackage = remember(connected) { { label: String -> connected.firstOrNull { it.label == label }?.packageName } },
              locked = locked,
              remedies = SessionRemedies(onRetry = controller::retry, onOpenKeys = openKeys), endRoom = 38.dp)
            SessionFieldButton("Continua nell'app", { actions.expand(controller.conversationId.value) },
              Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 6.dp).testTag(SessionOverlayTags.Open)) {
              Icon(Icons.Rounded.OpenInFull, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f), modifier = Modifier.size(19.dp))
            }
          }
        }
        // Le bolle: finché non si scrive, non si allega e non c'è una risposta. Quante ne stanno, e in fila se ne sta una sola.
        // Col menu aperto si tirano indietro: starebbero proprio dietro le sue righe.
        val invited = !menu && exchange == null && !state.isBusy && live !is AssistantState.Failed && draft.isBlank() && attachments.isEmpty() && plan.words == WordsPlace.None
        // Se ne vanno in un attimo: il campo intanto cresce, e a restare salirebbero con lui.
        val invitation = animateFloatAsState(if (invited) 1f else 0f, if (reducedMotion) snap() else if (invited) FluidMotion.snappy() else tween(BubblesLeaveMillis), label = "Bolle")
        val lingering by remember { derivedStateOf { invitation.value > 0.02f } }
        SideEffect { bubblesShown = invited && !locked && suggestions.isNotEmpty() }
        if (!locked && exchange == null && suggestions.isNotEmpty() && (invited || lingering)) {
          val bubble = suggestionHeight()
          val room = availableHeight - barHeight - PieceGap
          val rows = ((room * 0.72f + SuggestionGap) / (bubble + SuggestionGap)).toInt()
          if (room >= bubble) SessionSuggestionsRow(
            if (rows >= 2) suggestions.take(rows) else suggestions,
            onAsk = { prompt -> keyboard?.hide(); controller.ask(prompt) },
            modifier = aboveBar.onSizeChanged { bubblesHeight = it.height }.padding(bottom = PieceGap),
            backdrop = backdrop, blind = blind, stacked = rows >= 2, settled = settled, shown = { invitation.value },
          )
        }
        SessionNotice(notice, live.takeUnless { exchange.alreadySays(it) }, controller::dismissNotice, actions.openAssistSettings,
          // Se non ci sta tutta scorre: il suo tasto si raggiunge lo stesso.
          aboveBar.verticalScroll(rememberScrollState()), openKeys)
        // P4 · Le parole dal vivo nel pop-up, sopra il campo: tastiera coprente, incognito, vecchia o chiusa. La nebbia sale con loro.
        if (wordsAbove) FluidLiveDictationText(
          text = partial.orEmpty(),
          haloColor = AriaKeyboardLook.sheetColor(darkTheme),
          onCommit = { bridge.commit() },
          modifier = aboveBar.then(if (tight) Modifier.clipToBounds() else Modifier).onSizeChanged { wordsHeight = it.height }
            .fillMaxWidth().padding(horizontal = 12.dp).testTag(SessionOverlayTags.WordsField),
          colors = AriaKeyboardLook.liveDictationColors(darkTheme),
          enabled = !partial.isNullOrBlank(),
          reducedMotion = reducedMotion,
        )
        Box(Modifier.onSizeChanged { fieldHeight = it.height }.then(holdable)) {
          SessionBar(
            stamp = shownStamp, text = draft, currentText = { controller.draft.value }, onTextChange = controller::editDraft,
            state = state, textMode = textMode, speaking = speaking, hasAttachments = attachments.isNotEmpty(),
            light = light,
            glow = { glowing.value + 0.4f * flash.value + if (listening) 0.35f * controller.micLevel.value.level else 0f },
            micLevel = controller.micLevel, onAsk = controller::askPrepared,
            onVoice = controller::startVoice, onStopVoice = controller::stopVoice, onStop = { controller.cancel(shown) },
            onStopSpeaking = controller::stopSpeaking,
            onAttachScreen = if (shot != null) null else ({ controller.attachScreen() }),
            pearl = {
              SessionPearl(state, level = { controller.micLevel.value.level }, announce = !cardShowsStatus, onPlaced = { pearlAt = it }) { menu = true }
            },
            tray = { SessionAttachments(attachments.ifEmpty { trayHolds[0] }, controller::removeAttachment, shot, flight, leaving = !tray) }, trayShown = tray,
            inline = if (attachments.isEmpty() || tray) null else ({ SessionMiniatures(attachments, controller::removeAttachment, shot, flight) }),
            placeholder = if (exchange != null) more else if (narrow) SessionPlaceholderShort else SessionPlaceholder,
            nextPlaceholder = more,
            rowHeight = rowHeight, preparingVoice = preparingVoice, imeLink = imeLink, onDictate = { bridge.dictateFromField() }, keyboardOpen = imeVisible,
            maxLines = popupFieldLines(availableHeight * 0.85f, tray),
          )
        }
      }
    }

    // 5. Le parole dal vivo nella zona dei tasti (K-14): sopra il fascio, sotto la barra della tastiera, col tocco che le
    //    inserisce cosi' come sono (P5). Niente `filterTouchesWhenObscured` in tutta la catena: il tocco arriva
    //    attraverso la finestra della tastiera.
    if (plan.words == WordsPlace.Keyboard && canvasZone != null && !selecting) {
      FluidLiveDictationText(
        text = partial.orEmpty(),
        haloColor = AriaKeyboardLook.sheetColor(darkTheme),
        onCommit = { bridge.commit() },
        modifier = Modifier
          .offset { IntOffset(0, canvasZone.topPx) }
          .fillMaxWidth()
          .height(with(density) { canvasZone.heightPx.toDp() })
          .testTag(SessionOverlayTags.WordsKeyboard),
        colors = AriaKeyboardLook.liveDictationColors(darkTheme),
        enabled = !partial.isNullOrBlank(),
        reducedMotion = reducedMotion,
      )
    }

    // 6. Lo schermo allegato, mentre va a posarsi nel campo.
    PageInFlight(flight, page)

    if (selecting) {
      Text(
        "Trascina per scegliere la porzione di schermo",
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp)
          .background(Color.Black.copy(alpha = 0.55f), FluidCapsuleShape).padding(horizontal = 16.dp, vertical = 9.dp),
      )
    }
  }

  SessionMenu(
    controller, conversationId, openKeys, visible = menu,
    // Nasce appena sopra la Perla, non su di lei: con le righe sotto il dito un doppio tocco finirebbe su «Chiudi».
    origin = { pearlAt?.let { Rect(it.left, it.top - 14.dp.value * density.density, it.right, it.top - 12.dp.value * density.density) } }, onDismiss = { menu = false },
    onExpand = { menu = false; actions.expand(controller.conversationId.value) }, onClose = { menu = false; dismiss() },
  )
}

/** Il fascio della voce, sotto la tastiera o dal fondo dello schermo. Spegnendosi tiene il tetto che aveva: non sale mai sulla barra. */
@Composable
private fun BoxScope.SessionBeam(
  plan: SessionVoicePlan,
  controller: SessionController,
  darkTheme: Boolean,
  reducedMotion: Boolean,
  ceiling: Dp,
) {
  val lit = plan.glow == GlowPlace.Sheet || (plan.glow == GlowPlace.Keyboard && ceiling != Dp.Unspecified)
  val last = remember { arrayOf(plan.glow to ceiling) }
  if (lit) last[0] = plan.glow to ceiling
  val (place, top) = last[0]
  FluidDictationGlow(
    level = { controller.micLevel.value.level },
    modifier = Modifier.align(Alignment.BottomCenter).then(if (place == GlowPlace.Keyboard) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(BeamHeight)).then(
      if (lit) Modifier.testTag(SessionOverlayTags.Glow).semantics {
        this[SessionOverlayTags.GlowPlaceKey] = place
        this[SessionOverlayTags.GlowCeilingKey] = top
      } else Modifier,
    ),
    processing = lit && plan.processing,
    active = lit,
    edge = FluidDictationGlowEdge.Bottom,
    layer = FluidDictationGlowLayer.Under,
    darkTheme = darkTheme,
    reducedMotion = reducedMotion,
    ceiling = top,
  )
}

/**
 * La scheda della risposta: un pezzo di vetro sciolto sopra il campo, che nasce da lui. Tiene i tocchi (non chiude il pop-up) e
 * dentro ha [SessionCard] com'è: passi, conferme, errori, rimedi.
 */
@Composable
private fun AnswerPiece(
  backdrop: GlassBackdropState,
  darkTheme: Boolean,
  dense: Boolean,
  blind: Boolean,
  /** Non nasce: c'è e basta (movimento ridotto, o c'era già). */
  still: Boolean,
  /** I tasti stanno ancora scendendo: la scheda aspetta un attimo, o nascerebbe dietro il campo in viaggio. */
  afterKeys: Boolean,
  modifier: Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val born = remember { Animatable(if (still) 1f else 0f) }
  LaunchedEffect(born) {
    if (born.value == 1f) return@LaunchedEffect
    if (afterKeys) delay(CardWaitsMillis)
    born.animateTo(1f, FluidMotion.standard())
  }
  val shape = remember { ContinuousCornerShape(CardRadius) }
  Box(
    modifier.fillMaxWidth().testTag(SessionOverlayTags.Card)
      .graphicsLayer {
        val here = born.value
        alpha = here.coerceIn(0f, 1f)
        scaleX = 0.94f + 0.06f * here
        scaleY = scaleX
        translationY = (1f - here) * 56.dp.toPx()
        transformOrigin = TransformOrigin(0.5f, 1f)
        compositingStrategy = CompositingStrategy.ModulateAlpha
      }
      .glassSurface(state = backdrop, tint = GlassDefaults.modalTint(), shape = shape, role = GlassRole.Floating)
      .background(sessionVeil(darkTheme, dense, if (blind) BlindVeil else CardVeil), shape)
      .clip(shape)
      .pointerInput(Unit) { detectTapGestures { } },
    content = content,
  )
}

/** La Perla viva nel campo: dice lo stato, e toccata apre il menu. Due nodi separati: lo stato si annuncia, il tasto ha il suo nome. */
@Composable
private fun SessionPearl(state: AssistantState, level: () -> Float, announce: Boolean, onPlaced: (Rect) -> Unit, onMenu: () -> Unit) {
  Box(Modifier.size(48.dp).onGloballyPositioned { onPlaced(it.boundsInRoot()) }, contentAlignment = Alignment.Center) {
    AriaSessionMark(live = state, level = level, announce = announce)
    Box(
      Modifier.matchParentSize().testTag(SessionOverlayTags.Menu)
        // Lo strato è vuoto (la Perla sta sotto): il fuoco della tastiera fisica si vede solo con una sua sagoma.
        .fluidPressable(onClick = onMenu, role = Role.Button, focusShape = FluidCapsuleShape).semantics { contentDescription = "Menu di Aria" },
    )
  }
}

/** Il menu della Perla: quello che stava nell'intestazione. Il modello, la chat intera nell'app, chiudi. */
@Composable
private fun SessionMenu(
  controller: SessionController,
  conversationId: Long?,
  onOpenKeys: () -> Unit,
  visible: Boolean,
  origin: () -> Rect?,
  onDismiss: () -> Unit,
  onExpand: () -> Unit,
  onClose: () -> Unit,
) {
  val openModels = remember { arrayOf<() -> Unit>({}) }
  // Sempre montato: il foglio dei modelli si apre anche da solo, quando la foto allegata chiede un modello che la legga.
  SessionModelControl(controller, conversationId, onOpenKeys, launcher = { open -> SideEffect { openModels[0] = open } })
  val models by controller.modelSelection.state.collectAsStateWithLifecycle()
  val catalogues by controller.modelSelection.catalogues.collectAsStateWithLifecycle()
  val identity = models.selected(conversationId)?.identity
  FluidGlassModalPortal(
    visible = visible, onDismissRequest = onDismiss, origin = origin, presentation = FluidGlassModalPresentation.Popover,
    paneTitle = "Menu di Aria", compactAdaptation = FluidCompactAdaptation.Popover, mode = FluidPresentationMode.Parallel,
    outsideTouch = FluidOutsideTouch.Dismiss,
  ) {
    Column(Modifier.width(288.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
      MenuRow(
        label = "Modello", detail = identity?.let { modelName(it, catalogues) } ?: "Configura un modello",
        leading = { ModelMark(identity) }, trailing = Icons.Rounded.ChevronRight,
      ) { onDismiss(); openModels[0]() }
      MenuDivider()
      MenuRow(icon = Icons.Rounded.OpenInFull, label = "Apri in PampAI", onClick = onExpand)
      MenuRow(icon = Icons.Rounded.Close, label = "Chiudi", onClick = onClose)
    }
  }
}

/**
 * Gli allegati in attesa, dentro il campo e sopra il testo: le foto in miniatura, i documenti con l'icona e il
 * nome ([SessionTile]). Si tolgono solo dalla X, che ha il suo bersaglio di 48 dp e il suo nome per TalkBack; sporge sopra la
 * foto, da qui il margine in alto.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionAttachments(attachments: List<PendingAttachment>, onRemove: (PendingAttachment) -> Unit, shot: PendingAttachment?, flight: PageFlight, leaving: Boolean) {
  // Un allegato si riconosce da se stesso: due con lo stesso nome restano due, anche togliendone uno.
  val keys = remember(attachments) {
    val seen = HashMap<Int, Int>()
    attachments.map { val id = System.identityHashCode(it); "$id-${seen.merge(id, 1, Int::plus)}" }
  }
  // L'ultimo aggiunto lo porta in vista la fila: fuori schermo, in una fila pigra, non c'e' ancora e non puo' farlo da se'.
  val row = rememberLazyListState()
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  var shown by remember { mutableIntStateOf(0) }
  LaunchedEffect(attachments.size) {
    val before = shown
    shown = attachments.size
    when {
      attachments.size <= before -> Unit
      before == 0 || reducedMotion -> row.scrollToItem(attachments.lastIndex)
      else -> row.animateScrollToItem(attachments.lastIndex)
    }
  }
  // Un riquadro si porta in vista appena disegnato, e qui si ridisegna ogni volta che rientra: sposterebbe la fila sotto il dito.
  // Lo si ascolta solo quando la tastiera lo sceglie.
  var focused by remember { mutableStateOf(false) }
  val onlyFocus = remember {
    object : BringIntoViewSpec {
      override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (focused) super.calculateScrollDistance(offset, size, containerSize) else 0f
    }
  }
  CompositionLocalProvider(LocalBringIntoViewSpec provides onlyFocus) {
    LazyRow(
      state = row,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      contentPadding = PaddingValues(start = TrayInset, end = TrayInset, top = PhotoRemoveRoom),
      // Mentre si richiudono sono solo un disegno: niente X da toccare, niente nomi per TalkBack.
      modifier = Modifier.fillMaxWidth().height(TrayHeight).onFocusChanged { focused = it.hasFocus }.then(if (leaving) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
      itemsIndexed(attachments, key = { index, _ -> keys[index] }) { index, attachment ->
        val photo = rememberAttachmentPhoto(attachment, PhotoHeight)
        val arrives = attachment === shot
        SessionTile(
          attachment.name, Modifier.landing(arrives, flight, trailing = PhotoRemoveRoom), onRemove = { if (!leaving) onRemove(attachment) },
          // La X spunta quando la foto si è posata.
          badge = { !arrives || flight.landed },
        ) {
          if (photo?.readable == true) {
            Box(Modifier.size(PhotoHeight * (photo.ratio ?: 1f).coerceIn(0.75f, 1.6f), PhotoHeight).semantics { contentDescription = attachment.name }) {
              photo.image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
            }
          } else {
            Row(Modifier.widthIn(max = 184.dp).fillMaxHeight().padding(start = 12.dp, end = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
              Icon(if (photo == null) Icons.Rounded.Description else Icons.Rounded.BrokenImage, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
              Text(attachment.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}

/**
 * Un allegato dentro il campo: più alto di quelli della chat perché uno schermo si riconosca, con un filo attorno (una pagina
 * bianca sul campo bianco sparirebbe) e la X **sull'angolo**, non sopra la foto. Il bersaglio di 48 dp sta a cavallo dell'angolo.
 */
@Composable
private fun SessionTile(name: String, modifier: Modifier, onRemove: () -> Unit, badge: () -> Boolean, content: @Composable () -> Unit) {
  val shape = remember { ContinuousCornerShape(PhotoRadius) }
  val scheme = MaterialTheme.colorScheme
  val still = LocalFluidMotionPolicy.current.reducedMotion
  Box(modifier.height(PhotoHeight).testTag(ATTACHMENT_TAG).semantics { isTraversalGroup = true }) {
    Box(Modifier.padding(end = PhotoRemoveRoom).height(PhotoHeight).clip(shape).background(scheme.onSurface.copy(alpha = 0.05f))) {
      content()
      Box(Modifier.matchParentSize().border(1.dp, scheme.onSurface.copy(alpha = 0.16f), shape))
    }
    Box(
      Modifier.align(Alignment.TopEnd).offset(y = -PhotoRemoveRoom).size(48.dp).fluidPressable(onClick = onRemove, role = Role.Button, focusShape = FluidCapsuleShape)
        .semantics { contentDescription = "Togli $name" },
      contentAlignment = Alignment.Center,
    ) {
      val pop by animateFloatAsState(if (badge()) 1f else 0f, if (still) snap() else FluidMotion.fluid(), label = "X della foto")
      RemoveBadge(22.dp, Modifier.graphicsLayer { scaleX = pop; scaleY = pop; alpha = pop.coerceIn(0f, 1f) })
    }
  }
}

/** La X che toglie una foto: un disco scuro staccato dalla foto da un filo del colore del campo. */
@Composable
private fun RemoveBadge(size: Dp, modifier: Modifier = Modifier) {
  val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  Box(
    modifier.size(size + 4.dp).background(if (dark) FieldAura.FillDark else FieldAura.FillLight, FluidCapsuleShape).padding(2.dp)
      .background(if (dark) Color(0xFF5A5870) else Color(0xFF2A2D3A), FluidCapsuleShape),
    contentAlignment = Alignment.Center,
  ) { Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.62f)) }
}

/** La miniatura dello schermo appena allegato: dice dov'è, e si vede quando la pagina in volo ci si è posata. */
@Composable
private fun Modifier.landing(arrives: Boolean, flight: PageFlight, trailing: Dp): Modifier {
  if (!arrives) return this
  val room = with(LocalDensity.current) { trailing.toPx() }
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  return onGloballyPositioned {
    // Per intero, anche mentre il campo la sta ancora scoprendo.
    val at = Rect(it.positionInRoot(), it.size.toSize())
    flight.target = if (rtl) Rect(at.left + room, at.top, at.right, at.bottom) else Rect(at.left, at.top, at.right - room, at.bottom)
  }.graphicsLayer { alpha = if (flight.landed) 1f else 0f }
}

/** Gli stessi allegati quando non c'è posto sopra il testo: miniature in riga col campo, che si tolgono toccandole (48 dp). */
@Composable
private fun SessionMiniatures(attachments: List<PendingAttachment>, onRemove: (PendingAttachment) -> Unit, shot: PendingAttachment?, flight: PageFlight) {
  Row(Modifier.widthIn(max = 156.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
    attachments.forEach { attachment ->
      val photo = rememberAttachmentPhoto(attachment)
      Box(
        Modifier.size(48.dp).testTag(ATTACHMENT_TAG).fluidPressable(onClick = { onRemove(attachment) }, role = Role.Button, focusShape = FluidCapsuleShape)
          .semantics { contentDescription = "Togli ${attachment.name}" },
        contentAlignment = Alignment.Center,
      ) {
        Box(
          Modifier.landing(attachment === shot, flight, trailing = 0.dp).size(40.dp).clip(ContinuousCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
          contentAlignment = Alignment.Center,
        ) {
          val image = photo?.image
          if (image != null) Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
          else if (photo?.readable != true) Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(20.dp))
          Box(Modifier.matchParentSize().border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f), ContinuousCornerShape(10.dp)))
        }
        RemoveBadge(17.dp, Modifier.align(Alignment.TopEnd))
      }
    }
  }
}

/**
 * Lo screenshot a tutto schermo. Disegnato a mano per un controllo solo: lo store lo ricicla alla
 * chiusura (`ScreenContextStore.clear`), e la composizione — ferma mentre la sessione e' nascosta —
 * lo tiene ancora in mano alla riapertura, finche' il suo raccoglitore non riparte. Se in quel giro
 * lo scrim che riparte da zero fa ridisegnare lo sfondo, una bitmap riciclata non va toccata.
 */
@Composable
private fun ScreenImage(bitmap: Bitmap) {
  val image = remember(bitmap) { bitmap.asImageBitmap() }
  Spacer(
    Modifier
      .fillMaxSize()
      .drawBehind {
        if (!bitmap.isRecycled) drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
      },
  )
}

/** Il bordo della porzione scelta: la pagina dentro resta com'è (il velo le gira attorno), con un filo bianco. */
@Composable
private fun SelectionMarquee(rect: Rect) {
  Canvas(Modifier.fillMaxSize()) {
    val corner = CornerRadius(minOf(PageScrimRadius.toPx(), minOf(rect.width, rect.height) / 2f))
    drawRoundRect(Color.White, rect.topLeft, rect.size, corner, style = Stroke(width = 2.dp.toPx()))
  }
}

/** Il velo sulla pagina, con un buco dove si sta scegliendo ([hole]). A zero non si registra niente: la seconda trappola del vetro. */
private fun Modifier.pageScrim(hole: Rect?, radius: Dp, amount: () -> Float): Modifier = drawBehind {
  val alpha = amount()
  if (alpha <= 0.004f) return@drawBehind
  if (hole == null || hole.width < 1f || hole.height < 1f) return@drawBehind drawRect(Color.Black, alpha = alpha)
  val corner = CornerRadius(minOf(radius.toPx(), minOf(hole.width, hole.height) / 2f))
  drawPath(
    Path().apply {
      fillType = PathFillType.EvenOdd
      addRect(Rect(Offset.Zero, size))
      addRoundRect(RoundRect(hole, corner))
    },
    Color.Black, alpha = alpha,
  )
}

private fun Rect.normalized(): Rect = Rect(minOf(left, right), minOf(top, bottom), maxOf(left, right), maxOf(top, bottom))

/** Il velo mentre si sceglie una porzione, e quello a riposo: nel tema scuro una pagina bianca abbaglierebbe, nel chiaro niente. */
private const val SelectingScrim = 0.45f
private const val RestScrimDark = 0.12f
private val PageScrimRadius = 14.dp

/** Il lampo della luce quando il pop-up si apre, e quanto ci mette ad andarsene. */
private const val FlashMillis = 1_100
private const val LeaveMillis = 190
private const val BubblesLeaveMillis = 90
private const val CardWaitsMillis = 130L
private const val LeaveGraceMillis = 700L
private const val TrayLeavesMillis = 600L

/** I margini dei pezzi: dai lati, dalla tastiera (o dal fondo), e fra l'uno e l'altro. */
private val PopupSide = 12.dp
private val PopupMargin = 8.dp
private val PieceGap = 10.dp
private val CardRadius = 28.dp

/**
 * La fila delle foto dentro il campo: 16 dp dal lato, 18 sopra per il bersaglio della X (48 dp col centro 6 dp dentro l'angolo),
 * la foto da 74, e 4 prima del testo.
 */
private val TrayInset = 16.dp
private val PhotoHeight = 74.dp
private val PhotoRadius = 12.dp
private val PhotoRemoveRoom = 18.dp
private val TrayHeight = PhotoRemoveRoom + PhotoHeight + 4.dp

/** Quanto sale la nebbia dietro il menu della Perla: le sue tre righe. */
private val MenuLift = 184.dp

/** Quanto sale la nebbia, a tastiera chiusa, mentre Aria ascolta o pensa. */
private val ThinkingLift = 72.dp

/** Quanto è alta la zona del fascio a tastiera chiusa. */
private val BeamHeight = 380.dp

/** Come il controller chiama la porzione scelta col dito. */
private const val CropName = "schermo-ritaglio.jpg"

/** Un rigo com'è disegnato: col testo grande Android ingrandisce l'interlinea quanto le lettere, non quanto i suoi sp. */
@Composable
private fun lineHeight(style: TextStyle): Dp = with(LocalDensity.current) {
  if (style.lineHeight.isSp) ceil(style.fontSize.toPx() * style.lineHeight.value / style.fontSize.value).toDp() else 0.dp
}

/** Lascia libero [below] sotto di sé: la colonna misura dall'alto, e chi sta sopra prenderebbe anche il posto del campo. */
private fun Modifier.leaving(below: Dp): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints.offset(vertical = -below.roundToPx()))
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Le righe del campo del pop-up: come nella chat, metà dello spazio resta alla risposta. */
@Composable
private fun popupFieldLines(height: Dp, tray: Boolean): Int {
  val line = MaterialTheme.typography.bodyLarge.lineHeight
  return with(LocalDensity.current) {
    fieldLinesBelowVeil(
      composerBottom = height.toPx(),
      veilBottom = 0f,
      pills = if (tray) TrayHeight.toPx() else 0f,
      fieldPadding = FIELD_VERTICAL_PADDING.toPx(),
      line = if (line.isSp) line.toPx() else 0f,
    )
  }
}

/**
 * Il selettore del modello nell'overlay, con i cataloghi e «Solo modelli gratuiti» come nella chat (F6b1, giro 2, punto 2).
 * Prima l'overlay non passava ne' i cataloghi ne' le impostazioni, e il catalogo completo mostrava i modelli a pagamento.
 * Con [launcher] il tasto lo mette chi chiama (2.0.2: la riga «Modello» nel menu della Perla).
 */
@Composable
internal fun SessionModelControl(
  controller: SessionController,
  conversationId: Long?,
  onOpenKeys: (() -> Unit)? = null,
  launcher: (@Composable (open: () -> Unit) -> Unit)? = null,
) {
  val settings = controller.aiSettings.collectAsStateWithLifecycle().value
  val catalogues = controller.modelSelection.catalogues.collectAsStateWithLifecycle().value
  dev.pampa.pampai.feature.assistant.chat.ExactModelControl(controller.modelSelection, conversationId, catalogues, onOpenKeys = onOpenKeys, settings = settings,
    activeAttempt = controller.activeAttempt, launcher = launcher)
}
