package dev.pampa.pampai.core.assistant.tools.device

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.ExtendedProperties
import android.provider.CalendarContract.Reminders
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.receipts.CalendarReceipts
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Una data che si vede nel calendario. */
internal data class Shown(val id: Long, val begin: Long, val end: Long)

/** L'orario nuovo di ogni data di una serie: l'ora [time] nel fuso [home] (il giorno resta) e la durata [length]. `null` = come adesso. */
internal class SeriesShift(private val home: ZoneId, private val time: LocalTime?, private val length: Long?) {
  fun of(shown: Shown): Shown {
    val begin = if (time == null) shown.begin else LocalDateTime.of(CalendarSeries.date(shown.begin, home), time).atZone(home).toInstant().toEpochMilli()
    return Shown(shown.id, begin, begin + (length ?: (shown.end - shown.begin)))
  }

  fun day(shown: Shown): LocalDate = CalendarSeries.date(shown.begin, home)
}

/** Le date di una serie prima di scrivere, e la finestra in cui sono state guardate. */
internal class SeriesSnapshot(val seriesId: Long, val from: Long, val to: Long, val shown: Set<Shown>)

/**
 * Scrivere su una data sola di una serie, e **controllare** che sia successo proprio quello: la data chiesta non c'e' piu' (o e'
 * quella nuova) e tutte le altre ci sono ancora. Se non torna si rimette com'era quando si puo', e la ricevuta non dice «fatto».
 */
internal object CalendarOneDate {
  const val UNDONE = "il calendario non ha cambiato bene quella data: ho rimesso tutto com'era, nessuna data e' cambiata. Si puo' fare dall'app Calendario"
  const val CHECK = "Ho provato a cambiare una data sola, ma le date della serie non tornano. Controlla nell'app Calendario; non ripeto"
  const val UNREADABLE = "Ho scritto nel calendario ma non riesco a rileggerlo: controlla nell'app Calendario"

  /** Le date della serie attorno a [around]. Due mesi bastano quasi sempre; per una serie annuale si guarda piu' lontano. */
  suspend fun look(ctx: PampaiToolContext, seriesId: Long, around: Long): SeriesSnapshot? {
    for (days in listOf(62L, 800L)) {
      val from = around - days * CalendarSeries.DAY
      val to = around + days * CalendarSeries.DAY
      val shown = shown(ctx, seriesId, from, to) ?: return null
      if (shown.size > 1 || days > 62L) return SeriesSnapshot(seriesId, from, to, shown)
    }
    return null
  }

  private suspend fun shown(ctx: PampaiToolContext, seriesId: Long, from: Long, to: Long, extra: Long? = null): Set<Shown>? {
    val ids = (CalendarSeries.exceptionIds(ctx, seriesId) ?: return null) + setOfNotNull(seriesId, extra)
    return runCatching { CalendarAccess.instances(ctx, from, to, null) }.getOrNull()?.filter { it.eventId in ids }?.map { Shown(it.eventId, it.begin, it.end) }?.toSet()
  }

  /** Vero solo se e' sparita [gone], c'e' [new] (se c'e' da esserci) e il resto e' identico. `null` se non si riesce a rileggere. */
  private suspend fun onlyThat(ctx: PampaiToolContext, before: SeriesSnapshot, gone: Shown, new: Shown?): Boolean? {
    val after = shown(ctx, before.seriesId, before.from, before.to, new?.id) ?: return null
    if (after.filterTo(HashSet()) { it.id != new?.id } != before.shown - gone) return false
    if (new == null) return true
    val there = runCatching { CalendarAccess.instances(ctx, new.begin, new.end, null) }.getOrNull() ?: return null
    return there.count { it.eventId == new.id } == 1 && there.any { it.eventId == new.id && it.begin == new.begin && it.end == new.end }
  }

  /** Il controllo dopo la scrittura: [receipt] solo se tutto torna, altrimenti [undo] e un messaggio chiaro. */
  suspend fun settle(ctx: PampaiToolContext, before: SeriesSnapshot, gone: Shown, new: Shown?, receipt: suspend () -> ToolOutput, undo: suspend () -> Boolean): ToolOutput = withContext(NonCancellable) {
    val occurrence = CalendarReceipts.occurrence(before.seriesId, gone.begin)
    when (onlyThat(ctx, before, gone, new)) {
      true -> receipt()
      null -> CalendarReceipts.uncertain(UNREADABLE, before.seriesId, occurrence)
      false -> {
        val restored = undo() && shown(ctx, before.seriesId, before.from, before.to) == before.shown
        if (restored) ToolOutput.error(UNDONE) else CalendarReceipts.uncertain(CHECK, before.seriesId, occurrence)
      }
    }
  }

  /** Toglie l'eccezione appena creata, solo se non e' ancora partita verso il server: li' sarebbe una data cancellata. */
  suspend fun dropException(ctx: PampaiToolContext, id: Long): Boolean = withContext(Dispatchers.IO) {
    runCatching {
      val uri = ContentUris.withAppendedId(Events.CONTENT_URI, id)
      val fresh = ctx.app.contentResolver.query(uri, arrayOf(Events._SYNC_ID), null, null, null)?.use { it.moveToFirst() && it.getString(0).isNullOrBlank() } == true
      fresh && ctx.app.contentResolver.delete(uri, null, null) == 1
    }.getOrDefault(false)
  }

  /** I valori di adesso delle colonne [keys], per poterli rimettere. */
  suspend fun current(ctx: PampaiToolContext, id: Long, keys: Set<String>): ContentValues? = withContext(Dispatchers.IO) {
    if (keys.isEmpty()) return@withContext ContentValues()
    val columns = keys.toTypedArray()
    runCatching {
      ctx.app.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), columns, null, null, null)?.use { c ->
        if (!c.moveToFirst()) null else ContentValues().apply { columns.forEachIndexed { i, key -> if (c.isNull(i)) putNull(key) else put(key, c.getString(i)) } }
      }
    }.getOrNull()
  }

  suspend fun update(ctx: PampaiToolContext, id: Long, values: ContentValues): Int? = withContext(Dispatchers.IO) {
    runCatching { ctx.app.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), values, null, null) }.getOrNull()
  }

  /** Per un calendario che sta solo sul telefono: la data esce dalla regola della serie, senza un'eccezione. */
  suspend fun removeLocal(ctx: PampaiToolContext, target: CalendarTarget.Occurrence): ToolOutput {
    val row = target.row
    val before = look(ctx, row.id, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED)
    val scope = CalendarSeries.onlyDate(target.begin, row.allDay, ctx)
    val rows = update(ctx, row.id, withoutDate(row, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED))
    if (rows != 1) {
      return if (look(ctx, row.id, target.begin)?.shown == before.shown) ToolOutput.error(CalendarSeries.REJECTED)
      else CalendarReceipts.uncertain(CHECK, row.id, CalendarReceipts.occurrence(row.id, target.begin))
    }
    return settle(ctx, before, Shown(row.id, target.begin, target.end), null,
      receipt = { CalendarReceipts.verifyOccurrence(ctx.app, row.id, target.begin, scope) },
      undo = { update(ctx, row.id, asBefore(row)) == 1 })
  }

  /** Come [removeLocal], piu' un evento nuovo al posto della data tolta: insieme, o niente. */
  suspend fun changeLocal(ctx: PampaiToolContext, target: CalendarTarget.Occurrence, copy: EventCopy, changes: ContentValues): ToolOutput {
    val row = target.row
    val before = look(ctx, row.id, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED)
    val series = ContentUris.withAppendedId(Events.CONTENT_URI, row.id)
    val event = ContentValues(copy.event).apply { putAll(changes) }
    val operations = arrayListOf(
      ContentProviderOperation.newUpdate(series).withValues(withoutDate(row, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED)).withExpectedCount(1).build(),
      ContentProviderOperation.newInsert(Events.CONTENT_URI).withValues(event).build(),
    )
    copy.reminders.forEach { operations += ContentProviderOperation.newInsert(Reminders.CONTENT_URI).withValues(it).withValueBackReference(Reminders.EVENT_ID, 1).build() }
    copy.attendees.forEach { operations += ContentProviderOperation.newInsert(Attendees.CONTENT_URI).withValues(it).withValueBackReference(Attendees.EVENT_ID, 1).build() }
    val written = withContext(Dispatchers.IO) { runCatching { ctx.app.contentResolver.applyBatch(CalendarContract.AUTHORITY, operations) } }
    val id = written.getOrNull()?.getOrNull(1)?.uri?.let { runCatching { ContentUris.parseId(it) }.getOrNull() }
    if (id == null) {
      // Il gruppo e' tutto o niente: si dice «niente» solo se le date sono davvero quelle di prima.
      return if (look(ctx, row.id, target.begin)?.shown == before.shown) ToolOutput.error(CalendarSeries.REJECTED)
      else CalendarReceipts.uncertain(CHECK, row.id, CalendarReceipts.occurrence(row.id, target.begin))
    }
    val new = Shown(id, changes.getAsLong(Events.DTSTART), changes.getAsLong(Events.DTEND))
    val undo: suspend () -> Boolean = {
      withContext(Dispatchers.IO) {
        runCatching {
          ctx.app.contentResolver.applyBatch(CalendarContract.AUTHORITY, arrayListOf(
            ContentProviderOperation.newUpdate(series).withValues(asBefore(row)).withExpectedCount(1).build(),
            ContentProviderOperation.newDelete(ContentUris.withAppendedId(Events.CONTENT_URI, id)).withExpectedCount(1).build(),
          ))
        }.isSuccess
      }
    }
    if (EventCopy.of(ctx, id)?.sameExtras(copy) != true) {
      return if (undo() && look(ctx, row.id, target.begin)?.shown == before.shown) ToolOutput.error(UNDONE)
      else CalendarReceipts.uncertain(CHECK, row.id, CalendarReceipts.occurrence(row.id, target.begin))
    }
    return settle(ctx, before, Shown(row.id, target.begin, target.end), new,
      receipt = { CalendarReceipts.verify(ctx.app, id, changes, scope = CalendarSeries.onlyDate(target.begin, row.allDay, ctx)) }, undo = undo)
  }

  /** La serie senza la data che comincia a [begin], con la regola intera. */
  private fun withoutDate(row: EventRow, begin: Long): ContentValues? =
    CalendarSeries.wholeRule(row, ContentValues().apply { put(Events.EXDATE, CalendarSeries.withExdate(row.exdate, begin)) })

  /** La regola com'era. Quello che non c'era va scritto vuoto, se no resterebbe quello nuovo. */
  private fun asBefore(row: EventRow): ContentValues = (CalendarSeries.wholeRule(row, ContentValues()) ?: ContentValues()).apply {
    for (key in listOf(Events.RRULE, Events.RDATE, Events.EXDATE, Events.EXRULE)) if (key !in keySet()) putNull(key)
  }

  /** Quello che serve per rimettere una riga da sola: Android rifa' la sua data solo se si riscrive anche l'inizio. */
  val PLACE = setOf(Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.EVENT_TIMEZONE)

  /** Le date di [row] vicino ad adesso; se la serie e' tutta lontana, attorno al suo inizio. `null` se non se ne vede nessuna. */
  private suspend fun lookSeries(ctx: PampaiToolContext, row: EventRow): SeriesSnapshot? =
    listOf(ctx.now(), row.start).firstNotNullOfOrNull { around -> look(ctx, row.id, around)?.takeIf { seen -> seen.shown.any { it.id == row.id } } }

  /** Cambia tutte le date e controlla che ci siano ancora tutte, con l'ora e la durata chieste. Se no, rimette com'era. */
  suspend fun changeSeries(ctx: PampaiToolContext, row: EventRow, changes: ContentValues, shift: SeriesShift, receipt: suspend () -> ToolOutput): ToolOutput {
    val timing = changes.keySet().any { it in setOf(Events.DTSTART, Events.DURATION, Events.RRULE) }
    val before = lookSeries(ctx, row) ?: return ToolOutput.error(SERIES_UNSEEN)
    val words = current(ctx, row.id, changes.keySet() - setOf(Events.DTSTART, Events.DURATION, Events.RRULE)) ?: return ToolOutput.error(SERIES_UNSEEN)
    val values = if (timing) CalendarSeries.wholeRule(row, changes) ?: return ToolOutput.error(SERIES_UNSEEN) else changes
    // Ai bordi della finestra una data spostata puo' entrare o uscire: si confrontano i giorni interi di mezzo.
    val zone = ZoneOffset.UTC
    val inside = CalendarSeries.date(before.from, zone).plusDays(2)..CalendarSeries.date(before.to, zone).minusDays(2)
    val expected = before.shown.filter { shift.day(it) in inside }.map { if (it.id == row.id) shift.of(it) else it }.toSet()
    return withContext(NonCancellable) {
      val rows = update(ctx, row.id, values)
      val after = shown(ctx, row.id, before.from, before.to)
      when {
        after == null -> CalendarReceipts.uncertain(UNREADABLE, row.id)
        rows == 1 && after.filter { shift.day(it) in inside }.toSet() == expected -> receipt()
        rows != 1 && after == before.shown -> ToolOutput.error("il calendario non ha accettato la modifica: non ho toccato niente")
        else -> {
          val restored = update(ctx, row.id, (if (timing) asBefore(row) else ContentValues()).apply { putAll(words) }) == 1 && shown(ctx, row.id, before.from, before.to) == before.shown
          if (restored) ToolOutput.error(SERIES_UNDONE) else CalendarReceipts.uncertain(CHECK_SERIES, row.id)
        }
      }
    }
  }

  /** Dopo aver tolto tutta la serie: quante sue date si vedono ancora. `null` se il calendario non risponde. */
  suspend fun left(ctx: PampaiToolContext, row: EventRow): Int? {
    var most = 0
    for (around in listOf(ctx.now(), row.start)) most = maxOf(most, (look(ctx, row.id, around) ?: return null).shown.size)
    return most
  }

  const val SERIES_UNSEEN = "non riesco a vedere le date di questa serie, quindi non potrei controllarle: non ho toccato niente. Si fa dall'app Calendario"
  const val SERIES_UNDONE = "il calendario non ha cambiato bene la serie: ho rimesso tutto com'era. Si puo' fare dall'app Calendario"
  const val CHECK_SERIES = "Ho provato a cambiare tutta la serie, ma le sue date non tornano. Controlla nell'app Calendario; non ripeto"
}

/** Tutto quello che la persona perderebbe se una data diventasse un evento a se' senza portarselo dietro. */
internal class EventCopy private constructor(val event: ContentValues, val reminders: List<ContentValues>, val attendees: List<ContentValues>, private val hasMore: Boolean) {
  /** Android non lascia copiare le proprieta' aggiunte da altre app: allora la copia non sarebbe fedele. */
  val faithful: Boolean get() = !hasMore

  fun sameExtras(other: EventCopy): Boolean =
    reminders.map { it.toString() }.sorted() == other.reminders.map { it.toString() }.sorted() && attendees.map { it.getAsString(Attendees.ATTENDEE_EMAIL).orEmpty() }.sorted() == other.attendees.map { it.getAsString(Attendees.ATTENDEE_EMAIL).orEmpty() }.sorted()

  companion object {
    const val NOT_FAITHFUL = "per cambiare solo quella data perderei una parte dell'evento (avvisi, invitati o dati di un'altra app): non ho toccato niente. Si fa dall'app Calendario"

    private val COLUMNS = arrayOf(
      Events.CALENDAR_ID, Events.TITLE, Events.DESCRIPTION, Events.EVENT_LOCATION, Events.EVENT_COLOR, Events.EVENT_COLOR_KEY, Events.STATUS,
      Events.EVENT_TIMEZONE, Events.EVENT_END_TIMEZONE, Events.ALL_DAY, Events.ACCESS_LEVEL, Events.AVAILABILITY, Events.HAS_ATTENDEE_DATA,
      Events.GUESTS_CAN_MODIFY, Events.GUESTS_CAN_INVITE_OTHERS, Events.GUESTS_CAN_SEE_GUESTS, Events.ORGANIZER, Events.CUSTOM_APP_PACKAGE, Events.CUSTOM_APP_URI,
    )

    /** `null` se anche solo una parte non si riesce a leggere. */
    suspend fun of(ctx: PampaiToolContext, id: Long): EventCopy? {
      val event = CalendarOneDate.current(ctx, id, COLUMNS.toSet()) ?: return null
      // Una colonna vuota non si scrive: cosi' vale il valore di serie.
      event.keySet().toList().filter { event.get(it) == null }.forEach { event.remove(it) }
      val reminders = rows(ctx, android.provider.CalendarContract.Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES, Reminders.METHOD), id) ?: return null
      val attendees = rows(ctx, Attendees.CONTENT_URI, arrayOf(Attendees.ATTENDEE_NAME, Attendees.ATTENDEE_EMAIL, Attendees.ATTENDEE_RELATIONSHIP, Attendees.ATTENDEE_TYPE,
        Attendees.ATTENDEE_STATUS, Attendees.ATTENDEE_IDENTITY, Attendees.ATTENDEE_ID_NAMESPACE), id) ?: return null
      val more = rows(ctx, ExtendedProperties.CONTENT_URI, arrayOf(ExtendedProperties.NAME), id) ?: return null
      return EventCopy(event, reminders, attendees, more.isNotEmpty())
    }

    private suspend fun rows(ctx: PampaiToolContext, uri: android.net.Uri, columns: Array<String>, id: Long): List<ContentValues>? = withContext(Dispatchers.IO) {
      runCatching {
        ctx.app.contentResolver.query(uri, columns, "event_id = ?", arrayOf(id.toString()), null)?.use { c ->
          buildList { while (c.moveToNext()) add(ContentValues().apply { columns.forEachIndexed { i, key -> if (!c.isNull(i)) put(key, c.getString(i)) } }) }
        }
      }.getOrNull()
    }
  }
}
