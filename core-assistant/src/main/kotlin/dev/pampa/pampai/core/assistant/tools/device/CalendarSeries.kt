package dev.pampa.pampai.core.assistant.tools.device

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.OperationApplicationException
import android.database.sqlite.SQLiteException
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import dev.antigravity.fluidengine.ai.tools.Args.bool
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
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
  val duration: String? = null,
  /** L'identita' sul server: senza, Android non sa legare una data cambiata alla sua serie. */
  val syncId: String? = null,
  val originalSyncId: String? = null,
  val accountType: String? = null,
  /** La riga intera com'era nella stessa lettura: chi scrive la mette come condizione. */
  val state: RowState,
) {
  val repeats: Boolean get() = rrule != null || rdate != null

  /** Quanto dura, da DTEND o da DURATION (Android ammette l'uno o l'altra); `null` se non si capisce. */
  val length: Long? get() = end?.let { it - start } ?: duration?.let { CalendarSeries.durationMillis(it) }
}

/**
 * Una riga del calendario in un momento preciso. Fra la lettura e la scrittura puo' arrivare una sincronizzazione, o la persona
 * puo' cambiarla in un'altra app: [selection] vale solo se la riga e' **ancora** questa, e la controlla Android nella stessa
 * transazione della scrittura.
 */
internal data class RowState(val id: Long, private val values: Map<String, String?>) {
  val selection: String = (listOf("${Events._ID} = ?", "${Events.DELETED} = 0") + values.map { (key, value) -> if (value == null) "$key IS NULL" else "$key = ?" }).joinToString(" AND ")
  val args: Array<String> get() = (listOf(id.toString()) + values.values.filterNotNull()).toTypedArray()
  val synced: Boolean get() = !values[Events._SYNC_ID].isNullOrBlank()

  /** La riga dopo aver scritto [written]: se non e' piu' cosi', l'ha toccata qualcun altro. */
  fun after(written: ContentValues): RowState = RowState(id, values.mapValues { (key, value) -> if (key in written.keySet()) written.getAsString(key) else value })

  /**
   * Vero se la riga porta quello che c'e' in [written] (la durata no: in una data sola Android la cambia in una fine) e per il resto
   * le parole di [origin], la serie da cui nasce. Se no l'ha gia' toccata qualcun altro.
   */
  fun carries(written: ContentValues, origin: RowState): Boolean =
    written.keySet().all { it !in values || it == Events.DURATION || values[it] == written.getAsString(it) } &&
      listOf(Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION).all { it in written.keySet() || values[it] == origin.values[it] }

  companion object {
    val COLUMNS = arrayOf(
      Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION, Events.DTSTART, Events.DTEND, Events.DURATION, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.STATUS,
      Events.RRULE, Events.RDATE, Events.EXDATE, Events.EXRULE, Events._SYNC_ID, Events.ORIGINAL_ID, Events.ORIGINAL_SYNC_ID, Events.ORIGINAL_INSTANCE_TIME,
    )

    /** `null` se la riga non c'e' piu', anche se Android la tiene ancora segnata come cancellata. */
    suspend fun of(ctx: PampaiToolContext, id: Long): RowState? = withContext(Dispatchers.IO) {
      runCatching {
        ctx.app.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), COLUMNS + Events.DELETED, null, null, null)
          ?.use { c -> if (c.moveToFirst() && c.getString(COLUMNS.size) != "1") RowState(id, COLUMNS.withIndex().associate { (i, key) -> key to c.getString(i) }) else null }
      }.getOrNull()
    }
  }
}

/** Da quando a quando va una serie: [last] e' la fine dell'ultima data, `null` se non finisce mai. */
internal data class SeriesExtent(val exists: Boolean, val first: Long, val last: Long?)

/** Come si scrive su una data sola. */
internal enum class OneDateWay {
  /** Un'eccezione di Android (`CONTENT_EXCEPTION_URI`): solo per una serie che sta gia' sul server. */
  EXCEPTION,

  /** La data si toglie dalla regola della serie (`EXDATE`): per i calendari che stanno solo sul telefono. */
  EXDATE,
}

/** Che cosa tocca davvero una modifica o un'eliminazione. */
internal sealed interface CalendarTarget {
  /** Non si tocca niente: [why] dice al modello che cosa chiedere. */
  data class Refused(override val why: String, override val noRetry: Boolean = false) : CalendarTarget, Refusal

  /** Un evento che non si ripete, o una data gia' staccata dalla sua serie. */
  data class Single(val row: EventRow) : CalendarTarget

  /** Una sola data ([begin]-[end]) di un evento che si ripete. */
  data class Occurrence(val row: EventRow, val begin: Long, val end: Long, val way: OneDateWay) : CalendarTarget

  /** Tutte le date: solo se la persona l'ha chiesto in modo esplicito. */
  data class Series(val row: EventRow) : CalendarTarget
}

/** Che cosa si tocca, in una parola: se dopo la conferma e' un'altra cosa, la conferma non vale piu'. */
internal val CalendarTarget.key: String get() = when (this) {
  is CalendarTarget.Refused -> "niente"
  is CalendarTarget.Single -> "evento ${row.id} ${row.start} ${row.allDay}"
  is CalendarTarget.Occurrence -> "data ${row.id} $begin ${row.allDay} $way"
  is CalendarTarget.Series -> "serie ${row.id}"
}

/** L'esito della richiesta di cambiare una data sola. */
internal sealed interface ExceptionWrite {
  data class Created(val id: Long) : ExceptionWrite
  data object Rejected : ExceptionWrite

  /** La serie e' cambiata un attimo prima: non e' stato scritto niente. */
  data object Changed : ExceptionWrite
  data object Unknown : ExceptionWrite
}

internal object CalendarSeries {
  const val REJECTED = "il calendario non ha accettato di cambiare solo quella data: non ho toccato niente, nemmeno le altre date"

  suspend fun row(ctx: PampaiToolContext, id: Long): EventRow? = withContext(Dispatchers.IO) {
    val columns = RowState.COLUMNS + arrayOf(Events.DELETED, Events.ACCOUNT_TYPE)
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
          duration = text(Events.DURATION), syncId = text(Events._SYNC_ID), originalSyncId = text(Events.ORIGINAL_SYNC_ID), accountType = text(Events.ACCOUNT_TYPE),
          state = RowState(id, RowState.COLUMNS.associateWith { c.getString(columns.indexOf(it)) }),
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
    val day = rawDay?.let { Dates.moment(it, ctx.today)?.takeIf { m -> m.date != null } ?: return CalendarTarget.Refused(Dates.unclearDay(ctx.today)) }
    if (whole && day != null) return CalendarTarget.Refused("o una data sola (`data`) o tutta la serie, non tutte e due: chiedi all'utente quale")
    if (!row.repeats) {
      if (whole && row.originalId != null) return CalendarTarget.Refused("#$id e' una data cambiata a parte: per tutta la serie usa l'id #${row.originalId}")
      if (day != null) {
        val zone = zoneOf(row.allDay, ctx)
        val first = date(row.start, zone)
        val last = date((row.start + (row.length ?: 0L) - 1).coerceAtLeast(row.start), zone)
        if (day.date!! !in first..last) return CalendarTarget.Refused("l'evento #$id e' di ${Dates.label(first)}, non di ${Dates.label(day.date)}: chiedi all'utente quale")
      }
      // Anche ritoccare una data gia' staccata rifa' le date della serie: senza l'identita' sul server Android le perde.
      if (row.originalId != null && row.originalSyncId == null) return CalendarTarget.Refused(DETACHED_LOCAL, noRetry = true)
      return CalendarTarget.Single(row)
    }
    if (whole) return CalendarTarget.Series(row)
    if (day == null) return CalendarTarget.Refused("\"${row.title}\" si ripete: non ho toccato niente. Chiedi all'utente quale data e passala in `data`; tutta_la_serie solo se vuole tutte le date")
    val onDay = runCatching { occurrences(ctx, row, day.date!!) }.getOrElse {
      if (it is CancellationException) throw it
      return CalendarTarget.Refused("calendario non disponibile: non ho toccato niente", noRetry = true)
    }
    val found = onDay.filter { day.time == null || Instant.ofEpochMilli(it.begin).atZone(ctx.zone).toLocalTime() == day.time }
    return when (found.size) {
      1 -> when {
        row.syncId != null -> CalendarTarget.Occurrence(row, found.single().begin, found.single().end, OneDateWay.EXCEPTION)
        row.accountType != CalendarContract.ACCOUNT_TYPE_LOCAL -> CalendarTarget.Refused(NOT_SYNCED, noRetry = true)
        exceptionIds(ctx, row.id)?.isEmpty() != true -> CalendarTarget.Refused(DETACHED_LOCAL, noRetry = true)
        else -> CalendarTarget.Occurrence(row, found.single().begin, found.single().end, OneDateWay.EXDATE)
      }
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
    return exceptionIds(ctx, row.id)?.isEmpty() != true
  }

  /** Le righe delle date cambiate o tolte a parte; `null` se il calendario non risponde. */
  suspend fun exceptionIds(ctx: PampaiToolContext, seriesId: Long): Set<Long>? = withContext(Dispatchers.IO) {
    runCatching {
      ctx.app.contentResolver.query(Events.CONTENT_URI, arrayOf(Events._ID), "${Events.ORIGINAL_ID} = ? AND ${Events.DELETED} = 0", arrayOf(seriesId.toString()), null)
        ?.use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
    }.getOrNull()
  }

  /** Da quando a quando va la serie; `null` se il calendario non risponde. */
  suspend fun extent(ctx: PampaiToolContext, id: Long): SeriesExtent? = withContext(Dispatchers.IO) {
    runCatching {
      ctx.app.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), arrayOf(Events.DTSTART, Events.LAST_DATE, Events.DELETED), null, null, null)?.use { c ->
        if (!c.moveToFirst() || c.isNull(0) || c.getString(2) == "1") SeriesExtent(false, 0L, null) else SeriesExtent(true, c.getLong(0), if (c.isNull(1)) null else c.getLong(1))
      }
    }.getOrNull()
  }

  /** Chiede ad Android di cambiare una data sola, se la serie e' ancora [state]. Un rifiuto non ripiega mai sulla serie. */
  suspend fun writeException(ctx: PampaiToolContext, state: RowState, values: ContentValues): ExceptionWrite = withContext(Dispatchers.IO) {
    val operations = arrayListOf(
      ContentProviderOperation.newAssertQuery(Events.CONTENT_URI).withSelection(state.selection, state.args).withExpectedCount(1).build(),
      ContentProviderOperation.newInsert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, state.id)).withValues(values).build(),
    )
    try {
      val id = ctx.app.contentResolver.applyBatch(CalendarContract.AUTHORITY, operations).getOrNull(1)?.uri?.let { ContentUris.parseId(it) }
      if (id == null || id <= 0L) ExceptionWrite.Rejected else ExceptionWrite.Created(id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: OperationApplicationException) {
      if (RowState.of(ctx, state.id) == state) ExceptionWrite.Rejected else ExceptionWrite.Changed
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

  /**
   * La fine della serie (`UNTIL`) si sposta quanto l'inizio, se no l'ultima data puo' sparire. Lo spostamento e' quello
   * dell'orologio nel fuso della serie [home]: in millisecondi sbaglierebbe se la prima data cade nel cambio dell'ora.
   */
  fun shiftUntil(rrule: String, from: LocalTime, to: LocalTime, home: ZoneId): String = Regex("UNTIL=(\\d{8}T\\d{6})(Z?)").replace(rrule) { m ->
    val written = LocalDateTime.parse(m.groupValues[1], COMPACT)
    val moved = Duration.between(from, to)
    val until = if (m.groupValues[2].isEmpty()) written.plus(moved)
    else written.atZone(ZoneOffset.UTC).withZoneSameInstant(home).toLocalDateTime().plus(moved).atZone(home).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime()
    "UNTIL=${until.format(COMPACT)}${m.groupValues[2]}"
  }

  /** Vero se nei due fusi l'orologio segna sempre la stessa ora, per i prossimi anni e da quando comincia la serie. */
  fun sameClock(a: ZoneId, b: ZoneId, from: Long, now: Long): Boolean {
    if (a == b) return true
    val end = maxOf(from, now) + 3 * 366 * DAY
    return generateSequence(minOf(from, now)) { it + DAY }.takeWhile { it <= end }.all { a.rules.getOffset(Instant.ofEpochMilli(it)) == b.rules.getOffset(Instant.ofEpochMilli(it)) }
  }

  /**
   * Quello che si scrive sulla riga di una serie quando si toccano orario, durata o date tolte: **sempre la regola intera**, coi
   * valori riletti da [row] e sopra [changes]. Android rifa' le date guardando solo i campi scritti: con il solo `DTSTART` la
   * serie diventa una data sola lunga zero, con la sola `DURATION` o il solo `EXDATE` non cambia niente (provato su Android 17).
   */
  fun wholeRule(row: EventRow, changes: ContentValues): ContentValues? {
    val length = row.duration ?: row.length?.let { "P${it / 1_000L}S" } ?: return null
    return ContentValues().apply {
      put(Events.DTSTART, row.start)
      put(Events.DURATION, length)
      if (row.end != null) putNull(Events.DTEND)
      put(Events.ALL_DAY, if (row.allDay) 1 else 0)
      row.timeZone?.let { put(Events.EVENT_TIMEZONE, it) }
      mapOf(Events.RRULE to row.rrule, Events.RDATE to row.rdate, Events.EXDATE to row.exdate, Events.EXRULE to row.exrule).forEach { (key, value) -> value?.let { put(key, it) } }
      putAll(changes)
    }
  }

  /**
   * Le date tolte dalla serie (`EXDATE`) piu' quella che comincia a [begin]; quelle che c'erano restano come sono. **Il solo
   * posto** che conosce la forma: l'istante UTC con la `Z` (anche per i giorni interi, che cominciano a mezzanotte UTC), date
   * separate da virgola. La `Z` vince su un fuso scritto davanti («Europe/Rome;...»).
   */
  fun withExdate(old: String?, begin: Long): String {
    val token = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).format(COMPACT) + "Z"
    // Un a capo o una virgola in fondo lascerebbero una riga che comincia con la virgola, e Android non leggerebbe piu' niente.
    val kept = old.orEmpty().lines().map { it.trim().trim(',') }.filter { it.isNotEmpty() }.joinToString("\n")
    return if (kept.isEmpty()) token else "$kept,$token"
  }

  /** `P3600S`, `PT1H`, `P1DT2H`, `P2W`: le durate di Android, in millisecondi. */
  fun durationMillis(raw: String): Long? {
    val m = Regex("P(?:(\\d+)W)?(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matchEntire(raw.trim().removePrefix("+")) ?: return null
    val parts = m.groupValues.drop(1).map { it.toLongOrNull() }
    if (parts.all { it == null }) return null
    return parts.zip(listOf(7 * DAY, DAY, 3_600_000L, 60_000L, 1_000L)).sumOf { (n, unit) -> (n ?: 0L) * unit }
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

  const val DAY = 86_400_000L
  const val CHANGED = "l'evento e' cambiato proprio adesso (una sincronizzazione o un'altra app): non ho toccato niente. Rileggilo con eventi_calendario e richiedi"
  const val NOT_SYNCED = "questo evento non e' ancora sincronizzato e adesso non si puo' cambiare una data sola: non ho toccato niente, riprova fra poco; se resta cosi', si fa dall'app Calendario"
  const val DETACHED_LOCAL = "questa serie sta solo sul telefono e ha gia' date cambiate a parte: da qui si rovinerebbero le altre. Non ho toccato niente: si cambia dall'app Calendario"
  private val COMPACT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
}
