package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.tools.Surface
import kotlinx.coroutines.Job

/**
 * Una domanda ammessa, anche prima che il servizio la raccolga. Se non è arrivata in Room resta nella sua pagina [key] come
 * bolla, e [ended] dice com'è finita: fallita, o fermata.
 */
class QueuedRequest(val request: AssistantRequest, val token: Long, val key: Long = 0L, val ended: AssistantState? = null)

/** Una riga del cassetto tenuta in memoria: una chat senza id, o una con una bolla. [creatingId] evita due righe quando arriva Room. */
data class NewChat(val key: Long, val title: String, val failed: Boolean, val creatingId: Long? = null, val running: Boolean = false)

internal val AssistantRequest.isNewHistoryChat: Boolean
  get() = conversationId == null && surface == Surface.APP && !temporary && !locked

/** Tutte le operazioni avvengono sotto il lock del runtime. Chiavi negative per chat ancora senza id Room. */
/** [gone]: una bolla è uscita dalla chat che le dà la chiave, per qualunque strada. */
internal class TurnQueue(private val gone: (Long) -> Unit = {}) {
  class Turn(var key: Long, var queued: QueuedRequest) {
    var originalKey = key
    var creatingId: Long? = null
    val request get() = queued.request
    val token get() = queued.token
    val newChat get() = key < 0 && request.isNewHistoryChat
    /** Vero da quando comincia la scrittura in Room: da lì la X non la riprende più. */
    var saving = false
    /** La domanda è in Room, e ci resta. */
    var kept = false
    /** «Rigenera» non ha un testo da tenere: la domanda è già in Room. */
    val returnable get() = request.surface == Surface.APP && request.anchor !is Anchor.Regenerate
    /** La regola di chi si chiude: conta dov'è la domanda. Se non è in Room né nel campo, resta nella sua chat ([TurnQueue.keep]). */
    val lost get() = !kept && !discarded && returnable && (saving || stopped || state is AssistantState.Failed)
    val preview = request.question.take(80).replace('\n', ' ').trim()
    // L'ascolto non occupa posti. Dopo la trascrizione la domanda dell'app è un turno della sua chat.
    val reserved = request.surface == Surface.SESSION
    var taken = false
    var job: Job? = null
    var stopped = false
    /** Di questo turno non resta traccia alla chiusura: la domanda è cancellata, o è già nel campo o in una bolla. */
    var discarded = false
    var waited = false
    var blocksAutoRetry = false
    var confirmation: PendingConfirmation? = null
    /** [confirmation] vuole un tocco: a voce non si chiede. */
    var touchOnly = false
    val spokenConfirmation get() = confirmation?.takeUnless { touchOnly }
    var state: AssistantState = AssistantState.Working(request.question, 0, 1, "thinking", 0, ProviderId.defaultOrder.first())
    val shown: AssistantState get() = confirmation?.takeIf { state.isBusy }?.let {
      AssistantState.AwaitingConfirmation(request.question, it, state.providerOrNull() ?: ProviderId.defaultOrder.first())
    } ?: state

    fun stop() {
      stopped = true
      confirmation = null
      state = AssistantState.Cancelled(request.question, (state as? AssistantState.Answering)?.partial)
    }
  }

  private val waiting = mutableListOf<Turn>()
  private val running = linkedMapOf<Long, Turn>()
  private val finished = linkedMapOf<Long, Turn>()
  // Per token: in una chat salvata possono fallire più domande. Non sono risposte recenti: non espellerle al tredicesimo turno.
  private val unsent = linkedMapOf<Long, Turn>()
  // Riprese con la X e ancora nel campo. Seguono la loro chat come le bolle, e se ne vanno con lei.
  private val held = linkedMapOf<Long, Turn>()

  fun newChats(): List<NewChat> = (running.values.asSequence() + waiting + unsent.values)
    .filter { if (it.token in unsent) it.newChat || it.key > 0 && !it.request.temporary else it.newChat && !it.stopped && !it.discarded }
    .distinctBy { it.key }.sortedByDescending { it.token }
    .map { NewChat(it.key, it.preview, it.token in unsent, it.creatingId, it.token in running) }.toList()

  /** Anche un tocco già in consegna quando arriva l'id deve raggiungere la stessa chat. */
  fun resolve(key: Long): Long? {
    if (key >= 0 || key in unsentKeys || waiting.any { it.newChat && it.key == key }) return key
    return (running.values.asSequence() + finished.values)
      .firstOrNull { it.originalKey == key && (it.newChat || it.key > 0) && !it.stopped && !it.discarded }?.key
  }

  /** Le domande che non sono ancora in una chat di Room, ovunque: al lavoro ma non scritte, in attesa, non partite, riprese con la X. */
  val outsideRoom get() = (running.values.filter { !it.kept && !it.discarded } + waiting + unsent.values + held.values).count(::asked)

  /** Come [outsideRoom], ma senza quelle che partono lo stesso anche se le chat salvate se ne vanno. */
  val outsideRoomInSavedChats get() = (waiting.filter { it.key > 0 } + unsent.values + held.values).count(::asked)

  /** «Rigenera» non aggiunge una domanda: è già in Room. */
  private fun asked(turn: Turn) = turn.request.anchor !is Anchor.Regenerate

  val unsentKeys get() = (unsent.values + held.values).mapTo(mutableSetOf()) { it.key }
  fun failedKey(token: Long) = unsent[token]?.key
  fun unsent(key: Long) = unsent.values.filter { it.key == key }.sortedBy { it.token }.map { it.queued }

  /** La domanda resta nella sua chat come bolla, finché la persona non la riprova, non la riprende o non cancella la chat. */
  fun keep(turn: Turn) {
    turn.discarded = true
    turn.creatingId = null
    turn.queued = QueuedRequest(turn.request.copy(conversationId = turn.key.takeIf { it > 0 }), turn.token, turn.key, turn.state)
    unsent[turn.token] = turn
  }

  fun held(token: Long) = held[token]?.queued

  /** Una foto ripresa con la X si può ritagliare di nuovo o togliere. Un esito tardivo non può riscrivere una bolla. */
  fun changeHeldAttachment(token: Long, old: PendingAttachment, replacement: PendingAttachment?): QueuedRequest? {
    val turn = held[token] ?: return null
    val files = turn.request.attachments.toMutableList()
    val index = files.indexOfFirst { it === old }
    if (index < 0) return null
    if (replacement == null) files.removeAt(index) else files[index] = replacement
    turn.queued = QueuedRequest(turn.request.copy(attachments = files), token, turn.key, turn.queued.ended)
    return turn.queued
  }

  /** La bolla [token] passa al campo. */
  fun hold(token: Long) = unbubble(token)?.also { held[token] = it }?.queued

  /** L'unica strada per cui una bolla esce: «Riprova», la X, «Elimina», la chat che se ne va, la pulizia. */
  private fun unbubble(token: Long?) = token?.let(unsent::remove)?.also { gone(it.key) }

  /** Il campo lascia la domanda [token]: con [back] torna bolla nella sua chat, altrimenti è partita o è una bozza. */
  fun release(token: Long, back: Boolean) {
    val turn = held.remove(token)?.takeIf { back } ?: return
    if (turn.queued.ended == null) turn.stop()
    keep(turn)
  }

  /** «Elimina» sulla riga [row] del cassetto: solo la domanda che si legge lì. */
  fun drop(row: NewChat) = unbubble(unsent.values.firstOrNull { it.key == row.key && it.preview == row.title }?.token)

  /** La domanda [request] è ancora qui, come bolla o nel campo che l'ha ripresa con la X. */
  fun stays(request: AssistantRequest) = (unsent.values + held.values).any { it.request == request }

  fun clearUnsent() {
    unsent.keys.toList().forEach(::unbubble)
    held.clear()
  }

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
  fun visible(key: Long): Turn? = running.values.firstOrNull { it.key == key && !it.discarded } ?: finished[key]
  fun pending(key: Long) = waiting.filter { it.key == key }.map { it.queued }

  /** Toglie dalla pagina [key] una domanda in attesa o rimasta come bolla, e la consegna. Fino a [release] resta fra le riprese. */
  fun remove(key: Long, token: Long): QueuedRequest? {
    val turn = (waiting + unsent.values).firstOrNull { it.key == key && it.token == token } ?: return null
    unbubble(token)
    held[token] = turn
    if (waiting.remove(turn)) promote()
    return turn.queued
  }

  fun bind(token: Long, id: Long): Long? {
    val turn = running[token]?.takeIf { !it.stopped || it.saving } ?: return null
    val old = turn.key
    turn.key = id
    for (next in (waiting + unsent.values + held.values).filter { it.key == old }) {
      next.key = id
      next.queued = QueuedRequest(next.request.copy(conversationId = id), next.token, id, next.queued.ended)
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
    if (turn.lost) keep(turn)
    else if (!turn.state.isBusy && !turn.discarded) rememberResult(turn)
    promote()
  }

  /** Android non ha lasciato partire il servizio. [owned]: la domanda l'ha ancora il campo, o la bolla, e di questo turno non resta niente. */
  fun refuse(turn: Turn, owned: Boolean) {
    if (!waiting.remove(turn) && active(turn.token) == null) return
    if (owned) turn.discarded = true
    turn.state = AssistantState.Failed(turn.request.question, FailureKind.UNKNOWN, null, null, null)
    finish(turn)
  }

  private fun rememberResult(turn: Turn) {
    turn.queued = QueuedRequest(turn.request.copy(attachments = emptyList()), turn.token)
    finished[turn.key] = turn
    if (finished.size > 12) finished.remove(finished.keys.first())
  }

  fun reset(key: Long) { finished.remove(key) }

  /** Di una chat temporanea, lasciata la pagina, non resta niente. */
  fun leave(key: Long) {
    if ((running.values + waiting + unsent.values + held.values).any { it.key == key && it.request.temporary }) forget(key) else reset(key)
  }

  fun forget(key: Long) {
    reset(key)
    waiting.removeAll { it.key == key }
    unsent.values.filter { it.key == key }.forEach { unbubble(it.token) }
    held.values.removeAll { it.key == key }
    running.values.firstOrNull { it.key == key }?.discarded = true
  }

  fun stop(key: Long, clearQueue: Boolean = true): Job? {
    // «Ferma» vale anche per le domande in attesa: restano nella chat, come quella che stava partendo.
    if (clearQueue) waiting.filter { it.key == key }.also { waiting.removeAll(it) }.forEach {
      it.stop()
      if (it.lost) keep(it)
    }
    reset(key)
    val turn = running.values.firstOrNull { it.key == key } ?: return null
    // L'errore è già a schermo: non c'è più niente da fermare, e il posto si chiude da solo.
    if (turn.state is AssistantState.Failed) return null
    turn.stop()
    // Non si scriverà più: la bolla c'è subito. Se la scrittura è cominciata, lo si sa quando si chiude.
    if (turn.lost && !turn.saving) keep(turn)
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
