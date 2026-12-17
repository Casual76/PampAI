package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.ImageCapability
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.ModelOption
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.session.SessionController
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.session.SessionModelControl
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsUiState
import dev.pampa.pampai.feature.assistant.settings.ModelOverviewContent
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F6b1, giro 2, punto 2 · «Solo modelli gratuiti» vale ovunque si sceglie un modello: il menu rapido e il catalogo della
 * chat, il catalogo di Impostazioni → Modelli e quello dell'overlay. Una sola regola ([offeredModels]) e la stessa nota.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FreeOnlyEverywhereTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val paid = ExactModel(ProviderId.OPENROUTER, "fornitore/modello-a-pagamento")
  private val free = ExactModel(ProviderId.OPENROUTER, "fornitore/modello-gratuito:free")
  private val groq = ExactModel(ProviderId.GROQ, "llama-3.3-70b-versatile")
  private val catalogues = mapOf(
    ProviderId.OPENROUTER to ModelCatalogue(listOf(
      ModelInfo(paid.model, "Modello a pagamento", ModelKind.CHAT, pricePromptPerM = 0.3, priceCompletionPerM = 0.6),
      ModelInfo(free.model, "Modello gratuito", ModelKind.CHAT, free = true),
    ), emptyList()),
  )
  private val picker = ModelPickerState(
    options = listOf(paid, free, groq).map { ModelOption(it, it.model, ImageCapability.NO) },
    last = ModelPolicy(free),
  )
  private val freeOnly = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
  /** Il filtro e' acceso di serie (`AiModelStyleChoice.freeOnly`): spento va scritto. */
  private val allModels = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false))

  private fun selection(): ModelSelection {
    val selection = mockk<ModelSelection>(relaxed = true)
    every { selection.state } returns MutableStateFlow(picker)
    every { selection.catalogues } returns MutableStateFlow(catalogues)
    every { selection.imageChoiceNeeded } returns MutableStateFlow(false)
    every { selection.activeAttempt } returns MutableStateFlow(null)
    every { selection.loaded } returns MutableStateFlow(true)
    return selection
  }

  private val inSheet = hasAnyAncestor(hasTestTag("picker-sheet"))

  /** Il catalogo completo e' aperto: c'e' il gratuito, non quello a pagamento, e c'e' la nota del filtro. */
  private fun assertOnlyFreeInSheet() {
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertIsDisplayed()
    assertEquals("il modello a pagamento non compare", 0,
      rule.onAllNodes(hasText("Modello a pagamento", substring = true) and inSheet, useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals(true, rule.onAllNodes(hasText("Modello gratuito", substring = true) and inSheet, useUnmergedTree = true)
      .fetchSemanticsNodes().isNotEmpty())
    assertEquals(1, rule.onAllNodes(hasText(FREE_ONLY_NOTE) and inSheet, useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  @Test fun offeredModelsHidesOnlyPaidOpenRouterModels() {
    assertEquals(listOf(free, groq), offeredModels(picker.options, freeOnly, catalogues).map { it.identity })
    assertEquals(listOf(paid, free, groq), offeredModels(picker.options, allModels, catalogues).map { it.identity })
  }

  @Test fun modelSettingsCatalogueHidesPaidModels() {
    val state = AssistantSettingsUiState(
      settings = freeOnly,
      keys = mapOf(ProviderId.OPENROUTER to KeyState(true, 1L), ProviderId.GROQ to KeyState(true, 2L)),
      catalogues = catalogues,
    )
    val ui = ChatUiState(selection = picker, modelSelection = selection())
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) { LazyColumn { item { ModelOverviewContent(state, ui, onOpenSection = {}) } } }
      }
    }
    rule.onNodeWithTag("model-overview-choice").performClick()
    rule.waitForIdle()
    assertOnlyFreeInSheet()
  }

  /** Il catalogo completo dell'overlay, con le impostazioni del runtime [settings] e un `SessionController` vero. */
  private fun openOverlaySheet(settings: AiSettings, check: () -> Unit) {
    val runtime = mockk<AssistantRuntime>(relaxed = true)
    val conversations = mockk<ConversationsRepository>(relaxed = true)
    val selection = selection()
    every { runtime.sessionState } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
    every { runtime.sessionAttempt } returns MutableStateFlow(null)
    every { runtime.liveOwner } returns MutableStateFlow(LiveOwner(Surface.APP, 20))
    every { runtime.sessionConversationId } returns MutableStateFlow<Long?>(null)
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.modelSelection } returns selection
    every { runtime.settings } returns flowOf(settings)
    every { conversations.observeMessages(any()) } returns flowOf(emptyList())
    every { conversations.observeRuns(any()) } returns flowOf(emptyList())
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    try {
      val controller = SessionController(runtime, conversations, ScreenContextStore(), scope)
      rule.setContent { PampaiTheme(EngineSettings()) { SessionModalRoot(1L) { SessionModelControl(controller, null) } } }
      rule.waitForIdle()
      rule.onNodeWithContentDescription("Modello: Modello gratuito").performClick()
      rule.waitForIdle()
      check()
    } finally {
      scope.cancel()
    }
  }

  @Test fun overlayCatalogueHidesPaidModels() = openOverlaySheet(freeOnly) { assertOnlyFreeInSheet() }

  /**
   * Giro 3, punto 5 (verifica 3, rilievo 6) · Il filtro spento: nell'overlay il modello a pagamento compare, e la nota no.
   * `SessionController.aiSettings` parte da `AiSettings()`, che ha il filtro acceso: senza le impostazioni vere del runtime
   * qui il modello a pagamento mancherebbe. Cosi' la prova di sopra dimostra che le impostazioni vere arrivano.
   */
  @Test fun overlayCatalogueShowsPaidModelsWithTheFilterOff() = openOverlaySheet(allModels) {
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertIsDisplayed()
    assertEquals("il modello a pagamento compare", true,
      rule.onAllNodes(hasText("Modello a pagamento", substring = true) and inSheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    assertEquals("niente nota del filtro", 0,
      rule.onAllNodes(hasText(FREE_ONLY_NOTE) and inSheet, useUnmergedTree = true).fetchSemanticsNodes().size)
  }
}
