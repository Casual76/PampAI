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
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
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
  fun intent(context: Context): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
    .setClassName(context, "dev.pampa.pampai.assist.TranscribeChoiceActivity")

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
    // L'accettazione è già in Room. Il periodico recupera un risveglio mancato.
    try {
      schedule(packageName, jobId, (atMillis - clock()).coerceAtLeast(0))
    } catch (e: Exception) {
      Log.w(TranscribeWorker.TAG, "risveglio da recuperare: ${e.javaClass.simpleName}")
    }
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
    try {
      retireOld(row)
      if (prefs.getString(key, null) == address.tag) return@synchronized
      val freePiece = row.reason == TranscribeChoices.UNCERTAIN && jobs.uncertainPieceIsFree(row)
      if (TranscribeNotifications.choice(context, address, labelOf(packageName), row.reason!!, freePiece)) {
        posted()
        check(prefs.edit().putString(key, address.tag).commit())
      }
    } catch (e: Exception) {
      Log.w(TranscribeWorker.TAG, "avviso da riconciliare: ${e.javaClass.simpleName}")
    }
  }

  /** notified del ponte indica una richiesta, non la riuscita della pubblicazione Android. */
  fun reconcile(): Long = synchronized(jobs) {
    val rows = jobs.all()
    val waiting = rows.filter { it.notified && ChoiceAddress.of(it) != null }
    // Il riscontro vale per tutta la decisione, anche dopo uno scarto o un riavvio.
    // activeNotifications serve solo a ritirare eventuali avvisi orfani.
    val manager = context.getSystemService(NotificationManager::class.java)
    val active = manager?.activeNotifications?.mapNotNull { it.tag }?.toSet().orEmpty()
    val tags = waiting.mapNotNull { ChoiceAddress.of(it)?.tag }.toSet()
    prefs.all.forEach { (key, tag) ->
      if (tag is String && tag !in tags) {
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

/** Fra due processi stimiamo solo un intervallo breve con entrambi gli estremi
 * interattivi, nello stesso avvio del telefono. L'uptime esclude il sonno profondo. */
class PampaiScreenTime(
  private val prefs: android.content.SharedPreferences,
  private val interactive: () -> Boolean,
  private val elapsed: () -> Long = SystemClock::elapsedRealtime,
  private val uptime: () -> Long = elapsed,
  private val boot: Int = 0,
) {
  private var last = elapsed()
  private var on = interactive()
  private var total = prefs.getLong(TOTAL, 0)

  init {
    if (on && prefs.getBoolean(ON, false) && boot >= 0 && prefs.getInt(BOOT, -1) == boot) {
      val gap = last - prefs.getLong(LAST, last)
      val up = uptime()
      val awake = up - prefs.getLong(UPTIME, up)
      total += minOf(gap, awake, MAX_GAP).coerceAtLeast(0)
    }
    save()
  }

  private fun save() {
    val edit = prefs.edit().putLong(TOTAL, total).putLong(LAST, last).putLong(UPTIME, uptime())
      .putBoolean(ON, on).putInt(BOOT, boot)
    // Il worker conferma il campione prima di restituire il processo al sistema.
    // Sul filo del ricevitore lasciamo ad Android la scrittura asincrona.
    if (Looper.myLooper() == Looper.getMainLooper()) edit.apply()
    else if (!edit.commit()) Log.w(TranscribeWorker.TAG, "tempo di schermo non salvato")
  }

  @Synchronized
  internal fun transition(active: Boolean): Long {
    val now = elapsed()
    if (on && now > last) total += now - last
    val changed = active != on || on && now != last
    last = now
    on = active
    if (changed) save()
    return total
  }

  @Synchronized fun millis(): Long = transition(interactive())

  internal companion object {
    private const val LAST = "elapsed"
    private const val UPTIME = "uptime"
    private const val BOOT = "boot"
    private const val ON = "on"
    private const val MAX_GAP = 15 * 60_000L
    const val TOTAL = "total"
    private var instance: PampaiScreenTime? = null

    @Synchronized fun forApp(context: Context): PampaiScreenTime = instance ?: PampaiScreenTime(
      context.getSharedPreferences("pampai-transcribe-screen", Context.MODE_PRIVATE),
      { context.getSystemService(PowerManager::class.java)?.isInteractive == true },
      uptime = SystemClock::uptimeMillis,
      boot = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1),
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
  fun choice(context: Context, address: ChoiceAddress, appLabel: String, reason: String, freePiece: Boolean): Boolean {
    ensureChannel(context, true)
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    if (!canPost(context) || manager.getNotificationChannel(CHOICE_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    val open = address.intent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val pending = PendingIntent.getActivity(context, CHOICE_ID, open, PendingIntent.FLAG_IMMUTABLE)
    val text = when {
      reason == TranscribeChoices.PRICE -> "Conferma la spesa per la trascrizione in PampAI."
      freePiece -> "Un pezzo è rimasto senza risposta. Scegli se saltarlo o riprovare."
      reason == "charge_unresolved" -> "Un’altra trascrizione attende una scelta per un pezzo senza risposta."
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
