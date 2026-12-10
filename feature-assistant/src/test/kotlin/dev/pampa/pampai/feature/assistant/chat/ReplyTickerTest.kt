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
      // Il giro guarda gia' quando arriva il primo pezzo (il suo primo valore, il testo di adesso, e' vuoto).
      testScheduler.runCurrent()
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

  /**
   * Giro 1 (Sonnet M1) · Il tetto **e il pavimento**: con una risposta al passo di Groq i tick vanno al ritmo pieno, uno ogni
   * 84 ms. Se il distacco minimo salisse (100 o 120 ms) i tick in 5 s scenderebbero sotto i 55 e la media sopra i 90 ms.
   */
  @Test
  fun groqPaceTicksAtFullRate() {
    val (ticks, lastPiece) = groqTicks()
    val during = ticks.filter { it in 250L..lastPiece }
    val seconds = (lastPiece - 250L) / 1_000.0
    assertTrue("almeno 11 al secondo: ${during.size} in $seconds s", during.size >= (seconds * 11).toInt())
    val gaps = during.zipWithNext { a, b -> b - a }
    assertTrue("media ${gaps.average()} ms", gaps.average() <= 90.0)
    assertEquals("il passo piu' corto e' 84 ms", 84L, gaps.min())
  }

  /** Giro 1 (Sonnet 7) · Il testo che c'e' gia' quando il giro comincia (la chat ricomposta a meta' risposta) non suona. */
  @Test
  fun textAlreadyShownDoesNotTick() {
    val ticks = mutableListOf<Long>()
    runTest {
      val texts = MutableStateFlow<String?>(sampleAnswer(600))
      val runner = backgroundScope.launch {
        runReplyTicks(texts, ReplyTicker(), immediate = false, clock = { testScheduler.currentTime }, allowed = { true }, play = { ticks += testScheduler.currentTime })
      }
      delay(1_000)
      assertTrue("niente raffica a vuoto: $ticks", ticks.isEmpty())
      texts.value = texts.value + " e poi"
      delay(1_000)
      runner.cancel()
    }
    assertTrue("solo i caratteri arrivati dopo («e poi»): $ticks", ticks.size in 1..4)
    assertTrue("dopo il ritardo dell'arrivo: $ticks", ticks.first() >= 1_250)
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
