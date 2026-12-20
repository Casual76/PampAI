package dev.pampa.pampai.core.assistant.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.pampa.pampai.core.assistant.R
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.pampa.pampai.core.assistant.runtime.ExecutionResult
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.voice.PlainText
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Le due notifiche di Aria: quella di avanzamento, che tiene vivo il service e dice cosa sta
 * facendo, sul canale «Aria» sempre muto, e quella della risposta, che compare solo se l'app non e' davanti e riapre la
 * conversazione. F12.pampai.6d (Alessio, 17/12): la risposta sta su un canale suo e si fa sentire se si e' via da un po'.
 */
@Singleton
class AssistantNotifications @Inject constructor(
  @ApplicationContext private val context: Context,
  /** F12.pampai.20b · «Notifiche delle risposte» ([dev.pampa.pampai.core.assistant.settings.PampaiSettings.replyNotifications]). */
  private val settings: dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore,
) {

  private val manager: NotificationManager? get() = context.getSystemService(NotificationManager::class.java)

  fun ensureChannel() {
    val manager = manager ?: return
    // Chi aveva spento «Aria» in Android aveva spento anche le risposte: il canale nuovo nasce spento.
    val off = manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
    // Su un canale che c'e' gia' Android aggiorna solo nome e descrizione.
    manager.createNotificationChannel(
      NotificationChannel(CHANNEL_ID, "Aria", NotificationManager.IMPORTANCE_LOW).apply { description = "Avanzamento di Aria." },
    )
    if (manager.getNotificationChannel(REPLIES_CHANNEL_ID) == null) {
      manager.createNotificationChannel(
        NotificationChannel(
          REPLIES_CHANNEL_ID, "Risposte di Aria",
          if (off) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = "Quando Aria ha risposto o si è fermata. Suona solo se sei via da un po'." },
      )
    }
  }

  /** Da quando PampAI non è a schermo. Null mentre lo è, o se in questo processo non lo è mai stata. */
  private var leftAt: Long? = null
  private var soundAt: Long? = null

  /** Lo dice il runtime. Ripetere lo stesso stato non fa ripartire il conto. */
  @Synchronized
  fun appVisible(visible: Boolean) {
    leftAt = if (visible) null else leftAt ?: SystemClock.elapsedRealtime()
    // Tornati in PampAI, la pausa fra due suoni non serve più: un'uscita nuova riparte da capo.
    if (visible) soundAt = null
  }

  /** Vero se la risposta si fa sentire: si è via da almeno [SOUND_AFTER_MS] e non ha suonato un'altra da poco. */
  @Synchronized
  private fun takeSound(): Boolean {
    val now = SystemClock.elapsedRealtime()
    if (now - (leftAt ?: return false) < SOUND_AFTER_MS || soundAt.let { it != null && now - it < SOUND_GAP_MS }) return false
    soundAt = now
    return true
  }

  fun progress(count: Int): Notification {
    val status = if (count == 1) "Rispondo in una chat" else "Rispondo in $count chat"
    ensureChannel()
    val stop = PendingIntent.getService(
      context, 1,
      Intent(context, AssistantForegroundService::class.java).setAction(AssistantForegroundService.ACTION_STOP),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_aria)
      .setContentTitle("Aria")
      .setContentText(status)
      .setStyle(NotificationCompat.BigTextStyle().bigText(status))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setProgress(0, 0, true)
      .addAction(0, "Ferma tutto", stop)
      .setContentIntent(openConversation(null))
      .build()
  }

  /** L'unico punto che chiama `notify`: il controllo del permesso sta qui, e lint lo vede qui. */
  @SuppressLint("MissingPermission")
  private fun post(id: Int, notification: Notification, tag: String? = null) {
    if (!allowed(context)) return
    runCatching { NotificationManagerCompat.from(context).notify(tag, id, notification) }
  }

  fun updateProgress(count: Int) = post(PROGRESS_ID, progress(count))

  /**
   * La notifica della risposta, con l'app in secondo piano. F12.pampai.20b: spenta «Notifiche delle risposte» (dalle
   * impostazioni o da `imposta`), non compare; la notifica di avanzamento del service resta.
   * [sound] falso: una domanda del pop-up, che può essere ancora a schermo.
   */
  suspend fun showResult(result: ExecutionResult, sound: Boolean = true) {
    if (result.cancelled) return
    if (runCatching { settings.current().replyNotifications }.getOrDefault(true).not()) return
    ensureChannel()
    // C3: la stessa frase della chat, dalla stessa tabella (AriaFailures), col servizio e l'attesa del risultato.
    val text = result.answer?.let { firstLines(PlainText.of(it)) } ?: resultFailureText(result)
    val notification = NotificationCompat.Builder(context, REPLIES_CHANNEL_ID)
      .setSilent(!sound || !takeSound())
      .setSmallIcon(R.drawable.ic_stat_aria)
      .setContentTitle(if (result.answer != null) "Aria ha risposto" else "Aria si è fermata")
      .setContentText(text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text).also { style ->
        if (result.conversationId > 0) style.setSummaryText(result.question.take(80))
      })
      .setAutoCancel(true)
      .setContentIntent(openConversation(result.conversationId))
      .setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .build()
    post(RESULT_ID, notification, tag = resultTag(result.conversationId))
  }

  /**
   * Una domanda che non e' potuta partire (il service in primo piano non si avvia con l'app in
   * secondo piano, per esempio dopo una trascrizione finita tardi): la si dice, con la domanda,
   * cosi' non sparisce in silenzio. Il tocco riapre l'app. Se la domanda resta come bolla nella chat [chat], il tocco porta lì, e la
   * notifica se ne va come quella di una risposta.
   */
  fun showNotStarted(question: String, sound: Boolean = true, chat: Long? = null) {
    ensureChannel()
    val then = if (chat != null) "È rimasta nella chat: tocca Riprova quando vuoi. Se non la trovi, chiedimelo di nuovo." else "Non sono riuscita a partire: riapri Aria e chiedimelo di nuovo."
    val text = "«${question.take(200)}»\n$then"
    val notification = NotificationCompat.Builder(context, REPLIES_CHANNEL_ID)
      .setSilent(!sound || !takeSound())
      .setSmallIcon(R.drawable.ic_stat_aria)
      .setContentTitle("La domanda non è partita")
      .setContentText(question.take(80))
      .setStyle(NotificationCompat.BigTextStyle().bigText(text))
      .setAutoCancel(true)
      .setContentIntent(openConversation(chat))
      .setCategory(NotificationCompat.CATEGORY_ERROR)
      .build()
    post(RESULT_ID, notification, tag = chat?.let(::resultTag))
  }

  /** La chat è aperta: la sua notifica non serve più. */
  fun cancelResult(conversationId: Long) {
    runCatching { NotificationManagerCompat.from(context).cancel(resultTag(conversationId), RESULT_ID) }
  }

  private fun resultTag(conversationId: Long) = "chat-$conversationId"

  fun cancelProgress() {
    runCatching { NotificationManagerCompat.from(context).cancel(PROGRESS_ID) }
  }

  private fun firstLines(answer: String): String = answer.lineSequence().filter { it.isNotBlank() }.take(4).joinToString("\n").take(400)

  private fun openConversation(conversationId: Long?): PendingIntent? {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    if (conversationId != null) launch.putExtra(EXTRA_CONVERSATION, conversationId)
    return PendingIntent.getActivity(context, (conversationId ?: 0L).toInt() + 100, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  }

  companion object {
    const val CHANNEL_ID = "aria"
    const val REPLIES_CHANNEL_ID = "aria_risposte"

    /** Prima di questo tempo dall'uscita la risposta arriva in silenzio. */
    internal const val SOUND_AFTER_MS = 20_000L

    /** Più risposte insieme suonano una volta sola. */
    internal const val SOUND_GAP_MS = 30_000L
    const val PROGRESS_ID = 4101
    const val RESULT_ID = 4102

    /** Le notifiche di PampAI sono accese: il permesso di Android 13 c'è e l'app non è stata silenziata. */
    fun allowed(context: Context): Boolean {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
      ) return false
      return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Gli avvisi delle risposte arrivano davvero: in Android si può spegnere anche solo il loro canale. Prima che nasca vale «Aria». */
    fun delivered(context: Context): Boolean {
      val manager = context.getSystemService(NotificationManager::class.java)
      val channel = manager?.getNotificationChannel(REPLIES_CHANNEL_ID) ?: manager?.getNotificationChannel(CHANNEL_ID)
      return allowed(context) && channel?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** La frase del risultato di una domanda fallita: la stessa della chat per lo stesso errore (C3). */
    fun resultFailureText(result: ExecutionResult): String =
      AriaFailures.text(result.ariaFailure() ?: AriaFailures.classify(FailureKind.UNKNOWN))

    /** L'extra con cui una notifica (o una scorciatoia) chiede di aprire una conversazione. */
    const val EXTRA_CONVERSATION = "dev.pampa.pampai.extra.CONVERSATION"

    /** Le frasi di stato per i gruppi locali; le app collegate portano le loro `statusKey`, che qui hanno una frase generica. */
    fun statusFor(key: String, tier: ModelTier): String {
      val base = when (key) {
        "thinking" -> if (tier == ModelTier.DEEP) "Analizzo con calma…" else "Penso…"
        "more_tools" -> "Mi serve dell'altro…"
        "deep_model" -> "Passo al modello più capace…"
        PampaiGroup.ARIA.statusKey -> "Guardo fra le mie cose…"
        PampaiGroup.OROLOGIO.statusKey -> "Sistemo l'orologio…"
        PampaiGroup.PROMEMORIA.statusKey -> "Segno il promemoria…"
        PampaiGroup.CALENDARIO.statusKey -> "Guardo il calendario…"
        PampaiGroup.CONTATTI.statusKey -> "Cerco fra i contatti…"
        PampaiGroup.NOTIFICHE.statusKey -> "Leggo le notifiche…"
        PampaiGroup.SISTEMA.statusKey -> "Tocco il telefono…"
        PampaiGroup.APRI.statusKey -> "Apro…"
        PampaiGroup.INFO.statusKey -> "Controllo il telefono…"
        PampaiGroup.WEB.statusKey -> "Cerco sul web…"
        PampaiGroup.CALCOLO.statusKey -> "Faccio i conti…"
        PampaiGroup.SCHERMO.statusKey -> "Guardo lo schermo…"
        PampaiGroup.RIPRODUZIONE.statusKey, PampaiGroup.LIBRERIA.statusKey -> "Parlo con Fluidify…"
        "grades" -> "Guardo i voti…"
        "agenda", "day" -> "Guardo l'agenda…"
        "lessons" -> "Guardo l'orario…"
        "board" -> "Leggo la bacheca…"
        "absences" -> "Controllo le assenze…"
        "stats" -> "Faccio i conti…"
        "materials" -> "Cerco fra i materiali…"
        "hourly", "daily", "nowcast", "precip", "air", "sky", "providers", "alerts" -> "Guardo il meteo…"
        "schedule", "live", "journey", "places", "routines" -> "Guardo i bus…"
        "store" -> "Guardo lo store…"
        "convert" -> "Converto…"
        else -> if (key == "app") "Agisco nell'app…" else "Uso gli strumenti…"
      }
      return if (tier == ModelTier.DEEP && key != "thinking") "$base (modello profondo)" else base
    }
  }
}
