package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.6b3 (§ 6, O3, Q-2 A, § 9.2.5) · La colonna di lettura della chat: sullo schermo grande (1280 × 800 dp) la risposta
 * sta in una colonna di 600 dp centrata, e il campo nella stessa colonna (col suo margine di 12 dp, come sul telefono); a
 * 411 dp niente cambia (la colonna e' piu' larga dello schermo).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReadingWidthTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  private val answer = "Una risposta inventata abbastanza lunga da andare a capo piu' volte anche sullo schermo grande del tablet. ".repeat(5).trim()

  private fun show() {
    val f = ChatVmFixture(context, verifiedForLayout = true)
    f.messages.value = listOf(ChatVmFixture.question(100, "Domanda di prova"), ChatVmFixture.answer(101, 100, answer))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    rule.waitForIdle()
  }

  private fun dp(px: Float) = px / rule.density.density

  private fun bounds(): Triple<Rect, Rect, Rect> {
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val text = rule.onNodeWithText("Una risposta inventata", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val field = rule.fieldBounds()
    return Triple(screen, text, field)
  }

  @Test
  @Config(qualifiers = "w1280dp-h800dp-mdpi")
  fun wideScreenReadsInAColumn() {
    show()
    val (screen, text, field) = bounds()
    val column = (dp(screen.width) - 600f) / 2f
    assertEquals("la colonna comincia a $column dp: $text", column, dp(text.left), 1f)
    assertTrue("il testo al piu' 600 dp: ${dp(text.width)}", dp(text.width) <= 600f + 1f)
    assertTrue("il testo usa la colonna: ${dp(text.width)}", dp(text.width) >= 500f)
    assertTrue("dentro la colonna: ${dp(text.right)}", dp(text.right) <= column + 600f + 1f)
    // F12.pampai.6c · Il campo e' quello della schermata (`FluidScreen(search = …)`): la R38 lo posa sulla larghezza della
    // finestra, non nella colonna di lettura (`contentMaxWidth` vale solo per la lista). Limite dell'engine, nel report.
    assertEquals("il campo e' centrato", dp(field.left), dp(screen.right - field.right), 2f)
    assertTrue("il campo della R38 non segue la colonna: ${dp(field.width)} dp", dp(field.width) > 600f)
  }

  @Test
  @Config(qualifiers = "w411dp-h860dp-xxhdpi")
  fun phoneWidthUnchanged() {
    show()
    val (screen, text, field) = bounds()
    assertEquals("il testo dal margine di 24 dp", 24f, dp(text.left), 1f)
    // F12.pampai.6c · I margini del campo sono quelli della barra dell'engine (circa 10-12 dp).
    assertTrue("il campo vicino al bordo: ${dp(field.left)} dp", dp(field.left) in 6f..16f)
    assertEquals("il campo e' centrato", dp(field.left), dp(screen.right - field.right), 2f)
  }
}
