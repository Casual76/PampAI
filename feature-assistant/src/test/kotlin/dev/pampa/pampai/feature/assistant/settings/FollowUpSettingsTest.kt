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
 * F12.pampai.6b3 (§ 3.7, § 9.3.6) · «Suggerimenti dopo la risposta»: con i suggerimenti non ancora disponibili (la R36,
 * `FollowUpPolicy.AVAILABLE` falso) la riga e le parole della ricerca non ci sono; quando lo saranno (la prova lo passa come
 * parametro) la riga c'e' e il tocco la spegne.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FollowUpSettingsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun rowHiddenWhileUnavailable() {
    assertFalse(FollowUpPolicy.AVAILABLE)
    rule.setContent { PampaiTheme(EngineSettings()) { Column { FollowUpsToggle(checked = true, onCheckedChange = {}) } } }
    rule.onNodeWithText(FOLLOW_UPS_TITLE).assertDoesNotExist()
    val items = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsItems.kt").readText()
    val actions = items.substringAfter("SettingsPage.ACTIONS ->").substringBefore("SettingsPage.PERMISSIONS")
    assertTrue("la riga sta nella pagina «Cosa può fare Aria», dopo i comandi rapidi", "Comandi rapidi" in actions &&
      actions.indexOf("FollowUpsToggle(") > actions.indexOf("Comandi rapidi"))
  }

  @Test
  fun rowShownWhenAvailable() {
    val changes = mutableListOf<Boolean>()
    rule.setContent {
      PampaiTheme(EngineSettings()) { Column { FollowUpsToggle(checked = true, onCheckedChange = { changes += it }, available = true) } }
    }
    rule.onNodeWithText(FOLLOW_UPS_TITLE).assertExists()
    rule.onNodeWithText(FOLLOW_UPS_DETAIL, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(FOLLOW_UPS_TITLE).performClick()
    rule.waitForIdle()
    assertEquals(listOf(false), changes)
  }

  @Test
  fun searchWordsOnlyWhenAvailable() {
    val off = settingsLinks(null, null, hasMemories = false, hasReminders = false, hasAssistApps = false)
    assertFalse("suggerimenti" in off.getValue("azioni").keywords)
    assertTrue(searchSettings(off.values, "suggerimenti").none { it.section == "azioni" })
    val on = settingsLinks(null, null, hasMemories = false, hasReminders = false, hasAssistApps = false, followUpsAvailable = true)
    assertTrue(searchSettings(on.values, "suggerimenti").any { it.section == "azioni" })
  }
}
