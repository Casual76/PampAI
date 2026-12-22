package dev.pampa.pampai.core.assistant.tools.device

import android.app.Application
import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.receipts.CalendarReceipts
import dev.pampa.pampai.core.assistant.tools.Dates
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
  private lateinit var calendar: AospCalendar

  private fun context(
    zone: ZoneId = rome,
    now: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0),
    granted: Boolean = true,
    answer: ToolOutput? = null,
    /** Che cosa succede mentre la domanda e' aperta: il numero dice quale domanda e' (da 1). */
    during: (Int) -> Unit = {},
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
        during(asked.size)
        answer
      }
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
    calendar = AospCalendar()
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
    // Copiata dall'elenco va bene; col giorno della settimana sbagliato no.
    setUp()
    assertUntouched(delete(context(), "id" to 77, "data" to "2026-12-29 (mer)"))
  }

  /** Le date come le stampano davvero l'elenco e le ricevute, date indietro allo strumento cosi' come sono. */
  @Test fun printedDatesAreReadBack() {
    val stamp = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2} \\([a-z]{3}\\)(?: [0-9]{2}:[0-9]{2})?")
    calendar.single(10L) { put(Events.TITLE, "Notte finta"); put(Events.DTSTART, at("2026-12-23T22:00")); put(Events.DTEND, at("2026-12-24T02:00")) }
    calendar.single(11L) { put(Events.TITLE, "Ferie finte"); put(Events.ALL_DAY, 1); put(Events.EVENT_TIMEZONE, "UTC"); put(Events.DTSTART, utc("2026-12-28")); put(Events.DTEND, utc("2026-12-31")) }
    val today = LocalDate.of(2026, 12, 21)
    val list = runBlocking { EventiCalendarioTool().run(args("da" to "2026-12-21", "a" to "2027-01-31"), context()) }
    val lines = list.text.lines().filter { it.contains("#") }
    val items = list.result!!.data!!["items"] as kotlinx.serialization.json.JsonArray
    assertEquals(6, lines.size)
    lines.zip(items).forEach { (line, item) ->
      val read = checkNotNull(Dates.moment(checkNotNull(stamp.find(line)) { line }.value, today)) { line }
      val begin = ((item as JsonObject)["begin"] as JsonPrimitive).content.toLong()
      assertEquals(line, begin, if (read.time == null) utc(read.date.toString()) else read.date!!.atTime(read.time).atZone(rome).toInstant().toEpochMilli())
      // Nella riga ogni altra data si rilegge, anche la fine.
      stamp.findAll(line).forEach { assertTrue(line, Dates.moment(it.value, today) != null) }
    }
    // L'elenco e' la domanda, la ricevuta la risposta: la data della riga cancella proprio quella lezione, e la ricevuta la ridice.
    val third = stamp.find(lines.last { it.contains("#77") })!!.value
    val out = delete(context(), "id" to 77, "data" to third)
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    assertEquals(lessons.dropLast(1), calendar.visible().filter { it.first == 77L }.map { it.second })
    assertEquals(out.text, LocalDate.parse(third.take(10)), Dates.moment(checkNotNull(stamp.find(out.text)) { out.text }.value, today)?.date)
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
    assertEquals("una serie sincronizzata resta, segnata come eliminata", 1, calendar.rows[77L]!!.getAsInteger(Events.DELETED))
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
    calendar.single(10L) { put(Events.TITLE, "Dentista finto"); put(Events.DTSTART, at("2026-12-23T15:00")); put(Events.DTEND, at("2026-12-23T16:00")) }
    assertUntouched(delete(context(), "id" to 10, "data" to "2026-12-24"))
    modify(context(), "id" to 10, "inizio" to "alle 17")
    assertEquals("l'ora cambia, il giorno resta", at("2026-12-23T17:00") to at("2026-12-23T18:00"), calendar.visible().single { it.first == 10L }.let { it.second to it.third })
    val out = delete(context(), "id" to 10)
    assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
    assertFalse(out.text, out.text.contains("serie") || out.text.contains("solo la data"))
  }

  // I calendari che stanno solo sul telefono, e il controllo dopo la scrittura.

  private fun local(id: Long = 77L, extra: ContentValues.() -> Unit = {}) = calendar.series(id, lessons, hour, syncId = null, account = CalendarContract.ACCOUNT_TYPE_LOCAL, extra = extra)

  /** Le date giuste adesso e anche dopo che Android le rifa' tutte: li' ricomparirebbero i fantasmi. */
  private fun assertDates(expected: List<Long>) {
    assertEquals("subito dopo", expected.sorted(), calendar.visible().map { it.second })
    calendar.expandAgain()
    assertEquals("dopo che Android rifa' le date", expected.sorted(), calendar.visible().map { it.second })
  }

  @Test fun phoneOnlySeriesLosesJustThatDate() {
    for ((index, day) in listOf("2026-12-22", "2026-12-29", "2027-01-12").withIndex()) {
      local()
      calendar.writes.clear()
      val out = delete(context(), "id" to 77, "data" to day)
      assertDates(lessons - lessons[listOf(0, 1, 3)[index]])
      assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
      assertTrue(out.text, out.text.contains("solo la data $day"))
      assertTrue("mai un'eccezione qui: ${calendar.writes}", calendar.writes.none { it.contains("exception") })
    }
  }

  @Test fun phoneOnlySeriesKeepsTheDatesAlreadyRemoved() {
    local { put(Events.EXDATE, "20261229T160000Z") }
    delete(context(), "id" to 77, "data" to "2027-01-05")
    assertDates(listOf(lessons[0], lessons[3]))
    // Un testo di prima col suo fuso davanti resta com'e'.
    local { put(Events.EXDATE, "Europe/Rome;20261229T170000") }
    delete(context(), "id" to 77, "data" to "2027-01-05")
    assertDates(listOf(lessons[0], lessons[3]))
    assertTrue(calendar.rows[77L]!!.getAsString(Events.EXDATE).startsWith("Europe/Rome;20261229T170000"))
  }

  @Test fun phoneOnlyAllDaySeries() {
    val days = listOf("2026-12-22", "2026-12-29", "2027-01-05").map(::utc)
    for (zone in listOf(rome, ZoneId.of("America/New_York"), ZoneId.of("Pacific/Auckland"))) {
      calendar.series(77L, days, 86_400_000L, allDay = true, zone = "UTC", syncId = null, account = CalendarContract.ACCOUNT_TYPE_LOCAL)
      val out = delete(context(zone), "id" to 77, "data" to "2026-12-29")
      assertEquals(zone.id + out.text, ToolOutcome.COMPLETED, out.result?.outcome)
      assertDates(listOf(days[0], days[2]))
    }
  }

  @Test fun phoneOnlyChangeCarriesEverythingAlong() {
    local {
      put(Events.DESCRIPTION, "portare il quaderno"); put(Events.AVAILABILITY, 1); put(Events.EVENT_LOCATION, "Aula finta"); put(Events.ACCESS_LEVEL, 2)
    }
    calendar.reminders += ContentValues().apply { put("event_id", 77L); put("minutes", 30); put("method", 1) }
    calendar.attendees += ContentValues().apply { put("event_id", 77L); put("attendeeName", "Persona Finta"); put("attendeeEmail", "finta@example.org") }
    val out = modify(context(), "id" to 77, "data" to "2026-12-29", "inizio" to "alle 18", "titolo" to "Lezione spostata")
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    assertTrue(out.text, out.text.contains("solo la data 2026-12-29"))
    assertDates(lessons - lessons[1] + at("2026-12-29T18:00"))
    val (id, moved) = calendar.rows.entries.single { it.key >= 900L }.toPair()
    assertEquals("Lezione spostata", moved.getAsString(Events.TITLE))
    assertEquals(at("2026-12-29T19:00"), moved.getAsLong(Events.DTEND))
    assertEquals("portare il quaderno", moved.getAsString(Events.DESCRIPTION))
    assertEquals("Aula finta", moved.getAsString(Events.EVENT_LOCATION))
    assertEquals(rome.id, moved.getAsString(Events.EVENT_TIMEZONE))
    assertEquals(1, moved.getAsInteger(Events.AVAILABILITY))
    assertEquals(2, moved.getAsInteger(Events.ACCESS_LEVEL))
    assertEquals(30, calendar.reminders.single { it.getAsLong("event_id") == id }.getAsInteger("minutes"))
    assertEquals("finta@example.org", calendar.attendees.single { it.getAsLong("event_id") == id }.getAsString("attendeeEmail"))
    assertEquals("gli avvisi della serie restano", 1, calendar.reminders.count { it.getAsLong("event_id") == 77L })
  }

  @Test fun phoneOnlyChangeThatWouldLoseSomethingIsRefused() {
    local()
    calendar.extended += ContentValues().apply { put("event_id", 77L); put("name", "dato di un'altra app") }
    val out = modify(context(), "id" to 77, "data" to "2026-12-29", "inizio" to "alle 18")
    assertUntouched(out)
    assertTrue(out.text, out.text.contains("app Calendario"))
    assertTrue("prima di chiedere conferma", asked.isEmpty())
  }

  @Test fun notYetSyncedSeriesWaits() {
    calendar.series(77L, lessons, hour, syncId = null, account = "com.google")
    for (out in listOf(delete(context(), "id" to 77, "data" to "2026-12-22"), modify(context(), "id" to 77, "data" to "2026-12-22", "titolo" to "Altro"))) {
      assertUntouched(out)
      assertTrue(out.text, out.text.contains("non e' ancora sincronizzato") && out.text.contains("riprova"))
    }
    assertTrue(asked.isEmpty())
  }

  /** Una data cambiata a parte da un'altra app in un calendario locale: anche solo ritoccarla rovina la serie. */
  @Test fun phoneOnlySeriesWithDetachedDatesIsLeftAlone() {
    local()
    calendar.single(60L) {
      put(Events.TITLE, "Lezione di prova"); put(Events.DTSTART, at("2026-12-29T19:00")); put(Events.DTEND, at("2026-12-29T20:00"))
      put(Events.ORIGINAL_ID, 77L); put(Events.ORIGINAL_INSTANCE_TIME, lessons[1]); put(Events.ACCOUNT_TYPE, "LOCAL")
    }
    assertUntouched(delete(context(), "id" to 60))
    assertUntouched(modify(context(), "id" to 60, "titolo" to "Altro"))
    assertUntouched(delete(context(), "id" to 77, "data" to "2026-12-22"))
    for (change in listOf("inizio" to "alle 18", "durata_minuti" to 90)) assertUntouched(modify(context(), "id" to 77, "tutta_la_serie" to true, change))
    // Il titolo invece non rifa' le date.
    val seen = calendar.visible()
    assertEquals(ToolOutcome.COMPLETED, modify(context(), "id" to 77, "tutta_la_serie" to true, "titolo" to "Altro").result?.outcome)
    assertEquals(seen, calendar.visible())
  }

  /** Su un calendario del telefono una data annullata da un'altra app resta fra le date di Android: la persona non la vede. */
  @Test fun canceledRowsAreNotDates() = runBlocking {
    local()
    calendar.single(60L) {
      put(Events.TITLE, "Data annullata"); put(Events.DTSTART, lessons[1]); put(Events.DTEND, lessons[1] + hour); put(Events.STATUS, 2)
      put(Events.ORIGINAL_ID, 77L); put(Events.ORIGINAL_INSTANCE_TIME, lessons[1]); put(Events.ACCOUNT_TYPE, "LOCAL")
    }
    val text = EventiCalendarioTool().run(args("da" to "2026-12-28", "a" to "2026-12-30"), context()).text
    assertFalse(text, text.contains("annullata"))
    assertTrue("in tabella c'e'", calendar.table().any { it.first == 60L })
  }

  @Test fun wholeSeriesKeepsEveryDateWithTheNewHourAndLength() {
    for (phoneOnly in listOf(false, true)) for ((label, change) in listOf("ora" to arrayOf<Pair<String, Any>>("inizio" to "alle 18"), "durata" to arrayOf<Pair<String, Any>>("durata_minuti" to 90))) {
      setUp()
      if (phoneOnly) local()
      calendar.visible()
      val out = modify(context(), "id" to 77, "tutta_la_serie" to true, *change)
      val moved = if (label == "ora") lessons.map { it + hour to it + 2 * hour } else lessons.map { it to it + 5_400_000L }
      assertEquals("locale=$phoneOnly $label: ${out.text}", moved, calendar.visible().map { it.second to it.third })
      calendar.expandAgain()
      assertEquals("locale=$phoneOnly $label, dopo", moved, calendar.visible().map { it.second to it.third })
      assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    }
  }

  @Test fun wholeSeriesLengthKeepsTheDatesTakenAwayAndTheChangedOnes() {
    local { put(Events.EXDATE, "20261229T160000Z") }
    modify(context(), "id" to 77, "tutta_la_serie" to true, "durata_minuti" to 90)
    assertDates(lessons - lessons[1])
    setUp()
    modify(context(), "id" to 77, "data" to "2026-12-29", "inizio" to "alle 19")
    val out = modify(context(), "id" to 77, "tutta_la_serie" to true, "durata_minuti" to 90)
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    assertDates(lessons - lessons[1] + at("2026-12-29T19:00"))
  }

  @Test fun seriesDamageIsUndoneOrSaid() {
    for (change in listOf("inizio" to "alle 18", "titolo" to "Altro")) {
      setUp()
      calendar.visible()
      var once = true
      calendar.damage = { if (once) { once = false; instances[77L] = instances[77L]!!.take(2) } }
      val out = modify(context(), "id" to 77, "tutta_la_serie" to true, change)
      assertEquals("titolo di prima", "Lezione di prova", calendar.rows[77L]!!.getAsString(Events.TITLE))
      if (change.first == "inizio") {
        assertTrue(out.text, out.text.startsWith("errore") && out.text.contains("rimesso tutto com'era"))
        assertDates(lessons)
      } else assertTrue("mai «fatto»: ${out.text}", out.result?.outcome == ToolOutcome.UNCERTAIN || out.text.startsWith("errore"))
    }
  }

  /** Una data cambiata a parte e gia' sul server resta visibile finche' non si sincronizza: non e' «tolta tutta la serie». */
  @Test fun deletingTheSeriesSaysWhatIsStillThere() {
    modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18")
    calendar.rows.values.last().put(Events._SYNC_ID, "sync-900")
    val out = delete(context(), "id" to 77, "tutta_la_serie" to true)
    assertEquals(out.text, ToolOutcome.UNCERTAIN, out.result?.outcome)
    assertTrue(out.text, out.text.contains("si vedono ancora"))
  }

  @Test fun damageIsUndoneAndNeverCalledDone() {
    for (phoneOnly in listOf(false, true)) for (change in listOf(false, true)) {
      setUp()
      if (phoneOnly) local()
      calendar.visible()
      var once = true
      calendar.damage = { if (once) { once = false; instances.remove(77L) } }
      val out = if (change) modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18") else delete(context(), "id" to 77, "data" to "2026-12-22")
      assertTrue("locale=$phoneOnly modifica=$change: ${out.text}", out.text.startsWith("errore") && out.text.contains("rimesso tutto com'era"))
      assertDates(lessons)
      assertEquals("nessuna riga in piu'", setOf(77L), calendar.rows.keys)
    }
  }

  @Test fun damageThatCannotBeUndoneIsSaid() {
    for (phoneOnly in listOf(false, true)) {
      setUp()
      if (phoneOnly) local()
      calendar.damage = { visible(); instances[77L] = listOf(lessons[3] to lessons[3] + hour) }
      val out = delete(context(), "id" to 77, "data" to "2026-12-22")
      assertEquals(out.text, ToolOutcome.UNCERTAIN, out.result?.outcome)
      assertTrue(out.text, out.text.contains("Controlla nell'app Calendario"))
    }
  }

  /** Se l'eccezione e' gia' arrivata al server, toglierla vorrebbe dire cancellare la data anche li'. */
  @Test fun anExceptionAlreadyOnTheServerIsNotDeleted() {
    calendar.visible()
    calendar.damage = { visible(); instances.remove(77L); rows[900L]?.put(Events._SYNC_ID, "sync-900") }
    val out = delete(context(), "id" to 77, "data" to "2026-12-22")
    assertEquals(ToolOutcome.UNCERTAIN, out.result?.outcome)
    assertTrue(calendar.writes.none { it.startsWith("delete") })
  }

  @Test fun changingADetachedDateChecksTheOthers() {
    modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18")
    val id = calendar.rows.keys.last().toInt()
    val moved = modify(context(), "id" to id, "inizio" to "alle 19")
    assertEquals(moved.text, ToolOutcome.COMPLETED, moved.result?.outcome)
    assertDates(lessons.drop(1) + at("2026-12-22T19:00"))
    var once = true
    calendar.damage = { if (once) { once = false; instances.remove(id.toLong()) } }
    val out = modify(context(), "id" to id, "inizio" to "alle 20")
    assertTrue(out.text, out.text.contains("rimesso tutto com'era"))
    assertDates(lessons.drop(1) + at("2026-12-22T19:00"))
    // Se a sparire sono le altre date, ritoccare questa non le riporta: allora si dice.
    calendar.damage = { instances.remove(77L) }
    val lost = delete(context(), "id" to id)
    assertEquals(lost.text, ToolOutcome.UNCERTAIN, lost.result?.outcome)
  }

  @Test fun yearlySeriesIsCheckedToo() {
    val birthdays = (0L..3L).map { ZonedDateTime.of(LocalDateTime.parse("2026-12-24T10:00"), rome).plusYears(it).toInstant().toEpochMilli() }
    calendar.series(70L, birthdays, hour, rule = "FREQ=YEARLY;COUNT=4")
    calendar.rows.remove(77L)
    assertEquals(ToolOutcome.COMPLETED, delete(context(), "id" to 70, "data" to "2026-12-24").result?.outcome)
    assertDates(birthdays.drop(1))
  }

  // Mentre la conferma e' aperta il calendario puo' cambiare (G2-1).

  private fun row(id: Long = 77L) = calendar.rows[id]!!
  private fun sync(change: ContentValues.() -> Unit) { row().change(); calendar.expandAgain() }

  @Test fun aDateRemovedMeanwhileStaysRemoved() {
    local()
    val out = delete(context(during = { sync { put(Events.EXDATE, "20261229T160000Z") } }), "id" to 77, "data" to "2026-12-22")
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    assertDates(lessons.drop(2))
    assertEquals("la domanda era ancora vera: una volta sola", 1, asked.size)
  }

  @Test fun aLengthChangedMeanwhileIsKept() {
    for (phoneOnly in listOf(false, true)) {
      setUp(); asked.clear()
      if (phoneOnly) local()
      val out = modify(context(during = { sync { put(Events.DURATION, "P7200S") } }), "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18")
      assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
      assertEquals(lessons.map { it + hour to it + 3 * hour }, calendar.visible().map { it.second to it.third })
    }
  }

  @Test fun aDifferentEventIsAskedAgain() {
    val renamed = delete(context(during = { if (it == 1) sync { put(Events.TITLE, "Esame finto") } }), "id" to 77, "tutta_la_serie" to true)
    assertEquals(2, asked.size)
    assertTrue(asked[1].second, asked[1].second.contains("Esame finto") && asked[1].second.contains("cambiato mentre aspettavo"))
    assertEquals(renamed.text, ToolOutcome.COMPLETED, renamed.result?.outcome)
    // Se al secondo giro la persona dice di no, non si tocca niente.
    setUp(); asked.clear()
    var no: ToolOutput? = null
    val ctx = context()
    coEvery { ctx.confirm(any(), any(), any()) } answers { asked += "" to ""; sync { put(Events.TITLE, "Esame finto") }; no.also { no = ToolOutput("no") } }
    delete(ctx, "id" to 77, "tutta_la_serie" to true)
    assertEquals(emptyList<String>(), calendar.writes)
    // Un evento che non si ripete vale lo stesso.
    setUp(); asked.clear()
    calendar.single(10L) { put(Events.TITLE, "Dentista finto"); put(Events.DTSTART, at("2026-12-23T15:00")); put(Events.DTEND, at("2026-12-23T16:00")) }
    delete(context(during = { if (it == 1) row(10L).apply { put(Events.DTSTART, at("2026-12-24T15:00")); put(Events.DTEND, at("2026-12-24T16:00")) } }), "id" to 10)
    assertTrue(asked[1].second, asked[1].second.contains("24 dicembre"))
  }

  @Test fun aDateThatIsGoneMeanwhileIsNotTouched() {
    for (phoneOnly in listOf(false, true)) {
      setUp(); if (phoneOnly) local()
      val out = modify(context(during = { sync { put(Events.EXDATE, "20261222T160000Z") } }), "id" to 77, "data" to "2026-12-22", "titolo" to "Altro")
      assertUntouched(out)
      assertTrue(out.text, out.text.contains("mentre aspettavo"))
      assertEquals("20261222T160000Z", row().getAsString(Events.EXDATE))
    }
    setUp()
    assertUntouched(delete(context(during = { sync { put(Events.DELETED, 1) } }), "id" to 77, "tutta_la_serie" to true))
  }

  @Test fun anEventThatNeverSettlesIsLeftAlone() {
    asked.clear()
    val out = delete(context(during = { sync { put(Events.TITLE, "Titolo $it") } }), "id" to 77, "tutta_la_serie" to true)
    assertUntouched(out)
    assertEquals(3, asked.size)
  }

  /** La serie arriva sul server mentre si aspetta: cambia il modo giusto di scrivere, e si usa quello nuovo. */
  @Test fun aSeriesSyncedMeanwhileUsesTheRightWay() {
    local()
    val out = delete(context(during = { sync { put(Events._SYNC_ID, "sync-77") } }), "id" to 77, "data" to "2026-12-22")
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    assertTrue(calendar.writes.toString(), calendar.writes.all { it.contains("exception") })
    assertDates(lessons.drop(1))
  }

  @Test fun anAlertAddedMeanwhileFollowsTheMovedDate() {
    local()
    val ctx = context(during = { if (it == 1) calendar.reminders += ContentValues().apply { put("event_id", 77L); put("minutes", 15); put("method", 1) } })
    val out = modify(ctx, "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18")
    assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
    assertEquals(15, calendar.reminders.single { it.getAsLong("event_id") >= 900L }.getAsInteger("minutes"))
  }

  /** Un attimo prima della scrittura, quando nessuna rilettura basta piu': decide la condizione nella scrittura. */
  @Test fun aChangeInTheLastInstantWins() {
    val attempts = listOf<Pair<Boolean, (PampaiToolContext) -> ToolOutput>>(
      true to { delete(it, "id" to 77, "data" to "2026-12-22") },
      true to { modify(it, "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18") },
      false to { delete(it, "id" to 77, "data" to "2026-12-22") },
      false to { modify(it, "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18") },
      false to { modify(it, "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18") },
      false to { modify(it, "id" to 77, "tutta_la_serie" to true, "titolo" to "Altro") },
      false to { delete(it, "id" to 77, "tutta_la_serie" to true) },
    )
    attempts.forEachIndexed { i, (phoneOnly, act) ->
      setUp(); if (phoneOnly) local()
      calendar.race = { rows[77L]!!.put(Events.EXDATE, "20270112T160000Z"); expandAgain() }
      val out = act(context())
      assertTrue("$i: ${out.text}", out.text.startsWith("errore") && out.text.contains("cambiato proprio adesso"))
      assertEquals("$i: il lavoro dell'altro resta", "20270112T160000Z", row().getAsString(Events.EXDATE))
      assertEquals("$i: nessuna riga in piu'", setOf(77L), calendar.rows.keys)
      assertEquals("$i", "Lezione di prova", row().getAsString(Events.TITLE))
      assertDates(lessons.dropLast(1))
    }
  }

  /** La serie tolta all'ultimo istante: niente si scrive, e il motivo e' quello vero. */
  @Test fun aSeriesDeletedInTheLastInstantSaysSo() {
    val attempts = listOf<(PampaiToolContext) -> ToolOutput>(
      { delete(it, "id" to 77, "data" to "2026-12-22") }, { modify(it, "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18") },
      { modify(it, "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18") }, { delete(it, "id" to 77, "tutta_la_serie" to true) },
    )
    for (phoneOnly in listOf(false, true)) for ((i, act) in attempts.withIndex()) {
      setUp(); if (phoneOnly) local()
      calendar.race = { rows[77L]!!.put(Events.DELETED, 1); expandAgain() }
      val out = act(context())
      assertTrue("$phoneOnly $i: ${out.text}", out.text.startsWith("errore") && out.text.contains("cambiato proprio adesso"))
      assertEquals(setOf(77L), calendar.rows.keys)
    }
  }

  /** «Da» e «a» dell'elenco: due date certe, nell'ordine giusto. */
  @Test fun theListAsksWhenTheDaysAreNotClear() {
    fun list(vararg pairs: Pair<String, Any>) = runBlocking { EventiCalendarioTool().run(args(*pairs), context()) }.text
    assertTrue(list("da" to "2026-12-22", "a" to "2026-12-29").contains("2026-12-22 (mar) → 2026-12-29 (mar)"))
    for (bad in listOf("venerdì 8 mattina", "8.05 pm", "2–6 gennaio", "dal 5 al 10", "boh")) {
      assertTrue(bad, list("da" to bad).startsWith("errore")); assertTrue(bad, list("a" to bad).startsWith("errore"))
    }
    assertTrue(list("da" to "2026-12-29", "a" to "2026-12-22").startsWith("errore"))
  }

  /** La sincronizzazione arriva fra la scrittura e il controllo: tornare indietro la cancellerebbe. */
  @Test fun undoNeverOverwritesSomeoneElse() {
    for (phoneOnly in listOf(true, false)) for (whole in listOf(true, false)) {
      setUp(); if (phoneOnly) local()
      var once = true
      calendar.damage = { if (once) { once = false; rows[77L]!!.put(Events.DESCRIPTION, "scritto dalla sincronizzazione"); rows[77L]!!.put(Events.DURATION, "P7200S"); visible(); instances.remove(77L) } }
      val out = if (whole) modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18") else delete(context(), "id" to 77, "data" to "2026-12-22")
      assertEquals("$phoneOnly $whole ${out.text}", ToolOutcome.UNCERTAIN, out.result?.outcome)
      assertEquals("$phoneOnly $whole", "P7200S", row().getAsString(Events.DURATION))
      assertEquals("scritto dalla sincronizzazione", row().getAsString(Events.DESCRIPTION))
    }
  }

  /** Fra la scrittura dell'eccezione e il controllo qualcuno ne cambia le note: tornando indietro si cancellerebbero. */
  @Test fun undoKeepsAnExceptionTouchedBySomeoneElse() {
    for (act in listOf<(PampaiToolContext) -> ToolOutput>({ delete(it, "id" to 77, "data" to "2026-12-22") }, { modify(it, "id" to 77, "data" to "2026-12-22", "inizio" to "alle 20") })) {
      setUp()
      var once = true
      calendar.damage = { if (once) { once = false; rows[900L]!!.put(Events.DESCRIPTION, "scritto da un altro"); visible(); instances.remove(77L) } }
      val out = act(context())
      assertEquals(out.text, ToolOutcome.UNCERTAIN, out.result?.outcome)
      assertEquals("scritto da un altro", calendar.rows[900L]?.getAsString(Events.DESCRIPTION))
    }
  }

  /** «Si puo' riprovare» solo se basta riscrivere gli argomenti; il resto lo si dice alla persona. Mai incerto: non e' partito niente. */
  @Test fun onlyWhatCanBeRewrittenIsRetryable() {
    fun check(out: ToolOutput, retry: Boolean) {
      assertUntouched(out)
      assertEquals(out.text, ToolOutcome.ERROR, out.result?.outcome)
      assertEquals(out.text, if (retry) "invalid_arguments" else "not_possible", out.result?.error?.code)
      assertEquals(out.text, retry, out.result?.error?.retryable)
    }
    for (out in listOf(
      delete(context(), "id" to 77), delete(context(), "id" to 5), delete(context(), "id" to 77, "data" to "boh"), delete(context(), "id" to 77, "data" to "2026-12-23"), modify(context(), "id" to 77, "data" to "2026-12-22"),
      modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "stasera"), modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "boh"),
    )) check(out, retry = true)
    check(modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "2026-12-24 18:00"), retry = false)
    calendar.series(77L, lessons, hour, syncId = null)
    check(delete(context(), "id" to 77, "data" to "2026-12-22"), retry = false)
    setUp(); local()
    calendar.extended += ContentValues().apply { put("event_id", 77L); put("name", "altra app") }
    check(modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18"), retry = false)
    setUp(); local { put(Events.EXDATE, "20270112T160000Z") }
    check(modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18"), retry = false)
  }

  // «Fatto» solo se c'e' stato qualcosa da confrontare (G2-2).

  private fun daily(first: LocalDate, count: Int, id: Long = 77L, sync: String? = "sync-$id") {
    val starts = (0L until count).map { first.plusDays(it).atTime(10, 0).atZone(rome).toInstant().toEpochMilli() }
    calendar.series(id, starts, hour, rule = "FREQ=DAILY;COUNT=$count", syncId = sync, account = if (sync == null) "LOCAL" else "com.google")
  }

  @Test fun seriesNearTheEdgeOrFarAwayAreReallyChecked() {
    val today = LocalDate.of(2026, 12, 21)
    val places = listOf(59L, 60L, 61L, 62L, 63L, -61L, -62L, -64L, -70L, 200L, 795L, 801L, 1_500L, -900L, -1_500L)
    for (away in places) for (count in listOf(1, 2, 10)) {
      setUp(); daily(today.plusDays(away), count)
      val good = modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18")
      assertEquals("$away/$count: ${good.text}", ToolOutcome.COMPLETED, good.result?.outcome)
      assertEquals("$away/$count", count, calendar.visible().size)
      for (loss in listOf<AospCalendar.() -> Unit>({ instances.remove(77L) }, { instances[77L] = instances[77L].orEmpty().map { it.first + hour to it.second + hour } })) {
        setUp(); daily(today.plusDays(away), count)
        calendar.damage = { visible(); loss() }
        val bad = modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18")
        assertFalse("$away/$count: ha detto fatto: ${bad.text}", bad.result?.outcome == ToolOutcome.COMPLETED)
      }
    }
  }

  @Test fun losingOnlyTheLastDateIsSeen() {
    val starts = weekly("2026-12-22T17:00", 30)
    calendar.series(77L, starts, hour)
    calendar.damage = { visible(); instances[77L] = instances[77L]!!.dropLast(1) }
    val out = modify(context(), "id" to 77, "tutta_la_serie" to true, "inizio" to "alle 18")
    assertFalse(out.text, out.result?.outcome == ToolOutcome.COMPLETED)
  }

  @Test fun shortSeriesLoseTheirDatesOneByOne() {
    for (phoneOnly in listOf(false, true)) {
      setUp(); daily(LocalDate.of(2026, 12, 22), 3, sync = if (phoneOnly) null else "sync-77")
      val starts = calendar.visible().map { it.second }
      for ((i, day) in listOf("2026-12-22", "2026-12-24", "2026-12-23").withIndex()) {
        val out = delete(context(), "id" to 77, "data" to day)
        assertEquals("$phoneOnly $day: ${out.text}", ToolOutcome.COMPLETED, out.result?.outcome)
        assertEquals(listOf(listOf(1, 2), listOf(1), emptyList())[i].map { starts[it] }, calendar.visible().map { it.second })
      }
    }
  }

  @Test fun endlessSeries() {
    for (rule in listOf("FREQ=DAILY", "FREQ=WEEKLY", "FREQ=WEEKLY;INTERVAL=2", "FREQ=WEEKLY;BYDAY=TU,TH")) for (sync in listOf("sync-77", null)) {
      setUp()
      calendar.series(77L, listOf(at("2025-10-07T17:00")), hour, rule = rule, syncId = sync, account = if (sync == null) "LOCAL" else "com.google")
      calendar.useRule(77L)
      val dates = calendar.visible().map { it.second }
      val day = dates.first { it > at("2026-12-22T00:00") }
      val out = delete(context(), "id" to 77, "data" to java.time.Instant.ofEpochMilli(day).atZone(rome).toLocalDate().toString())
      assertEquals("$rule $sync: ${out.text}", ToolOutcome.COMPLETED, out.result?.outcome)
      assertEquals("$rule $sync", dates - day, calendar.visible().map { it.second })
    }
  }

  /** Una data ogni quattro anni, e nella finestra si vede solo lei: senza un'altra data da ritrovare non si tocca. */
  @Test fun aSeriesWithNothingToCompareIsLeftAlone() {
    calendar.series(77L, listOf(at("2024-02-29T17:00")), hour, rule = "FREQ=YEARLY;INTERVAL=4")
    calendar.useRule(77L)
    assertUntouched(delete(context(now = LocalDateTime.of(2028, 2, 20, 9, 0)), "id" to 77, "data" to "2028-02-29"))
  }

  // I minori (G2-5 … G2-8).

  @Test fun aFailedDeleteDoesNotSayItIsGone() {
    calendar.refusal = "eliminazione"
    val out = delete(context(), "id" to 77, "tutta_la_serie" to true)
    assertEquals(ToolOutcome.UNCERTAIN, out.result?.outcome)
    assertFalse(out.text, out.text.contains("Ho tolto"))
    assertEquals(lessons, calendar.visible().map { it.second })
  }

  @Test fun anUncertainDetachedDateIsCheckedAgainByItself() {
    modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "2026-12-23 18:00")
    calendar.damage = { visible(); instances.remove(77L) }
    val out = delete(context(), "id" to 900)
    assertEquals(out.text, ToolOutcome.UNCERTAIN, out.result?.outcome)
    assertEquals("900", out.result!!.entities.single().id)
    calendar.damage = null
    row(900L).put(Events.STATUS, Events.STATUS_CANCELED); calendar.expandAgain()
    val again = reopened("evento_elimina", """{"id":900}""", out)
    assertEquals(again.text, ToolOutcome.COMPLETED, again.result?.outcome)
  }

  @Test fun undoOfADetachedDateStoredWithADuration() {
    calendar.single(60L) {
      put(Events.TITLE, "Lezione di prova"); put(Events.DTSTART, at("2026-12-29T19:00")); put(Events.DURATION, "PT2H"); put(Events.STATUS, 1)
      put(Events.ORIGINAL_ID, 77L); put(Events.ORIGINAL_SYNC_ID, "sync-77"); put(Events.ORIGINAL_INSTANCE_TIME, lessons[1])
    }
    val seen = calendar.visible()
    var once = true
    calendar.damage = { if (once) { once = false; instances.remove(60L) } }
    val out = modify(context(), "id" to 60, "titolo" to "Altro")
    assertTrue(out.text, out.text.contains("rimesso tutto com'era"))
    assertEquals(seen, calendar.visible())
    assertEquals("Lezione di prova", row(60L).getAsString(Events.TITLE))
  }

  @Test fun untidyRemovedDatesFromOtherApps() {
    for (old in listOf("20261229T160000Z\n", "20261229T160000Z,", "Europe/Rome;20261229T170000\n")) {
      local { put(Events.EXDATE, old) }
      val out = delete(context(), "id" to 77, "data" to "2027-01-05")
      assertEquals("${old.trim()}: ${out.text}", ToolOutcome.COMPLETED, out.result?.outcome)
      assertDates(listOf(lessons[0], lessons[3]))
    }
    for (old in listOf("\n20261229T160000Z\r\n", "20261229T160000Z\n\n", ",20261229T160000Z,\n")) {
      assertEquals("20261229T160000Z,20270105T160000Z", CalendarSeries.withExdate(old, lessons[2]))
    }
    assertEquals("20270105T160000Z", CalendarSeries.withExdate("\n", lessons[2]))
  }

  @Test fun aColorTheCalendarDoesNotKnowChangesNothing() {
    local { put(Events.EVENT_COLOR_KEY, "7") }
    val refused = modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18")
    assertTrue(refused.text, refused.text.startsWith("errore"))
    assertDates(lessons)
    calendar.colors += "7"
    assertEquals(ToolOutcome.COMPLETED, modify(context(), "id" to 77, "data" to "2026-12-22", "inizio" to "alle 18").result?.outcome)
    assertEquals("7", calendar.rows.entries.last { it.key >= 900L }.value.getAsString(Events.EVENT_COLOR_KEY))
  }

  // Che cosa mostra l'elenco (R1).

  @Test fun allDayEventsShowTheirRealDays() = runBlocking {
    calendar.series(82L, listOf(utc("2026-12-29")), 86_400_000L, allDay = true, zone = "UTC", rule = "FREQ=DAILY;COUNT=1")
    calendar.single(83L) { put(Events.TITLE, "Ferie di prova"); put(Events.DTSTART, utc("2027-01-02")); put(Events.DTEND, utc("2027-01-07")); put(Events.ALL_DAY, 1); put(Events.EVENT_TIMEZONE, "UTC") }
    for (zone in listOf(rome, ZoneId.of("America/New_York"), ZoneId.of("Pacific/Auckland"))) {
      val text = EventiCalendarioTool().run(args("da" to "2026-12-23", "a" to "2027-01-10"), context(zone)).text
      assertTrue("${zone.id}: $text", text.contains("#82 2026-12-29 (mar) tutto il giorno"))
      assertTrue("${zone.id}: $text", text.contains("#83 2027-01-02 (sab) → 2027-01-06 (mer) tutto il giorno"))
      val before = EventiCalendarioTool().run(args("da" to "2026-12-28", "a" to "2026-12-28"), context(zone)).text
      assertFalse("${zone.id}: il giorno prima non c'e': $before", before.contains("#82"))
    }
    assertTrue(EventiCalendarioTool().run(args("da" to "boh"), context()).text.startsWith("errore"))
  }

  // L'ora di tutta la serie (R2, R3).

  @Test fun anotherTimeZoneIsNotGuessedForTheWholeSeries() {
    for (home in listOf("UTC", "America/New_York")) {
      calendar.series(85L, weekly("2026-10-06T17:00", 20), hour, zone = home)
      val out = modify(context(), "id" to 85, "tutta_la_serie" to true, "inizio" to "alle 18")
      assertUntouched(out)
      assertTrue(out.text, out.text.contains("altro fuso"))
    }
    // Berlino segna sempre la stessa ora di Roma.
    calendar.series(85L, weekly("2026-10-06T17:00", 20), hour, zone = "Europe/Berlin")
    assertEquals(ToolOutcome.COMPLETED, modify(context(), "id" to 85, "tutta_la_serie" to true, "inizio" to "alle 18").result?.outcome)
    assertEquals(weekly("2026-10-06T18:00", 20), calendar.visible().filter { it.first == 85L }.map { it.second })
  }

  @Test fun seriesEndMovesWithTheClockAcrossDaylightSaving() {
    fun daily(first: String, count: Long) = (0L until count).map { ZonedDateTime.of(LocalDateTime.parse(first), rome).plusDays(it).toInstant().toEpochMilli() }
    calendar.series(86L, daily("2027-03-28T01:00", 22), hour, rule = "FREQ=DAILY;UNTIL=20270417T230000Z")
    val out = modify(context(), "id" to 86, "tutta_la_serie" to true, "inizio" to "alle 4")
    assertEquals(out.text, "FREQ=DAILY;UNTIL=20270418T020000Z", calendar.rows[86L]!!.getAsString(Events.RRULE))
    assertEquals("nessuna data persa o aggiunta", daily("2027-03-28T04:00", 22), calendar.visible().filter { it.first == 86L }.map { it.second })
    calendar.series(87L, daily("2027-10-31T01:00", 10), hour, rule = "FREQ=DAILY;UNTIL=20271109T000000Z")
    modify(context(), "id" to 87, "tutta_la_serie" to true, "inizio" to "alle 4")
    assertEquals(daily("2027-10-31T04:00", 10), calendar.visible().filter { it.first == 87L }.map { it.second })
    // Le 2:30 del 28 marzo non esistono: tutta la serie finirebbe alle 3:30.
    calendar.series(88L, daily("2027-03-28T01:00", 5), hour, rule = "FREQ=DAILY;COUNT=5")
    calendar.writes.clear()
    assertUntouched(modify(context(), "id" to 88, "tutta_la_serie" to true, "inizio" to "alle 2:30"))
  }

  // Le ricevute riaperte (R4, R10) e gli eventi con la durata (R11).

  private fun reopened(tool: String, arguments: String, out: ToolOutput): ToolOutput = runBlocking {
    val db = androidx.room.Room.inMemoryDatabaseBuilder(app, dev.pampa.pampai.core.assistant.db.PampaiDatabase::class.java).allowMainThreadQueries().build()
    try {
      val actions = dev.pampa.pampai.core.assistant.receipts.ReceiptActions(app, db, mockk(relaxed = true), mockk(relaxed = true), dev.pampa.pampai.core.assistant.tools.RegistryHolder(), mockk(relaxed = true))
      actions.reconcile(dev.pampa.pampai.core.assistant.db.OperationEntity("op", 1, "linea", 2, "tentativo", "eq", tool, arguments, true, out.result!!.outcome.name, 1L, 1L, out.text,
        dev.pampa.pampai.core.assistant.receipts.ReceiptCodec.encode(out.result!!).toString()))!!
    } finally { db.close() }
  }

  @Test fun uncertainSingleDateIsCheckedAgainAsASingleDate() {
    calendar.refusal = "guasto"
    val out = delete(context(), "id" to 77, "data" to "2026-12-22")
    assertEquals(ToolOutcome.UNCERTAIN, out.result?.outcome)
    val asking = """{"id":77,"data":"2026-12-22"}"""
    val still = reopened("evento_elimina", asking, out)
    assertEquals(ToolOutcome.UNCERTAIN, still.result?.outcome)
    assertFalse(still.text, still.text.contains("tutta la serie"))
    assertTrue(still.text, still.text.contains("solo la data 2026-12-22"))
    // Una ricevuta di prima, che aveva solo l'id della serie: nemmeno quella parla della serie intera.
    val old = reopened("evento_elimina", asking, CalendarReceipts.uncertain("Invio eliminazione non verificato", 77L))
    assertEquals(ToolOutcome.UNCERTAIN, old.result?.outcome)
    assertFalse(old.text, old.text.contains("tutta la serie"))
    // Se la data poi e' stata tolta davvero, riaprendo si vede.
    calendar.refusal = null
    delete(context(), "id" to 77, "data" to "2026-12-22")
    val now = reopened("evento_elimina", asking, out)
    assertEquals(now.text, ToolOutcome.COMPLETED, now.result?.outcome)
  }

  @Test fun phoneOnlyReceiptIsConfirmedAgainLater() {
    local()
    val out = delete(context(), "id" to 77, "data" to "2026-12-22")
    val again = reopened("evento_elimina", """{"id":77,"data":"2026-12-22"}""", out)
    assertEquals(again.text, ToolOutcome.COMPLETED, again.result?.outcome)
    assertTrue(again.text, again.text.contains("solo la data 2026-12-22"))
    val changed = modify(context(), "id" to 77, "data" to "2026-12-29", "inizio" to "alle 18")
    val later = reopened("evento_modifica", """{"id":77,"data":"2026-12-29"}""", changed)
    assertEquals(later.text, ToolOutcome.COMPLETED, later.result?.outcome)
    assertTrue(later.text, later.text.contains("solo la data 2026-12-29"))
  }

  @Test fun seriesMadeOnlyOfListedDatesIsASeriesInTheReceipt() = runBlocking {
    calendar.single(86L) { put(Events.TITLE, "Prova"); put(Events.DTSTART, lessons[0]); put(Events.DURATION, "PT1H"); put(Events.RDATE, "20261222T160000Z,20261224T160000Z") }
    val out = CalendarReceipts.verify(app, 86L, ContentValues().apply { put(Events.TITLE, "Prova") })
    assertTrue(out.text, out.text.contains("tutta la serie"))
    assertNull(out.result?.card)
  }

  @Test fun anEventStoredWithADurationKeepsIt() {
    for ((text, length) in listOf("P3600S" to hour, "PT1H30M" to 5_400_000L, "P1DT2H" to 93_600_000L)) {
      calendar.single(12L) { put(Events.TITLE, "Prova"); put(Events.DTSTART, at("2026-12-23T15:00")); put(Events.DURATION, text) }
      val out = modify(context(), "id" to 12, "inizio" to "alle 17")
      assertEquals("$text: ${out.text}", ToolOutcome.COMPLETED, out.result?.outcome)
      val row = calendar.rows[12L]!!
      assertEquals(at("2026-12-23T17:00") + length, row.getAsLong(Events.DTEND))
      assertNull(row.getAsString(Events.DURATION))
    }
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
    // «Mercoledì» e' il primo da oggi, prima dell'inizio: si chiede, non si indovina quale.
    assertTrue(create("inizio" to "2027-01-02", "fine" to "mercoledì").text.startsWith("errore"))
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
