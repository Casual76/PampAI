package dev.pampa.pampai.feature.assistant.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.db.RunModel
import dev.pampa.pampai.core.assistant.runtime.*
import dev.pampa.pampai.feature.assistant.chat.ChatUiState
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.ExactModelControl
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ModelOverviewTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val groq = ExactModel(ProviderId.GROQ, "qwen/qwen3.8-27b")
  private val gemini = ExactModel(ProviderId.GEMINI, "gemini-2.5-flash")
  private val settings = AssistantSettingsUiState(
    settings = AiSettings(enabled = true),
    keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L), ProviderId.GROQ to KeyState(true, 2L)),
  )
  private val pick = ModelPickerState(
    last = ModelPolicy(gemini), choices = mapOf(1L to ModelPolicy(groq, helper = gemini)),
    options = listOf(ModelOption(groq, "Qwen 3.8 27B", ImageCapability.NO), ModelOption(gemini, "Gemini Flash", ImageCapability.YES)),
  )
  private val run = Run(
    id = 1, conversationId = 1, messageId = 2, startedAtMillis = 10, finishedAtMillis = 21, steps = 1,
    provider = gemini.provider, routerModel = null, chatModel = gemini.model, deepModel = null,
    tierReached = ModelTier.CHAT, groups = emptyList(), promptTokens = null, completionTokens = null,
    costUsd = null, waitedSeconds = 0, tools = emptyList(), outcome = "ok", error = null,
    contextTokens = null, contextWindow = null,
    models = listOf(RunModel(gemini.provider, ModelTier.CHAT, gemini.model)),
  )
  private val ui = ChatUiState(
    conversation = ChatVmFixture.conversation(1), selection = pick,
    messages = listOf(ChatVmFixture.question(1), ChatVmFixture.answer(2, 1, "Riservato")),
    runs = mapOf(2L to run, 99L to run.copy(messageId = 99L, finishedAtMillis = 80L)),
  )

  @Test fun summaryUsesNextChatChoiceNotLastRun() {
    val now = modelSummary(settings, ui)
    assertTrue(now, "Qwen" in now && "Groq" in now)
    assertFalse(now, "Gemini" in now || "Riservato" in now)
    assertTrue("Gemini" in modelSummary(settings, ui.copy(conversation = null)))
    assertTrue("spenta" in modelSummary(settings.copy(settings = AiSettings(enabled = false)), ui))
    assertTrue("verifica" in modelSummary(settings.copy(keys = emptyMap()), ui).lowercase())
  }

  @Test fun previousReplyBelongsToShownBranch() {
    assertEquals(gemini, lastReplyModel(ui))
    assertNull(lastReplyModel(ui.copy(runs = ui.runs - 2L)))
    assertNull(lastReplyModel(ui.copy(runs = mapOf(2L to run.copy(conversationId = 42L)))))
    assertNull(lastReplyModel(ui.copy(runs = mapOf(2L to run.copy(
      models = listOf(RunModel(groq.provider, ModelTier.ROUTER, groq.model)),
      tierReached = ModelTier.ROUTER, chatModel = null,
    )))))
  }

  @Test fun lastReplyPrefersActualModelToEstimate() {
    val actual = ExactModel(ProviderId.OPENROUTER, "vendor/served")
    val rotated = run.copy(
      provider = actual.provider, contextMeasured = false, contextModel = "openrouter/free",
      models = listOf(RunModel(actual.provider, ModelTier.CHAT, actual.model)),
    )
    assertEquals(actual, lastReplyModel(ui.copy(runs = mapOf(2L to rotated))))
    val measured = rotated.copy(contextMeasured = true, contextModel = "vendor/last")
    assertEquals("vendor/last", lastReplyModel(ui.copy(runs = mapOf(2L to measured)))?.model)
  }

  @Test fun summaryReportsBlockedSelections() {
    val missing = settings.copy(keys = settings.keys - ProviderId.GROQ)
    assertTrue("Chiave da verificare" in modelSummary(missing, ui))
    val id = ExactModel(ProviderId.OPENROUTER, "vendor/normal")
    val current = settings.copy(
      keys = mapOf(id.provider to KeyState(true, 1L)),
      settings = settings.settings.copy(modelStyle = settings.settings.modelStyle.copy(freeOnly = true)),
    )
    fun summary(model: ExactModel) = modelSummary(current, ui.copy(selection = ModelPickerState(last = ModelPolicy(model))))
    assertTrue("Solo gratuiti" in summary(id))
    assertFalse("Solo gratuiti" in summary(id.copy(model = "vendor/normal:free")))
  }

  @Test fun toolbarNamesFourModelFamiliesIndependentlyOfTheirProviders() {
    val choice = mockk<ModelSelection>(relaxed = true)
    val options = pick.options + listOf(
      ModelOption(ExactModel(ProviderId.OPENROUTER, "anthropic/claude-sonnet-4"), "Claude Sonnet 4", ImageCapability.YES),
      ModelOption(ExactModel(ProviderId.OPENROUTER, "openai/gpt-4o"), "GPT-4o", ImageCapability.YES),
    )
    every { choice.state } returns MutableStateFlow(pick.copy(options = options))
    every { choice.activeAttempt } returns MutableStateFlow(null)
    every { choice.imageChoiceNeeded } returns MutableStateFlow(false)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp)) {
            Box(Modifier.width(156.dp).align(Alignment.TopEnd)) {
              ExactModelControl(choice, 1L, inToolbar = true, onManageModels = {}, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false)))
            }
          }
        }
      }
    }
    val toolbar = hasAnyAncestor(hasTestTag("aria-toolbar-model"))
    rule.onNode(hasTestTag("aria-brand-Qwen") and toolbar, useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag("aria-toolbar-model").performClick()
    for (brand in listOf("Qwen", "Gemini", "Claude", "OpenAI")) {
      rule.onNode(hasTestTag("aria-brand-$brand") and !toolbar, useUnmergedTree = true).assertIsDisplayed()
    }
    rule.onNodeWithText("Gestisci modelli").assertIsDisplayed()
    System.getenv("SCREENSHOT_DIR")?.let { dir -> rule.onRoot().captureRoboImage(File(dir, "modelli-rapidi.png").absolutePath) }
  }

  @Test fun oneTapFromOverviewOpensRealPicker() {
    val choice = mockk<ModelSelection>(relaxed = true)
    every { choice.state } returns MutableStateFlow(pick)
    every { choice.activeAttempt } returns MutableStateFlow(null)
    every { choice.imageChoiceNeeded } returns MutableStateFlow(false)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          SettingsPageContent(SettingsPage.OVERVIEW, onBack = {}, onOpenSection = {},
            onOpenPersonality = {}, onOpenUsage = {}, state = settings) {
            item { ModelOverviewContent(settings, ui.copy(modelSelection = choice), onOpenSection = {}) }
          }
        }
      }
    }
    rule.onNodeWithText("Ultima risposta").assertIsDisplayed()
    rule.onNodeWithTag("aria-brand-Qwen", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Modelli predefiniti").assertIsDisplayed()
    rule.onNodeWithText("Riservato").assertDoesNotExist()
    System.getenv("SCREENSHOT_DIR")?.let { dir -> rule.onRoot().captureRoboImage(File(dir, "modelli-chat.png").absolutePath) }
    rule.onNodeWithTag("model-overview-choice").performClick()
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Modello della conversazione").assertIsDisplayed()
    val sheet = hasAnyAncestor(hasTestTag("picker-sheet"))
    rule.onNode(hasTestTag("aria-brand-Groq") and sheet, useUnmergedTree = true).assertIsDisplayed()
    rule.onNode(hasTestTag("aria-brand-Google") and sheet, useUnmergedTree = true).assertIsDisplayed()
    System.getenv("SCREENSHOT_DIR")?.let { dir -> rule.onRoot().captureRoboImage(File(dir, "modelli-elenco.png").absolutePath) }
  }
}
