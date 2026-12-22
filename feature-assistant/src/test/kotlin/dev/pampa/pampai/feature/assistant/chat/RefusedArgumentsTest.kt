package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.badArguments
import dev.pampa.pampai.core.assistant.tools.notPossible
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * «Riscrivila cosi': 2026-12-23 18:30» e' per il modello. Dal registro vero alla chat e al pop-up: un tentativo rifiutato prima di fare
 * qualunque cosa non diventa una scheda, ne' per gli occhi ne' per TalkBack; un errore vero e un'azione fatta si'. Dati inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h1200dp-xxhdpi")
class RefusedArgumentsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val unclear = badArguments(Dates.unclear(LocalDate.of(2026, 12, 21)))
  private val done = ToolOutput("fatto: promemoria creato", result = ToolResultDetails(ToolOutcome.COMPLETED))

  /** Una risposta con questi risultati dello stesso strumento, uno dopo l'altro, riletta come la rileggono la chat e il pop-up. */
  private fun answer(vararg outputs: ToolOutput): Pair<Message, Int> = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), PampaiDatabase::class.java).build()
    try {
      val repo = ConversationsRepository(ApplicationProvider.getApplicationContext(), db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
      val chat = repo.createConversation("prova", 1L)
      val turn = repo.startTurn(chat, Anchor.Continue, "Ricordami l'affitto venerdì 8 mattina", AskMode.TEXT, emptyList(), 2L)
      val attempt = OperationLedger(db).attempt(chat, turn.questionId.toString(), turn.assistantId, { true })
      outputs.forEachIndexed { i, output ->
        val call = ToolCall("chiamata-$i", "promemoria_crea", buildJsonObject { put("quando", "tentativo $i") })
        attempt.onOutput(call, attempt.prepare(call), output)
      }
      repo.complete(turn.assistantId, "Risposta di prova.", emptyList())
      val shown = repo.observeMessages(chat).first().single { it.id == turn.assistantId }
      assertEquals("le due strade danno le stesse ricevute", shown.receipts, checkNotNull(repo.message(turn.assistantId)).receipts)
      shown to db.operations().forMessage(turn.assistantId).size
    } finally {
      db.close()
    }
  }

  private fun words(node: SemanticsNode): List<String> =
    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
      node.config.getOrNull(SemanticsProperties.StateDescription).let(::listOfNotNull) + node.children.flatMap(::words)

  /** Quante schede si vedono, nella chat e nel pop-up, e tutte le parole dello schermo e di TalkBack. */
  private fun show(message: Message): Pair<Int, String> {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          Column {
            AnswerEvidence(message.receipts, AnswerSourceSet.EMPTY)
            AnswerEvidence(message.receipts, AnswerSourceSet.EMPTY, compact = true)
          }
        }
      }
    }
    rule.waitForIdle()
    return rule.onAllNodes(hasTestTag(RECEIPT_ROW_TAG), useUnmergedTree = true).fetchSemanticsNodes().size to
      words(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()).joinToString("\n")
  }

  @Test fun aRewrittenDateLeavesOnlyTheResult() {
    val (message, stored) = answer(unclear, done)
    assertEquals("il registro li ha tutti e due", 2, stored)
    assertEquals(listOf(ToolOutcome.COMPLETED), message.receipts.map { it.result.outcome })
    val (rows, words) = show(message)
    assertEquals(words, 2, rows)
    assertTrue(words, listOf("Riscrivila", "AAAA", "18:30", "Errore").none { it in words })
  }

  @Test fun nothingStartedMeansNoCard() {
    val (message, stored) = answer(unclear)
    assertEquals(1, stored)
    val (rows, words) = show(message)
    assertEquals(words, 0, rows)
    assertTrue(words, "Riscrivila" !in words)
  }

  @Test fun realErrorsAreStillShown() {
    val (message, _) = answer(notPossible("serve l'app Calendario"))
    val (rows, words) = show(message)
    assertEquals(words, 2, rows)
    assertTrue(words, "Errore" in words && "serve l'app Calendario" in words)
  }
}
