package dev.pampa.pampai.assist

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
 * - «Conferma» e' il sì, «Annulla» (e Indietro, e il tocco fuori) il no; poi si chiude. Per un'azione che non si puo'
 *   annullare ([AzioniIrreversibili]) «Conferma» ha il colore delle azioni che cancellano.
 * - Guarda [AssistConfirmationBroker.active]: se la richiesta e' decisa altrove (la notifica), scade o l'app la annulla, la
 *   finestra si chiude da sola. Chiudere la finestra senza rispondere (una rotazione, Home) non e' un no.
 */
class AssistConfirmActivity : FinestraActivity() {

  private var broker: AssistConfirmationBroker? = null
  private var request: AssistPendingConfirmation? = null
  private var token: String? = null
  private var watcher: CoroutineScope? = null

  private class Retained(val id: Long, val token: String)

  @Suppress("OVERRIDE_DEPRECATION")
  override fun onRetainCustomNonConfigurationInstance(): Any? {
    val r = request ?: return null
    val t = token ?: return null
    return Retained(r.id, t)
  }

  @Suppress("DEPRECATION")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val source = applicationContext as? AssistHostSource
    val retained = lastCustomNonConfigurationInstance as? Retained
    val id = retained?.id ?: runCatching { intent?.getLongExtra(EXTRA_ID, NO_ID) ?: NO_ID }.getOrDefault(NO_ID)
    val given = retained?.token ?: runCatching { intent?.getStringExtra(EXTRA_TOKEN) }.getOrNull()
    // Ripulisce gli extra sull'istanza corrente dell'Activity (i dati per una rotazione restano solo in memoria in Retained).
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

  override fun onStop() {
    super.onStop()
    // N-3: se la persona preme Home o cambia app senza rispondere (e `noHistory` chiude l'Activity), riapre la notifica
    // di ripiego cosi' puo' comunque rispondere senza attendere 60 s a schermo vuoto. Su rotazione non parte.
    if (!isChangingConfigurations) {
      val broker = broker
      val request = request
      val token = token
      if (broker != null && request != null && token != null) {
        broker.reopenFallback(request.id, token)
      }
    }
  }

  override fun onDestroy() {
    watcher?.cancel()
    watcher = null
    super.onDestroy()
  }

  private fun show(request: AssistPendingConfirmation) {
    val message = listOfNotNull(request.title.takeIf { it.isNotBlank() }, request.detail?.takeIf { it.isNotBlank() })
      .joinToString("\n\n")
    mostra(
      Finestra(
        titolo = "${request.appLabel}: conferma",
        messaggio = message,
        tasti = listOf(
          Finestra.Tasto(CANCEL) { answer(false) },
          Finestra.Tasto(CONFIRM, irreversibile = AzioniIrreversibili.contiene(request.toolName)) { answer(true) },
        ),
        chiudi = { answer(false) },
      ),
    )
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
    togli()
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

/**
 * Le azioni di un'altra app che non si possono annullare, dal nome dello strumento: il catalogo dell'app non lo dichiara. Nel
 * dubbio si': un tasto rosso in piu' non fa danni, un'azione definitiva col tasto di sempre si'.
 */
internal object AzioniIrreversibili {
  private val definitive = setOf(
    "elimina", "rimuovi", "cancella", "svuota", "invia", "manda", "inoltra", "spedisci", "rispondi", "pubblica", "paga", "compra",
  )
  private val annullabili = setOf(
    "crea", "bozza", "prepara", "archivia", "aggiungi", "salva", "segna", "sposta", "etichetta", "rinomina", "create", "append", "rename",
  )

  fun contiene(strumento: String): Boolean {
    val parole = strumento.lowercase().split('_')
    return parole.any { it in definitive } || parole.none { it in annullabili }
  }
}
