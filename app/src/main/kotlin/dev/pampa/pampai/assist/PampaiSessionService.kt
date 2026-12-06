package dev.pampa.pampai.assist

import android.content.Context
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/** Il sistema chiede una sessione nuova: la finestra di Aria sopra l'app corrente. */
class PampaiSessionService : VoiceInteractionSessionService() {
  /** PA-08: le parole in italiano anche su un telefono in un'altra lingua, sotto Android 13 (da li' in su lo fa la lingua dell'app). */
  override fun attachBaseContext(base: Context) {
    super.attachBaseContext(PampaiLanguage.wrap(base))
  }

  override fun onNewSession(args: Bundle?): VoiceInteractionSession = PampaiSession(this)
}
