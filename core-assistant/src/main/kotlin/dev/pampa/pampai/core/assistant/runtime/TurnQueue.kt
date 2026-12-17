package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.tools.Surface
import kotlinx.coroutines.Job

/** Una domanda ammessa, anche prima che il servizio la raccolga. [failure] dice perché torna nel campo. */
class QueuedRequest(val request: AssistantRequest, val token: Long, val failure: AssistantState.Failed? = null)

/** Solo in memoria. L'id in preparazione serve a evitare due righe alla prima emissione di Room. */
data class NewChat(val key: Long, val title: String, val failed: Boolean, val creatingId: Long? = null, val running: Boolean = false)

internal val AssistantRequest.isNewHistoryChat: Boolean
  get() = conversationId == null && surface == Surface.APP && !temporary && !locked

/** Tutte le operazioni avvengono sotto il lock del runtime. Chiavi negative per chat ancora senza id Room. */
internal class TurnQueue(private val newKey: () -> Long) {
  class Turn(var key: Long, var queued: QueuedRequest) {
    var originalKey = key
    var creatingId: Long? = null
    val request get() = queued.request
    val token get() = queued.token
    val newChat get() = key < 0 && request.isNewHistoryChat
    /** Vero da quando comincia la scrittura in Room: da lì «Ferma» e la X lasciano la domanda nella sua chat. */
    var saving = false
    /** La domanda è in Room, o l'ha ancora il campo. Torna falso se la sua versione si butta senza risposta. */
    var kept = false
    /** «Rigenera» non ha un testo da restituire: la domanda è già in Room. */
    val returnable get() = request.surface == Surface.APP && request.anchor !is Anchor.Regenerate
    /**
     * La regola di chi si chiude: conta dov'è la domanda, non se qualcuno ha toccato «Ferma». Se non è in Room e nessuno l'ha
     * ripresa, è una «Non inviata». Fanno eccezione quelle fermate prima di cominciare a scriverle: il campo le ha già
     * riprese, o «Ferma tutto» le ha scartate.
     */
    val lost get() = !kept && !discarded && returnable && (saving || state is AssistantState.Failed) &&
      (newChat || request.conversationId != null)
    val preview = request.question.take(80).replace('\n', ' ').trim()
    // L'ascolto non occupa posti. Dopo la trascrizione la domanda dell'app è un turno della sua chat.
    val reserved = request.surface == Surface.SESSION
    var taken = false
    var job: Job? = null
    var stopped = false
    var discarded = false
    var waited = false
    var confirmation: PendingConfirmation? = null
    var state: AssistantState = AssistantState.Working(request.question, 0, 1, "thinking", 0, ProviderId.defaultOrder.first())
    val shown: AssistantState get() = confirmation?.takeIf { state.isBusy }?.let {
      AssistantState.AwaitingConfirmation(request.question, it, state.providerOrNull() ?: ProviderId.defaultOrder.first())
    } ?: state
  }

  private val waiting = mutableListOf<Turn>()
  private val running = linkedMapOf<Long, Turn>()
  private val finished = linkedMapOf<Long, Turn>()
  // Per token: in una chat salvata possono fallire più domande. Non sono risposte recenti: non espellerle al tredicesimo turno.
  private val unsent = linkedMapOf<Long, Turn>()

  fun newChats(): List<NewChat> = (unsent.values.asSequence() + running.values + waiting)
    .filter { it.newChat && (it.token in unsent || !it.stopped && !it.discarded) }
    .distinctBy { it.key }.sortedByDescending { it.token }
    .map { NewChat(it.key, it.preview, it.token in unsent, it.creatingId, it.token in running) }.toList()

  /** Anche un tocco già in consegna quando arriva l'id deve raggiungere la stessa chat. */
  fun resolve(key: Long): Long? {
    if (key >= 0 || key in unsentKeys || waiting.any { it.newChat && it.key == key }) return key
    return (running.values.asSequence() + finished.values)
      .firstOrNull { it.originalKey == key && (it.newChat || it.key > 0) && !it.stopped && !it.discarded }?.key
  }

  val unsentKeys get() = unsent.values.mapTo(mutableSetOf()) { it.key }
  fun failedKey(token: Long) = unsent[token]?.key
  fun failed(key: Long) = unsent.values.firstOrNull { it.key == key }?.queued

  fun recover(key: Long): QueuedRequest? {
    val turn = unsent.remove(failed(key)?.token) ?: return null
    val draft = QueuedRequest(turn.request, turn.token, turn.state as? AssistantState.Failed)
    // In una chat con messaggi l'errore lo dice l'avviso, e non deve finire sulla risposta di prima.
    if (key < 0) rememberResult(turn)
    return draft
  }

  fun clearUnsent() = unsent.clear()

  val count get() = running.size
  private val full get() = running.values.count { !it.reserved } >= 3
  /** Una risposta di chat è in corso. Il pop-up conta solo se la sua chat è quella aperta ([app]). */
  fun answering(app: Long) = running.values.any { !it.stopped && it.state.isBusy && (it.request.surface == Surface.APP || it.key == app) }
  val reservedBusy get() = running.values.any { it.reserved && !it.stopped }
  val keys get() = (running.values + waiting).mapTo(mutableSetOf()) { it.key }

  fun offer(turn: Turn) {
    waiting += turn
    promote()
    turn.waited = turn in waiting
  }

  // FIFO fra le teste ammissibili. Una seconda domanda in A non trattiene B o il pop-up.
  private fun promote() {
    val blocked = running.values.mapTo(mutableSetOf()) { it.key }
    val iterator = waiting.iterator()
    while (iterator.hasNext()) {
      val turn = iterator.next()
      if (!blocked.add(turn.key)) continue
      val occupied = if (turn.reserved) running.values.any { it.reserved } else full
      if (occupied) continue
      iterator.remove()
      finished.remove(turn.key)
      running[turn.token] = turn
    }
  }

  fun take(): QueuedRequest? = running.values.firstOrNull { !it.taken && !it.stopped }
    ?.also { it.taken = true }?.queued

  /** Anche fermato, finché il posto non si chiude. */
  fun open(token: Long): Turn? = running[token]
  fun active(token: Long): Turn? = running[token]?.takeUnless { it.stopped }
  fun visible(key: Long): Turn? = running.values.firstOrNull { it.key == key }
    ?: unsent.values.firstOrNull { it.key == key } ?: finished[key]
  fun pending(key: Long) = waiting.filter { it.key == key }.map { it.queued }
  fun clearWaiting(key: Long) { waiting.removeAll { it.key == key } }
  fun remove(key: Long, token: Long): Boolean =
    waiting.removeAll { it.key == key && it.token == token }.also { if (it) promote() }

  fun bind(token: Long, id: Long): Long? {
    val turn = running[token]?.takeIf { !it.stopped || it.saving } ?: return null
    val old = turn.key
    turn.key = id
    for (next in waiting.filter { it.key == old }) {
      next.key = id
      next.queued = QueuedRequest(next.request.copy(conversationId = id), next.token)
    }
    return old
  }

  fun detach(job: Job) {
    val turn = running.values.firstOrNull { it.job === job } ?: return
    finish(turn)
  }

  fun finish(turn: Turn) {
    running.remove(turn.token)
    turn.job = null
    turn.confirmation = null
    if (turn.lost) {
      turn.creatingId = null
      unsent[turn.token] = turn
      // La prima di una chat nuova non è partita. Le successive restano insieme, senza sovrascrivere la bozza.
      val following = waiting.filter { turn.newChat && it.key == turn.key }
      if (following.isNotEmpty()) {
        val next = newKey()
        following.forEach { it.key = next; it.originalKey = next }
      }
    } else if (!turn.state.isBusy && !turn.discarded) {
      rememberResult(turn)
    }
    promote()
  }

  private fun rememberResult(turn: Turn) {
    turn.queued = QueuedRequest(turn.request.copy(attachments = emptyList()), turn.token)
    finished[turn.key] = turn
    if (finished.size > 12) finished.remove(finished.keys.first())
  }

  fun reset(key: Long) { finished.remove(key) }

  fun forget(key: Long) {
    reset(key)
    unsent.values.removeAll { it.key == key }
    running.values.firstOrNull { it.key == key }?.discarded = true
  }

  fun stop(key: Long, clearQueue: Boolean = true): Job? {
    if (clearQueue) clearWaiting(key)
    reset(key)
    val turn = running.values.firstOrNull { it.key == key } ?: return null
    // L'errore è già a schermo: non c'è più niente da fermare, e il posto si chiude da solo.
    if (turn.state is AssistantState.Failed) return null
    turn.stopped = true
    if (turn.newChat && !turn.saving) turn.discarded = true
    turn.confirmation = null
    turn.state = AssistantState.Cancelled(turn.request.question, (turn.state as? AssistantState.Answering)?.partial)
    val job = turn.job
    // La chiusura non cancellabile del turno in Room deve finire prima del prossimo turno nella stessa chat.
    if (job == null) finish(turn)
    return job
  }
}

private fun AssistantState.providerOrNull(): ProviderId? = when (this) {
  is AssistantState.Classifying -> provider
  is AssistantState.Working -> provider
  is AssistantState.WaitingRateLimit -> provider
  is AssistantState.SwitchingProvider -> to
  is AssistantState.Answering -> provider
  is AssistantState.AwaitingConfirmation -> provider
  else -> null
}
