package dev.pampa.pampai.core.assistant.tools.device

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.provider.AlarmClock
import android.service.notification.StatusBarNotification
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolText
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.notPossible
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonObject

internal typealias ClockNotifications = (Context, String) -> List<StatusBarNotification>

/** Un comando della singola notifica. DISMISS_TIMER senza URI puo' fermare tutti i timer scaduti. */
internal data class ClockStop(
  val key: String, val posted: Long, val at: Long, val label: String?, val stop: PendingIntent, val alarm: PendingIntent?,
) {
  fun question(ctx: PampaiToolContext): ConfirmationText {
    if (alarm != null) {
      val time = Instant.ofEpochMilli(at).atZone(ctx.zone)
      return ConfirmationText("Spegnere la sveglia delle ${time.format(CLOCK_TIME)}?", label)
    }
    val remaining = Durations.label(((at - ctx.now() + 999L) / 1000L).toInt())
    return ConfirmationText(label?.let { "Fermare il timer \"$it\"?" } ?: "Fermare il timer?", "Tempo rimasto: $remaining")
  }
}

private val CLOCK_TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val ALARM_SORT_KEY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
private val alarmStops = setOf("disattiva", "ignora", "spegni", "dismiss")
private val timerStops = setOf("elimina", "ferma", "interrompi", "stop", "delete")

private fun StatusBarNotification.stop(
  notices: List<StatusBarNotification>, at: Long, label: String?, alarm: PendingIntent? = null,
): ClockStop? {
  val names = if (alarm == null) timerStops else alarmStops
  val action = notification.actions.orEmpty().singleOrNull { it.title?.toString().orEmpty().trim().lowercase(Locale.ROOT) in names }
    ?.actionIntent ?: return null
  if (action.creatorPackage != packageName || action.creatorUid != uid || action == alarm) return null
  // Un tasto condiviso da piu' notifiche non identifica quella mostrata.
  if (notices.any { other -> other !== this && other.notification.actions.orEmpty().any { it.actionIntent == action } }) return null
  return ClockStop(key, postTime, at, label, action, alarm)
}

private fun Notification.field(key: String) = extras?.getCharSequence(key)?.toString()?.trim()?.takeIf { it.isNotBlank() }

internal fun ClockNotifications.alarm(args: JsonObject, ctx: PampaiToolContext): ClockStop? = runCatching {
  if (args.str("quale")?.let { it != "prossima" } == true) return@runCatching null
  val next = ctx.app.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return@runCatching null
  val show = next.showIntent ?: return@runCatching null
  val at = next.triggerTime
  val time = Instant.ofEpochMilli(at).atZone(ctx.zone)
  if (at <= ctx.now() || args.str("ora")?.let { Dates.parseTime(it) != time.toLocalTime().withSecond(0).withNano(0) } == true) return@runCatching null
  val notices = invoke(ctx.app, AlarmClock.ACTION_SET_ALARM)
  val notice = notices.singleOrNull {
    val n = it.notification
    // Orologio AOSP ordina gli avvisi delle prossime sveglie per data e ora, anche se nasconde l'ora di invio.
    it.packageName == show.creatorPackage && !n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN) &&
      (n.category == Notification.CATEGORY_ALARM && n.`when` == at ||
        n.category == Notification.CATEGORY_EVENT && n.sortKey == time.format(ALARM_SORT_KEY))
  } ?: return@runCatching null
  val n = notice.notification
  val title = n.field(Notification.EXTRA_TITLE)
  val text = n.field(Notification.EXTRA_TEXT)
  val labels = if (n.category == Notification.CATEGORY_EVENT) listOfNotNull(text?.substringAfter(" - ")) else listOfNotNull(title, text)
  val requested = args.str("etichetta")
  if (requested != null && labels.none { it.equals(requested, ignoreCase = true) }) return@runCatching null
  notice.stop(notices, at, labels.distinct().joinToString(" · ").ifBlank { null }, show)
}.getOrNull()

internal fun ClockNotifications.timer(args: JsonObject, ctx: PampaiToolContext): ClockStop? = runCatching {
  val name = args.str("etichetta")
  val notices = invoke(ctx.app, AlarmClock.ACTION_SET_TIMER)
  val notice = notices.singleOrNull {
    val n = it.notification
    it.isOngoing && n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) &&
      n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN) && n.`when` > ctx.now() &&
      (name == null || name.equals(n.field(Notification.EXTRA_TITLE), ignoreCase = true))
  } ?: return@runCatching null
  notice.stop(notices, notice.notification.`when`, notice.notification.field(Notification.EXTRA_TITLE))
}.getOrNull()

internal suspend fun confirmClockStop(ctx: PampaiToolContext, name: String, unknown: String, read: () -> ClockStop?): ToolOutput {
  ctx.requireActions()?.let { return it }
  val target = read() ?: return notPossible(unknown)
  val question = target.question(ctx)
  ctx.confirm(name, question.title, question.detail)?.let { return it }
  if (read() != target) return notPossible("La scelta è cambiata. Non ho spento nulla.")
  try {
    target.stop.send()
  } catch (_: PendingIntent.CanceledException) {
    return notPossible(unknown)
  }
  return ToolText.output { line("fatto", "richiesta inviata all'app Orologio (effetto non verificabile)") }
}
