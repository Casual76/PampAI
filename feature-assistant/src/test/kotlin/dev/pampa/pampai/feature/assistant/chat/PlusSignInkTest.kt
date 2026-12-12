package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F6b1, giro 3, punto 4 (verifica 3, rilievo 4) · Dal giro 2 il segno del «+» si disegna sopra il vetro e non nel suo
 * contenuto, e prendeva il colore del tema. Ma il vetro del «+» e' adattivo: col contenuto scuro dietro passa al lato scuro
 * e da' al suo contenuto l'inchiostro chiaro (`GlassInkContent`). Il segno deve prendere quell'inchiostro.
 *
 * Robolectric non fa girare la sonda del vetro. Per avere un vetro che da' al contenuto un colore diverso dal tema, la prova
 * usa lo stile in evidenza con una tinta scura ([FluidGlassButtonStyle.Prominent]), che da' all'etichetta l'inchiostro
 * chiaro: e' la stessa strada (`FluidGlassButtonInk`, `GlassInkContent`) del giro chiaro/scuro. Con la tinta di serie (la
 * primaria, chiara sul lato chiaro) l'inchiostro scelto e' scuro come quello del tema, e la prova non distinguerebbe. Il
 * riferimento e' un tasto di vetro uguale, nello stesso tema.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class PlusSignInkTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val draft = ComposerState("")

  @Test fun plusSignTakesTheInkItsGlassGivesItsContent() {
    var theme = Color.Unspecified
    var glass = Color.Unspecified
    rule.setContent {
      CompositionLocalProvider(LocalFluidGlassButtonStyle provides FluidGlassButtonStyle.Prominent(DarkTint)) {
        Box {
          ComposerTestHost(composerChat(1L), draft)
          PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
            theme = LocalContentColor.current
            FluidGlassIconButton(onClick = {}, size = 48.dp, backdrop = rememberGlassBackdrop()) { glass = LocalContentColor.current }
          }
        }
      }
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertNotEquals("qui il vetro da' al suo contenuto un inchiostro che non e' quello del tema", theme, glass)
    val sign = rule.onNodeWithTag(PLUS_SIGN_TAG, useUnmergedTree = true).fetchSemanticsNode().config[PlusSignInk]
    assertEquals("il segno ha l'inchiostro del suo vetro, non quello del tema", glass, sign)
  }

  /** Il vetro di serie, che non ha girato: il segno resta del colore del tema, come prima. */
  @Test fun plusSignKeepsTheThemeInkOnTheThemeSide() {
    var theme = Color.Unspecified
    rule.setContent {
      Box {
        ComposerTestHost(composerChat(1L), draft)
        PampaiTheme(EngineSettings(dynamicColorEnabled = false)) { theme = LocalContentColor.current }
      }
    }
    rule.waitForIdle()
    val sign = rule.onNodeWithTag(PLUS_SIGN_TAG, useUnmergedTree = true).fetchSemanticsNode().config[PlusSignInk]
    assertEquals(theme, sign)
  }

  private companion object {
    /** Una tinta scura inventata: sul vetro tinto con lei l'engine sceglie l'inchiostro chiaro. */
    val DarkTint = Color(0xFF1A1A66)
  }
}
