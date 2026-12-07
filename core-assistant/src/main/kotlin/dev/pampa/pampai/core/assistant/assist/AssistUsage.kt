package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.orchestrator.AiUsageEvent
import dev.antigravity.fluidengine.ai.orchestrator.AiUsageSink
import dev.pampa.pampai.core.assistant.db.UsageEventDao
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.usage.CostTable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * F12.pampai.4a1 · I consumi delle domande delle app (`usage_events`), **solo numeri**: il fornitore, il modello, i
 * gettoni, il costo stimato, la durata e, per un errore, un codice di categoria ([code]) e mai la frase del fornitore.
 * Nessuna conversazione (`conversationId` null). Con `history = none` ([sink] con `record` falso) non si scrive
 * **niente**: la spesa resta contata dal coordinatore della spesa (le sue righe non hanno testo), il registro dei consumi
 * no.
 */
class AssistUsage(private val dao: UsageEventDao) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  fun sink(callerApp: String? = null, record: Boolean = true): AiUsageSink = AiUsageSink { event ->
    if (record) write(event, callerApp)
  }

  private fun write(event: AiUsageEvent, callerApp: String?) {
    scope.launch {
      try {
        dao.insert(
          UsageEventEntity(
            atMillis = event.atMillis,
            provider = event.provider.id,
            model = event.model,
            kind = event.tier.name,
            promptTokens = event.usage?.promptTokens,
            completionTokens = event.usage?.completionTokens,
            costUsd = event.usage?.costUsd ?: CostTable.estimate(event.provider, event.model, event.usage),
            durationMillis = event.durationMillis,
            conversationId = null,
            error = event.error?.let { code(it) },
            rateLimited = event.rateLimited,
            remainingRequests = event.rateLimit.remainingRequests,
            remainingTokens = event.rateLimit.remainingTokens,
            callerApp = callerApp,
          ),
        )
      } catch (e: CancellationException) {
        throw e
      } catch (ignored: Throwable) {
        // Un consumo non scritto non ferma la domanda, e la sua diagnostica non serve a nessuno.
      }
    }
  }

  companion object {
    /** Il codice di un errore del fornitore: la categoria, mai il messaggio (che puo' ripetere la domanda). */
    fun code(error: AiError): String = when (error) {
      is AiError.RateLimited -> "RATE_LIMITED"
      is AiError.Unauthorized -> "UNAUTHORIZED"
      is AiError.Server -> "SERVER"
      is AiError.BadRequest -> "BAD_REQUEST"
      is AiError.Network -> "NETWORK"
      is AiError.Timeout -> "TIMEOUT"
      is AiError.Parse -> "PARSE"
    }
  }
}
