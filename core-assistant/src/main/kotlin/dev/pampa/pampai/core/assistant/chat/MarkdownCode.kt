package dev.pampa.pampai.core.assistant.chat

/**
 * F12.pampai.6b2 (§ 3) · Dove sta il codice in un testo Markdown di Aria: i blocchi recintati (```` ``` ```` o `~~~`, anche
 * non chiusi fino alla fine) e gli spezzoni in linea (`` `…` ``). Lo usano la riparazione del testo salvato
 * ([AriaChips.repair]), il testo mostrato (il `[[` aperto in coda, il codice in linea protetto) e il testo semplice: i
 * marcatori dei chip `[[…]]` si toccano solo **fuori** dal codice, perche' `np.array([[1, 2]])` e' codice, non un chip.
 *
 * Le regole sono quelle di CommonMark che servono qui: un recinto e' una riga che comincia (dopo al piu' tre spazi) con tre
 * o piu' apici inversi o tilde, e si chiude con una riga dello stesso carattere, lunga almeno uguale, e nient'altro; uno
 * spezzone in linea comincia con una fila di N apici inversi e finisce alla prossima fila di esattamente N (senza, e' testo).
 */
object MarkdownCode {

  /** Un pezzo del testo: [text] e' esattamente la sua parte del testo originale. */
  data class Segment(val text: String, val kind: Kind, val start: Int) {
    val end: Int get() = start + text.length
  }

  enum class Kind {
    /** Testo normale: paragrafi, titoli, elenchi. */
    PROSE,

    /** Uno spezzone in linea, apici compresi. */
    INLINE_CODE,

    /** Un blocco recintato, righe del recinto comprese (anche aperto fino alla fine). */
    FENCE,
  }

  private val FenceOpen = Regex("^ {0,3}(`{3,}|~{3,})")

  /** Il testo in pezzi, nell'ordine: la loro concatenazione e' il testo di partenza. */
  fun segments(text: String): List<Segment> {
    val out = ArrayList<Segment>()
    val prose = StringBuilder()
    var proseStart = 0
    var fence: StringBuilder? = null
    var fenceStart = 0
    var fenceMark = ""
    var index = 0
    fun flushProse() {
      if (prose.isNotEmpty()) out += inline(prose.toString(), proseStart)
      prose.setLength(0)
    }
    while (index < text.length) {
      val newline = text.indexOf('\n', index)
      val lineEnd = if (newline < 0) text.length else newline + 1
      val line = text.substring(index, lineEnd)
      val bare = line.trimEnd('\n', '\r')
      val open = fence
      if (open == null) {
        val match = FenceOpen.find(bare)
        // Un recinto di apici inversi non puo' avere apici inversi nella sua informazione (CommonMark).
        if (match != null && !(match.groupValues[1][0] == '`' && bare.substring(match.range.last + 1).contains('`'))) {
          flushProse()
          fence = StringBuilder(line)
          fenceStart = index
          fenceMark = match.groupValues[1]
        } else {
          if (prose.isEmpty()) proseStart = index
          prose.append(line)
        }
      } else {
        open.append(line)
        val closing = bare.trim()
        if (closing.length >= fenceMark.length && closing.all { it == fenceMark[0] } && bare.length - bare.trimStart().length <= 3) {
          out += Segment(open.toString(), Kind.FENCE, fenceStart)
          fence = null
        }
      }
      index = lineEnd
    }
    fence?.let { out += Segment(it.toString(), Kind.FENCE, fenceStart) }
    flushProse()
    return out
  }

  /** Il testo normale diviso in testo e spezzoni in linea. */
  private fun inline(text: String, offset: Int): List<Segment> {
    val out = ArrayList<Segment>()
    var cursor = 0
    var i = 0
    while (i < text.length) {
      if (text[i] != '`') {
        i++
        continue
      }
      var run = i
      while (run < text.length && text[run] == '`') run++
      val ticks = run - i
      val close = closingRun(text, run, ticks)
      if (close < 0) {
        i = run
        continue
      }
      if (i > cursor) out += Segment(text.substring(cursor, i), Kind.PROSE, offset + cursor)
      out += Segment(text.substring(i, close + ticks), Kind.INLINE_CODE, offset + i)
      cursor = close + ticks
      i = cursor
    }
    if (cursor < text.length) out += Segment(text.substring(cursor), Kind.PROSE, offset + cursor)
    return out
  }

  /** L'inizio della prossima fila di esattamente [ticks] apici inversi da [from], o -1. */
  private fun closingRun(text: String, from: Int, ticks: Int): Int {
    var i = from
    while (i < text.length) {
      if (text[i] == '`') {
        var run = i
        while (run < text.length && text[run] == '`') run++
        if (run - i == ticks) return i
        i = run
      } else {
        i++
      }
    }
    return -1
  }

  /** Vero se la posizione [index] cade fuori dal codice (in un pezzo [Kind.PROSE]). */
  fun isProse(segments: List<Segment>, index: Int): Boolean =
    segments.firstOrNull { index >= it.start && index < it.end }?.kind?.let { it == Kind.PROSE } ?: true

  /** Applica [transform] ai soli pezzi di testo normale; il codice resta com'e'. */
  fun mapProse(text: String, transform: (String) -> String): String =
    segments(text).joinToString("") { if (it.kind == Kind.PROSE) transform(it.text) else it.text }
}
