package dev.pampa.pampai.core.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F12.pampai.8a · P5 del contratto «Tastiera su misura» v1.1: il testo dal vivo entra nella bozza così com'è. Spazio e
 * maiuscola iniziale, mai la punteggiatura di Aria.
 */
class LiveDictationFormatterTest {

  @Test fun emptyDraftCapitalizesWithoutPunctuation() {
    assertEquals("Ciao come stai", LiveDictationFormatter.append("", "ciao come stai"))
    assertEquals("Ciao come stai", LiveDictationFormatter.append("   ", "  ciao come stai  "))
    assertEquals("È tardi", LiveDictationFormatter.append("", "è tardi"))
  }

  @Test fun midSentenceKeepsCaseAndAddsOneSpace() {
    assertEquals("Domani vado al mare", LiveDictationFormatter.append("Domani vado", "al mare"))
    assertEquals("Domani vado al mare", LiveDictationFormatter.append("Domani vado ", "al mare"))
    // La scrittura del riconoscitore resta com'è: niente minuscole forzate.
    assertEquals("Scrivi a Marco", LiveDictationFormatter.append("Scrivi a", "Marco"))
  }

  @Test fun capitalAfterSentenceEndOrNewline() {
    assertEquals("Fatto. Adesso parto", LiveDictationFormatter.append("Fatto.", "adesso parto"))
    assertEquals("Davvero? Sì", LiveDictationFormatter.append("Davvero? ", "sì"))
    assertEquals("Davvero?  Sì", LiveDictationFormatter.append("Davvero?  ", "sì"))
    assertEquals("Evviva! Bene", LiveDictationFormatter.append("Evviva!", "bene"))
    assertEquals("Lista\nLatte", LiveDictationFormatter.append("Lista\n", "latte"))
  }

  @Test fun neverAddsPunctuation() {
    val out = LiveDictationFormatter.append("Allora", "ci vediamo domani")
    assertEquals("Allora ci vediamo domani", out)
    listOf('.', ',', '!', '?', ';', ':').forEach { mark -> assertEquals(false, out.endsWith(mark)) }
    // Quella che c'è nel testo detto resta, senza aggiunte.
    assertEquals("Ok, va bene", LiveDictationFormatter.append("", "ok, va bene"))
  }

  @Test fun blankRawLeavesDraftUntouched() {
    assertEquals("Bozza ", LiveDictationFormatter.append("Bozza ", ""))
    assertEquals("Bozza", LiveDictationFormatter.append("Bozza", "   \n "))
    assertEquals("", LiveDictationFormatter.append("", " "))
  }

  @Test fun firstLetterNotFirstCharIsCapitalized() {
    assertEquals("3 Mele", LiveDictationFormatter.append("", "3 mele"))
    assertEquals("«Ciao»", LiveDictationFormatter.append("", "«ciao»"))
  }
}
