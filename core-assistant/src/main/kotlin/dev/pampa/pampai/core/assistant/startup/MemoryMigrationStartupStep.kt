package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryLegacyRow
import dev.antigravity.fluidengine.ai.memory.AiMemoryProfileRow
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.memory.MemoryRoomSync
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultState
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import java.io.File
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Stato del passaggio da Room (`memories` e `aria_profile`) verso `AiMemoryBook`, esposto alla UI (es. Profilo). */
data class MemoryMigrationStatus(
  val memoriesMigrated: Boolean = false,
  val profileMigrated: Boolean = false,
  val profileBlockedByUnmapped: Int = 0,
  val blockedReason: String? = null,
)

/**
 * Passaggio dei vecchi ricordi (`memories`) e del profilo della ricerca (`aria_profile`) dentro la
 * cassaforte unica (`AiMemoryBook`), eseguito in [DataStartup] (`order = 20`, dopo database `0` e
 * `FreeOnlyStartupStep` `10`).
 *
 * - Costruzione leggera: nessuna lettura disco/DB/cassaforte sul filo principale.
 * - `once = false`: gestisce in autonomia i due segni distinti e persistenti per archivio
 *   (`memoriaPassata = 7`, `profiloPassato = 7`), cosi' se una difesa blocca il passaggio (avviso
 *   aperto in [DatabaseRecovery], `memories` vuota con un archivio sospetto, cassaforte illeggibile,
 *   scrittura fallita o esclusioni `unmapped`) il passo NON segna nulla e ritenta pulitamente appena il
 *   blocco sparisce, senza bloccare l'utente fuori dalle proprie chat.
 *
 * F12.pampai.3:
 * - C1: qualunque errore di lettura o scrittura durante il passaggio diventa [BLOCKED_WRITE_FAILED], mai un'eccezione
 *   verso [DataStartup].
 * - C5: le difese si controllano **prima** di aprire la cassaforte (su un archivio sospetto `AiMemoryBook.open` non
 *   parte nemmeno), anche dopo che la persona ha chiuso l'avviso; la cassaforte e' legata all'archivio in uso; una
 *   cassaforte persa da sola (segni a 7 intatti) si riconosce dalla sentinella e si ripopola; il passaggio e' un
 *   preparativo della cassaforte, cosi' nessuno la vede pronta e vuota; e il passaggio si verifica sugli id.
 */
@Singleton
class MemoryMigrationStartupStep internal constructor(
  private val dbProvider: () -> PampaiDatabase,
  private val recoveryProvider: () -> DatabaseRecovery,
  private val vaultProvider: () -> MemoryVault,
  private val dbDirProvider: () -> File?,
  private val archiveNameProvider: () -> String,
  private val prefsProvider: () -> SharedPreferences,
  private val appLabelProvider: (String) -> String?,
) : DataStartupStep {

  @Inject
  constructor(
    @ApplicationContext context: Context,
    database: Provider<PampaiDatabase>,
    recovery: Provider<DatabaseRecovery>,
    vault: Provider<MemoryVault>,
  ) : this(
    dbProvider = { database.get() },
    recoveryProvider = { recovery.get() },
    vaultProvider = { vault.get() },
    dbDirProvider = { context.getDatabasePath(PAMPAI_DB_NAME).parentFile },
    archiveNameProvider = {
      val dir = context.getDatabasePath(PAMPAI_DB_NAME).parentFile
      if (dir != null) {
        try {
          readArchiveState(dir).inUse
        } catch (_: Throwable) {
          PAMPAI_DB_NAME
        }
      } else {
        PAMPAI_DB_NAME
      }
    },
    prefsProvider = { context.getSharedPreferences(MemoryMigrationStartupStep.PREFS_NAME, Context.MODE_PRIVATE) },
    appLabelProvider = { pkg -> ProfileFieldLabels.appLabel(context, pkg) },
  )

  override val key: String = KEY

  /** Dopo DatabaseStartupStep (0) e FreeOnlyStartupStep (10). */
  override val order: Int = 20

  /**
   * Falso: la cassaforte si apre su IO a ogni avvio, e i due segni (`memoriaPassata`, `profiloPassato`)
   * sono gestiti qui separatamente cosi' una difesa attiva non fa mai segnare il passo come finito.
   */
  override val once: Boolean = false

  private val mutex = Mutex()
  private val statusFlow = MutableStateFlow(MemoryMigrationStatus())

  val status: StateFlow<MemoryMigrationStatus> = statusFlow.asStateFlow()

  override suspend fun run() {
    migrateIfReady()
  }

  /**
   * Esegue (o riprende) il passaggio in modo idempotente su IO. Chiamabile anche dopo che l'utente
   * ha chiarito un'esclusione `unmapped` nella pagina Profilo o dopo `retryOpen()` sulla cassaforte.
   *
   * Il lucchetto del passo non e' mai tenuto mentre si apre la cassaforte: il passaggio stesso gira come preparativo
   * dentro l'apertura (e prende il lucchetto li').
   */
  suspend fun migrateIfReady(): MemoryMigrationStatus = withContext(Dispatchers.IO) {
    val vault = vaultProvider()
    vault.addPreparer(KEY) { book -> migrateWith(book) }
    val archive = archiveNameProvider()

    // C5: le difese prima di aprire la cassaforte (se c'e' ancora qualcosa da passare).
    val blocked = mutex.withLock {
      guarded {
        val prefs = prefsProvider()
        val memoriesDone = prefs.getInt(memoriesMarkKey(archive), 0) >= TARGET_VERSION
        val profileDone = prefs.getInt(profileMarkKey(archive), 0) >= TARGET_VERSION
        if (memoriesDone && profileDone) {
          null
        } else {
          defense(dbProvider(), recoveryProvider())?.let { reason ->
            publish(MemoryMigrationStatus(memoriesDone, profileDone, blockedReason = reason))
          }
        }
      }
    }
    if (blocked != null) return@withContext blocked

    vault.bindArchive(archive)
    val vaultState = vault.ensureOpen()
    if (vaultState !is MemoryVaultState.Ready) {
      // Difesa cassaforte illeggibile: non migra, non segna nulla, non blocca DataStartup.
      return@withContext publish(MemoryMigrationStatus(blockedReason = BLOCKED_VAULT_UNREADABLE))
    }
    migrateWith(vaultState.book)
  }

  /** Il passaggio vero e proprio, sotto il lucchetto del passo; un errore diventa [BLOCKED_WRITE_FAILED] (C1). */
  private suspend fun migrateWith(book: AiMemoryBook): MemoryMigrationStatus =
    mutex.withLock { guarded { migrateLocked(book) } ?: statusFlow.value }

  private suspend fun guarded(block: suspend () -> MemoryMigrationStatus?): MemoryMigrationStatus? = try {
    block()
  } catch (e: CancellationException) {
    throw e
  } catch (e: Throwable) {
    val marks = runCatching {
      val prefs = prefsProvider()
      val archive = archiveNameProvider()
      (prefs.getInt(memoriesMarkKey(archive), 0) >= TARGET_VERSION) to (prefs.getInt(profileMarkKey(archive), 0) >= TARGET_VERSION)
    }.getOrDefault(false to false)
    publish(MemoryMigrationStatus(marks.first, marks.second, blockedReason = BLOCKED_WRITE_FAILED))
  }

  private suspend fun migrateLocked(book: AiMemoryBook): MemoryMigrationStatus {
    val prefs = prefsProvider()
    val archive = archiveNameProvider()
    val memoriesKey = memoriesMarkKey(archive)
    val profileKey = profileMarkKey(archive)
    var memoriesDone = prefs.getInt(memoriesKey, 0) >= TARGET_VERSION
    var profileDone = prefs.getInt(profileKey, 0) >= TARGET_VERSION

    // C5: la cassaforte si e' persa da sola (segni a 7 intatti)? La sentinella del passaggio A non c'e' piu'.
    if (memoriesDone || profileDone) {
      val probe = book.importLegacy(listOf(SENTINEL))
      if (probe.alreadyImported == 0) {
        // Prima si tolgono i segni: se il nuovo passaggio si interrompe, si ritenta al prossimo avvio.
        check(prefs.edit().remove(memoriesKey).remove(profileKey).commit()) { "segni del passaggio non aggiornati" }
        memoriesDone = false
        profileDone = false
      }
    }

    if (memoriesDone && profileDone) {
      return publish(MemoryMigrationStatus(memoriesMigrated = true, profileMigrated = true))
    }

    val db = dbProvider()
    defense(db, recoveryProvider())?.let { reason ->
      return publish(MemoryMigrationStatus(memoriesDone, profileDone, blockedReason = reason))
    }

    // Passaggio A: vecchi ricordi (`memories WHERE forgotten = 0` -> `book.importLegacy`), con la sentinella.
    var verifyFailed = false
    if (!memoriesDone) {
      val rows = db.memories().listActiveForMigration().map { entity ->
        AiMemoryLegacyRow(
          id = entity.id,
          text = entity.text,
          createdAtMillis = entity.createdAtMillis,
          sourceConversationId = entity.sourceConversationId,
          pinned = entity.pinned,
        )
      } + SENTINEL
      val res = book.importLegacy(rows)
      val accounted = res.imported + res.alreadyImported + res.duplicates + res.empty
      // Opus P1: oltre al conto, ogni riga non vuota deve davvero esserci (con il suo id o come doppione di un testo).
      val present = book.memories.value
      val ids = present.map { it.id }.toSet()
      val texts = present.map { MemoryRoomSync.textKey(it.text) }.toSet()
      val missing = rows.filter { row ->
        val clean = AiMemoryProposal.cleanText(row.text)
        clean != null && "legacy-${row.id}" !in ids && MemoryRoomSync.textKey(clean) !in texts
      }
      verifyFailed = missing.isNotEmpty()
      if (accounted == rows.size && !verifyFailed) {
        if (prefs.edit().putInt(memoriesKey, TARGET_VERSION).commit()) {
          memoriesDone = true
        }
      }
    }

    // Passaggio B: profilo della ricerca (`aria_profile` -> `book.importProfile`).
    var unmappedCount = 0
    if (!profileDone) {
      val durable = db.durable()
      val grants = durable.grants().associate { it.id to it.app }
      val rawExclusions = durable.exclusions()
      val mappedExclusions = buildList {
        for (e in rawExclusions) {
          if (ProfileFieldLabels.isUnmappedForMigration(e)) {
            unmappedCount++
            continue
          }
          add(
            AiMemoryExclusion(
              key = AiMemoryProposal.normalizeKey(e.field),
              app = e.grantId?.let { grants[it] },
              grant = e.grantId,
              record = e.recordKey,
            ),
          )
        }
      }

      if (unmappedCount == 0) {
        val validEvidence = durable.validEvidence().associate { e ->
          val observed = e.observedAt ?: e.syncedAt
          e.id to AiMemoryEvidence(
            id = e.id,
            grant = e.grantId,
            app = grants[e.grantId],
            record = e.recordKey,
            observedAtMillis = observed,
            field = AiMemoryProposal.normalizeKey(e.field),
          )
        }
        val links = durable.allDependencies().groupBy({ it.itemId }, { it.evidenceId })
        val profileRows = durable.allProfile().map { item ->
          val proofs = links[item.id].orEmpty().mapNotNull { validEvidence[it] }
          val app = proofs.mapNotNull { it.app }.distinct().singleOrNull()
          val derivedBy = if (item.generatedProvider != null && item.generatedModel != null) {
            "${item.generatedProvider}/${item.generatedModel}"
          } else {
            item.generatedModel ?: item.generatedProvider
          }
          AiMemoryProfileRow(
            id = item.id,
            field = item.field,
            value = item.value,
            kind = item.kind,
            status = item.status,
            limitations = item.limitations,
            derivedBy = derivedBy,
            evidence = proofs,
            app = app,
            appLabel = app?.let(appLabelProvider),
            observedAtMillis = proofs.mapNotNull { it.observedAtMillis }.maxOrNull(),
          )
        }
        val res = book.importProfile(profileRows, mappedExclusions, label = ProfileFieldLabels::label)
        val accounted = res.imported + res.alreadyImported + res.duplicates + res.empty + res.inactive + res.excluded
        if (accounted == profileRows.size) {
          if (prefs.edit().putInt(profileKey, TARGET_VERSION).commit()) {
            profileDone = true
          }
        }
      }
    }

    return publish(
      MemoryMigrationStatus(
        memoriesMigrated = memoriesDone,
        profileMigrated = profileDone,
        profileBlockedByUnmapped = unmappedCount,
        blockedReason = when {
          verifyFailed -> BLOCKED_VERIFY_FAILED
          unmappedCount > 0 -> BLOCKED_UNMAPPED_EXCLUSIONS
          else -> null
        },
      ),
    )
  }

  /**
   * Le difese (C5): un avviso di recupero aperto; oppure `memories` vuota con una storia di recupero scritta su disco
   * (anche se l'avviso e' gia' stato chiuso), un archivio messo da parte o file `broken-*`. Null se si puo' passare.
   */
  private suspend fun defense(db: PampaiDatabase, recovery: DatabaseRecovery): String? {
    // Difesa 1a: avviso aperto di problema (CORRUPTION_SEEN / BACKUP_FAILED).
    if (recovery.notice.value != null) return BLOCKED_RECOVERY_NOTICE
    // Difesa 1b: tabella memories vuota con un archivio sospetto.
    if (db.memories().countAll() != 0) return null
    val history = recovery.persistentHistory()
    val suspiciousHistory = history == RecoveryKind.RESET || history == RecoveryKind.KEPT_IN_PLACE || history == RecoveryKind.FRESH_START
    val dir = dbDirProvider()
    val setAside = dir != null && runCatching { readArchiveState(dir).setAside.isNotEmpty() }.getOrDefault(true)
    if (suspiciousHistory || setAside || hasBrokenArchiveFiles(dir)) return BLOCKED_EMPTY_WITH_BROKEN
    return null
  }

  private fun publish(status: MemoryMigrationStatus): MemoryMigrationStatus {
    statusFlow.value = status
    return status
  }

  /** Legge il segno persistente `memoriaPassata` per l'archivio attivo (per diagnostica/test). */
  internal fun memoriesMark(): Int = prefsProvider().getInt(memoriesMarkKey(archiveNameProvider()), 0)

  /** Legge il segno persistente `profiloPassato` per l'archivio attivo (per diagnostica/test). */
  internal fun profileMark(): Int = prefsProvider().getInt(profileMarkKey(archiveNameProvider()), 0)

  companion object {
    const val KEY = "memory_migration"
    const val TARGET_VERSION = 7
    const val PREFS_NAME = "pampai_memory_migration"
    const val BLOCKED_VAULT_UNREADABLE = "vault_unreadable"
    const val BLOCKED_RECOVERY_NOTICE = "recovery_notice"
    const val BLOCKED_EMPTY_WITH_BROKEN = "empty_with_broken_archive"
    const val BLOCKED_UNMAPPED_EXCLUSIONS = "unmapped_exclusions"
    /** C1: la cassaforte non si e' lasciata scrivere (disco pieno, cifratura): si ritenta al prossimo giro. */
    const val BLOCKED_WRITE_FAILED = "write_failed"
    /** C5 (Opus P1): il conto tornava ma qualche ricordo atteso non c'e': nessun segno. */
    const val BLOCKED_VERIFY_FAILED = "verify_failed"

    /**
     * La sentinella del passaggio A: una riga vuota (non diventa mai un ricordo) il cui segno resta nella cassaforte.
     * Se i segni dicono 7 ma la sentinella non c'e', la cassaforte si e' persa da sola: si ripassa (C5).
     */
    private val SENTINEL = AiMemoryLegacyRow(id = -1L, text = "", createdAtMillis = 0L, sourceConversationId = null, pinned = false)

    internal fun memoriesMarkKey(archive: String): String = "$archive|memoriaPassata"
    internal fun profileMarkKey(archive: String): String = "$archive|profiloPassato"

    internal fun hasBrokenArchiveFiles(dir: File?): Boolean {
      if (dir == null || !dir.isDirectory) return false
      return dir.listFiles()?.any { file ->
        file.isFile && (file.name.startsWith("broken-") || file.name.contains(".broken-"))
      } == true
    }
  }
}
