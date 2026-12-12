package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F6b1, giro 2, punto 6 (cattura 141) · TalkBack annunciava il comando del modello «Modello: Qwen 3.8 27B, Qwen 3.8 27B»:
 * il nome scritto dentro il comando si univa alla sua descrizione. Deve dirlo una volta sola, nella barra e fuori.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ModelControlTalkBackTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun modelControlSaysTheNameOnce() {
    val label = "Qwen 3.8 27B"
    var taps = 0
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column {
          AssistantModelControl(label, onClick = { taps++ }, compact = true, identity = ExactModel(ProviderId.GROQ, "qwen/qwen3.8-27b"))
          AssistantModelControl(label, onClick = { taps++ })
        }
      }
    }
    val controls = rule.onAllNodes(hasContentDescription("Modello: $label"))
    val nodes = controls.fetchSemanticsNodes()
    assertEquals("la barra e il comando intero", 2, nodes.size)
    nodes.forEach { node ->
      assertEquals(listOf("Modello: $label"), node.config[SemanticsProperties.ContentDescription])
      assertNull("il nome non si legge una seconda volta", node.config.getOrNull(SemanticsProperties.Text))
      assertEquals(Role.Button, node.config[SemanticsProperties.Role])
      assertTrue(node.config.contains(SemanticsActions.OnClick))
    }
    // Il nome resta disegnato.
    assertEquals(2, rule.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().size)
    controls[0].performClick()
    controls[1].performClick()
    assertEquals(2, taps)
  }
}
