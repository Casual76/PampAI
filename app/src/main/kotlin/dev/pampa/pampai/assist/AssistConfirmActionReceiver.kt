package dev.pampa.pampai.assist

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * F12.pampai.4d (P-02) · I tasti «Conferma» e «Annulla» della notifica di ripiego ([AndroidAssistConfirmationPresenter]):
 * non esportato (lo raggiungono solo i `PendingIntent` immutabili di PampAI). Con l'id e il gettone una tantum risolve la
 * richiesta nel broker ([dev.pampa.pampai.core.assistant.assist.AssistConfirmationBroker.resolve]); un id o un gettone
 * sbagliato, o una richiesta gia' chiusa, non fanno niente. Poi via la notifica.
 */
class AssistConfirmActionReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    val broker = (context.applicationContext as? AssistHostSource)?.assistConfirmations() ?: return
    val id = runCatching { intent?.getLongExtra(EXTRA_ID, NO_ID) ?: NO_ID }.getOrDefault(NO_ID)
    val token = runCatching { intent?.getStringExtra(EXTRA_TOKEN) }.getOrNull()
    val confirmed = runCatching { intent?.getBooleanExtra(EXTRA_CONFIRMED, false) ?: false }.getOrDefault(false)
    if (id <= 0L || token.isNullOrEmpty()) return
    val resolved = broker.resolve(id, token, confirmed)
    // Pulisce la notifica anche se era stantia (dopo riavvio/scadenza), mai se un gettone errato colpisce una attiva.
    if (resolved || broker.active.value?.id != id) {
      runCatching {
        context.getSystemService(NotificationManager::class.java)?.cancel(AndroidAssistConfirmationPresenter.notificationId(id))
      }
    }
  }

  companion object {
    const val EXTRA_ID = "dev.pampa.pampai.extra.ASSIST_CONFIRM_ID"
    const val EXTRA_TOKEN = "dev.pampa.pampai.extra.ASSIST_CONFIRM_TOKEN"
    const val EXTRA_CONFIRMED = "dev.pampa.pampai.extra.ASSIST_CONFIRMED"

    private const val NO_ID = -1L

    /** L'intent esplicito (classe e pacchetto di PampAI) di un tasto della notifica: id, gettone e scelta, nient'altro. */
    fun intent(context: Context, id: Long, token: String, confirmed: Boolean): Intent =
      Intent(context, AssistConfirmActionReceiver::class.java)
        .setPackage(context.packageName)
        .putExtra(EXTRA_ID, id)
        .putExtra(EXTRA_TOKEN, token)
        .putExtra(EXTRA_CONFIRMED, confirmed)
  }
}
