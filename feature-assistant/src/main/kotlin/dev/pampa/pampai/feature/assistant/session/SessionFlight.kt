package dev.pampa.pampai.feature.assistant.session

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 2.0.2 · Lo schermo allegato si stacca dalla pagina, rimpicciolisce e va a posarsi nel campo: si vede **che cosa** si è
 * allegato e **dov'è finito**. Parte da tutta la pagina, o dalla porzione scelta col dito ([from], in px della finestra), e
 * arriva dove sta la sua miniatura ([target]). Finché vola, la miniatura aspetta ([landed]).
 */
@Stable
internal class PageFlight(val from: Rect?, flies: Boolean) {
  val progress = Animatable(if (flies) 0f else 1f)

  /** Dove si posa: la miniatura nel campo, appena misurata. */
  var target by mutableStateOf<Rect?>(null)

  val landed: Boolean by derivedStateOf { progress.value >= LandedAt }

  suspend fun fly() {
    if (progress.value >= 1f) return
    // La miniatura si misura al primo fotogramma; se non arriva (niente posto) si salta il volo e si vede lei.
    repeat(FramesToWait) { if (target == null) withFrameNanos { } }
    if (target != null) progress.animateTo(1f, FluidMotion.smooth())
    progress.snapTo(1f)
  }

  private companion object {
    const val LandedAt = 0.985f
    const val FramesToWait = 12
  }
}

/**
 * Il volo dell'ultimo schermo allegato. Vola solo quello aggiunto **adesso**: riaprendo il pop-up con la foto già nel campo, o
 * con [enabled] falso (movimento ridotto, niente screenshot), la miniatura c'è e basta.
 */
@Composable
internal fun rememberPageFlight(shot: PendingAttachment?, from: Rect?, enabled: Boolean): PageFlight {
  val seen = remember { arrayOf(shot) }
  val flight = remember(shot) { PageFlight(from, flies = enabled && shot != null && shot !== seen[0]).also { seen[0] = shot } }
  LaunchedEffect(flight) { flight.fly() }
  return flight
}

/** La pagina in volo, sopra tutto. Non prende tocchi. */
@Composable
internal fun PageInFlight(flight: PageFlight, page: Bitmap?) {
  if (page == null || flight.landed) return
  Spacer(
    Modifier.fillMaxSize().drawWithCache {
      val picture = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
      val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; maskFilter = BlurMaskFilter(22.dp.toPx(), BlurMaskFilter.Blur.NORMAL) }
      val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.dp.toPx(); color = 0x66FFFFFF }
      val clip = Path()
      onDrawBehind {
        val to = flight.target ?: return@onDrawBehind
        if (page.isRecycled) return@onDrawBehind
        val start = flight.from ?: Rect(0f, 0f, size.width, size.height)
        val p = flight.progress.value.coerceIn(0f, 1f)
        val box = flightBox(start, to, p)
        // Prima si vede tutta la porzione, poi si stringe al riquadro della miniatura: lo stesso taglio che farà lei.
        val sx = page.width / size.width
        val sy = page.height / size.height
        val source = RectF(start.left * sx, start.top * sy, start.right * sx, start.bottom * sy).cropTo(box.width / box.height)
        val radius = mix(26.dp.toPx(), 12.dp.toPx(), p)
        val frame = RectF(box.left, box.top, box.right, box.bottom)
        drawIntoCanvas { compose ->
          val canvas = compose.nativeCanvas
          // Nei primi istanti la copia è grande quanto la pagina e coprirebbe il pop-up di colpo: ci si posa sopra sfumando.
          val there = (p / 0.12f).coerceIn(0f, 1f)
          picture.alpha = (255f * there).roundToInt()
          edge.alpha = (102f * there).roundToInt()
          shadow.alpha = (70f * (1f - p) * there).roundToInt()
          canvas.drawRoundRect(frame, radius, radius, shadow)
          clip.rewind()
          clip.addRoundRect(frame, radius, radius, Path.Direction.CW)
          canvas.save()
          canvas.clipPath(clip)
          canvas.drawBitmap(page, android.graphics.Rect(source.left.roundToInt(), source.top.roundToInt(), source.right.roundToInt(), source.bottom.roundToInt()), frame, picture)
          canvas.restore()
          canvas.drawRoundRect(frame, radius, radius, edge)
        }
      }
    },
  )
}

/**
 * Il riquadro in volo a [p] (0–1). La misura cala in proporzione, non a passi uguali: rimpicciolisce subito e poi va, come una
 * cosa che si allontana. Il centro parte piano e scende dopo, così il gesto fa un arco. Pura.
 */
internal fun flightBox(from: Rect, to: Rect, p: Float): Rect {
  val width = from.width * (to.width / from.width).pow(p)
  val height = from.height * (to.height / from.height).pow(p)
  val x = mix(from.center.x, to.center.x, p)
  val y = mix(from.center.y, to.center.y, p.pow(1.5f))
  return Rect(x - width / 2f, y - height / 2f, x + width / 2f, y + height / 2f)
}

private fun RectF.cropTo(aspect: Float): RectF {
  val now = width() / height()
  return if (now > aspect) {
    val half = height() * aspect / 2f
    RectF(centerX() - half, top, centerX() + half, bottom)
  } else {
    val half = width() / aspect / 2f
    RectF(left, centerY() - half, right, centerY() + half)
  }
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
