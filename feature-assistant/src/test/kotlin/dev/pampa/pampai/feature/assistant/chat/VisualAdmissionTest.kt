@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.*
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.*
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import dev.pampa.pampai.core.assistant.voice.SttState
import dev.pampa.pampai.feature.assistant.history.HistoryViewModel
import dev.pampa.pampai.feature.assistant.session.DraftHandoff
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs
import io.mockk.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Dal campo fino a ChatProvider.complete. Room in memoria, selezione, cache e coordinatore dei costi veri.
 * Il supporto registra i byte all'ingresso di ogni chiamata, prima di sospendere la risposta. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VisualAdmissionTest {
  private enum class Send { FIELD, EDIT, VOICE }
  private enum class Change { REMOVE, REPLACE, SWITCH, DELETE, STOP, DISABLE, NONE }
  private enum class Pause { RESPONSE_A, BUILD_B, TRANSPORT_A }

  @Test fun removeSecondDuringFirst() = scenario(Change.REMOVE)
  @Test fun cropSecondDuringFirst() = scenario(Change.REPLACE)
  @Test fun editAndCropSecondDuringFirst() = scenario(Change.REPLACE, Send.EDIT)
  @Test fun voiceAndRemoveSecondDuringFirst() = scenario(Change.REMOVE, Send.VOICE)
  @Test fun switchAndReturnDuringFirst() = scenario(Change.SWITCH)
  @Test fun deleteDuringFirst() = scenario(Change.DELETE)
  @Test fun stopDuringFirst() = scenario(Change.STOP)
  @Test fun disableDuringFirst() = scenario(Change.DISABLE)
  @Test fun unchangedSendsBothOnce() = scenario(Change.NONE)
  @Test fun removeDuringSecondProviderBuild() = scenario(Change.REMOVE, pause = Pause.BUILD_B)
  @Test fun removeBeforeFirstTransport() = scenario(Change.REMOVE, pause = Pause.TRANSPORT_A)

  private fun image(name: String) = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", name.encodeToByteArray())
  private fun List<PendingAttachment>.names() = map { it.bytes.decodeToString() }
  private suspend fun until(done: () -> Boolean) = withTimeout(15_000) {
    while (!done()) { shadowOf(android.os.Looper.getMainLooper()).idle(); delay(5) }
  }

  private fun scenario(change: Change, send: Send = Send.FIELD, pause: Pause = Pause.RESPONSE_A) = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val usage = UsageRepository(db.usageEvents())
    val ai = MutableStateFlow(AiSettings(enabled = true, consentAcceptedAtMillis = 1L))
    val settings = mockk<AiSettingsStore> {
      every { settings } returns ai
      coEvery { current() } answers { ai.value }
    }
    val keys = mockk<AiKeyStore> {
      every { states } returns MutableStateFlow(mapOf(ProviderId.GROQ to KeyState(true, 1L)))
      every { anyVerified } returns MutableStateFlow(true)
    }
    val helper = ExactModel(ProviderId.GROQ, "prova-visiva")
    val policy = ModelPolicy(ExactModel(ProviderId.GROQ, "prova-testo"), helper = helper)
    val paused = CompletableDeferred<Unit>()
    val resume = CompletableDeferred<Unit>()
    suspend fun waitAt(point: Pause) {
      if (pause == point) { paused.complete(Unit); resume.await() }
    }
    val calls = mutableListOf<List<String>>()
    val dispatched = mutableListOf<List<String>>()
    val provider = mockk<ChatProvider> {
      every { id } returns helper.provider
      coEvery { complete(any()) } coAnswers {
        val request = firstArg<ChatRequest>()
        val photos = request.messages.filterIsInstance<Message.User>().flatMap { it.parts }
          .filterIsInstance<ContentPart.Image>().map { it.bytes.decodeToString() }
        calls += photos
        assertEquals("image-helper", currentCoroutineContext()[ProviderExecutionContext]?.purpose)
        request.beforeDispatch(ProviderDispatch(helper.provider, request.model, ReasoningLevel.NONE, null))
        if (calls.size == 1) waitAt(Pause.TRANSPORT_A)
        currentCoroutineContext()[ProviderTransportStart]?.onDispatch?.invoke(mockk(relaxed = true))
        dispatched += photos
        if (calls.size == 1) waitAt(Pause.RESPONSE_A)
        ChatTurn(Message.Assistant("Descrizione di prova"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      }
    }
    val factory = mockk<ProviderFactory> {
      coEvery { build(helper.provider, any()) } coAnswers {
        if (calls.size == 1) waitAt(Pause.BUILD_B)
        ReadyProvider(provider, helper.model, null, null)
      }
    }
    val selection = ModelSelection(context, settings, factory, keys,
      ModelCatalogStore(File(context.cacheDir, "prova-supporto")), usage, budgets, repo)
    val stt = mockk<DualSttEngine>(relaxed = true) {
      every { state } returns MutableStateFlow(SttState.Idle)
      every { micLevel } returns MutableStateFlow(MicLevel())
    }
    val runtime = AssistantRuntime(context, settings, selection, keys,
      PampaiConfirmationGate(dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate(), mockk(relaxed = true)),
      repo, stt, mockk(relaxed = true) {
        every { speaking } returns MutableStateFlow(false)
        every { signs } returns MutableStateFlow(0L)
      }, usage, budgets, mockk(relaxed = true), mockk(relaxed = true))
    val store = ViewModelStore()
    try {
      until { selection.loaded.value }
      selection.state.value = ModelPickerState(listOf(ModelOption(helper, "Prova", ImageCapability.YES)), last = policy)
      runtime.preflight(AssistantRequest(null, "Inizializza", AskMode.TEXT))
      val id = repo.createConversation("Prova", 1)
      val first = repo.startTurn(id, Anchor.Continue, "Prima", AskMode.TEXT, emptyList(), 2)
      repo.complete(first.assistantId, "Fatto", emptyList())
      val history = repo.observeMessages(id).first()
      assertTrue(history.all { it.attachments.isEmpty() })
      val original = history.single { it.role == MessageRole.USER }
      runtime.selectConversation(id)
      val f = ChatVmFixture(context, id, aiSettings = ai, verifiedForLayout = true, queueRuntime = runtime, queueRepository = repo)
      store.put("chat", f.vm)
      coEvery { f.engine.preflight(any()) } coAnswers { runtime.preflight(firstArg()) }
      every { f.engine.forget(any()) } answers { runtime.forgetConversation(firstArg()) }
      val field = ComposerState()
      f.vm.field = field
      if (send == Send.EDIT) field.startEditing(original)
      field.text = "Leggi le due foto"
      val draft = DraftHandoff(id, "", listOf(image("A"), image("B")), null)
      assertTrue(f.vm.acceptHandoff(DraftHandoffs.put(draft), id))
      val tray = ReflectionHelpers.getField<MutableStateFlow<List<PendingAttachment>>>(f.vm, "pendingAttachments")
      assertEquals(listOf("A", "B"), tray.value.names())
      assertTrue(calls.isEmpty())
      shadowOf(android.os.Looper.getMainLooper()).idle()
      val sending = async(start = CoroutineStart.UNDISPATCHED) {
        when (send) {
          Send.FIELD -> f.vm.send(field.text)
          Send.EDIT -> f.vm.editAndResend(original, field.text)
          Send.VOICE -> { f.vm.startVoice(hasComposerText = true); false }
        }
      }
      until { paused.isCompleted || (sending.isCompleted && !f.vm.preparingVoice.value) }
      assertTrue("Il supporto non si è fermato, chiamate $calls", paused.isCompleted)
      assertEquals(listOf(listOf("A")), calls)
      assertNull(runtime.takePendingRequest())
      when (change) {
        Change.REMOVE -> f.vm.removeAttachment(1)
        Change.REPLACE -> f.vm.replaceAttachment(1, image("B2"))
        Change.SWITCH -> { f.vm.open(repo.createConversation("Altra", 3)); f.vm.open(id) }
        Change.DELETE -> {
          val job = HistoryViewModel(repo, runtime, f.engine).delete(id)
          until { job.isCompleted }
          assertNull(repo.conversation(id))
        }
        Change.STOP -> f.vm.cancel()
        Change.DISABLE -> ai.value = ai.value.copy(enabled = false)
        Change.NONE -> Unit
      }
      resume.complete(Unit)
      val accepted = sending.await()
      until { !f.vm.preparingVoice.value }
      val pending = runtime.takePendingRequest()?.request
      val queue = runtime.liveTrack.value.queued.map { it.request.attachments.names() }
      val trace = "supporto=$calls, trasporto=$dispatched, consegna=${pending?.attachments?.names()}, coda=$queue"
      assertEquals(trace, if (change == Change.NONE) listOf("A", "B") else null, pending?.attachments?.names())
      assertTrue(trace, queue.isEmpty())
      assertNull(trace, runtime.takePendingRequest())
      assertEquals(trace, change == Change.NONE, accepted)
      val expected = if (change == Change.NONE) listOf(listOf("A"), listOf("B")) else listOf(listOf("A"))
      assertEquals(trace, expected, calls)
      assertEquals(trace, if (pause == Pause.TRANSPORT_A) emptyList<List<String>>() else expected, dispatched)
      assertFalse(budgets.hasForeground())
      coVerify(exactly = 0) { stt.listen(any(), any(), any(), any()) }
      when (change) {
        Change.NONE -> {
          assertEquals(field.text, pending!!.question)
          assertTrue(tray.value.isEmpty())
          runtime.preflight(pending)
          assertEquals("La cache deve evitare altre letture", expected, calls)
        }
        Change.SWITCH -> assertTrue(tray.value.isEmpty())
        Change.DELETE -> assertNull(runtime.activeConversationId.value)
        else -> {
          assertEquals("Leggi le due foto", field.text)
          if (send == Send.EDIT) assertEquals(original.id, field.editing?.messageId)
          val remaining = when (change) {
            Change.REMOVE -> listOf("A")
            Change.REPLACE -> listOf("A", "B2")
            else -> listOf("A", "B")
          }
          assertEquals(remaining, tray.value.names())
        }
      }
    } finally {
      resume.complete(Unit)
      store.clear()
      ChatVmFixture.stopWork(runtime)
      db.close()
    }
  }
}
