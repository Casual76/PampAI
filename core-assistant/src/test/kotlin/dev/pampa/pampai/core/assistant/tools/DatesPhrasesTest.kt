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
  )

  /** Meglio un errore, che fa richiedere, di un giorno o un'ora inventati. */
  private val refused: List<String> = listOf(
    "", "boh", "presto", "domani presto", "domani alle boh", "domani alle", "alle 25", "domani alle 18:75",
    "domani sera", "venerdì sera", "domani alle 12 di sera", "domani alle 18 di mattina", "domani all'una meno un quarto",
    "dopo le 18", "domani dalle 18 alle 19", "domani alle 18 e alle 19", "lunedì e mercoledì alle 8", "domani e dopodomani alle 8",
    "fra due ore", "fra 2 giorni alle 18", "lunedì 23 dicembre alle 18", "domani 25 dicembre alle 18", "il 31 febbraio alle 8",
    "venerdì 25/13 alle 8", "2026-12-23T08:30:00Z", "domani alle 18:30 e mezza",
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
  }

  @Test fun datesAloneForSearches() {
    val today = now.toLocalDate()
    assertEquals(LocalDate.of(2027, 1, 8), Dates.parse("venerdì 8 gennaio", today))
    assertEquals(LocalDate.of(2027, 9, 12), Dates.parse("12.09.2027", today))
    assertEquals(LocalDate.of(2026, 12, 23), Dates.parse("2026-12-23 (mer)", today))
  }
}
