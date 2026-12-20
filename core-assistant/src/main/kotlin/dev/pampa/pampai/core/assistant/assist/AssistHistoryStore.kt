package dev.pampa.pampai.core.assistant.assist

import android.util.Log
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistory
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.pampa.pampai.core.assistant.db.AssistAppHistoryCount
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Misura effimera disponibile solo assieme alla voce letta da Room. */
data class AssistHistoryItem(val entry: AiAssistHistoryEntry, val timeout: AssistTimeout?)

/**
 * F12.pampai.4a1/4a2 · Il registro «Dalle app» (`assist_history`, Room v9): l'ospite dell'engine ci consegna una voce
 * per ogni domanda del protocollo 3 finita (anche fermata o fallita), con il segno non fidato. [record] **non blocca**:
 * cattura la generazione corrente dell'app e accoda nella FIFO seriale; i controlli anti-riapparizione di «Dimentica
 * l'app» (K4: generazione monotonica + `revoking` + `awaitingReauth`, zero dipendenza dal clock civile) vengono
 * eseguiti **dentro il consumatore FIFO** sullo stesso filo seriale di `deleteApp`.
 *
 * Un errore di scrittura o uno scarto da revoca vanno nel log **e** in [diagnostics] (al piu' [MAX_DIAGNOSTICS] righe):
 * sempre **senza** testo dell'utente.
 */
@Singleton
class AssistHistoryStore internal constructor(
  private val dao: () -> AssistHistoryDao,
  io: CoroutineDispatcher,
  private val log: (String) -> Unit,
  private val maxQueued: Int,
  /**
   * F12.pampai.6a · La ricerca di «Dalle app» (`engine-search`): ogni voce salvata entra nell'indice, ogni voce tolta
   * ([delete], [deleteApp], [clear]) ne esce subito. Null: nessun indice (le prove di .4a).
   */
  private val search: () -> PampaiSearchEngine? = { null },
  elapsedMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) : AiAssistHistory {
  internal constructor(dao: () -> AssistHistoryDao, io: CoroutineDispatcher, log: (String) -> Unit) : this(dao, io, log, MAX_QUEUED)

  /** Senza indice di ricerca: le prove degli altri moduli che costruiscono il registro da sole (.4a2). */
  constructor(dao: dagger.Lazy<AssistHistoryDao>) : this({ dao.get() }, Dispatchers.IO, ::diagnostic)

  /** PA-22: database e indice dietro [dagger.Lazy]; nessuno dei due si apre costruendo il registro. */
  @Inject constructor(dao: dagger.Lazy<AssistHistoryDao>, search: dagger.Lazy<PampaiSearchEngine>) :
    this({ dao.get() }, Dispatchers.IO, ::diagnostic, MAX_QUEUED, { search.get() })

  @OptIn(ExperimentalCoroutinesApi::class)
  private val scope = CoroutineScope(SupervisorJob() + io.limitedParallelism(1))
  internal val timings = AssistTimings(scope, elapsedMillis)
  private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
  private val queued = AtomicInteger()
  private val lines = MutableStateFlow<List<String>>(emptyList())

  /** Identita' di guardia per ri-autorizzazione: rimossa solo per identita' esatta (`remove(app, gate)`). */
  private class ReauthGate(val isAllowed: () -> Boolean)

  private val revoking = ConcurrentHashMap<String, AtomicInteger>()
  private val appGen = ConcurrentHashMap<String, AtomicLong>()
  private val minAcceptedGen = ConcurrentHashMap<String, AtomicLong>()
  private val awaitingReauth = ConcurrentHashMap<String, ReauthGate>()
  private val sessionLock = Any()
  private val sessionStartGen = object : LinkedHashMap<String, Long>(64, 0.75f, false) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_TRACKED_SESSIONS
  }

  /** Hook di prova invocato tra la cattura della generazione e l'accodamento FIFO (nessun effetto in produzione). */
  @Volatile internal var beforeEnqueueHook: ((AiAssistHistoryEntry) -> Unit)? = null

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

  private fun generationOf(app: String): Long = appGen[app]?.get() ?: 0L

  private fun nextGeneration(app: String): Long = appGen.computeIfAbsent(app) { AtomicLong(0L) }.incrementAndGet()

  private fun minAcceptedOf(app: String): Long = minAcceptedGen[app]?.get() ?: 0L

  private fun advanceMinAccepted(app: String, target: Long) {
    if (target <= 0L) return
    minAcceptedGen.computeIfAbsent(app) { AtomicLong(0L) }.accumulateAndGet(target, ::maxOf)
  }

  private fun isRevoking(app: String): Boolean = (revoking[app]?.get() ?: 0) > 0

  internal fun beginForget(app: String) {
    revoking.compute(app) { _, cur -> (cur ?: AtomicInteger(0)).apply { incrementAndGet() } }
    nextGeneration(app)
    discardTimings(app)
  }

  internal fun endForget(app: String, isAllowed: () -> Boolean) {
    val closedGen = nextGeneration(app)
    advanceMinAccepted(app, closedGen)
    awaitingReauth[app] = ReauthGate(isAllowed)
    revoking.compute(app) { _, cur ->
      if (cur == null || cur.decrementAndGet() <= 0) null else cur
    }
  }

  /**
   * Registra la generazione dell'app all'avvio dell'esecuzione della sessione ([requestId]): una voce di quella
   * sessione consegnata a [record] dopo `endForget` (anche dopo ri-autorizzazione) porta la generazione pre-revoca
   * ed e' scartata nella FIFO (K4, Sol #3).
   */
  internal fun markSessionStarted(requestId: String, app: String) {
    if (requestId.isBlank()) return
    val gen = generationOf(app)
    synchronized(sessionLock) {
      sessionStartGen.putIfAbsent(requestId, gen)
    }
  }

  private fun takeSessionStartGen(requestId: String): Long? = synchronized(sessionLock) {
    sessionStartGen.remove(requestId)
  }

  override fun record(entry: AiAssistHistoryEntry) {
    val timing = timings.finish(entry)
    val startedGen = takeSessionStartGen(entry.requestId)
    val seenGen = startedGen ?: generationOf(entry.app)
    val unstartedFailure = startedGen == null && entry.outcome != AiAssistHistoryEntry.OutcomeDone && entry.answer.isEmpty()
    beforeEnqueueHook?.invoke(entry)
    if (queued.incrementAndGet() > maxQueued) {
      if (timing != null) timings.stored(timing, false)
      queued.decrementAndGet()
      note("assist_history: coda piena, voce non salvata")
      return
    }
    val accepted = queue.trySend {
      var saved = false
      try {
        if (!shouldAcceptInFifo(entry.app, seenGen, unstartedFailure)) return@trySend
        dao().upsert(entry.toEntity())
        saved = true
        indexed { indexAssistHistory(entry.requestId) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        // Solo il tipo: il messaggio di un errore del database puo' ripetere i valori della riga.
        note("assist_history: voce non salvata (${e::class.java.simpleName})")
      } finally {
        queued.decrementAndGet()
        if (timing != null) timings.stored(timing, saved)
      }
    }
    if (accepted.isFailure) {
      if (timing != null) timings.stored(timing, false)
      queued.decrementAndGet()
      note("assist_history: voce non salvata (fila chiusa)")
    }
  }

  /** Valutato SOLO dentro il consumatore FIFO (stesso filo seriale di `deleteApp`). Zero dipendenza dal clock civile. */
  private fun shouldAcceptInFifo(app: String, seenGen: Long, unstartedFailure: Boolean): Boolean {
    if (isRevoking(app)) {
      note("assist_history: voce scartata durante Dimentica")
      return false
    }
    if (seenGen < minAcceptedOf(app)) {
      note("assist_history: voce scartata dopo Dimentica")
      return false
    }
    // Dopo almeno un "Dimentica l'app" (`minAcceptedOf(app) > 0`), una voce di errore/annullamento con risposta vuota
    // la cui sessione non e' mai entrata nell'esecutore non puo' essere distinta da una pre-revoca scaduta prima di
    // `execute`: si scarta anche dopo che una nuova voce post-riautorizzazione ha gia' rimosso `awaitingReauth`.
    if (unstartedFailure && minAcceptedOf(app) > 0L) {
      note("assist_history: voce scartata dopo Dimentica")
      return false
    }
    val gate = awaitingReauth[app]
    if (gate != null) {
      if (!gate.isAllowed()) {
        note("assist_history: voce scartata dopo Dimentica")
        return false
      }
      awaitingReauth.remove(app, gate)
      // Ricontrolla nel caso un nuovo forget sia partito durante la lettura del consenso.
      if (isRevoking(app) || seenGen < minAcceptedOf(app)) {
        note("assist_history: voce scartata durante Dimentica")
        return false
      }
    }
    return true
  }

  fun observeAll(): Flow<List<AiAssistHistoryEntry>> = flow {
    emitAll(dao().observeAll().map { rows -> rows.map { it.toEntry() } })
  }

  // Room può notificare prima del ritorno di upsert. Anche la pubblicazione, la revoca e la
  // scadenza della misura aggiornano la pagina, senza una seconda lettura o scrittura in Room.
  fun observeItems(): Flow<List<AssistHistoryItem>> = combine(observeAll(), timings.changes) { rows, _ ->
    rows.map { AssistHistoryItem(it, timings.forEntry(it)) }
  }

  fun discardTimings(app: String) = timings.deleteApp(app)

  fun observeAppCounts(): Flow<List<AssistAppHistoryCount>> = flow {
    emitAll(dao().observeAppCounts())
  }

  suspend fun all(): List<AiAssistHistoryEntry> = inOrder { dao().listAll().map { it.toEntry() } }

  suspend fun byApp(app: String): List<AiAssistHistoryEntry> = inOrder { dao().listByApp(app).map { it.toEntry() } }

  suspend fun delete(requestId: String): Unit = inOrder {
    timings.delete(requestId)
    dao().deleteById(requestId)
    indexed { removeAssistHistory(requestId) }
  }

  suspend fun deleteApp(app: String): Unit = inOrder {
    discardTimings(app)
    dao().deleteByApp(app)
    advanceMinAccepted(app, generationOf(app))
    // F12.pampai.6a: «Togli la cronologia» / «Dimentica l'app» tolgono subito le voci anche dall'indice di ricerca.
    indexed { removeAssistApp(app) }
  }

  suspend fun clear(): Unit = inOrder {
    timings.clear()
    dao().deleteAll()
    indexed { clearAssist() }
  }

  /** Segna una scrittura nell'indice (si accoda e torna subito); un indice che non risponde non ferma il registro. */
  private suspend fun indexed(block: suspend PampaiSearchEngine.() -> Unit) {
    try {
      search()?.block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      note("assist_history: indice di ricerca non aggiornato (${e::class.java.simpleName})")
    }
  }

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

    /** Sessioni avviate tracciate per generazione d'ingresso (K4): molto oltre `AiAssistLimits.maxTotal`. */
    const val MAX_TRACKED_SESSIONS = 4_096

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
