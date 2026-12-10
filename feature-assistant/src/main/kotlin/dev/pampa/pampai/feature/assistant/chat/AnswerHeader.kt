package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantReasoning
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.db.Run
import kotlinx.coroutines.delay

/**
 * Cosa sta sopra una risposta della chat: mentre lavora la Perla piccola e il passo in corso, a risposta finita
 * «Ci ho lavorato 8 s», che si apre sui passi. Un posto solo per le due, come nella card della sessione, perche' arrivano
 * insieme: a fine risposta lo stato sparisce (`Done` non ne ha) e i passi del run compaiono (la riga del run si scrive alla
 * fine). Due blocchi separati erano un salto doppio del testo sotto.
 *
 * F12.pampai.6b1 (P-05, § 4): il passo in corso e la sequenza sono `FluidAssistantReasoning` dell'engine, coi passi del
 * `ChatViewModel` mentre lavora e quelli del `Run` dopo ([ChatSteps]). `RunSteps` (modelli, gruppi, argomenti) esce dalla
 * chat: resta nel foglio «Dettagli» e nella card della sessione.
 */
@Immutable
internal sealed interface AnswerHeaderState {
  /** Quale posto occupa: il crossfade scatta fra posti diversi, non a ogni nuovo passo. */
  val slot: Int

  /**
   * Mentre lavora. [live]: lo stato dell'assistente, per la Perla piccola accanto (F12.pampai.6a). [steps]: i passi della
   * domanda in corso; vuoti, la riga e' il solo [text].
   */
  data class Status(val text: String, val live: AssistantState? = null, val steps: List<AiStatusStep> = emptyList()) : AnswerHeaderState {
    override val slot = 0
  }

  /** A risposta finita: i passi ricostruiti dal [run], chiusi, con il tempo di lavoro. */
  data class Steps(val run: Run, val steps: List<AiStatusStep>, val workMillis: Long?) : AnswerHeaderState {
    override val slot = 1
  }

  data object None : AnswerHeaderState {
    override val slot = 2
  }
}

/** Lo stato di lavoro piu' recente di una risposta, per tenerlo al suo posto finche' arriva il run. */
private class StatusMemo {
  var last: AnswerHeaderState.Status? = null
}

/**
 * Quale intestazione mostrare. Fra `Done` e la riga del run che arriva da Room passano pochi fotogrammi: l'ultimo stato
 * resta li' (al massimo [RunHoldMillis]) invece di chiudersi e riaprirsi, cosi' il posto non si stringe per poi allargarsi.
 *
 * @param provider chi stava rispondendo, per la riga senza passi («Groq ha raggiunto il limite»).
 * @param steps i passi della domanda in corso (`ChatUiState.liveSteps`).
 * @param runSteps i passi di una risposta salvata, dal suo run ([ChatSteps.fromRun]).
 */
@Composable
internal fun rememberAnswerHeader(
  live: AssistantState?,
  run: Run?,
  provider: ProviderId?,
  steps: List<AiStatusStep> = emptyList(),
  runSteps: (Run) -> List<AiStatusStep> = { emptyList() },
): AnswerHeaderState {
  val busy = live?.takeIf { it.isBusy }
  val status = busy?.let { working ->
    val text = steps.lastOrNull()?.line ?: AssistantTexts.statusLine(working, provider)
    text?.let { AnswerHeaderState.Status(it, working, steps) }
  }
  val memo = remember { StatusMemo() }
  if (status != null) memo.last = status
  val awaitingRun = live is AssistantState.Done && run == null
  var holdOver by remember { mutableStateOf(false) }
  LaunchedEffect(awaitingRun) {
    if (!awaitingRun) return@LaunchedEffect
    delay(RunHoldMillis)
    holdOver = true
  }
  val saved = if (status == null && run != null && runHasSteps(run)) remember(run) { runSteps(run) } else emptyList()
  return when {
    status != null -> status
    saved.isNotEmpty() -> AnswerHeaderState.Steps(run!!, saved, run.durationMillis)
    awaitingRun && !holdOver -> memo.last?.copy(live = live) ?: AnswerHeaderState.None
    else -> AnswerHeaderState.None
  }
}

/**
 * Il posto sopra la risposta. Il passaggio fra il lavoro e i passi e' un crossfade con la misura animata, le stesse molle
 * della card della sessione: il testo sotto scivola, non salta. Con il moto ridotto il cambio e' immediato.
 */
@Composable
internal fun AnswerHeader(header: AnswerHeaderState) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  AnimatedContent(
    targetState = header,
    contentKey = { it.slot },
    transitionSpec = {
      if (reducedMotion) {
        EnterTransition.None togetherWith ExitTransition.None
      } else {
        fadeIn(FluidMotion.crossFade()) togetherWith fadeOut(FluidMotion.crossFade()) using
          SizeTransform(clip = false) { _, _ -> FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy) }
      }
    },
    label = "answerHeader",
  ) { shown ->
    // Giro 1 (Sonnet 6): la riga di stato e' una regione viva, ma durante un'attesa per un limite TalkBack la dice solo al
    // primo secondo («Groq ha raggiunto il limite: riprovo fra 20 s»), non a ogni secondo; quando Aria riprova torna a parlare.
    val waitSpeech = remember { WaitSpeech() }
    val speaks = waitSpeech.speaks((shown as? AnswerHeaderState.Status)?.live)
    val liveRegion = if (speaks) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
    // Giro 2 (Sonnet 4): l'attesa a parole intere per TalkBack, non «1 min 15 s». F12.pampai.6b1 (D6 del collaudo
    // sull'emulatore): vale per tutte e due le righe, anche per quella dei passi (l'orologio e la freccia), che durante
    // l'attesa dell'engine e' quella che si vede. Sull'intestazione dei passi la descrizione sta in testa alla catena dei
    // modificatori, quindi prende il posto della riga dell'engine («…riprovo fra 16 s»).
    val spoken = (shown as? AnswerHeaderState.Status)?.let { status ->
      AssistantTexts.spokenStatus(status.live ?: AssistantState.Idle)?.let { words -> Modifier.semantics { contentDescription = words } }
    } ?: Modifier
    when (shown) {
      is AnswerHeaderState.Status -> Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // Lo stesso spazio sotto dei passi: scambiandosi, il testo sotto non si muove.
        modifier = Modifier.padding(bottom = 8.dp),
      ) {
        // F12.pampai.6a (PA-07): la Perla piccola, muta (la riga accanto lo dice gia' a TalkBack), animata solo mentre Aria
        // lavora. E' la sola Perla animata della pagina: i messaggi chiusi non hanno la riga di stato.
        AriaStatusMark(live = shown.live, modifier = Modifier.padding(top = 2.dp))
        if (shown.steps.isEmpty()) {
          Text(
            text = shown.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.CenterVertically).then(liveRegion).then(spoken),
          )
        } else {
          // Il passo in corso con l'icona dell'app (o il glifo); al tocco si apre la sequenza.
          FluidAssistantReasoning(
            steps = shown.steps,
            working = true,
            modifier = Modifier.weight(1f),
            headerModifier = spoken.then(liveRegion),
          )
        }
      }
      is AnswerHeaderState.Steps -> FluidAssistantReasoning(
        steps = shown.steps,
        working = false,
        workMillis = shown.workMillis,
        modifier = Modifier.padding(bottom = 8.dp),
      )
      AnswerHeaderState.None -> Unit
    }
  }
}

/**
 * F12.pampai.6b1 (giro 1, Sonnet 6) · Quando la riga di stato parla a TalkBack: sempre, tranne durante un'attesa per un
 * limite dopo il suo primo secondo. Un'attesa nuova parla di nuovo. Giro 2 (Sonnet 6): l'attesa nuova si riconosce dal
 * conto che risale rispetto all'**ultimo** valore visto, non al primo: una seconda attesa piu' corta della prima (60 s, poi
 * 30 s, con lo stato in mezzo saltato) parla anche lei.
 */
internal class WaitSpeech {
  private var start: Int? = null
  private var last: Int? = null

  fun speaks(live: AssistantState?): Boolean {
    val waiting = live as? AssistantState.WaitingRateLimit
    if (waiting == null) {
      start = null
      last = null
      return true
    }
    val before = last
    last = waiting.secondsLeft
    if (before == null || waiting.secondsLeft > before) {
      start = waiting.secondsLeft
      return true
    }
    return waiting.secondsLeft == start
  }
}

/** Quanto lo stato aspetta il run dopo `Done`, prima di chiudersi da solo (come nella sessione). */
private const val RunHoldMillis = 400L
