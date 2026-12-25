package dev.pampa.pampai.feature.assistant.settings

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasText
import androidx.core.app.ActivityOptionsCompat
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.pampa.pampai.feature.assistant.theme.AriaBrand
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Verifica 1 delle impostazioni: licenze, ricerca, «Stato di Aria», permessi. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsCorrectionsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val state = AssistantSettingsUiState(settings = AiSettings(enabled = true),
    keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L), ProviderId.GROQ to KeyState(true, 2L)))

  private fun links() = settingsLinks("Qwen 3.8 27B · Groq", state, hasMemories = true, hasReminders = true, hasAssistApps = true)

  /** Rilievo 4 · Domande come le scrive una persona: basta una parola significativa, prima la voce che ne trova di più. */
  @Test fun searchIgnoresFillerWordsAndRanksByMatches() {
    val links = links()
    for ((query, section) in listOf(
      "cambio modello" to "modelli",
      "come cambio il modello" to "modelli",
      "dove metto la chiave" to "chiavi",
      "voglio la modalità scura" to "aspetto",
      "permessi microfono" to "voce",
      "non disturbare" to "permessi",
    )) {
      val found = searchSettings(links.values, query)
      assertTrue("«$query» trova qualcosa", found.isNotEmpty())
      assertEquals("«$query»", section, found.first().section)
    }
    assertTrue(searchSettings(links.values, "zzinesistente").isEmpty())
    assertEquals(listOf("come"), searchStems("come"))
  }

  @Test fun searchFieldShowsTheRightPage() {
    var opened = ""
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SettingsPageContent(SettingsPage.HUB, onBack = {}, onOpenSection = { opened = it }, onOpenPersonality = {}, onOpenUsage = {},
          currentModel = "Qwen 3.8 27B · Groq", currentBrand = AriaBrand.Qwen, state = state)
      }
    }
    val field = rule.onNode(hasSetTextAction())
    field.performTextReplacement("dove metto la chiave")
    rule.onNodeWithText("Chiavi e privacy").assertIsDisplayed().performClick()
    assertEquals("chiavi", opened)
    field.performTextReplacement("come cambio il modello")
    rule.onNodeWithText("Modelli").assertIsDisplayed().performClick()
    assertEquals("modelli", opened)
  }

  /** Rilievo 5 · In «Stato di Aria» la riga Modelli dice il modello attuale col suo logo, come l'indice. */
  @Test fun aiStatusShowsCurrentModel() {
    assertTrue(SettingsPage.AI.showsCurrentModel)
    assertTrue(SettingsPage.HUB.showsCurrentModel)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SettingsPageContent(SettingsPage.AI, onBack = {}, onOpenSection = {}, onOpenPersonality = {}, onOpenUsage = {},
          currentModel = "Qwen 3.8 27B · Groq", currentBrand = AriaBrand.Qwen, state = state)
      }
    }
    rule.onNodeWithText("Qwen 3.8 27B · Groq").assertIsDisplayed()
    rule.onNodeWithText("Scegli chi risponde").assertDoesNotExist()
    rule.onNodeWithTag("aria-brand-Qwen", useUnmergedTree = true).assertExists()
  }

  /** Rilievo 1 · Lobe Icons nella pagina Informazioni, insieme alle licenze dell'engine; il testo MIT intero è fra gli asset. */
  @Test fun lobeIconsLicenceIsShown() {
    val lobe = PampaiLicenses.single { it.name == "Lobe Icons" }
    assertEquals("MIT License", lobe.licence)
    assertTrue(PampaiLicenses.size > 1)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        LazyColumn(androidx.compose.ui.Modifier.testTag("licenze")) { fluidLicensesSection(licences = PampaiLicenses) }
      }
    }
    rule.onNodeWithTag("licenze").performScrollToNode(hasText("Lobe Icons"))
    rule.onNodeWithText("Lobe Icons").assertIsDisplayed()
    val route = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/SettingsRoute.kt").readText()
    assertTrue("la pagina Informazioni usa l'elenco con Lobe Icons", "fluidLicensesSection(licences = PampaiLicenses)" in route)
    assertTrue(File("src/main/assets/licenses/lobe-icons.txt").readText().startsWith("MIT License"))
  }

  /** Uscita 2.0.0 · La licenza BSD di Protocol Buffers (arriva con DataStore) chiede copyright e testo insieme all'app. */
  @Test fun protobufLicenceIsShown() {
    assertEquals("BSD-3-Clause", PampaiLicenses.single { it.name == "Protocol Buffers" }.licence)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        LazyColumn(androidx.compose.ui.Modifier.testTag("licenze")) { fluidLicensesSection(licences = PampaiLicenses) }
      }
    }
    rule.onNodeWithTag("licenze").performScrollToNode(hasText("Protocol Buffers"))
    rule.onNodeWithText("Protocol Buffers").assertIsDisplayed()
    val text = File("src/main/assets/licenses/protobuf.txt").readText()
    assertTrue(text.startsWith("Copyright 2008 Google Inc.") && "Redistributions in binary form" in text && "AS IS" in text)
  }

  /** Rilievo 9 · Rifiutato il microfono, la riga passa a «Gestisci» e lo resta anche dopo una rotazione. */
  @Test fun askedPermissionSurvivesRotation() {
    val registry = object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
        dispatchResult(requestCode, mapOf(Manifest.permission.RECORD_AUDIO to false))
      }
    }
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
    val restoration = StateRestorationTester(rule)
    restoration.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
          RuntimePermissionRow("Microfono", "Per dettare", listOf(Manifest.permission.RECORD_AUDIO))
        }
      }
    }
    rule.onNodeWithText("Consenti").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Gestisci").assertIsDisplayed()
    restoration.emulateSavedInstanceStateRestore()
    rule.onNodeWithText("Gestisci").assertIsDisplayed()
  }
}
