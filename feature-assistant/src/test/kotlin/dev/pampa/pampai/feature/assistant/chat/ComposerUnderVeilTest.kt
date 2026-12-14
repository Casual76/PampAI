package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F6b1, giro 3, punti 1 e 2 (verifica 3, rilievi 1 e 2; D-B, catture 56 e 57) · In orizzontale con la tastiera il campo si
 * fermava alla riga dei tasti della barra, ma il velo della barra scende piu' in basso e l'overlay, dove sta il composer, si
 * disegna sotto il velo: le prime righe della bozza non si leggevano. E le pillole sopra il campo («Modifico il messaggio»,
 * gli allegati con la «×») non erano contate e salivano piu' su ancora.
 *
 * Qui il composer sta nell'overlay di una `FluidScreen` vera, con la sua barra e il suo velo, e si misura contro il fondo
 * del velo che l'engine usa ([dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults.topOverlayInset]), letto nella
 * stessa composizione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h440dp-land-xxhdpi")
class ComposerUnderVeilTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val draft = ComposerState("")
  private val keyboard = FakeKeyboard { rule.activity }
  private var veil: Dp = 0.dp
  private val metrics = ChatFieldMetrics()

  private fun show(keyboardDp: Int) {
    rule.setContent { ComposerOnScreenTestHost(composerChat(1L), draft, keyboard = keyboard, veil = { veil = it }, metrics = metrics) }
    rule.waitForIdle()
    rule.runOnUiThread { rule.activity.simulateKeyboard(keyboardDp) }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
  }

  private fun dp(px: Float) = px / rule.activity.resources.displayMetrics.density

  private fun fieldTop(): Float = dp(rule.openField().fetchSemanticsNode().boundsInRoot.top)

  /** Punto 1 · 440 dp di altezza, tastiera di 250 dp: il campo comincia dove il velo e' finito, con almeno una riga. */
  @Test fun draftStaysBelowTheVeil() {
    val long = (1..10).joinToString("\n") { "Riga $it della domanda lunga" }
    draft.text = long
    show(keyboardDp = 250)
    assertTrue("il velo e' piu' basso della riga dei tasti: ${veil.value} dp", veil.value > 46f)
    // F12.pampai.6c · Il campo dell'engine si apre col tocco: l'editor c'e' solo aperto.
    val field = rule.openField().fetchSemanticsNode().boundsInRoot
    val top = dp(field.top)
    assertTrue("il campo comincia a $top dp, dentro il velo che finisce a ${veil.value} dp", top >= veil.value - 0.5f)
    assertTrue("almeno una riga si legge: il testo e' alto ${dp(field.height)} dp", dp(field.height) >= 20f)
    assertEquals("la bozza resta tutta, e scorre dentro il campo", long, draft.text)
  }

  /**
   * Punto 2 · Si corregge una domanda lunga: la pillola «Modifico il messaggio», l'unico modo di annullare la modifica, c'e'
   * e si tocca; il campo chiede all'engine una riga sola (pillola e testo sotto il velo). F12.pampai.6c: la posizione vera
   * della pillola nel vassoio dell'engine si guarda nel collaudo (vedi [ComposerLandscapeKeyboardTest]).
   */
  @Config(qualifiers = "w800dp-h480dp-land-xxhdpi")
  @Test fun editingPillAsksOneLineAndCancels() {
    val question = ChatVmFixture.question(1L, (1..8).joinToString("\n") { "Riga $it della domanda da correggere" })
    draft.startEditing(question)
    show(keyboardDp = 250)
    rule.openField()
    val pill = rule.onNodeWithText("Modifico il messaggio")
    pill.assertExists()
    assertEquals("una riga sola, la pillola resta", 1, metrics.lines)
    pill.performClick()
    rule.waitForIdle()
    assertNull("il tocco sulla pillola annulla la modifica", draft.editing)
  }
}
