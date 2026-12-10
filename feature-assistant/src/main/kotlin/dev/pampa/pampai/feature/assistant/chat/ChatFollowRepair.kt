package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.jumpToEnd
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/*
 * Correzioni dopo il collaudo sul Tab S9 (riga 2) · La seconda fila di tasti sotto una risposta fallita restava dietro il
 * campo. La causa sta nella regola del fondo dell'engine (`FluidFollowRule.decide`, `FluidFollowBottom.kt`): mentre la lista
 * scorre (`isScrollInProgress`) il seguito si decide come se scorresse il dito, «in fondo se a meno di 48 dp», anche quando
 * a scorrere e' l'engine stesso (il salto animato in fondo dopo l'invio, o quando l'ultimo item esce di vista). Se in quei
 * 300–400 ms la risposta cresce di piu' di 48 dp (la frase d'errore e due file di tasti, ~110 dp; con una fila ~60 dp, al
 * limite) il seguito si spegne da solo, e finita l'animazione nessuno riporta in fondo. Il padding in fondo alla lista era
 * giusto: con una fila sola il fondo tornava, con due no.
 *
 * Ripiego di PampAI (nota per l'engine nel report, § 14): se il seguito si spegne **senza un dito** (nessun trascinamento
 * dalla lista), a scorrimento finito lo si riaccende e si torna in fondo. Un trascinamento vero lo lascia spento finche' non
 * si torna in fondo (o non si manda una domanda), come vuole la regola dell'engine.
 */

/** Lo scarto dell'engine sotto il quale si e' ancora «in fondo» (`FollowSlack`, privato in `FluidFollowBottom.kt`). */
private val FollowSlack = 48.dp

/**
 * La regola del ripiego, pura. [sample] guarda il seguito dell'engine a ogni misura della lista e dice se va riacceso
 * adesso; [onDrag] e' il dito che trascina la lista; [onReveal] una domanda appena mandata.
 */
internal class FollowRepairRule {
  private var lastFollow: Boolean? = null
  private var lost = false
  private var touched = false

  fun onDrag() {
    touched = true
    lost = false
  }

  fun onReveal() {
    touched = false
  }

  /** Vero: il seguito si e' spento da solo ed e' finito lo scorrimento, va riacceso e si torna in fondo. */
  fun sample(follow: Boolean, scrolling: Boolean, distance: Int?, slackPx: Int): Boolean {
    // Tornato in fondo da se': il seguito e' di nuovo dell'engine.
    if (touched && distance != null && distance <= slackPx) touched = false
    val before = lastFollow
    lastFollow = follow
    if (before == true && !follow && !touched) lost = true
    if (follow) lost = false
    if (lost && !scrolling && !touched) {
      lost = false
      lastFollow = true
      return true
    }
    return false
  }
}

/** Il ripiego montato accanto a `FluidFollowBottom(scroll)`. Nessun ciclo di fotogrammi: ascolta la misura e il dito. */
@Composable
internal fun FollowRepair(scroll: FluidChatScroll) {
  val slack = with(LocalDensity.current) { FollowSlack.toPx() }.toInt()
  LaunchedEffect(scroll, slack) {
    val list = scroll.list
    val rule = FollowRepairRule()
    launch { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) rule.onDrag() } }
    var reveals = scroll.reveals
    snapshotFlow { RepairSample(list.isScrollInProgress, list.distanceToEnd(), scroll.reveals) }.collect { sample ->
      if (sample.reveals != reveals) {
        reveals = sample.reveals
        rule.onReveal()
      }
      if (scroll.positioned && rule.sample(scroll.follow, sample.scrolling, sample.distance, slack)) {
        scroll.follow = true
        try {
          list.jumpToEnd()
        } catch (e: CancellationException) {
          // Il dito ha la precedenza: lo scorrimento si ferma, l'ascolto resta.
          currentCoroutineContext().ensureActive()
        }
      }
    }
  }
}

private data class RepairSample(val scrolling: Boolean, val distance: Int?, val reveals: Int)
