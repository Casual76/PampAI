package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Il foglio dei modelli senza chiavi: dice di controllarle, e c'e' il tasto per farlo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class PickerKeysTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun openSheet(onOpenKeys: (() -> Unit)?) {
    val selection = mockk<ModelSelection>(relaxed = true)
    every { selection.state } returns MutableStateFlow(ModelPickerState())
    every { selection.activeAttempt } returns MutableStateFlow(null)
    every { selection.imageChoiceNeeded } returns MutableStateFlow(false)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) { ExactModelControl(selection, 1L, onOpenKeys = onOpenKeys, settings = AiSettings()) }
      }
    }
    rule.onNodeWithContentDescription("Modello: Configura un modello").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Controlla le chiavi", substring = true).assertIsDisplayed()
  }

  @Test
  fun emptySheetOpensTheKeys() {
    var opened = 0
    openSheet { opened++ }
    rule.onNodeWithText("Apri le chiavi").assertHeightIsAtLeast(48.dp).performClick()
    rule.waitForIdle()
    assertEquals(1, opened)
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertDoesNotExist()
  }

  /** Dove le chiavi non si possono aprire il foglio resta com'era. */
  @Test
  fun withoutADestinationThereIsNoButton() {
    openSheet(null)
    rule.onNodeWithText("Apri le chiavi").assertDoesNotExist()
  }
}
