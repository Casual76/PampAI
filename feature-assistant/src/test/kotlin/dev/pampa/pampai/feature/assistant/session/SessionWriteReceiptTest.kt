package dev.pampa.pampai.feature.assistant.session

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import dev.antigravity.fluidengine.ai.bridge.*
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.*
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.receipts.toReceipt
import dev.pampa.pampai.feature.assistant.chat.AriaAssistantStrings
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.FakeSourceOpener
import dev.pampa.pampai.feature.assistant.chat.LocalAnswerSourceOpener
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.*
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1000dp-xxhdpi")
class SessionWriteReceiptTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun reservationWaitsForConsentButAnInterruptedWriteStaysVisible() = runBlocking<Unit> {
    val db = Room.inMemoryDatabaseBuilder(rule.activity, PampaiDatabase::class.java).build()
    try {
      val question = "Aggiungi la riunione"
      val pending = PendingConfirmation(7L, "Aggiungo la riunione?", null)
      val reply = CompletableDeferred<Boolean>()
      val host = object : RemoteToolHost<Deferred<Boolean>> {
        override suspend fun confirm(ctx: Deferred<Boolean>, toolName: String, text: ConfirmationText): ToolOutput? =
          if (ctx.await()) null else ToolOutput("Rifiutata", result = ToolResultDetails(ToolOutcome.ERROR,
            error = ToolError("confirmation_not_granted", "Conferma non concessa")))
      }
      var sends = 0
      val calls = mockk<BridgeCalls>()
      coEvery { calls.describe(any(), any(), any(), any()) } returns (pending.title to null)
      coEvery { calls.run(any(), any(), any(), any(), any(), any()) } answers {
        sends++
        throw CancellationException("Interrotta dopo l'invio")
      }
      val catalog = RemoteCatalog(1, "agenda.prova", "agenda", "agenda", "cv", "Agenda", "1", null, emptyList(), emptyList(),
        listOf(RemoteGroupInfo("eventi", "eventi", "Eventi", null, null, true, true)),
        listOf(RemoteToolInfo("aggiungi", "eventi", "Aggiungi", Schema.obj(emptyMap()), true, false, true)))
      val tool = RemoteToolSet.of(calls, catalog, host).tools.single()
      val call = ToolCall("evento", tool.name, buildJsonObject {})
      val ledger = OperationLedger(db)
      val attempt = ledger.attempt(1, "20", 21, { true })
      val id = attempt.prepare(call)
      val waiting = async(start = CoroutineStart.UNDISPATCHED) { tool.run(call.arguments, reply, id) }
      val row = db.operations().forMessage(21).single().toReceipt()
      assertFalse(row.settled)
      val answer = mutableStateOf(ChatVmFixture.answer(21, 20, status = MessageStatus.PENDING).copy(receipts = listOf(row)))
      val live = mutableStateOf<AssistantState?>(AssistantState.AwaitingConfirmation(question, pending, ProviderId.GROQ))
      rule.setContent {
        PampaiTheme(EngineSettings()) {
          SessionModalRoot(1L) {
            CompositionLocalProvider(LocalAnswerSourceOpener provides FakeSourceOpener()) {
              SessionCard(Exchange("m20", question, answer.value), live.value, pending, orb = false, maxHeight = 800.dp,
                backdrop = rememberGlassBackdrop(), onResolve = { _, yes -> reply.complete(yes) }, onChip = {}, onExpand = {})
            }
          }
        }
      }
      fun sent() = rule.onNodeWithText("Invio registrato", substring = true, useUnmergedTree = true)
      rule.onNodeWithText(pending.title, useUnmergedTree = true).assertExists()
      assertEquals(0, sends)
      sent().assertDoesNotExist()
      rule.onNodeWithText(AriaAssistantStrings.cancel).performClick()
      assertTrue(reply.isCompleted)
      attempt.onOutput(call, id, waiting.await())
      assertEquals(0, sends)
      val rejected = db.operations().forMessage(21).single().toReceipt()
      rule.runOnIdle { answer.value = answer.value.copy(receipts = listOf(rejected)) }
      rule.onNodeWithText("Conferma non concessa", substring = true, useUnmergedTree = true).assertExists()
      sent().assertDoesNotExist()

      val next = ledger.attempt(1, "22", 23, { true }).prepare(call)
      try {
        tool.run(call.arguments, CompletableDeferred(true), next)
        fail("Interruzione attesa")
      } catch (_: CancellationException) { }
      assertEquals(1, sends)
      val interrupted = db.operations().forMessage(23).single().toReceipt()
      rule.runOnIdle {
        answer.value = ChatVmFixture.answer(23, 22, status = MessageStatus.CANCELLED).copy(receipts = listOf(interrupted))
        live.value = AssistantState.Cancelled(question, null)
      }
      sent().assertExists()
      rule.runOnIdle { live.value = null }
      sent().assertExists()
      // La rigenerazione eredita anche le scritture della risposta interrotta alla stessa domanda.
      rule.runOnIdle {
        answer.value = ChatVmFixture.answer(24, 22, status = MessageStatus.STREAMING).copy(receipts = listOf(interrupted))
        live.value = AssistantState.Answering(question, "Controllo", ProviderId.GROQ)
      }
      sent().assertExists()
    } finally { db.close() }
  }
}
