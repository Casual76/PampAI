package dev.pampa.pampai.core.assistant.assist.files

import android.os.Looper
import androidx.room.withTransaction
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatFile
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatRecord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatStore
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_FILE
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_TEXT
import dev.pampa.pampai.core.assistant.db.AssistChatDao
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.AssistPendingFileDeleteEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.usable
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * F12.pampai.4b · La coda durevole delle cancellazioni fallite delle copie (`assist_pending_deletes`, P-15): una
 * cancellazione che non riesce resta segnata anche fra un riavvio e l'altro, finche' il file non e' davvero sparito.
 */
interface AssistPendingDeletes {
  fun addPending(path: String, errorKind: String)
  fun removePending(path: String)
  fun pendingPaths(): List<String>
}

/**
 * F12.pampai.4b · Il registro delle chat dei file di PampAI (`assist_chats` e `assist_chat_turns`, Room v11), per
 * l'ospite dell'engine ([AiAssistChatStore]) e per PampAI.
 *
 * - **Sincrono per l'engine**: l'ospite chiama [get], [put], [remove], [all] dai fili del provider e dalle sue
 *   coroutine, sotto `synchronized(store)`. Il lavoro vero gira su [io] (mai sul filo principale, anche quando chi
 *   chiama ci sta: l'Activity di passaggio); le scritture di PampAI prendono lo stesso lucchetto, cosi' una lettura e
 *   riscrittura dell'ospite non perde mai una domanda contata da PampAI.
 * - [put] **sostituisce** la voce in una transazione e conserva i metadati di PampAI (gli strumenti, il modello scelto,
 *   il titolo, da dove viene) di una chat che c'era gia'.
 * - **PA-22**: niente database prima dell'avvio dei dati. Chi chiede prima aspetta al piu' qualche secondo (meno sul
 *   filo principale); se i dati non arrivano una lettura vede «nessuna chat» e una scrittura lancia. Il passo della
 *   pulizia dell'avvio lavora dentro [duringStartup], col database gia' aperto.
 * - Mai nomi di file, `chatId`, percorsi o testi nei log (SEC-35): qui non si scrive nessun log.
 */
@Singleton
class AssistChatStore internal constructor(
  private val database: () -> PampaiDatabase,
  private val ready: () -> Boolean = { true },
  private val awaitReady: suspend (Long) -> Boolean = { true },
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val clock: () -> Long = System::currentTimeMillis,
  /** L2/L9: l'archivio delle copie, per togliere la copia di una chat rifiutata o scaduta; null: nessuna copia si tocca. */
  private val copies: () -> dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileStorage? = { null },
) : AiAssistChatStore, AssistPendingDeletes {

  @Inject constructor(database: dagger.Lazy<PampaiDatabase>, startup: DataStartup) : this(
    database = { database.get() },
    ready = { startup.usable },
    awaitReady = { millis -> withTimeoutOrNull(millis) { startup.state.first { it.usable } } != null },
  )

  private val startupDepth = AtomicInteger()

  private fun dao(): AssistChatDao = database().assistChats()

  /** I dati si possono usare: dopo l'avvio dei dati, o dentro il passo della pulizia (il database e' gia' aperto). */
  private fun usable(): Boolean = startupDepth.get() > 0 || ready()

  private fun onMainThread(): Boolean = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)

  /** Aspetta l'avvio dei dati, se serve: vero se adesso si possono usare. */
  private fun ensureUsable(): Boolean {
    if (usable()) return true
    val waited = runBlocking { awaitReady(if (onMainThread()) MAIN_WAIT_MILLIS else WAIT_MILLIS) }
    return waited || usable()
  }

  private fun <T> read(fallback: T, wait: Boolean = true, block: suspend AssistChatDao.() -> T): T {
    if (!(if (wait) ensureUsable() else usable())) return fallback
    return runBlocking(io) { dao().block() }
  }

  private fun <T> write(block: suspend AssistChatDao.() -> T): T {
    check(ensureUsable()) { "dati non pronti" }
    return synchronized(this) { runBlocking(io) { dao().block() } }
  }

  /** Una scrittura di PampAI (sospesa): lo stesso lucchetto dell'ospite, il lavoro su [io]. */
  private suspend fun <T> mutate(block: suspend AssistChatDao.() -> T): T {
    if (!usable() && !awaitReady(WAIT_MILLIS)) error("dati non pronti")
    return synchronized(this) { runBlocking(io) { dao().block() } }
  }

  private suspend fun <T> query(block: suspend AssistChatDao.() -> T): T {
    if (!usable() && !awaitReady(WAIT_MILLIS)) error("dati non pronti")
    return kotlinx.coroutines.withContext(io) { dao().block() }
  }

  // ── per l'ospite dell'engine ──────────────────────────────────────────────────────────────────────────────

  override fun get(chatId: String): AiAssistChatRecord? = read(null) { get(chatId)?.toRecord() }

  override fun put(record: AiAssistChatRecord) {
    write {
      database().withTransaction {
        val old = get(record.chatId)
        upsert(record.toEntity(old))
      }
    }
  }

  override fun remove(chatId: String) {
    write { removeChat(chatId) }
  }

  /**
   * Tutte le chat, per la pulizia dell'ospite. Non aspetta l'avvio dei dati: l'ospite pulisce anche quando nasce (sul
   * filo del provider), e prima dei dati non c'e' niente da pulire; la pulizia vera la fa il passo dell'avvio.
   */
  override fun all(): List<AiAssistChatRecord> = read(emptyList(), wait = false) { all().map { it.toRecord() } }

  // ── la coda delle cancellazioni ───────────────────────────────────────────────────────────────────────────

  override fun addPending(path: String, errorKind: String) {
    write {
      val old = pending(path)
      upsertPending(AssistPendingFileDeleteEntity(path, old?.createdAtMillis ?: clock(), (old?.attempts ?: 0) + 1, errorKind))
    }
  }

  override fun removePending(path: String) {
    write { deletePending(path) }
  }

  override fun pendingPaths(): List<String> = read(emptyList()) { pendingPaths() }

  // ── per PampAI ────────────────────────────────────────────────────────────────────────────────────────────

  /** [block] col database gia' aperto dal passo dell'avvio dei dati (prima che l'avvio sia finito). */
  suspend fun <T> duringStartup(block: suspend () -> T): T {
    startupDepth.incrementAndGet()
    try {
      return block()
    } finally {
      startupDepth.decrementAndGet()
    }
  }

  suspend fun chat(chatId: String): AssistChatEntity? = query { get(chatId) }

  suspend fun chats(): List<AssistChatEntity> = query { all() }

  suspend fun chatsOf(owner: String): List<AssistChatEntity> = query { byOwner(owner) }

  fun observeChats(): Flow<List<AssistChatEntity>> = flow { emitAll(dao().observeAll()) }

  fun observeChat(chatId: String): Flow<AssistChatEntity?> = flow { emitAll(dao().observe(chatId)) }

  suspend fun turns(chatId: String): List<AssistChatTurnEntity> = query { turns(chatId) }

  fun observeTurns(chatId: String): Flow<List<AssistChatTurnEntity>> = flow { emitAll(dao().observeTurns(chatId)) }

  /**
   * Il turno in coda alla chat, col numero dopo l'ultimo ([AssistChatTurnEntity.seq] si ignora). Null se la chat non c'e'
   * piu' (tolta mentre la domanda finiva): un turno non resta mai senza la sua chat.
   */
  suspend fun appendTurn(turn: AssistChatTurnEntity): AssistChatTurnEntity? = mutate {
    database().withTransaction {
      if (get(turn.chatId) == null) return@withTransaction null
      val seq = lastSeq(turn.chatId) + 1
      val saved = turn.copy(id = 0L, seq = seq)
      saved.copy(id = insertTurn(saved))
    }
  }

  /** Gli strumenti di una chat: si accendono solo in una chat fidata. Vero se il valore e' cambiato come chiesto. */
  suspend fun setToolsEnabled(chatId: String, enabled: Boolean): Boolean = mutate { setToolsEnabled(chatId, enabled) > 0 }

  suspend fun setSelectedModel(chatId: String, provider: String?, model: String?) {
    mutate { setSelectedModel(chatId, provider, model) }
  }

  /** Il termine nuovo della copia; falso se la copia non c'e' piu'. */
  suspend fun renewFileExpiry(chatId: String, untilMillis: Long): Boolean = mutate { renewFileExpiry(chatId, untilMillis) > 0 }

  suspend fun setFileTokens(chatId: String, tokens: Int) {
    mutate { setFileTokens(chatId, tokens) }
  }

  /** Una domanda scritta in PampAI: il contatore e l'ultima domanda della chat (`AiAssistChatRecord.last`). */
  suspend fun recordQuestion(chatId: String, question: String, answer: String, outcome: String, atMillis: Long, requestId: String?) {
    mutate { recordQuestion(chatId, question, answer, outcome, atMillis, requestId) }
  }

  // ── L2 · la guardia delle revoche (scheletro: prove rosse) ─────────────────────────────────────────────────

  fun beginOwnerRevoke(owner: String) = Unit

  fun endOwnerRevoke(owner: String, isAllowed: () -> Boolean) = Unit

  fun advanceOwnerGeneration(owner: String) = Unit

  fun advanceAllGeneration() = Unit

  /** La generazione minima accettata per [owner] (per le prove). */
  internal fun acceptedGeneration(owner: String): Long = 0L

  /** I percorsi delle copie che una chat tiene: le altre in `kept/` sono orfane. */
  suspend fun referencedPaths(): Set<String> = query { filePaths().toSet() }

  /** Toglie la riga della chat e i suoi turni (in quest'ordine, in una transazione). La copia la toglie il repository. */
  suspend fun deleteChatRow(chatId: String) {
    mutate { removeChat(chatId) }
  }

  private suspend fun AssistChatDao.removeChat(chatId: String) {
    database().withTransaction {
      deleteTurns(chatId)
      delete(chatId)
    }
  }

  internal companion object {
    /** Quanto aspetta l'avvio dei dati chi chiede da un filo qualunque. */
    const val WAIT_MILLIS = 10_000L

    /** Sul filo principale (l'Activity di passaggio): poco, poi «nessuna chat» e PampAI si apre sulla home. */
    const val MAIN_WAIT_MILLIS = 1_500L
  }
}

/** La voce dell'engine dalla riga di `assist_chats`. */
internal fun AssistChatEntity.toRecord(): AiAssistChatRecord {
  val file = filePath?.let { path ->
    val from = filePageFrom
    val to = filePageTo
    AiAssistChatFile(
      path = path,
      name = fileName.orEmpty(),
      type = fileType ?: fileMime.orEmpty(),
      form = fileForm ?: AiAssistFileForm.Original,
      mime = fileMime ?: fileType.orEmpty(),
      bytes = fileBytes ?: 0L,
      sha256 = fileSha256.orEmpty(),
      pages = if (from != null && to != null) AiAssistPageRange(from, to, filePageOf) else null,
      chars = fileChars,
      untilMillis = fileUntilMillis ?: 0L,
    )
  }
  val last = lastQuestion?.let { AiAssistChatLast(it, lastAnswer.orEmpty(), lastOutcome ?: AiAssistHistoryEntry.OutcomeDone, lastRequestId) }
  return AiAssistChatRecord(
    chatId = chatId,
    owner = owner,
    ready = ready,
    createdAtMillis = createdAtMillis,
    file = file,
    fileRemovedAtMillis = fileRemovedAtMillis,
    questions = questions,
    lastAtMillis = lastAtMillis,
    last = last,
    fileTokens = fileTokens,
    fileName = fileName,
    fileType = fileType,
    text = text,
    untrusted = untrusted,
  )
}

/** La riga di `assist_chats` dalla voce dell'engine, coi metadati di PampAI della riga di prima ([old]). */
internal fun AiAssistChatRecord.toEntity(old: AssistChatEntity?): AssistChatEntity {
  val f = file
  // Il segno non fidato non torna mai indietro, nemmeno se la voce dell'ospite e' di prima.
  val marked = untrusted || old?.untrusted == true
  return AssistChatEntity(
    chatId = chatId,
    owner = owner,
    ready = ready,
    createdAtMillis = createdAtMillis,
    text = text,
    untrusted = marked,
    sourceKind = old?.sourceKind ?: if (text) ASSIST_SOURCE_TEXT else ASSIST_SOURCE_FILE,
    title = old?.title,
    toolsEnabled = (old?.toolsEnabled ?: false) && !marked,
    selectedProvider = old?.selectedProvider,
    selectedModel = old?.selectedModel,
    filePath = f?.path,
    fileName = f?.name ?: fileName,
    fileType = f?.type ?: fileType,
    fileForm = f?.form,
    fileMime = f?.mime,
    fileBytes = f?.bytes,
    fileSha256 = f?.sha256,
    filePageFrom = f?.pages?.from,
    filePageTo = f?.pages?.to,
    filePageOf = f?.pages?.of,
    fileChars = f?.chars,
    fileUntilMillis = f?.untilMillis,
    fileRemovedAtMillis = fileRemovedAtMillis,
    questions = questions,
    lastAtMillis = lastAtMillis,
    lastQuestion = last?.question,
    lastAnswer = last?.answer,
    lastOutcome = last?.outcome,
    lastRequestId = last?.requestId,
    fileTokens = fileTokens,
  )
}
