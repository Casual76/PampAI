package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import kotlinx.coroutines.Job
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import dev.pampa.pampai.core.assistant.voice.SttResult
import dev.pampa.pampai.core.assistant.voice.SttSource
import dev.pampa.pampai.core.assistant.voice.SttState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ParallelRuntimeTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val sttState = MutableStateFlow<SttState>(SttState.Idle)
  private val stt = mockk<DualSttEngine>(relaxed = true).also {
    every { it.state } returns sttState
    every { it.micLevel } returns MutableStateFlow(MicLevel())
  }
  private val selection = mockk<ModelSelection>(relaxed = true).also {
    every { it.state } returns MutableStateFlow(ModelPickerState())
    every { it.activeAttempt } returns MutableStateFlow(null)
  }
  private val runtime = AssistantRuntime(
    context = context,
    settingsStore = mockk(relaxed = true) { every { settings } returns flowOf(AiSettings()) },
    modelSelection = selection,
    keyStore = mockk(relaxed = true),
    gate = mockk(relaxed = true) { every { current } returns MutableStateFlow<PendingConfirmation?>(null) },
    conversations = mockk(relaxed = true),
    stt = stt,
    speaker = mockk(relaxed = true) { every { speaking } returns MutableStateFlow(false) },
    usage = mockk(relaxed = true),
    budgets = mockk(relaxed = true),
    notifications = mockk(relaxed = true),
    voiceConfirmation = mockk(relaxed = true),
  )

  @After fun tearDown() {
    runtime.scope.cancel()
  }


  private fun send(id: Long, text: String = "chat $id", surface: Surface = Surface.APP, mode: AskMode = AskMode.TEXT) {
    if (surface == Surface.APP) runtime.selectConversation(id) else runtime.selectSessionConversation(id)
    runtime.submit(AssistantRequest(id, text, mode, surface = surface))
  }

  private fun next(id: Long): Pair<QueuedRequest, Job> {
    val queued = checkNotNull(runtime.takePendingRequest()) { "attesa chat $id" }
    assertEquals(id, queued.request.conversationId)
    val job = Job()
    assertTrue(runtime.attach(queued.token, job))
    return queued to job
  }

  @Test fun threeThenFourthInOrder() {
    (1L..5L).forEach { send(it) }
    next(1)
    val second = next(2)
    next(3)
    assertNull(runtime.takePendingRequest())
    runtime.detach(second.second)
    next(4)
    assertNull(runtime.takePendingRequest())
  }

  @Test fun sameChatWaitsWithoutBlockingOthers() {
    send(1, "prima")
    val first = next(1)
    send(1, "seconda")
    send(1, "terza")
    send(2)
    next(2)
    assertNull(runtime.takePendingRequest())
    runtime.detach(first.second)
    val second = next(1)
    assertEquals("seconda", second.first.request.question)
    assertNull(runtime.takePendingRequest())
    runtime.detach(second.second)
    assertEquals("terza", next(1).first.request.question)
  }

  @Test fun stopOnlyTheSelectedChat() {
    send(1)
    val a = next(1)
    send(2)
    val b = next(2)
    runtime.selectConversation(1)
    assertEquals("chat 1", (runtime.state.value as AssistantState.Working).question)
    runtime.cancel()
    assertTrue(a.second.isCancelled)
    assertFalse(b.second.isCancelled)
    assertFalse(runtime.publish(a.first.token, AssistantState.Idle))
    runtime.selectConversation(2)
    assertEquals("chat 2", (runtime.state.value as AssistantState.Working).question)
  }

  @Test fun popupAndVoiceHaveAnExtraSlot() {
    (1L..3L).forEach { send(it); next(it) }
    send(4)
    send(5, surface = Surface.SESSION)
    val popup = next(5)
    send(6, mode = AskMode.VOICE)
    assertNull(runtime.takePendingRequest())
    runtime.detach(popup.second)
    next(6)
    assertNull(runtime.takePendingRequest())
  }

  @Test fun rateLimitStaysInItsOwnChat() {
    send(1)
    val a = next(1)
    send(2)
    val b = next(2)
    val failed = AssistantState.Failed("chat 1", FailureKind.RATE_LIMITED, null, 30, null)
    assertTrue(runtime.publish(a.first.token, failed))
    runtime.detach(a.second)
    assertTrue(b.second.isActive)
    assertTrue(runtime.state.value is AssistantState.Working)
    runtime.selectConversation(1)
    assertEquals(failed, runtime.state.value)
  }

  @Test fun lateIdCannotStealSelection() {
    runtime.submit(AssistantRequest(null, "primo avvio", AskMode.TEXT))
    val q = checkNotNull(runtime.takePendingRequest())
    runtime.selectConversation(2)
    runtime.setActiveConversation(1, Surface.APP, q.token)
    assertEquals(2L, runtime.activeConversationId.value)
    runtime.selectConversation(1)
    assertTrue(runtime.state.value.isBusy)
  }

  @Test fun threeChatsDoNotBlockDictation() {
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
    (1L..3L).forEach { send(it); next(it) }
    assertTrue(runtime.startDictation(onResult = {}))
    runtime.cancelListening()
    assertTrue(runtime.state.value.isBusy)
  }
}
