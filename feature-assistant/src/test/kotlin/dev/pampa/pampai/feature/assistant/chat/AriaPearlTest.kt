package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMarkDefaults
import dev.antigravity.fluidengine.foundation.EngineSettings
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
 * F12.pampai.6a (PA-07) · La Perla di Aria (`FluidAriaMark`) nella chat: grande e animata sulla pagina vuota, piccola e
 * muta (`announce = false`) accanto alla riga di stato della risposta viva, e mai piu' di una animata per pagina.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AriaPearlTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun pearls() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(AriaPearlTags.Spec)).fetchSemanticsNodes()
    .map { it.config[AriaPearlTags.Spec] }

  @Test
  fun emptyPageHasOneLargeAnimatedPearl() {
    rule.setContent { PampaiTheme(EngineSettings()) { LazyColumn { item { EmptyGreeting() } } } }
    rule.waitForIdle()
    rule.onNodeWithTag(AriaPearlTags.Greeting).assertIsDisplayed().assertWidthIsEqualTo(FluidAriaMarkDefaults.Large)
    rule.onNodeWithText("Aria").assertIsDisplayed()
    assertEquals(listOf(AriaPearlSpec(FluidAriaMarkDefaults.Large, animated = true, announce = false)), pearls())
  }

  @Test
  fun statusRowPearlIsSmallAndSilent() {
    val live = AssistantState.Transcribing
    // La Perla di chi lavora si muove sempre: l'orologio delle prove avanza solo a mano, se no non e' mai fermo.
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column {
          // La risposta viva ha la riga di stato con la Perla; una risposta chiusa (nessuna intestazione) non ne ha.
          AnswerHeader(AnswerHeaderState.Status("Aria sta trascrivendo…", live))
          AnswerHeader(AnswerHeaderState.None)
        }
      }
    }
    rule.mainClock.advanceTimeBy(500)
    rule.onNodeWithText("Aria sta trascrivendo…").assertIsDisplayed()
    rule.onNodeWithTag(AriaPearlTags.Status).assertIsDisplayed().assertWidthIsEqualTo(FluidAriaMarkDefaults.Small)
    assertEquals(listOf(AriaPearlSpec(FluidAriaMarkDefaults.Small, animated = true, announce = false)), pearls())
    // Muta: TalkBack sente solo la riga di stato, non la Perla una seconda volta.
    val described = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes()
      .flatMap { it.config[SemanticsProperties.ContentDescription] }
    assertFalse("nessun annuncio della Perla: $described", described.any { it.startsWith("Aria") })
  }

  @Test
  fun atMostOneAnimatedPearlPerPage() {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column {
          AnswerHeader(AnswerHeaderState.Status("Ancora un attimo…", AssistantState.Idle))
          AnswerHeader(AnswerHeaderState.Status("Sto pensando…", AssistantState.Transcribing))
        }
      }
    }
    rule.mainClock.advanceTimeBy(500)
    // A riposo la Perla dell'intestazione e' ferma: animata solo quella della risposta che lavora.
    assertEquals(1, pearls().count { it.animated })
    // Nella chat la Perla sta solo nel saluto vuoto e nella riga di stato: mai nei messaggi chiusi ne' nel campo.
    val sources = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat").listFiles().orEmpty()
      .filter { it.extension == "kt" }.associate { it.name to it.readText() }
    val users = sources.filter { (name, text) -> name != "AriaMark.kt" && ("FluidAriaMark(" in text || "AriaGreetingMark(" in text || "AriaStatusMark(" in text) }
    assertEquals(setOf("ChatMessages.kt", "AnswerHeader.kt"), users.keys)
    assertTrue(sources.getValue("ChatMessages.kt").contains("mark = { AriaGreetingMark() }"))
  }
}
