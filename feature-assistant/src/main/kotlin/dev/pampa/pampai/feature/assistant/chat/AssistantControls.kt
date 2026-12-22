package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.KeyboardArrowDown
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.theme.AriaGlyph
import dev.pampa.pampai.feature.assistant.theme.ModelMark
import dev.pampa.pampai.feature.assistant.theme.OptionMark

/** Shared picker anchor. The caller owns catalog, selection and menu presentation. */
@Composable
internal fun AssistantModelControl(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, backdrop: GlassBackdropState? = null, compact: Boolean = false, identity: ExactModel? = null) {
  // Verifica 1 (rilievo 6 della chat, 8 delle impostazioni): nella barra in alto il disegno resta alto come i tasti di vetro
  // (46 dp), ma il tocco e il nodo di TalkBack sono di 48 dp, un dp in piu' sopra e sotto.
  if (compact) {
    Box(modifier.fillMaxWidth().requiredHeightIn(min = 48.dp)
      .fluidPressable(onClick = onClick, role = Role.Button, pressedScale = 1f)
      .modelControlSemantics(label, onClick), contentAlignment = Alignment.Center) {
      ModelControlRow(label, Modifier.fillMaxWidth().heightIn(min = FluidMetrics.GlassButtonLens), backdrop, compact = true, identity)
    }
    return
  }
  ModelControlRow(label, modifier.fillMaxWidth().heightIn(min = 48.dp)
    .fluidPressable(onClick = onClick, role = Role.Button, pressedScale = 1f)
    .modelControlSemantics(label, onClick), backdrop, compact = false, identity)
}

/**
 * F6b1, giro 2, punto 6 (cattura 141) · TalkBack diceva «Modello: Qwen 3.8 27B, Qwen 3.8 27B»: alla descrizione si univa
 * il testo del nome che sta dentro il comando. Il comando dice solo la sua descrizione, una volta, con ruolo e tocco; il
 * testo resta disegnato (e nell'albero non unito, per le prove) ma non si legge due volte.
 */
private fun Modifier.modelControlSemantics(label: String, onClick: () -> Unit): Modifier = clearAndSetSemantics {
  contentDescription = "Modello: $label"
  role = Role.Button
  onClick { onClick(); true }
}

@Composable
private fun ModelControlRow(label: String, modifier: Modifier, backdrop: GlassBackdropState?, compact: Boolean, identity: ExactModel?) {
  var rowWidth by remember { mutableIntStateOf(0) }
  Row(modifier
    .onSizeChanged { rowWidth = it.width }
    .then(if (backdrop != null) Modifier.glassSurface(state = backdrop, tint = GlassDefaults.barTint(),
      shape = ContinuousCornerShape(FluidRadius.Control), role = GlassRole.Interactive) else Modifier)
    .padding(horizontal = if (compact) 6.dp else 12.dp, vertical = if (compact) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
    // Se quello che si leggerebbe del nome non dice niente («M…») resta solo il segno: il nome intero lo dice TalkBack, e si
    // vede aprendo il menu. Si riprova da capo quando cambia il posto.
    var hidden by remember(label, LocalDensity.current.fontScale, rowWidth) { mutableStateOf(false) }
    if (identity != null) {
      ModelMark(identity, if (compact) 22.dp else 28.dp)
      Spacer(Modifier.width(6.dp))
    } else if (hidden) {
      // Senza un modello scelto («Configura un modello», «Auto») il segno e' quello dei modelli.
      OptionMark(AriaGlyph.Models, if (compact) 22.dp else 28.dp)
    }
    // F12.pampai.6b1 (D2 del collaudo sull'emulatore): al 200 % il nome andava a capo a meta' parola («Qwe» / «n 3....»).
    // Due righe solo se si va a capo fra parole intere; se una parola non ci sta, una riga sola con l'ellissi.
    var oneLine by remember(label, LocalDensity.current.fontScale, rowWidth) { mutableStateOf(false) }
    // Di un nome di modello bastano quattro lettere; di una frase serve almeno la prima parola («Conf…» non dice niente).
    val readable = if (identity != null) 4 else label.substringBefore(' ').length
    val ink = if (compact) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    if (hidden) Spacer(Modifier.weight(1f))
    else Text(label, style = MaterialTheme.typography.labelMedium, color = ink,
      maxLines = if (oneLine || compact) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
      onTextLayout = { layout ->
        if (!oneLine && breaksInsideWord(label, layout)) oneLine = true
        else if (layout.isLineEllipsized(0) && layout.getLineEnd(0, visibleEnd = true) < readable) hidden = true
      })
    FluidIcon(FluidIcons.KeyboardArrowDown, contentDescription = null, tint = ink, size = if (compact) 16.dp else 20.dp)
  }
}

/**
 * D2 · Vero se il testo impaginato va a capo dentro una parola: una riga (non l'ultima) che non finisce con uno spazio o
 * con un trattino. Android spezza una parola solo quando non ci sta intera nella riga.
 */
internal fun breaksInsideWord(text: String, layout: TextLayoutResult): Boolean =
  breaksInsideWord(text, (0 until layout.lineCount - 1).map { layout.getLineEnd(it) })

/** D2 · La stessa regola su dove finiscono le righe ([lineEnds], esclusi i fine riga del testo). */
internal fun breaksInsideWord(text: String, lineEnds: List<Int>): Boolean =
  lineEnds.any { end -> end in 1 until text.length && !text[end - 1].isWhitespace() && text[end - 1] != '-' }
