package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy

/**
 * F12.pampai.6c (C10, il campo) · La domanda che passa dal campo alla bolla con **un movimento solo**: quando una domanda
 * parte dal campo, la sua bolla appena comparsa sale dal basso (dalla parte del campo) fino al suo posto e si accende, con
 * la molla [FluidMotion.standard]. Con «Riduci movimento» la bolla e' subito al suo posto.
 *
 * La chat la arma all'invio ([arm], con gli id delle domande gia' viste); la prima bolla di una domanda nuova la prende
 * ([claim]) e nessun'altra: rigenerare, cambiare chat o rileggere non muovono niente.
 */
@Stable
internal class FieldRise {
  private var baseline: Set<Long>? by mutableStateOf(null)
  private var queuedBefore: Int? by mutableStateOf(null)

  /** Vero mentre una domanda partita dal campo aspetta la sua bolla. */
  val armed: Boolean get() = baseline != null

  /**
   * Una domanda e' partita dal campo: la prossima bolla nuova (con un id fuori da [seen]) sale dal campo. Con [queued] (le
   * domande gia' in coda, quando Aria lavora) la bolla che sale e' quella in coda, dopo quelle che c'erano.
   */
  fun arm(seen: Set<Long>, queued: Int? = null) {
    baseline = seen
    queuedBefore = queued
  }

  /** Niente piu' in volo (una chat diversa, l'invio rifiutato). */
  fun disarm() {
    baseline = null
    queuedBefore = null
  }

  /** La bolla della domanda [id] sale dal campo? Vero una volta sola, per la prima domanda nuova dopo [arm]. */
  fun claim(id: Long): Boolean {
    val seen = baseline ?: return false
    if (queuedBefore != null || id in seen) return false
    disarm()
    return true
  }

  /**
   * La bolla in coda al posto [index] sale dal campo? Vero una volta sola, per la prima arrivata dopo [arm]. Vale anche
   * per una chat nuova che aspetta un posto: alla partenza la sua bolla viva non risale.
   */
  fun claimQueued(index: Int): Boolean {
    if (baseline == null || index < (queuedBefore ?: 0)) return false
    disarm()
    return true
  }

  /** La domanda viva di una chat nuova (non ancora su disco): prende il movimento, e la sua riga salvata non lo rifa'. */
  fun claimLive(): Boolean {
    if (baseline == null || queuedBefore != null) return false
    // La riga che Room scrivera' per questa domanda e' la stessa bolla: non risale.
    disarm()
    return true
  }
}

/** Quanto sotto il suo posto parte la bolla: circa l'altezza del campo a riposo. */
internal val FieldRiseDistance: Dp = 56.dp

/** La molla del movimento: [FluidMotion.standard], o niente con «Riduci movimento». */
internal fun fieldRiseSpec(reduced: Boolean): AnimationSpec<Float> = if (reduced) snap() else FluidMotion.standard()

/** Quanto resta del movimento (1 al campo, 0 al suo posto): lo leggono le prove. */
internal val FieldRiseRemaining = SemanticsPropertyKey<Float>("FieldRiseRemaining")
private var SemanticsPropertyReceiver.fieldRiseRemaining by FieldRiseRemaining

/**
 * La bolla che sale dal campo ([rising]): parte [FieldRiseDistance] piu' in basso e trasparente, e arriva al suo posto con
 * un movimento solo ([fieldRiseSpec]). Il movimento e' nel disegno: la lista misura la bolla al suo posto da subito, e il
 * seguito della domanda in cima (`revealTurn`) non cambia.
 */
@Composable
internal fun Modifier.fieldRise(rising: Boolean): Modifier {
  if (!rising) return this
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val remaining = remember { Animatable(if (reduced) 0f else 1f) }
  LaunchedEffect(reduced) { remaining.animateTo(0f, fieldRiseSpec(reduced)) }
  return this
    .semantics { fieldRiseRemaining = remaining.value }
    .graphicsLayer {
      val left = remaining.value
      translationY = FieldRiseDistance.toPx() * left
      alpha = (1f - left).coerceIn(0f, 1f)
    }
}
