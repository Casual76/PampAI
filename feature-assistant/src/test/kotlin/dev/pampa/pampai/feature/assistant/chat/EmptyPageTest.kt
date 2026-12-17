package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.chat.EmptySuggestion
import dev.pampa.pampai.core.assistant.chat.Greetings
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.questionOrNull
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.Memory
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.history.AriaHistoryContent
import dev.pampa.pampai.feature.assistant.history.HistoryViewModel
import dev.pampa.pampai.feature.assistant.history.ReplyTitle
import io.mockk.coEvery
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.NewChat
import dev.pampa.pampai.core.assistant.runtime.QueuedRequest
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.feature.assistant.history.chatRows
import io.mockk.mockk
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import io.mockk.every
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.6b3 (§ 4, § 6, § 9.2.2–4) · La pagina vuota: quattro suggerimenti (due generali, uno dalle app collegate,
 * «Riprendi l'ultima chat»), la chat da riprendere per `updatedAtMillis` anche con una fissata piu' vecchia in cima, niente
 * ricordi ne' titoli; e D8, i suggerimenti interi al 200 %.
 *
 * La pagina vera con la lista vuota non si monta in Robolectric (il seguito riparte dentro la misura, `ChatPageTest`): qui si
 * monta il suo item, [ChatEmptyPage], col `ChatViewModel` vero sopra l'archivio finto, e una prova sul sorgente controlla che
 * la pagina lo usi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class EmptyPageTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  /** L'Activity davanti nelle prove che ne hanno una sola. */
  private val screen = Any()

  /** Due chat salvate: la fissata, piu' vecchia, in cima alla lista (come `observeAll`), e la piu' recente sotto. */
  private val saved = MutableStateFlow(
    listOf(
      ChatVmFixture.conversation(5).copy(title = "Titolo di prova segreto", pinned = true, updatedAtMillis = 10L),
      ChatVmFixture.conversation(7).copy(title = "Gita finta in montagna", updatedAtMillis = 50L),
    ),
  )

  private fun fixture(temporary: Boolean = false, conversationId: Long? = null, chats: MutableStateFlow<List<Conversation>> = saved) =
    ChatVmFixture(context, conversationId = conversationId, temporary = temporary) { repo ->
      every { repo.observeConversations() } returns chats
    }.also { f -> every { f.runtime.selectConversation(any()) } answers { f.showConversation(firstArg()) } }

  private fun show(f: ChatVmFixture, sent: MutableList<String> = mutableListOf()) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val state by f.vm.state.collectAsState()
        LazyColumn { item { ChatEmptyPage(f.vm, state, onSuggestion = { sent += it }) } }
      }
    }
    rule.waitForIdle()
  }

  private val titles get() = saved.value.map { ReplyTitle(it.id, it.title) }

  @Test fun replyNoticeAndTap() {
    var opened: Long? = null
    var history = false
    val one = replyNotice(titles.take(1), { opened = it }, { history = true })
    assertEquals("Aria ha risposto in «Titolo di prova segreto»", one.message)
    one.inlineActions.single().onClick()
    assertEquals(5L, opened)
    val many = replyNotice(titles, { opened = it }, { history = true })
    assertEquals("Aria ha risposto in 2 chat", many.message)
    many.inlineActions.single().onClick()
    assertTrue(history)
  }

  /** L'avviso con «Apri» sta sopra il campo, che resta tutto in vista. */
  @Test fun replyNoticeLeavesFieldFree() = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    lateinit var host: dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
    val id = savedChat(repo)
    savedPage(runtime, repo, id, { host = it }) { _, tick ->
      val showing = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { host.show(replyNotice(titles.take(1), {}, {})) }
      tick(80)
      val card = rule.onNodeWithText("Apri").fetchSemanticsNode().boundsInRoot
      val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
      assertTrue("avviso $card, campo $field", card.height > 0f && card.bottom <= field.top)
      showing.cancel()
    }
  }

  @Test fun returningToChatClearsItsNotification() {
    val f = fixture(conversationId = 5L)
    f.vm.onChatVisible()
    verify(exactly = 1) { f.runtime.chatOpened(5L) }
  }

  @Test fun failedAndMixedNotices() {
    var opened: Long? = null
    val one = replyNotice(titles.take(1), { opened = it }, {}, setOf(5L))
    assertEquals("Aria non è riuscita a rispondere in «Titolo di prova segreto»", one.message)
    one.inlineActions.single().onClick()
    assertEquals(5L, opened)
    assertEquals("Aria non è riuscita a rispondere in 2 chat",
      replyNotice(titles, {}, {}, setOf(5L, 7L)).message)
    assertEquals("Aria ha risposto in una chat e non è riuscita a rispondere in un’altra",
      replyNotice(titles, {}, {}, setOf(5L)).message)
  }

  @Test fun missingTitlesLoggedWithoutContent() {
    val f = fixture()
    val history = dev.pampa.pampai.feature.assistant.history.HistoryViewModel(f.conversations, f.runtime, f.engine)
    every { f.conversations.observeConversations() } throws IllegalStateException("testo-privato-di-prova")
    val chats = kotlinx.coroutines.runBlocking { history.answeredChats(listOf(5L)) }
    assertTrue(chats.isEmpty())
    val log = org.robolectric.shadows.ShadowLog.getLogs().filter { it.msg.contains("titoli delle chat") }
    assertTrue(log.any { it.type == android.util.Log.WARN })
    assertTrue(log.all { it.throwable == null && !it.msg.contains("testo-privato-di-prova") })
  }

  @Test fun recentFivePinnedFirst() {
    val list = (1L..8L).map { id ->
      ChatVmFixture.conversation(id, temporary = id == 8L).copy(updatedAtMillis = id, pinned = id == 1L)
    }
    assertEquals(listOf(1L, 7L, 6L, 5L, 4L), recentChats(list).map { it.id })
  }

  @Test fun unreadUsesFluidDotSize() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        dev.pampa.pampai.feature.assistant.history.UnreadDot()
      }
    }
    rule.onNodeWithContentDescription("Nuova risposta")
      .assertWidthIsEqualTo(dev.antigravity.fluidengine.ui.fluid.FluidBadgeDefaults.DotSize)
  }

  @Test fun removingFourthLeavesNoChat() = queuedDraft(stop = false)

  @Test fun stoppingFourthLeavesNoChat() = queuedDraft(stop = true)

  @Test fun fourthReopensFromRecent() = queuedDraft(stop = false, reopen = true)

  @Test fun fourthReopensFromDrawer() = queuedDraft(stop = true, reopen = true)

  @Test fun leavingTemporaryDropsQueuedDraft() = queuedDraft(stop = false, temporary = true)

  private fun withRuntime(block: suspend (AssistantRuntime, ConversationsRepository, PampaiDatabase) -> Unit) = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(),
      kotlinx.serialization.json.Json, db)
    val runtime = AssistantRuntime(
      context = context,
      settingsStore = mockk(relaxed = true) {
        every { settings } returns MutableStateFlow(dev.antigravity.fluidengine.ai.keys.AiSettings())
      },
      modelSelection = mockk(relaxed = true) {
        every { state } returns MutableStateFlow(ModelPickerState())
        every { loaded } returns MutableStateFlow(true)
        every { activeAttempt } returns MutableStateFlow(null)
        every { imageChoiceNeeded } returns MutableStateFlow(false)
        every { accepts(any(), any()) } returns true
      },
      keyStore = mockk(relaxed = true),
      gate = dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate(
        dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate(), mockk(relaxed = true)),
      conversations = repo,
      stt = mockk(relaxed = true) {
        every { state } returns MutableStateFlow(dev.pampa.pampai.core.assistant.voice.SttState.Idle)
        every { micLevel } returns MutableStateFlow(dev.antigravity.fluidengine.ai.orchestrator.MicLevel())
      },
      speaker = mockk(relaxed = true) {
        every { speaking } returns MutableStateFlow(false)
        every { signs } returns MutableStateFlow(0L)
      },
      usage = mockk(relaxed = true),
      budgets = mockk(relaxed = true),
      notifications = mockk(relaxed = true),
      voiceConfirmation = mockk(relaxed = true),
    )
    try {
      block(runtime, repo, db)
    } finally {
      runtime.scope.cancel()
      db.close()
    }
  }

  private fun queuedDraft(stop: Boolean, reopen: Boolean = false, temporary: Boolean = false) =
    withRuntime { runtime, repo, db ->
      val text = "Domanda in attesa"
      val request = AssistantRequest(null, text, dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT)
      runtime.preflight(request)
      repeat(3) { runtime.submit(request.copy(conversationId = 100L + it)) }
      assertEquals(3, runtime.runningCount.value)
      runtime.selectConversation(null)
      val fixture = ChatVmFixture(context, conversationId = null, queueRuntime = runtime, queueRepository = repo)
      val vm = fixture.vm
      if (temporary) vm.newTemporaryConversation()
      assertTrue(vm.send(text))
      val queued = runtime.liveTrack.value.queued.single()
      if (temporary) {
        assertTrue(queued.request.temporary)
        assertTrue(runtime.liveTrack.value.newChats.isEmpty())
        vm.open(100)
        runtime.cancelConversation(101)
        assertEquals(2, runtime.runningCount.value)
        assertNull(repo.latest())
        return@withRuntime
      }
      if (reopen) {
        vm.open(100)
        assertTrue(runtime.liveTrack.value.queued.isEmpty())
        vm.newConversation()
        val history = HistoryViewModel(repo, runtime, fixture.engine)
        rule.setContent {
          PampaiTheme(EngineSettings()) {
            val state by vm.state.collectAsState()
            val waiting = state.queued.singleOrNull()
            if (waiting != null) {
              SessionModalRoot(1L) {
                ChatRoute(0.dp, rememberChatBackdrops(), {}, {}, {}, viewModel = vm)
              }
            } else if (stop) {
              AriaHistoryContent(history, vm::open, vm::newConversation, {}, {}, {}, null, null, null, onBack = {})
            } else {
              LazyColumn { item { ChatEmptyPage(vm, state, onSuggestion = {}) } }
            }
          }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().size == 1 }
        rule.onNodeWithText("In coda").assertExists()
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
        assertEquals(queued.token, runtime.liveTrack.value.queued.single().token)
        assertTrue(vm.state.value.anyBusy)
        assertEquals(text, vm.state.value.queued.single().text)
        if (stop) vm.cancel() else rule.onNodeWithContentDescription("Togli dalla coda").performClick()
      } else if (stop) vm.cancel() else vm.unqueue(QueuedQuestion(text, token = queued.token))
      assertTrue(runtime.liveTrack.value.queued.isEmpty())
      assertEquals(text, vm.draft.value)
      assertNull(queued.request.conversationId)
      assertTrue(repo.observeConversations().first().isEmpty())
      assertNull(repo.latest())
      assertTrue(repo.search("attesa").isEmpty())
      assertTrue(db.conversations().abandonedDraftIds().isEmpty())
    }

  @Test fun firstSendAfterLaunch() = sendOnPage()
  @Test fun newChatRisesOnce() = sendOnPage(newPage = true)
  @Test fun fourthGoesLiveBeforeSave() = sendOnPage(full = true)
  @Test fun savedChatRisesOnSave() = sendOnPage(existing = true)
  @Test fun runningChatInRecent() = sendOnPage(recent = true)
  @Test fun runningChatInDrawer() = sendOnPage(drawer = true)

  // Il servizio resta fermo dopo submit. Riproduciamo solo le due scritture e il passaggio dell'id al runtime.
  @Suppress("INVISIBLE_REFERENCE")
  private fun sendOnPage(
    newPage: Boolean = false, full: Boolean = false, existing: Boolean = false,
    recent: Boolean = false, drawer: Boolean = false,
  ) = withRuntime { runtime, repo, _ ->
    val text = "Prima richiesta"
    val request = AssistantRequest(null, text, AskMode.TEXT)
    runtime.preflight(request)
    val savedId = if (existing) repo.createConversation("Già aperta", 1).also { id ->
      val previous = repo.startTurn(id, Anchor.Continue, "Prima", AskMode.TEXT, emptyList(), 2)
      repo.complete(previous.assistantId, "Fatto", emptyList())
      runtime.selectConversation(id)
    } else null
    if (full) repeat(3) { runtime.submit(request.copy(conversationId = 100L + it)) }
    val fixture = ChatVmFixture(context, conversationId = savedId, queueRuntime = runtime, queueRepository = repo,
      verifiedForLayout = true)
    fixture.aiSettings.value = fixture.aiSettings.value.copy(enabled = true)
    val vm = fixture.vm
    if (newPage || full) vm.newConversation()
    runtime.appShown(screen, true)
    val showDrawer = androidx.compose.runtime.mutableStateOf(false)
    val history = HistoryViewModel(repo, runtime, fixture.engine)
    // Come in ChatScrollPageTest, avanziamo anche il looper mentre la Perla è animata.
    rule.mainClock.autoAdvance = false
    fun tick(frames: Int) = repeat(frames) {
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
      rule.mainClock.advanceTimeByFrame()
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
    }
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          if (showDrawer.value) AriaHistoryContent(history, vm::open, vm::newConversation, {}, {}, {}, null, null, null, onBack = {})
          else ChatRoute(0.dp, rememberChatBackdrops(), {}, { showDrawer.value = true }, {}, viewModel = vm)
        }
      }
    }
    if (existing) rule.waitUntil(5_000) { tick(1); vm.state.value.messages.size == 2 }
    tick(30)
    rule.onNode(hasSetTextAction()).performTextInput(text)
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(10)
    if (full) {
      rule.onNodeWithText("In coda", substring = true).assertExists()
      rule.onNodeWithContentDescription("Togli dalla coda").assertExists()
      rule.onNode(SemanticsMatcher.keyIsDefined(FieldRiseRemaining), useUnmergedTree = true).assertExists()
      val seen = mutableListOf<ChatUiState>()
      val watching = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        .launch { vm.state.collect { seen += it } }
      runtime.cancelConversation(100)
      tick(10)
      watching.cancel()
      assertTrue(seen.any { it.live?.isBusy == true })
      assertTrue("in coda e viva insieme", seen.none { it.queued.isNotEmpty() && it.live?.isBusy == true })
      assertTrue("pagina vuota alla partenza", seen.none { it.messages.isEmpty() && it.queued.isEmpty() && it.live == null })
    }
    val token = checkNotNull(runtime.liveTrack.value.token)
    if (recent || drawer) {
      if (drawer) showDrawer.value = true else vm.newConversation()
      tick(10)
      rule.waitUntil(5_000) { tick(1); rule.onAllNodes(hasText(text)).fetchSemanticsNodes().size == 1 }
      rule.onNodeWithText("In coda", substring = true).assertDoesNotExist()
      return@withRuntime
    }
    val rise = SemanticsMatcher.keyIsDefined(FieldRiseRemaining)
    rule.onNodeWithText("In coda", substring = true).assertDoesNotExist()
    rule.onNodeWithContentDescription("Togli dalla coda").assertDoesNotExist()
    if (!existing) {
      assertNull(repo.latest())
      rule.onNodeWithText(text).assertExists()
      rule.onNode(hasTestTag(STATUS_HEADER_TAG) or hasTestTag(STATUS_TEXT_TAG), useUnmergedTree = true).assertExists()
      // La quarta è già salita all'invio, con la bolla «In coda». Alla partenza non risale.
      if (full) rule.onNode(rise, useUnmergedTree = true).assertDoesNotExist()
      else rule.onNode(rise, useUnmergedTree = true).assertExists()
    }
    val id = savedId ?: repo.createConversation(text, 3)
    if (!existing) runtime.preparingConversation(id, token)
    repo.startTurn(id, Anchor.Continue, text, AskMode.TEXT, emptyList(), 4)
    if (!existing) runtime.setActiveConversation(id, Surface.APP, token)
    rule.waitUntil(5_000) { tick(1); vm.state.value.messages.any { it.text == text } }
    tick(12)
    rule.onNodeWithText(text).assertExists()
    rule.onNodeWithText("In coda", substring = true).assertDoesNotExist()
    // La riga salvata di una chat nuova finisce la salita della bolla viva: non ricomincia dal campo.
    val left = rule.onAllNodes(rise, useUnmergedTree = true).fetchSemanticsNodes().map { it.config[FieldRiseRemaining] }
    if (existing) assertEquals(1, left.size) else assertTrue("$left", left.all { it < 0.05f })
    assertEquals(1, repo.observeConversations().first().size)
  }

  /** Con Room, runtime e motore veri: dall'invio alla risposta la pagina iniziale non torna, e la bolla sale una volta. */
  @Suppress("INVISIBLE_REFERENCE")
  @Test fun firstQuestionNeverBlinks() = withRuntime { runtime, repo, db ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val answer = kotlinx.coroutines.CompletableDeferred<Unit>()
    val engine = realEngine(context, db, repo, runtime) { answer.await() }
    val text = "Prima richiesta"
    savedPage(runtime, repo, null) { vm, tick ->
      rule.onNode(hasSetTextAction()).performTextInput(text)
      tick(5)
      val seen = java.util.concurrent.CopyOnWriteArrayList<ChatUiState>()
      val watching = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch { vm.state.collect { seen += it } }
      rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
      rule.waitUntil(5_000) { tick(1); vm.state.value.live != null }
      val from = seen.indexOfFirst { it.live != null }
      val turn = checkNotNull(runtime.takePendingRequest())
      val serving = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
        runtime.deliverResult(turn, runtime.withTurn(turn) { engine.execute(turn.request, turn.token) })
      }
      fun look() {
        rule.onNodeWithTag(EMPTY_GREETING_TAG, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText(text).assertExists()
      }
      rule.waitUntil(10_000) { tick(1); vm.state.value.messages.any { it.text == text } }
      tick(12)
      look()
      answer.complete(Unit)
      rule.waitUntil(10_000) { tick(1); vm.state.value.messages.any { it.text == "Risposta di prova." } }
      serving.join()
      tick(12)
      look()
      watching.cancel()
      val after = seen.drop(from)
      val blank = after.count { it.messages.isEmpty() && it.live == null && it.queued.isEmpty() }
      assertEquals("stati vuoti dopo l'invio, su ${after.size}", 0, blank)
      // Finché la domanda non è fra i messaggi, la sua bolla viva resta montata e dice sempre quel testo.
      val before = after.takeWhile { state -> state.messages.isEmpty() }
      assertTrue(before.all { it.live?.questionOrNull() == text })
      assertEquals(1, repo.observeConversations().first().size)
    }
  }

  @Test fun savedFailureReturnsToField() = savedFailure(away = false)
  @Test fun savedFailureWaitsInItsChat() = savedFailure(away = true)

  /** La pagina vera di una chat con messaggi, con l'orologio fermo come in [sendOnPage]. */
  private suspend fun savedPage(
    runtime: AssistantRuntime, repo: ConversationsRepository, id: Long?,
    onHost: ((dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState) -> Unit)? = null, block: suspend (ChatViewModel, (Int) -> Unit) -> Unit,
  ) {
    runtime.selectConversation(id)
    val fixture = ChatVmFixture(context, conversationId = id, queueRuntime = runtime, queueRepository = repo, verifiedForLayout = true)
    fixture.aiSettings.value = fixture.aiSettings.value.copy(enabled = true)
    val vm = fixture.vm
    runtime.appShown(screen, true)
    rule.mainClock.autoAdvance = false
    val tick: (Int) -> Unit = { frames ->
      repeat(frames) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeByFrame()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
      }
    }
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          val notices = if (onHost == null) null else dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState().also(onHost)
          CompositionLocalProvider(dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState provides notices) {
            Box {
              ChatRoute(0.dp, rememberChatBackdrops(), {}, {}, {}, viewModel = vm)
              if (notices != null) dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost(notices)
            }
          }
        }
      }
    }
    if (id != null) rule.waitUntil(5_000) { tick(1); vm.state.value.messages.size == 2 }
    tick(30)
    block(vm, tick)
  }

  private suspend fun savedChat(repo: ConversationsRepository, attachments: List<PendingAttachment> = emptyList()): Long {
    val id = repo.createConversation("Già aperta", 1)
    val previous = repo.startTurn(id, Anchor.Continue, "Prima", AskMode.TEXT, attachments, 2)
    repo.complete(previous.assistantId, "Fatto", emptyList())
    return id
  }

  private fun fieldText(): String =
    rule.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

  /** Il controllo iniziale fallisce: lo stato e la chiusura del posto arrivano come dal motore, senza righe in Room. */
  @Suppress("INVISIBLE_REFERENCE")
  private suspend fun failPreflight(runtime: AssistantRuntime) {
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = kotlinx.coroutines.Job()
    assertTrue(runtime.attach(turn.token, job))
    val kind = dev.antigravity.fluidengine.ai.orchestrator.FailureKind.NETWORK
    runtime.publish(turn.token, dev.antigravity.fluidengine.ai.orchestrator.AssistantState.Failed(turn.request.question, kind, null, null, null))
    runtime.detach(job)
    runtime.deliverResult(turn, dev.pampa.pampai.core.assistant.runtime.ExecutionResult(-1, turn.request.question, null, kind, false))
  }

  private fun savedFailure(away: Boolean) = withRuntime { runtime, repo, _ ->
    // La pulizia dell'avvio toglie le chat ancora senza messaggi: prima deve finire.
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo)
    savedPage(runtime, repo, id) { vm, tick ->
      assertTrue(vm.send("Prima richiesta"))
      assertTrue(vm.send("Seconda richiesta"))
      tick(10)
      if (away) {
        vm.newConversation()
        tick(10)
      } else {
        rule.onNode(hasSetTextAction()).performTextInput("Bozza")
        tick(5)
      }
      repeat(2) { failPreflight(runtime) }
      tick(20)
      if (away) {
        assertEquals("", fieldText())
        assertEquals(setOf(id), runtime.replies.unread.value)
        val rows = repo.chatRows(runtime).first()
        assertEquals(listOf(id), rows.saved.map { it.id })
        assertTrue(rows.pending.isEmpty())
        vm.open(id)
        rule.waitUntil(5_000) { tick(1); vm.state.value.messages.size == 2 }
        tick(20)
      }
      val expected = listOfNotNull("Bozza".takeUnless { away }, "Prima richiesta", "Seconda richiesta")
      assertEquals(expected.joinToString("\n\n"), fieldText())
      assertEquals("cursore in fondo", androidx.compose.ui.text.TextRange(fieldText().length),
        rule.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
      val notice = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
      assertTrue(notice, "tornata nel campo" in notice && "Niente rete" in notice)
      assertEquals(listOf("Prima", "Fatto"), vm.state.value.messages.map { it.text })
    }
  }

  @Test fun stopBeforeSaveFillsField() = stopOnPage(saving = false)
  @Test fun stopWhileSavingLeavesFieldEmpty() = stopOnPage(saving = true)

  @Suppress("INVISIBLE_REFERENCE")
  private fun stopOnPage(saving: Boolean) = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    savedPage(runtime, repo, null) { vm, tick ->
      val text = "Prima richiesta"
      assertTrue(vm.send(text))
      tick(10)
      val token = checkNotNull(runtime.takePendingRequest()).token
      val job = kotlinx.coroutines.Job()
      assertTrue(runtime.attach(token, job))
      if (saving) {
        val id = repo.createConversation(text, 3)
        runtime.preparingConversation(id, token)
        val turn = repo.startTurn(id, Anchor.Continue, text, AskMode.TEXT, emptyList(), 4)
        runtime.questionSaved(token)
        vm.cancel()
        runtime.setActiveConversation(id, Surface.APP, token)
        repo.cancel(turn.assistantId, null)
      } else vm.cancel()
      runtime.detach(job)
      tick(20)
      assertTrue(job.isCancelled)
      if (saving) {
        rule.waitUntil(5_000) { tick(1); vm.state.value.messages.any { it.text == text } }
        assertEquals("", fieldText())
      } else assertEquals(text, fieldText())
      assertEquals(if (saving) 1 else 0, repo.observeConversations().first().size)
    }
  }

  @Test fun editStoppedBeforeSaveStaysEdit() = returnedEdit("prima")
  @Test fun editStoppedWhileThinkingStaysEdit() = returnedEdit("pensa")
  @Test fun failedEditStaysEdit() = returnedEdit("fallita")

  /** Una modifica che non arriva in fondo torna nel campo come modifica: rimandata, è ancora una versione con la sua foto. */
  @Suppress("INVISIBLE_REFERENCE")
  private fun returnedEdit(moment: String) = withRuntime { runtime, repo, db ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", byteArrayOf(1, 2))
    val id = savedChat(repo, listOf(photo))
    var thinking: kotlinx.coroutines.CompletableDeferred<Unit>? = kotlinx.coroutines.CompletableDeferred()
    val engine = realEngine(context, db, repo, runtime) { thinking?.run { complete(Unit); kotlinx.coroutines.awaitCancellation() } }
    fun serve() = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
      val turn = checkNotNull(runtime.takePendingRequest())
      runtime.deliverResult(turn, runtime.withTurn(turn) { engine.execute(turn.request, turn.token) })
    }
    savedPage(runtime, repo, id) { vm, tick ->
      val asked = vm.state.value.messages.first()
      assertTrue(vm.editAndResend(asked, "Prima corretta"))
      tick(5)
      when (moment) {
        "prima" -> vm.cancel()
        "pensa" -> {
          val serving = serve()
          rule.waitUntil(10_000) { tick(1); thinking?.isCompleted == true }
          vm.cancel()
          rule.waitUntil(10_000) { tick(1); serving.isCompleted }
        }
        else -> failPreflight(runtime)
      }
      rule.waitUntil(5_000) { tick(1); vm.state.value.messages.map { it.text } == listOf("Prima", "Fatto") }
      tick(20)
      assertEquals("Prima corretta", fieldText())
      rule.onNodeWithText("Modifico il messaggio").assertExists()
      thinking = null
      rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
      rule.waitUntil(5_000) { tick(1); vm.state.value.live != null }
      val serving = serve()
      rule.waitUntil(10_000) { tick(1); serving.isCompleted }
      val messages = repo.observeMessages(id).first()
      assertEquals(listOf("Prima corretta", "Risposta di prova."), messages.map { it.text })
      assertEquals(2, messages.first().version?.count)
      assertEquals(1, messages.first().attachments.size)
      tick(20)
      assertEquals("", fieldText())
      rule.onNodeWithText("Modifico il messaggio").assertDoesNotExist()
    }
  }

  private fun photo(name: String, vararg bytes: Byte) = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", name, bytes)

  @Test fun stoppedEditSendsQueuedPhoto() = editWithNewPhoto(handoff = false)
  @Test fun handoffPhotoLeavesWithEdit() = editWithNewPhoto(handoff = true)

  /** Una domanda con foto si unisce nel campo a una modifica: partono le foto di prima e quella nuova, una volta sola. */
  @Suppress("INVISIBLE_REFERENCE")
  private fun editWithNewPhoto(handoff: Boolean) = withRuntime { runtime, repo, db ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo, listOf(photo("prima.jpg", 1, 2)))
    val added = photo("nuova.jpg", 3, 4)
    var thinking: kotlinx.coroutines.CompletableDeferred<Unit>? = kotlinx.coroutines.CompletableDeferred()
    val engine = realEngine(context, db, repo, runtime) { thinking?.run { complete(Unit); kotlinx.coroutines.awaitCancellation() } }
    savedPage(runtime, repo, id) { vm, tick ->
      fun stopWhileThinking() {
        val serving = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
          val turn = checkNotNull(runtime.takePendingRequest())
          runtime.deliverResult(turn, runtime.withTurn(turn) { engine.execute(turn.request, turn.token) })
        }
        rule.waitUntil(10_000) { tick(1); thinking?.isCompleted != false }
        if (thinking != null) vm.cancel()
        rule.waitUntil(10_000) { tick(1); serving.isCompleted }
        tick(20)
      }
      assertTrue(vm.editAndResend(vm.state.value.messages.first(), "Prima corretta"))
      if (!handoff) runtime.submit(AssistantRequest(id, "Cosa c'è qui?", AskMode.TEXT, listOf(added)))
      stopWhileThinking()
      if (handoff) {
        val draft = dev.pampa.pampai.feature.assistant.session.DraftHandoff(id, "Cosa c'è qui?", listOf(added), null)
        assertTrue(vm.acceptHandoff(dev.pampa.pampai.feature.assistant.session.DraftHandoffs.put(draft), id))
        tick(20)
      }
      val text = fieldText()
      assertTrue(text, "Prima corretta" in text && "Cosa c'è qui?" in text)
      // Fermata un'altra volta, nel vassoio torna solo la foto nuova: quella di prima la ricopia sempre il motore.
      repeat(2) { round ->
        assertEquals(listOf("nuova.jpg"), vm.state.value.attachments.map { it.name })
        thinking = if (round == 0) kotlinx.coroutines.CompletableDeferred() else null
        rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
        rule.waitUntil(5_000) { tick(1); vm.state.value.live != null }
        assertTrue(vm.state.value.attachments.isEmpty())
        stopWhileThinking()
      }
      val asked = repo.observeMessages(id).first().first()
      assertEquals(text, asked.text)
      assertEquals(2, asked.version?.count)
      assertEquals(listOf("prima.jpg", "nuova.jpg"), asked.attachments.map { it.name })
    }
  }

  /** Oltre il limite la modifica non parte e non perde niente. Una foto che la domanda ha già non si raddoppia. */
  @Suppress("INVISIBLE_REFERENCE")
  @Test fun editPhotosRespectLimit() = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo, listOf(photo("prima.jpg", 1, 2)))
    savedPage(runtime, repo, id) { vm, tick ->
      val asked = vm.state.value.messages.first()
      val draft = dev.pampa.pampai.feature.assistant.session.DraftHandoff(id, "Altro",
        listOf(photo("copia.jpg", 1, 2)) + (1..5).map { photo("$it.jpg", 3, it.toByte()) }, null)
      assertTrue(vm.acceptHandoff(dev.pampa.pampai.feature.assistant.session.DraftHandoffs.put(draft), id))
      assertFalse(vm.editAndResend(asked, "Prima corretta"))
      tick(2)
      assertEquals(6, vm.state.value.attachments.size)
      vm.removeAttachment(5)
      tick(2)
      assertTrue(vm.editAndResend(asked, "Prima corretta"))
      assertEquals((1..4).map { "$it.jpg" }, checkNotNull(runtime.takePendingRequest()).request.attachments.map { it.name })
      tick(2)
      assertTrue(vm.state.value.attachments.isEmpty())
    }
  }

  /**
   * Due Activity insieme, nell'ordine di Android: la nuova è davanti, e solo dopo la vecchia si ferma e finisce. Se ne va da
   * sola: la domanda torna nel campo che si vede, senza pallino, e la chat aperta resta com'è.
   */
  @Test fun oldPageRemovesOnlyItself() = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo)
    val old = oldPage(runtime, repo, id)
    savedPage(runtime, repo, id) { vm, tick ->
      old.close()
      assertTrue(runtime.appInForeground && runtime.chatVisible)
      verify(exactly = 0) { old.fixture.engine.closeConversation(any()) }
      assertTrue(vm.send("Prima richiesta"))
      tick(10)
      failPreflight(runtime)
      tick(20)
      assertEquals("Prima richiesta", fieldText())
      assertTrue(runtime.replies.unread.value.isEmpty())
    }
  }

  /** Conta solo la pagina: anche se PampAI si credesse dietro, un testo che si può rimettere sotto gli occhi ci torna. */
  @Test fun wrongSignalStillReturnsQuestion() = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo)
    savedPage(runtime, repo, id) { vm, tick ->
      runtime.appShown(screen, false)
      assertTrue(vm.send("Prima richiesta"))
      tick(10)
      failPreflight(runtime)
      tick(20)
      assertEquals("Prima richiesta", fieldText())
    }
  }

  /** La domanda fallisce mentre l'Activity se ne sta andando: il suo campo sparirebbe, quindi aspetta la prossima. */
  @Test fun closingPageLeavesQuestion() = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo)
    val old = oldPage(runtime, repo, id)
    runtime.submit(AssistantRequest(id, "Prima richiesta", AskMode.TEXT))
    old.fixture.vm.onActivityPaused()
    failPreflight(runtime)
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    assertNull(old.fixture.vm.draft.value)
    savedPage(runtime, repo, id) { _, tick ->
      old.close()
      tick(20)
      assertEquals("Prima richiesta", fieldText())
    }
  }

  /** Chiusa l'ultima Activity, la chat aperta si chiude davvero. */
  @Test fun lastPageClosesItsChat() = withRuntime { runtime, repo, _ ->
    val id = savedChat(repo)
    val old = oldPage(runtime, repo, id)
    old.close()
    verify(exactly = 1) { old.fixture.engine.closeConversation(id) }
  }

  private inner class OldPage(private val runtime: AssistantRuntime, val fixture: ChatVmFixture) {
    private val activity = Any()
    init {
      runtime.appShown(activity, true)
      fixture.vm.onChatVisible()
    }

    /** `onPause`, `onStop`, `onDestroy`. */
    fun close() {
      fixture.vm.onActivityPaused()
      runtime.appShown(activity, false)
      fixture.vm.onChatHidden()
      androidx.lifecycle.ViewModelStore().apply { put("vecchia", fixture.vm) }.clear()
    }
  }

  private fun oldPage(runtime: AssistantRuntime, repo: ConversationsRepository, id: Long): OldPage {
    runtime.selectConversation(id)
    return OldPage(runtime, ChatVmFixture(context, conversationId = id, queueRuntime = runtime, queueRepository = repo, verifiedForLayout = true))
  }

  /** Con qualcosa sopra l'Activity (un dialogo dei permessi) la domanda torna nel campo appena se ne va. */
  @Test fun pausedPageGetsThemInOrder() = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo)
    savedPage(runtime, repo, id) { vm, tick ->
      listOf("Prima richiesta", "Seconda richiesta").forEach { runtime.submit(AssistantRequest(id, it, AskMode.TEXT)) }
      vm.onActivityPaused()
      repeat(2) { failPreflight(runtime) }
      tick(5)
      assertEquals("", fieldText())
      vm.onActivityResumed()
      tick(20)
      assertEquals("Prima richiesta\n\nSeconda richiesta", fieldText())
    }
  }

  /** Due domande fallite con PampAI dietro tornano nell'ordine in cui sono state scritte. */
  @Test fun unsentReturnInWrittenOrder() = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo)
    savedPage(runtime, repo, id) { vm, tick ->
      listOf("Prima richiesta", "Seconda richiesta").forEach { runtime.submit(AssistantRequest(id, it, AskMode.TEXT)) }
      vm.onChatHidden()
      runtime.appShown(screen, false)
      repeat(2) { failPreflight(runtime) }
      tick(5)
      assertEquals("", fieldText())
      runtime.appShown(screen, true)
      vm.onChatVisible()
      tick(20)
      assertEquals("Prima richiesta\n\nSeconda richiesta", fieldText())
    }
  }

  @Test fun handoffKeepsUnsentQuestion() = handoffAfterFailure(away = true)
  @Test fun handoffKeepsReturnedQuestion() = handoffAfterFailure(away = false)

  /**
   * «Continua in PampAI» verso una chat con una domanda non partita: nel campo ci sono tutte e due, con le loro foto. Con
   * la chat già aperta la domanda è tornata nel campo un attimo prima, quando l'app è tornata davanti.
   */
  private fun handoffAfterFailure(away: Boolean) = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    val id = savedChat(repo)
    savedPage(runtime, repo, id) { vm, tick ->
      runtime.submit(AssistantRequest(id, "Prima richiesta", AskMode.TEXT, listOf(photo("uno.jpg")), plugin = "PRODUTTIVITA",
        forceWebSearch = true))
      if (away) vm.newConversation()
      tick(5)
      failPreflight(runtime)
      if (!away) tick(20)
      val draft = dev.pampa.pampai.feature.assistant.session.DraftHandoff(id, "Bozza del pop-up", listOf(photo("due.jpg")), null)
      assertTrue(vm.acceptHandoff(dev.pampa.pampai.feature.assistant.session.DraftHandoffs.put(draft), id))
      rule.waitUntil(5_000) { tick(1); vm.state.value.messages.size == 2 }
      tick(20)
      assertEquals("Prima richiesta\n\nBozza del pop-up", fieldText())
      assertEquals(listOf("uno.jpg", "due.jpg"), vm.state.value.attachments.map { it.name })
      assertTrue(vm.webSearchNext.value)
      assertEquals("PRODUTTIVITA", vm.plugin.value)
    }
  }

  /** Cambiando chat prima che il campo la prenda, la modifica non passa alla chat nuova. */
  @Test fun returnedEditStaysInItsChat() = withRuntime { runtime, _, _ ->
    val id = 7L
    runtime.selectConversation(id)
    val vm = ChatVmFixture(context, conversationId = id, queueRuntime = runtime).vm
    fun stopEdit() {
      runtime.submit(AssistantRequest(id, "Prima corretta", AskMode.TEXT, anchor = Anchor.Edit(1)))
      vm.cancel()
    }
    stopEdit()
    vm.newConversation()
    assertNull(vm.takeDraftEdit())
    vm.open(id)
    stopEdit()
    assertEquals(ComposerState.Edit(id, 1), vm.takeDraftEdit())
    assertNull(vm.takeDraftEdit())
  }

  /** Se nel campo c'è già un'altra modifica, il testo che torna si aggiunge e la modifica resta quella. */
  @Test fun returnedEditNeverSwapsTarget() {
    val composer = ComposerState()
    composer.fill("Prima corretta", edit = ComposerState.Edit(7, 1))
    composer.fill("Altra corretta", edit = ComposerState.Edit(7, 3))
    assertEquals(ComposerState.Edit(7, 1), composer.editing)
    assertEquals("Prima corretta\n\nAltra corretta", composer.text)
  }

  @Test fun pluginReturnsInSavedChat() = pluginReturns(true)
  @Test fun pluginReturnsInNewChat() = pluginReturns(false)

  private fun pluginReturns(saved: Boolean) = withRuntime { runtime, repo, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    savedPage(runtime, repo, if (saved) savedChat(repo) else null) { vm, tick ->
      vm.plugin.value = "PRODUTTIVITA"
      assertTrue(vm.send("Prima richiesta"))
      val key = checkNotNull(runtime.liveTrack.value.pageKey)
      vm.newConversation()
      tick(5)
      failPreflight(runtime)
      tick(5)
      assertNull(vm.plugin.value)
      vm.open(key)
      tick(20)
      assertEquals("Prima richiesta", fieldText())
      assertEquals("PRODUTTIVITA", vm.plugin.value)
    }
  }

  /** L'id arriva dal motore mentre la pagina si aggiorna per altro: la bolla viva e quella in coda restano. */
  @Suppress("INVISIBLE_REFERENCE")
  @Test fun newIdKeepsLiveAndQueue() = withRuntime { runtime, _, _ ->
    runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
    runtime.selectConversation(null)
    val fixture = ChatVmFixture(context, conversationId = null, queueRuntime = runtime)
    val vm = fixture.vm
    val seen = java.util.concurrent.CopyOnWriteArrayList<ChatUiState>()
    val watching = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch { vm.state.collect { seen += it } }
    val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
    repeat(2) { runtime.submit(AssistantRequest(null, "Domanda $it", AskMode.TEXT)) }
    val token = checkNotNull(runtime.takePendingRequest()).token
    looper.idleFor(java.time.Duration.ofSeconds(1))
    assertEquals(1, vm.state.value.queued.size)
    assertTrue(vm.state.value.live != null)
    seen.clear()
    // Fuori dal thread principale, come il motore: la pagina si ricalcola per le impostazioni con la traccia già nuova.
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
      fixture.aiSettings.value = fixture.aiSettings.value.copy(enabled = !fixture.aiSettings.value.enabled)
      runtime.setActiveConversation(44, Surface.APP, token)
    }
    looper.idleFor(java.time.Duration.ofSeconds(1))
    watching.cancel()
    assertTrue(seen.isNotEmpty())
    assertEquals("bolla viva persa, su ${seen.size}", 0, seen.count { it.live == null })
    assertEquals("bolla in coda persa, su ${seen.size}", 0, seen.count { it.queued.size != 1 })
  }

  @Test fun failedRowRestoresTextAndAttachment() {
    val f = fixture()
    val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", byteArrayOf(1, 2))
    val request = AssistantRequest(null, "Foto di prova", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT,
      listOf(photo), source = "share", forceWebSearch = true)
    val chat = NewChat(-123, request.question, failed = true)
    f.track.value = f.track.value.copy(newChats = listOf(chat))
    every { f.runtime.resolveChat(chat.key) } returns chat.key
    every { f.runtime.selectConversation(chat.key) } answers {
      f.track.value = f.track.value.copy(pageKey = chat.key)
    }
    every { f.runtime.recoverUnsent(chat.key) } answers {
      f.track.value = f.track.value.copy(newChats = emptyList())
      QueuedRequest(request, 77)
    }
    every { f.runtime.replies.unread } returns MutableStateFlow(setOf(chat.key))
    val history = HistoryViewModel(f.conversations, f.runtime, f.engine)
    val failed = runBlocking { history.answeredChats(listOf(chat.key)) }
    assertEquals(listOf(ReplyTitle(chat.key, chat.title)), failed)
    show(f)
    rule.onNodeWithText("Non inviata").assertExists()
    rule.onNodeWithText(chat.title).performClick()
    rule.waitForIdle()
    assertEquals(request.question, f.vm.draft.value)
    assertEquals(photo, f.vm.state.value.attachments.single())
    assertEquals("share", f.vm.currentDraftSource())
    assertTrue(f.vm.webSearchNext.value)
    rule.onNodeWithText("Non inviata").assertDoesNotExist()
  }

  @Test fun oneRowThroughoutFirstSave() = runBlocking {
    val f = fixture()
    val row = NewChat(-123, "In attesa", failed = false)
    f.track.value = f.track.value.copy(newChats = listOf(row))
    val history = f.conversations.chatRows(f.runtime).produceIn(this)
    try {
      withTimeout(5_000) {
        assertEquals(listOf(row), history.receive().pending)
        f.track.value = f.track.value.copy(newChats = listOf(row.copy(creatingId = 99L)))
        assertEquals(1, history.receive().pending.size)
        saved.value += ChatVmFixture.conversation(99)
        val rows = history.receive()
        assertTrue(rows.pending.isEmpty())
        assertEquals(1, rows.saved.count { it.id == 99L })
        f.track.value = f.track.value.copy(newChats = emptyList())
        assertEquals(rows, history.receive())
      }
    } finally { history.cancel() }
  }

  @Test fun lockedDrawerHidesDrafts() {
    val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)!!
    val f = fixture()
    f.track.value = f.track.value.copy(newChats = listOf(NewChat(-55, "Bozza privata", failed = false)))
    val history = HistoryViewModel(f.conversations, f.runtime, f.engine)
    org.robolectric.Shadows.shadowOf(keyguard).setKeyguardLocked(true)
    try {
      rule.setContent {
        PampaiTheme(EngineSettings()) {
          AriaHistoryContent(history, {}, {}, {}, {}, {}, null, null, null, onBack = {})
        }
      }
      rule.onNodeWithText("Bozza privata").assertDoesNotExist()
      rule.onNodeWithText("Titolo di prova segreto").assertDoesNotExist()
    } finally { org.robolectric.Shadows.shadowOf(keyguard).setKeyguardLocked(false) }
  }

  @Test fun lockedEntryHidesTitles() {
    val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)!!
    org.robolectric.Shadows.shadowOf(keyguard).setIsDeviceLocked(true)
    try {
      val f = fixture()
      f.track.value = f.track.value.copy(newChats = listOf(NewChat(-55, "Bozza privata", failed = true)))
      show(f)
      rule.onNodeWithText("Bozza privata").assertDoesNotExist()
      rule.onNodeWithText("Tutte le chat").assertDoesNotExist()
      rule.onNodeWithText("Titolo di prova segreto").assertDoesNotExist()
    } finally { org.robolectric.Shadows.shadowOf(keyguard).setIsDeviceLocked(false) }
  }

  @Test fun recentOpensPinnedChat() {
    val f = fixture()
    show(f)
    rule.onNodeWithText("Tutte le chat").assertExists()
    rule.onNodeWithText("Titolo di prova segreto").performClick()
    rule.waitForIdle()
    verify { f.runtime.selectConversation(5L) }
  }

  private fun suggestions(): List<String> = rule.onAllNodesWithTag(SUGGESTION_TAG, useUnmergedTree = true).fetchSemanticsNodes()
    .map { node -> textOf(node)?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty() }

  private fun textOf(node: SemanticsNode): SemanticsNode? =
    if (node.config.contains(SemanticsActions.GetTextLayoutResult)) node else node.children.firstNotNullOfOrNull { textOf(it) }

  /**
   * § 9.2.2 · Quattro suggerimenti; «Riprendi l'ultima chat» apre la piu' recente per `updatedAtMillis` (la 7), non la fissata
   * piu' vecchia in cima alla lista (la 5); gli altri partono come domande.
   */
  @Test
  fun fourSuggestionsResumeTheLatest() {
    val f = fixture()
    val sent = mutableListOf<String>()
    show(f, sent)
    val shown = suggestions()
    assertEquals(shown.toString(), 4, shown.size)
    assertEquals(Greetings.RESUME_LAST, shown.last())
    assertEquals(7L, f.vm.lastChatId.value)
    rule.onNodeWithText(Greetings.RESUME_LAST).performClick()
    rule.waitForIdle()
    verify { f.runtime.selectConversation(7L) }
    verify(exactly = 0) { f.runtime.selectConversation(5L) }
    rule.onNodeWithText(shown.first()).performClick()
    rule.waitForIdle()
    assertEquals(listOf(shown.first()), sent)
  }

  /** § 9.2.2 · «Riprendi» non c'e' senza chat salvate, in una chat temporanea, o se l'ultima e' quella aperta. */
  @Test
  fun resumeOnlyWhenThereIsAnother() {
    assertEquals(7L, resumeTarget(7L, open = null, temporary = false))
    assertNull("senza chat salvate", resumeTarget(null, open = null, temporary = false))
    assertNull("e' quella aperta", resumeTarget(7L, open = 7L, temporary = false))
    assertNull("in una temporanea", resumeTarget(7L, open = 3L, temporary = true))
    val none = fixture(chats = MutableStateFlow(emptyList()))
    show(none)
    assertEquals(3, suggestions().size)
    assertFalse(Greetings.RESUME_LAST in suggestions())
  }

  @Test
  fun noResumeInATemporaryChat() {
    show(fixture(temporary = true, conversationId = 9L))
    assertEquals(3, suggestions().size)
  }

  @Test
  fun noResumeWhenTheLatestIsOpen() {
    show(fixture(conversationId = 7L))
    assertEquals(3, suggestions().size)
  }

  /**
   * La .6d mostra i titoli nelle recenti. I ricordi restano esclusi dal saluto e dalla lista.
   */
  @Test
  fun noMemoriesInGreetingOrRecentChats() {
    val f = fixture()
    val luca = AiMemory(id = "m-luca", text = "L'utente si chiama Luca", source = AiMemorySource.chat(5L), createdAtMillis = 10L)
    every { f.memory.observeMemories() } returns MutableStateFlow(listOf(luca))
    coEvery { f.memory.listAiMemories() } returns listOf(luca)
    coEvery { f.memory.list() } returns listOf(Memory(1L, luca.text, 10L, 5L, pinned = false))
    show(f)
    listOf("Luca").forEach { secret ->
      assertTrue("«$secret» sulla pagina vuota", rule.onAllNodes(hasText(secret, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }
  }

  /** La pagina vera usa [ChatEmptyPage] per la lista vuota, e la chat da riprendere si apre con `open`. */
  @Test
  fun chatPageUsesTheEmptyPage() {
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    assertTrue("item(key = \"saluto\") {" in page && "ChatEmptyPage(viewModel, state" in page)
    assertTrue("resumeTarget(lastChat, state.conversation?.id, state.temporary)" in page)
  }

  /**
   * § 9.2.4 (D8) · Al 200 % su 320 dp, e con la densita' di 560, ogni suggerimento ha il testo intero (nessuna ellissi, niente
   * che sfora in altezza) e la capsula segue le righe: anche quando va a capo, almeno 8 dp sopra e sotto il testo (prima, su
   * due o tre righe, la capsula era alta quanto il testo e le righe toccavano il bordo). In larghezza `didOverflowWidth` non
   * dice niente qui (`LargeTextFixesTest`): il paragrafo letto dalla semantica e' largo quanto il vincolo.
   */
  @Test
  @Config(qualifiers = "w320dp-h740dp-560dpi")
  fun suggestionsWholeAtDoubleText() {
    rule.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
        PampaiTheme(EngineSettings()) {
          LazyColumn { item { EmptyGreeting(hour = 15, domains = listOf("fy"), hasLastChat = true) } }
        }
      }
    }
    rule.waitForIdle()
    val chips = rule.onAllNodesWithTag(SUGGESTION_TAG, useUnmergedTree = true).fetchSemanticsNodes()
    val expected = Greetings.emptyPage(Greetings.band(15), listOf("fy"), hasLastChat = true).map { it.label }
    assertEquals(4, chips.size)
    chips.forEachIndexed { i, chip ->
      val text = checkNotNull(textOf(chip))
      val layouts = mutableListOf<TextLayoutResult>()
      text.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
      val layout = layouts.first()
      val label = expected[i]
      assertEquals(label, layout.layoutInput.text.text)
      assertFalse("«$label» sfora in altezza: ${layout.size}", layout.didOverflowHeight)
      assertEquals("«$label» intero", label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
      val room = (chip.size.height - layout.size.height) / 2f / rule.density.density
      assertTrue("«$label» su ${layout.lineCount} righe: ${"%.1f".format(room)} dp sopra e sotto, almeno 8", room >= 8f)
    }
    assertTrue("almeno uno va a capo, se no la prova non dice niente", chips.any { chip ->
      val layouts = mutableListOf<TextLayoutResult>()
      checkNotNull(textOf(chip)).config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
      layouts.first().lineCount > 1
    })
  }

  /**
   * DC-3 (D8) · Anche a testo 100 % su schermo stretto (320 dp), un suggerimento che va su 2 righe (es. «Cosa ho ascoltato
   * di più questa settimana?») cresce oltre il pavimento 48 dp di `fluidTouchTarget` con almeno 8 dp di respiro sopra e sotto.
   */
  @Test
  @Config(qualifiers = "w320dp-h740dp-xxhdpi")
  fun suggestionsBreatheAtNormalTwoLines() {
    rule.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, 1f)) {
        PampaiTheme(EngineSettings()) {
          LazyColumn { item { EmptyGreeting(hour = 15, domains = listOf("fy"), hasLastChat = true) } }
        }
      }
    }
    rule.waitForIdle()
    val chips = rule.onAllNodesWithTag(SUGGESTION_TAG, useUnmergedTree = true).fetchSemanticsNodes()
    var wrappedFound = false
    chips.forEach { chip ->
      val text = checkNotNull(textOf(chip))
      val layouts = mutableListOf<TextLayoutResult>()
      text.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
      val layout = layouts.first()
      if (layout.lineCount >= 2) {
        wrappedFound = true
        val chipDp = chip.size.height / rule.density.density
        val textDp = layout.size.height / rule.density.density
        assertTrue(
          "«${layout.layoutInput.text.text}» su ${layout.lineCount} righe a 100 %: capsula $chipDp dp, testo $textDp dp (servono >= ${textDp + 16f} dp e > 52 dp)",
          chipDp >= textDp + 16f && chipDp > 52f,
        )
      }
    }
    assertTrue("almeno un suggerimento deve andare su 2 righe su 320 dp a 100 %", wrappedFound)
  }

  /** § 4 · Il tipo dei suggerimenti: «Riprendi» e' l'ultimo e ha la sua parola. */
  @Test
  fun resumeIsTheLastSuggestion() {
    val page = Greetings.emptyPage(Greetings.Band.SERA, emptyList(), hasLastChat = true)
    assertEquals(EmptySuggestion.ResumeLast, page.last())
  }
}
