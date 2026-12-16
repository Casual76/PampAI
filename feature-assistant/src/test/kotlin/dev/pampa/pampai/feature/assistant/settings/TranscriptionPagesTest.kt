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
import dev.antigravity.fluidengine.ai.provider.ProviderId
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
import org.robolectric.annotation.GraphicsMode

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
    rule.onNodeWithText("Spesa totale 0,12 $", substring = true).assertExists()
    rule.onNodeWithText("Trascrizione lunga").assertHasClickAction().assertIsDisplayed().performClick()
    rule.runOnIdle { assertTrue(opened) }
  }

  @Test fun emptyLedgerNamesTheApp() {
    val account = TranscriptionAccount("app.prova", "Pampa Notes", TranscriptionSpend(), 1L, emptyList())
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        TranscriptionLedgerScreen(listOf(account), {}, { _, _, _ -> })
      }
    }
    rule.onNodeWithText("Quando Pampa Notes trascrive una registrazione", substring = true).assertExists()
    rule.onNodeWithText("Spesa 0 $").assertExists()
    rule.onNodeWithText("0,000001 $").assertExists()
  }

  @Test @Config(qualifiers = "it-rIT-w412dp-h2400dp-port-xhdpi")
  fun usageCountsAndNames() {
    val model = ModelUsage("qwen/qwen3.8-27b", "CHAT", 1, 30, 0.000002, 0.0, 1)
    val service = ProviderUsage(ProviderId.GROQ, 1, 30, model.costUsd, false, 0, 1, 1, null, listOf(model))
    val app = AppUsage(null, "PampAI", 1, 30, model.costUsd)
    val summary = UsageSummary(requests = 1, providers = listOf(service), apps = listOf(app, app.copy(label = "Prova", requests = 2)))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        UsageScreen(summary, true, UsagePeriod.DAY, {}, {}, {}, {})
      }
    }
    rule.onNodeWithText("Richiesta").assertExists()
    rule.onNodeWithText("1 richiesta · 30 token").assertExists()
    rule.onNodeWithText("2 richieste · 30 token").assertExists()
    rule.onNodeWithText("1 richiesta · 30 token · A listino < 0,01 $ · resta 1 richiesta").assertExists()
    rule.onNodeWithText("Qwen 3.8 27B").assertExists()
    rule.onNodeWithText("chat · 1 richiesta · 30 token · 1 errore").assertExists()
    rule.onNodeWithText("1 richieste", substring = true).assertDoesNotExist()
  }

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun appLabelsAlignWithAndWithoutIcon() {
    val app = AssistAppItem("app.prova", "App assente")
    val installed = AssistAppItem("app.altra", "App presente", androidx.compose.ui.graphics.ImageBitmap(32, 32), true)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        AssistAppsScreen(listOf(installed, app), {}, { _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _ -> },
          { _, _ -> }, {}, {}, {})
      }
    }
    rule.onAllNodesWithText("Conferma al primo uso").assertCountEquals(2)
    fun left(label: String) = rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
    assertEquals(left(app.label), left(installed.label), 0.1f)
  }

  @Test fun amountsKeepSmallAndUnknownCosts() {
    val res = rule.activity.resources
    assertEquals("Spesa non nota", res.cost(Double.NaN))
    assertEquals("0 $", res.cost(0.0))
    assertEquals("< 0,01 $", res.cost(0.0000001))
    assertEquals("0,01 $", res.cost(0.01))
    assertEquals("1,20 $", res.cost(1.195))
    assertEquals("Stima 1,20 $", res.spendSummary(TranscriptionSpend(1_195_000, estimated = true)))
    assertEquals("Spesa non nota · Parte nota 0,02 $ · di cui < 0,01 $ da verificare · Somma prenotata 0,10 $",
      res.spendSummary(TranscriptionSpend(20_000, reserved = 100_000, uncertain = 1, unknown = true)))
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
