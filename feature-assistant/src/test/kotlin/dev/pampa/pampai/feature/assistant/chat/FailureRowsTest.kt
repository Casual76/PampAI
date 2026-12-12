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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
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

  /**
   * Correzioni dopo il collaudo sul Tab S9, giro 2 · Col testo al 200 % in una riga stretta il conto va a capo invece di
   * perdere il numero (prima `maxLines = 1` lo tagliava: «Riprovo fra 1 min 1…»). «Annulla» resta fermo mentre scende.
   */
  @Test
  fun countdownWrapsAtDoubleTextSize() {
    var left by mutableIntStateOf(74)
    var width by mutableIntStateOf(380)
    val failure = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_SHORT, ProviderId.GROQ, 75)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
          androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale = 2f),
        ) {
          Box(Modifier.width(width.dp)) {
            FailureActionRow(failure, alternative = null, autoRetry = AutoRetryCountdown(11L, left), enabled = true, onUse = {}, onKeys = {}, onCancel = {})
          }
        }
      }
    }
    rule.waitForIdle()
    fun line() = rule.onNodeWithTag(AUTO_RETRY_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val oneLine = line().height
    fun cancel() = rule.onNodeWithContentDescription(AUTO_RETRY_CANCEL, useUnmergedTree = true).getUnclippedBoundsInRoot()
    width = 220
    rule.waitForIdle()
    val at220 = cancel()
    assertTrue("conto a capo su 220 dp", line().height > oneLine * 1.5f)
    assertTrue("conto nel bordo", line().right <= 221.dp)
    assertTrue("Annulla sotto il conto", at220.top >= line().bottom)
    for (seconds in listOf(38, 90, 60, 1, 74)) {
      left = seconds
      rule.waitForIdle()
      assertEquals("Annulla fermo a $seconds s", at220, cancel())
    }
    width = 150
    rule.waitForIdle()
    val narrow = line()
    assertTrue("a capo: alta ${narrow.height} contro ${oneLine} su una riga", narrow.height > oneLine * 1.5f)
    assertTrue("dentro la riga", narrow.right <= 150.dp + 1.dp)
    val at74 = cancel()
    left = 38
    rule.waitForIdle()
    assertEquals("«Annulla» fermo", at74.left, cancel().left)
    assertEquals("«Annulla» fermo", at74.top, cancel().top)
  }
}
