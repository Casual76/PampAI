package dev.pampa.pampai.core.assistant.assist.transcribe

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeEvents
import dev.pampa.pampai.core.assistant.R

/** Identità della pausa. I link della R38 sono opachi per il client. */
data class ChoiceAddress(val owner: String, val job: String, val decision: String) {
  val uri get() = "pampai://transcribe/confirm/$owner/$job/$decision"
  val tag get() = "trascrizione:" + PampaiTranscribeTemps.key(owner, "$job|$decision")
  override fun toString() = "ChoiceAddress()"

  companion object {
    fun of(j: AiAssistTranscribeJob): ChoiceAddress? {
      if (j.finished || j.state != "paused") return null
      val decision = j.control.decisionId ?: when (j.reason) {
        "budget", "uri_lost", "charge_unresolved" ->
          PampaiTranscribeTemps.key(j.packageName, "${j.jobId}|${j.createdAt}|${j.reason}|${j.pauseScreenMillis}")
        else -> return null
      }
      return ChoiceAddress(j.packageName, j.jobId, decision)
    }

    fun parse(uri: Uri): ChoiceAddress? {
      val p = uri.pathSegments
      if (p.size != 4 || p[0] != "confirm" || !AiAssistDictation.validOpId(p[2]) ||
        !AiAssistDictation.validOpId(p[3]) || !p[1].matches(Regex("[a-zA-Z0-9._]{1,255}"))) return null
      return ChoiceAddress(p[1], p[2], p[3]).takeIf { it.uri == uri.toString() }
    }
  }
}

class PampaiTranscribeEvents(
  private val context: Context,
  private val screen: PampaiScreenTime,
  private val labelOf: (String) -> String,
  private val jobs: PampaiTranscribeJobs,
  private val schedule: (packageName: String, jobId: String, delayMillis: Long) -> Unit = { pkg, id, delay ->
    TranscribeWorker.enqueue(context, pkg, id, delay)
  },
  private val clock: () -> Long = System::currentTimeMillis,
  private val posted: () -> Unit = {},
) : AiAssistTranscribeEvents {
  private val prefs = context.getSharedPreferences("trascrizioni-avvisi", Context.MODE_PRIVATE)

  init {
    jobs.changed = { row -> retireOld(row) }
  }

  override fun enqueue(packageName: String, jobId: String, atMillis: Long) {
    schedule(packageName, jobId, (atMillis - clock()).coerceAtLeast(0))
  }

  override fun bell(packageName: String, jobId: String, state: String) =
    AiAssistTranscribeEvents.ring(context, packageName, jobId, state)

  private fun retireOld(row: AiAssistTranscribeJob) {
    val key = PampaiTranscribeTemps.key(row.packageName, row.jobId)
    val old = prefs.getString(key, null) ?: return
    if (old != ChoiceAddress.of(row)?.tag) {
      TranscribeNotifications.cancelChoice(context, old)
      prefs.edit().remove(key).commit()
    }
  }

  override fun confirmUri(packageName: String, jobId: String): String =
    checkNotNull(jobs.get(packageName, jobId)?.let(ChoiceAddress::of)).uri

  override fun notifyChoice(packageName: String, jobId: String) = synchronized(jobs) {
    val row = jobs.get(packageName, jobId) ?: return@synchronized
    val address = ChoiceAddress.of(row) ?: return@synchronized
    if (!row.notified) return@synchronized
    val key = PampaiTranscribeTemps.key(packageName, jobId)
    retireOld(row)
    if (prefs.getString(key, null) == address.tag) return@synchronized
    if (TranscribeNotifications.choice(context, address, labelOf(packageName), row.reason!!)) {
      posted()
      check(prefs.edit().putString(key, address.tag).commit())
    }
  }

  /** notified del ponte indica una richiesta, non la riuscita della pubblicazione Android. */
  fun reconcile(): Long = synchronized(jobs) {
    val rows = jobs.all()
    val waiting = rows.filter { it.notified && ChoiceAddress.of(it) != null }
    // Un riavvio può aver tolto gli avvisi di Android lasciando intatte le preferenze.
    val manager = context.getSystemService(NotificationManager::class.java)
    val active = manager?.activeNotifications?.mapNotNull { it.tag }?.toSet().orEmpty()
    val tags = waiting.mapNotNull { ChoiceAddress.of(it)?.tag }.toSet()
    prefs.all.forEach { (key, tag) ->
      if (tag is String && (tag !in tags || tag !in active)) {
        TranscribeNotifications.cancelChoice(context, tag)
        prefs.edit().remove(key).commit()
      }
    }
    active.filter { it.startsWith("trascrizione:") && it !in tags }.forEach { TranscribeNotifications.cancelChoice(context, it) }
    waiting.forEach { notifyChoice(it.packageName, it.jobId) }
    screenMillis()
  }

  override fun screenMillis(): Long = screen.millis()
}

/** Somma gli intervalli fra eventi di schermo, su orologio monotono. Dopo un arresto
 * si riparte dal totale confermato, senza attribuire al telefono il tempo non osservato. */
class PampaiScreenTime(
  private val prefs: android.content.SharedPreferences,
  private val interactive: () -> Boolean,
  private val elapsed: () -> Long = SystemClock::elapsedRealtime,
) {
  private var last = elapsed()
  private var on = interactive()
  private var total = prefs.getLong(TOTAL, 0)

  @Synchronized
  internal fun transition(active: Boolean): Long {
    val now = elapsed()
    if (on && now > last) total += now - last
    last = now
    on = active
    if (prefs.getLong(TOTAL, 0) != total) prefs.edit().putLong(TOTAL, total).apply()
    return total
  }

  fun millis(): Long = transition(interactive())

  internal companion object {
    const val TOTAL = "total"
    private var instance: PampaiScreenTime? = null

    @Synchronized fun forApp(context: Context): PampaiScreenTime = instance ?: PampaiScreenTime(
      context.getSharedPreferences("pampai-transcribe-screen", Context.MODE_PRIVATE),
      { context.getSystemService(PowerManager::class.java)?.isInteractive == true },
    ).also { counter ->
      val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
          counter.transition(intent.action == Intent.ACTION_SCREEN_ON)
        }
      }
      ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_SCREEN_ON).apply {
        addAction(Intent.ACTION_SCREEN_OFF)
      }, ContextCompat.RECEIVER_NOT_EXPORTED)
      instance = counter
    }
  }
}

object TranscribeNotifications {
  const val CHANNEL_ID = "trascrizioni-in-corso"
  const val CHOICE_CHANNEL = "trascrizioni-scelte"
  const val FOREGROUND_ID = 7_316
  private const val CHOICE_ID = 7_400

  private fun ensureChannel(context: Context, choice: Boolean) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    val channel = if (choice) CHOICE_CHANNEL else CHANNEL_ID
    if (manager.getNotificationChannel(channel) == null) {
      val title = if (choice) "Scelte della trascrizione" else "Trascrizioni in corso"
      val level = if (choice) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_MIN
      manager.createNotificationChannel(NotificationChannel(channel, title, level).apply {
        setSound(null, null)
        enableVibration(false)
      })
    }
  }

  fun foreground(context: Context, appLabel: String): Notification {
    ensureChannel(context, false)
    val text = context.getString(dev.antigravity.fluidengine.ai.bridge.R.string.fluid_assist_transcribe_foreground, appLabel)
    return NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_aria).setContentTitle(text)
      .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS).setProgress(0, 0, true).build()
  }

  @SuppressLint("MissingPermission")
  fun choice(context: Context, address: ChoiceAddress, appLabel: String, reason: String): Boolean {
    ensureChannel(context, true)
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    if (!canPost(context) || manager.getNotificationChannel(CHOICE_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    val open = Intent(Intent.ACTION_VIEW, Uri.parse(address.uri))
      .setClassName(context, "dev.pampa.pampai.assist.TranscribeChoiceActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val pending = PendingIntent.getActivity(context, CHOICE_ID, open, PendingIntent.FLAG_IMMUTABLE)
    val text = when (reason) {
      "price_confirm" -> "Conferma la spesa per la trascrizione in PampAI."
      else -> AiAssistTexts.transcription(reason, "it")
    }
    val notification = NotificationCompat.Builder(context, CHOICE_CHANNEL)
      .setSmallIcon(R.drawable.ic_stat_aria).setContentTitle(appLabel)
      .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
      .setAutoCancel(false).setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(pending).build()
    manager.notify(address.tag, CHOICE_ID, notification)
    return true
  }

  fun cancelChoice(context: Context, tag: String) {
    NotificationManagerCompat.from(context).cancel(tag, CHOICE_ID)
  }

  private fun canPost(context: Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return false
    return NotificationManagerCompat.from(context).areNotificationsEnabled()
  }
}
