package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TextAdmissionOwnershipTest {
  @Test fun suspendedEditAndRegenerationCannotDispatchAfterNavigationEvenBackToSameChat() = runTest {
    for (anchor in listOf(Anchor.Edit(1), Anchor.Regenerate(2))) {
      var epoch = 0
      var conversation = 10L
      val capturedEpoch = epoch
      val capturedConversation = conversation
      val helper = CompletableDeferred<Unit>()
      var cancelOrSubmit = 0
      val pending = async {
        SendAdmission { helper.await() }.dispatch(AssistantRequest(10, "A", AskMode.TEXT, anchor = anchor), {
          epoch == capturedEpoch && conversation == capturedConversation
        }) { cancelOrSubmit++; true }
      }
      runCurrent()
      conversation = 20L; epoch++ // B owns a new request now
      conversation = 10L; epoch++ // same id alone cannot revive the old composer
      helper.complete(Unit)
      assertFalse(pending.await())
      assertEquals(0, cancelOrSubmit)
    }
  }

  @Test fun lateHelperLeavesOtherChatAlone() = runTest {
    val helper = CompletableDeferred<Unit>()
    var active = 1L
    val dispatched = mutableListOf<Long>()
    val pending = async {
      SendAdmission { withContext(NonCancellable) { helper.await() } }
        .dispatch(AssistantRequest(1, "in coda", AskMode.TEXT), { active == 1L }) { dispatched += 1L; true }
    }
    runCurrent()
    active = 2L
    dispatched += 2L
    helper.complete(Unit)
    assertFalse(pending.await())
    assertEquals(listOf(2L), dispatched)
  }

  @Test fun oneSubmissionWithCapturedOptions() = runTest {
    val helper = CompletableDeferred<Unit>()
    val request = AssistantRequest(1, "in coda", AskMode.TEXT, forceWebSearch = true, source = "share")
    val dispatched = mutableListOf<AssistantRequest>()
    val pending = async {
      SendAdmission { helper.await() }.dispatch(request, { true }) { dispatched += request; true }
    }
    runCurrent()
    assertTrue(dispatched.isEmpty())
    helper.complete(Unit)
    assertTrue(pending.await())
    assertSame(request, dispatched.single())
  }

  @Test fun stopInvalidatesSuspendedSend() = runTest {
    val helper = CompletableDeferred<Unit>()
    var generation = 0
    val pending = async {
      val captured = generation
      SendAdmission { withContext(NonCancellable) { helper.await() } }
        .dispatch(AssistantRequest(1, "in coda", AskMode.TEXT), { generation == captured }) {
          fail("una preparazione fermata non deve partire")
          true
        }
    }
    runCurrent()
    generation++
    helper.complete(Unit)
    assertFalse(pending.await())
  }
}
