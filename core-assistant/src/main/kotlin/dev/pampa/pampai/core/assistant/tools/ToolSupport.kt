package dev.pampa.pampai.core.assistant.tools

import dev.antigravity.fluidengine.ai.tools.ToolOutcome

import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.DelegatingAiTool
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.debug.ProvaReadReceipt
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/**
 * Le date come le scrive il modello e come le legge l'utente. Il modello riceve sempre `yyyy-MM-dd`
 * piu' il giorno della settimana fra parentesi: la seconda parte e' quella che gli evita di dire
 * "venerdi'" di un sabato. Portato da ClasseViva Expressive, con le ore in piu'.
 */
object Dates {
  private val italian: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
  private val italianShort: DateTimeFormatter = DateTimeFormatter.ofPattern("d/M/yyyy")
  private val time: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

  private val weekdays: Map<String, DayOfWeek> = mapOf(
    "lunedi" to DayOfWeek.MONDAY, "martedi" to DayOfWeek.TUESDAY, "mercoledi" to DayOfWeek.WEDNESDAY,
    "giovedi" to DayOfWeek.THURSDAY, "venerdi" to DayOfWeek.FRIDAY, "sabato" to DayOfWeek.SATURDAY, "domenica" to DayOfWeek.SUNDAY,
  )

  /**
   * Una data scritta dal modello: ISO, italiana, o una parola ("oggi", "domani", "ieri", "lunedi'",
   * "lunedi' prossimo"). Un giorno della settimana e' la prossima occorrenza, oggi compreso.
   */
  fun parse(raw: String?, today: LocalDate): LocalDate? {
    val text = Text.normalize(raw ?: return null)
    if (text.isEmpty()) return null
    when (text) {
      "oggi" -> return today
      "domani" -> return today.plusDays(1)
      "dopodomani", "dopo domani" -> return today.plusDays(2)
      "ieri" -> return today.minusDays(1)
      "l altro ieri", "l'altro ieri", "altro ieri" -> return today.minusDays(2)
    }
    runCatching { return LocalDate.parse(text.take(10)) }
    runCatching { return LocalDate.parse(text, italian) }
    runCatching { return LocalDate.parse(text, italianShort) }
    explicitDate(text, today)?.let { return it.first }
    // Qui si cerca solo un giorno: "23.12" e "il 23" non possono essere ore.
    val plain = text.replace("'", " ").replace(Regex(" +"), " ").trim()
    dottedDate.findAll(plain).firstNotNullOfOrNull { m -> upcoming(m.groupValues[2].toInt(), m.groupValues[1].toInt(), today) }?.let { return it }
    monthDayIn(plain, today)?.let { return it.date }
    // "venerdi' 8": vale solo se il giorno 8 e' davvero un venerdi'.
    weekdayNumber.find(plain)?.let { m ->
      return upcomingMonthDay(m.groupValues[1].toInt(), today)?.takeIf { it.dayOfWeek == weekdayWord.find(m.value)?.let { w -> weekday(w.groupValues[2]) } }
    }
    // "lunedi'" con l'apostrofo al posto dell'accento e' la grafia piu' comune del modello.
    val words = text.split(" ").map { it.trim('\'', '.') }
    val day = words.firstNotNullOfOrNull { weekdays[it] } ?: return null
    val next = words.any { it.startsWith("prossim") }
    val previous = words.any { it.startsWith("scors") || it.startsWith("passat") }
    return when {
      previous -> today.with(TemporalAdjusters.previous(day))
      next && today.dayOfWeek == day -> today.plusWeeks(1)
      else -> today.with(TemporalAdjusters.nextOrSame(day))
    }
  }

  /**
   * Un giorno e un'ora letti da una frase. [time] e' `null` solo se la frase **non** parla di ore: un'ora scritta ma non
   * capita non diventa mai un'altra ora, fa fallire tutta la lettura. [tonight] = «stanotte», che puo' essere gia' domani.
   */
  data class Moment(val date: LocalDate?, val time: LocalTime?, val tonight: Boolean = false)

  private const val MONTHS = "gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre|gen|feb|mar|apr|mag|giu|lug|ago|sett|set|ott|nov|dic"
  private const val DAYS = "lunedi|martedi|mercoledi|giovedi|venerdi|sabato|domenica|lun|mar|mer|gio|ven|sab|dom"
  private val months = listOf("gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic")

  private val isoDate = Regex("(?<![\\d./:-])(\\d{4})([-/.])(\\d{1,2})\\2(\\d{1,2})(?!\\d)(?:t(?=\\d))?")
  private val fullDate = Regex("(?<![\\d./:-])(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4}|\\d{2})(?![\\d:])")
  private val spokenDate = Regex("(?<![\\d.:])(\\d{1,2}|primo)\\s+(?:di\\s+)?($MONTHS)(?![a-z])(?:\\s+(?:del\\s+)?(\\d{4})(?![\\d:.]))?")
  private val slashDate = Regex("(?<![\\d./:-])(\\d{1,2})/(\\d{1,2})(?![\\d./:-])")
  private val dottedDate = Regex("(?<![\\d./:-])(\\d{1,2})\\.(\\d{1,2})(?![\\d./:-])")
  /** «il 23», «dell'8». Con l'apostrofo solo 1, 8 e 11: «l'1» da solo e' un'ora, «l'8» no (l'ora e' «le 8»). */
  private val monthDay = Regex("\\b(?:(?:il|giorno|del|dal|al)\\s+(\\d{1,2})|dell\\s+(1|8|11)|l\\s+(8|11)|l\\s+(1)(?=.*\\b(?:alle|ore)\\b))(?![\\d./:-])(?!\\s+(?:e|meno)\\b)")
  private val weekdayNumber = Regex("\\b(?:$DAYS)\\s+(\\d{1,2})(?=\\s+(?:alle|all|ore|a mezz|\\d{1,2}[:.]\\d{2})|\\s*$)")
  private val weekdayWord = Regex("\\b(?:(prossim[oa]|scors[oa]|passat[oa]|quest[oa])\\s+)?($DAYS)\\b(?:\\s+(prossim[oa]|scors[oa]|passat[oa])\\b)?")
  private val relativeWord = Regex("\\b(oggi|domani|dopodomani|dopo domani|ieri|l altro ieri|altro ieri|domattina|stamattina|stamani|stamane|stasera|stanotte)\\b")
  private val dayPart = Regex("\\b(?:(?:di|del|della|dell|nel|in|la|il)\\s+)?(mattina|mattino|mattinata|pomeriggio|sera|serata|notte)\\b|(?:(?<=\\d)|\\b)(am|pm)\\b")

  private const val BEFORE = "(?:(?:alle|alla|all|ore|ora|h|a|le|l|la|il|di|del|dell|della|giorno|verso|circa|per|entro|al|nel|in)\\s+)*"
  private const val AFTER = "(?:\\s+(?:in punto|precise|precisa|esatte|circa|di|del|dell|della|il|giorno|l))*"
  private val fillersOnly = Regex("^(?:(?:a|le|l|la|il|di|del|dell|della|giorno|verso|circa|per|entro|al|nel|in)(?:\\s+|$))*$")
  private val clock = Regex("^$BEFORE(?:(\\d{1,2})(?:[:.h](\\d{2})(?::[0-5]\\d(?:\\.\\d+)?)?)?|(mezzogiorno|mezzanotte))(?:\\s+(e|meno)\\s+(\\d{1,2})(?:\\s+minuti)?)?$AFTER$")

  /** Le parole che annunciano un'ora: senza, «per 10» o «in 10» non si sa che cosa siano. */
  private val clockMarkers = setOf("alle", "alla", "all", "ore", "ora", "h", "le", "l")

  /** I numeri a parole fino a 59, per «alle sei e venti». */
  private val numberWords: Map<String, Int> = buildMap {
    val units = listOf("", "uno", "due", "tre", "quattro", "cinque", "sei", "sette", "otto", "nove")
    val teens = listOf("dieci", "undici", "dodici", "tredici", "quattordici", "quindici", "sedici", "diciassette", "diciotto", "diciannove")
    units.forEachIndexed { i, word -> if (i > 0) put(word, i) }
    teens.forEachIndexed { i, word -> put(word, 10 + i) }
    listOf("venti", "trenta", "quaranta", "cinquanta").forEachIndexed { t, tens ->
      units.forEachIndexed { i, word -> put(if (i == 1 || i == 8) tens.dropLast(1) + word else tens + word, 20 + t * 10 + i) }
    }
    put("una", 1)
  }

  private fun dateOrNull(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

  /** Senza anno: la prossima volta che capita, oggi compreso. */
  private fun upcoming(month: Int, day: Int, today: LocalDate): LocalDate? =
    (0..4).firstNotNullOfOrNull { plus -> dateOrNull(today.year + plus, month, day)?.takeIf { it >= today } }

  private fun upcomingMonthDay(day: Int, today: LocalDate): LocalDate? =
    (0L..2L).firstNotNullOfOrNull { plus -> today.withDayOfMonth(1).plusMonths(plus).let { dateOrNull(it.year, it.monthValue, day) }?.takeIf { it >= today } }

  /** Una data scritta per intero («2026-12-23», «12.09.2027», «23 dicembre», «23/12») e dove sta nel testo. */
  private fun explicitDate(text: String, today: LocalDate): Pair<LocalDate, IntRange>? {
    isoDate.find(text)?.let { m -> dateOrNull(m.groupValues[1].toInt(), m.groupValues[3].toInt(), m.groupValues[4].toInt())?.let { return it to m.range } }
    fullDate.find(text)?.let { m ->
      val year = m.groupValues[4].toInt().let { if (it < 100) 2000 + it else it }
      dateOrNull(year, m.groupValues[3].toInt(), m.groupValues[1].toInt())?.let { return it to m.range }
    }
    spokenDate.find(text)?.let { m ->
      val day = m.groupValues[1].toIntOrNull() ?: 1
      val month = months.indexOf(m.groupValues[2].take(3)) + 1
      val year = m.groupValues[3].toIntOrNull()
      (if (year != null) dateOrNull(year, month, day) else upcoming(month, day, today))?.let { return it to m.range }
    }
    slashDate.find(text)?.let { m -> upcoming(m.groupValues[2].toInt(), m.groupValues[1].toInt(), today)?.let { return it to m.range } }
    return null
  }

  /** Una data trovata e dove sta; [date] e' `null` se il numero puo' essere un giorno o un'ora e niente lo decide. */
  private class Found(val date: LocalDate?, val range: IntRange)

  private fun monthDayIn(text: String, today: LocalDate): Found? = monthDay.find(text)?.let { m ->
    upcomingMonthDay(m.groupValues.drop(1).first { it.isNotEmpty() }.toInt(), today)?.let { Found(it, m.range) }
  }

  /** «23.12» e' una data o un'ora? Lo dicono le parole accanto, poi il calendario; se resta il dubbio, non si indovina. */
  private fun dottedIn(text: String, today: LocalDate, part: Boolean): Found? {
    class Dotted(val match: MatchResult) {
      val day = match.groupValues[1].toInt()
      val other = match.groupValues[2].toInt()
      val date = upcoming(other, day, today)
      val clock = day <= 23 && other <= 59 && match.groupValues[2].length == 2
      private val before = text.substring(0, match.range.first).trimEnd()
      val saysClock = Regex("(?:^|\\s)(?:alle|alla|all|ore|le|h)$").containsMatchIn(before)
      val saysDate = Regex("(?:^|\\s)(?:il|giorno|del|dell|dal|al)$").containsMatchIn(before)
    }
    val all = dottedDate.findAll(text).map { Dotted(it) }.toList()
    all.firstOrNull { it.saysDate && it.date != null }?.let { return Found(it.date, it.match.range) }
    val open = all.filter { !it.saysClock && !it.saysDate && it.date != null }
    val candidate = open.firstOrNull() ?: return null
    if (!candidate.clock) return Found(candidate.date, candidate.match.range)
    // L'ora e' gia' scritta altrove: allora questa e' la data. Due numeri uguali di forma («8.05 12.09») restano un dubbio.
    if (open.size > 1) return Found(null, candidate.match.range)
    val rest = text.removeRange(candidate.match.range)
    if (Regex("\\d[:.]\\d{2}|mezzogiorno|mezzanotte|\\b(?:alle|all|ore)\\b").containsMatchIn(rest)) return Found(candidate.date, candidate.match.range)
    if (part) return null
    val relative = relativeWord.find(rest)?.value
    if (relative != null) {
      val said = parse(relative.replace("l altro", "l'altro"), today)
      return if (said == candidate.date) Found(candidate.date, candidate.match.range) else null
    }
    val said = weekdayWord.find(rest)?.let { weekday(it.groupValues[2]) } ?: return Found(null, candidate.match.range)
    return when {
      candidate.date!!.dayOfWeek != said -> null
      candidate.date == today.with(TemporalAdjusters.nextOrSame(said)) -> Found(candidate.date, candidate.match.range)
      else -> Found(null, candidate.match.range)
    }
  }

  /** Le date che si capiscono solo dal resto della frase: «il 23», «venerdi' 25 alle 18», «mercoledi' 23.12». */
  private fun contextDate(text: String, today: LocalDate): Found? {
    dottedIn(text, today, dayPart.containsMatchIn(text))?.let { return it }
    monthDayIn(text, today)?.let { return it }
    weekdayNumber.find(text)?.let { m ->
      val number = m.groups[1]!!
      if (m.range.last < text.trimEnd().length - 1 || number.value.toInt() > 23) {
        upcomingMonthDay(number.value.toInt(), today)?.let { return Found(it, number.range) }
      }
    }
    return null
  }

  /** Il giorno e l'ora di una frase intera, o `null` se anche solo un pezzo non si capisce. */
  fun moment(raw: String?, today: LocalDate): Moment? = read(raw, today, checkDate = true)

  /** Come [moment], per la fine di qualcosa che comincia [start]: «mercoledi'» e' il primo dopo l'inizio, non dopo oggi. */
  fun momentAfter(raw: String?, today: LocalDate, start: LocalDate?): Moment? {
    val read = moment(raw, today) ?: return null
    if (start == null || read.date == null || read.date >= start) return read
    val text = Text.normalize(raw.orEmpty()).replace("'", " ")
    if (!weekdayWord.containsMatchIn(text) || explicitDate(text, today) != null) return read
    return moment(raw, start) ?: read
  }

  private fun read(raw: String?, today: LocalDate, checkDate: Boolean): Moment? {
    // «18,30» e' un'ora: la virgola si perderebbe con la punteggiatura.
    val typed = (raw ?: return null).replace(Regex("(?<![\\d./:-])(\\d{1,2}),(\\d{2})(?![\\d:])"), "$1:$2")
    var text = Text.normalize(typed).replace("'", " ").replace(Regex("(?<![a-z])([ap])\\.m\\b"), "$1m").replace(Regex("(?<!\\d)[.:-]+|[.:-]+(?=\\s|$)"), " ").replace(Regex(" +"), " ").trim()
    if (text.isEmpty()) return null

    if (checkDate) {
      // «venerdi' 8» puo' essere il giorno 8 o le 8: se il giorno 8 e' davvero un venerdi', non si indovina.
      weekdayNumber.find(text)?.let { m ->
        val number = m.groupValues[1].toInt()
        val day = weekdayWord.find(m.value)?.let { weekday(it.groupValues[2]) }
        if (m.range.last == text.length - 1 && number <= 23 && upcomingMonthDay(number, today)?.dayOfWeek == day) return null
      }
    }
    val written = explicitDate(text, today)?.let { Found(it.first, it.second) } ?: (if (checkDate) contextDate(text, today) else null)
    if (written != null) {
      if (written.date == null) return null
      text = text.replaceRange(written.range, " ")
    }

    var part: String? = null
    var tonight = false
    val relatives = relativeWord.findAll(text).map { it.value }.toList()
    if (relatives.distinct().size > 1) return null
    val relative = relatives.firstOrNull()?.let { word ->
      when (word) {
        "domattina", "stamattina", "stamani", "stamane" -> part = "mattina"
        "stasera" -> part = "sera"
        "stanotte" -> { part = "notte"; tonight = true }
      }
      when (word) {
        "domani", "domattina" -> today.plusDays(1)
        "dopodomani", "dopo domani" -> today.plusDays(2)
        "ieri" -> today.minusDays(1)
        "l altro ieri", "altro ieri" -> today.minusDays(2)
        "stanotte" -> null
        else -> today
      }
    }
    text = text.replace(relativeWord, " ")

    val weekdays = weekdayWord.findAll(text).toList()
    if (weekdays.map { weekday(it.groupValues[2]) }.distinct().size > 1) return null
    val named = weekdays.firstOrNull()?.let { m -> weekday(m.groupValues[2]) to (m.groupValues[1] + m.groupValues[3]) }
    text = text.replace(weekdayWord, " ")

    val date = when {
      written != null -> written.date
      relative != null -> relative
      named != null -> parse(named.first.let(::longDay) + " " + named.second, today)
      else -> null
    }
    if (checkDate && date != null) {
      if (relative != null && relative != date) return null
      if (named != null && named.first != date.dayOfWeek) return null
    }

    for (m in dayPart.findAll(text)) {
      val found = when (val word = m.groupValues[1].ifEmpty { m.groupValues[2] }) {
        "mattino", "mattinata" -> "mattina"
        "serata" -> "sera"
        else -> word
      }
      part = when {
        part == null || part == found -> found
        part == "mattina" && found == "am" || part == "am" && found == "mattina" -> "am"
        found == "pm" && (part == "pomeriggio" || part == "sera") -> part
        part == "pm" && (found == "pomeriggio" || found == "sera") -> found
        else -> return null
      }
    }
    text = text.replace(dayPart, " ").replace(Regex(" +"), " ").trim()

    if (fillersOnly.matches(text)) {
      // «venerdi' sera» senza un'ora: non si inventa quale.
      return if (part != null || date == null) null else Moment(date, null)
    }
    val time = clockTime(text, part, sure = checkDate) ?: return null
    val midnightAhead = text.contains("mezzanotte") && date != null && (part == "sera" || relative == today)
    return Moment(if (midnightAhead) date!!.plusDays(1) else date, time, tonight)
  }

  private fun weekday(word: String): DayOfWeek = weekdays.entries.first { it.key.startsWith(word.take(3)) }.value

  private fun clockTime(text: String, part: String?, sure: Boolean): LocalTime? {
    val words = text.replace(Regex("\\be mezz[ao]\\b"), "e 30").replace(Regex("\\be tre quarti\\b"), "e 45").replace(Regex("\\b(e|meno) (?:un )?quarto\\b"), "$1 15")
      .split(" ").joinToString(" ") { numberWords[it]?.toString() ?: it }
    val m = clock.find(words) ?: return null
    val name = m.groupValues[3]
    val bare = m.groupValues[2].isEmpty() && m.groupValues[4].isEmpty() && part == null
    if (name.isEmpty() && bare) {
      val before = words.substring(0, m.groups[1]!!.range.first).trim().split(" ").filter { it.isNotEmpty() }
      if (before.isNotEmpty() && before.none { it in clockMarkers }) return null
    }
    // «domani all'una»: di notte o di giorno? Nessuna delle due si da' per buona. «1:00» invece e' un'ora scritta per intero.
    if (sure && part == null && m.groupValues[1] == "1" && m.groupValues[2].isEmpty()) return null
    val hour = when (name) {
      "mezzogiorno" -> if (part == null || part == "mattina") 12 else return null
      "mezzanotte" -> if (part == null || part == "sera" || part == "notte") 0 else return null
      else -> hourOf(m.groupValues[1].toInt(), part) ?: return null
    }
    val minutes = m.groupValues[2]
    val extra = m.groupValues[5].toIntOrNull()
    if (minutes.isNotEmpty() && extra != null) return null
    val minute = minutes.toIntOrNull() ?: extra ?: 0
    if (minute !in 0..59) return null
    if (m.groupValues[4] != "meno") return LocalTime.of(hour, minute)
    // «l'una meno un quarto» senza altro e' quasi sempre di giorno: non si indovina.
    if (hour == 0 || (hour == 1 && part == null)) return null
    return LocalTime.of(hour, 0).minusMinutes(minute.toLong())
  }

  /** L'ora con la parte del giorno: «6 di sera» = 18, «11 di notte» = 23. `null` se le due cose si contraddicono. */
  private fun hourOf(hour: Int, part: String?): Int? = when (part) {
    null -> hour.takeIf { it in 0..23 }
    "mattina" -> hour.takeIf { it in 0..12 }
    "am" -> when (hour) { 12 -> 0; in 0..11 -> hour; else -> null }
    "pomeriggio" -> when (hour) { in 1..7 -> hour + 12; in 12..19 -> hour; else -> null }
    "sera" -> when (hour) { in 4..11 -> hour + 12; in 16..23 -> hour; else -> null }
    "notte" -> when (hour) { 12 -> 0; in 0..5 -> hour; in 9..11 -> hour + 12; in 21..23 -> hour; else -> null }
    "pm" -> when (hour) { in 1..11 -> hour + 12; in 12..23 -> hour; else -> null }
    else -> null
  }

  /** Un'ora scritta dal modello: "18", "18:30", "18.30", "6 e mezza", "7 meno un quarto", "mezzogiorno"; `null` se non si capisce. */
  fun parseTime(raw: String?): LocalTime? = read(raw, LocalDate.of(2000, 1, 1), checkDate = false)?.time

  /**
   * Una data con ora ("domani alle 18", "2026-09-07 08:30", "venerdi' alle 6 e mezza"). Prima si riconosce e si toglie la
   * data, poi tutto il resto deve essere un'ora. Senza ora, l'ora di [defaultTime]; senza data, oggi (o domani se l'ora
   * e' gia' passata e [rollForward]).
   */
  fun parseDateTime(raw: String?, now: LocalDateTime, defaultTime: LocalTime = LocalTime.of(9, 0), rollForward: Boolean = true): LocalDateTime? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    runCatching { return LocalDateTime.parse(text.replace(' ', 'T')) }
    return moment(text, now.toLocalDate())?.let { resolve(it, now, defaultTime, rollForward) }
  }

  /** [moment] sul calendario di [now], con le regole di [parseDateTime]. */
  fun resolve(moment: Moment, now: LocalDateTime, defaultTime: LocalTime = LocalTime.of(9, 0), rollForward: Boolean = true): LocalDateTime {
    val time = moment.time ?: defaultTime
    if (moment.date != null) return LocalDateTime.of(moment.date, time)
    val candidate = LocalDateTime.of(now.toLocalDate(), time)
    return if ((rollForward || moment.tonight) && candidate.isBefore(now)) candidate.plusDays(1) else candidate
  }

  /** L'intervallo di una richiesta: [from]-[to] se dati, altrimenti [defaultDays] giorni da oggi in avanti. */
  fun range(from: String?, to: String?, today: LocalDate, defaultDays: Long): ClosedRange<LocalDate> {
    val start = parse(from, today)
    val end = parse(to, today)
    return when {
      start != null && end != null -> if (end < start) end..start else start..end
      start != null -> start..start.plusDays(defaultDays)
      end != null -> today..end
      else -> today..today.plusDays(defaultDays)
    }
  }

  /** «martedì 22 dicembre 2026»: per le frasi che legge la persona. */
  fun spoken(date: LocalDate): String = date.format(spokenFull)

  /** «dal 2 gennaio 2027», «dall'8 gennaio 2027». */
  fun from(date: LocalDate): String = (if (date.dayOfMonth in ELIDED) "dall'" else "dal ") + date.format(spokenShort)

  /** «al 6 gennaio 2027», «all'11 gennaio 2027». */
  fun to(date: LocalDate): String = (if (date.dayOfMonth in ELIDED) "all'" else "al ") + date.format(spokenShort)

  private val ELIDED = setOf(8, 11)
  private val spokenFull: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ITALIAN)
  private val spokenShort: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN)

  fun label(date: LocalDate): String = "$date (${shortDay(date.dayOfWeek)})"

  fun label(dateTime: LocalDateTime): String = "${label(dateTime.toLocalDate())} ${dateTime.toLocalTime().format(time)}"

  fun label(dateTime: ZonedDateTime): String = label(dateTime.toLocalDateTime())

  fun shortDay(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "lun"
    DayOfWeek.TUESDAY -> "mar"
    DayOfWeek.WEDNESDAY -> "mer"
    DayOfWeek.THURSDAY -> "gio"
    DayOfWeek.FRIDAY -> "ven"
    DayOfWeek.SATURDAY -> "sab"
    DayOfWeek.SUNDAY -> "dom"
  }

  fun longDay(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "lunedi'"
    DayOfWeek.TUESDAY -> "martedi'"
    DayOfWeek.WEDNESDAY -> "mercoledi'"
    DayOfWeek.THURSDAY -> "giovedi'"
    DayOfWeek.FRIDAY -> "venerdi'"
    DayOfWeek.SATURDAY -> "sabato"
    DayOfWeek.SUNDAY -> "domenica"
  }
}

/** Confronti fra testi scritti da persone diverse: senza accenti, senza maiuscole, senza doppi spazi. */
object Text {
  fun normalize(text: String): String {
    val decomposed = Normalizer.normalize(text.lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
    return decomposed.replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9/'\\-.:]+"), " ").trim().replace(Regex(" +"), " ")
  }

  /** Vero se tutte le parole di [query] compaiono in [candidate] (come prefissi di parola). */
  fun matches(query: String, candidate: String): Boolean {
    val words = normalize(query).split(" ").filter { it.length > 1 }
    if (words.isEmpty()) return false
    val target = normalize(candidate)
    val targetWords = target.split(" ")
    return words.all { w -> targetWords.any { it.startsWith(w) } || target.contains(w) }
  }

  /** Quante parole di [query] compaiono in [candidate]: zero se nessuna. Per la ricerca larga. */
  fun score(query: String, candidate: String): Int {
    val words = normalize(query).split(" ").filter { it.length > 2 }
    if (words.isEmpty()) return 0
    val target = normalize(candidate)
    return words.count { target.contains(it) }
  }

  /** Una riga sola, tagliata: per gli elenchi che tornano al modello. */
  fun oneLine(text: String, max: Int = 120): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    return if (flat.length <= max) flat else flat.take(max - 1) + "…"
  }
}

/** Una chiamata a uno strumento com'e' andata davvero: argomenti, durata, esito, anteprima. */
data class PampaiToolTrace(
  val name: String,
  val args: String,
  val millis: Long,
  val ok: Boolean,
  val chars: Int,
  val preview: String,
  /** L'app collegata che l'ha eseguito, null se locale. */
  val app: String? = null,
  /** Authoritative when present; null keeps legacy boolean evidence unverified. */
  val outcome: ToolOutcome? = null,
)

/**
 * Avvolge uno strumento e annota ogni chiamata nel contesto della domanda. Le tracce finiscono
 * nella telemetria dello scambio e nei "passi" sotto la risposta: la diagnosi di una risposta
 * storta non deve richiedere un cavo.
 *
 * F12.pampai.4a1 · E' un [DelegatingAiTool]: dice cosa avvolge (`AiToolWrapper.wrapped`, cosi' l'orchestratore riconosce lo
 * strumento ammesso in una domanda non fidata) e **delega davvero** `run` (a due e a tre argomenti, con la stessa
 * identita' dell'operazione) e `describe` allo strumento avvolto (F8.123c/d).
 */
class TracedTool(
  private val inner: AiTool<PampaiToolContext>,
  private val app: String? = null,
  /** F12.pampai.7a · Il pacchetto dell'app collegata, solo dal catalogo del ponte verificato per firma (fonti apribili). */
  private val appPackage: String? = null,
  private val provaReceipt: ProvaReadReceipt? = null,
) : DelegatingAiTool<PampaiToolContext>(inner) {

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? = inner.describe(args, ctx)

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    return traced(args, ctx) { inner.run(args, ctx) }
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext, execution: ToolExecution): ToolOutput =
    traced(args, ctx) { inner.run(args, ctx, execution) }

  private suspend fun traced(args: JsonObject, ctx: PampaiToolContext, invoke: suspend () -> ToolOutput): ToolOutput {
    val started = System.currentTimeMillis()
    val output = try {
      val read = invoke()
      if (provaReceipt != null && ctx.variant.testBuild && read.result == null && !read.text.startsWith("errore", ignoreCase = true)) {
        provaReceipt.details()?.let { read.copy(result = it) } ?: read
      } else read
    } catch (e: CancellationException) {
      ctx.trace(PampaiToolTrace(inner.name, compact(args), System.currentTimeMillis() - started, ok = false, chars = 0, preview = "fermato prima di finire", app = app, outcome = ToolOutcome.UNCERTAIN))
      throw e
    } catch (e: Throwable) {
      ctx.trace(PampaiToolTrace(inner.name, compact(args), System.currentTimeMillis() - started, ok = false, chars = 0, preview = "eccezione: ${e.message ?: e::class.simpleName}", app = app, outcome = ToolOutcome.UNCERTAIN))
      throw e
    }
    ctx.trace(
      PampaiToolTrace(
        name = inner.name,
        args = compact(args),
        millis = System.currentTimeMillis() - started,
        ok = output.result?.outcome?.let { it == ToolOutcome.COMPLETED || it == ToolOutcome.ACCEPTED }
          ?: !output.text.startsWith("errore", ignoreCase = true),
        chars = output.text.length,
        preview = output.text.take(PREVIEW_CHARS),
        app = app,
        outcome = output.result?.outcome ?: if (output.text.startsWith("errore", ignoreCase = true)) ToolOutcome.ERROR else null,
      ),
    )
    // F12.pampai.7a · Le app e il luogo del risultato tipizzato: l'isolamento (altre app, telefono bloccato) lo applica
    // chi salva la risposta. Mai un errore della raccolta al posto del risultato dello strumento.
    output.result?.let { result ->
      runCatching { ctx.sources.addToolResult(inner.name, appPackage, app, result) }
    }
    return output
  }

  /**
   * F12.pampai.20b · Gli argomenti nella traccia (che finisce su disco coi passi): mai un segreto. Se il modello ha messo una
   * chiave o una password negli argomenti (`imposta` con `chiave = "chiavi"`), la traccia dice solo che c'era un dato sensibile.
   */
  private fun compact(args: JsonObject): String {
    val text = args.toString()
    return if (dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy.looksSecret(text)) REDACTED_ARGS else text.take(ARGS_CHARS)
  }

  companion object {
    const val ARGS_CHARS = 160
    const val PREVIEW_CHARS = 240
    /** F12.pampai.20b · Gli argomenti di una chiamata con un dato sensibile, nella traccia. */
    const val REDACTED_ARGS = "{\"argomenti\":\"tolti: contenevano un dato sensibile\"}"
  }
}
