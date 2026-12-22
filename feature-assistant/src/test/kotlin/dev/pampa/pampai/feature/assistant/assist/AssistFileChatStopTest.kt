package dev.pampa.pampai.feature.assistant.assist

import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.assist.files.AssistPendingQuestions
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_TEXT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** «Ferma» nella chat dei file, e le domande che non partono: niente si perde e niente parte da solo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class AssistFileChatStopTest {

  private val rows = MutableStateFlow<AssistChatEntity?>(
    AssistChatEntity(chatId = CHAT, owner = "dev.pampa.prova", ready = true, createdAtMillis = 1L, text = true, sourceKind = ASSIST_SOURCE_TEXT, title = "Prova", questions = 0, lastAtMillis = 1L),
  )
  private val turns = MutableStateFlow<List<AssistChatTurnEntity>>(emptyList())

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)
  @After fun reset() = Dispatchers.resetMain()

  private fun turn(seq: Int, question: String, answer: String, outcome: String) = AssistChatTurnEntity(
    id = seq.toLong(), chatId = CHAT, seq = seq, createdAtMillis = seq * 1_000L, origin = "pampai", question = question, answer = answer,
    outcome = outcome, untrusted = false, fence = null,
  )

  private fun viewModel(
    questions: AssistPendingQuestions = AssistPendingQuestions(null),
    ask: suspend (String, () -> Unit, (String) -> Unit) -> AssistFileChatService.Outcome,
  ) = AssistFileChatViewModel(
    chatId = CHAT, context = ApplicationProvider.getApplicationContext(),
    hostProvider = { PampaiAssistHosting.build(ApplicationProvider.getApplicationContext(), { _, _ -> }, null, { ReadyState(true) }, devBuild = true) },
    chatFlow = rows, turnsFlow = turns, ask = { _, question, queued, text -> ask(question, queued, text) },
    check = { null }, setToolsEnabled = { _, _ -> true }, deleteChat = { true }, costOf = { null }, questions = questions,
  )

  /** La pagina guarda lo stato, come sul telefono: il ViewModel aspetta che il turno salvato si veda. */
  private fun watching(vm: AssistFileChatViewModel, block: suspend () -> Unit) = runBlocking {
    val page = launch(Dispatchers.Default) { vm.state.collect {} }
    try {
      withTimeout(10_000) { vm.state.first { it.loaded && !it.missing }; block() }
    } finally {
      page.cancel()
    }
  }

  @Test
  fun stopCancelsTheRequestAndKeepsTheText() {
    val cancelled = CompletableDeferred<Boolean>()
    val vm = viewModel { question, _, text ->
      text("Le prime parole")
      try {
        awaitCancellation()
      } finally {
        // Come il servizio vero: fermata a meta', salva quello che c'era.
        withContext(NonCancellable) { turns.value = listOf(turn(1, question, "Le prime parole", "cancelled")) }
        cancelled.complete(true)
      }
    }
    watching(vm) {
      vm.send("Riassumi")
      val live = vm.state.first { it.streaming != null }
      assertTrue(live.busy)
      assertEquals("Riassumi", live.asking)
      vm.stop()
      assertTrue("la richiesta si chiude davvero", cancelled.await())
      val after = vm.state.first { !it.busy && it.turns.isNotEmpty() }
      assertEquals("Le prime parole", after.turns.single().answer)
      assertEquals("cancelled", after.turns.single().outcome)
      assertNull("e' nella chat: non torna nel campo", vm.state.first { it.asking == null }.returned)
      assertNull(after.error)
    }
  }

  @Test
  fun stoppedBeforeStartingComesBackToTheField() {
    val vm = viewModel { _, queued, _ -> queued(); awaitCancellation() }
    watching(vm) {
      vm.send("Domanda in fila")
      vm.state.first { it.queued }
      vm.stop()
      assertEquals("Domanda in fila", vm.state.first { !it.busy }.returned)
      assertEquals("Domanda in fila", vm.takeReturned())
      assertNull(vm.state.first { it.returned == null }.returned)
    }
  }

  @Test
  fun failedQuestionComesBackWithTheReason() {
    val vm = viewModel { _, _, _ -> AssistFileChatService.Outcome.Failed(AiAssistError.Timeout) }
    watching(vm) {
      vm.send("Domanda sfortunata")
      val after = vm.state.first { it.error != null }
      assertEquals("Domanda sfortunata", after.returned)
      assertFalse(after.busy)
    }
  }

  /** Mentre Aria risponde una seconda domanda non parte e non si perde. */
  @Test
  fun secondQuestionWaitsInTheField() {
    val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    val gate = CompletableDeferred<Unit>()
    val vm = viewModel { question, _, _ -> asked += question; gate.await(); AssistFileChatService.Outcome.Done("Fatto.") }
    watching(vm) {
      vm.send("Prima")
      vm.state.first { it.busy }
      vm.send("Seconda")
      assertEquals("Seconda", vm.state.first { it.returned != null }.returned)
      gate.complete(Unit)
      vm.state.first { !it.busy }
      assertEquals(listOf("Prima"), asked.toList())
    }
  }

  /** Il processo muore mentre Aria risponde: la domanda, se non e' nella chat, torna nel campo. */
  @Test
  fun processDeathGivesTheQuestionBack() {
    val questions = AssistPendingQuestions(null)
    val first = viewModel(questions) { _, _, _ -> awaitCancellation() }
    watching(first) {
      first.send("Domanda interrotta")
      first.state.first { it.busy }
    }
    val again = viewModel(AssistPendingQuestions(null).also { disk -> questions.of(CHAT).forEach { disk.add(CHAT, it.text) } }) { _, _, _ -> error("non parte da sola") }
    watching(again) { assertEquals("Domanda interrotta", again.state.first { it.returned != null }.returned) }
  }

  private companion object {
    const val CHAT = "chatDiProvaFerma01"
  }
}
