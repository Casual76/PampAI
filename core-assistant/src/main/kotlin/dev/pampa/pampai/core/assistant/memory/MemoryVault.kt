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
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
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
    recovery: Provider<DatabaseRecovery>,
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
  ) {
    // R7: difesa archivio sospetto attiva su tutti gli ingressi di MemoryVault, anche prima di MemoryMigrationStartupStep.run().
    addBeforeOpenGuard(ARCHIVE_DEFENSE_GUARD) {
      archiveDefenseReason(database.get(), recovery.get(), context.getDatabasePath(PAMPAI_DB_NAME).parentFile)
    }
  }

  /** Per le prove: una cassaforte su un deposito di prova, senza archivio e con il registro in memoria. */
  internal constructor(
    opener: suspend () -> AiMemoryBook,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
  ) : this(dispatcher, { _: String? -> opener() }, MemoryJournal(null), null, null)

  /** Per le prove: una cassaforte su un deposito di prova con registro personalizzato (es. su file reale). */
  internal constructor(
    opener: suspend () -> AiMemoryBook,
    journal: MemoryJournal,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
  ) : this(dispatcher, { _: String? -> opener() }, journal, null, null)

  private val mutex = Mutex()
  private val stateFlow = MutableStateFlow<MemoryVaultState>(MemoryVaultState.NotOpened)
  private val problemState = MutableStateFlow<MemoryVaultProblem?>(null)
  private val beforeOpenGuards = ConcurrentSkipListMap<String, suspend (archive: String?) -> String?>()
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
   * R7: un guardiano che gira **prima** di `opener(archive)`. Se restituisce un motivo non nullo, la cassaforte non si
   * apre (zero chiamate a `AiMemoryBook.open`) e resta `Unreadable`.
   */
  internal fun addBeforeOpenGuard(key: String, guard: suspend (archive: String?) -> String?) {
    beforeOpenGuards[key] = guard
  }

  /**
   * Un preparativo da fare a ogni apertura, dopo le revoche in attesa e prima di pubblicare la cassaforte pronta (il
   * passaggio dei ricordi di prima). Gira dentro il lucchetto della cassaforte: non deve richiamare la cassaforte.
   * Se lancia un'eccezione (es. `write_failed` o `verify_failed`, R7), la cassaforte si chiude e resta `Unreadable`.
   */
  internal fun addPreparer(key: String, block: suspend (AiMemoryBook) -> Unit) {
    preparers[key] = block
  }

  /**
   * R4/R5: esegue una revoca durevole con scrittura preventiva sul registro ([MemoryJournal]) e chiusura della gara con
   * [retryOpen]: l'intento entra nel registro prima di toccare il book e si rimuove solo a scrittura riuscita; se la
   * cassaforte e' illeggibile (o in fase di `retryOpen`), [onUnreadable] allinea subito Room senza bloccarsi.
   */
  internal suspend fun <T> withDurableIntent(
    intent: MemoryIntent,
    onUnreadable: suspend () -> T,
    onAlreadyApplied: () -> T,
    applyOnReady: suspend (AiMemoryBook) -> T,
  ): T {
    if (stateFlow.value is MemoryVaultState.NotOpened) openLocked(retryIfUnreadable = false)
    val currentArchive = withContext(dispatcher) { this@MemoryVault.archive }
    val stamped = intent.copy(archive = currentArchive)
    val observed = try {
      journal.addIntentAndReadState(stamped) { stateFlow.value }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      onUnreadable()
      throw e
    }
    return when (observed) {
      is MemoryVaultState.Ready -> withContext(dispatcher) {
        mutex.withLock {
          when (val cur = stateFlow.value) {
            is MemoryVaultState.Ready -> {
              if (!journal.hasIntent(stamped.id)) return@withLock onAlreadyApplied()
              val result = applyOnReady(cur.book)
              journal.removeIntent(stamped.id)
              result
            }
            else -> onUnreadable()
          }
        }
      }
      MemoryVaultState.NotOpened -> {
        val after = openLocked(retryIfUnreadable = false)
        if (after is MemoryVaultState.Ready) {
          withContext(dispatcher) {
            mutex.withLock {
              val cur = stateFlow.value as? MemoryVaultState.Ready ?: return@withLock onUnreadable()
              if (!journal.hasIntent(stamped.id)) return@withLock onAlreadyApplied()
              val result = applyOnReady(cur.book)
              journal.removeIntent(stamped.id)
              result
            }
          }
        } else {
          onUnreadable()
        }
      }
      is MemoryVaultState.Unreadable -> onUnreadable()
    }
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
        // R7: tutti i guardiani (es. archivio sospetto) girano prima di `opener(archive)`.
        for (guard in beforeOpenGuards.values) {
          val reason = guard(archive)
          if (reason != null) throw IllegalStateException(reason)
        }
        // R5: un registro corrotto fallisce chiuso prima ancora di aprire il book.
        val initialIntents = journal.intents(archive)
        val book = opener(archive)
        opened = book
        // C3/R5: le revoche chieste mentre la cassaforte era illeggibile valgono prima di tutto il resto.
        val sync = roomSync()
        if (sync != null) {
          for (intent in initialIntents) {
            sync.apply(book, intent)
            journal.removeIntent(intent.id)
          }
        }
        // C5/R7: il passaggio dei ricordi di prima, prima che qualcuno veda la cassaforte (mai pronta e vuota/incompleta).
        for (prepare in preparers.values) prepare(book)
        val ready = MemoryVaultState.Ready(book, AiMemoryInbox(book))
        // R5: drena eventuali revoche arrivate durante l'apertura/preparativi e pubblica Ready atomicamente sul registro.
        while (true) {
          val remaining = journal.drainCheckOrPublish(archive) {
            openedFor = archive
            problemState.value = null
            stateFlow.value = ready
          }
          if (remaining.isEmpty()) break
          val currentSync = roomSync() ?: throw IllegalStateException("room_sync_unavailable")
          for (intent in remaining) {
            currentSync.apply(book, intent)
            journal.removeIntent(intent.id)
          }
        }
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
    internal const val ARCHIVE_DEFENSE_GUARD = "archive_defense"

    /** La sezione della cassaforte per l'archivio [archive]: quella di sempre per `pampai.db`, una sua per gli altri. */
    fun sectionFor(archive: String?): String =
      if (archive == null || archive == PAMPAI_DB_NAME) AiMemoryBook.VaultSectionName
      else AiMemoryBook.VaultSectionName + "-" + archive.removeSuffix(".db")

    /**
     * R7: le difese contro un archivio sospetto (avviso recupero aperto oppure `memories` vuota con storia di recupero,
     * archivi messi da parte o file `broken-*`). Unica fonte di verita' per `MemoryVault` e `MemoryMigrationStartupStep`.
     */
    internal suspend fun archiveDefenseReason(db: PampaiDatabase, recovery: DatabaseRecovery, dbDir: File?): String? {
      if (recovery.notice.value != null) return MemoryMigrationStartupStep.BLOCKED_RECOVERY_NOTICE
      if (db.memories().countAll() != 0) return null
      val history = recovery.persistentHistory()
      val suspiciousHistory = history == RecoveryKind.RESET || history == RecoveryKind.KEPT_IN_PLACE || history == RecoveryKind.FRESH_START
      val setAside = dbDir != null && runCatching { readArchiveState(dbDir).setAside.isNotEmpty() }.getOrDefault(true)
      if (suspiciousHistory || setAside || MemoryMigrationStartupStep.hasBrokenArchiveFiles(dbDir)) {
        return MemoryMigrationStartupStep.BLOCKED_EMPTY_WITH_BROKEN
      }
      return null
    }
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
