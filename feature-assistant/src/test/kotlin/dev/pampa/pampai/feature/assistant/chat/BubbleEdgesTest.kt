@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ExecutionResult
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.QueuedRequest
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.history.HistoryViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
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
 * F12.pampai.6d · Le prove della verifica 9 (`docs/piano-4.0/revisioni/F6d-verifica9-opus.md`): pillole della domanda ripresa, notifiche
 * che se ne vanno con la loro bolla, «Elimina», «Riprova» rifiutato, la voce. La nota 3b resta com'è, e la sua prova non è qui.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BubbleEdgesTest {
  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
  private fun settle(n: Int = 200) = repeat(n) { idle(); Thread.sleep(5) }

  /** Rifiuta il servizio solo quando [refuse] è vero. */
  private class Door(base: Context) : android.content.ContextWrapper(base) {
    @Volatile var refuse = false
    override fun startForegroundService(service: android.content.Intent): android.content.ComponentName? =
      if (refuse) throw IllegalStateException("dietro") else super.startForegroundService(service)
  }

  private class Env(val runtime: AssistantRuntime, val repo: ConversationsRepository, val db: PampaiDatabase, val notes: AssistantNotifications, val door: Door)

  private fun withRuntime(spoken: String? = null, block: suspend Env.() -> Unit) = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(),
      kotlinx.serialization.json.Json, db)
    val notes = mockk<AssistantNotifications>(relaxed = true)
    val door = Door(context)
    val runtime = AssistantRuntime(
      context = door,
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
      usage = mockk(relaxed = true), budgets = mockk(relaxed = true), notifications = notes, voiceConfirmation = mockk(relaxed = true),
    )
    try {
      runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT))
      Env(runtime, repo, db, notes, door).block()
    } finally {
      runtime.scope.cancel()
      db.close()
    }
  }

  private suspend fun savedChat(repo: ConversationsRepository, temporary: Boolean = false): Long {
    val id = repo.createConversation("Già aperta", 1, temporary = temporary)
    val previous = repo.startTurn(id, Anchor.Continue, "Prima", AskMode.TEXT, emptyList(), 2)
    repo.complete(previous.assistantId, "Fatto", emptyList())
    return id
  }

  private fun Env.vmOn(id: Long?, saved: SavedStateHandle = SavedStateHandle()): ChatVmFixture {
    val f = ChatVmFixture(context, conversationId = id, queueRuntime = runtime, queueRepository = repo, verifiedForLayout = true, savedState = saved)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    every { f.engine.forget(any()) } answers { runtime.forgetConversation(firstArg()) }
    coEvery { f.engine.dropTemporary(any()) } coAnswers {
      repo.deleteTemporary(firstArg()).forEach { runtime.forgetConversation(it) }
    }
    return f
  }

  private suspend fun Env.fail() {
    val turn = checkNotNull(runtime.takePendingRequest())
    val job = Job()
    assertTrue(runtime.attach(turn.token, job))
    runtime.publish(turn.token, AssistantState.Failed(turn.request.question, FailureKind.NETWORK, null, null, null))
    runtime.detach(job)
    runtime.deliverResult(turn, ExecutionResult(-1, turn.request.question, null, FailureKind.NETWORK, false))
  }

  private fun Env.unsent() = runtime.liveTrack.value.unsent
  private fun close(f: ChatVmFixture) = ViewModelStore().apply { put("vecchia", f.vm) }.clear()
  private fun q(item: QueuedRequest) = QueuedQuestion(item.request.question, item.request.attachments, item.request.conversationId, item.request, item.token, item.ended)
  private fun tray(f: ChatVmFixture): List<PendingAttachment> =
    org.robolectric.util.ReflectionHelpers.getField<MutableStateFlow<List<PendingAttachment>>>(f.vm, "pendingAttachments").value
  private fun flag(f: ChatVmFixture, name: String): Boolean =
    org.robolectric.util.ReflectionHelpers.getField<MutableStateFlow<Boolean>>(f.vm, name).value
  private val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", byteArrayOf(1, 2))

  /** Una domanda con «Cerca sul web» e «Approfondisci», non partita, ripresa con la X. */
  private suspend fun Env.takenWithPills(): Pair<Long, ChatVmFixture> {
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(id)
    f.vm.field = ComposerState()
    runtime.submit(AssistantRequest(id, "Cerca con calma", AskMode.TEXT, listOf(photo), deep = true, forceWebSearch = true))
    fail()
    f.vm.unqueue(q(unsent().single()))
    assertEquals("Cerca con calma", f.vm.field?.text)
    assertTrue(flag(f, "webSearchNext") && flag(f, "deepNext"))
    return id to f
  }

  // R1 · regola 4: un suggerimento non manda le pillole della domanda ripresa, e non gliele porta via.
  @Test fun suggestionLeavesPills() = withRuntime {
    val (_, f) = takenWithPills()
    assertTrue(f.vm.send("Suggerimento toccato"))
    val sent = checkNotNull(runtime.takePendingRequest()).request
    val problems = buildList {
      if (sent.attachments.isNotEmpty()) add("foto partita col suggerimento")
      if (sent.forceWebSearch) add("«Cerca sul web» partita col suggerimento")
      if (sent.deep) add("«Approfondisci» partita col suggerimento")
      if (!flag(f, "webSearchNext")) add("«Cerca sul web» tolta alla domanda ripresa")
      if (!flag(f, "deepNext")) add("«Approfondisci» tolta alla domanda ripresa")
    }
    assertTrue(problems.joinToString("; "), problems.isEmpty())
  }

  // R1 · regola 4: «Modifica» rimette la domanda bolla, ma la pillola resta nel campo e parte con la modifica.
  @Test fun editAfterCrossLeavesPills() = withRuntime {
    val (id, f) = takenWithPills()
    val message = repo.observeMessages(id).first().last { it.role == MessageRole.USER }
    f.vm.field!!.startEditing(message)
    assertEquals(listOf("Cerca con calma"), unsent().map { it.request.question })
    assertTrue(f.vm.editAndResend(message, "Prima, corretta"))
    val sent = runtime.liveTrack.value.let { checkNotNull(runtime.takePendingRequest()).request }
    assertEquals("la modifica non deve avere «Cerca sul web» della bolla", false, sent.forceWebSearch)
  }

  // Nota 3a: la voce (il tasto dell'assistente con PampAI davanti) parte senza la foto della domanda ripresa, che resta nel campo con lei.
  @Test fun voiceAfterCrossLeavesPhoto() = withRuntime(spoken = "Detto a voce") {
    val (_, f) = takenWithPills()
    f.vm.startVoice(hasComposerText = true)
    settle()
    val sent = checkNotNull(runtime.takePendingRequest()).request
    assertEquals("Detto a voce", sent.question)
    assertEquals("la foto è della domanda nel campo", emptyList<PendingAttachment>(), sent.attachments)
    assertEquals(listOf(photo), tray(f))
  }

  // R3 · regole 2 e 5: domanda a voce rifiutata in una chat temporanea nuova, poi si entra da un'altra porta.
  @Test fun temporaryLeftTakesNotificationToo() = withRuntime(spoken = "Segreto a voce") {
    val other = savedChat(repo)
    door.refuse = true
    runtime.selectConversation(null)
    runtime.startListening(null, temporary = true)
    settle()
    val key = unsent().single().key
    verify { notes.showNotStarted("Segreto a voce", any(), key) }
    io.mockk.clearMocks(notes, answers = false, recordedCalls = true, childMocks = false, verificationMarks = true, exclusionRules = false)
    door.refuse = false
    // Il tocco sulla notifica di un'altra chat, o «Nuova chat»: la temporanea si lascia senza essere stata a schermo.
    runtime.selectConversation(other)
    runtime.selectConversation(key)
    assertTrue("la bolla della temporanea se n'è andata", unsent().isEmpty())
    verify(exactly = 1) { notes.cancelResult(key) }
  }

  // Regola 3: «Elimina» non tocca il pallino né l'avviso di una risposta della stessa chat.
  @Test fun deleteUnsentKeepsUnreadReply() = withRuntime {
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(id)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Domanda che fallisce"))
    fail()
    runtime.selectConversation(null)
    // Una risposta arrivata nella stessa chat mentre non è aperta.
    runtime.replies.complete(id, visible = false, foreground = false)
    val before = runtime.replies.unread.value
    val row = runtime.liveTrack.value.newChats.single { it.key == id }
    HistoryViewModel(repo, runtime, f.engine).deleteUnsent(row)
    assertEquals("pallino della risposta", before, runtime.replies.unread.value)
  }

  // Regola 3: due bolle nella stessa chat salvata, «Elimina» ne toglie una sola, quella della riga.
  @Test fun deleteUnsentTakesOnlyTheRow() = withRuntime {
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(id)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Uno"))
    fail()
    assertTrue(f.vm.send("Due"))
    fail()
    runtime.selectConversation(null)
    val row = runtime.liveTrack.value.newChats.single { it.key == id }
    HistoryViewModel(repo, runtime, f.engine).deleteUnsent(row)
    runtime.selectConversation(id)
    assertEquals(listOf("Uno", "Due") - row.title, unsent().map { it.request.question })
  }

  // «Riprova» rifiutato due volte, poi accettato: una bolla sola, sempre, e la notifica va via quando parte.
  @Test fun retryRefusedThenAccepted() = withRuntime {
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(id)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Riprovami"))
    fail()
    door.refuse = true
    repeat(2) {
      f.vm.retryUnsent(q(unsent().single()))
      assertEquals(listOf("Riprovami"), unsent().map { it.request.question })
    }
    verify(exactly = 2) { notes.showNotStarted("Riprovami", any(), id) }
    door.refuse = false
    f.vm.retryUnsent(q(unsent().single()))
    assertTrue(unsent().isEmpty())
    assertEquals("Riprovami", checkNotNull(runtime.takePendingRequest()).request.question)
    verify { notes.cancelResult(id) }
  }

  // X, poi «Riprova» rifiutato su un'altra bolla della stessa chat: la ripresa resta nel campo, non ricompare.
  @Test fun crossThenRetryOtherRefused() = withRuntime {
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val f = vmOn(id)
    f.vm.field = ComposerState()
    assertTrue(f.vm.send("Uno"))
    fail()
    assertTrue(f.vm.send("Due"))
    fail()
    f.vm.unqueue(q(unsent().first { it.request.question == "Uno" }))
    door.refuse = true
    f.vm.retryUnsent(q(unsent().single()))
    assertEquals(listOf("Due"), unsent().map { it.request.question })
    door.refuse = false
    f.vm.field!!.text = ""
    f.vm.newConversation()
    runtime.selectConversation(id)
    assertEquals(listOf("Due"), unsent().map { it.request.question })
  }

  // Nota 3e: due Activity, Android distrugge la prima con la domanda ripresa nel campo, la seconda la riprova, poi la prima torna.
  @Test fun recreatedAfterOtherRetried() = withRuntime {
    val id = savedChat(repo)
    runtime.selectConversation(id)
    val a = vmOn(id)
    a.vm.field = ComposerState()
    assertTrue(a.vm.send("Una volta sola"))
    fail()
    a.vm.unqueue(q(unsent().single()))
    val saved = SavedStateHandle(a.savedState.keys().associateWith { a.savedState.get<Any?>(it) })
    val b = vmOn(id)
    b.vm.field = ComposerState()
    close(a)
    b.vm.retryUnsent(q(unsent().single()))
    assertEquals("Una volta sola", checkNotNull(runtime.takePendingRequest()).request.question)
    val back = vmOn(id, saved)
    back.vm.field = ComposerState("Una volta sola")
    // Il campo ricreato ha di nuovo il testo: è una bozza, ma la domanda è già partita.
    assertEquals("Una volta sola", back.vm.field?.text)
  }
}
