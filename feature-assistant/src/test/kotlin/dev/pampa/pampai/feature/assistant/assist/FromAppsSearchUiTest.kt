package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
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
import dev.antigravity.fluidengine.search.FluidSearchState
import dev.antigravity.fluidengine.search.rememberFluidSearchState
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

  private fun entry(id: String, question: String, untrusted: Boolean = false, at: Long = 1_000_000L) = AiAssistHistoryEntry(
    requestId = id, app = MAIL, appName = "Pampa Mail", atMillis = at, kind = "answer", style = null, question = question,
    inputChars = question.length, pageTitle = null, answer = "Risposta a $question", receipts = emptyList(),
    outcome = AiAssistHistoryEntry.OutcomeDone, untrusted = untrusted,
  )

  private val notary = entry("req-notaio", "riassumi la mail del notaio", untrusted = true, at = 2_000_000L)
  private val shopping = entry("req-spesa", "riordina la lista della spesa")
  private val fileChat = FromAppsFileChat("chat-pdf", MAIL, "contratto.pdf", 2, 3_000_000L, fileActive = true, fileExpired = false, untrusted = false)
  private val imported = FromAppsFileChat("chat-imp", MAIL, "Compiti", 4, 2_500_000L, fileActive = false, fileExpired = false, untrusted = true, isText = true, isImported = true)
  private val groups = listOf(FromAppsGroup(MAIL, "Pampa Mail", icon = null, entries = listOf(notary, shopping), chats = listOf(fileChat, imported)))

  private fun show(query: String, hits: List<FromAppsHitKey>?, failed: Boolean = false) {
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

  @Test
  fun liveIndexFindsEntryByTyping() {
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
    lateinit var state: FluidSearchState
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        state = rememberFluidSearchState(index)
        state.ClearQueryOnClose()
        val results = state.results
        FromAppsScreen(
          groups = groups, diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
          onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
          search = state.spec(prompt = "Cerca nelle app"),
          searchQuery = state.query,
          searchHits = if (!state.searching && results.query == state.query) results.hits.mapNotNull(::fromAppsHitKey) else null,
        )
      }
    }
    rule.waitForIdle()
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertExists()
    rule.runOnIdle { state.query = "notaro" }
    rule.waitUntil(10_000) {
      rule.onAllNodesWithTextCount("1 risultato") == 1
    }
    rule.onNodeWithTag("from-apps-delete-req-notaio").assertExists()
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertDoesNotExist()
    // Ritocchi .6a: con l'indice vero la parola trovata (anche dal refuso) e' in evidenza nella card, e la card dice l'app.
    rule.onNode(hasTestTag(fromAppsFoundAppTag("req-notaio")) and hasAnyDescendant(hasText("Pampa Mail")), useUnmergedTree = true).assertExists()
    assertEquals(listOf("notaio"), semiBold("riassumi la mail del notaio").map { it.lowercase() })
    rule.runOnIdle { state.query = "" }
    rule.waitForIdle()
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertExists()
    // Collaudo Tab S9 (9/12): «Chiudi la ricerca» (campo chiuso, testo rimasto) riporta la pagina intera.
    rule.runOnIdle {
      state.active = true
      state.query = "notaro"
    }
    rule.waitUntil(10_000) { rule.onAllNodesWithTextCount("1 risultato") == 1 }
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertDoesNotExist()
    rule.runOnIdle { state.active = false }
    rule.waitForIdle()
    rule.runOnIdle { org.junit.Assert.assertEquals("", state.query) }
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertExists()
    rule.onNodeWithTag("from-apps-delete-req-notaio").assertExists()
    org.junit.Assert.assertEquals(0, rule.onAllNodesWithTextCount("1 risultato"))
    runBlocking { PampaiSearchCorpus.entries.forEach { backends.open(it).index.close() } }
    db.close()
  }

  private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextCount(text: String): Int =
    onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
