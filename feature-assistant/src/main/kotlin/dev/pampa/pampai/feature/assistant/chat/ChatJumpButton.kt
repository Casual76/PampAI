package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowDownward
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons

/** F12.pampai.6b3 (tappa 7, § 2.4) · Nome per TalkBack della pillola ↓. */
internal const val CHAT_JUMP_LABEL = "Vai in fondo"

/** F12.pampai.6b3 (tappa 7, § 2.4) · Tag di prova della pillola ↓. */
internal const val CHAT_JUMP_BUTTON_TAG = "chat-jump-bottom"

/**
 * F12.pampai.6b3 (tappa 7, § 2.4, C2) · La pillola tonda di vetro ↓ sopra il campo quando il
 * lettore si e' staccato dal fondo (`scroll.positioned && !scroll.following.value && hasTurns`).
 * Al tocco riporta in fondo e riaggancia il seguito (`jumpToEndAndFollow`), con la sola
 * vibrazione `Tap` del tasto. Entra ed esce con dissolvenza + scala da [FluidMotion]; con
 * «Riduci movimento» entra ed esce di colpo.
 */
@Composable
internal fun ChatJumpButton(
  visible: Boolean,
  backdrop: GlassBackdropState,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  AnimatedVisibility(
    visible = visible,
    modifier = modifier,
    enter = if (reduced) EnterTransition.None
    else fadeIn(FluidMotion.crossFade()) + scaleIn(FluidMotion.snappy(), initialScale = 0.85f),
    exit = if (reduced) ExitTransition.None
    else fadeOut(FluidMotion.crossFade()) + scaleOut(FluidMotion.snappy(), targetScale = 0.85f),
  ) {
    FluidGlassIconButton(
      onClick = onClick,
      backdrop = backdrop,
      size = FluidGlassSize.Compact,
      modifier = Modifier.testTag(CHAT_JUMP_BUTTON_TAG),
    ) {
      FluidIcon(FluidIcons.ArrowDownward, contentDescription = CHAT_JUMP_LABEL)
    }
  }
}
