// Ripiego P-63: si toglie quando FluidUserBubble ha forma e vetro
package dev.pampa.pampai.feature.assistant.chat

import android.os.Build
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidMessageAction
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu

/**
 * F12.pampai.6b1 (G2, § 2.1) · La domanda nella forma `22/22/22/6` sul vetro: **ripiego di P-63** finche' `FluidUserBubble`
 * dell'engine (oggi un fondo `primaryContainer` con 18 dp uguali, il vetro solo con `style = Card`) non sa forma e vetro.
 *
 * Lo stesso contratto di `FluidUserBubble`: [actions] sono le voci del menu di pressione lunga **e** di TalkBack,
 * [extraAccessibilityActions] le altre solo per TalkBack (le versioni), [leading] fuori a sinistra, [attachments] dentro
 * sotto il testo, [below] sotto la bolla (la matita e le frecce delle versioni); larga al piu' l'86% della riga, padding
 * 16/12 dp, testo `bodyLarge` in `onPrimaryContainer`.
 *
 * - **La forma**: il beccuccio dal lato di chi parla, in basso alla fine della riga (`start/end` lo specchiano in RTL).
 * - **Il vetro**: sul canvas della pagina ([LocalFluidCanvasBackdrop], il fondale con l'aurora), **mai** sul corpo della
 *   lista (si campionerebbe da sola). Senza canvas, o sotto Android 12, il fondo opaco di sempre. La tinta da' al vetro il
 *   colore `primaryContainer` (una tinta a cui l'app ha dato un colore resta dipinta: `GlassTintMode.Fixed`).
 * - **Sopra l'aurora** ([LocalChatAuroraPresent]): ricampiona ogni [ChatGlassResampleMillis] come la barra e il composer;
 *   a riposo il campione unico di serie del vetro del contenuto.
 */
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
  val surface = ariaUserBubbleSurface(LocalChatAuroraPresent.current)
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
              ariaUserBubble = surface.spec
            }
            .then(surface.modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
          Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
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

/** L'aurora del fondale della chat c'e' (mentre Aria lavora): i vetri del contenuto ricampionano a intervalli. */
internal val LocalChatAuroraPresent = compositionLocalOf { false }

/** Come e' fatta la bolla, per le prove: vetro o no, e ogni quanto ricampiona (0 = un campione solo). */
internal data class AriaUserBubbleSpec(val glass: Boolean, val sampleOnce: Boolean, val resampleIntervalMillis: Long)

internal val AriaUserBubbleKey = SemanticsPropertyKey<AriaUserBubbleSpec>("AriaUserBubble")
internal var SemanticsPropertyReceiver.ariaUserBubble by AriaUserBubbleKey

private class BubbleSurface(val modifier: Modifier, val spec: AriaUserBubbleSpec)

@Composable
private fun ariaUserBubbleSurface(auroraPresent: Boolean): BubbleSurface {
  val canvas = LocalFluidCanvasBackdrop.current
  val container = MaterialTheme.colorScheme.primaryContainer
  if (canvas == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
    return BubbleSurface(Modifier.background(container, AriaUserBubbleShape), AriaUserBubbleSpec(glass = false, sampleOnce = false, resampleIntervalMillis = 0L))
  }
  val sampleOnce = !auroraPresent
  val interval = if (auroraPresent) ChatGlassResampleMillis else 0L
  val tint = GlassTint(overlay = container.copy(alpha = BubbleTintAlpha), fallback = container, hairline = Color.Transparent, mode = GlassTintMode.Fixed)
  return BubbleSurface(
    Modifier.glassSurface(
      state = canvas,
      tint = tint,
      shape = AriaUserBubbleShape,
      role = GlassRole.Content,
      sampleOnce = sampleOnce,
      resampleIntervalMillis = interval,
    ),
    AriaUserBubbleSpec(glass = true, sampleOnce = sampleOnce, resampleIntervalMillis = interval),
  )
}

/** Quanto colore resta sul vetro della domanda: abbastanza perche' il testo `onPrimaryContainer` si legga sopra l'aurora. */
private const val BubbleTintAlpha = 0.78f
