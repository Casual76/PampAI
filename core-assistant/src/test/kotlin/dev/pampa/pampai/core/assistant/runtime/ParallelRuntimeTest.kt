package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import dev.pampa.pampai.core.assistant.voice.SttState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
  private val confirmations = PampaiConfirmationGate(
    dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate(), mockk(relaxed = true))
  private val repository = mockk<dev.pampa.pampai.core.assistant.db.ConversationsRepository>(relaxed = true)
  private val runtime = AssistantRuntime(
    context = context,
    settingsStore = mockk(relaxed = true) { every { settings } returns flowOf(AiSettings()) },
    modelSelection = selection,
    keyStore = mockk(relaxed = true),
    gate = confirmations,
    conversations = repository,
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

  @Test fun confirmationsBelongToTheirTurns() = runBlocking {
    send(1)
    val a = next(1)
    send(2)
    val b = next(2)
    val first = async { runtime.withTurn(a.first) { confirmations.ask("chiama", "uno", null) } }
    val second = async { runtime.withTurn(b.first) { confirmations.ask("chiama", "due", null) } }
    val two = withTimeout(3_000) { runtime.pendingConfirmation.filterNotNull().first() }
    assertEquals("due", two.title)
    runtime.selectConversation(1)
    val one = withTimeout(3_000) { runtime.pendingConfirmation.filterNotNull().first() }
    assertEquals("uno", one.title)
    runtime.resolveConfirmation(one.id, true)
    assertEquals("CONFIRMED", first.await().name)
    assertFalse(second.isCompleted)
    runtime.resolveConfirmation(two.id, false)
    assertEquals("REJECTED", second.await().name)
  }

  @Test fun progressContainsOnlyTheCount() {
    val notifications = dev.pampa.pampai.core.assistant.service.AssistantNotifications(context, mockk())
    val info = notifications.progress(3).extras
    assertEquals("Aria", info.getCharSequence(android.app.Notification.EXTRA_TITLE))
    assertEquals("Rispondo in 3 chat", info.getCharSequence(android.app.Notification.EXTRA_TEXT))
  }

  @Test fun twoPermissionsWaitForOwnResult() = runBlocking {
    val permissions = dev.pampa.pampai.core.assistant.permissions.PermissionGate(context)
    permissions.handlerAttached = true
    val first = async { permissions.ensure("prima", "prova.permesso.uno", timeoutMillis = 3_000) }
    val one = permissions.pending.filterNotNull().first()
    val second = async { permissions.ensure("seconda", "prova.permesso.due", timeoutMillis = 3_000) }
    kotlinx.coroutines.yield()
    assertEquals(one, permissions.pending.value)
    permissions.resolve(one.id, true)
    assertTrue(first.await())
    val two = withTimeout(3_000) { permissions.pending.filterNotNull().first() }
    assertEquals("seconda", two.reason)
    permissions.resolve(two.id, false)
    assertFalse(second.await())
  }

  @Test fun stopDoesNotFreeSlotBeforeCleanup() {
    (1L..3L).forEach { send(it) }
    val first = next(1)
    next(2)
    next(3)
    send(4)
    runtime.cancelConversation(1)
    assertNull(runtime.takePendingRequest())
    runtime.detach(first.second)
    next(4)
  }

  @Test fun queuedItemsStayWithTheirChat() {
    send(1, "prima")
    val first = next(1)
    send(1, "da rivedere")
    send(1, "da inviare")
    val ticket = runtime.liveTrack.value.queued.first().token
    send(2)
    assertTrue(runtime.liveTrack.value.queued.isEmpty())
    assertFalse(runtime.unqueue(ticket))
    runtime.selectConversation(1)
    assertTrue(runtime.unqueue(ticket))
    assertFalse(runtime.unqueue(ticket))
    assertEquals("da inviare", runtime.liveTrack.value.queued.single().request.question)
    runtime.detach(first.second)
    next(2)
    assertEquals("da inviare", next(1).first.request.question)
  }

  @Test fun queuedBeforeRoomUsesTheNewId() {
    runtime.submit(AssistantRequest(null, "prima", AskMode.TEXT))
    val q = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    runtime.attach(q.token, job)
    runtime.submit(AssistantRequest(null, "poi", AskMode.TEXT))
    runtime.selectConversation(null)
    runtime.setActiveConversation(11, Surface.APP, q.token)
    runtime.detach(job)
    assertNull(runtime.activeConversationId.value)
    assertEquals("poi", next(11).first.request.question)
  }

  @Test fun sessionGenerationIgnoresChatSubmissions() {
    val epoch = runtime.sessionGeneration
    (1L..3L).forEach { send(it); next(it) }
    val popup = AssistantRequest(null, "test pop-up", AskMode.TEXT, surface = Surface.SESSION, locked = true)
    assertTrue(runtime.submitIfCurrent(popup, epoch, replaceBusy = false))
    val q = checkNotNull(runtime.takePendingRequest())
    assertTrue(q.request.locked)
    assertEquals("test pop-up", (runtime.sessionState.value as AssistantState.Working).question)
    assertEquals("chat 3", (runtime.state.value as AssistantState.Working).question)
    runtime.cancelSession()
    assertTrue(runtime.state.value.isBusy)
    assertFalse(runtime.publish(q.token, AssistantState.Idle))
  }

  @Test fun selectionDoesNotReuseDeletedReply() {
    send(1)
    val a = next(1)
    runtime.publish(a.first.token, AssistantState.Failed("prima", FailureKind.NETWORK, null, null, "privato"))
    runtime.detach(a.second)
    runtime.selectConversation(null)
    runtime.cancelConversation(1)
    runtime.selectConversation(1)
    assertEquals(AssistantState.Idle, runtime.state.value)
  }

  @Test fun successfulOtherChatNotifiesOnce() = runBlocking {
    val row = mockk<dev.pampa.pampai.core.assistant.db.Conversation>(relaxed = true)
    coEvery { repository.conversation(9) } returns row
    coEvery { repository.isUtilityOnly(9) } returns false
    val question = AssistantRequest(9, "test", AskMode.TEXT)
    val result = ExecutionResult(9, "test", "risposta", null, false)
    runtime.appInForeground = true
    runtime.chatVisible = true
    runtime.selectConversation(7)
    assertFalse(runtime.notifyResult(question, result.copy(answer = null, failure = FailureKind.NETWORK)))
    assertTrue(runtime.replies.unread.value.isEmpty())
    assertFalse(runtime.notifyResult(question, result))
    assertEquals(setOf(9L), runtime.replies.unread.value)
    runtime.selectConversation(9)
    assertTrue(runtime.replies.unread.value.isEmpty())
    assertFalse(runtime.notifyResult(question, result))
    assertTrue(runtime.replies.unread.value.isEmpty())
    runtime.appInForeground = false
    assertTrue(runtime.notifyResult(question, result))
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
