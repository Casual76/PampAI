package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F6b1, giro 2, punto 3 (D-B, catture 56, 57 e 59) · In orizzontale con la tastiera aperta restano circa 150 dp sopra la
 * tastiera. Il campo non cresce piu' sotto la barra in alto: tiene le righe che ci stanno e il resto della bozza scorre
 * dentro. Il «+» e l'anello del contesto, con poco spazio sopra il campo, chiudono prima la tastiera e aprono il pannello
 * con lo spazio vero. In verticale, con spazio, il pannello si apre subito come prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h400dp-land-xxhdpi")
class ComposerLandscapeKeyboardTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val draft = ComposerState("")
  private val keyboard = FakeKeyboard { rule.activity }
  private var bar: Dp = 0.dp

  private fun show(keyboardDp: Int) {
    rule.setContent { ComposerTestHost(composerChat(1L), draft, keyboard = keyboard, barHeight = { bar = it }) }
    rule.waitForIdle()
    rule.runOnUiThread { rule.activity.simulateKeyboard(keyboardDp) }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
  }

  private fun dp(px: Float) = px / rule.activity.resources.displayMetrics.density

  /** Giro 3, punti 1 e 2: dal fondo del velo (46 + 64,4 dp, quello dell'engine sotto Robolectric), pillole comprese. */
  @Test fun linesThatFitBelowTheVeil() {
    val density = 3f
    val line = 24f * density
    val veil = 110.4f * density
    val padding = 24f * density
    val pill = 48f * density
    assertEquals("senza misura, le righe di sempre", COMPOSER_MAX_LINES, fieldLinesBelowVeil(null, veil, 0f, padding, line))
    assertEquals("con spazio, quattro", 4, fieldLinesBelowVeil(700f * density, veil, 0f, padding, line))
    assertEquals("in orizzontale con la tastiera", 3, fieldLinesBelowVeil(222f * density, veil, 0f, padding, line))
    assertEquals("con una pillola sopra, il campo perde righe", 1, fieldLinesBelowVeil(222f * density, veil, pill, padding, line))
    assertEquals("mai meno di una", 1, fieldLinesBelowVeil(142f * density, veil, pill, padding, line))
  }

  @Test fun longDraftStaysUnderTheBar() {
    val long = (1..10).joinToString("\n") { "Riga $it della domanda lunga" }
    draft.text = long
    show(keyboardDp = 250)
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNode()
    val top = dp(field.boundsInRoot.top)
    assertTrue("il campo comincia a $top dp, sotto la barra che finisce a ${bar.value} dp", top >= bar.value - 0.5f)
    assertEquals("la bozza resta tutta", long, draft.text)
  }

  @Test fun plusWithKeyboardAndLittleRoomLowersTheKeyboardFirst() {
    show(keyboardDp = 250)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("prima scende la tastiera", 1, keyboard.hides)
    val panel = dp(rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode().size.height.toFloat())
    assertTrue("il pannello ha lo spazio vero: $panel dp", panel >= 200f)
  }

  @Test fun contextRingWithKeyboardAndLittleRoomLowersTheKeyboardFirst() {
    show(keyboardDp = 250)
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("prima scende la tastiera", 1, keyboard.hides)
    rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode()
  }

  @Config(qualifiers = "w400dp-h860dp-xxhdpi")
  @Test fun portraitWithKeyboardOpensRightAway() {
    show(keyboardDp = 300)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    assertEquals("con spazio la tastiera resta", 0, keyboard.hides)
    rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode()
  }

  private fun popovers() = rule.onAllNodesWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNodes().size

  /**
   * Giro 3, punto 5 (verifica 3, rilievo 6) · La tastiera non scende: dopo 600 ms il pannello si apre lo stesso, nello
   * spazio che c'e', e niente resta bloccato: chiuso, il «+» lo riapre.
   */
  @Test fun keyboardThatStaysUpStillOpensThePanel() {
    keyboard.lowers = false
    show(keyboardDp = 250)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(KEYBOARD_HIDE_TIMEOUT_MS + 400)
    rule.waitForIdle()
    assertEquals("la tastiera e' stata chiesta giu' una volta", 1, keyboard.hides)
    assertEquals("dopo l'attesa il pannello c'e'", 1, popovers())
    rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("chiuso", 0, popovers())
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(KEYBOARD_HIDE_TIMEOUT_MS + 400)
    rule.waitForIdle()
    assertEquals("e si riapre", 1, popovers())
  }

  /**
   * Giro 3, punto 5 · La tastiera fisica: il campo ha il fuoco ma l'IME non c'e' (`isImeVisible` falso). Anche in una
   * finestra bassa, con poco spazio sopra il composer, il pannello si apre subito e la tastiera non si tocca.
   */
  @Config(qualifiers = "w800dp-h260dp-land-xxhdpi")
  @Test fun hardwareKeyboardOpensRightAway() {
    show(keyboardDp = 0)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    assertEquals("nessuna tastiera da far scendere", 0, keyboard.hides)
    assertEquals(1, popovers())
  }

  /**
   * Giro 3, punto 5 · Due pannelli insieme: un tocco sul «+» e, mentre si aspetta la tastiera, uno sull'anello. Si apre un
   * pannello solo, quello toccato per ultimo (il contesto): il tocco nuovo prende il posto dell'attesa di prima.
   */
  @Test fun plusThenRingWhileWaitingOpenOnlyTheLastPanel() {
    keyboard.lowers = false
    show(keyboardDp = 250)
    rule.mainClock.autoAdvance = false
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.onNodeWithTag(ContextRingTag).performClick()
    assertEquals("tutti e due chiedono la tastiera giu'", 2, keyboard.hides)
    rule.runOnUiThread { rule.activity.simulateKeyboard(0) }
    rule.mainClock.advanceTimeBy(KEYBOARD_HIDE_TIMEOUT_MS + 400)
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("un pannello solo", 1, popovers())
    rule.onNodeWithText("Contesto usato").assertExists()
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
  }
}
