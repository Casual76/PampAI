package dev.pampa.pampai.core.assistant.chat

import dev.pampa.pampai.core.assistant.chat.Greetings.Band
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GreetingsTest {

  @Test
  fun ogniOraDelGiornoCadeInUnaFascia() {
    val bands = (0..23).map { Greetings.band(it) }
    assertEquals(24, bands.size)
    assertEquals(Band.NOTTE, Greetings.band(0))
    assertEquals(Band.NOTTE, Greetings.band(4))
    assertEquals(Band.MATTINA, Greetings.band(5))
    assertEquals(Band.MATTINA, Greetings.band(11))
    assertEquals(Band.MEZZOGIORNO, Greetings.band(12))
    assertEquals(Band.POMERIGGIO, Greetings.band(14))
    assertEquals(Band.POMERIGGIO, Greetings.band(18))
    assertEquals(Band.SERA, Greetings.band(19))
    assertEquals(Band.SERA, Greetings.band(22))
    assertEquals(Band.NOTTE, Greetings.band(23))
  }

  @Test
  fun ogniFasciaHaPiuDiUnaFrase() {
    Band.entries.forEach { band ->
      val lines = Greetings.lines(band)
      assertTrue("$band ha una sola frase", lines.size >= 3)
      assertEquals("$band ha frasi ripetute", lines.size, lines.toSet().size)
      assertTrue("$band ha una frase vuota", lines.none { it.isBlank() })
    }
  }

  @Test
  fun laSceltaGiraSuTutteLeFrasiEnonEsceMaiDallaFascia() {
    val mattina = Greetings.lines(Band.MATTINA)
    val viste = (0L until 40L).map { Greetings.greeting(9, it) }.toSet()
    assertEquals(mattina.toSet(), viste)
  }

  @Test
  fun unSemeNegativoNonFaEsplodereNiente() {
    assertTrue(Greetings.greeting(21, -7L) in Greetings.lines(Band.SERA))
    assertTrue(Greetings.greeting(2, Long.MIN_VALUE) in Greetings.lines(Band.NOTTE))
  }

  /** F12.pampai.6b3 (§ 9.2.1) · Per ogni fascia: due generali, quello delle app, e «Riprendi» solo con una chat da riprendere. */
  @Test
  fun paginaVuotaDueGeneraliAppERiprendi() {
    Band.entries.forEach { band ->
      val general = Greetings.general(band)
      assertEquals("$band: due generali", 2, general.size)
      assertEquals(
        general.map { EmptySuggestion.Ask(it) } + EmptySuggestion.Ask(Greetings.NO_APPS_SUGGESTION),
        Greetings.emptyPage(band, emptyList(), hasLastChat = false),
      )
      val withLast = Greetings.emptyPage(band, listOf("bus"), hasLastChat = true)
      assertEquals(4, withLast.size)
      assertEquals(EmptySuggestion.Ask("Quando passa il prossimo autobus?"), withLast[2])
      assertEquals(EmptySuggestion.ResumeLast, withLast.last())
      assertEquals("Riprendi l'ultima chat", withLast.last().label)
    }
  }

  /** § 4 · Lo spunto delle app: il primo dominio collegato nell'ordine fisso, qualunque sia l'ordine dei cataloghi. */
  @Test
  fun lAppSegueLOrdineDeiDomini() {
    val order = listOf("meteo", "cv", "bus", "mail", "fy", "notes", "archive")
    assertEquals(order, Greetings.APP_SUGGESTIONS.map { it.first })
    Greetings.APP_SUGGESTIONS.forEach { (domain, text) -> assertEquals(text, Greetings.fromApps(listOf(domain))) }
    assertEquals("Che tempo fa domani?", Greetings.fromApps(order.reversed()))
    assertEquals("Cosa ho di compiti per domani?", Greetings.fromApps(listOf("archive", "store", "cv")))
    assertEquals("solo app senza spunto", Greetings.NO_APPS_SUGGESTION, Greetings.fromApps(listOf("store", "convert")))
  }

  /** § 4 · Niente frase che presume il genere, e niente titoli ne' ricordi: le frasi sono fisse. */
  @Test
  fun nessunaFraseConSveglio() {
    Band.entries.forEach { band ->
      assertTrue(Greetings.lines(band).none { "sveglio" in it.lowercase() })
      assertTrue(Greetings.general(band).none { "sveglio" in it.lowercase() })
    }
    assertTrue("Ancora in piedi? Dimmi pure." in Greetings.lines(Band.NOTTE))
  }
}
