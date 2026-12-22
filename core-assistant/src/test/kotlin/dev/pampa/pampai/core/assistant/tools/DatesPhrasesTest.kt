package dev.pampa.pampai.core.assistant.tools

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le frasi vere con cui si dice un giorno e un'ora. Adesso e' lunedi' 21 dicembre 2026, le 9:00. */
class DatesPhrasesTest {
  private val now: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0)

  private val understood: List<Pair<String, String>> = listOf(
    // Funzionavano gia'.
    "domani alle 18" to "2026-12-22T18:00",
    "alle 18" to "2026-12-21T18:00",
    "alle 7" to "2026-12-22T07:00",
    "lunedi' 8:00" to "2026-12-21T08:00",
    "venerdì 7:15" to "2026-12-25T07:15",
    "2026-12-23 08:30" to "2026-12-23T08:30",
    "2026-12-23T08:30" to "2026-12-23T08:30",
    "2026-12-23T08:30:00" to "2026-12-23T08:30",
    "domani 18" to "2026-12-22T18:00",
    "domani 18.30" to "2026-12-22T18:30",
    "12/09/2027 18:30" to "2027-09-12T18:30",
    "mezzogiorno" to "2026-12-21T12:00",
    // Una data senza ora: il giorno giusto, alle 9.
    "2026-12-23" to "2026-12-23T09:00",
    "2026-12-24" to "2026-12-24T09:00",
    "2026-12-31" to "2026-12-31T09:00",
    "domani" to "2026-12-22T09:00",
    "venerdì" to "2026-12-25T09:00",
    "il 23 dicembre" to "2026-12-23T09:00",
    "12.09.2027" to "2027-09-12T09:00",
    // L'ora detta come si parla.
    "venerdì alle 6 e mezza" to "2026-12-25T06:30",
    "venerdi' alle 6 e mezzo" to "2026-12-25T06:30",
    "venerdì alle 6 di sera" to "2026-12-25T18:00",
    "venerdì alle 6 e mezza di sera" to "2026-12-25T18:30",
    "venerdì alle 18 in punto" to "2026-12-25T18:00",
    "domani alle 7 meno un quarto" to "2026-12-22T06:45",
    "domani alle 8 meno dieci" to "2026-12-22T07:50",
    "domani alle 8 meno un quarto di sera" to "2026-12-22T19:45",
    "domani alle 7 e un quarto" to "2026-12-22T07:15",
    "domani alle 7 e tre quarti" to "2026-12-22T07:45",
    "domani alle 6 e 20" to "2026-12-22T06:20",
    "domani alle sei e venti" to "2026-12-22T06:20",
    "domani alle ventuno" to "2026-12-22T21:00",
    "domani all'una di notte" to "2026-12-22T01:00",
    "domani alle 3 del pomeriggio" to "2026-12-22T15:00",
    "domani mattina alle 11" to "2026-12-22T11:00",
    "domattina alle 7" to "2026-12-22T07:00",
    "domani sera alle 8" to "2026-12-22T20:00",
    "stasera alle 8" to "2026-12-21T20:00",
    "stasera alle 20" to "2026-12-21T20:00",
    "stanotte alle 2" to "2026-12-22T02:00",
    "oggi pomeriggio alle 4 e mezza" to "2026-12-21T16:30",
    "dopodomani a mezzogiorno" to "2026-12-23T12:00",
    "domani a mezzogiorno e mezza" to "2026-12-22T12:30",
    "stasera a mezzanotte" to "2026-12-22T00:00",
    "a mezzanotte" to "2026-12-22T00:00",
    "domani alle 18,30" to "2026-12-22T18:30",
    "domani verso le 18" to "2026-12-22T18:00",
    // La data intera prima dell'ora.
    "12.09.2027 18:30" to "2027-09-12T18:30",
    "12-09-2027 alle 18.30" to "2027-09-12T18:30",
    "12/9/27 alle 8" to "2027-09-12T08:00",
    "2026-12-23 (mer) 18:30" to "2026-12-23T18:30",
    "2026-12-23 alle 6 e mezza di sera" to "2026-12-23T18:30",
    "23 dicembre alle 18" to "2026-12-23T18:00",
    "mercoledì 23 dicembre 2026 alle ore 18:30" to "2026-12-23T18:30",
    "2 gennaio alle 15" to "2027-01-02T15:00",
    "il primo gennaio alle 10" to "2027-01-01T10:00",
    "23/12 alle 18" to "2026-12-23T18:00",
    "il 23.12 alle 18" to "2026-12-23T18:00",
    "il 23 alle 18" to "2026-12-23T18:00",
    "venerdì 25 alle 18" to "2026-12-25T18:00",
    "alle 18 di venerdì" to "2026-12-25T18:00",
    "alle 18:30 del 23 dicembre" to "2026-12-23T18:30",
    "venerdì prossimo alle 9" to "2026-12-25T09:00",
    // Dalla revisione indipendente: quelle che andavano gia' bene e quelle che sbagliavano in silenzio.
    "il 3 alle 7" to "2027-01-03T07:00",
    "alle 12 e 30 di notte" to "2026-12-22T00:30",
    "domani alle 8 meno 10" to "2026-12-22T07:50",
    "lunedì prossimo" to "2026-12-28T09:00",
    "venerdì prossimo" to "2026-12-25T09:00",
    "domani alle 12 am" to "2026-12-22T00:00",
    "domani alle 12:30 am" to "2026-12-22T00:30",
    "mercoledì 23.12" to "2026-12-23T09:00",
    "lunedì 21.12" to "2026-12-21T09:00",
    "venerdì 25.12" to "2026-12-25T09:00",
    "8.05 del 12.09" to "2027-09-12T08:05",
    // Le frasi nuove, scelte per provare a romperlo.
    "domani alle 12 pm" to "2026-12-22T12:00",
    "domani alle 11 am" to "2026-12-22T11:00",
    "domani mattina alle 9 am" to "2026-12-22T09:00",
    "domani alle 6 e mezza pm" to "2026-12-22T18:30",
    "domani alle 9 p.m." to "2026-12-22T21:00",
    "domani alle 8.05" to "2026-12-22T08:05",
    "mercoledì alle 8.05" to "2026-12-23T08:05",
    "mercoledì 8.05" to "2026-12-23T08:05",
    "venerdì 7.10" to "2026-12-25T07:10",
    "domani 22.12" to "2026-12-22T09:00",
    "domani 10.12" to "2026-12-22T10:12",
    "mercoledì 23.12 alle 8.05" to "2026-12-23T08:05",
    "alle 8.05 di mercoledì 23.12" to "2026-12-23T08:05",
    "il 10.12 alle 9" to "2027-12-10T09:00",
    "mercoledì 30.12" to "2026-12-30T09:00",
    "12.09 18.30" to "2027-09-12T18:30",
    "l'8 alle 18" to "2027-01-08T18:00",
    "l'11 gennaio alle 9" to "2027-01-11T09:00",
    "l'1 alle 8" to "2027-01-01T08:00",
    "alle 8 dell'1" to "2027-01-01T08:00",
    "entro le 18" to "2026-12-21T18:00",
    "per le 10 di domani" to "2026-12-22T10:00",
    "domani all'una e mezza di notte" to "2026-12-22T01:30",
    "verso l'1 di notte" to "2026-12-22T01:00",
    "domani all'una del pomeriggio" to "2026-12-22T13:00",
    "domani alle 01:00" to "2026-12-22T01:00",
    "domani alle 18:30:59" to "2026-12-22T18:30",
    "dopo domani alle 7" to "2026-12-23T07:00",
    "domani alle 7 del pomeriggio" to "2026-12-22T19:00",
    "domani alle ore 9 e 5" to "2026-12-22T09:05",
    "29/2 alle 9" to "2028-02-29T09:00",
    "il 31 alle 9" to "2026-12-31T09:00",
    "giovedì 24 dicembre alle dieci meno un quarto" to "2026-12-24T09:45",
  )

  /** Meglio un errore, che fa richiedere, di un giorno o un'ora inventati. */
  private val refused: List<String> = listOf(
    "", "boh", "presto", "domani presto", "domani alle boh", "domani alle", "alle 25", "domani alle 18:75",
    "domani sera", "venerdì sera", "domani alle 12 di sera", "domani alle 18 di mattina", "domani all'una meno un quarto",
    "dopo le 18", "domani dalle 18 alle 19", "domani alle 18 e alle 19", "lunedì e mercoledì alle 8", "domani e dopodomani alle 8",
    "fra due ore", "fra 2 giorni alle 18", "lunedì 23 dicembre alle 18", "domani 25 dicembre alle 18", "il 31 febbraio alle 8",
    "venerdì 25/13 alle 8", "2026-12-23T08:30:00Z", "domani alle 18:30 e mezza",
    // Dalla revisione indipendente.
    "dopodomani mattina", "tra un quarto d'ora", "stasera", "verso l'1", "entro l'1", "per l'1", "circa l'1", "in 10", "per 10", "entro 10",
    "domani alle 11 del pomeriggio", "domani alle 18:30:99", "domani all'una", "domani alle 1",
    // Le frasi nuove, scelte per provare a romperlo.
    "venerdì 7.05", "venerdì 15.01", "12.10", "8.05 12.09", "domani all'una e mezza", "domani per 10", "verso 10", "domani alle 13 am", "domani alle 13 di mattina",
    "domani alle 8 del pomeriggio", "mezzogiorno di sera", "in 10 minuti", "tra 10", "entro 2 ore", "domani tra le 8 e le 9", "domani alle 8 o alle 9", "domani non alle 8",
    "ogni lunedì alle 8", "il 32 alle 8", "31.11 alle 8", "domani alle 7 e 75", "martedì 23.12 alle 8", "la settimana prossima", "a fine mese", "30 febbraio", "domani alle 8 alle 9",
  )

  @Test fun phrasesAreUnderstood() {
    assertTrue("almeno 40 frasi", understood.size >= 40)
    val wrong = understood.mapNotNull { (phrase, expected) ->
      val read = Dates.parseDateTime(phrase, now)
      if (read == LocalDateTime.parse(expected)) null else "«$phrase» = $read, non $expected"
    }
    assertEquals("frasi capite male", emptyList<String>(), wrong)
  }

  @Test fun doubtIsAnErrorNeverAnInventedTime() {
    val invented = refused.mapNotNull { phrase -> Dates.parseDateTime(phrase, now)?.let { "«$phrase» = $it" } }
    assertEquals("inventate", emptyList<String>(), invented)
  }

  /** Un giorno scritto senza l'ora vale lo stesso qualunque sia il numero: 23 e 31 non sono ore. */
  @Test fun everyDayOfTheYearKeepsItsDate() {
    var day = LocalDate.of(2027, 1, 1)
    while (day.year == 2027) {
      assertEquals(day.atTime(9, 0), Dates.parseDateTime(day.toString(), now))
      assertEquals(day.atTime(18, 30), Dates.parseDateTime("%02d.%02d.%d 18:30".format(day.dayOfMonth, day.monthValue, day.year), now))
      day = day.plusDays(1)
    }
  }

  @Test fun timesAloneForAlarms() {
    val cases = mapOf(
      "7" to LocalTime.of(7, 0), "07:00" to LocalTime.of(7, 0), "6 e mezza" to LocalTime.of(6, 30), "7 meno un quarto" to LocalTime.of(6, 45),
      "3 del pomeriggio" to LocalTime.of(15, 0), "11 di notte" to LocalTime.of(23, 0), "mezzanotte e mezza" to LocalTime.of(0, 30),
      "domani alle 7" to LocalTime.of(7, 0), "venerdì 7" to LocalTime.of(7, 0), "12.30" to LocalTime.of(12, 30), "18,30" to LocalTime.of(18, 30),
    )
    assertEquals(cases, cases.mapValues { Dates.parseTime(it.key) })
    assertEquals(null, Dates.parseTime("7 o 8"))
    assertEquals("dalla revisione: prima si capiva", LocalTime.of(18, 30), Dates.parseTime("6 e mezza pm"))
    assertEquals(LocalTime.MIDNIGHT, Dates.parseTime("12:00 am"))
    assertEquals(LocalTime.of(8, 5), Dates.parseTime("8.05"))
    assertEquals(LocalTime.of(23, 12), Dates.parseTime("23.12"))
  }

  /** «Da», «a» e «data» degli strumenti: la stessa lettura delle altre frasi, ma basta il giorno. */
  @Test fun daysForSearchesAreNeverAnotherDay() {
    val today = now.toLocalDate()
    val read = mapOf(
      "domani alle 10.05" to "2026-12-22", "oggi alle 8.05" to "2026-12-21", "mercoledì alle 8.05" to "2026-12-23", "mercoledì" to "2026-12-23", "venerdì sera" to "2026-12-25",
      "domani mattina" to "2026-12-22", "stasera" to "2026-12-21", "l'altro ieri" to "2026-12-19", "venerdì scorso" to "2026-12-18", "lunedì prossimo" to "2026-12-28",
      "23.12" to "2026-12-23", "il 23.12" to "2026-12-23", "mercoledì 23.12 sera" to "2026-12-23", "domani 22.12 sera" to "2026-12-22", "2026-12-23T08:30" to "2026-12-23",
      "29/2/2028" to "2028-02-29", "2 gennaio 2027" to "2027-01-02", "venerdì 25" to "2026-12-25", "dal 5 gennaio" to "2027-01-05", "8.05 del 12.09" to "2027-09-12", "31 gennaio" to "2027-01-31",
      "il 31" to "2026-12-31", "1.2" to "2027-02-01", "mercoledì alle 8" to "2026-12-23",
    )
    assertEquals(emptyList<String>(), read.mapNotNull { (text, day) -> Dates.parse(text, today).let { if (it == LocalDate.parse(day)) null else "«$text» = $it, non $day" } })
    val refused = listOf(
      "il 29 febbraio 2027", "il 31 febbraio", "il 30 febbraio", "venerdì 31 febbraio", "venerdì 29 febbraio 2027", "29/02/2027", "2027-02-29", "31.02", "31/11", "31 novembre alle 8",
      "dal 5 al 10", "dal 5 al 10 gennaio", "dal 5 gennaio al 10 gennaio", "5-10 gennaio", "5/1 - 10/1", "2027-01-05 2027-01-10", "da lunedì a venerdì", "tra lunedì e mercoledì", "lunedì e martedì",
      "domani 10.12", "mercoledì 24.12", "venerdì 9", "domani 25 dicembre", "2026-12-23 (gio)", "la settimana prossima", "fine mese", "8.05 12.09", "", "boh", "12", "alle 8.05", "il 0", "il 45",
      "la prossima settimana di lunedì", "fra due lunedì", "metà gennaio", "13/13", "0.12", "32.1.2027",
    )
    assertEquals("letti lo stesso", emptyList<String>(), refused.mapNotNull { text -> Dates.parse(text, today)?.let { "«$text» = $it" } })
  }

  @Test fun aRangeEndsAfterItBegins() {
    val today = now.toLocalDate()
    fun range(from: String, to: String) = Dates.range(from, to, today, 7).let { "${it.start} ${it.endInclusive}" }
    assertEquals("2026-12-25 2026-12-28", range("venerdì", "lunedì"))
    assertEquals("2026-12-22 2026-12-26", range("domani", "sabato"))
    assertEquals("2027-01-05 2027-01-10", range("5 gennaio", "10 gennaio"))
  }

  /** Una data col punto accanto a una parte del giorno, senza un'ora, e' una data: l'ora manca e si chiede. */
  @Test fun dottedDateNextToAPartOfTheDayIsNotAnHour() {
    val asked = listOf(
      "domani 22.12 sera", "domani sera 22.12", "domani 22.12 di sera", "mercoledì 23.12 sera", "mercoledì 23.12 di notte", "lunedì 21.12 sera", "lunedì 21.12 di notte", "mercoledì 09.12 mattina",
      "22.12 sera", "22.12 di mattina", "stasera 21.12", "mercoledì sera 23.12", "oggi 21.12 pomeriggio", "venerdì 15.01 mattina", "il 23.12 sera", "martedì 22.12 mattina",
    )
    assertEquals("ore inventate", emptyList<String>(), asked.mapNotNull { text -> Dates.parseDateTime(text, now)?.let { "«$text» = $it" } })
    val read = mapOf(
      "domani 22.12 alle 8 di sera" to "2026-12-22T20:00", "mercoledì 23.12 sera alle 9" to "2026-12-23T21:00", "domani sera alle 8.05" to "2026-12-22T20:05", "domani 8.05 di sera" to "2026-12-22T20:05",
      "domani 8.05 pm" to "2026-12-22T20:05", "8.05 25.12" to "2026-12-25T08:05", "25.12 8.05" to "2026-12-25T08:05", "domani mattina 10.30" to "2026-12-22T10:30",
    )
    assertEquals(emptyList<String>(), read.mapNotNull { (text, at) -> Dates.parseDateTime(text, now).let { if (it == LocalDateTime.parse(at)) null else "«$text» = $it, non $at" } })
  }

  @Test fun datesAloneForSearches() {
    val today = now.toLocalDate()
    assertEquals(LocalDate.of(2027, 1, 8), Dates.parse("venerdì 8 gennaio", today))
    assertEquals(LocalDate.of(2027, 9, 12), Dates.parse("12.09.2027", today))
    assertEquals(LocalDate.of(2026, 12, 23), Dates.parse("2026-12-23 (mer)", today))
    assertEquals(LocalDate.of(2026, 12, 23), Dates.parse("dopo domani", today))
    assertEquals(LocalDate.of(2026, 12, 23), Dates.parse("23.12", today))
    assertEquals(LocalDate.of(2026, 12, 23), Dates.parse("mercoledì 23.12", today))
    assertEquals(LocalDate.of(2026, 12, 23), Dates.parse("il 23", today))
    assertEquals(LocalDate.of(2027, 1, 8), Dates.parse("venerdì 8", today))
    assertEquals("il 9 non e' un venerdi'", null, Dates.parse("venerdì 9", today))
  }
}
