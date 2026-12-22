package dev.pampa.pampai.feature.assistant.session

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.map.FluidMapTags
import dev.antigravity.fluidengine.map.FluidSketchMapEngine
import dev.antigravity.fluidengine.map.LocalFluidMapEngine
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import dev.pampa.pampai.feature.assistant.chat.ANSWER_SOURCES_PILL_TAG
import dev.pampa.pampai.feature.assistant.chat.ANSWER_SOURCE_APP_TAG
import dev.pampa.pampai.feature.assistant.chat.AnswerMapCompactHeight
import dev.pampa.pampai.feature.assistant.chat.AnswerSourceTexts
import dev.pampa.pampai.feature.assistant.chat.AnswerSourcesFixture
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.FakeSourceOpener
import dev.pampa.pampai.feature.assistant.chat.LocalAnswerSourceOpener
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.7a (area 1) · Nel pop-up i passi di una risposta finita sono quelli della chat (`FluidAssistantReasoning` con
 * l'icona vera dell'app): niente router, modelli, millisecondi o argomenti. Sotto la risposta lo stesso blocco della chat in
 * forma compatta (cartolina piu' bassa, app, «Fonti · N»); da bloccato solo le pagine web.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class SessionCardStepsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val asked = CopyOnWriteArrayList<String>()

  private val trace = PampaiToolTrace(
    "meteo_leggi", """{"citta":"Firenze"}""", 1_234L, ok = true, chars = 40, preview = "Pioggia di prova", app = "Meteo di prova",
    outcome = ToolOutcome.COMPLETED,
  )

  private fun run(tools: List<PampaiToolTrace>): Run =
    AnswerSourcesFixture.run(21, AnswerSourcesFixture.all, tools, routerModel = "router-finto", chatModel = "chat-finto")

  private fun show(locked: Boolean = false, tools: List<PampaiToolTrace> = listOf(trace)) {
    val answer = ChatVmFixture.answer(21, 20, "Domani a Firenze piove (risposta di prova).")
    val exchange = Exchange("m20", "Che tempo fa domani?", assistant = answer, run = run(tools))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          CompositionLocalProvider(
            LocalFluidMapEngine provides FluidSketchMapEngine(),
            LocalAnswerSourceOpener provides FakeSourceOpener(),
          ) {
            SessionCard(
              exchange = exchange, live = null, pending = null, orb = false, maxHeight = 1_200.dp,
              backdrop = rememberGlassBackdrop(), onResolve = { _, _ -> }, onChip = {}, onExpand = {},
              appPackage = { label -> asked += label; "dev.pampa.fluidweather".takeIf { label == "Meteo di prova" } },
              locked = locked,
            )
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun reading(): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: SemanticsNode) {
      node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
      node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
      node.children.forEach(::walk)
    }
    walk(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
    return out
  }

  @Test
  fun popupStepsHaveNoTechnicalDetails() {
    show()
    rule.onNodeWithTag(SESSION_STEPS_TAG, useUnmergedTree = true).assertExists()
    assertTrue("l'icona dall'app collegata: $asked", "Meteo di prova" in asked)
    val read = reading()
    val technical = listOf("router-finto", "chat-finto", "1234", "1.234", "citta", "Pioggia di prova", "meteo_leggi")
    assertFalse("niente dettagli tecnici: $read", read.any { line -> technical.any { it in line } })
    assertFalse("niente millisecondi: $read", read.any { Regex("""\d+\s?ms\b""").containsMatchIn(it) })
  }

  @Test
  fun popupHidesARefusedAttempt() {
    show(tools = listOf(PampaiToolTrace("timer_crea", "{}", 1, ok = false, chars = 10, preview = "", outcome = ToolOutcome.ERROR, started = false)))
    rule.onNodeWithTag(SESSION_STEPS_TAG, useUnmergedTree = true).assertDoesNotExist()
    assertTrue(reading().toString(), reading().none { "timer" in it })
  }

  @Test
  fun popupShowsCompactEvidence() {
    show()
    val postcard = rule.onNodeWithTag(FluidMapTags.Postcard, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertEquals(with(rule.density) { AnswerMapCompactHeight.toPx() }, postcard.height, 1f)
    assertEquals(2, rule.onAllNodes(hasTestTag(ANSWER_SOURCE_APP_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
    rule.onNodeWithText(AnswerSourceTexts.pill(4), useUnmergedTree = true).assertExists()
  }

  @Test
  fun lockedPopupShowsOnlyWebSources() {
    show(locked = true)
    rule.onNodeWithTag(FluidMapTags.Postcard, useUnmergedTree = true).assertDoesNotExist()
    assertEquals(0, rule.onAllNodes(hasTestTag(ANSWER_SOURCE_APP_TAG), useUnmergedTree = true).fetchSemanticsNodes().size)
    rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(AnswerSourceTexts.pill(2), useUnmergedTree = true).assertExists()
  }

  /** Il codice: `RunSteps` resta solo per il foglio «Dettagli»; nessuna stellina generica in chat o nel pop-up. */
  @Test
  fun popupSourceUsesChatSteps() {
    val card = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionCard.kt").readText()
    assertFalse(card.contains("RunSteps("))
    assertTrue(card.contains("ChatSteps.fromRun("))
    val chat = listOf("chat/ChatMessages.kt", "chat/ToolResultCards.kt", "chat/AnswerSourcesRow.kt", "session/SessionCard.kt")
      .map { File("src/main/kotlin/dev/pampa/pampai/feature/assistant/$it").readText() }
    assertTrue("niente AutoAwesome", chat.none { "AutoAwesome" in it })
  }
}
