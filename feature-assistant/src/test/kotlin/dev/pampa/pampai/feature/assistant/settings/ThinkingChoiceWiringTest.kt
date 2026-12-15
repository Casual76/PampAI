package dev.pampa.pampai.feature.assistant.settings

import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.applyModelStyle
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import io.mockk.coVerify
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.2a (PA-12) · Le impostazioni collegate alla precedenza del ragionamento: un livello scelto a mano e' una scelta
 * esplicita, uno stile riporta il ragionamento allo stile (sopra un livello esplicito di prima), «Automatico» passa
 * all'euristica. Il ViewModel vero con gli store veri dell'engine; quello di PampAI e' finto e si guarda cosa riceve.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThinkingChoiceWiringTest {
  @get:Rule val tmp = TemporaryFolder()

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var settings: AiSettingsStore
  private lateinit var keys: AiKeyStore
  private lateinit var catalogs: ModelCatalogStore
  private val pampai = mockk<PampaiSettingsStore>(relaxed = true)

  @Before fun setUp() {
    setUpStores()
    every { pampai.settings } returns MutableStateFlow(PampaiSettings())
  }

  private fun setUpStores() = runBlocking {
    val dir = tmp.newFolder()
    keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    catalogs = ModelCatalogStore(File(dir, "models"))
    keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
    keys.markVerified(ProviderId.GROQ, 1L)
    catalogs.save(ProviderId.GROQ, ModelCatalogue(listOf(ModelInfo("openai/gpt-oss-20b", "oss", ModelKind.CHAT, contextWindow = 131_072)), emptyList()))
  }

  @After fun tearDown() = scope.cancel()

  private val approvals = mockk<dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeModelApprovals>(relaxed = true)

  private fun viewModel(): AssistantSettingsViewModel {
    val verifier = mockk<AiKeyVerifier>(relaxed = true)
    every { verifier.keyInfo } returns MutableStateFlow(emptyMap())
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    return AssistantSettingsViewModel(settings, keys, verifier, catalogs, AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine, approvals)
  }

  private fun pumpUntil(condition: () -> Boolean) {
    val deadline = System.nanoTime() + 10_000_000_000L
    while (!condition()) {
      shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      if (System.nanoTime() > deadline) throw AssertionError("timeout")
      Thread.sleep(5)
    }
  }

  @Test fun changingSttClearsApprovalOnEverySwitch() {
    val vm = viewModel()
    val provider = ProviderId.GROQ
    for (model in listOf("whisper-large-v3", "whisper-large-v3-turbo", "whisper-large-v3")) {
      val saved = vm.setSttModel(provider, model)
      pumpUntil { saved.isCompleted }
      assertEquals(model, runBlocking { settings.current() }.sttModels[provider])
    }
    coVerify(exactly = 3) { approvals.clearService(provider) }
  }

  @Test fun fixedLevelIsAnExplicitChoice() {
    val job = viewModel().setThinking(ThinkingLevel.HIGH)
    pumpUntil { job.isCompleted }
    assertEquals(ThinkingLevel.HIGH, runBlocking { settings.current() }.thinking)
    coVerify(exactly = 1) { pampai.markThinkingExplicit() }
  }

  @Test fun styleResetsAnExplicitLevel() {
    val vm = viewModel()
    val job = vm.setThinking(ThinkingLevel.LOW)
    pumpUntil { job.isCompleted }
    vm.applyModelStyle(AiModelStyleChoice(style = AiModelStyle.ACCURATE, chosenAtMillis = 1L))
    pumpUntil { vm.lastStyleJob?.isCompleted == true }
    coVerify(exactly = 1) { pampai.useStyleThinking() }
    assertEquals(ThinkingLevel.HIGH, runBlocking { settings.current() }.thinking)
  }

  @Test fun automaticGoesToHeuristic() {
    val job = viewModel().setThinkingAuto(true)
    pumpUntil { job.isCompleted }
    coVerify(exactly = 1) { pampai.setThinkingAuto(true) }
  }

  @Test fun verifyNewKeyKeepsExplicitThinking() = runBlocking {
    // NB-05/N3/B2-1: verificare una nuova chiave applica i modelli dello stile scelto senza sovrascrivere il livello esplicito.
    val verifier = mockk<AiKeyVerifier>(relaxed = true)
    every { verifier.keyInfo } returns MutableStateFlow(emptyMap())
    val groqCat = ModelCatalogue(listOf(ModelInfo("openai/gpt-oss-20b", "oss", ModelKind.CHAT, contextWindow = 131_072)), emptyList())
    val geminiCat = ModelCatalogue(listOf(ModelInfo("gemini-2.5-flash", "Gemini", ModelKind.CHAT, contextWindow = 1_000_000)), emptyList())
    io.mockk.coEvery { verifier.verify(ProviderId.GEMINI) } returns dev.antigravity.fluidengine.ai.keys.VerifyResult.Ok(
      catalogue = geminiCat,
      keyInfo = null,
      chosenDefault = "gemini-2.5-flash",
      chosenIsFree = true,
    )
    // Allinea GROQ al piano FAST cosi' `customBefore == false` e `saveAndVerify` esegue davvero `applyModelStyle` su GEMINI.
    val fastChoice = AiModelStyleChoice(style = AiModelStyle.FAST, chosenAtMillis = 1L)
    settings.applyModelStyle(fastChoice, mapOf(ProviderId.GROQ to groqCat), setOf(ProviderId.GROQ))
    settings.setThinking(ThinkingLevel.HIGH)
    io.mockk.coEvery { pampai.current() } returns PampaiSettings(thinkingAuto = false, thinkingChoice = dev.pampa.pampai.core.assistant.settings.ThinkingChoice.EXPLICIT)
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    val vm = AssistantSettingsViewModel(settings, keys, verifier, catalogs, AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine)
    vm.saveAndVerify(ProviderId.GEMINI, "chiave-gemini-finta")
    assertEquals("applyModelStyle ha scritto il modello GEMINI", "gemini-2.5-flash", settings.current().chatModel(ProviderId.GEMINI))
    assertEquals("il livello esplicito HIGH resta intatto", ThinkingLevel.HIGH, settings.current().thinking)
  }

  @Test fun customModelKeepsAutomaticThinking() {
    // N3: salvare un modello scelto a mano («Su misura») senza stile scelto prima mantiene l'euristica automatica.
    io.mockk.coEvery { pampai.current() } returns PampaiSettings(thinkingAuto = true, thinkingChoice = null)
    val vm = viewModel()
    val job = vm.saveModelStyle(AiModelStyleChoice(style = AiModelStyle.BALANCED, chosenAtMillis = 42L))
    pumpUntil { job.isCompleted }
    coVerify(exactly = 1) { pampai.setThinkingAuto(true) }
  }
}
