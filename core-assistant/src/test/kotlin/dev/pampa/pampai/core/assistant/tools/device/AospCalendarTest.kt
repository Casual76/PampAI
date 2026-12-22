package dev.pampa.pampai.core.assistant.tools.device

import android.content.ContentUris
import android.content.ContentValues
import android.provider.CalendarContract.Events
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il calendario finto contro quello **vero** di Android 17: le stesse scritture provate sull'emulatore il 22/12/2026 (una serie
 * settimanale di 5 date, dal 4 gennaio 2027 alle 10 di Roma), con lo stesso risultato. Se una di queste cade, le prove sugli
 * eventi ripetuti non dicono piu' niente di vero.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AospCalendarTest {
  private val first = 1_799_053_200_000L
  private val week = 604_800_000L
  private val hour = 3_600_000L
  private val weeks = (0L..4L).map { first + it * week }

  private fun calendar(synced: Boolean) = AospCalendar().apply {
    series(1L, weeks, hour, syncId = if (synced) "finto-1" else null, account = "LOCAL")
    table()
  }

  private fun AospCalendar.write(vararg values: Pair<String, Any?>) =
    update(ContentUris.withAppendedId(Events.CONTENT_URI, 1L), content(*values), null, null)

  private fun AospCalendar.exception(vararg values: Pair<String, Any?>) =
    ContentUris.parseId(insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, 1L), content(*values))!!)

  private fun content(vararg values: Pair<String, Any?>) = ContentValues().apply { values.forEach { (key, value) -> if (value == null) putNull(key) else put(key, value.toString()) } }
  private fun AospCalendar.shown() = table().map { it.second to it.third }
  private fun dates(starts: List<Long>, length: Long = hour) = starts.map { it to it + length }
  private val rule = arrayOf<Pair<String, Any?>>(Events.DTSTART to first, Events.RRULE to "FREQ=WEEKLY;COUNT=5", Events.DURATION to "P3600S")

  @Test fun canceledExceptionOnAnUnsyncedSeriesLosesEveryDate() {
    val calendar = calendar(synced = false)
    val id = calendar.exception(Events.ORIGINAL_INSTANCE_TIME to weeks[1], Events.STATUS to 2)
    assertEquals("resta solo la riga annullata", listOf(Triple(id, weeks[1], weeks[1] + hour)), calendar.table())
  }

  @Test fun exceptionsOnASyncedSeriesAreRight() {
    val removed = calendar(synced = true).apply { exception(Events.ORIGINAL_INSTANCE_TIME to weeks[1], Events.STATUS to 2) }
    assertEquals(dates(weeks - weeks[1]), removed.shown())
    removed.exception(Events.ORIGINAL_INSTANCE_TIME to weeks[0], Events.STATUS to 2)
    assertEquals(dates(weeks.drop(2)), removed.shown())
    val moved = calendar(synced = true)
    val id = moved.exception(Events.ORIGINAL_INSTANCE_TIME to weeks[1], Events.DTSTART to weeks[1] + 2 * hour, Events.DURATION to "P3600S", Events.STATUS to 1)
    assertEquals(dates((weeks - weeks[1] + (weeks[1] + 2 * hour)).sorted()), moved.shown())
    moved.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), content(Events.STATUS to 2), null, null)
    assertEquals(dates(weeks - weeks[1]), moved.shown())
    val place = calendar(synced = true).apply { exception(Events.ORIGINAL_INSTANCE_TIME to weeks[1], Events.EVENT_LOCATION to "Aula", Events.STATUS to 1) }
    assertEquals(dates(weeks), place.shown())
  }

  @Test fun partialUpdatesOfASeries() {
    for (synced in listOf(false, true)) {
      assertEquals("solo l'inizio: una data sola, lunga zero", listOf(first + hour to first + hour), calendar(synced).apply { write(Events.DTSTART to first + hour) }.shown())
      assertEquals("solo la durata: resta quella vecchia", dates(weeks), calendar(synced).apply { write(Events.DURATION to "P7200S") }.shown())
      assertEquals("solo il titolo", dates(weeks), calendar(synced).apply { write(Events.TITLE to "Altro") }.shown())
      for (text in listOf("20270111T090000Z", "Europe/Rome;20270111T100000", "20270111T090000Z,20270125T090000Z")) {
        assertEquals("solo EXDATE: nessun effetto", dates(weeks), calendar(synced).apply { write(Events.EXDATE to text) }.shown())
      }
      assertEquals("inizio ed EXDATE senza regola: solo la prima", listOf(first), calendar(synced).apply { write(Events.DTSTART to first, Events.EXDATE to "20270111T090000Z") }.shown().map { it.first })
    }
  }

  @Test fun theWholeRuleWorks() {
    for (synced in listOf(false, true)) {
      val calendar = calendar(synced)
      calendar.write(*rule, Events.DTSTART to first + hour)
      assertEquals(dates(weeks.map { it + hour }), calendar.shown())
      calendar.write(*rule, Events.EXDATE to "20270111T090000Z,20270125T090000Z")
      assertEquals(dates(listOf(weeks[0], weeks[2], weeks[4])), calendar.shown())
      calendar.write(*rule, Events.EXDATE to null)
      assertEquals(dates(weeks), calendar.shown())
    }
  }

  @Test fun wholeDays() {
    val midnight = 1_799_020_800_000L
    val day = 86_400_000L
    val days = (0L..3L).map { midnight + it * week }
    val calendar = AospCalendar().apply { series(1L, days, day, allDay = true, zone = "UTC", syncId = null, account = "LOCAL"); table() }
    calendar.write(Events.DTSTART to midnight, Events.RRULE to "FREQ=WEEKLY;COUNT=4", Events.DURATION to "P1D", Events.ALL_DAY to 1, Events.EXDATE to "20270111T000000Z")
    assertEquals(dates(days - days[1], day), calendar.shown())
  }
}
