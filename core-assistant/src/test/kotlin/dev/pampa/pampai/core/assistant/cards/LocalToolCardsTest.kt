package dev.pampa.pampai.core.assistant.cards

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.music.MusicItem
import dev.pampa.pampai.core.assistant.music.NowPlaying
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.receipts.CalendarReceipts
import dev.pampa.pampai.core.assistant.receipts.ClockReceipts
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.device.EventiCalendarioTool
import dev.pampa.pampai.core.assistant.tools.device.EventoCreaTool
import dev.pampa.pampai.core.assistant.tools.device.SvegliaCreaTool
import dev.pampa.pampai.core.assistant.tools.device.SvegliaProssimaTool
import dev.pampa.pampai.core.assistant.tools.device.TimerCreaTool
import dev.pampa.pampai.core.assistant.tools.music.MusicaAdessoTool
import dev.pampa.pampai.core.assistant.tools.music.MusicaCodaTool
import dev.pampa.pampai.core.assistant.tools.music.PlaylistBraniTool
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * F12.pampai.7b (Tappa 1) · Tutti gli strumenti locali (calendario, orologio, musica) emettono `ToolCard` v1 valide
 * riconosciute da `SmartCardCatalog.parse` preservando intatto `ToolOutput.text`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalToolCardsTest {

  private val app: Application = ApplicationProvider.getApplicationContext()
  private val zone: ZoneId = ZoneId.of("Europe/Rome")
  private val fixedNowDateTime: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0)
  private val fixedNowMillis: Long = fixedNowDateTime.atZone(zone).toInstant().toEpochMilli()

  private fun toolContext(fluidify: FluidifyClient = mockk(relaxed = true)): PampaiToolContext {
    val permissions = mockk<PermissionGate>()
    coEvery { permissions.ensure(any(), *anyVararg()) } returns true
    return mockk(relaxed = true) {
      every { this@mockk.app } returns this@LocalToolCardsTest.app
      every { this@mockk.zone } returns this@LocalToolCardsTest.zone
      every { this@mockk.now } returns { fixedNowMillis }
      every { this@mockk.today } returns fixedNowDateTime.toLocalDate()
      every { this@mockk.nowDateTime } returns fixedNowDateTime
      every { this@mockk.actionsEnabled } returns true
      every { this@mockk.permissions } returns permissions
      every { this@mockk.fluidify } returns fluidify
      every { requireActions() } returns null
      coEvery { confirm(any(), any(), any()) } returns null
    }
  }

  private fun registerClockActivity(action: String) {
    val component = ComponentName("com.android.deskclock", "com.android.deskclock.HandleApiCalls")
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(component)
    pm.addIntentFilterForActivity(component, IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
  }

  private class FakeCalendarProvider : ContentProvider() {
    data class Row(
      val id: Long,
      val title: String,
      val begin: Long,
      val end: Long,
      val allDay: Int = 0,
      val location: String? = null,
      val calendarName: String = "Personale",
      val deleted: Int = 0,
      val eventTimezone: String = "Europe/Rome",
    )

    val rows = mutableListOf<Row>()
    var nextId = 50L

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
      if (uri == CalendarContract.Events.CONTENT_URI && values != null) {
        val id = nextId++
        rows += Row(
          id = id,
          title = values.getAsString(CalendarContract.Events.TITLE) ?: "",
          begin = values.getAsLong(CalendarContract.Events.DTSTART) ?: 0L,
          end = values.getAsLong(CalendarContract.Events.DTEND) ?: 0L,
          allDay = values.getAsInteger(CalendarContract.Events.ALL_DAY) ?: 0,
          location = values.getAsString(CalendarContract.Events.EVENT_LOCATION),
          eventTimezone = values.getAsString(CalendarContract.Events.EVENT_TIMEZONE) ?: "Europe/Rome",
        )
        return ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
      }
      return null
    }

    override fun query(
      uri: Uri,
      projection: Array<out String>?,
      selection: String?,
      selectionArgs: Array<out String>?,
      sortOrder: String?,
    ): Cursor {
      val cols = projection ?: emptyArray()
      val cursor = MatrixCursor(cols)
      when {
        uri == CalendarContract.Calendars.CONTENT_URI -> {
          cursor.addRow(cols.map {
            when (it) {
              CalendarContract.Calendars._ID -> 1L
              CalendarContract.Calendars.IS_PRIMARY -> 1
              CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL -> CalendarContract.Calendars.CAL_ACCESS_OWNER
              CalendarContract.Calendars.VISIBLE -> 1
              else -> null
            }
          })
        }
        uri.toString().startsWith(CalendarContract.Instances.CONTENT_URI.toString()) -> {
          rows.filter { it.deleted == 0 }.forEach { r ->
            cursor.addRow(cols.map {
              when (it) {
                CalendarContract.Instances.EVENT_ID -> r.id
                CalendarContract.Instances.TITLE -> r.title
                CalendarContract.Instances.BEGIN -> r.begin
                CalendarContract.Instances.END -> r.end
                CalendarContract.Instances.ALL_DAY -> r.allDay
                CalendarContract.Instances.EVENT_LOCATION -> r.location
                CalendarContract.Instances.CALENDAR_DISPLAY_NAME -> r.calendarName
                else -> null
              }
            })
          }
        }
        uri.toString().startsWith(CalendarContract.Events.CONTENT_URI.toString()) -> {
          val targetId = runCatching { ContentUris.parseId(uri) }.getOrNull()
          rows.filter { targetId == null || it.id == targetId }.forEach { r ->
            cursor.addRow(cols.map {
              when (it) {
                CalendarContract.Events._ID -> r.id
                CalendarContract.Events.TITLE -> r.title
                CalendarContract.Events.DTSTART -> r.begin.toString()
                CalendarContract.Events.DTEND -> r.end.toString()
                CalendarContract.Events.ALL_DAY -> r.allDay.toString()
                CalendarContract.Events.EVENT_LOCATION -> r.location
                CalendarContract.Events.DELETED -> r.deleted
                CalendarContract.Events.CALENDAR_ID -> "1"
                CalendarContract.Events.EVENT_TIMEZONE -> r.eventTimezone
                else -> null
              }
            })
          }
        }
      }
      return cursor
    }
  }

  private lateinit var calendarProvider: FakeCalendarProvider

  @Before
  fun setUp() {
    calendarProvider = FakeCalendarProvider()
    ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, calendarProvider)
  }

  @Test
  fun eventiCalendarioSingleDayEmitsCalendarDayCardAndPreservesText() = runBlocking {
    val start = ZonedDateTime.of(2026, 12, 21, 10, 30, 0, 0, zone).toInstant().toEpochMilli()
    val end = ZonedDateTime.of(2026, 12, 21, 11, 30, 0, 0, zone).toInstant().toEpochMilli()
    calendarProvider.rows += FakeCalendarProvider.Row(11L, "Dentista", start, end, location = "Via Roma 1")

    val out = EventiCalendarioTool().run(buildJsonObject { put("da", "oggi"); put("a", "oggi") }, toolContext())
    assertTrue("testo preservato", out.text.contains("periodo: 2026-12-21"))
    assertTrue("testo preservato", out.text.contains("#11"))
    assertTrue("testo preservato", out.text.contains("Dentista"))

    val rawCard = out.result?.card
    assertNotNull("calendar/day card emessa", rawCard)
    val parsed = SmartCardCatalog.parse(rawCard!!) as? SmartCard.CalendarDay
    assertNotNull(parsed)
    assertEquals("2026-12-21", parsed!!.date)
    assertEquals(1, parsed.events.size)
    assertEquals("Dentista", parsed.events.single().title)
    assertEquals("10:30", parsed.events.single().time)
    assertEquals("11:30", parsed.events.single().endTime)
    assertEquals("Via Roma 1", parsed.events.single().place)
  }

  @Test
  fun eventiCalendarioSearchSingleMatchEmitsCalendarEventCard() = runBlocking {
    val start = ZonedDateTime.of(2026, 12, 23, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
    val end = ZonedDateTime.of(2026, 12, 23, 16, 0, 0, 0, zone).toInstant().toEpochMilli()
    calendarProvider.rows += FakeCalendarProvider.Row(12L, "Dentista controllo", start, end, location = "Studio Centro")

    val out = EventiCalendarioTool().run(buildJsonObject { put("cerca", "dentista") }, toolContext())
    assertTrue(out.text.contains("Dentista controllo"))
    val parsed = SmartCardCatalog.parse(out.result!!.card!!) as? SmartCard.CalendarEvent
    assertNotNull(parsed)
    assertEquals("Dentista controllo", parsed!!.title)
    assertEquals("2026-12-23", parsed.date)
    assertEquals("15:00", parsed.time)
    assertEquals("16:00", parsed.endTime)
    assertEquals("Studio Centro", parsed.place)
    assertEquals("12", parsed.id)
  }

  @Test
  fun eventoCreaAndCalendarReceiptsVerifyEmitCalendarEventCard() = runBlocking {
    val out = EventoCreaTool().run(
      buildJsonObject {
        put("titolo", "Riunione progetto")
        put("inizio", "2026-12-22 14:30")
        put("durata_minuti", 45)
        put("luogo", "Sala Blu")
      },
      toolContext(),
    )
    assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
    assertTrue(out.text.startsWith("Calendario: stato riletto per evento #50"))
    val parsed = SmartCardCatalog.parse(out.result!!.card!!) as? SmartCard.CalendarEvent
    assertNotNull(parsed)
    assertEquals("Riunione progetto", parsed!!.title)
    assertEquals("2026-12-22", parsed.date)
    assertEquals("14:30", parsed.time)
    assertEquals("15:15", parsed.endTime)
    assertEquals("Sala Blu", parsed.place)
    assertEquals("50", parsed.id)

    // Su eliminazione verificata nessuna scheda evento
    calendarProvider.rows.clear()
    val deleted = CalendarReceipts.verify(app, 50L, deleted = true)
    assertEquals(ToolOutcome.COMPLETED, deleted.result?.outcome)
    assertNull(deleted.result?.card)
  }

  @Test
  fun svegliaCreaEmitsClockAlarmCardAndPreservesText() = runBlocking {
    registerClockActivity(AlarmClock.ACTION_SET_ALARM)
    val out = SvegliaCreaTool().run(
      buildJsonObject {
        put("ora", "7:30")
        put("etichetta", "Allenamento")
        put("giorni", buildJsonArray { add("lunedi"); add("mercoledi") })
      },
      toolContext(),
    )
    assertTrue(out.text.contains("sveglia alle 07:30"))
    assertTrue(out.text.contains("etichetta: Allenamento"))
    assertEquals(ToolOutcome.ACCEPTED, out.result?.outcome)
    val parsed = SmartCardCatalog.parse(out.result!!.card!!) as? SmartCard.ClockAlarm
    assertNotNull(parsed)
    // 2026-12-21 e' lunedi' alle 09:00 -> 07:30 e' gia' passata -> prossima occorrenza mercoledi' 2026-12-23
    assertEquals(LocalDate.of(2026, 12, 23).toString(), parsed!!.date)
    assertEquals("07:30", parsed.time)
    assertEquals("Allenamento", parsed.label)
    assertEquals(listOf("monday", "wednesday"), parsed.repeatDays)
  }

  @Test
  fun svegliaProssimaEmitsClockAlarmCardWhenAlarmExists() = runBlocking {
    val triggerMillis = ZonedDateTime.of(2026, 12, 22, 6, 45, 0, 0, zone).toInstant().toEpochMilli()
    val alarmManager = app.getSystemService(AlarmManager::class.java)
    val pi = PendingIntent.getActivity(app, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerMillis, pi), pi)

    val out = SvegliaProssimaTool().run(JsonObject(emptyMap()), toolContext())
    assertTrue(out.text.contains("prossima sveglia: 2026-12-22"))
    assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
    val parsed = SmartCardCatalog.parse(out.result!!.card!!) as? SmartCard.ClockAlarm
    assertNotNull(parsed)
    assertEquals("2026-12-22", parsed!!.date)
    assertEquals("06:45", parsed.time)
  }

  @Test
  fun timerCreaAndClockReceiptsEmitClockTimerCardAndPreserveText() = runBlocking {
    registerClockActivity(AlarmClock.ACTION_SET_TIMER)
    val direct = ClockReceipts.timer(300, "Tè")
    assertEquals("Richiesta timer di 300 secondi inviata a Orologio. Avvio e scadenza non verificabili.", direct.text)
    val directCard = SmartCardCatalog.parse(direct.result!!.card!!, referenceTimeMillis = 1_700_000_000_000L) as? SmartCard.ClockTimer
    assertNotNull(directCard)
    assertEquals(300, directCard!!.durationSeconds)
    assertEquals("Tè", directCard.label)
    assertEquals(1_700_000_300_000L, directCard.endsAtMillis)

    val fromTool = TimerCreaTool().run(buildJsonObject { put("durata", "10 minuti"); put("etichetta", "Pasta") }, toolContext())
    assertTrue(fromTool.text.contains("600 secondi"))
    val toolCard = SmartCardCatalog.parse(fromTool.result!!.card!!, referenceTimeMillis = 1_700_000_000_000L) as? SmartCard.ClockTimer
    assertNotNull(toolCard)
    assertEquals(600, toolCard!!.durationSeconds)
    assertEquals("Pasta", toolCard.label)
  }

  @Test
  fun musicToolsEmitTrackQueueAndPlaylistCardsAndPreserveText() = runBlocking {
    val track1 = MusicItem("tr-1", "Time", "Pink Floyd", "Dark Side", browsable = false, durationMillis = 413_000L)
    val track2 = MusicItem("tr-2", "Money", "Pink Floyd", "Dark Side", browsable = false, durationMillis = 382_000L)
    val playlist = MusicItem("pl-1", "Palestra", "Utente Prova", null, browsable = true, durationMillis = null)
    val fluidify = mockk<FluidifyClient> {
      every { installed } returns true
      coEvery { nowPlaying() } returns NowPlaying(track1, playing = true, positionMillis = 60_000L, durationMillis = 413_000L, shuffle = false, repeat = 0, queueSize = 2, queueIndex = 0)
      coEvery { queue(any()) } returns listOf(track1, track2)
      coEvery { children(FluidifyClient.ID_PLAYLISTS, any()) } returns listOf(playlist)
      coEvery { children("pl-1", any()) } returns listOf(track1, track2)
    }
    val ctx = toolContext(fluidify)

    val nowOut = MusicaAdessoTool().run(JsonObject(emptyMap()), ctx)
    assertTrue(nowOut.text.contains("brano: Time"))
    assertTrue(nowOut.text.contains("artista: Pink Floyd"))
    val trackCard = SmartCardCatalog.parse(nowOut.result!!.card!!) as? SmartCard.MusicTrack
    assertNotNull(trackCard)
    assertEquals("Time", trackCard!!.name)
    assertEquals(listOf("Pink Floyd"), trackCard.artists)
    assertEquals("Dark Side", trackCard.album)
    assertEquals(413_000L, trackCard.durationMs)

    val queueOut = MusicaCodaTool().run(JsonObject(emptyMap()), ctx)
    assertTrue(queueOut.text.contains("in coda (dal brano attuale): 2"))
    val queueCard = SmartCardCatalog.parse(queueOut.result!!.card!!) as? SmartCard.MusicQueue
    assertNotNull(queueCard)
    assertEquals("Time", queueCard!!.nowPlaying.name)
    assertEquals(1, queueCard.next.size)
    assertEquals("Money", queueCard.next.single().name)

    val plOut = PlaylistBraniTool().run(buildJsonObject { put("nome", "Palestra") }, ctx)
    assertTrue(plOut.text.contains("brani: 2"))
    val plCard = SmartCardCatalog.parse(plOut.result!!.card!!) as? SmartCard.MusicPlaylist
    assertNotNull(plCard)
    assertEquals("Palestra", plCard!!.name)
    assertEquals(2, plCard.trackCount)

    // Casi limite musica: artista mancante/vuoto -> "Artista sconosciuto", durata <= 0 o > 24h omessa, coda > 9 -> next.size == 8
    val oddTracks = (1..12).map { i ->
      MusicItem("odd-$i", "Brano $i", if (i == 1) "   " else null, null, browsable = false, durationMillis = if (i == 1) 0L else 90_000_000L)
    }
    val oddFluidify = mockk<FluidifyClient> {
      every { installed } returns true
      coEvery { nowPlaying() } returns NowPlaying(oddTracks.first(), playing = true, positionMillis = 0L, durationMillis = 0L, shuffle = false, repeat = 0, queueSize = 12, queueIndex = 0)
      coEvery { queue(any()) } returns oddTracks
    }
    val oddCtx = toolContext(oddFluidify)
    val oddTrack = SmartCardCatalog.parse(MusicaAdessoTool().run(JsonObject(emptyMap()), oddCtx).result!!.card!!) as SmartCard.MusicTrack
    assertEquals(listOf("Artista sconosciuto"), oddTrack.artists)
    assertNull(oddTrack.durationMs)
    val oddQueue = SmartCardCatalog.parse(MusicaCodaTool().run(JsonObject(emptyMap()), oddCtx).result!!.card!!) as SmartCard.MusicQueue
    assertEquals(8, oddQueue.next.size)
    assertEquals(listOf("Artista sconosciuto"), oddQueue.next.first().artists)
  }

  @Test
  fun calendarAllDayUtcEmptyMultiDayAndVerifyEdgeCases() = runBlocking {
    // 1. Giorno vuoto -> calendar/day con lista vuota
    val emptyOut = EventiCalendarioTool().run(buildJsonObject { put("da", "oggi"); put("a", "oggi") }, toolContext())
    val emptyDay = SmartCardCatalog.parse(emptyOut.result!!.card!!) as SmartCard.CalendarDay
    assertEquals("2026-12-21", emptyDay.date)
    assertTrue(emptyDay.events.isEmpty())

    // 2. In Europe/Rome (UTC+1), CalendarContract.Instances su [00:00 locale, +1g] interseca anche un allDay di IERI
    //    (finisce a 00:00 UTC = 01:00 locale): la scheda calendar/day di oggi DEVE escluderlo!
    val yestUtcStart = LocalDate.of(2026, 12, 20).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val todayUtcStart = LocalDate.of(2026, 12, 21).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val tomorrowUtcStart = LocalDate.of(2026, 12, 22).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val dayAfterUtcStart = LocalDate.of(2026, 12, 23).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    calendarProvider.rows += FakeCalendarProvider.Row(20L, "Festa di ieri", yestUtcStart, todayUtcStart, allDay = 1)
    calendarProvider.rows += FakeCalendarProvider.Row(21L, "Festa di oggi", todayUtcStart, tomorrowUtcStart, allDay = 1)
    val todayOut = EventiCalendarioTool().run(buildJsonObject { put("da", "oggi"); put("a", "oggi") }, toolContext())
    val todayDay = SmartCardCatalog.parse(todayOut.result!!.card!!) as SmartCard.CalendarDay
    assertEquals(listOf("Festa di oggi"), todayDay.events.map { it.title })
    assertNull(todayDay.events.single().time)

    // 3. Intervallo multi-giorno con > 1 evento -> card == null (la festa di ieri non conta: non e' ne' oggi ne' domani)
    calendarProvider.rows += FakeCalendarProvider.Row(23L, "Festa di domani", tomorrowUtcStart, dayAfterUtcStart, allDay = 1)
    val multiOut = EventiCalendarioTool().run(buildJsonObject { put("da", "oggi"); put("a", "domani") }, toolContext())
    assertNull(multiOut.result?.card)
    assertTrue(multiOut.text, "Festa di ieri" !in multiOut.text && "Festa di oggi" in multiOut.text && "Festa di domani" in multiOut.text)

    // 4. Evento allDay multi-giorno UTC (2 giorni) -> endDate = giorno successivo senza time
    calendarProvider.rows.clear()
    calendarProvider.rows += FakeCalendarProvider.Row(22L, "Gita 2 giorni", todayUtcStart, dayAfterUtcStart, allDay = 1)
    val multiAllDay = EventiCalendarioTool().run(buildJsonObject { put("cerca", "Gita") }, toolContext())
    val multiCard = SmartCardCatalog.parse(multiAllDay.result!!.card!!) as SmartCard.CalendarEvent
    assertEquals("2026-12-21", multiCard.date)
    assertEquals("2026-12-22", multiCard.endDate)
    assertNull(multiCard.time)

    // 5. EventoCreaTool allDay + CalendarReceipts.verify mismatch (UNCERTAIN -> card == null)
    val createdAllDay = EventoCreaTool().run(buildJsonObject { put("titolo", "Vacanza"); put("inizio", "2026-12-24") }, toolContext())
    val createdCard = SmartCardCatalog.parse(createdAllDay.result!!.card!!) as SmartCard.CalendarEvent
    assertEquals("2026-12-24", createdCard.date)
    assertNull(createdCard.time)

    val mismatch = CalendarReceipts.verify(app, 22L, ContentValues().apply { put(CalendarContract.Events.TITLE, "Altro titolo") })
    assertEquals(ToolOutcome.UNCERTAIN, mismatch.result?.outcome)
    assertNull(mismatch.result?.card)
  }

  @Test
  fun svegliaCreaNextAlarmDateEdgeCases() = runBlocking {
    registerClockActivity(AlarmClock.ACTION_SET_ALARM)
    // Stesso giorno, ora futura (09:00 -> 10:30 = oggi 2026-12-21)
    val sameDay = SmartCardCatalog.parse(
      SvegliaCreaTool().run(buildJsonObject { put("ora", "10:30") }, toolContext()).result!!.card!!,
    ) as SmartCard.ClockAlarm
    assertEquals("2026-12-21", sameDay.date)
    assertEquals("10:30", sameDay.time)

    // Minuto esatto (09:00 == 09:00 -> domani 2026-12-22)
    val exactMin = SmartCardCatalog.parse(
      SvegliaCreaTool().run(buildJsonObject { put("ora", "9:00") }, toolContext()).result!!.card!!,
    ) as SmartCard.ClockAlarm
    assertEquals("2026-12-22", exactMin.date)
    assertEquals("09:00", exactMin.time)

    // Singolo giorno settimanale gia' passato oggi (lunedi' 07:00 alle 09:00 -> +7 giorni = 2026-12-28)
    val nextWeek = SmartCardCatalog.parse(
      SvegliaCreaTool().run(buildJsonObject { put("ora", "7:00"); put("giorni", buildJsonArray { add("lunedi") }) }, toolContext()).result!!.card!!,
    ) as SmartCard.ClockAlarm
    assertEquals("2026-12-28", nextWeek.date)

    // Mezzanotte 00:00 alle 09:00 -> domani 2026-12-22
    val midnight = SmartCardCatalog.parse(
      SvegliaCreaTool().run(buildJsonObject { put("ora", "00:00") }, toolContext()).result!!.card!!,
    ) as SmartCard.ClockAlarm
    assertEquals("2026-12-22", midnight.date)
    assertEquals("00:00", midnight.time)
  }
}
