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
   * marcatori interi solo fuori dal codice, e un `[[` rimasto aperto negli ultimi [OPEN_TAIL] caratteri, fuori dal codice
   * (non dopo un apice inverso aperto sulla stessa riga), taglia il testo li'. Su una risposta riuscita non cambia niente:
   * `ChipParser` dell'engine li ha gia' tolti.
   */
  fun withoutMarkers(text: String): String {
    if (!text.contains("[[")) return text
    val cleaned = MarkdownCode.mapProse(text) { it.replace(Marker, "") }
    val open = cleaned.lastIndexOf("[[")
    if (open < 0 || open < cleaned.length - OPEN_TAIL || cleaned.indexOf("]]", open + 2) >= 0) return cleaned
    val segments = MarkdownCode.segments(cleaned)
    val segment = segments.firstOrNull { open >= it.start && open < it.end } ?: return cleaned
    if (segment.kind != MarkdownCode.Kind.PROSE) return cleaned
    val lineStart = maxOf(segment.start, cleaned.lastIndexOf('\n', open - 1) + 1)
    if (cleaned.substring(lineStart, open).contains('`')) return cleaned
    return cleaned.substring(0, open)
  }

  /** Quanto indietro un `[[` aperto conta come un chip tagliato (come `AriaMarkdown.OpenChipWindow`). */
  const val OPEN_TAIL: Int = 80
}
