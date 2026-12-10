package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (§ 7.1, § 9.5.3–4) · I momenti dell'aptica dal `ChatViewModel`: ogni momento della tabella lascia il suo
 * evento una volta, e tornare nella chat non rivibra. Vale per la chat nuova (conversazione nulla) e per una salvata: il
 * ViewModel guarda lo stato del runtime, non i messaggi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatHapticsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() {
    scope.cancel()
    Dispatchers.resetMain()
  }

  private fun record(f: ChatVmFixture): MutableList<FluidHapticEvent> {
    val events = mutableListOf<FluidHapticEvent>()
    scope.launch { f.vm.hapticEvents.collect { events += it } }
    return events
  }

  private fun working() = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
  private fun answering(text: String) = AssistantState.Answering("Domanda", text, ProviderId.GROQ)
  private fun done() = AssistantState.Done("Domanda", "Risposta", emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 10L)

  private fun fixtures() = listOf(ChatVmFixture(context), ChatVmFixture(context, conversationId = null))

  @Test
  fun everyMomentLeavesItsEventOnce() = fixtures().forEach { f ->
    val events = record(f)
    f.runtimeState.value = working()
    f.runtimeState.value = answering("Ciao")
    f.runtimeState.value = answering("Ciao a te")
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.ReplyReady), events)
    events.clear()

    f.runtimeState.value = working()
    for (left in 3 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    f.runtimeState.value = AssistantState.SwitchingProvider("Domanda", ProviderId.GROQ, ProviderId.GEMINI)
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.PROVIDER, null, null, null, provider = ProviderId.GEMINI)
    // Decisione del 10/12: un tick quando l'attesa comincia, nessuno a ogni secondo; qui finisce col cambio di servizio, che
    // ha il suo colpo.
    assertEquals(listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.ProviderSwitched, FluidHapticEvent.Error), events)
    events.clear()

    // L'engine aspetta e riprova lo stesso servizio: un tick quando comincia, uno quando riprova.
    f.runtimeState.value = working()
    for (left in 3 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    f.runtimeState.value = answering("Eccomi")
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.WaitTick, FluidHapticEvent.ReplyReady), events)
    events.clear()

    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.Cancelled("Domanda", null)
    f.runtimeState.value = AssistantState.Listening(0)
    f.runtimeState.value = AssistantState.Transcribing
    assertEquals(listOf(FluidHapticEvent.Stop, FluidHapticEvent.ListenStart, FluidHapticEvent.ListenEnd), events)
    events.clear()

    f.vm.resolve(7L, confirmed = true)
    f.vm.resolve(8L, confirmed = false)
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed, FluidHapticEvent.Reject), events)
    assertEquals(listOf(7L to true, 8L to false), f.resolved)
  }

  @Test
  fun trustedActionReceiptConfirmsOnce() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    // Una lettura e una scrittura ancora in corso: niente.
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-lettura", ToolOutcome.COMPLETED, write = false), receipt("op-sveglia", ToolOutcome.UNCERTAIN)))
    assertTrue(events.isEmpty())
    // La sveglia fatta, senza foglio: un colpo, e uno solo anche se Room riemette.
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-lettura", ToolOutcome.COMPLETED, write = false), receipt("op-sveglia", ToolOutcome.COMPLETED)))
    f.messages.value = f.messages.value.toList()
    f.runtimeState.value = answering("Fatto")
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed), events)
  }

  @Test
  fun yesInSheetAndReceiptSoundOnce() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.AwaitingConfirmation("Domanda", PendingConfirmation(3L, "Imposto la sveglia", null), ProviderId.GROQ)
    f.vm.resolve(3L, confirmed = true)
    f.runtimeState.value = working()
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-sveglia", ToolOutcome.COMPLETED)))
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed), events)
  }

  @Test
  fun returningToTheChatDoesNotVibrate() {
    listOf(done(), AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, null)).forEach { last ->
      // Un ViewModel ricreato (rotazione, processo riaperto) davanti a una risposta gia' finita o fallita: il primo stato
      // che vede gli arriva in silenzio.
      val recreated = ChatVmFixture(context, initial = last)
      assertEquals("$last", 0, recreated.vm.hapticsEmitted)
      // Tornare dalle impostazioni: la chat raccoglie di nuovo gli eventi, lo stato e' lo stesso, niente si ripete.
      val back = record(recreated)
      recreated.vm.onChatHidden()
      recreated.vm.onChatVisible()
      recreated.runtimeState.value = last
      assertTrue("$last: $back", back.isEmpty())
      assertEquals(0, recreated.vm.hapticsEmitted)
    }
  }

  /** Decisione del 10/12: il conto del riprovo da solo da' un tick quando comincia e uno quando Aria riprova, non a ogni secondo. */
  @Test
  fun autoRetryTicksAtStartAndRetry() {
    val f = ChatVmFixture(context)
    val seconds = Channel<Unit>(Channel.UNLIMITED)
    f.vm.autoRetryPause = { seconds.receive() }
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED))
    f.vm.onChatVisible()
    val events = record(f)
    val error = AiErrorMapper.map(429, mapOf("retry-after" to listOf("75")), """{"error":{"message":"requests per minute (RPM)"}}""")
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.RATE_LIMITED, error, 75, null, provider = ProviderId.GROQ)
    assertEquals(listOf(FluidHapticEvent.Error, FluidHapticEvent.WaitTick), events)
    events.clear()
    repeat(74) { seconds.trySend(Unit) }
    assertTrue("nessun tick a ogni secondo: $events", events.isEmpty())
    seconds.trySend(Unit)
    assertEquals("Aria riprova: un tick", listOf(FluidHapticEvent.WaitTick), events)
  }

  /** Giro 1 (Opus 7) · Un «Si'» seguito da un'azione fallita non zittisce l'azione fidata che viene dopo. */
  @Test
  fun yesThenFailedActionKeepsTheNext() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.AwaitingConfirmation("Domanda", PendingConfirmation(3L, "Imposto la sveglia", null), ProviderId.GROQ)
    f.vm.resolve(3L, confirmed = true)
    f.runtimeState.value = working()
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-sveglia", ToolOutcome.ERROR)))
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-sveglia", ToolOutcome.ERROR), receipt("op-promemoria", ToolOutcome.COMPLETED)))
    assertEquals("il «Si'» e poi l'azione fidata", listOf(FluidHapticEvent.ActionConfirmed, FluidHapticEvent.ActionConfirmed), events)
  }

  /**
   * Giro 1 (Opus 8) · Tornare in una chat finita senza `reset()` (una notifica, l'overlay che passa la mano): il primo stato
   * della conversazione riaperta non suona.
   */
  @Test
  fun backToFinishedChatWithoutReset() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.runtimeState.value = working()
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.ReplyReady), events)
    events.clear()
    f.showConversation(2L)
    f.showConversation(1L)
    assertTrue("$events", events.isEmpty())
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, null)
    f.showConversation(2L)
    f.showConversation(1L)
    assertEquals("solo l'errore vero, una volta", listOf(FluidHapticEvent.Error), events)
  }

  private fun answerWith(vararg receipts: ToolReceipt): Message =
    ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING).copy(receipts = receipts.toList())

  private fun receipt(id: String, outcome: ToolOutcome, write: Boolean = true) =
    ToolReceipt(id, if (write) "sveglia_imposta" else "calendario_leggi", "fatto", ToolResultDetails(outcome), 1L, isWrite = write)
}
