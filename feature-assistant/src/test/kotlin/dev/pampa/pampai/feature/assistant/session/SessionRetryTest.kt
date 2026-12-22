package dev.pampa.pampai.feature.assistant.session

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import io.mockk.coEvery
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * «Riprova» nel pop-up. Una domanda che e' gia' nella chat si riprova rigenerando la sua risposta: e' la stessa domanda anche
 * per il registro delle operazioni, che cosi' non rifa' un'azione gia' partita (`OperationLedgerTest`). Mandarla da capo
 * sarebbe una domanda nuova, e l'azione si ripeterebbe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class SessionRetryTest {

  private val sent = mutableListOf<AssistantRequest>()

  /** I messaggi della chat, adesso. */
  private var saved = emptyList<Message>()

  private fun TestScope.rig(messages: List<Message>, conversation: Long? = 1L): SessionRig {
    val rig = SessionRig(CoroutineScope(backgroundScope.coroutineContext))
    saved = messages
    every { rig.conversations.observeMessages(any()) } answers { flowOf(saved) }
    every { rig.runtime.submitIfCurrent(any(), any(), any()) } answers { sent += firstArg<AssistantRequest>(); true }
    rig.controller.onShow(startVoice = false)
    runCurrent()
    rig.conversation.value = conversation
    return rig
  }

  private fun failed(question: String?) = AssistantState.Failed(question, FailureKind.NETWORK, null, null, null)

  @Test
  fun savedQuestionIsRegeneratedNeverSentAgain() = runTest {
    val rig = rig(listOf(ChatVmFixture.question(10, "Scrivi un appunto"), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK)))
    rig.state.value = failed("Scrivi un appunto")
    rig.controller.retry()
    runCurrent()
    val request = sent.single()
    assertEquals(Anchor.Regenerate(11L), request.anchor)
    assertEquals("Scrivi un appunto", request.question)
    assertEquals(1L, request.conversationId)
    assertEquals(Surface.SESSION, request.surface)
  }

  /** Riaperto il pop-up lo stato vivo non c'e' piu': il tasto lavora sulla risposta salvata. */
  @Test
  fun savedFailureCanBeRetriedLater() = runTest {
    val rig = rig(listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.PROVIDER)))
    rig.controller.retry()
    runCurrent()
    assertEquals(Anchor.Regenerate(11L), sent.single().anchor)
  }

  /** Fallita prima di arrivare nella chat: nessuno strumento e' partito, e si manda di nuovo. */
  @Test
  fun questionThatNeverReachedTheChatIsSentAgain() = runTest {
    val rig = rig(emptyList(), conversation = null)
    rig.controller.askPrepared("Che ore sono?")
    rig.state.value = failed("Che ore sono?")
    rig.controller.retry()
    runCurrent()
    val request = sent.last()
    assertEquals(2, sent.size)
    assertEquals(Anchor.Continue, request.anchor)
    assertEquals("Che ore sono?", request.question)
  }

  /** L'errore e' arrivato con la risposta gia' salvata: l'azione puo' essere fatta, e la domanda non riparte da capo. */
  @Test
  fun failureAfterTheAnswerWasSavedStillRegenerates() = runTest {
    val rig = rig(emptyList())
    rig.controller.askPrepared("Scrivi un appunto")
    saved = listOf(ChatVmFixture.question(10, "Scrivi un appunto"), ChatVmFixture.answer(11, 10, text = "Fatto."))
    rig.state.value = failed("Scrivi un appunto")
    rig.controller.retry()
    runCurrent()
    assertEquals(Anchor.Regenerate(11L), sent.last().anchor)
    // Fallisce anche la seconda volta: e' ancora la stessa domanda, e non se ne scrive un'altra.
    sent.clear()
    saved = saved + ChatVmFixture.answer(12, 10, status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK)
    rig.controller.retry()
    runCurrent()
    assertEquals(Anchor.Regenerate(12L), sent.single().anchor)
  }

  /** Un errore di una domanda che questo pop-up non ha mandato, con la risposta gia' riuscita: non si tocca, e lo si dice. */
  @Test
  fun unknownFailureNeverRedoesAFinishedAnswer() = runTest {
    val rig = rig(listOf(ChatVmFixture.question(10, "Scrivi un appunto"), ChatVmFixture.answer(11, 10, text = "Fatto.")))
    rig.state.value = failed("Scrivi un appunto")
    rig.controller.retry()
    runCurrent()
    assertTrue(sent.isEmpty())
    assertEquals("Questa domanda non si può riprovare da qui: scrivila di nuovo.", rig.controller.notice.value)
  }

  /**
   * Prima dell'invio il database non rispondeva, quindi non si sa che cosa c'era gia' nella chat. La domanda e' arrivata e
   * l'azione puo' essere partita: non si manda da capo, e lo si dice.
   */
  @Test
  fun unreadableChatBeforeSendingNeverRepeatsTheQuestion() = runTest {
    val rig = rig(emptyList())
    every { rig.conversations.observeMessages(any()) } answers { flow { throw IllegalStateException("disco di prova") } }
    rig.controller.askPrepared("Scrivi un appunto")
    saved = listOf(ChatVmFixture.question(10, "Scrivi un appunto"), ChatVmFixture.answer(11, 10, text = "Fatto."))
    every { rig.conversations.observeMessages(any()) } answers { flowOf(saved) }
    sent.clear()
    rig.state.value = failed("Scrivi un appunto")
    rig.controller.retry()
    runCurrent()
    assertTrue("$sent", sent.isEmpty())
    assertEquals("Questa domanda non si può riprovare da qui: scrivila di nuovo.", rig.controller.notice.value)
  }

  /** Il database non risponde proprio adesso: si dice, il pop-up resta in piedi e il tocco dopo riesce. */
  @Test
  fun unreadableChatWhileRetryingIsSaid() = runTest {
    val rig = rig(listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK)))
    every { rig.conversations.observeMessages(any()) } answers { flow { throw IllegalStateException("disco di prova") } }
    rig.controller.retry()
    runCurrent()
    assertTrue(sent.isEmpty())
    assertEquals("Non riesco a riprovare adesso.", rig.controller.notice.value)
    every { rig.conversations.observeMessages(any()) } answers { flowOf(saved) }
    rig.controller.retry()
    runCurrent()
    assertEquals(Anchor.Regenerate(11L), sent.single().anchor)
  }

  @Test
  fun finishedAnswerIsNeverRetried() = runTest {
    val rig = rig(listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, text = "Fatto.")))
    rig.controller.retry()
    runCurrent()
    assertTrue(sent.isEmpty())
  }

  @Test
  fun doubleTapSendsOnce() = runTest {
    val gate = CompletableDeferred<Unit>()
    val rig = rig(listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK)))
    coEvery { rig.runtime.preflight(any()) } coAnswers { gate.await() }
    rig.controller.retry()
    runCurrent()
    rig.controller.retry()
    gate.complete(Unit)
    runCurrent()
    assertEquals(1, sent.size)
  }

  /** Chiuso il pop-up mentre si preparava, la domanda non parte da sola. */
  @Test
  fun closedPopupSendsNothing() = runTest {
    val gate = CompletableDeferred<Unit>()
    val rig = rig(listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK)))
    coEvery { rig.runtime.preflight(any()) } coAnswers { gate.await() }
    rig.controller.retry()
    runCurrent()
    rig.controller.onHide()
    gate.complete(Unit)
    runCurrent()
    assertTrue(sent.isEmpty())
  }

  /** Chiuso e riaperto subito il pop-up: la domanda di prima non riparte da sola in quello nuovo. */
  @Test
  fun reopenedPopupDoesNotSendTheOldRetry() = runTest {
    val gate = CompletableDeferred<Unit>()
    val rig = rig(listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK)))
    coEvery { rig.runtime.preflight(any()) } coAnswers { gate.await() }
    rig.controller.retry()
    runCurrent()
    rig.controller.onHide()
    rig.controller.onShow(startVoice = false)
    gate.complete(Unit)
    runCurrent()
    assertTrue(sent.isEmpty())
  }

  /** La stessa frase di una domanda gia' riuscita, con una foto nuova: si rimanda quella, e la risposta di prima resta. */
  @Test
  fun sameWordsNeverRedoAFinishedAnswer() = runTest {
    val rig = rig(listOf(ChatVmFixture.question(10, "Spiegami questo"), ChatVmFixture.answer(11, 10, text = "Ecco.")))
    val photo = dev.pampa.pampai.core.assistant.attachments.PendingAttachment(
      dev.pampa.pampai.core.assistant.db.AttachmentKind.IMAGE, "image/jpeg", "schermo.jpg", ByteArray(4))
    (rig.controller.attachments as kotlinx.coroutines.flow.MutableStateFlow).value = listOf(photo)
    assertTrue(rig.controller.askPrepared("Spiegami questo"))
    sent.clear()
    rig.state.value = failed("Spiegami questo")
    rig.controller.retry()
    runCurrent()
    val request = sent.single()
    assertEquals(Anchor.Continue, request.anchor)
    assertEquals(listOf(photo), request.attachments)
  }
}
