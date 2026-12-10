package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Correzioni dopo il collaudo sul Tab S9 (riga 4) · «Annulla» accanto al conto del riprovo da solo resta fermo mentre il
 * conto scende: prima, passando da «1 min 14 s» a «38 s», saltava di 35 dp a sinistra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FailureRowsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun cancelStaysPutWhileCountdownFalls() {
    var left by mutableIntStateOf(74)
    val failure = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_SHORT, ProviderId.GROQ, 75)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Box(Modifier.width(380.dp)) {
          FailureActionRow(failure, alternative = null, autoRetry = AutoRetryCountdown(11L, left), enabled = true, onUse = {}, onKeys = {}, onCancel = {})
        }
      }
    }
    rule.waitForIdle()
    fun cancelX() = rule.onNodeWithContentDescription(AUTO_RETRY_CANCEL, useUnmergedTree = true).getUnclippedBoundsInRoot().left
    val at74 = cancelX()
    left = 38
    rule.waitForIdle()
    assertEquals("«Annulla» fermo fra 74 s e 38 s", at74, cancelX())
    left = 90
    rule.waitForIdle()
    assertEquals("e anche a 90 s, la frase piu' lunga", at74, cancelX())
    left = 1
    rule.waitForIdle()
    assertEquals("e a 1 s", at74, cancelX())
  }
}
