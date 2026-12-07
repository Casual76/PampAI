package dev.pampa.pampai.core.assistant.assist

import android.util.Log
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistory
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * F12.pampai.4a1 · Il registro «Dalle app» (`assist_history`, Room v9): l'ospite dell'engine ci consegna una voce per
 * ogni domanda del protocollo 3 finita (anche fermata o fallita), con il segno non fidato. [record] **non blocca**: la
 * scrittura va in coda su [io] e chi chiude la domanda torna subito. Un errore di scrittura si scrive nella diagnostica
 * **senza** il testo dell'utente (solo il tipo dell'errore).
 *
 * Le voci restano finche' l'utente non le toglie: le letture e le cancellazioni ([all], [byApp], [delete], [deleteApp],
 * [clear]) sono per la chat «Dalle app» di .4a2.
 */
@Singleton
class AssistHistoryStore internal constructor(
  private val dao: () -> AssistHistoryDao,
  private val io: CoroutineDispatcher,
  private val log: (String) -> Unit,
  private val maxQueued: Int,
) : AiAssistHistory {
  internal constructor(dao: () -> AssistHistoryDao, io: CoroutineDispatcher, log: (String) -> Unit) : this(dao, io, log, 256)

  @Inject constructor(dao: dagger.Lazy<AssistHistoryDao>) : this({ dao.get() }, Dispatchers.IO, ::diagnostic)

  /** SCHELETRO (C11). */
  val diagnostics: kotlinx.coroutines.flow.StateFlow<List<String>> = kotlinx.coroutines.flow.MutableStateFlow(emptyList())

  private val scope = CoroutineScope(SupervisorJob() + io)
  private val pending: MutableSet<Job> = ConcurrentHashMap.newKeySet()

  override fun record(entry: AiAssistHistoryEntry) {
    val job = scope.launch(start = CoroutineStart.LAZY) {
      try {
        dao().upsert(entry.toEntity())
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        // Solo il tipo: il messaggio di un errore del database puo' ripetere i valori della riga.
        log("assist_history: voce non salvata (${e::class.java.simpleName})")
      }
    }
    pending += job
    job.invokeOnCompletion { pending -= job }
    job.start()
  }

  suspend fun all(): List<AiAssistHistoryEntry> = withContext(io) { dao().listAll().map { it.toEntry() } }

  suspend fun byApp(app: String): List<AiAssistHistoryEntry> = withContext(io) { dao().listByApp(app).map { it.toEntry() } }

  suspend fun delete(requestId: String): Unit = withContext(io) { dao().deleteById(requestId) }

  suspend fun deleteApp(app: String): Unit = withContext(io) { dao().deleteByApp(app) }

  suspend fun clear(): Unit = withContext(io) { dao().deleteAll() }

  /** Aspetta le scritture in coda (per le prove e per chi deve rileggere subito). */
  suspend fun flush() {
    while (true) {
      val now = pending.toList()
      if (now.isEmpty()) return
      now.joinAll()
    }
  }

  @Serializable
  private data class ReceiptRow(val line: String, val app: String? = null, val outcome: String = AiAssistReceipt.OutcomeDone)

  private fun AiAssistHistoryEntry.toEntity() = AssistHistoryEntity(
    requestId = requestId,
    app = app,
    appName = appName,
    atMillis = atMillis,
    kind = kind,
    style = style,
    question = question,
    inputChars = inputChars,
    pageTitle = pageTitle,
    answer = answer,
    receiptsJson = receipts.takeIf { it.isNotEmpty() }?.let { list ->
      JSON.encodeToString(RECEIPTS, list.map { ReceiptRow(it.line, it.app, it.outcome) })
    },
    outcome = outcome,
    pageAddress = pageAddress,
    origin = origin,
    untrusted = untrusted,
  )

  private fun AssistHistoryEntity.toEntry() = AiAssistHistoryEntry(
    requestId = requestId,
    app = app,
    appName = appName,
    atMillis = atMillis,
    kind = kind,
    style = style,
    question = question,
    inputChars = inputChars,
    pageTitle = pageTitle,
    answer = answer,
    receipts = receiptsJson?.let { json ->
      runCatching { JSON.decodeFromString(RECEIPTS, json) }.getOrDefault(emptyList()).map { AiAssistReceipt(it.line, it.app, it.outcome) }
    }.orEmpty(),
    outcome = outcome,
    pageAddress = pageAddress,
    origin = origin,
    untrusted = untrusted,
  )

  private companion object {
    val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val RECEIPTS = ListSerializer(ReceiptRow.serializer())
  }
}

/** La diagnostica del registro: una riga senza testo dell'utente (vedi [AssistHistoryStore.record]). */
private fun diagnostic(line: String) {
  try {
    Log.w("AssistHistoryStore", line)
  } catch (ignored: RuntimeException) {
    // Fuori da Android (prove JVM) Log non c'e': la riga si perde.
  }
}
