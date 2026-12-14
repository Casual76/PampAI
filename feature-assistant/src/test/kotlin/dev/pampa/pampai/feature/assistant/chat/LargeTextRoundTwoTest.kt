package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsUiState
import dev.pampa.pampai.feature.assistant.settings.SettingsPage
import dev.pampa.pampai.feature.assistant.settings.SettingsPageContent
import dev.pampa.pampai.feature.assistant.settings.settingsSearchPlaceholder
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
 * F6b1, giro 2, punto 10 (N-10) · Il testo al 200 %, con il testo misurato davvero (grafica nativa di Robolectric):
 * i suggerimenti della chat vuota hanno aria intorno alle lettere (cattura 121) e il segnaposto della ricerca nelle
 * impostazioni sta nel campo (cattura 126).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi")
class LargeTextRoundTwoTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun show(scale: Float, content: @Composable () -> Unit) {
    rule.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
        PampaiTheme(EngineSettings()) { content() }
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun suggestionsBreatheAtDoubleText() {
    show(2f) { LazyColumn { item { EmptyGreeting(hour = 15) } } }
    val density = rule.activity.resources.displayMetrics.density
    val chips = rule.onAllNodesWithTag(SUGGESTION_TAG, useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue("i suggerimenti ci sono", chips.isNotEmpty())
    fun textOf(node: androidx.compose.ui.semantics.SemanticsNode): androidx.compose.ui.semantics.SemanticsNode? =
      if (node.config.contains(SemanticsActions.GetTextLayoutResult)) node else node.children.firstNotNullOfOrNull { textOf(it) }
    chips.forEach { chip ->
      val text = checkNotNull(textOf(chip)) { "il testo del suggerimento" }
      val layouts = mutableListOf<TextLayoutResult>()
      text.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
      val textHeight = layouts.first().size.height
      val room = (chip.size.height - textHeight) / 2f / density
      assertTrue("sopra e sotto il testo ${"%.1f".format(room)} dp: almeno 8", room >= 8f)
    }
  }

  @Test
  fun settingsSearchPlaceholderFitsAtDoubleText() {
    assertEquals("Cerca nelle impostazioni", settingsSearchPlaceholder(1f))
    assertEquals("Cerca", settingsSearchPlaceholder(2f))
    val state = AssistantSettingsUiState(settings = AiSettings(enabled = true), keys = mapOf(ProviderId.GROQ to KeyState(true, 1L)))
    show(2f) {
      SessionModalRoot(1L) {
        SettingsPageContent(SettingsPage.HUB, onBack = {}, onOpenSection = {}, onOpenPersonality = {}, onOpenUsage = {}, state = state) {}
      }
    }
    val placeholder = rule.onAllNodes(androidx.compose.ui.test.hasText("Cerca"), useUnmergedTree = true).fetchSemanticsNodes()
      .first { node -> node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().any { it.text == "Cerca" } }
    val layouts = mutableListOf<TextLayoutResult>()
    placeholder.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    // I puntini della cattura 126: la riga tagliata in larghezza. (In altezza il campo resta quello dell'engine: qui il 200 %
    // e' lineare e la riga sfora, e Compose segna come ellittica anche una parola che in larghezza sta.)
    val layout = layouts.single()
    val needed = layout.multiParagraph.intrinsics.maxIntrinsicWidth
    assertTrue("il segnaposto sta in larghezza: servono $needed px, ce ne sono ${layout.size.width}", needed <= layout.size.width + 0.5f)
  }
}
