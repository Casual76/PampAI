package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.assist.files.AssistPendingQuestions
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_TEXT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Una domanda tolta dal campo e' inviata, salvata o torna nel campo: mai persa, mai doppia. Chi scrive in fretta, chi torna
 * indietro, Android che chiude l'app, chi chiede due volte la stessa cosa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class AssistFileChatLossTest {

  private val rows = MutableStateFlow<AssistChatEntity?>(
    AssistChatEntity(chatId = CHAT, owner = "dev.pampa.prova", ready = true, createdAtMillis = 1L, text = true, sourceKind = ASSIST_SOURCE_TEXT, title = "Prova", questions = 0, lastAtMillis = 1L),
  )
  private val turns = MutableStateFlow<List<AssistChatTurnEntity>>(emptyList())
  private val asked = CopyOnWriteArrayList<String>()

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)
  @After fun reset() = Dispatchers.resetMain()

  private fun save(question: String, answer: String, outcome: String) {
    val seq = (turns.value.maxOfOrNull { it.seq } ?: 0) + 1
    turns.value += AssistChatTurnEntity(
      id = seq.toLong(), chatId = CHAT, seq = seq, createdAtMillis = seq * 1_000L, origin = "pampai", question = question, answer = answer,
      outcome = outcome, untrusted = false, fence = null,
    )
  }

  private var deleteChat: suspend () -> Boolean = { true }

  /** Il disco: resta quando l'app si chiude. */
  private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("prova-domande", Context.MODE_PRIVATE)
  private var questions = AssistPendingQuestions(prefs)

  /** L'app uccisa: resta solo il disco. */
  private fun killApp() {
    questions = AssistPendingQuestions(prefs)
  }

  private fun viewModel(
    ask: suspend (String, () -> Unit, (String) -> Unit) -> AssistFileChatService.Outcome,
  ) = AssistFileChatViewModel(
    chatId = CHAT, context = ApplicationProvider.getApplicationContext(),
    hostProvider = { PampaiAssistHosting.build(ApplicationProvider.getApplicationContext(), { _, _ -> }, null, { ReadyState(true) }, devBuild = true) },
    chatFlow = rows, turnsFlow = turns, ask = { _, question, queued, text -> asked += question; ask(question, queued, text) },
    check = { null }, setToolsEnabled = { _, _ -> true }, deleteChat = { deleteChat() }, costOf = { null }, questions = questions,
  )

  private fun watching(vm: AssistFileChatViewModel, block: suspend () -> Unit) = runBlocking {
    val page = launch(Dispatchers.Default) { vm.state.collect {} }
    try {
      withTimeout(10_000) { vm.state.first { it.loaded && !it.missing }; block() }
    } finally {
      page.cancel()
    }
  }

  @Test
  fun secondQuestionIsNotLostWhenTheFirstFails() {
    val saved = CompletableDeferred<Unit>()
    val close = CompletableDeferred<Unit>()
    val vm = viewModel { question, _, _ ->
      if (question == "Prima") {
        save(question, "", "failed")
        saved.complete(Unit)
        close.await()
        AssistFileChatService.Outcome.Failed(AiAssistError.Failed)
      } else {
        save(question, "Fatto.", "done")
        AssistFileChatService.Outcome.Done("Fatto.")
      }
    }
    watching(vm) {
      vm.send("Prima")
      saved.await()
      launchLater(close)
      vm.state.first { it.turns.isNotEmpty() && !it.busy }
      vm.send("Seconda")
      vm.state.first { it.turns.size == 2 && !it.busy }
      assertEquals(listOf("Prima", "Seconda"), asked.toList())
      assertEquals("la prima, non riuscita, torna nel campo", "Prima", vm.takeReturned())
      assertNull("una volta sola", vm.takeReturned())
      assertTrue(questions.of(CHAT).isEmpty())
    }
  }

  private fun launchLater(gate: CompletableDeferred<Unit>) {
    CoroutineScope(Dispatchers.Default).launch { delay(300); gate.complete(Unit) }
  }

  @Test
  fun repeatedQuestionSurvivesProcessDeath() {
    save("Riassumi", "Fatto.", "done")
    val started = CompletableDeferred<Unit>()
    val first = viewModel { _, _, _ -> started.complete(Unit); awaitCancellation() }
    watching(first) { first.send("Riassumi"); started.await() }
    killApp()
    val again = viewModel { _, _, _ -> error("non parte da sola") }
    watching(again) { assertEquals("Riassumi", withTimeout(3_000) { again.state.first { it.returned != null } }.returned) }
  }

  /** L'app muore con la risposta gia' nella chat: la domanda non torna anche nel campo. */
  @Test
  fun answeredQuestionDoesNotComeBackAfterProcessDeath() {
    val saved = CompletableDeferred<Unit>()
    val first = viewModel { question, _, _ -> save(question, "Fatto.", "done"); saved.complete(Unit); awaitCancellation() }
    watching(first) { first.send("Riassumi"); saved.await() }
    killApp()
    val again = viewModel { _, _, _ -> error("non parte da sola") }
    watching(again) {
      withTimeout(3_000) { while (questions.of(CHAT).isNotEmpty()) delay(10) }
      assertNull(again.state.value.returned)
    }
  }

  /** Indietro mentre la risposta sta arrivando, e subito di nuovo dentro: si aspetta che il turno fermato sia nella chat. */
  @Test
  fun reopeningWaitsForTheStoppedAnswer() {
    val answering = CompletableDeferred<Unit>()
    val close = CompletableDeferred<Unit>()
    val first = viewModel { question, _, text ->
      text("Le prime parole")
      answering.complete(Unit)
      try {
        awaitCancellation()
      } finally {
        withContext(NonCancellable) { close.await(); save(question, "Le prime parole", "cancelled") }
      }
    }
    watching(first) { first.send("Riassumi"); answering.await() }
    first.viewModelScope.cancel()
    val again = viewModel { _, _, _ -> error("non parte da sola") }
    watching(again) {
      delay(200)
      assertNull("non si sa ancora com'e' finita", again.state.value.returned)
      close.complete(Unit)
      withTimeout(3_000) { while (questions.of(CHAT).isNotEmpty()) delay(10) }
      assertNull("e' nella chat", again.state.value.returned)
      assertEquals(1, turns.value.size)
    }
  }

  /** Come sopra, ma chi rientra manda subito un'altra domanda e poi la ferma: il turno in ritardo e' della prima, non suo. */
  @Test
  fun lateTurnIsNotMistakenForTheNextQuestion() {
    val answering = CompletableDeferred<Unit>()
    val close = CompletableDeferred<Unit>()
    val first = viewModel { question, _, _ ->
      answering.complete(Unit)
      try {
        awaitCancellation()
      } finally {
        withContext(NonCancellable) { close.await(); save(question, "", "cancelled") }
      }
    }
    watching(first) { first.send("Prima"); answering.await() }
    first.viewModelScope.cancel()
    val started = CompletableDeferred<Unit>()
    val again = viewModel { _, queued, _ -> queued(); started.complete(Unit); awaitCancellation() }
    watching(again) {
      again.send("Seconda")
      delay(100)
      close.complete(Unit)
      started.await()
      again.stop()
      again.state.first { !it.busy }
      assertEquals("Seconda", again.takeReturned())
      assertEquals(listOf("Prima"), turns.value.map { it.question })
    }
  }

  /** Due pagine sulla stessa chat vedono la stessa domanda di ritorno: la prende una sola. */
  @Test
  fun onlyOnePageTakesAQuestionBack() {
    questions.add(CHAT, "Domanda interrotta")
    val pages = List(2) { viewModel { _, _, _ -> error("non parte da sola") } }
    watching(pages[0]) { pages[0].state.first { it.returned != null } }
    watching(pages[1]) { pages[1].state.first { it.returned != null } }
    assertEquals(listOf("Domanda interrotta", null), pages.map { it.takeReturned() })
  }

  /** La stessa domanda non riuscita due volte di fila torna due volte, anche se il testo e' lo stesso. */
  @Test
  fun sameQuestionCanComeBackTwice() {
    val vm = viewModel { _, _, _ -> AssistFileChatService.Outcome.Failed(AiAssistError.Timeout) }
    watching(vm) {
      repeat(2) { round ->
        vm.send("Domanda sfortunata")
        vm.state.first { it.returnedCount == round + 1 && !it.busy }
        assertEquals("Domanda sfortunata", vm.takeReturned())
      }
    }
  }

  @Test
  fun backWhileQueuedKeepsTheQuestion() {
    val first = viewModel { _, queued, _ -> queued(); awaitCancellation() }
    watching(first) { first.send("Domanda in fila"); first.state.first { it.queued } }
    first.viewModelScope.cancel()
    val again = viewModel { _, _, _ -> error("non parte da sola") }
    watching(again) { assertEquals("Domanda in fila", withTimeout(3_000) { again.state.first { it.returned != null } }.returned) }
  }

  @Test
  fun deletingTheChatStopsTheAnswer() {
    val started = CompletableDeferred<Unit>()
    val stopped = CompletableDeferred<Unit>()
    val vm = viewModel { _, _, _ -> try { started.complete(Unit); awaitCancellation() } finally { stopped.complete(Unit) } }
    deleteChat = { stopped.await(); true }
    watching(vm) {
      vm.send("Riassumi")
      started.await()
      vm.delete()
      withTimeout(3_000) { stopped.await() }
    }
  }

  private companion object {
    const val CHAT = "chatDiProvaPersa01"
  }
}
