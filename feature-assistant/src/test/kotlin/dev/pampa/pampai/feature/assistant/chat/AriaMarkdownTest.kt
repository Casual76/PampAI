package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ui.fluid.FluidTextExit
import dev.antigravity.fluidengine.ui.fluid.FluidTextMotion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b1 (C1, § 3, § 9.2.4–5, § 9.2.7) · Le regole del Markdown di Aria in un posto solo: l'arrivo a 250 ms, nessun
 * `[[` aperto mentre il testo arriva, il testo salvato com'era, gli stessi pezzi nell'overlay.
 */
class AriaMarkdownTest {

  private val full = "Ecco la risposta, con `np.array([[1, 2]])` nel testo.\n\nPoi un elenco:\n\n- uno\n- due\n\n[[segue:Fai qualcosa]]"

  @Test
  fun noOpenChipInAnyFrame() {
    var before = ""
    for (end in 1..full.length) {
      // F12.pampai.6b2 (§ 3.3): il `[[` del codice in linea (anche aperto) non conta: e' codice, e resta. Si guarda il testo
      // mostrato senza il word joiner e senza il codice.
      val shown = AriaMarkdown.shown(full.substring(0, end), answering = true).replace(AriaMarkdown.WordJoiner.toString(), "")
      val prose = proseOnly(shown)
      val tail = prose.takeLast(AriaMarkdown.OpenChipWindow)
      val open = tail.lastIndexOf("[[")
      assertTrue("fotogramma $end: «$tail»", open < 0 || tail.indexOf("]]", open) >= 0)
      assertTrue("il testo mostrato non si accorcia (fotogramma $end)", shown.startsWith(before))
      before = shown
    }
  }

  @Test
  fun savedTextIsUnchanged() {
    val done = AssistantState.Done("Domanda", full, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 1L)
    // F12.pampai.6b2 (§ 3.3): il testo mostrato e' quello salvato, piu' il word joiner fra le `[` del codice in linea.
    val joiner = AriaMarkdown.WordJoiner.toString()
    assertEquals(full, AriaMarkdown.shown(full, done).replace(joiner, ""))
    assertEquals(full, AriaMarkdown.shown(full, answering = false).replace(joiner, ""))
    assertTrue("[$joiner[1, 2]]" in AriaMarkdown.shown(full, null))
    assertFalse("il testo salvato non ha mai il word joiner", joiner in full)
  }

  /** Il testo senza il codice (blocchi e spezzoni in linea, anche aperti in coda), per guardare solo i marcatori dei chip. */
  private fun proseOnly(text: String): String = dev.pampa.pampai.core.assistant.chat.MarkdownCode.segments(text)
    .filter { it.kind == dev.pampa.pampai.core.assistant.chat.MarkdownCode.Kind.PROSE }
    .joinToString("") { segment -> segment.text.lines().joinToString("\n") { line -> line.substringBefore('`') } }

  /**
   * F12.pampai.6b2 (§ 3.3, § 9.2.6–7) · Il codice in linea mostra `np.array([[1, 2]])` intero (fra le due `[` un U+2060,
   * invisibile, cosi' la regex dei chip dell'engine non lo prende); i blocchi recintati non si toccano. Mentre arriva, un `[[`
   * dentro un blocco aperto o uno spezzone aperto non si taglia; `[[segue:Fai` fuori dal codice si'.
   */
  @Test
  fun inlineCodeKeepsDoubleBrackets() {
    val joiner = AriaMarkdown.WordJoiner
    val text = "Usa `np.array([[1, 2]])` e `grid[[0]]`.\n\n```python\nm[[1, 2]]\n```"
    val shown = AriaMarkdown.shown(text, answering = false)
    assertTrue(shown, "`np.array([$joiner[1, 2]])`" in shown && "`grid[$joiner[0]]`" in shown)
    assertTrue("il blocco resta com'e'", "m[[1, 2]]" in shown)
    val markers = Regex("\\[\\[[^\\]\\n]*]]")
    assertFalse("la regex dell'engine non trova niente nel codice in linea", markers.containsMatchIn(shown.substringBefore("```")))
    assertEquals(text, shown.replace(joiner.toString(), ""))
  }

  /**
   * F12.pampai.6b2 (§ 2.2, § 9.2.9) · «Copia come testo semplice»: niente Markdown, il codice intero (anche `[[1, 2]]`, in
   * linea e nel blocco), gli elenchi coi puntini, nessun U+2060.
   */
  @Test
  fun plainCopyKeepsCodeAndBullets() {
    val text = "## Titolo\n\nUsa **sempre** `np.array([[1, 2]])`:\n\n- uno\n- due\n\n```python\nx = np.array([[1, 2]])\n```"
    val plain = AriaPlainText.of(text)
    assertEquals("Titolo\nUsa sempre np.array([[1, 2]]):\n- uno\n- due\nx = np.array([[1, 2]])", plain)
    assertFalse(AriaMarkdown.WordJoiner.toString() in plain)
  }

  @Test
  fun openCodeIsNotCutWhileArriving() {
    val fence = "Ecco:\n\n```python\nx = np.array([["
    assertEquals(fence, AriaMarkdown.shown(fence, answering = true))
    val span = "Ecco `np.array([["
    assertEquals(span, AriaMarkdown.shown(span, answering = true).replace(AriaMarkdown.WordJoiner.toString(), ""))
    val closedBeforeTick = "Ecco `np.array([[1, 2]])"
    assertTrue("un `]]` prima dell'apice di chiusura non fa sparire il codice",
      "[${AriaMarkdown.WordJoiner}[1, 2]]" in AriaMarkdown.shown(closedBeforeTick, answering = true))
    assertEquals("Fatto. ", AriaMarkdown.shown("Fatto. [[segue:Fai", answering = true))
    assertEquals("Fatto `x`. ", AriaMarkdown.shown("Fatto `x`. [[segue:Fai", answering = true).replace(AriaMarkdown.WordJoiner.toString(), ""))
  }

  @Test
  fun answeringCutsOnlyTheOpenTail() {
    val partial = "Ciao! Ecco cosa ho trovato. [[segue:Fai"
    val answering = AssistantState.Answering("Domanda", partial, ProviderId.GROQ)
    assertEquals("Ciao! Ecco cosa ho trovato. ", AriaMarkdown.shown(partial, answering))
    assertEquals("Ciao! Ecco cosa ho trovato. ", AriaMarkdown.shown("Ciao! Ecco cosa ho trovato. [", answering))
    val far = "[[ vecchio " + "x".repeat(200)
    assertEquals("oltre gli ultimi 80 caratteri non si taglia", far, AriaMarkdown.shown(far, answering))
  }

  /**
   * Giro 1 (Sonnet M5) · La finestra resta di 80 caratteri: un `[[segue:…` lungo 60 caratteri, mentre arriva, non si vede in
   * nessun suo punto. Se la finestra si accorciasse, il marcatore comparirebbe a meta'.
   */
  @Test
  fun longOpenChipHiddenWhileArriving() {
    val before = "Ecco la risposta. "
    val marker = "[[segue:" + "Apri le impostazioni delle chiavi e controlla quella di Groq"
    assertTrue(marker.length in 60..79)
    for (end in 2..marker.length) {
      val shown = AriaMarkdown.shown(before + marker.take(end), answering = true)
      assertEquals("con ${marker.take(end)}", before, shown)
    }
    assertEquals(80, AriaMarkdown.OpenChipWindow)
  }

  @Test
  fun arrivalLagsTwoHundredFifty() {
    assertEquals(250, AriaArrival.lagMillis)
    assertEquals(FluidTextExit.Cut, AriaArrival.exit)
    // Ogni carattere comincia a comparire entro ritardo + spargimento (+ un fotogramma), esclusa l'ultima parola a meta'.
    assertTrue(AriaArrival.lagMillis + AriaArrival.maxSpreadMillis <= 450)
    assertEquals(FluidTextMotion.ArrivalSpreadMillis, AriaArrival.maxSpreadMillis)
  }

  @Test
  fun overlayAndChatShareTheRules() {
    val body = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerBody.kt").readText()
    assertTrue("arrival = AriaArrival" in body && "AriaMarkdown.shown(" in body && "AriaMarkdownOptions" in body)
    val messages = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatMessages.kt").readText()
    assertEquals("la bolla salvata e la chat nuova usano l'arrivo di Aria", 2, Regex("arrival = AriaArrival").findAll(messages).count())
    assertFalse("la chat non usa piu' FluidLiveBubble", "FluidLiveBubble(" in messages)
  }
}
