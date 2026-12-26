package dev.pampa.pampai.core.assistant.receipts

import androidx.room.withTransaction
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.*
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.db.*
import dev.pampa.pampai.core.assistant.tools.badArguments
import dev.pampa.pampai.core.assistant.tools.refusedArguments
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Same instance is safe across attempts. An attempt adapter MUST be recreated for each retry.
 * lineageId is the persisted USER message id, including regeneration of its assistant answer.
 * A new explicit user command gets a new lineage, even when its wording is identical.
 * Dopo una risposta interrotta il turno guarda anche le scritture delle domande interrotte ([InterruptedBefore]).
 */
@Singleton
class OperationLedger @Inject constructor(private val db: PampaiDatabase) {
  fun attempt(conversationId: Long, lineageId: String, messageId: Long, isWrite: (String) -> Boolean,
    interrupted: InterruptedBefore? = null, reconcile: suspend (OperationEntity) -> ToolOutput? = { null }): LedgerAttempt =
    LedgerAttempt(db, conversationId, lineageId, messageId, isWrite, reconcile, interrupted)
}

/** Che cosa vuole, per le azioni gia' partite, la domanda che segue una risposta interrotta. */
enum class RepeatWish {
  /** «Continua»: riprendere, non rifare. */
  CONTINUE,
  /** «Rifallo»: rifare. */
  AGAIN,
  /** Tutto il resto: decide la persona. */
  UNCLEAR,
}

/** Le domande interrotte subito prima di questa ([lineages]) e che cosa vuole quella di adesso ([wish]). */
class InterruptedBefore(val lineages: Set<String>, val wish: RepeatWish)

/** Una scrittura che decide la persona: [call] partirebbe adesso, [before] sono quelle dello stesso strumento gia' partite. */
class RepeatDoubt(val call: ToolCall, val before: List<OperationEntity>) {
  /** Falso se di nessuna si sa com'e' finita: allora «era gia' partito» sarebbe troppo. */
  val certain: Boolean get() = before.any { it.certain }

  /** Perche' ci si ferma, per il modello. */
  internal val why: String get() = "prima che la risposta si fermasse lo stesso strumento ${if (certain) "" else "forse "}era gia' partito"
}

/** L'azione non parte. [output]: che cosa riceve il modello al posto del suo risultato. */
class PreviousOperationRequiresDecision(val previous: OperationEntity, val output: ToolOutput) : IllegalStateException(output.text)

/** La scrittura non e' partita: [why] non dice mai che e' fatta. */
internal fun notStarted(why: String): ToolOutput =
  ToolOutput("non partita: $why", result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError("not_repeated", why)))

/** La ricevuta di [previous], per la stessa azione chiesta di nuovo: l'esito e le parole sono i suoi. */
internal fun receiptOf(previous: OperationEntity): ToolOutput {
  val how = when (previous.outcome) {
    ToolOutcome.COMPLETED -> "gia' fatta"
    ToolOutcome.ACCEPTED -> "gia' inviata"
    ToolOutcome.PARTIAL -> "gia' fatta solo in parte"
    ToolOutcome.UNCERTAIN -> "gia' partita, ma non si sa com'e' finita"
    ToolOutcome.ERROR -> return notStarted("era gia' stata tentata e non era riuscita. Per ritentarla serve un nuovo comando esplicito dell'utente.")
  }
  return ToolOutput("azione $how: non e' stata ripetuta. Per rifarla serve un nuovo comando esplicito dell'utente.",
    result = ToolResultDetails(previous.outcome, operation = ToolOperationRef(previous.operationId)))
}

/** Una riga solo `DISPATCHED` non ha ancora un esito: e' incerta. */
internal val OperationEntity.outcome: ToolOutcome get() = ToolOutcome.entries.firstOrNull { it.name == state } ?: ToolOutcome.UNCERTAIN

/** Vero se lo strumento aveva rifiutato gli argomenti ([badArguments]). Una riga che non si legge bene non lo e'. */
private val OperationEntity.refusedArguments: Boolean get() = outcome == ToolOutcome.ERROR && toReceipt().result.refusedArguments

/** Vero se e' partita di sicuro: con un esito incerto, o senza, forse no. */
internal val OperationEntity.certain: Boolean get() = outcome in setOf(ToolOutcome.COMPLETED, ToolOutcome.ACCEPTED, ToolOutcome.PARTIAL)

class LedgerAttempt internal constructor(
  private val db: PampaiDatabase, private val conversationId: Long, private val lineage: String,
  private val messageId: Long, private val isWrite: (String) -> Boolean,
  private val reconcile: suspend (OperationEntity) -> ToolOutput?,
  private val interrupted: InterruptedBefore? = null,
) {
  private val dao = db.operations()
  private val attemptId = UUID.randomUUID().toString()
  private val preparedCalls = mutableMapOf<String, ToolExecution>()

  /** Le ripetizioni si chiedono una per volta, e ognuna una volta sola in questo turno. */
  private val doubts = Mutex()
  private val answers = mutableMapOf<String, Boolean>()

  /** Le scritture partite nella parte interrotta, lette una volta sola: li' non ne arrivano altre. */
  private var started: List<OperationEntity>? = null
  private var redone = false

  /** Vero se prima di questa domanda c'e' una risposta interrotta. */
  val afterInterruption: Boolean get() = interrupted != null

  /** Vale per il modello e per i comandi rapidi. [confirm] chiede alla persona una ripetizione. */
  suspend fun prepare(call: ToolCall, confirm: suspend (RepeatDoubt) -> Boolean = { false }): ToolExecution {
    // A hook invoked twice for a call must not invent a second occurrence.
    synchronized(this) { preparedCalls[call.id] }?.let { throw IllegalStateException("Chiamata gia' preparata: ${it.operationId}") }
    val canonical = canonical(call.arguments).toString()
    val fingerprint = sha256(call.name + "\n" + canonical)
    val write = isWrite(call.name)
    // Reads are always safe to refresh; writes share identity across retry/regeneration only.
    val key = if (write) fingerprint else UUID.randomUUID().toString()
    val confirmed = write && checkInterrupted(call, key, confirm)
    val now = System.currentTimeMillis()
    val row = OperationEntity(UUID.randomUUID().toString(), conversationId, lineage, messageId, attemptId, key,
      call.name, canonical, write, "DISPATCHED", now, now)
    // The INSERT commits durably before this method grants dispatch. A crash after it is uncertain.
    val previous = db.withTransaction {
      // Different argument spellings or changed model calls during regeneration cannot bypass
      // recovery. A fresh attempt with prior writes requires a deliberate new USER request.
      // Un si' appena dato e' una richiesta della persona: due azioni diverse, due si', partono tutte e due.
      // Una riga con gli argomenti rifiutati non ferma quella corretta: non era partita. Si salta solo lei, non quelle dopo.
      val prior = if (write && !confirmed) dao.priorWrites(conversationId, lineage, attemptId, call.name).firstOrNull { !it.refusedArguments } else null
      prior ?: if (dao.reserve(row) == -1L) requireNotNull(dao.equivalent(conversationId, lineage, key)) else null
    }
    if (previous != null) {
      val known = if (previous.isWrite) readBack(previous) else requireNotNull(dao.get(previous.operationId))
      throw PreviousOperationRequiresDecision(known, if (known.equivalence == key) receiptOf(known) else notStarted(another(known)))
    }
    return ToolExecution(row.operationId).also { synchronized(this) { preparedCalls[call.id] = it } }
  }

  /**
   * Dopo una risposta interrotta: se li' lo stesso strumento era gia' partito, con qualunque argomento («10 minuti» e «600
   * secondi» non si confrontano), decide la persona con [confirm]. Due sole eccezioni ([RepeatWish]): a chi chiede solo di
   * continuare la stessa azione, con gli stessi argomenti, non riparte e torna la ricevuta; chi chiede di rifare lo ottiene
   * subito, una volta, se di azioni ce n'era una sola. Una scrittura respinta (`ERROR`) non conta: non era partita.
   * @return vero se la persona ha detto di si' adesso, a questa azione.
   */
  private suspend fun checkInterrupted(call: ToolCall, key: String, confirm: suspend (RepeatDoubt) -> Boolean): Boolean {
    val before = interrupted ?: return false
    return doubts.withLock {
      // Gia' mandata, o confermata, in questo turno: alla seconda ci pensa la regola di sempre, in [prepare].
      if (answers[key] == true || dao.equivalent(conversationId, lineage, key) != null) return@withLock false
      val all = started ?: dao.writesOf(conversationId).filter { it.lineageId in before.lineages && it.outcome != ToolOutcome.ERROR }.also { started = it }
      val same = all.filter { it.toolName == call.name }
        .map { if (it.outcome == ToolOutcome.UNCERTAIN) readBack(it) else it }.filter { it.outcome != ToolOutcome.ERROR }
      val last = same.lastOrNull() ?: return@withLock false
      val doubt = RepeatDoubt(call, same)
      fun declined() = PreviousOperationRequiresDecision(last, notStarted("${doubt.why}, e l'utente non ha confermato quest'altra. Non riproporla in questa risposta."))
      if (answers[key] == false) throw declined()
      if (before.wish == RepeatWish.CONTINUE) same.lastOrNull { sameArguments(it.argumentsJson, call.arguments) }
        ?.let { throw PreviousOperationRequiresDecision(it, receiptOf(it)) }
      val again = before.wish == RepeatWish.AGAIN && all.size == 1 && !redone
      if (again) redone = true
      val granted = again || confirm(doubt)
      answers[key] = granted
      if (!granted) throw declined()
      !again
    }
  }

  /** [row] com'e' adesso, dopo aver provato a rileggerne l'effetto. */
  private suspend fun readBack(row: OperationEntity): OperationEntity {
    reconcile(row)?.let { record(row.operationId, it) }
    return requireNotNull(dao.get(row.operationId))
  }

  suspend fun onOutput(call: ToolCall, execution: ToolExecution?, output: ToolOutput) {
    execution ?: return // validator/blocked retry never replaces an earlier receipt
    record(execution.operationId, output)
  }

  private suspend fun record(id: String, output: ToolOutput) = withContext(NonCancellable) {
    val row = dao.get(id) ?: return@withContext
    val reported = output.result
    val result = if (row.isWrite && reported?.error?.code == "tool_error") reported.copy(outcome = ToolOutcome.UNCERTAIN) else reported ?: ToolResultDetails(if (row.isWrite) ToolOutcome.UNCERTAIN else ToolOutcome.ACCEPTED,
      error = if (row.isWrite) ToolError("legacy_unverified", "La fonte non certifica l'effetto") else null)
    dao.finish(id, result.outcome.name, output.text, ReceiptCodec.encode(result).toString(), System.currentTimeMillis())
  }

  private fun another(previous: OperationEntity): String {
    val how = if (previous.outcome == ToolOutcome.ERROR) "era gia' stata tentata" else (if (previous.certain) "" else "forse ") + "era gia' partita"
    return "per questa domanda un'azione $how, e da sola non ne parte un'altra. Dillo all'utente: serve un suo nuovo comando esplicito."
  }
}

/** Gli stessi argomenti, anche se scritti in un altro modo: maiuscole, spazi, numeri fra virgolette, campi vuoti. */
private fun sameArguments(stored: String, asked: JsonObject): Boolean {
  val before = runCatching { Json.parseToJsonElement(stored) }.getOrNull() ?: return false
  return loose(before) == loose(asked)
}

private fun loose(value: JsonElement): Any? = when (value) {
  is JsonObject -> value.mapValues { loose(it.value) }.filterValues { it != null }
  is JsonArray -> value.map(::loose)
  is JsonPrimitive -> value.contentOrNull?.trim()?.replace(Regex("\\s+"), " ")?.lowercase(Locale.ROOT)?.ifEmpty { null }
}

internal fun canonical(value: JsonElement): JsonElement = when (value) {
  is JsonObject -> JsonObject(value.toSortedMap().mapValues { canonical(it.value) })
  is JsonArray -> JsonArray(value.map(::canonical))
  else -> value
}
private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

/** Reactive domain receipt; legacy messages have an empty list, never widgets inferred from text. */
data class ToolReceipt(val operationId: String, val toolName: String, val text: String,
  val result: ToolResultDetails, val updatedAtMillis: Long,
  /** F12.pampai.6b1 · L'operazione scrive (sveglie, promemoria, azioni nelle app): per l'aptica di un'azione fatta. */
  val isWrite: Boolean = false,
  /**
   * F12.pampai.6b1 giro 2 · L'esito e' arrivato. Falso finche' la riga e' solo `DISPATCHED`: il registro la scrive prima di
   * eseguire lo strumento, e quindi anche prima della conferma del foglio. L'esito che si legge intanto (`UNCERTAIN`) e'
   * provvisorio.
   */
  val settled: Boolean = true,
  /**
   * F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 1) · Quando l'operazione e' nata (`OperationEntity.createdAtMillis`,
   * orologio di parete). Il «Si'» del foglio senza candidate si lega solo a una scrittura nata prima del tocco. 0 nelle prove
   * vecchie: vale come «nata prima».
   */
  val createdAtMillis: Long = 0L,
  /** La risposta che ha prenotato l'operazione. Rigenerando, si rivedono anche le scritture delle risposte precedenti. */
  val messageId: Long? = null)

fun OperationEntity.toReceipt(): ToolReceipt {
  val details = resultJson?.let { runCatching { ReceiptCodec.decode(Json.parseToJsonElement(it) as? JsonObject) }.getOrNull() }
    ?: ToolResultDetails(ToolOutcome.UNCERTAIN, error = ToolError("interrupted", "Invio registrato, esito non verificato. Non ripetuto automaticamente."))
  // Anche le ricevute già salvate possono avere ancora l'invito del ponte a riprovare.
  val lost = if (isWrite) SourceBridgePolicy.lostWriteReply(details) else null
  return ToolReceipt(operationId, toolName, lost?.error?.message ?: outputText.orEmpty(), lost ?: details, updatedAtMillis, isWrite = isWrite, settled = resultJson != null,
    createdAtMillis = createdAtMillis, messageId = messageId)
}
