package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.search.FluidSearchIndex
import dev.antigravity.fluidengine.search.FluidSearchSnippet
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.search.PampaiSearchCorpus
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import dev.pampa.pampai.core.assistant.search.PampaiSearchIndex
import dev.pampa.pampai.core.assistant.search.PampaiSearchKinds
import dev.pampa.pampai.feature.assistant.search.FluidPampaiSearchBackends
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6a · La ricerca di «Dalle app» (`rememberFluidSearchState` + `state.spec(...)` in `FluidScreen(search)`):
 * a campo vuoto la pagina e' quella di sempre, con tutti i segni delle prove di .4a2/.4b/.4c/.19; cercando restano solo
 * le card trovate (le stesse, in testo semplice), e una voce tolta da Room non si mostra anche se l'indice la avesse.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FromAppsSearchUiTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun entry(id: String, question: String, untrusted: Boolean = false, at: Long = 1_000_000L, app: String = MAIL, appName: String = "Pampa Mail") = AiAssistHistoryEntry(
    requestId = id, app = app, appName = appName, atMillis = at, kind = "answer", style = null, question = question,
    inputChars = question.length, pageTitle = null, answer = "Risposta a $question", receipts = emptyList(),
    outcome = AiAssistHistoryEntry.OutcomeDone, untrusted = untrusted,
  )

  private val notary = entry("req-notaio", "riassumi la mail del notaio", untrusted = true, at = 2_000_000L)
  private val shopping = entry("req-spesa", "riordina la lista della spesa")
  private val fileChat = FromAppsFileChat("chat-pdf", MAIL, "contratto.pdf", 2, 3_000_000L, fileActive = true, fileExpired = false, untrusted = false)
  private val imported = FromAppsFileChat("chat-imp", MAIL, "Compiti", 4, 2_500_000L, fileActive = false, fileExpired = false, untrusted = true, isText = true, isImported = true)
  private val groups = listOf(FromAppsGroup(MAIL, "Pampa Mail", icon = null, entries = listOf(notary, shopping), chats = listOf(fileChat, imported)))

  private fun show(query: String, hits: List<FromAppsHitKey>?, failed: Boolean = false, groups: List<FromAppsGroup> = this.groups) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        FromAppsScreen(
          groups = groups, diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
          onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
          search = FluidSearchSpec.search(query = query, onQueryChange = {}, prompt = "Cerca nelle app"),
          searchQuery = query, searchHits = hits, searchFailed = failed,
        )
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun emptySearchKeepsEveryCardAndTag() {
    show("", null)
    rule.onNodeWithTag(FROM_APPS_SEARCH_SUMMARY_TAG).assertDoesNotExist()
    // Ritocchi .6a: a campo vuoto la riga dell'app delle card trovate non c'e' (la dice l'intestazione del gruppo).
    rule.onNodeWithTag(fromAppsFoundAppTag("req-notaio"), useUnmergedTree = true).assertDoesNotExist()
    listOf(
      "from-apps-delete-app-$MAIL", "from-apps-chat-chat-pdf", "from-apps-chat-chat-imp",
      "from-apps-chat-delete-chat-pdf", "from-apps-delete-req-notaio",
      "from-apps-untrusted-req-notaio", "from-apps-delete-req-spesa",
    ).forEach { tag ->
      list().performScrollToNode(hasTestTag(tag))
      rule.onNodeWithTag(tag).assertIsDisplayed()
    }
    // Il segno «Non fidata» della chat importata sta dentro la card toccabile (nell'albero non unito, come in .4b).
    list().performScrollToNode(hasTestTag("from-apps-chat-chat-imp"))
    rule.onNodeWithTag("from-apps-chat-untrusted-chat-imp", useUnmergedTree = true).assertExists()
  }

  private fun list() = rule.onAllNodes(
    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction(),
  ).onFirst()

  @Test
  fun searchShowsOnlyTheCardsFound() {
    // Un risultato tolto da Room un istante fa ("req-tolta") non si mostra: conta solo quello che la pagina ha letto.
    show("notaio", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio"), FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-tolta"), FromAppsHitKey(PampaiSearchKinds.AssistImport, "chat-imp")))
    rule.onNodeWithTag(FROM_APPS_SEARCH_SUMMARY_TAG).assertIsDisplayed()
    rule.onNodeWithText("2 risultati").assertIsDisplayed()
    rule.onNodeWithTag("from-apps-delete-req-notaio").assertExists()
    // La voce non fidata resta in testo semplice col suo segno, senza «Apri in».
    rule.onNodeWithTag("from-apps-untrusted-req-notaio").assertExists()
    rule.onNodeWithTag("from-apps-open-req-notaio").assertDoesNotExist()
    rule.onNodeWithTag("from-apps-chat-chat-imp").assertExists()
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertDoesNotExist()
    rule.onNodeWithTag("from-apps-chat-chat-pdf").assertDoesNotExist()
    rule.onNodeWithTag("from-apps-delete-app-$MAIL").assertDoesNotExist()
  }

  /** Ritocchi .6a (collaudo Tab S9): cercando spariscono i gruppi, e ogni card trovata dice da quale app arriva. */
  @Test
  fun foundCardsShowTheirApp() {
    show("notaio", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio"), FromAppsHitKey(PampaiSearchKinds.AssistImport, "chat-imp")))
    listOf("req-notaio", "chat-imp").forEach { key ->
      list().performScrollToNode(hasTestTag(if (key == "chat-imp") "from-apps-chat-chat-imp" else "from-apps-delete-req-notaio"))
      rule.onNode(hasTestTag(fromAppsFoundAppTag(key)) and hasAnyDescendant(hasText("Pampa Mail")), useUnmergedTree = true).assertExists()
    }
  }

  /** Ritocchi .6a (collaudo Tab S9): la parola cercata ha l'evidenza di engine-search nella domanda e nella risposta. */
  @Test
  fun foundCardHighlightsSearchedWord() {
    // Il pezzo come lo fa engine-search: l'a capo fra domanda e risposta e' diventato uno spazio.
    val piece = "…la mail del notaio Risposta a riassumi la mail del notaio"
    val ranges = Regex("notaio").findAll(piece).map { it.range }.toList()
    show("notaio", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio", snippet = FluidSearchSnippet(piece, ranges))))
    assertEquals(listOf("notaio"), semiBold("riassumi la mail del notaio"))
    assertEquals(listOf("notaio"), semiBold("Risposta a riassumi la mail del notaio"))
    // Il pezzo ritrovato nei testi uniti, ogni intervallo nel suo testo; un pezzo che non c'e' lascia i testi senza.
    val texts = listOf("riassumi la mail del notaio", "Risposta a riassumi la mail del notaio")
    assertEquals(listOf(listOf(21..26), listOf(32..37)), highlightsIn(texts, FluidSearchSnippet(piece, ranges)))
    assertEquals(listOf(emptyList<IntRange>()), highlightsIn(listOf("un altro testo"), FluidSearchSnippet(piece, ranges)))
  }

  /** Le parole in semibold (l'evidenza di engine-search) del testo [text] mostrato. */
  private fun semiBold(text: String): List<String> {
    val shown = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].first()
    return shown.spanStyles.filter { it.item.fontWeight == FontWeight.SemiBold }.map { shown.text.substring(it.start, it.end) }
  }

  @Test
  fun searchSaysPendingAndNoResults() {
    // NB5 + NB7: verifica tutti e tre gli stati: in corso («Cerco…»), nessun risultato ed errore indice.
    var hits by mutableStateOf<List<FromAppsHitKey>?>(null)
    var failed by mutableStateOf(false)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        FromAppsScreen(
          groups = groups, diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
          onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
          search = FluidSearchSpec.search(query = "zanzibar", onQueryChange = {}, prompt = "Cerca nelle app"),
          searchQuery = "zanzibar", searchHits = hits, searchFailed = failed,
        )
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Cerco…").assertIsDisplayed()
    rule.runOnIdle { hits = emptyList() }
    rule.waitForIdle()
    rule.onNodeWithText("Nessun risultato per «zanzibar»").assertIsDisplayed()
    rule.runOnIdle { failed = true }
    rule.waitForIdle()
    rule.onNodeWithText("Impossibile cercare adesso").assertIsDisplayed()
  }

  /** L'indice vero di «Dalle app» (Room in memoria + engine-search in memoria) con la voce del notaio e quella della spesa. */
  private class Live(val index: FluidSearchIndex, val close: () -> Unit)

  private fun liveIndex(): Live {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    val backends = FluidPampaiSearchBackends.inMemory()
    val engine = PampaiSearchIndex({ db }, backends)
    val index: FluidSearchIndex = runBlocking {
      engine.syncAll()
      val history = AssistHistoryStore(dagger.Lazy { db.assistHistory() }, dagger.Lazy<PampaiSearchEngine> { engine })
      history.record(notary)
      history.record(shopping)
      history.flush()
      engine.flush()
      backends.open(PampaiSearchCorpus.FromApps).index
    }
    return Live(index) {
      runBlocking { PampaiSearchCorpus.entries.forEach { backends.open(it).index.close() } }
      db.close()
    }
  }

  /**
   * La pagina con la ricerca vera: [rememberFromAppsSearch], la stessa funzione di [FromAppsRoute], e il campo della
   * barra dell'engine. [imeVisible] fa le veci della tastiera, che in Robolectric non sale mai.
   */
  private fun showLive(index: FluidSearchIndex, imeVisible: () -> Boolean): () -> FromAppsSearch {
    lateinit var search: FromAppsSearch
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        search = rememberFromAppsSearch(index, imeVisible)
        FromAppsScreen(
          groups = groups, diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
          onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
          search = search.spec, searchQuery = search.query, searchHits = search.hits, searchFailed = search.failed,
          searchOpen = search.open, onShowAll = search::showAll,
        )
      }
    }
    rule.waitForIdle()
    return { search }
  }

  /** Apre il campo (come il tocco sulla lente: `onActiveChange(true)`) e scrive [text] nel campo vero. */
  private fun typeInField(search: () -> FromAppsSearch, text: String) {
    rule.runOnIdle { search().spec!!.onActiveChange!!(true) }
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).performTextInput(text)
    rule.waitUntil(10_000) { rule.onAllNodesWithTextCount("1 risultato") == 1 }
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertDoesNotExist()
    // Col campo aperto il riepilogo e' quello di sempre, senza «Mostra tutto».
    rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).assertDoesNotExist()
    rule.runOnIdle { assertTrue(search().open) }
  }

  /** La pagina intera: la domanda vuota, le due voci, nessun riepilogo. */
  private fun assertWholePage(search: () -> FromAppsSearch) {
    rule.waitForIdle()
    rule.runOnIdle { assertEquals("", search().query) }
    rule.onNodeWithTag(FROM_APPS_SEARCH_SUMMARY_TAG).assertDoesNotExist()
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertExists()
    rule.onNodeWithTag("from-apps-delete-req-notaio").assertExists()
  }

  /** I risultati rimasti col campo chiuso: la parola nel riepilogo, il numero e «Mostra tutto». */
  private fun assertKeptResults(search: () -> FromAppsSearch, word: String) {
    rule.waitForIdle()
    rule.runOnIdle {
      assertEquals(word, search().query)
      assertFalse(search().open)
    }
    rule.onNodeWithTag(FROM_APPS_SEARCH_SUMMARY_TAG).assertIsDisplayed()
    rule.onNodeWithText("Risultati per «$word»").assertIsDisplayed()
    rule.onNodeWithText("1 risultato").assertIsDisplayed()
    rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).assertIsDisplayed()
    rule.onNodeWithTag("from-apps-delete-req-notaio").assertExists()
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertDoesNotExist()
  }

  @Test
  fun liveIndexFindsEntryByTyping() {
    val live = liveIndex()
    val search = showLive(live.index) { true }
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertExists()
    rule.runOnIdle { search().state.query = "notaro" }
    rule.waitUntil(10_000) {
      rule.onAllNodesWithTextCount("1 risultato") == 1
    }
    rule.onNodeWithTag("from-apps-delete-req-notaio").assertExists()
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertDoesNotExist()
    // Ritocchi .6a: con l'indice vero la parola trovata (anche dal refuso) e' in evidenza nella card, e la card dice l'app.
    rule.onNode(hasTestTag(fromAppsFoundAppTag("req-notaio")) and hasAnyDescendant(hasText("Pampa Mail")), useUnmergedTree = true).assertExists()
    assertEquals(listOf("notaio"), semiBold("riassumi la mail del notaio").map { it.lowercase() })
    // Qui la domanda arriva senza aprire il campo: chiuso, il riepilogo dice la parola e «Mostra tutto».
    rule.onNodeWithText("Risultati per «notaro»").assertIsDisplayed()
    rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).assertExists()
    rule.runOnIdle { search().state.query = "" }
    assertWholePage(search)
    live.close()
  }

  /** Giro 3: la X «Chiudi la ricerca» premuta scrivendo (tastiera su) svuota la domanda: la pagina torna intera. */
  @Test
  fun closeKeyWhileTypingShowsWholePage() {
    val live = liveIndex()
    val search = showLive(live.index) { true }
    typeInField(search, "notaro")
    rule.onNodeWithContentDescription("Chiudi la ricerca").performClick()
    assertWholePage(search)
    rule.runOnIdle { assertFalse(search().open) }
    live.close()
  }

  /** Giro 3: l'Invio chiude il campo ma tiene i risultati; il riepilogo dice la parola e «Mostra tutto». */
  @Test
  fun enterKeepsResultsWithShowAll() {
    val live = liveIndex()
    val search = showLive(live.index) { true }
    typeInField(search, "notaro")
    rule.onNode(hasSetTextAction()).performImeAction()
    assertKeptResults(search, "notaro")
    live.close()
  }

  /**
   * Giro 3: il campo che si chiude con la tastiera gia' giu' (la tastiera che scende; qui il Back vero, che passa dalla
   * stessa chiusura dell'engine) tiene i risultati.
   */
  @Test
  fun closeWithKeyboardDownKeepsResults() {
    val live = liveIndex()
    val search = showLive(live.index) { false }
    typeInField(search, "notaro")
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    assertKeptResults(search, "notaro")
    live.close()
  }

  /** Giro 3: «Mostra tutto» nel riepilogo svuota la domanda e riporta la pagina intera. */
  @Test
  fun showAllBringsBackWholePage() {
    val live = liveIndex()
    val search = showLive(live.index) { true }
    typeInField(search, "notaro")
    rule.onNode(hasSetTextAction()).performImeAction()
    assertKeptResults(search, "notaro")
    rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).performClick()
    assertWholePage(search)
    live.close()
  }

  /** Giro 3: la X con la tastiera gia' giu' (tastiera fisica) chiude il campo e tiene i risultati, come la tastiera che scende. */
  @Test
  fun closeKeyWithoutKeyboardKeepsResults() {
    val live = liveIndex()
    val search = showLive(live.index) { false }
    typeInField(search, "notaro")
    rule.onNodeWithContentDescription("Chiudi la ricerca").performClick()
    assertKeptResults(search, "notaro")
    live.close()
  }

  /** Ritocchi .6a + giro 3: con due app diverse ogni card trovata dice la sua app, e non l'altra. */
  @Test
  fun foundCardsShowTheirOwnApp() {
    val note = entry("req-nota", "la nota del notaio", app = NOTES, appName = "Pampa Note")
    val twoApps = groups + FromAppsGroup(NOTES, "Pampa Note", icon = null, entries = listOf(note), chats = emptyList())
    show(
      "notaio",
      listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-nota"), FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio")),
      groups = twoApps,
    )
    rule.onNodeWithText("2 risultati").assertIsDisplayed()
    mapOf("req-nota" to ("Pampa Note" to "Pampa Mail"), "req-notaio" to ("Pampa Mail" to "Pampa Note")).forEach { (key, names) ->
      list().performScrollToNode(hasTestTag("from-apps-delete-$key"))
      rule.onNode(hasTestTag(fromAppsFoundAppTag(key)) and hasAnyDescendant(hasText(names.first)), useUnmergedTree = true).assertExists()
      rule.onNode(hasTestTag(fromAppsFoundAppTag(key)) and hasAnyDescendant(hasText(names.second)), useUnmergedTree = true).assertDoesNotExist()
    }
  }

  /** Giro 3: nella card di una chat il nome del file e il pezzo trovato hanno la parola in evidenza. */
  @Test
  fun chatCardHighlightsNameAndPassage() {
    val piece = "…la clausola del contratto di affitto…"
    val hit = FromAppsHitKey(
      PampaiSearchKinds.AssistChat, "chat-pdf",
      title = FluidSearchSnippet("contratto.pdf", listOf(0..8)),
      snippet = FluidSearchSnippet(piece, listOf(piece.indexOf("contratto").let { it..it + 8 })),
    )
    show("contratto", listOf(hit))
    assertEquals(listOf("contratto"), semiBold("contratto.pdf"))
    // Il nome con l'evidenza perde il grassetto, cosi' la parola trovata si vede.
    assertEquals(FontWeight.Normal, layoutOf("contratto.pdf").layoutInput.style.fontWeight)
    val passage = rule.onNodeWithTag("from-apps-chat-passage-chat-pdf", useUnmergedTree = true).fetchSemanticsNode()
    val shown = passage.config[SemanticsProperties.Text].first()
    assertEquals(piece, shown.text)
    assertEquals(listOf("contratto"), shown.spanStyles.filter { it.item.fontWeight == FontWeight.SemiBold }.map { shown.text.substring(it.start, it.end) })
  }

  /** Giro 3: cercando, la domanda perde il grassetto solo se ha una parola in evidenza. */
  @Test
  fun questionKeepsBoldWithoutHighlights() {
    // La parola trovata solo nella risposta: la domanda resta in grassetto.
    val piece = "…la mail del notaio Risposta a riassumi…"
    val inAnswer = FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio", snippet = FluidSearchSnippet(piece, listOf(piece.indexOf("Risposta").let { it..it + 7 })))
    val inQuestion = inAnswer.copy(snippet = FluidSearchSnippet(piece, listOf(piece.indexOf("notaio").let { it..it + 5 })))
    var hit by mutableStateOf(inAnswer)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        FromAppsScreen(
          groups = groups, diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
          onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
          search = FluidSearchSpec.search(query = "notaio", onQueryChange = {}, prompt = "Cerca nelle app"),
          searchQuery = "notaio", searchHits = listOf(hit),
        )
      }
    }
    rule.waitForIdle()
    assertEquals(FontWeight.SemiBold, layoutOf("riassumi la mail del notaio").layoutInput.style.fontWeight)
    assertEquals(listOf("Risposta"), semiBold("Risposta a riassumi la mail del notaio"))
    // Con la parola nella domanda il grassetto se ne va.
    rule.runOnIdle { hit = inQuestion }
    rule.waitForIdle()
    assertEquals(FontWeight.Normal, layoutOf("riassumi la mail del notaio").layoutInput.style.fontWeight)
  }

  /** Il testo misurato di [text] (stile, righe), dall'albero non unito. */
  private fun layoutOf(text: String): TextLayoutResult {
    val node = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
    val out = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!(out)
    return out.first()
  }

  private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextCount(text: String): Int =
    onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size

  private companion object {
    const val MAIL = "dev.pampa.mail"
    const val NOTES = "dev.pampa.notes"
  }
}
