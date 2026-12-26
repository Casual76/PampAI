package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMark
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMarkDefaults
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.ariaState

/**
 * F12.pampai.6a (PA-07) · La Perla di Aria nella chat: il logo vivo dell'engine ([FluidAriaMark]) al posto della «a»
 * disegnata a mano che c'era qui. Due posti, e mai di piu' (la regola dell'engine: **al massimo una Perla animata per
 * pagina**):
 * - la pagina vuota ([AriaGreetingMark]): grande, animata, a riposo;
 * - l'intestazione della risposta viva ([AriaStatusMark]): piccola, accanto alla riga di stato, animata solo mentre Aria
 *   lavora, e **muta** per TalkBack (`announce = false`): la riga di stato lo dice gia', due annunci sarebbero uno di
 *   troppo.
 *
 * Le due non stanno mai insieme: la pagina vuota non ha risposte, e l'intestazione c'e' solo sulla risposta in corso.
 * Nessuna Perla nei messaggi chiusi ne' nel campo di testo. Lo stato viene da quello dell'assistente
 * (`AssistantState.ariaState()`), senza una seconda macchina a stati.
 */
@Composable
internal fun AriaGreetingMark(modifier: Modifier = Modifier) {
  AriaPearl(
    state = FluidAriaState.Idle,
    size = FluidAriaMarkDefaults.Large,
    animated = true,
    // Sotto c'e' il titolo «Aria»: la Perla a riposo direbbe «Aria» una seconda volta.
    announce = false,
    tag = AriaPearlTags.Greeting,
    modifier = modifier,
  )
}

/** La Perla piccola accanto alla riga di stato della risposta viva: [live] e' lo stato dell'assistente. */
@Composable
internal fun AriaStatusMark(live: AssistantState?, modifier: Modifier = Modifier) {
  AriaPearl(
    state = live?.ariaState() ?: FluidAriaState.Idle,
    size = FluidAriaMarkDefaults.Small,
    animated = live?.isBusy == true,
    announce = false,
    tag = AriaPearlTags.Status,
    modifier = modifier,
  )
}

/**
 * F12.pampai.8a · La Perla nel campo del pop-up di Aria (2.0.2: prima nell'intestazione): **l'unica Perla animata della finestra**, con lo
 * stato che viene dritto da quello dell'assistente ([live], `ariaState()`) e la voce dal microfono ([level], letta solo
 * nel disegno). Annuncia lo stato a TalkBack solo quando nessuna card lo dice gia' ([announce]).
 */
@Composable
internal fun AriaSessionMark(live: AssistantState, level: () -> Float, announce: Boolean, modifier: Modifier = Modifier, size: Dp = AriaSessionMarkSize) {
  val state = live.ariaState()
  Box(modifier.testTag(AriaPearlTags.Session).semantics { this[AriaPearlTags.State] = state }) {
    AriaPearl(
      state = state,
      size = size,
      animated = true,
      announce = announce,
      tag = AriaPearlTags.SessionMark,
      modifier = Modifier,
      level = level,
    )
  }
}

/** La Perla del pop-up: con la capsula alta 56 dp la misura piccola dell'engine (24) sembrava un puntino. */
internal val AriaSessionMarkSize: Dp = 32.dp

/** I segni per le prove: dove sta la Perla e com'e' stata chiesta (misura, animata, annunciata). */
internal object AriaPearlTags {
  const val Greeting = "aria-pearl-greeting"
  const val Status = "aria-pearl-status"

  /** La Perla del pop-up (F12.pampai.8a) e il suo contenitore. */
  const val Session = "aria-pearl-session"
  const val SessionMark = "aria-pearl-session-mark"

  /** La Perla come l'ha chiesta PampAI (per contare quelle animate in una pagina). */
  val Spec = SemanticsPropertyKey<AriaPearlSpec>("PampaiAriaPearl")

  /** Lo stato mostrato dalla Perla del pop-up. */
  val State = SemanticsPropertyKey<FluidAriaState>("PampaiAriaPearlState")
}

internal data class AriaPearlSpec(val size: Dp, val animated: Boolean, val announce: Boolean)

@Composable
private fun AriaPearl(
  state: FluidAriaState,
  size: Dp,
  animated: Boolean,
  announce: Boolean,
  tag: String,
  modifier: Modifier,
  level: () -> Float = FluidAriaMarkDefaults.Silent,
) {
  // Il contenitore porta solo il segno per le prove: la semantica della Perla (lo stato a parole, o niente) e' sua.
  Box(modifier.testTag(tag).semantics { this[AriaPearlTags.Spec] = AriaPearlSpec(size, animated, announce) }) {
    FluidAriaMark(state = state, size = size, level = level, animated = animated, announce = announce)
  }
}
