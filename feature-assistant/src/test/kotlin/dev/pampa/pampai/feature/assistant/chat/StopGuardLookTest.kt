package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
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
}
