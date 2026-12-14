package dev.pampa.pampai.core.assistant.chat

/**
 * F12.pampai.6b2 (§ 3) · Dove sta il codice in un testo Markdown di Aria: i blocchi recintati (```` ``` ```` o `~~~`, anche
 * non chiusi fino alla fine) e gli spezzoni in linea (`` `…` ``). Lo usano la pulizia delle risposte interrotte
 * ([AriaChips.withoutMarkers]), il taglio di un `[[` aperto in coda durante lo streaming (`AriaMarkdown.cutOpenChip`),
 * la pulizia dei marcatori `[[segue:…]]` (`stripFollowUpMarkers`) e il testo semplice (`PlainText`): i marcatori dei chip
 * `[[…]]` si toccano solo **fuori** dal codice, perche' `np.array([[1, 2]])` e' codice, non un chip.
 *
 * Le regole sono quelle del parser dell'engine (`FluidMarkdownParser`), che e' quello che disegna la bolla:
 * - un recinto e' una riga che comincia, con **qualunque** rientro, con tre o piu' apici inversi o tilde (con gli apici
 *   inversi, senza altri apici sulla stessa riga come da R38; con la tilde puo' averne), e si chiude con una riga dello
 *   stesso carattere, lunga almeno uguale, e nient'altro, con qualunque rientro;
 * - uno spezzone in linea comincia con una fila di N apici inversi e finisce alla prossima fila di esattamente N **dello
 *   stesso paragrafo** (senza, e' testo): come in CommonMark e nell'engine, che legge il testo in linea un blocco alla volta,
 *   uno spezzone non attraversa una riga vuota, un titolo, una voce d'elenco, una citazione o una riga orizzontale. Un
 *   apice inverso preceduto da `\` e' testo.
 *
 * F12.pampai.6b2, giro 1 di correzioni (rilievo 1 della verifica della logica): prima la chiusura si cercava su tutto il
 * testo fra due recinti, e un apice inverso isolato in un paragrafo si accoppiava con l'apertura del primo spezzone vero dei
 * paragrafi dopo, sfasando tutte le coppie. Nota 5: prima un recinto valeva solo fino a tre spazi di rientro e senza apici
 * nell'informazione, mentre l'engine mostra come blocco anche quelli.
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

  private val FenceOpen = Regex("^\\s*(`{3,}|~{3,})")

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
        val mark = match?.groupValues?.get(1)
        val opens = mark != null && !(mark[0] == '`' && bare.indexOf('`', match.range.last + 1) >= 0)
        if (opens) {
          flushProse()
          fence = StringBuilder(line)
          fenceStart = index
          fenceMark = mark!!
        } else {
          if (prose.isEmpty()) proseStart = index
          prose.append(line)
        }
      } else {
        open.append(line)
        val closing = bare.trim()
        if (closing.length >= fenceMark.length && closing.all { it == fenceMark[0] }) {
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

  /**
   * Il testo normale diviso in testo e spezzoni in linea. La chiusura di uno spezzone si cerca solo fino alla fine del suo
   * blocco ([blockEnds]): un apice inverso senza compagno nel suo paragrafo resta testo, e non sposta le coppie dopo.
   */
  private fun inline(text: String, offset: Int): List<Segment> {
    val out = ArrayList<Segment>()
    val ends = blockEnds(text)
    var block = 0
    var cursor = 0
    var i = 0
    while (i < text.length) {
      val c = text[i]
      if (c == '\\' && i + 1 < text.length && text[i + 1] in Escapable) {
        i += 2
        continue
      }
      if (c != '`') {
        i++
        continue
      }
      var run = i
      while (run < text.length && text[run] == '`') run++
      val ticks = run - i
      while (ends[block] <= i) block++
      val close = closingRun(text, run, ticks, ends[block])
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

  /** L'inizio della prossima fila di esattamente [ticks] apici inversi fra [from] e [limit], o -1. */
  private fun closingRun(text: String, from: Int, ticks: Int, limit: Int): Int {
    var i = from
    while (i < limit) {
      if (text[i] == '`') {
        var run = i
        while (run < limit && text[run] == '`') run++
        if (run - i == ticks) return i
        i = run
      } else {
        i++
      }
    }
    return -1
  }

  /**
   * Dove finiscono i blocchi del testo normale (in ordine, l'ultimo e' la fine del testo): il testo in linea si legge un
   * blocco alla volta, come fa l'engine. Un blocco finisce prima di una riga vuota e dopo, prima di una riga che apre un
   * blocco suo (titolo, voce d'elenco, riga orizzontale), dove comincia o finisce una citazione, e dopo un titolo o una riga
   * orizzontale, che stanno su una riga sola; dentro una citazione le stesse regole, senza il `>`. Le tabelle no: una riga
   * di tabella con un apice solo e' un caso che non vale una regola.
   */
  private fun blockEnds(text: String): IntArray {
    val ends = ArrayList<Int>()
    var start = 0
    var previous: String? = null
    while (start < text.length) {
      val newline = text.indexOf('\n', start)
      val end = if (newline < 0) text.length else newline + 1
      val line = text.substring(start, end).trimEnd('\n', '\r')
      val before = previous
      if (before != null && (quoted(line) != quoted(before) || inner(line).isBlank() || inner(before).isBlank() ||
          opensBlock(inner(line)) || standsAlone(inner(before)))
      ) {
        ends += start
      }
      previous = line
      start = end
    }
    ends += text.length
    return ends.toIntArray()
  }

  private fun quoted(line: String): Boolean = line.trimStart().startsWith(">")

  /** La riga senza il segno della citazione: dentro una citazione i blocchi si cercano come fuori. */
  private fun inner(line: String): String = if (quoted(line)) line.trimStart().removePrefix(">") else line

  /** Un titolo o una riga orizzontale: un blocco di una riga. */
  private fun standsAlone(line: String): Boolean {
    val trimmed = line.trim()
    return HeadingLine.matches(trimmed) || isRule(trimmed)
  }

  /** La riga comincia un blocco nuovo anche in mezzo a un paragrafo (`FluidMarkdownParser.blocks`). */
  private fun opensBlock(line: String): Boolean = standsAlone(line) || ListLine.matches(line.trimStart())

  private fun isRule(trimmed: String): Boolean = trimmed.length >= 3 && Rules.any { it.matches(trimmed) }

  private val HeadingLine = Regex("#{1,6}\\s+.*")
  private val ListLine = Regex("(?:[-*+•]|\\d{1,4}[.)])\\s+.*")
  private val Rules = listOf(Regex("(?:-\\s*){3,}"), Regex("(?:\\*\\s*){3,}"), Regex("(?:_\\s*){3,}"))

  /** I caratteri che `\\` rende testo, come nell'engine (`FluidMarkdownParser.Escapable`). */
  private const val Escapable = "\\`*_{}[]()#+-.!|~>"

  /** Vero se la posizione [index] cade fuori dal codice (in un pezzo [Kind.PROSE]). */
  fun isProse(segments: List<Segment>, index: Int): Boolean =
    segments.firstOrNull { index >= it.start && index < it.end }?.kind?.let { it == Kind.PROSE } ?: true

  /** Applica [transform] ai soli pezzi di testo normale; il codice resta com'e'. */
  fun mapProse(text: String, transform: (String) -> String): String =
    segments(text).joinToString("") { if (it.kind == Kind.PROSE) transform(it.text) else it.text }
}
