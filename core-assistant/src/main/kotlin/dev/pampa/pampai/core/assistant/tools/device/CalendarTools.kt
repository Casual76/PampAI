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
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/** Un'occorrenza del calendario, in parole. */
internal data class CalendarEvent(val eventId: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val location: String?, val calendar: String?)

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
    )
    val out = mutableListOf<CalendarEvent>()
    (context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC") ?: error("calendario non disponibile")).use { c ->
      while (c.moveToNext()) {
        val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(senza titolo)"
        if (query != null && !Text.matches(query, title)) continue
        out += CalendarEvent(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getString(5)?.takeIf { it.isNotBlank() }, c.getString(6))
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
    val begin = ZonedDateTime.ofInstant(Instant.ofEpochMilli(e.begin), ctx.zone)
    val end = ZonedDateTime.ofInstant(Instant.ofEpochMilli(e.end), ctx.zone)
    val time = if (e.allDay) "${Dates.label(begin.toLocalDate())} tutto il giorno" else "${Dates.label(begin)}–${"%02d:%02d".format(end.hour, end.minute)}"
    return "#${e.eventId} $time · ${e.title}" + (e.location?.let { " · $it" } ?: "") + (e.calendar?.let { " · $it" } ?: "")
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
    val range = Dates.range(args.str("da"), args.str("a"), ctx.today, defaultDays = 7)
    val from = range.start.atStartOfDay(ctx.zone).toInstant().toEpochMilli()
    val to = range.endInclusive.plusDays(1).atStartOfDay(ctx.zone).toInstant().toEpochMilli()
    val query = args.str("cerca")
    val events = CalendarAccess.instances(ctx, from, to, query)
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
      "fine" to Schema.str("in alternativa alla durata: giorno e ora di fine"),
      "luogo" to Schema.str("il luogo (facoltativo)"),
      "note" to Schema.str("descrizione (facoltativo)"),
      "promemoria_minuti" to Schema.int("un avviso N minuti prima (facoltativo)"),
    ),
    required = listOf("titolo", "inizio"),
  )
  override val isAction = true
  override val needsConfirmation = true

  private fun plan(args: JsonObject, ctx: PampaiToolContext): Triple<Long, Long, Boolean>? {
    val raw = args.str("inizio") ?: return null
    val allDay = Dates.parseTime(Regex("\\d{1,2}[:.]\\d{2}|\\balle\\b|\\bore\\b|mezzogiorno|mezzanotte").find(Text.normalize(raw))?.value) == null && Dates.parse(raw, ctx.today) != null && !Regex("\\d{1,2}[:.]\\d{2}|alle|ore").containsMatchIn(Text.normalize(raw))
    if (allDay) {
      val day = Dates.parse(raw, ctx.today) ?: return null
      val start = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
      return Triple(start, start + 86_400_000L, true)
    }
    val start = Dates.parseDateTime(raw, ctx.nowDateTime, rollForward = false) ?: return null
    val startMillis = start.atZone(ctx.zone).toInstant().toEpochMilli()
    val endMillis = args.str("fine")?.let { Dates.parseDateTime(it, start, rollForward = false)?.atZone(ctx.zone)?.toInstant()?.toEpochMilli() }
      ?: (startMillis + (args.int("durata_minuti") ?: 60) * 60_000L)
    return Triple(startMillis, endMillis, false)
  }

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    val (start, _, allDay) = plan(args, ctx) ?: return null
    val when_ = if (allDay) Dates.label(Instant.ofEpochMilli(start).atZone(java.time.ZoneOffset.UTC).toLocalDate()) + " (tutto il giorno)" else Dates.label(ZonedDateTime.ofInstant(Instant.ofEpochMilli(start), ctx.zone))
    return ConfirmationText("Creare \"${args.str("titolo")}\" $when_?", args.str("luogo"))
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    Device.permission(ctx, "scrivere nel calendario", Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR)?.let { return it }
    val title = args.str("titolo") ?: return ToolOutput.error("manca il titolo")
    val (start, end, allDay) = plan(args, ctx) ?: return ToolOutput.error("non capisco l'inizio: usa \"domani alle 15\", \"venerdi' 9:30\"")
    if (end <= start) return ToolOutput.error("la fine deve venire dopo l'inizio")
    val confirmation = describe(args, ctx)!!
    ctx.confirm(name, confirmation.title, confirmation.detail)?.let { return it }
    val calendarId = CalendarAccess.writableCalendarId(ctx) ?: return ToolOutput.error("nessun calendario in cui scrivere sul telefono")
    val values = ContentValues().apply {
      put(CalendarContract.Events.CALENDAR_ID, calendarId)
      put(CalendarContract.Events.TITLE, title)
      put(CalendarContract.Events.DTSTART, start)
      put(CalendarContract.Events.DTEND, end)
      put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
      put(CalendarContract.Events.EVENT_TIMEZONE, if (allDay) "UTC" else TimeZone.getDefault().id)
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

class EventoModificaTool : AiTool<PampaiToolContext> {
  override val name = "evento_modifica"
  override val group: AiToolGroup = PampaiGroup.CALENDARIO
  override val description = "Modifica un evento del calendario (per id da eventi_calendario): nuovo titolo, inizio, durata, luogo. Chiede conferma."
  override val parameters = Schema.obj(
    mapOf(
      "id" to Schema.int("l'id dell'evento"),
      "titolo" to Schema.str("nuovo titolo (facoltativo)"),
      "inizio" to Schema.str("nuovo inizio, giorno e ora (facoltativo)"),
      "durata_minuti" to Schema.int("nuova durata in minuti (facoltativo)"),
      "luogo" to Schema.str("nuovo luogo (facoltativo)"),
    ),
    required = listOf("id"),
  )
  override val isAction = true
  override val needsConfirmation = true

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    val changes = listOfNotNull(args.str("titolo")?.let { "titolo → $it" }, args.str("inizio")?.let { "inizio → $it" }, args.int("durata_minuti")?.let { "durata → $it min" }, args.str("luogo")?.let { "luogo → $it" })
    return ConfirmationText("Modificare l'evento #${args.int("id")}?", changes.joinToString(", ").ifEmpty { null })
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    Device.permission(ctx, "scrivere nel calendario", Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR)?.let { return it }
    val id = args.int("id")?.toLong() ?: return ToolOutput.error("manca l'id")
    val current = withContext(Dispatchers.IO) {
      ctx.app.contentResolver.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), arrayOf(CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.TITLE), null, null, null)?.use { c ->
        if (c.moveToFirst()) Triple(c.getLong(0), c.getLong(1), c.getString(2)) else null
      }
    } ?: return ToolOutput.error("evento #$id non trovato")
    val confirmation = describe(args, ctx)!!
    ctx.confirm(name, confirmation.title, confirmation.detail)?.let { return it }
    val values = ContentValues()
    args.str("titolo")?.let { values.put(CalendarContract.Events.TITLE, it) }
    args.str("luogo")?.let { values.put(CalendarContract.Events.EVENT_LOCATION, it) }
    val duration = args.int("durata_minuti")?.let { it * 60_000L } ?: (current.second - current.first)
    val newStart = args.str("inizio")?.let { Dates.parseDateTime(it, ctx.nowDateTime, rollForward = false)?.atZone(ctx.zone)?.toInstant()?.toEpochMilli() }
    if (args.str("inizio") != null && newStart == null) return ToolOutput.error("inizio non valido")
    if (duration <= 0) return ToolOutput.error("durata non valida")
    if (newStart != null || args.int("durata_minuti") != null) {
      val start = newStart ?: current.first
      values.put(CalendarContract.Events.DTSTART, start)
      values.put(CalendarContract.Events.DTEND, start + duration)
    }
    if (values.size() == 0) return ToolOutput.error("niente da modificare: dai titolo, inizio, durata o luogo")
    val rows = withContext(Dispatchers.IO) { runCatching { ctx.app.contentResolver.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), values, null, null) }.getOrNull() }
    if (rows == null) return CalendarReceipts.uncertain("Invio modifica non verificato", id)
    if (rows == 0) return ToolOutput.error("nessun evento modificato")
    return CalendarReceipts.verify(ctx.app, id, values)
  }
}

class EventoEliminaTool : AiTool<PampaiToolContext> {
  override val name = "evento_elimina"
  override val group: AiToolGroup = PampaiGroup.CALENDARIO
  override val description = "Elimina un evento del calendario per id (da eventi_calendario). Chiede sempre conferma."
  override val parameters = Schema.obj(mapOf("id" to Schema.int("l'id dell'evento")), required = listOf("id"))
  override val isAction = true
  override val needsConfirmation = true

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    val id = args.int("id")?.toLong() ?: return null
    val title = withContext(Dispatchers.IO) {
      runCatching {
        ctx.app.contentResolver.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), arrayOf(CalendarContract.Events.TITLE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
      }.getOrNull()
    }
    return ConfirmationText("Eliminare l'evento \"${title ?: "#$id"}\"?", "Sparisce dal calendario del telefono.")
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    Device.permission(ctx, "scrivere nel calendario", Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CALENDAR)?.let { return it }
    val id = args.int("id")?.toLong() ?: return ToolOutput.error("manca l'id")
    val confirmation = describe(args, ctx) ?: return ToolOutput.error("evento non trovato")
    ctx.confirm(name, confirmation.title, confirmation.detail)?.let { return it }
    val rows = withContext(Dispatchers.IO) { runCatching { ctx.app.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null) }.getOrNull() }
    if (rows == null) return CalendarReceipts.uncertain("Invio eliminazione non verificato", id)
    return CalendarReceipts.verify(ctx.app, id, deleted = true)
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
