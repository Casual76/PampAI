package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidModelTip
import dev.antigravity.fluidengine.aiui.chat.FluidModelTipCard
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
  FluidModelTipCard(
    rotating = provider != null && FluidModelTip.rotating(provider, state.settings.chatModel(provider)),
    onChoose = onChoose,
    onDismiss = onDismiss,
    strings = AriaModelStrings,
    glass = !LocalChatAuroraPresent.current,
    modifier = Modifier.testTag(MODEL_TIP_TAG),
  )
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
internal const val MODEL_STYLE_GUIDE_TAG = "chat-model-style-guide"
