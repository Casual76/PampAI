package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.theme.ModelMark

/** Shared picker anchor. The caller owns catalog, selection and menu presentation. */
@Composable
internal fun AssistantModelControl(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, backdrop: GlassBackdropState? = null, compact: Boolean = false, identity: ExactModel? = null) {
  Row(modifier.fillMaxWidth().heightIn(min = if (compact) FluidMetrics.GlassButtonLens else 48.dp)
    .then(if (backdrop != null) Modifier.glassSurface(state = backdrop, tint = GlassDefaults.barTint(),
      shape = ContinuousCornerShape(FluidRadius.Control), role = GlassRole.Interactive) else Modifier)
    .semantics { contentDescription = "Modello: $label" }
    .fluidPressable(onClick = onClick, role = Role.Button, pressedScale = 1f)
    .padding(horizontal = if (compact) 6.dp else 12.dp, vertical = if (compact) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
    if (identity != null) {
      ModelMark(identity, if (compact) 22.dp else 28.dp)
      Spacer(Modifier.width(6.dp))
    }
    // F12.pampai.6b1 (D2 del collaudo sull'emulatore): al 200 % il nome andava a capo a meta' parola («Qwe» / «n 3....»).
    // Due righe solo se si va a capo fra parole intere; se una parola non ci sta, una riga sola con l'ellissi.
    var oneLine by remember(label, LocalDensity.current.fontScale) { mutableStateOf(false) }
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = if (oneLine || compact) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
      onTextLayout = { layout -> if (!oneLine && breaksInsideWord(label, layout)) oneLine = true })
    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(if (compact) 16.dp else 20.dp))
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
