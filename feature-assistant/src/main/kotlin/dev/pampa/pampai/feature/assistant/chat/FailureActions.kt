package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.Run

/*
 * F12.pampai.6b1 (C3) · I tasti di una risposta fallita: «Usa ‹altro servizio›» e «Apri le chiavi». Le frasi stanno in
 * `AriaFailures` (core-assistant); qui c'e' solo chi decide quale servizio proporre.
 */

/**
 * Il fallimento di una risposta, classificato: dallo stato vivo se c'e' (porta l'errore del servizio, e con lui il tetto
 * dei gratuiti di OpenRouter), altrimenti dal `Run.failure` salvato. Null se la risposta non e' fallita.
 *
 * @param provider chi stava rispondendo, per le righe salvate senza servizio nel dettaglio.
 */
internal fun ariaFailureOf(message: Message?, run: Run?, live: AssistantState?, provider: ProviderId?): AriaFailure? {
  val failed = live as? AssistantState.Failed
  val kind = message?.failureKind ?: failed?.kind ?: return null
  if (failed != null && failed.kind == kind) {
    val classified = AriaFailures.classify(failed)
    return if (classified.provider == null) classified.copy(provider = provider) else classified
  }
  return AriaFailures.classify(kind, run?.failure, provider = run?.failure?.provider ?: provider)
}

/**
 * Il servizio da proporre con «Usa ‹servizio›», o null.
 *
 * Solo per il limite del giorno e per quello di tipo non noto ([AriaFailure.offersOtherProvider]); un servizio con la chiave
 * verificata ([ready], nell'ordine dell'utente), diverso da chi ha fallito e da chi la domanda ha gia' provato ([tried],
 * `AssistantTexts.tried`). Con «Solo modelli gratuiti» acceso il servizio deve avere un modello gratuito (PA-06: oggi conta
 * solo per OpenRouter, `AiFreeOnly.applies`).
 */
internal fun alternativeProvider(
  failure: AriaFailure?,
  ready: List<ProviderId>,
  tried: List<ProviderId>,
  settings: AiSettings,
  catalogues: Map<ProviderId, ModelCatalogue>,
): ProviderId? {
  if (failure == null || !failure.offersOtherProvider) return null
  return ready.firstOrNull { candidate ->
    candidate != failure.provider && candidate !in tried &&
      (!AiFreeOnly.applies(settings, candidate) || AiFreeOnly.limit(settings, catalogues[candidate]).chat != null)
  }
}
