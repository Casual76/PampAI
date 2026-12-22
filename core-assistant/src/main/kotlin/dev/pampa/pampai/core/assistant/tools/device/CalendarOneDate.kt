package dev.pampa.pampai.core.assistant.tools.device

import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentUris
import android.content.ContentValues
import android.content.OperationApplicationException
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.ExtendedProperties
import android.provider.CalendarContract.Reminders
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.receipts.CalendarReceipts
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.badArguments
import dev.pampa.pampai.core.assistant.tools.notPossible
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

/** Le date di una serie prima di scrivere, e le finestre in cui sono state guardate. */
internal class SeriesSnapshot(val seriesId: Long, val ranges: List<LongRange>, val shown: Set<Shown>)

/** La domanda di conferma per una scrittura gia' decisa. Due domande uguali (testo e [key]) chiedono la stessa cosa. */
internal data class CalendarQuestion(val tool: String, val title: String, val detail: String?, val key: String)

/** Perche' non si tocca niente. [noRetry]: riscrivere gli argomenti non servirebbe, lo si dice alla persona. */
internal interface Refusal {
  val why: String
  val noRetry: Boolean
}

/**
 * Chiede il si' e poi **rilegge**: mentre la domanda e' aperta possono passare minuti e arrivare una sincronizzazione. Se quello che
 * la persona ha confermato non e' piu' vero, si chiede di nuovo coi dati nuovi. [read] rilegge tutto da capo; [question] e' `null`
 * se non c'e' piu' niente da fare, e allora il piano e' un [Refusal].
 */
internal suspend fun <P> confirmFresh(ctx: PampaiToolContext, first: P, read: suspend () -> P, question: (P) -> CalendarQuestion?): Pair<P?, ToolOutput?> {
  var plan = first
  repeat(3) { round ->
    // Qui non si e' ancora chiesto ne' scritto niente.
    val asked = question(plan) ?: return null to (plan as Refusal).let { if (it.noRetry) notPossible(it.why) else badArguments(it.why) }
    val detail = if (round == 0) asked.detail else listOfNotNull("È cambiato mentre aspettavo: controlla di nuovo.", asked.detail).joinToString(" ")
    ctx.confirm(asked.tool, asked.title, detail)?.let { return null to it }
    val fresh = read()
    val now = question(fresh) ?: return null to ToolOutput.error("mentre aspettavo il si' l'evento e' cambiato: ${(fresh as Refusal).why}")
    if (now == asked) return fresh to null
    plan = fresh
  }
  return null to ToolOutput.error("l'evento continua a cambiare mentre chiedo conferma: non ho toccato niente, riprova fra poco")
}

/**
 * Scrivere su una serie e **controllare** che sia successo proprio quello: le date chieste sono cambiate e tutte le altre ci sono
 * ancora. Se non torna si rimette com'era quando si puo', e la ricevuta non dice «fatto». Ogni scrittura, e ogni ritorno
 * indietro, vale solo se la riga e' ancora quella che ci si aspetta ([RowState]).
 */
internal object CalendarOneDate {
  const val UNDONE = "il calendario non ha cambiato bene quella data: ho rimesso tutto com'era, nessuna data e' cambiata. Si puo' fare dall'app Calendario"
  const val CHECK = "Ho provato a cambiare una data sola, ma le date della serie non tornano. Controlla nell'app Calendario; non ripeto"
  const val UNREADABLE = "Ho scritto nel calendario ma non riesco a rileggerlo: controlla nell'app Calendario"
  const val SERIES_UNSEEN = "non riesco a vedere le date di questa serie, quindi non potrei controllarle: non ho toccato niente. Si fa dall'app Calendario"
  const val SERIES_UNDONE = "il calendario non ha cambiato bene la serie: ho rimesso tutto com'era. Si puo' fare dall'app Calendario"
  const val CHECK_SERIES = "Ho provato a cambiare tutta la serie, ma le sue date non tornano. Controlla nell'app Calendario; non ripeto"

  private const val NEAR = 62L
  private const val FAR = 800L
  private const val EDGE = 5L

  private fun around(center: Long, days: Long): LongRange = center - days * CalendarSeries.DAY..center + days * CalendarSeries.DAY

  /**
   * Le date della serie attorno a [center], che e' **una sua data vera**, piu' la prima e l'ultima se non sono lontane anni. `null`
   * se non c'e' con che cosa confrontare: la serie continua altrove ma qui non se ne vede un'altra data.
   */
  suspend fun look(ctx: PampaiToolContext, seriesId: Long, center: Long): SeriesSnapshot? {
    val extent = CalendarSeries.extent(ctx, seriesId) ?: return null
    val ends = if (extent.exists) listOfNotNull(extent.first, extent.last).filter { it in around(center, FAR) }.map { around(it, EDGE) } else emptyList()
    for (days in listOf(NEAR, FAR)) {
      val ranges = listOf(around(center, days)) + ends
      val shown = shown(ctx, seriesId, ranges) ?: return null
      if (shown.any { it.begin != center }) return SeriesSnapshot(seriesId, ranges, shown)
      val whole = !extent.exists || extent.first in ranges.first() && extent.last != null && extent.last in ranges.first()
      if (whole) return SeriesSnapshot(seriesId, ranges, shown)
    }
    return null
  }

  /** Come [look], attorno a [date]: ci deve essere proprio lei, se no l'evento non e' piu' quello di prima. */
  private suspend fun lookAt(ctx: PampaiToolContext, seriesId: Long, date: Shown): SeriesSnapshot? = look(ctx, seriesId, date.begin)?.takeIf { date in it.shown }

  private suspend fun shown(ctx: PampaiToolContext, seriesId: Long, ranges: List<LongRange>, extra: Long? = null): Set<Shown>? {
    val ids = (CalendarSeries.exceptionIds(ctx, seriesId) ?: return null) + setOfNotNull(seriesId, extra)
    return ranges.flatMapTo(HashSet()) { range ->
      val found = runCatching { CalendarAccess.instances(ctx, range.first, range.last, null) }.getOrNull() ?: return null
      found.filter { it.eventId in ids }.map { Shown(it.eventId, it.begin, it.end) }
    }
  }

  /** Vero se le date sono di nuovo, o ancora, quelle di [before]. */
  private suspend fun unchanged(ctx: PampaiToolContext, before: SeriesSnapshot): Boolean = shown(ctx, before.seriesId, before.ranges) == before.shown

  /** Vero solo se e' sparita [gone], c'e' [new] (se c'e' da esserci) e il resto e' identico. `null` se non si riesce a rileggere. */
  private suspend fun onlyThat(ctx: PampaiToolContext, before: SeriesSnapshot, gone: Shown, new: Shown?): Boolean? {
    val after = shown(ctx, before.seriesId, before.ranges, new?.id) ?: return null
    if (after.filterTo(HashSet()) { it.id != new?.id } != before.shown - gone) return false
    if (new == null) return true
    val there = runCatching { CalendarAccess.instances(ctx, new.begin, new.end, null) }.getOrNull() ?: return null
    return there.count { it.eventId == new.id } == 1 && there.any { it.eventId == new.id && it.begin == new.begin && it.end == new.end }
  }

  /** Il controllo dopo la scrittura: [receipt] solo se tutto torna, altrimenti [undo] e un messaggio chiaro ([unsure] e' la ricevuta incerta). */
  private suspend fun settle(
    ctx: PampaiToolContext, before: SeriesSnapshot, gone: Shown, new: Shown?, unsure: (String) -> ToolOutput, receipt: suspend () -> ToolOutput, undo: suspend () -> Boolean,
  ): ToolOutput = when (onlyThat(ctx, before, gone, new)) {
    true -> receipt()
    null -> unsure(UNREADABLE)
    false -> if (undo() && unchanged(ctx, before)) ToolOutput.error(UNDONE) else unsure(CHECK)
  }

  /** I valori di adesso delle colonne [keys]. */
  suspend fun current(ctx: PampaiToolContext, id: Long, keys: Set<String>): ContentValues? = withContext(Dispatchers.IO) {
    if (keys.isEmpty()) return@withContext ContentValues()
    val columns = keys.toTypedArray()
    runCatching {
      ctx.app.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), columns, null, null, null)?.use { c ->
        if (!c.moveToFirst()) null else ContentValues().apply { columns.forEachIndexed { i, key -> if (c.isNull(i)) putNull(key) else put(key, c.getString(i)) } }
      }
    }.getOrNull()
  }

  /** Scrive [values] se la riga e' ancora [state]: 1 fatto, 0 la riga e' cambiata, `null` non si sa. */
  suspend fun update(ctx: PampaiToolContext, state: RowState, values: ContentValues): Int? = withContext(Dispatchers.IO) {
    runCatching { ctx.app.contentResolver.update(Events.CONTENT_URI, values, state.selection, state.args) }.getOrNull()
  }

  /** Elimina la riga se e' ancora [state]: gli stessi numeri di [update]. */
  suspend fun delete(ctx: PampaiToolContext, state: RowState): Int? = withContext(Dispatchers.IO) {
    runCatching { ctx.app.contentResolver.delete(Events.CONTENT_URI, state.selection, state.args) }.getOrNull()
  }

  /** Una data sola di una serie sincronizzata, con un'eccezione di Android. [new] e' `null` se la data si toglie. */
  suspend fun exception(ctx: PampaiToolContext, target: CalendarTarget.Occurrence, values: ContentValues, new: Pair<Long, Long>?, scope: String, receipt: suspend (Long) -> ToolOutput): ToolOutput {
    val row = target.row
    val unsure = { message: String -> CalendarReceipts.uncertain(message, row.id, CalendarReceipts.occurrence(row.id, target.begin)) }
    val before = lookAt(ctx, row.id, Shown(row.id, target.begin, target.end)) ?: return ToolOutput.error(SERIES_UNSEEN)
    return withContext(NonCancellable) {
      when (val written = CalendarSeries.writeException(ctx, row.state, values)) {
        ExceptionWrite.Rejected -> ToolOutput.error(CalendarSeries.REJECTED)
        ExceptionWrite.Changed -> ToolOutput.error(CalendarSeries.CHANGED)
        ExceptionWrite.Unknown -> unsure("Invio non verificato ($scope)")
        is ExceptionWrite.Created -> {
          // Si toglie solo l'eccezione appena scritta, e solo se non e' ancora partita verso il server: li' sarebbe una data cancellata.
          val mine = RowState.of(ctx, written.id)?.takeIf { it.carries(values, row.state) && !it.synced }
          settle(ctx, before, Shown(row.id, target.begin, target.end), new?.let { Shown(written.id, it.first, it.second) }, unsure,
            receipt = { receipt(written.id) }, undo = { mine != null && delete(ctx, mine) == 1 })
        }
      }
    }
  }

  /** Una data gia' staccata dalla sua serie [seriesId]. [new] e' `null` se la data si annulla. */
  suspend fun detached(ctx: PampaiToolContext, row: EventRow, seriesId: Long, values: ContentValues, new: Pair<Long, Long>?, receipt: suspend () -> ToolOutput): ToolOutput {
    val end = row.start + (row.length ?: return ToolOutput.error(SERIES_UNSEEN))
    // La ricevuta incerta porta questa riga, non la serie: riaprendola si ricontrolla lei.
    val unsure = { message: String -> CalendarReceipts.uncertain(message, row.id) }
    val before = lookAt(ctx, seriesId, Shown(row.id, row.start, end)) ?: return ToolOutput.error(SERIES_UNSEEN)
    val words = current(ctx, row.id, values.keySet()) ?: return ToolOutput.error(SERIES_UNSEEN)
    // Android rifa' la data guardando solo i campi scritti, e di un evento singolo guarda la fine, non la durata.
    val back = words.apply {
      put(Events.DTSTART, row.start); put(Events.DTEND, end); putNull(Events.DURATION); put(Events.ALL_DAY, if (row.allDay) 1 else 0)
      row.timeZone?.let { put(Events.EVENT_TIMEZONE, it) }
    }
    return withContext(NonCancellable) {
      when (update(ctx, row.state, values)) {
        null -> if (unchanged(ctx, before)) ToolOutput.error(CalendarSeries.REJECTED) else unsure(CHECK)
        0 -> ToolOutput.error(CalendarSeries.CHANGED)
        else -> settle(ctx, before, Shown(row.id, row.start, end), new?.let { Shown(row.id, it.first, it.second) }, unsure,
          receipt = receipt, undo = { update(ctx, row.state.after(values), back) == 1 })
      }
    }
  }

  /** Per un calendario che sta solo sul telefono: la data esce dalla regola della serie, senza un'eccezione. */
  suspend fun removeLocal(ctx: PampaiToolContext, target: CalendarTarget.Occurrence, scope: String): ToolOutput {
    val row = target.row
    val unsure = { message: String -> CalendarReceipts.uncertain(message, row.id, CalendarReceipts.occurrence(row.id, target.begin)) }
    val before = lookAt(ctx, row.id, Shown(row.id, target.begin, target.end)) ?: return ToolOutput.error(SERIES_UNSEEN)
    val values = withoutDate(row, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED)
    return withContext(NonCancellable) {
      when (update(ctx, row.state, values)) {
        null -> if (unchanged(ctx, before)) ToolOutput.error(CalendarSeries.REJECTED) else unsure(CHECK)
        0 -> ToolOutput.error(CalendarSeries.CHANGED)
        else -> settle(ctx, before, Shown(row.id, target.begin, target.end), null, unsure,
          receipt = { CalendarReceipts.verifyOccurrence(ctx.app, row.id, target.begin, scope) },
          undo = { update(ctx, row.state.after(values), asBefore(row)) == 1 })
      }
    }
  }

  /** Come [removeLocal], piu' un evento nuovo al posto della data tolta: insieme, o niente. */
  suspend fun changeLocal(ctx: PampaiToolContext, target: CalendarTarget.Occurrence, copy: EventCopy, changes: ContentValues, scope: String): ToolOutput {
    val row = target.row
    val unsure = { message: String -> CalendarReceipts.uncertain(message, row.id, CalendarReceipts.occurrence(row.id, target.begin)) }
    val before = lookAt(ctx, row.id, Shown(row.id, target.begin, target.end)) ?: return ToolOutput.error(SERIES_UNSEEN)
    val values = withoutDate(row, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED)
    val event = ContentValues(copy.event).apply { putAll(changes) }
    val mine = arrayOf(row.id.toString())
    val operations = arrayListOf(
      ContentProviderOperation.newUpdate(Events.CONTENT_URI).withSelection(row.state.selection, row.state.args).withValues(values).withExpectedCount(1).build(),
      // Un avviso o un invitato aggiunto un attimo prima non finirebbe nella copia.
      ContentProviderOperation.newAssertQuery(Reminders.CONTENT_URI).withSelection("event_id = ?", mine).withExpectedCount(copy.reminders.size).build(),
      ContentProviderOperation.newAssertQuery(Attendees.CONTENT_URI).withSelection("event_id = ?", mine).withExpectedCount(copy.attendees.size).build(),
    )
    val at = operations.size
    operations += ContentProviderOperation.newInsert(Events.CONTENT_URI).withValues(event).build()
    copy.reminders.forEach { operations += ContentProviderOperation.newInsert(Reminders.CONTENT_URI).withValues(it).withValueBackReference(Reminders.EVENT_ID, at).build() }
    copy.attendees.forEach { operations += ContentProviderOperation.newInsert(Attendees.CONTENT_URI).withValues(it).withValueBackReference(Attendees.EVENT_ID, at).build() }
    return withContext(NonCancellable) {
      val written = batch(ctx, operations)
      val id = written.getOrNull()?.getOrNull(at)?.uri?.let { runCatching { ContentUris.parseId(it) }.getOrNull() }
      if (id == null) {
        // Il gruppo e' tutto o niente. Se Android dice che una condizione non torna, non ha scritto niente anche se le date sono
        // cambiate: e' stato qualcun altro. In ogni altro caso si dice «niente» solo se le date sono davvero quelle di prima.
        val nothing = written.exceptionOrNull() is OperationApplicationException
        return@withContext when {
          !nothing && !unchanged(ctx, before) -> unsure(CHECK)
          RowState.of(ctx, row.id) != row.state -> ToolOutput.error(CalendarSeries.CHANGED)
          else -> ToolOutput.error(CalendarSeries.REJECTED)
        }
      }
      val created = RowState.of(ctx, id)?.takeIf { it.carries(changes, row.state) }
      val series = row.state.after(values)
      val undo: suspend () -> Boolean = {
        created != null && batch(ctx, arrayListOf(
          ContentProviderOperation.newUpdate(Events.CONTENT_URI).withSelection(series.selection, series.args).withValues(asBefore(row)).withExpectedCount(1).build(),
          ContentProviderOperation.newDelete(Events.CONTENT_URI).withSelection(created.selection, created.args).withExpectedCount(1).build(),
        )).isSuccess
      }
      if (EventCopy.of(ctx, id)?.sameExtras(copy) != true) return@withContext if (undo() && unchanged(ctx, before)) ToolOutput.error(UNDONE) else unsure(CHECK)
      settle(ctx, before, Shown(row.id, target.begin, target.end), Shown(id, changes.getAsLong(Events.DTSTART), changes.getAsLong(Events.DTEND)), unsure,
        receipt = { CalendarReceipts.verify(ctx.app, id, changes, scope = scope) }, undo = undo)
    }
  }

  private suspend fun batch(ctx: PampaiToolContext, operations: ArrayList<ContentProviderOperation>): Result<Array<ContentProviderResult>> = withContext(Dispatchers.IO) {
    runCatching { ctx.app.contentResolver.applyBatch(CalendarContract.AUTHORITY, operations) }
  }

  /** La serie senza la data che comincia a [begin], con la regola intera. */
  private fun withoutDate(row: EventRow, begin: Long): ContentValues? =
    CalendarSeries.wholeRule(row, ContentValues().apply { put(Events.EXDATE, CalendarSeries.withExdate(row.exdate, begin)) })

  /** La regola com'era. Quello che non c'era va scritto vuoto, se no resterebbe quello nuovo. */
  private fun asBefore(row: EventRow): ContentValues = (CalendarSeries.wholeRule(row, ContentValues()) ?: ContentValues()).apply {
    for (key in listOf(Events.RRULE, Events.RDATE, Events.EXDATE, Events.EXRULE)) if (key !in keySet()) putNull(key)
  }

  /**
   * Le date della serie attorno a quella vera piu' vicina ad adesso. Si cerca vicino ad adesso, all'inizio e alla fine: cosi' al centro
   * c'e' sempre una data, anche per una serie corta, tutta passata, tutta futura o sul bordo della finestra.
   */
  suspend fun lookSeries(ctx: PampaiToolContext, row: EventRow): SeriesSnapshot? {
    val now = ctx.now()
    val extent = CalendarSeries.extent(ctx, row.id) ?: return null
    for (place in listOf(around(now, NEAR), around(now, FAR), around(row.start, EDGE), around(row.start, FAR), around(extent.last ?: now, EDGE))) {
      val found = runCatching { CalendarAccess.instances(ctx, place.first, place.last, null) }.getOrNull() ?: return null
      val center = found.filter { it.eventId == row.id }.minByOrNull { kotlin.math.abs(it.begin - now) } ?: continue
      return look(ctx, row.id, center.begin)
    }
    return null
  }

  /** Cambia tutte le date e controlla che ci siano ancora tutte, con l'ora e la durata chieste. Se no, rimette com'era. */
  suspend fun changeSeries(ctx: PampaiToolContext, row: EventRow, changes: ContentValues, shift: SeriesShift, receipt: suspend () -> ToolOutput): ToolOutput {
    val rule = setOf(Events.DTSTART, Events.DURATION, Events.RRULE)
    val timing = changes.keySet().any { it in rule }
    val before = lookSeries(ctx, row) ?: return ToolOutput.error(SERIES_UNSEEN)
    // Ai bordi di una finestra una data spostata puo' entrare o uscire: si confrontano i giorni di mezzo.
    val zone = ZoneOffset.UTC
    val inside = before.ranges.map { CalendarSeries.date(it.first, zone).plusDays(2)..CalendarSeries.date(it.last, zone).minusDays(2) }
    fun Collection<Shown>.compared() = filter { date -> inside.any { shift.day(date) in it } }
    val expected = before.shown.compared().map { if (it.id == row.id) shift.of(it) else it }.toSet()
    // Senza nemmeno una data da confrontare non si potrebbe dire «fatto»: allora non si tocca.
    if (expected.none { it.id == row.id }) return ToolOutput.error(SERIES_UNSEEN)
    val words = current(ctx, row.id, changes.keySet() - rule) ?: return ToolOutput.error(SERIES_UNSEEN)
    val values = if (timing) CalendarSeries.wholeRule(row, changes) ?: return ToolOutput.error(SERIES_UNSEEN) else changes
    return withContext(NonCancellable) {
      val rows = update(ctx, row.state, values)
      if (rows == 0) return@withContext ToolOutput.error(CalendarSeries.CHANGED)
      val after = shown(ctx, row.id, before.ranges)
      when {
        after == null -> CalendarReceipts.uncertain(UNREADABLE, row.id)
        rows == 1 && after.compared().toSet() == expected -> receipt()
        rows == null && after == before.shown -> ToolOutput.error("il calendario non ha accettato la modifica: non ho toccato niente")
        else -> {
          val back = (if (timing) asBefore(row) else ContentValues()).apply { putAll(words) }
          val restored = update(ctx, row.state.after(values), back) == 1 && unchanged(ctx, before)
          if (restored) ToolOutput.error(SERIES_UNDONE) else CalendarReceipts.uncertain(CHECK_SERIES, row.id)
        }
      }
    }
  }

  /** Dopo aver tolto tutta la serie: quante date di [before] si vedono ancora. `null` se il calendario non risponde. */
  suspend fun left(ctx: PampaiToolContext, before: SeriesSnapshot): Int? = shown(ctx, before.seriesId, before.ranges)?.size
}

/** Tutto quello che la persona perderebbe se una data diventasse un evento a se' senza portarselo dietro. */
internal class EventCopy private constructor(val event: ContentValues, val reminders: List<ContentValues>, val attendees: List<ContentValues>, private val hasMore: Boolean) {
  /** Android non lascia copiare le proprieta' aggiunte da altre app: allora la copia non sarebbe fedele. */
  val faithful: Boolean get() = !hasMore

  fun sameExtras(other: EventCopy): Boolean =
    reminders.map { it.toString() }.sorted() == other.reminders.map { it.toString() }.sorted() && attendees.map { it.toString() }.sorted() == other.attendees.map { it.toString() }.sorted()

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
