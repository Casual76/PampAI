package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F6b1, giro 2, punto 7 (verifica 2, nota 5) · Per STOP_GUARD_MS dopo un invio col tasto finale lo Stop comparso al suo posto
 * ignora i tocchi. In quel tempo deve sembrare non ancora attivo (piu' chiaro) e poi tornare normale.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class StopGuardLookTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun waiting(): Boolean? =
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(StopWaiting)

  @Test fun stopLooksInactiveWhileItIgnoresTaps() {
    val gate = CompletableDeferred<Boolean>()
    val draft = ComposerState("E per il ritorno?")
    rule.mainClock.autoAdvance = false
    rule.setContent { ComposerTestHost(composerChat(1L), draft, actions = ComposerActions(onSend = { gate.await() })) }
    rule.mainClock.advanceTimeBy(1_000)
    assertEquals("Invio e' normale", false, waiting())
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.mainClock.advanceTimeByFrame()
    rule.mainClock.advanceTimeByFrame()
    assertEquals("lo Stop appena comparso aspetta", true, waiting())
    rule.mainClock.advanceTimeBy(STOP_GUARD_MS + 100)
    assertEquals("dopo la pausa lo Stop torna normale", false, waiting())
    gate.complete(true)
  }

  private fun shows(label: String) =
    rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  /**
   * F12.pampai.6b2 (D-H del collaudo del giro 3) · Subito dopo l'invio il tasto non sfarfalla: e' lo Stop «in attesa» gia' al
   * primo fotogramma (prima uno Stop pieno), e quando la preparazione finisce resta Stop finche' la chat non vede Aria al
   * lavoro (prima tornava microfono per qualche centinaio di millisecondi). Se Aria non arriva, dopo SENT_HOLD_MS torna il
   * microfono.
   */
  @Test fun noFlickerRightAfterSend() {
    var ui by androidx.compose.runtime.mutableStateOf(composerChat(1L))
    val gate = CompletableDeferred<Boolean>()
    val draft = ComposerState("E per il ritorno?")
    rule.mainClock.autoAdvance = false
    rule.setContent { ComposerTestHost(ui, draft, actions = ComposerActions(onSend = { gate.await() })) }
    rule.mainClock.advanceTimeBy(1_000)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.mainClock.advanceTimeByFrame()
    assertEquals("primo fotogramma: lo Stop aspetta", true, waiting())
    gate.complete(true)
    // L'invio torna sul filo principale: senza questo la preparazione resterebbe aperta e lo Stop sarebbe il suo.
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    rule.mainClock.advanceTimeByFrame()
    repeat(6) {
      rule.mainClock.advanceTimeBy(50)
      assertFalse("la preparazione e' finita", rule.onAllNodes(androidx.compose.ui.test.hasText("Preparo la richiesta", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
      assertTrue("Stop dopo ${(it + 1) * 50} ms", shows("Ferma"))
      assertFalse("niente microfono dopo ${(it + 1) * 50} ms", shows("Parla"))
    }
    ui = ui.copy(live = dev.antigravity.fluidengine.ai.orchestrator.AssistantState.Working("E per il ritorno?", 1, 6, "thinking", 0,
      dev.antigravity.fluidengine.ai.provider.ProviderId.GEMINI, dev.antigravity.fluidengine.ai.provider.ModelTier.CHAT))
    // Lo stato cambia dal filo della prova: senza l'avviso la composizione lo vedrebbe solo alla prossima scrittura di
    // un altro stato (nell'app arriva da collectAsState, che l'avviso lo manda da se').
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    assertTrue("Aria al lavoro subito: Stop", shows("Ferma"))
    rule.mainClock.advanceTimeBy(SENT_HOLD_MS + 200)
    assertTrue("Aria al lavoro: Stop", shows("Ferma"))
    ui = ui.copy(live = null)
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    // Aria ha finito: lo Stop tenuto dopo l'invio non torna (la tenuta e' finita quando Aria si e' messa al lavoro).
    assertFalse("Aria ha finito: niente Stop", shows("Ferma"))
    assertTrue("di nuovo il microfono", shows("Parla"))
  }

  /** F12.pampai.6b2 (D-H) · Se lo stato al lavoro non arriva mai alla chat, lo Stop dura al piu' SENT_HOLD_MS. */
  @Test fun stopHoldEndsWithoutBusy() {
    val draft = ComposerState("Che tempo fa?")
    rule.mainClock.autoAdvance = false
    rule.setContent { ComposerTestHost(composerChat(1L), draft, actions = ComposerActions(onSend = { true })) }
    rule.mainClock.advanceTimeBy(1_000)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.mainClock.advanceTimeBy(SENT_HOLD_MS / 2)
    assertTrue(shows("Ferma"))
    rule.mainClock.advanceTimeBy(SENT_HOLD_MS)
    assertTrue("di nuovo il microfono", shows("Parla"))
  }
}
