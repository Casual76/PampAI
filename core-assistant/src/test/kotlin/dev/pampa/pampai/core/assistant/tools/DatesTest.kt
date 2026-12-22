package dev.pampa.pampai.core.assistant.tools

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DatesTest {

  private val today: LocalDate = LocalDate.of(2026, 9, 6) // domenica

  @Test
  fun `le date si leggono nelle forme certe`() {
    assertEquals(today, Dates.parse("oggi", today))
    assertEquals(today.plusDays(1), Dates.parse("domani", today))
    assertEquals(LocalDate.of(2026, 9, 12), Dates.parse("2026-09-12", today))
    assertEquals(LocalDate.of(2026, 9, 12), Dates.parse("12/09/2026", today))
    assertEquals(LocalDate.of(2026, 9, 7), Dates.parse("lunedi'", today))
    assertEquals(today, Dates.parse("domenica", today))
    // Le frasi libere si riscrivono.
    for (free in listOf("domenica prossima", "venerdi' scorso", "boh")) assertNull(free, Dates.parse(free, today))
  }

  @Test
  fun `le ore si leggono nelle forme certe`() {
    assertEquals(LocalTime.of(18, 30), Dates.parseTime("18:30"))
    assertEquals(LocalTime.of(7, 0), Dates.parseTime("07:00"))
    assertEquals(LocalTime.of(6, 30), Dates.parseTime("alle 6 e mezza"))
    assertEquals(LocalTime.of(8, 5), Dates.parseTime("alle 8.05"))
    assertEquals(LocalTime.of(12, 0), Dates.parseTime("mezzogiorno"))
    assertEquals(LocalTime.of(15, 0), Dates.parseTime("alle 3 di pomeriggio"))
    for (free in listOf("7", "18.30", "6 e mezza", "3 del pomeriggio", "presto", "alle 1")) assertNull(free, Dates.parseTime(free))
    assertNull("il giorno si perderebbe", Dates.parseTime("domani alle 7"))
  }

  @Test
  fun `data e ora insieme, con il rinvio a domani se l'ora e' passata`() {
    val now = LocalDateTime.of(2026, 9, 6, 16, 40)
    fun read(phrase: String) = Dates.moment(phrase, now.toLocalDate())?.let { Dates.resolve(it, now) }
    assertEquals(LocalDateTime.of(2026, 9, 7, 18, 0), read("domani alle 18"))
    assertEquals(LocalDateTime.of(2026, 9, 6, 18, 0), read("alle 18"))
    assertEquals(LocalDateTime.of(2026, 9, 7, 7, 0), read("alle 7"))
    assertEquals(LocalDateTime.of(2026, 9, 7, 0, 0), read("mezzanotte"))
    assertEquals(LocalDateTime.of(2026, 9, 12, 8, 30), read("2026-09-12 08:30"))
    assertEquals(LocalDateTime.of(2026, 9, 7, 9, 0), read("lunedi'"))
  }

  @Test
  fun `le etichette portano il giorno della settimana`() {
    assertEquals("2026-09-06 (dom)", Dates.label(today))
    assertEquals("2026-09-06 (dom) 16:40", Dates.label(LocalDateTime.of(2026, 9, 6, 16, 40)))
  }

  @Test
  fun `il testo si normalizza e si confronta per prefissi di parola`() {
    assertEquals("citta di castello", Text.normalize("Città di Castello!"))
    assertEquals(true, Text.matches("cast", "Città di Castello"))
    assertEquals(2, Text.score("bar scuola", "la circolare del bar della scuola"))
  }
}
