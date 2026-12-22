@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.Turn
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ExecutionResult
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.QueuedRequest
import dev.pampa.pampai.core.assistant.runtime.TurnQueue
import dev.pampa.pampai.core.assistant.runtime.closeCancelledTurn
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.history.HistoryViewModel
import dev.pampa.pampai.feature.assistant.history.HistorySearch
import dev.pampa.pampai.feature.assistant.history.chatRows
import dev.pampa.pampai.feature.assistant.history.forExistingChats
import dev.pampa.pampai.feature.assistant.session.DraftHandoff
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.6d · Cosa succede alla domanda dopo la X, quando la chat si cancella e quando Android ricrea l'Activity. Vengono dalla
 * verifica 8 (`docs/piano-4.0/revisioni/F6d-verifica8-opus.md`), compreso il gioco di mosse a caso, qui breve e con semi fissi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TakenBackTest {
  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))

  private fun withRuntime(ctx: Context = context, spoken: String? = null, block: suspend (AssistantRuntime, ConversationsRepository, PampaiDatabase) -> Unit) = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(),
      kotlinx.serialization.json.Json, db)
    val runtime = AssistantRuntime(
      context = ctx,
      settingsStore = mockk(relaxed = true) { every { settings } returns MutableStateFlow(dev.antigravity.fluidengine.ai.keys.AiSettings()) },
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
        coEvery { listen(any(), any(), any(), any()) } returns spoken?.let { dev.pampa.pampai.core.assistant.voice.SttResult(it, dev.pampa.pampai.core.assistant.voice.SttSource.entries.first(), 1.0) }
      },
      speaker = mockk(relaxed = true) {
        every { speaking } returns MutableStateFlow(false)
        every { signs } returns MutableStateFlow(0L)
      },
      usage = mockk(relaxed = true), budgets = mockk(relaxed = true), notifications = mockk(relaxed = true), voiceConfirmation = mockk(relaxed = true),
    )
    try {
      runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
      block(runtime, repo, db)
    } finally {
      ChatVmFixture.stopWork(runtime)
      db.close()
    }
  }

  private suspend fun savedChat(repo: ConversationsRepository, temporary: Boolean = false): Long {
    val id = repo.createConversation("Già aperta", 1, temporary = temporary)
    val previous = repo.startTurn(id, Anchor.Continue, "Prima", AskMode.TEXT, emptyList(), 2)
    repo.complete(previous.assistantId, "Fatto", emptyList())
    return id
  }

  private fun vmOn(runtime: AssistantRuntime, repo: ConversationsRepository, id: Long?, saved: SavedStateHandle = SavedStateHandle()): ChatVmFixture {
    val f = ChatVmFixture(context, conversationId = id, queueRuntime = runtime, queueRepository = repo, verifiedForLayout = true, savedState = saved)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    // Il motore finto dimentica davvero, come quello vero.
    every { f.engine.forget(any()) } answers { runtime.forgetConversation(firstArg()) }
    coEvery { f.engine.dropTemporary(any()) } coAnswers {
      repo.deleteTemporary(firstArg()).forEach { runtime.forgetConversation(it) }
    }
    return f
  }

  private suspend fun fail(runtime: AssistantRuntime) {
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    assertTrue(runtime.attach(turn.token, job))
    runtime.publish(turn.token, AssistantState.Failed(turn.request.question, FailureKind.NETWORK, null, null, null))
    runtime.detach(job)
    runtime.deliverResult(turn, ExecutionResult(-1, turn.request.question, null, FailureKind.NETWORK, false))
  }

  private fun unsent(runtime: AssistantRuntime) = runtime.liveTrack.value.unsent
  private fun close(f: ChatVmFixture) = ViewModelStore().apply { put("vecchia", f.vm) }.clear()
  private fun q(item: QueuedRequest) = QueuedQuestion(item.request.question, item.request.attachments, item.request.conversationId, item.request, item.token, item.ended)

  /** X, poi la chat si cancella dal cassetto, poi si apre altro: che cosa resta? */
  private fun crossThenDelete(all: Boolean) = withRuntime { runtime, repo, _ ->
    val other = savedChat(repo)
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(runtime, repo, id)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Domanda segreta"))
    fail(runtime)
    f.vm.unqueue(q(unsent(runtime).single()))
    assertEquals("Domanda segreta", f.vm.field?.text)
    val history = HistoryViewModel(repo, runtime, f.engine)
    val job = if (all) history.deleteAll() else history.delete(id)
    while (!job.isCompleted) { idle(); Thread.sleep(2) }
    assertEquals(null, repo.conversation(id))
    if (all) f.vm.newConversation() else f.vm.open(other)
    idle()
    val rows = repo.chatRows(runtime).first()
    assertTrue("riga per una chat cancellata: ${rows.pending}", rows.pending.isEmpty())
  }
  @Test fun crossThenDeleteChat() = crossThenDelete(false)
  @Test fun crossThenDeleteAll() = crossThenDelete(true)

  /** Mandata, e prima che sia accettata si apre un'altra chat: resta nella sua, non inviata, e in un posto solo. */
  @Test fun aSendCutShortByAnotherChatStaysInItsOwn() {
    for (from in listOf("salvata", "nuova")) for (then in listOf("un'altra", "una nuova", "dalle conversazioni")) withRuntime { runtime, repo, _ -> coroutineScope {
      val name = "$from, poi $then"
      val other = savedChat(repo)
      val id = if (from == "salvata") savedChat(repo) else null
      runtime.selectConversation(id)
      val page = runtime.liveTrack.value.pageKey
      val f = vmOn(runtime, repo, id)
      f.vm.field = ComposerState()
      f.vm.onChatVisible()
      val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
      coEvery { f.engine.preflight(any()) } coAnswers { gate.await() }
      val sending = async(start = CoroutineStart.UNDISPATCHED) { f.vm.send("Domanda appena mandata") }
      if (then == "dalle conversazioni") {
        // Sul telefono la pagina delle conversazioni copre la chat: l'invio si ferma lì, e la chat dopo si sceglie da lei.
        f.vm.onChatHidden(changingConfigurations = true)
        gate.complete(Unit)
        assertEquals(name, false, sending.await())
      }
      if (then == "una nuova") f.vm.newConversation() else f.vm.open(other)
      gate.complete(Unit)
      assertEquals(name, false, sending.await())
      idle()
      assertTrue("$name: niente nella chat nuova", unsent(runtime).isEmpty())
      assertEquals(name, null, runtime.takePendingRequest())
      f.vm.open(id ?: checkNotNull(page))
      idle()
      assertEquals(name, listOf("Domanda appena mandata"), unsent(runtime).map { it.request.question })
      f.vm.retryUnsent(q(unsent(runtime).single()))
      assertEquals(name, "Domanda appena mandata", runtime.takePendingRequest()?.request?.question)
    } }
  }

  /** Di una chat temporanea lasciata, o cancellata, non resta la domanda; una ripresa con la X torna una volta sola. */
  @Test fun aSendCutShortLeavesNoStrayQuestion() = withRuntime { runtime, repo, _ -> coroutineScope {
    val other = savedChat(repo)
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(runtime, repo, id)
    f.vm.field = ComposerState()
    f.vm.onChatVisible()
    assertTrue(f.vm.send("Domanda ripresa"))
    fail(runtime)
    f.vm.unqueue(q(unsent(runtime).single()))
    var gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    coEvery { f.engine.preflight(any()) } coAnswers { gate.await() }
    suspend fun cutShort(text: String, then: suspend () -> Unit) {
      gate = kotlinx.coroutines.CompletableDeferred()
      val sending = async(start = CoroutineStart.UNDISPATCHED) { f.vm.send(text) }
      then()
      gate.complete(Unit)
      assertEquals(text, false, sending.await())
      idle()
    }
    cutShort("Domanda ripresa") { f.vm.open(other) }
    f.vm.field = ComposerState()
    f.vm.open(id)
    assertEquals(listOf("Domanda ripresa"), unsent(runtime).map { it.request.question })

    cutShort("Nella chat cancellata") {
      val job = HistoryViewModel(repo, runtime, f.engine).delete(id)
      while (!job.isCompleted) { idle(); Thread.sleep(2) }
      f.vm.open(other)
    }
    assertTrue(repo.chatRows(runtime).first().pending.isEmpty())

    f.vm.newTemporaryConversation()
    cutShort("Temporanea") { f.vm.open(other) }
    assertTrue(repo.chatRows(runtime).first().pending.isEmpty())
    assertEquals(0, runtime.liveTrack.value.outsideRoom)
  } }

  @Test fun review5DeleteAllWithUnsent() = withRuntime { runtime, repo, _ ->
    val saved = savedChat(repo)
    runtime.selectConversation(null)
    runtime.submit(AssistantRequest(null, "La domanda da riprovare", AskMode.TEXT))
    fail(runtime)
    val rows = repo.chatRows(runtime).first()
    val shown = dev.pampa.pampai.feature.assistant.history.deleteAllMessage(rows.saved.size, repo.observeUtilityChatIds().first().size, runtime.liveTrack.value.outsideRoom)
    assertEquals(1, rows.saved.size)
    assertEquals("La domanda da riprovare", rows.pending.single().title)
    assertEquals(1, unsent(runtime).size)
    val history = HistoryViewModel(repo, runtime, vmOn(runtime, repo, null).engine)
    val job = history.deleteAll()
    kotlinx.coroutines.withTimeout(10_000) { while (!job.isCompleted) { idle(); kotlinx.coroutines.delay(2) } }
    assertEquals(null, repo.conversation(saved))
    assertTrue("foglio=$shown prima=${rows.pending.map { it.title }} dopo=${unsent(runtime).size}",
      unsent(runtime).size == 1 || "non inviat" in shown)
  }

  @Test fun review5DeleteOnlyTheHit() = withRuntime { runtime, repo, _ ->
    val other = savedChat(repo)
    val ids = (1..3).map { n ->
      val id = repo.createConversation("Timer", n.toLong())
      val turn = repo.startTurn(id, Anchor.Continue, "Timer di 5 minuti per le uova", AskMode.TEXT, emptyList(), 100L + n)
      repo.complete(turn.assistantId, "Fatto", emptyList())
      repo.addFailedRun(id, turn.assistantId, 3, 4, "local", null, quick = true)
      id
    }
    val hit = repo.search("uova").first { it.conversationId == ids[1] }
    val history = HistoryViewModel(repo, runtime, vmOn(runtime, repo, null).engine)
    val job = history.delete(hit.conversationId)
    kotlinx.coroutines.withTimeout(10_000) { while (!job.isCompleted) { idle(); kotlinx.coroutines.delay(2) } }
    assertEquals(null, repo.conversation(ids[1]))
    assertEquals(listOf(other), repo.observeConversations().first().map { it.id })
    assertEquals(setOf(ids[0], ids[2]), repo.search("uova").map { it.conversationId }.toSet())
  }

  /** Una chat di soli comandi rapidi non è nel cassetto, ma cercandola si trova e si apre. Cancellata, non si apre una pagina vuota. */
  @Test fun searchOpensACommandChat() = withRuntime { runtime, repo, _ ->
    val id = repo.createConversation("Timer", 1)
    val turn = repo.startTurn(id, Anchor.Continue, "Timer di 5 minuti per le uova sode", AskMode.TEXT, emptyList(), 2)
    repo.complete(turn.assistantId, "Fatto", emptyList())
    repo.addFailedRun(id, turn.assistantId, 3, 4, "local", null, quick = true)
    val f = vmOn(runtime, repo, null)
    val history = HistoryViewModel(repo, runtime, f.engine)
    assertTrue(repo.chatRows(runtime).first().saved.isEmpty())
    val found = HistorySearch("uova", repo.search("uova"))
    assertTrue(found.hits.isNotEmpty())
    assertTrue("senza saperlo sembrerebbe cancellata", found.forExistingChats(emptyList()).hits.isEmpty())
    var unlisted = emptyList<Long>()
    coroutineScope {
      val watching = launch(kotlinx.coroutines.Dispatchers.Default) { history.unlisted.collect { unlisted = it } }
      kotlinx.coroutines.withTimeout(10_000) { while (id !in unlisted) { idle(); kotlinx.coroutines.delay(2) } }
      watching.cancelAndJoin()
    }
    assertEquals(found.hits, found.forExistingChats(emptyList(), unlisted).hits)
    val opened = mutableListOf<Long>()
    suspend fun open() { val job = history.openHit(found.hits.first()) { opened += it.conversationId }; while (!job.isCompleted) { idle(); kotlinx.coroutines.delay(2) } }
    open()
    assertEquals(listOf(id), opened)
    repo.delete(id)
    open()
    assertEquals(listOf(id), opened)
  }

  /** Quarantacinque chat uguali, tutte fuori elenco: con «Mostra altri» la ricerca le raggiunge tutte. */
  @Test fun showMoreReachesEveryCommandChat() = withRuntime { runtime, repo, _ ->
    val ids = (1..45).map { n ->
      val id = repo.createConversation("Accendi la torcia", n.toLong())
      val turn = repo.startTurn(id, Anchor.Continue, "Accendi la torcia", AskMode.TEXT, emptyList(), 100L + n)
      repo.complete(turn.assistantId, "Torcia accesa.", emptyList())
      repo.addFailedRun(id, turn.assistantId, 3, 4, "local", null, quick = true)
      id
    }
    val history = HistoryViewModel(repo, runtime, vmOn(runtime, repo, null).engine)
    suspend fun settled(wanted: (HistorySearch) -> Boolean) = kotlinx.coroutines.withTimeout(20_000) {
      while (!wanted(history.results.value)) { idle(); kotlinx.coroutines.delay(2) }
      history.results.value
    }
    history.setQuery("torcia")
    var shown = settled { it.query == "torcia" }
    assertTrue("i primi non bastano", shown.more)
    while (shown.more) {
      val before = shown.hits.size
      history.showMore()
      shown = settled { it.hits.size > before }
    }
    assertEquals(ids.toSet(), shown.hits.map { it.conversationId }.toSet())
  }

  /** La X in coda in una chat nuova, poi la prima prende l'id e si ferma: la seconda dove torna? */
  @Test fun crossBeforeIdFollowsItsChat() = withRuntime { runtime, repo, _ ->
    val other = savedChat(repo)
    (101L..103L).forEach { runtime.submit(AssistantRequest(it, "altra", AskMode.TEXT)); runtime.takePendingRequest() }
    runtime.selectConversation(null)
    val f = vmOn(runtime, repo, null)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Uno"))
    assertTrue(f.vm.send("Due"))
    f.vm.unqueue(q(runtime.liveTrack.value.queued.last()))
    assertEquals("Due", f.vm.field?.text)
    runtime.cancelConversation(101)
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    assertTrue(runtime.attach(turn.token, job))
    val id = repo.createConversation("Uno", 3)
    runtime.preparingConversation(id, turn.token)
    val started = repo.startTurn(id, Anchor.Continue, "Uno", AskMode.TEXT, emptyList(), 4)
    runtime.questionSaved(turn.token)
    runtime.setActiveConversation(id, Surface.APP, turn.token)
    f.vm.cancel()
    repo.cancel(started.assistantId, null)
    runtime.detach(job)
    f.vm.open(other)
    idle()
    runtime.selectConversation(id)
    assertEquals(listOf("Due"), unsent(runtime).map { it.request.question })
  }

  /** Android rifiuta il servizio (PampAI è dietro quando la trascrizione finisce): la domanda a voce dove resta? */
  private fun spokenRefused(saved: Boolean) {
    val refusing = object : android.content.ContextWrapper(context) {
      override fun startForegroundService(service: android.content.Intent): android.content.ComponentName? = throw IllegalStateException("dietro")
    }
    withRuntime(refusing, "Domanda a voce") { runtime, repo, _ ->
      val id = if (saved) savedChat(repo) else null
      runtime.selectConversation(id)
      runtime.startListening(id)
      repeat(200) { idle(); Thread.sleep(5) }
      val track = runtime.liveTrack.value
      assertEquals(listOf("Domanda a voce"), track.unsent.map { it.request.question })
    }
  }
  @Test fun spokenRefusedNew() = spokenRefused(false)
  @Test fun spokenRefusedSaved() = spokenRefused(true)

  /** X, un suggerimento della pagina vuota (tornata vuota), poi un'altra chat. */
  @Test fun crossThenSuggestionThenLeave() = withRuntime { runtime, repo, _ ->
    val other = savedChat(repo)
    runtime.selectConversation(null)
    val f = vmOn(runtime, repo, null)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Domanda lunga e preziosa"))
    fail(runtime)
    f.vm.unqueue(q(unsent(runtime).single()))
    assertTrue(f.vm.send("Suggerimento toccato"))
    assertEquals("Domanda lunga e preziosa", f.vm.field?.text)
    f.vm.open(other)
    idle()
    val rows = repo.chatRows(runtime).first()
    val all = queue(runtime).let { (field(it, "unsent") as Map<*, *>).values.map { t -> (t as TurnQueue.Turn).request.question } }
    assertTrue("la domanda ripresa non c'è più: $all", "Domanda lunga e preziosa" in all)
  }

  /** X, poi «Modifica» sull'ultimo messaggio, poi un'altra chat. */
  @Test fun crossThenEditLastMessage() = withRuntime { runtime, repo, _ ->
    val other = savedChat(repo)
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(runtime, repo, id)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Domanda ripresa"))
    fail(runtime)
    f.vm.unqueue(q(unsent(runtime).single()))
    // Come `onEdit` di ChatRoute.
    f.vm.field!!.startEditing(repo.observeMessages(id).first().last { it.role == MessageRole.USER })
    f.vm.open(other)
    idle()
    runtime.selectConversation(id)
    assertEquals(listOf("Domanda ripresa"), unsent(runtime).map { it.request.question })
  }

  /** Il vassoio. Lo stato della pagina aspetta Room, qui serve subito. */
  private fun tray(f: ChatVmFixture): List<PendingAttachment> =
    org.robolectric.util.ReflectionHelpers.getField<MutableStateFlow<List<PendingAttachment>>>(f.vm, "pendingAttachments").value

  private val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", byteArrayOf(1, 2))
  private val crop = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", photo.name, byteArrayOf(3))
  private val lastCrop = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", photo.name, byteArrayOf(4))

  /** Una domanda con foto non partita, ripresa con la X, in una chat salvata. */
  private fun withTakenPhoto(
    spoken: String? = null, pills: Boolean = false,
    block: suspend (AssistantRuntime, ConversationsRepository, ChatVmFixture) -> Unit,
  ) = withRuntime(spoken = spoken) { runtime, repo, _ ->
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(runtime, repo, id)
    f.vm.field = ComposerState()
    runtime.submit(AssistantRequest(id, "Guarda questa", AskMode.TEXT, listOf(photo), deep = pills, forceWebSearch = pills))
    fail(runtime)
    f.vm.unqueue(q(unsent(runtime).single()))
    assertEquals(listOf(photo), tray(f))
    block(runtime, repo, f)
  }

  @Test fun suggestionLeavesCropUntilFieldIsSent() = withTakenPhoto(pills = true) { runtime, _, f ->
    f.vm.replaceAttachment(0, crop)
    assertTrue(f.vm.send("Suggerimento toccato"))
    val suggestion = checkNotNull(runtime.takePendingRequest()).request
    assertTrue("il ritaglio è partito col suggerimento", suggestion.attachments.isEmpty())
    assertTrue(!suggestion.deep && !suggestion.forceWebSearch)
    assertEquals(listOf(crop), tray(f))
    assertTrue(f.vm.send(f.vm.field!!.text))
    val sent = runtime.liveTrack.value.queued.single().request
    assertEquals(listOf(crop), sent.attachments)
    assertTrue(sent.deep && sent.forceWebSearch)
    assertTrue(tray(f).isEmpty())
  }

  @Test fun voiceLeavesCropEvenWithSameWords() = withTakenPhoto(spoken = "Guarda questa", pills = true) { runtime, _, f ->
    idle()
    f.vm.replaceAttachment(0, crop)
    f.vm.startVoice(hasComposerText = true)
    val spoken = kotlinx.coroutines.withTimeout(5_000) {
      var item = runtime.takePendingRequest()
      while (item == null) { idle(); kotlinx.coroutines.delay(5); item = runtime.takePendingRequest() }
      item.request
    }
    assertEquals(AskMode.VOICE, spoken.mode)
    assertEquals("Guarda questa", spoken.question)
    assertTrue("il ritaglio è partito a voce", spoken.attachments.isEmpty())
    assertTrue(!spoken.deep && !spoken.forceWebSearch)
    assertEquals(listOf(crop), tray(f))
    assertTrue(f.vm.deepNext.value && f.vm.webSearchNext.value)
  }

  @Test fun retryAfterSwitchUsesOnlyLastCrop() = withTakenPhoto(pills = true) { runtime, repo, f ->
    val id = checkNotNull(runtime.activeConversationId.value)
    f.vm.replaceAttachment(0, crop)
    f.vm.replaceAttachment(0, lastCrop)
    f.vm.open(savedChat(repo))
    assertTrue(tray(f).isEmpty())
    f.vm.open(id)
    val bubble = unsent(runtime).single()
    assertEquals(listOf(lastCrop), bubble.request.attachments)
    f.vm.retryUnsent(q(bubble))
    val sent = checkNotNull(runtime.takePendingRequest()).request
    assertEquals(listOf(lastCrop), sent.attachments)
    assertTrue(sent.deep && sent.forceWebSearch)
    assertTrue(unsent(runtime).isEmpty())
  }

  @Test fun removedPhotoNeverReturnsOnRetry() = withTakenPhoto { runtime, _, f ->
    val id = checkNotNull(runtime.activeConversationId.value)
    f.vm.removeAttachment(0)
    f.vm.newConversation()
    f.vm.open(id)
    f.vm.retryUnsent(q(unsent(runtime).single()))
    assertTrue("l'originale rimosso è stato rimandato", checkNotNull(runtime.takePendingRequest()).request.attachments.isEmpty())
  }

  @Test fun editAfterCropLeavesPhotoAndPillsWithBubble() = withTakenPhoto(pills = true) { runtime, repo, f ->
    val message = repo.observeMessages(checkNotNull(runtime.activeConversationId.value)).first().last { it.role == MessageRole.USER }
    f.vm.replaceAttachment(0, crop)
    f.vm.field!!.startEditing(message)
    assertTrue(f.vm.editAndResend(message, "Prima, corretta"))
    val edit = checkNotNull(runtime.takePendingRequest()).request
    assertTrue("la modifica ha preso il ritaglio", edit.attachments.isEmpty())
    assertTrue(!edit.forceWebSearch && !f.vm.deepNext.value)
    val bubble = unsent(runtime).single().request
    assertEquals(listOf(crop), bubble.attachments)
    assertTrue(bubble.deep && bubble.forceWebSearch)
  }

  /** Stesso testo, nome e byte, ma due domande diverse. La seconda è ripresa dalla coda. */
  @Test fun twoCrossesKeepTheirOwnPhotosAndLeaveFreeAttachmentAlone() = withTakenPhoto { runtime, _, f ->
    val id = checkNotNull(runtime.activeConversationId.value)
    val twin = PendingAttachment(photo.kind, photo.mime, photo.name, photo.bytes.copyOf())
    val document = PendingAttachment(AttachmentKind.DOCUMENT, "text/plain", "prova.txt", byteArrayOf(5))
    runtime.submit(AssistantRequest(id, "In corso", AskMode.TEXT))
    runtime.submit(AssistantRequest(id, "Guarda questa", AskMode.TEXT, listOf(twin, document)))
    f.vm.unqueue(q(runtime.liveTrack.value.queued.single()))
    val extra = DraftHandoff(id, "", listOf(photo), null)
    assertTrue(f.vm.acceptHandoff(DraftHandoffs.put(extra), id))
    val free = tray(f).last()
    assertEquals(listOf(twin, document, photo, free), tray(f))
    f.vm.replaceAttachment(2, crop)
    f.vm.removeAttachment(0)
    assertTrue(f.vm.send("Altro"))
    assertEquals(listOf(free), runtime.liveTrack.value.queued.single().request.attachments)
    assertEquals(listOf(document, crop), tray(f))
    f.vm.newConversation()
    f.vm.open(id)
    assertEquals(listOf(listOf(crop), listOf(document)), unsent(runtime).map { it.request.attachments })
  }

  @Test fun recreatedActivityRestoresCropThenForgetsRemovedCrop() = withTakenPhoto { runtime, repo, f ->
    val id = checkNotNull(runtime.activeConversationId.value)
    fun recreate(old: ChatVmFixture): ChatVmFixture {
      val saved = SavedStateHandle(old.savedState.keys().associateWith { old.savedState.get<Any?>(it) })
      close(old)
      val back = vmOn(runtime, repo, id, saved)
      back.vm.field = ComposerState("Guarda questa")
      assertTrue(unsent(runtime).isEmpty())
      return back
    }
    f.vm.replaceAttachment(0, crop)
    val back = recreate(f)
    assertEquals(listOf(crop), tray(back))
    back.vm.removeAttachment(0)
    assertTrue(tray(recreate(back)).isEmpty())
  }

  @Test fun deletingChatCannotReleaseCropToNewSuggestion() = withTakenPhoto { runtime, repo, f ->
    val id = checkNotNull(runtime.activeConversationId.value)
    f.vm.replaceAttachment(0, crop)
    val job = HistoryViewModel(repo, runtime, f.engine).delete(id)
    while (!job.isCompleted) { idle(); Thread.sleep(2) }
    assertEquals(null, repo.conversation(id))
    assertTrue(f.vm.send("Altro"))
    assertTrue("il ritaglio della chat cancellata è partito", checkNotNull(runtime.takePendingRequest()).request.attachments.isEmpty())
    f.vm.newConversation()
    assertTrue(repo.chatRows(runtime).first().pending.none { it.key == id })
  }

  /** Invio dal campo dopo la correzione a mano consegna il testo aggiornato e il suo ritaglio. */
  @Test fun manuallyChangedDraftKeepsCropAndPills() = withTakenPhoto(pills = true) { runtime, _, f ->
    f.vm.replaceAttachment(0, crop)
    f.vm.field!!.text = "Guarda questa meglio"
    assertTrue(f.vm.send(f.vm.field!!.text))
    val sent = checkNotNull(runtime.takePendingRequest()).request
    assertEquals("Guarda questa meglio", sent.question)
    assertEquals(listOf(crop), sent.attachments)
    assertTrue(sent.deep && sent.forceWebSearch)
    assertTrue(tray(f).isEmpty())
    f.vm.newConversation()
    assertTrue(runtime.liveTrack.value.newChats.none { it.failed })
  }

  @Test fun editedCropStaysWithDraftOnSuggestion() = withTakenPhoto(pills = true) { runtime, _, f ->
    val field = checkNotNull(f.vm.field)
    f.vm.replaceAttachment(0, crop)
    field.text = "Leggi solo il titolo"
    f.vm.replaceAttachment(0, lastCrop)
    // Anche con le stesse parole, il suggerimento non equivale a Invio.
    assertTrue(f.vm.send(field.text, suggestion = true))
    val suggestion = checkNotNull(runtime.takePendingRequest()).request
    assertTrue(suggestion.attachments.isEmpty())
    assertTrue(!suggestion.deep && !suggestion.forceWebSearch)
    assertEquals("Leggi solo il titolo", field.text)
    assertEquals(listOf(lastCrop), tray(f))
    assertTrue(f.vm.send(field.text))
    val sent = runtime.liveTrack.value.queued.single().request
    assertEquals(listOf(lastCrop), sent.attachments)
    assertTrue(sent.deep && sent.forceWebSearch)
    assertTrue(tray(f).isEmpty())
  }

  @Test fun editedCropStaysWithDraftOnVoice() = withTakenPhoto(spoken = "Altra domanda") { runtime, _, f ->
    idle()
    val field = checkNotNull(f.vm.field)
    f.vm.replaceAttachment(0, crop)
    field.text = "Questa è la versione corretta"
    f.vm.startVoice(hasComposerText = true)
    val spoken = kotlinx.coroutines.withTimeout(5_000) {
      var item = runtime.takePendingRequest()
      while (item == null) { idle(); kotlinx.coroutines.delay(5); item = runtime.takePendingRequest() }
      item.request
    }
    assertEquals(AskMode.VOICE, spoken.mode)
    assertTrue(spoken.attachments.isEmpty())
    assertEquals("Questa è la versione corretta", field.text)
    assertEquals(listOf(crop), tray(f))
    assertTrue(f.vm.send(field.text))
    assertEquals(listOf(crop), runtime.liveTrack.value.queued.single().request.attachments)
    assertTrue(tray(f).isEmpty())
  }

  /** Anche col campo vuoto, solo Invio consegna la foto della X. Un allegato libero parte come prima. */
  private fun cancelEdit(voice: Boolean, recoveredEdit: Boolean) = withRuntime(spoken = "Altra domanda") { runtime, repo, _ ->
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(runtime, repo, id)
    val field = ComposerState()
    f.vm.field = field
    val messages = repo.observeMessages(id).first()
    val original = messages.single { it.role == MessageRole.USER }
    val request = if (recoveredEdit) {
      AssistantRequest(id, original.text, AskMode.TEXT, listOf(photo), anchor = Anchor.Edit(original.id))
    } else AssistantRequest(id, "Domanda ripresa", AskMode.TEXT, listOf(photo))
    runtime.submit(request)
    fail(runtime)
    f.vm.unqueue(q(unsent(runtime).single()))
    f.vm.replaceAttachment(0, crop)
    if (!recoveredEdit) {
      field.text = "Correzione a mano"
      field.startEditing(original)
    }
    assertEquals(original.text, field.text)
    assertEquals(original.id, field.editing?.messageId)
    field.cancelEditing(messages)
    assertEquals("", field.text)
    assertEquals(null, field.editing)
    assertEquals(listOf(crop), tray(f))
    f.vm.replaceAttachment(0, lastCrop)
    assertTrue(f.vm.acceptHandoff(DraftHandoffs.put(DraftHandoff(id, "", listOf(photo), null)), id))
    val free = tray(f).last()
    idle()
    if (voice) f.vm.startVoice(hasComposerText = false)
    else assertTrue(f.vm.send("Altra domanda", suggestion = true))
    val other = kotlinx.coroutines.withTimeout(5_000) {
      var item = runtime.takePendingRequest()
      while (item == null) { idle(); kotlinx.coroutines.delay(5); item = runtime.takePendingRequest() }
      item.request
    }
    assertEquals(if (voice) AskMode.VOICE else AskMode.TEXT, other.mode)
    assertEquals(listOf(free), other.attachments)
    assertEquals(listOf(lastCrop), tray(f))
    assertTrue(f.vm.send(field.text))
    assertEquals(listOf(lastCrop), runtime.liveTrack.value.queued.single().request.attachments)
    assertTrue(tray(f).isEmpty())
  }

  @Test fun cancelEditFromCrossThenSuggestion() = cancelEdit(voice = false, recoveredEdit = true)
  @Test fun cancelEditFromCrossThenVoice() = cancelEdit(voice = true, recoveredEdit = true)
  @Test fun cancelEditAfterCorrectionThenSuggestion() = cancelEdit(voice = false, recoveredEdit = false)
  @Test fun cancelEditAfterCorrectionThenVoice() = cancelEdit(voice = true, recoveredEdit = false)

  /** La bozza corretta viene inviata con la sua foto. Se fallisce ancora, l'oggetto è lo stesso ma il gettone è nuovo. */
  @Test fun cropAfterCorrectedResendBelongsToSecondCross() = withTakenPhoto { runtime, _, f ->
    val field = checkNotNull(f.vm.field)
    field.text = "Guarda questa meglio"
    f.vm.replaceAttachment(0, crop)
    assertTrue(f.vm.send(field.text))
    field.left(field.leave())
    fail(runtime)
    val second = unsent(runtime).single()
    assertEquals(listOf(crop), second.request.attachments)
    f.vm.unqueue(q(second))
    f.vm.replaceAttachment(0, lastCrop)
    assertTrue(f.vm.send("Suggerimento toccato", suggestion = true))
    assertTrue("il secondo ritaglio è partito col suggerimento", checkNotNull(runtime.takePendingRequest()).request.attachments.isEmpty())
    assertEquals(listOf(lastCrop), runtime.takenBack(second.token)?.request?.attachments)
    assertEquals(listOf(lastCrop), tray(f))
  }

  @Test fun cropDuringPreflightCannotSendOldBytes() = withTakenPhoto { runtime, _, f ->
    coEvery { f.engine.preflight(any()) } coAnswers { f.vm.replaceAttachment(0, crop) }
    assertEquals(false, f.vm.send(f.vm.field!!.text))
    assertEquals(null, runtime.takePendingRequest())
    assertEquals(listOf(crop), tray(f))
  }

  /** Anche il controllo preliminare può usare il supporto visivo. La foto è stata tolta prima che inizi. */
  @Test fun removalBeforeModelLoadsSkipsPreflight() = withTakenPhoto { runtime, _, f ->
    val loaded = runtime.modelSelection.loaded
    loaded.value = false
    coroutineScope {
      val sending = async(start = CoroutineStart.UNDISPATCHED) { f.vm.send(f.vm.field!!.text) }
      assertTrue(!sending.isCompleted)
      f.vm.removeAttachment(0)
      loaded.value = true
      assertEquals(false, sending.await())
    }
    coVerify(exactly = 0) { f.engine.preflight(any()) }
    assertEquals(null, runtime.takePendingRequest())
  }

  /** Il suggerimento parte senza la foto, che aspetta nel campo con la sua domanda. Cambiata a mano, la domanda la porta con sé. */
  @Test fun suggestionLeavesPhotos() = withTakenPhoto { runtime, _, f ->
    assertTrue(f.vm.send("Suggerimento toccato"))
    assertEquals(emptyList<PendingAttachment>(), checkNotNull(runtime.takePendingRequest()).request.attachments)
    assertEquals(listOf(photo), tray(f))
    f.vm.field?.text = "Guarda questa foto"
    assertTrue(f.vm.send("Guarda questa foto"))
    assertEquals(listOf(photo), runtime.liveTrack.value.queued.single().request.attachments)
  }

  /** «Modifica» riscrive il campo: la domanda torna bolla subito, e la sua foto non resta nel vassoio della modifica. */
  @Test fun editReturnsPhotosToo() = withTakenPhoto { runtime, repo, f ->
    f.vm.field!!.startEditing(repo.observeMessages(checkNotNull(runtime.activeConversationId.value)).first().last { it.role == MessageRole.USER })
    assertEquals(listOf(photo), unsent(runtime).single().request.attachments)
    assertEquals(emptyList<PendingAttachment>(), tray(f))
  }

  /** Android distrugge l'Activity e la ricrea col suo campo: la domanda è solo lì, e da lì può ancora tornare bolla. */
  @Test fun recreatedActivityHasItOnce() = withTakenPhoto { runtime, repo, f ->
    val saved = SavedStateHandle(f.savedState.keys().associateWith { f.savedState.get<Any?>(it) })
    close(f)
    assertEquals("mentre non c'è, è al sicuro nella sua chat", listOf("Guarda questa"), unsent(runtime).map { it.request.question })
    val back = vmOn(runtime, repo, runtime.activeConversationId.value, saved)
    back.vm.field = ComposerState("Guarda questa")
    assertTrue(unsent(runtime).isEmpty())
    assertEquals(listOf(photo), tray(back))
    val id = checkNotNull(runtime.activeConversationId.value)
    back.vm.newConversation()
    runtime.selectConversation(id)
    assertEquals(listOf(photo), unsent(runtime).single().request.attachments)
  }

  /** La vecchia Activity finisce mentre un dialogo copre la nuova: la temporanea aperta lì resta. */
  @Test fun coveredNewPageKeepsItsTemporaryChat() = withRuntime { runtime, repo, _ ->
    val old = vmOn(runtime, repo, null)
    val id = savedChat(repo, temporary = true)
    val new = vmOn(runtime, repo, id)
    runtime.selectConversation(id)
    assertEquals(false, runtime.appInForeground)
    close(old)
    repeat(20) { idle(); Thread.sleep(5) }
    coVerify(exactly = 0) { old.engine.dropTemporary(any()) }
    assertTrue(repo.conversation(id) != null)
    close(new)
    repeat(20) { idle(); Thread.sleep(5) }
    assertEquals("l'ultima chiude davvero", null, repo.conversation(id))
  }

  private fun queue(runtime: AssistantRuntime): Any = AssistantRuntime::class.java.getDeclaredField("turns").apply { isAccessible = true }.get(runtime)
  private fun field(q: Any, name: String): Any = TurnQueue::class.java.getDeclaredField(name).apply { isAccessible = true }.get(q)

  private class Sim(val item: QueuedRequest, val job: Job) {
    var stage = 0
    var conv = 0L
    var turn: Turn? = null
  }

  @Test fun gameOnePage() = game(1001..1040)
  @Test fun gameTwoActivities() = game(5001..5040, swap = true)
  @Test fun gameWithDeletions() = game(1..40, delete = true)
  @Test fun gameWithSlowSends() = game(8001..8120, slow = true)

  private fun game(seeds: IntRange, swap: Boolean = false, delete: Boolean = false, slow: Boolean = false) {
    val problems = seeds.mapNotNull { seed -> one(seed, swap, delete, slow)?.let { "seme $seed: $it" } }
    assertTrue(problems.joinToString("\n"), problems.isEmpty())
  }

  /** 70 mosse a caso. Dopo ognuna ogni domanda mandata deve stare in un posto solo, e ogni bolla in una chat a cui si arriva. */
  private fun one(seed: Int, swap: Boolean, delete: Boolean, slow: Boolean): String? {
    var result: String? = null
    withRuntime { runtime, repo, db -> coroutineScope {
      val r = Random(seed)
      val moves = (0..19) + (if (swap) 20..21 else emptyList<Int>()) + (if (delete) 22..23 else emptyList<Int>()) + (if (slow) 24..29 else emptyList<Int>())
      // Una domanda che non è ancora stata accettata: parte o si ferma quando si apre il cancello.
      var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
      var leaving: Job? = null
      fun held(page: ChatVmFixture) = page.also { coEvery { it.engine.preflight(any()) } coAnswers { gate?.await() } }
      val log = mutableListOf<String>()
      savedChat(repo); savedChat(repo)
      val screenA = Any()
      runtime.appShown(screenA, true)
      var f = held(vmOn(runtime, repo, null))
      var composer = ComposerState()
      var epoch = f.vm.composerEpoch.value
      f.vm.field = composer
      f.vm.onChatVisible()
      val sims = mutableListOf<Sim>()
      val pages = mutableListOf(f)
      val tracked = linkedSetOf<String>()
      var dying: Pair<ChatVmFixture, Any>? = null
      var dyingEpoch = 0L
      var screen: Any = screenA
      var serial = 0
      fun compose() {
        if (epoch != f.vm.composerEpoch.value) { composer = ComposerState(); epoch = f.vm.composerEpoch.value }
        f.vm.field = composer
      }
      suspend fun cancelled(s: Sim) {
        s.turn?.let { t -> closeCancelledTurn(repo, t, null, 1, 2, emptyList(), emptyList()) }
        runtime.publish(s.item.token, AssistantState.Cancelled(s.item.request.question, null))
        runtime.detach(s.job); sims -= s
      }
      suspend fun failed(s: Sim) {
        s.turn?.let { repo.fail(it.assistantId, FailureKind.NETWORK, null) }
        runtime.publish(s.item.token, AssistantState.Failed(s.item.request.question, FailureKind.NETWORK, null, null, null))
        runtime.detach(s.job); sims -= s
        runtime.deliverResult(s.item, ExecutionResult(if (s.turn == null) -1 else s.conv, s.item.request.question, null, FailureKind.NETWORK, false))
      }
      suspend fun step(s: Sim) {
        if (s.job.isCancelled) return cancelled(s)
        val req = s.item.request
        when (s.stage) {
          0 -> {
            if (r.nextInt(3) == 0) return failed(s)
            s.conv = req.conversationId?.takeIf { repo.conversation(it) != null } ?: repo.createConversation(req.question, 3, temporary = req.temporary)
            val newHistory = req.conversationId == null && req.surface == Surface.APP && !req.temporary && !req.locked
            if (!newHistory) runtime.setActiveConversation(s.conv, req.surface, s.item.token)
            try { runtime.preparingConversation(s.conv, s.item.token) } catch (e: CancellationException) { return cancelled(s) }
            s.stage = 1
          }
          1 -> {
            if (r.nextInt(5) == 0) return failed(s)
            s.turn = repo.startTurn(s.conv, req.anchor, req.question, req.mode, req.attachments, 4)
            runtime.questionSaved(s.item.token)
            if (req.conversationId == null) runtime.setActiveConversation(s.conv, req.surface, s.item.token)
            s.stage = 2
          }
          2 -> { runtime.publish(s.item.token, AssistantState.Answering(req.question, "par", ProviderId.GROQ)); s.stage = 3 }
          else -> {
            if (r.nextInt(3) == 0) return failed(s)
            repo.complete(s.turn!!.assistantId, "Risposta", emptyList())
            runtime.publish(s.item.token, AssistantState.Done(req.question, "Risposta", emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 1L))
            runtime.detach(s.job); sims -= s
            runtime.deliverResult(s.item, ExecutionResult(s.conv, req.question, "Risposta", null, false))
          }
        }
      }
      fun rows(): List<String> = db.openHelper.readableDatabase.query("SELECT text FROM messages WHERE role = 'USER'").use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0)) }
      }
      suspend fun check(op: String): String? {
        val q = queue(runtime)
        @Suppress("UNCHECKED_CAST") val running = (field(q, "running") as Map<Long, TurnQueue.Turn>).values.toList()
        @Suppress("UNCHECKED_CAST") val waiting = (field(q, "waiting") as List<TurnQueue.Turn>).toList()
        @Suppress("UNCHECKED_CAST") val kept = (field(q, "unsent") as Map<Long, TurnQueue.Turn>).values.toList()
        val room = rows()
        val shown = runtime.liveTrack.value.newChats.map { it.key }.toSet()
        for (t in kept) {
          if (t.key > 0 && repo.conversation(t.key) == null) return "bolla in una chat che non esiste ## ${t.key} ${t.request.question} ${log.takeLast(14)}"
          if (t.key != runtime.liveTrack.value.pageKey && t.key !in shown && !t.request.temporary) return "bolla irraggiungibile ## ${t.key} ${log.takeLast(14)}"
        }
        for (token in tracked) {
          val places = buildList {
            room.filter { token in it }.forEach { _ -> add("room") }
            running.filter { token in it.request.question && !it.kept && !it.discarded }.forEach { _ -> add("corre") }
            waiting.filter { token in it.request.question }.forEach { _ -> add("coda") }
            kept.filter { token in it.request.question }.forEach { _ -> add("bolla") }
            if (token in composer.all && epoch == f.vm.composerEpoch.value) add("campo")
            dying?.first?.vm?.field?.let { if (token in it.all && dyingEpoch == dying?.first?.vm?.composerEpoch?.value) add("campo-vecchio") }
          }
          if (places.size != 1) return "domanda in ${places.size} posti $places ## $token dopo $op: ${log.takeLast(16)}"
        }
        return null
      }
      loop@ for (n in 0 until 70) {
        val op = moves.random(r)
        // Mentre una domanda sta partendo il tasto è «Ferma»: le altre aspettano.
        if (leaving != null && (op in 0..2 || op in 16..18)) continue
        when (op) {
          in 24..29 -> {
            val going = leaving
            if (going != null) {
              if (op == 29) going.cancel() else gate?.complete(Unit)
              going.join()
              log += if (op == 29) "ferma prima che parta" else "apre il cancello"
            } else {
              compose()
              if (composer.text.isBlank()) composer.fill("[${++serial}]")
              val here = composer
              val edit = here.editing
              val target = edit?.resolve(runtime.activeConversationId.value?.let { repo.observeMessages(it).first() }.orEmpty())
              if (edit == null || target != null) {
                gate = kotlinx.coroutines.CompletableDeferred()
                val sentence = here.leave()
                val tokens = Regex("\\[\\d+]").findAll(sentence.text).map { it.value }.toList()
                tracked += tokens
                leaving = launch(start = CoroutineStart.UNDISPATCHED) {
                  try {
                    if (if (target == null) f.vm.send(sentence.text) else f.vm.editAndResend(target, sentence.text)) here.left(sentence)
                  } finally {
                    // Rifiutata è di nuovo una bozza, che si può buttare. Se la chat è cambiata è una bolla, e resta.
                    if (here.leaving === sentence) tracked -= tokens.toSet()
                    here.putBack(sentence)
                    gate = null
                    leaving = null
                  }
                }
                log += "manda piano ${sentence.text} edit=${edit != null} chat=${runtime.liveTrack.value.pageKey}"
              }
            }
          }
          in 0..2 -> {
            compose()
            val blank = composer.text.isBlank()
            val typed = if (blank) "[${++serial}]" else composer.text
            if (blank) composer.fill(typed)
            val edit = composer.editing
            val messages = runtime.activeConversationId.value?.let { repo.observeMessages(it).first() }.orEmpty()
            val target = edit?.resolve(messages)
            // Come fa la pagina: il campo si svuota, e la frase rifiutata torna davanti.
            val sentence = composer.leave()
            val ok = when {
              edit == null -> f.vm.send(typed)
              target != null -> f.vm.editAndResend(target, typed)
              else -> false
            }
            if (ok) { composer.left(sentence); Regex("\\[\\d+]").findAll(typed).forEach { tracked += it.value } }
            else if (blank) composer.letGo()
            else composer.putBack(sentence)
            log += "manda $typed ok=$ok edit=${edit != null} chat=${runtime.liveTrack.value.pageKey}"
          }
          in 3..8 -> {
            runtime.takePendingRequest()?.let { item ->
              val job = Job()
              if (runtime.attach(item.token, job)) sims += Sim(item, job) else runtime.releaseUnattached(item.token)
            }
            sims.randomOrNull(r)?.let { s -> log += "motore ${s.item.request.question} tappa=${s.stage} ferma=${s.job.isCancelled}"; step(s) }
          }
          9 -> { f.vm.cancel(); log += "ferma" }
          in 10..11 -> {
            compose()
            val t = runtime.liveTrack.value
            (t.unsent + t.queued).randomOrNull(r)?.let { f.vm.unqueue(q(it)); log += "X ${it.request.question}" }
          }
          in 12..13 -> {
            unsent(runtime).randomOrNull(r)?.let { f.vm.retryUnsent(q(it)); if (r.nextBoolean()) f.vm.retryUnsent(q(it)); log += "riprova ${it.request.question}" }
          }
          14 -> { f.vm.newConversation(); log += "nuova" }
          15 -> {
            val keys = repo.observeConversations().first().map { it.id } + runtime.liveTrack.value.newChats.map { it.key }
            keys.randomOrNull(r)?.let { f.vm.open(it); log += "apri $it" }
          }
          16 -> { f.vm.newConversation(); f.vm.quoteShared("condiviso"); compose(); log += "condividi"
            if (f.vm.shared.value?.text != "condiviso") { result = "testo condiviso perso ## $log"; break@loop }
            f.vm.removeShared() }
          17 -> {
            compose()
            val id = runtime.activeConversationId.value
            // Anche col campo pieno: una domanda ripresa con la X deve tornare bolla.
            if (id != null) {
              val m = repo.observeMessages(id).first().filter { it.role == MessageRole.USER }.randomOrNull(r)
              if (m != null) {
                composer.startEditing(m); val text = "[${++serial}]"; composer.text = text
                val sentence = composer.leave()
                if (f.vm.editAndResend(m, text)) { composer.left(sentence); tracked += text } else composer.letGo()
                log += "modifica $text ok=${text in tracked}"
              }
            }
          }
          18 -> {
            compose()
            val text = "[${++serial}]"
            if (f.vm.send(text)) tracked += text
            log += "suggerimento $text"
          }
          19 -> if (dying == null) {
            // Android distrugge l'Activity e la ricrea con il suo campo.
            compose()
            val saved = SavedStateHandle(f.savedState.keys().associateWith { f.savedState.get<Any?>(it) })
            val going = leaving
            val (text, source, edit) = Triple(composer.all, composer.leaving?.source ?: composer.source, composer.leaving?.editing ?: composer.editing)
            close(f)
            // Con la pagina si ferma anche l'invio che teneva: la frase torna nel campo nuovo.
            going?.cancel()
            going?.join()
            f = held(vmOn(runtime, repo, runtime.activeConversationId.value, saved)).also { pages += it }
            composer = ComposerState().apply { fill(text, source, edit) }
            epoch = f.vm.composerEpoch.value
            f.vm.field = composer
            f.vm.onChatVisible()
            log += "Activity ricreata"
          }
          in 20..21 -> {
            val old = dying
            if (old == null) {
              // La nuova Activity è davanti, la vecchia finirà dopo. Da icona: pagina nuova.
              val next = held(vmOn(runtime, repo, runtime.activeConversationId.value)).also { pages += it }
              val nextScreen = Any()
              dying = f to screen; dyingEpoch = epoch
              runtime.appShown(screen, false); f.vm.onChatHidden()
              runtime.appShown(nextScreen, true)
              f = next; screen = nextScreen; composer = ComposerState(); epoch = f.vm.composerEpoch.value; f.vm.field = composer
              f.vm.onChatVisible()
              if (r.nextBoolean()) f.vm.newConversation()
              log += "altra Activity"
            } else {
              close(old.first)
              dying = null
              log += "finisce la vecchia"
            }
          }
          22 -> {
            val id = repo.observeConversations().first().map { it.id }.randomOrNull(r)
            if (id != null && sims.none { it.item.request.conversationId == id || it.conv == id }) {
              val q = queue(runtime)
              @Suppress("UNCHECKED_CAST") val gone = (field(q, "waiting") as List<TurnQueue.Turn>).filter { it.key == id } +
                listOf("unsent", "held").flatMap { (field(q, it) as Map<Long, TurnQueue.Turn>).values }.filter { it.key == id }
              gone.forEach { t -> Regex("\\[\\d+]").findAll(t.request.question).forEach { tracked -= it.value } }
              repo.observeMessages(id).first().forEach { m -> Regex("\\[\\d+]").findAll(m.text).forEach { tracked -= it.value } }
              @Suppress("UNCHECKED_CAST") val runs = (field(q, "running") as Map<Long, TurnQueue.Turn>).values.filter { it.key == id }
              if (runs.isEmpty()) {
                val job = HistoryViewModel(repo, runtime, f.engine).delete(id)
                while (!job.isCompleted) { idle(); Thread.sleep(1) }
                // Le altre versioni tolte con la chat non si contano più.
                val left = rows()
                tracked.removeAll { token -> left.none { token in it } && (listOf("waiting") .flatMap { field(q, it) as List<*> } + (field(q, "running") as Map<*, *>).values + (field(q, "unsent") as Map<*, *>).values).none { token in (it as TurnQueue.Turn).request.question } && token !in composer.text }
                log += "cancella $id"
              }
            }
          }
          23 -> runtime.liveTrack.value.newChats.filter { it.failed }.randomOrNull(r)?.let { row ->
            @Suppress("UNCHECKED_CAST") fun bubbles() = (field(queue(runtime), "unsent") as Map<Long, TurnQueue.Turn>).values.map { it.request.question }
            val before = bubbles()
            HistoryViewModel(repo, runtime, f.engine).deleteUnsent(row)
            val gone = before - bubbles().toSet()
            if (gone.size != 1) { result = "«Elimina» ha tolto $gone"; break@loop }
            tracked -= Regex("\\[\\d+]").findAll(gone.single()).map { it.value }.toSet()
            log += "elimina riga ${row.title}"
          }
        }
        idle()
        check(op.toString())?.let { result = "$it"; break@loop }
      }
      leaving?.cancel()
      sims.forEach { it.job.cancel() }
      pages.forEach(::close)
      idle()
    } }
    io.mockk.clearAllMocks()
    return result
  }
}
