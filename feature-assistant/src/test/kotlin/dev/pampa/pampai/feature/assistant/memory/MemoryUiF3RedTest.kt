package dev.pampa.pampai.feature.assistant.memory

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.profile.ProfileScreen
import dev.pampa.pampai.feature.assistant.profile.ProfileState
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class MemoryUiF3RedTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun routesHasReminders() {
    assertTrue(
      "Routes deve avere la rotta separata Reminders",
      Routes::class.java.declaredFields.any { it.name == "Reminders" },
    )
  }

  @Test
  fun profileSplitsMemoryAndReminders() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        ProfileScreen(
          state = ProfileState(loading = false),
          onBack = {},
          onOpen = {},
          onMemory = {},
          onDetail = {},
        )
      }
    }
    rule.onNodeWithText("Cosa ricordo di te").assertIsDisplayed()
    rule.onNodeWithText("Promemoria").assertIsDisplayed()
  }
}
