package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.pampa.pampai.core.assistant.voice.PlainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b2 (§ 3.2, § 9.2.1–4) · Il ripiego di P-60: il testo salvato con il codice intero. Il testo «pulito» e i chip di
 * partenza sono quelli che da' davvero l'orchestratore (`ChipParser.extract` dell'engine), non stringhe scritte a mano.
 */
class AriaChipsTest {

  private fun orchestrator(raw: String): Pair<String, List<AnswerChip>> =
    ChipParser.extract(raw, { dev.pampa.pampai.core.assistant.prompt.AriaChips.accepts(it) })

  private fun repaired(raw: String): AriaChips.Repaired {
    val (cleaned, chips) = orchestrator(raw)
    return AriaChips.repair(cleaned, raw, chips)
  }

  @Test
  fun codeKeepsItsDoubleBrackets() {
    val (cleaned, chips) = orchestrator(CODE_ANSWER)
    // Con R38 (P-60) ChipParser lascia intero il codice: la riparazione e' un no-op trasparente.
    listOf("np.array([[1, 2]])", "grid[[0]]", "m[[1, 2]]", "[[0] * 3 for _ in range(3)]").forEach {
      assertTrue("$it gia' intero in R38", it in cleaned)
    }
    val result = repaired(CODE_ANSWER)
    listOf("np.array([[1, 2]])", "grid[[0]]", "m[[1, 2]]", "[[0] * 3 for _ in range(3)]").forEach {
      assertTrue("$it nel testo finale", it in result.text)
    }
    assertEquals("in linea e nel blocco", 2, Regex(Regex.escape("np.array([[1, 2]])")).findAll(result.text).count())
    assertEquals(listOf(AnswerChip("apri", "Meteo")), result.chips)
    assertFalse("il marcatore del chip in fondo sparisce", "[[apri:" in result.text)
    assertFalse(result.repaired)
    // Il ripiego della .6b2 ripara ancora un testo pulito come faceva R36.
    val fallback = AriaChips.repair(AriaChips.chipParserClean(CODE_ANSWER), CODE_ANSWER, chips)
    listOf("np.array([[1, 2]])", "grid[[0]]", "m[[1, 2]]", "[[0] * 3 for _ in range(3)]").forEach {
      assertTrue("$it nel testo riparato dal ripiego", it in fallback.text)
    }
    assertTrue(fallback.repaired)
  }

  @Test
  fun blankLinesStayOnlyInsideFences() {
    val raw = "Prima.\n\n\n\nDopo.  \n\n```python\ndef a():\n    pass\n\n\ndef b():  \n    pass\n```\n"
    val result = repaired(raw)
    assertTrue("le due righe vuote fra le funzioni restano", "    pass\n\n\ndef b():  \n" in result.text)
    assertTrue("fuori dal blocco al piu' due a capo, niente spazi in fondo", result.text.startsWith("Prima.\n\nDopo.\n\n```"))
  }

  @Test
  fun rawThatDoesNotMatchIsIgnored() {
    val (cleaned, chips) = orchestrator("La risposta vera con `x[[1]]`. [[apri:Meteo]]")
    val result = AriaChips.repair(cleaned, raw = "Un altro testo, di un altro giro, con `y[[2]]`.", chips = chips)
    assertEquals(cleaned, result.text)
    assertEquals(chips, result.chips)
    assertFalse(result.repaired)
    assertEquals(cleaned, AriaChips.repair(cleaned, raw = null, chips = chips).text)
  }

  @Test
  fun chipOnlyInsideCodeIsDropped() {
    val raw = "Ecco un esempio:\n\n```kotlin\nval chip = \"[[apri:Meteo]]\"\n```\n\nE `[[impostazioni]]` in linea."
    val (_, chips) = orchestrator(raw)
    assertTrue("con R38 (P-60) non nascono piu' chip nel codice: $chips", chips.isEmpty())
    val result = repaired(raw)
    assertTrue("nessun chip nato nel codice: ${result.chips}", result.chips.isEmpty())
    assertTrue("[[apri:Meteo]]" in result.text && "`[[impostazioni]]`" in result.text)
    // Il ripiego della .6b2 scarta ancora un chip che compare solo dentro il codice.
    val fallback = AriaChips.repair(AriaChips.chipParserClean(raw), raw, listOf(AnswerChip("apri", "Meteo")))
    assertTrue("il ripiego scarta il chip nato nel codice: ${fallback.chips}", fallback.chips.isEmpty())
    assertTrue(fallback.repaired)
  }

  @Test
  fun openFenceKeepsEverythingAfterIt() {
    val raw = "Codice:\n\n```\nx = [[1]]\ny = [[apri:Meteo]]"
    val result = repaired(raw)
    assertTrue(result.text, result.text.endsWith("x = [[1]]\ny = [[apri:Meteo]]"))
    assertTrue(result.chips.isEmpty())
  }

  @Test
  fun noRegressionWithoutDoubleClose() {
    val raw = "```python\ngrid = [[0] * 3 for _ in range(3)]\n```"
    val (cleaned, _) = orchestrator(raw)
    assertEquals("oggi non si rompe", raw, cleaned)
    val result = repaired(raw)
    assertEquals(raw, result.text)
    assertFalse(result.repaired)
  }

  @Test
  fun cleanMatchesTheEngineChipParser() {
    listOf("a  \n\n\n\nb [[apri:Meteo]] c\t\n", "  [[apri:Meteo]]  ", "niente da togliere").forEach { text ->
      assertEquals(ChipParser.extract(text, outsideCode = false).first, AriaChips.chipParserClean(text))
    }
  }

  /**
   * Giro 1 di correzioni, rilievo 1 · Un apice inverso isolato in un paragrafo non sposta il codice dei paragrafi dopo: in Room
   * resta `x = a[[0]]` (prima diventava `x = a`), e il chip vero in fondo resta un chip.
   */
  @Test
  fun loneTickDoesNotShiftLaterCode() {
    val raw = "Il tasto ` sta in alto a sinistra.\n\nPoi scrivi `x = a[[0]]` e premi Invio.\n\n[[apri:Terminale]]"
    val result = repaired(raw)
    assertTrue(result.text, "`x = a[[0]]`" in result.text)
    assertEquals(listOf(AnswerChip("apri", "Terminale")), result.chips)
    assertFalse("[[apri:" in result.text)
  }

  /** Giro 1, rilievo 1 · Il contrario: un chip vero dopo l'apice isolato non finisce nel «codice» sbagliato. */
  @Test
  fun loneTickKeepsLaterChips() {
    val raw = "Il tasto ` sta in alto.\n\nApri il terminale. [[apri:Terminale]]\n\nPoi scrivi `x` e premi Invio."
    val result = repaired(raw)
    assertEquals(listOf(AnswerChip("apri", "Terminale")), result.chips)
    assertFalse(result.text, "[[apri:" in result.text)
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
