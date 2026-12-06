package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager

/**
 * Il microfono per la voce di Aria (PA-04). Dalla 4.0 l'engine non dichiara piu' `RECORD_AUDIO`: lo dichiara PampAI nel suo
 * manifest (`app/src/main/AndroidManifest.xml`), e qui ci sono le due cose che servono alla voce.
 *
 * - In chat il tasto della voce chiede il permesso (`AssistantComposer`); un «no» lascia la bozza com'e' e lo dice ([DENIED]).
 * - Nell'overlay della sessione il permesso non si puo' chiedere (non c'e' un'Activity): la voce senza permesso non parte, e
 *   l'overlay dice dove darlo ([DENIED_SESSION]).
 */
object Microphone {
  /** In chat, dopo un «no» alla richiesta del permesso. */
  const val DENIED = "Senza il microfono Aria non ti sente: puoi consentirlo in Impostazioni › Voce e assistente, o scrivere la domanda."

  /** Nell'overlay, senza permesso: li' non si puo' chiedere. */
  const val DENIED_SESSION = "Senza il microfono Aria non ti sente: apri PampAI e consentilo in Impostazioni › Voce e assistente, o scrivi la domanda."

  fun granted(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
}
