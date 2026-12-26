package dev.pampa.pampai.feature.assistant.history

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2.0.2 (E-392) · Il campo a una riga dell'engine 4.0.1 chiude l'app se gli resta meno della sua altezza minima. Nel cassetto può
 * succedere: telefono girato, tastiera aperta e testo al 200 %, o una finestra divisa molto bassa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi")
class AriaDrawerLowTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun theSearchSurvivesAnyHeight() {
    var tall by mutableIntStateOf(340)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
          Box(Modifier.fillMaxWidth().height(tall.dp)) {
            DrawerWorkspace(query = "riunione", onQuery = {}, onNewChat = {}, onSettings = {}, onPersonality = {}) {}
          }
        }
      }
    }
    for (height in 340 downTo 40 step 10) {
      tall = height
      rule.waitForIdle()
      rule.onNodeWithTag(DrawerTags.Search).assertExists("a $height dp")
    }
  }
}
