package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Text
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.*
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.ui.fluid.*

/** Shared app/session layout using Fluid fields, glass and actions.
 * Chat puts context inside the field. The system overlay retains its model row.
 * Keep permissions and action selection identical to the engine composer contract.
 */
@Composable
internal fun AssistantComposer(
  value: String,
  onValueChange: (String) -> Unit,
  backdrop: GlassBackdropState,
  action: FluidComposerAction,
  onSend: () -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String = FluidChatStrings().composerPlaceholder,
  strings: FluidChatStrings = FluidChatStrings(),
  onStop: () -> Unit = {},
  onVoice: () -> Unit = {},
  /** PA-04: la richiesta del permesso del microfono ha avuto un «no». */
  onMicDenied: () -> Unit = {},
  onStopListening: () -> Unit = {},
  onMute: () -> Unit = {},
  pills: (@Composable () -> Unit)? = null,
  leading: (@Composable RowScope.(controlBackdrop: GlassBackdropState) -> Unit)? = null,
  chips: (@Composable RowScope.() -> Unit)? = null,
  voiceLine: (@Composable () -> Unit)? = null,
  glow: FluidListeningGlow? = null,
  focusRequester: FocusRequester? = null,
  maxLines: Int = 4,
  requestMicPermission: Boolean = true,
  onBoundsChange: ((Rect) -> Unit)? = null,
  resampleIntervalMillis: Long = 0L,
  shape: Shape = ComposerShape,
  voiceActive: Boolean = action == FluidComposerAction.StopListening,
  preparing: Boolean = false,
  inlineField: Boolean = false,
) {
  val context = LocalContext.current
  // Il materiale della capsula, pubblicato per i tasti che ci stanno sopra: una lente appoggiata su
  // vetro smerigliato mostra la smerigliatura, non la pagina sotto.
  val composerGlass = rememberGlassBackdrop()
  val controlBackdrop = rememberCombinedGlassBackdrop(backdrop, composerGlass)
  // System-session Compose hosts have no ActivityResultRegistryOwner. Only app hosts request here.
  val micLauncher = if (requestMicPermission) {
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) onVoice() else onMicDenied() }
  } else null
  val inputFocus = focusRequester ?: remember { FocusRequester() }

  // Barra di sistema e chat hanno gli stessi comandi e permessi, con impaginazioni diverse.
  val input: @Composable () -> Unit = {
    if (voiceActive && voiceLine != null) voiceLine()
    else FluidComposerField(
      value = value, onValueChange = onValueChange, placeholder = placeholder, enabled = true,
      onSend = onSend, maxLines = maxLines, modifier = Modifier.fillMaxWidth().focusRequester(inputFocus),
    )
  }
  val controls: @Composable RowScope.(GlassBackdropState) -> Unit = { buttons ->
    when (action) {
      FluidComposerAction.StopListening -> FluidGlassRoundButton(Icons.Rounded.Stop, strings.voiceStop, buttons, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error, onClick = onStopListening)
      FluidComposerAction.StopAndQueue -> {
        FluidGlassRoundButton(Icons.Rounded.Stop, strings.stop, buttons, modifier = Modifier.size(48.dp), onClick = onStop)
        if (inlineField) chips?.invoke(this) else Spacer(Modifier.width(8.dp))
        FluidGlassRoundButton(Icons.Rounded.ArrowUpward, strings.sendQueued, buttons, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary, onClick = onSend)
      }
      FluidComposerAction.Stop -> FluidGlassRoundButton(Icons.Rounded.Stop, strings.stop, buttons, modifier = Modifier.size(48.dp), onClick = onStop)
      FluidComposerAction.Mute -> FluidGlassRoundButton(Icons.AutoMirrored.Rounded.VolumeOff, strings.mute, buttons, modifier = Modifier.size(48.dp), onClick = onMute)
      FluidComposerAction.Voice -> FluidGlassRoundButton(
        Icons.Rounded.Mic,
        strings.voiceStart,
        buttons,
        modifier = Modifier.size(48.dp),
        onClick = {
          if (!requestMicPermission || Microphone.granted(context)) onVoice()
          else micLauncher?.launch(Manifest.permission.RECORD_AUDIO)
        },
      )
      FluidComposerAction.Send -> FluidGlassRoundButton(Icons.Rounded.ArrowUpward, strings.send, buttons, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary, onClick = onSend)
    }
  }
  val surface = Modifier
    .onGloballyPositioned { onBoundsChange?.invoke(it.boundsInRoot()) }
    .glassSurface(
      state = backdrop, tint = GlassDefaults.floatingTint(), shape = shape, role = GlassRole.Floating,
      exports = composerGlass, resampleIntervalMillis = resampleIntervalMillis,
    )
  val listening = if (glow != null && !LocalFluidMotionPolicy.current.reducedMotion)
    Modifier.fluidListeningGlow(glow, shape) else Modifier

  Column(modifier) {
    if (preparing || pills != null) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(bottom = 8.dp, start = 4.dp),
      ) {
        if (preparing) Text("Preparo la richiesta…", style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        pills?.invoke()
      }
    }
    if (inlineField) {
      // Finché P-70 non è disponibile. Il campo cresce verso l'alto, i comandi restano in fondo.
      // Il microfono ha un vetro suo. Quando si scrive, al suo posto compare l'invio dentro il campo.
      val mic = action == FluidComposerAction.Voice
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        leading?.invoke(this, backdrop)
        Row(
          // FluidComposerField ha già 10 dp di margine per lato.
          Modifier.weight(1f).then(listening).then(surface).heightIn(min = 48.dp).padding(start = 6.dp, end = 2.dp),
          verticalAlignment = Alignment.Bottom,
        ) {
          Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { input() }
          if (action != FluidComposerAction.StopAndQueue) chips?.invoke(this)
          if (!mic) controls(controlBackdrop)
        }
        if (mic) controls(backdrop)
      }
    } else {
      Box(listening) {
        Column(Modifier.fillMaxWidth().then(surface).padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)) {
          input()
          Spacer(Modifier.height(6.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            leading?.invoke(this, controlBackdrop)
            if (leading != null) Spacer(Modifier.width(8.dp))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { chips?.invoke(this) }
            controls(controlBackdrop)
          }
        }
      }
    }
  }
}
