package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalDensity
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.*
import dev.pampa.pampai.core.assistant.runtime.*
import dev.pampa.pampai.core.assistant.db.UsageEventDao
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.lang.reflect.Proxy
import java.io.File
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.foundation.ThemeMode
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Exercises the production session root and real ModelSelection; no provider/key/device calls. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class UiCorrectionsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val model = ExactModel(ProviderId.GROQ, "text-fixture")
  private val vision = ExactModel(ProviderId.GEMINI, "vision-fixture")

  private fun selection(): ModelSelection {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val settings = AiSettingsStore(context)
    val keys = AiKeyStore(context) // empty store; never verify/decrypt/provide a credential
    val catalog = ModelCatalogStore(File(context.cacheDir, "picker-fixture"))
    val dao = Proxy.newProxyInstance(UsageEventDao::class.java.classLoader, arrayOf(UsageEventDao::class.java)) { _, _, _ -> error("No usage expected") } as UsageEventDao
    val db = dev.pampa.pampai.core.assistant.di.DatabaseModule.provideDatabase(context, dev.pampa.pampai.core.assistant.db.DatabaseRecovery(context))
    val module = dev.pampa.pampai.core.assistant.di.DatabaseModule
    val repo = dev.pampa.pampai.core.assistant.db.ConversationsRepository(context, module.conversations(db), module.messages(db), module.attachments(db), module.runs(db), kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }, db)
    return ModelSelection(context, settings, ProviderFactory(AiHttp("fixture"), keys, settings, "fixture", "fixture", catalog), keys, catalog, UsageRepository(dao), RuntimeBudgetCoordinator(dev.pampa.pampai.core.assistant.durable.BudgetLedger(db), db), repo)
  }

  @Test fun rootPickerFavoriteSearchAndImageRecovery() {
    val selection = selection()
    rule.setContent { PampaiTheme(EngineSettings()) {
      SessionModalRoot(1L) { ExactModelControl(selection, 42L, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false))) }
    } }
    rule.waitUntil(10_000) {
      rule.waitForIdle()
      selection.loaded.value
    }
    rule.runOnIdle {
      selection.state.value = ModelPickerState(
        options = listOf(ModelOption(model, "Text fixture", ImageCapability.NO), ModelOption(vision, "Vision fixture", ImageCapability.YES)),
        last = ModelPolicy(model), recent = listOf(vision.key))
    }
    // Giro 1 (Opus 9): il chip dice il nome umano, mai il codice `provider / model`.
    rule.onNodeWithContentDescription("Modello: groq / text-fixture").assertDoesNotExist()
    rule.onNodeWithContentDescription("Modello: ${modelName(model, emptyMap())}").performClick()
    rule.onNodeWithText("Modello della conversazione").assertIsDisplayed()
    rule.onNode(hasSetTextAction()).performTextInput("Vision")
    rule.onNodeWithText("Text fixture").assertDoesNotExist()
    rule.onNodeWithText("Vision fixture").assertIsDisplayed()
    rule.onNode(hasSetTextAction()).performTextClearance()
    val favorite = rule.onNodeWithContentDescription("Aggiungi Text fixture ai preferiti")
    favorite.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
      .performClick()
    rule.waitUntil(10_000) {
      rule.waitForIdle()
      model.key in selection.state.value.favorites
    }
    rule.runOnIdle { selection.state.value = selection.state.value.copy(
      options = listOf(ModelOption(model, "Text fixture", ImageCapability.NO), ModelOption(vision, "Vision fixture", ImageCapability.YES)), last = ModelPolicy(model)) }
    rule.onNodeWithContentDescription("Rimuovi Text fixture dai preferiti")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
    // Actual root back handler closes the sheet, leaving the model anchor accessible.
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    rule.onNodeWithText("Modello della conversazione").assertDoesNotExist()
    // A previous text-model search must not hide compatible choices in automatic image recovery.
    rule.onNodeWithContentDescription("Modello: ${modelName(model, emptyMap())}").performClick()
    rule.onNode(hasSetTextAction()).performTextInput("text-fixture")
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.runOnIdle { selection.imageChoiceNeeded.value = true }
    rule.onNodeWithText("Queste immagini richiedono una scelta").assertIsDisplayed()
    rule.onNodeWithText("Text fixture").assertDoesNotExist()
    rule.onNodeWithText("Vision fixture").assertIsDisplayed()
    rule.onNodeWithText("Supporto visivo").performScrollTo().performClick()
    rule.onNodeWithText("Vision fixture").performScrollTo().performClick()
    rule.waitUntil(10_000) {
      rule.waitForIdle()
      selection.state.value.selected(42L)?.helper == vision
    }
    rule.runOnIdle {
      assertFalse(selection.imageChoiceNeeded.value)
      assertEquals(model, selection.state.value.selected(42L)?.identity)
    }
    rule.onNodeWithContentDescription("Modello: ${modelName(model, emptyMap())}").performClick()
    rule.onNodeWithText("Disattiva supporto visivo").performScrollTo().performClick()
    rule.waitUntil(10_000) { rule.waitForIdle(); selection.state.value.selected(42L)?.helper == null }
    rule.runOnIdle { assertEquals(model, selection.state.value.selected(42L)?.identity) }
  }

  @Test fun keyboardOpensAnswerActions() {
    lateinit var input: androidx.compose.ui.input.InputModeManager
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        input = androidx.compose.ui.platform.LocalInputModeManager.current
        AssistantMessage(ChatVmFixture.answer(2, 1, "Risposta di Aria"), null, null, null, AnswerActions())
      }
    }
    val answer = rule.onNodeWithText("Risposta di Aria")
    rule.onNodeWithContentDescription("Copia").assertDoesNotExist()
    rule.runOnIdle { input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
    rule.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Tab) }
    rule.waitForIdle()
    answer.assertIsFocused()
    answer.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Enter) }
    rule.waitForIdle()
    // F12.pampai.6b2 (§ 1.4): «Rigenera» si chiama per TalkBack col menu che apre.
    listOf(COPY_LABEL, SHARE_LABEL, REGENERATE_LABEL).forEach { label ->
      rule.onNodeWithContentDescription(label, useUnmergedTree = true).assertExists().assertIsDisplayed()
    }
  }

  @Test fun quickMenuProtectsVision() {
    val selection = io.mockk.mockk<ModelSelection>(relaxed = true)
    var management = 0
    val other = ExactModel(ProviderId.GEMINI, model.model)
    val picker = ModelPickerState(
      options = listOf(ModelOption(model, "Modello", ImageCapability.NO), ModelOption(other, "Modello", ImageCapability.NO)),
      last = ModelPolicy(model, helper = vision),
    )
    io.mockk.every { selection.state } returns kotlinx.coroutines.flow.MutableStateFlow(picker)
    io.mockk.every { selection.imageChoiceNeeded } returns kotlinx.coroutines.flow.MutableStateFlow(false)
    io.mockk.every { selection.activeAttempt } returns kotlinx.coroutines.flow.MutableStateFlow(null)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
      SessionModalRoot(1L) {
        Box(Modifier.width(148.dp)) {
          ExactModelControl(selection, 42L, inToolbar = true, onManageModels = { management++ }, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false)))
        }
      }
      }
    }
    rule.onNodeWithTag("aria-toolbar-model").performClick()
    // Verifica 1 (impostazioni, rilievo 8): la riga scelta ha lo stato di selezione, non un'icona «Attivo».
    rule.onNodeWithContentDescription("Attivo", useUnmergedTree = true).assertDoesNotExist()
    rule.onNode(isSelected() and hasClickAction()).assertExists()
    rule.onNode(isNotSelected() and hasClickAction() and hasText("Gemini", substring = true)).assertExists()
    rule.onNode(isSelected() and hasClickAction()).performClick()
    rule.waitForIdle()
    io.mockk.verify(exactly = 0) { selection.choose(42L, model, false) }
    rule.onNodeWithTag("aria-toolbar-model").performClick()
    rule.onNodeWithText("Groq", substring = true, useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Gemini", substring = true, useUnmergedTree = true).assertIsDisplayed()
    rule.onNode(hasText("Gemini", substring = true) and hasClickAction()).performClick()
    io.mockk.verify(exactly = 1) { selection.choose(42L, other, false) }
    rule.onNodeWithTag("aria-toolbar-model").performClick()
    rule.onNodeWithText("Gestisci modelli").performClick()
    rule.waitForIdle()
    assertEquals(1, management)
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText("Tutti i modelli").assertDoesNotExist()
  }

  @Test @Config(qualifiers = "w640dp-h340dp-land-xxhdpi")
  fun plusMenuScrollsInShortWindow() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          val density = LocalDensity.current
          CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
            // F12.pampai.6c («ibrido pulito») · Il «+» apre il pannello di engine-media: lo ospita ChatPlusHost, come in ChatRoute.
            val state = ChatUiState(conversation = ChatVmFixture.conversation(1))
            val actions = remember { ComposerActions() }
            val plus = rememberChatPlus(actions)
            ChatPlusHost(plus, state, ComposerModel(), actions, mediaSources = { emptyList() }) {
              Composer(
                backdrop = rememberChatBackdrops().canvas,
                state = state,
                composer = rememberComposerState(),
                actions = actions,
                plus = plus,
              )
            }
          }
        }
      }
    }
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("Strumenti").performScrollTo().assertIsDisplayed()
  }

  @Test fun longOverlayAnswerHasScrollableReadableEndAtLargeFont() {
    val answer = dev.pampa.pampai.core.assistant.db.Message(
      2L, 42L, dev.pampa.pampai.core.assistant.db.MessageRole.ASSISTANT,
      (1..30).joinToString("\n\n") { "Paragrafo $it: risultato verificato e leggibile." } + "\n\nUltimo esito leggibile",
      emptyList(), dev.pampa.pampai.core.assistant.db.MessageStatus.DONE, null, 0L,
      dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT)
    rule.setContent { PampaiTheme(EngineSettings()) {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f),
        LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
        Box(Modifier.fillMaxWidth().height(340.dp)) { SessionModalRoot(1L) {
          dev.pampa.pampai.feature.assistant.session.SessionCard(
            dev.pampa.pampai.feature.assistant.session.Exchange("fixture", "Risposta lunga", answer),
            null, null, false, 300.dp, rememberGlassBackdrop(), { _, _ -> }, {}, {})
        } }
      }
    } }
    rule.onNodeWithText("Ultimo esito leggibile", substring = true).performScrollTo().assertIsDisplayed()
  }

  @Test fun pickerFitsShortViewportLargeFontWithReducedMotion() {
    val selection = selection()
    rule.setContent { PampaiTheme(EngineSettings()) {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.8f),
        LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
        Box(Modifier.fillMaxWidth().height(340.dp)) {
          SessionModalRoot(1L) { ExactModelControl(selection, null, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false))) }
        }
      }
    } }
    rule.waitUntil(10_000) {
      rule.waitForIdle()
      selection.loaded.value
    }
    rule.runOnIdle { selection.imageChoiceNeeded.value = true }
    // Bottom action must remain reachable above the simulated keyboard-sized viewport.
    rule.onNodeWithTag("picker-sheet").performScrollToNode(hasText("Chiudi"))
    rule.onNodeWithText("Chiudi").assertIsDisplayed().performClick()
    rule.runOnIdle { assertFalse(selection.imageChoiceNeeded.value) }
  }

  @Test fun failedPreflightLeavesDraftForExplicitRetry() {
    lateinit var composer: ComposerState
    var calls = 0
    rule.setContent { PampaiTheme(EngineSettings()) {
      composer = remember { ComposerState("Bozza da conservare") }
      Composer(rememberGlassBackdrop(), ChatUiState(), composer,
        actions = remember { ComposerActions(onSend = { ++calls > 1 }) })
    } }
    rule.onNodeWithContentDescription("Invia").performClick()
    rule.runOnIdle { assertEquals("Bozza da conservare", composer.text); assertEquals(1, calls) }
    rule.onNodeWithContentDescription("Invia").performClick()
    rule.runOnIdle { assertEquals("", composer.text); assertEquals(2, calls) }
  }

  @Test fun composerKeepsEditWhileSendSuspends() {
    val deferred = CompletableDeferred<Boolean>()
    lateinit var composer: ComposerState
    var calls = 0
    rule.setContent { PampaiTheme(EngineSettings()) {
      val backdrop = rememberGlassBackdrop()
      composer = remember { ComposerState("Prima domanda") }
      Composer(backdrop, ChatUiState(), composer, actions = remember { ComposerActions(onSend = { calls++; deferred.await() }) })
    } }
    rule.onNodeWithContentDescription("Invia").performClick()
    rule.runOnIdle { assertEquals(1, calls); composer.text = "Nuova bozza"; deferred.complete(true) }
    rule.runOnIdle { assertEquals("Nuova bozza", composer.text) }
  }
  @Test fun realPickerGroupsSearchAndEffortBeforeLongCatalog() {
    val selection = selection()
    val fixtureOptions = listOf(ModelOption(model, "Favorite fixture", ImageCapability.NO), ModelOption(vision, "Recent fixture", ImageCapability.YES)) +
      (1..60).map { ModelOption(ExactModel(ProviderId.GROQ, "catalog-$it"), "Catalog $it", ImageCapability.UNKNOWN) }
    rule.setContent { PampaiTheme(EngineSettings()) { SessionModalRoot(1L) { ExactModelControl(selection, 42L, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false))) } } }
    rule.waitUntil(10_000) { rule.waitForIdle(); selection.loaded.value }
    rule.runOnIdle { selection.state.value = ModelPickerState(
      options = fixtureOptions,
      last = ModelPolicy(model), favorites = setOf(model.key), recent = listOf(vision.key)) }
    rule.onNodeWithContentDescription("Modello: ${modelName(model, emptyMap())}").performClick()
    rule.onNodeWithText("Impegno per i prossimi invii").assertDoesNotExist()
    rule.onNodeWithText("Impegno e immagini").assertIsDisplayed().performClick()
    rule.onNodeWithText("Impegno per i prossimi invii").assertIsDisplayed()
    rule.onNodeWithText("Alto").performClick()
    rule.waitUntil(10_000) { rule.waitForIdle(); selection.state.value.selected(42L)?.effort == ThinkingLevel.HIGH }
    rule.runOnIdle {
      assertEquals(model, selection.state.value.selected(42L)?.identity)
      // This fixture has no verified keys; restore only its synthetic catalog after real preferences emit.
      selection.state.value = selection.state.value.copy(options = fixtureOptions, favorites = setOf(model.key), recent = listOf(vision.key))
    }
    rule.onNodeWithText("Preferiti").assertIsDisplayed()
    rule.onNodeWithTag("picker-catalog").performScrollToNode(hasText("Recenti"))
    rule.onNodeWithText("Recenti").assertIsDisplayed()
    rule.onNodeWithTag("picker-catalog").performScrollToNode(hasText("Tutti i modelli"))
    rule.onNodeWithText("Tutti i modelli").assertIsDisplayed()
    rule.onNode(hasSetTextAction()).performTextInput("catalog-60")
    rule.onNodeWithTag("picker-catalog").performScrollToNode(hasText("Catalog 60"))
    rule.onNodeWithText("Catalog 60").assertIsDisplayed()
    rule.onNodeWithText("Alto").assertIsDisplayed()
    rule.runOnIdle { assertEquals(model, selection.state.value.selected(42L)?.identity) }
  }

  @Test fun preparingRequestShowsFeedbackAndCanStopWithoutConsumingDraft() {
    val pending = CompletableDeferred<Boolean>()
    lateinit var composer: ComposerState
    var cancelled = false
    var submits = 0
    rule.setContent { PampaiTheme(EngineSettings()) {
      composer = remember { ComposerState("Bozza da conservare") }
      Composer(rememberGlassBackdrop(), ChatUiState(), composer, actions = remember {
        ComposerActions(onSend = {
          submits++
          try { pending.await() } catch (e: kotlinx.coroutines.CancellationException) { cancelled = true; throw e }
        })
      })
    } }
    rule.onNodeWithContentDescription("Invia").performClick()
    rule.onNodeWithText("Preparo la richiesta…").assertIsDisplayed()
    // Verifica 1 (chat, rilievo 7): uno Stop entro STOP_GUARD_MS dall'invio col tasto e' il secondo tocco di un doppio tocco.
    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(STOP_GUARD_MS + 50))
    rule.onNodeWithContentDescription(AriaChatStrings.stop).performClick()
    rule.runOnIdle {
      assertTrue(cancelled)
      assertEquals(1, submits)
      assertEquals("Bozza da conservare", composer.text)
    }
    rule.onNodeWithText("Preparo la richiesta…").assertDoesNotExist()
    rule.onNodeWithContentDescription("Invia").assertIsDisplayed()
  }

  @Test fun preferencesUseConversationControlAndDoNotRewriteQueuedRequests() {
    val selection = selection()
    val captured = ModelPolicy(model, ThinkingLevel.LOW)
    val request = AssistantRequest(42L, "Gia in coda", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, modelPolicy = captured)
    val queued = QueuedQuestion(request.question, policy = captured, conversationId = 42, request = request)
    var settingsOpen by mutableStateOf(true)
    rule.setContent { PampaiTheme(EngineSettings()) { SessionModalRoot(1L) {
      if (settingsOpen) {
        val picker by selection.state.collectAsState()
        dev.pampa.pampai.feature.assistant.settings.ModelOverviewContent(
          dev.pampa.pampai.feature.assistant.settings.AssistantSettingsUiState(
            settings = AiSettings(enabled = true), keys = mapOf(ProviderId.GROQ to KeyState(true, 1L))),
          ChatUiState(conversation = ChatVmFixture.conversation(42L), modelSelection = selection, selection = picker),
          onOpenSection = {},
        )
      }
      else ExactModelControl(selection, 42L, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false)))
    } } }
    rule.waitUntil(10_000) { rule.waitForIdle(); selection.loaded.value }
    rule.runOnIdle { selection.state.value = ModelPickerState(last = captured) }
    rule.onNodeWithTag("model-overview-choice").assertIsDisplayed().performClick()
    rule.onNodeWithText("in coda mantengono il loro modello", substring = true).assertIsDisplayed()
    rule.onNodeWithText("Impegno e immagini").performClick()
    rule.onNodeWithText("Alto").performClick()
    rule.waitUntil(10_000) { rule.waitForIdle(); selection.state.value.selected(42)?.effort == ThinkingLevel.HIGH }
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed(); settingsOpen = false }
    rule.onNodeWithContentDescription("Modello: ${modelName(model, emptyMap())}").assertIsDisplayed().performClick()
    rule.onNodeWithText("Impegno e immagini").performClick()
    rule.onNodeWithText("Alto").assertIsDisplayed()
    rule.runOnIdle {
      assertEquals(model, selection.state.value.selected(42)?.identity)
      assertEquals(ThinkingLevel.HIGH, selection.state.value.selected(42)?.effort)
      assertSame(request, queued.asRequest())
      assertEquals(captured, queued.asRequest().modelPolicy)
      assertEquals(ThinkingLevel.LOW, queued.asRequest().modelPolicy?.effort)
    }
  }

  private fun pickerShot(name: String, mode: ThemeMode, fontScale: Float = 1f) {
    val selection = selection()
    rule.setContent { PampaiTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
        SessionModalRoot(1L) { ExactModelControl(selection, 42L, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false))) }
      }
    } }
    rule.waitUntil(10_000) { rule.waitForIdle(); selection.loaded.value }
    rule.runOnIdle { selection.state.value = ModelPickerState(
      options = listOf(ModelOption(model, "Text fixture", ImageCapability.NO), ModelOption(vision, "Vision fixture", ImageCapability.YES)),
      last = ModelPolicy(model), favorites = setOf(model.key), recent = listOf(vision.key)) }
    rule.onNodeWithContentDescription("Modello: ${modelName(model, emptyMap())}").performClick()
    rule.waitForIdle()
    val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
    rule.onRoot().captureRoboImage(File(out, name + ".png").absolutePath)
  }
  @Test fun experiencePickerLight() = pickerShot("experience-picker-light", ThemeMode.LIGHT)
  @Test fun experiencePickerDark() = pickerShot("experience-picker-dark", ThemeMode.DARK)
  @Test fun experiencePickerLargeFont() = pickerShot("experience-picker-large-font", ThemeMode.LIGHT, 1.8f)


  private fun pickerSelection(picker: ModelPickerState): ModelSelection {
    val selection = io.mockk.mockk<ModelSelection>(relaxed = true)
    io.mockk.every { selection.state } returns kotlinx.coroutines.flow.MutableStateFlow(picker)
    io.mockk.every { selection.imageChoiceNeeded } returns kotlinx.coroutines.flow.MutableStateFlow(false)
    io.mockk.every { selection.activeAttempt } returns kotlinx.coroutines.flow.MutableStateFlow(null)
    return selection
  }

  /**
   * Verifica 1 (impostazioni, rilievo 3) · Con «Solo modelli gratuiti» acceso il menu rapido propone solo i gratuiti di
   * OpenRouter (Groq e Gemini restano: sono gratuiti fino al tetto della chiave). Se non ce n'è nessuno lo dice.
   */
  @Test fun quickMenuRespectsFreeOnly() {
    val paid = ExactModel(ProviderId.OPENROUTER, "fornitore/modello-a-pagamento")
    val free = ExactModel(ProviderId.OPENROUTER, "fornitore/modello-gratuito:free")
    val listed = ExactModel(ProviderId.OPENROUTER, "fornitore/gratuito-da-catalogo")
    val groq = ExactModel(ProviderId.GROQ, "llama-3.3-70b-versatile")
    val catalogue = ModelCatalogue(listOf(ModelInfo(listed.model, "Gratuito da catalogo", ModelKind.CHAT, free = true),
      ModelInfo(paid.model, "A pagamento", ModelKind.CHAT, pricePromptPerM = 0.3, priceCompletionPerM = 0.6)), emptyList())
    val catalogues = mapOf(ProviderId.OPENROUTER to catalogue)
    val options = listOf(paid, free, listed, groq).map { ModelOption(it, it.model, ImageCapability.NO) }
    val freeOnly = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = true))
    val anything = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = false))
    val picker = ModelPickerState(options = options, favorites = setOf(paid.key))
    assertEquals(listOf(free, listed, groq), quickModels(picker, 1L, freeOnly, catalogues).map { it.identity })
    assertEquals(listOf(paid, free, listed, groq), quickModels(picker, 1L, anything, catalogues).map { it.identity })
    // Nemmeno la scelta salvata, se e' a pagamento, torna nel menu rapido.
    val chosen = picker.copy(last = ModelPolicy(paid))
    assertFalse(paid in quickModels(chosen, 1L, freeOnly, catalogues).map { it.identity })

    val onlyPaid = ModelPickerState(options = listOf(ModelOption(paid, paid.model, ImageCapability.NO)))
    assertTrue(quickModels(onlyPaid, 1L, freeOnly, catalogues).isEmpty())
    val selection = pickerSelection(onlyPaid)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          Box(Modifier.width(148.dp)) {
            ExactModelControl(selection, 1L, catalogues, inToolbar = true, settings = freeOnly)
          }
        }
      }
    }
    rule.onNodeWithTag("aria-toolbar-model").performClick()
    rule.onNodeWithText("Nessun modello gratuito").assertIsDisplayed()
    rule.onNodeWithText("A pagamento", substring = true).assertDoesNotExist()
    rule.onNodeWithText("Nessun modello gratuito").performClick()
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertExists()
    // Anche il catalogo completo nasconde il modello a pagamento e dice perche'.
    rule.onNodeWithText("Nessun modello gratuito disponibile", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("i modelli a pagamento non compaiono", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("A pagamento", useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText(paid.model, substring = true, useUnmergedTree = true).assertDoesNotExist()
  }

  /** Con «Gestisci modelli» a disposizione, «Nessun modello gratuito» porta li', dove il filtro si spegne. */
  @Test fun noFreeModelOpensModelSettings() {
    val paid = ExactModel(ProviderId.OPENROUTER, "fornitore/modello-a-pagamento")
    val catalogue = ModelCatalogue(listOf(ModelInfo(paid.model, "A pagamento", ModelKind.CHAT, pricePromptPerM = 0.3,
      priceCompletionPerM = 0.6)), emptyList())
    val selection = pickerSelection(ModelPickerState(options = listOf(ModelOption(paid, paid.model, ImageCapability.NO))))
    var managed = 0
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          Box(Modifier.width(148.dp)) {
            ExactModelControl(selection, 1L, mapOf(ProviderId.OPENROUTER to catalogue), inToolbar = true,
              onManageModels = { managed++ }, settings = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = true)))
          }
        }
      }
    }
    rule.onNodeWithTag("aria-toolbar-model").performClick()
    rule.onNodeWithText("Nessun modello gratuito").performClick()
    rule.waitForIdle()
    assertEquals(1, managed)
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertDoesNotExist()
  }

  /** Verifica 1 (impostazioni, rilievo 8) · Nel selettore completo la riga scelta ha lo stato di selezione e niente «Selezionato» in piu'. */
  @Test fun pickerSaysSelectedOnce() {
    val other = ExactModel(ProviderId.GROQ, "altro-fixture")
    val selection = pickerSelection(ModelPickerState(
      options = listOf(ModelOption(model, "Modello", ImageCapability.NO), ModelOption(other, "Altro", ImageCapability.NO)),
      last = ModelPolicy(model),
    ))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          Box(Modifier.width(148.dp)) { ExactModelControl(selection, 1L, inToolbar = true, settings = dev.antigravity.fluidengine.ai.keys.AiSettings(modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = false))) }
        }
      }
    }
    rule.onNodeWithTag("aria-toolbar-model").performClick()
    rule.onNodeWithText("Tutti i modelli").performClick()
    rule.waitForIdle()
    rule.onNodeWithContentDescription("Selezionato", useUnmergedTree = true).assertDoesNotExist()
    assertEquals(1, rule.onAllNodes(isSelected() and hasClickAction()).fetchSemanticsNodes().size)
  }
}
