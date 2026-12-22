package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.SearchHit
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.history.HistoryViewModel
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Un risultato della ricerca apre la chat sul messaggio trovato: sulla pagina vera, col punto trovato in vista. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class ChatSearchArrivalTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private var veil = 0f

  private fun tick(count: Int = 1) = repeat(count) {
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun history(turns: Int): List<Message> = (0 until turns).flatMap { i ->
    listOf(
      ChatVmFixture.question(100L + i * 2, "Domanda storica numero $i").copy(parentId = if (i == 0) null else 99L + i * 2),
      ChatVmFixture.answer(101L + i * 2, 100L + i * 2, "Risposta storica $i: un paragrafo per riempire la pagina della conversazione."),
    )
  }

  private fun paragraphs(count: Int, found: Int, passage: String): String = (1..count).joinToString("\n\n") {
    if (it == found) passage else "Paragrafo $it: testo abbastanza lungo da occupare due righe nella colonna di lettura della chat."
  }

  private fun passage(id: Long, snippet: String, word: String) = FoundPassage(id, snippet, snippet.indexOf(word).let { it until it + word.length })

  private fun fixture(open: Long?, messages: List<Message>) = ChatVmFixture(context, conversationId = open, verifiedForLayout = true).also { f ->
    f.messages.value = messages
    every { f.runtime.selectConversation(any()) } answers { f.showConversation(firstArg()) }
  }

  private fun mount(f: ChatVmFixture, reduced: Boolean = false) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        // Da qui in giù una domanda ancorata in cima è nitida ([ChatTurnTopClearance]).
        veil = with(rule.density) { FluidScreenDefaults.topBarHeight().toPx() }
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
          SessionModalRoot(1L) {
            ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
          }
        }
      }
    }
    tick(60)
  }

  private fun top(text: String): Float {
    val node = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().single()
    return node.positionInRoot.y
  }

  private fun assertInSight(text: String) {
    val node = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().single()
    val from = node.positionInRoot.y
    val to = from + node.size.height
    val field = rule.onNodeWithTag("aria-composer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    val dp = rule.density.density
    assertTrue("«$text» da ${from / dp} a ${to / dp} dp, fra ${veil / dp} e ${field / dp}", from >= veil - 1f && to <= field + 1f)
  }

  private fun jump() = rule.onAllNodesWithTag(CHAT_JUMP_BUTTON_TAG).fetchSemanticsNodes().size

  @Test fun opensOnTheFoundTurnWithTheWayBack() {
    val f = fixture(open = null, history(20))
    mount(f)
    f.vm.open(SearchDestination(1L, passage(109L, "Risposta storica 4 un paragrafo per riempire", "storica")))
    tick(60)
    assertInSight("Risposta storica 4")
    assertInSight("Domanda storica numero 4")
    assertNull("si usa una volta", f.vm.searched.value)
    // Resta lì, e la pillola riporta in fondo.
    tick(120)
    assertInSight("Risposta storica 4")
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).assertIsDisplayed().performClick()
    tick(120)
    assertInSight("Risposta storica 19")
    assertEquals(0, jump())
  }

  @Test fun aVeryLongAnswerShowsThePassage() {
    val text = "Qui si parla dello zafferano di montagna."
    val messages = history(6) + ChatVmFixture.question(300, "Domanda lunga").copy(parentId = 111L) +
      ChatVmFixture.answer(301, 300, paragraphs(60, 41, text)) +
      ChatVmFixture.question(302, "Un'altra domanda").copy(parentId = 301L) + ChatVmFixture.answer(303, 302, paragraphs(12, 0, ""))
    val f = fixture(open = null, messages)
    mount(f)
    f.vm.open(SearchDestination(1L, passage(301L, "Qui si parla dello zafferano di montagna. Paragrafo 42", "zafferano")))
    tick(60)
    assertInSight(text)
    assertEquals(1, jump())
  }

  /** Il passaggio in un elenco e col grassetto: il testo cercato ha i segni del Markdown, quello disegnato no. */
  @Test fun aPassageInsideAListIsFound() {
    val list = (1..30).joinToString("\n") { if (it == 24) "- la **curcuma** fresca, due cucchiai" else "- ingrediente di prova numero $it, quanto basta" }
    val f = fixture(open = null, history(3) + ChatVmFixture.question(300, "La lista").copy(parentId = 105L) +
      ChatVmFixture.answer(301, 300, list) + ChatVmFixture.question(302, "Altro").copy(parentId = 301L) + ChatVmFixture.answer(303, 302, paragraphs(14, 0, "")))
    mount(f)
    f.vm.open(SearchDestination(1L, passage(301L, "quanto basta - la **curcuma** fresca, due", "curcuma")))
    tick(60)
    assertInSight("curcuma")
  }

  /** In un blocco di codice il testo non si legge riga per riga: ci si arriva vicino, col blocco sullo schermo. */
  @Test fun aPassageInsideCodeIsNear() {
    val code = (1..40).joinToString("\n") { if (it == 33) "val paprika = 1" else "val variabile$it = $it" }
    val f = fixture(open = null, history(3) + ChatVmFixture.question(300, "Il codice").copy(parentId = 105L) +
      ChatVmFixture.answer(301, 300, paragraphs(20, 0, "") + "\n\n```kotlin\n$code\n```\n\nFine del codice.") +
      ChatVmFixture.question(302, "Altro").copy(parentId = 301L) + ChatVmFixture.answer(303, 302, paragraphs(14, 0, "")))
    mount(f)
    f.vm.open(SearchDestination(1L, passage(301L, "val paprika = 1", "paprika")))
    tick(60)
    val end = top("Fine del codice.") / rule.density.density
    assertTrue("la fine del codice è a $end dp", end > 200f && end < 200f + 40 * 24f)
  }

  /** Una domanda lunga di solito si vede in breve: qui si apre, e resta aperta. */
  @Test fun aLongQuestionOpensOnThePassage() {
    val long = (1..40).joinToString("\n") { if (it == 36) "Riga col cardamomo dentro" else "Riga $it della domanda incollata, abbastanza lunga" }
    val f = fixture(open = null, history(4) + ChatVmFixture.question(300, long).copy(parentId = 107L) +
      ChatVmFixture.answer(301, 300, paragraphs(12, 0, "")))
    mount(f)
    assertEquals(0, rule.onAllNodesWithText("cardamomo", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    f.vm.open(SearchDestination(1L, passage(300L, "della domanda Riga col cardamomo dentro Riga 37", "cardamomo")))
    tick(80)
    rule.onNodeWithText("Mostra meno", useUnmergedTree = true).assertExists()
    val density = rule.density.density
    val question = rule.onAllNodesWithText("cardamomo", substring = true, useUnmergedTree = true).fetchSemanticsNodes().single()
    // Un solo testo con tutte le righe: la trentaseiesima deve stare fra la barra e il campo.
    val line = question.positionInRoot.y + question.size.height * (35.5f / 40f)
    val field = rule.onNodeWithTag("aria-composer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    assertTrue("riga trovata a ${line / density} dp", line > veil && line < field)
  }

  @Test fun theChatAlreadyOpenMovesToo() {
    val f = fixture(open = 1L, history(20))
    mount(f)
    assertInSight("Risposta storica 19")
    f.vm.open(SearchDestination(1L, passage(105L, "Risposta storica 2 un paragrafo", "storica")))
    tick(60)
    assertInSight("Risposta storica 2:")
    assertEquals(1, jump())
  }

  /** Mentre una risposta arriva, chi è andato a rileggere resta dov'è. */
  @Test fun anArrivingAnswerDoesNotPullAway() {
    val before = history(16)
    val live = ChatVmFixture.question(300, "Domanda in corso").copy(parentId = 131L)
    val f = fixture(open = null, before + live + ChatVmFixture.answer(301, 300, "Comincio", status = MessageStatus.STREAMING))
    f.runtimeState.value = AssistantState.Answering("Domanda in corso", "Comincio", ProviderId.GROQ)
    mount(f)
    f.vm.open(SearchDestination(1L, passage(107L, "Risposta storica 3 un paragrafo", "storica")))
    tick(60)
    val at = top("Risposta storica 3:")
    assertInSight("Risposta storica 3:")
    for (size in 1..12) {
      f.messages.value = before + live + ChatVmFixture.answer(301, 300, paragraphs(size, 0, ""), status = MessageStatus.STREAMING)
      f.runtimeState.value = AssistantState.Answering("Domanda in corso", paragraphs(size, 0, ""), ProviderId.GROQ)
      tick(4)
    }
    assertTrue("si è mossa di ${top("Risposta storica 3:") - at} px", abs(top("Risposta storica 3:") - at) <= 1f)
    assertEquals(1, jump())
  }

  /** Il ramo appena scelto arriva da Room dopo la chat: si aspetta lui. */
  @Test fun theOtherVersionIsWaitedFor() {
    val old = history(12)
    val branch = old.take(6) + ChatVmFixture.question(400, "Domanda dell'altra versione").copy(parentId = 105L) +
      ChatVmFixture.answer(401, 400, "La noce moscata sta in questa versione.") +
      (0 until 8).flatMap { listOf(ChatVmFixture.question(410L + it * 2, "Seguito $it").copy(parentId = if (it == 0) 401L else 409L + it * 2),
        ChatVmFixture.answer(411L + it * 2, 410L + it * 2, paragraphs(2, 0, ""))) }
    val f = fixture(open = null, old)
    mount(f)
    f.vm.open(SearchDestination(1L, passage(401L, "La noce moscata sta in questa", "moscata")))
    tick(30)
    f.messages.value = branch
    tick(60)
    assertInSight("La noce moscata")
  }

  @Test fun aMissingMessageOpensTheChatAndSaysSo() {
    val f = fixture(open = null, history(12))
    mount(f)
    f.vm.open(SearchDestination(1L, notice = HIT_GONE))
    tick(60)
    assertInSight("Risposta storica 11")
    assertNull(f.vm.searched.value)
    assertEquals("nessuna pillola: si è in fondo", 0, jump())
  }

  /** Una chat che sta tutta sullo schermo non ha un fondo dove tornare. */
  @Test fun aShortChatHasNoWayBack() {
    val f = fixture(open = null, history(2))
    mount(f)
    f.vm.open(SearchDestination(1L, passage(101L, "Risposta storica 0 un paragrafo", "storica")))
    tick(90)
    assertInSight("Risposta storica 0")
    assertEquals(0, jump())
  }

  @Test fun reducedMotionArrivesAtTheSamePlace() {
    val f = fixture(open = null, history(20))
    mount(f, reduced = true)
    f.vm.open(SearchDestination(1L, passage(109L, "Risposta storica 4 un paragrafo", "storica")))
    tick(40)
    assertInSight("Risposta storica 4")
  }

  // --- Cosa porta ogni risultato ---

  private fun destination(shown: List<Long>, highlights: List<IntRange>, there: Boolean = true, working: Boolean = false): Pair<SearchDestination?, ChatVmFixture> {
    val chat = Conversation(1L, "Prova", 1L, 1L, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true)
    val f = ChatVmFixture(context) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(listOf(chat))
      coEvery { repo.activateMessage(any(), any()) } returns if (there) 1L else null
    }
    f.messages.value = shown.map { ChatVmFixture.question(it, "Messaggio $it") }
    every { f.runtime.workingOn(1L) } returns working
    val history = HistoryViewModel(f.conversations, f.runtime, f.engine)
    val looper = shadowOf(Looper.getMainLooper())
    var opened: SearchDestination? = null
    // La cronologia aperta: le sue righe si raccolgono.
    val page = CoroutineScope(Dispatchers.Main.immediate + Job())
    page.launch { history.rows.collect {} }
    looper.idle()
    history.openHit(SearchHit(1L, "Prova", 11L, MessageRole.ASSISTANT, "il viaggio dura", 1L, highlights)) { opened = it }
    looper.idle()
    page.cancel()
    return opened to f
  }

  @Test fun eachResultKnowsWhereToGo() {
    val word = listOf(3..8)
    val here = destination(shown = listOf(10L, 11L), highlights = word)
    assertEquals(SearchDestination(1L, FoundPassage(11L, "il viaggio dura", 3..8)), here.first)
    coVerify(exactly = 0) { here.second.conversations.activateMessage(any(), any()) }

    val branch = destination(shown = listOf(10L), highlights = word)
    assertEquals(11L, branch.first?.found?.messageId)
    assertEquals("la versione mostrata cambia, e si dice", HIT_OTHER_VERSION, branch.first?.notice)
    coVerify(exactly = 1) { branch.second.engine.invalidateAfterTurn(1L) }
    coVerify(exactly = 1) { branch.second.conversations.activateMessage(11L, any()) }

    val busy = destination(shown = listOf(10L), highlights = word, working = true)
    assertEquals(SearchDestination(1L, notice = HIT_BUSY), busy.first)
    coVerify(exactly = 0) { busy.second.conversations.activateMessage(any(), any()) }

    assertEquals(SearchDestination(1L, notice = HIT_GONE), destination(shown = listOf(10L), highlights = word, there = false).first)

    // Solo il titolo: si apre la chat com'è, senza toccare i rami.
    val title = destination(shown = listOf(10L), highlights = emptyList())
    assertEquals(SearchDestination(1L), title.first)
    coVerify(exactly = 0) { title.second.conversations.activateMessage(any(), any()) }
  }

  /** Vale l'ultima scelta: il risultato di prima, anche se finisce tardi, non cambia versione e non apre niente. */
  @Test fun theLastChoiceWins() {
    val taps = mapOf<String, (HistoryViewModel) -> Unit>(
      "un altro risultato" to {}, "un'altra chat" to {}, "la stessa parola" to { it.setQuery("viaggio") },
      "un'altra parola" to { it.setQuery("treno") }, "Riprova" to { it.retrySearch() }, "Mostra altri" to { it.showMore() },
      "Elimina" to { it.delete(1L) }, "Elimina tutto" to { it.deleteAll() },
    )
    for ((then, tap) in taps) {
      val slow = CompletableDeferred<Unit>()
      val f = ChatVmFixture(context) { repo ->
        coEvery { repo.activateMessage(any(), any()) } returns 1L
      }
      f.messages.value = listOf(ChatVmFixture.question(10, "Messaggio"))
      var openings = 0L
      every { f.runtime.openings } answers { openings }
      every { f.conversations.observeMessages(1L) } returns flow { slow.await(); emit(f.messages.value) }
      every { f.conversations.observeMessages(2L) } returns f.messages
      every { f.runtime.sessionConversationId } returns MutableStateFlow(null)
      val history = HistoryViewModel(f.conversations, f.runtime, f.engine)
      history.setQuery("viaggio")
      val looper = shadowOf(Looper.getMainLooper())
      val opened = mutableListOf<SearchDestination>()
      fun hit(chat: Long, message: Long) = SearchHit(chat, "Prova", message, MessageRole.ASSISTANT, "il viaggio dura", 1L, listOf(3..8))
      history.openHit(hit(1L, 11L)) { opened += it }
      looper.idle()
      if (then == "un'altra chat") openings++
      if (then == "un altro risultato") history.openHit(hit(2L, 22L)) { opened += it }
      tap(history)
      looper.idle()
      slow.complete(Unit)
      looper.idle()
      // Il campo può ripetere la parola che c'è già: non è una scelta nuova.
      val same = then == "la stessa parola"
      assertEquals(then, if (same) listOf(1L) else if (then == "un altro risultato") listOf(2L) else emptyList(), opened.map { it.conversationId })
      coVerify(exactly = if (same) 1 else 0) { f.conversations.activateMessage(11L, any()) }
    }
  }

  /** La versione cambiata si dice quando la pagina è arrivata sul messaggio. */
  @Test fun aChangedVersionIsSaid() {
    val f = fixture(open = null, history(12))
    val said = mutableListOf<String>()
    val page = CoroutineScope(Dispatchers.Main.immediate + Job())
    page.launch { f.vm.notices.collect { said += it } }
    mount(f)
    f.vm.open(SearchDestination(1L, passage(109L, "Risposta storica 4 un paragrafo", "storica"), HIT_OTHER_VERSION))
    tick(60)
    page.cancel()
    assertInSight("Risposta storica 4")
    assertEquals(listOf(HIT_OTHER_VERSION), said)
  }

  /** Una chat corta sta tutta sullo schermo anche mentre Aria lavora in un'altra: niente pillola. */
  @Test fun workElsewhereLeavesNoWayBack() {
    val f = fixture(open = null, history(2))
    f.track.value = f.track.value.copy(queued = emptyList(), owner = LiveOwner(Surface.APP, 7L))
    f.runtimeState.value = AssistantState.Answering("Altrove", "Comincio", ProviderId.GROQ)
    mount(f)
    f.vm.open(SearchDestination(1L, passage(101L, "Risposta storica 0 un paragrafo", "storica")))
    tick(90)
    assertInSight("Risposta storica 0")
    assertEquals(0, jump())
  }

  @Test fun thePassageIsFoundByItsNeighbours() {
    val texts = listOf("Il prezzo del pane.", "Poi il prezzo del latte sale, e il prezzo del burro no.")
    val found = passage(1L, "sale, e il **prezzo** del burro", "prezzo")
    assertEquals(1, findPassage(texts, found)?.first)
    assertEquals("prezzo del burro", texts[1].substring(findPassage(texts, found)!!.second.first).take(16))
    // Senza il contesto intero basta la parola; senza la parola, niente.
    assertEquals(0, findPassage(texts, passage(1L, "tutt'altro prezzo di prima", "prezzo"))?.first)
    assertNull(findPassage(texts, passage(1L, "la marmellata", "marmellata")))
    assertFalse(findPassage(emptyList(), found) != null)
  }
}
