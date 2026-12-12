package dev.pampa.pampai.feature.assistant.chat

import android.util.Log
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.jumpToEnd
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/*
 * Correzioni dopo il collaudo sul Tab S9, giro 2 (riga 2) · L'ultima fila di tasti restava sotto il campo.
 *
 * La causa vera, nell'engine (`FluidFollowBottom.kt`): lo scorrimento animato in fondo (`toEnd`, dopo l'invio o «Rigenera»)
 * gira **dentro** la `collect` e calcola all'inizio quanto scorrere (`animateScrollBy(distanza)`). Se intanto la risposta
 * cresce (la frase d'errore, una o due file di tasti) quella crescita resta fuori; finita la corsa la distanza che resta
 * diventa la nuova base (`lastDistance`), quindi al campione dopo non conta come crescita (`grew` falso), e il seguito e'
 * ancora **acceso**. La lista resta sopra il fondo di quel residuo e nessuno la porta giu' finche' la risposta non cresce
 * ancora. Il seguito non si spegne affatto: mentre l'engine scorre la sua `collect` e' ferma e `FluidFollowRule.decide` non
 * riceve campioni. (La causa del giro 1, «il seguito spento dallo scorrimento dell'engine», era sbagliata.)
 *
 * PampAI recupera solo il residuo di una discesa appena terminata, a lista ferma, col seguito acceso e oltre i 48 dp.
 * Una risalita istantanea non e' una crescita. R36 puo' ancora inseguirla nella sua collect (report § 15.1).
 * Agisce solo col seguito acceso, quindi non tocca chi ha scorso in su: col dito, la rotella, il trackpad, le azioni e il
 * focus di TalkBack, la tastiera e il tocco sul titolo la lista scorre dentro `scroll {}` (`isScrollInProgress` vero), e
 * l'engine spegne il seguito appena, scorrendo, si e' a piu' di 48 dp dal fondo (DC-1: chi risale resta dov'e').
 *
 * Nella `debug` lascia un registro nel logcat (tag `ChatFollow`, [LocalChatFollowLog]): mai testo dei messaggi.
 */

/** Lo scarto dell'engine sotto il quale si e' ancora «in fondo» (`FollowSlack`, privato in `FluidFollowBottom.kt`). */
private val FollowSlack = 48.dp

/** Il tag del registro del fondo nel logcat della `debug`. */
const val CHAT_FOLLOW_LOG_TAG = "ChatFollow"

/**
 * Dove scrivere il registro del fondo: null (la `prova` e la release) non costruisce niente. L'app lo da' solo nella `debug`
 * (`BuildConfig.DEBUG`, `MainActivity`); le prove ci mettono una lista.
 */
val LocalChatFollowLog: ProvidableCompositionLocal<((String) -> Unit)?> = staticCompositionLocalOf { null }

/** Il registro del fondo per la `debug`: una riga per evento nel logcat, sotto [CHAT_FOLLOW_LOG_TAG]. */
val ChatFollowLogcat: (String) -> Unit = { line -> runCatching { Log.d(CHAT_FOLLOW_LOG_TAG, line) } }

/** La regola del fondo di PampAI, pura. */
internal object FollowAtRestRule {
  /**
   * Vero se la lista va riportata in fondo adesso: aperta e posizionata, ferma, col seguito acceso, e l'ultimo item in vista
   * ma a piu' di [slackPx] dal fondo. Senza l'ultimo item in vista (`distance` null) decide l'engine, che col seguito
   * acceso ci va da solo.
   */
  fun shouldReturn(positioned: Boolean, follow: Boolean, scrolling: Boolean, distance: Int?, slackPx: Int): Boolean =
    positioned && follow && !scrolling && distance != null && distance > slackPx
}

/**
 * Il fondo della chat: la regola dell'engine ([FluidFollowBottom]) e, accanto, quella di PampAI ([FollowAtRestRule]). Nessun
 * ciclo di fotogrammi: si ascoltano la misura della lista e lo scorrimento.
 */
@Composable
internal fun ChatFollow(scroll: FluidChatScroll) {
  FluidFollowBottom(scroll)
  val slack = with(LocalDensity.current) { FollowSlack.toPx() }.toInt()
  val density = LocalDensity.current.density
  val log by rememberUpdatedState(LocalChatFollowLog.current)
  LaunchedEffect(scroll, slack) {
    val list = scroll.list
    var dragging = false
    var interrupted = false
    launch {
      list.interactionSource.interactions.collect {
        when (it) {
          is DragInteraction.Start -> {
            dragging = true
            interrupted = true
          }
          is DragInteraction.Stop, is DragInteraction.Cancel -> dragging = false
        }
      }
    }
    fun dp(px: Int?): String = px?.let { "${(it / density).roundToInt()}dp" } ?: "fuori"
    var last: FollowSample? = null
    var lastFollow: Boolean? = null
    var ownJump = false
    fun sample() = FollowSample(
      list.isScrollInProgress, list.distanceToEnd(), list.layoutInfo.totalItemsCount,
      list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset,
    )
    var target: ScrollTarget? = null
    snapshotFlow { sample() }.collect { s ->
      val before = last
      last = s
      if (before?.scrolling != true) {
        target = null
        interrupted = dragging
      } else if (s.count != before.count || s.isAbove(before) || !scroll.follow) {
        interrupted = true
      }
      if (s.scrolling && target == null && !interrupted && scroll.follow && s.distance != null && s.distance > 0) {
        target = list.scrollTarget(s.distance)
      }
      val write: ((String) -> Unit)? = log
      if (write != null) {
        val follow = scroll.follow
        val who = when {
          ownJump -> "ChatFollow"
          dragging -> "dito"
          else -> "senza dito (engine, rotella, TalkBack, tastiera)"
        }
        when {
          before == null -> write("inizio seguito=${onOff(follow)} distanza=${dp(s.distance)} item=${s.count}")
          s.scrolling && !before.scrolling -> write("scorre chi=$who seguito=${onOff(follow)} distanza=${dp(s.distance)}")
          !s.scrolling && before.scrolling -> write("fermo seguito=${onOff(follow)} distanza=${dp(s.distance)}")
          !s.scrolling && s.count == before.count && s.isAbove(before) -> write("risalita seguito=${onOff(follow)} distanza=${dp(s.distance)}")
          !s.scrolling && s.distance != null && before.distance != null && s.distance > before.distance ->
            write("crescita=${dp(s.distance - before.distance)} seguito=${onOff(follow)} distanza=${dp(s.distance)}")
          s.count != before.count -> write("item=${s.count} seguito=${onOff(follow)} distanza=${dp(s.distance)}")
        }
        if (lastFollow != null && lastFollow != follow) write("seguito ${onOff(follow)} distanza=${dp(s.distance)}")
        lastFollow = follow
      }
      ownJump = false
      val end = target ?: return@collect
      if (interrupted || before?.scrolling != true) return@collect
      if (!FollowAtRestRule.shouldReturn(scroll.positioned, scroll.follow, s.scrolling, s.distance, slack)) return@collect
      // Un fotogramma, perche' l'engine guardi lo stesso campione per primo: un dito appena alzato ha gia' spento il seguito.
      withFrameNanos { }
      val now = sample()
      if (interrupted || now != s || !end.reached(list)) return@collect
      val distance = now.distance
      if (!FollowAtRestRule.shouldReturn(scroll.positioned, scroll.follow, now.scrolling, distance, slack)) return@collect
      log?.let { it("torna in fondo da distanza=${dp(distance)} (seguito acceso, lista ferma)") }
      ownJump = true
      try {
        list.jumpToEnd()
      } catch (e: CancellationException) {
        // Il dito ha la precedenza: lo scorrimento si ferma, l'ascolto resta.
        currentCoroutineContext().ensureActive()
      }
    }
  }
}

private fun onOff(follow: Boolean) = if (follow) "acceso" else "spento"

private data class FollowSample(val scrolling: Boolean, val distance: Int?, val count: Int, val index: Int, val offset: Int) {
  fun isAbove(other: FollowSample): Boolean = index < other.index || (index == other.index && offset < other.offset)
}

/**
 * R36 anima la distanza iniziale. Il primo elemento che resterà in vista ci dà un riferimento
 * anche quando la lista cambia indice. Solo raggiunta quella posizione il residuo è crescita:
 * se il gesto ha fermato la corsa prima, anche dopo una crescita, lasciamo la lista dov'è.
 * Si copiano chiave e scarto perché la lista può riutilizzare le misure durante lo scorrimento.
 */
private fun LazyListState.scrollTarget(distance: Int): ScrollTarget? {
  val anchor = layoutInfo.visibleItemsInfo.firstOrNull { it.offset + it.size > distance } ?: return null
  return ScrollTarget(anchor.key, anchor.offset - distance)
}

private data class ScrollTarget(val key: Any, val offset: Int) {
  fun reached(list: LazyListState): Boolean {
    val anchor = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return false
    return kotlin.math.abs(anchor.offset - offset) <= 1
  }
}
