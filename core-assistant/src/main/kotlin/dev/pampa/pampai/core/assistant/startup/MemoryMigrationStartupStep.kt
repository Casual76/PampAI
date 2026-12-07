package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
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
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultState
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import java.io.File
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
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
 *   aperto in [DatabaseRecovery], `memories` vuota con file `broken-*`, cassaforte illeggibile, o
 *   esclusioni `unmapped`) il passo NON segna nulla e ritenta pulitamente appena il blocco sparisce,
 *   senza bloccare l'utente fuori dalle proprie chat.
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
   */
  suspend fun migrateIfReady(): MemoryMigrationStatus = withContext(Dispatchers.IO) {
    mutex.withLock {
      val vaultState = vaultProvider().ensureOpen()
      if (vaultState !is MemoryVaultState.Ready) {
        // Difesa cassaforte illeggibile: non migra, non segna nulla, non blocca DataStartup.
        val next = MemoryMigrationStatus(
          memoriesMigrated = false,
          profileMigrated = false,
          profileBlockedByUnmapped = 0,
          blockedReason = BLOCKED_VAULT_UNREADABLE,
        )
        statusFlow.value = next
        return@withLock next
      }

      val book = vaultState.book
      val prefs = prefsProvider()
      val archive = archiveNameProvider()
      val memoriesKey = memoriesMarkKey(archive)
      val profileKey = profileMarkKey(archive)
      var memoriesDone = prefs.getInt(memoriesKey, 0) >= TARGET_VERSION
      var profileDone = prefs.getInt(profileKey, 0) >= TARGET_VERSION

      if (memoriesDone && profileDone) {
        val next = MemoryMigrationStatus(memoriesMigrated = true, profileMigrated = true)
        statusFlow.value = next
        return@withLock next
      }

      val db = dbProvider()
      val recovery = recoveryProvider()

      // Difesa 1a: avviso aperto di problema (CORRUPTION_SEEN / BACKUP_FAILED).
      if (recovery.notice.value != null) {
        val next = MemoryMigrationStatus(
          memoriesMigrated = memoriesDone,
          profileMigrated = profileDone,
          blockedReason = BLOCKED_RECOVERY_NOTICE,
        )
        statusFlow.value = next
        return@withLock next
      }

      // Difesa 1b: tabella memories vuota con storia RESET/KEPT_IN_PLACE o file broken-* sul disco.
      val totalMemoriesInRoom = db.memories().countAll()
      val historyKind = recovery.history.value?.kind
      val suspiciousHistory = historyKind == RecoveryKind.RESET || historyKind == RecoveryKind.KEPT_IN_PLACE
      val brokenOnDisk = hasBrokenArchiveFiles(dbDirProvider())
      if (totalMemoriesInRoom == 0 && (suspiciousHistory || brokenOnDisk)) {
        val next = MemoryMigrationStatus(
          memoriesMigrated = memoriesDone,
          profileMigrated = profileDone,
          blockedReason = BLOCKED_EMPTY_WITH_BROKEN,
        )
        statusFlow.value = next
        return@withLock next
      }

      // Passaggio A: vecchi ricordi (`memories WHERE forgotten = 0` -> `book.importLegacy`).
      if (!memoriesDone) {
        val rows = db.memories().listActiveForMigration().map { entity ->
          AiMemoryLegacyRow(
            id = entity.id,
            text = entity.text,
            createdAtMillis = entity.createdAtMillis,
            sourceConversationId = entity.sourceConversationId,
            pinned = entity.pinned,
          )
        }
        val res = book.importLegacy(rows)
        val accounted = res.imported + res.alreadyImported + res.duplicates + res.empty
        if (accounted == rows.size) {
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

      val next = MemoryMigrationStatus(
        memoriesMigrated = memoriesDone,
        profileMigrated = profileDone,
        profileBlockedByUnmapped = unmappedCount,
        blockedReason = if (unmappedCount > 0) BLOCKED_UNMAPPED_EXCLUSIONS else null,
      )
      statusFlow.value = next
      next
    }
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
