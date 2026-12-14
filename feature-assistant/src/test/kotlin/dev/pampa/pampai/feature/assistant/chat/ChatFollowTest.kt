package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.fluidChatTurn
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Correzioni dopo il collaudo sul Tab S9, giro 2 (riga 2) · Il fondo della chat ([ChatFollow]) su una lista lunga, con
 * l'orologio fermo e i fotogrammi uno a uno. La lista e' quella della chat in piccolo: tanti messaggi, l'ultima risposta che
 * cresce (lo slot delle azioni), il padding in fondo del campo. A xxhdpi 48 dp sono 144 px.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ChatFollowTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private var items by mutableIntStateOf(30)
  private var lastHeight by mutableIntStateOf(200)
  private lateinit var scroll: FluidChatScroll
  private val log = mutableListOf<String>()

  private lateinit var scope: CoroutineScope

  private fun mount(local: Boolean = true, keyboardSlot: Boolean = false) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      CompositionLocalProvider(LocalChatFollowLog provides { line: String -> log += line }) {
        scroll = rememberFluidChatScroll("prova")
        scope = rememberCoroutineScope()
        if (local) ChatFollow(scroll) else FluidFollowBottom(scroll)
        Box(Modifier.fillMaxSize()) {
          LazyColumn(
            state = scroll.list,
            modifier = Modifier.fillMaxSize().testTag(ListTag),
            contentPadding = PaddingValues(bottom = if (keyboardSlot) 180.dp else 120.dp),
          ) {
            items(items, key = { it }) { i ->
              val h = if (i == items - 1) lastHeight else 140
              Box(Modifier.fillMaxWidth().height(h.dp))
            }
            if (keyboardSlot) item(key = "tastiera") { Box(Modifier.height(0.dp)) }
          }
        }
      }
    }
    frames(60)
    assertTrue("si apre in fondo", scroll.positioned)
    assertEquals("si apre in fondo", 0, distance())
  }

  /** Uno stato cambiato da fuori: si manda subito alla composizione, come farebbe il fotogramma dopo sul telefono. */
  private fun change(block: () -> Unit) = rule.runOnUiThread {
    block()
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
  }

  private fun frames(count: Int) = repeat(count) { rule.mainClock.advanceTimeByFrame() }

  private fun distance(): Int? {
    var d: Int? = null
    rule.runOnIdle { d = scroll.list.distanceToEnd() }
    return d
  }

  /**
   * La causa vera: dopo l'invio l'engine scorre in fondo con l'animazione, e intanto la risposta cresce (le azioni e la
   * seconda fila di tasti, ~110 dp). Quella crescita resta fuori dalla corsa e il seguito resta acceso: senza la regola di
   * PampAI la lista resta ~110 dp sopra il fondo, cioe' l'ultima fila sotto il campo.
   */
  @Test
  fun growthDuringAnimatedScrollEndsAtBottom() {
    mount(local = false)
    change {
      items += 2
      lastHeight = 120
      scroll.revealLatest()
    }
    // Pochi fotogrammi dentro la corsa animata, poi la risposta cresce (la frase d'errore e due file di tasti).
    frames(4)
    change { lastHeight = 230 }
    frames(90)
    val d = distance()
    assertTrue("seguito acceso", scroll.follow)
    assertTrue("in fondo, sopra il campo: distanza $d px", d != null && d <= 3)
  }

  /** Come nel verbale PC, la risposta che cresce precede l'ultimo elemento della lista, col recupero spento (P-67). */
  @Test
  fun growthWithKeyboardSlotReachesEnd() {
    items = 40
    mount(local = false, keyboardSlot = true)
    change {
      items += 2
      lastHeight = 80
      scroll.revealLatest()
    }
    frames(5)
    assertTrue(scroll.list.isScrollInProgress)
    change { lastHeight = 160 }
    frames(90)
    // Con R38 (P-67) l'engine insegue gia' la crescita durante la discesa: il fondo si raggiunge senza recupero.
    assertTrue(scroll.follow)
    assertEquals(0, distance())
  }

  /** F12.pampai.6b3 (§ 2.5, § 9.7.8) · Stessa crescita dentro un `fluidChatTurn` ancorato con `revealTurn`, recupero spento. */
  @Test
  fun growthInAnchoredTurnReachesBottom() {
    rule.mainClock.autoAdvance = false
    var answerHeight by mutableIntStateOf(100)
    var hasAnchoredTurn by androidx.compose.runtime.mutableStateOf(false)
    rule.setContent {
      scroll = rememberFluidChatScroll("anchored-growth")
      FluidFollowBottom(scroll)
      Box(Modifier.fillMaxSize()) {
        LazyColumn(
          state = scroll.list,
          modifier = Modifier.fillMaxSize().testTag(ListTag),
          contentPadding = PaddingValues(bottom = 120.dp),
        ) {
          items(20, key = { "old-$it" }) { Box(Modifier.fillMaxWidth().height(120.dp)) }
          if (hasAnchoredTurn) {
            fluidChatTurn(scroll, key = "turn-new") {
              Box(Modifier.fillMaxWidth().height(80.dp))
              Box(Modifier.fillMaxWidth().height(answerHeight.dp))
            }
          }
          item(key = KEYBOARD_ITEM_KEY) { Box(Modifier.height(0.dp)) }
        }
      }
    }
    frames(60)
    assertTrue(scroll.positioned)
    assertEquals(0, distance())
    change {
      hasAnchoredTurn = true
      answerHeight = 100
      scroll.revealTurn("turn-new")
    }
    frames(60)
    assertTrue("ancorato col seguito acceso", scroll.following.value)
    // La risposta supera lo schermo (860 - 120 = 740 dp), poi cresce ancora di 110 dp durante la corsa.
    change { answerHeight = 820 }
    frames(4)
    change { answerHeight = 930 }
    frames(120)
    val d = distance()
    assertTrue("seguito ancora acceso", scroll.following.value)
    assertTrue("fondo raggiunto senza recupero: distanza=$d", d != null && d <= 3)
  }

  /** F12.pampai.6b3 (§ 2.5, § 9.7.8) · Movimento istantaneo `dispatchRawDelta(-90 dp)` spegne il seguito e resta fermo. */
  @Test
  fun rawDeltaUpStopsFollow() {
    mount(local = false)
    val deltaPx = with(rule.density) { 90.dp.toPx() }
    change { scroll.list.dispatchRawDelta(-deltaPx) }
    frames(90)
    val d = distance()
    val follow = scroll.following.value
    assertFalse("seguito spento dopo dispatchRawDelta(-90dp), dist=$d", follow)
    assertTrue("resta a ~90dp (${deltaPx.toInt()}px): dist=$d", d != null && kotlin.math.abs(d - deltaPx.toInt()) <= 6)
  }

  private fun stopDescent(local: Boolean, touch: Boolean = false, drag: Boolean = false, grow: Boolean = false) {
    mount(local)
    change {
      items += 2
      lastHeight = 120
      scroll.revealLatest()
    }
    frames(4)
    if (grow) {
      change { lastHeight = 230 }
      frames(2)
    }
    val before = requireNotNull(distance())
    assertTrue("discesa in corso, distanza $before", scroll.list.isScrollInProgress && before > 144)
    if (touch) {
      rule.onNodeWithTag(ListTag).performTouchInput {
        down(center)
        if (drag) {
          repeat(6) { moveBy(androidx.compose.ui.geometry.Offset(0f, 20f)); advanceEventTime(32) }
        } else up()
      }
      if (drag) {
        frames(10)
        rule.onNodeWithTag(ListTag).performTouchInput { advanceEventTime(500); up() }
      }
    } else {
      change { scope.launch(start = CoroutineStart.UNDISPATCHED) { scroll.list.stopScroll(MutatePriority.UserInput) } }
    }
    frames(90)
    val after = distance()
    val record = "prima=$before dopo=$after seguito=${scroll.follow} $log"
    println(record)
    assertTrue(record, log.none { it.startsWith("torna in fondo") })
    if (!touch) {
      // Con R38 (P-45/P-67) stopScroll(UserInput) spegne il seguito e tiene la posizione.
      assertFalse(record, scroll.follow)
      assertEquals(record, before, after)
    } else if (drag) {
      assertFalse(record, scroll.follow)
      assertTrue(record, after != null && after > before)
    } else {
      assertEquals(record, before, after)
      assertFalse(record, scroll.follow)
    }
  }

  @Test fun engineStopKeepsPosition() = stopDescent(local = false)

  @Test fun userStopKeepsPosition() = stopDescent(local = true)

  @Test fun userStopAfterGrowthStays() = stopDescent(local = true, grow = true)

  @Test fun quickTouchDuringDescent() = stopDescent(local = true, touch = true)

  @Test fun dragDuringDescentStays() = stopDescent(local = true, touch = true, drag = true)

  /** DC-1: il dito parte dal fondo e risale a piccoli passi, poi si alza. Resta dove l'ha lasciato. */
  @Test
  fun fingerUpInSmallStepsStays() {
    mount()
    rule.onNodeWithTag(ListTag).performTouchInput {
      down(center)
      repeat(25) {
        moveBy(androidx.compose.ui.geometry.Offset(0f, 24f))
        advanceEventTime(32)
      }
    }
    frames(10)
    rule.onNodeWithTag(ListTag).performTouchInput { up() }
    frames(120)
    val d = distance()
    assertTrue("risalito di ~600 px: distanza $d", d != null && d > 400)
    assertFalse("seguito spento", scroll.follow)
    val after = d
    // La risposta cresce ancora: chi e' risalito non viene tirato giu'.
    var offset = 0
    rule.runOnIdle { offset = scroll.list.firstVisibleItemIndex * 100_000 + scroll.list.firstVisibleItemScrollOffset }
    change { lastHeight = 300 }
    frames(60)
    var now = 0
    rule.runOnIdle { now = scroll.list.firstVisibleItemIndex * 100_000 + scroll.list.firstVisibleItemScrollOffset }
    assertEquals("resta dov'era", offset, now)
    assertEquals("la risposta e' cresciuta sotto", after!! + (300 - 200) * 3, distance())
  }

  /**
   * Uno scorrimento senza dito, come le azioni di TalkBack o la rotella (dentro `scroll {}`, senza `DragInteraction`):
   * resta dove l'ha lasciato.
   */
  @Test
  fun scrollWithoutFingerStays() {
    mount()
    rule.onNodeWithTag(ListTag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -700f) }
    frames(120)
    val d = distance()
    assertTrue("risalito: distanza $d", d != null && d > 400)
    assertFalse("seguito spento", scroll.follow)
    frames(60)
    assertEquals("resta", d, distance())
    change { lastHeight = 310 }
    frames(60)
    assertEquals("la crescita resta sotto", d!! + with(rule.density) { 110.dp.roundToPx() }, distance())
    assertFalse(scroll.follow)
    assertTrue("nessun recupero dopo la risalita", log.none { it.startsWith("torna in fondo") })
    change { scroll.revealLatest() }
    frames(120)
    assertTrue("un invio riaggancia", scroll.follow)
    assertEquals(0, distance())
  }

  /** Il registro della `debug`: il seguito (`seguito acceso`/`spento`), `domanda in cima turno=<n>`, chi ha scorso, mai testo. */
  @Test
  fun debugLogTellsWhoScrolled() {
    mount()
    change {
      items += 2
      lastHeight = 120
      logRevealTurn({ line -> log += line }, 3)
      scroll.revealLatest()
    }
    frames(4)
    change { lastHeight = 230 }
    frames(90)
    rule.onNodeWithTag(ListTag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -500f) }
    frames(30)
    assertTrue(log.joinToString("\n"), log.any { it.startsWith("inizio seguito=acceso") })
    assertTrue(log.joinToString("\n"), log.any { it == "domanda in cima turno=3" })
    assertTrue(log.joinToString("\n"), log.any { it.startsWith("scorre chi=senza dito") })
    assertTrue(log.joinToString("\n"), log.any { it.startsWith("seguito spento") })
    change { scroll.jumpToEndAndFollow() }
    frames(90)
    assertTrue(log.joinToString("\n"), log.any { it.startsWith("seguito acceso") })
    assertEquals(0, distance())
  }

  private companion object {
    const val ListTag = "lista"
  }
}
