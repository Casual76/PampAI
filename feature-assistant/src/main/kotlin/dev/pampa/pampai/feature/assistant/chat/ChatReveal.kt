package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Giro 3 (N-T3 del collaudo sul Tab S9) · Una riga che si apre sotto il campo di scrittura diventa visibile: la pagina scorre
 * finche' il suo fondo sta sopra il campo. Il campo e' disegnato sopra la lista (l'`overlay` della `FluidScreen`), quindi
 * `bringIntoView` della lista non basta: per lei la parte coperta dal campo e' ancora «in vista».
 *
 * [limit] e' dove comincia il campo, in coordinate della radice (con i suoi 8 dp d'aria sopra la capsula). Con «Riduci
 * movimento» ([reveal] con `animated` falso) lo scorrimento e' un salto, senza animazione.
 */
@Stable
internal class ChatReveal(private val list: LazyListState, private val limit: () -> Float) {

  /** Fa scorrere la pagina perche' [bottom] (in coordinate della radice) stia sopra il campo. Niente se ci sta gia'. */
  suspend fun reveal(bottom: Float, animated: Boolean) {
    val over = bottom - limit()
    if (!over.isFinite() || over <= 0.5f) return
    if (animated) list.animateScrollBy(over, FluidMotion.pixels(FluidMotion.DampingChrome, FluidMotion.ResponseStandard)) else list.scrollBy(over)
  }
}

/** La [ChatReveal] della pagina della chat; null fuori dalla chat (le risposte di «Dalle app», le anteprime). */
internal val LocalChatReveal: ProvidableCompositionLocal<ChatReveal?> = staticCompositionLocalOf { null }

/**
 * Giro 3 (N-T3) · I due pezzi di una riga che si apre ([rememberRevealOnOpen]): [outer] va sul contenitore che si apre (quello
 * con l'altezza che si anima), [inner] sulla riga intera dentro di lui.
 */
internal class RevealOnOpen(val outer: Modifier, val inner: Modifier)

/**
 * Giro 3 (N-T3) · Quando [open] passa da chiuso ad aperto (un tocco, non la riga che torna aperta da sola dopo una rotazione),
 * finita l'apertura la pagina scorre finche' la riga intera sta sopra il campo ([LocalChatReveal]); con [reduced] («Riduci
 * movimento», niente apertura animata) subito, con un salto. Fuori dalla chat ([LocalChatReveal] null) non fa niente.
 */
@Composable
internal fun rememberRevealOnOpen(open: Boolean, key: Any, reduced: Boolean): RevealOnOpen {
  val revealer = LocalChatReveal.current
  val outerHeight = remember { mutableIntStateOf(0) }
  val innerHeight = remember { mutableIntStateOf(0) }
  val inner = remember { arrayOfNulls<LayoutCoordinates>(1) }
  val wasOpen = remember(key) { booleanArrayOf(open) }
  LaunchedEffect(open, key) {
    val justOpened = open && !wasOpen[0]
    wasOpen[0] = open
    if (!justOpened || revealer == null) return@LaunchedEffect
    // Un fotogramma: la riga aperta e' misurata. Poi la fine dell'apertura (l'altezza che si apre arriva a quella vera).
    withFrameNanos { }
    withTimeoutOrNull(1_500L) { snapshotFlow { innerHeight.intValue > 0 && outerHeight.intValue >= innerHeight.intValue }.first { it } }
    val coords = inner[0]?.takeIf { it.isAttached } ?: return@LaunchedEffect
    revealer.reveal(coords.positionInRoot().y + coords.size.height, animated = !reduced)
  }
  return remember {
    RevealOnOpen(
      outer = Modifier.onSizeChanged { outerHeight.intValue = it.height },
      inner = Modifier.onGloballyPositioned { inner[0] = it; innerHeight.intValue = it.size.height },
    )
  }
}
