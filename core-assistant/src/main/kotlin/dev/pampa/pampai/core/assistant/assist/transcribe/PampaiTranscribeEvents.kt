package dev.pampa.pampai.core.assistant.assist.transcribe

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeEvents
import dev.pampa.pampai.core.assistant.R

/**
 * F12.pampai.5a · I collegamenti della trascrizione lunga con Android (`AiAssistTranscribeEvents`, P-36a):
 * - [enqueue]: il lavoro unico di WorkManager per il lavoro (KEEP), che chiama `runWorker` anche dopo la morte del processo;
 * - [bell]: il campanello all'app (`AiAssistTranscribeEvents.ring`, solo jobId e stato, col permesso signature);
 * - [notifyChoice]: **una** notifica per pausa con una scelta (P-36 § 7, C5), solo quando le scelte sono di PampAI (l'engine
 *   non la chiede con `ui.choices = app`): il nome dell'app e la frase della pausa, mai titolo, cartella o numeri;
 * - [screenMillis]: il contatore del solo tempo di schermo acceso ([PampaiScreenTime]).
 *
 * [confirmUri] resta quello dell'engine (`pampai://transcribe/confirm/<jobId>`): il foglio di PampAI trova il lavoro
 * dal suo id.
 */
class PampaiTranscribeEvents(
  private val context: Context,
  private val screen: PampaiScreenTime,
  private val labelOf: (String) -> String,
  private val reasonOf: (packageName: String, jobId: String) -> String?,
  private val schedule: (packageName: String, jobId: String, delayMillis: Long) -> Unit = { pkg, id, delay ->
    TranscribeWorker.enqueue(context, pkg, id, delay)
  },
  private val clock: () -> Long = System::currentTimeMillis,
) : AiAssistTranscribeEvents {

  override fun enqueue(packageName: String, jobId: String, atMillis: Long) {
    runCatching { schedule(packageName, jobId, (atMillis - clock()).coerceAtLeast(0)) }
  }

  override fun bell(packageName: String, jobId: String, state: String) {
    runCatching { AiAssistTranscribeEvents.ring(context, packageName, jobId, state) }
  }

  override fun notifyChoice(packageName: String, jobId: String) {
    val reason = runCatching { reasonOf(packageName, jobId) }.getOrNull() ?: return
    TranscribeNotifications.choice(context, packageName, jobId, labelOf(packageName), reason)
  }

  override fun screenMillis(): Long = screen.millis()
}

/**
 * Il tempo di schermo acceso, cumulativo e persistente (`SharedPreferences`), per la notifica di riserva dopo un'ora di
 * schermo acceso con una pausa non letta (P-36 § 7). Si accumula a campioni: fra due letture conta solo se lo schermo era
 * acceso a tutte e due, al piu' [MAX_STEP] per volta (un salto lungo non si sa com'e' andato); dopo un riavvio riparte
 * dal totale salvato.
 */
class PampaiScreenTime(
  private val prefs: android.content.SharedPreferences,
  private val interactive: () -> Boolean,
  private val elapsed: () -> Long = SystemClock::elapsedRealtime,
) {
  constructor(context: Context) : this(
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
    { context.getSystemService(PowerManager::class.java)?.isInteractive == true },
  )

  @Synchronized
  fun millis(): Long {
    val now = elapsed()
    val on = interactive()
    var total = prefs.getLong(TOTAL, 0)
    val last = prefs.getLong(LAST, -1)
    if (on && prefs.getBoolean(WAS_ON, false) && last in 0..now) total += minOf(now - last, MAX_STEP)
    prefs.edit().putLong(TOTAL, total).putLong(LAST, now).putBoolean(WAS_ON, on).apply()
    return total
  }

  internal companion object {
    const val PREFS = "pampai-transcribe-screen"
    const val TOTAL = "total"
    const val LAST = "last"
    const val WAS_ON = "on"
    const val MAX_STEP = 15L * 60_000
  }
}

/**
 * Le notifiche della trascrizione lunga, sul canale silenzioso «Trascrizioni»: quella del servizio in primo piano
 * («PampAI trascrive per <app>», la frase dell'engine) e quella di una pausa con una scelta. Nessun titolo della
 * registrazione, nessuna cartella, nessun numero.
 */
object TranscribeNotifications {
  const val CHANNEL_ID = "trascrizioni"
  const val FOREGROUND_ID = 7_316
  private const val CHOICE_BASE = 7_400

  fun ensureChannel(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) == null) {
      manager.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Trascrizioni", NotificationManager.IMPORTANCE_LOW).apply {
          description = "Le trascrizioni lunghe chieste dalle app Pampa."
          setSound(null, null)
          enableVibration(false)
        },
      )
    }
  }

  /** La notifica del servizio in primo piano: silenziosa, solo il nome dell'app. */
  fun foreground(context: Context, appLabel: String): Notification {
    ensureChannel(context)
    val text = context.getString(dev.antigravity.fluidengine.ai.bridge.R.string.fluid_assist_transcribe_foreground, appLabel)
    return NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_aria)
      .setContentTitle(text)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setProgress(0, 0, true)
      .build()
  }

  /** La notifica di una pausa con una scelta; il tocco apre il foglio di PampAI (`pampai://transcribe/confirm/<jobId>`). */
  fun choice(context: Context, packageName: String, jobId: String, appLabel: String, reason: String) {
    ensureChannel(context)
    val open = Intent(Intent.ACTION_VIEW, Uri.parse("pampai://transcribe/confirm/$jobId")).setPackage(context.packageName)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val pending = PendingIntent.getActivity(context, id(packageName, jobId), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_aria)
      .setContentTitle(appLabel)
      .setContentText(AiAssistTexts.transcription(reason, "it"))
      .setStyle(NotificationCompat.BigTextStyle().bigText(AiAssistTexts.transcription(reason, "it")))
      .setAutoCancel(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setContentIntent(pending)
      .build()
    post(context, id(packageName, jobId), notification)
  }

  fun cancelChoice(context: Context, packageName: String, jobId: String) {
    runCatching { NotificationManagerCompat.from(context).cancel(id(packageName, jobId)) }
  }

  fun id(packageName: String, jobId: String): Int = CHOICE_BASE + ("$packageName|$jobId".hashCode() and 0xFFFF)

  private fun canPost(context: Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return false
    return NotificationManagerCompat.from(context).areNotificationsEnabled()
  }

  @SuppressLint("MissingPermission")
  private fun post(context: Context, id: Int, notification: Notification) {
    if (!canPost(context)) return
    runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
  }
}
