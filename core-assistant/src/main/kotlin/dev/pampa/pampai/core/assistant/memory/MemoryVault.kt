package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryInbox
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.readArchiveState
import java.io.File
import java.util.concurrent.ConcurrentSkipListMap
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Motivo leggibile per cui la cassaforte della memoria non si e' potuta aprire.
 * Non contiene mai il contenuto dei ricordi.
 */
data class MemoryVaultProblem(
  val message: String,
  val detail: String,
)

/** Stato corrente della cassaforte della memoria. */
sealed interface MemoryVaultState {
  /** Non ancora aperta: verra' aperta su IO da DataStartup o alla prima richiesta. */
  data object NotOpened : MemoryVaultState

  /** Cassaforte aperta e pronta, con `AiMemoryBook` e `AiMemoryInbox` collegati. */
  data class Ready(val book: AiMemoryBook, val inbox: AiMemoryInbox) : MemoryVaultState

  /**
   * Cassaforte illeggibile (`AiMemoryBook.open` ha lanciato un'eccezione).
   * Il file non viene mai toccato ne' azzerato; la memoria ripiega in sola lettura su Room.
   */
  data class Unreadable(val problem: MemoryVaultProblem) : MemoryVaultState
}

/**
 * Gestore unico e pigro della cassaforte della memoria (`AiMemoryBook`).
 *
 * - Costruzione leggera (nessun I/O sul filo principale, compatibile con `DataStartupWiringTest`).
 * - Apre la cassaforte una sola volta su IO dentro un `Mutex`.
 * - Se l'apertura fallisce, non scrive ne' cancella nulla: espone [MemoryVaultState.Unreadable] cosi' la UI avvisa
 *   l'utente e `MemoryRepository` ripiega in sola lettura sui ricordi non dimenticati di Room.
 * - F12.pampai.3 (C5): la cassaforte e' **dell'archivio** delle conversazioni in uso ([bindArchive]): `ai-memory` per
 *   `pampai.db`, `ai-memory-<archivio>` per un archivio nuovo dopo «Ricomincia», cosi' due `legacy-1` di archivi diversi
 *   non si mescolano mai.
 * - F12.pampai.3 (C3/C5): prima di pubblicare [MemoryVaultState.Ready] applica le revoche rimaste in attesa
 *   ([MemoryJournal]) e i preparativi registrati ([addPreparer], il passaggio dei ricordi di prima): nessuno vede mai
 *   una cassaforte pronta ma ancora vuota o con un fatto gia' revocato.
 */
@Singleton
class MemoryVault private constructor(
  private val dispatcher: CoroutineDispatcher,
  private val opener: suspend (archive: String?) -> AiMemoryBook,
  internal val journal: MemoryJournal,
  private val archiveProvider: (() -> String)?,
  private val roomSyncProvider: (() -> MemoryRoomSync)?,
) {

  @Inject
  constructor(
    @ApplicationContext context: Context,
    config: AiMemoryConfig,
    database: Provider<PampaiDatabase>,
  ) : this(
    dispatcher = Dispatchers.IO,
    opener = { archive ->
      AiMemoryBook.open(AiMemoryStore.vault(FluidVault.get(context).section(sectionFor(archive), VaultAccess.Device())), config)
    },
    journal = MemoryJournal(File(context.noBackupFilesDir, MemoryJournal.FILE_NAME)),
    archiveProvider = {
      val dir = context.getDatabasePath(PAMPAI_DB_NAME).parentFile
      try {
        if (dir == null) PAMPAI_DB_NAME else readArchiveState(dir).inUse
      } catch (_: Exception) {
        PAMPAI_DB_NAME
      }
    },
    roomSyncProvider = { database.get().let { db -> MemoryRoomSync(db.memories(), db.durable()) } },
  )

  /** Per le prove: una cassaforte su un deposito di prova, senza archivio e con il registro in memoria. */
  internal constructor(
    opener: suspend () -> AiMemoryBook,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
  ) : this(dispatcher, { _: String? -> opener() }, MemoryJournal(null), null, null)

  private val mutex = Mutex()
  private val stateFlow = MutableStateFlow<MemoryVaultState>(MemoryVaultState.NotOpened)
  private val problemState = MutableStateFlow<MemoryVaultProblem?>(null)
  private val preparers = ConcurrentSkipListMap<String, suspend (AiMemoryBook) -> Unit>()
  @Volatile private var boundArchive: String? = null
  @Volatile private var openedFor: String? = null
  @Volatile private var roomSync: MemoryRoomSync? = null

  val state: StateFlow<MemoryVaultState> = stateFlow.asStateFlow()

  val problemFlow: StateFlow<MemoryVaultProblem?> = problemState.asStateFlow()

  val book: AiMemoryBook? get() = (stateFlow.value as? MemoryVaultState.Ready)?.book

  val inbox: AiMemoryInbox? get() = (stateFlow.value as? MemoryVaultState.Ready)?.inbox

  val problem: MemoryVaultProblem? get() = problemState.value

  /** L'archivio a cui e' legata la cassaforte (null nelle prove senza archivio). */
  internal val archive: String? get() = boundArchive ?: openedFor ?: archiveProvider?.invoke()

  /** Apre la cassaforte una sola volta su IO; se gia' aperta o gia' rilevata illeggibile, restituisce lo stato. */
  suspend fun ensureOpen(): MemoryVaultState {
    val current = stateFlow.value
    if (current !is MemoryVaultState.NotOpened) return current
    return openLocked(retryIfUnreadable = false)
  }

  /**
   * Riprova l'apertura su IO anche se in precedenza risultava illeggibile. Non scrive ne' azzera mai il file, e pubblica
   * [MemoryVaultState.Ready] solo dopo le revoche in attesa e il passaggio (C5, Sol M11).
   */
  suspend fun retryOpen(): MemoryVaultState {
    val current = stateFlow.value
    if (current is MemoryVaultState.Ready) return current
    return openLocked(retryIfUnreadable = true)
  }

  /** Restituisce l'inbox collegata allo stesso [AiMemoryBook], aprendo la cassaforte su IO se serve. */
  suspend fun requireInbox(): AiMemoryInbox? = (ensureOpen() as? MemoryVaultState.Ready)?.inbox

  /** Chi applica le revoche in attesa anche su Room (lo registra `MemoryRepository` nelle prove senza Hilt). */
  internal fun useRoomSync(sync: MemoryRoomSync) {
    if (roomSyncProvider == null && roomSync == null) roomSync = sync
  }

  private fun roomSync(): MemoryRoomSync? = roomSync ?: roomSyncProvider?.invoke()?.also { roomSync = it }

  /**
   * Un preparativo da fare a ogni apertura, dopo le revoche in attesa e prima di pubblicare la cassaforte pronta (il
   * passaggio dei ricordi di prima). Gira dentro il lucchetto della cassaforte: non deve richiamare la cassaforte.
   */
  internal fun addPreparer(key: String, block: suspend (AiMemoryBook) -> Unit) {
    preparers[key] = block
  }

  /**
   * Lega la cassaforte all'archivio delle conversazioni [archive] (C5). Se era aperta per un altro archivio, si chiude:
   * la prossima apertura usa la sezione del nuovo archivio.
   */
  internal suspend fun bindArchive(archive: String) = withContext(dispatcher) {
    mutex.withLock {
      boundArchive = archive
      val current = stateFlow.value
      val opened = openedFor
      if (current is MemoryVaultState.NotOpened) return@withLock
      if (opened == null) {
        openedFor = archive
        return@withLock
      }
      if (opened != archive) {
        (current as? MemoryVaultState.Ready)?.book?.close()
        openedFor = null
        problemState.value = null
        stateFlow.value = MemoryVaultState.NotOpened
      }
    }
  }

  private suspend fun openLocked(retryIfUnreadable: Boolean): MemoryVaultState = withContext(dispatcher) {
    mutex.withLock {
      val current = stateFlow.value
      if (current is MemoryVaultState.Ready) return@withLock current
      if (current is MemoryVaultState.Unreadable && !retryIfUnreadable) return@withLock current
      val archive = boundArchive ?: archiveProvider?.invoke()
      var opened: AiMemoryBook? = null
      try {
        val book = opener(archive)
        opened = book
        // C3: le revoche chieste mentre la cassaforte era illeggibile valgono prima di tutto il resto.
        val sync = roomSync()
        for (intent in journal.intents(archive)) {
          if (sync == null) break
          sync.apply(book, intent)
          journal.removeIntent(intent.id)
        }
        // C5: il passaggio dei ricordi di prima, prima che qualcuno veda la cassaforte (mai pronta e vuota).
        for (prepare in preparers.values) prepare(book)
        val ready = MemoryVaultState.Ready(book, AiMemoryInbox(book))
        openedFor = archive
        problemState.value = null
        stateFlow.value = ready
        ready
      } catch (e: CancellationException) {
        opened?.close()
        throw e
      } catch (e: Throwable) {
        opened?.close()
        val problem = MemoryVaultProblem(
          message = UNREADABLE_MESSAGE,
          detail = e.message?.take(200) ?: e::class.java.simpleName,
        )
        val unreadable = MemoryVaultState.Unreadable(problem)
        problemState.value = problem
        stateFlow.value = unreadable
        unreadable
      }
    }
  }

  companion object {
    const val UNREADABLE_MESSAGE =
      "Non riesco a leggere la cassaforte della memoria. Nessun dato è stato cancellato o azzerato: puoi leggere i ricordi di prima in sola lettura finché il problema non si risolve."

    /** La sezione della cassaforte per l'archivio [archive]: quella di sempre per `pampai.db`, una sua per gli altri. */
    fun sectionFor(archive: String?): String =
      if (archive == null || archive == PAMPAI_DB_NAME) AiMemoryBook.VaultSectionName
      else AiMemoryBook.VaultSectionName + "-" + archive.removeSuffix(".db")
  }
}

/**
 * Aggancio pronto per il ponte fra app (F12.pampai.4a1): apre la cassaforte su IO e delega all'[AiMemoryInbox]
 * collegato allo stesso [AiMemoryBook]. Se la cassaforte e' illeggibile, rifiuta senza scrivere nulla.
 */
@Singleton
class MemoryInboxHandle @Inject constructor(private val vault: MemoryVault) {
  suspend fun inbox(): AiMemoryInbox? = vault.requireInbox()

  suspend fun handle(method: String, json: String, caller: AiMemoryCaller): String {
    val inbox = vault.requireInbox()
      ?: return AiMemoryProposalResult(AiMemoryProposalResult.OutcomeNotAllowed).toJson()
    return inbox.handle(method, json, caller)
  }
}
