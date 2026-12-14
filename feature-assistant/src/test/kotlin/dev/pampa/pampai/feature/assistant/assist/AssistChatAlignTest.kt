package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleDefaults
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHapticTrace
import dev.antigravity.fluidengine.ui.haptics.ProvideFluidHapticTrace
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
 * F12.pampai.6b1 (§ 8, § 9.6) · «Dalle app» allineata alla chat: la domanda nella bolla, la risposta in testo semplice senza
 * link attivi, il testo che arriva senza card, la riga di stato nell'overlay, il fondale della chat, l'aptica al passaggio di
 * `busy`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AssistChatAlignTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val answer = "Ecco il riassunto: [il sito](https://esempio.invalid/pagina) e anche www.esempio.invalid/altro per i dettagli."

  private fun ui(busy: Boolean = false, streaming: String? = null, outcome: String = "done", queued: Boolean = false) = AssistFileChatUi(
    chatId = "chat-prova", app = "dev.pampa.prova", appLabel = "App di prova", fileName = "Chat di prova",
    turns = listOf(AssistFileChatTurnUi(seq = 1, fromApp = true, question = "Riassumi la pagina finta", answer = answer, outcome = outcome, atMillis = 1L)),
    streaming = streaming, busy = busy, queued = queued, isText = true,
  )

  private fun show(state: () -> AssistFileChatUi, trace: FluidHapticTrace? = null) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        ProvideFluidHapticTrace(trace) {
          AssistFileChatScreen(state = state(), onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {})
        }
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun assistAnswerHasNoLinks() {
    show({ ui() })
    assertEquals("la domanda e' la bolla della chat", 1, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(FluidBubbleDefaults.SurfaceTestTag)).fetchSemanticsNodes().size)
    val nodes = rule.onAllNodes(hasText("Ecco il riassunto", substring = true)).fetchSemanticsNodes()
    assertTrue(nodes.isNotEmpty())
    nodes.forEach { node ->
      node.config[SemanticsProperties.Text].forEach { text ->
        assertTrue("nessun LinkAnnotation: ${text.getLinkAnnotations(0, text.length)}", text.getLinkAnnotations(0, text.length).isEmpty())
      }
    }
    rule.onNodeWithText("Da App di prova").assertExists()
  }

  /** F12.pampai.6b3 (§ 9.6.1) · In «Dalle app» la domanda non interpreta Markdown ne' crea LinkAnnotation. */
  @Test
  fun assistQuestionHasNoMdOrLinks() {
    val raw = "Leggi **grassetto**, *corsivo*, `codice`, [sito](https://esempio.invalid/a) e https://esempio.invalid/b"
    val state = AssistFileChatUi(
      chatId = "chat-md", app = "dev.pampa.prova", appLabel = "App di prova", fileName = "Chat md",
      turns = listOf(AssistFileChatTurnUi(seq = 1, fromApp = true, question = raw, answer = "Fatto.", outcome = "done", atMillis = 1L)),
      streaming = null, busy = false, queued = false, isText = true,
    )
    show({ state })
    assertEquals(1, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(FluidBubbleDefaults.SurfaceTestTag)).fetchSemanticsNodes().size)
    val qNodes = rule.onAllNodes(hasText("**grassetto**", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue("il Markdown resta testo puro in Dalle app", qNodes.isNotEmpty())
    qNodes.forEach { node ->
      node.config[SemanticsProperties.Text].forEach { text ->
        assertTrue("nessun LinkAnnotation nella domanda: ${text.getLinkAnnotations(0, text.length)}", text.getLinkAnnotations(0, text.length).isEmpty())
      }
    }
  }

  @Test
  fun streamingGrowsWithoutCard() {
    var state by mutableStateOf(ui(busy = true, streaming = "Sto scrivendo"))
    show({ state })
    rule.onNodeWithTag(ASSIST_CHAT_STREAMING_TAG).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_STATUS_TAG).assertExists()
    assertTrue("niente card «In PampAI» per il testo che arriva", rule.onAllNodes(hasText("In PampAI")).fetchSemanticsNodes().isEmpty())
    state = ui(busy = true, streaming = "Sto scrivendo la risposta intera", queued = false)
    rule.waitForIdle()
    rule.onNodeWithText("Sto scrivendo la risposta intera").assertExists()
    state = ui(busy = true, queued = true)
    rule.waitForIdle()
    rule.onNodeWithTag(ASSIST_CHAT_QUEUED_TAG).assertExists()
  }

  @Test
  fun backgroundIsTheChatCanvas() {
    show({ ui() })
    rule.onNodeWithTag(ASSIST_CHAT_CANVAS_TAG, useUnmergedTree = true).assertExists()
    val route = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatRoute.kt").readText()
    assertTrue("LocalFluidCanvasBackdrop provides canvas" in route && ".chatWash()" in route)
    assertFalse("niente piu' l'ambiente suo", "FluidAmbient(tone = FluidHeroTone.Primary)" in route.substringAfter("internal fun AssistFileChatScreen"))
  }

  /** Giro 1 (Opus 4) · Con la pagina dietro (chi l'ha aperta e' tornato nella sua app) la fine della domanda non vibra. */
  @Test
  fun noHapticsWithThePageBehind() {
    val trace = FluidHapticTrace()
    val owner = object : androidx.lifecycle.LifecycleOwner {
      val registry = androidx.lifecycle.LifecycleRegistry.createUnsafe(this).also { it.currentState = androidx.lifecycle.Lifecycle.State.CREATED }
      override val lifecycle: androidx.lifecycle.Lifecycle get() = registry
    }
    var state by mutableStateOf(ui(busy = true))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner) {
          ProvideFluidHapticTrace(trace) {
            AssistFileChatScreen(state = state, onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {})
          }
        }
      }
    }
    rule.waitForIdle()
    state = ui(busy = false)
    rule.waitForIdle()
    assertTrue("${trace.entries}", trace.entries.isEmpty())
  }

  @Test
  fun hapticsOnBusyEndNeverOnMount() {
    val trace = FluidHapticTrace()
    var state by mutableStateOf(ui(busy = false))
    show({ state }, trace)
    assertTrue("al montaggio niente", trace.entries.isEmpty())
    listOf("done" to FluidHapticEvent.ReplyReady, "cancelled" to FluidHapticEvent.Stop, "timeout" to FluidHapticEvent.Error).forEach { (outcome, event) ->
      trace.clear()
      state = ui(busy = true)
      rule.waitForIdle()
      state = ui(busy = false, outcome = outcome)
      rule.waitForIdle()
      assertEquals(outcome, listOf(event), trace.entries.mapNotNull { it.event })
    }
  }
}
