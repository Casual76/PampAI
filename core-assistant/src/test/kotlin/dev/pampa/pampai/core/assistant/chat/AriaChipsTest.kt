package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.pampa.pampai.core.assistant.voice.PlainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b2 + R38 (P-60) · `ChipParser.extract` dell'engine preserva nativamente `[[…]]` dentro blocchi recintati e
 * codice in linea, e [AriaChips.withoutMarkers] pulisce i marcatori fuori dal codice dalle risposte fermate/fallite a meta'.
 */
class AriaChipsTest {

  private fun orchestrator(raw: String): Pair<String, List<AnswerChip>> =
    ChipParser.extract(raw, { dev.pampa.pampai.core.assistant.prompt.AriaChips.accepts(it) })

  @Test
  fun codeKeepsItsDoubleBrackets() {
    val (cleaned, chips) = orchestrator(CODE_ANSWER)
    listOf("np.array([[1, 2]])", "grid[[0]]", "m[[1, 2]]", "[[0] * 3 for _ in range(3)]").forEach {
      assertTrue("$it gia' intero in R38", it in cleaned)
    }
    assertEquals("in linea e nel blocco", 2, Regex(Regex.escape("np.array([[1, 2]])")).findAll(cleaned).count())
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertFalse("il marcatore del chip in fondo sparisce", "[[apri:" in cleaned)
  }

  @Test
  fun blankLinesStayOnlyInsideFences() {
    val raw = "Prima.\n\n\n\nDopo.  \n\n```python\ndef a():\n    pass\n\n\ndef b():  \n    pass\n```\n"
    val (cleaned, _) = orchestrator(raw)
    assertTrue("le due righe vuote fra le funzioni restano", "    pass\n\n\ndef b():  \n" in cleaned)
    assertTrue("fuori dal blocco al piu' due a capo, niente spazi in fondo", cleaned.startsWith("Prima.\n\nDopo.\n\n```"))
  }

  @Test
  fun chipOnlyInsideCodeIsDropped() {
    val raw = "Ecco un esempio:\n\n```kotlin\nval chip = \"[[apri:Meteo]]\"\n```\n\nE `[[impostazioni]]` in linea."
    val (cleaned, chips) = orchestrator(raw)
    assertTrue("con R38 (P-60) non nascono piu' chip nel codice: $chips", chips.isEmpty())
    assertTrue("[[apri:Meteo]]" in cleaned && "`[[impostazioni]]`" in cleaned)
  }

  @Test
  fun openFenceKeepsEverythingAfterIt() {
    val raw = "Codice:\n\n```\nx = [[1]]\ny = [[apri:Meteo]]"
    val (cleaned, chips) = orchestrator(raw)
    assertTrue(cleaned, cleaned.endsWith("x = [[1]]\ny = [[apri:Meteo]]"))
    assertTrue(chips.isEmpty())
  }

  @Test
  fun noRegressionWithoutDoubleClose() {
    val raw = "```python\ngrid = [[0] * 3 for _ in range(3)]\n```"
    val (cleaned, _) = orchestrator(raw)
    assertEquals("oggi non si rompe", raw, cleaned)
  }

  /** Un apice inverso isolato in un paragrafo non sposta il codice dei paragrafi dopo. */
  @Test
  fun loneTickDoesNotShiftLaterCode() {
    val raw = "Il tasto ` sta in alto a sinistra.\n\nPoi scrivi `x = a[[0]]` e premi Invio.\n\n[[apri:Terminale]]"
    val (cleaned, chips) = orchestrator(raw)
    assertTrue(cleaned, "`x = a[[0]]`" in cleaned)
    assertEquals(listOf(AnswerChip("apri", "Terminale")), chips)
    assertFalse("[[apri:" in cleaned)
  }

  /** Il contrario: un chip vero dopo l'apice isolato non finisce nel «codice» sbagliato. */
  @Test
  fun loneTickKeepsLaterChips() {
    val raw = "Il tasto ` sta in alto.\n\nApri il terminale. [[apri:Terminale]]\n\nPoi scrivi `x` e premi Invio."
    val (cleaned, chips) = orchestrator(raw)
    assertEquals(listOf(AnswerChip("apri", "Terminale")), chips)
    assertFalse(cleaned, "[[apri:" in cleaned)
  }

  /**
   * Giro 1 di correzioni (rilievo 3) · Il testo grezzo di una risposta fermata: i marcatori interi e il `[[` aperto in coda se
   * ne vanno solo fuori dal codice; un testo senza marcatori resta com'e'.
   */
  @Test
  fun partialLosesMarkersOutsideCode() {
    assertEquals("Ecco `x[[1]]` fatto. ", AriaChips.withoutMarkers("Ecco `x[[1]]` fatto. [[apri:Meteo]]"))
    assertEquals("Fatto. ", AriaChips.withoutMarkers("Fatto. [[apri:Meteo]][[segue:Fa"))
    assertEquals("```\nm[[2]]\n```\n\nE poi ", AriaChips.withoutMarkers("```\nm[[2]]\n```\n\nE poi [[segue:Fa"))
    assertEquals("dentro uno spezzone aperto e' codice", "Ecco `np.array([[", AriaChips.withoutMarkers("Ecco `np.array([["))
    assertEquals("dentro un blocco aperto anche", "```\nx = [[", AriaChips.withoutMarkers("```\nx = [["))
    val far = "[[ vecchio " + "x".repeat(200)
    assertEquals("oltre gli ultimi 80 caratteri non e' un chip tagliato", far, AriaChips.withoutMarkers(far))
    assertEquals(CODE_ANSWER.replace(" [[apri:Meteo]]", " "), AriaChips.withoutMarkers(CODE_ANSWER))
  }

  @Test fun longOpenFollowUpOnlyInProse() {
    val before = "Risposta. "
    for (tail in listOf("[[segue:" + "a".repeat(78), "[[segue:" + "🌱".repeat(60) + "]")) {
      assertEquals(before, AriaChips.withoutMarkers(before + tail))
      for (literal in listOf("`$tail`", "`$tail", "```\n$tail", "$tail\nAltro paragrafo")) {
        assertEquals(literal, AriaChips.withoutMarkers(literal))
      }
    }
  }

  /** § 3.4 · Il testo semplice di PampAI (voce, anteprime) tiene il codice in linea intero, e toglie i marcatori fuori. */
  @Test
  fun plainTextKeepsInlineCode() {
    assertEquals("Usa np.array([[1, 2]]) qui.", PlainText.of("Usa `np.array([[1, 2]])` qui. [[apri:Meteo]]"))
    assertEquals("Testo.", PlainText.of("Testo. [[segue:Fai qualcosa]]"))
  }

  private companion object {
    const val CODE_ANSWER = "Ecco come si fa, con `np.array([[1, 2]])` in linea.\n\n" +
      "```python\nimport numpy as np\n\nx = np.array([[1, 2]])\ngrid = [[0] * 3 for _ in range(3)]\nfirst = grid[[0]]\n" +
      "m = x\nsub = m[[1, 2]]\n\n\ndef altra():\n    return sub\n```\n\nFatto. [[apri:Meteo]]"
  }
}
