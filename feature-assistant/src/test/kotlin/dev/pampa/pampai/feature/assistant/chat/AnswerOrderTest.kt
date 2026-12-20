package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.6b3 (§ 5, piano § .6, § 9.4.1–4) · L'ordine sotto una risposta: il testo → le ricevute → le azioni → al piu' una
 * card → la fila dei chip, sullo schermo e nell'albero di TalkBack; con due o piu' card dei ricordi una card sola «N cambi ·
 * Vedi» che apre un foglio con le card intere; i chip fuori dalla bolla dell'engine, a risposta finita.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class AnswerOrderTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val receipt = ToolReceipt(
    "operazione-finta", "musica_stato", "",
    ToolResultDetails(ToolOutcome.COMPLETED, data = Json.parseToJsonElement("""{"title":"Playlist finta","items":[]}""").jsonObject), 0,
  )

  private fun notice(id: String, kind: String, text: String) = PersistedMemoryNotice(id, kind, text = text, atMillis = 1L)

  private val remembered = notice("n1", AiMemoryNotice.KindRemembered, "Ricordo di prova: ama la montagna finta")
  private val asking = notice("n2", AiMemoryNotice.KindAsk, "Proposta di prova: abita a Lucca finta")

  private fun answer(notices: List<PersistedMemoryNotice>, chips: List<AnswerChip> = listOf(AnswerChip("apri", "Meteo"))): Message =
    ChatVmFixture.answer(11, 10, "Risposta di prova finita, col suo testo.")
      .copy(receipts = listOf(receipt), memoryNotices = notices, chips = chips)

  private val undone = mutableListOf<String>()
  private val answered = mutableListOf<Pair<String, Boolean>>()
  private val tapped = mutableListOf<AnswerChip>()
  private var openedMemory = 0

  private fun show(message: Message, tip: Boolean = false, modifier: Modifier = Modifier) {
    val expanded = mutableStateOf<Long?>(message.id)
    val actions = AnswerActions(
      onChip = { tapped += it },
      onUndoMemory = { _, id -> undone += id },
      onAnswerMemory = { _, id, accept -> answered += id to accept },
      onOpenMemory = { openedMemory++ },
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          Column(Modifier.verticalScroll(rememberScrollState())) {
            AssistantMessage(
              message, null, null, null, actions, modifier = modifier, expandedAnswer = expanded,
              tip = if (tip) ({ androidx.compose.material3.Text("Consiglio del modello di prova") }) else null,
            )
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun top(text: String): Float = rule.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

  private fun tagBounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  /** Il nodo piu' in alto dell'albero non unito che contiene [text]: per l'ordine di TalkBack. */
  private fun order(root: SemanticsNode): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: SemanticsNode) {
      node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
      node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
      node.children.forEach(::walk)
    }
    walk(root)
    return out
  }

  /** § 9.4.1 · Dall'alto: testo → ricevuta → riga delle azioni → una card «2 cambi · Vedi» → la fila dei chip; TalkBack uguale. */
  @Test
  fun belowAnswerTheOrderIsFixed() {
    show(answer(listOf(remembered, asking)))
    val text = top("Risposta di prova finita")
    val receiptTop = top("Playlist finta")
    val actionsTop = tagBounds(ANSWER_ACTIONS_TAG).top
    val card = tagBounds(MEMORY_CHANGES_TAG)
    val chips = tagBounds(ANSWER_CHIP_ROW_TAG)
    assertTrue("testo $text < ricevuta $receiptTop", text < receiptTop)
    assertTrue("ricevuta $receiptTop < azioni $actionsTop", receiptTop < actionsTop)
    assertTrue("azioni $actionsTop < card ${card.top}", actionsTop < card.top)
    assertTrue("card ${card.bottom} <= chip ${chips.top}", card.bottom <= chips.top + 1f)
    rule.onNodeWithText("2 cambi · 1 da confermare", useUnmergedTree = true).assertExists()
    assertEquals("una card sola: le card intere non sono sotto la risposta", 0,
      rule.onAllNodes(hasText("Ricordo di prova", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size)
    val read = order(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
    fun at(list: List<String>, word: String) = list.indexOfFirst { word in it }.also { assertTrue("«$word» nell'albero: $list", it >= 0) }
    assertTrue("TalkBack nello stesso ordine (non unito): $read",
      at(read, "Risposta di prova finita") < at(read, "Playlist finta") && at(read, "Playlist finta") < at(read, COPY_LABEL) &&
        at(read, COPY_LABEL) < at(read, "2 cambi") && at(read, "2 cambi") < at(read, "Apri Meteo"))
    // DC-2: verifica anche sull'albero unito (quello letto da TalkBack): «2 cambi» non e' fuso nella risposta e «Vedi» ha il contesto.
    val bubbleMerged = rule.onNodeWithText("Risposta di prova finita", substring = true, useUnmergedTree = false).fetchSemanticsNode()
    val bubbleText = bubbleMerged.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
    assertTrue("la bolla risposta non deve assorbire «2 cambi»: $bubbleText", "2 cambi" !in bubbleText)
    val cardMerged = rule.onNodeWithTag(MEMORY_CHANGES_TAG, useUnmergedTree = false).fetchSemanticsNode()
    val cardText = cardMerged.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
    assertTrue("la card ha il suo nodo semantico con «2 cambi · 1 da confermare»: $cardText", "2 cambi · 1 da confermare" in cardText)
    val openMerged = rule.onNodeWithTag(MEMORY_CHANGES_OPEN_TAG, useUnmergedTree = false).fetchSemanticsNode()
    val openDesc = openMerged.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
    assertTrue("«Vedi» porta il contesto per TalkBack: $openDesc", "Vedi" in openDesc && "2 cambi" in openDesc)
    val mergedRead = order(rule.onRoot(useUnmergedTree = false).fetchSemanticsNode())
    assertTrue("TalkBack nello stesso ordine (unito): $mergedRead",
      at(mergedRead, "Risposta di prova finita") < at(mergedRead, "Playlist finta") &&
        at(mergedRead, "Playlist finta") < at(mergedRead, COPY_LABEL) &&
        at(mergedRead, COPY_LABEL) < at(mergedRead, "2 cambi") &&
        at(mergedRead, "2 cambi") < at(mergedRead, "Apri Meteo"))
  }

  @Test fun describedAnswerKeepsDeclineSeparate() {
    show(answer(listOf(remembered, asking)), modifier = Modifier.semantics { contentDescription = "Risposta descritta" })
    val open = rule.onNodeWithTag(MEMORY_CHANGES_OPEN_TAG)
    val description = open.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
    assertTrue(description, "Vedi" in description && "2 cambi · 1 da confermare" in description)
    open.performClick()
    rule.waitForIdle()
    val strings = dev.antigravity.fluidengine.aiui.memory.FluidMemoryStrings()
    rule.onNodeWithText(strings.decline, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(listOf("n2" to false), answered)
    assertTrue(undone.isEmpty())
  }

  /** § 9.4.2 + DC-1 · «Vedi» apre il foglio con le due card intere, i tasti funzionano e il tocco su una card chiude il foglio prima di aprire Ricordi. */
  @Test
  fun seeOpensTheSheetWithBothCards() {
    show(answer(listOf(remembered, asking)))
    rule.onNodeWithTag(MEMORY_CHANGES_OPEN_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(MEMORY_CHANGES_SHEET_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Ricordo di prova", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Proposta di prova", substring = true, useUnmergedTree = true).assertExists()
    val strings = dev.antigravity.fluidengine.aiui.memory.FluidMemoryStrings()
    rule.onNodeWithText(strings.accept, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(listOf("n2" to true), answered)
    rule.onNodeWithText(strings.undo, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(listOf("n1"), undone)
    // DC-1: toccare una card apre Ricordi e chiude subito il foglio.
    rule.onNodeWithText("Ricordo di prova", substring = true, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(1, openedMemory)
    rule.onNodeWithTag(MEMORY_CHANGES_SHEET_TAG, useUnmergedTree = true).assertDoesNotExist()
  }

  /** § 9.4.3 · Con una card sola, la card di oggi; senza ricordi, il consiglio del modello al suo posto. */
  @Test
  fun oneCardOrTheTip() {
    show(answer(listOf(remembered)), tip = true)
    rule.onNodeWithText("Ricordo di prova", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(MEMORY_CHANGES_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText("Consiglio del modello di prova", useUnmergedTree = true).assertDoesNotExist()
    assertEquals("2 cambi", memoryChangesLabel(listOf(remembered, remembered.copy(id = "n3"))))
    assertEquals("3 cambi · 2 da confermare", memoryChangesLabel(listOf(remembered, asking, asking.copy(id = "n4"))))
  }

  @Test
  fun tipTakesTheCardPlace() {
    show(answer(emptyList()), tip = true)
    val tip = top("Consiglio del modello di prova")
    assertTrue(tagBounds(ANSWER_ACTIONS_TAG).top < tip && tip < tagBounds(ANSWER_CHIP_ROW_TAG).top)
  }

  /** § 9.4.4 · I chip non sono nella bolla dell'engine ma nella fila di PampAI; il tocco fa quello di oggi. */
  @Test
  fun chipsLiveInTheRowBelow() {
    show(answer(emptyList(), chips = listOf(AnswerChip("apri", "Meteo"), AnswerChip("impostazioni", "chiavi"))))
    val row = rule.onNodeWithTag(ANSWER_CHIP_ROW_TAG, useUnmergedTree = true).fetchSemanticsNode()
    val labels = order(row)
    assertEquals(2, labels.count { it.isNotBlank() && ("Meteo" in it || "chiav" in it.lowercase() || "impostazioni" in it.lowercase()) })
    rule.onNodeWithText("Apri Meteo", useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(listOf(AnswerChip("apri", "Meteo")), tapped)
    val chat = java.io.File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatMessages.kt").readText()
    val bubble = chat.substringAfter("internal fun AssistantMessage(").substringAfter("FluidAssistantBubble(").substringBefore("actions = {")
    assertTrue("la bolla riceve chips = emptyList()", "chips = emptyList()," in bubble)
  }
}
