package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.search.FluidSearchIndex
import dev.antigravity.fluidengine.search.FluidSearchSnippet
import dev.antigravity.fluidengine.ui.fluid.FluidSearchCloseReason
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistTimeout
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

  /** [open] e' il campo aperto (di serie si', come mentre si scrive); [fontScale] la scala del testo della prova. */
  private fun show(
    query: String,
    hits: List<FromAppsHitKey>?,
    failed: Boolean = false,
    groups: List<FromAppsGroup> = this.groups,
    open: Boolean = true,
    fontScale: Float? = null,
  ) {
    rule.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale ?: base.fontScale)) {
      PampaiTheme(EngineSettings()) {
        FromAppsScreen(
          groups = groups, diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
          onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
          search = FluidSearchSpec.search(query = query, onQueryChange = {}, prompt = "Cerca nelle app"),
          searchQuery = query, searchHits = hits, searchFailed = failed, searchOpen = open, onShowAll = {},
        )
      }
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
  @Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi")
  fun foundTimeoutAtDoubleText() {
    val expired = shopping.copy(outcome = "timeout", answer = "")
    val measurement = AssistTimeout(AssistTimeout.Step.WAITING_AFTER_TOOL, 59_700)
    val group = groups.single().copy(entries = listOf(expired), timeouts = mapOf(expired.requestId to measurement))
    show("spesa", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, expired.requestId)),
      groups = listOf(group), fontScale = 2f)
    val message = "Dopo lo strumento, Aria aspettava di nuovo il modello · Tempo misurato 59,7 s"
    list().performScrollToNode(hasText(message))
    rule.onNodeWithText(message).assertIsDisplayed()
    val layout = layoutOf(message)
    assertTrue(layout.layoutInput.maxLines >= 4)
    assertEquals(message.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    assertFalse(layout.didOverflowHeight)
    val width = rule.onNodeWithText(message, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width
    assertTrue(width >= rule.onRoot().fetchSemanticsNode().boundsInRoot.width * 0.6f)
    list().performScrollToNode(hasTestTag("from-apps-delete-req-spesa"))
    rule.onNodeWithTag("from-apps-delete-req-spesa").assertIsDisplayed()
    rule.onNodeWithTag(FROM_APPS_DIAGNOSTICS_TAG).assertDoesNotExist()
  }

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
          searchQuery = "zanzibar", searchHits = hits, searchFailed = failed, searchOpen = true, onShowAll = {},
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

  /** Giro 5: col campo chiuso e zero risultati, una frase sola con «Mostra tutto»: niente «Risultati per» sopra. */
  @Test
  fun zeroResultsClosedSayOneSentence() {
    show("zanzibar", emptyList(), open = false)
    rule.onNodeWithText("Nessun risultato per «zanzibar»").assertIsDisplayed()
    rule.onNodeWithText("Risultati per «zanzibar»").assertDoesNotExist()
    rule.onNodeWithText("Nessun risultato").assertDoesNotExist()
    rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).assertIsDisplayed()
  }

  /** Giro 5: il titolo del riepilogo e' un'intestazione, e la regione viva legge anche la parola cercata. */
  @Test
  fun recapIsHeadingAndSpeaksTheWord() {
    show("notaio", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio")), open = false)
    val title = rule.onNodeWithText("Risultati per «notaio»", useUnmergedTree = true).fetchSemanticsNode()
    assertTrue(SemanticsProperties.Heading in title.config)
    val live = rule.onNodeWithText("1 risultato", useUnmergedTree = true).fetchSemanticsNode()
    assertEquals(LiveRegionMode.Polite, live.config[SemanticsProperties.LiveRegion])
    assertEquals(listOf("1 risultato per notaio"), live.config[SemanticsProperties.ContentDescription])
  }

  /** Giro 5: anche col campo aperto la regione viva dice la parola. */
  @Test
  fun openSummarySpeaksTheWord() {
    show("notaio", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio")))
    val live = rule.onNodeWithTag(FROM_APPS_SEARCH_SUMMARY_TAG, useUnmergedTree = true).fetchSemanticsNode()
    assertEquals(listOf("1 risultato per notaio"), live.config[SemanticsProperties.ContentDescription])
  }

  /** Giro 5: testo al 200% su un telefono stretto: il tasto va sotto e il titolo si legge intero, senza puntini. */
  @Test
  @Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi")
  fun recapTitleNotCutAtDoubleText() {
    val hit = listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio"))
    show("Pescia", hit, open = false, fontScale = 2f)
    // Robolectric misura il testo a ~1 px per carattere: `hasVisualOverflow` non dice niente qui. Si controlla che il
    // titolo possa andare a capo (almeno 3 righe), che l'ultima riga visibile finisca alla fine del testo, e che il
    // titolo abbia la larghezza della card (non una colonna stretta accanto al tasto).
    val title = layoutOf("Risultati per «Pescia»")
    assertTrue("righe ammesse ${title.layoutInput.maxLines}", title.layoutInput.maxLines >= 3)
    assertEquals("Risultati per «Pescia»".length, title.getLineEnd(title.lineCount - 1, visibleEnd = true))
    assertFalse("titolo troncato in altezza", title.didOverflowHeight)
    val node = rule.onNodeWithText("Risultati per «Pescia»", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    assertTrue("titolo largo ${node.width} su ${screen.width} px", node.width >= screen.width * 0.6f)
    val titleBottom = node.bottom
    val button = rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).fetchSemanticsNode().boundsInRoot
    assertTrue("il tasto sta sotto il testo", button.top >= titleBottom)
  }

  /** Giro 5: al testo di serie il tasto resta accanto al titolo (stessa riga). */
  @Test
  fun recapButtonBesideAtNormalText() {
    show("Pescia", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio")), open = false)
    val titleBounds = rule.onNodeWithText("Risultati per «Pescia»", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val button = rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).fetchSemanticsNode().boundsInRoot
    assertTrue("il tasto sta accanto", button.left >= titleBounds.right)
  }

  /** Giro 5: «Mostra tutto» ha un bersaglio di tocco di almeno 48 dp (`FluidButtonSize.Small` e' alto 40 dp). */
  @Test
  fun showAllHasA48dpTarget() {
    show("notaio", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio")), open = false)
    assertShowAllTarget48()
  }

  /** Giro 5: lo stesso bersaglio da 48 dp col tasto sotto il testo (200%). */
  @Test
  fun showAllTargetAtDoubleText() {
    show("notaio", listOf(FromAppsHitKey(PampaiSearchKinds.AssistHistory, "req-notaio")), open = false, fontScale = 2f)
    assertShowAllTarget48()
  }

  private fun assertShowAllTarget48() {
    val density = rule.activity.resources.displayMetrics.density
    val touch = rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).fetchSemanticsNode().touchBoundsInRoot
    assertTrue("alto ${touch.height / density} dp", touch.height / density >= 48f - 0.5f)
    assertTrue("largo ${touch.width / density} dp", touch.width / density >= 48f - 0.5f)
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
   * barra dell'engine con `FluidSearchSpec.onClose` nativo (R38 · P-56).
   */
  private fun showLive(index: FluidSearchIndex): () -> FromAppsSearch {
    lateinit var search: FromAppsSearch
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        search = rememberFromAppsSearch(index)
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
    // Invio salva la parola fra le recenti. Cambia la generazione dell'indice e parte una seconda
    // ricerca, anche a campo chiuso. L'attesa di Compose da sola non aspetta il lavoro dell'indice.
    rule.waitUntil(10_000) { rule.onAllNodesWithTextCount("1 risultato") == 1 }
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
    val search = showLive(live.index)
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

  /** R38 (P-56): la X «Chiudi la ricerca» manda `FluidSearchCloseReason.Cancel` e svuota la domanda, anche senza tastiera. */
  @Test
  fun closeKeyWhileTypingShowsWholePage() {
    val live = liveIndex()
    val search = showLive(live.index)
    typeInField(search, "notaro")
    rule.onNodeWithContentDescription("Chiudi la ricerca").performClick()
    assertWholePage(search)
    rule.runOnIdle { assertFalse(search().open) }
    live.close()
  }

  /** R38 (P-56): l'Invio (`Submit`) chiude il campo ma tiene i risultati; il riepilogo dice la parola e «Mostra tutto». */
  @Test
  fun enterKeepsResultsWithShowAll() {
    val live = liveIndex()
    val search = showLive(live.index)
    typeInField(search, "notaro")
    rule.onNode(hasSetTextAction()).performImeAction()
    rule.waitUntil(10_000) { search().state.recents.firstOrNull() == "notaro" }
    assertKeptResults(search, "notaro")
    live.close()
  }

  /** R38 (P-56): il Back vero (`FluidSearchCloseReason.Back`) chiude il campo e tiene i risultati. */
  @Test
  fun closeWithKeyboardDownKeepsResults() {
    val live = liveIndex()
    val search = showLive(live.index)
    typeInField(search, "notaro")
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    assertKeptResults(search, "notaro")
    live.close()
  }

  /** Giro 3: «Mostra tutto» nel riepilogo svuota la domanda e riporta la pagina intera. */
  @Test
  fun showAllBringsBackWholePage() {
    val live = liveIndex()
    val search = showLive(live.index)
    typeInField(search, "notaro")
    rule.onNode(hasSetTextAction()).performImeAction()
    rule.waitUntil(10_000) { search().state.recents.firstOrNull() == "notaro" }
    assertKeptResults(search, "notaro")
    rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).performClick()
    assertWholePage(search)
    live.close()
  }

  /** Giro 5 + R38 (P-56): Invio → «Mostra tutto» → riscrivo → X (`Cancel`): la pagina torna intera. */
  @Test
  fun enterShowAllThenCloseKeyClears() {
    val live = liveIndex()
    val search = showLive(live.index)
    typeInField(search, "notaro")
    rule.onNode(hasSetTextAction()).performImeAction()
    rule.waitUntil(10_000) { search().state.recents.firstOrNull() == "notaro" }
    assertKeptResults(search, "notaro")
    rule.onNodeWithTag(FROM_APPS_SHOW_ALL_TAG).performClick()
    assertWholePage(search)
    typeInField(search, "notaro")
    rule.onNodeWithContentDescription("Chiudi la ricerca").performClick()
    assertWholePage(search)
    rule.runOnIdle { assertFalse(search().open) }
    live.close()
  }

  /** R38 (P-56): `FluidSearchCloseReason.KeyboardDismissed` chiude il campo e tiene i risultati con «Mostra tutto». */
  @Test
  fun keyboardDismissedKeepsResults() {
    val live = liveIndex()
    val search = showLive(live.index)
    typeInField(search, "notaro")
    rule.runOnIdle {
      val spec = search().spec!!
      spec.onClose?.invoke(FluidSearchCloseReason.KeyboardDismissed)
      spec.onActiveChange?.invoke(false)
    }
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
          searchQuery = "notaio", searchHits = listOf(hit), searchFailed = false, searchOpen = true, onShowAll = {},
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
