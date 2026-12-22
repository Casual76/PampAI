package dev.pampa.pampai.feature.assistant

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.feature.assistant.assist.FromAppsGroup
import dev.pampa.pampai.feature.assistant.assist.FromAppsScreen
import dev.pampa.pampai.feature.assistant.assist.RowWithButton
import dev.pampa.pampai.feature.assistant.assist.plainWithMarks
import dev.pampa.pampai.feature.assistant.consent.consentItems
import dev.pampa.pampai.feature.assistant.memory.RemindersScreen
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsViewModel
import dev.pampa.pampai.feature.assistant.settings.SettingsPage
import dev.pampa.pampai.feature.assistant.settings.SettingsPageContent
import dev.pampa.pampai.feature.assistant.settings.ariaKeyStrings
import dev.pampa.pampai.feature.assistant.settings.assistantSettingsItems
import dev.pampa.pampai.feature.assistant.settings.billingEmphasis
import dev.pampa.pampai.feature.assistant.settings.settingsLinks
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.theme.rememberAriaAiBrands
import dev.pampa.pampai.feature.assistant.usage.USAGE_LOADING
import dev.pampa.pampai.feature.assistant.usage.UsagePeriod
import dev.pampa.pampai.feature.assistant.usage.UsageScreen
import dev.pampa.pampai.feature.assistant.usage.UsageSummary
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** I ritocchi della revisione grafica del 21/12 nelle altre pagine: «Dalle app», consumi, consenso, impostazioni, promemoria. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h2400dp-xhdpi")
class PagesSmallFixesTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val tmp = TemporaryFolder()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  @After fun tearDown() = scope.cancel()

  private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          SessionModalRoot(1L) { content() }
        }
      }
    }
    rule.waitForIdle()
  }
  private fun count(text: String) = rule.onAllNodes(hasText(text, substring = true, ignoreCase = true), useUnmergedTree = true).fetchSemanticsNodes().size

  // ---- 3 · «Dalle app»
  private val markdown = "**Riassunto**\n\n- La riunione è *giovedì* alle 15\n- Porta il `report`\n\n| Ora | Cosa |\n|---|---|\n| 15 | Riunione |"
  private fun fromApps(deleted: MutableList<String>) = show {
    val entry = AiAssistHistoryEntry(requestId = "r1", app = "app.di.prova", appName = "App di prova", atMillis = 1_000L, kind = "answer", style = null,
      question = "Riassumi", inputChars = 10, pageTitle = null, answer = markdown, receipts = emptyList(), outcome = "done")
    FromAppsScreen(groups = listOf(FromAppsGroup("app.di.prova", "App di prova", null, listOf(entry))), diagnostics = emptyList(), onBack = {},
      onOpenApps = {}, onOpenPage = { _, _, _ -> }, onDeleteEntry = { deleted += it }, onDeleteApp = {}, onClearAll = {}, search = null,
      searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {})
  }

  @Test fun deletingAnEntryAsksFirst() {
    val deleted = mutableListOf<String>()
    fromApps(deleted)
    rule.onNodeWithTag("from-apps-delete-r1").performClick()
    rule.waitForIdle()
    assertEquals(emptyList<String>(), deleted)
    rule.onNodeWithText("Eliminare questa voce?").assertIsDisplayed()
    rule.onNodeWithText("Annulla").performClick()
    rule.waitForIdle()
    assertEquals(emptyList<String>(), deleted)
    rule.onNodeWithTag("from-apps-delete-r1").performClick()
    rule.waitForIdle()
    rule.onAllNodesWithText("Elimina").onLast().performClick()
    rule.waitForIdle()
    assertEquals(listOf("r1"), deleted)
  }

  /** La voce sparisce mentre la domanda e' aperta: la domanda va via, e non torna se la voce ricompare. */
  @Test fun questionLeavesWithItsEntry() {
    var there by mutableStateOf(true)
    val deleted = mutableListOf<String>()
    show {
      val entry = AiAssistHistoryEntry(requestId = "r1", app = "app.di.prova", appName = "App di prova", atMillis = 1_000L, kind = "answer", style = null,
        question = "Riassumi", inputChars = 10, pageTitle = null, answer = "Fatto", receipts = emptyList(), outcome = "done")
      FromAppsScreen(groups = if (there) listOf(FromAppsGroup("app.di.prova", "App di prova", null, listOf(entry))) else emptyList(),
        diagnostics = listOf("assist_history: voce non salvata (SQLiteFullException)"), onBack = {},
        onOpenApps = {}, onOpenPage = { _, _, _ -> }, onDeleteEntry = { deleted += it }, onDeleteApp = {}, onClearAll = {}, search = null,
        searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {})
    }
    assertEquals("mai il nome tecnico di un errore", 0, count("SQLite"))
    rule.onNodeWithTag("from-apps-delete-r1").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Eliminare questa voce?").assertIsDisplayed()
    there = false
    rule.waitForIdle()
    rule.onNodeWithText("Eliminare questa voce?").assertDoesNotExist()
    there = true
    rule.waitForIdle()
    rule.onNodeWithText("Eliminare questa voce?").assertDoesNotExist()
    assertEquals(emptyList<String>(), deleted)
  }

  /** Nella domanda sulla fatturazione spicca solo «Sì». */
  @Test fun onlyYesStandsOutInBilling() {
    val answers = AiKeyBilling.entries + null
    assertEquals(listOf(AiKeyBilling.Billing), answers.filter { billingEmphasis(it) == FluidAlertAction.Emphasis.Preferred })
  }

  /** Sotto «Azioni di Aria»: che i promemoria funzionano sempre, e che un'altra app non fa niente senza un sì. */
  @Test fun actionsTextTalksAboutOtherApps() {
    val text = dev.pampa.pampai.feature.assistant.settings.AriaAiStrings.actionsDetail
    assertTrue(text, "I promemoria di PampAI funzionano sempre" in text)
    assertTrue(text, "Un'azione chiesta da un'altra app parte solo se la confermi." in text)
  }

  @Test fun answerHasNoRawMarks() {
    fromApps(mutableListOf())
    listOf("**", "|---", "`").forEach { assertEquals("segno grezzo «$it»", 0, count(it)) }
    listOf("Riassunto", "giovedì", "report", "Riunione").forEach { assertTrue("resta «$it»", count(it) > 0) }
  }

  @Test fun foundWordsMoveWithTheCleanText() {
    val raw = "**Riunione** giovedì, poi un'altra *riunione* venerdì"
    val second = raw.lastIndexOf("riunione")
    val (plain, marks) = plainWithMarks(raw, listOf(2..9, second..second + 7))
    assertEquals("Riunione giovedì, poi un'altra riunione venerdì", plain)
    assertEquals(listOf("Riunione", "riunione"), marks.map { plain.substring(it) })
    assertEquals("testo liscio" to listOf(0..4), plainWithMarks("testo liscio", listOf(0..4)))
  }

  // ---- 9 · consumi
  @Test fun loadingUsageDoesNotSayNothing() {
    show { UsageScreen(UsageSummary(), ready = false, period = UsagePeriod.DAY, onPeriod = {}, onSetDailyCap = {}, onClear = {}, onBack = {}) }
    assertEquals(0, count("Niente nel periodo"))
    assertEquals(0, count("Nessun limite configurato"))
    rule.onNodeWithText(USAGE_LOADING).assertIsDisplayed()
  }

  @Test fun emptyUsageSaysNothing() {
    show { UsageScreen(UsageSummary(), ready = true, period = UsagePeriod.DAY, onPeriod = {}, onSetDailyCap = {}, onClear = {}, onBack = {}) }
    assertEquals(1, count("Niente nel periodo"))
    assertEquals(0, count(USAGE_LOADING))
  }

  @Test fun periodsStayOnScreenWithLargeText() {
    show(fontScale = 2f) { UsageScreen(UsageSummary(), ready = true, period = UsagePeriod.DAY, onPeriod = {}, onSetDailyCap = {}, onClear = {}, onBack = {}) }
    val chip = rule.onNodeWithText("30 giorni").fetchSemanticsNode()
    assertTrue("«30 giorni» intero", chip.boundsInRoot.right <= 400f * rule.density.density && chip.boundsInRoot.width >= chip.size.width - 1f)
  }

  // ---- 30, 31 · primo avvio e consenso
  private fun consent() = show { LazyColumn { consentItems(canAccept = true, onAccept = {}, onLater = {}) } }

  @Test fun consentReadsWellOnPhone() {
    consent()
    assertEquals(1, count("Le azioni di cui decidi di fidarti"))
    assertEquals(1, count("Se aggiungi anche una chiave di Mistral, lì può andare solo la voce da trascrivere."))
    assertEquals(1, count("salvate su questo telefono"))
    assertEquals(0, count("tablet"))
  }

  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun consentSaysTabletOnTablet() {
    consent()
    assertEquals(1, count("Cosa parte dal tablet"))
    assertEquals(1, count("salvate su questo tablet"))
    assertEquals(0, count("telefono"))
  }

  @Test fun buttonGoesBelowWithLargeText() {
    var taps = 0
    show(fontScale = 2f) { FluidListGroup { RowWithButton("Parlami", "Per le domande a voce serve il microfono.", "Consenti") { taps++ } } }
    val text = rule.onNodeWithText("Per le domande a voce", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val button = rule.onNodeWithText("Consenti").fetchSemanticsNode().boundsInRoot
    assertTrue("il tasto sta sotto la frase", button.top >= text.bottom)
    rule.onNodeWithText("Consenti").performClick()
    rule.runOnIdle { assertEquals(1, taps) }
  }

  // ---- 26, 27, 28 · impostazioni senza chiavi
  private class PlainCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:")
  }

  private fun settings(page: SettingsPage) {
    val dir = tmp.newFolder()
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), PlainCipher())
    val ai = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    val verifier = mockk<AiKeyVerifier>(relaxed = true).also { every { it.keyInfo } returns MutableStateFlow(emptyMap()) }
    val pampai = mockk<PampaiSettingsStore>(relaxed = true).also { every { it.settings } returns MutableStateFlow(PampaiSettings()) }
    val engine = mockk<EngineSettingsStore>(relaxed = true).also { every { it.settings } returns MutableStateFlow(EngineSettings()) }
    val vm = AssistantSettingsViewModel(ai, keys, verifier, ModelCatalogStore(File(dir, "models")), AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine)
    show {
      val state = vm.state.collectAsState().value
      val brands = rememberAriaAiBrands()
      val strings = ariaKeyStrings()
      SettingsPageContent(page, onBack = {}, onOpenSection = {}, onOpenUsage = {}, state = state) {
        assistantSettingsItems(vm, state, onOpenConsent = {}, page = page, brands = brands, strings = strings, onOpenSection = {})
      }
    }
    repeat(5) { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
  }

  @Test fun transcriptionWithoutKeysHasNoEmptyTitle() {
    settings(SettingsPage.TRANSCRIPTION)
    rule.onNodeWithText("Ordine dei servizi", ignoreCase = true).assertDoesNotExist()
    rule.onNodeWithText("Modello di ${ProviderId.GROQ.label}").assertExists()
  }

  @Test fun photosWithoutKeysStartFromTheKey() {
    settings(SettingsPage.PHOTO_EDIT)
    val key = rule.onNodeWithTag("photo-no-keys-banner").fetchSemanticsNode().boundsInRoot
    val chosen = rule.onNodeWithText("Modello scelto", ignoreCase = true).fetchSemanticsNode().boundsInRoot
    assertTrue("l'avviso utile e' il primo", key.bottom <= chosen.top)
    rule.onNodeWithTag("photo-free-only-banner").assertDoesNotExist()
    rule.onNodeWithTag("photo-notifications-banner").assertDoesNotExist()
  }

  @Test fun appearanceDoesNotPromiseGlass() {
    assertEquals("Tema, colori e vibrazione", settingsLinks(null, null, false, false, false, null).getValue("aspetto").summary)
  }

  // ---- 35 · promemoria
  @Test fun reminderRowDeletesWithAsk() {
    val removed = mutableListOf<Long>()
    show { RemindersScreen(listOf(ReminderEntity(id = 7L, text = "Chiamare l'idraulico", atMillis = System.currentTimeMillis() + 3_600_000)), {}, { removed += it }) }
    val row = rule.onNodeWithText("Chiamare l'idraulico").fetchSemanticsNode()
    assertTrue("la riga dice che elimina", row.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Elimina"))
    rule.onNodeWithText("Chiamare l'idraulico").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Eliminare il promemoria?").assertIsDisplayed()
    assertEquals(emptyList<Long>(), removed)
  }
}
