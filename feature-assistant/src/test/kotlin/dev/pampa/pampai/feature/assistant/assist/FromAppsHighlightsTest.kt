package dev.pampa.pampai.feature.assistant.assist

import dev.antigravity.fluidengine.search.FluidSearchSnippet
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F12.pampai.6a (giro 3) · [highlightsIn] sui testi difficili: spazi e a capo multipli (che il pezzo di `engine-search`
 * fa diventare uno spazio), emoji (due caratteri), una domanda lunga col pezzo tagliato, piu' parole trovate e una
 * evidenza a cavallo fra domanda e risposta.
 */
class FromAppsHighlightsTest {
  /** Gli intervalli di ogni [word] nel pezzo [piece]. */
  private fun snippet(piece: String, vararg words: String) =
    FluidSearchSnippet(piece, words.map { w -> piece.indexOf(w).also { check(it >= 0) { w } }.let { it until it + w.length } })

  @Test
  fun manySpacesAndNewlinesMapBack() {
    val texts = listOf("ciao   bella\n\n\tgente", "risposta  qui")
    // Nel pezzo dell'engine ogni gruppo di spazi e a capo e' uno spazio, anche fra domanda e risposta.
    val found = highlightsIn(texts, snippet("bella gente risposta qui", "gente", "risposta"))
    assertEquals(listOf(listOf(15..19), listOf(0..7)), found)
    assertEquals("gente", texts[0].substring(15, 20))
  }

  @Test
  fun emojiBeforeTheWordKeepPlaces() {
    val texts = listOf("Pranzo 🍝 con il notaio 👍")
    val found = highlightsIn(texts, snippet("…🍝 con il notaio 👍", "notaio"))
    assertEquals(listOf(listOf(17..22)), found)
    assertEquals("notaio", texts[0].substring(17, 23))
    // Anche l'emoji stessa (due caratteri) torna al suo posto.
    assertEquals(listOf(listOf(7..8)), highlightsIn(texts, snippet("Pranzo 🍝 con", "🍝")))
  }

  @Test
  fun longQuestionWithCutPieceMapsBack() {
    val question = "parola ".repeat(200) + "notaio finale"
    val answer = "Risposta lunga " + "testo ".repeat(100)
    val found = highlightsIn(listOf(question, answer), snippet("…parola parola notaio finale Risposta lunga…", "notaio", "Risposta"))
    assertEquals(listOf(listOf(1400..1405), listOf(0..7)), found)
    assertEquals("notaio", question.substring(1400, 1406))
  }

  @Test
  fun severalWordsOfOneQuery() {
    val texts = listOf("riordina la lista della spesa", "Fatto: lista della spesa in ordine")
    val found = highlightsIn(texts, snippet("riordina la lista della spesa Fatto: lista", "lista", "spesa"))
    assertEquals(listOf(listOf(12..16, 24..28), emptyList()), found)
  }

  /** Giro 5: la stessa parola nella domanda e nella risposta: ogni occorrenza torna nel suo testo. */
  @Test
  fun sameWordInQuestionAndAnswer() {
    val texts = listOf("riassumi la mail del notaio", "Il notaio ha risposto")
    val piece = "riassumi la mail del notaio Il notaio ha risposto"
    val ranges = Regex("notaio").findAll(piece).map { it.range }.toList()
    assertEquals(2, ranges.size)
    assertEquals(listOf(listOf(21..26), listOf(3..8)), highlightsIn(texts, FluidSearchSnippet(piece, ranges)))
  }

  @Test
  fun rangeAcrossQuestionAndAnswerIsDropped() {
    val found = highlightsIn(listOf("notaio", "risposta"), FluidSearchSnippet("notaio risposta", listOf(0..14)))
    assertEquals(listOf(emptyList<IntRange>(), emptyList()), found)
  }
}
