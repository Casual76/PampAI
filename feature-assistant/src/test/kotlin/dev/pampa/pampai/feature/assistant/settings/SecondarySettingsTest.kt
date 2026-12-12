package dev.pampa.pampai.feature.assistant.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.pampa.pampai.core.assistant.bridge.ConnectedApp
import dev.pampa.pampai.core.assistant.settings.SttMode
import dev.pampa.pampai.core.assistant.settings.TypingHaptics
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class SecondarySettingsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun restoreAutomaticTypingHaptics() {
    val choices = mutableListOf<TypingHaptics>()
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          var current by remember { mutableStateOf(TypingHaptics.On) }
          FluidListGroup { TypingHapticsRow(current) { choices += it; current = it } }
        }
      }
    }
    rule.onNodeWithText("Segui il telefono").performClick()
    rule.onNodeWithText(TYPING_HAPTICS_TITLE).assertIsOff()
    assertEquals(listOf(TypingHaptics.Auto), choices)
    rule.onNodeWithText("Segui il telefono").assertDoesNotExist()
  }

  @Test fun voiceChoiceClosesAndShowsNewValue() {
    val choices = mutableListOf<SttMode>()
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        var current by remember { mutableStateOf(SttMode.DUAL) }
        FluidListGroup { DictationPreference(current) { choices += it; current = it } }
      }
    }
    rule.onNodeWithText("Dettatura").performClick()
    rule.onNodeWithText(SttMode.SYSTEM.label()).assertIsDisplayed().performClick()
    assertEquals(listOf(SttMode.SYSTEM), choices)
    rule.onNodeWithText(SttMode.WHISPER.label()).assertDoesNotExist()
    rule.onNodeWithText("Dettatura").performClick()
    rule.onNodeWithText(SttMode.WHISPER.label()).assertIsDisplayed()
    rule.onNodeWithText(SttMode.SYSTEM.label()).assertIsSelected()
  }

  @Test fun trustedToggleUsesOriginalToolId() {
    val changes = mutableListOf<Pair<String, Boolean>>()
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        var trusted by remember { mutableStateOf(emptySet<String>()) }
        Column {
          TrustedActionRows(listOf("evento_crea" to "Crea un evento"), trusted) { name, enabled ->
            changes += name to enabled
            trusted = if (enabled) trusted + name else trusted - name
          }
        }
      }
    }
    val label = trustedLabel("evento_crea")
    rule.onNodeWithText(label).assertIsOff().performClick()
    rule.onNodeWithText(label).performClick()
    assertEquals(listOf("evento_crea" to true, "evento_crea" to false), changes)
  }

  @Test fun connectedAppsExplainWhatToDo() {
    val app = ConnectedApp("local.demo", "Esempio", "demo", "1.2", RemoteAvailability.INSTALLED_OK, 1, null)
    assertTrue(connectedAppDetail(app).contains("1 strumento"))
    assertTrue(connectedAppDetail(app.copy(availability = RemoteAvailability.NEEDS_UPDATE)).contains("Pampa Store"))
    assertTrue(connectedAppDetail(app.copy(availability = RemoteAvailability.NO_PERMISSION)).contains("firma"))
    assertTrue(connectedAppDetail(app.copy(availability = RemoteAvailability.NOT_READY)).contains("Apri"))
  }
}
