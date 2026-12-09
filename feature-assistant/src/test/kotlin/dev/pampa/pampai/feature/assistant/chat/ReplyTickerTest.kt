package dev.pampa.pampai.feature.assistant.chat

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b1 (§ 7.2, § 9.5.1–2) · Il tick per carattere, puro e col tempo finto: al piu' 12 al secondo, mai due a meno
 * di 84 ms, fermo entro mezzo secondo dall'ultimo pezzo, gli spazi non contano.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReplyTickerTest {

  /** Una risposta di [chars] caratteri a pezzi da 12 ogni 15 ms (il passo di Groq): i momenti dei tick e dell'ultimo pezzo. */
  private fun groqTicks(chars: Int = 4_000, immediate: Boolean = false): Pair<List<Long>, Long> {
    val ticks = mutableListOf<Long>()
    var lastPiece = 0L
    runTest {
      val texts = MutableStateFlow<String?>(null)
      val runner = backgroundScope.launch {
        runReplyTicks(texts, ReplyTicker(), immediate, clock = { testScheduler.currentTime }, allowed = { true }, play = { ticks += testScheduler.currentTime })
      }
      val answer = sampleAnswer(chars)
      var shown = ""
      for (piece in answer.chunked(12)) {
        shown += piece
        texts.value = shown
        lastPiece = testScheduler.currentTime
        delay(15)
      }
      delay(2_000)
      runner.cancel()
    }
    return ticks to lastPiece
  }

  @Test
  fun neverMoreThanTwelvePerSecond() {
    val (ticks, _) = groqTicks()
    // Circa 5 s di risposta: al piu' 12 al secondo, quindi una sessantina; il giro deve suonarne la gran parte.
    assertTrue("ci sono tick: ${ticks.size}", ticks.size >= 40)
    ticks.forEachIndexed { i, at ->
      val inWindow = ticks.drop(i).takeWhile { it < at + 1_000 }.size
      assertTrue("finestra da $at: $inWindow tick", inWindow <= 12)
    }
    ticks.zipWithNext().forEach { (a, b) -> assertTrue("$a → $b", b - a >= 84) }
  }

  @Test
  fun ticksStopWithin500msOfLastPiece() {
    val (ticks, lastPiece) = groqTicks()
    assertTrue("ultimo tick ${ticks.last()} dopo l'ultimo pezzo $lastPiece", ticks.last() <= lastPiece + 500)
  }

  @Test
  fun firstTickFollowsTheVisibleText() {
    val (ticks, _) = groqTicks(chars = 240)
    assertTrue("il primo carattere si vede dopo 250 ms", ticks.first() >= 250)
    val (immediate, _) = groqTicks(chars = 240, immediate = true)
    assertEquals("testo intero: il tick segue l'arrivo", 0L, immediate.first())
  }

  @Test
  fun spacesDoNotCount() {
    assertEquals(3, ReplyTicker.visibleChars("a b\n c  "))
    assertEquals(1, ReplyTicker.visibleChars("è"))
    assertEquals(1, ReplyTicker.visibleChars("è"))
    assertEquals(1, ReplyTicker.visibleChars("😀"))
    val ticker = ReplyTicker()
    ticker.onText("ciao", 0)
    ticker.onText("ciao   \n\n ", 10)
    assertEquals("solo i quattro caratteri della prima parola", 4, ticker.pending)
  }

  @Test
  fun resetForgetsDueTicks() {
    val ticker = ReplyTicker()
    ticker.onText("una risposta", 0)
    ticker.reset()
    assertEquals(null, ticker.nextWakeAt())
    assertTrue(!ticker.poll(1_000))
    ticker.onText("altra", 2_000)
    assertEquals("una risposta nuova conta da capo", 5, ticker.pending)
  }

  private fun sampleAnswer(chars: Int): String = buildString {
    var n = 0
    while (length < chars) append("Parola${n++} di prova, ")
  }.take(chars)
}
