package dev.pampa.pampai.core.assistant.receipts

import androidx.room.withTransaction
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.*
import dev.pampa.pampai.core.assistant.db.*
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

/** Che cosa vuole, per le azioni gia' mandate, la domanda che segue una risposta interrotta. */
enum class RepeatWish {
  /** «Continua»: riprendere, non rifare. */
  CONTINUE,
  /** «Accendila di nuovo»: rifare. */
  AGAIN,
  /** Non si capisce: decide la persona. */
  UNCLEAR,
}

/** Le domande interrotte subito prima di questa ([lineages]) e che cosa vuole quella di adesso ([wish]). */
class InterruptedBefore(val lineages: Set<String>, val wish: RepeatWish)

/**
 * Una chiamata che forse ripete un'azione di prima dell'interruzione. [same]: con gli stessi argomenti; [concluded]: quella
 * di prima era conclusa.
 */
class RepeatDoubt(val call: ToolCall, val same: Boolean, val concluded: Boolean)

class PreviousOperationRequiresDecision(val previous: OperationEntity, message: String =
  "Operazione ${previous.operationId} gia' inviata (${previous.state}). Rileggere il risultato; per ripeterla serve un nuovo comando esplicito. Nessuna ripetizione automatica.",
) : IllegalStateException(message)

class LedgerAttempt internal constructor(
  private val db: PampaiDatabase, private val conversationId: Long, private val lineage: String,
  private val messageId: Long, private val isWrite: (String) -> Boolean,
  private val reconcile: suspend (OperationEntity) -> ToolOutput?,
  private val interrupted: InterruptedBefore? = null,
) {
  private val dao = db.operations()
  private val attemptId = UUID.randomUUID().toString()
  private val preparedCalls = mutableMapOf<String, ToolExecution>()

  /** Le ripetizioni dubbie si chiedono una per volta, e ognuna una volta sola in questo turno. */
  private val doubts = Mutex()
  private val answers = mutableMapOf<String, Boolean>()

  /** [explicit]: un comando rapido, cioe' un ordine riconosciuto dall'app. [confirm] chiede alla persona una ripetizione dubbia. */
  suspend fun prepare(call: ToolCall, explicit: Boolean = false, confirm: suspend (RepeatDoubt) -> Boolean = { false }): ToolExecution {
    // A hook invoked twice for a call must not invent a second occurrence.
    synchronized(this) { preparedCalls[call.id] }?.let { throw IllegalStateException("Chiamata gia' preparata: ${it.operationId}") }
    val canonical = canonical(call.arguments).toString()
    val fingerprint = sha256(call.name + "\n" + canonical)
    val write = isWrite(call.name)
    // Reads are always safe to refresh; writes share identity across retry/regeneration only.
    val key = if (write) fingerprint else UUID.randomUUID().toString()
    if (write && !explicit) checkInterrupted(call, key, confirm)
    val now = System.currentTimeMillis()
    val row = OperationEntity(UUID.randomUUID().toString(), conversationId, lineage, messageId, attemptId, key,
      call.name, canonical, write, "DISPATCHED", now, now)
    // The INSERT commits durably before this method grants dispatch. A crash after it is uncertain.
    val previous = db.withTransaction {
      // Different argument spellings or changed model calls during regeneration cannot bypass
      // recovery. A fresh attempt with prior writes requires a deliberate new USER request.
      val prior = if (write) dao.priorWrite(conversationId, lineage, attemptId, call.name) else null
      prior ?: if (dao.reserve(row) == -1L) requireNotNull(dao.equivalent(conversationId, lineage, key)) else null
    }
    if (previous != null) {
      if (previous.isWrite) {
        val verified = reconcile(previous)
        if (verified != null) record(previous.operationId, verified)
      }
      throw PreviousOperationRequiresDecision(requireNotNull(dao.get(previous.operationId)))
    }
    return ToolExecution(row.operationId).also { synchronized(this) { preparedCalls[call.id] = it } }
  }

  /**
   * Dopo una risposta interrotta: la stessa azione con gli stessi argomenti, gia' conclusa, non riparte se la domanda chiede
   * solo di continuare, e il modello riceve la ricevuta. Riparte se la persona chiede di rifarla e non c'e' dubbio su quale.
   * Negli altri casi dubbi (esito non verificato, domanda che non lo dice, argomenti un po' diversi in un «continua») decide
   * [confirm]. Una scrittura respinta (`ERROR`) non conta: non era partita.
   */
  private suspend fun checkInterrupted(call: ToolCall, key: String, confirm: suspend (RepeatDoubt) -> Boolean) {
    val before = interrupted ?: return
    doubts.withLock {
      // Gia' mandata, o confermata, in questo turno: alla seconda ci pensa la regola di sempre, piu' sotto.
      if (answers[key] == true || dao.equivalent(conversationId, lineage, key) != null) return
      val writes = dao.writesOf(conversationId).filter { it.lineageId in before.lineages && it.state != ToolOutcome.ERROR.name }
      val same = writes.lastOrNull { it.toolName == call.name && sameArguments(it.argumentsJson, call.arguments) }
      val found = same ?: writes.lastOrNull { it.toolName == call.name && before.wish == RepeatWish.CONTINUE } ?: return
      if (before.wish == RepeatWish.AGAIN && writes.distinctBy { it.toolName to it.argumentsJson }.size == 1) return
      if (answers[key] == false) throw PreviousOperationRequiresDecision(found, DECLINED)
      if (!found.concluded) reconcile(found)?.let { record(found.operationId, it) }
      val previous = dao.get(found.operationId) ?: found
      if (same != null && before.wish == RepeatWish.CONTINUE && previous.concluded) throw PreviousOperationRequiresDecision(previous,
        "azione gia' fatta prima che la risposta si interrompesse (ricevuta ${previous.operationId}, ${previous.state}): non e' stata " +
          "ripetuta. Considerala fatta e prosegui; si rifa' solo se l'utente lo chiede in modo esplicito.")
      if (confirm(RepeatDoubt(call, same != null, previous.concluded)).also { answers[key] = it }) return
      throw PreviousOperationRequiresDecision(previous, DECLINED)
    }
  }

  private val OperationEntity.concluded: Boolean get() = state == ToolOutcome.COMPLETED.name || state == ToolOutcome.ACCEPTED.name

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

  private companion object {
    const val DECLINED = "quest'azione era gia' partita prima che la risposta si interrompesse e l'utente non ha confermato di " +
      "ripeterla: non fatta. Non riproporla in questa risposta."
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
  val createdAtMillis: Long = 0L)

fun OperationEntity.toReceipt(): ToolReceipt {
  val details = resultJson?.let { runCatching { ReceiptCodec.decode(Json.parseToJsonElement(it) as? JsonObject) }.getOrNull() }
    ?: ToolResultDetails(ToolOutcome.UNCERTAIN, error = ToolError("interrupted", "Invio registrato, esito non verificato. Non ripetuto automaticamente."))
  return ToolReceipt(operationId, toolName, outputText.orEmpty(), details, updatedAtMillis, isWrite = isWrite, settled = resultJson != null,
    createdAtMillis = createdAtMillis)
}
