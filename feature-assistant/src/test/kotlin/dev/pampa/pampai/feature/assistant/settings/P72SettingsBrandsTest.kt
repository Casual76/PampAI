package dev.pampa.pampai.feature.assistant.settings

import android.os.Looper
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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.settings.FluidAiBrands
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.feature.assistant.onboarding.OnboardingRoute
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.theme.rememberAriaAiBrands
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
 * R38 (P-72) · I marchi dei servizi e dei modelli (`rememberAriaAiBrands`) nelle pagine delle impostazioni
 * (`KEYS`, `SERVICES`, `MODELS`) e nell'onboarding (`OnboardingRoute`):
 * - piastrelle presenti senza fermate TalkBack aggiuntive (albero fuso identico a `FluidAiBrands.None`);
 * - nell'onboarding compaiono solo i tre servizi chat (`ProviderId.defaultOrder`: Groq, Gemini, OpenRouter, non Mistral),
 *   mentre in Impostazioni → Chiavi resta anche Mistral per la dettatura.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h2400dp-port-xhdpi")
class P72SettingsBrandsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val tmp = TemporaryFolder()

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private val openRouter = ModelCatalogue(
    chat = listOf(
      ModelInfo("qwen/qwen3.8-235b", "Qwen 3.8 235B", ModelKind.CHAT, contextWindow = 131_072, supportsTools = true, free = true),
      ModelInfo("deepseek/deepseek-v4", "DeepSeek V4", ModelKind.CHAT, contextWindow = 131_072, supportsTools = true, free = true),
    ),
    stt = listOf(ModelInfo("openai/whisper-1", "OpenAI Whisper", ModelKind.STT, free = true)),
  )
  private val groq = ModelCatalogue(
    chat = listOf(ModelInfo("openai/gpt-oss-120b", "GPT OSS 120B", ModelKind.CHAT, contextWindow = 131_072, supportsTools = true, free = true)),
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
    keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
    keys.markVerified(ProviderId.GROQ, 1L)
    catalogs.save(ProviderId.OPENROUTER, openRouter)
    catalogs.save(ProviderId.GROQ, groq)
    settings.setEnabled(true)
    settings.setConsentAccepted(1L)
    settings.setChatOrder(listOf(ProviderId.OPENROUTER, ProviderId.GROQ))
    settings.setSttOrder(listOf(ProviderId.OPENROUTER, ProviderId.GROQ))
    settings.setModel(ProviderId.OPENROUTER, dev.antigravity.fluidengine.ai.provider.ModelTier.CHAT, "qwen/qwen3.8-235b")
    settings.setSttModel(ProviderId.OPENROUTER, "openai/whisper-1")
  }

  @After fun tearDown() = scope.cancel()

  private fun viewModel(): AssistantSettingsViewModel {
    val pampai = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampai.settings } returns MutableStateFlow(PampaiSettings())
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    return AssistantSettingsViewModel(settings, keys, verifier, catalogs, AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine)
  }

  private fun waitMain(condition: () -> Boolean) = compose.waitUntil(30_000) {
    shadowOf(Looper.getMainLooper()).idle()
    condition()
  }

  private fun talkBackTree(): List<String> = compose
    .onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = false)
    .fetchSemanticsNodes()
    .map(::describe)
    .filter { it.isNotEmpty() }

  private fun describe(node: SemanticsNode): String = listOfNotNull(
    node.config.getOrNull(SemanticsProperties.Text)?.joinToString(),
    node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(),
    node.config.getOrNull(SemanticsProperties.Role)?.toString(),
  ).joinToString(" | ")

  @Test
  fun keysAndServicesShowBrandsWithoutExtraStops() {
    val vm = viewModel()
    var page by mutableStateOf(SettingsPage.KEYS)
    var useBrands by mutableStateOf(false)
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val state by vm.state.collectAsState()
        val ariaBrands = rememberAriaAiBrands()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
              assistantSettingsItems(vm, state, onOpenConsent = {}, page = page, brands = if (useBrands) ariaBrands else FluidAiBrands.None)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    waitMain { vm.state.value.verified.size == 2 && vm.state.value.catalogues.size == 2 }
    compose.waitForIdle()

    val keysTreeWithout = talkBackTree()
    compose.runOnIdle { useBrands = true }
    compose.waitForIdle()
    assertEquals("KEYS: nessuna fermata TalkBack aggiuntiva", keysTreeWithout, talkBackTree())
    listOf("aria-brand-Groq", "aria-brand-Google", "aria-brand-OpenRouter", "aria-brand-Mistral").forEach { tag ->
      assertTrue("manca $tag in KEYS", compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    compose.runOnIdle { page = SettingsPage.SERVICES; useBrands = false }
    compose.waitForIdle()
    val servicesTreeWithout = talkBackTree()
    compose.runOnIdle { useBrands = true }
    compose.waitForIdle()
    assertEquals("SERVICES: nessuna fermata TalkBack aggiuntiva", servicesTreeWithout, talkBackTree())
    listOf("aria-brand-Groq", "aria-brand-OpenRouter").forEach { tag ->
      assertTrue("manca $tag in SERVICES", compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }
  }

  @Test
  fun modelsPageShowsModelBrands() {
    val vm = viewModel()
    var useBrands by mutableStateOf(false)
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val state by vm.state.collectAsState()
        val ariaBrands = rememberAriaAiBrands()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
              assistantSettingsItems(vm, state, onOpenConsent = {}, page = SettingsPage.MODELS, brands = if (useBrands) ariaBrands else FluidAiBrands.None)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    waitMain { vm.state.value.verified.size == 2 && vm.state.value.catalogues[ProviderId.OPENROUTER] != null }
    compose.waitForIdle()

    val without = talkBackTree()
    compose.runOnIdle { useBrands = true }
    compose.waitForIdle()
    assertEquals("MODELS: nessuna fermata TalkBack aggiuntiva", without, talkBackTree())
    assertTrue("marchio modello chat (Qwen)", compose.onAllNodesWithTag("aria-brand-Qwen", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    assertTrue("marchio modello STT (OpenAI)", compose.onAllNodesWithTag("aria-brand-OpenAI", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
  }

  @Test
  fun onboardingShowsChatProvidersAndBrands() {
    val vm = viewModel()
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            OnboardingRoute(onDone = {}, viewModel = vm)
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithText("Iniziamo").performClick()
    compose.waitForIdle()

    compose.onNodeWithText("Groq").assertIsDisplayed()
    compose.onNodeWithText("Gemini").assertIsDisplayed()
    compose.onNodeWithText("OpenRouter").assertIsDisplayed()
    compose.onNodeWithText("Mistral").assertDoesNotExist()
    listOf("aria-brand-Groq", "aria-brand-Google", "aria-brand-OpenRouter").forEach { tag ->
      assertTrue("manca $tag nell'onboarding", compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }
    assertTrue("Mistral non e' nell'onboarding", compose.onAllNodesWithTag("aria-brand-Mistral", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
  }
}
