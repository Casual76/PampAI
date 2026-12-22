package dev.pampa.pampai.core.assistant.tools

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tutte le combinazioni di giorni, ore, parti del giorno, ordini, separatori e parole estranee: ognuna deve dare **il risultato giusto
 * o un errore**, mai un altro giorno o un'altra ora. Il giusto si calcola senza guardare il codice provato: si scorre il calendario un
 * giorno per volta e si scrive ogni giorno in tutte le forme ammesse; le ore con la parte del giorno sono una tabella scritta a mano.
 */
class DatesGrammarTest {
  private val dayNames = listOf("lunedì", "martedì", "mercoledì", "giovedì", "venerdì", "sabato", "domenica")
  private val shortNames = listOf("lun", "mar", "mer", "gio", "ven", "sab", "dom")
  private val monthNames = listOf("gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno", "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre")
  private fun names(date: LocalDate) = dayNames[date.dayOfWeek.ordinal].let { setOf(it, it.replace("ì", "i"), it.replace("ì", "i'")) }
  private fun spelled(n: Int) = setOf("$n", "%02d".format(n))

  /** Ogni modo ammesso di scrivere un giorno, e il giorno che e'. */
  private fun days(today: LocalDate): Map<String, LocalDate> = HashMap<String, LocalDate>().apply {
    put("oggi", today); put("domani", today.plusDays(1)); put("dopodomani", today.plusDays(2))
    val numbers = mutableSetOf<Int>()
    val yearless = mutableSetOf<Pair<Int, Int>>()
    // Con l'anno vale anche un giorno passato: l'elenco comincia prima di tutti gli «oggi» provati.
    var date = minOf(LocalDate.of(2026, 11, 1), today)
    while (date < today.plusYears(9)) {
      val d = date.dayOfMonth
      val m = date.monthValue
      put(date.toString(), date)
      put("$date (${shortNames[date.dayOfWeek.ordinal]})", date)
      for (dd in spelled(d)) {
        val month = monthNames[m - 1]
        for (mm in spelled(m)) { put("$dd/$mm/${date.year}", date); put("$dd.$mm.${date.year}", date) }
        put("$dd $month ${date.year}", date)
        names(date).forEach { put("$it $dd $month ${date.year}", date) }
        if (date >= today && (d to m) !in yearless) {
          for (mm in spelled(m)) put("$dd/$mm", date)
          put("$dd $month", date)
          names(date).forEach { put("$it $dd $month", date) }
        }
        if (date >= today && d !in numbers) names(date).forEach { put("$it $dd", date) }
      }
      if (date >= today) { numbers += d; yearless += d to m }
      if (date >= today && date < today.plusDays(7)) names(date).forEach { put(it, date) }
      date = date.plusDays(1)
    }
  }

  private val parts: Map<String, Map<Int, Int>> = mapOf(
    "" to (0..23).associateWith { it },
    " di mattina" to (0..12).associateWith { it },
    " di pomeriggio" to mapOf(1 to 13, 2 to 14, 3 to 15, 4 to 16, 5 to 17, 6 to 18, 7 to 19, 12 to 12, 13 to 13, 14 to 14, 15 to 15, 16 to 16, 17 to 17, 18 to 18, 19 to 19),
    " di sera" to mapOf(4 to 16, 5 to 17, 6 to 18, 7 to 19, 8 to 20, 9 to 21, 10 to 22, 11 to 23, 16 to 16, 17 to 17, 18 to 18, 19 to 19, 20 to 20, 21 to 21, 22 to 22, 23 to 23),
    " di notte" to mapOf(0 to 0, 1 to 1, 2 to 2, 3 to 3, 4 to 4, 5 to 5, 9 to 21, 10 to 22, 11 to 23, 21 to 21, 22 to 22, 23 to 23),
  )
  private val minutes = listOf(0, 5, 12, 30, 45, 59)

  /** Ogni modo ammesso di scrivere un'ora. */
  private val times: Map<String, LocalTime> = HashMap<String, LocalTime>().apply {
    for (name in listOf("mezzogiorno", "a mezzogiorno")) put(name, LocalTime.of(12, 0))
    for (name in listOf("mezzanotte", "a mezzanotte")) put(name, LocalTime.of(0, 0))
    for ((part, hours) in parts) for ((said, hour) in hours) for (h in spelled(said)) {
      for (m in minutes) for (form in listOf("$h:%02d", "alle $h:%02d", "alle $h.%02d")) put(form.format(m) + part, LocalTime.of(hour, m))
      // «Alle 1» da sola puo' essere l'una di notte o le 13.
      if (h == "1" && part.isEmpty()) continue
      put("alle $h$part", LocalTime.of(hour, 0))
      put("alle $h e mezza$part", LocalTime.of(hour, 30))
      put("alle $h e mezzo$part", LocalTime.of(hour, 30))
      put("alle $h e un quarto$part", LocalTime.of(hour, 15))
      if (hour > 0) put("alle $h meno un quarto$part", LocalTime.of(hour - 1, 45))
    }
  }

  /** Che cosa vuol dire [phrase], solo coi due elenchi: un giorno, un'ora, o i due uniti da uno spazio o da una virgola. */
  private fun right(phrase: String, days: Map<String, LocalDate>): Pair<LocalDate?, LocalTime?>? {
    days[phrase]?.let { return it to null }
    times[phrase]?.let { return null to it }
    for (i in phrase.indices) for (gap in listOf(" , ", ", ", " ")) if (phrase.startsWith(gap, i)) {
      val a = phrase.substring(0, i)
      val b = phrase.substring(i + gap.length)
      if ("mezzanotte" in a || "mezzanotte" in b) continue
      if (a in days && b in times) return days[a] to times[b]
      if (gap != " " && a in times && b in days) return days[b] to times[a]
    }
    return null
  }

  private var tried = 0
  private var read = 0
  private val invented = mutableListOf<String>()
  private val missed = mutableListOf<String>()

  private fun check(phrase: String, today: LocalDate, days: Map<String, LocalDate>) = check(phrase, today, right(phrase, days))

  /** Le tre porte: [Dates.moment], e quelle che danno solo il giorno o solo l'ora. */
  private fun check(phrase: String, today: LocalDate, expected: Pair<LocalDate?, LocalTime?>?) {
    val day = Dates.parse(phrase, today)
    if (day != expected?.first) (if (day == null) missed else invented).add("«$phrase» il $today, solo giorno = $day, non ${expected?.first}")
    val hour = Dates.parseTime(phrase)
    val onlyHour = expected?.second?.takeIf { expected.first == null }
    if (hour != onlyHour) (if (hour == null) missed else invented).add("«$phrase», solo ora = $hour, non $onlyHour")
    val got = Dates.moment(phrase, today)?.let { it.date to it.time }
    tried++
    if (got != null) read++
    if (got != null && got != expected) invented += "«$phrase» il $today = $got, non $expected" else if (got == null && expected != null) missed += "«$phrase» il $today"
  }

  private fun verdict(name: String, atLeast: Int, readAtLeast: Int) {
    println("$name: $tried frasi, $read lette, ${invented.size} inventate, ${missed.size} mancate")
    assertEquals("$name: ${invented.size} inventate su $tried", emptyList<String>(), invented.take(40))
    assertEquals("$name: ${missed.size} forme ammesse non lette", emptyList<String>(), missed.take(40))
    assertTrue("$name: $tried frasi", tried >= atLeast)
    assertTrue("$name: $read lette", read >= readAtLeast)
  }

  private val monday = LocalDate.of(2026, 12, 21)

  /** Fine mese, fine anno, la vigilia e il giorno del 29 febbraio, un giorno qualunque, e il 2096: il 29 febbraio dopo e' nel 2104. */
  private val todays = listOf(monday, LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 31), LocalDate.of(2028, 2, 28), LocalDate.of(2028, 2, 29), LocalDate.of(2027, 7, 15), LocalDate.of(2096, 3, 1))

  @Test fun everyWayToWriteADay() {
    for (today in todays) {
      val days = days(today)
      days.keys.forEach { check(it, today, days) }
      // Anche quelli che non esistono, o che cadono in un altro giorno della settimana.
      for (d in 0..33) {
        for (name in dayNames) check("$name $d", today, days)
        for (m in 0..13) {
          for (form in listOf("$d/$m", "$d.$m", "$d-$m", "$d/$m/2027", "$d.$m.2027", "$d-$m-2027", "$d/$m/27", "2027-%02d-%02d".format(m, d), "2027-$m-$d")) check(form, today, days)
          for (name in shortNames) check("2027-%02d-%02d ($name)".format(m, d), today, days)
          val month = monthNames.getOrNull(m - 1) ?: continue
          for (form in listOf("$d $month", "$d $month 2027", "$d $month 27", "$d di $month")) check(form, today, days)
          for (name in dayNames) { check("$name $d $month", today, days); check("$name $d $month 2027", today, days); check("$name $d/$m", today, days) }
        }
      }
    }
    verdict("giorni", 250_000, 180_000)
  }

  private fun timePhrases(hours: Iterable<Int>, minutes: List<Int>): List<String> = buildList {
    for (part in parts.keys + listOf(" del pomeriggio", " della sera", " sera", " am", " pm")) for (hour in hours) for (h in spelled(hour)) {
      for (m in minutes) for (form in listOf("$h:%02d", "alle $h:%02d", "alle $h.%02d", "$h.%02d", "$h,%02d")) add(form.format(m) + part)
      for (form in listOf("$h", "alle $h", "alle $h e mezza", "alle $h e mezzo", "alle $h e un quarto", "alle $h meno un quarto", "ore $h", "le $h", "alle $h e 10", "alle $h:05 e mezza")) add(form + part)
    }
    addAll(listOf("mezzogiorno", "a mezzogiorno", "mezzanotte", "a mezzanotte", "mezzogiorno e mezza", "mezzogiorno di sera", "alle sei", "all'una", "alle", "sera"))
  }

  @Test fun everyWayToSayAnHour() {
    val days = days(monday)
    timePhrases(0..25, minutes + listOf(60, 75, 99)).forEach { check(it, monday, days) }
    verdict("ore", 18_000, 2_000)
  }

  private val someDays = listOf(
    "2026-12-23", "2026-12-23 (mer)", "2027-02-28", "23/12", "8/1", "08/01/2027", "23.12.2026", "8.1.2027", "23 dicembre", "8 gennaio 2027", "oggi", "domani", "dopodomani", "lunedì", "mercoledi'", "venerdi",
    "venerdì 8", "martedì 22", "mercoledì 23", "sabato 9", "venerdì 25 dicembre", "venerdì 8 gennaio 2027",
    // Queste non sono giorni: con qualunque ora accanto devono restare errori.
    "venerdì 9", "martedì 23 dicembre", "31 febbraio", "2027-02-29", "2026-12-23 (gio)", "2026-12-23 mer", "23/12 (mer)", "31/11", "23.12", "8.05", "12", "il 23", "venerdì prossimo", "2–6 gennaio", "5 - 10 gennaio", "dal 5 al 10", "ieri", "mattina",
  )

  @Test fun everyDayWithEveryHour() {
    val days = days(monday)
    for (time in timePhrases(listOf(0, 1, 5, 8, 12, 18, 24), listOf(5, 30))) for (day in someDays) {
      for (gap in listOf(" ", ", ", " , ", " di ", " - ", "–", " e ", "")) { check(day + gap + time, monday, days); check(time + gap + day, monday, days) }
    }
    verdict("giorno e ora", 1_000_000, 25_000)
  }

  private val strangers = listOf(
    "circa", "verso", "le", "il", "di", "del", "dal", "al", "alle", "ore", "entro", "per", "fra", "tra", "o", "e", "non", "ogni", "prossimo", "scorso", "questo", "mattina", "sera", "di sera", "pomeriggio", "notte",
    "stasera", "stamattina", "am", "pm", "in punto", "precise", "minuti", "due", "sette", "23", "8", "8.05", "23.12", "18:30", "domani", "venerdì", "gennaio", "2027", "mezzogiorno", "mezzanotte", "(mer)", "?", "!", ".",
    ",", "-", "–", "/", "Z", "+01:00", "boh", "日本", "٣", "🙂",
  )

  /** Una parola in piu', in ogni punto della frase: se non ne esce un'altra forma ammessa, e' un errore. */
  @Test fun anyExtraWordIsAnError() {
    val days = days(monday)
    val some = listOf("", "alle 18", "18:30", "alle 8.05", "alle 6 e mezza", "alle 8 meno un quarto di sera", "a mezzogiorno", "alle 9 di notte")
    val phrases = someDays.flatMap { day -> some.map { "$day $it".trim() } + "alle 18, $day" } + some.drop(1) + "mezzanotte"
    for (phrase in phrases) for (word in strangers) {
      val words = phrase.split(" ")
      for (i in 0..words.size) check((words.take(i) + word + words.drop(i)).joinToString(" "), monday, days)
      check(word + phrase, monday, days)
      check(phrase + word, monday, days)
      check("$phrase$word $phrase", monday, days)
    }
    verdict("parole in piu'", 100_000, 50)
  }

  /** Spazi, trattini e cifre di altri alfabeti: uno spazio unificatore vale uno spazio, tutto il resto e' un errore. */
  @Test fun strangeSignsAreErrors() {
    val days = days(monday)
    val hours = listOf("", "18:30", "alle 18", "alle 8.05 di sera", "alle 6 e mezzo di mattina", "alle 8 meno un quarto", "a mezzogiorno")
    val phrases = someDays.flatMap { day -> hours.map { "$day $it".trim() } + "alle 18, $day" } + hours.drop(1) + "2026-12-23T18:30"
    val dashes = listOf('\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\u2212', '\uff0d')
    val zeros = listOf('\u0660', '\u06f0', '\u0966', '\uff10')
    for (phrase in phrases) {
      val same = if (phrase.contains('T')) LocalDate.of(2026, 12, 23) to LocalTime.of(18, 30) else right(phrase, days)
      for (space in listOf("\u00a0", "\u202f", "\t", "\n", "  ", " \u00a0 ")) check(phrase.replace(" ", space), monday, same)
      check(phrase.uppercase(), monday, same)
      for (space in listOf('\u2002', '\u2003', '\u2007', '\u2009', '\u200b', '\u2060', '\u3000')) if (' ' in phrase) check(phrase.replace(' ', space), monday, null)
      for (dash in dashes) if ('-' in phrase) check(phrase.replace('-', dash), monday, null)
      for (zero in zeros) for (all in listOf(true, false)) if (phrase.any { it.isDigit() }) {
        var first = true
        check(phrase.map { c -> if (c.isDigit() && (all || first)) { first = false; zero + (c - '0') } else c }.joinToString(""), monday, null)
      }
      // Un segno invisibile in un punto qualunque.
      for (hidden in listOf('\u200b', '\u200e', '\ufeff', '\u00ad')) for (i in 0..phrase.length) check(phrase.substring(0, i) + hidden + phrase.substring(i), monday, null)
    }
    verdict("segni strani", 20_000, 1_000)
  }

  /** Quello che gli strumenti scrivono al modello ([Dates.label]) si rilegge uguale: se una delle due cose cambia, questa cade. */
  @Test fun whatTheToolsWriteIsReadBackTheSame() {
    var date = monday.minusDays(400)
    while (date < monday.plusDays(1_200)) {
      assertEquals(date to null, Dates.moment(Dates.label(date), monday)?.let { it.date to it.time })
      for (time in listOf(LocalTime.of(0, 0), LocalTime.of(1, 0), LocalTime.of(8, 5), LocalTime.of(12, 0), LocalTime.of(23, 59))) {
        assertEquals(date to time, Dates.moment(Dates.label(date.atTime(time)), monday)?.let { it.date to it.time })
      }
      date = date.plusDays(1)
    }
  }

  /** Maiuscole, spazi e apostrofi non contano; la forma ISO vale anche con la T e i secondi a zero, non con altri secondi o un fuso. */
  @Test fun theSameWordsWrittenDifferently() {
    val at = LocalDate.of(2026, 12, 23) to LocalTime.of(18, 30)
    for (phrase in listOf("2026-12-23 18:30", "2026-12-23T18:30", "2026-12-23T18:30:00", "  Mercoledì   alle 18:30 ", "MERCOLEDÌ 23 DICEMBRE, ALLE 18.30", "mercoledi’\u00a023 alle 6 e mezza di sera", "alle 18:30, 23/12")) {
      assertEquals(phrase, at, Dates.moment(phrase, monday)?.let { it.date to it.time })
    }
    for (phrase in listOf("2026-12-23T18:30:59", "2026-12-23T18:30Z", "2026-12-23T18:30:00+01:00", "2026-12-23T18", "20261223", "", " ")) assertEquals(phrase, null, Dates.moment(phrase, monday))
    assertEquals(null, Dates.moment(null, monday))
  }
}
