package dev.pampa.pampai.core.assistant.tools.device

import android.Manifest
import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Colors
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.ExtendedProperties
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Gli strumenti del calendario contro il **calendario vero** di Android, su un emulatore. La prova si crea un calendario suo
 * ([NAME], solo sul telefono), scrive solo li' e alla fine lo toglie. Se non e' un emulatore, o se c'e' un altro calendario, si
 * rifiuta di partire: vedi [refuseUnlessSafe].
 *
 * Dopo ogni passo si confrontano le date che si vedono in `Instances` con quelle attese.
 */
@RunWith(AndroidJUnit4::class)
class CalendarioVeroTest {
  companion object {
    private const val NAME = "pampai-prova"
    private const val NOTES = "Portare il quaderno di prova"
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
    private const val WEEK = 7 * DAY
    private const val MINE = "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ?"
    private val ACCOUNT = arrayOf(NAME, CalendarContract.ACCOUNT_TYPE_LOCAL)
    private val rome: ZoneId = ZoneId.of("Europe/Rome")
    private var safe = false

    private val app: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val real: ContentResolver get() = app.contentResolver

    @JvmStatic @BeforeClass fun refuseUnlessSafe() {
      check(Build.HARDWARE == "ranchu") { "Solo su un emulatore: questo e' «${Build.HARDWARE}». Non ho toccato niente." }
      val instrumentation = InstrumentationRegistry.getInstrumentation()
      listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).forEach { instrumentation.uiAutomation.grantRuntimePermission(app.packageName, it) }
      val others = checkNotNull(real.query(Calendars.CONTENT_URI, arrayOf(Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE), null, null, null)).use { c ->
        var n = 0
        while (c.moveToNext()) if (c.getString(0) != NAME || c.getString(1) != CalendarContract.ACCOUNT_TYPE_LOCAL) n++
        n
      }
      check(others == 0) { "Ci sono altri calendari ($others) su questo emulatore. Non ho toccato niente." }
      safe = true
      clean()
    }

    @JvmStatic @AfterClass fun leaveNothing() {
      if (!safe) return
      clean()
      assertEquals("calendari di prova rimasti", 0, real.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID), MINE, ACCOUNT, null)!!.use { it.count })
      assertEquals("colori di prova rimasti", 0, real.query(Colors.CONTENT_URI, arrayOf(Colors.COLOR_KEY), "${Colors.ACCOUNT_NAME} = ? AND ${Colors.ACCOUNT_TYPE} = ?", ACCOUNT, null)!!.use { it.count })
    }

    /** Toglie solo il calendario di prova, coi suoi eventi e il suo colore. Anche quello di una corsa interrotta. */
    private fun clean() {
      real.delete(asSync(Calendars.CONTENT_URI), MINE, ACCOUNT)
      real.delete(asSync(Colors.CONTENT_URI), "${Colors.ACCOUNT_NAME} = ? AND ${Colors.ACCOUNT_TYPE} = ?", ACCOUNT)
    }

    private fun asSync(uri: Uri): Uri = uri.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
      .appendQueryParameter(Calendars.ACCOUNT_NAME, NAME).appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()

    private fun at(text: String): Long = LocalDateTime.parse(text).atZone(rome).toInstant().toEpochMilli()
    private fun utc(text: String): Long = LocalDateTime.parse("${text}T00:00").toInstant(ZoneOffset.UTC).toEpochMilli()
  }

  /** Una data come la vede la persona. */
  private data class Date(val title: String, val begin: Long, val end: Long) {
    override fun toString() = "$title ${java.time.Instant.ofEpochMilli(begin).atZone(rome).toLocalDateTime()}–${java.time.Instant.ofEpochMilli(end).atZone(rome).toLocalDateTime()}"
  }

  /**
   * Fra gli strumenti e il calendario vero: passa tutto com'e', ma puo' far succedere qualcosa intorno alle scritture. Le scritture
   * di chi si mette in mezzo vanno dirette al calendario vero.
   */
  private class Between(private val target: ContentResolver) : ContentProvider() {
    /** Subito prima della prima scrittura dello strumento: un'altra app che arriva un attimo prima. */
    var before: (() -> Unit)? = null

    /** Subito dopo la prima scrittura dello strumento. */
    var after: (() -> Unit)? = null

    /** Vero = dopo la prima scrittura, e fino alla seconda, le date non si vedono: il controllo deve fallire e tornare indietro. */
    var hide = false
    var writes = 0

    private fun <T> write(block: () -> T): T {
      before?.let { before = null; it() }
      val out = block()
      writes++
      after?.let { after = null; it() }
      return out
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = target.getType(uri)
    override fun insert(uri: Uri, values: ContentValues?): Uri? = write { target.insert(uri, values) }
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = write { target.update(uri, values, selection, selectionArgs) }
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = write { target.delete(uri, selection, selectionArgs) }
    override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> = write { target.applyBatch(CalendarContract.AUTHORITY, operations) }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? =
      if (hide && writes == 1 && uri.toString().startsWith(Instances.CONTENT_URI.toString())) MatrixCursor(projection!!) else target.query(uri, projection, selection, selectionArgs, sortOrder)
  }

  private lateinit var between: Between
  private var calendarId = 0L
  private val asked = mutableListOf<String>()
  private var whileAsking: (() -> Unit)? = null

  @Before fun ownCalendar() {
    check(safe)
    clean()
    calendarId = ContentUris.parseId(checkNotNull(real.insert(asSync(Calendars.CONTENT_URI), ContentValues().apply {
      put(Calendars.ACCOUNT_NAME, NAME); put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL); put(Calendars.NAME, NAME); put(Calendars.CALENDAR_DISPLAY_NAME, NAME)
      put(Calendars.CALENDAR_COLOR, 0xFF336699.toInt()); put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, NAME)
      put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1); put(Calendars.CALENDAR_TIME_ZONE, rome.id)
    })))
    real.insert(asSync(Colors.CONTENT_URI), ContentValues().apply { put(Colors.COLOR_TYPE, Colors.TYPE_EVENT); put(Colors.COLOR_KEY, "7"); put(Colors.COLOR, 0xFF119955.toInt()) })
    fresh()
  }

  @After fun removeOwnCalendar() { if (safe) clean() }

  private fun fresh() { between = Between(real).apply { attachInfo(app, ProviderInfo().apply { authority = CalendarContract.AUTHORITY }) }; asked.clear(); whileAsking = null }

  private fun context(): PampaiToolContext {
    val resolver = ContentResolver.wrap(between)
    val wrapped = object : ContextWrapper(app) { override fun getContentResolver(): ContentResolver = resolver }
    return PampaiToolContext.isolated(
      wrapped, PampaiSettingsStore(app), rome, Locale.ITALY, now = { at("2026-12-21T12:00") }, actionsEnabled = true, permissions = { PermissionGate(app) },
      confirm = { _, title, detail -> asked += "$title ${detail.orEmpty()}"; whileAsking?.let { whileAsking = null; it() }; ConfirmationOutcome.CONFIRMED },
    )
  }

  private fun args(pairs: Array<out Pair<String, Any>>) = buildJsonObject {
    pairs.forEach { (key, value) -> when (value) { is Boolean -> put(key, value); is Number -> put(key, value); else -> put(key, value.toString()) } }
  }

  private fun create(vararg args: Pair<String, Any>) = runBlocking { EventoCreaTool().run(args(args), context()) }
  private fun modify(vararg args: Pair<String, Any>) = runBlocking { EventoModificaTool().run(args(args), context()) }
  private fun delete(vararg args: Pair<String, Any>) = runBlocking { EventoEliminaTool().run(args(args), context()) }

  private fun done(out: ToolOutput) = assertEquals(out.text, ToolOutcome.COMPLETED, out.result?.outcome)
  private fun refused(out: ToolOutput, why: String) = assertTrue(out.text, out.text.startsWith("errore") && out.text.contains(why))

  /** Le date del calendario di prova, lette dal calendario vero senza passare da [between]; con l'evento di ognuna. */
  private fun rows(from: Long = at("2025-01-01T00:00"), to: Long = at("2028-01-01T00:00")): List<Pair<Long, Date>> {
    val uri = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
    return checkNotNull(real.query(uri, arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.STATUS), "${Instances.CALENDAR_ID} = ?", arrayOf(calendarId.toString()), "${Instances.BEGIN} ASC")).use { c ->
      buildList { while (c.moveToNext()) if (c.getInt(4) != Instances.STATUS_CANCELED || c.isNull(4)) add(c.getLong(0) to Date(c.getString(1), c.getLong(2), c.getLong(3))) }
    }
  }

  private fun assertDates(step: String, expected: List<Date>) = assertEquals(step, expected.sortedBy { it.begin }.joinToString("\n"), rows().joinToString("\n") { it.second.toString() })

  private fun eventAt(begin: Long): Long = rows().single { it.second.begin == begin }.first

  private fun field(id: Long, column: String): String? = real.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), arrayOf(column), null, null, null)!!.use { c -> check(c.moveToFirst()); c.getString(0) }

  private fun reminders(id: Long): List<Int> = real.query(Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES), "event_id = ?", arrayOf(id.toString()), null)!!.use { c -> buildList { while (c.moveToNext()) add(c.getInt(0)) } }

  /** Una serie con avviso, luogo e colore. [sync] e' l'identita' finta sul server: `null` = sta solo sul telefono. */
  private fun series(first: Long, rule: String, sync: String?, allDay: Boolean = false): Long {
    val values = ContentValues().apply {
      put(Events.CALENDAR_ID, calendarId); put(Events.TITLE, "Lezione"); put(Events.DTSTART, first); put(Events.DURATION, if (allDay) "P1D" else "P3600S"); put(Events.RRULE, rule)
      put(Events.ALL_DAY, if (allDay) 1 else 0); put(Events.EVENT_TIMEZONE, if (allDay) "UTC" else rome.id); put(Events.EVENT_LOCATION, "Aula 1"); put(Events.EVENT_COLOR_KEY, "7")
      put(Events.STATUS, Events.STATUS_CONFIRMED); put(Events.DESCRIPTION, NOTES); sync?.let { put(Events._SYNC_ID, it) }
    }
    val id = ContentUris.parseId(checkNotNull(real.insert(if (sync == null) Events.CONTENT_URI else asSync(Events.CONTENT_URI), values)))
    checkNotNull(real.insert(if (sync == null) Reminders.CONTENT_URI else asSync(Reminders.CONTENT_URI), ContentValues().apply { put(Reminders.EVENT_ID, id); put(Reminders.MINUTES, 20); put(Reminders.METHOD, Reminders.METHOD_ALERT) }))
    return id
  }

  private fun invite(id: Long, sync: String?) = checkNotNull(real.insert(if (sync == null) Attendees.CONTENT_URI else asSync(Attendees.CONTENT_URI), ContentValues().apply {
    put(Attendees.EVENT_ID, id); put(Attendees.ATTENDEE_NAME, "Persona Finta"); put(Attendees.ATTENDEE_EMAIL, "persona.finta@example.invalid")
    put(Attendees.ATTENDEE_RELATIONSHIP, Attendees.RELATIONSHIP_ATTENDEE); put(Attendees.ATTENDEE_TYPE, Attendees.TYPE_REQUIRED); put(Attendees.ATTENDEE_STATUS, Attendees.ATTENDEE_STATUS_ACCEPTED)
  }))

  private fun guests(id: Long): List<String> = real.query(Attendees.CONTENT_URI, arrayOf(Attendees.ATTENDEE_NAME, Attendees.ATTENDEE_EMAIL, Attendees.ATTENDEE_STATUS), "event_id = ?", arrayOf(id.toString()), null)!!
    .use { c -> buildList { while (c.moveToNext()) add("${c.getString(0)} ${c.getString(1)} ${c.getInt(2)}") } }

  /** Le righe vive del calendario di prova, anche quelle che non si vedono fra le date. */
  private fun events(): Set<Long> = real.query(Events.CONTENT_URI, arrayOf(Events._ID), "${Events.CALENDAR_ID} = ? AND ${Events.DELETED} = 0", arrayOf(calendarId.toString()), null)!!.use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }

  /** Il lunedi' 21 dicembre 2026 a mezzogiorno e' «adesso»; la serie va di martedi' alle 17. Nessun cambio dell'ora fino a marzo. */
  private val first = at("2026-12-22T17:00")
  private fun lessons(count: Int) = List(count) { Date("Lezione", first + it * WEEK, first + it * WEEK + HOUR) }
  private fun day(n: Int) = java.time.LocalDate.of(2026, 12, 22).plusWeeks(n.toLong()).toString()

  /** Le due strade: la serie che sta solo sul telefono, e quella che sta (per finta) su un server. */
  private fun bothWays(block: (sync: String?, name: String) -> Unit) = listOf(null, "finto-1").forEach { sync ->
    ownCalendar()
    block(sync, if (sync == null) "solo telefono" else "sincronizzata")
  }

  @Test fun togliereUnaData() = bothWays { sync, name ->
    val id = series(first, "FREQ=WEEKLY;COUNT=6", sync)
    var expected = lessons(6)
    assertDates("$name: all'inizio", expected)
    for ((n, what) in listOf(2 to "in mezzo", 0 to "la prima", 5 to "l'ultima", 3 to "la prima di due di fila", 4 to "la seconda di due di fila")) {
      done(delete("id" to id, "data" to day(n)))
      expected = expected.filter { it.begin != first + n * WEEK }
      assertDates("$name: tolta $what", expected)
    }
  }

  @Test fun togliereAncheLultimaRimasta() = bothWays { sync, name ->
    val id = series(first, "FREQ=WEEKLY;COUNT=2", sync)
    done(delete("id" to id, "data" to day(1)))
    assertDates("$name: ne resta una", lessons(1))
    done(delete("id" to id, "data" to day(0)))
    assertDates("$name: non ne resta nessuna", emptyList())
  }

  @Test fun cambiareUnaData() = bothWays { sync, name ->
    val id = series(first, "FREQ=WEEKLY;COUNT=6", sync)
    invite(id, sync)
    val invited = guests(id)
    assertEquals("$name: un invitato", 1, invited.size)
    val expected = lessons(6).toMutableList()
    fun step(n: Int, what: String, vararg change: Pair<String, Any>, new: (Date) -> Date) {
      done(modify("id" to id, "data" to day(n), *change))
      expected[n] = new(expected[n])
      assertDates("$name: $what", expected)
      val changed = eventAt(expected[n].begin)
      assertTrue("$name: $what, un evento a parte", changed != id)
      assertEquals("$name: $what, avviso", listOf(20), reminders(changed))
      assertEquals("$name: $what, colore", "7", field(changed, Events.EVENT_COLOR_KEY))
      assertEquals("$name: $what, note", NOTES, field(changed, Events.DESCRIPTION))
      assertEquals("$name: $what, invitati", invited, guests(changed))
      assertEquals("$name: $what, luogo", if (what == "luogo") "Aula 9" else "Aula 1", field(changed, Events.EVENT_LOCATION))
    }
    step(1, "titolo", "titolo" to "Esame") { it.copy(title = "Esame") }
    step(2, "luogo", "luogo" to "Aula 9") { it }
    step(3, "ora", "inizio" to "alle 18:30") { it.copy(begin = it.begin + HOUR * 3 / 2, end = it.end + HOUR * 3 / 2) }
    step(4, "durata", "durata_minuti" to 90) { it.copy(end = it.begin + HOUR * 3 / 2) }
    step(0, "la prima", "inizio" to "alle 9") { it.copy(begin = it.begin - 8 * HOUR, end = it.end - 8 * HOUR) }
    step(5, "l'ultima", "inizio" to "2027-01-27 17:00") { it.copy(begin = it.begin + DAY, end = it.end + DAY) }
    assertEquals("$name: l'avviso della serie", listOf(20), reminders(id))
    assertEquals("$name: gli invitati della serie", invited, guests(id))
  }

  /** I dati aggiunti da un'altra app non si possono copiare in un evento a parte: su una serie del telefono non si tocca niente. */
  @Test fun datiDiUnAltraApp() {
    val id = series(first, "FREQ=WEEKLY;COUNT=4", null)
    checkNotNull(real.insert(asSync(ExtendedProperties.CONTENT_URI), ContentValues().apply { put(ExtendedProperties.EVENT_ID, id); put(ExtendedProperties.NAME, "prova"); put(ExtendedProperties.VALUE, "dato") }))
    refused(modify("id" to id, "data" to day(1), "inizio" to "alle 18"), "perderei una parte")
    assertDates("niente toccato", lessons(4))
    done(delete("id" to id, "data" to day(1)))
    assertDates("togliere una data si puo'", lessons(4).filterIndexed { i, _ -> i != 1 })
  }

  /** L'elenco che vede il modello: le stesse date del calendario, senza quelle tolte. */
  @Test fun elencoDelleDate() = bothWays { sync, name ->
    val id = series(first, "FREQ=WEEKLY;COUNT=4", sync)
    done(delete("id" to id, "data" to day(1)))
    done(modify("id" to id, "data" to day(2), "inizio" to "alle 20"))
    val out = runBlocking { EventiCalendarioTool().run(args(arrayOf("da" to "2026-12-22", "a" to "2027-01-31")), context()) }
    val listed = (out.result!!.data!!["items"] as JsonArray).map { ((it as JsonObject)["begin"] as JsonPrimitive).content.toLong() }
    assertEquals(name, rows().map { it.second.begin }, listed)
    assertEquals(name, listOf(first, first + 2 * WEEK + 3 * HOUR, first + 3 * WEEK), listed)
  }

  @Test fun ritoccareUnaDataGiaSpostata() {
    val id = series(first, "FREQ=WEEKLY;COUNT=4", "finto-1")
    done(modify("id" to id, "data" to day(1), "inizio" to "alle 18"))
    val moved = eventAt(first + WEEK + HOUR)
    val expected = lessons(4).toMutableList()
    done(modify("id" to moved, "inizio" to "alle 20", "titolo" to "Esame"))
    expected[1] = Date("Esame", first + WEEK + 3 * HOUR, first + WEEK + 4 * HOUR)
    assertDates("spostata due volte", expected)
    done(delete("id" to moved))
    assertDates("tolta: non deve tornare quella di prima", expected.filterIndexed { i, _ -> i != 1 })
  }

  @Test fun tuttaLaSerie() = bothWays { sync, name ->
    val id = series(first, "FREQ=WEEKLY;COUNT=6", sync)
    done(modify("id" to id, "tutta_la_serie" to true, "inizio" to "alle 18"))
    assertDates("$name: altra ora", lessons(6).map { it.copy(begin = it.begin + HOUR, end = it.end + HOUR) })
    done(modify("id" to id, "tutta_la_serie" to true, "durata_minuti" to 90))
    assertDates("$name: altra durata", lessons(6).map { it.copy(begin = it.begin + HOUR, end = it.begin + HOUR * 5 / 2) })
    done(modify("id" to id, "tutta_la_serie" to true, "titolo" to "Corso"))
    val renamed = lessons(6).map { Date("Corso", it.begin + HOUR, it.begin + HOUR * 5 / 2) }
    assertDates("$name: altro titolo", renamed)
    done(delete("id" to id, "data" to day(2)))
    refused(modify("id" to id, "tutta_la_serie" to true, "inizio" to "alle 10"), "date gia' tolte")
    assertDates("$name: con una data tolta l'ora non si cambia", renamed.filterIndexed { i, _ -> i != 2 })
    done(delete("id" to id, "tutta_la_serie" to true))
    assertDates("$name: tolta tutta", emptyList())
  }

  @Test fun giorniInteri() = bothWays { sync, name ->
    val start = utc("2026-12-22")
    val id = series(start, "FREQ=WEEKLY;COUNT=4", sync, allDay = true)
    val expected = MutableList(4) { Date("Lezione", start + it * WEEK, start + it * WEEK + DAY) }
    assertDates("$name: all'inizio", expected)
    done(modify("id" to id, "data" to day(2), "titolo" to "Festa"))
    expected[2] = expected[2].copy(title = "Festa")
    assertDates("$name: titolo di un giorno", expected)
    done(modify("id" to id, "data" to day(1), "inizio" to "2026-12-30"))
    expected[1] = Date("Lezione", utc("2026-12-30"), utc("2026-12-31"))
    assertDates("$name: un giorno spostato", expected)
    assertEquals("$name: resta un giorno intero", "1", field(eventAt(utc("2026-12-30")), Events.ALL_DAY))
    done(modify("id" to id, "data" to day(3), "inizio" to "2027-01-12 15:00"))
    expected[3] = Date("Lezione", at("2027-01-12T15:00"), at("2027-01-12T16:00"))
    assertDates("$name: un giorno intero diventa un'ora", expected)
    assertEquals("$name: non e' piu' un giorno intero", "0", field(eventAt(at("2027-01-12T15:00")), Events.ALL_DAY))
    ownCalendar()
    val other = series(start, "FREQ=WEEKLY;COUNT=4", sync, allDay = true)
    for (n in listOf(1, 0, 3)) done(delete("id" to other, "data" to day(n)))
    assertDates("$name: resta un giorno", listOf(Date("Lezione", start + 2 * WEEK, start + 2 * WEEK + DAY)))
  }

  @Test fun serieSenzaFine() = bothWays { sync, name ->
    val begins = generateSequence(LocalDateTime.parse("2025-10-07T17:00")) { it.plusWeeks(1) }.takeWhile { it < LocalDateTime.parse("2028-01-01T00:00") }.toList()
    val id = series(at("2025-10-07T17:00"), "FREQ=WEEKLY", sync)
    fun dates(hour: Long) = begins.map { b -> b.plusHours(hour).atZone(rome).toInstant().toEpochMilli().let { Date("Lezione", it, it + HOUR) } }
    assertDates("$name: all'inizio", dates(0))
    done(modify("id" to id, "tutta_la_serie" to true, "inizio" to "alle 18"))
    assertDates("$name: altra ora", dates(1))
    done(delete("id" to id, "data" to "2026-12-22"))
    val without = dates(1).filter { it.begin != at("2026-12-22T18:00") }
    assertDates("$name: tolta una data", without)
    done(modify("id" to id, "data" to "2026-12-29", "inizio" to "alle 20"))
    assertDates("$name: spostata una data", without.map { if (it.begin == at("2026-12-29T18:00")) it.copy(begin = it.begin + 2 * HOUR, end = it.end + 2 * HOUR) else it })
  }

  /** Una serie che finisce (`UNTIL`) a cavallo dell'ora legale (28 marzo 2027): cambiandole l'ora restano tutte le date, ultima compresa. */
  @Test fun oraLegale() = bothWays { sync, name ->
    val begins = List(6) { LocalDateTime.parse("2027-03-09T17:00").plusWeeks(it.toLong()) }
    fun dates(hour: Int) = begins.map { b -> b.withHour(hour).atZone(rome).toInstant().toEpochMilli().let { Date("Lezione", it, it + HOUR) } }
    for (hour in listOf(18, 9, 22)) {
      ownCalendar()
      val id = series(at("2027-03-09T17:00"), "FREQ=WEEKLY;UNTIL=20270413T150000Z", sync)
      assertDates("$name: all'inizio", dates(17))
      done(modify("id" to id, "tutta_la_serie" to true, "inizio" to "alle $hour"))
      assertDates("$name: alle $hour", dates(hour))
      done(delete("id" to id, "data" to "2027-03-30"))
      assertDates("$name: alle $hour, tolta la prima con l'ora legale", dates(hour).filterIndexed { i, _ -> i != 3 })
    }
  }

  /**
   * Serie corte lontane da adesso, dove una finestra attorno ad «adesso» sarebbe vuota. Non basta che la modifica riesca: se dopo la
   * scrittura le date spariscono davvero, o non si vedono, non deve dire «fatto».
   */
  @Test fun serieLontane() = bothWays { sync, name ->
    for (start in listOf("2027-02-19T17:00", "2026-10-20T17:00", "2025-03-04T17:00")) {
      ownCalendar()
      val id = series(at(start), "FREQ=DAILY;COUNT=2", sync)
      done(modify("id" to id, "tutta_la_serie" to true, "inizio" to "alle 18"))
      assertDates("$name: $start", List(2) { LocalDateTime.parse(start).plusHours(1).plusDays(it.toLong()).toString() }.map { Date("Lezione", at(it), at(it) + HOUR) })
      for (damage in listOf("rovinata", "nascosta")) {
        ownCalendar()
        val other = series(at(start), "FREQ=DAILY;COUNT=2", sync)
        val before = rows()
        assertEquals(2, before.size)
        if (damage == "nascosta") between.hide = true else between.after = { ruin(other); assertEquals("$name, $start: doveva rovinarsi", 1, rows().size) }
        refused(modify("id" to other, "tutta_la_serie" to true, "inizio" to "alle 18"), "rimesso tutto com'era")
        assertEquals("$name, $start, $damage", before, rows())
      }
    }
  }

  private val attempts = listOf<Pair<String, (Long) -> ToolOutput>>(
    "togliere una data" to { delete("id" to it, "data" to day(1)) },
    "spostare una data" to { modify("id" to it, "data" to day(1), "inizio" to "alle 20") },
    "un giorno prima" to { modify("id" to it, "data" to day(3), "inizio" to "2027-01-11 17:00") },
    "ora della serie" to { modify("id" to it, "tutta_la_serie" to true, "inizio" to "alle 20") },
    "durata della serie" to { modify("id" to it, "tutta_la_serie" to true, "durata_minuti" to 90) },
    "luogo della serie" to { modify("id" to it, "tutta_la_serie" to true, "luogo" to "Aula 9") },
  )

  /** Scrivere il solo inizio riduce una serie a una data, senza cambiarne la riga. */
  private fun ruin(id: Long) { real.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), ContentValues().apply { put(Events.DTSTART, field(id, Events.DTSTART)!!.toLong()) }, null, null) }

  /** Un'altra app cambia la riga [id]. */
  private fun other(id: Long, change: ContentValues.() -> Unit) = assertEquals(1, real.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), ContentValues().apply(change), null, null))

  /** Dopo la scrittura le date non si vedono: si torna indietro, e nel calendario vero dev'essere tutto com'era. */
  @Test fun ritornoIndietro() = bothWays { sync, name ->
    val title: Pair<String, (Long) -> ToolOutput> = "titolo della serie" to { modify("id" to it, "tutta_la_serie" to true, "titolo" to "Altro") }
    for ((what, act) in attempts + title) {
      ownCalendar()
      val id = series(first, "FREQ=WEEKLY;COUNT=5", sync)
      between.hide = true
      refused(act(id), "rimesso tutto com'era")
      assertEquals("$name, $what: scritto e poi annullato", 2, between.writes)
      assertDates("$name, $what", lessons(5))
      assertEquals("$name, $what: nessuna riga in piu'", setOf(id), events())
    }
  }

  /** Il guaio vero di Android: scrivere il solo inizio riduce la serie a una data. Il ritorno indietro la deve rifare tutta. */
  @Test fun serieRovinataDavvero() = bothWays { sync, name ->
    val id = series(first, "FREQ=WEEKLY;COUNT=5", sync)
    between.after = {
      ruin(id)
      assertEquals("$name: la serie doveva rovinarsi", 1, rows().size)
    }
    refused(modify("id" to id, "tutta_la_serie" to true, "inizio" to "alle 20"), "rimesso tutto com'era")
    assertDates(name, lessons(5))
  }

  @Test fun dataStaccataTornaComEra() {
    val id = series(first, "FREQ=WEEKLY;COUNT=4", "finto-1")
    done(modify("id" to id, "data" to day(1), "inizio" to "alle 18"))
    val before = rows()
    for (act in listOf<(Long) -> ToolOutput>({ modify("id" to it, "inizio" to "alle 21", "titolo" to "Altro") }, { delete("id" to it) })) {
      fresh()
      between.hide = true
      refused(act(eventAt(first + WEEK + HOUR)), "rimesso tutto com'era")
      assertEquals(before, rows())
    }
  }

  /** Un'altra app scrive durante ogni tipo di modifica: mentre si aspetta il si', un attimo prima della scrittura, un attimo dopo. */
  @Test fun qualcunAltroScriveDuranteOgniModifica() = bothWays { sync, name ->
    val whole: Pair<String, (Long) -> ToolOutput> = "togliere la serie" to { delete("id" to it, "tutta_la_serie" to true) }
    for ((what, act) in attempts + whole) {
      ownCalendar()
      var id = series(first, "FREQ=WEEKLY;COUNT=5", sync)
      whileAsking = { other(id) { put(Events.TITLE, "Esame") } }
      done(act(id))
      assertEquals("$name, $what: domanda rifatta", 2, asked.size)
      assertTrue("$name, $what: ${asked[1]}", asked[1].contains("Esame"))
      assertTrue("$name, $what: il titolo nuovo resta", rows().all { it.second.title == "Esame" })

      ownCalendar()
      id = series(first, "FREQ=WEEKLY;COUNT=5", sync)
      between.before = { other(id) { put(Events.TITLE, "Verifica") } }
      refused(act(id), "cambiato proprio adesso")
      assertDates("$name, $what: un attimo prima", lessons(5).map { it.copy(title = "Verifica") })
      assertEquals("$name, $what: nessuna riga in piu'", setOf(id), events())

      if (what == whole.first) continue
      // Le date non tornano, e intanto la riga l'ha cambiata un altro: il ritorno indietro non deve cancellare il suo lavoro.
      ownCalendar()
      id = series(first, "FREQ=WEEKLY;COUNT=5", sync)
      between.hide = true
      // Di una data sola sincronizzata la riga appena scritta e' l'eccezione, non la serie.
      var touched = id
      between.after = { touched = (events() - id).singleOrNull()?.takeIf { sync != null } ?: id; other(touched) { put(Events.DESCRIPTION, "scritto da un altro") } }
      val out = act(id)
      assertTrue("$name, $what: ${out.text}", out.result?.outcome != ToolOutcome.COMPLETED)
      assertEquals("$name, $what: un attimo dopo", "scritto da un altro", field(touched, Events.DESCRIPTION))
    }
  }

  /** Lo stesso per un evento che non si ripete e per una data gia' staccata. */
  @Test fun qualcunAltroScriveSuUnaDataSola() {
    val acts = listOf<(Long) -> ToolOutput>({ modify("id" to it, "inizio" to "alle 21") }, { modify("id" to it, "titolo" to "Altro") }, { delete("id" to it) })
    for (detached in listOf(false, true)) for (act in acts) {
      ownCalendar()
      val id = if (detached) {
        val whole = series(first, "FREQ=WEEKLY;COUNT=4", "finto-1")
        done(modify("id" to whole, "data" to day(1), "inizio" to "alle 18"))
        eventAt(first + WEEK + HOUR)
      } else {
        done(create("titolo" to "Lezione", "inizio" to "2026-12-23 15:00"))
        eventAt(at("2026-12-23T15:00"))
      }
      fresh()
      between.before = { other(id) { put(Events.TITLE, "Verifica") } }
      val before = rows().map { it.second.begin }
      refused(act(id), "cambiato proprio adesso")
      assertEquals(before, rows().map { it.second.begin })
      assertEquals("Verifica", field(id, Events.TITLE))
    }
  }

  /** Un'altra app scrive mentre la conferma e' aperta, o proprio un attimo prima: il suo lavoro resta. */
  @Test fun qualcunAltroScriveNelFrattempo() = bothWays { sync, name ->
    val id = series(first, "FREQ=WEEKLY;COUNT=5", sync)
    whileAsking = { other(id) { put(Events.TITLE, "Esame") } }
    done(delete("id" to id, "data" to day(1)))
    assertEquals("$name: domanda rifatta", 2, asked.size)
    assertTrue(asked[1], asked[1].contains("Esame"))
    val left = lessons(5).filterIndexed { i, _ -> i != 1 }.map { it.copy(title = "Esame") }
    assertDates("$name: durante la conferma", left)
    fresh()
    between.before = { other(id) { put(Events.TITLE, "Verifica") } }
    refused(delete("id" to id, "data" to day(2)), "cambiato proprio adesso")
    assertDates("$name: un attimo prima", left.map { it.copy(title = "Verifica") })
  }

  @Test fun ferieDiPiuGiorni() {
    done(create("titolo" to "Ferie", "inizio" to "2026-12-28", "fine" to "2026-12-30"))
    assertDates("create", listOf(Date("Ferie", utc("2026-12-28"), utc("2026-12-31"))))
    val id = eventAt(utc("2026-12-28"))
    done(modify("id" to id, "inizio" to "2027-01-04"))
    assertDates("spostate", listOf(Date("Ferie", utc("2027-01-04"), utc("2027-01-07"))))
    done(delete("id" to id))
    assertDates("tolte", emptyList())
  }

  @Test fun eventoSemplice() {
    done(create("titolo" to "Dentista", "inizio" to "2026-12-23 15:00", "durata_minuti" to 45, "luogo" to "Via Finta 1", "promemoria_minuti" to 30))
    val begin = at("2026-12-23T15:00")
    assertDates("creato", listOf(Date("Dentista", begin, begin + 45 * 60_000L)))
    val id = eventAt(begin)
    assertEquals(listOf(30), reminders(id))
    done(modify("id" to id, "inizio" to "alle 16", "titolo" to "Dentista nuovo"))
    assertDates("spostato", listOf(Date("Dentista nuovo", begin + HOUR, begin + HOUR + 45 * 60_000L)))
    assertEquals("Via Finta 1", field(id, Events.EVENT_LOCATION))
    done(delete("id" to id))
    assertDates("tolto", emptyList())
  }
}
