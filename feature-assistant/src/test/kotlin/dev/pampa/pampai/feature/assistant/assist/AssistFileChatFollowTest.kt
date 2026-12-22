package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.feature.assistant.chat.AriaChatStrings
import dev.pampa.pampai.feature.assistant.chat.CHAT_JUMP_LABEL
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La chat dei file scorre come la chat principale: si apre in fondo, segue la risposta che arriva e smette quando la persona
 * risale.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AssistFileChatFollowTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private var state by mutableStateOf(chat())

  private fun chat(turns: Int = 12) = AssistFileChatUi(
    chatId = "chat-lunga-di-prova", app = "dev.pampa.prova", appLabel = "App di prova", fileName = "relazione-di-prova.pdf",
    turns = (1..turns).map {
      AssistFileChatTurnUi(seq = it, fromApp = it == 1, question = "Domanda di prova $it", answer = "Risposta di prova $it.", outcome = "done", atMillis = it * 1_000L)
    },
  )

  private fun show() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        AssistFileChatScreen(state = state, onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {})
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun opensAtTheLastAnswer() {
    show()
    rule.onNodeWithText("Risposta di prova 12.").assertIsDisplayed()
  }

  @Test
  fun arrivingAnswerIsOnScreen() {
    show()
    rule.runOnIdle { state = state.copy(busy = true, streaming = "Sto leggendo il documento di prova.") }
    rule.waitForIdle()
    rule.onNodeWithTag(ASSIST_CHAT_STREAMING_TAG).assertIsDisplayed()
  }

  private fun answerWith(lines: Int) = (1..lines).joinToString("\n\n") { "Paragrafo di prova numero $it, lungo quanto basta per una riga." }

  /** La risposta cresce oltre lo schermo e la pagina la segue; chi risale resta dov'e', con la pillola per tornare giu'. */
  @Test
  fun followsUntilThePersonScrollsUp() {
    show()
    rule.runOnIdle { state = state.copy(busy = true, asking = "Domanda nuova", streaming = answerWith(3)) }
    rule.waitForIdle()
    rule.runOnIdle { state = state.copy(streaming = answerWith(30)) }
    rule.waitForIdle()
    rule.onNodeWithText("Paragrafo di prova numero 30,", substring = true).assertIsDisplayed()
    rule.onNodeWithContentDescription(JUMP).assertDoesNotExist()

    rule.onNodeWithTag(ASSIST_CHAT_LIST_TAG).performTouchInput { swipeDown(startY = centerY - 200f, endY = centerY + 400f) }
    rule.waitForIdle()
    val before = rule.onNodeWithTag(ASSIST_CHAT_STREAMING_TAG).fetchSemanticsNode().positionInRoot.y
    rule.runOnIdle { state = state.copy(streaming = answerWith(45)) }
    rule.waitForIdle()
    assertEquals("chi e' risalito resta dov'e'", before, rule.onNodeWithTag(ASSIST_CHAT_STREAMING_TAG).fetchSemanticsNode().positionInRoot.y, 2f)

    rule.onNodeWithContentDescription(JUMP).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Paragrafo di prova numero 45,", substring = true).assertIsDisplayed()
    rule.onNodeWithContentDescription(JUMP).assertDoesNotExist()
  }

  /** Mentre Aria risponde il tasto e' «Ferma», e la prossima domanda si puo' gia' scrivere. */
  @Test
  fun stopAndTypeWhileAriaAnswers() {
    var stopped = 0
    val sent = mutableListOf<String>()
    state = state.copy(busy = true, asking = "Domanda nuova", streaming = "Le prime parole")
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        AssistFileChatScreen(state = state, onBack = {}, onSend = { sent += it }, onToolsChange = {}, onDelete = {}, onStop = { stopped++ })
      }
    }
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).performTextInput("La prossima domanda")
    rule.onNode(hasSetTextAction()).assertTextContains("La prossima domanda")
    rule.onNodeWithContentDescription(AriaChatStrings.stop).performClick()
    assertEquals(1, stopped)
    assertTrue("mentre Aria risponde niente parte", sent.isEmpty())
    rule.runOnIdle { state = state.copy(busy = false, asking = null, streaming = null) }
    rule.waitForIdle()
    rule.onNodeWithTag("aria-final-action").performClick()
    assertEquals(listOf("La prossima domanda"), sent)
  }

  /** La riga di stato sta dentro la conversazione, mai sopra le parole che arrivano. */
  @Test
  fun statusNeverCoversTheAnswer() {
    show()
    rule.runOnIdle { state = state.copy(busy = true, asking = "Domanda nuova", streaming = answerWith(30)) }
    rule.waitForIdle()
    val answer = rule.onNodeWithTag(ASSIST_CHAT_STREAMING_TAG).fetchSemanticsNode()
    val field = rule.onNodeWithTag(ASSIST_CHAT_INPUT_TAG).fetchSemanticsNode().boundsInRoot
    assertTrue("l'ultima riga sta sopra il campo", answer.positionInRoot.y + answer.size.height <= field.top + 1f)
    val status = rule.onAllNodesWithTag(ASSIST_CHAT_STATUS_TAG).fetchSemanticsNodes().singleOrNull()
    assertTrue(status == null || status.positionInRoot.y + status.size.height <= answer.positionInRoot.y + 1f)
  }

  /** Una chat non fidata si apre in fondo come le altre: la barra lo dice sempre, e il tocco porta alla spiegazione. */
  @Test
  fun untrustedChatSaysItFromTheBottom() {
    state = state.copy(untrusted = true)
    show()
    rule.onNodeWithText("Risposta di prova 12.").assertIsDisplayed()
    rule.onNodeWithContentDescription("Chat non fidata").assertIsDisplayed().performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Strumenti bloccati").assertIsDisplayed()
  }

  /** Con «Riduci movimento» la pagina non scorre fino in cima: ci si trova. */
  @Test
  fun reducedMotionJumpsToTheExplanation() {
    state = state.copy(untrusted = true)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          AssistFileChatScreen(state = state, onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {})
        }
      }
    }
    rule.waitForIdle()
    rule.mainClock.autoAdvance = false
    rule.onNodeWithContentDescription("Chat non fidata").performClick()
    val top = rule.onNodeWithText("Chat dei file · App di prova")
    val last = rule.onNodeWithText("Risposta di prova 12.")
    var onTheWay = 0
    repeat(120) {
      if (top.isDisplayed()) return@repeat
      rule.mainClock.advanceTimeByFrame()
      if (!last.isDisplayed() && !top.isDisplayed()) onTheWay++
    }
    top.assertIsDisplayed()
    assertTrue("nessun fotogramma a meta' strada: $onTheWay", onTheWay <= 1)
  }

  private companion object {
    const val JUMP = CHAT_JUMP_LABEL
  }
}
