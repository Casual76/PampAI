package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Anche i turni vocali possono sovrapporsi. Ciascuno mostra solo le proprie conferme. */
internal class TurnGate(val gate: AiConfirmationGate) : AbstractCoroutineContextElement(Key) {
  val presentation = Mutex()
  private val touch = java.util.concurrent.ConcurrentHashMap.newKeySet<Pair<String, String?>>()

  fun requireTouch(title: String, detail: String?) {
    touch += title to detail
  }

  /** Vero se a [pending] si risponde solo toccando lo schermo. */
  fun touchOnly(pending: PendingConfirmation): Boolean = (pending.title to pending.detail) in touch

  companion object Key : CoroutineContext.Key<TurnGate>
}

/**
 * Il cancello delle conferme di Aria: quello dell'engine, piu' le **azioni fidate** che l'utente ha
 * scelto nelle impostazioni (un timer, la torcia) e che non chiedono piu'. Alcune non si possono
 * fidare mai: chiamate, installazioni, cancellazioni, rimozioni, prenotazioni.
 */
@Singleton
class PampaiConfirmationGate @Inject constructor(
  private val gate: AiConfirmationGate,
  private val settings: PampaiSettingsStore,
) {

  val current: StateFlow<PendingConfirmation?> = gate.current
  private val presentation = Mutex()

  /** Anche la scelta delle chat da cancellare aspetta il suo turno, se c'e' gia' una conferma davanti. */
  private suspend fun present(title: String, detail: String?, touch: Boolean, beforeShow: suspend () -> Unit = {}): ConfirmationOutcome {
    val turn = currentCoroutineContext()[TurnGate]
    return (turn?.presentation ?: presentation).withLock {
      beforeShow()
      if (touch) turn?.requireTouch(title, detail)
      (turn?.gate ?: gate).ask(title, detail)
    }
  }

  /**
   * Chiede conferma per [tool], a meno che sia fidato. Torna l'esito come lo vuole il testo del
   * tool: chi chiama scrive "fatto" / "l'utente ha annullato" / "nessuna conferma".
   */
  suspend fun ask(tool: String, title: String, detail: String?): ConfirmationOutcome {
    if (canTrust(tool) && settings.current().trustedActions.contains(tool)) return ConfirmationOutcome.CONFIRMED
    return present(title, detail, touch = false)
  }

  /**
   * 2.0.1 · G1: come [ask] (un'azione fidata non chiede), ma il si' vale solo col tocco: per cio' che finisce in un'altra app
   * e non si sa se si puo' riprendere, una parola capita male non basta.
   */
  suspend fun askOnScreen(tool: String, title: String, detail: String?): ConfirmationOutcome {
    if (canTrust(tool) && settings.current().trustedActions.contains(tool)) return ConfirmationOutcome.CONFIRMED
    return askTouch(title, detail)
  }

  /** Chiede sempre, e solo con un tocco: le azioni fidate non contano e a voce non si risponde ([TurnGate.touchOnly]). */
  suspend fun askTouch(title: String, detail: String?, beforeShow: suspend () -> Unit = {}): ConfirmationOutcome =
    present(title, detail, touch = true, beforeShow = beforeShow)

  internal fun forTurn() = TurnGate(AiConfirmationGate(gate.timeoutMillis))

  fun resolve(id: Long, confirmed: Boolean) = gate.resolve(id, confirmed)

  companion object {
    /** Il nome con cui si chiede una ripetizione dubbia dopo una risposta interrotta: non e' uno strumento. */
    const val REPEAT = "ripeti_azione"

    /** I tool che non si possono mai mettere fra le azioni fidate. */
    val NEVER_TRUSTED: Set<String> = setOf("chiama", "store_installa", "store_aggiorna_tutto", "evento_elimina", "dimentica", "ricorda", "imposta", REPEAT)

    fun canTrust(tool: String): Boolean =
      tool !in NEVER_TRUSTED && !tool.endsWith("_elimina") && !tool.endsWith("_rimuovi") && !tool.endsWith("_installa")

    /** Il testo che torna al modello per un esito: le stesse frasi in tutta l'app. */
    fun outcomeText(outcome: ConfirmationOutcome, done: String = "fatto"): String = when (outcome) {
      ConfirmationOutcome.CONFIRMED -> done
      ConfirmationOutcome.REJECTED -> "l'utente ha annullato: non fatto"
      ConfirmationOutcome.TIMEOUT -> "nessuna conferma dall'utente: non fatto"
    }
  }
}
