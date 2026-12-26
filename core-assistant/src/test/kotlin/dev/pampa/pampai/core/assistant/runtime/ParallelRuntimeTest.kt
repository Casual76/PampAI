package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import android.content.Intent
import android.os.Looper
import dev.pampa.pampai.core.assistant.service.AssistantForegroundService
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import androidx.room.withTransaction
import kotlinx.coroutines.withContext
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import dev.pampa.pampai.core.assistant.voice.SttResult
import dev.pampa.pampai.core.assistant.voice.SttSource
import io.mockk.verify
import dev.pampa.pampai.core.assistant.voice.SttState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import io.mockk.coVerify
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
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
  private val notifications = mockk<dev.pampa.pampai.core.assistant.service.AssistantNotifications>(relaxed = true)
  private val speaker = mockk<dev.pampa.pampai.core.assistant.voice.AriaSpeaker>(relaxed = true) {
    every { speaking } returns MutableStateFlow(false)
  }
  private val budgets = mockk<RuntimeBudgetCoordinator>(relaxed = true)
  /** Vero: Android rifiuta il servizio in primo piano. */
  private var refuseService = false
  /** L'Activity (e la sua chat) delle prove che ne hanno una sola. */
  private val screen = Any()
  private val runtime = AssistantRuntime(
    context = object : android.content.ContextWrapper(context) {
      override fun startForegroundService(service: Intent): android.content.ComponentName? {
        check(!refuseService) { "servizio rifiutato" }
        return super.startForegroundService(service)
      }
    },
    settingsStore = mockk(relaxed = true) { every { settings } returns flowOf(AiSettings(speakReplies = true)) },
    modelSelection = selection,
    keyStore = mockk(relaxed = true),
    gate = confirmations,
    conversations = repository,
    stt = stt,
    speaker = speaker,
    usage = mockk(relaxed = true),
    budgets = budgets,
    notifications = notifications,
    voiceConfirmation = dev.pampa.pampai.core.assistant.voice.VoiceConfirmation(stt, speaker),
  )

  @After fun tearDown() {
    runtime.scope.cancel()
  }


  private fun send(id: Long, text: String = "chat $id", surface: Surface = Surface.APP, mode: AskMode = AskMode.TEXT) {
    if (surface == Surface.APP) runtime.selectConversation(id) else runtime.selectSessionConversation(id)
    runtime.submit(AssistantRequest(id, text, mode, surface = surface))
  }

  /** La X sulla prima bolla della chat [key], se è quella aperta. */
  private fun takeBack(key: Long): AssistantRequest? = runtime.liveTrack.value.takeIf { it.pageKey == key }
    ?.unsent?.firstOrNull()?.let { runtime.unqueue(it.token)?.request }

  private val unsent get() = runtime.liveTrack.value.unsent.map { it.request.question }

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

  /** La notifica si legge senza i segni del Markdown, e sparisce solo quella della chat che si apre. */
  @Test fun resultIsPlainAndGoesWithItsChat() = runBlocking {
    shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    val shown = AssistantNotifications(context, mockk { coEvery { current() } returns dev.pampa.pampai.core.assistant.settings.PampaiSettings() })
    val result = ExecutionResult(7, "Domanda", "## Una risposta\n\n- primo **punto**\n- `due`", null, false)
    shown.showResult(result)
    shown.showResult(result.copy(conversationId = 8))
    val manager = context.getSystemService(android.app.NotificationManager::class.java)
    assertEquals(setOf("chat-7", "chat-8"), manager.activeNotifications.map { it.tag }.toSet())
    val extras = manager.activeNotifications.first().notification.extras
    assertEquals("Una risposta\nprimo punto\ndue", extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
    assertEquals("Domanda", extras.getCharSequence(android.app.Notification.EXTRA_SUMMARY_TEXT).toString())
    shown.cancelResult(7)
    assertEquals(listOf("chat-8"), manager.activeNotifications.map { it.tag })
  }

  /** F12.pampai.6d · Il permesso dato a metà risposta vale per quella risposta: lo stato si rilegge a ogni avviso. */
  @Test fun permissionDuringReplyDelivers() = runBlocking {
    val row = mockk<dev.pampa.pampai.core.assistant.db.Conversation>(relaxed = true)
    coEvery { repository.conversation(1) } returns row
    coEvery { repository.isUtilityOnly(1) } returns false
    val real = AssistantNotifications(context, mockk {
      coEvery { current() } returns dev.pampa.pampai.core.assistant.settings.PampaiSettings()
    })
    coEvery { notifications.showResult(any(), any()) } coAnswers { real.showResult(firstArg(), secondArg()) }
    every { notifications.updateProgress(any()) } answers { real.updateProgress(firstArg()) }
    val manager = context.getSystemService(android.app.NotificationManager::class.java)
    send(1)
    val turn = next(1)
    runtime.alertsTurnedOn()
    assertTrue("senza permesso niente", manager.activeNotifications.isEmpty())
    shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    runtime.alertsTurnedOn()
    assertEquals("l'avanzamento torna subito", listOf(AssistantNotifications.PROGRESS_ID), manager.activeNotifications.map { it.id })
    runtime.deliverResult(turn.first, ExecutionResult(1, "chat 1", "Finito.", null, false))
    assertTrue(manager.activeNotifications.any { it.tag == "chat-1" })
  }

  /** R8 · Il runtime dice alle notifiche quando PampAI è a schermo, e quali risposte non si fanno sentire. */
  @Test fun runtimeTellsWhoMaySound() = runBlocking {
    coEvery { repository.conversation(any()) } returns mockk(relaxed = true)
    coEvery { repository.isUtilityOnly(any()) } returns false
    runtime.appShown(screen, true)
    runtime.appShown(screen, false)
    io.mockk.verifyOrder {
      notifications.appVisible(true)
      notifications.appVisible(false)
    }
    send(1)
    val chat = next(1)
    send(5, surface = Surface.SESSION)
    val popup = next(5)
    runtime.deliverResult(chat.first, ExecutionResult(1, "chat 1", "Fatto.", null, false))
    runtime.deliverResult(popup.first, ExecutionResult(5, "chat 5", "Fatto.", null, false))
    coVerify(exactly = 1) { notifications.showResult(match { it.conversationId == 1L }, true) }
    coVerify(exactly = 1) { notifications.showResult(match { it.conversationId == 5L }, false) }
  }

  /** R8 · «La domanda non è partita»: quella del pop-up non si fa sentire. */
  @Test fun popupNotStartedStaysSilent() {
    refuseService = true
    send(1)
    send(5, surface = Surface.SESSION)
    io.mockk.verify(exactly = 1) { notifications.showNotStarted("chat 1", true) }
    io.mockk.verify(exactly = 1) { notifications.showNotStarted("chat 5", false) }
  }

  @Test fun onlyChatRepliesCountAsAnswering() {
    assertFalse(runtime.chatAnswering)
    runtime.alertsTurnedOn()
    io.mockk.verify(exactly = 0) { notifications.updateProgress(any()) }
    send(5, surface = Surface.SESSION)
    next(5)
    assertFalse("solo il pop-up", runtime.chatAnswering)
    runtime.selectConversation(5)
    assertTrue("la stessa chat aperta in PampAI", runtime.chatAnswering)
    runtime.selectConversation(6)
    send(1)
    next(1)
    runtime.selectConversation(6)
    assertTrue("in un'altra chat", runtime.chatAnswering)
    runtime.cancelConversation(1)
    assertFalse("fermata", runtime.chatAnswering)
  }

  @Test fun openedChatClearsItsNotification() {
    runtime.selectConversation(7)
    io.mockk.verify(exactly = 1) { notifications.cancelResult(7) }
    io.mockk.verify(exactly = 0) { notifications.cancelResult(8) }
  }

  /** F12.pampai.6d · L'ordine di Android quando PampAI si chiude e si riapre subito: la vecchia si ferma dopo che la nuova è partita. */
  @Test fun oldActivityRemovesOnlyItself() = runBlocking {
    coEvery { repository.conversation(1) } returns mockk(relaxed = true)
    coEvery { repository.isUtilityOnly(1) } returns false
    val permissions = dev.pampa.pampai.core.assistant.permissions.PermissionGate(context)
    val (old, new) = Any() to Any()
    fun show(owner: Any, visible: Boolean) {
      runtime.appShown(owner, visible)
      runtime.chatShown(owner, visible)
      permissions.attach(owner, visible)
    }
    show(old, true)
    show(new, true)
    // Due volte, come `onStop` e poi `onDestroy`.
    repeat(2) { show(old, false) }
    assertTrue(runtime.appInForeground && runtime.chatVisible && permissions.handlerAttached)
    io.mockk.verify(exactly = 0) { notifications.appVisible(false) }
    send(1)
    val (turn, job) = next(1)
    runtime.questionSaved(turn.token)
    runtime.publish(turn.token, done)
    runtime.detach(job)
    runtime.deliverResult(turn, ExecutionResult(1, "chat 1", "Fatto.", null, false))
    assertTrue("pallino sulla chat aperta", runtime.replies.unread.value.isEmpty())
    coVerify(exactly = 0) { notifications.showResult(any(), any()) }
    show(new, false)
    assertFalse(runtime.appInForeground || runtime.chatVisible || permissions.handlerAttached)
    io.mockk.verify(exactly = 1) { notifications.appVisible(false) }
  }

  @Test fun twoPermissionsWaitForOwnResult() = runBlocking {
    val permissions = dev.pampa.pampai.core.assistant.permissions.PermissionGate(context)
    permissions.attach(screen, true)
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

  @Test fun eachDialogHasFortyFiveSeconds() = runTest {
    val permissions = dev.pampa.pampai.core.assistant.permissions.PermissionGate(context)
    permissions.attach(screen, true)
    val first = async { permissions.ensure("prima", "prova.uno") }
    val one = permissions.pending.filterNotNull().first()
    permissions.shown(one.id)
    val second = async { permissions.ensure("seconda", "prova.due") }
    delay(40_000)
    permissions.resolve(one.id, true)
    assertTrue(first.await())
    val two = permissions.pending.filterNotNull().first()
    permissions.shown(two.id)
    delay(44_000)
    assertFalse(second.isCompleted)
    permissions.resolve(two.id, true)
    assertTrue(second.await())
  }

  @Test fun timeoutStartsAtSystemDialog() = runTest {
    val permissions = dev.pampa.pampai.core.assistant.permissions.PermissionGate(context)
    permissions.attach(screen, true)
    val result = async { permissions.ensure("prima", "prova.uno") }
    val one = permissions.pending.filterNotNull().first()
    delay(25_000)
    permissions.shown(one.id)
    delay(44_000)
    assertFalse(result.isCompleted)
    delay(1_001)
    assertFalse(result.await())
    assertNull(permissions.pending.value)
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
    assertNull(runtime.unqueue(ticket))
    runtime.selectConversation(1)
    assertEquals("da rivedere", runtime.unqueue(ticket)?.request?.question)
    assertNull(runtime.unqueue(ticket))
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

  private fun fourth(request: AssistantRequest): Pair<Long, Job> {
    val jobs = (1L..3L).map { send(it); next(it).second }
    runtime.selectConversation(null)
    runtime.submit(request)
    val key = runtime.liveTrack.value.newChats.single().key
    runtime.selectConversation(2)
    assertTrue(runtime.liveTrack.value.queued.isEmpty())
    return key to jobs.first()
  }

  @Test fun twoNewChatsThenStopAll() {
    val request = AssistantRequest(null, "uguali", AskMode.TEXT)
    val (first, job) = fourth(request)
    runtime.selectConversation(null)
    runtime.submit(request)
    val second = runtime.liveTrack.value.newChats.single { it.key != first }.key
    val token = runtime.liveTrack.value.queued.single().token
    runtime.selectConversation(first)
    assertTrue(runtime.liveTrack.value.queued.single().token != token)
    runtime.selectConversation(second)
    assertEquals(token, runtime.liveTrack.value.queued.single().token)
    // «Ferma tutto» non butta le domande mai salvate: ognuna resta nella sua chat.
    runtime.cancelAll()
    runtime.detach(job)
    assertEquals(setOf(first, second), runtime.liveTrack.value.newChats.filter { it.failed && it.key < 0 }.map { it.key }.toSet())
    assertNull(runtime.takePendingRequest())
    assertEquals(first, runtime.resolveChat(first))
    assertEquals(listOf("uguali"), unsent)
  }

  @Test fun removeDuringPreflightRestoresQuestion() {
    val (key, first) = fourth(AssistantRequest(null, "quarta", AskMode.TEXT))
    runtime.detach(first)
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    runtime.attach(turn.token, job)
    runtime.selectConversation(key)
    assertEquals("quarta", runtime.unqueue(turn.token)?.request?.question)
    assertTrue(job.isCancelled)
    assertTrue(unsent.isEmpty())
    assertTrue(runtime.liveTrack.value.newChats.isEmpty())
    assertFalse(runtime.publish(turn.token, done))
    runtime.detach(job)
    assertEquals(AssistantState.Idle, runtime.state.value)
  }

  @Test fun lateCrossCannotReturnSavedQuestion() = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val repo = HistoryHarness(context, db, runtime.scope, liveRuntime = runtime).conversations
      val (key, first) = fourth(AssistantRequest(null, "quarta", AskMode.TEXT))
      runtime.selectConversation(key)
      val token = runtime.liveTrack.value.queued.single().token
      runtime.detach(first)
      assertEquals(token, runtime.takePendingRequest()?.token)
      val id = repo.createConversation("quarta", 1)
      runtime.preparingConversation(id, token)
      repo.startTurn(id, dev.pampa.pampai.core.assistant.db.Anchor.Continue, "quarta", AskMode.TEXT, emptyList(), 2)
      assertNull(runtime.unqueue(token))
      runtime.setActiveConversation(id, Surface.APP, token)
      assertEquals(id, runtime.activeConversationId.value)
      assertEquals(id, repo.observeConversations().first().single().id)
    } finally { db.close() }
  }

  @Test fun promotedDraftBindsWithoutStealingFocus() = runBlocking {
    val (key, job) = fourth(AssistantRequest(null, "quarta", AskMode.TEXT))
    runtime.detach(job)
    val turn = checkNotNull(runtime.takePendingRequest())
    val active = Job()
    runtime.attach(turn.token, active)
    assertEquals(key, runtime.liveTrack.value.newChats.single().key)
    runtime.preparingConversation(99, turn.token)
    assertEquals(99L, runtime.liveTrack.value.newChats.single().creatingId)
    runtime.questionSaved(turn.token)
    runtime.setActiveConversation(99, Surface.APP, turn.token)
    assertEquals(2L, runtime.activeConversationId.value)
    assertTrue(runtime.liveTrack.value.newChats.isEmpty())
    runtime.publish(turn.token, done)
    runtime.detach(active)
    runtime.appShown(screen, true)
    coEvery { repository.conversation(99) } returns mockk(relaxed = true)
    coEvery { repository.isUtilityOnly(99) } returns false
    runtime.deliverResult(turn, ExecutionResult(99, "quarta", "risposta", null, false))
    assertEquals(setOf(99L), runtime.replies.unread.value)
    runtime.selectConversation(key)
    assertEquals(99L, runtime.activeConversationId.value)
    assertTrue(runtime.replies.unread.value.isEmpty())
  }

  @Test fun openedDraftFollowsItsFirstMessage() {
    val (key, job) = fourth(AssistantRequest(null, "quarta", AskMode.TEXT))
    runtime.selectConversation(key)
    runtime.detach(job)
    val turn = checkNotNull(runtime.takePendingRequest())
    runtime.setActiveConversation(44, Surface.APP, turn.token)
    assertEquals(44L, runtime.activeConversationId.value)
    assertEquals(turn.token, runtime.liveTrack.value.token)
    assertTrue(runtime.liveTrack.value.newChats.isEmpty())
  }

  @Test fun failedDraftHasNoticeAndFile() = failDraft(true)
  @Test fun failedDraftPostsAddressedResult() = failDraft(false)

  private fun failDraft(foreground: Boolean) = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val h = HistoryHarness(context, db, runtime.scope, liveRuntime = runtime)
      coEvery { budgets.foreground<Unit>(any(), "preflight", any()) } coAnswers { thirdArg<suspend () -> Unit>()() }
      val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", byteArrayOf(1, 2))
      val request = AssistantRequest(null, "foto", AskMode.TEXT, listOf(photo), source = "share")
      every { selection.accepts(any(), true) } returns true
      runtime.preflight(request)
      val (key, job) = fourth(request)
      runtime.appShown(screen, foreground)
      runtime.chatShown(screen, true)
      every { selection.accepts(any(), true) } returns false
      runtime.detach(job)
      val turn = checkNotNull(runtime.takePendingRequest())
      val result = runtime.withTurn(turn) { h.engine.execute(turn.request, turn.token) }
      assertTrue(result.failure != null && result.conversationId < 0)
      assertTrue(db.conversations().abandonedDraftIds().isEmpty())
      assertNull(h.conversations.latest())
      runtime.deliverResult(turn, result)
      assertEquals(NewChat(key, "foto", failed = true), runtime.liveTrack.value.newChats.single())
      if (foreground) {
        assertEquals(ReplyBatch(listOf(key), setOf(key)), withTimeout(3_000) { runtime.replies.notices.first() })
        coVerify(exactly = 0) { notifications.showResult(any()) }
      } else coVerify(exactly = 1) { notifications.showResult(result.copy(conversationId = key)) }
      assertNull(takeBack(key))
      runtime.selectConversation(key)
      val draft = checkNotNull(takeBack(key))
      assertEquals("foto", draft.question)
      assertEquals(photo, draft.attachments.single())
      assertEquals("share", draft.source)
      assertNull(takeBack(key))
      assertTrue(runtime.liveTrack.value.newChats.isEmpty())
      assertTrue(runtime.replies.unread.value.isEmpty())
    } finally { db.close() }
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
    // La risposta cancellata era di una domanda già in Room: non c'è niente da restituire al campo.
    runtime.questionSaved(a.first.token)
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
    runtime.appShown(screen, true)
    runtime.chatShown(screen, true)
    runtime.selectConversation(7)
    assertFalse(runtime.notifyResult(question, result.copy(answer = null, cancelled = true)))
    assertTrue(runtime.replies.unread.value.isEmpty())
    assertFalse(runtime.notifyResult(question, result))
    assertEquals(setOf(9L), runtime.replies.unread.value)
    runtime.selectConversation(9)
    assertTrue(runtime.replies.unread.value.isEmpty())
    assertFalse(runtime.notifyResult(question, result))
    assertTrue(runtime.replies.unread.value.isEmpty())
    runtime.appShown(screen, false)
    assertTrue(runtime.notifyResult(question, result))
  }

  @Test fun savedPreflightFailureNotifies() = runBlocking {
    coEvery { repository.conversation(9) } returns mockk(relaxed = true)
    coEvery { repository.isUtilityOnly(9) } returns false
    runtime.appShown(screen, false)
    send(9)
    val (turn, job) = next(9)
    runtime.detach(job)
    val failed = ExecutionResult(-1, turn.request.question, null, FailureKind.NETWORK, false)
    runtime.deliverResult(turn, failed)
    assertEquals(setOf(9L), runtime.replies.unread.value)
    coVerify(exactly = 1) { notifications.showResult(failed.copy(conversationId = 9)) }
  }

  /** Il motore vero, con Room in memoria, sopra il runtime di queste prove. */
  private fun withEngine(search: PampaiSearchEngine? = null, block: suspend kotlinx.coroutines.CoroutineScope.(HistoryHarness) -> Unit) = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val h = HistoryHarness(context, db, runtime.scope, liveRuntime = runtime, search = search)
      coEvery { budgets.foreground<Unit>(any(), "preflight", any()) } coAnswers { thirdArg<suspend () -> Unit>()() }
      every { selection.accepts(any(), any()) } returns true
      coEvery { repository.replayContext(any(), any(), any()) } coAnswers {
        h.conversations.replayContext(firstArg(), secondArg(), thirdArg())
      }
      coEvery { repository.conversation(any()) } coAnswers { h.conversations.conversation(firstArg()) }
      coEvery { repository.isUtilityOnly(any()) } returns false
      block(h)
    } finally { db.close() }
  }

  private suspend fun HistoryHarness.savedChat(): Long {
    val id = conversations.createConversation("Vecchia", 1)
    val turn = conversations.startTurn(id, Anchor.Continue, "Prima", AskMode.TEXT, emptyList(), 2)
    conversations.complete(turn.assistantId, "Fatto", emptyList())
    return id
  }

  /** Come il servizio: prende la domanda, la esegue col motore vero e consegna il risultato. */
  private suspend fun HistoryHarness.serve(): ExecutionResult {
    val turn = checkNotNull(runtime.takePendingRequest())
    val result = runtime.withTurn(turn) { engine.execute(turn.request, turn.token) }
    runtime.deliverResult(turn, result)
    return result
  }

  private suspend fun HistoryHarness.texts(id: Long) = conversations.observeMessages(id).first().map { it.text }

  private val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", byteArrayOf(1, 2))

  @Test fun savedFailuresWaitInTheirChat() = savedFailures(true)
  @Test fun savedFailuresPostNotification() = savedFailures(false)
  @Test fun commandChatFailureIsAnnounced() = savedFailures(true, utility = true)

  private fun savedFailures(foreground: Boolean, utility: Boolean = false) = withEngine { h ->
    val id = h.savedChat()
    coEvery { repository.isUtilityOnly(id) } returns utility
    runtime.selectConversation(id)
    val first = AssistantRequest(id, "prima", AskMode.TEXT, listOf(photo), deep = true, source = "share")
    runtime.submit(first)
    runtime.submit(AssistantRequest(id, "seconda", AskMode.TEXT, listOf(photo)))
    runtime.selectConversation(null)
    runtime.appShown(screen, foreground)
    runtime.chatShown(screen, true)
    every { selection.accepts(any(), true) } returns false
    val results = List(2) { h.serve() }
    assertTrue(results.all { it.conversationId == -1L && it.failure != null })
    assertEquals(setOf(id), runtime.replies.unread.value)
    if (foreground) assertEquals(ReplyBatch(listOf(id), setOf(id)), withTimeout(3_000) { runtime.replies.notices.first() })
    else coVerify(exactly = 1) { notifications.showResult(match { it.conversationId == id && it.question == "prima" }) }
    assertEquals(listOf(NewChat(id, "prima", failed = true)), runtime.liveTrack.value.newChats)
    assertNull(takeBack(id))
    runtime.selectConversation(id)
    assertEquals(listOf("prima", "seconda"), unsent)
    val back = List(2) { checkNotNull(takeBack(id)) }
    assertEquals(listOf("prima", "seconda"), back.map { it.question })
    assertEquals(first.attachments, back.first().attachments)
    assertTrue(back.first().deep)
    assertEquals("share", back.first().source)
    assertNull(takeBack(id))
    assertEquals(AssistantState.Idle, runtime.state.value)
    assertEquals(listOf("Prima", "Fatto"), h.texts(id))
  }

  @Test fun secondToolInTheGroupBlocksOnlyThisTurnsRetry() = withEngine { h ->
    val id = h.savedChat()
    runtime.selectConversation(id)
    h.pampai = h.pampai.copy(followUps = true)
    h.streamHandler = {
      if (h.streamRequests.size > 1) throw AiError.RateLimited(75.0, RateLimitInfo.EMPTY, message = "Rate limit on requests per minute")
      listOf(
        ChatDelta.ToolCallPart(0, "leggi", "impostazioni_pampai", """{"sezione":"chat"}"""),
        ChatDelta.ToolCallPart(1, "cambia", "imposta", """{"chiave":"suggerimenti","valore":"off"}"""),
        ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY),
      )
    }
    runtime.submit(AssistantRequest(id, "Leggi le impostazioni e spegni i suggerimenti", AskMode.TEXT))
    val result = h.serve()
    assertEquals(FailureKind.RATE_LIMITED, result.failure)
    assertEquals(dev.pampa.pampai.core.assistant.chat.AriaFailureCase.LIMIT_SHORT, result.failureCase)
    assertEquals(75, result.retryAfterSec)
    assertFalse(h.pampai.followUps)
    assertTrue(h.conversations.observeMessages(id).first().last().memoryNotices.any { it.isSettingChange })
    assertTrue(runtime.liveTrack.value.live is AssistantState.Failed)
    assertTrue(runtime.liveTrack.value.blocksAutoRetry)
    runtime.submit(AssistantRequest(id, "Altra domanda", AskMode.TEXT))
    assertFalse(runtime.liveTrack.value.blocksAutoRetry)
    runtime.cancel()
  }

  @Test fun failedWriteKeepsQuestion() = diskFailure("messages")
  @Test fun failedBudgetKeepsQuestion() = diskFailure("aria_foreground")

  private fun diskFailure(table: String) = withEngine { h ->
    val id = h.savedChat()
    h.db.openHelper.writableDatabase.execSQL(
      "CREATE TEMP TRIGGER guasto BEFORE INSERT ON $table BEGIN SELECT RAISE(ABORT, 'disco di prova'); END")
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "domanda", AskMode.TEXT))
    assertTrue(h.serve().failure != null)
    assertEquals("domanda", takeBack(id)?.question)
    assertEquals(listOf("Prima", "Fatto"), h.texts(id))
  }

  @Test fun deletedChatDropsItsUnsent() = withEngine { h ->
    val id = h.savedChat()
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "foto", AskMode.TEXT, listOf(photo)))
    every { selection.accepts(any(), true) } returns false
    h.serve()
    assertEquals(listOf("foto"), unsent)
    runtime.cancelBeforeDelete(id)
    assertTrue(unsent.isEmpty())
  }

  @Test fun regenerateNeverBecomesBubble() = withEngine { h ->
    val id = h.savedChat()
    val answer = h.conversations.observeMessages(id).first().last()
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "Prima", AskMode.TEXT, anchor = Anchor.Regenerate(answer.id)))
    every { selection.accepts(any(), any()) } returns false
    assertTrue(h.serve().failure != null)
    assertTrue(unsent.isEmpty())
  }

  @Test fun deletedChatGetsNoNotice() = runBlocking {
    coEvery { repository.conversation(9) } returns null
    runtime.appShown(screen, false)
    send(9)
    val (turn, job) = next(9)
    runtime.detach(job)
    runtime.deliverResult(turn, ExecutionResult(-1, "chat 9", null, FailureKind.NETWORK, false))
    runtime.deliverResult(turn, ExecutionResult(9, "chat 9", "risposta", null, false))
    assertTrue(runtime.replies.unread.value.isEmpty())
    coVerify(exactly = 0) { notifications.showResult(any()) }
  }

  @Test fun stopBeforeSaveInNewChat() = stopBeforeSave(false)
  @Test fun stopBeforeSaveInSavedChat() = stopBeforeSave(true)

  private fun stopBeforeSave(saved: Boolean) = withEngine { h ->
    val id = if (saved) h.savedChat() else null
    val checking = CompletableDeferred<Unit>()
    coEvery { budgets.foreground<Unit>(any(), "preflight", any()) } coAnswers { checking.complete(Unit); awaitCancellation() }
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "domanda", AskMode.TEXT, listOf(photo)))
    runtime.submit(AssistantRequest(id, "dopo", AskMode.TEXT))
    val run = async { h.serve() }
    withTimeout(5_000) { checking.await() }
    runtime.cancel()
    // Le bolle ci sono subito, prima ancora che il posto si chiuda, e la risposta di prima non si tocca.
    assertEquals(listOf("domanda", "dopo"), unsent)
    assertEquals(AssistantState.Idle, runtime.state.value)
    assertTrue(withTimeout(5_000) { run.await() }.cancelled)
    val left = runtime.liveTrack.value.unsent
    assertEquals(listOf("domanda", "dopo"), left.map { it.request.question })
    assertTrue(left.all { it.ended is AssistantState.Cancelled })
    assertEquals(photo, left.first().request.attachments.single())
    assertEquals(AssistantState.Idle, runtime.state.value)
    if (id == null) assertNull(h.conversations.latest())
    else assertEquals(listOf("Prima", "Fatto"), h.texts(id))
  }

  @Test fun stopWhileSavingInNewChat() = stopWhileSaving(false)
  @Test fun stopWhileSavingInSavedChat() = stopWhileSaving(true)

  /** «Ferma» durante l'indicizzazione: la domanda è già in Room, quindi resta lì con i suoi file e la risposta si chiude. */
  private fun stopWhileSaving(saved: Boolean) {
    val search = mockk<PampaiSearchEngine>(relaxed = true)
    withEngine(search) { h ->
      val old = if (saved) h.savedChat() else null
      val indexing = CompletableDeferred<Unit>()
      val release = CompletableDeferred<Unit>()
      coEvery { search.indexMessage(any()) } coAnswers { indexing.complete(Unit); release.await() }
      runtime.selectConversation(old)
      runtime.submit(AssistantRequest(old, "domanda", AskMode.TEXT, listOf(photo)))
      runtime.submit(AssistantRequest(old, "dopo", AskMode.TEXT))
      val run = async { h.serve() }
      withTimeout(5_000) { indexing.await() }
      runtime.cancel()
      release.complete(Unit)
      assertTrue(withTimeout(5_000) { run.await() }.cancelled)
      assertEquals(listOf("dopo"), unsent)
      val id = checkNotNull(old ?: h.conversations.latest()?.id)
      assertEquals(id, runtime.activeConversationId.value)
      val messages = h.conversations.observeMessages(id).first()
      val asked = messages.single { it.text == "domanda" }
      assertTrue(java.io.File(asked.attachments.single().path).exists())
      assertEquals(MessageStatus.CANCELLED, messages.last().status)
    }
  }

  /**
   * Room chiude il suo lavoro un attimo dopo la transazione. Se «Ferma» è arrivato, il blocco non annullabile esce allora con
   * l'annullamento: la chat nuova deve avere già il suo id. Qui quel lavoro resta aperto apposta.
   */
  @Test fun stopAtEndOfSaveStillBindsId() {
    val search = mockk<PampaiSearchEngine>(relaxed = true)
    withEngine(search) { h ->
      coEvery { search.indexMessage(any()) } coAnswers {
        kotlinx.coroutines.CoroutineScope(currentCoroutineContext()).launch { delay(50) }
        runtime.cancel()
      }
      runtime.selectConversation(null)
      runtime.submit(AssistantRequest(null, "domanda", AskMode.TEXT))
      assertTrue(withTimeout(5_000) { h.serve() }.cancelled)
      val id = checkNotNull(h.conversations.latest()?.id)
      assertEquals(id, runtime.activeConversationId.value)
      assertEquals(listOf("domanda", ""), h.texts(id))
    }
  }

  /** Al modello arrivano le foto della domanda di prima e quelle aggiunte alla modifica. */
  @Test fun editSendsOldAndNewPhotos() = withEngine { h ->
    val id = h.conversations.createConversation("Foto", 1)
    val asked = h.conversations.startTurn(id, Anchor.Continue, "Prima", AskMode.TEXT, listOf(photo), 2)
    h.conversations.complete(asked.assistantId, "Fatto", emptyList())
    runtime.selectConversation(id)
    val added = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "nuova.jpg", byteArrayOf(3, 4, 5))
    runtime.submit(AssistantRequest(id, "Prima corretta", AskMode.TEXT, listOf(added), anchor = Anchor.Edit(asked.questionId)))
    assertEquals("Risposta di prova.", h.serve().answer)
    val sent = h.askInputs.last().attachments.filterIsInstance<dev.antigravity.fluidengine.ai.provider.ContentPart.Image>()
    assertEquals(listOf(2, 3), sent.map { it.bytes.size })
  }

  @Test fun stopWhileSavingKeepsEdit() = stoppedEdit("salva")

  @Test fun review5EditThenRegenerateAndSend() = withEngine { h ->
    val id = h.savedChat()
    val first = h.conversations.observeMessages(id).first().first()
    val reached = CompletableDeferred<Unit>()
    h.streamFlow = { kotlinx.coroutines.flow.flow { reached.complete(Unit); awaitCancellation() } }
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "Domanda corretta", AskMode.TEXT, anchor = Anchor.Edit(first.id)))
    val run = async { h.serve() }
    withTimeout(15_000) { reached.await() }
    runtime.cancelAll()
    assertTrue(withTimeout(10_000) { run.await() }.cancelled)
    val stopped = h.conversations.observeMessages(id).first().last()
    assertEquals(dev.pampa.pampai.core.assistant.db.MessageStatus.CANCELLED, stopped.status)
    assertTrue(unsent.isEmpty())
    h.streamFlow = null
    runtime.submit(AssistantRequest(id, "Domanda corretta", AskMode.TEXT, anchor = Anchor.Regenerate(stopped.id)))
    assertTrue(withTimeout(15_000) { h.serve() }.answer != null)
    runtime.submit(AssistantRequest(id, "E dopo?", AskMode.TEXT))
    assertTrue(withTimeout(15_000) { h.serve() }.answer != null)
    assertEquals(listOf("Prima", "Domanda corretta", "E dopo?"), h.db.messages().listByConversation(id).filter { it.role == "USER" }.map { it.text })
    assertTrue(unsent.isEmpty())
  }
  @Test fun stopWhileThinkingKeepsEdit() = stoppedEdit("pensa")
  @Test fun stopAfterTextKeepsEdit() = stoppedEdit("scrive")

  /** In qualunque momento si fermi, la domanda corretta resta nella chat con la sua risposta fermata, e in un posto solo: niente bolla. */
  private fun stoppedEdit(moment: String) {
    val search = mockk<PampaiSearchEngine>(relaxed = true)
    withEngine(search) { h ->
      val id = h.savedChat()
      val asked = h.conversations.observeMessages(id).first().first()
      val reached = CompletableDeferred<Unit>()
      val release = CompletableDeferred<Unit>()
      if (moment == "salva") coEvery { search.indexMessage(any()) } coAnswers { reached.complete(Unit); release.await() }
      h.streamFlow = {
        kotlinx.coroutines.flow.flow {
          while (moment == "scrive") {
            emit(HistoryHarness.text("Comincio a rispondere. "))
            delay(20)
          }
          reached.complete(Unit)
          awaitCancellation()
        }
      }
      runtime.selectConversation(id)
      runtime.submit(AssistantRequest(id, "Prima corretta", AskMode.TEXT, anchor = Anchor.Edit(asked.id), forceWebSearch = true))
      val run = async { h.serve() }
      if (moment == "scrive") withTimeout(5_000) { runtime.state.first { it is AssistantState.Answering } }
      else withTimeout(5_000) { reached.await() }
      runtime.cancel()
      release.complete(Unit)
      assertTrue(withTimeout(5_000) { run.await() }.cancelled)
      assertNull(takeBack(id))
      val (question, answer) = h.conversations.observeMessages(id).first()
      assertEquals("Prima corretta", question.text)
      assertEquals(dev.pampa.pampai.core.assistant.db.MessageStatus.CANCELLED, answer.status)
      if (moment != "scrive") assertEquals("", answer.text)
      assertEquals("la domanda di prima resta fra le versioni", listOf("Prima", "Prima corretta"),
        h.db.messages().listByConversation(id).filter { it.role == "USER" }.map { it.text })
    }
  }

  /** Dalla quarta revisione: il servizio si interrompe mentre Aria pensa a una modifica, e poi Android chiude l'app. La domanda corretta e' su disco. */
  @Test fun serviceStopKeepsTheEditAfterReopen() = runBlocking {
    val name = "modifica-interrotta.db"
    context.deleteDatabase(name)
    fun openDb() = androidx.room.Room.databaseBuilder(context, PampaiDatabase::class.java, name).build()
    var db = openDb()
    try {
      val h = HistoryHarness(context, db, runtime.scope, liveRuntime = runtime)
      coEvery { budgets.foreground<Unit>(any(), "preflight", any()) } coAnswers { thirdArg<suspend () -> Unit>()() }
      every { selection.accepts(any(), any()) } returns true
      coEvery { repository.replayContext(any(), any(), any()) } coAnswers { h.conversations.replayContext(firstArg(), secondArg(), thirdArg()) }
      coEvery { repository.conversation(any()) } coAnswers { h.conversations.conversation(firstArg()) }
      coEvery { repository.isUtilityOnly(any()) } returns false
      val id = h.savedChat()
      val first = h.conversations.observeMessages(id).first().first()
      val edit = "Nella scaletta di prova aggiungi il capitolo sulle conchiglie"
      val thinking = CompletableDeferred<Unit>()
      h.streamFlow = { kotlinx.coroutines.flow.flow { thinking.complete(Unit); awaitCancellation() } }
      runtime.selectConversation(id)
      runtime.submit(AssistantRequest(id, edit, AskMode.TEXT, listOf(photo), anchor = Anchor.Edit(first.id)))
      val run = async { h.serve() }
      withTimeout(15_000) { thinking.await() }
      // Come il servizio quando scade il suo tempo o viene distrutto.
      runtime.cancelAll()
      assertTrue(withTimeout(10_000) { run.await() }.cancelled)
      assertTrue("in un posto solo", unsent.isEmpty())
      db.close()
      db = openDb()
      val rows = db.messages().listByConversation(id)
      assertEquals(listOf("Prima", "Fatto", edit, ""), rows.map { it.text })
      assertEquals(1, db.attachments().listByMessage(rows[2].id).size)
    } finally { db.close() }
  }

  @Test fun stopThenFailedWriteInSavedChat() = stopThenFailedWrite(true)
  @Test fun stopThenFailedWriteInNewChat() = stopThenFailedWrite(false)

  /** Room occupata, «Ferma», poi la scrittura non riesce: la domanda non è da nessuna parte, quindi è «Non inviata». */
  private fun stopThenFailedWrite(saved: Boolean) = withEngine { h ->
    val old = if (saved) h.savedChat() else null
    h.db.openHelper.writableDatabase.execSQL(
      "CREATE TEMP TRIGGER guasto BEFORE INSERT ON messages BEGIN SELECT RAISE(ABORT, 'disco di prova'); END")
    val release = CompletableDeferred<Unit>()
    coEvery { selection.bindConversation(any(), any(), any()) } coAnswers {
      val busy = CompletableDeferred<Unit>()
      runtime.scope.launch { h.db.withTransaction { busy.complete(Unit); release.await() } }
      busy.await()
    }
    runtime.selectConversation(old)
    val policy = ModelPolicy(ExactModel(dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ, "chat-finto"), null)
    runtime.submit(AssistantRequest(old, "domanda", AskMode.TEXT, listOf(photo), modelPolicy = policy))
    val key = checkNotNull(runtime.liveTrack.value.pageKey)
    val run = async { h.serve() }
    val turns = org.robolectric.util.ReflectionHelpers.getField<TurnQueue>(runtime, "turns")
    val token = checkNotNull(runtime.liveTrack.value.token)
    withTimeout(5_000) { while (turns.active(token)?.saving != true) delay(5) }
    runtime.cancel()
    assertTrue("non si sa ancora se è in Room", unsent.isEmpty())
    release.complete(Unit)
    withTimeout(5_000) { run.await() }
    assertEquals(listOf(NewChat(key, "domanda", failed = true)), runtime.liveTrack.value.newChats)
    val back = takeBack(key)
    assertEquals("domanda", back?.question)
    assertEquals(listOf(photo), back?.attachments)
    assertEquals(AssistantState.Idle, runtime.state.value)
    if (old != null) assertEquals(listOf("Prima", "Fatto"), h.texts(old)) else assertNull(h.conversations.latest())
  }

  @Test fun stopKeepsShownFailureInSavedChat() = stopAfterFailure(9)
  @Test fun stopKeepsShownFailureInNewChat() = stopAfterFailure(null)

  /** La domanda è già fallita ma il posto non è ancora chiuso: «Ferma» ferma quella in attesa e non copre l'errore. */
  private fun stopAfterFailure(id: Long?) {
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "prima", AskMode.TEXT))
    runtime.submit(AssistantRequest(id, "dopo", AskMode.TEXT))
    val key = checkNotNull(runtime.liveTrack.value.pageKey)
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    assertTrue(runtime.attach(turn.token, job))
    val failure = AssistantState.Failed("prima", FailureKind.NETWORK, null, null, null)
    runtime.publish(turn.token, failure)
    assertEquals(listOf("prima"), unsent)
    assertEquals(listOf("dopo"), runtime.liveTrack.value.queued.map { it.request.question })
    runtime.cancel()
    runtime.detach(job)
    val left = runtime.liveTrack.value.unsent
    assertEquals(key, runtime.liveTrack.value.pageKey)
    assertEquals(listOf("prima", "dopo"), left.map { it.request.question })
    assertEquals(failure, left.first().ended)
    assertTrue(left.last().ended is AssistantState.Cancelled)
    assertNull(runtime.takePendingRequest())
  }

  /** La domanda passa dal turno alla bolla in un passo solo: mai in due posti, mai in nessuno, e l'errore non va sulla risposta di prima. */
  @Test fun failureMovesQuestionAtOnce() = runBlocking {
    runtime.selectConversation(9)
    runtime.submit(AssistantRequest(9, "domanda", AskMode.TEXT))
    val (turn, job) = next(9)
    val places = mutableListOf<Int>()
    val page = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
      runtime.liveTrack.collect { places += it.unsent.size + (if (it.live?.isBusy == true) 1 else 0); assertFalse(it.live is AssistantState.Failed) }
    }
    runtime.publish(turn.token, AssistantState.Failed("domanda", FailureKind.NETWORK, null, null, null))
    assertEquals(AssistantState.Idle, runtime.state.value)
    runtime.detach(job)
    page.cancel()
    assertTrue("$places", places.all { it == 1 })
    assertEquals(listOf("domanda"), unsent)
  }

  private fun fail(id: Long?, request: AssistantRequest): QueuedRequest {
    runtime.selectConversation(id)
    runtime.submit(request)
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    runtime.attach(turn.token, job)
    runtime.publish(turn.token, AssistantState.Failed(request.question, FailureKind.NETWORK, null, null, null))
    runtime.detach(job)
    return runtime.liveTrack.value.unsent.last()
  }

  /** «Riprova» rimanda la stessa richiesta: testo, allegati, ancora, pillole, provenienza e modello. */
  @Test fun retrySendsTheSameRequest() {
    val policy = ModelPolicy(ExactModel(dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ, "chat-finto"), null)
    val request = AssistantRequest(9, "Prima corretta", AskMode.TEXT, listOf(photo), anchor = Anchor.Edit(4), plugin = "PRODUTTIVITA",
      deep = true, modelPolicy = policy, source = "share", forceWebSearch = true)
    val bubble = fail(9, request)
    assertEquals(request, bubble.request)
    io.mockk.clearMocks(notifications, answers = false)
    assertTrue(runtime.retry(bubble.token))
    io.mockk.verify(exactly = 1) { notifications.cancelResult(9) }
    assertTrue(unsent.isEmpty())
    assertTrue(runtime.state.value.isBusy)
    assertEquals(request, next(9).first.request)
    assertFalse("una volta sola", runtime.retry(bubble.token))
  }

  @Test fun refusedRetryKeepsTheBubble() {
    val bubble = fail(9, AssistantRequest(9, "domanda", AskMode.TEXT))
    refuseService = true
    assertFalse(runtime.retry(bubble.token))
    assertEquals(listOf("domanda"), unsent)
    assertEquals(0, runtime.runningCount.value)
    assertEquals(AssistantState.Idle, runtime.state.value)
    // La notifica dice che è rimasta, e porta a quella chat. Anche a una nuova, con la sua chiave.
    io.mockk.verify(exactly = 1) { notifications.showNotStarted("domanda", true, 9) }
    refuseService = false
    val fresh = fail(null, AssistantRequest(null, "nuova", AskMode.TEXT))
    refuseService = true
    assertFalse(runtime.retry(fresh.token))
    io.mockk.verify(exactly = 1) { notifications.showNotStarted("nuova", true, fresh.key) }
  }

  /** In una chat nuova la prima non parte e la seconda sì: la chat nasce con la seconda, e la bolla della prima la segue. */
  @Test fun bubbleFollowsItsChat() {
    val bubble = fail(null, AssistantRequest(null, "prima", AskMode.TEXT))
    runtime.submit(AssistantRequest(null, "seconda", AskMode.TEXT))
    assertEquals(listOf("prima"), unsent)
    assertEquals("seconda", runtime.liveTrack.value.newChats.single().title)
    val turn = checkNotNull(runtime.takePendingRequest())
    runtime.preparingConversation(44, turn.token)
    runtime.questionSaved(turn.token)
    runtime.setActiveConversation(44, Surface.APP, turn.token)
    assertEquals(listOf("prima"), unsent)
    assertEquals(NewChat(44, "prima", failed = true), runtime.liveTrack.value.newChats.single())
    assertTrue(runtime.retry(bubble.token))
    assertTrue(runtime.liveTrack.value.newChats.isEmpty())
    assertEquals(44L, runtime.activeConversationId.value)
    assertEquals(44L, runtime.liveTrack.value.queued.single().request.conversationId)
  }

  /** La X toglie e consegna insieme. Rimessa giù, la domanda torna nella sua chat anche se intanto ne è aperta un'altra. */
  @Test fun putBackReturnsToItsChat() {
    val bubble = fail(9, AssistantRequest(9, "domanda", AskMode.TEXT, listOf(photo)))
    val item = checkNotNull(runtime.unqueue(bubble.token))
    assertTrue(unsent.isEmpty())
    runtime.selectConversation(7)
    runtime.leftField(item.token, back = true)
    assertTrue(unsent.isEmpty())
    runtime.selectConversation(9)
    val back = runtime.liveTrack.value.unsent.single()
    assertEquals(item.request, back.request)
    assertEquals(bubble.ended, back.ended)
  }

  /** L'id arriva mentre la foto è nel campo. Il ritaglio cambia solo la foto ancora presente in quella domanda. */
  @Test fun heldCropFollowsBindingAndRejectsLateChanges() {
    val bubble = fail(null, AssistantRequest(null, "Foto", AskMode.TEXT, listOf(photo), deep = true, forceWebSearch = true))
    val item = checkNotNull(runtime.unqueue(bubble.token))
    runtime.submit(AssistantRequest(null, "Altra", AskMode.TEXT))
    val first = checkNotNull(runtime.takePendingRequest())
    runtime.setActiveConversation(11, Surface.APP, first.token)
    val crop = PendingAttachment(photo.kind, photo.mime, photo.name, byteArrayOf(3))
    val expected = item.request.copy(conversationId = 11L, attachments = listOf(crop))
    assertEquals(expected, runtime.changeHeldAttachment(item.token, photo, crop)?.request)
    assertNull(runtime.changeHeldAttachment(item.token, photo, null))
    assertEquals(expected, runtime.takenBack(item.token)?.request)
    runtime.leftField(item.token, back = true)
    assertNull(runtime.changeHeldAttachment(item.token, crop, photo))
    val back = runtime.liveTrack.value.unsent.single()
    assertEquals(expected, back.request)
    assertEquals(bubble.ended, back.ended)
    assertEquals(11L, back.key)
  }

  /** Cancellata la chat, una sua domanda ripresa con la X non può più tornare bolla. */
  @Test fun forgottenChatTakesHeldQuestions() = runBlocking {
    for (forget in listOf<suspend () -> Unit>({ runtime.forgetConversation(9) }, { runtime.cancelBeforeDelete(9) }, { runtime.cancelAllBeforeDelete() })) {
      val token = fail(9, AssistantRequest(9, "domanda", AskMode.TEXT)).token
      assertNotNull(runtime.unqueue(token))
      assertNotNull(runtime.takenBack(token))
      forget()
      assertNull(runtime.takenBack(token))
      runtime.leftField(token, back = true)
      assertTrue(unsent.isEmpty())
      assertTrue(runtime.liveTrack.value.newChats.isEmpty())
    }
  }

  /** «Elimina» toglie solo la domanda che la riga mostra. Quella dopo prende il suo posto, e la sua chat resta. */
  @Test fun deletedRowTakesOneQuestion() {
    fail(null, AssistantRequest(null, "prima", AskMode.TEXT))
    fail(runtime.liveTrack.value.pageKey, AssistantRequest(null, "seconda", AskMode.TEXT))
    val row = runtime.liveTrack.value.newChats.single()
    io.mockk.clearMocks(notifications, answers = false)
    runtime.deleteUnsent(row)
    io.mockk.verify(exactly = 1) { notifications.cancelResult(row.key) }
    val next = runtime.liveTrack.value.newChats.single()
    assertEquals(row.key, next.key)
    assertEquals(setOf("prima", "seconda"), setOf(row.title, next.title))
    runtime.deleteUnsent(row)
    assertEquals("la stessa riga due volte non tocca l'altra", listOf(next), runtime.liveTrack.value.newChats)
    runtime.deleteUnsent(next)
    assertTrue(runtime.liveTrack.value.newChats.isEmpty())
  }

  /** Nel pop-up e con «Rigenera» non c'è una bolla: il rifiuto di Android si vede come errore. */
  @Test fun refusedWithoutBubbleShowsError() {
    refuseService = true
    send(5, surface = Surface.SESSION)
    assertTrue(runtime.sessionState.value is AssistantState.Failed)
    runtime.selectConversation(9)
    runtime.submit(AssistantRequest(9, "domanda", AskMode.TEXT, anchor = Anchor.Regenerate(1)))
    assertTrue(unsent.isEmpty())
    assertTrue(runtime.state.value is AssistantState.Failed)
  }

  /** Anche una temporanea tiene la sua domanda finché è aperta. Lasciata, non ne resta niente. */
  @Test fun temporaryBubbleEndsWithItsChat() {
    fail(null, AssistantRequest(null, "segreta", AskMode.TEXT, temporary = true))
    val key = checkNotNull(runtime.liveTrack.value.pageKey)
    assertEquals(listOf("segreta"), unsent)
    assertTrue(runtime.liveTrack.value.newChats.isEmpty())
    runtime.selectConversation(9)
    assertNull(runtime.resolveChat(key))
  }

  /** Lo stesso se la domanda è ancora nel campo quando la pagina cambia. */
  @Test fun temporaryHeldQuestionEndsToo() {
    val token = fail(null, AssistantRequest(null, "segreta", AskMode.TEXT, temporary = true)).token
    assertNotNull(runtime.unqueue(token))
    runtime.selectConversation(9)
    assertNull(runtime.takenBack(token))
  }

  /** Chi vede l'id nuovo della chat sa già di quale pagina è. */
  @Test fun newIdArrivesAfterItsTrack() = runBlocking {
    runtime.submit(AssistantRequest(null, "prima", AskMode.TEXT))
    val turn = checkNotNull(runtime.takePendingRequest())
    val known = mutableListOf<Long?>()
    val page = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
      runtime.activeConversationId.collect { if (it != null) known += runtime.liveTrack.value.app }
    }
    runtime.setActiveConversation(44, Surface.APP, turn.token)
    page.cancel()
    assertEquals(listOf<Long?>(44), known)
  }

  /** Android rifiuta il servizio: il campo tiene la domanda, e non ne torna una seconda copia. */
  @Test fun refusedServiceLeavesOneCopy() {
    runtime.selectConversation(9)
    refuseService = true
    assertFalse(runtime.submitIfCurrent(AssistantRequest(9, "domanda", AskMode.TEXT), runtime.requestGeneration))
    assertEquals(0, runtime.runningCount.value)
    assertTrue(unsent.isEmpty())
  }

  /** Un errore fuori dal turno dopo il salvataggio non dice «non partita»: la domanda è nella chat. */
  @Test fun errorAfterSaveIsNotUnsent() {
    runtime.selectConversation(9)
    runtime.submit(AssistantRequest(9, "domanda", AskMode.TEXT))
    val (turn, job) = next(9)
    runtime.preparingConversation(9, turn.token)
    runtime.questionSaved(turn.token)
    assertFalse(runtime.failUnsaved(turn.token))
    assertTrue(runtime.state.value.isBusy)
    runtime.detach(job)
    assertTrue(unsent.isEmpty())
  }

  @Test fun deletedChatClearsItsNotification() = runBlocking {
    runtime.cancelBeforeDelete(9)
    verify(exactly = 1) { notifications.cancelResult(9) }
    verify(exactly = 0) { notifications.cancelResult(8) }
  }

  @Test fun delayedCleanupLeavesNewSelectionsAndUnsentQuestions() = withEngine { h ->
    val old = h.savedChat()
    val cleanup = h.engine.settingChanges.cleanup
    val chosen = cleanup.historyIds()
    val born = h.savedChat()
    runtime.selectConversation(born)
    runtime.selectSessionConversation(born)
    runtime.submit(AssistantRequest(born, "Nuova domanda", AskMode.TEXT))
    runtime.cancel()
    assertEquals(listOf("Nuova domanda"), unsent)
    cleanup.deleteAll(chosen)
    assertNull(h.conversations.conversation(old))
    assertEquals(born, runtime.activeConversationId.value)
    assertEquals(born, runtime.sessionConversationId.value)
    assertEquals(listOf("Nuova domanda"), unsent)
    assertEquals(listOf("Prima", "Fatto"), h.texts(born))
    verify(exactly = 0) { selection.forget(born) }
  }

  /** «Elimina tutte»: spariscono le notifiche delle chat salvate e quelle delle domande mai partite. */
  @Test fun deleteAllClearsNotifications() = withEngine { h ->
    val ids = List(2) { h.savedChat() }
    runtime.selectConversation(null)
    runtime.submit(AssistantRequest(null, "prova", AskMode.TEXT))
    val key = checkNotNull(runtime.liveTrack.value.pageKey)
    runtime.selectConversation(ids.first())
    runtime.selectSessionConversation(ids.last())
    every { selection.accepts(any(), any()) } returns false
    coEvery { budgets.foreground<Unit>(any(), "preflight", any()) } throws IllegalStateException("guasto di prova")
    h.serve()
    io.mockk.clearMocks(notifications, answers = false)
    h.engine.settingChanges.cleanup.run { deleteAll(historyIds()) }
    assertNull(runtime.activeConversationId.value)
    assertNull(runtime.sessionConversationId.value)
    (ids + key).forEach { verify(atLeast = 1) { notifications.cancelResult(it) } }
  }

  /**
   * Quante domande la conferma di «Elimina tutto» deve dire: quelle che non sono ancora in Room, ovunque stiano. La conferma di
   * Aria non conta quelle delle chat nuove già in partenza: cancellando la cronologia restano.
   */
  @Test fun deleteAllCountsWhatIsNotSaved() = withEngine { h ->
    val id = h.savedChat()
    val answer = h.conversations.observeMessages(id).first().last().id
    val cleanup = h.engine.settingChanges.cleanup
    fun counts() = runtime.liveTrack.value.outsideRoom to cleanup.unsentQuestions()
    assertEquals(0 to 0, counts())
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "Fermata", AskMode.TEXT))
    runtime.cancel()
    assertEquals("una bolla", 1 to 1, counts())
    assertNotNull(takeBack(id))
    assertEquals("ripresa nel campo", 1 to 1, counts())
    runtime.submit(AssistantRequest(id, "In partenza", AskMode.TEXT))
    assertEquals(2 to 1, counts())
    runtime.submit(AssistantRequest(id, "In coda", AskMode.TEXT))
    runtime.submit(AssistantRequest(id, "Prima", AskMode.TEXT, anchor = Anchor.Regenerate(answer)))
    assertEquals("«Rigenera» non è una domanda in più", 3 to 2, counts())
    runtime.selectConversation(null)
    runtime.submit(AssistantRequest(null, "In un'altra chat", AskMode.TEXT))
    assertEquals(4 to 2, counts())
    assertNotNull(h.serve().answer)
    assertEquals("la prima adesso è in Room", 3 to 1, counts())
    cleanup.deleteAll(cleanup.historyIds())
    assertEquals(0, cleanup.unsentQuestions())
    assertTrue(runtime.liveTrack.value.newChats.any { it.title == "In un'altra chat" })
    runtime.cancelAllBeforeDelete()
    assertEquals(0 to 0, counts())
    // Appena è scritta non è più da contare, anche se Aria sta ancora pensando.
    runtime.submit(AssistantRequest(null, "Nuova", AskMode.TEXT))
    assertEquals(1 to 0, counts())
    runtime.questionSaved(checkNotNull(runtime.takePendingRequest()).token)
    assertEquals(0 to 0, counts())
  }

  /** Cancellare la chat mentre Aria pensa a una modifica: di una chat che non c'è più non resta una bolla. */
  @Test fun deletedChatDropsStoppedEdit() = deletedWhileEditing(all = false)
  @Test fun deleteAllDropsStoppedEdit() = deletedWhileEditing(all = true)

  private fun deletedWhileEditing(all: Boolean) = withEngine { h ->
    val id = h.savedChat()
    val asked = h.conversations.observeMessages(id).first().first()
    val thinking = CompletableDeferred<Unit>()
    h.streamFlow = { kotlinx.coroutines.flow.flow { thinking.complete(Unit); awaitCancellation() } }
    runtime.selectConversation(id)
    runtime.submit(AssistantRequest(id, "Prima corretta", AskMode.TEXT, anchor = Anchor.Edit(asked.id)))
    val run = async { h.serve() }
    withTimeout(5_000) { thinking.await() }
    var seen = false
    val page = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
      runtime.liveTrack.collect { if (it.unsent.isNotEmpty()) seen = true }
    }
    withTimeout(5_000) { if (all) runtime.cancelAllBeforeDelete() else runtime.cancelBeforeDelete(id) }
    run.await()
    page.cancel()
    assertFalse(seen)
  }

  /** Diventa una bolla solo quello che non è in Room, anche se «Ferma» arriva un attimo prima della scrittura. */
  @Test fun stopBeforeWriteNeverSavesToo() {
    runtime.submit(AssistantRequest(null, "domanda", AskMode.TEXT))
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    runtime.attach(turn.token, job)
    runtime.cancel()
    assertEquals(listOf("domanda"), unsent)
    assertTrue(job.isCancelled)
    assertTrue(runCatching { runtime.preparingConversation(44, turn.token) }
      .exceptionOrNull() is kotlinx.coroutines.CancellationException)
  }

  @Test fun lateDictationLeavesNewOneOpen() = runBlocking {
    val second = CompletableDeferred<Unit>()
    var listens = 0
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers {
      if (listens++ > 0) { second.complete(Unit); awaitCancellation() }
      SttResult("bozza", SttSource.SYSTEM, 1.0)
    }
    // La seconda dettatura parte mentre la prima consegna il testo: la chiusura della prima non la tocca.
    assertTrue(runtime.startDictation(onResult = { assertTrue(runtime.startDictation(onResult = { fail() })) }))
    withTimeout(5_000) { second.await() }
    assertTrue(runtime.sessionState.value is AssistantState.Listening)
    runtime.cancelListening()
  }

  @Test fun ariaClearsUnsentAndUnread() = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val h = HistoryHarness(context, db, runtime.scope, liveRuntime = runtime)
      runtime.submit(AssistantRequest(null, "prova", AskMode.TEXT))
      val turn = checkNotNull(runtime.takePendingRequest())
      val job = Job()
      runtime.attach(turn.token, job)
      runtime.publish(turn.token, AssistantState.Failed("prova", FailureKind.NETWORK, null, null, null))
      runtime.detach(job)
      val key = runtime.liveTrack.value.newChats.single { it.failed }.key
      runtime.deliverResult(turn, ExecutionResult(-1, "prova", null, FailureKind.NETWORK, false))
      assertEquals(setOf(key), runtime.replies.unread.value)
      h.engine.settingChanges.cleanup.run { deleteAll(historyIds()) }
      assertTrue(runtime.liveTrack.value.newChats.isEmpty())
      assertTrue(runtime.replies.unread.value.isEmpty())
      assertNull(runtime.resolveChat(key))
    } finally { db.close() }
  }

  @Test fun failedOtherChatNotifiesOnce() = runBlocking {
    coEvery { repository.conversation(9) } returns mockk(relaxed = true)
    coEvery { repository.isUtilityOnly(9) } returns false
    runtime.appShown(screen, true)
    runtime.chatShown(screen, true)
    runtime.selectConversation(7)
    val notice = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { runtime.replies.notices.first() }
    val failed = ExecutionResult(9, "test", null, FailureKind.NETWORK, false)
    assertFalse(runtime.notifyResult(AssistantRequest(9, "test", AskMode.TEXT), failed))
    assertEquals(setOf(9L), runtime.replies.unread.value)
    assertEquals(ReplyBatch(listOf(9L), setOf(9L)), withTimeout(3_000) { notice.await() })
    runtime.selectConversation(9)
    assertTrue(runtime.replies.unread.value.isEmpty())
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  @Test fun leavingDuringBatchPostsSystemResult() = runTest {
    coEvery { repository.conversation(9) } returns mockk(relaxed = true)
    coEvery { repository.isUtilityOnly(9) } returns false
    runtime.appShown(screen, true)
    val result = ExecutionResult(9, "test", "risposta", null, false)
    val inbox = ReplyInbox(this) { runtime.appInForeground }
    assertFalse(runtime.notifyResult(AssistantRequest(9, "test", AskMode.TEXT), result, inbox))
    testScheduler.advanceTimeBy(399)
    coVerify(exactly = 0) { notifications.showResult(any()) }
    runtime.appShown(screen, false)
    testScheduler.advanceUntilIdle()
    coVerify(exactly = 1) { notifications.showResult(result) }
  }

  @Test fun appVoiceReplyLeavesPopupFree() {
    send(1, mode = AskMode.VOICE)
    val app = next(1)
    assertFalse(runtime.sessionBusy)
    val popup = AssistantRequest(2, "pop-up", AskMode.TEXT, surface = Surface.SESSION)
    assertTrue(runtime.submitIfCurrent(popup, runtime.sessionGeneration, replaceBusy = false))
    next(2)
    assertTrue(app.second.isActive)
  }

  private val done = AssistantState.Done("prova", "Finito.", emptyList(),
    dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ, AskMode.VOICE, null, emptyList(), 100)

  @Test fun writtenQuestionStopsOwnReading() = checkReading(Surface.APP)
  @Test fun popupTextStopsOwnReading() = checkReading(Surface.SESSION)

  private fun checkReading(surface: Surface) {
    runtime.submit(AssistantRequest(null, "prova", AskMode.VOICE, surface = surface))
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    runtime.attach(turn.token, job)
    runtime.setActiveConversation(11, surface, turn.token)
    runtime.publish(turn.token, done)
    runtime.detach(job)
    verify(timeout = 5_000) { speaker.speakNewSentences("Finito.", true, any()) }
    io.mockk.clearMocks(speaker, answers = false)
    send(12)
    verify(exactly = 0) { speaker.stop() }
    send(11, surface = surface)
    verify(exactly = 1) { speaker.stop() }
  }

  @Test fun dictationStopsPreviousVoice() = successfulDictation(false)
  @Test fun redirectedDictationStopsVoice() = successfulDictation(true)

  private fun successfulDictation(redirect: Boolean) = runBlocking {
    send(1, mode = AskMode.VOICE)
    val (turn, _) = next(1)
    val partial = AssistantState.Answering("prova", "Inizio.", dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ)
    runtime.publish(turn.token, partial)
    verify(timeout = 5_000) { speaker.speakNewSentences("Inizio.", false, any()) }
    val heard = CompletableDeferred<SttResult>()
    val draft = CompletableDeferred<String>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers { heard.await() }
    if (redirect) {
      runtime.startListening(null, Surface.SESSION)
      assertTrue(runtime.promoteListeningToDictation(onResult = { draft.complete(it) }))
    } else assertTrue(runtime.startDictation(onResult = { draft.complete(it) }))
    val resumed = CompletableDeferred<Unit>()
    every { speaker.speakNewSentences(any(), any(), any()) } answers { resumed.complete(Unit); Unit }
    heard.complete(SttResult("bozza", SttSource.SYSTEM, 1.0))
    withTimeout(5_000) {
      assertEquals("bozza", draft.await())
      runtime.sessionState.first { it == AssistantState.Idle }
    }
    assertTrue(runtime.publish(turn.token, done))
    assertNull(kotlinx.coroutines.withTimeoutOrNull(1_000) { resumed.await() })
  }

  @Test fun emptyDictationRestoresVoice() = runBlocking {
    send(1, mode = AskMode.VOICE)
    val turn = next(1)
    coEvery { stt.listen(any(), any(), any(), any()) } returns null
    assertTrue(runtime.startDictation(onResult = { fail() }))
    withTimeout(5_000) { runtime.sessionState.first { it == AssistantState.Idle } }
    runtime.publish(turn.first.token, done)
    verify(timeout = 5_000) { speaker.speakNewSentences("Finito.", true, any()) }
  }

  @Test fun lateSpeechDoesNotBlockPopup() = runBlocking {
    val heard = CompletableDeferred<SttResult>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers { heard.await() }
    runtime.startListening(7)
    assertTrue(runtime.sessionBusy)
    runtime.selectConversation(null)
    heard.complete(SttResult("prova", SttSource.SYSTEM, 1.0))
    withTimeout(3_000) { while (runtime.sessionBusy) delay(5) }
    assertNull(runtime.takePendingRequest())
    send(8, surface = Surface.SESSION)
    next(8)
    Unit
  }

  @Test fun deleteStopsOnlyItsMicrophone() = checkDelete(all = false)
  @Test fun deleteAllStopsMicrophone() = checkDelete(all = true)

  private fun checkDelete(all: Boolean) = runBlocking {
    val open = CompletableDeferred<Unit>()
    val closed = CompletableDeferred<Unit>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers {
      open.complete(Unit)
      try { awaitCancellation() } finally { closed.complete(Unit) }
    }
    runtime.startListening(7)
    withTimeout(3_000) { open.await() }
    runtime.cancelBeforeDelete(8)
    assertTrue(runtime.sessionBusy)
    withTimeout(3_000) {
      if (all) runtime.cancelAllBeforeDelete() else runtime.cancelBeforeDelete(7)
    }
    assertFalse(runtime.sessionBusy)
    assertEquals(AssistantState.Idle, runtime.state.value)
    withTimeout(3_000) { closed.await() }
    verify { stt.stopNow() }
  }

  @Test fun spokenYesConfirmsOnlyLatestTurn() = runBlocking {
    val heard = CompletableDeferred<SttResult>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers { heard.await() }
    send(1, mode = AskMode.VOICE)
    val app = next(1)
    send(2, surface = Surface.SESSION, mode = AskMode.VOICE)
    val popup = next(2)
    withTimeout(5_000) {
      val first = async { runtime.withTurn(app.first) { confirmations.ask("chiama", "app", null) } }
      val second = async { runtime.withTurn(popup.first) { confirmations.ask("chiama", "pop-up", null) } }
      val one = runtime.pendingConfirmation.filterNotNull().first()
      val two = runtime.sessionConfirmation.filterNotNull().first()
      assertTrue(one.id != two.id)
      heard.complete(SttResult("sì", SttSource.SYSTEM, 1.0))
      assertEquals("CONFIRMED", second.await().name)
      assertFalse(first.isCompleted)
      assertEquals(one, runtime.pendingConfirmation.value)
      runtime.resolveConfirmation(one.id, false)
      assertEquals("REJECTED", first.await().name)
    }
  }

  @Test fun concurrentVoiceConfirmationsStayPrivate() = runBlocking {
    send(1, mode = AskMode.VOICE)
    val app = next(1)
    send(2, surface = Surface.SESSION, mode = AskMode.VOICE)
    val popup = next(2)
    val first = async { runtime.withTurn(app.first) { confirmations.ask("chiama", "app", null) } }
    val second = async { runtime.withTurn(popup.first) { confirmations.ask("chiama", "pop-up", null) } }
    val one = withTimeout(3_000) { runtime.pendingConfirmation.filterNotNull().first() }
    val two = withTimeout(3_000) { runtime.sessionConfirmation.filterNotNull().first() }
    assertEquals("app", one.title)
    assertEquals("pop-up", two.title)
    runtime.resolveConfirmation(two.id, false)
    assertEquals("REJECTED", second.await().name)
    assertFalse(first.isCompleted)
    runtime.resolveConfirmation(one.id, true)
    assertEquals("CONFIRMED", first.await().name)
  }

  /** Una conferma che vuole il tocco (DC-20): il microfono non si apre, e un sì a voce non la risolve. Il tocco sì. */
  @Test fun touchOnlyConfirmationIgnoresVoice() = runBlocking {
    coEvery { stt.listen(any(), any(), any(), any()) } returns SttResult("sì", SttSource.SYSTEM, 1.0)
    send(1, mode = AskMode.VOICE)
    val turn = next(1)
    val spoken = async { runtime.withTurn(turn.first) { confirmations.ask("chiama", "a voce", null) } }
    assertEquals("a voce si risponde ancora", "CONFIRMED", withTimeout(10_000) { spoken.await() }.name)
    io.mockk.clearMocks(stt, answers = false)

    val touch = async { runtime.withTurn(turn.first) { confirmations.askTouch("col tocco", "dettaglio") } }
    val pending = withTimeout(3_000) { runtime.pendingConfirmation.filterNotNull().first() }
    delay(2_000)
    assertFalse("un sì a voce non basta", touch.isCompleted)
    coVerify(exactly = 0) { stt.listen(any(), any(), any(), any()) }
    verify { speaker.speakNow(match { "tocca lo schermo" in it }) }
    // Finita una dettatura, la domanda a voce riprende: neanche allora la conferma passa al microfono.
    runtime.startDictation(onResult = {})
    runtime.cancelListening()
    delay(1_000)
    assertFalse(touch.isCompleted)
    runtime.resolveConfirmation(pending.id, true)
    assertEquals("CONFIRMED", touch.await().name)
  }

  @Test fun popupWaitsForMicCleanupOnly() = runBlocking {
    val listening = CompletableDeferred<Unit>()
    val closing = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val reopened = CompletableDeferred<Boolean>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers {
      if (listening.complete(Unit)) {
        try {
          awaitCancellation()
        } finally {
          closing.complete(Unit)
          withContext(kotlinx.coroutines.NonCancellable) { release.await() }
        }
      } else {
        reopened.complete(release.isCompleted)
        awaitCancellation()
      }
    }
    send(1, mode = AskMode.VOICE)
    val turn = next(1)
    val answer = async { runtime.withTurn(turn.first) { confirmations.ask("chiama", "app", null) } }
    try {
      withTimeout(5_000) { listening.await() }
      assertTrue(runtime.startDictation(onResult = {}))
      withTimeout(5_000) { closing.await() }
      assertNull(kotlinx.coroutines.withTimeoutOrNull(200) { reopened.await() })
      release.complete(Unit)
      assertTrue(withTimeout(5_000) { reopened.await() })
      val app = checkNotNull(runtime.pendingConfirmation.value)
      runtime.resolveConfirmation(app.id, false)
      assertEquals("REJECTED", answer.await().name)
    } finally {
      release.complete(Unit)
      answer.cancel()
      runtime.cancelListening()
    }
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

  /** Robolectric collega il vero servizio. Qui forniamo i campi che onCreate riceverebbe da Hilt. */
  private inner class ServiceRun(failBeforeAttach: Long? = null) : AutoCloseable {
    val started = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    val release = (1L..4L).associateWith { CompletableDeferred<Unit>() }
    val service = Robolectric.buildService(AssistantForegroundService::class.java).get()
    val shadow = shadowOf(service)

    init {
      val engine = mockk<AssistantEngine>()
      coEvery { engine.execute(any(), any()) } coAnswers {
        val request = firstArg<AssistantRequest>()
        val id = checkNotNull(request.conversationId)
        if (id == failBeforeAttach) error("guasto di prova prima di attach")
        val job = Job(currentCoroutineContext().job)
        try {
          check(runtime.attach(secondArg(), job))
          started.add(id)
          withContext(job) { release.getValue(id).await() }
          ExecutionResult(id, request.question, null, null, cancelled = true)
        } finally {
          job.complete()
          runtime.detach(job)
        }
      }
      service.dataStartup = mockk { every { usable } returns true }
      service.lazyRuntime = dagger.Lazy { runtime }
      service.lazyEngine = dagger.Lazy { engine }
      service.notifications = AssistantNotifications(context, mockk())
    }

    fun start(id: Int, action: String? = null) {
      service.onStartCommand(Intent().setAction(action), 0, id)
    }

    fun until(check: () -> Boolean) = runBlocking {
      withTimeout(5_000) {
        while (!check()) {
          shadowOf(Looper.getMainLooper()).idle()
          delay(5)
        }
      }
    }

    override fun close() {
      runtime.cancelAll()
      release.values.forEach { it.complete(Unit) }
      service.onDestroy()
    }
  }

  @Test fun serviceStartsFourthThenStopsAtLastId() {
    ServiceRun().use { run ->
      (1L..3L).forEach { send(it) }
      run.start(1)
      run.until { run.started.size == 3 }
      send(4)
      run.start(2)
      assertEquals(setOf(1L, 2L, 3L), run.started)
      assertEquals("chat 4", runtime.liveTrack.value.queued.single().request.question)
      run.release.getValue(2).complete(Unit)
      run.until { 4L in run.started }
      assertEquals(3, runtime.runningCount.value)
      assertFalse(run.shadow.isStoppedBySelf)
      run.release.values.forEach { it.complete(Unit) }
      run.until { run.shadow.isStoppedBySelf }
      assertEquals(2, run.shadow.stopSelfResultId)
      assertEquals(0, runtime.runningCount.value)
    }
  }

  @Test fun serviceStopDiscardsFourth() {
    ServiceRun().use { run ->
      (1L..4L).forEach { send(it) }
      run.start(3)
      run.until { run.started.size == 3 }
      run.start(4, AssistantForegroundService.ACTION_STOP)
      run.until { run.shadow.isStoppedBySelf }
      assertEquals(setOf(1L, 2L, 3L), run.started)
      assertTrue(runtime.liveTrack.value.queued.isEmpty())
      assertEquals(4, run.shadow.stopSelfResultId)
      assertEquals(0, runtime.runningCount.value)
    }
  }

  @Test fun serviceReleasesUnattachedTurn() {
    ServiceRun(failBeforeAttach = 1).use { run ->
      (1L..4L).forEach { send(it) }
      run.start(1)
      run.until { 4L in run.started }
      assertEquals(setOf(2L, 3L, 4L), run.started)
      run.release.values.forEach { it.complete(Unit) }
      run.until { run.shadow.isStoppedBySelf }
      assertEquals(0, runtime.runningCount.value)
    }
  }

  @Test fun stoppedBeforeStartStillEntersForeground() {
    ServiceRun().use { run ->
      send(1)
      runtime.cancel()
      run.start(8)
      assertEquals(AssistantNotifications.PROGRESS_ID, run.shadow.lastForegroundNotificationId)
      assertTrue(run.shadow.isStoppedBySelf)
      assertTrue(run.started.isEmpty())
    }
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

  @Test fun transcribedQuestionUsesAChatSlot() {
    send(1)
    val app = next(1)
    (2L..3L).forEach { send(it); next(it) }
    send(5, surface = Surface.SESSION)
    val popup = next(5)
    send(6, mode = AskMode.VOICE)
    assertNull(runtime.takePendingRequest())
    runtime.detach(app.second)
    next(6)
    assertTrue(popup.second.isActive)
    assertNull(runtime.takePendingRequest())
  }

  @Test fun rateLimitStaysInItsOwnChat() {
    send(1)
    val a = next(1)
    send(2)
    val b = next(2)
    val failed = AssistantState.Failed("chat 1", FailureKind.RATE_LIMITED, null, 30, null)
    runtime.questionSaved(a.first.token)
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

  @Test fun popupStopWorksWhileANewChatGetsItsId() {
    runtime.submit(AssistantRequest(null, "chat nuova", AskMode.TEXT, surface = Surface.SESSION))
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    assertTrue(runtime.attach(turn.token, job))
    val shown = runtime.sessionTrack.value
    assertEquals(turn.token, shown.token)
    runtime.setActiveConversation(42, Surface.SESSION, turn.token)
    assertEquals(42L, runtime.sessionTrack.value.key)
    assertTrue(runtime.stopSessionTurn(shown))
    assertTrue(job.isCancelled)
  }

  /** La chat mostrata prima non è più quella del pop-up: il suo «Ferma» non tocca l'altra risposta. */
  @Test fun popupStopIgnoresAnotherTurn() {
    send(2)
    val other = next(2)
    send(1, surface = Surface.SESSION)
    next(1)
    val shown = runtime.sessionTrack.value
    runtime.selectSessionConversation(2)
    assertEquals(other.first.token, runtime.sessionTrack.value.token)
    assertFalse(runtime.stopSessionTurn(shown))
    assertFalse(other.second.isCancelled)
  }

  @Test fun threeChatsDoNotBlockDictation() {
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
    (1L..3L).forEach { send(it); next(it) }
    assertTrue(runtime.startDictation(onResult = {}))
    runtime.cancelListening()
    assertTrue(runtime.state.value.isBusy)
  }
}
