package dev.pampa.pampai.core.assistant.receipts

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.provider.CalendarContract
import dev.antigravity.fluidengine.ai.tools.*
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.tools.Dates
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

object CalendarReceipts {
  fun uncertain(message: String, id: Long? = null) = ToolOutput(message, result = ToolResultDetails(
    ToolOutcome.UNCERTAIN, entities = id?.let { listOf(entity(it)) }.orEmpty(),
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

  /** Una data sola, o tutta la serie, da quello che dice la riga; `null` per un evento che non si ripete. */
  private fun scopeOf(c: Cursor, fields: List<String>): String? {
    fun value(column: String): String? = c.getString(fields.indexOf(column))?.takeIf { it.isNotBlank() }
    val original = value(CalendarContract.Events.ORIGINAL_INSTANCE_TIME)?.toLongOrNull()
    if (original != null) {
      val zone = if (value(CalendarContract.Events.ORIGINAL_ALL_DAY) == "1") ZoneOffset.UTC else ZoneId.systemDefault()
      return "solo la data ${Dates.label(Instant.ofEpochMilli(original).atZone(zone).toLocalDate())}, le altre restano"
    }
    return if (value(CalendarContract.Events.RRULE) != null) "tutta la serie, ogni data" else null
  }

  /** F12.pampai.7b · Costruisce la scheda `calendar/event` v1 validata dai campi riletti del calendario. */
  private fun eventCard(c: Cursor, fields: List<String>, id: Long): ToolCard? {
    fun value(column: String): String? {
      val idx = fields.indexOf(column)
      return if (idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
    }
    // La riga di una serie porta la prima data, non quella che interessa: niente scheda.
    if (!value(CalendarContract.Events.RRULE).isNullOrBlank()) return null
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
