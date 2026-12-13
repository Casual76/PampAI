package dev.pampa.pampai.core.assistant.chat

import dev.pampa.pampai.core.assistant.voice.PlainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b2, giro 1 di correzioni (rilievi 1 e 4, nota 5 della verifica della logica) · Dove sta il codice in un testo di
 * Aria, coi casi limite: l'apice inverso isolato che non sposta le coppie dei paragrafi dopo, i recinti a tilde, i recinti
 * rientrati (come li vede l'engine), il codice rientrato senza recinto, un `[[` nel testo o nell'indirizzo di un link, i
 * blocchi che chiudono uno spezzone, l'apice preceduto da `\`. Il confronto col parser dell'engine sugli stessi testi sta in
 * `AriaMarkdownTest.codeMatchesTheEngineParser` (`core-assistant` non vede `engine-ui`).
 */
class MarkdownCodeTest {

  private fun code(text: String): List<String> =
    MarkdownCode.segments(text).filter { it.kind == MarkdownCode.Kind.INLINE_CODE }.map { it.text }

  private fun fences(text: String): List<String> =
    MarkdownCode.segments(text).filter { it.kind == MarkdownCode.Kind.FENCE }.map { it.text }

  private fun assertWhole(text: String) {
    val segments = MarkdownCode.segments(text)
    assertEquals("i pezzi rifanno il testo", text, segments.joinToString("") { it.text })
    segments.forEach { assertEquals(it.text, text.substring(it.start, it.end)) }
  }

  /** Lo scenario del rilievo 1: l'apice del primo paragrafo resta testo, e `x = a[[0]]` e' codice. */
  @Test
  fun loneTickStaysInItsParagraph() {
    val text = "Il tasto ` sta in alto a sinistra.\n\nPoi scrivi `x = a[[0]]` e premi Invio.\n\n[[apri:Terminale]]"
    assertWhole(text)
    assertEquals(listOf("`x = a[[0]]`"), code(text))
    val prose = MarkdownCode.segments(text).filter { it.kind == MarkdownCode.Kind.PROSE }.map { it.text }
    assertTrue("l'apice isolato e' testo del suo paragrafo: $prose", prose.first().startsWith("Il tasto ` sta in alto"))
  }

  /** Uno spezzone non attraversa un titolo, una voce d'elenco, una citazione o una riga orizzontale. */
  @Test
  fun spanStopsAtBlockStarts() {
    listOf(
      "# Il tasto `\nUsa `a[[1]]` qui.",
      "- il tasto `\n- usa `a[[1]]` qui",
      "1. il tasto `\n2. usa `a[[1]]` qui",
      "> il tasto `\nusa `a[[1]]` qui",
      "il tasto `\n> usa `a[[1]]` qui",
      "> il tasto `\n>\n> usa `a[[1]]` qui",
      "il tasto `\n---\nusa `a[[1]]` qui",
    ).forEach { text ->
      assertWhole(text)
      assertEquals(text, listOf("`a[[1]]`"), code(text))
    }
    // Dentro lo stesso paragrafo (anche su due righe) lo spezzone c'e'.
    assertEquals(listOf("`a\nb`"), code("uno `a\nb` due"))
    assertEquals(listOf("`a\n> b`"), code("> uno `a\n> b` due"))
  }

  /** Un apice preceduto da `\` e' testo, come nell'engine: non apre uno spezzone. */
  @Test
  fun escapedTickIsText() {
    val text = "Un apice \\` e poi `c[[1]]` e \\\\`d[[2]]`."
    assertWhole(text)
    assertEquals(listOf("`c[[1]]`", "`d[[2]]`"), code(text))
  }

  /** I recinti a tilde sono blocchi come quelli ad apici; un `~~~` piu' corto non chiude, uno di apici neppure. */
  @Test
  fun tildeFenceIsCode() {
    val text = "Prima:\n\n~~~~python\nx = a[[0]]\n~~~\n```\ny = [[1]]\n~~~~\n\nDopo `z`."
    assertWhole(text)
    assertEquals(listOf("~~~~python\nx = a[[0]]\n~~~\n```\ny = [[1]]\n~~~~\n"), fences(text))
    assertEquals(listOf("`z`"), code(text))
    val repaired = AriaChips.repair(AriaChips.chipParserClean(text), text, emptyList())
    assertTrue(repaired.text, "x = a[[0]]" in repaired.text && "y = [[1]]" in repaired.text)
  }

  /**
   * Nota 5 · Un recinto rientrato (dentro un elenco, anche di 4 spazi o piu') e' un blocco, come lo mostra l'engine; la
   * chiusura puo' essere rientrata anche lei. Prima valeva solo fino a tre spazi: a tilde il blocco perdeva i `[[…]]`, e
   * «Leggi» lo leggeva riga per riga.
   */
  @Test
  fun indentedFencesAreCode() {
    val ticks = "- uno\n    ```\n    m[[1]]\n    ```\n- due `z`"
    val tildes = "- uno\n      ~~~\n      m[[1]]\n      ~~~\n- due"
    assertWhole(ticks)
    assertEquals(listOf("    ```\n    m[[1]]\n    ```\n"), fences(ticks))
    assertEquals(listOf("`z`"), code(ticks))
    assertEquals(listOf("      ~~~\n      m[[1]]\n      ~~~\n"), fences(tildes))
    val repaired = AriaChips.repair(AriaChips.chipParserClean(tildes), tildes, emptyList())
    assertTrue(repaired.text, "m[[1]]" in repaired.text)
    assertEquals("«Leggi» salta il blocco rientrato", 1, PlainText.reading(ticks).codeBlocks)
    // Apici nell'informazione del recinto: per l'engine e' un recinto, e qui pure.
    assertEquals(1, fences("```js`x`\nm[[1]]\n```\n").size)
  }

  /** Il codice rientrato di 4 spazi senza recinto non lo vede nessuno dei due (ne' l'engine): e' testo, come prima. */
  @Test
  fun indentedCodeWithoutFenceIsProse() {
    val text = "Esempio:\n\n    x = a[[0]]\n    y = 1\n\nFine."
    assertWhole(text)
    assertTrue(fences(text).isEmpty())
    assertTrue(code(text).isEmpty())
  }

  /** Un `[[` nel testo o nell'indirizzo di un link e' testo normale (lo toglie anche l'orchestratore); il codice resta. */
  @Test
  fun doubleBracketInLinkIsProse() {
    val text = "Vedi [la guida [[1]]](https://example.com/a[[2]]) e `c[[3]]`, poi [`d[[4]]`](https://example.com)."
    assertWhole(text)
    assertEquals(listOf("`c[[3]]`", "`d[[4]]`"), code(text))
    val repaired = AriaChips.repair(AriaChips.chipParserClean(text), text, emptyList())
    assertTrue(repaired.text, "`c[[3]]`" in repaired.text && "`d[[4]]`" in repaired.text)
    assertTrue("fuori dal codice i marcatori se ne vanno, come nell'orchestratore", "[[1]]" !in repaired.text && "[[2]]" !in repaired.text)
  }
}
