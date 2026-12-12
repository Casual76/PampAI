package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.core.assistant.runtime.ContextMeter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Il contesto da mostrare nell'anello: nessuno su una chat vuota (senza risposte, allegati o una domanda in corso), ne'
 * senza un servizio pronto.
 */
internal fun contextForRing(state: ChatUiState): ContextEstimate? {
  val context = state.context ?: return null
  if (state.messages.isEmpty() && state.attachments.isEmpty() && state.live == null) return null
  return context
}

/** Il tag dell'anello, per le prove. */
internal const val ContextRingTag = "aria-context-ring"

/** Oltre questa quota l'anello prende il colore di avviso: la conversazione si sta avvicinando al tetto del modello. */
internal const val ContextRingWarning = 0.8f

/**
 * Le parole dell'anello: quelle del pop-up e quelle di TalkBack. Il numero corto e' quello di [ContextMeter.label].
 */
internal object ContextRingText {

  fun title(context: ContextEstimate) = if (context.measured) "Contesto usato" else "Contesto stimato"

  fun amount(context: ContextEstimate): String {
    val used = ContextMeter.compact(context.tokens)
    val limit = context.window?.takeIf { it > 0 } ?: return "$used token"
    return "$used di ${ContextMeter.compact(limit)} token"
  }

  fun detail(context: ContextEstimate): String = when {
    context.fraction == null -> "Finestra del modello non nota. L’anello resta vuoto."
    (context.fraction ?: 0f) > ContextRingWarning -> "Lo spazio è quasi finito. Per avere più spazio puoi aprire una nuova chat."
    context.measured -> "Il servizio ha contato questo spazio per l’ultima risposta."
    else -> "Spazio previsto per la prossima domanda, inclusi messaggi, ricordi, strumenti e allegati."
  }

  /**
   * Quello che legge TalkBack: «Contesto: 1% di 1 milione» per il numero vero, «Contesto stimato: meno dell'1% di 1
   * milione» per la stima, «Contesto: finestra del modello non nota».
   */
  fun spoken(context: ContextEstimate): String {
    val window = context.window?.takeIf { it > 0 } ?: return "Contesto: finestra del modello non nota"
    val share = when (val percent = ContextMeter.percent(context.tokens, window)) {
      "<1%" -> "meno dell'1%"
      else -> percent
    }
    return (if (context.measured) "Contesto: " else "Contesto stimato: ") + "$share di ${spokenNumber(window)}"
  }

  /** 1.048.576 -> «1 milione», 2.000.000 -> «2 milioni», 131.072 -> «131 mila», 1.000 -> «mille». */
  fun spokenNumber(value: Int): String {
    if (value >= 1_000_000) {
      val millions = (value / 100_000.0).roundToInt() / 10.0
      val text = if (millions % 1.0 == 0.0) millions.toInt().toString() else String.format(Locale.ITALIAN, "%.1f", millions)
      return if (text == "1") "1 milione" else "$text milioni"
    }
    if (value >= 1_000) {
      val thousands = (value / 1_000.0).roundToInt()
      return if (thousands == 1) "mille" else "$thousands mila"
    }
    return value.toString()
  }
}

/**
 * L'anello del contesto, accanto al chip del modello: un cerchio sottile che si riempie, in senso orario da
 * mezzogiorno, con la parte della finestra del modello che la conversazione occupa.
 *
 * - **pieno** quando il numero e' quello del servizio, **tratteggiato e piu' chiaro** quando e' una stima;
 * - **vuoto** quando la finestra del modello non si sa: niente da riempire, e il pop-up lo dice;
 * - **del colore di avviso** oltre l'80%;
 * - una quota piccola resta un punto in cima, mai un anello vuoto che sembri zero.
 *
 * Il tocco apre un pop-up di vetro col numero, che nasce dall'anello come il menu del "+" dal suo tasto; e' un
 * bersaglio suo da 48 dp, distinto dal chip, che continua ad aprire la scelta del modello.
 */
@Composable
internal fun ContextRing(
  context: ContextEstimate,
  modifier: Modifier = Modifier,
  composer: () -> Rect? = { null },
  /** La chat aperta: se cambia, il pannello si chiude (verifica 1, chat, rilievo 3). */
  resetKey: Any? = null,
  /** Come aprire il pannello: con la tastiera e poco spazio, prima la tastiera scende (giro 2, punto 3). */
  openWithRoom: (open: () -> Unit) -> Unit = { it() },
) {
  var open by remember(resetKey) { mutableStateOf(false) }
  var bounds by remember { mutableStateOf<Rect?>(null) }
  val spoken = ContextRingText.spoken(context)
  Box(
    modifier = modifier
      .size(48.dp)
      .onGloballyPositioned { bounds = it.boundsInRoot() }
      .testTag(ContextRingTag)
      .semantics { contentDescription = spoken }
      .fluidPressable(onClick = { openWithRoom { open = true } }, role = Role.Button),
    contentAlignment = Alignment.Center,
  ) {
    ContextRingGlyph(context, Modifier.size(24.dp))
  }
  ComposerPopover(
    item = context.takeIf { open }, title = "Contesto",
    trigger = { bounds }, composer = composer, onDismiss = { open = false },
  ) { shown -> ContextDetails(shown) }
}

@Composable
private fun ContextDetails(context: ContextEstimate) {
  val window = context.window?.takeIf { it > 0 }
  val fraction = context.fraction
  val colors = MaterialTheme.colorScheme
  val type = MaterialTheme.typography
  val accent = if ((fraction ?: 0f) > ContextRingWarning) colors.error else colors.primary
  Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 17.dp)) {
    FlowRow(
      modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(ContextRingText.title(context), style = type.titleMedium,
        modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
      if (window != null) {
        Text(ContextMeter.percent(context.tokens, window), style = type.titleLarge,
          fontWeight = FontWeight.SemiBold, color = accent)
      }
    }
    Spacer(Modifier.height(10.dp))
    if (fraction != null) {
      val reduced = LocalFluidMotionPolicy.current.reducedMotion
      val progress = remember { Animatable(if (reduced) fraction else 0f) }
      LaunchedEffect(fraction, reduced) {
        if (reduced) progress.snapTo(fraction) else progress.animateTo(fraction, FluidMotion.snappy())
      }
      LinearProgressIndicator(
        progress = { progress.value }, modifier = Modifier.fillMaxWidth().height(6.dp),
        color = accent, trackColor = colors.onSurface.copy(alpha = 0.1f),
      )
      Spacer(Modifier.height(12.dp))
    }
    Text(ContextRingText.amount(context), style = type.bodyMedium, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(4.dp))
    Text(ContextRingText.detail(context), style = type.bodySmall, color = colors.onSurfaceVariant)
  }
}

/** Il disegno dell'anello: la traccia sottile e, sopra, la parte usata. */
@Composable
private fun ContextRingGlyph(context: ContextEstimate, modifier: Modifier = Modifier) {
  val fraction = context.fraction
  val scheme = MaterialTheme.colorScheme
  val accent = if (fraction != null && fraction > ContextRingWarning) scheme.error else scheme.primary
  val track = scheme.onSurfaceVariant.copy(alpha = 0.28f)
  val measured = context.measured
  Canvas(modifier) {
    val stroke = 2.5.dp.toPx()
    val topLeft = Offset(stroke / 2, stroke / 2)
    val arc = Size(size.width - stroke, size.height - stroke)
    drawArc(track, startAngle = 0f, sweepAngle = 360f, useCenter = false, topLeft = topLeft, size = arc, style = Stroke(stroke))
    if (fraction == null || context.tokens <= 0) return@Canvas
    // Un punto in cima anche all'1%: un anello vuoto direbbe zero, che e' l'errore di prima.
    val sweep = max(360f * fraction, 6f)
    if (measured) {
      drawArc(accent, startAngle = -90f, sweepAngle = sweep, useCenter = false, topLeft = topLeft, size = arc,
        style = Stroke(stroke, cap = StrokeCap.Round))
    } else {
      drawArc(accent.copy(alpha = 0.55f), startAngle = -90f, sweepAngle = sweep, useCenter = false, topLeft = topLeft, size = arc,
        style = Stroke(stroke, cap = StrokeCap.Butt, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.5.dp.toPx()))))
    }
  }
}
