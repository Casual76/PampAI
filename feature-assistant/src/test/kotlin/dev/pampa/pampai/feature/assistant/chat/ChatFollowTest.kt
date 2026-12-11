package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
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

  private fun mount() {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      CompositionLocalProvider(LocalChatFollowLog provides { line: String -> log += line }) {
        scroll = rememberFluidChatScroll("prova")
        ChatFollow(scroll)
        Box(Modifier.fillMaxSize()) {
          LazyColumn(
            state = scroll.list,
            modifier = Modifier.fillMaxSize().testTag(ListTag),
            contentPadding = PaddingValues(bottom = 120.dp),
          ) {
            items(items, key = { it }) { i ->
              val h = if (i == items - 1) lastHeight else 140
              Box(Modifier.fillMaxWidth().height(h.dp))
            }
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
    mount()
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

  /** Il registro della `debug`: il seguito, la distanza, la crescita, chi ha scorso, e mai testo dei messaggi. */
  @Test
  fun debugLogTellsWhoScrolled() {
    mount()
    change {
      items += 2
      lastHeight = 120
      scroll.revealLatest()
    }
    frames(4)
    change { lastHeight = 230 }
    frames(90)
    assertTrue(log.joinToString("\n"), log.any { it.startsWith("inizio seguito=acceso") })
    assertTrue(log.joinToString("\n"), log.any { it.startsWith("scorre chi=senza dito") })
    assertTrue(log.joinToString("\n"), log.any { it.startsWith("torna in fondo da distanza=") })
  }

  private companion object {
    const val ListTag = "lista"
  }
}
