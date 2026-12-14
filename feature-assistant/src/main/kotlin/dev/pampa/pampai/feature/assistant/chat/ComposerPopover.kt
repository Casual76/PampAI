package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidOutsideTouch
import dev.antigravity.fluidengine.ui.fluid.FluidPresentationMode

/**
 * L'overlay di FluidScreen non entra nella registrazione del corpo. Ridisegnare quella
 * registrazione a tutto schermo per il velo del modale coprirebbe il campo e i suoi tasti.
 * Il popover parallelo rifrange soltanto la propria superficie e lascia il fuoco nel campo.
 * Dismiss consuma il primo gesto fuori, anche su Invio. L'item resta vivo fino al rientro.
 */
@Composable
internal fun <T : Any> ComposerPopover(
  item: T?,
  title: String,
  trigger: () -> Rect?,
  composer: () -> Rect?,
  onDismiss: () -> Unit,
  width: Dp = 304.dp,
  /** R38 (P-71) · Raggio facoltativo del popover (`32.dp` per il menu «+»); null usa il raggio di serie dell'engine. */
  popoverRadius: Dp? = null,
  content: @Composable (T) -> Unit,
) {
  val density = LocalDensity.current
  val gap = with(density) { 8.dp.toPx() }
  val statusTop = WindowInsets.statusBars.getTop(density)
  val screen = LocalWindowInfo.current.containerSize.height
  val nav = WindowInsets.navigationBars.getBottom(density)
  val ime = WindowInsets.ime.getBottom(density)
  val visibleBottom = screen - maxOf(nav, ime)
  val safeTop = statusTop + with(density) { 16.dp.toPx() }
  val height = remember { mutableIntStateOf(0) }

  // La R36 sceglie il lato guardando la finestra intera, anche dietro la tastiera.
  // Se sotto il punto di raccordo può ancora entrare il pannello, ancoriamo il suo
  // bordo superiore in base all'altezza misurata. La misura resta indipendente dall'ancora.
  fun placement(): Pair<Rect, Float>? {
    val button = trigger() ?: return null
    val bar = composer() ?: button
    val side = minOf(button.width, button.height) * 0.5f
    val left = button.center.x - side / 2f
    val below = bar.bottom + gap
    // Verifica 1 (chat, rilievo 2): sempre sopra la barra intera, mai sopra il «+» in fondo alla riga. In orizzontale con la
    // tastiera aperta e quattro righe di bozza lo spazio e' poco: il pannello si accorcia e scorre, la bozza resta in vista.
    val above = bar.top - gap
    val belowSpace = visibleBottom - below - 2 * gap
    val aboveSpace = above - safeTop
    if (belowSpace >= aboveSpace && belowSpace >= 2 * button.height && below + side <= (screen - nav) / 2f) {
      return Rect(left, below, left + side, below + side) to belowSpace
    }
    val pane = height.intValue.toFloat().takeIf { it > 0f } ?: aboveSpace
    val spaceBehind = screen - nav - above
    val needsTopAnchor = spaceBehind >= above - side || spaceBehind >= pane
    val y = if (needsTopAnchor) maxOf(safeTop, above - pane) else above - side
    return Rect(left, y, left + side, y + side) to aboveSpace
  }
  FluidGlassModalPortal(
    item = item,
    origin = { placement()?.first },
    onDismissRequest = onDismiss,
    paneTitle = title,
    presentation = FluidGlassModalPresentation.Popover,
    compactAdaptation = FluidCompactAdaptation.Popover,
    mode = FluidPresentationMode.Parallel,
    outsideTouch = FluidOutsideTouch.Dismiss,
    popoverRadius = popoverRadius,
  ) { shown ->
    val limit = placement()?.second
    val room = if (limit == null) androidx.compose.ui.unit.Dp.Unspecified
      else with(density) { limit.toDp().coerceAtLeast(56.dp) }
    Box(Modifier.width(width).heightIn(max = room)
      .onSizeChanged { height.intValue = it.height }.testTag("aria-composer-popover")) {
      content(shown)
    }
  }
}
