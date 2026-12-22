package dev.pampa.pampai.core.assistant.assist.files

import android.os.Looper
import android.util.Log
import androidx.room.withTransaction
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatFile
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatRecord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatStore
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPdfPages
import dev.pampa.pampai.core.assistant.assist.texts.AssistChatTitle
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_FILE
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_TEXT
import dev.pampa.pampai.core.assistant.db.AssistChatDao
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.AssistPendingFileDeleteEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.usable
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
 *   filo principale); se i dati non arrivano una lettura vede «nessuna chat» e una scrittura lancia. Le letture in tempo
 *   reale ([observeChats], [observeChat], [observeTurns]) aspettano l'avvio prima di aprire il database. Il passo della
 *   pulizia dell'avvio lavora dentro [duringStartup], col database gia' aperto.
 * - **Le scritture di PampAI** ([mutate]) passano su [io] prima di prendere il lucchetto: mai un blocco sul filo di chi
 *   chiama (il filo principale di un ViewModel).
 * - **La guardia delle revoche** (L2, come K4 di `AssistHistoryStore`, senza l'orologio): «Dimentica l'app»
 *   ([beginOwnerRevoke], [endOwnerRevoke]), «Togli la cronologia» ([advanceOwnerGeneration]) e «Svuota tutto»
 *   ([advanceAllGeneration]) alzano la generazione minima accettata sotto lo stesso lucchetto di [put]. Una chat nasce con
 *   la generazione del suo primo [put]; un [put] di una chat tolta (anche dall'ospite: una chat in attesa fermata dalla
 *   revoca), di una chat di prima della revoca, durante «Dimentica l'app» o prima che l'app abbia di nuovo il si' **non
 *   scrive** e toglie subito la copia che porta (con l'archivio delle copie, [copies]; se non va via resta in
 *   `assist_pending_deletes`). Cosi' un file arrivato a meta' di una revoca non fa riapparire ne' la chat ne' la copia.
 * - **`last` non torna indietro** (L4): un [put] con un'ultima domanda piu' vecchia di quella salvata (l'ospite che
 *   finisce tardi una domanda dell'app, dopo una scritta in PampAI) conta la domanda ma tiene la `last` piu' nuova;
 *   l'ordine e' quello dei turni (`assist_chat_turns.seq`), poi l'ora.
 * - Mai nomi di file, `chatId`, percorsi o testi nei log (SEC-35): [discard] scrive al piu' un messaggio fisso col solo
 *   tipo d'eccezione.
 * - **F12.pampai.19 · i fili importati** ([runImportWrite]): stesso lucchetto, una transazione, e nessun import durante
 *   una revoca o una cancellazione delle chat dell'app ([beginOwnerClear]) o di tutte ([beginAllClear]).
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
  /** L3/R2: conteggio pagine PDF al confine di [put], cosi' un PDF intero non tagliato non entra mai in Room. */
  private val pdfPages: () -> AiAssistPdfPages? = { null },
  /**
   * F12.pampai.6a · La ricerca di «Dalle app» (`engine-search`): ogni chat scritta entra nell'indice, ogni chat tolta
   * (anche da una revoca o da «Svuota tutto») ne esce subito. Null: nessun indice (le prove di .4b/.4c/.19).
   */
  private val search: () -> PampaiSearchEngine? = { null },
  /** Le domande scritte in PampAI e non ancora arrivate nella chat: se ne vanno con lei. */
  private val questions: AssistPendingQuestions? = null,
) : AiAssistChatStore, AssistPendingDeletes {

  @Inject constructor(
    database: dagger.Lazy<PampaiDatabase>,
    startup: DataStartup,
    storage: dagger.Lazy<PampaiAssistFileStorage>,
    pdfPages: dagger.Lazy<PdfBoxAssistPdfPages>,
    search: dagger.Lazy<PampaiSearchEngine>,
    questions: AssistPendingQuestions,
  ) : this(
    database = { database.get() },
    ready = { startup.usable },
    awaitReady = { millis -> withTimeoutOrNull(millis) { startup.state.first { it.usable } } != null },
    // L2/L9: l'archivio delle copie (pigro: l'archivio prende il registro per la coda delle cancellazioni).
    copies = { storage.get() },
    pdfPages = { pdfPages.get() },
    search = { search.get() },
    questions = questions,
  )

  /** Le domande non ancora arrivate di ogni chat, anche di quelle che non ci sono piu' («Svuota tutto»). */
  internal fun forgetPendingQuestions() {
    questions?.forgetAll()
  }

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

  /**
   * F12.pampai.19 (PA-22): aspetta esclusivamente `DataStartup.usable` ([ready]), ignorando [startupDepth] che vale solo
   * per i passi interni della pulizia d'avvio: un import da Binder non puo' mai confermare mentre l'avvio e' in corso.
   */
  private fun ensureDataStartupReady(): Boolean {
    if (ready()) return true
    val waited = runBlocking { awaitReady(if (onMainThread()) MAIN_WAIT_MILLIS else WAIT_MILLIS) }
    return waited && ready()
  }

  private fun <T> read(fallback: T, wait: Boolean = true, block: suspend AssistChatDao.() -> T): T {
    if (!(if (wait) ensureUsable() else usable())) return fallback
    return runBlocking(io) { dao().block() }
  }

  private fun <T> write(block: suspend AssistChatDao.() -> T): T {
    check(ensureUsable()) { "dati non pronti" }
    return synchronized(this) { runBlocking(io) { dao().block() } }
  }

  /**
   * Una scrittura di PampAI (sospesa): prima su [io] (L7: mai il lucchetto o il database sul filo di chi chiama), poi lo
   * stesso lucchetto dell'ospite.
   */
  private suspend fun <T> mutate(block: suspend AssistChatDao.() -> T): T {
    if (!usable() && !awaitReady(WAIT_MILLIS)) error("dati non pronti")
    return withContext(io) { synchronized(this@AssistChatStore) { runBlocking(io) { dao().block() } } }
  }

  /** L7 (PA-22): le letture in tempo reale aprono il database solo dopo l'avvio dei dati. */
  private suspend fun awaitUsable() {
    while (!usable()) {
      if (awaitReady(WAIT_MILLIS)) break
    }
  }

  private suspend fun <T> query(block: suspend AssistChatDao.() -> T): T {
    if (!usable() && !awaitReady(WAIT_MILLIS)) error("dati non pronti")
    return kotlinx.coroutines.withContext(io) { dao().block() }
  }

  // ── per l'ospite dell'engine ──────────────────────────────────────────────────────────────────────────────

  override fun get(chatId: String): AiAssistChatRecord? = read(null) { get(chatId)?.toRecord() }

  /** Hook di test: gira prima del lucchetto in [put], per riprodurre la corsa pre-primo-put (L2/R1). */
  @Volatile internal var beforePut: ((AiAssistChatRecord) -> Unit)? = null

  override fun put(record: AiAssistChatRecord) {
    // L2/R1 + F12.pampai.4c (Opus #2, Sol #3): leggi e consuma la generazione di ammissione sul filo chiamante
    // (prima di `write`, che cambia filo con `runBlocking(io)`). I due ThreadLocal sono separati: per chat di testo
    // (v5) conta `lastReadyGeneration` (impostata da `ready()` in `v5Refusal` qualunque fosse un eventuale residuo v4
    // sul filo Binder); per chat file (v4) `pendingFileAdmission` con fallback a `lastReadyGeneration`.
    val admitted = if (!record.ready) {
      val gen = if (record.text) {
        lastReadyGeneration.get()
      } else {
        pendingFileAdmission.get()?.takeIf { it.owner == record.owner }?.generation ?: lastReadyGeneration.get()
      }
      pendingFileAdmission.remove()
      lastReadyGeneration.remove()
      gen
    } else {
      null
    }
    beforePut?.invoke(record)
    val file = record.file
    val pages = file?.pages
    val needsPageCheck = file != null &&
      file.form == AiAssistFileForm.Original &&
      AiAssistFileTypes.isPdf(file.mime) &&
      pages != null &&
      !pages.whole
    val checker = if (needsPageCheck) pdfPages() else null
    if (needsPageCheck && checker != null) {
      val existingPath = get(record.chatId)?.file?.path
      if (file!!.path != existingPath) {
        val local = java.io.File(file.path)
        val counted = try {
          if (local.isFile) checker.count(local) else -1
        } catch (ignored: Throwable) {
          -1
        }
        if (counted != pages!!.count) {
          // L3/R2: un PDF intero (o illeggibile) spacciato per taglio parziale non entra mai in Room e va via subito
          // dal disco, anche se il modello diventa incompatibile prima che la domanda raggiunga l'esecutore.
          discard(file.path)
          throw AiAssistException(AiAssistError(AiAssistError.FileUnreadable))
        }
      }
    }
    val refused = write {
      database().withTransaction {
        val old = get(record.chatId)
        // L2: una chat tolta, di prima di una revoca o durante «Dimentica l'app» non si scrive (ne' si ricrea).
        if (refuses(record, old, admitted)) return@withTransaction Refused(record.file?.path?.takeIf { it != old?.filePath })
        // G2-01 + G2-02 + G2-03 (Opus N1):
        // - Per le chat di testo v5 (`record.text`) su una riga gia' creata (`old != null`), `AssistExecutor.saveTextTurn`
        //   (via `appendTurn`, sempre in `NonCancellable`) e' l'UNICO proprietario di `turns`, `questions`, `title` e
        //   `last*` (gia' ripuliti da D-24). Qui `put` aggiorna solo `ready`/`untrusted` senza mai incrementare
        //   `questions` (impossibile raddoppiare su «Ferma»/watchdog anche con turni precedenti) e senza mai scrivere
        //   `record.last.answer` grezzo di `recordTextChat` in Room o nel WAL (impossibile far filtrare eco D-24!).
        // - Se il watchdog dell'host segnala `timeout` su una `requestId`, lo annotiamo (solo codice, zero testo) e lo
        //   allineiamo sia se il turno esiste gia' sia quando `appendTurn` lo salvera' un istante dopo.
        // - Per le chat dei file v4 (`!record.text`) resta invariato il comportamento originale di `.4b`.
        val incomingReq = record.last?.requestId
        val incomingOutcome = record.last?.outcome
        if (record.text && old != null) {
          val promotedReady = record.ready || old.ready
          val merged = record.toEntity(old, keepLast = true, questionsOverride = old.questions).copy(ready = promotedReady)
          upsert(merged)
          if (incomingReq != null && incomingOutcome == AiAssistError.Timeout) {
            if (turnSeq(record.chatId, incomingReq) != null) {
              updateTurnOutcome(record.chatId, incomingReq, AiAssistError.Timeout)
              updateLastOutcome(record.chatId, incomingReq, AiAssistError.Timeout)
            } else {
              synchronized(hostTimeouts) { hostTimeouts["${record.chatId}|$incomingReq"] = true }
            }
          }
        } else {
          val sanitized = if (record.text && record.last != null) {
            val cleaned = stripFieldBlocks(record.last!!.answer)
            if (cleaned != record.last!!.answer) record.copy(last = record.last!!.copy(answer = cleaned)) else record
          } else {
            record
          }
          val effectiveQuestions = if (old == null) sanitized.questions else maxOf(sanitized.questions, old.questions)
          val keepLast = old != null && olderLast(old, sanitized)
          upsert(sanitized.toEntity(old, keepLast = keepLast, questionsOverride = effectiveQuestions))
        }
        null
      }
    }
    // La copia che la voce rifiutata portava non la tiene nessuno: via subito (fuori dalla transazione).
    refused?.path?.let(::discard)
    // F12.pampai.6a: la chat scritta (fuori dalla transazione) entra nell'indice di ricerca.
    if (refused == null) indexedNow { indexAssistChat(record.chatId) }
  }

  override fun remove(chatId: String) {
    write { removeChat(chatId) }
  }

  /** Un [put] rifiutato dalla guardia: la copia nuova che portava (null se nessuna, o se e' quella della riga). */
  private class Refused(val path: String?)

  /** Toglie una copia che nessuna chat tiene; una cancellazione fallita resta in `assist_pending_deletes`. */
  private fun discard(path: String) {
    try {
      copies()?.delete(path)
    } catch (e: CopyNotQueuedException) {
      // L9/R7 (SEC-35): ne' tolta ne' segnata in P-15; solo tipo errore nel log, mai path o chatId.
      runCatching { Log.w(TAG, "copia scartata non tolta e non segnata (${e.cause?.let { it::class.java.simpleName } ?: "?"})") }
    } catch (ignored: java.io.IOException) {
      // gia' in assist_pending_deletes
    } catch (e: Exception) {
      runCatching { Log.w(TAG, "copia scartata non tolta (${e::class.java.simpleName})") }
    }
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

  fun observeChats(): Flow<List<AssistChatEntity>> = flow {
    awaitUsable()
    emitAll(dao().observeAll())
  }

  fun observeChat(chatId: String): Flow<AssistChatEntity?> = flow {
    awaitUsable()
    emitAll(dao().observe(chatId))
  }

  suspend fun turns(chatId: String): List<AssistChatTurnEntity> = query { turns(chatId) }

  fun observeTurns(chatId: String): Flow<List<AssistChatTurnEntity>> = flow {
    awaitUsable()
    emitAll(dao().observeTurns(chatId))
  }

  /**
   * Il turno in coda alla chat, col numero dopo l'ultimo ([AssistChatTurnEntity.seq] si ignora), e per una domanda
   * scritta in PampAI ([last]) il contatore e l'ultima domanda della chat: **insieme o niente** (L6), in una transazione.
   * Deduplica per `(chatId, requestId)` (F12.pampai.4c): se il turno con lo stesso `requestId` esiste gia', ritorna la
   * riga esistente senza duplicare ne' ricontare. Alla prima domanda di una chat di testo senza titolo salva [title].
   * Null se la chat non c'e' piu' (tolta mentre la domanda finiva): un turno non resta mai senza la sua chat. Un errore
   * del database esce (chi chiama non conta un successo che non si e' salvato).
   */
  suspend fun appendTurn(
    turn: AssistChatTurnEntity,
    last: AiAssistChatLast? = null,
    title: String? = null,
    clearAnswerOnTimeout: Boolean = false,
  ): AssistChatTurnEntity? = mutate {
    database().withTransaction {
      val chat = get(turn.chatId) ?: return@withTransaction null
      val existing = turn.requestId?.let { turnByRequestId(turn.chatId, it) }
      if (existing != null) return@withTransaction existing
      val seq = lastSeq(turn.chatId) + 1
      // G2-02 + G2-01: se il watchdog dell'host aveva gia' chiuso questa requestId con `timeout` prima del `finally`
      // di `saveTextTurn`, applica sempre `timeout` (anche su esito locale `done`) e, se il turno includeva un blocco
      // `<field-…>` (`clearAnswerOnTimeout`), non persiste alcuna risposta parziale ne' in turno ne' in `lastAnswer`.
      val watchdogTimedOut = turn.requestId?.let { reqId ->
        synchronized(hostTimeouts) { hostTimeouts.remove("${turn.chatId}|$reqId") == true }
      } == true
      val effectiveOutcome = if (watchdogTimedOut) AiAssistError.Timeout else turn.outcome
      val effectiveAnswer = if (watchdogTimedOut && clearAnswerOnTimeout) "" else turn.answer
      val saved = turn.copy(id = 0L, seq = seq, answer = effectiveAnswer, outcome = effectiveOutcome)
      val id = insertTurn(saved)
      if (chat.text && chat.title == null && !title.isNullOrBlank()) {
        setTitleIfAbsent(turn.chatId, title)
      }
      last?.let { l ->
        val effectiveLast = l.copy(
          answer = if (watchdogTimedOut && clearAnswerOnTimeout) "" else l.answer,
          outcome = effectiveOutcome,
        )
        recordLast(turn.chatId, effectiveLast, turn.createdAtMillis)
      }
      saved.copy(id = id)
    }
  }.also { saved -> if (saved != null) indexed { indexAssistChat(turn.chatId) } }

  /** Gli strumenti di una chat: si accendono solo in una chat fidata. Vero se il valore e' cambiato come chiesto. */
  suspend fun setToolsEnabled(chatId: String, enabled: Boolean): Boolean = mutate { setToolsEnabled(chatId, enabled) > 0 }

  suspend fun setSelectedModel(chatId: String, provider: String?, model: String?) {
    mutate { setSelectedModel(chatId, provider, model) }
  }

  /** Il termine nuovo della copia; falso se la copia non c'e' piu'. */
  suspend fun renewFileExpiry(chatId: String, untilMillis: Long): Boolean = mutate { renewFileExpiry(chatId, untilMillis) > 0 }

  /**
   * L9: la copia della chat non c'e' piu' (scaduta, o sparita dal disco): la riga lo dice subito ([atMillis]) e la chat
   * continua come testo; la copia, se c'e' ancora, va via (o resta in `assist_pending_deletes`). Falso se non c'era.
   */
  suspend fun markFileExpired(chatId: String, atMillis: Long): Boolean {
    val path = mutate {
      database().withTransaction {
        val path = get(chatId)?.filePath ?: return@withTransaction null
        if (expireFile(chatId, atMillis) > 0) path else null
      }
    } ?: return false
    withContext(io) { discard(path) }
    return true
  }

  suspend fun setFileTokens(chatId: String, tokens: Int) {
    mutate { setFileTokens(chatId, tokens) }
  }

  /**
   * Una domanda scritta in PampAI: il contatore e l'ultima domanda della chat (`AiAssistChatRecord.last`), che non torna
   * mai indietro (L4).
   */
  suspend fun recordQuestion(chatId: String, question: String, answer: String, outcome: String, atMillis: Long, requestId: String?) {
    mutate { database().withTransaction { recordLast(chatId, AiAssistChatLast(question, answer, outcome, requestId), atMillis) } }
    indexed { indexAssistChat(chatId) }
  }

  /** Conta la domanda; `last` diventa [last] solo se non c'e' gia' un turno piu' nuovo (L4) o gia' contato (G2-02). */
  private suspend fun AssistChatDao.recordLast(chatId: String, last: AiAssistChatLast, atMillis: Long) {
    val old = get(chatId) ?: return
    val alreadyCounted = last.requestId != null && last.requestId == old.lastRequestId
    when {
      alreadyCounted -> {
        // G2-02: «Ferma» / watchdog ha fatto scrivere `recordTextChat` prima del `finally` di `saveTextTurn`.
        // Aggiorna `last` (con l'eventuale risposta ripulita D-24) senza incrementare `questions` una seconda volta.
        updateLastWithoutCount(chatId, last.question, last.answer, last.outcome, atMillis, last.requestId)
      }
      older(chatId, last.requestId, old.lastRequestId, atMillis, old.lastAtMillis) -> countQuestion(chatId)
      else -> recordQuestion(chatId, last.question, last.answer, last.outcome, atMillis, last.requestId)
    }
  }

  /** L4: la `last` di [record] e' piu' vecchia di quella di [old]? */
  private suspend fun AssistChatDao.olderLast(old: AssistChatEntity, record: AiAssistChatRecord): Boolean {
    val last = record.last ?: return false
    return older(old.chatId, last.requestId, old.lastRequestId, record.lastAtMillis, old.lastAtMillis)
  }

  /**
   * L4: la domanda [incoming] viene prima di quella salvata ([stored])? L'ordine dei turni della chat (`seq`), se ci sono
   * tutti e due; se no l'ora. La stessa domanda non e' mai piu' vecchia di se'.
   */
  private suspend fun AssistChatDao.older(chatId: String, incoming: String?, stored: String?, atMillis: Long?, storedAtMillis: Long?): Boolean {
    if (incoming != null && incoming == stored) return false
    if (incoming != null && stored != null) {
      val a = turnSeq(chatId, incoming)
      val b = turnSeq(chatId, stored)
      if (a != null && b != null) return a < b
      // L4/R3: una chiusura senza riga di turno (es. insert turno fallito) non sovrascrive mai una `last`
      // sostenuta da un turno persistito, e viceversa un turno persistito prevale su uno privo di riga.
      if (a == null && b != null) return true
      if (a != null && b == null) return false
    }
    return atMillis != null && storedAtMillis != null && atMillis < storedAtMillis
  }

  // ── L2 · la guardia delle revoche ─────────────────────────────────────────────────────────────────────────
  //
  // Lo stato vive in memoria, sotto [guardLock] (mai tenuto mentre si usa il database). Chi lo cambia prende prima anche
  // il lucchetto delle scritture (lo stesso di [put]): un [put] gia' partito finisce prima, quelli dopo vedono il numero
  // nuovo, e la lista delle chat da togliere letta dopo la contiene.

  private data class PendingAdmission(val owner: String, val generation: Long)

  private val guardLock = Any()
  private var generation = 0L
  private var minForAll = 0L
  private val minByOwner = HashMap<String, Long>()
  private val revoking = HashMap<String, Int>()
  /** F12.pampai.19: le cancellazioni delle chat in corso, per app e di tutte (sotto [guardLock]). */
  private val clearingOwner = HashMap<String, Int>()
  private var clearingAll = 0
  /** F12.pampai.19: domande locali di PampAI in corso per `chatId` (dalla lettura storia al salvataggio turno). */
  private val activeLocalAsks = HashMap<String, Int>()
  private val gates = HashMap<String, () -> Boolean>()
  private val chatGenerations = bounded<Long>()
  private val removed = bounded<Boolean>()
  /** G2-02: requestId chiuse dal watchdog con `timeout` prima del `finally` di `saveTextTurn` (solo ID, zero contenuto). */
  private val hostTimeouts = bounded<Boolean>()
  private val pendingFileAdmission = ThreadLocal<PendingAdmission>()
  private val lastReadyGeneration = ThreadLocal<Long>()

  /**
   * L2/R1: l'ospite apre l'ammissione di una chat con file su questo filo (`reader.providerOwner`). Fissa il proprietario
   * e la generazione corrente cosi' uno svuotamento fra `sessions[id] = it` e il primo `put(ready=false)` e' rilevato.
   */
  internal fun markAdmissionStart(owner: String) {
    val gen = synchronized(guardLock) { generation }
    pendingFileAdmission.set(PendingAdmission(owner, gen))
  }

  /**
   * L2/R1 + F12.pampai.4c (Opus #2, Sol #3): aggiorna la generazione sul filo corrente subito prima di
   * `sessions[id] = it` (`ready()`). Imposta sempre `lastReadyGeneration` (usato dalle chat di testo v5, indipendente
   * da eventuali residui v4 sul filo Binder) e aggiorna anche `pendingFileAdmission` se presente. Se `!ready`, ripulisce.
   */
  internal fun refreshAdmissionOnThread(ready: Boolean) {
    if (ready) {
      val gen = synchronized(guardLock) { generation }
      lastReadyGeneration.set(gen)
      pendingFileAdmission.get()?.let { current ->
        pendingFileAdmission.set(current.copy(generation = gen))
      }
    } else {
      clearThreadAdmission()
    }
  }

  /** Sol #3: ripulisce eventuali residui di ammissione sul filo Binder all'ingresso di ogni nuova chiamata provider. */
  fun clearThreadAdmission() {
    pendingFileAdmission.remove()
    lastReadyGeneration.remove()
  }

  /** «Dimentica l'app» comincia: finche' non finisce, nessuna scrittura delle chat di [owner]. */
  fun beginOwnerRevoke(owner: String) {
    synchronized(this) {
      synchronized(guardLock) { revoking[owner] = (revoking[owner] ?: 0) + 1 }
    }
  }

  /**
   * «Dimentica l'app» e' finita: le chat di [owner] di prima non tornano, e una chat nuova nasce solo quando l'app ha di
   * nuovo il si' ([isAllowed]).
   */
  fun endOwnerRevoke(owner: String, isAllowed: () -> Boolean) {
    synchronized(this) {
      synchronized(guardLock) {
        minByOwner[owner] = ++generation
        gates[owner] = isAllowed
        val left = (revoking[owner] ?: 1) - 1
        if (left <= 0) revoking.remove(owner) else revoking[owner] = left
      }
    }
  }

  /** «Togli la cronologia» (e «Dimentica l'app»): le chat di [owner] di adesso non tornano. */
  fun advanceOwnerGeneration(owner: String) {
    synchronized(this) {
      synchronized(guardLock) { minByOwner[owner] = ++generation }
    }
  }

  /** «Svuota tutto»: nessuna chat di adesso torna. */
  fun advanceAllGeneration() {
    synchronized(this) {
      synchronized(guardLock) {
        minForAll = ++generation
        // Le voci vecchie non servono piu': una riga esistente senza chiave vale 0 < minForAll.
        chatGenerations.entries.removeIf { it.value < minForAll }
      }
    }
  }

  /** La generazione minima accettata per [owner] (per le prove). */
  internal fun acceptedGeneration(owner: String): Long = synchronized(guardLock) { minFor(owner) }

  private fun minFor(owner: String): Long = maxOf(minByOwner[owner] ?: 0L, minForAll)

  /**
   * Sotto il lucchetto delle scritture: [record] non si scrive? Una chat nuova ([old] null) nasce solo se non e' stata
   * tolta, se non c'e' una revoca in corso, se l'app ha il si' dopo una «Dimentica l'app» e se non e' di prima di una
   * cancellazione; allora prende la generazione di adesso. Una chat che c'e' si aggiorna solo fuori da una revoca e se
   * non e' di prima di una cancellazione (le chat di prima di questo processo valgono 0).
   */
  private fun refuses(record: AiAssistChatRecord, old: AssistChatEntity?, admitted: Long?): Boolean = synchronized(guardLock) {
    val owner = record.owner
    if ((revoking[owner] ?: 0) > 0) return true
    val min = minFor(owner)
    if (old != null) return (chatGenerations[record.chatId] ?: 0L) < min
    if (removed.containsKey(record.chatId)) return true
    val gate = gates[owner]
    if (gate != null) {
      if (!runCatching { gate() }.getOrDefault(false)) return true
      gates.remove(owner)
    }
    val known = chatGenerations[record.chatId]
    if (known != null && known < min) return true
    // L2/R1: chat nuova ammessa su questo filo prima di «Togli la cronologia» o «Svuota tutto»:
    // rifiutata e segnata tolta, cosi' anche l'eventuale `commit` successivo (ready=true) la scarta.
    if (!record.ready && admitted != null && admitted < min) {
      removed[record.chatId] = true
      return true
    }
    if (known == null) chatGenerations[record.chatId] = admitted ?: generation
    false
  }

  /** Una chat tolta non si ricrea piu' (i `chatId` sono a caso, uno per chat). */
  private fun forget(chatId: String) {
    synchronized(guardLock) {
      removed[chatId] = true
      chatGenerations.remove(chatId)
    }
  }

  /** I percorsi delle copie che una chat tiene: le altre in `kept/` sono orfane. */
  suspend fun referencedPaths(): Set<String> = query { filePaths().toSet() }

  /** Toglie la riga della chat e i suoi turni (in quest'ordine, in una transazione). La copia la toglie il repository. */
  suspend fun deleteChatRow(chatId: String) {
    mutate { removeChat(chatId) }
  }

  private suspend fun AssistChatDao.removeChat(chatId: String) {
    forget(chatId)
    database().withTransaction {
      deleteTurns(chatId)
      // F12.pampai.19: anche il filo importato della chat (difesa in profondita' oltre a `ON DELETE CASCADE`).
      database().assistImportedThreads().deleteByChatId(chatId)
      delete(chatId)
    }
    questions?.forget(chatId)
    // F12.pampai.6a: fuori subito anche dall'indice di ricerca (elimina dalla pagina, revoca, «Svuota tutto»).
    indexed { removeAssistChat(chatId) }
  }

  /** F12.pampai.6a · Un filo importato appena confermato ([runImportWrite]) entra nell'indice di ricerca. */
  internal fun indexImported(chatId: String) = indexedNow { indexAssistImport(chatId) }

  /**
   * F12.pampai.6a · Segna una scrittura nell'indice di ricerca: si accoda e torna subito, e un indice che non risponde
   * non ferma mai la scrittura in Room (solo il tipo dell'errore nel log, SEC-35).
   */
  private suspend fun indexed(block: suspend PampaiSearchEngine.() -> Unit) {
    try {
      search()?.block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      runCatching { Log.w(TAG, "indice di ricerca non aggiornato (${e::class.java.simpleName})") }
    }
  }

  private fun indexedNow(block: suspend PampaiSearchEngine.() -> Unit) {
    runBlocking { indexed(block) }
  }

  // ── F12.pampai.19 · i fili importati (`assist_import`, P-04) ──────────────────────────────────────────────────

  /**
   * «Togli la cronologia» / «Dimentica l'app» di [owner] comincia a togliere le chat (`AssistChatRepository.deleteAppChats`):
   * finche' non finisce ([endOwnerClear]) nessun filo di [owner] si importa. Prende il lucchetto delle scritture: un import
   * gia' in transazione finisce prima, e la lista delle chat da togliere letta dopo lo contiene.
   */
  fun beginOwnerClear(owner: String) {
    synchronized(this) {
      synchronized(guardLock) { clearingOwner[owner] = (clearingOwner[owner] ?: 0) + 1 }
    }
  }

  /** Fine di [beginOwnerClear] (in un `finally`). */
  fun endOwnerClear(owner: String) {
    synchronized(guardLock) {
      val left = (clearingOwner[owner] ?: 1) - 1
      if (left <= 0) clearingOwner.remove(owner) else clearingOwner[owner] = left
    }
  }

  /** «Svuota tutto» comincia (`AssistChatRepository.deleteAllChats`): nessun filo di nessuna app si importa. */
  fun beginAllClear() {
    synchronized(this) {
      synchronized(guardLock) { clearingAll++ }
    }
  }

  /** Fine di [beginAllClear] (in un `finally`). */
  fun endAllClear() {
    synchronized(guardLock) { if (clearingAll > 0) clearingAll-- }
  }

  /**
   * F12.pampai.19: segnala l'inizio di una domanda locale («Continua in PampAI») su [chatId], prima di leggere la storia
   * e fino al `finally` dopo il salvataggio del turno ([endLocalAsk]). Serializzato sotto il monitor delle scritture: un
   * reimport sostitutivo in questa finestra non conferma e non riscrive la storia sotto i piedi di Aria, mentre un retry
   * identico resta `AlreadyImported`. Nessun'attesa su `chatQueue` dentro il monitor (zero deadlock).
   */
  fun beginLocalAsk(chatId: String) {
    synchronized(this) {
      synchronized(guardLock) { activeLocalAsks[chatId] = (activeLocalAsks[chatId] ?: 0) + 1 }
    }
  }

  /** Fine di [beginLocalAsk] (in un `finally`). */
  fun endLocalAsk(chatId: String) {
    synchronized(this) {
      synchronized(guardLock) {
        val left = (activeLocalAsks[chatId] ?: 1) - 1
        if (left <= 0) activeLocalAsks.remove(chatId) else activeLocalAsks[chatId] = left
      }
    }
  }

  /** Vero se su [chatId] e' in corso una domanda locale di PampAI (chiamabile sotto il monitor delle scritture). */
  internal fun hasActiveLocalAsk(chatId: String): Boolean = synchronized(guardLock) { (activeLocalAsks[chatId] ?: 0) > 0 }

  /**
   * La scrittura di un filo importato di [owner] (`PampaiAssistChatImporter.saveComplete`):
   * - **PA-22**: verifica esclusivamente `DataStartup.usable` ([ensureDataStartupReady] prima e [ready] di nuovo sotto
   *   il monitor, prima di aprire `database()`), ignorando [startupDepth]; se l'avvio e' in corso o fallito lancia, e
   *   l'engine risponde `save_failed` senza mai confermare;
   * - gira sotto il monitor delle scritture (lo stesso di [put], [appendTurn], [deleteChatRow] e della guardia delle
   *   revoche) e in **una** transazione Room;
   * - lancia durante una revoca («Dimentica l'app») o una cancellazione («Togli la cronologia» / «Svuota tutto»): un filo
   *   che verrebbe tolto un istante dopo non si conferma mai;
   * - ignora [gates] (l'engine ammette `ScopeImport` purche' l'app non sia `Denied`, anche dopo «Dimentica l'app»);
   * - le chat importate non entrano in [chatGenerations]: il loro `chatId` e' generato a caso in PampAI e non torna mai
   *   all'app chiamante, e le continuazioni locali usano [appendTurn] (non [put]).
   */
  internal fun <T> runImportWrite(owner: String, block: suspend (PampaiDatabase) -> T): T {
    check(ensureDataStartupReady()) { "dati non pronti" }
    return synchronized(this) {
      check(ready()) { "dati non pronti" }
      val busy = synchronized(guardLock) {
        (revoking[owner] ?: 0) > 0 || (clearingOwner[owner] ?: 0) > 0 || clearingAll > 0
      }
      check(!busy) { "revoca o cancellazione in corso" }
      runBlocking(io) {
        val db = database()
        db.withTransaction { block(db) }
      }
    }
  }

  internal companion object {
    /** Quante chat la guardia ricorda (le generazioni e quelle tolte). */
    private const val MAX_TRACKED = 16_384

    private const val TAG = "AssistChatStore"

    private fun <V> bounded(): LinkedHashMap<String, V> = object : LinkedHashMap<String, V>(64, 0.75f, false) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean = size > MAX_TRACKED
    }

    /** Quanto aspetta l'avvio dei dati chi chiede da un filo qualunque. */
    const val WAIT_MILLIS = 10_000L

    /** Sul filo principale (l'Activity di passaggio): poco, poi «nessuna chat» e PampAI si apre sulla home. */
    const val MAIN_WAIT_MILLIS = 1_500L

    private val FIELD_BLOCK_REGEX = Regex("(?s)<field-([0-9a-f]{12})>.*?</field-\\1>")
    private val FIELD_TAG_REGEX = Regex("</?field-[0-9a-f]{12}>")
    private const val FIELD_REDACTED = "[testo del campo non salvato]"

    /** G2-01 (D-24): spoglia eventuali blocchi `<field-…>` da `last.answer` prima che entrino in Room via `put`. */
    internal fun stripFieldBlocks(text: String): String {
      if (!text.contains("field-")) return text
      return FIELD_TAG_REGEX.replace(FIELD_BLOCK_REGEX.replace(text, FIELD_REDACTED), "")
    }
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

/**
 * La riga di `assist_chats` dalla voce dell'engine, coi metadati di PampAI della riga di prima ([old]). Con [keepLast]
 * (L4: la voce porta un'ultima domanda piu' vecchia di quella salvata) l'ultima domanda resta quella di [old].
 */
internal fun AiAssistChatRecord.toEntity(
  old: AssistChatEntity?,
  keepLast: Boolean = false,
  questionsOverride: Int = questions,
): AssistChatEntity {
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
    title = old?.title ?: if (text) AssistChatTitle.derive(last?.question) else null,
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
    questions = questionsOverride,
    lastAtMillis = if (keepLast) old?.lastAtMillis else lastAtMillis,
    lastQuestion = if (keepLast) old?.lastQuestion else last?.question,
    lastAnswer = if (keepLast) old?.lastAnswer else last?.answer,
    lastOutcome = if (keepLast) old?.lastOutcome else last?.outcome,
    lastRequestId = if (keepLast) old?.lastRequestId else last?.requestId,
    fileTokens = fileTokens,
  )
}
