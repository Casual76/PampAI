package dev.pampa.pampai.feature.assistant.chat

import android.util.Log
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * F12.pampai.6b3 (tappa 7, § 2.5, P-45 + P-67) · Il seguito della chat e' dell'engine ([FluidFollowBottom]).
 *
 * Il recupero del residuo (`FollowAtRestRule`) scritto nella `.6b1` per la R36 e' stato rimosso dopo che tutte
 * e tre le prove decisive di crescita (`growthDuringAnimatedScrollEndsAtBottom`, `growthWithKeyboardSlotReachesEnd`,
 * `growthInAnchoredTurnReachesBottom`) passano col solo `FluidFollowBottom(scroll)` sull'anteprima R38 + C-6b3.
 *
 * Nella `debug` resta il registro leggero nel logcat (tag `ChatFollow`, [LocalChatFollowLog]): legge `scroll.following`
 * (`seguito acceso`/`seguito spento`) e i comandi `domanda in cima turno=<n>`, senza mai scrivere testo dei messaggi.
 */

/** Il tag del registro del fondo nel logcat della `debug`. */
const val CHAT_FOLLOW_LOG_TAG = "ChatFollow"

/**
 * Dove scrivere il registro del fondo: null (la `prova` e la release) non costruisce niente. L'app lo da' solo nella `debug`
 * (`BuildConfig.DEBUG`, `MainActivity`); le prove ci mettono una lista.
 */
val LocalChatFollowLog: ProvidableCompositionLocal<((String) -> Unit)?> = staticCompositionLocalOf { null }

/** Il registro del fondo per la `debug`: una riga per evento nel logcat, sotto [CHAT_FOLLOW_LOG_TAG]. */
val ChatFollowLogcat: (String) -> Unit = { line -> runCatching { Log.d(CHAT_FOLLOW_LOG_TAG, line) } }

/** Registra un comando `revealTurn` nel registro della `debug` (solo numero del turno, mai testo). */
internal fun logRevealTurn(log: ((String) -> Unit)?, turnNumber: Int) {
  log?.invoke("domanda in cima turno=$turnNumber")
}

/**
 * Il fondo della chat: la regola dell'engine ([FluidFollowBottom]) e, solo nella `debug` quando [LocalChatFollowLog]
 * e' fornito, il registro diagnostico di stato e scorrimento. Nessun ciclo di fotogrammi.
 */
@Composable
internal fun ChatFollow(scroll: FluidChatScroll) {
  FluidFollowBottom(scroll)
  val density = LocalDensity.current.density
  val log by rememberUpdatedState(LocalChatFollowLog.current)
  if (log == null) return
  LaunchedEffect(scroll) {
    val list = scroll.list
    var dragging = false
    launch {
      list.interactionSource.interactions.collect {
        when (it) {
          is DragInteraction.Start -> dragging = true
          is DragInteraction.Stop, is DragInteraction.Cancel -> dragging = false
        }
      }
    }
    fun dp(px: Int?): String = px?.let { "${(it / density).roundToInt()}dp" } ?: "fuori"
    var last: FollowSample? = null
    snapshotFlow {
      FollowSample(
        scrolling = list.isScrollInProgress,
        distance = list.distanceToEnd(),
        count = list.layoutInfo.totalItemsCount,
        index = list.firstVisibleItemIndex,
        offset = list.firstVisibleItemScrollOffset,
        following = scroll.following.value,
      )
    }.collect { s ->
      val before = last
      last = s
      val write = log ?: return@collect
      val follow = s.following
      val who = if (dragging) "dito" else "senza dito (engine, rotella, TalkBack, tastiera)"
      when {
        before == null -> write("inizio seguito=${onOff(follow)} distanza=${dp(s.distance)} item=${s.count}")
        s.scrolling && !before.scrolling -> write("scorre chi=$who seguito=${onOff(follow)} distanza=${dp(s.distance)}")
        !s.scrolling && before.scrolling -> write("fermo seguito=${onOff(follow)} distanza=${dp(s.distance)}")
        !s.scrolling && s.count == before.count && s.isAbove(before) -> write("risalita seguito=${onOff(follow)} distanza=${dp(s.distance)}")
        !s.scrolling && s.distance != null && before.distance != null && s.distance > before.distance ->
          write("crescita=${dp(s.distance - before.distance)} seguito=${onOff(follow)} distanza=${dp(s.distance)}")
        s.count != before.count -> write("item=${s.count} seguito=${onOff(follow)} distanza=${dp(s.distance)}")
      }
      if (before != null && before.following != follow) {
        write("seguito ${onOff(follow)} distanza=${dp(s.distance)}")
      }
    }
  }
}

private fun onOff(follow: Boolean) = if (follow) "acceso" else "spento"

private data class FollowSample(
  val scrolling: Boolean,
  val distance: Int?,
  val count: Int,
  val index: Int,
  val offset: Int,
  val following: Boolean,
) {
  fun isAbove(other: FollowSample): Boolean = index < other.index || (index == other.index && offset < other.offset)
}
