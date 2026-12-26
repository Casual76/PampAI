package dev.pampa.pampai.feature.assistant.session

import kotlinx.coroutines.launch

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.aiui.chat.*
import dev.antigravity.fluidengine.aiui.voice.rememberFluidDictationGlowHalo
import dev.antigravity.fluidengine.imelink.FluidImeLink
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.feature.assistant.chat.AriaChatStrings
import dev.pampa.pampai.feature.assistant.chat.AssistantComposer
import dev.pampa.pampai.feature.assistant.chat.COMPOSER_MAX_LINES
import dev.pampa.pampai.feature.assistant.chat.leftAfter
import kotlinx.coroutines.flow.StateFlow

/** Il segnaposto del campo del pop-up (P-80: la proposta della tastiera, decisa nella .8a). */
internal const val SessionPlaceholder = "Scrivi ad Aria…"

/**
 * Il campo del pop-up nello stile della .6c: la capsula di vetro in linea, «Allega lo schermo» a sinistra, il disco
 * primario di Invio (34 dp in un bersaglio di 48) e microfono, stop, «zitta» a destra.
 *
 * F12.pampai.8a:
 * - il campo si dichiara alla Fluid Keyboard ([imeLink]): aspetto «modo Aria» e dettatura in sincronia;
 * - **il campo resta fermo** mentre si detta o si chiede a voce: le parole grandi le mostra il pop-up (`FluidLiveDictationText`
 *   nella zona dei tasti o sopra il campo), qui c'è solo la luce del fascio (P-78) **dentro** la capsula;
 * - il microfono a tastiera aperta detta nel campo ([onDictate]); a tastiera chiusa chiede ad Aria a voce ([onVoice]), come
 *   prima.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SessionBar(
  stamp: Long,
  text: String,
  currentText: () -> String,
  onTextChange: (String) -> Unit,
  state: AssistantState,
  textMode: Boolean,
  speaking: Boolean,
  hasAttachments: Boolean,
  backdrop: GlassBackdropState,
  micLevel: StateFlow<MicLevel>,
  onAsk: suspend (String) -> Boolean,
  onVoice: () -> Unit,
  onStopVoice: () -> Unit,
  onStop: () -> Unit,
  onStopSpeaking: () -> Unit,
  onAttachScreen: () -> Unit,
  preparingVoice: Boolean = false,
  imeLink: FluidImeLink? = null,
  onDictate: (() -> Unit)? = null,
  keyboardOpen: Boolean = WindowInsets.isImeVisible,
  /** Quante righe può prendere il campo prima di scorrere dentro: le conta il pop-up, che sa quanto posto ha. */
  maxLines: Int = COMPOSER_MAX_LINES,
  /** Falso: niente «Preparo la richiesta…» sopra il campo, perché non ci sta. Lo dice già lo Stop. */
  preparingLine: Boolean = true,
) {
  val listening = state is AssistantState.Listening
  val transcribing = state is AssistantState.Transcribing
  val focus = remember { FocusRequester() }
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // P-78 · Il fascio sul campo: sale col livello della voce, scorre mentre trascrive, ritagliato dentro la capsula.
  val halo = rememberFluidDictationGlowHalo(
    level = { micLevel.value.level },
    processing = transcribing,
    active = listening || transcribing,
    darkTheme = MaterialTheme.colorScheme.surface.luminance() < .5f,
    reducedMotion = reducedMotion,
  )
  LaunchedEffect(stamp, textMode, listening) {
    if (textMode && !listening) runCatching { focus.requestFocus() }
  }
  val sendScope = rememberCoroutineScope()
  var preparing by remember { mutableStateOf(false) }
  var preparation by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  fun submit() {
    // Il testo di adesso: [text] è quello dell'ultimo disegno.
    val captured = currentText()
    // SessionController has no queue contract. Keep the draft while the current request runs.
    if (state.isBusy || (captured.isBlank() && !hasAttachments)) return
    if (preparing || preparingVoice) return
    preparing = true
    preparation = sendScope.launch { try { if (onAsk(captured)) leftAfter(captured, currentText())?.let(onTextChange) } finally { preparing = false; preparation = null } }
  }
  // A tastiera aperta (o con qualcosa da completare) il microfono detta nel campo; a tastiera chiusa chiede ad Aria.
  val voice: () -> Unit = { if (onDictate != null && (keyboardOpen || text.isNotBlank())) onDictate() else onVoice() }
  AssistantComposer(
    value = text, onValueChange = onTextChange, backdrop = backdrop,
    inlineField = true,
    placeholder = when {
      listening -> "Ti ascolto…"
      transcribing -> "Scrivo…"
      else -> SessionPlaceholder
    },
    action = if (preparing || preparingVoice) FluidComposerAction.Stop else fluidComposerAction(hasInput = text.isNotBlank() || hasAttachments,
      busy = state.isBusy, listening = listening || transcribing, speaking = speaking)
      .let { if (it == FluidComposerAction.StopAndQueue) FluidComposerAction.Stop else it },
    preparing = preparingLine && (preparing || preparingVoice),
    onSend = { submit() }, onStop = { if (preparing) preparation?.cancel() else onStop() }, onVoice = voice,
    onStopListening = { if (transcribing) onStop() else onStopVoice() }, onMute = onStopSpeaking,
    strings = AriaChatStrings, focusRequester = focus, maxLines = maxLines,
    // Session host owns microphone permission before it starts the voice session.
    requestMicPermission = false,
    leading = { controlBackdrop ->
      FluidGlassRoundButton(Icons.Rounded.Screenshot, "Allega lo schermo", controlBackdrop,
        modifier = Modifier.size(48.dp), onClick = onAttachScreen)
    },
    // Il campo non lascia il posto alla riga della voce: le parole dal vivo stanno nella zona dei tasti o sopra il campo.
    voiceLine = null,
    voiceActive = false,
    glow = null,
    dictationHalo = halo,
    imeLink = imeLink,
  )
}

internal const val OrbMillis = 0L
