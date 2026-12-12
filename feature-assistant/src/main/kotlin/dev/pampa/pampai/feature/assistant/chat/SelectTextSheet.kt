// Ripiego P-43: si toglie quando FluidAssistantBubble è selezionabile
package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.pampa.pampai.core.assistant.chat.MathText
import dev.pampa.pampai.core.assistant.db.Message

/**
 * F12.pampai.6b2 (§ 7.1) · **«Seleziona testo»**, il ripiego di P-43: finche' `FluidAssistantBubble` non e' selezionabile
 * (passa `selectable = false` a `FluidMarkdown`, BUB:362–370), la risposta si apre in un foglio con `FluidMarkdown`
 * selezionabile: la selezione col dito e il menu di sistema («Copia», «Seleziona tutto»), i link che si aprono come nella
 * chat, e in fondo «Copia tutto» e la chiusura.
 *
 * **Le opzioni di serie e il testo salvato**, non `AriaMarkdown.shown`: il word joiner del codice in linea (§ 3.3) finirebbe
 * nel testo selezionato. Con le opzioni di serie i `[[1, 2]]` del codice si vedono, e il testo salvato non ha marcatori dei
 * chip fuori dal codice.
 */
@Composable
internal fun SelectTextSheet(message: Message?, onDismiss: () -> Unit) {
  val context = LocalContext.current
  // Il testo resta durante l'uscita del foglio, quando [message] e' gia' tornato nullo.
  var last by remember { mutableStateOf<Message?>(null) }
  if (message != null && message !== last) last = message
  val text = last?.text.orEmpty()
  FluidGlassModalPortal(
    visible = message != null,
    onDismissRequest = onDismiss,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = SELECT_TEXT_LABEL,
    footer = {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidButton(text = "Copia tutto", onClick = { copy(context, text); onDismiss() }, modifier = Modifier.weight(1f).testTag(SELECT_COPY_ALL_TAG))
        FluidButton(text = "Chiudi", onClick = onDismiss, style = FluidButtonStyle.Tinted, modifier = Modifier.weight(1f))
      }
    },
  ) {
    FluidMarkdown(
      markdown = MathText.rewrite(text),
      modifier = Modifier.fillMaxWidth().testTag(SELECT_TEXT_TAG),
      selectable = true,
      options = FluidMarkdownOptions(),
    )
  }
}

internal const val SELECT_TEXT_TAG = "chat-select-text"
internal const val SELECT_COPY_ALL_TAG = "chat-select-copy-all"
