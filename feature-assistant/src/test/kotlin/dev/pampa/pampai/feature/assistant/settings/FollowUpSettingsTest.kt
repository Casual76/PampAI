package dev.pampa.pampai.feature.assistant.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b3 (tappa 8, § 3.7, § 9.8.9) · «Suggerimenti dopo la risposta»: sulla R38 (`FollowUpPolicy.AVAILABLE` acceso)
 * la riga e le parole della ricerca ci sono di serie nella pagina «Cosa può fare Aria» dopo «Comandi rapidi», il tocco la
 * spegne, e con `available = false` restano nascoste.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FollowUpSettingsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun rowShownByDefaultAndToggles() {
    assertTrue(FollowUpPolicy.AVAILABLE)
    val changes = mutableListOf<Boolean>()
    rule.setContent {
      PampaiTheme(EngineSettings()) { Column { FollowUpsToggle(checked = true, onCheckedChange = { changes += it }) } }
    }
    rule.onNodeWithText(FOLLOW_UPS_TITLE).assertExists()
    rule.onNodeWithText(FOLLOW_UPS_DETAIL, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(FOLLOW_UPS_TITLE).performClick()
    rule.waitForIdle()
    assertEquals(listOf(false), changes)
    val items = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsItems.kt").readText()
    val actions = items.substringAfter("SettingsPage.ACTIONS ->").substringBefore("SettingsPage.PERMISSIONS")
    assertTrue("la riga sta nella pagina «Cosa può fare Aria», dopo i comandi rapidi", "Comandi rapidi" in actions &&
      actions.indexOf("FollowUpsToggle(") > actions.indexOf("Comandi rapidi"))
  }

  @Test
  fun rowHiddenWhenUnavailable() {
    rule.setContent {
      PampaiTheme(EngineSettings()) { Column { FollowUpsToggle(checked = true, onCheckedChange = {}, available = false) } }
    }
    rule.onNodeWithText(FOLLOW_UPS_TITLE).assertDoesNotExist()
  }

  @Test
  fun searchWordsShownByDefault() {
    val on = settingsLinks(null, null, hasMemories = false, hasReminders = false, hasAssistApps = false)
    assertTrue("suggerimenti" in on.getValue("azioni").keywords)
    assertTrue(searchSettings(on.values, "suggerimenti").any { it.section == "azioni" })
    val off = settingsLinks(null, null, hasMemories = false, hasReminders = false, hasAssistApps = false, followUpsAvailable = false)
    assertFalse("suggerimenti" in off.getValue("azioni").keywords)
    assertTrue(searchSettings(off.values, "suggerimenti").none { it.section == "azioni" })
  }
}
