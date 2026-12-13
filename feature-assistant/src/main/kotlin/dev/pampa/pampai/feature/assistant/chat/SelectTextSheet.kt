// Ripiego P-43: si toglie quando FluidAssistantBubble è selezionabile
package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.pampa.pampai.core.assistant.chat.MathText
import dev.pampa.pampai.core.assistant.db.Message

/**
 * F12.pampai.6b2 (§ 7.1) · **«Seleziona testo»**, il ripiego di P-43: finche' `FluidAssistantBubble` non e' selezionabile
 * (passa `selectable = false` a `FluidMarkdown`, BUB:362–370), la risposta si apre in un foglio con `FluidMarkdown`
 * selezionabile: la selezione col dito e il menu di sistema («Copia», «Seleziona tutto»), i link che si aprono come nella
 * chat, e in fondo «Copia tutto» e la chiusura.
 *
 * **Le opzioni di serie e il testo salvato**, non `AriaMarkdown.shown`: il word joiner del codice in linea (§ 3.3) finirebbe
 * nel testo selezionato. Con le opzioni di serie i `[[1, 2]]` del codice si vedono, e il testo di «Copia» ([AriaCopy]) non
 * ha marcatori dei chip fuori dal codice, nemmeno su una risposta fermata a meta' (`.6b2-bis`, punto 0).
 *
 * Giro 1 di correzioni (D-2 del collaudo sull'emulatore): il foglio e' un `FluidGlassSheet` dell'engine (sopra c'e' lo stesso
 * `FluidGlassModalPortal(Sheet)`), che da' al contenuto l'altezza del foglio e lo tiene sopra la barra dei gesti. Il testo
 * scorre in uno spazio suo e ha i margini laterali delle pagine ([FluidMetrics.ScreenEdgeMargin]); «Copia tutto» e
 * «Chiudi» stanno sotto, fermi, coi margini, sopra la barra dei gesti. Al 200 % il testo scorre fino in fondo. Prima il
 * testo toccava i bordi, il foglio non scorreva e i due tasti finivano sotto la barra o fuori dallo schermo.
 */
@Composable
internal fun SelectTextSheet(message: Message?, onDismiss: () -> Unit) {
  val context = LocalContext.current
  // Il testo resta durante l'uscita del foglio, quando [message] e' gia' tornato nullo.
  var last by remember { mutableStateOf<Message?>(null) }
  if (message != null && message !== last) last = message
  // .6b2-bis, punto 0 · Il testo di «Copia» ([AriaCopy]): su una risposta fermata, senza i marcatori dei chip del testo grezzo.
  val text = last?.let(AriaCopy::of).orEmpty()
  FluidGlassSheet(
    visible = message != null,
    onDismissRequest = onDismiss,
    paneTitle = SELECT_TEXT_LABEL,
  ) {
    Column(
      Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = FluidMetrics.ScreenEdgeMargin)
        .padding(bottom = 12.dp)
        .testTag(SELECT_TEXT_SCROLL_TAG),
    ) {
      FluidMarkdown(
        markdown = MathText.rewrite(text),
        modifier = Modifier.fillMaxWidth().testTag(SELECT_TEXT_TAG),
        selectable = true,
        options = FluidMarkdownOptions(),
      )
    }
    // Giro 3 (N-H) · Al 200 % «Copia tutto» va su due righe: i due tasti prendono l'altezza del piu' alto, cosi' «Chiudi»
    // accanto non resta piu' basso.
    Row(
      Modifier.fillMaxWidth().height(IntrinsicSize.Max).padding(horizontal = FluidMetrics.ScreenEdgeMargin).padding(top = 8.dp, bottom = 12.dp).testTag(SELECT_FOOTER_TAG),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      FluidButton(text = "Copia tutto", onClick = { copy(context, text); onDismiss() }, modifier = Modifier.weight(1f).fillMaxHeight().testTag(SELECT_COPY_ALL_TAG))
      FluidButton(text = "Chiudi", onClick = onDismiss, style = FluidButtonStyle.Tinted, modifier = Modifier.weight(1f).fillMaxHeight().testTag(SELECT_CLOSE_TAG))
    }
  }
}

internal const val SELECT_TEXT_TAG = "chat-select-text"
internal const val SELECT_TEXT_SCROLL_TAG = "chat-select-text-scroll"
internal const val SELECT_FOOTER_TAG = "chat-select-footer"
internal const val SELECT_COPY_ALL_TAG = "chat-select-copy-all"
internal const val SELECT_CLOSE_TAG = "chat-select-close"
