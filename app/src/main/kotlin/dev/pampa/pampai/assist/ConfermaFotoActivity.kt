package dev.pampa.pampai.assist

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.pampa.pampai.core.assistant.assist.foto.ConfermeFoto
import dev.pampa.pampai.core.assistant.assist.foto.DomandaFoto
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * F12.pampai.27a · Base comune delle due porte di conferma della modifica foto ([ConfermaFotoActivity] esterna P-113 e
 * [ConfermaFotoInternaActivity] interna).
 *
 * - **Aprire non autorizza mai la spesa**: solo il tocco esplicito sui tasti chiama [ConfermeFoto.rispondi].
 * - `filterTouchesWhenObscured = true` sul pulsante di conferma e sulla radice della finestra di dialogo.
 * - `setCanceledOnTouchOutside(false)`: un tocco fuori per errore non annulla; Indietro e «Annulla» sì (`false`).
 * - Rotazione: conserva la sessione (`onRetainNonConfigurationInstance`) senza rispondere `false` e senza richiamare
 *   `claimConfirmation`.
 * - Home / cambio app (`onStop` con `!isChangingConfigurations`): **non** risponde `false`; ripropone la notifica
 *   tramite [AvvisiFoto] (se le notifiche sono attive).
 * - Osserva [ConfermeFoto.attive]: a scadenza, revoca o chiusura altrove la finestra si chiude da sola.
 */
abstract class ConfermaFotoBaseActivity : Activity() {

  protected class SessioneTrattenuta(
    val gettone: String?,
    val app: String? = null,
    val opId: String? = null,
    val idIstanza: Long,
  )

  internal var idIstanza: Long = prossimaIstanza.incrementAndGet()
    private set
  protected val istanzaId: Long get() = idIstanza

  private var conferme: ConfermeFoto? = null
  private var avvisi: AvvisiFoto? = null
  protected var domanda: DomandaFoto? = null
  protected var attesaLavoro: Pair<String, String>? = null
  private var dialog: AlertDialog? = null
  private var scope: CoroutineScope? = null
  private var watcher: CoroutineScope? = null
  private var resumed = false

  @Suppress("DEPRECATION")
  override fun onRetainNonConfigurationInstance(): Any? {
    domanda?.let { return SessioneTrattenuta(gettone = it.gettone, app = it.app, opId = it.opId, idIstanza = idIstanza) }
    attesaLavoro?.let { (app, opId) -> return SessioneTrattenuta(gettone = null, app = app, opId = opId, idIstanza = idIstanza) }
    return null
  }

  @Suppress("DEPRECATION")
  protected fun trattenuta(): SessioneTrattenuta? = lastNonConfigurationInstance as? SessioneTrattenuta

  protected fun ripulisciIntent() {
    setIntent(Intent(intent?.action))
  }

  protected fun ripristina(source: AssistHostSource, sessione: SessioneTrattenuta): Boolean {
    // Mantiene la stessa identita' di finestra dopo rotazione: se la nuova istanza si ferma prima di onResume,
    // finestraNascosta / istanzaDistrutta liberano comunque finestraAttiva e ripropongono la notifica.
    idIstanza = sessione.idIstanza
    val gestore = source.photoConfirmations() ?: return false
    val presentatore = source.photoAlerts()
    sessione.gettone?.let { gettone ->
      val trovata = gestore.inAttesa(gettone) ?: return false
      aggancia(gestore, presentatore, trovata)
      return true
    }
    val app = sessione.app ?: return false
    val opId = sessione.opId ?: return false
    avviaAggancioLavoro(gestore, presentatore, app, opId)
    return true
  }

  protected fun avviaAggancioLavoro(
    gestore: ConfermeFoto,
    presentatore: AvvisiFoto?,
    app: String,
    opId: String,
  ) {
    this.conferme = gestore
    this.avvisi = presentatore
    this.attesaLavoro = app to opId
    gestore.reclamaFinestra(app, opId)
    gestore.inAttesaPerLavoro(app, opId)?.let { subito ->
      aggancia(gestore, presentatore, subito)
      return
    }
    val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    scope = s
    s.launch {
      val trovata = gestore.attendiPerLavoro(app, opId)
      if (isFinishing || isDestroyed) return@launch
      if (trovata == null) {
        gestore.liberaFinestra(app, opId)
        attesaLavoro = null
        finish()
      } else {
        aggancia(gestore, presentatore, trovata)
        if (resumed) {
          val presentatoreAttivo = avvisi
          if (presentatoreAttivo != null && !presentatoreAttivo.finestraVisibile(trovata.gettone, istanzaId, ::chiudiDaAvvisi)) {
            chiudi()
          } else if (dialog == null) {
            mostraDialogo(trovata)
          }
        } else {
          // Finestra gia' in pausa (es. un'altra finestra trasparente e' sopra): mai impilare un secondo dialogo.
          gestore.liberaFinestra(app, opId)
        }
      }
    }
  }

  protected fun aggancia(gestore: ConfermeFoto, presentatore: AvvisiFoto?, trovata: DomandaFoto) {
    this.conferme = gestore
    this.avvisi = presentatore
    this.domanda = trovata
    this.attesaLavoro = null
    window?.decorView?.filterTouchesWhenObscured = true
    osserva(gestore, trovata)
  }

  override fun onResume() {
    super.onResume()
    resumed = true
    val gestore = conferme ?: return
    val attiva = domanda ?: return
    if (gestore.inAttesa(attiva.gettone) == null) {
      chiudi()
    } else {
      val presentatore = avvisi
      if (presentatore != null && !presentatore.finestraVisibile(attiva.gettone, istanzaId, ::chiudiDaAvvisi)) {
        chiudi()
      } else if (dialog == null) {
        mostraDialogo(attiva)
      }
    }
  }

  override fun onPause() {
    resumed = false
    super.onPause()
  }

  override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) {
      domanda?.let { avvisi?.finestraNascosta(it.gettone, istanzaId) }
      attesaLavoro?.let { (app, opId) ->
        conferme?.liberaFinestra(app, opId)
        attesaLavoro = null
        scope?.cancel()
        scope = null
        if (!isFinishing) finish()
      }
    }
  }

  override fun onDestroy() {
    scope?.cancel()
    scope = null
    watcher?.cancel()
    watcher = null
    if (isChangingConfigurations) {
      avvisi?.staccaCallback(istanzaId)
    } else {
      avvisi?.istanzaDistrutta(istanzaId)
      attesaLavoro?.let { (app, opId) -> conferme?.liberaFinestra(app, opId) }
    }
    dialog?.setOnCancelListener(null)
    dialog?.setOnDismissListener(null)
    dialog?.dismiss()
    dialog = null
    super.onDestroy()
  }

  private fun chiudiDaAvvisi() {
    runOnUiThread { chiudi() }
  }

  private fun mostraDialogo(domanda: DomandaFoto) {
    val shown = AlertDialog.Builder(this)
      .setTitle(domanda.nomeApp)
      .setMessage(NotificheFoto.messaggioConferma(domanda))
      .setCancelable(true)
      .setPositiveButton(NotificheFoto.testoConferma(domanda)) { _, _ -> rispondi(true) }
      .setNegativeButton(NotificheFoto.TASTO_ANNULLA) { _, _ -> rispondi(false) }
      .setOnCancelListener { rispondi(false) }
      .create()
    shown.setCanceledOnTouchOutside(false)
    shown.show()
    shown.window?.decorView?.filterTouchesWhenObscured = true
    shown.getButton(AlertDialog.BUTTON_POSITIVE)?.filterTouchesWhenObscured = true
    shown.getButton(AlertDialog.BUTTON_NEGATIVE)?.filterTouchesWhenObscured = true
    dialog = shown
  }

  private fun osserva(gestore: ConfermeFoto, attesa: DomandaFoto) {
    watcher?.cancel()
    val w = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    watcher = w
    w.launch {
      gestore.attive.collect { mappa ->
        if (attesa.gettone !in mappa) chiudi()
      }
    }
  }

  private fun rispondi(si: Boolean) {
    val gestore = conferme
    val attiva = domanda
    domanda = null
    if (gestore != null && attiva != null) {
      gestore.rispondi(attiva.gettone, si)
    }
    chiudi()
  }

  private fun chiudi() {
    domanda = null
    attesaLavoro = null
    scope?.cancel()
    scope = null
    watcher?.cancel()
    watcher = null
    dialog?.setOnCancelListener(null)
    dialog?.dismiss()
    dialog = null
    if (!isFinishing) finish()
  }

  companion object {
    private val prossimaIstanza = AtomicLong()
  }
}

/**
 * F12.pampai.27a · Porta esterna P-113 (`exported="true"`): `ACTION_VIEW` su `pampai://image-edit/confirm/<gettone>`.
 * Non `singleTask` (Android deve passare `callingPackage`).
 *
 * Verifica **prima di qualsiasi extra** `AiAssistConsent.callerOf(this, policy)` e poi `edits.claimConfirmation(caller, uri)`.
 * Non accetta mai extra o gettoni interni. Ogni chiamata non verificata, URI malformato, scaduto, gia' usato o di
 * un'altra app chiude subito senza mostrare nulla e senza disturbare un'attesa legittima in corso.
 */
class ConfermaFotoActivity : ConfermaFotoBaseActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val source = applicationContext as? AssistHostSource
    if (source == null) {
      ripulisciIntent()
      finish()
      return
    }
    trattenuta()?.let { sessione ->
      ripulisciIntent()
      if (!ripristina(source, sessione)) finish()
      return
    }
    // Prima di leggere qualsiasi dato: azione attesa e identita' reale del chiamante dal sistema.
    val azione = intent?.action
    val policy = source.consentPolicy()
    val caller = if (azione == Intent.ACTION_VIEW) AiAssistConsent.callerOf(this, policy) else null
    val valido = caller != null && policy.entryFor(caller) != null
    val uri = if (valido) intent?.dataString else null
    // Mai leggere extra dalla porta esportata; li azzeriamo subito.
    ripulisciIntent()
    if (!valido || uri.isNullOrEmpty()) {
      finish()
      return
    }
    val edits = source.photoEditHost()
    val gestore = source.photoConfirmations()
    if (edits == null || gestore == null) {
      finish()
      return
    }
    val opId = edits.claimConfirmation(caller!!, uri)
    if (opId == null) {
      finish()
      return
    }
    avviaAggancioLavoro(gestore, source.photoAlerts(), caller, opId)
  }
}

/**
 * F12.pampai.27a · Porta interna (`exported="false"`): aperta solo da [AvvisiFoto] e dal `PendingIntent` della
 * notifica, col solo `gettone` casuale monouso (mai `opId`, foto o istruzione negli `Intent`/`PendingIntent`).
 */
class ConfermaFotoInternaActivity : ConfermaFotoBaseActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val source = applicationContext as? AssistHostSource
    if (source == null) {
      ripulisciIntent()
      finish()
      return
    }
    trattenuta()?.let { sessione ->
      ripulisciIntent()
      if (!ripristina(source, sessione)) finish()
      return
    }
    val gettone = runCatching { intent?.getStringExtra(EXTRA_GETTONE) }.getOrNull()
    ripulisciIntent()
    val gestore = source.photoConfirmations()
    val trovata = if (gestore != null && !gettone.isNullOrEmpty()) gestore.inAttesa(gettone) else null
    if (gestore == null || trovata == null) {
      finish()
      return
    }
    aggancia(gestore, source.photoAlerts(), trovata)
  }

  companion object {
    const val EXTRA_GETTONE = "dev.pampa.pampai.extra.FOTO_CONFERMA_GETTONE"

    fun intent(context: Context, gettone: String): Intent =
      Intent(context, ConfermaFotoInternaActivity::class.java)
        .setPackage(context.packageName)
        .putExtra(EXTRA_GETTONE, gettone)
  }
}
