package dev.pampa.pampai.core.assistant.voice

import java.util.Locale

/**
 * F12.pampai.8a · Il testo dal vivo **così com'è** (P-80, P5 del contratto «Tastiera su misura» v1.1): quando si toccano
 * le parole della dettatura, o quando la dettatura del campo finisce, il testo entra nella bozza senza la punteggiatura
 * di Aria. Pura, senza Android: la usano il pop-up e le prove.
 *
 * - [append] toglie gli spazi in testa e in coda al testo nuovo; se resta vuoto, la bozza non cambia;
 * - **mai** aggiunge punteggiatura: niente punti, virgole o punti di domanda inventati (quella che c'è nel testo resta);
 * - fra la bozza e il testo nuovo mette **uno** spazio, se la bozza non finisce già con uno spazio o un a-capo;
 * - mette la **maiuscola** sulla prima lettera del testo nuovo quando la bozza è vuota o finisce (tolti gli spazi) con
 *   `.`, `!`, `?` o un a-capo; in mezzo a una frase lo lascia com'è.
 */
object LiveDictationFormatter {

  /** La bozza [draft] col testo dettato [raw] in coda, secondo le regole di P5. */
  fun append(draft: String, raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return draft
    // Una bozza di soli spazi vale vuota: il testo dettato non entra preceduto da spazi morti.
    if (draft.isBlank()) return capitalizeFirstLetter(text)
    val sentenceStart = startsSentence(draft)
    val shown = if (sentenceStart) capitalizeFirstLetter(text) else text
    val separator = if (draft.last() == ' ' || draft.last() == '\n' || draft.last() == '\t') "" else " "
    return draft + separator + shown
  }

  /** La bozza è vuota o la frase di prima è finita: il testo nuovo comincia una frase. */
  internal fun startsSentence(draft: String): Boolean {
    if (draft.isBlank()) return true
    val tail = draft.trimEnd { it == ' ' || it == '\t' }
    if (tail.isEmpty()) return true
    return tail.last() in SentenceEnds
  }

  /** La prima lettera (non la prima cifra o il primo simbolo) diventa maiuscola; il resto resta com'è. */
  internal fun capitalizeFirstLetter(text: String): String {
    val index = text.indexOfFirst { it.isLetter() }
    if (index < 0) return text
    val letter = text[index]
    val upper = letter.titlecase(Locale.ITALIAN)
    return if (upper == letter.toString()) text else text.substring(0, index) + upper + text.substring(index + 1)
  }

  private val SentenceEnds = setOf('.', '!', '?', '\n')
}
