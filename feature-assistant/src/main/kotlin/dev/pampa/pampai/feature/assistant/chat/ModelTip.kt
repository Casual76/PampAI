package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidModelTip
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Shuffle
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.aiui.settings.FluidAiStyleGuide
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation

/** Il servizio della scelta guidata: il primo verificato nell'ordine dell'utente (come `fluidAiPrimaryService`). */
internal fun primaryService(state: ChatUiState): ProviderId? =
  state.settings.chatOrder.firstOrNull { state.keys[it]?.verified == true } ?: state.keys.filterValues { it.verified }.keys.minByOrNull { it.ordinal }

/**
 * F12.pampai.6b1 (§ 5.2) · «Un consiglio» sotto l'ultima risposta finita, una volta: «Scegli» apre la scelta guidata,
 * «No, grazie» lo toglie; tutti e due per sempre. Alla prima comparsa si segna come mostrato. Di vetro di serie; mentre
 * l'aurora c'e' opaco, perche' il vetro del contenuto campiona una volta sola e mostrerebbe un'aurora ferma.
 */
@Composable
internal fun ModelTip(state: ChatUiState, onShown: () -> Unit, onChoose: () -> Unit, onDismiss: () -> Unit) {
  LaunchedEffect(Unit) { onShown() }
  val provider = primaryService(state)
  ModelTipCard(
    rotating = provider != null && FluidModelTip.rotating(provider, state.settings.chatModel(provider)),
    onChoose = onChoose,
    onDismiss = onDismiss,
    strings = AriaModelStrings,
    glass = !LocalChatAuroraPresent.current,
    // Il consiglio si legge separatamente dalla risposta che ora apre le azioni al tocco.
    modifier = Modifier.testTag(MODEL_TIP_TAG).semantics(mergeDescendants = true) {},
  )
}

/**
 * F12.pampai.6b1 (D3 del collaudo sull'emulatore) · La scheda del consiglio, com'e' `FluidModelTipCard` dell'engine (la
 * stessa icona, le stesse frasi, gli stessi tasti), ma con i tasti in una riga che **va a capo**: al 200 % «No, grazie»
 * non ci stava accanto a «Scegli» e restava tagliato a «No,». A testo normale i due tasti stanno sulla stessa riga, come
 * prima. Nota per l'engine: la `Row` dei tasti di `FluidModelTipCard` andrebbe fatta `FlowRow` anche li'; allora questa
 * copia si toglie.
 */
@Composable
internal fun ModelTipCard(
  rotating: Boolean,
  onChoose: () -> Unit,
  onDismiss: () -> Unit,
  strings: FluidAiSettingsStrings,
  glass: Boolean,
  modifier: Modifier = Modifier,
) {
  FluidCard(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }, glass = glass) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidIcon(
        imageVector = if (rotating) FluidIcons.Shuffle else FluidIcons.AutoAwesome,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(22.dp),
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(strings.tipTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(if (rotating) strings.tipRotating else strings.tipDefault, style = MaterialTheme.typography.bodyMedium)
        // Sotto la frase e non a fianco; e se i due tasti non ci stanno su una riga, il secondo va sotto, intero.
        FlowRow(
          Modifier.padding(top = 6.dp).testTag(MODEL_TIP_ACTIONS_TAG),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FluidPillAction(icon = FluidIcons.Check, label = strings.tipChoose, onClick = onChoose)
          FluidPillAction(icon = FluidIcons.Close, label = strings.tipDismiss, onClick = onDismiss)
        }
      }
    }
  }
}

/**
 * La scelta guidata dello stile in un foglio (`FluidAiStyleGuide`, `inSheet = true`). «Va bene» applica lo stile con la
 * stessa strada delle impostazioni; «Scegli a mano» chiude il foglio e apre la sezione dei modelli. Senza un servizio
 * verificato la scelta non ha di che lavorare: si va ai modelli.
 */
@Composable
internal fun ModelStyleGuideSheet(
  visible: Boolean,
  state: ChatUiState,
  onDismiss: () -> Unit,
  onDone: (dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice) -> Unit,
  onManual: () -> Unit,
) {
  val provider = primaryService(state)
  LaunchedEffect(visible, provider) { if (visible && provider == null) onManual() }
  FluidGlassModalPortal(
    visible = visible && provider != null,
    onDismissRequest = onDismiss,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = "Scegli lo stile",
  ) {
    provider?.let {
      FluidAiStyleGuide(
        provider = it,
        catalogue = state.catalogues[it],
        initial = state.settings.modelStyle,
        onDone = onDone,
        onManual = onManual,
        strings = AriaModelStrings,
        inSheet = true,
        modifier = Modifier.testTag(MODEL_STYLE_GUIDE_TAG),
      )
    }
  }
}

internal const val MODEL_TIP_TAG = "chat-model-tip"
internal const val MODEL_TIP_ACTIONS_TAG = "chat-model-tip-actions"
internal const val MODEL_STYLE_GUIDE_TAG = "chat-model-style-guide"
