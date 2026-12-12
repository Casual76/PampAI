package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il composer è sopra la pagina registrata, come in ChatRoute. Un velo che la ridisegna copre il campo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposerPopoverTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val draft = ComposerState("E per il ritorno?")
  private var sent = 0
  private var plugin: String? = null

  private fun show(dark: Boolean = false, scale: Float = 1f, reduced: Boolean = false, lift: Int = 0) {
    val state = ChatUiState(
      conversation = ChatVmFixture.conversation(1L),
      messages = listOf(ChatVmFixture.question(1L)),
      settings = AiSettings(enabled = true),
      keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L)),
      context = ContextEstimate(32_000, 128_000, measured = !dark),
    )
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
        PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
          val host = rememberFluidGlassModalHostState()
          val backdrop = rememberGlassBackdrop()
          CompositionLocalProvider(
            LocalFluidGlassModalHostState provides host,
            LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
          ) {
            Box(Modifier.fillMaxSize().testTag("pagina-e-menu")) {
              Box(Modifier.fillMaxSize().testTag("pagina").fluidGlassModalObscured()) {
                Column(Modifier.fillMaxSize().glassBackdropSource(backdrop)
                  .background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(24.dp)) {
                  Spacer(Modifier.height(64.dp))
                  AriaUserBubble("Domani vado a Bologna in treno.")
                  Spacer(Modifier.height(24.dp))
                  Text("A che ora parti?", style = MaterialTheme.typography.bodyLarge)
                }
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = lift.dp).padding(horizontal = 12.dp, vertical = 20.dp)) {
                  Composer(
                    backdrop, state, draft,
                    model = ComposerModel(plugins = listOf(PluginOption("viaggio", "Viaggio", "Spostamenti e percorsi"))),
                    actions = ComposerActions(onSend = { sent++; true }, onPlugin = { plugin = it }),
                  )
                }
              }
              FluidGlassModalHost(host, backdrop)
            }
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun capture(name: String) {
    System.getenv("SCREENSHOT_DIR")?.let { dir ->
      rule.onNodeWithTag("pagina-e-menu", useUnmergedTree = true)
        .captureRoboImage(File(dir, "aria-menu-$name.png").absolutePath)
    }
  }

  private fun back() {
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
  }

  private fun assertPageVisible() {
    val page = rule.onNodeWithTag("pagina", useUnmergedTree = true).fetchSemanticsNode()
    assertFalse("la pagina sotto rimane accessibile", SemanticsProperties.HideFromAccessibility in page.config)
    rule.onNodeWithText("E per il ritorno?", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithContentDescription("Invia").assertIsDisplayed()
    rule.onNodeWithContentDescription("Allega o scegli").assertIsDisplayed()
    assertEquals("E per il ritorno?", draft.text)
    assertEquals(0, sent)
  }

  @Test fun sendDiscIsSmallerThanItsTouchTargetAndGoesAwayWithTheDraft() {
    show()
    val disc = rule.onNodeWithTag("aria-send-fill", useUnmergedTree = true)
    val target = rule.onNodeWithTag("aria-final-action", useUnmergedTree = true)
    target.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    disc.assertWidthIsEqualTo(34.dp).assertHeightIsEqualTo(34.dp)
    capture("invio")
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
    field.performTextClearance()
    disc.assertDoesNotExist()
    target.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    capture("vuoto")
    field.performTextInput("Di nuovo")
    disc.assertIsDisplayed()
    assertEquals(0, sent)
  }

  @Test fun plusLeavesDraftVisibleAndOutsideTapOnlyCloses() {
    show()
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
    field.performClick()
    capture("chiuso")
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).assertWidthIsAtLeast(330.dp)
    for (art in listOf("Camera", "Photos", "Files")) {
      rule.onNodeWithTag("aria-art-$art", useUnmergedTree = true).assertIsDisplayed()
    }
    capture("allegati")
    assertPageVisible()
    field.assertIsFocused()
    val composer = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val last = rule.onNodeWithText("Nuova chat temporanea").fetchSemanticsNode().boundsInRoot
    assertTrue("il menu è sopra la bozza", last.bottom < composer.top)
    // Un tocco vero sopra Invio attraverserebbe un pannello passante.
    rule.onNodeWithContentDescription("Invia").performTouchInput { click() }
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
    assertPageVisible()
  }

  @Test fun pluginClosesOnSelectionAndBackReturns() {
    show(dark = true)
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    capture("allegati-scuro")
    rule.onNodeWithText("Strumenti").performClick()
    rule.onNodeWithText("Viaggio").assertIsDisplayed()
    capture("plugin")
    back()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithText("Strumenti").performClick()
    rule.onNodeWithText("Viaggio").performClick()
    rule.onNodeWithText("Viaggio").assertDoesNotExist()
    assertEquals("viaggio", plugin)
    assertPageVisible()
  }

  @Test @Config(qualifiers = "w640dp-h340dp-land-xxhdpi")
  fun raisedComposerKeepsMenuAboveField() {
    draft.text = "Prima riga\nSeconda riga\nTerza riga\nQuarta riga"
    show(lift = 24)
    val bar = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    val panel = rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    capture("orizzontale")
    assertTrue("pannello $panel, barra $bar", panel.bottom <= bar.top)
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
    back()
    rule.onNodeWithTag(ContextRingTag).performClick()
    val info = rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("pannello $info, barra $bar", info.bottom <= bar.top)
  }

  @Test fun draftDoesNotMoveDuringMenuFlight() {
    show()
    fun bar() = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val before = bar()
    rule.mainClock.autoAdvance = false
    fun frames(stage: String) {
      repeat(24) { frame ->
        rule.mainClock.advanceTimeByFrame()
        assertPageVisible()
        assertEquals("$stage, fotogramma $frame", before, bar())
        if (frame == 4 || frame == 10) capture("$stage-$frame")
      }
    }
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    frames("apertura")
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    frames("chiusura")
    rule.mainClock.autoAdvance = true
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
  }

  @Test fun contextKeepsFocusAndBarVisible() {
    show(dark = true)
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
    field.performClick()
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.onNodeWithText("25%", substring = true).assertIsDisplayed()
    capture("contesto-scuro")
    assertPageVisible()
    field.assertIsFocused()
    back()
    rule.onNodeWithText("25%", substring = true).assertDoesNotExist()
    assertPageVisible()
  }

  @Test @Config(qualifiers = "w640dp-h340dp-land-xxhdpi")
  fun reducedLargeMenusRemainScrollable() {
    show(scale = 2f, reduced = true)
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
    capture("testo-grande")
    back()
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.onNodeWithText("25%", substring = true).performScrollTo().assertIsDisplayed()
    capture("contesto-grande")
    back()
    assertPageVisible()
  }
}
