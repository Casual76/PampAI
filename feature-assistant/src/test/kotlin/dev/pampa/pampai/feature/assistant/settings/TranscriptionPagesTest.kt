package dev.pampa.pampai.feature.assistant.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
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

  @Test fun usageLinksToLongJobs() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        UsageScreen(UsageSummary(), true, UsagePeriod.DAY, {}, {}, {}, {})
      }
    }
    rule.onNodeWithText("Trascrizione lunga").assertHasClickAction().assertIsDisplayed()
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
    rule.onNodeWithText("Tetto per Pampa Notes").assertHasClickAction()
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
    rule.onNodeWithContentDescription("spesa non ha limite", substring = true).assertExists()
    rule.onNodeWithContentDescription("spesa non nota", substring = true, ignoreCase = true).assertExists()
    rule.onNodeWithText("modello-finto", substring = true).assertIsOn().performClick()
    rule.runOnIdle { assertEquals(approval, revoked) }
  }
}
