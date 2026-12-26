package dev.pampa.pampai.core.assistant.tools.device

import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Il calendario di Android come si comporta davvero (AOSP `CalendarProvider2` e `CalendarInstancesHelper`), difetti compresi:
 *
 * - le date visibili stanno in una tabella a parte ([instances]) che si rifa' solo per l'evento toccato, e **guardando solo i
 *   campi scritti**: senza `DTSTART` non cambia niente; con `DTSTART` ma senza `RRULE` la serie diventa una data sola;
 * - una data cambiata si lega alla serie **solo** con `ORIGINAL_SYNC_ID`. Su una serie mai sincronizzata manca: scrivere
 *   un'eccezione svuota le date della serie, e quando si rifanno tutte la data tolta ricompare;
 * - cancellare una serie sincronizzata la segna `DELETED = 1`, non toglie la riga;
 * - una data annullata senza `ORIGINAL_SYNC_ID` resta fra le date, con `eventStatus = 2`;
 * - un evento non puo' avere insieme DTEND e DURATION; in un'eccezione DTEND e' vietato.
 */
internal class AospCalendar : ContentProvider() {
  // Le stesse prove fatte sul calendario vero di Android 17 sono in AospCalendarTest.
  val rows = linkedMapOf<Long, ContentValues>()
  var primaryId = 1L
  var primaryName = "Calendario di prova"
  val reminders = mutableListOf<ContentValues>()
  val attendees = mutableListOf<ContentValues>()
  val extended = mutableListOf<ContentValues>()
  val writes = mutableListOf<String>()

  /** Come fallisce la prossima eccezione: "nullo", "argomento", "permesso", "guasto". */
  var refusal: String? = null

  /** Un guaio dopo ogni scrittura, per provare il controllo e il ritorno indietro. */
  var damage: (AospCalendar.() -> Unit)? = null

  /** Qualcun altro (una sincronizzazione) arriva un attimo prima della prossima scrittura. */
  var race: (AospCalendar.() -> Unit)? = null

  /** I colori che il calendario conosce: un altro si rifiuta. */
  val colors = mutableSetOf<String>()
  val instances = linkedMapOf<Long, List<Pair<Long, Long>>>()
  private val fixed = mutableMapOf<Long, List<Long>>()
  private var expanded = false
  private var next = 900L

  fun series(
    id: Long, starts: List<Long>, millis: Long, allDay: Boolean = false, zone: String = "Europe/Rome", rule: String = "FREQ=WEEKLY;COUNT=${starts.size}",
    syncId: String? = "sync-$id", account: String = "com.google", extra: ContentValues.() -> Unit = {},
  ) {
    rows[id] = ContentValues().apply {
      put(Events.TITLE, "Lezione di prova"); put(Events.DTSTART, starts.first()); put(Events.DURATION, "P${millis / 1000}S"); put(Events.RRULE, rule)
      put(Events.ALL_DAY, if (allDay) 1 else 0); put(Events.EVENT_TIMEZONE, zone); put(Events.STATUS, 1); put(Events.DELETED, 0); put(Events.CALENDAR_ID, 1)
      put(Events.ACCOUNT_TYPE, account); syncId?.let { put(Events._SYNC_ID, it) }; extra()
    }
    fixed.remove(id)
    if (dates(rows[id]!!, id) != starts) fixed[id] = starts
    expanded = false
  }

  /** Le date le decide la regola, non l'elenco dato a [series]. */
  fun useRule(id: Long) { fixed.remove(id); expanded = false }

  fun single(id: Long, extra: ContentValues.() -> Unit) {
    rows[id] = ContentValues().apply { put(Events.ALL_DAY, 0); put(Events.EVENT_TIMEZONE, "Europe/Rome"); put(Events.DELETED, 0); put(Events.CALENDAR_ID, 1); put(Events.ACCOUNT_TYPE, "com.google"); extra() }
    expanded = false
  }

  /** Quello che la persona vede: id, inizio, fine. Le righe annullate le app le nascondono. */
  fun visible(): List<Triple<Long, Long, Long>> = table().filter { rows[it.first]!!.getAsInteger(Events.STATUS) != Events.STATUS_CANCELED }

  /** La tabella `Instances` com'e', righe annullate comprese. */
  fun table(): List<Triple<Long, Long, Long>> {
    if (!expanded) { instances.clear(); expand(rows.keys.toList()); expanded = true }
    return instances.flatMap { (id, list) -> list.map { Triple(id, it.first, it.second) } }.sortedBy { it.second }
  }

  /** Android rifa' tutte le date (cambio di fuso, riavvio, una finestra piu' larga): i fantasmi si vedono adesso. */
  fun expandAgain() { expanded = false }

  private fun ContentValues.text(key: String): String? = getAsString(key)?.takeIf { it.isNotEmpty() }
  private fun repeats(row: ContentValues) = row.text(Events.RRULE) != null || row.text(Events.RDATE) != null

  private fun length(row: ContentValues): Long = row.getAsLong(Events.DTEND)?.let { it - row.getAsLong(Events.DTSTART) } ?: durationOf(row.text(Events.DURATION)!!)

  private fun durationOf(text: String): Long {
    val m = Regex("P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matchEntire(text) ?: throw IllegalArgumentException("durata $text")
    val (d, h, min, s) = m.groupValues.drop(1).map { it.toLongOrNull() ?: 0L }
    return ((d * 24 + h) * 60 + min) * 60_000L + s * 1_000L
  }

  private val compact = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

  /** `RecurrenceSet.parseRecurrenceDates`: righe separate, un fuso davanti facoltativo, la `Z` vince sul fuso. */
  private fun parseDates(text: String?): Set<Long> = text.orEmpty().split("\n").filter { it.isNotEmpty() }.flatMap { line ->
    val zone = if (';' in line) ZoneId.of(line.substringBefore(';')) else ZoneOffset.UTC
    // Come `String.split` di Java: le virgole in fondo non contano, una davanti invece rompe la riga.
    line.substringAfter(';').split(",").dropLastWhile { it.isEmpty() }.map { raw ->
      when {
        raw.endsWith("Z") -> LocalDateTime.parse(raw.dropLast(1), compact).toInstant(ZoneOffset.UTC).toEpochMilli()
        'T' in raw -> LocalDateTime.parse(raw, compact).atZone(zone).toInstant().toEpochMilli()
        else -> LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay(zone).toInstant().toEpochMilli()
      }
    }
  }.toSet()

  private fun dates(row: ContentValues, id: Long): List<Long> {
    val zone: ZoneId = if (row.getAsInteger(Events.ALL_DAY) == 1) ZoneOffset.UTC else ZoneId.of(row.getAsString(Events.EVENT_TIMEZONE))
    val rule = row.text(Events.RRULE)?.split(";")?.associate { it.substringBefore('=') to it.substringAfter('=') }
    val first: ZonedDateTime = Instant.ofEpochMilli(row.getAsLong(Events.DTSTART)).atZone(zone)
    val byRule = if (rule == null) emptyList() else {
      // Una serie senza fine si guarda per sei anni: piu' di quanto l'app chieda mai.
      val until = rule["UNTIL"]?.let { parseDates(it).single() } ?: if ("COUNT" in rule) Long.MAX_VALUE else first.plusYears(6).toInstant().toEpochMilli()
      val step = rule["INTERVAL"]?.toLong() ?: 1L
      val days = rule["BYDAY"]?.split(",")?.map { listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU").indexOf(it).toLong() }
      generateSequence(0L) { it + step }.flatMap { n ->
        when (rule["FREQ"]) {
          "DAILY" -> sequenceOf(first.plusDays(n))
          "YEARLY" -> sequenceOf(first.plusYears(n)).filter { it.dayOfMonth == first.dayOfMonth }
          "MONTHLY" -> sequenceOf(first.plusMonths(n)).filter { it.dayOfMonth == first.dayOfMonth }
          else -> if (days == null) sequenceOf(first.plusWeeks(n)) else first.plusWeeks(n).let { week -> days.asSequence().map { week.minusDays(week.dayOfWeek.value - 1L).plusDays(it) } }
        }
      }.map { it.toInstant().toEpochMilli() }.filter { it >= row.getAsLong(Events.DTSTART) }.take(rule["COUNT"]?.toInt() ?: 10_000).takeWhile { it <= until }.toList()
    }
    return (((fixed[id] ?: byRule) + parseDates(row.text(Events.RDATE))).distinct() - parseDates(row.text(Events.EXDATE))).sorted()
  }

  /** `performInstanceExpansion` su [ids]. */
  private fun expand(ids: List<Long>) {
    val found = ids.associateWith { id ->
      val row = rows[id]!!
      val length = length(row)
      (if (repeats(row)) dates(row, id) else listOf(row.getAsLong(Events.DTSTART))).map { it to it + length }.toMutableList()
    }
    ids.map { rows[it]!! }.forEach { exception ->
      val original = exception.text(Events.ORIGINAL_SYNC_ID) ?: return@forEach
      ids.filter { rows[it]!!.text(Events._SYNC_ID) == original }.forEach { series -> found[series]!!.removeAll { it.first == exception.getAsLong(Events.ORIGINAL_INSTANCE_TIME) } }
    }
    // Lo stato si guarda solo per un'eccezione legata al server: le altre righe annullate restano in tabella.
    found.forEach { (id, list) ->
      val row = rows[id]!!
      val canceled = row.text(Events.ORIGINAL_SYNC_ID) != null && row.getAsInteger(Events.STATUS) == Events.STATUS_CANCELED
      if (row.getAsInteger(Events.DELETED) != 1 && !canceled) instances[id] = list
    }
  }

  /**
   * `updateInstancesLocked`: guarda solo i campi scritti ([written]). Con un'eccezione senza `ORIGINAL_SYNC_ID` svuota la serie e
   * rifa' solo la riga [id].
   */
  private fun refresh(id: Long, written: ContentValues) {
    if (!expanded) return
    val start = written.getAsLong(Events.DTSTART) ?: return
    instances.remove(id)
    if (listOf(Events.RRULE, Events.RDATE, Events.ORIGINAL_ID, Events.ORIGINAL_SYNC_ID).none { written.text(it) != null }) {
      instances[id] = listOf(start to (written.getAsLong(Events.DTEND) ?: start))
      return
    }
    val row = rows[id]!!
    val sync = row.text(Events.ORIGINAL_SYNC_ID) ?: row.text(Events._SYNC_ID)
    if (sync == null) {
      val recurrence = row.getAsLong(Events.ORIGINAL_ID) ?: id
      instances.keys.removeAll { it == recurrence || rows[it]?.getAsLong(Events.ORIGINAL_ID) == recurrence }
      expand(listOf(id))
    } else {
      val related = rows.filterValues { it.text(Events._SYNC_ID) == sync || it.text(Events.ORIGINAL_SYNC_ID) == sync }.keys.toList()
      instances.keys.removeAll(related.toSet())
      expand(related)
    }
  }

  private fun validate(row: ContentValues) {
    val end = row.getAsLong(Events.DTEND) != null
    val duration = row.text(Events.DURATION) != null
    require(row.getAsLong(Events.DTSTART) != null) { "DTSTART cannot be empty." }
    require(end || duration) { "DTEND and DURATION cannot both be null for an event." }
    require(!(end && duration)) { "Cannot have both DTEND and DURATION in an event" }
  }

  /** `LAST_DATE`: la fine dell'ultima data, vuota per una serie che non finisce. */
  private fun lastDate(id: Long): String? {
    val row = rows[id]!!
    if (!repeats(row)) return (row.getAsLong(Events.DTSTART) + length(row)).toString()
    val rule = row.text(Events.RRULE)
    if (rule != null && "COUNT" !in rule && "UNTIL" !in rule) return null
    return dates(row, id).lastOrNull()?.let { (it + length(row)).toString() }
  }

  /** Le condizioni che l'app scrive: `colonna = ?`, `colonna = 0` e `colonna IS NULL`, tutte insieme. */
  private fun matching(selection: String, args: Array<out String>?): List<Long> = rows.keys.filter { id ->
    var next = 0
    selection.split(" AND ").all { part ->
      val key = part.substringBefore(' ')
      val value = if (key == Events._ID) id.toString() else rows[id]!!.getAsString(key)
      when {
        part.endsWith(" IS NULL") -> value == null
        part.endsWith(" = ?") -> value == args!![next++]
        part.endsWith(" = 0") -> (value ?: "0") == "0"
        else -> error("condizione non prevista: $part")
      }
    }
  }

  private fun hurry() { race?.let { race = null; it(this) } }

  private fun written(what: String) { writes += what; damage?.let { it(this) } }

  override fun onCreate() = true
  override fun getType(uri: Uri): String? = null

  override fun insert(uri: Uri, values: ContentValues?): Uri? {
    val given = ContentValues(values)
    when (uri) {
      Reminders.CONTENT_URI -> { reminders += given; return ContentUris.withAppendedId(uri, reminders.size.toLong()) }
      CalendarContract.Attendees.CONTENT_URI -> { attendees += given; return ContentUris.withAppendedId(uri, attendees.size.toLong()) }
      Events.CONTENT_URI -> {
        require(given.keySet().none { it in setOf(Events._SYNC_ID, Events.DIRTY) }) { "Only sync adapters may write" }
        given.text(Events.EVENT_COLOR_KEY)?.let { require(it in colors) { "No color exists for account" } }
        validate(given)
        val id = next++
        rows[id] = given.apply { put(Events.DELETED, 0); if (Events.ACCOUNT_TYPE !in keySet()) put(Events.ACCOUNT_TYPE, "LOCAL") }
        refresh(id, given)
        written("insert $uri")
        return ContentUris.withAppendedId(uri, id)
      }
    }
    require(uri.toString().startsWith(Events.CONTENT_EXCEPTION_URI.toString())) { "Unknown URL $uri" }
    writes += "insert $uri"
    when (refusal) {
      "nullo" -> return null
      "argomento" -> throw IllegalArgumentException("no")
      "permesso" -> throw SecurityException("no")
      "guasto" -> throw IllegalStateException("no")
    }
    val seriesId = ContentUris.parseId(uri)
    val series = rows[seriesId] ?: return null
    require(Events.ORIGINAL_INSTANCE_TIME in given.keySet()) { "Exceptions must specify ORIGINAL_INSTANCE_TIME" }
    require(ALLOWED.containsAll(given.keySet())) { "vietato in un'eccezione: ${given.keySet() - ALLOWED}" }
    if (series.text(Events.RRULE) == null || series.text(Events.ORIGINAL_ID) != null) return null
    val row = ContentValues(series).apply { putAll(given) }
    val start = given.getAsLong(Events.DTSTART) ?: given.getAsLong(Events.ORIGINAL_INSTANCE_TIME)
    row.put(Events.DTSTART, start); row.put(Events.DTEND, start + durationOf(row.getAsString(Events.DURATION)))
    row.put(Events.ORIGINAL_ID, seriesId); row.put(Events.ORIGINAL_SYNC_ID, series.getAsString(Events._SYNC_ID)); row.put(Events.ORIGINAL_ALL_DAY, series.getAsInteger(Events.ALL_DAY))
    listOf(Events._SYNC_ID, Events.RRULE, Events.RDATE, Events.EXDATE, Events.EXRULE, Events.DURATION).forEach { row.remove(it) }
    val id = next++
    rows[id] = row
    reminders.filter { it.getAsLong("event_id") == seriesId }.forEach { reminders += ContentValues(it).apply { put("event_id", id) } }
    refresh(id, row)
    damage?.let { it(this) }
    return ContentUris.withAppendedId(uri, id)
  }

  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
    hurry()
    if (uri == Events.CONTENT_URI) return matching(selection!!, selectionArgs).sumOf { update(ContentUris.withAppendedId(uri, it), values, null, null) }
    val id = ContentUris.parseId(uri)
    val row = rows[id] ?: return 0
    val merged = ContentValues(row).apply { putAll(values) }
    validate(merged)
    rows[id] = merged
    if (values!!.keySet().any { it in setOf(Events.RRULE, Events.DTSTART) }) fixed.remove(id)
    refresh(id, values)
    if (values.getAsInteger(Events.STATUS) == Events.STATUS_CANCELED) instances.remove(id)
    written("update $uri")
    return 1
  }

  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
    hurry()
    if (refusal == "eliminazione") throw SecurityException("no")
    if (uri == Events.CONTENT_URI) return matching(selection!!, selectionArgs).sumOf { delete(ContentUris.withAppendedId(uri, it), null, null) }
    val id = ContentUris.parseId(uri)
    val row = rows[id] ?: return 0.also { writes += "delete $uri" }
    if (repeats(row) || row.text(Events.ORIGINAL_ID) != null) expanded = false
    if (row.text(Events._SYNC_ID) == null) {
      rows.remove(id)
      if (repeats(row)) rows.values.removeAll { it.getAsLong(Events.ORIGINAL_ID) == id }
      listOf(reminders, attendees).forEach { list -> list.removeAll { it.getAsLong("event_id") == id } }
    } else {
      row.put(Events.DELETED, 1)
      rows.entries.removeAll { it.value.getAsLong(Events.ORIGINAL_ID) == id && it.value.text(Events._SYNC_ID) == null }
    }
    instances.remove(id)
    written("delete $uri")
    return 1
  }

  /** Tutto o niente, come la transazione vera. */
  override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
    hurry()
    val saved = rows.mapValues { ContentValues(it.value) }
    val shown = instances.toMap()
    val lists = listOf(reminders, attendees).map { it.toList() }
    return try { super.applyBatch(operations) } catch (e: Exception) {
      rows.clear(); rows.putAll(saved); instances.clear(); instances.putAll(shown)
      listOf(reminders, attendees).forEachIndexed { i, list -> list.clear(); list.addAll(lists[i]) }
      throw e
    }
  }

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
    val cols = projection ?: arrayOf(Events._ID)
    val cursor = MatrixCursor(cols)
    // «event_id = ?», e per un avviso anche i minuti e il modo.
    val keys = selection.orEmpty().split(" AND ").map { it.substringBefore(' ') }
    fun related(list: List<ContentValues>) = list.filter { row -> keys.withIndex().all { (i, key) -> row.getAsString(key) == selectionArgs!![i] } }.forEach { row -> cursor.addRow(cols.map { row.getAsString(it) }) }
    when {
      uri == CalendarContract.Calendars.CONTENT_URI -> cursor.addRow(cols.map {
        when (it) {
          CalendarContract.Calendars._ID -> primaryId
          CalendarContract.Calendars.CALENDAR_DISPLAY_NAME -> primaryName
          CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL -> CalendarContract.Calendars.CAL_ACCESS_OWNER
          else -> 1
        }
      })
      uri == Reminders.CONTENT_URI -> related(reminders)
      uri == CalendarContract.Attendees.CONTENT_URI -> related(attendees)
      uri == CalendarContract.ExtendedProperties.CONTENT_URI -> related(extended)
      uri.toString().startsWith(Instances.CONTENT_URI.toString()) -> {
        val (from, to) = uri.pathSegments.takeLast(2).map { it.toLong() }
        table().filter { (_, begin, end) -> begin <= to && end >= from }.forEach { (id, begin, end) ->
          cursor.addRow(cols.map { when (it) { Instances.EVENT_ID -> id; Instances.BEGIN -> begin; Instances.END -> end; else -> rows[id]!!.getAsString(it) } })
        }
      }
      uri == Events.CONTENT_URI -> matching(selection!!, selectionArgs).forEach { id -> cursor.addRow(cols.map { if (it == Events._ID) id else rows[id]!!.getAsString(it) }) }
      else -> ContentUris.parseId(uri).takeIf { it in rows }?.let { id -> cursor.addRow(cols.map { if (it == Events.LAST_DATE) lastDate(id) else rows[id]!!.getAsString(it) }) }
    }
    return cursor
  }

  private companion object {
    val ALLOWED = setOf(Events.TITLE, Events.EVENT_LOCATION, Events.DTSTART, Events.DURATION, Events.STATUS, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.ORIGINAL_INSTANCE_TIME)
  }
}
