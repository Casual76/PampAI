package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChoiceOutcome

/** R39 · Perche' una scelta di consenso non e' andata fino in fondo. [userMessage] e' la frase per la persona. */
sealed class ConsentChoiceException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause) {
  abstract val userMessage: String
}

/**
 * La scelta non e' salvata. Dalla R39 l'ospite non lancia piu' in questi casi: torna un esito, e chi lo ignora direbbe
 * «fatto» con il permesso rimasto com'era.
 */
class ConsentNotSavedException(val outcome: AiAssistChoiceOutcome) : ConsentChoiceException("CONSENT_NOT_SAVED_${outcome.name}") {
  override val userMessage: String
    get() = when (outcome) {
      AiAssistChoiceOutcome.NotReady -> "PampAI sta ancora aprendo i suoi archivi. Il permesso non è cambiato. Riprova tra poco."
      AiAssistChoiceOutcome.Stale -> "Il permesso è cambiato nel frattempo. Controllalo e riprova."
      else -> "PampAI non può salvare questo permesso."
    }
}

/** La scelta e' salvata e vale gia', ma la pulizia dei dati dell'app che la segue non e' finita. */
class ConsentCleanupException(cause: Throwable) : ConsentChoiceException("CONSENT_CLEANUP_INCOMPLETE", cause) {
  override val userMessage: String
    get() = "Il permesso è cambiato, ma la pulizia dei dati dell'app non è finita. Per completarla usa «Dimentica l'app»."
}

/** Passa solo se la scelta e' salvata, se no lancia [ConsentNotSavedException]. */
fun AiAssistChoiceOutcome.requireSaved() {
  if (this != AiAssistChoiceOutcome.Applied) throw ConsentNotSavedException(this)
}
