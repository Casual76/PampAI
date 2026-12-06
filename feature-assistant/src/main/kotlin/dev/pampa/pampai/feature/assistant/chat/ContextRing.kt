package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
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

  /** La riga grande del pop-up: «contesto 13k di 1M · 1%», «contesto ~7,9k (stima) di 1M · <1%». */
  fun headline(context: ContextEstimate): String {
    val used = if (context.measured) ContextMeter.compact(context.tokens) else "~${ContextMeter.compact(context.tokens)} (stima)"
    val window = context.window?.takeIf { it > 0 } ?: return "contesto $used" + (if (context.measured) " token" else "") + " · finestra del modello non nota"
    return "contesto $used di ${ContextMeter.compact(window)} · ${ContextMeter.percent(context.tokens, window)}"
  }

  /** La riga piccola: da dove viene il numero, e perche' l'anello e' vuoto quando la finestra non si sa. */
  fun detail(context: ContextEstimate): String = buildString {
    append(
      if (context.measured) "I token che il servizio ha contato nell'ultima risposta."
      else "Una stima di quello che parte con la prossima domanda: istruzioni, ricordi, strumenti, storia e allegati.",
    )
    if (context.window == null || context.window!! <= 0) append(" Il catalogo non dice quanto contesto regge questo modello: l'anello resta vuoto.")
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
) {
  var open by remember { mutableStateOf(false) }
  var bounds by remember { mutableStateOf<Rect?>(null) }
  val spoken = ContextRingText.spoken(context)
  Box(
    modifier = modifier
      .size(48.dp)
      .onGloballyPositioned { bounds = it.boundsInRoot() }
      .testTag(ContextRingTag)
      .semantics { contentDescription = spoken }
      .fluidPressable(onClick = { open = true }, role = Role.Button),
    contentAlignment = Alignment.Center,
  ) {
    ContextRingGlyph(context, Modifier.size(24.dp))
  }
  FluidGlassModalPortal(
    visible = open,
    onDismissRequest = { open = false },
    // Nasce dall'anello e cresce sopra di lui, come il menu del "+" dal suo tasto.
    origin = { bounds },
    presentation = FluidGlassModalPresentation.Popover,
    paneTitle = "Contesto",
  ) {
    Column(Modifier.widthIn(max = 280.dp).padding(horizontal = 16.dp, vertical = 12.dp)) {
      Text(ContextRingText.headline(context), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
      Spacer(Modifier.height(4.dp))
      Text(ContextRingText.detail(context), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
