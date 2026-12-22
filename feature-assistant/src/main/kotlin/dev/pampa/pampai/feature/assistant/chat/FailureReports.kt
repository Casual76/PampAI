package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureReport
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.Run

/**
 * Il resoconto di una risposta finita male, per il foglio «Dettagli» dell'engine
 * ([dev.antigravity.fluidengine.aiui.overlay.FluidFailureDetailsSheet]): dalla riga del run su disco
 * se c'e' (servizio, modello, codice HTTP, cosa ha detto il servizio, i servizi per cui e' passata) e
 * dallo stato `Failed` del runtime per il resto, nel mezzo secondo prima che la riga arrivi.
 *
 * Il resoconto in se' e' dell'engine; questo e' il pezzo che sa cos'e' un [Message] e un [Run] di Room.
 */
internal fun failureReportOf(message: Message, run: Run?, live: AssistantState?): FluidFailureReport {
  val failed = live as? AssistantState.Failed
  val detail = run?.failure
  val provider = detail?.provider ?: failed?.provider ?: run?.models?.lastOrNull()?.provider ?: run?.provider
  return FluidFailureReport(
    kind = message.failureKind ?: failed?.kind,
    provider = provider,
    model = run?.models?.lastOrNull { it.provider == provider }?.model ?: run?.chatModel,
    reason = detail?.reason ?: failed?.reason,
    httpCode = detail?.httpCode ?: failed?.error?.httpCode,
    providerMessage = detail?.message ?: failed?.error?.providerMessage,
    switches = run?.switches.orEmpty(),
    technical = run?.error,
  )
}

/**
 * Il messaggio del servizio com'e' (spesso in inglese, serve a chi lo cerca) e sotto, in italiano semplice, che cosa vuol dire.
 * Senza un messaggio, o se non si sa che cosa vuol dire, il resoconto resta com'era.
 */
internal fun FluidFailureReport.withMeaning(): FluidFailureReport {
  val said = providerMessage?.takeIf { it.isNotBlank() } ?: return this
  val meaning = failureMeaning(httpCode, kind) ?: return this
  return copy(providerMessage = "$said\nIn italiano: $meaning")
}

/** Dal codice del servizio, o dal tipo d'errore se il codice non dice niente. */
internal fun failureMeaning(httpCode: Int?, kind: FailureKind?): String? = when (httpCode) {
  401, 403 -> "la chiave non è valida o non ha il permesso."
  402 -> "il credito di questa chiave è finito."
  404 -> "il modello scelto non c'è più."
  408, 504 -> "il servizio ci ha messo troppo a rispondere."
  413 -> "la domanda è troppo lunga."
  429 -> "troppe richieste, il limite è stato raggiunto."
  in 500..599 -> "il servizio ha un problema, non dipende da te."
  else -> when (kind) {
    FailureKind.NO_KEYS, FailureKind.UNAUTHORIZED -> "la chiave manca o non è valida."
    FailureKind.RATE_LIMITED -> "troppe richieste, il limite è stato raggiunto."
    FailureKind.NETWORK -> "la connessione non funziona."
    FailureKind.TIMEOUT -> "il servizio ci ha messo troppo a rispondere."
    FailureKind.BLOCKED -> "i filtri del servizio hanno fermato la domanda."
    FailureKind.PROVIDER -> "il servizio non ha accettato la richiesta."
    FailureKind.MODEL_UNAVAILABLE -> "il modello scelto non c'è più."
    FailureKind.CONTEXT_TOO_LONG -> "la conversazione è troppo lunga."
    else -> null
  }
}
