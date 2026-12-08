package dev.pampa.pampai.assist

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationBroker
import dev.pampa.pampai.core.assistant.assist.AssistPendingConfirmation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * F12.pampai.4d (P-02) · La finestra del sì di PampAI **sopra l'app che chiede**: trasparente, fuori dai recenti, senza
 * storia, non esportata (la apre solo PampAI: [AndroidAssistConfirmationPresenter] o la sua notifica di ripiego).
 *
 * - Dall'`Intent` legge solo l'id e il gettone una tantum; la richiesta (il titolo e il dettaglio: per Pampa Mail
 *   l'azione, l'oggetto e i destinatari, AI-51) la prende dal broker dello stesso processo ([AssistConfirmationBroker.current]).
 *   Una richiesta che non c'e' piu', o un gettone sbagliato o gia' usato: si chiude subito senza mostrare niente.
 * - Quando si vede ([onResume]) lo dice al broker ([AssistConfirmationBroker.markShown]): la notifica di ripiego non parte.
 * - «Conferma» e' il sì, «Annulla» (e Indietro) il no; poi si chiude.
 * - Guarda [AssistConfirmationBroker.active]: se la richiesta e' decisa altrove (la notifica), scade o l'app la annulla, la
 *   finestra si chiude da sola. Chiudere la finestra senza rispondere (una rotazione, Home) non e' un no.
 */
class AssistConfirmActivity : Activity() {

  private var broker: AssistConfirmationBroker? = null
  private var request: AssistPendingConfirmation? = null
  private var token: String? = null
  private var dialog: AlertDialog? = null
  private var watcher: CoroutineScope? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val source = applicationContext as? AssistHostSource
    val id = runCatching { intent?.getLongExtra(EXTRA_ID, NO_ID) ?: NO_ID }.getOrDefault(NO_ID)
    val given = runCatching { intent?.getStringExtra(EXTRA_TOKEN) }.getOrNull()
    // Gli extra sono letti: l'Activity resta con un intent senza (il gettone non resta in giro).
    setIntent(Intent(intent?.action))
    val broker = source?.assistConfirmations()
    val found = if (broker != null && id > 0L && !given.isNullOrEmpty()) broker.current(id, given) else null
    if (broker == null || found == null || given == null) {
      finish()
      return
    }
    this.broker = broker
    this.request = found
    this.token = given
    show(found)
    watch(broker, found)
  }

  override fun onResume() {
    super.onResume()
    val broker = broker ?: return
    val request = request ?: return
    val token = token ?: return
    if (!broker.markShown(request.id, token)) close()
  }

  override fun onDestroy() {
    watcher?.cancel()
    watcher = null
    dialog?.setOnCancelListener(null)
    dialog?.setOnDismissListener(null)
    dialog?.dismiss()
    dialog = null
    super.onDestroy()
  }

  private fun show(request: AssistPendingConfirmation) {
    val message = listOfNotNull(request.title.takeIf { it.isNotBlank() }, request.detail?.takeIf { it.isNotBlank() })
      .joinToString("\n\n")
    dialog = AlertDialog.Builder(this)
      .setTitle("${request.appLabel}: conferma")
      .setMessage(message)
      .setCancelable(true)
      .setPositiveButton(CONFIRM) { _, _ -> answer(true) }
      .setNegativeButton(CANCEL) { _, _ -> answer(false) }
      .setOnCancelListener { answer(false) }
      .show()
  }

  /** Se la richiesta non e' piu' quella attiva (decisa dalla notifica, scaduta, annullata), la finestra se ne va. */
  private fun watch(broker: AssistConfirmationBroker, request: AssistPendingConfirmation) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    watcher = scope
    scope.launch {
      broker.active.collect { active -> if (active?.id != request.id) close() }
    }
  }

  private fun answer(confirmed: Boolean) {
    val broker = broker
    val request = request
    val token = token
    if (broker != null && request != null && token != null) broker.resolve(request.id, token, confirmed)
    close()
  }

  private fun close() {
    request = null
    token = null
    watcher?.cancel()
    watcher = null
    dialog?.setOnCancelListener(null)
    dialog?.dismiss()
    dialog = null
    if (!isFinishing) finish()
  }

  companion object {
    /** L'id della richiesta (un numero crescente, nessun testo). */
    const val EXTRA_ID = "dev.pampa.pampai.extra.ASSIST_CONFIRM_ID"

    /** Il gettone una tantum della richiesta. */
    const val EXTRA_TOKEN = "dev.pampa.pampai.extra.ASSIST_CONFIRM_TOKEN"

    const val CONFIRM = "Conferma"
    const val CANCEL = "Annulla"

    private const val NO_ID = -1L

    /** L'intent esplicito della finestra per la richiesta [id]: solo l'id e il gettone (SEC-35). */
    fun intent(context: Context, id: Long, token: String): Intent = Intent(context, AssistConfirmActivity::class.java)
      .setPackage(context.packageName)
      .putExtra(EXTRA_ID, id)
      .putExtra(EXTRA_TOKEN, token)
  }
}
