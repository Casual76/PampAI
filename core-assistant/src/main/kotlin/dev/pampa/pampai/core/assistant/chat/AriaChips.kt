package dev.pampa.pampai.core.assistant.chat

/**
 * F12.pampai.6b2 (giro 1, rilievo 3) + R38 (P-60) · Pulizia dei marcatori dei chip dal testo **grezzo** di risposte
 * fermate o fallite a meta' salvate in Room (`Answering.partial`). Sulle risposte finite `ChipParser` di R38 (P-60)
 * preserva gia' `[[…]]` dentro blocchi recintati e codice in linea senza bisogno di riparazione.
 *
 * Non e' il filtro dei chip accettati, che sta in `prompt/AriaChips` (stesso nome, altro pacchetto).
 */
object AriaChips {

  /** Il marcatore di un chip, come lo cerca `ChipParser`. */
  private val Marker = Regex("\\[\\[([^\\]]+)]]")

  /**
   * Il testo **senza marcatori dei chip fuori dal codice**, per quello che esce dall'app (il file di «Condividi»,
   * «Copia», «Copia come testo semplice»). Serve alle risposte fermate o fallite a meta': in Room hanno `Answering.partial`,
   * il testo **grezzo** del giro, coi marcatori interi (`[[apri:Meteo]]`) o tagliati in coda (`[[segue:Fa`). Si tolgono i
   * marcatori interi solo fuori dal codice, poi si applica lo stesso taglio della risposta in arrivo.
   */
  fun withoutMarkers(text: String): String {
    if (!text.contains("[[")) return text
    return withoutOpenMarker(MarkdownCode.mapProse(text) { it.replace(Marker, "") })
  }

  /**
   * Un seguito di 60 caratteri può occupare più di 80 unità UTF-16. Oltre la finestra si riconosce
   * solo il prefisso esplicito di un seguito sull'ultima riga, senza tagliare codice o paragrafi.
   * Durante l'arrivo può mancare anche la seconda parentesi iniziale.
   */
  fun withoutOpenMarker(text: String, streaming: Boolean = false): String {
    if (streaming && text.endsWith("[") && !text.endsWith("[[") && outsideCode(text, text.lastIndex)) {
      return withoutOpenMarker(text.dropLast(1))
    }
    val open = text.lastIndexOf("[[")
    if (open < 0 || text.indexOf("]]", open + 2) >= 0) return text
    if (open < text.length - OPEN_TAIL) {
      if (!text.startsWith("[[${FollowUpPolicy.FOLLOW_UP_ID}:", open)) return text
      if (text.indexOfAny(charArrayOf('\n', '\r', '`'), open + 2) >= 0) return text
    }
    return if (outsideCode(text, open)) text.substring(0, open) else text
  }

  private fun outsideCode(text: String, index: Int): Boolean {
    val segment = MarkdownCode.segments(text).firstOrNull { index >= it.start && index < it.end } ?: return false
    if (segment.kind != MarkdownCode.Kind.PROSE) return false
    // Anche un apice ancora senza compagno sulla stessa riga può aprire codice in linea.
    val lineStart = maxOf(segment.start, text.lastIndexOf('\n', index - 1) + 1)
    return !text.substring(lineStart, index).contains('`')
  }

  /** Quanto indietro un `[[` generico conta come un chip tagliato. */
  const val OPEN_TAIL: Int = 80
}
