package dev.pampa.pampai.feature.assistant.settings

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F6b1, giro 2, punto 9 (N-6, cattura 83) · Nella riga Microfono di «Voce e assistente» «Consenti» era il testo grigio della
 * riga e non sembrava un'azione. E' l'azione: il colore d'accento del tema e il peso dei comandi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class PermissionActionTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun allowLooksLikeAnAction() {
    var accent = Color.Unspecified
    var grey = Color.Unspecified
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        accent = MaterialTheme.colorScheme.primary
        grey = MaterialTheme.colorScheme.onSurfaceVariant
        RuntimePermissionRow("Microfono", "Per fare domande a voce.", listOf(Manifest.permission.RECORD_AUDIO))
      }
    }
    val node = rule.onNodeWithText(ALLOW_ACTION, useUnmergedTree = true).fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
    val style = layouts.first().layoutInput.style
    assertNotEquals("l'accento si distingue dal grigio delle indicazioni", grey, accent)
    assertEquals("«Consenti» ha il colore d'accento, non il grigio", accent, style.color)
    assertEquals(FontWeight.SemiBold, style.fontWeight)
    // La riga resta un nodo solo con il tocco: «Consenti» si legge con lei.
    rule.onNodeWithText(ALLOW_ACTION).fetchSemanticsNode().config[SemanticsActions.OnClick]
  }
}
