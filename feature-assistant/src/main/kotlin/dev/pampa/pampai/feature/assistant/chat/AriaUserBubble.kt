// Ripiego P-63: si toglie quando FluidUserBubble ha forma e vetro
package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidMessageAction
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu

/** Domanda neutra su fondo libero. Il menu e le azioni di accessibilità restano sulla bolla. */
@Composable
internal fun AriaUserBubble(
  text: String,
  modifier: Modifier = Modifier,
  actions: List<FluidMessageAction> = emptyList(),
  extraAccessibilityActions: List<CustomAccessibilityAction> = emptyList(),
  leading: (@Composable () -> Unit)? = null,
  attachments: (@Composable ColumnScope.() -> Unit)? = null,
  below: (@Composable () -> Unit)? = null,
  maxWidthFraction: Float = 0.86f,
) {
  val menu = rememberFluidContextMenu(actions = { actions.map { FluidContextAction(it.label, it.icon, onClick = it.onClick) } })
  val talkBack = actions.map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } } + extraAccessibilityActions
  val palette = MaterialTheme.colorScheme
  val surface = palette.onSurface.copy(alpha = 0.095f).compositeOver(palette.surfaceContainerLowest)
  Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val maxBubble = maxWidth * maxWidthFraction
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        leading?.invoke()
        Column(
          modifier = Modifier
            .widthIn(max = maxBubble)
            .then(if (actions.isNotEmpty()) Modifier.fluidContextMenuAnchor(menu).fluidPressable(onLongClick = { menu.open() }, pressedScale = 1f, haptic = null) else Modifier)
            .semantics {
              customActions = talkBack
              ariaUserBubble = surface
            }
            .questionTail(surface)
            .background(surface, AriaUserBubbleShape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        ) {
          Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
          attachments?.let {
            Spacer(Modifier.height(8.dp))
            it()
          }
        }
      }
    }
    below?.invoke()
  }
}

/** La forma del fumetto: 22 dp agli angoli e 6 in basso dal lato di chi parla (la fine della riga). */
internal val AriaUserBubbleShape = ContinuousCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp)

internal val AriaUserBubbleKey = SemanticsPropertyKey<Color>("AriaUserBubble")
internal var SemanticsPropertyReceiver.ariaUserBubble by AriaUserBubbleKey

/** P-63. Raccordo sul lato finale, dipinto nello spazio fra i messaggi. */
private fun Modifier.questionTail(tint: Color) = drawWithCache {
  val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
  val edge = if (direction > 0) size.width else 0f
  fun x(inset: Float) = edge - direction * inset.dp.toPx()
  val bottom = size.height
  val tail = Path().apply {
    moveTo(x(15f), bottom - 5.dp.toPx())
    lineTo(x(2f), bottom - 9.dp.toPx())
    cubicTo(x(3f), bottom - 3.dp.toPx(), x(2f), bottom, x(-1f), bottom + 4.dp.toPx())
    cubicTo(x(5f), bottom + 3.dp.toPx(), x(10f), bottom, x(15f), bottom - 5.dp.toPx())
    close()
  }
  onDrawBehind { drawPath(tail, tint) }
}
