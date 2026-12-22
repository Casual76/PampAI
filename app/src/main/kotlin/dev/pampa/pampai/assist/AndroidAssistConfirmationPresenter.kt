package dev.pampa.pampai.assist

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.pampa.pampai.R
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationPresenter
import dev.pampa.pampai.core.assistant.assist.AssistPendingConfirmation
import dev.pampa.pampai.core.assistant.assist.texts.TestoDiAltri

/**
 * F12.pampai.4d (P-02, scelta UX di Alessio dell'8/12, opzione 1) · Come PampAI mostra il sì di una scrittura confermata
 * chiesta da un'altra app:
 * - [present]: la finestra trasparente di PampAI **sopra l'app che chiede** ([AssistConfirmActivity]), come il foglio del
 *   consenso. L'Activity dice da se' al broker quando si vede (`markShown`);
 * - [showFallbackNotification]: se Android blocca l'avvio dallo sfondo (BAL) e la finestra non si vede in tempo, una
 *   notifica ad alta priorita' sul canale [CHANNEL_ID] con «Conferma» e «Annulla» (e il tocco che apre la finestra);
 * - [dismiss]: via la notifica (la finestra si chiude da sola guardando `active` del broker).
 *
 * SEC-35: negli `Intent` (anche quelli dei `PendingIntent`) solo l'id e il gettone una tantum; il titolo e il dettaglio
 * (per Pampa Mail l'oggetto e i destinatari) li legge la finestra dal broker, nello stesso processo. Nessun log. Niente
 * che manchi (il permesso delle notifiche, un'Activity bloccata) fa cadere PampAI.
 */
class AndroidAssistConfirmationPresenter(context: Context) : AssistConfirmationPresenter {

  private val context: Context = context.applicationContext ?: context

  override fun present(request: AssistPendingConfirmation, onShown: () -> Unit) {
    val intent = AssistConfirmActivity.intent(context, request.id, request.token)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    runCatching { context.startActivity(intent) }
  }

  override fun notificationsEnabled(): Boolean =
    runCatching { context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != false }.getOrDefault(true)

  override fun showFallbackNotification(request: AssistPendingConfirmation) {
    runCatching {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      ensureChannel(manager)
      val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      val open = PendingIntent.getActivity(
        context,
        requestCode(request.id, SLOT_OPEN),
        AssistConfirmActivity.intent(context, request.id, request.token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        flags,
      )
      val confirm = PendingIntent.getBroadcast(
        context,
        requestCode(request.id, SLOT_CONFIRM),
        AssistConfirmActionReceiver.intent(context, request.id, request.token, confirmed = true),
        flags,
      )
      val cancel = PendingIntent.getBroadcast(
        context,
        requestCode(request.id, SLOT_CANCEL),
        AssistConfirmActionReceiver.intent(context, request.id, request.token, confirmed = false),
        flags,
      )
      val dismissed = PendingIntent.getBroadcast(
        context,
        requestCode(request.id, SLOT_DISMISS),
        AssistConfirmActionReceiver.intent(context, request.id, request.token, confirmed = false),
        flags,
      )
      val action = TestoDiAltri.di(request.title)
      val details = TestoDiAltri.di(request.detail.orEmpty())
      val warning = TestoDiAltri.AVVISO_NASCOSTI.takeIf { action.nascosti || details.nascosti }
      val title = "${request.appLabel}: ${action.testo}"
      val detail = details.testo.ifEmpty { null }
      // Sullo schermo bloccato solo la versione pubblica: niente oggetto ne' destinatari di una mail.
      val public = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_tile_aria)
        .setContentTitle(PUBLIC_TITLE)
        .setContentText(request.appLabel)
        .build()
      val builder = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_tile_aria)
        .setContentTitle(title)
        .setContentText(detail ?: TAP_TO_ANSWER)
        .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(warning, action.testo, detail).joinToString("\n")))
        .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(public)
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(open)
        .setDeleteIntent(dismissed)
        .addAction(0, CONFIRM_LABEL, confirm)
        .addAction(0, CANCEL_LABEL, cancel)
      manager.notify(notificationId(request.id), builder.build())
    }
  }

  override fun dismiss(request: AssistPendingConfirmation) {
    runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(request.id)) }
  }

  /** Il canale (Android O e oltre: `minSdk` di PampAI e' 29), creato una volta. */
  private fun ensureChannel(manager: NotificationManager) {
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
    val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
      description = CHANNEL_DESCRIPTION
      lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
    }
    manager.createNotificationChannel(channel)
  }

  companion object {
    /** Il canale delle conferme delle altre app: alta importanza (heads-up). */
    const val CHANNEL_ID = "pampai_assist_confirm"
    const val CHANNEL_NAME = "Conferme dalle app"
    private const val CHANNEL_DESCRIPTION = "Il sì che un'altra app chiede ad Aria prima di scrivere qualcosa"

    const val CONFIRM_LABEL = "Conferma"
    const val CANCEL_LABEL = "Annulla"
    private const val PUBLIC_TITLE = "Aria chiede una conferma"
    private const val TAP_TO_ANSWER = "Tocca per confermare o annullare"

    /** Gli id delle notifiche delle conferme (lontani da quelli dei promemoria e del servizio in primo piano). */
    private const val NOTIFICATION_BASE = 0x4D_0000
    private const val SLOT_OPEN = 0
    private const val SLOT_CONFIRM = 1
    private const val SLOT_CANCEL = 2
    private const val SLOT_DISMISS = 3

    /** L'id della notifica della conferma [id]. */
    fun notificationId(id: Long): Int = NOTIFICATION_BASE + (id and 0xFFFF).toInt()

    /** Quattro `PendingIntent` diversi per conferma (apri, sì, no, swipe-dismiss): mai riusati fra conferme vicine. */
    private fun requestCode(id: Long, slot: Int): Int = ((id and 0x0FFF_FFFF).toInt() * 4) + slot
  }
}
