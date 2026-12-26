package dev.pampa.pampai.core.assistant.tools.device

import dev.pampa.pampai.core.assistant.receipts.ClockReceipts
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import android.app.AlarmManager
import android.content.Intent
import android.provider.AlarmClock
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.list
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolFreshness
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.antigravity.fluidengine.ai.tools.ToolText
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Text
import dev.pampa.pampai.core.assistant.tools.badArguments
import dev.pampa.pampai.core.assistant.tools.notPossible
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Calendar
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val WEEKDAY_NAMES = mapOf(
  "lunedi" to Calendar.MONDAY, "martedi" to Calendar.TUESDAY, "mercoledi" to Calendar.WEDNESDAY, "giovedi" to Calendar.THURSDAY,
  "venerdi" to Calendar.FRIDAY, "sabato" to Calendar.SATURDAY, "domenica" to Calendar.SUNDAY,
)

/** I giorni in cui ripetere una sveglia: vuoto = una volta sola, `null` se anche uno solo non si capisce. */
private fun days(raw: List<String>): List<Int>? {
  val found = raw.filter { it.isNotBlank() }.map { item ->
    when (val name = Text.normalize(item).trim('\'', '.')) {
      "feriali", "giorni feriali", "lun-ven", "settimana" -> WEEKDAY_NAMES.values.take(5)
      "weekend", "fine settimana" -> WEEKDAY_NAMES.values.drop(5)
      "tutti", "tutti i giorni", "ogni giorno", "sempre" -> WEEKDAY_NAMES.values
      else -> WEEKDAY_NAMES.filterKeys { name == it || name == it.take(3) }.values
    }
  }
  return if (found.any { it.isEmpty() }) null else found.flatten().distinct()
}

private const val UNCLEAR_DAYS = "giorni non chiari. Scrivili cosi': [\"lunedi'\", \"mercoledi'\"], oppure \"feriali\", \"weekend\", \"tutti\"; vuoto = una volta sola"

/** Una sveglia nell'app Orologio, senza aprirla. */
class SvegliaCreaTool : AiTool<PampaiToolContext> {
  override val name = "sveglia_crea"
  override val group: AiToolGroup = PampaiGroup.OROLOGIO
  override val description = "Imposta una sveglia nell'app Orologio del telefono: ora, etichetta, e i giorni se deve ripetersi. Per \"svegliami alle 7\", \"sveglia alle 6 e mezza nei giorni feriali\"."
  override val parameters = Schema.obj(
    mapOf(
      "ora" to Schema.str("l'ora: HH:MM"),
      "etichetta" to Schema.str("il nome della sveglia (facoltativo)"),
      "giorni" to Schema.strArray("i giorni in cui ripeterla: lunedi'…domenica, oppure \"feriali\", \"weekend\", \"tutti\" (vuoto = una volta sola)"),
    ),
    required = listOf("ora"),
  )
  override val isAction = true
  /** Reversibile e resta sul telefono: niente conferma, vale solo l'interruttore "Azioni". */
  override val needsConfirmation = false

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    val time = Dates.parseTime(args.str("ora")) ?: return null
    val repeat = if ((days(args.list("giorni")) ?: return null).isEmpty()) "" else " (si ripete)"
    return ConfirmationText("Sveglia alle ${"%02d:%02d".format(time.hour, time.minute)}$repeat?", args.str("etichetta"))
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val time = Dates.parseTime(args.str("ora")) ?: return badArguments(Dates.UNCLEAR_TIME)
    val repeat = (days(args.list("giorni")) ?: return badArguments(UNCLEAR_DAYS)).takeIf { it.isNotEmpty() }
    ctx.requireActions()?.let { return it }
    val label = args.str("etichetta")
    val intent = Intent(AlarmClock.ACTION_SET_ALARM)
      .putExtra(AlarmClock.EXTRA_HOUR, time.hour)
      .putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
      .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
      .putExtra(AlarmClock.EXTRA_VIBRATE, true)
    label?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
    repeat?.let { intent.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(it)) }
    if (!Device.launch(ctx, intent)) return ToolOutput.error("nessuna app Orologio risponde alle sveglie su questo telefono")
    val nextDate = nextAlarmDate(ctx.nowDateTime, time, repeat)
    val repeatNames = repeat.orEmpty().mapNotNull { CALENDAR_TO_WEEKDAY[it]?.second }.distinct()
    val card = ToolCard(
      domain = "clock",
      view = "alarm",
      version = 1,
      fields = buildJsonObject {
        put("date", nextDate.toString())
        put("time", "%02d:%02d".format(Locale.ROOT, time.hour, time.minute))
        AnswerSources.clean(label, 120)?.let { put("label", it) }
        if (repeatNames.isNotEmpty()) put("repeatDays", JsonArray(repeatNames.map(::JsonPrimitive)))
      },
    ).validated()
    return ToolText.output {
      line("richiesta inviata a Orologio", "sveglia alle ${"%02d:%02d".format(time.hour, time.minute)}")
      label?.let { line("etichetta", it) }
      repeat?.let { line("giorni", args.list("giorni").joinToString(", ")) }
    }.copy(result = ToolResultDetails(
      ToolOutcome.ACCEPTED,
      sources = listOf(ToolSourceRef("android.clock")),
      card = card,
    ))
  }
}

class SvegliaProssimaTool : AiTool<PampaiToolContext> {
  override val name = "sveglia_prossima"
  override val group: AiToolGroup = PampaiGroup.OROLOGIO
  override val description = "La prossima sveglia impostata sul telefono (quando suona). Per \"a che ora ho la sveglia?\", \"ho una sveglia domani?\"."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val next = ctx.app.getSystemService(AlarmManager::class.java)?.nextAlarmClock
      ?: return ToolText.output { line("prossima sveglia", "nessuna impostata") }
    val at = ZonedDateTime.ofInstant(Instant.ofEpochMilli(next.triggerTime), ctx.zone)
    val minutes = (next.triggerTime - ctx.now()) / 60_000
    val card = ToolCard(
      domain = "clock",
      view = "alarm",
      version = 1,
      fields = buildJsonObject {
        put("date", at.toLocalDate().toString())
        put("time", "%02d:%02d".format(Locale.ROOT, at.hour, at.minute))
      },
    ).validated()
    return ToolText.output {
      line("prossima sveglia", Dates.label(at))
      line("fra", if (minutes < 60) "$minutes minuti" else "${minutes / 60} ore e ${minutes % 60} minuti")
      line("nota", "per l'elenco completo l'utente apre l'app Orologio")
    }.copy(result = ToolResultDetails(
      ToolOutcome.COMPLETED,
      sources = listOf(ToolSourceRef("android.clock")),
      freshness = ToolFreshness(observedAtMillis = ctx.now()),
      card = card,
    ))
  }
}

class SvegliaDisattivaTool : AiTool<PampaiToolContext> {
  override val name = "sveglia_disattiva"
  override val group: AiToolGroup = PampaiGroup.OROLOGIO
  override val description = "Spegne una sveglia dell'app Orologio: quella a un'ora, quella con un'etichetta, la prossima, o tutte. Per \"togli la sveglia delle 7\", \"spegni tutte le sveglie\"."
  override val parameters = Schema.obj(
    mapOf(
      "ora" to Schema.str("l'ora della sveglia da spegnere: HH:MM (facoltativo)"),
      "etichetta" to Schema.str("l'etichetta della sveglia (facoltativo)"),
      "quale" to Schema.str("se non dai ora ne' etichetta", enum = listOf("prossima", "tutte")),
    ),
  )
  override val isAction = true
  override val needsConfirmation = true

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    val time = args.str("ora")?.let { Dates.parseTime(it) ?: return null }
    return choice(args, ctx, time)?.question
  }

  private data class Choice(val question: ConfirmationText, val triggerTime: Long? = null, val owner: String? = null)

  private fun choice(args: JsonObject, ctx: PampaiToolContext, time: LocalTime?): Choice? {
    val label = args.str("etichetta")
    when {
      time != null -> return Choice(ConfirmationText("Spegnere la sveglia delle ${"%02d:%02d".format(time.hour, time.minute)}?"))
      label != null -> return Choice(ConfirmationText("Spegnere la sveglia \"$label\"?"))
      args.str("quale") == "tutte" -> return Choice(ConfirmationText("Spegnere tutte le sveglie?"))
    }
    val manager = ctx.app.getSystemService(AlarmManager::class.java) ?: return null
    val next = manager.nextAlarmClock ?: return Choice(ConfirmationText("Spegnere la sveglia che sta suonando?"))
    val owner = next.showIntent?.creatorPackage ?: return null
    if (owner != Intent(AlarmClock.ACTION_DISMISS_ALARM).resolveActivity(ctx.app.packageManager)?.packageName) return null
    val at = Instant.ofEpochMilli(next.triggerTime).atZone(ctx.zone)
    val hour = "%02d:%02d".format(Locale.ROOT, at.hour, at.minute)
    val day = when (val date = at.toLocalDate()) {
      ctx.today -> "oggi"
      ctx.today.plusDays(1) -> "domani"
      else -> Dates.spoken(date)
    }
    val question = ConfirmationText("Spegnere la prossima sveglia, quella delle $hour di $day?", "Se una sta già suonando, si spegne quella.")
    return Choice(question, next.triggerTime, owner)
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val time = args.str("ora")?.let { Dates.parseTime(it) ?: return badArguments(Dates.UNCLEAR_TIME) }
    ctx.requireActions()?.let { return it }
    val shown = choice(args, ctx, time) ?: return badArguments("A che ora è la sveglia da spegnere?")
    ctx.confirm(name, shown.question.title, shown.question.detail)?.let { return it }
    val label = args.str("etichetta")
    val intent = Intent(AlarmClock.ACTION_DISMISS_ALARM).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    when {
      time != null -> intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME).putExtra(AlarmClock.EXTRA_HOUR, time.hour).putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
      label != null -> intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_LABEL).putExtra(AlarmClock.EXTRA_MESSAGE, label)
      args.str("quale") == "tutte" -> intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_ALL)
      else -> {
        if (choice(args, ctx, time) != shown) return notPossible("La scelta è cambiata. Non ho spento nulla.")
        intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_NEXT)
      }
    }
    if (!Device.launch(ctx, intent)) return ToolOutput.error("l'app Orologio di questo telefono non permette di spegnere le sveglie da fuori: apri l'app")
    return ToolText.output { line("fatto", "richiesta inviata all'app Orologio (effetto non verificabile)") }
  }
}

class SvegliaPosticipaTool : AiTool<PampaiToolContext> {
  override val name = "sveglia_posticipa"
  override val group: AiToolGroup = PampaiGroup.OROLOGIO
  override val description = "Posticipa la sveglia che sta suonando. Se manca la durata, chiedi di quanti minuti."
  override val parameters = Schema.obj(
    mapOf("minuti" to Schema.int("di quanti minuti", minimum = 1, maximum = 120)),
    required = listOf("minuti"),
  )
  override val isAction = true

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    ctx.requireActions()?.let { return it }
    val minutes = args.int("minuti")?.takeIf { it in 1..120 } ?: return badArguments("Di quanti minuti vuoi posticipare la sveglia?")
    val intent = Intent(AlarmClock.ACTION_SNOOZE_ALARM).putExtra(AlarmClock.EXTRA_ALARM_SNOOZE_DURATION, minutes).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    if (!Device.launch(ctx, intent)) return ToolOutput.error("l'app Orologio non accetta il posticipo da fuori")
    return ToolText.output { line("richiesta inviata", "posticipo di $minutes minuti; effetto non verificabile") }
  }
}

class TimerCreaTool : AiTool<PampaiToolContext> {
  override val name = "timer_crea"
  override val group: AiToolGroup = PampaiGroup.OROLOGIO
  override val description = "Fa partire un timer (conto alla rovescia) nell'app Orologio. Per \"timer di 10 minuti\", \"conto alla rovescia di un'ora e mezza per la pasta\"."
  override val parameters = Schema.obj(
    mapOf(
      "durata" to Schema.str("la durata, es. \"10 minuti\", \"1 ora e 30\", \"45 secondi\", \"1:30:00\""),
      "etichetta" to Schema.str("a cosa serve (facoltativo)"),
    ),
    required = listOf("durata"),
  )
  override val isAction = true
  /** Reversibile e resta sul telefono: niente conferma, vale solo l'interruttore "Azioni". */
  override val needsConfirmation = false

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    val seconds = Durations.parseSeconds(args.str("durata")) ?: return null
    return ConfirmationText("Timer di ${Durations.label(seconds)}?", args.str("etichetta"))
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val seconds = Durations.parseSeconds(args.str("durata")) ?: return badArguments("durata non chiara. Scrivila cosi': \"10 minuti\", \"1 ora e 30\", \"45 secondi\"")
    if (seconds <= 0 || seconds > 24 * 3600) return badArguments("la durata deve stare fra 1 secondo e 24 ore")
    ctx.requireActions()?.let { return it }
    val intent = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    args.str("etichetta")?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
    if (!Device.launch(ctx, intent)) return ToolOutput.error("nessuna app Orologio risponde ai timer su questo telefono")
    return ClockReceipts.timer(seconds, args.str("etichetta"))
  }
}

class TimerEliminaTool : AiTool<PampaiToolContext> {
  override val name = "timer_elimina"
  override val group: AiToolGroup = PampaiGroup.OROLOGIO
  override val description = "Chiede a Orologio di fermare tutti i timer che stanno suonando. L'effetto non è verificabile. Un timer ancora in corso si ferma dall'app Orologio."
  override val parameters = Schema.obj(emptyMap())
  override val isAction = true
  override val needsConfirmation = true

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText =
    ConfirmationText("Fermare i timer che stanno suonando?")

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val confirmation = describe(args, ctx)
    ctx.confirm(name, confirmation.title, confirmation.detail)?.let { return it }
    val intent = Intent(AlarmClock.ACTION_DISMISS_TIMER).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    if (!Device.launch(ctx, intent)) return ToolOutput.error("l'app Orologio di questo telefono non permette di fermare i timer da fuori: apri l'app")
    return ToolText.output { line("fatto", "richiesta inviata all'app Orologio (effetto non verificabile). Un timer ancora in corso si ferma dall'app Orologio.") }
  }
}

/** Le durate come le dice la gente: "10 minuti", "1 ora e 30", "45 s", "1:30:00". */
internal object Durations {
  private val unit = Regex("(\\d+(?:\\.\\d{1,2})?|una|un|mezza|mezz)\\s*(ore|ora|h|minuti|minuto|min|m|secondi|secondo|sec|s)\\b")

  /** `null` se anche solo un pezzo non si capisce: «2 giorni e 3 ore» non sono 3 ore. */
  fun parseSeconds(raw: String?): Int? {
    // «1,5 ore»: la virgola si perderebbe, e resterebbero 5 ore. "un'ora", "mezz'ora": l'apostrofo diventa uno spazio.
    val text = Text.normalize((raw ?: return null).replace(Regex("(\\d),(\\d)"), "$1.$2")).replace("'", " ").replace(Regex(" +"), " ").trim()
      // "1 ora e 30" senza unita' dopo il 30: sono minuti.
      .replace(Regex("(ore|ora) e (\\d{1,2})$"), "$1 $2 minuti").replace(Regex("(ore|ora) e mezz[ao]\\b"), "$1 30 minuti").replace(Regex("(minuti|minuto) e mezz[ao]\\b"), "$1 30 secondi")
    Regex("(\\d{1,2}):([0-5]\\d)(?::([0-5]\\d))?").matchEntire(text)?.let { m ->
      val (a, b, c) = m.destructured
      return if (c.isEmpty()) a.toInt() * 60 + b.toInt() else a.toInt() * 3600 + b.toInt() * 60 + c.toInt()
    }
    val pieces = unit.findAll(text).toList()
    if (pieces.isEmpty()) return text.toIntOrNull()?.takeIf { it in 0..100_000 }?.let { it * 60 }
    if (!Regex("(?: |e\\b)*").matches(unit.replace(text, " "))) return null
    return pieces.sumOf { m ->
      val (number, name) = m.destructured
      val value = when { number.startsWith("mezz") -> 0.5; number.startsWith("un") -> 1.0; else -> number.toDouble() }
      (value * when (name.first()) { 'o', 'h' -> 3600; 'm' -> 60; else -> 1 }).toInt()
    }
  }

  fun label(seconds: Int): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return listOfNotNull(
      h.takeIf { it > 0 }?.let { if (it == 1) "1 ora" else "$it ore" },
      m.takeIf { it > 0 }?.let { if (it == 1) "1 minuto" else "$it minuti" },
      s.takeIf { it > 0 }?.let { if (it == 1) "1 secondo" else "$it secondi" },
    ).joinToString(" e ").ifEmpty { "0 secondi" }
  }
}

private val CALENDAR_TO_WEEKDAY: Map<Int, Pair<DayOfWeek, String>> = mapOf(
  Calendar.MONDAY to (DayOfWeek.MONDAY to "monday"),
  Calendar.TUESDAY to (DayOfWeek.TUESDAY to "tuesday"),
  Calendar.WEDNESDAY to (DayOfWeek.WEDNESDAY to "wednesday"),
  Calendar.THURSDAY to (DayOfWeek.THURSDAY to "thursday"),
  Calendar.FRIDAY to (DayOfWeek.FRIDAY to "friday"),
  Calendar.SATURDAY to (DayOfWeek.SATURDAY to "saturday"),
  Calendar.SUNDAY to (DayOfWeek.SUNDAY to "sunday"),
)

private fun nextAlarmDate(now: LocalDateTime, alarmTime: LocalTime, repeat: List<Int>?): LocalDate {
  val today = now.toLocalDate()
  val repeatDays = repeat.orEmpty().mapNotNull { CALENDAR_TO_WEEKDAY[it]?.first }.toSet()
  if (repeatDays.isEmpty()) {
    return if (alarmTime.isAfter(now.toLocalTime())) today else today.plusDays(1)
  }
  for (offset in 0L..7L) {
    val candidate = today.plusDays(offset)
    if (candidate.dayOfWeek in repeatDays && (offset > 0L || alarmTime.isAfter(now.toLocalTime()))) {
      return candidate
    }
  }
  return today.plusDays(1)
}

fun clockTools(): List<AiTool<PampaiToolContext>> = listOf(SvegliaCreaTool(), SvegliaProssimaTool(), SvegliaDisattivaTool(), SvegliaPosticipaTool(), TimerCreaTool(), TimerEliminaTool())
