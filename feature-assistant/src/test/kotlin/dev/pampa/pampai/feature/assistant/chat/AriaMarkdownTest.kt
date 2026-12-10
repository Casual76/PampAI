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
      val shown = AriaMarkdown.shown(full.substring(0, end), answering = true)
      val tail = shown.takeLast(AriaMarkdown.OpenChipWindow)
      val open = tail.lastIndexOf("[[")
      assertTrue("fotogramma $end: «$tail»", open < 0 || tail.indexOf("]]", open) >= 0)
      assertTrue("il testo mostrato non si accorcia (fotogramma $end)", shown.startsWith(before))
      before = shown
    }
  }

  @Test
  fun savedTextIsUnchanged() {
    val done = AssistantState.Done("Domanda", full, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 1L)
    assertEquals(full, AriaMarkdown.shown(full, done))
    assertEquals(full, AriaMarkdown.shown(full, answering = false))
    // Un `[[` chiuso nel codice di una risposta salvata resta com'e' (il difetto vero e' P-60, nella .6b2).
    assertTrue("[[1, 2]]" in AriaMarkdown.shown(full, null))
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
