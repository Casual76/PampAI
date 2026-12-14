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
  private val metrics = ChatFieldMetrics()

  private fun show(keyboardDp: Int) {
    rule.setContent { ComposerTestHost(composerChat(1L), draft, keyboard = keyboard, barHeight = { bar = it }, metrics = metrics) }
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

  /**
   * Giro 2, punto 3 (D-B) · In orizzontale con la tastiera e una bozza lunga il campo chiede all'engine le sole righe che
   * stanno sotto il velo della barra (qui una), letto dentro la schermata; la bozza resta tutta e scorre nel campo.
   * F12.pampai.6c: il vetro lo disegna il campo dell'engine. In Robolectric il nodo del suo editor riporta, con la bozza di
   * dieci righe, limiti sopra la finestra anche con `maxLines = 1` (la misura «naturale» del campo che cresce): la resa vera
   * si guarda nel collaudo (report, § limiti).
   */
  @Test fun longDraftAsksOneLineBelowTheBar() {
    val long = (1..10).joinToString("\n") { "Riga $it della domanda lunga" }
    draft.text = long
    show(keyboardDp = 250)
    rule.openField()
    assertTrue("il velo letto dentro la schermata: ${metrics.veilBottom}", metrics.veilBottom.value >= bar.value)
    assertEquals("una riga sola sotto il velo", 1, metrics.lines)
    assertEquals("la bozza resta tutta", long, draft.text)
  }

  private fun panelOpen() = rule.onAllNodesWithTag(PLUS_PANEL_TAG, useUnmergedTree = true).fetchSemanticsNodes().size

  /**
   * F12.pampai.6c · Il «+» apre il pannello di `engine-media` **al posto della tastiera** (`FluidAttachmentPanelHost`): la
   * tastiera scende e il pannello prende subito il suo posto, senza salto e senza aspettare.
   */
  @Test fun plusPanelTakesTheKeyboardPlace() {
    show(keyboardDp = 250)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    assertEquals("il pannello c'e' subito", 1, panelOpen())
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("la tastiera scende una volta", 1, keyboard.hides)
    val panel = dp(rule.onNodeWithTag(PLUS_PANEL_TAG, useUnmergedTree = true).fetchSemanticsNode().size.height.toFloat())
    assertTrue("il pannello ha l'altezza della tastiera: $panel dp", panel >= 200f)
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
  @Test fun portraitRingOpensRightAway() {
    show(keyboardDp = 300)
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.waitForIdle()
    assertEquals("con spazio la tastiera resta", 0, keyboard.hides)
    rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode()
  }

  /** La tastiera che non scende non blocca niente: il pannello c'e', chiuso il «+» lo riapre. */
  @Test fun keyboardThatStaysUpStillOpensThePanel() {
    keyboard.lowers = false
    show(keyboardDp = 250)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(KEYBOARD_HIDE_TIMEOUT_MS + 400)
    rule.waitForIdle()
    assertEquals("dopo l'attesa il pannello c'e'", 1, panelOpen())
    rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("chiuso", 0, panelOpen())
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("e si riapre", 1, panelOpen())
  }

  /** La tastiera fisica: niente IME da far scendere, il pannello sale dal fondo e la tastiera non si tocca. */
  @Config(qualifiers = "w800dp-h260dp-land-xxhdpi")
  @Test fun hardwareKeyboardOpensRightAway() {
    show(keyboardDp = 0)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertEquals("nessuna tastiera da far scendere", 0, keyboard.hides)
    assertEquals(1, panelOpen())
  }
}
