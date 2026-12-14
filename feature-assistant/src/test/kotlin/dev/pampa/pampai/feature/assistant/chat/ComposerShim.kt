package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState

/**
 * F12.pampai.6c · Per le prove scritte col composer di prima (`Composer(backdrop, state, composer, …)`): lo stesso campo
 * della chat ([ChatField], `fluidAssistantField` col pannello del «+»), dentro una `FluidScreen` vuota che lo disegna in
 * basso. Il vetro lo rifrange la schermata: [backdrop] e [resampleIntervalMillis] restano nella firma e non servono piu'.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun Composer(
  backdrop: GlassBackdropState,
  state: ChatUiState,
  composer: ComposerState,
  model: ComposerModel = ComposerModel(),
  feeds: ComposerFeeds = remember { ComposerFeeds() },
  actions: ComposerActions = remember { ComposerActions() },
  resampleIntervalMillis: Long = 0L,
  metrics: ChatFieldMetrics = remember { ChatFieldMetrics() },
) {
  ChatField(state, composer, model, feeds, actions, mediaSources = { emptyList() }, metrics = metrics) { field ->
    FluidScreen(title = "", search = field, overlay = { metrics.readVeil() }) { }
  }
}
