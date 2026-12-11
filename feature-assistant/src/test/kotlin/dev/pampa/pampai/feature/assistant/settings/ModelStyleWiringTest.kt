package dev.pampa.pampai.feature.assistant.settings

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * PA-05 · Gli stili di Aria collegati. Di serie `applyModelStyle` e `saveModelStyle` di `FluidAiSettingsActions` sono vuoti:
 * prima di questo collegamento toccare «Accurata» nella pagina dei modelli non cambiava niente. Qui la pagina vera
 * (`assistantSettingsItems`, parte Modelli) col ViewModel vero e gli store veri dell'engine (su file temporanei): il tocco
 * scrive i modelli dello stile, il ragionamento e la scelta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h2000dp-port-xhdpi")
class ModelStyleWiringTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val tmp = TemporaryFolder()

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private fun chat(id: String) = ModelInfo(id, id, ModelKind.CHAT, contextWindow = 131_072, supportsReasoning = true)

  /** Un catalogo di Groq inventato ma realistico: tre modelli per la chat, uno per la voce. */
  private val groq = ModelCatalogue(
    chat = listOf(chat("qwen/qwen3.8-27b"), chat("openai/gpt-oss-120b"), chat("openai/gpt-oss-20b")),
    stt = listOf(ModelInfo("whisper-large-v3", "whisper-large-v3", ModelKind.STT)),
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
    keys.set(ProviderId.GROQ, "chiave-di-prova-groq")
    keys.markVerified(ProviderId.GROQ, 1L)
    catalogs.save(ProviderId.GROQ, groq)
    settings.setEnabled(true)
    settings.setConsentAccepted(1L)
    settings.setChatOrder(listOf(ProviderId.GROQ))
  }

  @After fun tearDown() = scope.cancel()

  private fun viewModel(): AssistantSettingsViewModel {
    val pampai = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampai.settings } returns MutableStateFlow(PampaiSettings())
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    return AssistantSettingsViewModel(settings, keys, verifier, catalogs, AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine)
  }

  private fun current() = runBlocking { settings.current() }

  /**
   * Aspetta [condition] facendo girare il main looper. Il ViewModel riprende su `Dispatchers.Main` dopo ogni lettura o
   * scrittura dei DataStore; in Robolectric il main looper e' in pausa e `waitUntil` da solo avanza solo l'orologio di Compose.
   * Fino a 30 s veri: applicare uno stile sono cinque scritture su disco, e in un giro intero col PC carico (build e lint in
   * parallelo, poca RAM) 10 s non sono bastati. Una prova verde esce appena la condizione e' vera.
   */
  private fun waitMain(condition: () -> Boolean) = compose.waitUntil(30_000) {
    shadowOf(Looper.getMainLooper()).idle()
    condition()
  }

  @Test fun `toccare Accurata nella pagina dei modelli cambia davvero i modelli`() {
    val accurate = AiModelStyles.plan(ProviderId.GROQ, groq, AiModelStyleChoice(style = AiModelStyle.ACCURATE))
    val before = current()
    val accurateModels = accurate.chat to (accurate.deep ?: accurate.chat)
    // La prova ha senso solo se «Accurata» porta altrove: i modelli di adesso non sono gia' i suoi.
    assertNotEquals("i modelli di partenza sono gia' quelli di Accurata", accurateModels,
      before.chatModel(ProviderId.GROQ) to (before.deepModel(ProviderId.GROQ) ?: before.chatModel(ProviderId.GROQ)))

    val vm = viewModel()
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val state by vm.state.collectAsState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          LazyColumn(Modifier.fillMaxSize()) {
            assistantSettingsItems(vm, state, onOpenConsent = {}, page = SettingsPage.MODELS)
          }
        }
      }
    }
    waitMain { vm.state.value.verified.isNotEmpty() && vm.state.value.catalogues[ProviderId.GROQ] != null }
    compose.waitForIdle()

    val row = compose.onAllNodes(hasText(AriaAiStrings.styleAccurate) and hasText(AriaAiStrings.styleAccurateDetail) and hasClickAction()).onFirst()
    row.performScrollTo()
    row.performClick()
    waitMain { vm.lastStyleJob?.isCompleted == true }

    val after = current()
    assertEquals("chat e domande difficili sono quelli di Accurata", accurateModels,
      after.chatModel(ProviderId.GROQ) to (after.deepModel(ProviderId.GROQ) ?: after.chatModel(ProviderId.GROQ)))
    assertEquals("il ragionamento dello stile", AiModelStyles.thinking(AiModelStyle.ACCURATE), after.thinking)
    assertEquals("la scelta e' salvata come fatta", true, after.modelStyle.chosen)
  }

  /**
   * Lo stesso collegamento senza la pagina: le azioni che PampAI da' all'engine (`fluidAiActions`) applicano davvero lo stile.
   * Di serie nell'engine `applyModelStyle` e `saveModelStyle` sono vuoti.
   */
  @Test fun `le azioni date all'engine applicano e salvano lo stile`() {
    val accurate = AiModelStyles.plan(ProviderId.GROQ, groq, AiModelStyleChoice(style = AiModelStyle.ACCURATE))
    val vm = viewModel()
    val actions = vm.fluidAiActions(onRequestConsent = {})
    actions.applyModelStyle(AiModelStyleChoice(style = AiModelStyle.ACCURATE, chosenAtMillis = 1L))
    pumpMainUntil { vm.lastStyleJob?.isCompleted == true }
    val after = current()
    assertEquals(AiModelStyle.ACCURATE, after.modelStyle.style)
    assertEquals(accurate.chat to (accurate.deep ?: accurate.chat),
      after.chatModel(ProviderId.GROQ) to (after.deepModel(ProviderId.GROQ) ?: after.chatModel(ProviderId.GROQ)))
    assertEquals(AiModelStyles.thinking(AiModelStyle.ACCURATE), after.thinking)

    actions.saveModelStyle(AiModelStyleChoice(style = AiModelStyle.FAST, chosenAtMillis = 2L))
    pumpMainUntil { vm.lastStyleJob?.isCompleted == true }
    assertEquals(AiModelStyle.FAST, current().modelStyle.style)
    assertEquals("salvare la scelta non tocca i modelli", after.chatModels, current().chatModels)
  }

  @Test fun staleStylePreservesShownTip() {
    val vm = viewModel()
    val old = current().modelStyle
    runBlocking { settings.setModelStyle(old.copy(tipShown = true)) }
    val chosen = old.copy(style = AiModelStyle.ACCURATE, freeOnly = false, chosenAtMillis = 42L)
    val apply = vm.applyModelStyle(chosen)
    pumpMainUntil { apply.isCompleted }
    assertEquals(chosen.copy(tipShown = true), current().modelStyle)
    val manual = chosen.copy(mediaOften = true, chosenAtMillis = 47L)
    val save = vm.saveModelStyle(manual)
    pumpMainUntil { save.isCompleted }
    assertEquals(manual.copy(tipShown = true), current().modelStyle)
  }

  @Test fun `una chiave nuova dopo la scelta prende i modelli dello stile`() {
    runBlocking {
      // Chiave nuova: il servizio non era ancora verificato (C7: la riverifica di un servizio gia' verificato non sovrascrive).
      keys.set(ProviderId.GROQ, null)
      settings.setModelStyle(AiModelStyleChoice(style = AiModelStyle.ACCURATE, chosenAtMillis = 1L))
    }
    coEvery { verifier.verify(ProviderId.GROQ) } returns VerifyResult.Ok(groq, null, "openai/gpt-oss-20b", chosenIsFree = true)
    val accurate = AiModelStyles.plan(ProviderId.GROQ, groq, AiModelStyleChoice(style = AiModelStyle.ACCURATE))
    runBlocking { viewModel().saveAndVerify(ProviderId.GROQ, "chiave-di-prova-groq") }
    assertEquals(accurate.chat, current().chatModel(ProviderId.GROQ))
  }

  @Test fun `una chiave nuova senza una scelta fatta resta coi modelli della verifica`() {
    coEvery { verifier.verify(ProviderId.GROQ) } returns VerifyResult.Ok(groq, null, "openai/gpt-oss-20b", chosenIsFree = true)
    val before = current().chatModels
    runBlocking { viewModel().saveAndVerify(ProviderId.GROQ, "chiave-di-prova-groq") }
    assertEquals(before, current().chatModels)
  }

  private fun pumpMainUntil(timeoutMillis: Long = 10_000L, condition: () -> Boolean) {
    val deadline = System.nanoTime() + timeoutMillis * 1_000_000L
    while (!condition()) {
      shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      if (System.nanoTime() > deadline) throw AssertionError("timeout in attesa del completamento")
      Thread.sleep(5)
    }
  }

  @Test fun `C7 - saveAndVerify su servizio gia' verificato con modelli Su misura conserva i modelli scelti`() = runBlocking {
    // L'utente ha scelto modelli «Su misura» (non corrispondono ad alcuno stile) su un servizio gia' verificato.
    settings.setChatModel(ProviderId.GROQ, "openai/gpt-oss-20b")
    settings.setDeepModel(ProviderId.GROQ, "qwen/qwen3.8-27b")
    settings.setModelStyle(AiModelStyleChoice(style = AiModelStyle.ACCURATE, chosenAtMillis = 1L))
    coEvery { verifier.verify(ProviderId.GROQ) } returns VerifyResult.Ok(groq, null, null, chosenIsFree = true)

    viewModel().saveAndVerify(ProviderId.GROQ, null)

    val after = current()
    assertEquals("chat Su misura deve restare", "openai/gpt-oss-20b", after.chatModel(ProviderId.GROQ))
    assertEquals("deep Su misura deve restare", "qwen/qwen3.8-27b", after.deepModel(ProviderId.GROQ))
  }

  @Test fun `C7 - chiamate ravvicinate applyModelStyle e saveModelStyle mantengono l'ultima scelta`() {
    val uncached = spyk(ModelCatalogStore(tmp.newFolder()))
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    coEvery { uncached.load(ProviderId.GROQ) } coAnswers {
      entered.complete(Unit)
      release.await()
      groq
    }
    val pampai = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampai.settings } returns MutableStateFlow(PampaiSettings())
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    val vm = AssistantSettingsViewModel(settings, keys, verifier, uncached, AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine)

    val first = vm.applyModelStyle(AiModelStyleChoice(style = AiModelStyle.ACCURATE, freeOnly = false, chosenAtMillis = 1L))
    pumpMainUntil { entered.isCompleted }

    val second = vm.saveModelStyle(AiModelStyleChoice(style = AiModelStyle.FAST, freeOnly = true, chosenAtMillis = 2L))
    // Lascia un margine affinche', senza serializzazione, `second` completi prima che `first` riprenda.
    repeat(25) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(10)
    }
    release.complete(Unit)
    pumpMainUntil { first.isCompleted && second.isCompleted }

    val after = current()
    assertEquals("freeOnly=true piu' recente non deve essere sovrascritto", true, after.modelStyle.freeOnly)
    assertEquals("stile FAST piu' recente non deve essere sovrascritto", AiModelStyle.FAST, after.modelStyle.style)
  }

  @Test fun `C7 - due applyModelStyle ravvicinate terminano coerenti con l'ultima scelta`() {
    val uncached = spyk(ModelCatalogStore(tmp.newFolder()))
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val calls = AtomicInteger(0)
    coEvery { uncached.load(ProviderId.GROQ) } coAnswers {
      if (calls.incrementAndGet() == 1) {
        entered.complete(Unit)
        release.await()
      }
      groq
    }
    val pampai = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampai.settings } returns MutableStateFlow(PampaiSettings())
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    val vm = AssistantSettingsViewModel(settings, keys, verifier, uncached, AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine)

    val first = vm.applyModelStyle(AiModelStyleChoice(style = AiModelStyle.ACCURATE, freeOnly = false, chosenAtMillis = 1L))
    pumpMainUntil { entered.isCompleted }

    val second = vm.applyModelStyle(AiModelStyleChoice(style = AiModelStyle.FAST, freeOnly = true, chosenAtMillis = 2L))
    repeat(25) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(10)
    }
    release.complete(Unit)
    pumpMainUntil { first.isCompleted && second.isCompleted }

    val fast = AiModelStyles.plan(ProviderId.GROQ, groq, AiModelStyleChoice(style = AiModelStyle.FAST, freeOnly = true))
    val after = current()
    assertEquals(AiModelStyle.FAST, after.modelStyle.style)
    assertEquals(true, after.modelStyle.freeOnly)
    assertEquals(AiModelStyles.thinking(AiModelStyle.FAST), after.thinking)
    assertEquals(fast.chat to (fast.deep ?: fast.chat),
      after.chatModel(ProviderId.GROQ) to (after.deepModel(ProviderId.GROQ) ?: after.chatModel(ProviderId.GROQ)))
  }
}
