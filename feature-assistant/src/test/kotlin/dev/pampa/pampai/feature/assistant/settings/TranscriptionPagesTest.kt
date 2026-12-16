package dev.pampa.pampai.feature.assistant.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.assist.transcribe.*
import dev.pampa.pampai.feature.assistant.assist.AssistAppItem
import dev.pampa.pampai.feature.assistant.assist.AssistAppsScreen
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.usage.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h900dp-port-xhdpi")
class TranscriptionPagesTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun modelsOpenTranscription() {
    var opened = ""
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SettingsPageContent(SettingsPage.OVERVIEW, onBack = {}, onOpenSection = { opened = it }, onOpenUsage = {})
      }
    }
    rule.onNodeWithText("Trascrizione").assertHasClickAction().performClick()
    assertEquals("trascrizione", opened)
    assertEquals("Trascrizione", SettingsPage.fromSection(opened).title)
  }

  @Test fun searchFindsCapsAndLedger() {
    val links = settingsLinks(null, null, false, false, true)
    for (query in listOf("tetto", "trascrizione lunga")) {
      assertTrue(searchSettings(links.values, query).contains(links.getValue("consumi")))
    }
  }

  @Test fun loadingLedgerExplainsWait() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        TranscriptionLedgerScreen(null, {}, { _, _, _ -> })
      }
    }
    rule.onNodeWithText("Recupero le spese e i tetti delle app.").assertExists()
  }

  @Test fun tapOpensExactConfirmation() {
    val address = ChoiceAddress("dev.pampa.pampanotes", AiAssistDictation.newOpId(), AiAssistDictation.newOpId())
    val total = TranscriptionSpend(300, uncertain = 300)
    val job = TranscriptionEntry(1_800_000_000_000, 600_000, total, "uncertain_spend", address)
    val folder = TranscriptionFolder(null, total, null, listOf(job), "")
    val app = TranscriptionAccount(address.owner, "Pampa Notes", total, null, listOf(folder))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        TranscriptionLedgerScreen(listOf(app), {}, { _, _, _ -> })
      }
    }
    rule.onNodeWithText("Apri la conferma").assertHasClickAction().performClick()
    val intent = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity
    assertEquals("dev.pampa.pampai.assist.TranscribeChoiceActivity", intent.component?.className)
    assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
    assertEquals(address, ChoiceAddress.parse(requireNotNull(intent.data)))
  }

  @Test @Config(qualifiers = "it-rIT-w412dp-h2400dp-port-xhdpi")
  fun resetExplainsCorrectionTotal() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        UsageScreen(UsageSummary(), true, UsagePeriod.DAY, {}, {}, {}, {})
      }
    }
    rule.onNodeWithText("Azzera il tracker").performClick()
    rule.onNodeWithText("totale delle correzioni", substring = true).assertExists()
  }

  @Test fun usageLinksToLongJobs() {
    var opened = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        UsageScreen(UsageSummary(), true, UsagePeriod.DAY, {}, {}, {}, {}, onOpenTranscription = { opened = true },
          transcriptionTotal = TranscriptionSpend(123_000))
      }
    }
    rule.onNodeWithText("0,123 USD", substring = true).assertExists()
    rule.onNodeWithText("Trascrizione lunga").assertHasClickAction().assertIsDisplayed().performClick()
    rule.runOnIdle { assertTrue(opened) }
  }

  @Test fun capsExactToOneMicro() {
    assertEquals(1L, parseTranscriptionCap("0,000001"))
    assertEquals(1_250_000L, parseTranscriptionCap("1.25"))
    for (bad in listOf("-1", "1.0000001", "1,23.4", "1e9", "99999999999999999999", "")) {
      assertNull(bad, parseTranscriptionCap(bad))
    }
  }

  @Test fun ledgerOnPhone() = ledger()

  @Test @Config(qualifiers = "it-rIT-w1280dp-h960dp-land-xhdpi")
  fun ledgerOnTablet() = ledger()

  private fun ledger() {
    val total = TranscriptionSpend(12_300, uncertain = 300)
    val job = TranscriptionEntry(1_800_000_000_000, 600_000, total, "charge_unresolved")
    val folder = TranscriptionFolder("id-finto", total, 50_000, listOf(job), "Corso finto")
    val account = TranscriptionAccount("app.prova", "Pampa Notes", total, null, listOf(folder))
    val updates = mutableListOf<Triple<String, String?, Long?>>()
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          TranscriptionLedgerScreen(listOf(account), {}, { pkg, key, micros -> updates += Triple(pkg, key, micros) })
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
    val capRow = rule.onNodeWithText("Tetto per Pampa Notes").assertHasClickAction()
    if (rule.activity.resources.configuration.screenWidthDp >= 1000) {
      assertTrue(capRow.fetchSemanticsNode().boundsInRoot.width < rule.onRoot().fetchSemanticsNode().boundsInRoot.width * 0.9f)
    }
    rule.onNodeWithText("Tetto per Corso finto").assertHasClickAction()
    rule.onNodeWithText("id-finto", substring = true).assertDoesNotExist()
    rule.onNodeWithText("addebito incerto", substring = true, ignoreCase = true).assertExists()
    rule.onNodeWithText("10 min", substring = true).assertExists()
    rule.onNodeWithText("Tetto per Corso finto").performClick()
    rule.onNode(hasSetTextAction()).performTextReplacement("0,0156")
    rule.onNodeWithText("Salva").performClick()
    rule.runOnIdle { assertEquals(Triple("app.prova", "id-finto", 15_600L), updates.single()) }
  }

  @Test @Config(qualifiers = "it-rIT-w1200dp-h1400dp-port-xhdpi")
  fun notesControlsHaveAccessibleLabels() {
    val approval = ModelApproval("app.prova", "groq", "modello-finto", 1, TranscriptionSpend(unknown = true))
    val app = AssistAppItem("app.prova", "Pampa Notes", appConsent = AiAssistConsentState.Allowed,
      approvals = listOf(approval), correction = AiAssistConsentState.Allowed)
    var revoked: ModelApproval? = null
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        AssistAppsScreen(listOf(app), {}, { _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _ -> },
          { _, _ -> }, {}, {}, {}, onRevokeApproval = { revoked = it })
      }
    }
    rule.onNodeWithText("Correzione delle trascrizioni").assertExists()
    rule.onNodeWithContentDescription("tetto giornaliero", substring = true).assertExists()
    rule.onNodeWithContentDescription("spesa non ha limite", substring = true).assertExists()
    rule.onNodeWithContentDescription("spesa non nota", substring = true, ignoreCase = true).assertExists()
    rule.onNodeWithText("modello-finto", substring = true).assertIsOn().performClick()
    rule.runOnIdle { assertEquals(approval, revoked) }
  }
}
