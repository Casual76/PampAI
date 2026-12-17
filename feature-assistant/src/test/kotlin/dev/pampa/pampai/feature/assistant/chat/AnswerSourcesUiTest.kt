package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.map.FluidSketchMapEngine
import dev.antigravity.fluidengine.map.LocalFluidMapEngine
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.7a (B7, P-41, piano § .6) · Sotto una risposta: testo → cartolina → ricevute e fonti → azioni → chip, sullo
 * schermo e per TalkBack. Le app come pillole con il loro nome, la pillola «Fonti · N» col foglio delle fonti; il rinvio di
 * Google mostra solo il dominio, l'attribuzione «Ricerca Google» c'e'; lo stato leggero sulla riga toccata si annulla col
 * foglio chiuso; da bloccato solo le pagine web. Tutte fonti finte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class AnswerSourcesUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val opener = FakeSourceOpener()

  private val receipt = ToolReceipt(
    "operazione-finta", "musica_stato", "",
    ToolResultDetails(ToolOutcome.COMPLETED, data = Json.parseToJsonElement("""{"title":"Playlist finta","items":[]}""").jsonObject), 0,
  )

  private fun answer(): Message = ChatVmFixture.answer(11, 10, "Risposta di prova su Firenze, col suo testo.")
    .copy(receipts = listOf(receipt), chips = listOf(AnswerChip("apri", "Meteo")))

  private fun host(reduced: Boolean = false, content: @Composable () -> Unit) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          CompositionLocalProvider(
            LocalFluidMapEngine provides FluidSketchMapEngine(),
            LocalAnswerSourceOpener provides opener,
            LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current,
          ) {
            Column(Modifier.verticalScroll(rememberScrollState())) { content() }
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun showAnswer(run: Run, reduced: Boolean = false) = host(reduced) {
    AssistantMessage(answer(), run, null, null, AnswerActions(), expandedAnswer = remember { mutableStateOf<Long?>(11L) })
  }

  private fun top(tag: String): Float = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

  private fun textTop(text: String): Float =
    rule.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

  /** Tutti i testi e le descrizioni dell'albero, nell'ordine di lettura. */
  private fun reading(): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: SemanticsNode) {
      node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
      node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
      node.children.forEach(::walk)
    }
    walk(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
    return out
  }

  private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

  @Test
  fun belowAnswerMapThenReceiptsThenSources() {
    showAnswer(AnswerSourcesFixture.run(11, AnswerSourcesFixture.all))
    val text = textTop("Risposta di prova su Firenze")
    val map = top(ANSWER_MAP_TAG)
    val receiptTop = textTop("Playlist finta")
    val sources = top(ANSWER_SOURCES_TAG)
    val actions = top(ANSWER_ACTIONS_TAG)
    val chips = top(ANSWER_CHIP_ROW_TAG)
    assertTrue("testo $text < mappa $map", text < map)
    assertTrue("mappa $map < ricevuta $receiptTop", map < receiptTop)
    assertTrue("ricevuta $receiptTop < fonti $sources", receiptTop < sources)
    assertTrue("fonti $sources < azioni $actions", sources < actions)
    assertTrue("azioni $actions < chip $chips", actions < chips)
    val read = reading()
    fun at(word: String) = read.indexOfFirst { word in it }.also { assertTrue("«$word» nell'albero: $read", it >= 0) }
    assertTrue("TalkBack nello stesso ordine: $read",
      at("Risposta di prova su Firenze") < at("Piazza della Signoria") && at("Piazza della Signoria") < at("Playlist finta") &&
        at("Playlist finta") < at("Meteo di prova") && at("Meteo di prova") < at(COPY_LABEL))
  }

  @Test
  fun appPillsAndSourcesPillShowNames() {
    showAnswer(AnswerSourcesFixture.run(11, AnswerSourcesFixture.all))
    assertEquals("una pillola per app", 2, count(ANSWER_SOURCE_APP_TAG))
    rule.onNodeWithText("Meteo di prova", useUnmergedTree = true).assertExists()
    rule.onNodeWithText(AnswerSourceTexts.pill(4), useUnmergedTree = true).assertExists()
    val description = rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
    assertEquals(AnswerSourceTexts.pillDescription(4), description)
    rule.onNodeWithText("Meteo di prova", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { opener.apps.isNotEmpty() }
    assertEquals(listOf(AnswerSourcesFixture.weather), opener.apps.toList())
    rule.onNodeWithText("App aperta", useUnmergedTree = true).assertExists()
  }

  @Test
  fun sheetShowsCleanDomainsAndGoogle() {
    showAnswer(AnswerSourcesFixture.run(11, AnswerSourcesFixture.all))
    rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(ANSWER_SOURCES_SHEET_TAG, useUnmergedTree = true).assertExists()
    assertEquals("due app e due pagine", 4, count(ANSWER_SOURCE_ROW_TAG))
    rule.onNodeWithText(AnswerSourceTexts.GOOGLE_ROW, useUnmergedTree = true).assertExists()
    assertEquals(1, reading().count { "ansa.it" in it })
    rule.onNodeWithText("wikipedia.org · La voce di prova.", useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(ANSWER_SOURCES_GOOGLE_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(AnswerSourceTexts.GOOGLE, useUnmergedTree = true).assertExists()
    val read = reading()
    assertFalse("il rinvio di Google non si mostra mai: $read", read.any { "vertexaisearch" in it || "grounding-api" in it })
    assertFalse("niente numeri sintetici: $read", read.any { it.any { c -> c in "¹²³⁴⁵⁶⁷⁸⁹⁰" } })
    rule.onNodeWithText("Firenze - Wikipedia", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { opener.webs.isNotEmpty() }
    assertEquals(listOf(AnswerSourcesFixture.wiki), opener.webs.toList())
    rule.onNodeWithText("Pagina aperta", useUnmergedTree = true).assertExists()
  }

  @Test
  @Config(qualifiers = "w800dp-h1280dp-xhdpi")
  fun threeWebSourcesFitShortSheet() {
    val plain = AnswerSourcesFixture.wiki.copy(url = "https://esempio.test", title = "Esempio.test", domain = "esempio.test", snippet = null)
    val sources = AnswerSourceSet(web = AnswerSourcesFixture.all.web + plain)
    host { AnswerSourcesRow(sources, emptySet()) }
    rule.onNodeWithText("Fonti · 3", useUnmergedTree = true).performClick()
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val sheet = rule.onNodeWithTag(ANSWER_SOURCES_SHEET_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("Con tre fonti il foglio resta nella metà bassa: $sheet", sheet.top > screen.center.y)
    val title = rule.onNodeWithText("Pagine web", useUnmergedTree = true).assertIsDisplayed()
    assertTrue(title.fetchSemanticsNode().config.contains(SemanticsProperties.Heading))
    assertEquals(3, count(ANSWER_SOURCE_ROW_TAG))
    assertEquals(1, reading().count { it.contains("esempio.test", ignoreCase = true) })
    rule.onNodeWithText("Chiudi", useUnmergedTree = true).assertIsDisplayed().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(ANSWER_SOURCES_SHEET_TAG, useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun longSourceListScrollsAboveClose() {
    val pages = (1..12).map { AnswerSourcesFixture.wiki.copy(url = "https://esempio.test/$it", title = "Pagina $it") }
    host { AnswerSourcesRow(AnswerSourceSet(web = pages), emptySet()) }
    rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).performClick()
    val close = rule.onNodeWithText("Chiudi", useUnmergedTree = true).assertIsDisplayed()
    val bottom = close.fetchSemanticsNode().boundsInRoot
    rule.onNodeWithText("Pagina 12", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    assertEquals(bottom, close.fetchSemanticsNode().boundsInRoot)
  }

  @Test
  fun sourcesLeaveRoomBeforeTip() {
    val run = AnswerSourcesFixture.run(11, AnswerSourceSet(web = AnswerSourcesFixture.all.web))
    host {
      AssistantMessage(
        answer().copy(receipts = emptyList()), run, null, null, AnswerActions(), expandedAnswer = remember { mutableStateOf<Long?>(null) },
        tip = { ModelTipCard(false, {}, {}, AriaModelStrings, glass = true, modifier = Modifier.testTag(MODEL_TIP_TAG)) },
      )
    }
    val text = rule.onNodeWithText("Risposta di prova su Firenze", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val pill = rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val gap = with(rule.density) { FluidMetrics.GroupSpacing.roundToPx() }
    assertTrue(pill.top - text.bottom >= gap)
    assertTrue(top(MODEL_TIP_TAG) - pill.bottom >= gap)
  }

  @Test
  fun closingSheetCancelsTheOpening() {
    opener.webGate = CompletableDeferred()
    showAnswer(AnswerSourcesFixture.run(11, AnswerSourcesFixture.all))
    rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("ansa.it", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { opener.webs.isNotEmpty() }
    rule.onNodeWithText(AnswerSourceTexts.OPENING, useUnmergedTree = true).assertExists()
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitUntil(5_000) { opener.webCancelled }
    rule.waitForIdle()
    rule.onNodeWithText("Pagina aperta", useUnmergedTree = true).assertDoesNotExist()
  }

  /** Col movimento ridotto il foglio si apre e lo stato leggero e' solo testo: niente animazione da aspettare. */
  @Test
  fun reducedMotionSheetStillOpens() {
    opener.webGate = CompletableDeferred()
    showAnswer(AnswerSourcesFixture.run(11, AnswerSourcesFixture.all), reduced = true)
    rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(ANSWER_SOURCES_SHEET_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Firenze - Wikipedia", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { opener.webs.isNotEmpty() }
    rule.onNodeWithText(AnswerSourceTexts.OPENING, useUnmergedTree = true).assertExists()
    opener.webGate?.complete(Unit)
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("Pagina aperta"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithText(AnswerSourceTexts.OPENING, useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun lockedShowsOnlyWebSources() {
    host { AnswerEvidence(emptyList(), AnswerSourcesFixture.all, locked = true) }
    rule.onNodeWithTag(ANSWER_MAP_TAG, useUnmergedTree = true).assertDoesNotExist()
    assertEquals(0, count(ANSWER_SOURCE_APP_TAG))
    rule.onNodeWithText(AnswerSourceTexts.pill(2), useUnmergedTree = true).assertExists()
  }

  @Test
  fun lockedHidesReceiptsToo() {
    val appRead = ToolReceipt(
      "op-meteo", "meteo_oggi", "",
      ToolResultDetails(ToolOutcome.COMPLETED, data = Json.parseToJsonElement("""{"title":"Meteo Firenze"}""").jsonObject), 0,
    )
    host { AnswerEvidence(listOf(receipt, appRead), AnswerSourcesFixture.all, locked = true) }
    rule.onNodeWithTag(ANSWER_MAP_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText("Playlist finta", useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText("Meteo Firenze", useUnmergedTree = true).assertDoesNotExist()
    assertEquals(0, count(ANSWER_SOURCE_APP_TAG))
    rule.onNodeWithText(AnswerSourceTexts.pill(2), useUnmergedTree = true).assertExists()
  }

  @Test
  fun sheetDedupsAppLabelAndClearsNotice() {
    val first = dev.pampa.pampai.core.assistant.sources.AppSourceRef(
      "dev.pampa.fluidweather", "Meteo di prova", title = null, uri = "fluidweather://oggi", toolName = "meteo_oggi",
    )
    val second = first.copy(title = "Domani", uri = "fluidweather://domani")
    val twoUris = AnswerSourceSet(apps = listOf(first, second))
    host { AnswerSourcesRow(twoUris, emptySet()) }
    rule.onNodeWithText(AnswerSourceTexts.pill(2), useUnmergedTree = true).assertExists().performClick()
    rule.waitForIdle()
    // `first` ha title=null: mostra «Meteo di prova» una volta sola (1 pillola + 1 titolo riga 1 + 1 sottotitolo riga 2 = 3, mai 4).
    assertEquals(3, rule.onAllNodes(hasText("Meteo di prova"), useUnmergedTree = true).fetchSemanticsNodes().size)
    rule.onNodeWithText("Domani", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { opener.apps.isNotEmpty() }
    rule.onNodeWithText("App aperta", useUnmergedTree = true).assertExists()
    // Chiudendo e riaprendo il foglio il messaggio dell'apertura precedente sparisce.
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("App aperta", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun noSourcesNoRow() {
    showAnswer(AnswerSourcesFixture.run(11, AnswerSourceSet.EMPTY))
    rule.onNodeWithTag(ANSWER_SOURCES_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(ANSWER_MAP_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText("Playlist finta", useUnmergedTree = true).assertExists()
  }
}
