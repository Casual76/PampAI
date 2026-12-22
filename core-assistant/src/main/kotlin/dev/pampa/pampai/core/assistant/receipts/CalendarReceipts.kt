package dev.pampa.pampai.core.assistant.receipts

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.provider.CalendarContract
import dev.antigravity.fluidengine.ai.tools.*
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.device.CalendarSeries
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

object CalendarReceipts {
  /** Quale data di quale serie: serve a ricontrollare **quella**, non la serie intera. */
  fun occurrence(seriesId: Long, begin: Long): JsonObject = buildJsonObject { put("series", seriesId); put("begin", begin) }

  fun uncertain(message: String, id: Long? = null, occurrence: JsonObject? = null) = ToolOutput(message, result = ToolResultDetails(
    ToolOutcome.UNCERTAIN, data = occurrence?.let { buildJsonObject { put("occurrence", it) } }, entities = id?.let { listOf(entity(it)) }.orEmpty(),
    sources = listOf(ToolSourceRef("android.calendar")), error = ToolError("calendar_unverified", message)))
  private fun entity(id: Long) = ToolEntityRef("android.calendar", "event", id.toString(), ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id).toString())

  /**
   * Only an actual cursor establishes absence; null cursor/exception never means deleted.
   * [scope] dice quanto della serie e' cambiato (una data, o tutte). Senza, lo si ricava dalla riga riletta. Una data tolta
   * da una serie resta come riga annullata: per la persona non c'e' piu'.
   */
  suspend fun verify(context: Context, id: Long, expected: ContentValues = ContentValues(), deleted: Boolean = false, scope: String? = null): ToolOutput = withContext(Dispatchers.IO) {
    try {
      val fields = (listOf(
        CalendarContract.Events.TITLE,
        CalendarContract.Events.DTSTART,
        CalendarContract.Events.DTEND,
        CalendarContract.Events.ALL_DAY,
        CalendarContract.Events.EVENT_TIMEZONE,
        CalendarContract.Events.EVENT_LOCATION,
        CalendarContract.Events.DELETED,
        CalendarContract.Events.STATUS,
        CalendarContract.Events.RRULE,
        CalendarContract.Events.RDATE,
        CalendarContract.Events.ORIGINAL_INSTANCE_TIME,
        CalendarContract.Events.ORIGINAL_ALL_DAY,
      ) + expected.keySet()).distinct()
      val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
      val cursor = context.contentResolver.query(uri, fields.toTypedArray(), null, null, null)
        ?: return@withContext uncertain("Calendario non disponibile per rilettura", id)
      cursor.use { c ->
        val present = c.moveToFirst()
        val removed = !present || c.getInt(fields.indexOf(CalendarContract.Events.DELETED)) == 1 ||
          c.getString(fields.indexOf(CalendarContract.Events.STATUS)) == CalendarContract.Events.STATUS_CANCELED.toString()
        val matches = if (deleted) removed else !removed && expected.keySet().all { field -> c.getString(fields.indexOf(field)) == expected.getAsString(field) }
        val outcome = if (matches) ToolOutcome.COMPLETED else ToolOutcome.UNCERTAIN
        val snapshot = buildJsonObject {
          put("deleted", removed)
          if (present) fields.forEachIndexed { i, key -> if (!c.isNull(i)) put(key, c.getString(i)) }
          scope?.let { put("scope", it) }
          put("expected", buildJsonObject { expected.keySet().forEach { put(it, expected.getAsString(it)) } })
        }
        val card = if (!deleted && outcome == ToolOutcome.COMPLETED && present) eventCard(c, fields, id) else null
        val reach = (scope ?: if (present) scopeOf(c, fields) else null)?.let { " ($it)" }.orEmpty()
        ToolOutput(if (matches) "Calendario: stato riletto per evento #$id$reach" else "Calendario: stato richiesto non confermato per evento #$id$reach",
          result = ToolResultDetails(outcome,
            data = snapshot, entities = listOf(entity(id)), sources = listOf(ToolSourceRef("android.calendar")),
            freshness = ToolFreshness(observedAtMillis = System.currentTimeMillis()),
            error = if (matches) null else ToolError("readback_mismatch", "Stato richiesto non confermato"),
            card = card))
      }
    } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; uncertain("Rilettura calendario non riuscita", id) }
  }

  /** Vero se l'evento c'e' e si ripete, falso se non c'e' o non si ripete, `null` se il calendario non risponde. */
  suspend fun repeats(context: Context, id: Long): Boolean? = withContext(Dispatchers.IO) {
    runCatching {
      context.contentResolver.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id),
        arrayOf(CalendarContract.Events.RRULE, CalendarContract.Events.RDATE, CalendarContract.Events.DELETED), null, null, null)
        ?.use { c -> c.moveToFirst() && c.getString(2) != "1" && (!c.getString(0).isNullOrBlank() || !c.getString(1).isNullOrBlank()) }
    }.getOrNull()
  }

  /**
   * Rilegge **una data sola** tolta da una serie: non si vede piu', e c'e' scritto perche' (una riga annullata, o la data fra
   * quelle escluse). La serie che c'e' ancora non e' un errore: doveva restare.
   */
  suspend fun verifyOccurrence(context: Context, seriesId: Long, begin: Long, scope: String? = null): ToolOutput = withContext(Dispatchers.IO) {
    try {
      val resolver = context.contentResolver
      val columns = arrayOf(CalendarContract.Events.ALL_DAY, CalendarContract.Events.EXDATE)
      val row = resolver.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, seriesId), columns, null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null to null } ?: return@withContext uncertain("Calendario non disponibile per rilettura", seriesId, occurrence(seriesId, begin))
      val allDay = row.first == "1"
      val reach = scope ?: "solo la data ${Dates.label(Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate())}, le altre restano"
      val window = CalendarContract.Instances.CONTENT_URI.buildUpon().let { ContentUris.appendId(it, begin); ContentUris.appendId(it, begin + 1L); it.build() }
      val visible = resolver.query(window, arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.BEGIN), null, null, null)
        ?.use { c -> generateSequence { if (c.moveToNext()) c.getLong(0) to c.getLong(1) else null }.any { it.first == seriesId && it.second == begin } }
        ?: return@withContext uncertain("Calendario non disponibile per rilettura", seriesId, occurrence(seriesId, begin))
      val canceled = resolver.query(CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, CalendarContract.Events.STATUS),
        "${CalendarContract.Events.ORIGINAL_ID} = ? AND ${CalendarContract.Events.DELETED} = 0", arrayOf(seriesId.toString()), null)
        ?.use { c -> generateSequence { if (c.moveToNext()) c.getString(0) to c.getString(1) else null }.any { it.first == begin.toString() && it.second == CalendarContract.Events.STATUS_CANCELED.toString() } } == true
      val excluded = CalendarSeries.withExdate(null, begin) in row.second.orEmpty().split(',', '\n', ';')
      val done = !visible && (canceled || excluded)
      ToolOutput(if (done) "Calendario: stato riletto per evento #$seriesId ($reach)" else "Calendario: stato richiesto non confermato per evento #$seriesId ($reach)",
        result = ToolResultDetails(if (done) ToolOutcome.COMPLETED else ToolOutcome.UNCERTAIN,
          data = buildJsonObject { put("deleted", done); put("scope", reach); put("occurrence", occurrence(seriesId, begin)) },
          entities = listOf(entity(seriesId)), sources = listOf(ToolSourceRef("android.calendar")), freshness = ToolFreshness(observedAtMillis = System.currentTimeMillis()),
          error = if (done) null else ToolError("readback_mismatch", "Stato richiesto non confermato")))
    } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; uncertain("Rilettura calendario non riuscita", seriesId, occurrence(seriesId, begin)) }
  }

  /** Una data sola, o tutta la serie, da quello che dice la riga; `null` per un evento che non si ripete. */
  private fun scopeOf(c: Cursor, fields: List<String>): String? {
    fun value(column: String): String? = c.getString(fields.indexOf(column))?.takeIf { it.isNotBlank() }
    val original = value(CalendarContract.Events.ORIGINAL_INSTANCE_TIME)?.toLongOrNull()
    if (original != null) {
      val zone = if (value(CalendarContract.Events.ORIGINAL_ALL_DAY) == "1") ZoneOffset.UTC else ZoneId.systemDefault()
      return "solo la data ${Dates.label(Instant.ofEpochMilli(original).atZone(zone).toLocalDate())}, le altre restano"
    }
    return if (value(CalendarContract.Events.RRULE) != null || value(CalendarContract.Events.RDATE) != null) "tutta la serie, ogni data" else null
  }

  /** F12.pampai.7b · Costruisce la scheda `calendar/event` v1 validata dai campi riletti del calendario. */
  private fun eventCard(c: Cursor, fields: List<String>, id: Long): ToolCard? {
    fun value(column: String): String? {
      val idx = fields.indexOf(column)
      return if (idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
    }
    // La riga di una serie porta la prima data, non quella che interessa: niente scheda.
    if (!value(CalendarContract.Events.RRULE).isNullOrBlank() || !value(CalendarContract.Events.RDATE).isNullOrBlank()) return null
    val title = AnswerSources.clean(value(CalendarContract.Events.TITLE), 160) ?: return null
    val dtStart = value(CalendarContract.Events.DTSTART)?.toLongOrNull() ?: return null
    val dtEnd = value(CalendarContract.Events.DTEND)?.toLongOrNull()
    val allDay = value(CalendarContract.Events.ALL_DAY)?.toIntOrNull() == 1
    val zone = if (allDay) ZoneOffset.UTC else {
      value(CalendarContract.Events.EVENT_TIMEZONE)?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
    }
    val begin = Instant.ofEpochMilli(dtStart).atZone(zone)
    return ToolCard(
      domain = "calendar",
      view = "event",
      version = 1,
      fields = buildJsonObject {
        put("title", title)
        put("date", begin.toLocalDate().toString())
        if (allDay) {
          if (dtEnd != null && dtEnd > dtStart + 86_400_000L) {
            val endDate = Instant.ofEpochMilli(dtEnd - 1L).atZone(ZoneOffset.UTC).toLocalDate()
            if (endDate > begin.toLocalDate()) put("endDate", endDate.toString())
          }
        } else {
          put("time", "%02d:%02d".format(Locale.ROOT, begin.hour, begin.minute))
          if (dtEnd != null && dtEnd > dtStart) {
            val end = Instant.ofEpochMilli(dtEnd).atZone(zone)
            put("endTime", "%02d:%02d".format(Locale.ROOT, end.hour, end.minute))
            if (end.toLocalDate() > begin.toLocalDate()) put("endDate", end.toLocalDate().toString())
          }
        }
        AnswerSources.clean(value(CalendarContract.Events.EVENT_LOCATION), 160)?.let { put("place", it) }
        id.takeIf { it > 0L }?.let { put("id", it.toString()) }
      },
    ).validated()
  }
}
