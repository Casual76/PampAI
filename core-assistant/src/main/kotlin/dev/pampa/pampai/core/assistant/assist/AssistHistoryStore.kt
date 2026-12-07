package dev.pampa.pampai.core.assistant.assist

import android.util.Log
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistory
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * F12.pampai.4a1 · Il registro «Dalle app» (`assist_history`, Room v9): l'ospite dell'engine ci consegna una voce per
 * ogni domanda del protocollo 3 finita (anche fermata o fallita), con il segno non fidato. [record] **non blocca**: la
 * scrittura va in coda e chi chiude la domanda torna subito.
 *
 * C11 · **Una fila sola, in ordine**: le scritture, le cancellazioni ([delete], [deleteApp], [clear]) e le letture
 * ([all], [byApp]) girano una dopo l'altra, nell'ordine in cui arrivano, su un solo filo di [io] (`limitedParallelism(1)`)
 * e una sola coroutine che le esegue (anche quando la DAO sospende). Cosi' una voce accodata prima di una cancellazione
 * non riappare dopo. La fila delle scritture ha un tetto ([maxQueued]): con il database fermo, oltre il tetto una voce si
 * scarta (non si trattengono testi senza limite) e lo si dice nella diagnostica.
 *
 * Un errore di scrittura va nel log **e** in [diagnostics] (le ultime righe, per la diagnostica dell'app): sempre **senza**
 * il testo dell'utente, solo il tipo dell'errore.
 *
 * Le voci restano finche' l'utente non le toglie: le letture e le cancellazioni sono per la chat «Dalle app» di .4a2.
 */
@Singleton
class AssistHistoryStore internal constructor(
  private val dao: () -> AssistHistoryDao,
  io: CoroutineDispatcher,
  private val log: (String) -> Unit,
  private val maxQueued: Int,
) : AiAssistHistory {
  internal constructor(dao: () -> AssistHistoryDao, io: CoroutineDispatcher, log: (String) -> Unit) : this(dao, io, log, MAX_QUEUED)

  @Inject constructor(dao: dagger.Lazy<AssistHistoryDao>) : this({ dao.get() }, Dispatchers.IO, ::diagnostic)

  @OptIn(ExperimentalCoroutinesApi::class)
  private val scope = CoroutineScope(SupervisorJob() + io.limitedParallelism(1))
  private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
  private val queued = AtomicInteger()
  private val lines = MutableStateFlow<List<String>>(emptyList())
  /** Guardia contro riapparizione tardiva di `record()` di sessioni uccise da `forgetApp` (Sol #5 .4a1). */
  private data class ForgetGuard(val cutoffMillis: Long, val isAllowed: () -> Boolean)
  private val revoking = ConcurrentHashMap<String, AtomicInteger>()
  private val forgotten = ConcurrentHashMap<String, ForgetGuard>()

  /** Le ultime righe della diagnostica del registro (al piu' [MAX_DIAGNOSTICS]): codici e tipi, mai testo dell'utente. */
  val diagnostics: StateFlow<List<String>> = lines

  init {
    scope.launch {
      for (operation in queue) {
        try {
          operation()
        } catch (e: Throwable) {
          if (e is CancellationException && !currentCoroutineContext().isActive) throw e
          note("assist_history: operazione non riuscita (${e::class.java.simpleName})")
        }
      }
    }
  }

  internal fun beginForget(app: String) {
    revoking.computeIfAbsent(app) { AtomicInteger() }.incrementAndGet()
  }

  internal fun endForget(app: String, cutoffMillis: Long, isAllowed: () -> Boolean) {
    forgotten[app] = ForgetGuard(cutoffMillis, isAllowed)
    revoking[app]?.decrementAndGet()
  }

  private fun suppressedByForget(entry: AiAssistHistoryEntry): Boolean {
    if ((revoking[entry.app]?.get() ?: 0) > 0) return true
    val guard = forgotten[entry.app] ?: return false
    if (entry.atMillis < guard.cutoffMillis) return true
    if (!guard.isAllowed()) return true
    if (entry.atMillis == guard.cutoffMillis && entry.outcome == AiAssistError.ConsentRequired) return true
    return false
  }

  /** Hook di prova invocato prima dell'accodamento FIFO (nessun effetto in produzione). */
  @Volatile internal var beforeEnqueueHook: ((AiAssistHistoryEntry) -> Unit)? = null

  override fun record(entry: AiAssistHistoryEntry) {
    if (suppressedByForget(entry)) return
    beforeEnqueueHook?.invoke(entry)
    if (queued.incrementAndGet() > maxQueued) {
      queued.decrementAndGet()
      note("assist_history: coda piena, voce non salvata")
      return
    }
    val accepted = queue.trySend {
      try {
        dao().upsert(entry.toEntity())
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        // Solo il tipo: il messaggio di un errore del database puo' ripetere i valori della riga.
        note("assist_history: voce non salvata (${e::class.java.simpleName})")
      } finally {
        queued.decrementAndGet()
      }
    }
    if (accepted.isFailure) {
      queued.decrementAndGet()
      note("assist_history: voce non salvata (fila chiusa)")
    }
  }

  fun observeAll(): Flow<List<AiAssistHistoryEntry>> = flow {
    emitAll(dao().observeAll().map { rows -> rows.map { it.toEntry() } })
  }

  suspend fun all(): List<AiAssistHistoryEntry> = inOrder { dao().listAll().map { it.toEntry() } }

  suspend fun byApp(app: String): List<AiAssistHistoryEntry> = inOrder { dao().listByApp(app).map { it.toEntry() } }

  suspend fun delete(requestId: String): Unit = inOrder { dao().deleteById(requestId) }

  suspend fun deleteApp(app: String): Unit = inOrder { dao().deleteByApp(app) }

  suspend fun clear(): Unit = inOrder { dao().deleteAll() }

  /** Aspetta tutto cio' che e' in fila adesso (per le prove e per chi deve rileggere subito). */
  suspend fun flush() {
    inOrder { }
  }

  /** [block] in fila, dopo tutto cio' che c'era gia'; il risultato (o l'errore) torna a chi aspetta. */
  private suspend fun <T> inOrder(block: suspend () -> T): T {
    val done = CompletableDeferred<T>()
    queue.send {
      try {
        done.complete(block())
      } catch (e: Throwable) {
        done.completeExceptionally(e)
      }
    }
    return done.await()
  }

  private fun note(line: String) {
    log(line)
    lines.update { (it + line).takeLast(MAX_DIAGNOSTICS) }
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
    /** Le voci in fila al piu' (scritture non ancora fatte): oltre, con il database fermo, si scartano. */
    const val MAX_QUEUED = 256

    /** Le righe di diagnostica tenute in memoria. */
    const val MAX_DIAGNOSTICS = 32

    val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val RECEIPTS = ListSerializer(ReceiptRow.serializer())
  }
}

/** La diagnostica del registro: una riga senza testo dell'utente (vedi [AssistHistoryStore.record]). */
private fun diagnostic(line: String) {
  try {
    Log.w("AssistHistoryStore", line)
  } catch (ignored: RuntimeException) {
    // Fuori da Android (prove JVM) Log non c'e': la riga resta in `diagnostics`.
  }
}
