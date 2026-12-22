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
internal fun ariaFailureOf(message: Message?, run: Run?, live: AssistantState?, provider: ProviderId?, failedAtMillis: Long? = null): AriaFailure? {
  val failed = live as? AssistantState.Failed
  val kind = message?.failureKind ?: failed?.kind ?: return null
  if (failed != null && failed.kind == kind) {
    val classified = AriaFailures.classify(failed)
    // Correzioni dopo il collaudo (riga 3): l'istante del ritorno, lo stesso che il run salva; finche' il run non c'e',
    // dall'ora in cui la chat ha visto il fallimento piu' l'attesa detta dal servizio.
    val retryAt = run?.failure?.retryAtMillis ?: classified.retryAfterSec?.let { sec -> failedAtMillis?.plus(sec * 1_000L) }
    val withTime = classified.copy(retryAtMillis = retryAt)
    return if (withTime.provider == null) withTime.copy(provider = provider) else withTime
  }
  return AriaFailures.classify(kind, run?.failure, provider = run?.failure?.provider ?: provider)
}

/**
 * Correzioni dopo il collaudo (riga 3) · L'ora di parete per la frase del limite del giorno, rinnovata ogni minuto finche'
 * l'istante del ritorno ([retryAtMillis]) non e' passato; null se l'istante non c'e' (niente da contare).
 */
@androidx.compose.runtime.Composable
internal fun rememberWallMinute(retryAtMillis: Long?, clock: () -> Long = System::currentTimeMillis): Long? {
  if (retryAtMillis == null) return null
  val now = androidx.compose.runtime.produceState(clock(), retryAtMillis) {
    while (value < retryAtMillis) {
      kotlinx.coroutines.delay(WallMinuteMillis)
      value = clock()
    }
  }
  return now.value
}

/** Il tasto che porta alla pagina delle chiavi, nella chat, nel pop-up e nel foglio dei modelli. */
internal const val OPEN_KEYS_LABEL = "Apri le chiavi"

/** Ogni quanto la frase del limite del giorno si rinnova mentre e' a schermo. */
internal const val WallMinuteMillis = 60_000L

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
