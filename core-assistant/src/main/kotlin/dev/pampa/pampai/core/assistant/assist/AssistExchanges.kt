package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.orchestrator.Exchange

/**
 * F12.pampai.4a1 · La storia ricostruita delle domande delle app (promessa 7 del contratto delle domande non fidate,
 * F8.123d): uno scambio non fidato torna col suo sigillo ([Exchange.fence]) oppure **senza** la domanda grezza e i
 * messaggi grezzi, cosi' un testo d'altri non rientra mai come istruzione. Gli scambi fidati restano com'erano.
 *
 * In .4a1 l'esecutore non riapre storie (ogni domanda e' una conversazione nuova): questo e' il punto unico che le chat
 * «Dalle app» di .4a2 devono usare quando rimettono uno scambio salvato nella conversazione.
 */
object AssistExchanges {
  fun restore(exchange: Exchange, untrusted: Boolean): Exchange {
    if (!untrusted || !exchange.fence.isNullOrBlank()) return exchange
    return exchange.copy(question = "", messages = emptyList())
  }
}
