package dev.pampa.pampai.core.assistant.tools.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DurationsTest {

  @Test
  fun parsesSpokenDurations() {
    assertEquals(600, Durations.parseSeconds("10 minuti"))
    assertEquals(5400, Durations.parseSeconds("1 ora e 30"))
    assertEquals(5400, Durations.parseSeconds("un'ora e mezza"))
    assertEquals(45, Durations.parseSeconds("45 secondi"))
    assertEquals(90, Durations.parseSeconds("1:30"))
    assertEquals(5400, Durations.parseSeconds("1:30:00"))
    assertEquals(1800, Durations.parseSeconds("mezz'ora"))
    assertEquals(300, Durations.parseSeconds("5"))
    assertNull(Durations.parseSeconds("presto"))
  }

  /** Un pezzo che non si capisce non si butta via: «1,5 ore» non sono 5 ore, «2 giorni e 3 ore» non sono 3. */
  @Test
  fun nothingIsDroppedInSilence() {
    val read = mapOf(
      "1,5 ore" to 5_400, "1.5 ore" to 5_400, "2,5 minuti" to 150, "un'ora e mezzo" to 5_400, "un’ora e mezza" to 5_400, "un minuto e mezzo" to 90, "mezza ora" to 1_800, "1 ora e 10 minuti e 5 secondi" to 4_205,
      "2 h e 15 minuti" to 8_100, "1 ora 20 minuti" to 4_800, "10 minuti, 30 secondi" to 630, "90 sec" to 90, "45 min" to 2_700, "0:45" to 45,
    )
    assertEquals(read, read.mapValues { Durations.parseSeconds(it.key) })
    for (bad in listOf("2 giorni e 3 ore", "10 minuti e boh", "5 o 10 minuti", "un quarto d'ora", "10m30s", "1.000 secondi", "1:75", "-5", "10 minuti e 5", "tra 10 minuti", "")) assertNull(bad, Durations.parseSeconds(bad))
  }

  @Test
  fun labelsReadNaturally() {
    assertEquals("10 minuti", Durations.label(600))
    assertEquals("1 ora e 30 minuti", Durations.label(5400))
    assertEquals("1 minuto e 5 secondi", Durations.label(65))
  }
}
