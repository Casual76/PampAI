package dev.pampa.pampai.feature.assistant.settings

import android.os.Looper
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.theme.rememberAriaAiBrands
import io.mockk.coEvery
import io.mockk.coVerify
import dev.pampa.pampai.core.assistant.assist.transcribe.BillingSelection
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionBilling
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 (P-73) · Cablaggio completo di PampAI per la trascrizione vocale su OpenRouter (offline, solo chiavi finte):
 * - catalogo OpenRouter con modello STT gratuito (`fish-audio/transcribe-2-pro:free`) e a pagamento nel foglio
 *   «Trascrizione della voce»;
 * - stato vuoto chiaro con «Aggiorna il catalogo» che chiama `refreshCatalogue(ProviderId.OPENROUTER)`;
 * - scelta servizio/modello salvata in `sttOrder` / `sttModels` che sopravvive alla ricreazione del ViewModel;
 * - con «Solo modelli gratuiti» acceso restano selezionabili solo i modelli gratuiti e i servizi non idonei sono
 *   disabilitati con il motivo chiaro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h2400dp-port-xhdpi")
class OpenRouterSttSettingsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val tmp = TemporaryFolder()

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private val freeStt = ModelInfo(
    id = "fish-audio/transcribe-2-pro:free",
    displayName = "Fish Audio: Transcribe 2 Pro (free)",
    kind = ModelKind.STT,
    free = true,
  )
  private val paidStt = ModelInfo(
    id = "openai/whisper-1",
    displayName = "OpenAI: Whisper 1",
    kind = ModelKind.STT,
    free = false,
    pricing = mapOf("audio" to 0.0001),
  )
  private val openRouterWithStt = ModelCatalogue(
    chat = listOf(ModelInfo("nvidia/nemotron-3.5-lightning:free", "Nemotron 3.5", ModelKind.CHAT, supportsTools = true, free = true)),
    stt = listOf(freeStt, paidStt),
  )
  private val openRouterChatOnly = ModelCatalogue(
    chat = openRouterWithStt.chat,
    stt = emptyList(),
  )
  private val groqCatalogue = ModelCatalogue(
    chat = listOf(ModelInfo("openai/gpt-oss-120b", "GPT OSS 120B", ModelKind.CHAT, supportsTools = true, free = true)),
    stt = listOf(ModelInfo("whisper-large-v3-turbo", "Whisper Large v3 Turbo", ModelKind.STT)),
  )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var settings: AiSettingsStore
  private lateinit var keys: AiKeyStore
  private lateinit var catalogs: ModelCatalogStore
  private val verifier = mockk<AiKeyVerifier>(relaxed = true)

  @Before fun setUp() = runBlocking {
    val dir = tmp.newFolder()
    keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    catalogs = ModelCatalogStore(File(dir, "models"))
    every { verifier.keyInfo } returns MutableStateFlow(emptyMap())
    keys.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
    keys.markVerified(ProviderId.OPENROUTER, 1L)
    settings.setEnabled(true)
    settings.setConsentAccepted(1L)
    settings.setChatOrder(listOf(ProviderId.OPENROUTER))
    settings.setSttOrder(listOf(ProviderId.OPENROUTER))
  }

  @After fun tearDown() = scope.cancel()

  private fun viewModel(roomFails: Boolean = false): AssistantSettingsViewModel {
    val pampai = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampai.settings } returns MutableStateFlow(PampaiSettings())
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    val billing = mockk<TranscriptionBilling>()
    coEvery { billing.current(any()) } answers {
      check(!roomFails)
      BillingSelection(firstArg(), AiKeyBilling.Unknown, 1)
    }
    coEvery { billing.set(any(), any()) } coAnswers {
      val id = firstArg<BillingSelection>().provider
      keys.setBilling(id, secondArg(), keys.fingerprint(id)!!)
    }
    return AssistantSettingsViewModel(settings, keys, verifier, catalogs, AiDiagnosticsLog(), pampai, RegistryHolder(),
      mockk(relaxed = true), engine, billing = billing)
  }

  private fun waitMain(condition: () -> Boolean) = compose.waitUntil(30_000) {
    compose.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    condition()
  }

  private fun mountModels(
    vm: AssistantSettingsViewModel, page: SettingsPage = SettingsPage.MODELS, open: (String) -> Unit = {},
  ) {
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val strings = ariaKeyStrings()
        val state by vm.state.collectAsState()
        val brands = rememberAriaAiBrands()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            SettingsPageContent(page, onBack = {}, onOpenSection = open, onOpenUsage = {}, state = state) {
              assistantSettingsItems(vm, state, onOpenConsent = {}, page = page, brands = brands, strings = strings, onOpenSection = open)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    waitMain { vm.state.value.verified.isNotEmpty() && vm.state.value.catalogues.isNotEmpty() }
    compose.waitForIdle()
  }

  @Test fun onlyServiceShowsModelAndBillingLink() {
    runBlocking {
      keys.set(ProviderId.OPENROUTER, null)
      keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
      keys.markVerified(ProviderId.GROQ, 1)
      catalogs.save(ProviderId.GROQ, groqCatalogue)
      settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    }
    val vm = viewModel()
    var opened = ""
    mountModels(vm, SettingsPage.TRANSCRIPTION) { opened = it }
    compose.onNodeWithText(AriaAiStrings.orderFirst).assertExists()
    compose.onNodeWithContentDescription(AriaAiStrings.orderMoveUp).assertDoesNotExist()
    compose.onNodeWithContentDescription(AriaAiStrings.orderMoveDown).assertDoesNotExist()
    compose.onNodeWithText("Whisper Large v3 Turbo · Indica la fatturazione in «Chiavi e privacy».").performClick()
    assertEquals("chiavi", opened)
    compose.onNodeWithText("Qui puoi attivare o disattivare «Solo modelli gratuiti».").assertExists()
    runBlocking { keys.setBilling(ProviderId.GROQ, AiKeyBilling.BillingAssumed, keys.fingerprint(ProviderId.GROQ)!!) }
    waitMain { vm.state.value.keys[ProviderId.GROQ]?.billing == AiKeyBilling.BillingAssumed }
    compose.onNodeWithText("Nessun modello gratuito. Disattiva", substring = true).performClick()
    assertEquals("predefiniti", opened)
  }

  @Test fun verifySurvivesBillingStoreFailure() = runBlocking {
    coEvery { verifier.verify(ProviderId.GROQ) } returns VerifyResult.Invalid
    assertEquals(VerifyResult.Invalid, viewModel(roomFails = true).saveAndVerify(ProviderId.GROQ, "prova-nuova"))
    coVerify(exactly = 1) { verifier.verify(ProviderId.GROQ) }
  }

  @Test @Config(qualifiers = "it-rIT-w1280dp-h960dp-land-xhdpi")
  fun transcriptionOnTablet() = transcriptionOrdersAndFiltersModels()

  @Test fun transcriptionOrdersAndFiltersModels() {
    runBlocking {
      keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
      keys.markVerified(ProviderId.GROQ, 1)
      keys.setBilling(ProviderId.GROQ, AiKeyBilling.Free, keys.fingerprint(ProviderId.GROQ)!!)
      catalogs.save(ProviderId.GROQ, groqCatalogue)
      catalogs.save(ProviderId.OPENROUTER, openRouterWithStt.copy(stt = listOf(
        freeStt.copy(timing = dev.antigravity.fluidengine.ai.provider.TranscriptionTiming.WORD), paidStt)))
      settings.setSttOrder(listOf(ProviderId.GROQ, ProviderId.OPENROUTER))
      settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    }
    val vm = viewModel()
    mountModels(vm, SettingsPage.fromSection("trascrizione"))
    compose.onNodeWithText("Ordine dei servizi", ignoreCase = true).assertExists()
    compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(AriaAiStrings.orderMoveUp))[1].performClick()
    waitMain { vm.state.value.settings.sttOrder.first() == ProviderId.OPENROUTER }
    val row = compose.onNodeWithText("Modello di OpenRouter")
    if (compose.activity.resources.configuration.screenWidthDp >= 1000) {
      assertTrue(row.fetchSemanticsNode().boundsInRoot.width < compose.onRoot().fetchSemanticsNode().boundsInRoot.width * 0.9f)
    }
    compose.onNodeWithText("Transcribe 2 Pro · Tempi per parola · Gratuito").assertExists()
    row.performClick()
    val label = "${freeStt.displayName} · Tempi per parola"
    compose.onNodeWithText(label).assertExists()
    compose.onNodeWithText(paidStt.displayName, substring = true).assertDoesNotExist()
    compose.onNodeWithText(label).performClick()
    waitMain { vm.state.value.settings.sttModels[ProviderId.OPENROUTER] == freeStt.id }
  }

  @Test @Config(qualifiers = "it-rIT-w1280dp-h1400dp-port-xhdpi")
  fun billingOnTablet() = keysOfferBillingForGroqAndGemini()

  @Test fun keysOfferBillingForGroqAndGemini() {
    runBlocking {
      keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
      keys.markVerified(ProviderId.GROQ, 1)
      catalogs.save(ProviderId.GROQ, groqCatalogue)
    }
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-di-prova-gemini")
      keys.markVerified(ProviderId.GEMINI, 1)
    }
    val vm = viewModel()
    mountModels(vm, SettingsPage.KEYS)
    waitMain { vm.state.value.verified.containsAll(listOf(ProviderId.GROQ, ProviderId.GEMINI, ProviderId.OPENROUTER)) }
    compose.onAllNodesWithText("Da indicare").assertCountEquals(2)
    compose.onAllNodesWithText("Incolla la chiave…", useUnmergedTree = true).assertCountEquals(1)
    compose.onAllNodesWithText("Incolla la nuova chiave…", useUnmergedTree = true).assertCountEquals(3)
    compose.onNodeWithText("Fatturazione di Gemini").assertExists()
    compose.onNodeWithText("Fatturazione di OpenRouter").assertDoesNotExist()
    compose.onNodeWithText("Fatturazione di Groq").performClick()
    compose.onNodeWithText("Con «Sì» o «Non lo so» PampAI considera la chiave a pagamento.", substring = true).assertExists()
    for (answer in listOf("Sì", "No", "Non lo so", "Annulla")) {
      compose.onNodeWithText(answer).assertExists()
    }
    compose.onNodeWithText("Non lo so").performClick()
    waitMain { vm.state.value.keys[ProviderId.GROQ]?.billing == AiKeyBilling.BillingAssumed }
  }

  private fun openSttSheet() {
    compose.onNodeWithText(AriaAiStrings.taskStt).performClick()
    compose.waitForIdle()
  }

  @Test
  fun openRouterSttModelsVisibleInSheet() {
    runBlocking {
      catalogs.save(ProviderId.OPENROUTER, openRouterWithStt)
      settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
    }
    val vm = viewModel()
    mountModels(vm)
    openSttSheet()

    compose.onNode(hasText("Transcribe 2 Pro") and hasText("Gratis entro i limiti della chiave")).assertExists()
    compose.onNodeWithText("Whisper 1").assertExists()
  }

  @Test
  fun emptySttShowsReasonAndRefreshes() {
    runBlocking {
      catalogs.save(ProviderId.OPENROUTER, openRouterChatOnly)
      settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
    }
    val vm = viewModel()
    mountModels(vm)
    openSttSheet()

    assertTrue(compose.onAllNodesWithText("Nessun modello di trascrizione disponibile").fetchSemanticsNodes().size >= 2)
    compose.onNodeWithText("OpenRouter non ha ancora dato modelli per la dettatura", substring = true).assertExists()
    compose.onNode(hasText("Aggiorna il catalogo") and hasText("OpenRouter")).performClick()
    waitMain {
      runCatching { coVerify(exactly = 1) { verifier.refreshIfStale(ProviderId.OPENROUTER, force = true) } }.isSuccess
    }
  }

  @Test
  fun sttChoicePersistsAcrossRecreation() {
    runBlocking {
      keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
      keys.markVerified(ProviderId.GROQ, 1L)
      keys.setBilling(ProviderId.GROQ, AiKeyBilling.Free, keys.fingerprint(ProviderId.GROQ)!!)
      catalogs.save(ProviderId.GROQ, groqCatalogue)
      catalogs.save(ProviderId.OPENROUTER, openRouterWithStt)
      settings.setSttOrder(listOf(ProviderId.GROQ, ProviderId.OPENROUTER))
      settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
    }
    var currentVm by mutableStateOf(viewModel())
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val vm = currentVm
        val state by vm.state.collectAsState()
        val brands = rememberAriaAiBrands()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
              assistantSettingsItems(vm, state, onOpenConsent = {}, page = SettingsPage.MODELS, brands = brands)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    waitMain { currentVm.state.value.verified.size == 2 && currentVm.state.value.catalogues.size == 2 }
    compose.waitForIdle()
    openSttSheet()

    // Sceglie OpenRouter come servizio della dettatura, poi il modello Fish Audio gratuito. Si aspetta lo stato, che arriva
    // dall'archivio a scrittura finita: rileggere il file mentre si scrive fa fallire la scrittura su Windows.
    compose.onNode(hasText("OpenRouter") and hasText("Transcribe 2 Pro")).performClick()
    waitMain { currentVm.state.value.settings.sttOrder.firstOrNull() == ProviderId.OPENROUTER }
    compose.waitForIdle()
    compose.onNode(hasText("Transcribe 2 Pro") and hasText("Gratis entro i limiti della chiave")).performClick()
    waitMain { currentVm.state.value.settings.sttModel(ProviderId.OPENROUTER) == freeStt.id }

    // Ricreazione del ViewModel sugli stessi store: ordine e modello restano salvati e visibili nella riga.
    val recreated = viewModel()
    compose.runOnIdle { currentVm = recreated }
    waitMain {
      val s = recreated.state.value.settings
      s.sttOrder.firstOrNull() == ProviderId.OPENROUTER && s.sttModel(ProviderId.OPENROUTER) == freeStt.id
    }
    compose.waitForIdle()
    assertEquals(ProviderId.OPENROUTER, recreated.state.value.settings.sttOrder.first())
    assertEquals(freeStt.id, recreated.state.value.settings.sttModel(ProviderId.OPENROUTER))
    compose.onNode(hasText(AriaAiStrings.taskStt) and hasText("Transcribe 2 Pro", substring = true)).assertExists()
  }

  @Test
  fun freeOnlyKeepsFreeSttAndDisablesIneligible() {
    runBlocking {
      // Groq con fatturazione sconosciuta: con «Solo modelli gratuiti» non e' idoneo (riga spenta col motivo).
      keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
      keys.markVerified(ProviderId.GROQ, 1L)
      catalogs.save(ProviderId.GROQ, groqCatalogue)
      catalogs.save(ProviderId.OPENROUTER, openRouterWithStt)
      settings.setSttOrder(listOf(ProviderId.OPENROUTER, ProviderId.GROQ))
      settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    }
    val vm = viewModel()
    mountModels(vm)
    openSttSheet()

    compose.onNode(hasText("Transcribe 2 Pro") and hasText("Gratis entro i limiti della chiave")).assertExists()
    compose.onNodeWithText("Whisper 1").assertDoesNotExist()
    val blocked = compose.onNode(
      hasText("Groq") and hasText("verifica la fatturazione della chiave", substring = true, ignoreCase = true),
    ).fetchSemanticsNode()
    assertTrue("servizio non idoneo disabilitato con freeOnly", SemanticsProperties.Disabled in blocked.config)
  }
}
