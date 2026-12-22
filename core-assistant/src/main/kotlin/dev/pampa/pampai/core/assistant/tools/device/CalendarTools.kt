package dev.pampa.pampai.core.assistant.tools.device

import dev.pampa.pampai.core.assistant.receipts.CalendarReceipts
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import dev.antigravity.fluidengine.ai.tools.*
import kotlinx.serialization.json.*
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Args.bool
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolText
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Text
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/** Un'occorrenza del calendario, in parole. */
internal data class CalendarEvent(val eventId: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val location: String?, val calendar: String?, val repeats: Boolean = false)

internal object CalendarAccess {
  suspend fun instances(ctx: PampaiToolContext, from: Long, to: Long, query: String?): List<CalendarEvent> =
    instances(ctx.app, from, to, query)

  suspend fun instances(context: Context, from: Long, to: Long, query: String?): List<CalendarEvent> = withContext(Dispatchers.IO) {
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().let { b ->
      ContentUris.appendId(b, from)
      ContentUris.appendId(b, to)
      b.build()
    }
    val projection = arrayOf(
      CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
      CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
      CalendarContract.Instances.RRULE, CalendarContract.Instances.RDATE, CalendarContract.Instances.STATUS,
    )
    val out = mutableListOf<CalendarEvent>()
    (context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC") ?: error("calendario non disponibile")).use { c ->
      while (c.moveToNext()) {
        // Su un calendario del telefono una data annullata resta fra le date, segnata cosi': per la persona non c'e'.
        if (c.getString(9) == CalendarContract.Instances.STATUS_CANCELED.toString()) continue
        val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(senza titolo)"
        if (query != null && !Text.matches(query, title)) continue
        out += CalendarEvent(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getString(5)?.takeIf { it.isNotBlank() }, c.getString(6),
          repeats = !c.getString(7).isNullOrBlank() || !c.getString(8).isNullOrBlank())
      }
    }
    out
  }

  /** Il calendario in cui scrivere: quello primario, altrimenti il primo in cui si puo'. */
  suspend fun writableCalendarId(ctx: PampaiToolContext): Long? = withContext(Dispatchers.IO) {
    val projection = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.VISIBLE)
    var best: Long? = null
    ctx.app.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
      while (c.moveToNext()) {
        val id = c.getLong(0)
        val primary = c.getInt(1) == 1
        val level = c.getInt(2)
        val visible = c.getInt(3) == 1
        if (level < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue
        if (primary && visible) return@withContext id
        if (best == null && visible) best = id
      }
    }
    best
  }

  fun label(ctx: PampaiToolContext, e: CalendarEvent): String {
    val time = if (e.allDay) {
      // Android tiene i giorni interi in UTC, con la fine il giorno dopo: letti nel fuso del telefono sarebbero un altro giorno.
      val first = CalendarSeries.date(e.begin, ZoneOffset.UTC)
      val last = CalendarSeries.date((e.end - 1L).coerceAtLeast(e.begin), ZoneOffset.UTC)
      (if (last > first) "${Dates.label(first)} → ${Dates.label(last)}" else Dates.label(first)) + " tutto il giorno"
    } else {
      val begin = ZonedDateTime.ofInstant(Instant.ofEpochMilli(e.begin), ctx.zone)
      val end = ZonedDateTime.ofInstant(Instant.ofEpochMilli(e.end), ctx.zone)
      Dates.label(begin) + "–" + (if (end.toLocalDate() > begin.toLocalDate()) Dates.label(end) else "%02d:%02d".format(end.hour, end.minute))
    }
    return "#${e.eventId} $time · ${e.title}" + (if (e.repeats) " · si ripete" else "") + (e.location?.let { " · $it" } ?: "") + (e.calendar?.let { " · $it" } ?: "")
  }
}

class EventiCalendarioTool : AiTool<PampaiToolContext> {
  override val name = "eventi_calendario"
  override val group: AiToolGroup = PampaiGroup.CALENDARIO
  override val description = "Gli eventi del calendario del telefono in un periodo (default: da oggi a 7 giorni), con id, orario, luogo. Per \"cosa ho domani?\", \"quando ho il dentista?\", \"sono libero venerdi' pomeriggio?\"."
  override val parameters = Schema.obj(
    mapOf(
      "da" to Schema.str("dal giorno (\"oggi\", \"domani\", \"lunedi'\", \"2026-09-12\")"),
      "a" to Schema.str("al giorno incluso"),
      "cerca" to Schema.str("parole nel titolo (facoltativo)"),
    ),
  )

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    Device.permission(ctx, "leggere il calendario", Manifest.permission.READ_CALENDAR)?.let { return it }
    listOf("da", "a").forEach { key -> args.str(key)?.let { if (Dates.parse(it, ctx.today) == null) return ToolOutput.error("giorno non capito in `$key`: \"$it\"; usa 2026-09-12") } }
    val range = Dates.range(args.str("da"), args.str("a"), ctx.today, defaultDays = 7)
    val from = range.start.atStartOfDay(ctx.zone).toInstant().toEpochMilli()
    val to = range.endInclusive.plusDays(1).atStartOfDay(ctx.zone).toInstant().toEpochMilli()
    val query = args.str("cerca")
    val events = CalendarAccess.instances(ctx, from, to, query).filter { e ->
      // Un giorno intero sta in UTC: la finestra del telefono puo' prendere anche quello prima o quello dopo.
      !e.allDay || CalendarSeries.date(e.begin, ZoneOffset.UTC) <= range.endInclusive && CalendarSeries.date((e.end - 1L).coerceAtLeast(e.begin), ZoneOffset.UTC) >= range.start
    }
    val card = when {
      query == null && range.start == range.endInclusive -> buildCalendarDayCard(range.start, events, ctx.zone)
      events.size == 1 -> buildCalendarEventCard(events.single(), ctx.zone)
      else -> null
    }
    return ToolText.output {
      line("periodo", "${Dates.label(range.start)} → ${Dates.label(range.endInclusive)}")
      if (events.isEmpty()) line("eventi", "nessuno") else {
        line("eventi", events.size)
        events.take(40).forEach { line(CalendarAccess.label(ctx, it)) }
        if (events.size > 40) line("altri", events.size - 40)
      }
    }.copy(result = ToolResultDetails(ToolOutcome.COMPLETED,
      data = buildJsonObject { put("items", buildJsonArray { events.forEach { e -> add(buildJsonObject { put("id", e.eventId); put("title", e.title); put("begin", e.begin); put("end", e.end) }) } }) },
      entities = events.map { ToolEntityRef("android.calendar", "event", it.eventId.toString(), ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, it.eventId).toString()) },
      sources = listOf(ToolSourceRef("android.calendar")), coverage = ToolCoverage(true, from.toString(), to.toString()),
      freshness = ToolFreshness(observedAtMillis = ctx.now()), pagination = ToolPagination(hasMore = false, total = events.size.toLong()),
      card = card))
  }
}

class EventoCreaTool : AiTool<PampaiToolContext> {
  override val name = "evento_crea"
  override val group: AiToolGroup = PampaiGroup.CALENDARIO
  override val description = "Crea un evento nel calendario del telefono: titolo, inizio, durata o fine, luogo, promemoria. Chiede conferma."
  override val parameters = Schema.obj(
    mapOf(
      "titolo" to Schema.str("il titolo"),
      "inizio" to Schema.str("giorno e ora: \"domani alle 15\", \"venerdi' 9:30\", \"2026-09-12 08:30\"; solo il giorno = tutto il giorno"),
      "durata_minuti" to Schema.int("durata in minuti (default 60)", minimum = 5),
      "fine" to Schema.str("in alternativa alla durata: giorno e ora di fine; per piu' giorni interi, l'ultimo giorno compreso"),
      "luogo" to Schema.str("il luogo (facoltativo)"),
      "note" to Schema.str("descrizione (facoltativo)"),
      "promemoria_minuti" to Schema.int("un avviso N minuti prima (facoltativo)"),
    ),
    required = listOf("titolo", "inizio"),
  )
  override val isAction = true
  override val needsConfirmation = true

  private sealed interface Plan {
    data class Refused(val why: String) : Plan
    data class Ready(val start: Long, val end: Long, val allDay: Boolean) : Plan
  }

  private fun plan(args: JsonObject, ctx: PampaiToolContext): Plan {
    val from = Dates.moment(args.str("inizio"), ctx.today) ?: return Plan.Refused("non capisco l'inizio: usa \"domani alle 15\", \"venerdi' 9:30\"")
    val rawEnd = args.str("fine")
    val until = rawEnd?.let { Dates.momentAfter(it, ctx.today, from.date) ?: return Plan.Refused("non capisco la fine: usa \"2026-09-12\" o \"2026-09-12 18:30\"") }
    if (from.time == null) {
      val first = from.date ?: return Plan.Refused("manca il giorno d'inizio")
      if (until?.time != null) return Plan.Refused("la fine ha un'ora e l'inizio no: chiedi all'utente a che ora comincia")
      val last = until?.date ?: first
      if (last < first) return Plan.Refused("la fine (${Dates.label(last)}) viene prima dell'inizio (${Dates.label(first)})")
      // Per la persona l'ultimo giorno e' compreso; per Android la fine e' il giorno dopo, a mezzanotte UTC.
      return Plan.Ready(utcMidnight(first), utcMidnight(last.plusDays(1)), true)
    }
    val start = Dates.resolve(from, ctx.nowDateTime, rollForward = false).atZone(ctx.zone)
    val end = if (until != null) {
      val time = until.time ?: return Plan.Refused("la fine non ha un'ora: chiedi all'utente a che ora finisce")
      LocalDateTime.of(until.date ?: start.toLocalDate(), time).atZone(ctx.zone).toInstant().toEpochMilli()
    } else start.toInstant().toEpochMilli() + (args.int("durata_minuti") ?: 60) * 60_000L
    if (end <= start.toInstant().toEpochMilli()) return Plan.Refused("la fine deve venire dopo l'inizio")
    return Plan.Ready(start.toInstant().toEpochMilli(), end, false)
  }

  private fun spoken(plan: Plan.Ready, ctx: PampaiToolContext): String {
    if (plan.allDay) {
      val first = CalendarSeries.date(plan.start, ZoneOffset.UTC)
      val last = CalendarSeries.date(plan.end - 1, ZoneOffset.UTC)
      return if (first == last) "${Dates.spoken(first)} (tutto il giorno)" else "${Dates.from(first)} ${Dates.to(last)} (tutto il giorno)"
    }
    val first = CalendarSeries.date(plan.start, ctx.zone)
    val last = CalendarSeries.date(plan.end, ctx.zone)
    val from = CalendarSeries.hour(plan.start, ctx)
    val to = CalendarSeries.hour(plan.end, ctx)
    return if (first == last) "${Dates.spoken(first)}, $from–$to" else "${Dates.from(first)} alle $from ${Dates.to(last)} alle $to"
  }

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    val plan = plan(args, ctx) as? Plan.Ready ?: return null
    return ConfirmationText("Creare \"${args.str("titolo")}\" ${spoken(plan, ctx)}?", args.str("luogo"))
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    ctx.requireActions()?.let { return it }
    Device.permission(ctx, "scrivere nel calendario", Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR)?.let { return it }
    val title = args.str("titolo") ?: return ToolOutput.error("manca il titolo")
    val (start, end, allDay) = when (val plan = plan(args, ctx)) {
      is Plan.Refused -> return ToolOutput.error(plan.why)
      is Plan.Ready -> plan
    }
    val confirmation = describe(args, ctx)!!
    ctx.confirm(name, confirmation.title, confirmation.detail)?.let { return it }
    val calendarId = CalendarAccess.writableCalendarId(ctx) ?: return ToolOutput.error("nessun calendario in cui scrivere sul telefono")
    val values = ContentValues().apply {
      put(CalendarContract.Events.CALENDAR_ID, calendarId)
      put(CalendarContract.Events.TITLE, title)
      put(CalendarContract.Events.DTSTART, start)
      put(CalendarContract.Events.DTEND, end)
      put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
      put(CalendarContract.Events.EVENT_TIMEZONE, if (allDay) "UTC" else ctx.zone.id)
      args.str("luogo")?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
      args.str("note")?.let { put(CalendarContract.Events.DESCRIPTION, it) }
    }
    val uri = withContext(Dispatchers.IO) { runCatching { ctx.app.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) }.getOrNull() }
      ?: return CalendarReceipts.uncertain("Invio evento non verificato; non ripetere automaticamente")
    val id = ContentUris.parseId(uri)
    var reminderVerified = true
    args.int("promemoria_minuti")?.let { minutes ->
      val reminder = ContentValues().apply {
        put(CalendarContract.Reminders.EVENT_ID, id)
        put(CalendarContract.Reminders.MINUTES, minutes)
        put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
      }
      reminderVerified = withContext(Dispatchers.IO) {
        runCatching {
          ctx.app.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminder) ?: return@runCatching false
          ctx.app.contentResolver.query(CalendarContract.Reminders.CONTENT_URI,
            arrayOf(CalendarContract.Reminders._ID), "event_id = ? AND minutes = ? AND method = ?",
            arrayOf(id.toString(), minutes.toString(), CalendarContract.Reminders.METHOD_ALERT.toString()), null)?.use { it.moveToFirst() } == true
        }.getOrDefault(false)
      }
    }
    val verified = CalendarReceipts.verify(ctx.app, id, values)
    return if (reminderVerified) verified else verified.copy(text = verified.text + "; promemoria non verificato",
      result = verified.result?.copy(outcome = if (verified.result?.outcome == dev.antigravity.fluidengine.ai.tools.ToolOutcome.COMPLETED) dev.antigravity.fluidengine.ai.tools.ToolOutcome.PARTIAL else dev.antigravity.fluidengine.ai.tools.ToolOutcome.UNCERTAIN))
  }
}

private const val DAY_PARAM = "se l'evento si ripete: la data da toccare, com'e' adesso in eventi_calendario (2026-09-12)"
private const val SERIES_PARAM = "true solo se l'utente ha chiesto in modo esplicito tutte le date"

private fun utcMidnight(day: LocalDate): Long = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

class EventoModificaTool : AiTool<PampaiToolContext> {
  override val name = "evento_modifica"
  override val group: AiToolGroup = PampaiGroup.CALENDARIO
  override val description = "Modifica un evento del calendario (per id da eventi_calendario): nuovo titolo, inizio, durata, luogo. Se si ripete, cambia solo la data indicata. Chiede conferma."
  override val parameters = Schema.obj(
    mapOf(
      "id" to Schema.int("l'id dell'evento"),
      "data" to Schema.str(DAY_PARAM),
      "titolo" to Schema.str("nuovo titolo (facoltativo)"),
      "inizio" to Schema.str("nuovo inizio, giorno e ora (facoltativo)"),
      "durata_minuti" to Schema.int("nuova durata in minuti (facoltativo)"),
      "luogo" to Schema.str("nuovo luogo (facoltativo)"),
      "tutta_la_serie" to Schema.bool(SERIES_PARAM),
    ),
    required = listOf("id"),
  )
  override val isAction = true
  override val needsConfirmation = true

  /** [values] e' cio' che si scrive, [expected] cio' che si deve rileggere. */
  private sealed interface Plan {
    data class Refused(val why: String) : Plan
    data class Ready(val target: CalendarTarget, val values: ContentValues, val expected: ContentValues, val confirmation: ConfirmationText, val scope: String?, val copy: EventCopy? = null, val shift: SeriesShift? = null) : Plan
  }

  /** Il nuovo orario di un evento che comincia a [begin]. Il giorno o l'ora che la persona non dice restano quelli di adesso. */
  private data class Timing(val start: Long, val end: Long, val allDay: Boolean)

  private fun timing(args: JsonObject, ctx: PampaiToolContext, begin: Long, end: Long, allDay: Boolean): Pair<Timing?, String?> {
    val raw = args.str("inizio")
    val minutes = args.int("durata_minuti")
    if (raw == null && minutes == null) return null to null
    if (minutes != null && minutes <= 0) return null to "durata non valida"
    val moment = raw?.let { Dates.moment(it, ctx.today) ?: return null to "inizio non valido: usa \"2026-09-12 08:30\"" }
    val now = Instant.ofEpochMilli(begin).atZone(CalendarSeries.zoneOf(allDay, ctx)).toLocalDateTime()
    val day = moment?.date ?: now.toLocalDate()
    if (allDay && moment?.time == null) {
      if (minutes != null) return null to "e' un evento di tutto il giorno: per una durata in minuti serve anche l'ora d'inizio"
      return Timing(utcMidnight(day), utcMidnight(day) + (end - begin), true) to null
    }
    val start = LocalDateTime.of(day, moment?.time ?: now.toLocalTime()).atZone(ctx.zone).toInstant().toEpochMilli()
    val length = minutes?.let { it * 60_000L } ?: if (allDay) 3_600_000L else end - begin
    if (length < 0) return null to "durata non valida"
    return Timing(start, start + length, false) to null
  }

  private suspend fun plan(args: JsonObject, ctx: PampaiToolContext): Plan {
    val target = CalendarSeries.target(args, ctx)
    val values = ContentValues()
    args.str("titolo")?.let { values.put(CalendarContract.Events.TITLE, it) }
    args.str("luogo")?.let { values.put(CalendarContract.Events.EVENT_LOCATION, it) }
    val changes = listOfNotNull(args.str("titolo")?.let { "titolo → $it" }, args.str("luogo")?.let { "luogo → $it" }).toMutableList()
    if (target !is CalendarTarget.Refused && values.size() == 0 && args.str("inizio") == null && args.int("durata_minuti") == null) {
      return Plan.Refused("niente da modificare: dai titolo, inizio, durata o luogo")
    }
    fun describeTiming(new: Timing) {
      if (args.str("inizio") != null) changes += "inizio → ${CalendarSeries.spoken(new.start, new.allDay, ctx)}"
      args.int("durata_minuti")?.let { changes += "durata → $it min" }
    }
    return when (target) {
      is CalendarTarget.Refused -> Plan.Refused(target.why)
      is CalendarTarget.Single -> {
        val row = target.row
        val length = row.length ?: if (args.str("inizio") == null || args.int("durata_minuti") != null) 0L else return Plan.Refused("non so quanto dura questo evento: indica anche la durata")
        val (new, problem) = timing(args, ctx, row.start, row.start + length, row.allDay)
        problem?.let { return Plan.Refused(it) }
        new?.let {
          values.put(CalendarContract.Events.DTSTART, it.start)
          values.put(CalendarContract.Events.DTEND, it.end)
          // Android rifa' la data guardando solo i campi scritti: senza questi, un giorno intero finirebbe nel fuso del telefono.
          values.put(CalendarContract.Events.ALL_DAY, if (it.allDay) 1 else 0)
          (if (it.allDay == row.allDay) row.timeZone else ctx.zone.id)?.let { zone -> values.put(CalendarContract.Events.EVENT_TIMEZONE, zone) }
          describeTiming(it)
        }
        val expected = ContentValues(values)
        // Android rifiuta un evento con la fine e la durata insieme.
        if (new != null && row.duration != null) values.putNull(CalendarContract.Events.DURATION)
        Plan.Ready(target, values, expected, ConfirmationText("Modificare \"${row.title}\" di ${CalendarSeries.spoken(row.start, row.allDay, ctx)}?", changes.joinToString(", ")), null)
      }
      is CalendarTarget.Occurrence -> {
        val row = target.row
        val (new, problem) = timing(args, ctx, target.begin, target.end, row.allDay)
        problem?.let { return Plan.Refused(it) }
        val expected = ContentValues(values).apply {
          put(CalendarContract.Events.ORIGINAL_ID, row.id)
          put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, target.begin)
          put(CalendarContract.Events.DTSTART, new?.start ?: target.begin)
          put(CalendarContract.Events.DTEND, new?.end ?: target.end)
        }
        values.put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, target.begin)
        // Senza, Android segna la data come «provvisoria».
        values.put(CalendarContract.Events.STATUS, row.status ?: CalendarContract.Events.STATUS_CONFIRMED)
        new?.let {
          values.put(CalendarContract.Events.DTSTART, it.start)
          // Una data sola prende la durata: Android calcola la fine e rifiuta DTEND.
          values.put(CalendarContract.Events.DURATION, if (it.allDay) "P${(it.end - it.start) / 86_400_000L}D" else "P${(it.end - it.start) / 1_000L}S")
          if (it.allDay != row.allDay) {
            values.put(CalendarContract.Events.ALL_DAY, 0)
            values.put(CalendarContract.Events.EVENT_TIMEZONE, ctx.zone.id)
            expected.put(CalendarContract.Events.ALL_DAY, 0)
          }
          describeTiming(it)
        }
        val copy = if (target.way == OneDateWay.EXDATE) EventCopy.of(ctx, row.id)?.takeIf { it.faithful } ?: return Plan.Refused(EventCopy.NOT_FAITHFUL) else null
        Plan.Ready(target, values, expected,
          ConfirmationText("Modificare \"${row.title}\" solo di ${CalendarSeries.spoken(target.begin, row.allDay, ctx)}?", changes.joinToString(", ") + ". Si ripete: le altre date restano come sono."),
          CalendarSeries.onlyDate(target.begin, row.allDay, ctx), copy)
      }
      is CalendarTarget.Series -> {
        val row = target.row
        seriesTiming(args, ctx, row, values, changes)?.let { return Plan.Refused(it) }
        val expected = ContentValues(values).apply { remove(CalendarContract.Events.RRULE) }
        Plan.Ready(target, values, expected,
          ConfirmationText("Modificare TUTTE le date di \"${row.title}\"?", "Si ripete: cambiano tutte le date, passate e future. " + changes.joinToString(", ")),
          "tutta la serie, ogni data", shift = seriesShift(row, values, args.int("durata_minuti"), ctx))
      }
    }
  }

  private fun seriesShift(row: EventRow, values: ContentValues, minutes: Int?, ctx: PampaiToolContext): SeriesShift {
    val home = if (row.allDay) ZoneOffset.UTC else row.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ctx.zone
    val time = values.getAsLong(CalendarContract.Events.DTSTART)?.let { Instant.ofEpochMilli(it).atZone(home).toLocalTime() }
    return SeriesShift(home, time, minutes?.let { it * 60_000L })
  }

  /** L'orario di tutta la serie: si cambia l'ora, non il giorno. Torna il motivo se non si puo'. */
  private suspend fun seriesTiming(args: JsonObject, ctx: PampaiToolContext, row: EventRow, values: ContentValues, changes: MutableList<String>): String? {
    val raw = args.str("inizio")
    val minutes = args.int("durata_minuti")
    if (raw == null && minutes == null) return null
    if (row.allDay) return "di una serie di giorni interi posso cambiare solo titolo e luogo: per il resto serve l'app Calendario"
    // Rifare le date di una serie che sta solo sul telefono farebbe sparire quelle cambiate a parte.
    if (row.syncId == null && CalendarSeries.exceptionIds(ctx, row.id)?.isEmpty() != true) return CalendarSeries.DETACHED_LOCAL
    if (minutes != null) {
      if (minutes <= 0) return "durata non valida"
      values.put(CalendarContract.Events.DURATION, "P${minutes * 60L}S")
      changes += "durata → $minutes min"
    }
    if (raw == null) return null
    val moment = Dates.moment(raw, ctx.today) ?: return "inizio non valido: per tutta la serie usa solo l'ora, \"alle 18\""
    val onlyHour = "di tutta la serie posso cambiare l'ora, non il giorno: per spostare il giorno serve l'app Calendario"
    val time = moment.time ?: return onlyHour
    if (moment.date != null && runCatching { CalendarSeries.occurrences(ctx, row, moment.date) }.getOrDefault(emptyList()).isEmpty()) return onlyHour
    if (CalendarSeries.hasSpecialDates(ctx, row)) return "la serie ha date gia' tolte o cambiate a parte e spostandola si confonderebbero: cambia una data per volta, o usa l'app Calendario"
    val home = row.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ctx.zone
    // Con un altro fuso la stessa ora «di qui» non e' la stessa tutto l'anno: meglio dirlo che sbagliare un'ora.
    if (!CalendarSeries.sameClock(home, ctx.zone, row.start, ctx.now())) return "la serie segue l'ora di un altro fuso (${home.id}): per cambiarla tutta serve l'app Calendario. Una data sola si puo' spostare"
    val first = Instant.ofEpochMilli(row.start).atZone(home)
    val start = LocalDateTime.of(first.toLocalDate(), time).atZone(home).toInstant().toEpochMilli()
    // L'ora che quel giorno non esiste (cambio dell'ora), o una regola che fissa l'ora da se': la serie finirebbe a un'altra ora.
    if (Instant.ofEpochMilli(start).atZone(home).toLocalTime() != time || row.rrule.orEmpty().contains(Regex("BYHOUR|BYMINUTE"))) {
      return "a questa serie non posso cambiare l'ora con certezza: serve l'app Calendario"
    }
    values.put(CalendarContract.Events.DTSTART, start)
    row.rrule?.let { rule -> CalendarSeries.shiftUntil(rule, first.toLocalTime(), time, home).takeIf { it != rule }?.let { values.put(CalendarContract.Events.RRULE, it) } }
    changes += "ora → ${CalendarSeries.hour(time)}"
    return null
  }

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? = (plan(args, ctx) as? Plan.Ready)?.confirmation

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    ctx.requireActions()?.let { return it }
    Device.permission(ctx, "scrivere nel calendario", Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR)?.let { return it }
    val plan = when (val plan = plan(args, ctx)) {
      is Plan.Refused -> return ToolOutput.error(plan.why)
      is Plan.Ready -> plan
    }
    // Un nome a parte: «evento_modifica» fra le azioni fidate non deve saltare la domanda su tutte le date.
    val asked = if (plan.target is CalendarTarget.Series) SERIES_CONFIRMATION else name
    ctx.confirm(asked, plan.confirmation.title, plan.confirmation.detail)?.let { return it }
    return when (val target = plan.target) {
      is CalendarTarget.Refused -> ToolOutput.error(target.why)
      is CalendarTarget.Occurrence -> {
        val gone = Shown(target.row.id, target.begin, target.end)
        val start = plan.expected.getAsLong(CalendarContract.Events.DTSTART)
        val end = plan.expected.getAsLong(CalendarContract.Events.DTEND)
        if (target.way == OneDateWay.EXDATE) {
          val changes = ContentValues(plan.expected).apply {
            remove(CalendarContract.Events.ORIGINAL_ID); remove(CalendarContract.Events.ORIGINAL_INSTANCE_TIME)
            plan.values.getAsString(CalendarContract.Events.EVENT_TIMEZONE)?.let { put(CalendarContract.Events.EVENT_TIMEZONE, it) }
          }
          return CalendarOneDate.changeLocal(ctx, target, plan.copy!!, changes)
        }
        val before = CalendarOneDate.look(ctx, target.row.id, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED)
        when (val written = CalendarSeries.writeException(ctx, target.row.id, plan.values)) {
          is ExceptionWrite.Created -> CalendarOneDate.settle(ctx, before, gone, Shown(written.id, start, end),
            receipt = { CalendarReceipts.verify(ctx.app, written.id, plan.expected, scope = plan.scope) },
            undo = { CalendarOneDate.dropException(ctx, written.id) })
          ExceptionWrite.Rejected -> ToolOutput.error(CalendarSeries.REJECTED)
          ExceptionWrite.Unknown -> CalendarReceipts.uncertain("Invio modifica non verificato (${plan.scope})", target.row.id, CalendarReceipts.occurrence(target.row.id, target.begin))
        }
      }
      is CalendarTarget.Series -> CalendarOneDate.changeSeries(ctx, target.row, plan.values, plan.shift!!) { CalendarReceipts.verify(ctx.app, target.row.id, plan.expected, scope = plan.scope) }
      is CalendarTarget.Single -> {
        val row = target.row
        if (row.originalId == null) return write(ctx, row.id, plan)
        // Una data gia' staccata: Android rifa' anche le altre date della serie, quindi si ricontrollano.
        val before = CalendarOneDate.look(ctx, row.originalId, row.start) ?: return ToolOutput.error(CalendarSeries.REJECTED)
        val old = CalendarOneDate.current(ctx, row.id, plan.values.keySet() + CalendarOneDate.PLACE) ?: return ToolOutput.error(CalendarSeries.REJECTED)
        val end = row.start + (row.length ?: 0L)
        when (CalendarOneDate.update(ctx, row.id, plan.values)) {
          null -> CalendarReceipts.uncertain("Invio modifica non verificato", row.id)
          0 -> ToolOutput.error("nessun evento modificato")
          else -> CalendarOneDate.settle(ctx, before, Shown(row.id, row.start, end),
            Shown(row.id, plan.values.getAsLong(CalendarContract.Events.DTSTART) ?: row.start, plan.values.getAsLong(CalendarContract.Events.DTEND) ?: end),
            receipt = { CalendarReceipts.verify(ctx.app, row.id, plan.expected) },
            undo = { CalendarOneDate.update(ctx, row.id, old) == 1 })
        }
      }
    }
  }

  private suspend fun write(ctx: PampaiToolContext, id: Long, plan: Plan.Ready): ToolOutput = when (CalendarOneDate.update(ctx, id, plan.values)) {
    null -> CalendarReceipts.uncertain("Invio modifica non verificato", id)
    0 -> ToolOutput.error("nessun evento modificato")
    else -> CalendarReceipts.verify(ctx.app, id, plan.expected, scope = plan.scope)
  }

  internal companion object {
    const val SERIES_CONFIRMATION = "evento_modifica_serie"
  }
}

class EventoEliminaTool : AiTool<PampaiToolContext> {
  override val name = "evento_elimina"
  override val group: AiToolGroup = PampaiGroup.CALENDARIO
  override val description = "Elimina un evento del calendario per id (da eventi_calendario). Se si ripete, toglie solo la data indicata. Chiede sempre conferma."
  override val parameters = Schema.obj(
    mapOf("id" to Schema.int("l'id dell'evento"), "data" to Schema.str(DAY_PARAM), "tutta_la_serie" to Schema.bool(SERIES_PARAM)),
    required = listOf("id"),
  )
  override val isAction = true
  override val needsConfirmation = true

  private fun confirmation(target: CalendarTarget, ctx: PampaiToolContext): ConfirmationText? = when (target) {
    is CalendarTarget.Refused -> null
    is CalendarTarget.Single -> ConfirmationText("Eliminare \"${target.row.title}\" di ${CalendarSeries.spoken(target.row.start, target.row.allDay, ctx)}?", "Sparisce dal calendario del telefono.")
    is CalendarTarget.Occurrence -> ConfirmationText("Eliminare \"${target.row.title}\" solo di ${CalendarSeries.spoken(target.begin, target.row.allDay, ctx)}?", "Si ripete: le altre date restano.")
    is CalendarTarget.Series -> ConfirmationText("Eliminare TUTTE le date di \"${target.row.title}\"?", "Si ripete: spariscono tutte le date, passate e future, non una sola.")
  }

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? = confirmation(CalendarSeries.target(args, ctx), ctx)

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    ctx.requireActions()?.let { return it }
    Device.permission(ctx, "scrivere nel calendario", Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR)?.let { return it }
    val target = CalendarSeries.target(args, ctx)
    if (target is CalendarTarget.Refused) return ToolOutput.error(target.why)
    val confirmation = confirmation(target, ctx)!!
    ctx.confirm(name, confirmation.title, confirmation.detail)?.let { return it }
    val canceled = ContentValues().apply { put(CalendarContract.Events.STATUS, CalendarContract.Events.STATUS_CANCELED) }
    return when (target) {
      is CalendarTarget.Refused -> ToolOutput.error(target.why)
      is CalendarTarget.Occurrence -> {
        if (target.way == OneDateWay.EXDATE) return CalendarOneDate.removeLocal(ctx, target)
        val scope = CalendarSeries.onlyDate(target.begin, target.row.allDay, ctx)
        val before = CalendarOneDate.look(ctx, target.row.id, target.begin) ?: return ToolOutput.error(CalendarSeries.REJECTED)
        canceled.put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, target.begin)
        when (val written = CalendarSeries.writeException(ctx, target.row.id, canceled)) {
          is ExceptionWrite.Created -> CalendarOneDate.settle(ctx, before, Shown(target.row.id, target.begin, target.end), null,
            receipt = { CalendarReceipts.verify(ctx.app, written.id, deleted = true, scope = scope) },
            undo = { CalendarOneDate.dropException(ctx, written.id) })
          ExceptionWrite.Rejected -> ToolOutput.error(CalendarSeries.REJECTED)
          ExceptionWrite.Unknown -> CalendarReceipts.uncertain("Invio eliminazione non verificato ($scope)", target.row.id, CalendarReceipts.occurrence(target.row.id, target.begin))
        }
      }
      is CalendarTarget.Single -> {
        // Una data staccata dalla serie si annulla: cancellandone la riga tornerebbe la data originale.
        val row = target.row
        val series = row.originalId ?: return remove(ctx, row.id, null)
        val before = CalendarOneDate.look(ctx, series, row.start) ?: return ToolOutput.error(CalendarSeries.REJECTED)
        val old = CalendarOneDate.current(ctx, row.id, canceled.keySet() + CalendarOneDate.PLACE) ?: return ToolOutput.error(CalendarSeries.REJECTED)
        CalendarOneDate.update(ctx, row.id, canceled) ?: return CalendarReceipts.uncertain("Invio eliminazione non verificato", row.id)
        CalendarOneDate.settle(ctx, before, Shown(row.id, row.start, row.start + (row.length ?: 0L)), null,
          receipt = { CalendarReceipts.verify(ctx.app, row.id, deleted = true, scope = CalendarSeries.onlyDate(row.start, row.allDay, ctx)) },
          undo = { CalendarOneDate.update(ctx, row.id, old) == 1 })
      }
      is CalendarTarget.Series -> {
        val out = remove(ctx, target.row.id, "tutta la serie, ogni data")
        when (val left = CalendarOneDate.left(ctx, target.row)) {
          0 -> out
          null -> CalendarReceipts.uncertain(CalendarOneDate.UNREADABLE, target.row.id)
          else -> CalendarReceipts.uncertain("Ho tolto la serie, ma nel calendario si vedono ancora sue date ($left): se erano state cambiate a parte di solito spariscono alla prossima sincronizzazione. Controlla nell'app Calendario", target.row.id)
        }
      }
    }
  }

  private suspend fun remove(ctx: PampaiToolContext, id: Long, scope: String?): ToolOutput {
    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
    withContext(Dispatchers.IO) {
      runCatching { ctx.app.contentResolver.delete(uri, null, null) }.getOrNull()
    } ?: return CalendarReceipts.uncertain("Invio eliminazione non verificato", id)
    return CalendarReceipts.verify(ctx.app, id, deleted = true, scope = scope)
  }
}

fun calendarTools(): List<AiTool<PampaiToolContext>> = listOf(EventiCalendarioTool(), EventoCreaTool(), EventoModificaTool(), EventoEliminaTool())

/** F12.pampai.7b · Scheda `calendar/day` v1 validata (fino a 12 eventi, con `allDay` filtrati in UTC sul giorno). */
internal fun buildCalendarDayCard(date: LocalDate, events: List<CalendarEvent>, zone: ZoneId): ToolCard? {
  val forDay = events.filter { e ->
    if (!e.allDay) {
      true
    } else {
      val startDay = Instant.ofEpochMilli(e.begin).atZone(ZoneOffset.UTC).toLocalDate()
      val endDay = Instant.ofEpochMilli((e.end - 1L).coerceAtLeast(e.begin)).atZone(ZoneOffset.UTC).toLocalDate()
      date in startDay..endDay
    }
  }
  return ToolCard(
    domain = "calendar",
    view = "day",
    version = 1,
    fields = buildJsonObject {
      put("date", date.toString())
      put("events", buildJsonArray {
        forDay.take(12).forEach { e ->
          add(buildJsonObject {
            put("title", AnswerSources.clean(e.title, 160) ?: "(senza titolo)")
            if (!e.allDay) {
              val begin = Instant.ofEpochMilli(e.begin).atZone(zone)
              put("time", "%02d:%02d".format(Locale.ROOT, begin.hour, begin.minute))
              if (e.end > e.begin) {
                val end = Instant.ofEpochMilli(e.end).atZone(zone)
                put("endTime", "%02d:%02d".format(Locale.ROOT, end.hour, end.minute))
              }
            }
            AnswerSources.clean(e.location, 160)?.let { put("place", it) }
          })
        }
      })
    },
  ).validated()
}

/** F12.pampai.7b · Scheda `calendar/event` v1 validata per un singolo evento. */
internal fun buildCalendarEventCard(event: CalendarEvent, zone: ZoneId): ToolCard? {
  val effectiveZone = if (event.allDay) ZoneOffset.UTC else zone
  val begin = Instant.ofEpochMilli(event.begin).atZone(effectiveZone)
  return ToolCard(
    domain = "calendar",
    view = "event",
    version = 1,
    fields = buildJsonObject {
      put("title", AnswerSources.clean(event.title, 160) ?: "(senza titolo)")
      put("date", begin.toLocalDate().toString())
      if (event.allDay) {
        if (event.end > event.begin + 86_400_000L) {
          val endDate = Instant.ofEpochMilli(event.end - 1L).atZone(ZoneOffset.UTC).toLocalDate()
          if (endDate > begin.toLocalDate()) put("endDate", endDate.toString())
        }
      } else {
        put("time", "%02d:%02d".format(Locale.ROOT, begin.hour, begin.minute))
        if (event.end > event.begin) {
          val end = Instant.ofEpochMilli(event.end).atZone(zone)
          put("endTime", "%02d:%02d".format(Locale.ROOT, end.hour, end.minute))
          if (end.toLocalDate() > begin.toLocalDate()) put("endDate", end.toLocalDate().toString())
        }
      }
      AnswerSources.clean(event.location, 160)?.let { put("place", it) }
      event.eventId.takeIf { it > 0L }?.let { put("id", it.toString()) }
    },
  ).validated()
}

@Suppress("unused")
private val keepImports = listOf(LocalTime.NOON)

@Suppress("unused")
private fun JsonObject.unusedBool() = bool("x")
