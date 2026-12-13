package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip

/**
 * F12.pampai.6b2 (§ 3.2) · **Ripiego di P-60.** L'orchestratore toglie i marcatori dei chip `[[…]]` dalla risposta
 * (`ChipParser.extract`, `engine-ai/…/AiOrchestrator.kt:2219`) anche dentro il codice, e mette a posto gli spazi anche li':
 * `np.array([[1, 2]])` diventa `np.array()`, `grid[[0]]` diventa `grid`, e le due righe vuote fra due funzioni Python
 * diventano una. Il testo come l'ha scritto il modello pero' c'e' (l'ultimo `Message.Assistant` dello scambio): da li' si
 * ricostruisce il testo giusto. Si toglie quando arriva una R con P-60 (§ 3.5).
 *
 * Non e' il filtro dei chip accettati, che sta in `prompt/AriaChips` (stesso nome, altro pacchetto): qui si ripara il testo.
 */
object AriaChips {

  /** Il marcatore di un chip, come lo cerca `ChipParser`. */
  private val Marker = Regex("\\[\\[([^\\]]+)]]")

  /** La risposta riparata: il testo da salvare e i chip che restano. */
  data class Repaired(val text: String, val chips: List<AnswerChip>, val repaired: Boolean)

  /**
   * Il testo da salvare a partire da [raw] (la risposta com'e' stata scritta) e da [cleaned] (`AskResult.answer`, gia'
   * ripulita dall'orchestratore):
   * - dal testo grezzo si tolgono i marcatori **solo fuori** dai blocchi recintati (anche non chiusi) e dagli spezzoni in
   *   linea, e gli spazi si mettono a posto come `ChipParser` **solo fuori dai blocchi**;
   * - **la rete di sicurezza:** il testo riparato, ripulito come fa `ChipParser` (tutti i marcatori via, gli spazi a posto),
   *   deve dare esattamente [cleaned]. Se no (un testo grezzo che non e' quello della risposta: un turno di ricerca, un
   *   recinto strano) si tiene [cleaned] com'e', coi suoi [chips]. Cosi' la riparazione cambia solo il contenuto del codice;
   * - un chip il cui marcatore compare **solo** dentro il codice si toglie: e' codice, non un invito.
   */
  fun repair(cleaned: String, raw: String?, chips: List<AnswerChip>): Repaired {
    if (raw == null || raw.isBlank()) return Repaired(cleaned, chips, repaired = false)
    val segments = MarkdownCode.segments(raw)
    val proseChips = LinkedHashSet<AnswerChip>()
    val text = segments.joinToString("") { segment ->
      if (segment.kind != MarkdownCode.Kind.PROSE) return@joinToString segment.text
      Marker.findAll(segment.text).forEach { match -> chipOf(match.groupValues[1])?.let { proseChips += it } }
      // Gli spazi come ChipParser, ma solo nel testo: il blocco tiene le sue righe vuote e i suoi spazi in fondo.
      spaces(segment.text.replace(Marker, ""))
    }.let { joined -> spacesAroundFences(joined).trim() }
    if (chipParserClean(text) != cleaned) return Repaired(cleaned, chips, repaired = false)
    return Repaired(text, chips.filter { it in proseChips }, repaired = text != cleaned || chips.any { it !in proseChips })
  }

  /**
   * Giro 1 di correzioni (rilievo 3 della verifica della logica) · Il testo **senza marcatori dei chip fuori dal codice**,
   * per quello che esce dall'app (il file di «Condividi», «Copia come testo semplice»). Serve alle risposte fermate o fallite
   * a meta': in Room hanno `Answering.partial`, il testo **grezzo** del giro, coi marcatori interi (`[[apri:Meteo]]`) o
   * tagliati in coda (`[[segue:Fa`). Si tolgono i marcatori interi solo fuori dal codice, e un `[[` rimasto aperto negli
   * ultimi [OPEN_TAIL] caratteri, fuori dal codice (non dopo un apice inverso aperto sulla stessa riga), taglia il testo li'.
   * Su una risposta riuscita non cambia niente: la riparazione li ha gia' tolti.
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

  /** Come `ChipParser.extract(…).first`: i marcatori via dappertutto, gli spazi in fondo alle righe via, al piu' due a capo. */
  fun chipParserClean(text: String): String =
    Marker.replace(text, "").replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()

  /** Gli spazi del testo normale come `ChipParser`: via gli spazi in fondo alle righe, tre o piu' a capo diventano due. */
  private fun spaces(text: String): String = text.replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n")

  /**
   * I pezzi di testo normale ripuliti uno per uno possono lasciare, attaccati a un recinto, piu' di due a capo di fila (un
   * paragrafo che finisce con «\n\n» e un altro pezzo che ne comincia uno dopo un blocco): fuori dai blocchi, al piu' due.
   */
  private fun spacesAroundFences(text: String): String =
    MarkdownCode.mapProse(text) { it.replace(Regex("\\n{3,}"), "\n\n") }

  private fun chipOf(body: String): AnswerChip? {
    val trimmed = body.trim()
    val id = trimmed.substringBefore(':').trim().lowercase()
    if (id.isEmpty()) return null
    val value = if (':' in trimmed) trimmed.substringAfter(':').trim().takeIf { it.isNotEmpty() } else null
    return AnswerChip(id, value)
  }
}
