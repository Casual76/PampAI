package dev.pampa.pampai.assist

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.pampa.pampai.MainActivity
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs

/**
 * Dal pop-up sul telefono bloccato a una pagina di PampAI: chiede prima lo sblocco, e solo dopo apre [MainActivity] con gli
 * extra ricevuti. Lanciata da sola, `MainActivity` restava dietro lo schermo bloccato senza dirlo a nessuno.
 *
 * Trasparente, sopra lo schermo bloccato (`showWhenLocked`), non esportata: non mostra niente di suo. Senza lo sblocco non si
 * apre niente, e la bozza che il pop-up le aveva affidato si butta.
 *
 * Girare il telefono non la rifa' (`configChanges` nel Manifest): la richiesta in corso e la bozza restano quelle. Se Android
 * la ferma senza dire com'e' andata (schermo spento), quando torna davanti guarda da se': sbloccato apre, bloccato richiede.
 */
class SbloccaPrimaActivity : Activity() {
  /** Quante volte si e' chiesto lo sblocco: vale solo la risposta all'ultima. */
  private var richieste = 0
  private var fermata = false
  private val richiedi = Runnable { chiedi() }

  override fun onResume() {
    super.onResume()
    // Qui e non in onCreate: Android rifiuta la richiesta di un'Activity che non si vede ancora.
    if (richieste == 0 || getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true) return chiedi()
    // Un «no» gia' detto puo' arrivare un attimo dopo il ritorno: gli si lascia il tempo di chiudere.
    if (fermata) window.decorView.postDelayed(richiedi, ATTESA_RISPOSTA_MILLIS)
    fermata = false
  }

  override fun onPause() {
    window.decorView.removeCallbacks(richiedi)
    super.onPause()
  }

  override fun onStop() {
    fermata = true
    super.onStop()
  }

  private fun chiedi() {
    if (isFinishing) return
    val questa = ++richieste
    val keyguard = getSystemService(KeyguardManager::class.java)
    if (keyguard?.isKeyguardLocked != true) return apri()
    keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
      override fun onDismissSucceeded() = apri()
      override fun onDismissCancelled() = lascia(questa)
      override fun onDismissError() = lascia(questa)
    })
  }

  private fun apri() {
    if (isFinishing) return
    startActivity(Intent(this, MainActivity::class.java).addFlags(FLAGS).putExtras(intent.extras ?: Bundle.EMPTY))
    finish()
  }

  private fun lascia(richiesta: Int) {
    // Se Android l'ha rifatta, la bozza e' gia' di quella nuova.
    if (richiesta != richieste || isFinishing || isChangingConfigurations || isDestroyed) return
    intent.getStringExtra(DraftHandoffs.EXTRA)?.let(DraftHandoffs::discard)
    finish()
  }

  companion object {
    private const val ATTESA_RISPOSTA_MILLIS = 800L
    private const val FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP

    /** Lo stesso lancio di [verso] (`MainActivity` coi suoi extra), dopo lo sblocco. */
    fun intent(context: Context, verso: Intent): Intent =
      Intent(context, SbloccaPrimaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtras(verso.extras ?: Bundle.EMPTY)
  }
}
