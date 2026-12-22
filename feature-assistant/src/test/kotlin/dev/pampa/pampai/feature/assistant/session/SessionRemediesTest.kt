package dev.pampa.pampai.feature.assistant.session

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.feature.assistant.chat.AssistantTexts
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sotto un errore del pop-up ci sono gli stessi rimedi della chat; una risposta fermata dice «Fermata». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SessionRemediesTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun failed(kind: FailureKind) =
    Exchange("m1", "Domanda di prova", assistant = ChatVmFixture.answer(2, 1, status = MessageStatus.FAILED, failureKind = kind), run = null)

  private var retries = 0
  private var keys = 0

  private fun show(exchange: Exchange, live: AssistantState? = null) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          SessionCard(
            exchange = exchange, live = live, pending = null, orb = false, maxHeight = 700.dp, backdrop = rememberGlassBackdrop(),
            onResolve = { _, _ -> }, onChip = {}, onExpand = {}, remedies = SessionRemedies({ retries++ }, { keys++ }),
          )
        }
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun networkErrorOffersRetry() {
    show(failed(FailureKind.NETWORK))
    rule.onNodeWithText("Riprova").assertExists()
    rule.onNodeWithText("Apri le chiavi").assertDoesNotExist()
  }

  @Test
  fun missingKeyOffersTheKeysPage() {
    show(failed(FailureKind.NO_KEYS))
    rule.onNodeWithText("Apri le chiavi").assertExists()
    rule.onNodeWithText("Riprova").assertDoesNotExist()
  }

  @Test
  fun stoppedAnswerSaysFermata() {
    show(Exchange("m1", "Domanda di prova", assistant = ChatVmFixture.answer(2, 1, status = MessageStatus.CANCELLED), run = null))
    rule.onNodeWithText("Fermata").assertExists()
  }

  @Test
  fun buttonsDoWhatTheySay() {
    val limit = AssistantState.Failed("Domanda di prova", FailureKind.RATE_LIMITED, null, 3_600, null, ProviderId.GROQ)
    show(Exchange("m1", "Domanda di prova"), limit)
    rule.onNodeWithText("Riprova").assertHeightIsAtLeast(48.dp).performClick()
    rule.onNodeWithText("Apri le chiavi").assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(1 to 1, retries to keys)
  }

  /** Una chiave rifiutata: riprovare da soli non serve. */
  @Test
  fun refusedKeyOffersOnlyTheKeysPage() {
    show(failed(FailureKind.UNAUTHORIZED))
    rule.onNodeWithText("Apri le chiavi").assertExists()
    rule.onNodeWithText("Riprova").assertDoesNotExist()
  }

  /** L'errore si legge una volta sola, anche quando la risposta fallita e' gia' salvata. */
  @Test
  fun errorIsWrittenOnce() {
    show(failed(FailureKind.NETWORK), AssistantState.Failed("Domanda di prova", FailureKind.NETWORK, null, null, null))
    val text = AssistantTexts.failure(FailureKind.NETWORK)
    assertEquals(1, rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  /** Mentre Aria riprova i tasti non ci sono: un secondo tocco non serve. */
  @Test
  fun noButtonsWhileAriaWorks() {
    show(failed(FailureKind.NETWORK), AssistantState.Working("Domanda di prova", 1, 3, "thinking", 0, ProviderId.GROQ))
    rule.onNodeWithTag(SESSION_REMEDIES_TAG).assertDoesNotExist()
  }

  /** Un ascolto non riuscito non ha una domanda da ripetere. */
  @Test
  fun failedListeningIsNotRetried() {
    val voice = AssistantState.Failed(null, FailureKind.NETWORK, null, null, null)
    assertFalse(retriesFromPopup(AriaFailures.classify(voice), Exchange("m1", ""), voice))
  }

  /** Una risposta fermata a meta' tiene il suo testo, e sotto dice che e' stata fermata. */
  @Test
  fun stoppedAnswerKeepsItsText() {
    show(Exchange("m1", "Domanda di prova", assistant = ChatVmFixture.answer(2, 1, text = "Le prime parole", status = MessageStatus.CANCELLED), run = null))
    rule.onNodeWithText("Le prime parole").assertExists()
    rule.onNodeWithText("Fermata").assertExists()
    rule.onNodeWithTag(SESSION_REMEDIES_TAG).assertDoesNotExist()
  }
}
