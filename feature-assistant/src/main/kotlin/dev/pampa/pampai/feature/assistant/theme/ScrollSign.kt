package dev.pampa.pampai.feature.assistant.theme

import androidx.compose.foundation.ScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Il segno che un riquadro scorre, da mettere prima di `verticalScroll(scroll)`: dove il testo continua sfuma, e a destra una
 * barretta dice quanto manca. Se tutto ci sta non disegna niente.
 *
 * @param outset quanto la barretta sta fuori dal bordo destro del riquadro, dove c'e' gia' margine.
 */
@Composable
fun Modifier.scrollSign(scroll: ScrollState, outset: Dp = 0.dp): Modifier {
  val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
  return drawWithContent {
    drawContent()
    if (!scroll.overflows) return@drawWithContent
    val width = BarWidth.toPx()
    val length = (size.height * size.height / (size.height + scroll.maxValue)).coerceIn(minOf(BarMinLength.toPx(), size.height), size.height)
    val top = (size.height - length) * scroll.value / scroll.maxValue
    drawRoundRect(ink, Offset(size.width + outset.toPx() - width, top), Size(width, length), CornerRadius(width / 2))
  }
    .graphicsLayer { compositingStrategy = if (scroll.overflows) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
      drawContent()
      if (!scroll.overflows) return@drawWithContent
      // Mai piu' di un quarto del riquadro: in uno basso la sola riga che si vede deve restare leggibile.
      val fade = minOf(FadeHeight.toPx(), size.height / 4)
      val above = (scroll.value / fade).coerceAtMost(1f)
      val below = ((scroll.maxValue - scroll.value) / fade).coerceAtMost(1f)
      if (above > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - above), Color.Black), 0f, fade), size = Size(size.width, fade), blendMode = BlendMode.DstIn)
      if (below > 0f) drawRect(
        Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - below)), size.height - fade, size.height),
        Offset(0f, size.height - fade), Size(size.width, fade), blendMode = BlendMode.DstIn,
      )
    }
}

/** Prima della prima misura `maxValue` e' infinito. */
private val ScrollState.overflows: Boolean get() = maxValue in 1 until Int.MAX_VALUE

private val BarWidth = 3.dp
private val BarMinLength = 20.dp
private val FadeHeight = 24.dp
