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
 */
class SbloccaPrimaActivity : Activity() {
  private var chiesto = false

  override fun onResume() {
    super.onResume()
    // Qui e non in onCreate: Android rifiuta la richiesta di un'Activity che non si vede ancora.
    if (chiesto) return
    chiesto = true
    val keyguard = getSystemService(KeyguardManager::class.java)
    if (keyguard?.isKeyguardLocked != true) return apri()
    keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
      override fun onDismissSucceeded() = apri()
      override fun onDismissCancelled() = lascia()
      override fun onDismissError() = lascia()
    })
  }

  private fun apri() {
    if (isFinishing) return
    startActivity(Intent(this, MainActivity::class.java).addFlags(FLAGS).putExtras(intent.extras ?: Bundle.EMPTY))
    finish()
  }

  private fun lascia() {
    intent.getStringExtra(DraftHandoffs.EXTRA)?.let(DraftHandoffs::discard)
    finish()
  }

  companion object {
    private const val FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP

    /** Lo stesso lancio di [verso] (`MainActivity` coi suoi extra), dopo lo sblocco. */
    fun intent(context: Context, verso: Intent): Intent =
      Intent(context, SbloccaPrimaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtras(verso.extras ?: Bundle.EMPTY)
  }
}
