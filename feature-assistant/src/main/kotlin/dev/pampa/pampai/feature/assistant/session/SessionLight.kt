package dev.pampa.pampai.feature.assistant.session

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 2.0.2 · La luce del pop-up di Aria, come in «Scrivi a Siri» di iOS (il riferimento di Alessio, `popup-nuovo/PIANO.md`): non
 * c'è più un foglio. In basso la pagina si sfoca e sfuma nei colori di `under` ([hazeBase], [hazeColours]), e continua sotto i
 * tasti della Fluid Keyboard senza cucitura; il campo è una capsula chiara accesa da un alone che gira ([fieldAura]).
 *
 * Niente `RenderEffect`: la pagina è ferma, quindi si ammorbidisce una volta sola in piccolo ([rememberSoftPage]) e poi si
 * disegna ingrandita. Va anche sui Samsung senza sfocatura fra finestre e sotto Android 12.
 */
@Stable
internal class SessionLight {
  /** L'angolo dei colori attorno al campo, in gradi. */
  var angle by mutableFloatStateOf(RestAngle)
    private set

  /** I secondi della deriva lenta dei colori sotto i tasti: cambia circa 25 volte al secondo, non a ogni fotogramma. */
  var drift by mutableFloatStateOf(0f)
    private set

  private var speed = CalmSpeed
  private var clock = 0f

  fun advance(seconds: Float, target: Float) {
    // La velocità insegue il suo valore: quando Aria comincia a pensare la luce accelera, non scatta.
    speed += (target - speed) * (1f - exp(-seconds * 3.2f))
    angle = (angle + speed * seconds) % 360f
    clock += seconds
    if (clock - drift >= DriftStep) drift = clock
  }

  companion object {
    const val RestAngle = 200f

    /** Gradi al secondo: a riposo un giro in dieci secondi, con la voce in cinque, mentre Aria pensa in due. */
    const val CalmSpeed = 36f
    const val VoiceSpeed = 72f
    const val ThinkingSpeed = 180f
    private const val DriftStep = 0.04f
  }
}

/** L'orologio della luce. Con [still] (movimento ridotto) la luce c'è, ferma. */
@Composable
internal fun rememberSessionLight(speed: Float, still: Boolean): SessionLight {
  val light = remember { SessionLight() }
  val target by rememberUpdatedState(speed)
  LaunchedEffect(light, still) {
    if (still) return@LaunchedEffect
    var last = 0L
    while (true) withInfiniteAnimationFrameNanos { now ->
      val seconds = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
      last = now
      light.advance(seconds, target)
    }
  }
  return light
}

// ---- la pagina ammorbidita

/** La pagina in piccolo, già sfocata: si disegna ingrandita sotto la nebbia. Null finché non c'è, o senza screenshot. */
@Composable
internal fun rememberSoftPage(page: Bitmap?, enabled: Boolean): Bitmap? {
  var soft by remember(page, enabled) { mutableStateOf<Bitmap?>(null) }
  LaunchedEffect(page, enabled) {
    if (!enabled || page == null) return@LaunchedEffect
    // Il rimpicciolito nasce sul filo principale: lo store ricicla lo screenshot da lì, e altrove potrebbe sparire a metà.
    val small = shrinkPage(page) ?: return@LaunchedEffect
    try { soft = withContext(Dispatchers.Default) { softenPage(small) } } finally { small.recycle() }
  }
  return soft
}

/** Quanto è larga la pagina in piccolo: abbastanza poco da sfocarla in un attimo, abbastanza da non vedere i quadretti. */
private const val SoftWidth = 108

/** La sfocatura del disegno approvato: 26 px su una pagina larga 392. */
private const val SoftSigma = 26f * SoftWidth / 392f

internal fun shrinkPage(page: Bitmap): Bitmap? = runCatching {
  if (page.isRecycled || page.width < 8 || page.height < 8) return@runCatching null
  val readable = if (page.config == Bitmap.Config.HARDWARE) page.copy(Bitmap.Config.ARGB_8888, false) else page
  val scale = SoftWidth.toFloat() / minOf(readable.width, readable.height)
  // In due passi: rimpicciolendo di colpo il filtro salterebbe dei pixel, e le righe di testo farebbero sfarfallio.
  val half = readable.drawnAt(sqrt(scale.coerceAtMost(1f)), null)
  val vivid = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.25f) }) }
  val small = half.drawnAt(SoftWidth.toFloat() / minOf(half.width, half.height), vivid)
  half.recycle()
  if (readable !== page) readable.recycle()
  small
}.getOrNull()

private fun Bitmap.drawnAt(scale: Float, paint: Paint?): Bitmap {
  val out = Bitmap.createBitmap((width * scale).roundToInt().coerceAtLeast(2), (height * scale).roundToInt().coerceAtLeast(2), Bitmap.Config.ARGB_8888)
  android.graphics.Canvas(out).drawBitmap(this, null, RectF(0f, 0f, out.width.toFloat(), out.height.toFloat()), paint ?: Paint(Paint.FILTER_BITMAP_FLAG))
  return out
}

/** Tre passate di media per riga e per colonna: a occhio è una sfocatura gaussiana di [SoftSigma]. */
internal fun softenPage(small: Bitmap): Bitmap {
  val width = small.width
  val height = small.height
  var from = IntArray(width * height).also { small.getPixels(it, 0, width, 0, 0, width, height) }
  var to = IntArray(from.size)
  val radius = ((sqrt(4f * SoftSigma * SoftSigma + 1f) - 1f) / 2f).roundToInt().coerceAtLeast(1)
  repeat(3) {
    boxBlur(from, to, lines = height, length = width, step = 1, jump = width, radius)
    boxBlur(to, from, lines = width, length = height, step = width, jump = 1, radius)
  }
  val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  out.setPixels(from, 0, width, 0, 0, width, height)
  return out
}

private fun boxBlur(from: IntArray, to: IntArray, lines: Int, length: Int, step: Int, jump: Int, radius: Int) {
  val window = radius * 2 + 1
  for (line in 0 until lines) {
    val start = line * jump
    var r = 0
    var g = 0
    var b = 0
    fun pixel(i: Int) = from[start + i.coerceIn(0, length - 1) * step]
    for (i in -radius..radius) pixel(i).let { r += it shr 16 and 0xFF; g += it shr 8 and 0xFF; b += it and 0xFF }
    for (i in 0 until length) {
      to[start + i * step] = (0xFF shl 24) or (r / window shl 16) or (g / window shl 8) or (b / window)
      val gone = pixel(i - radius)
      val next = pixel(i + radius + 1)
      r += (next shr 16 and 0xFF) - (gone shr 16 and 0xFF)
      g += (next shr 8 and 0xFF) - (gone shr 8 and 0xFF)
      b += (next and 0xFF) - (gone and 0xFF)
    }
  }
}

// ---- la nebbia

/** In quanto spazio, sopra il campo, la pagina passa da nitida a nebbia. */
internal val HazeFade: Dp = 132.dp

/**
 * Quanto della pagina ammorbidita copre la tinta `under[0]`. Senza screenshot ([HazeTintBlind]) dietro c'è l'app vera, nitida: la
 * finestra non la può sfocare, e sotto i tasti si leggerebbero le sue righe.
 */
internal const val HazeTint = 0.86f
internal const val HazeTintBlind = 0.97f

/** La forza delle macchie di colore al centro, chiaro e scuro. */
internal const val BlobLight = 0.62f
internal const val BlobDark = 0.70f

/** Una salita morbida: con due soli colori si vedrebbe la riga dove la sfumatura comincia. */
private val EaseStops = floatArrayOf(0f, 0.15f, 0.3f, 0.45f, 0.6f, 0.8f, 1f)
private fun eased(t: Float) = t * t * (3f - 2f * t)

/** La salita, da 0 a [length]: si fa una volta, e nel disegno si sposta soltanto. */
private fun rise(length: Float, colour: Int, alpha: Float): LinearGradient {
  val solid = (android.graphics.Color.alpha(colour) * alpha).roundToInt()
  val colours = IntArray(EaseStops.size) { (colour and 0xFFFFFF) or ((solid * eased(EaseStops[it])).roundToInt() shl 24) }
  return LinearGradient(0f, 0f, 0f, max(length, 1f), colours, EaseStops, Shader.TileMode.CLAMP)
}

private fun Shader.startAt(y: Float, matrix: Matrix) {
  matrix.setTranslate(0f, y)
  setLocalMatrix(matrix)
}

/**
 * Il fondo fermo della nebbia: la pagina ammorbidita e la tinta [sheet], che salgono insieme da [top] (il bordo alto del
 * campo, in px, data l'altezza della finestra) meno [HazeFade] fino a [top], e da lì in giù restano. [top] si legge solo nel disegno: seguire la tastiera non
 * ricompone niente. Con [opaque] («Riduci trasparenza», contrasto alto) la tinta è piena.
 */
internal fun Modifier.hazeBase(soft: Bitmap?, sheet: Color, opaque: Boolean, top: (height: Float) -> Float): Modifier = drawWithCache {
  val picture = soft?.let {
    BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
      setLocalMatrix(Matrix().apply { setScale(size.width / it.width, size.height / it.height) })
    }
  }
  val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
  val fade = HazeFade.toPx()
  val tint = when {
    opaque -> 1f
    picture != null -> HazeTint
    else -> HazeTintBlind
  }
  val uncover = rise(fade * 0.82f, android.graphics.Color.BLACK, 1f)
  val blurred = if (picture != null && !opaque) ComposeShader(picture, uncover, PorterDuff.Mode.DST_IN) else null
  val colour = rise(fade * 1.12f, sheet.toArgb(), tint)
  val matrix = Matrix()
  onDrawBehind {
    val y0 = top(size.height) - fade
    if (y0 >= size.height) return@onDrawBehind
    uncover.startAt(y0, matrix)
    colour.startAt(y0, matrix)
    drawIntoCanvas { canvas ->
      if (blurred != null) {
        paint.shader = blurred
        canvas.nativeCanvas.drawRect(0f, y0, size.width, size.height, paint)
      }
      paint.shader = colour
      canvas.nativeCanvas.drawRect(0f, y0, size.width, size.height, paint)
    }
  }
}

/**
 * I colori della nebbia: le tre luci di [under] (viola, blu, verde acqua), grandi e senza bordo, che si spostano piano. Stanno
 * fuori da ciò che guarda il vetro, così il loro movimento non fa rifare le bolle. Ogni pixel resta una miscela dei colori di
 * `under` e della pagina: le parole della barra della tastiera si leggono sempre (`AriaKeyboardLookTest`).
 */
internal fun Modifier.hazeColours(light: SessionLight, under: List<Color>, strength: Float, top: (height: Float) -> Float): Modifier = drawWithCache {
  val paint = Paint(Paint.DITHER_FLAG)
  val fade = HazeFade.toPx()
  val least = 400.dp.toPx()
  val dp = 1.dp.toPx()
  val mask = rise(fade, android.graphics.Color.BLACK, 1f)
  val lights = Blobs.map { blob ->
    val gradient = blobGradient(under[blob.colour], strength * blob.weight)
    Triple(blob, gradient, ComposeShader(gradient, mask, PorterDuff.Mode.DST_IN))
  }
  val matrix = Matrix()
  onDrawBehind {
    val y1 = top(size.height)
    val y0 = y1 - fade
    if (y0 >= size.height) return@onDrawBehind
    // A tastiera chiusa la nebbia è bassa: le luci tengono la loro misura e scendono sotto il bordo, non si schiacciano.
    val height = max(size.height - y0, least)
    val seconds = light.drift
    mask.startAt(y0, matrix)
    drawIntoCanvas { canvas ->
      for ((blob, gradient, masked) in lights) {
        val turn = 2f * PI.toFloat() * seconds / blob.period
        val x = size.width * blob.x + blob.sway * dp * sin(turn)
        val y = y0 + height * blob.y + blob.sway * 0.45f * dp * cos(turn * 0.8f)
        val rx = size.width * blob.rx
        val ry = height * blob.ry
        matrix.setScale(rx / BlobUnit, ry / BlobUnit)
        matrix.postTranslate(x, y)
        gradient.setLocalMatrix(matrix)
        paint.shader = if (y - ry < y1) masked else gradient
        canvas.nativeCanvas.drawRect(max(x - rx, 0f), max(y - ry, y0), minOf(x + rx, size.width), minOf(y + ry, size.height), paint)
      }
    }
  }
}

/** Una luce: dove sta e quanto è grande nella nebbia (0–1), di che colore di `under`, quanto si sposta (dp) e in quanto (s). */
private class Blob(val colour: Int, val x: Float, val y: Float, val rx: Float, val ry: Float, val weight: Float, val sway: Float, val period: Float)

private val Blobs = listOf(
  Blob(colour = 1, x = 0.14f, y = 0.44f, rx = 0.62f, ry = 0.33f, weight = 1f, sway = 34f, period = 13f),
  Blob(colour = 2, x = 0.88f, y = 0.52f, rx = 0.64f, ry = 0.36f, weight = 1f, sway = -38f, period = 16f),
  Blob(colour = 1, x = 0.62f, y = 0.30f, rx = 0.40f, ry = 0.16f, weight = 0.42f, sway = 26f, period = 11f),
  Blob(colour = 3, x = 0.46f, y = 0.92f, rx = 0.62f, ry = 0.34f, weight = 0.88f, sway = -26f, period = 19f),
)

private const val BlobUnit = 100f

/** La luce scende come una gaussiana: niente cerchi a vista. */
private fun blobGradient(colour: Color, alpha: Float): RadialGradient {
  val stops = FloatArray(9) { it / 8f }
  val colours = IntArray(9) {
    val r = stops[it]
    val fall = (exp(-4.2f * r * r) - exp(-4.2f)) / (1f - exp(-4.2f))
    colour.copy(alpha = alpha * fall.coerceIn(0f, 1f)).toArgb()
  }
  return RadialGradient(0f, 0f, BlobUnit, colours, stops, Shader.TileMode.CLAMP)
}

// ---- il campo acceso

/** Il campo del pop-up: il fondo, e i colori che gli girano attorno (il primo e l'ultimo uguali: nessuno stacco). */
internal object FieldAura {
  val FillLight = Color(0xF2FFFFFF)
  val FillDark = Color(0xEE272534)

  val Light = longArrayOf(0xFF8A63F5, 0xFF5B78F6, 0xFF45C4C0, 0xFFFFC08F, 0xFFF77FB4, 0xFFB46BF2, 0xFF8A63F5).toColours()
  val Dark = longArrayOf(0xFF8F6BFF, 0xFF5F7DFF, 0xFF3FB9B4, 0xFFF2A46F, 0xFFE76FA8, 0xFFB06CF5, 0xFF8F6BFF).toColours()

  private fun LongArray.toColours() = IntArray(size) { this[it].toInt() }
}

/**
 * La capsula accesa: un alone largo che sfuma sulla pagina, un chiarore, un alone stretto vicino al bordo, il filo di colore e il fondo pieno
 * del campo, con un po' della stessa luce che entra dai bordi come nel vetro vero. I colori girano con [light]; [glow] (0–1,
 * letto solo nel disegno) è quanto l'alone è acceso.
 *
 * Gli aloni sono la sagoma del campo con una maschera sfocata: la scheda grafica li calcola dalla forma, senza livelli.
 */
internal fun Modifier.fieldAura(light: SessionLight, radius: Dp, dark: Boolean, glow: () -> Float): Modifier = drawWithCache {
  val sweep = SweepGradient(0f, 0f, if (dark) FieldAura.Dark else FieldAura.Light, null)
  fun lit(blur: Dp) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
    shader = sweep
    if (blur > 0.dp) maskFilter = BlurMaskFilter(blur.toPx(), BlurMaskFilter.Blur.NORMAL)
  }
  val wide = lit(28.dp)
  val near = lit(10.dp)
  // Il chiarore: una luce vera al centro è quasi bianca, il colore sta attorno. È quello che fa brillare il campo di Siri.
  val bloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.WHITE
    maskFilter = BlurMaskFilter(9.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
  }
  val rim = lit(0.dp)
  val inside = lit(5.dp).apply { style = Paint.Style.STROKE; strokeWidth = 5.dp.toPx() }
  val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (if (dark) FieldAura.FillDark else FieldAura.FillLight).toArgb() }
  val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 1.dp.toPx()
    color = (if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.95f)).toArgb()
  }
  val matrix = Matrix()
  val box = RectF()
  val clip = android.graphics.Path()
  val r = radius.toPx()
  val rimWidth = 2.dp.toPx()
  // Un giro «tondo» attorno a una capsula larga e bassa cambierebbe colore tutto al centro: si schiaccia il giro con la forma.
  val squash = (size.width / size.height.coerceAtLeast(1f) / 2f).coerceIn(1f, 4f)
  onDrawBehind {
    val amount = glow().coerceIn(0f, 1.2f)
    matrix.setRotate(light.angle)
    matrix.postScale(1f, 1f / squash)
    matrix.postTranslate(size.width / 2f, size.height / 2f)
    sweep.setLocalMatrix(matrix)
    drawIntoCanvas { compose ->
      val canvas = compose.nativeCanvas
      fun capsule(paint: Paint, out: Float) {
        box.set(-out, -out, size.width + out, size.height + out)
        canvas.drawRoundRect(box, r + out, r + out, paint)
      }
      wide.alpha = alphaOf(if (dark) 0.80f else 0.88f, amount)
      bloom.alpha = alphaOf(if (dark) 0.22f else 0.80f, amount)
      near.alpha = alphaOf(if (dark) 0.82f else 0.72f, amount)
      inside.alpha = alphaOf(if (dark) 0.42f else 0.34f, amount)
      capsule(wide, 6.dp.toPx())
      capsule(bloom, 4.dp.toPx())
      capsule(near, 1.dp.toPx())
      capsule(rim, rimWidth)
      capsule(fill, 0f)
      box.set(0f, 0f, size.width, size.height)
      clip.rewind()
      clip.addRoundRect(box, r, r, android.graphics.Path.Direction.CW)
      canvas.save()
      canvas.clipPath(clip)
      capsule(inside, 1.5.dp.toPx())
      canvas.restore()
      capsule(edge, -0.5.dp.toPx())
    }
  }
}

private fun alphaOf(base: Float, amount: Float): Int = (255f * base * amount).roundToInt().coerceIn(0, 255)
