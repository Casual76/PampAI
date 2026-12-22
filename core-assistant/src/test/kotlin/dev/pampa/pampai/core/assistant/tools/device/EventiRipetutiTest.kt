package dev.pampa.pampai.core.assistant.tools.device

import android.app.Application
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.receipts.CalendarReceipts
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** Gli eventi che si ripetono: si tocca una data sola, o tutte solo se chiesto. E gli eventi di piu' giorni. Dati inventati. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EventiRipetutiTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val rome: ZoneId = ZoneId.of("Europe/Rome")
  private val asked = mutableListOf<Pair<String, String>>()
  private lateinit var calendar: SeriesCalendar

  private fun context(
    zone: ZoneId = rome,
    now: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0),
    granted: Boolean = true,
    answer: ToolOutput? = null,
  ): PampaiToolContext {
    val permissions = mockk<PermissionGate>()
    coEvery { permissions.ensure(any(), *anyVararg()) } returns granted
    every { permissions.missingText(any()) } returns "manca il permesso"
    return mockk(relaxed = true) {
      every { this@mockk.app } returns this@EventiRipetutiTest.app
      every { this@mockk.zone } returns zone
      every { this@mockk.now } returns { now.atZone(zone).toInstant().toEpochMilli() }
      every { this@mockk.today } returns now.toLocalDate()
      every { this@mockk.nowDateTime } returns now
      every { this@mockk.actionsEnabled } returns true
      every { this@mockk.permissions } returns permissions
      every { requireActions() } returns null
      coEvery { confirm(any(), any(), any()) } answers {
        asked += firstArg<String>() to listOfNotNull(secondArg<String>(), thirdArg<String?>()).joinToString(" ")
        answer
      }
    }
  }

  /**
   * Il calendario di Android nelle parti che contano: una serie e' una riga sola, una data cambiata e' una riga nuova che
   * prende il posto dell'originale, e le regole di `CONTENT_EXCEPTION_URI` (solo certi campi, mai DTEND, solo su una serie).
   */
  private class SeriesCalendar : ContentProvider() {
    val rows = linkedMapOf<Long, ContentValues>()
    val starts = mutableMapOf<Long, List<Long>>()
    val writes = mutableListOf<String>()
    var refusal: String? = null
    private var next = 900L

    fun series(id: Long, starts: List<Long>, millis: Long, allDay: Boolean = false, zone: String = "Europe/Rome", rule: String = "FREQ=WEEKLY;COUNT=${starts.size}", extra: ContentValues.() -> Unit = {}) {
      this.starts[id] = starts
      rows[id] = ContentValues().apply {
        put(Events.TITLE, "Lezione di prova"); put(Events.DTSTART, starts.first()); put(Events.DURATION, "P${millis / 1000}S"); put(Events.RRULE, rule)
        put(Events.ALL_DAY, if (allDay) 1 else 0); put(Events.EVENT_TIMEZONE, zone); put(Events.STATUS, 1); put(Events.DELETED, 0); extra()
      }
    }

    fun millisOf(row: ContentValues): Long = row.getAsLong(Events.DTEND)?.let { it - row.getAsLong(Events.DTSTART) } ?: (row.getAsString(Events.DURATION).filter { it.isDigit() }.toLong() * if (row.getAsString(Events.DURATION).endsWith("D")) 86_400_000L else 1_000L)

    /** Le date visibili nel calendario: id, inizio, fine. */
    fun visible(): List<Triple<Long, Long, Long>> = rows.filterValues { it.getAsInteger(Events.DELETED) != 1 && it.getAsInteger(Events.STATUS) != Events.STATUS_CANCELED }.flatMap { (id, row) ->
      val replaced = rows.values.filter { it.getAsLong(Events.ORIGINAL_ID) == id && it.getAsInteger(Events.DELETED) != 1 }.map { it.getAsLong(Events.ORIGINAL_INSTANCE_TIME) }
      (starts[id] ?: listOf(row.getAsLong(Events.DTSTART))).filter { it !in replaced }.map { Triple(id, it, it + millisOf(row)) }
    }.sortedBy { it.second }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
      writes += "insert $uri"
      if (!uri.toString().startsWith(Events.CONTENT_EXCEPTION_URI.toString())) {
        rows[next] = ContentValues(values).apply { put(Events.DELETED, 0) }
        return ContentUris.withAppendedId(uri, next++)
      }
      when (refusal) {
        "nullo" -> return null
        "argomento" -> throw IllegalArgumentException("no")
        "permesso" -> throw SecurityException("no")
        "guasto" -> throw IllegalStateException("no")
      }
      val seriesId = ContentUris.parseId(uri)
      val series = rows[seriesId] ?: return null
      val given = values!!
      require(Events.ORIGINAL_INSTANCE_TIME in given.keySet()) { "Exceptions must specify ORIGINAL_INSTANCE_TIME" }
      require(ALLOWED.containsAll(given.keySet())) { "vietato in un'eccezione: ${given.keySet() - ALLOWED}" }
      if (series.getAsString(Events.RRULE) == null || series.getAsLong(Events.ORIGINAL_ID) != null) return null
      val row = ContentValues(series).apply { putAll(given) }
      val start = given.getAsLong(Events.DTSTART) ?: given.getAsLong(Events.ORIGINAL_INSTANCE_TIME)
      val length = millisOf(ContentValues(row).apply { remove(Events.DTEND) })
      row.put(Events.DTSTART, start); row.put(Events.DTEND, start + length); row.put(Events.ORIGINAL_ID, seriesId)
      row.put(Events.ORIGINAL_ALL_DAY, series.getAsInteger(Events.ALL_DAY)); row.remove(Events.RRULE); row.remove(Events.DURATION)
      rows[next] = row
      return ContentUris.withAppendedId(uri, next++)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
      writes += "update $uri"
      val row = rows[ContentUris.parseId(uri)] ?: return 0
      require(row.getAsString(Events.RRULE) == null || Events.DTEND !in values!!.keySet()) { "una serie non ha DTEND" }
      row.putAll(values)
      return 1
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
      writes += "delete $uri"
      return if (rows.remove(ContentUris.parseId(uri)) != null) 1 else 0
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
      val cols = projection!!
      val cursor = MatrixCursor(cols)
      when {
        uri == CalendarContract.Calendars.CONTENT_URI -> cursor.addRow(cols.map { if (it == CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL) CalendarContract.Calendars.CAL_ACCESS_OWNER else 1 })
        uri.toString().startsWith(Instances.CONTENT_URI.toString()) -> {
          val (from, to) = uri.pathSegments.takeLast(2).map { it.toLong() }
          visible().filter { (_, begin, end) -> begin <= to && end >= from }.forEach { (id, begin, end) ->
            cursor.addRow(cols.map { when (it) {
              Instances.EVENT_ID -> id
              Instances.BEGIN -> begin
              Instances.END -> end
              else -> rows[id]!!.getAsString(it)
            } })
          }
        }
        uri == Events.CONTENT_URI -> rows.filterValues { it.getAsString(Events.ORIGINAL_ID) == selectionArgs!!.single() }.keys.forEach { id -> cursor.addRow(cols.map { id }) }
        else -> rows[ContentUris.parseId(uri)]?.let { row -> cursor.addRow(cols.map { row.getAsString(it) }) }
      }
      return cursor
    }

    private companion object {
      val ALLOWED = setOf(Events.TITLE, Events.EVENT_LOCATION, Events.DTSTART, Events.DURATION, Events.STATUS, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.ORIGINAL_INSTANCE_TIME)
    }
  }

  private fun at(text: String, zone: ZoneId = rome): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
  private fun utc(day: String): Long = LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
  private fun weekly(first: String, count: Int, zone: ZoneId = rome): List<Long> = (0L until count).map { ZonedDateTime.of(LocalDateTime.parse(first), zone).plusWeeks(it).toInstant().toEpochMilli() }
  private fun args(vararg pairs: Pair<String, Any>) = JsonObject(pairs.associate { (key, value) -> key to when (value) { is Number -> JsonPrimitive(value); is Boolean -> JsonPrimitive(value); else -> JsonPrimitive(value.toString()) } })
  private fun delete(ctx: PampaiToolContext, vararg pairs: Pair<String, Any>) = runBlocking { EventoEliminaTool().run(args(*pairs), ctx) }
  private fun modify(ctx: PampaiToolContext, vararg pairs: Pair<String, Any>) = runBlocking { EventoModificaTool().run(args(*pairs), ctx) }
  private fun assertUntouched(out: ToolOutput) {
    assertTrue("deve essere un errore: ${out.text}", out.text.startsWith("errore"))
    assertEquals("scritture nel calendario", emptyList<String>(), calendar.writes)
  }

  private val hour = 3_600_000L
  private val lessons = weekly("2026-12-22T17:00", 4)

  @Before fun setUp() {
    calendar = SeriesCalendar()
    calendar.series(77L, lessons, hour)
    ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, calendar)
  }

  @Test fun listSaysItRepeats() = runBlocking {
    val text = EventiCalendarioTool().run(args("da" to "domani", "a" to "domani"), context()).text
    assertTrue(text, text.contains("#77 2026-12-22 (mar) 17:00–18:00 · Lezione di prova · si ripete"))
  }

  @Test fun deletesOnlyTheRequestedDate() {
    for ((index, day) in listOf("2026-12-22", "2026-12-29 (mar)", "2027-01-12").withIndex()) {
      setUp()
      asked.clear()
      val out = delete(context(), "id" to 77, "data" to day)
      val removed = lessons[listOf(0, 1, 3)[index]]
      assertEquals("$day: restano le altre", lessons - removed, calendar.visible().map { it.second })
      assertTrue("la serie resta", 77L in calendar.rows)
      assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
      assertTrue(out.text, out.text.contains("solo la data ${day.take(10)}") && out.text.contains("le altre restano"))
      assertNull("nessuna scheda per una data tolta", out.result?.card)
      assertTrue(asked.single().second, asked.single().second.contains("solo di") && asked.single().second.contains("le altre date restano"))
    }
  }

  @Test fun deleteReceiptIsConfirmedAgainLater() {
    val out = delete(context(), "id" to 77, "data" to "2026-12-22")
    val id = out.result!!.entities.single().id.toLong()
    assertFalse("la ricevuta non porta alla serie", id == 77L)
    val again = runBlocking { CalendarReceipts.verify(app, id, deleted = true) }
    assertEquals(ToolOutcome.COMPLETED, again.result?.outcome)
    assertTrue(again.text, again.text.contains("solo la data 2026-12-22"))
  }

  @Test fun missingOrWrongDateTouchesNothing() {
    val ctx = context()
    assertUntouched(delete(ctx, "id" to 77))
    assertUntouched(delete(ctx, "id" to 77, "data" to "2026-12-23"))
    assertUntouched(delete(ctx, "id" to 77, "data" to "boh"))
    assertUntouched(delete(ctx, "id" to 77, "data" to "2026-12-22 08:00"))
    assertUntouched(delete(ctx, "id" to 77, "data" to "2026-12-22", "tutta_la_serie" to true))
    assertUntouched(modify(ctx, "id" to 77, "titolo" to "Altro"))
    assertUntouched(modify(ctx, "id" to 77, "titolo" to "Altro", "data" to "2027-01-19"))
    assertUntouched(modify(ctx, "id" to 5, "titolo" to "Altro"))
    assertTrue("nessuna conferma per una richiesta incompleta", asked.isEmpty())
  }

  @Test fun wholeSeriesOnlyWhenAskedAndSaidClearly() {
    val out = delete(context(), "id" to 77, "tutta_la_serie" to true)
    assertTrue(calendar.visible().isEmpty())
    assertTrue(asked.single().second, asked.single().second.contains("TUTTE le date") && asked.single().second.contains("Si ripete"))
    assertTrue(out.text, out.text.contains("tutta la serie"))
  }

  @Test fun refusedByTheCalendarNeverFallsBackToTheSeries() {
    for (reason in listOf("nullo", "argomento", "permesso")) {
      setUp()
      calendar.refusal = reason
      for (out in listOf(delete(context(), "id" to 77, "data" to "2026-12-22"), modify(context(), "id" to 77, "data" to "2026-12-22", "titolo" to "Altro"))) {
        assertTrue("$reason: ${out.text}", out.text.startsWith("errore") && out.text.contains("solo quella data"))
      }
      assertEquals(reason, lessons, calendar.visible().map { it.second })
      assertTrue("$reason: ${calendar.writes}", calendar.writes.all { it.startsWith("insert ${Events.CONTENT_EXCEPTION_URI}") })
    }
    setUp()
    calendar.refusal = "guasto"
    assertEquals(ToolOutcome.UNCERTAIN, delete(context(), "id" to 77, "data" to "2026-12-22").result?.outcome)
    assertEquals(lessons, calendar.visible().map { it.second })
  }

  @Test fun deniedPermissionOrConfirmationTouchesNothing() {
    delete(context(granted = false), "id" to 77, "data" to "2026-12-22")
    modify(context(granted = false), "id" to 77, "data" to "2026-12-22", "titolo" to "Altro")
    assertTrue(asked.isEmpty())
    delete(context(answer = ToolOutput("no")), "id" to 77, "data" to "2026-12-22")
    delete(context(answer = ToolOutput("no")), "id" to 77, "tutta_la_serie" to true)
    modify(context(answer = ToolOutput("no")), "id" to 77, "data" to "2026-12-22", "titolo" to "Altro")
    assertEquals(3, asked.size)
    assertEquals(emptyList<String>(), calendar.writes)
  }

  @Test fun titleAndPlaceChangeOnOneDate() {
    val out = modify(context(), "id" to 77, "data" to "2026-12-29", "titolo" to "Lezione spostata", "luogo" to "Aula finta")
    assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
    assertTrue(out.text, out.text.contains("solo la data 2026-12-29"))
    assertEquals("Lezione di prova", calendar.rows[77L]!!.getAsString(Events.TITLE))
    val changed = calendar.rows.values.single { it.getAsLong(Events.ORIGINAL_ID) == 77L }
    assertEquals("Lezione spostata", changed.getAsString(Events.TITLE))
    assertEquals("Aula finta", changed.getAsString(Events.EVENT_LOCATION))
    assertEquals("resta confermato, non provvisorio", Events.STATUS_CONFIRMED, changed.getAsInteger(Events.STATUS))
    assertEquals("stesse date", lessons, calendar.visible().map { it.second })
  }

  @Test fun movingOneDateKeepsDayAndLength() {
    val out = modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18")
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    assertEquals(listOf(at("2026-12-22T18:00") to at("2026-12-22T19:00")) + lessons.drop(1).map { it to it + hour }, calendar.visible().map { it.second to it.third })
    setUp()
    modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "2026-12-23 18:30", "durata_minuti" to 90)
    assertTrue(calendar.visible().any { it.second == at("2026-12-23T18:30") && it.third == at("2026-12-23T20:00") })
    assertEquals(4, calendar.visible().size)
    setUp()
    modify(context(), "id" to 77, "data" to "2026-12-22", "durata_minuti" to 30)
    assertEquals(at("2026-12-22T17:30"), calendar.visible().first().third)
  }

  @Test fun aDateAlreadyChangedIsCanceledSoTheOriginalDoesNotComeBack() {
    modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18")
    val changed = calendar.rows.keys.last()
    val out = delete(context(), "id" to changed.toInt())
    assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
    assertEquals(lessons.drop(1), calendar.visible().map { it.second })
    calendar.writes.clear()
    assertUntouched(delete(context(), "id" to changed.toInt()))
  }

  /** Il 28 marzo 2027 si passa all'ora legale: le 17 di prima e di dopo non distano 7 giorni esatti. */
  @Test fun daylightSavingKeepsTheWallClock() {
    val dates = weekly("2027-03-23T17:00", 3)
    calendar.series(80L, dates, hour)
    val ctx = context(now = LocalDateTime.of(2027, 3, 20, 9, 0))
    modify(ctx, "id" to 80, "data" to "2027-03-30", "inizio" to "alle 18")
    assertEquals(listOf(dates[0], at("2027-03-30T18:00"), dates[2]), calendar.visible().filter { it.second > at("2027-02-01T00:00") }.map { it.second })
    delete(ctx, "id" to 80, "data" to "2027-04-06")
    assertEquals(2, calendar.visible().count { it.second > at("2027-02-01T00:00") })
  }

  /** Le 20 di New York sono le 2 del giorno dopo a Roma: conta il giorno che la persona vede. */
  @Test fun anotherTimeZoneUsesTheDateShown() {
    val york = ZoneId.of("America/New_York")
    val dates = weekly("2026-12-22T20:00", 3, york)
    calendar.series(81L, dates, hour, zone = york.id)
    assertUntouched(delete(context(), "id" to 81, "data" to "2026-12-22"))
    delete(context(), "id" to 81, "data" to "2026-12-23")
    assertEquals(dates.drop(1), calendar.visible().filter { it.first == 81L }.map { it.second })
  }

  @Test fun allDaySeriesWorksOnEverySideOfUtc() {
    val days = listOf("2026-12-22", "2026-12-29", "2027-01-05")
    for (zone in listOf(rome, ZoneId.of("America/New_York"), ZoneId.of("Pacific/Auckland"))) {
      calendar.series(82L, days.map(::utc), 86_400_000L, allDay = true, zone = "UTC")
      calendar.rows.keys.removeAll { it >= 900L }
      delete(context(zone), "id" to 82, "data" to "2026-12-29")
      assertEquals(zone.id, listOf(utc(days[0]), utc(days[2])), calendar.visible().filter { it.first == 82L }.map { it.second })
      modify(context(zone), "id" to 82, "data" to "2027-01-05", "inizio" to "2027-01-07")
      assertTrue(zone.id, calendar.visible().any { it.first >= 900L && it.second == utc("2027-01-07") && it.third == utc("2027-01-08") })
    }
  }

  @Test fun twoOnTheSameDayAsksWhich() {
    calendar.series(83L, listOf(at("2026-12-22T09:00"), at("2026-12-22T15:00")), hour)
    val out = delete(context(), "id" to 83, "data" to "2026-12-22")
    assertUntouched(out)
    assertTrue(out.text, out.text.contains("09:00, 15:00"))
    delete(context(), "id" to 83, "data" to "2026-12-22 15:00")
    assertEquals(listOf(at("2026-12-22T09:00")), calendar.visible().filter { it.first == 83L }.map { it.second })
  }

  @Test fun wholeSeriesChangesTheHourNotTheDay() {
    calendar.series(84L, lessons, hour, rule = "FREQ=WEEKLY;UNTIL=20270112T160000Z")
    assertUntouched(modify(context(), "id" to 84, "tutta_la_serie" to true, "inizio" to "2026-12-24 18:00"))
    assertUntouched(modify(context(), "id" to 84, "tutta_la_serie" to true, "inizio" to "mercoledì"))
    val out = modify(context(), "id" to 84, "tutta_la_serie" to true, "inizio" to "alle 18", "durata_minuti" to 90)
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    val row = calendar.rows[84L]!!
    assertEquals(at("2026-12-22T18:00"), row.getAsLong(Events.DTSTART))
    assertEquals("P5400S", row.getAsString(Events.DURATION))
    assertEquals("l'ultima data resta", "FREQ=WEEKLY;UNTIL=20270112T170000Z", row.getAsString(Events.RRULE))
    assertEquals("la fiducia in «evento_modifica» non basta per tutte le date", "evento_modifica_serie", asked.single().first)
    assertTrue(asked.single().second, asked.single().second.contains("TUTTE le date") && asked.single().second.contains("Si ripete"))
    assertTrue(out.text, out.text.contains("tutta la serie"))
  }

  @Test fun wholeSeriesWithSpecialDatesDoesNotMove() {
    delete(context(), "id" to 77, "data" to "2026-12-22")
    calendar.writes.clear()
    assertUntouched(modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18"))
    assertEquals(ToolOutcome.COMPLETED, modify(context(), "id" to 77, "tutta_la_serie" to true, "titolo" to "Nuovo titolo").result?.outcome)
  }

  @Test fun ordinaryEventStillWorksWithoutADate() {
    calendar.rows[10L] = ContentValues().apply { put(Events.TITLE, "Dentista finto"); put(Events.DTSTART, at("2026-12-23T15:00")); put(Events.DTEND, at("2026-12-23T16:00")); put(Events.ALL_DAY, 0); put(Events.EVENT_TIMEZONE, rome.id); put(Events.DELETED, 0) }
    assertUntouched(delete(context(), "id" to 10, "data" to "2026-12-24"))
    modify(context(), "id" to 10, "inizio" to "alle 17")
    assertEquals("l'ora cambia, il giorno resta", at("2026-12-23T17:00") to at("2026-12-23T18:00"), calendar.visible().single { it.first == 10L }.let { it.second to it.third })
    val out = delete(context(), "id" to 10)
    assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
    assertFalse(out.text, out.text.contains("serie") || out.text.contains("solo la data"))
  }

  // Le ferie di piu' giorni.

  private fun create(vararg pairs: Pair<String, Any>) = runBlocking { EventoCreaTool().run(args("titolo" to "Ferie di prova", *pairs), context()) }
  private fun created(): ContentValues = calendar.rows.entries.last { it.key >= 900L }.value

  @Test fun holidaysCoverEveryDay() {
    create("inizio" to "2027-01-02", "fine" to "2027-01-06")
    assertEquals(utc("2027-01-02") to utc("2027-01-07"), created().getAsLong(Events.DTSTART) to created().getAsLong(Events.DTEND))
    assertTrue(asked.single().second, asked.single().second.contains("dal 2 gennaio 2027 al 6 gennaio 2027"))
    // A cavallo dell'ora legale i giorni restano giorni.
    create("inizio" to "27/03/2027", "fine" to "29/03/2027")
    assertEquals(3 * 86_400_000L, created().getAsLong(Events.DTEND) - created().getAsLong(Events.DTSTART))
    create("inizio" to "8 gennaio", "fine" to "11 gennaio")
    assertTrue(asked.last().second, asked.last().second.contains("dall'8 gennaio 2027 all'11 gennaio 2027"))
    create("inizio" to "2027-01-02", "fine" to "mercoledì")
    assertEquals(utc("2027-01-07"), created().getAsLong(Events.DTEND))
    create("inizio" to "2027-01-02")
    assertEquals(86_400_000L, created().getAsLong(Events.DTEND) - created().getAsLong(Events.DTSTART))
  }

  @Test fun endBeforeStartOrHalfTimesAreErrors() {
    assertUntouched(create("inizio" to "2027-01-06", "fine" to "2027-01-02"))
    assertUntouched(create("inizio" to "2027-01-02", "fine" to "2027-01-06 18:00"))
    assertUntouched(create("inizio" to "2027-01-02 15:00", "fine" to "2027-01-06"))
    assertUntouched(create("inizio" to "2027-01-02 15:00", "fine" to "2027-01-02 14:00"))
    assertUntouched(create("inizio" to "2027-01-02", "fine" to "boh"))
    assertUntouched(create("inizio" to "venerdì sera"))
    assertTrue(asked.isEmpty())
  }

  @Test fun timedEventsKeepTheirEnd() {
    create("inizio" to "2027-01-02 15:00", "fine" to "alle 17")
    assertEquals(at("2027-01-02T17:00"), created().getAsLong(Events.DTEND))
    assertTrue(asked.last().second, asked.last().second.contains("sabato 2 gennaio 2027, 15:00–17:00"))
    create("inizio" to "2027-01-02 22:00", "fine" to "2027-01-03 02:00")
    assertTrue(asked.last().second, asked.last().second.contains("dal 2 gennaio 2027 alle 22:00 al 3 gennaio 2027 alle 02:00"))
  }
}
