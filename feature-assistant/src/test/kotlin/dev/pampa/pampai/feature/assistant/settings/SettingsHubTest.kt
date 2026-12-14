package dev.pampa.pampai.feature.assistant.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.backFromSettings
import dev.pampa.pampai.feature.assistant.openSettingsSection
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsHubTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private var opened = ""
  private fun show() {
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SettingsPageContent(SettingsPage.HUB, onBack = {}, onOpenSection = { opened = it },
          onOpenPersonality = { opened = "personalita" }, onOpenSources = { opened = "fonti" }, onOpenUsage = { opened = "consumi" },
          onOpenMemoryPage = { opened = "memoria" }, onOpenReminders = { opened = "promemoria" },
          onOpenAssistApps = { opened = "consensi" },
          currentModel = "Qwen 3.8 27B · Groq",
          currentBrand = dev.pampa.pampai.feature.assistant.theme.AriaBrand.Qwen,
          state = AssistantSettingsUiState(settings = AiSettings(enabled = true),
            keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L), ProviderId.GROQ to KeyState(true, 2L))))
      }
    }
    rule.waitForIdle()
  }

  @Test fun modelsInOneTap() {
    show()
    System.getenv("SCREENSHOT_DIR")?.let { rule.onRoot().captureRoboImage(File(it, "impostazioni.png").absolutePath) }
    rule.onNodeWithText("Qwen 3.8 27B · Groq").assertIsDisplayed()
    rule.onNodeWithText("Modelli").assertIsDisplayed().performClick()
    assertEquals("modelli", opened)
  }

  @Test fun findsVoiceByVibration() {
    show()
    rule.onNode(hasSetTextAction()).performTextInput("vibrazione")
    System.getenv("SCREENSHOT_DIR")?.let { rule.onRoot().captureRoboImage(File(it, "cerca-voce.png").absolutePath) }
    rule.onNodeWithText("Modelli").assertDoesNotExist()
    rule.onNodeWithText("Voce e assistente").assertIsDisplayed().performClick()
    assertEquals("voce", opened)
  }

  @Test fun findHiddenDestinationsDirectly() {
    show()
    val field = rule.onNode(hasSetTextAction())
    for ((query, title, route) in listOf(
      Triple("API", "Chiavi e privacy", "chiavi"),
      Triple("fidate", "Azioni fidate", "fidate"),
      Triple("permessi microfono", "Voce e assistente", "voce"),
      Triple("non disturbare", "Permessi", "permessi"),
      Triple("cambiare il modello", "Modelli", "modelli"),
      Triple("Luminosità", "Permessi", "permessi"),
      Triple("priorita", "Ordine dei servizi", "servizi"),
      Triple("predefiniti", "Modelli predefiniti", "predefiniti"),
      Triple("accesso", "Permessi", "permessi"),
      Triple("costi", "Consumi", "consumi"),
      Triple("promemoria", "Promemoria", "promemoria"),
    )) {
      field.performTextReplacement(query)
      rule.onNodeWithText(title).assertIsDisplayed().performClick()
      assertEquals(route, opened)
    }
    field.performTextReplacement("zzinesistente")
    rule.onNodeWithText("Nessuna impostazione trovata").assertIsDisplayed()
    field.performTextClearance()
    rule.onNodeWithText("Modelli").assertIsDisplayed()
  }

  @Test fun backReturnsToLastSettingsLevel() {
    lateinit var nav: NavHostController
    rule.setContent {
      nav = rememberNavController()
      NavHost(nav, startDestination = Routes.Home) {
        composable(Routes.Home) {}
        composable(Routes.SettingsWithSection, arguments = listOf(navArgument("section") {
          type = NavType.StringType
          nullable = true
          defaultValue = null
        })) {}
      }
    }
    rule.runOnIdle {
      nav.openSettingsSection("modelli")
      nav.openSettingsSection("predefiniti")
      assertEquals("predefiniti", nav.currentBackStackEntry?.arguments?.getString("section"))
      nav.backFromSettings()
      assertEquals("modelli", nav.currentBackStackEntry?.arguments?.getString("section"))
      nav.backFromSettings()
      assertNull(nav.currentBackStackEntry?.arguments?.getString("section"))
      nav.backFromSettings()
      assertEquals(Routes.Home, nav.currentDestination?.route)
    }
  }

  /** F12.pampai.20a · «Aria e tu» con «La personalità di Aria»; «Il tuo profilo» non c'e' piu'. */
  @Test fun ariaAndYouListsPersonality() {
    show()
    rule.onNodeWithText(ARIA_AND_YOU, ignoreCase = true).performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("Il tuo profilo").assertDoesNotExist()
    rule.onNodeWithText(PERSONALITY_TITLE).performScrollTo().assertIsDisplayed().performClick()
    assertEquals("personalita", opened)
    // «Fonti e apprendimento» sta in «App e dispositivo», piu' giu' nella lista pigra: ci si scorre.
    rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(SOURCES_TITLE))
    rule.onNodeWithText(SOURCES_TITLE).assertIsDisplayed().performClick()
    assertEquals("fonti", opened)
  }

  @Test fun searchFindsPersonalityAndSources() {
    show()
    val field = rule.onNode(hasSetTextAction())
    field.performTextReplacement("carattere")
    rule.onNodeWithText(PERSONALITY_TITLE).assertIsDisplayed().performClick()
    assertEquals("personalita", opened)
    field.performTextReplacement("esclusioni")
    rule.onNodeWithText(SOURCES_TITLE).assertIsDisplayed().performClick()
    assertEquals("fonti", opened)
  }
}
