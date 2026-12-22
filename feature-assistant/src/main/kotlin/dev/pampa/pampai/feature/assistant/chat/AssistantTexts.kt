package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.ProviderSwitch
import dev.antigravity.fluidengine.ai.orchestrator.SwitchReason
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.core.assistant.service.AssistantNotifications

/** Da chiavi di stato, errori e chip alle parole: l'unico posto in cui la UI di Aria sceglie una frase. */
object AssistantTexts {

  /**
   * La frase di un fallimento: dalla tabella unica di [AriaFailures] (F12.pampai.6b1, C3), la stessa della notifica.
   *
   * Con solo il tipo, il servizio e l'attesa il limite e' «di tipo non noto» (frase neutra); chi ha l'errore o il
   * `Run.failure` passa da [AriaFailures.classify] e chiama l'altra [failure].
   */
  fun failure(kind: FailureKind, retryAfterSec: Int? = null, provider: ProviderId? = null, limited: Collection<ProviderId> = emptyList()): String =
    AriaFailures.text(AriaFailures.classify(kind, retryAfterSec, provider), limited)

  /**
   * La frase di un fallimento gia' classificato; [limited] gli altri servizi gia' al limite per la domanda, [inChat] vero
   * sotto una risposta della chat (giro 2, Sonnet 1: la frase dei limiti non dice un'attesa che poi non scende).
   */
  fun failure(failure: AriaFailure, limited: Collection<ProviderId> = emptyList(), inChat: Boolean = false, nowMillis: Long? = null): String =
    AriaFailures.text(failure, limited, inChat, nowMillis)

  /**
   * Il fallimento in due o tre parole, per il titolo di una riga del foglio "Dettagli": la frase
   * intera ([failure]) sta gia' sopra, e li' serve il nome della cosa, non il consiglio.
   */
  fun failureTitle(kind: FailureKind): String = when (kind) {
    FailureKind.NO_KEYS -> "Nessuna chiave"
    FailureKind.UNAUTHORIZED -> "Chiave non valida"
    FailureKind.RATE_LIMITED -> "Limite di richieste"
    FailureKind.NETWORK -> "Niente rete"
    FailureKind.TIMEOUT -> "Tempo scaduto"
    FailureKind.BLOCKED -> "Bloccata dai filtri"
    FailureKind.PROVIDER -> "Errore del servizio"
    FailureKind.MODEL_UNAVAILABLE -> "Modello non disponibile"
    FailureKind.CONTEXT_TOO_LONG -> "Conversazione troppo lunga"
    FailureKind.MICROPHONE -> "Microfono occupato"
    FailureKind.TRANSCRIPTION -> "Trascrizione non riuscita"
    FailureKind.UNKNOWN -> "Errore sconosciuto"
  }

  /** La riga di stato; [provider] e' chi stava rispondendo, per nominarlo in un fallimento per limite. */
  fun statusLine(state: AssistantState, provider: ProviderId? = null): String? = when (state) {
    is AssistantState.Listening -> "Ti ascolto…"
    AssistantState.Transcribing -> "Trascrivo…"
    is AssistantState.Classifying -> "Capisco cosa serve…"
    is AssistantState.Working -> {
      val base = AssistantNotifications.statusFor(state.statusKey, state.tier)
      if (state.statusExtra > 0) "$base (+${state.statusExtra})" else base
    }
    // Corta, perche' la riga e' una sola e a 360 dp si devono leggere i secondi anche con «OpenRouter» e «1 min 15 s». Il conto
    // sta in fondo: in testa, a ogni secondo si spostava e sfumava tutto quello che lo segue (`StatusRowTest`).
    is AssistantState.WaitingRateLimit -> "${state.provider.label} al limite: ${AriaFailures.waitWords(state.secondsLeft)}"
    is AssistantState.SwitchingProvider -> state.reason?.let { "${state.from.label} ${reasonText(it)}: passo a ${state.to.label}…" } ?: "Passo a ${state.to.label}…"
    is AssistantState.Answering -> "Rispondo…"
    is AssistantState.AwaitingConfirmation -> "Serve una conferma"
    AssistantState.HeardNothing -> "Non ho sentito niente"
    is AssistantState.Failed -> AriaFailures.classify(state).let { failure(if (it.provider == null) it.copy(provider = provider) else it) }
    is AssistantState.Cancelled -> "Fermata"
    is AssistantState.Done -> null
    AssistantState.Idle -> null
  }

  /**
   * Giro 2 (Sonnet 4) · La riga di stato per TalkBack, quando le sigle la renderebbero difficile da sentire: l'attesa
   * dell'engine a parole intere («Groq è al limite: riprovo fra 1 minuto e 15 secondi»). Null: vale la riga.
   */
  fun spokenStatus(state: AssistantState): String? = when (state) {
    is AssistantState.WaitingRateLimit -> "${state.provider.label} è al limite: riprovo fra ${AriaFailures.spokenWait(state.secondsLeft)}"
    else -> null
  }

  /**
   * Perche' un servizio ha passato la mano, detto di lui: "Groq era al limite". Al passato perche'
   * si legge sotto una risposta gia' arrivata, o in una riga di stato che sta gia' cambiando.
   */
  fun reasonText(reason: SwitchReason): String = when (reason) {
    SwitchReason.RATE_LIMITED -> "era al limite"
    SwitchReason.SERVER -> "non era disponibile"
    SwitchReason.TIMEOUT -> "non rispondeva"
    SwitchReason.NETWORK -> "non era raggiungibile"
    SwitchReason.TOOL_USE_FAILED -> "ha sbagliato a usare uno strumento"
    SwitchReason.MODEL_UNAVAILABLE -> "non ha più il modello scelto"
    SwitchReason.CONTEXT_TOO_LONG -> "non reggeva una conversazione così lunga"
    SwitchReason.BAD_REQUEST -> "ha rifiutato la richiesta"
    SwitchReason.EMPTY_ANSWER -> "ha dato una risposta vuota"
    SwitchReason.PARSE -> "ha risposto in modo illeggibile"
  }

  /**
   * F12.pampai.6b1 (giro 1, Sonnet 4) · I servizi che una domanda ha lasciato perche' erano **al limite** (i cambi con
   * `RATE_LIMITED`): solo loro contano per «X e Y hanno raggiunto il limite». Un cambio per un altro motivo (server, tempo) no.
   */
  fun limited(switches: List<ProviderSwitch>): List<ProviderId> =
    switches.filter { it.reason == SwitchReason.RATE_LIMITED }.map { it.from }.distinct()

  /** I servizi per cui una domanda e' passata, in ordine e senza doppioni, dai suoi cambi. */
  fun tried(switches: List<ProviderSwitch>): List<ProviderId> =
    if (switches.isEmpty()) emptyList() else (listOf(switches.first().from) + switches.map { it.to }).distinct()

  /**
   * La riga sotto una risposta arrivata da un servizio diverso da quello di partenza: "Ha risposto
   * Gemini: Groq era al limite". La riserva automatica e' accesa di default, e un cambio di servizio
   * che non si dice e' un altro modello che risponde al posto di quello scelto senza che si sappia.
   * Null senza cambi.
   */
  fun switchLine(switches: List<ProviderSwitch>): String? {
    val last = switches.lastOrNull() ?: return null
    val why = switches.distinctBy { it.from }.joinToString(", ") { "${it.from.label} ${reasonText(it.reason)}" }
    return "Ha risposto ${last.to.label}: $why"
  }

  fun chipLabel(chip: AnswerChip): String = when (chip.id) {
    AriaChips.APP -> "Apri ${chip.value}"
    AriaChips.URL -> chip.value?.removePrefix("https://")?.removePrefix("http://")?.take(40) ?: "Apri il link"
    AriaChips.CONVERSATION -> "Apri la conversazione"
    AriaChips.PLACE -> chip.value ?: "Luogo"
    AriaChips.SETTINGS -> "Impostazioni" + (chip.value?.let {
      " · " + when (it) {
        "personalita" -> "Personalità"
        "cambi" -> "Cosa ho cambiato"
        "consensi" -> "App che usano PampAI"
        else -> it
      }
    } ?: "")
    AriaChips.REMINDER -> "Promemoria"
    else -> chip.value ?: chip.id
  }
}
