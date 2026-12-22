package dev.pampa.pampai.core.assistant.tools.device

import android.content.ContentUris
import android.content.ContentValues
import android.database.sqlite.SQLiteException
import android.provider.CalendarContract.Events
import dev.antigravity.fluidengine.ai.tools.Args.bool
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * La riga di un evento nel calendario di Android. Un evento che si ripete e' **una riga sola** con la sua regola: scrivere
 * su quella riga tocca tutte le date. Una data cambiata a parte e' una riga sua, con [originalId] che porta alla serie.
 */
internal data class EventRow(
  val id: Long,
  val title: String,
  val start: Long,
  val end: Long?,
  val allDay: Boolean,
  val timeZone: String?,
  val status: Int?,
  val rrule: String?,
  val rdate: String?,
  val exdate: String?,
  val exrule: String?,
  val originalId: Long?,
) {
  val repeats: Boolean get() = rrule != null || rdate != null
}

/** Che cosa tocca davvero una modifica o un'eliminazione. */
internal sealed interface CalendarTarget {
  /** Non si tocca niente: [why] dice al modello che cosa chiedere. */
  data class Refused(val why: String) : CalendarTarget

  /** Un evento che non si ripete, o una data gia' staccata dalla sua serie. */
  data class Single(val row: EventRow) : CalendarTarget

  /** Una sola data ([begin]-[end]) di un evento che si ripete. */
  data class Occurrence(val row: EventRow, val begin: Long, val end: Long) : CalendarTarget

  /** Tutte le date: solo se la persona l'ha chiesto in modo esplicito. */
  data class Series(val row: EventRow) : CalendarTarget
}

/** L'esito della richiesta di cambiare una data sola. */
internal sealed interface ExceptionWrite {
  data class Created(val id: Long) : ExceptionWrite
  data object Rejected : ExceptionWrite
  data object Unknown : ExceptionWrite
}

internal object CalendarSeries {
  const val REJECTED = "il calendario non ha accettato di cambiare solo quella data: non ho toccato niente, nemmeno le altre date"

  suspend fun row(ctx: PampaiToolContext, id: Long): EventRow? = withContext(Dispatchers.IO) {
    val columns = arrayOf(
      Events.TITLE, Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.STATUS, Events.RRULE, Events.RDATE,
      Events.EXDATE, Events.EXRULE, Events.ORIGINAL_ID, Events.DELETED,
    )
    runCatching {
      ctx.app.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), columns, null, null, null)?.use { c ->
        if (!c.moveToFirst()) return@use null
        fun text(column: String) = c.getString(columns.indexOf(column))?.takeIf { it.isNotBlank() }
        // Una data tolta dalla serie resta come riga annullata: per la persona non c'e' piu'.
        if (text(Events.DELETED) == "1" || text(Events.STATUS) == Events.STATUS_CANCELED.toString()) return@use null
        EventRow(
          id = id, title = text(Events.TITLE) ?: "(senza titolo)", start = text(Events.DTSTART)?.toLongOrNull() ?: return@use null,
          end = text(Events.DTEND)?.toLongOrNull(), allDay = text(Events.ALL_DAY) == "1", timeZone = text(Events.EVENT_TIMEZONE),
          status = text(Events.STATUS)?.toIntOrNull(), rrule = text(Events.RRULE), rdate = text(Events.RDATE), exdate = text(Events.EXDATE),
          exrule = text(Events.EXRULE), originalId = text(Events.ORIGINAL_ID)?.toLongOrNull(),
        )
      }
    }.getOrNull()
  }

  /** Quale evento, e quanto della serie. Nel dubbio non si tocca niente. */
  suspend fun target(args: JsonObject, ctx: PampaiToolContext): CalendarTarget {
    val id = args.int("id")?.toLong() ?: return CalendarTarget.Refused("manca l'id")
    val row = row(ctx, id) ?: return CalendarTarget.Refused("evento #$id non trovato")
    val rawDay = args.str("data")
    val whole = args.bool("tutta_la_serie") == true
    val day = rawDay?.let { Dates.moment(it, ctx.today)?.takeIf { m -> m.date != null } ?: return CalendarTarget.Refused("non capisco la data \"$it\": usa 2026-09-12") }
    if (whole && day != null) return CalendarTarget.Refused("o una data sola (`data`) o tutta la serie, non tutte e due: chiedi all'utente quale")
    if (!row.repeats) {
      if (whole && row.originalId != null) return CalendarTarget.Refused("#$id e' una data cambiata a parte: per tutta la serie usa l'id #${row.originalId}")
      if (day != null) {
        val zone = zoneOf(row.allDay, ctx)
        val first = date(row.start, zone)
        val last = date(((row.end ?: row.start) - 1).coerceAtLeast(row.start), zone)
        if (day.date!! !in first..last) return CalendarTarget.Refused("l'evento #$id e' di ${Dates.label(first)}, non di ${Dates.label(day.date)}: chiedi all'utente quale")
      }
      return CalendarTarget.Single(row)
    }
    if (whole) return CalendarTarget.Series(row)
    if (day == null) return CalendarTarget.Refused("\"${row.title}\" si ripete: non ho toccato niente. Chiedi all'utente quale data e passala in `data`; tutta_la_serie solo se vuole tutte le date")
    val onDay = runCatching { occurrences(ctx, row, day.date!!) }.getOrElse {
      if (it is CancellationException) throw it
      return CalendarTarget.Refused("calendario non disponibile: non ho toccato niente")
    }
    val found = onDay.filter { day.time == null || Instant.ofEpochMilli(it.begin).atZone(ctx.zone).toLocalTime() == day.time }
    return when (found.size) {
      1 -> CalendarTarget.Occurrence(row, found.single().begin, found.single().end)
      0 -> CalendarTarget.Refused("\"${row.title}\" non c'e' ${Dates.label(day.date!!)}${day.time?.let { " alle $it" } ?: ""}: non ho toccato niente. Guarda le date con eventi_calendario o chiedi all'utente quale")
      else -> CalendarTarget.Refused("${Dates.label(day.date!!)} \"${row.title}\" c'e' piu' volte (${found.joinToString { hour(it.begin, ctx) }}): chiedi quale e aggiungi l'ora a `data`")
    }
  }

  /** Le date della serie che cominciano in [day], come le mostra eventi_calendario. Un giorno di margine per i giorni interi, che stanno in UTC. */
  suspend fun occurrences(ctx: PampaiToolContext, row: EventRow, day: LocalDate): List<CalendarEvent> {
    val from = day.minusDays(1).atStartOfDay(ctx.zone).toInstant().toEpochMilli()
    val to = day.plusDays(2).atStartOfDay(ctx.zone).toInstant().toEpochMilli()
    return CalendarAccess.instances(ctx, from, to, null).filter { it.eventId == row.id && date(it.begin, zoneOf(it.allDay, ctx)) == day }.distinctBy { it.begin }
  }

  /** Vero se la serie ha date tolte, aggiunte o cambiate a parte: sono legate all'ora di inizio e spostandola si perderebbero. */
  suspend fun hasSpecialDates(ctx: PampaiToolContext, row: EventRow): Boolean {
    if (row.rdate != null || row.exdate != null || row.exrule != null) return true
    return withContext(Dispatchers.IO) {
      runCatching {
        ctx.app.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID), "${Events.ORIGINAL_ID} = ? AND ${Events.DELETED} = 0", arrayOf(row.id.toString()), null)
          ?.use { it.moveToFirst() } ?: true
      }.getOrDefault(true)
    }
  }

  /** Chiede ad Android di cambiare una data sola. Un rifiuto non ripiega mai sulla serie. */
  suspend fun writeException(ctx: PampaiToolContext, seriesId: Long, values: ContentValues): ExceptionWrite = withContext(Dispatchers.IO) {
    try {
      val id = ctx.app.contentResolver.insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, seriesId), values)?.let { ContentUris.parseId(it) }
      if (id == null || id <= 0L) ExceptionWrite.Rejected else ExceptionWrite.Created(id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: IllegalArgumentException) {
      ExceptionWrite.Rejected
    } catch (e: UnsupportedOperationException) {
      ExceptionWrite.Rejected
    } catch (e: SecurityException) {
      ExceptionWrite.Rejected
    } catch (e: SQLiteException) {
      ExceptionWrite.Rejected
    } catch (e: Exception) {
      ExceptionWrite.Unknown
    }
  }

  /** La fine della serie (`UNTIL`) si sposta quanto l'inizio: se no l'ultima data puo' sparire. */
  fun shiftUntil(rrule: String, deltaMillis: Long): String = Regex("UNTIL=(\\d{8}T\\d{6})").replace(rrule) { m ->
    val until = LocalDateTime.parse(m.groupValues[1], UNTIL_FORMAT).plus(deltaMillis, ChronoUnit.MILLIS)
    "UNTIL=${until.format(UNTIL_FORMAT)}"
  }

  fun zoneOf(allDay: Boolean, ctx: PampaiToolContext): ZoneId = if (allDay) ZoneOffset.UTC else ctx.zone

  fun date(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

  fun hour(millis: Long, ctx: PampaiToolContext): String = hour(Instant.ofEpochMilli(millis).atZone(ctx.zone).toLocalTime())

  fun hour(time: LocalTime): String = "%02d:%02d".format(time.hour, time.minute)

  /** «martedì 22 dicembre 2026 alle 17:00», per le conferme che legge la persona. */
  fun spoken(millis: Long, allDay: Boolean, ctx: PampaiToolContext): String =
    Dates.spoken(date(millis, zoneOf(allDay, ctx))) + if (allDay) "" else " alle ${hour(millis, ctx)}"

  /** Per la ricevuta di una data sola. */
  fun onlyDate(millis: Long, allDay: Boolean, ctx: PampaiToolContext): String =
    "solo la data ${Dates.label(date(millis, zoneOf(allDay, ctx)))}, le altre restano"

  private val UNTIL_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
}
