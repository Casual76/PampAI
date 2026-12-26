package dev.pampa.pampai.feature.assistant.session

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Screenshot
import dev.antigravity.fluidengine.aiui.chat.FluidComposerPill
import dev.antigravity.fluidengine.aiui.chat.FluidGlassRoundButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlow
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowDefaults
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowEdge
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowLayer
import dev.antigravity.fluidengine.imelink.FluidVoiceCanvas
import dev.antigravity.fluidengine.imelink.rememberFluidImeLink
import dev.antigravity.fluidengine.imelink.rememberFluidVoiceLink
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationText
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.feature.assistant.chat.ATTACHMENT_TAG
import dev.pampa.pampai.feature.assistant.chat.AriaSessionMark
import dev.pampa.pampai.feature.assistant.chat.AttachmentTile
import dev.pampa.pampai.feature.assistant.chat.FIELD_VERTICAL_PADDING
import dev.pampa.pampai.feature.assistant.chat.ScreenAwake
import dev.pampa.pampai.feature.assistant.chat.fieldLinesBelowVeil
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.combine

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
  const val Sheet = "aria-session-sheet"
  const val ImeBacking = "aria-session-ime-backing"
  const val Glow = "aria-session-glow"
  const val WordsKeyboard = "aria-live-words-keyboard"
  const val WordsField = "aria-live-words-field"
  const val Open = "aria-session-open"

  /** Dove sta il fascio acceso, e il suo tetto (P7). */
  val GlowPlaceKey = SemanticsPropertyKey<GlowPlace>("AriaGlowPlace")
  val GlowCeilingKey = SemanticsPropertyKey<Dp>("AriaGlowCeiling")
}

/**
 * Il pop-up di Aria (F12.pampai.8a, «Il pop-up di Aria, rifatto»). La finestra è a tutta altezza e **non si
 * ridimensiona** con la tastiera (`SOFT_INPUT_ADJUST_NOTHING`): copre anche la zona dei tasti, così la Fluid Keyboard in
 * «modo Aria» può lasciarla a PampAI (P-80, K-14). Gli strati, dal fondo:
 *
 * 1. lo sfondo: screenshot, velo, ritaglio col dito (tocco fuori chiude);
 * 2. il foglio che continua sotto la tastiera (`top:0;seam:none`): `under[0]` al 92 % (Samsung), pieno con «Riduci
 *    trasparenza» o contrasto alto;
 * 3. il fascio della voce (P-78): sotto la tastiera trasparente, spento fino al `top` della zona dei tasti (P7); con la
 *    tastiera coprente nessun fascio di PampAI (P4); a tastiera chiusa dal fondo, anche mentre Aria elabora;
 * 4. il foglio del pop-up: la Perla viva, «Aria», il modello, «Apri», chiudi; la risposta; la nota; le parole dal vivo
 *    (ripiego P4) o le bolle dei suggerimenti; gli allegati; il campo collegato alla tastiera;
 * 5. le parole dal vivo nella zona dei tasti (K-14), quando la tastiera la lascia a PampAI.
 *
 * Expansion only transfers the current conversation ID. The screenshot/crop background stays outside the panel; only
 * the answer scrolls internally.
 *
 * @param testWindow solo per le prove: la finestra e la tastiera al posto di quelle vere.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PampaiSessionOverlay(controller: SessionController, actions: SessionActions, testWindow: SessionWindowGeometry? = null) {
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
  // Stati di snapshot, non flussi: al primo fotogramma sono gia' quelli dell'apparizione corrente.
  val openKeys: () -> Unit = { actions.chip(AnswerChip(AriaChips.SETTINGS, "chiavi")) }
  val shownStamp = controller.shownStamp
  val freshStamp = controller.freshStamp
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  // Samsung (niente sfocatura fra finestre): il foglio al 92 %; pieno con «Riduci trasparenza» o contrasto alto.
  val dense = currentFluidReduceTransparency() || LocalFluidSystemContrast.current >= FluidSystemContrast.High
  val density = LocalDensity.current
  val view = LocalView.current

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
  val listening = state is AssistantState.Listening
  ScreenAwake(listening = listening, speaking = speaking, signs = { controller.voiceSigns })
  // Il livello alla tastiera solo in ascolto: il modulo lo limita a 20 al secondo.
  LaunchedEffect(listening, voiceLink) { if (listening) controller.micLevel.collect { bridge.level(it.level) } }

  // --- La zona dei tasti (K-14): dove la tastiera trasparente lascia disegnare e toccare PampAI ---
  var measured by remember { mutableStateOf(SessionWindowGeometry.Unknown) }
  val geometry = testWindow ?: measured
  val testIme = testWindow?.imeBottom
  val imeInsets = WindowInsets.ime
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

  val backdrop = rememberGlassBackdrop()
  // Lo scrim riparte da zero a ogni apparizione partita da nascosta (e' questo il suo "reset alla
  // chiusura": mentre e' nascosta la composizione e' ferma e non vedrebbe niente). Una seconda
  // pressione a overlay aperto non cambia [freshStamp], e lo sfondo non lampeggia. Si legge solo
  // nel disegno: la sua dissolvenza non ricompone l'overlay.
  val scrim = remember(freshStamp) { Animatable(0f) }
  LaunchedEffect(scrim) {
    if (reducedMotion) scrim.snapTo(ScrimAlpha) else scrim.animateTo(ScrimAlpha, FluidMotion.smooth())
  }
  var selection by remember { mutableStateOf<Rect?>(null) }

  Box(
    Modifier
      .fillMaxSize()
      .onGloballyPositioned { coords -> if (testWindow == null) measured = SessionWindowGeometry.of(coords, view.context) }
      // Il layer serve al cancello: la lettura di [SessionController.freshStamp] dentro il disegno
      // e' osservata da lui, quindi la scrittura in `onShow` lo invalida subito.
      .graphicsLayer { }
      .drawWithContent { if (shownStamp >= controller.freshStamp) drawContent() },
  ) {
    // 1. Lo sfondo: cio' che il vetro guarda. Lo screenshot e' identico a cio' che c'e' sotto la
    //    finestra, ma solo cosi' la barra ha qualcosa da rifrangere; senza, il vetro e' una tinta.
    Box(
      Modifier
        .fillMaxSize()
        // Mai congelato. Una registrazione sola per apparizione partiva prima che lo screenshot fosse
        // disegnato, e il vetro non aveva niente da sfocare: dietro la card si leggevano le etichette
        // delle icone della home. Il costo e' piccolo: questo nodo si ridisegna solo quando cambiano
        // screenshot, scrim o selezione, non quando si muovono la barra o la card.
        .glassBackdropSource(backdrop)
        .pointerInput(screen.screenshot != null) {
          detectTapGestures(onTap = { if (!controller.selecting.value) actions.hide() else controller.selecting.value = false })
        }
        .pointerInput(screen.screenshot != null) {
          if (screen.screenshot == null) return@pointerInput
          detectDragGestures(
            onDragStart = { start ->
              controller.selecting.value = true
              selection = Rect(start, Size.Zero)
            },
            onDrag = { change, _ ->
              val current = selection ?: return@detectDragGestures
              selection = Rect(current.topLeft, change.position)
              change.consume()
            },
            onDragEnd = {
              val rect = selection?.normalized()
              selection = null
              controller.selecting.value = false
              if (rect != null) controller.attachCrop(android.graphics.Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt()))
            },
            onDragCancel = {
              selection = null
              controller.selecting.value = false
            },
          )
        },
    ) {
      screen.screenshot?.let { ScreenImage(it) }
      Box(
        Modifier
          .fillMaxSize()
          .drawBehind {
            val amount = scrim.value
            // A zero non si registra niente: la seconda trappola del vetro in movimento.
            if (amount > 0.004f) drawRect(Color.Black, alpha = amount)
          },
      )
      selection?.normalized()?.let { rect -> SelectionMarquee(rect, MaterialTheme.colorScheme.primary) }
    }

    // 2. Il foglio che continua sotto la tastiera, senza cucitura: sotto la tastiera trasparente c'e' sempre `under[0]`,
    //    anche sui Samsung senza sfocatura fra finestre. Prende i tocchi che la tastiera lascia passare (la zona dei
    //    tasti in dettatura): non devono chiudere il pop-up. C-3: sul dispositivo vero resta montato su `WindowInsets.ime`
    //    (altezza 0 a tastiera chiusa) cosi' segue dolcemente anche la discesa della tastiera senza sparire di colpo.
    if (!selecting && (testIme == null || testIme > 0)) {
      val height = if (testIme != null) Modifier.height(with(density) { testIme.toDp() }) else Modifier.windowInsetsBottomHeight(WindowInsets.ime)
      Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(height)
          .background(AriaKeyboardLook.sheetBackingColor(darkTheme, opaque = dense))
          .pointerInput(Unit) { detectTapGestures { } }
          .then(if (imeVisible) Modifier.testTag(SessionOverlayTags.ImeBacking) else Modifier),
      )
    }

    // 3. Il fascio della voce di Aria sotto la tastiera trasparente (P-78, P7): spento fino al `top` della zona dei tasti.
    //    A tastiera chiusa (`GlowPlace.Sheet`) il fascio sta invece dentro il foglio (Strato 4, B-3) sopra lo sfondo al 92 %.
    if (!selecting) {
      val keyboardGlow = plan.glow == GlowPlace.Keyboard && canvasZone != null
      val ceiling = if (keyboardGlow) with(density) { canvasZone!!.topPx.toDp() } else Dp.Unspecified
      FluidDictationGlow(
        level = { controller.micLevel.value.level },
        modifier = Modifier.fillMaxSize().then(
          if (keyboardGlow) Modifier.testTag(SessionOverlayTags.Glow).semantics {
            this[SessionOverlayTags.GlowPlaceKey] = GlowPlace.Keyboard
            this[SessionOverlayTags.GlowCeilingKey] = ceiling
          } else Modifier,
        ),
        processing = keyboardGlow && plan.processing,
        active = keyboardGlow,
        edge = FluidDictationGlowEdge.Bottom,
        layer = FluidDictationGlowLayer.Under,
        darkTheme = darkTheme,
        reducedMotion = reducedMotion,
        ceiling = ceiling,
      )
    }

    // 4. Il foglio del pop-up: sopra la tastiera, fuso con lei (angoli bassi a zero, nessun margine) quando e' aperta.
    //    C-3: sul dispositivo vero usa sempre `ime union navigationBars`, cosi' accompagna senza salti anche la chiusura.
    val anchor = when {
      testIme != null && testIme > 0 -> Modifier.padding(bottom = with(density) { testIme.toDp() })
      testIme != null -> Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp)
      imeVisible -> Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
      else -> Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(horizontal = 12.dp, vertical = 10.dp)
    }
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(anchor)) {
      val availableHeight = maxHeight
      val live = state.takeIf { it != AssistantState.Idle }
      val shownMessages = remember(messages, conversationId) { messages.filter { it.conversationId == conversationId } }
      val shownRuns = remember(runs, conversationId) { runs.filter { it.conversationId == conversationId } }
      val exchange = remember(shownMessages, shownRuns, live) { currentExchange(shownMessages, shownRuns, live) }
      val suggestions = remember(screen, connected, locked) { SessionSuggestions.build(screen, connected, locked) }
      val sheetShape = if (imeVisible) {
        ContinuousCornerShape(topStart = FluidRadius.Sheet, topEnd = FluidRadius.Sheet)
      } else {
        ContinuousCornerShape(FluidRadius.Sheet)
      }
      val sheetGlow = !selecting && plan.glow == GlowPlace.Sheet
      val sheetGlowStyle = remember(imeVisible) {
        FluidDictationGlowDefaults.Style.copy(cornerRadius = if (imeVisible) 0.dp else FluidRadius.Sheet)
      }
      // N-3: evita doppioni con `ExchangeHeader` (ora liveRegion) e garantisce annunci anche dal secondo turno.
      val cardShowsStatus = exchange != null && live?.forCard() != null &&
        (live.isBusy || live is AssistantState.Failed || live is AssistantState.Cancelled)
      // D4 · Poco posto (telefono girato, tastiera, testo grande): prima il campo con un rigo e i suoi tasti, poi il resto. Se
      // intestazione e allegati non ci stanno sopra, si stringono in una riga sola.
      val sheetHeight = availableHeight * SheetHeightShare
      val barHeight = sheetBarHeight()
      val headerHeight = sheetHeaderHeight()
      val attachmentsHeight = if (attachments.isEmpty()) 0.dp else SheetAttachmentsHeight
      val tight = headerHeight + attachmentsHeight + barHeight > sheetHeight
      val aboveBar = Modifier.leaving(barHeight + if (tight) 0.dp else attachmentsHeight)
      Box(
        Modifier.align(Alignment.BottomCenter).fluidReadingWidth(max = 640.dp).fillMaxWidth().heightIn(max = maxOf(sheetHeight, SheetTightHeaderHeight + barHeight))
          .testTag(SessionOverlayTags.Sheet)
          .graphicsLayer { alpha = if (selecting) 0f else 1f }
          .pointerInput(selecting) {
            if (selecting) awaitPointerEventScope {
              while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() }
            }
          }
          .glassSurface(state = backdrop, tint = GlassDefaults.modalTint(), shape = sheetShape, role = GlassRole.Floating)
          .background(AriaKeyboardLook.sheetBackingColor(darkTheme, opaque = dense), sheetShape)
          .clip(sheetShape),
      ) {
        // B-3: a tastiera chiusa il fascio P-78 sta sopra lo sfondo 92–100 % del foglio e sotto il suo contenuto.
        FluidDictationGlow(
          level = { controller.micLevel.value.level },
          modifier = Modifier.fillMaxWidth().then(
            if (sheetGlow) Modifier.testTag(SessionOverlayTags.Glow).semantics {
              this[SessionOverlayTags.GlowPlaceKey] = GlowPlace.Sheet
              this[SessionOverlayTags.GlowCeilingKey] = Dp.Unspecified
            } else Modifier,
          ),
          processing = sheetGlow && plan.processing,
          active = sheetGlow,
          edge = FluidDictationGlowEdge.Bottom,
          layer = FluidDictationGlowLayer.Under,
          style = sheetGlowStyle,
          darkTheme = darkTheme,
          reducedMotion = reducedMotion,
        ) {
          Column(Modifier.fillMaxWidth()) {
            SessionHeader(controller, actions, openKeys, backdrop, state, conversationId, announce = !cardShowsStatus,
              modifier = aboveBar, tight = tight, attachments = if (tight) attachments else emptyList())
            if (exchange != null) {
              Box(Modifier.weight(1f, fill = false)) {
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
                  remedies = SessionRemedies(onRetry = controller::retry, onOpenKeys = openKeys))
              }
            }
            SessionNotice(notice, live.takeUnless { exchange.alreadySays(it) }, controller::dismissNotice, actions.openAssistSettings,
              // Se non ci sta tutta scorre: il suo tasto si raggiunge lo stesso.
              aboveBar.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), openKeys)
            when {
              // P4 · Le parole dal vivo nel pop-up, sopra il campo: tastiera coprente, incognito, vecchia o chiusa.
              plan.words == WordsPlace.AboveField -> FluidLiveDictationText(
                text = partial.orEmpty(),
                haloColor = AriaKeyboardLook.sheetColor(darkTheme),
                onCommit = { bridge.commit() },
                modifier = aboveBar.then(if (tight) Modifier.clipToBounds() else Modifier)
                  .fillMaxWidth().padding(horizontal = 12.dp).testTag(SessionOverlayTags.WordsField),
                colors = AriaKeyboardLook.liveDictationColors(darkTheme),
                enabled = !partial.isNullOrBlank(),
                reducedMotion = reducedMotion,
              )
              // Sotto un errore no: su uno schermo basso spingerebbero fuori il campo. E nemmeno se non ci stanno intere.
              !locked && exchange == null && !state.isBusy && live !is AssistantState.Failed && draft.isBlank() && attachments.isEmpty() && suggestions.isNotEmpty() &&
                headerHeight + SheetSuggestionsHeight + barHeight <= sheetHeight ->
                SessionSuggestionsRow(suggestions, onAsk = { prompt -> controller.ask(prompt) }, modifier = aboveBar.padding(horizontal = 8.dp, vertical = 4.dp))
            }
            if (attachments.isNotEmpty() && !tight) SessionAttachments(attachments, controller::removeAttachment, Modifier.leaving(barHeight))
            Box(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
              SessionBar(preparingVoice = controller.preparingVoice.collectAsStateWithLifecycle().value, text = draft,
                currentText = { controller.draft.value }, onTextChange = controller::editDraft, stamp = shownStamp,
                state = state, textMode = textMode, speaking = speaking, hasAttachments = attachments.isNotEmpty(),
                backdrop = backdrop, micLevel = controller.micLevel, onAsk = controller::askPrepared,
                onVoice = controller::startVoice, onStopVoice = controller::stopVoice, onStop = { controller.cancel(shown) },
                onStopSpeaking = controller::stopSpeaking, onAttachScreen = { controller.attachScreen() },
                imeLink = imeLink, onDictate = { bridge.dictateFromField() }, keyboardOpen = imeVisible,
                maxLines = sheetFieldLines(sheetHeight, attachments.isNotEmpty()), preparingLine = !tight)
            }
          }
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

    if (selecting) {
      Text(
        "Trascina per scegliere la porzione di schermo",
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
      )
    }
  }
}

/**
 * L'intestazione del foglio: **la Perla viva** (l'unica animata della finestra, dallo stato dell'assistente e col livello
 * della voce), «Aria», il modello (PA-06: «Solo modelli gratuiti» come nella chat), «Apri» nell'app e chiudi. I bersagli
 * sono di 48 dp e le parole stanno su una riga anche col testo al 200 %.
 *
 * Con poco posto ([tight]) è alta solo quei 48 dp, e gli [attachments] stanno qui, al posto della parola «Aria».
 */
@Composable
private fun SessionHeader(
  controller: SessionController,
  actions: SessionActions,
  onOpenKeys: () -> Unit,
  backdrop: GlassBackdropState,
  state: AssistantState,
  conversationId: Long?,
  announce: Boolean,
  modifier: Modifier,
  tight: Boolean,
  attachments: List<PendingAttachment>,
) {
  Row(modifier.fillMaxWidth().then(if (tight) Modifier.heightIn(max = SheetTightHeaderHeight) else Modifier)
    .padding(start = 16.dp, end = 8.dp, top = if (tight) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
    AriaSessionMark(live = state, level = { controller.micLevel.value.level }, announce = announce)
    Spacer(Modifier.width(10.dp))
    if (attachments.isEmpty()) {
      Text("Aria", style = MaterialTheme.typography.titleSmall, maxLines = 1)
      Spacer(Modifier.width(8.dp))
    }
    // Il modello prende lo spazio che resta: «Apri» e «Chiudi» tengono i loro 48 dp anche col testo al 200 %.
    Box(Modifier.weight(1f)) { SessionModelControl(controller, conversationId, onOpenKeys) }
    if (attachments.isNotEmpty()) SessionAttachmentPills(attachments, controller::removeAttachment, Modifier.weight(2f))
    // N-3: un solo nodo semantico «Continua nell'app» senza leggere due volte «Apri».
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
        .testTag(SessionOverlayTags.Open)
        .fluidPressable(onClick = { actions.expand(controller.conversationId.value) }, role = Role.Button)
        .semantics(mergeDescendants = true) { contentDescription = "Continua nell'app" }
        .padding(horizontal = 12.dp, vertical = if (tight) 0.dp else 14.dp),
    ) {
      Text(
        "Apri",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clearAndSetSemantics { },
      )
    }
    FluidGlassRoundButton(Icons.Rounded.Close, "Chiudi Aria", backdrop,
      modifier = Modifier.size(48.dp), onClick = actions.hide)
  }
}

/**
 * Gli allegati in attesa, sopra la barra: gli stessi riquadri della chat ([AttachmentTile]). Si tolgono solo dalla X, che ha il
 * suo bersaglio di 48 dp e il suo nome per TalkBack; sporge sopra il riquadro, da qui il margine in alto.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionAttachments(attachments: List<PendingAttachment>, onRemove: (Int) -> Unit, modifier: Modifier) {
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
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 16.dp),
      modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus },
    ) {
      itemsIndexed(attachments, key = { index, _ -> keys[index] }) { index, attachment ->
        AttachmentTile(attachment, onRemove = { onRemove(index) }, onOpen = null)
      }
    }
  }
}

/** Gli stessi allegati quando non c'è posto per i riquadri: le pillole della chat, che si tolgono toccandole (48 dp). */
@Composable
private fun SessionAttachmentPills(attachments: List<PendingAttachment>, onRemove: (Int) -> Unit, modifier: Modifier) {
  // La pillola è disegnata alta 40 dp e il suo bersaglio esce sopra e sotto: la riga che scorre deve lasciargli i suoi 48.
  Row(modifier.heightIn(min = 48.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically) {
    attachments.forEachIndexed { index, attachment ->
      FluidComposerPill(
        if (attachment.kind == AttachmentKind.IMAGE) Icons.Rounded.Screenshot else Icons.Rounded.Description,
        attachment.name,
        onClick = { onRemove(index) },
        removeDescription = "Togli ${attachment.name}",
        modifier = Modifier.testTag(ATTACHMENT_TAG),
      )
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

/** Il rettangolo della selezione: un buco chiaro nello scrim e un bordo del colore primario. */
@Composable
private fun SelectionMarquee(rect: Rect, colour: Color) {
  Canvas(Modifier.fillMaxSize()) {
    drawRect(color = Color.White.copy(alpha = 0.18f), topLeft = rect.topLeft, size = rect.size)
    drawRect(color = colour, topLeft = rect.topLeft, size = rect.size, style = Stroke(width = 2.dp.toPx()))
  }
}

private fun Rect.normalized(): Rect = Rect(minOf(left, right), minOf(top, bottom), maxOf(left, right), maxOf(top, bottom))

private const val ScrimAlpha = 0.45f

/** Quanto dello spazio libero può prendere il foglio. */
private const val SheetHeightShare = 0.85f

/** L'intestazione del foglio e la fila degli allegati, per contare le righe del campo. */
private val SheetHeaderHeight = 56.dp
private val SheetAttachmentsHeight = 80.dp

/** L'intestazione stretta (i suoi tasti e basta) e la fila dei suggerimenti coi suoi margini. */
private val SheetTightHeaderHeight = 48.dp
private val SheetSuggestionsHeight = 56.dp

/** Quanto è alta l'intestazione quando c'è posto: «Apri» coi suoi margini, e i 4 dp sopra. */
@Composable
private fun sheetHeaderHeight(): Dp = 4.dp + maxOf(48.dp, lineHeight(MaterialTheme.typography.labelLarge) + 28.dp)

/** La barra col campo a un rigo, margini compresi: quello che resta sempre. */
@Composable
private fun sheetBarHeight(): Dp = 16.dp + maxOf(48.dp, lineHeight(MaterialTheme.typography.bodyLarge) + FIELD_VERTICAL_PADDING)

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

/** Le righe del campo del pop-up: come nella chat, metà del foglio resta alla risposta. */
@Composable
private fun sheetFieldLines(sheetHeight: Dp, attachments: Boolean): Int {
  val line = MaterialTheme.typography.bodyLarge.lineHeight
  return with(LocalDensity.current) {
    fieldLinesBelowVeil(
      composerBottom = sheetHeight.toPx(),
      veilBottom = SheetHeaderHeight.toPx(),
      pills = if (attachments) SheetAttachmentsHeight.toPx() else 0f,
      fieldPadding = FIELD_VERTICAL_PADDING.toPx(),
      line = if (line.isSp) line.toPx() else 0f,
    )
  }
}

/**
 * Il selettore del modello nell'overlay, con i cataloghi e «Solo modelli gratuiti» come nella chat (F6b1, giro 2, punto 2).
 * Prima l'overlay non passava ne' i cataloghi ne' le impostazioni, e il catalogo completo mostrava i modelli a pagamento.
 */
@Composable
internal fun SessionModelControl(controller: SessionController, conversationId: Long?, onOpenKeys: (() -> Unit)? = null) {
  val settings = controller.aiSettings.collectAsStateWithLifecycle().value
  val catalogues = controller.modelSelection.catalogues.collectAsStateWithLifecycle().value
  dev.pampa.pampai.feature.assistant.chat.ExactModelControl(controller.modelSelection, conversationId, catalogues, onOpenKeys = onOpenKeys, settings = settings, activeAttempt = controller.activeAttempt)
}
