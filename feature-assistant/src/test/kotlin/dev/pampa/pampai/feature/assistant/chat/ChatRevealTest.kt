package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.scrollBy
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Giro 3 (N-T3 del collaudo sul Tab S9) · La riga delle azioni che si apre sotto il campo di scrittura diventa visibile: la
 * pagina scorre finche' sta sopra il campo, finita l'apertura; con «Riduci movimento» subito.
 *
 * Su una lista come quella della chat (il campo disegnato sopra il fondo, coi suoi margini nel padding), con lo stesso
 * [rememberRevealOnOpen] della risposta. La pagina intera con una risposta piu' lunga dello schermo non si pilota in
 * Robolectric (`ChatPageTest.followBottomRunsOnTheScreenList`: `FluidFollowBottom.jumpToEnd` cade dentro la misura); che la
 * risposta e la pagina usino questi pezzi lo controlla [answerAndPageUseTheReveal].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ChatRevealTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf(false)
  private lateinit var list: LazyListState

  private fun frames(count: Int) = repeat(count) { rule.mainClock.advanceTimeByFrame() }

  /** Apre la riga da fuori, come il tocco: subito alla composizione (come `ChatFollowTest.change`). */
  private fun openRow() = rule.runOnUiThread {
    open = true
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
  }

  /** Dieci messaggi da 140 dp, poi la risposta (240 dp) con la sua riga da 72 dp che si apre; il campo copre 120 dp in fondo. */
  private fun mount(reduced: Boolean) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      list = rememberLazyListState()
      val composerTop = remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
      val reveal = remember { ChatReveal(list) { composerTop.floatValue } }
      CompositionLocalProvider(LocalChatReveal provides reveal) {
        Box(Modifier.fillMaxSize()) {
          LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            items(10) { Box(Modifier.fillMaxWidth().height(140.dp)) }
            item {
              Column {
                Box(Modifier.fillMaxWidth().height(240.dp))
                val revealOnOpen = rememberRevealOnOpen(open = open, key = 1L, reduced = reduced)
                Box((if (reduced) Modifier else Modifier.fillMaxWidth().animateContentSize(FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy))).then(revealOnOpen.outer)) {
                  Box(revealOnOpen.inner) { if (open) Box(Modifier.fillMaxWidth().height(72.dp).testTag(ROW)) }
                }
              }
            }
          }
          Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp).testTag(COMPOSER)
              .onGloballyPositioned { composerTop.floatValue = it.boundsInRoot().top },
          )
        }
      }
    }
    frames(10)
    // La pagina non in fondo: la fine della risposta (dove si apre la riga) e' 40 dp sotto l'inizio del campo.
    val composer = rule.onNodeWithTag(COMPOSER).fetchSemanticsNode().boundsInRoot
    rule.runOnIdle { runBlocking { list.scrollToItem(10) } }
    frames(5)
    val answerTop = list.layoutInfo.visibleItemsInfo.first { it.index == 10 }.offset
    val px = rule.density.density
    rule.runOnIdle { runBlocking { list.scrollBy(answerTop + 240 * px + 40 * px - composer.top) } }
    frames(5)
  }

  private fun rowBottom(): Float = rule.onNodeWithTag(ROW).fetchSemanticsNode().boundsInRoot.bottom
  private fun composerTop(): Float = rule.onNodeWithTag(COMPOSER).fetchSemanticsNode().boundsInRoot.top

  @Test
  fun openedRowScrollsAboveTheComposer() {
    mount(reduced = false)
    openRow()
    frames(3)
    assertTrue("all'inizio la riga si apre sotto il campo: ${rowBottom()} / ${composerTop()}", rowBottom() > composerTop())
    frames(120)
    assertTrue("finita l'apertura la riga e' sopra il campo: ${rowBottom()} / ${composerTop()}", rowBottom() <= composerTop() + 0.5f)
  }

  @Test
  fun reducedMotionRowScrollsAtOnce() {
    mount(reduced = true)
    openRow()
    frames(3)
    assertTrue("subito sopra il campo: ${rowBottom()} / ${composerTop()}", rowBottom() <= composerTop() + 0.5f)
  }

  /** Una riga gia' aperta (una rotazione) non fa scorrere; richiusa e riaperta si'. */
  @Test
  fun alreadyOpenRowDoesNotScroll() {
    open = true
    mount(reduced = true)
    val before = list.firstVisibleItemScrollOffset to list.firstVisibleItemIndex
    frames(10)
    assertTrue("nessuno scorrimento da sola", before == (list.firstVisibleItemScrollOffset to list.firstVisibleItemIndex))
  }

  /** La risposta passa dalla riga che si apre a [rememberRevealOnOpen]; la pagina da' [LocalChatReveal] col bordo del campo. */
  @Test
  fun answerAndPageUseTheReveal() {
    val answer = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatMessages.kt").readText()
    assertTrue("rememberRevealOnOpen(open = actionsOpen && expandable" in answer)
    assertTrue(".then(revealOnOpen.outer)" in answer && "Box(revealOnOpen.inner)" in answer)
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    assertTrue("LocalChatReveal provides reveal" in page)
    // F12.pampai.6c · Il bordo alto del campo lo misura il campo stesso (ChatFieldMetrics).
    assertTrue("ChatReveal(listState) { fieldMetrics.top }" in page)
  }

  private companion object {
    const val ROW = "riga"
    const val COMPOSER = "campo"
  }
}
