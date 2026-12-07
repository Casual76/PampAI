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
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.durable.ExclusionScopes
import dev.pampa.pampai.core.assistant.memory.MemoryRoomSync
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultState
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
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
  attachEagerly: Boolean = true,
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
    attachEagerly = false,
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
  private val preparerRuns = AtomicInteger(0)
  /** R6: archivi per cui `remove(segni).commit()` ha fallito su disco (Android muta comunque la RAM: va ritentato prima di A). */
  private val pendingMarkClear = ConcurrentHashMap.newKeySet<String>()

  val status: StateFlow<MemoryMigrationStatus> = statusFlow.asStateFlow()

  init {
    if (attachEagerly) attachTo(vaultProvider())
  }

  private fun attachTo(vault: MemoryVault) {
    vault.addBeforeOpenGuard(MemoryVault.ARCHIVE_DEFENSE_GUARD) { archive ->
      val activeArchive = archive ?: archiveNameProvider()
      defense(dbProvider(), recoveryProvider(), activeArchive) {
        val prefs = prefsProvider()
        activeArchive !in pendingMarkClear && (
          prefs.getInt(memoriesMarkKey(activeArchive), 0) >= TARGET_VERSION ||
            prefs.getInt(profileMarkKey(activeArchive), 0) >= TARGET_VERSION
          )
      }
    }
    vault.addPreparer(KEY) { book ->
      preparerRuns.incrementAndGet()
      val outcome = migrateWith(book)
      if (outcome.blockedReason in FATAL_PREPARE_REASONS) {
        throw IllegalStateException(outcome.blockedReason)
      }
    }
  }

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
    attachTo(vault)
    val archive = archiveNameProvider()

    // C5/R7/B1: le difese prima di aprire la cassaforte (avviso aperto blocca sempre; archivio gia' migrato o nuovo no).
    val blocked = mutex.withLock {
      guarded {
        val prefs = prefsProvider()
        val memoriesDone = archive !in pendingMarkClear && prefs.getInt(memoriesMarkKey(archive), 0) >= TARGET_VERSION
        val profileDone = archive !in pendingMarkClear && prefs.getInt(profileMarkKey(archive), 0) >= TARGET_VERSION
        defense(dbProvider(), recoveryProvider(), archive) { memoriesDone || profileDone }?.let { reason ->
          publish(MemoryMigrationStatus(memoriesDone, profileDone, blockedReason = reason))
        }
      }
    }
    if (blocked != null) return@withContext blocked

    vault.bindArchive(archive)
    val runsBefore = preparerRuns.get()
    val vaultState = vault.ensureOpen()
    if (vaultState !is MemoryVaultState.Ready) {
      // R7: preserva il motivo specifico pubblicato dal preparatore (es. write_failed / verify_failed).
      val current = statusFlow.value
      if (preparerRuns.get() != runsBefore && current.blockedReason != null) {
        return@withContext current
      }
      // Difesa cassaforte illeggibile: non migra, non segna nulla, non blocca DataStartup.
      return@withContext publish(MemoryMigrationStatus(blockedReason = BLOCKED_VAULT_UNREADABLE))
    }
    // R6: se ensureOpen() ha appena eseguito il preparatore, non ripetere migrateWith nella stessa chiamata.
    if (preparerRuns.get() != runsBefore) return@withContext statusFlow.value
    val outcome = migrateWith(vaultState.book)
    // R7: se una seconda migrazione su book gia' Ready fallisce (es. write_failed su Passaggio B dopo chiarimento
    // esclusione), chiude la cassaforte in Unreadable cosi' il book incompleto non resta esposto.
    if (outcome.blockedReason in FATAL_PREPARE_REASONS) {
      vault.markUnreadable(outcome.blockedReason!!)
    }
    outcome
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

    // R6: se una rimozione precedente dei segni ha fallito commit() su disco, ritenta prima di leggere la RAM di prefs.
    if (archive in pendingMarkClear) {
      if (!prefs.edit().remove(memoriesKey).remove(profileKey).commit()) {
        return publish(MemoryMigrationStatus(memoriesMigrated = false, profileMigrated = false, blockedReason = BLOCKED_WRITE_FAILED))
      }
      pendingMarkClear.remove(archive)
    }

    var memoriesDone = prefs.getInt(memoriesKey, 0) >= TARGET_VERSION
    var profileDone = prefs.getInt(profileKey, 0) >= TARGET_VERSION

    val db = dbProvider()
    defense(db, recoveryProvider(), archive) { memoriesDone || profileDone }?.let { reason ->
      return publish(MemoryMigrationStatus(memoriesDone, profileDone, blockedReason = reason))
    }

    // R1: ripulisce eventuali esclusioni spurie di sola chat (senza grant/record e fuori famiglia ricerca) rimaste in Room.
    cleanupSpuriousChatExclusions(db)

    // C5/R6: rilevamento puramente in sola lettura della cassaforte persa da sola (nessuna sentinella mutante!).
    if ((memoriesDone || profileDone) && book.memories.value.isEmpty() && book.exclusions.value.isEmpty()) {
      if (hasMigratableRoomData(db)) {
        // Prima si tolgono i segni: se commit() fallisce non si scrive niente nel book e si ricorda di ritentare la rimozione.
        if (!prefs.edit().remove(memoriesKey).remove(profileKey).commit()) {
          pendingMarkClear.add(archive)
          return publish(MemoryMigrationStatus(memoriesDone, profileDone, blockedReason = BLOCKED_WRITE_FAILED))
        }
        memoriesDone = false
        profileDone = false
      }
    }

    if (memoriesDone && profileDone) {
      return publish(MemoryMigrationStatus(memoriesMigrated = true, profileMigrated = true))
    }

    // Passaggio A: vecchi ricordi (`memories WHERE forgotten = 0` -> `book.importLegacy`), senza sentinella mutante.
    var verifyFailed = false
    var writeFailed = false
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
        } else {
          writeFailed = true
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
          } else {
            writeFailed = true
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
          writeFailed -> BLOCKED_WRITE_FAILED
          verifyFailed -> BLOCKED_VERIFY_FAILED
          unmappedCount > 0 -> BLOCKED_UNMAPPED_EXCLUSIONS
          else -> null
        },
      ),
    )
  }

  /** R6: vero se Room contiene almeno un dato migrabile (ricordo attivo, fatto profilo attivo o esclusione mappata). */
  private suspend fun hasMigratableRoomData(db: PampaiDatabase): Boolean {
    if (db.memories().listActiveForMigration().any { AiMemoryProposal.cleanText(it.text) != null }) return true
    val durable = db.durable()
    if (durable.allProfile().any { it.status == MemoryRoomSync.ACTIVE && AiMemoryProposal.cleanText(it.value) != null }) return true
    if (durable.exclusions().any { !ProfileFieldLabels.isUnmappedForMigration(it) }) return true
    return false
  }

  /** R1: rimuove da `aria_exclusions` eventuali righe `memoria:*` senza grant/record e con campo non di ricerca. */
  private suspend fun cleanupSpuriousChatExclusions(db: PampaiDatabase) {
    val durable = db.durable()
    for (e in durable.exclusions()) {
      if (!e.unmapped && e.key.startsWith("memoria:") && e.grantId == null && e.recordKey == null &&
        e.field != null && ExclusionScopes.family(e.field) == null
      ) {
        durable.reenable(e.key)
      }
    }
  }

  /**
   * Le difese (C5/R7/B1): delega all'unica verifica condivisa con [MemoryVault].
   */
  private suspend fun defense(
    db: PampaiDatabase,
    recovery: DatabaseRecovery,
    archive: String,
    alreadyMigrated: () -> Boolean,
  ): String? = MemoryVault.archiveDefenseReason(db, recovery, dbDirProvider(), archive, alreadyMigrated)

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

    private val FATAL_PREPARE_REASONS = setOf(
      BLOCKED_WRITE_FAILED,
      BLOCKED_VERIFY_FAILED,
      BLOCKED_RECOVERY_NOTICE,
      BLOCKED_EMPTY_WITH_BROKEN,
    )

    internal fun memoriesMarkKey(archive: String): String = "$archive|memoriaPassata"
    internal fun profileMarkKey(archive: String): String = "$archive|profiloPassato"

    internal fun hasBrokenArchiveFiles(dir: File?, archive: String? = null): Boolean {
      if (dir == null || !dir.isDirectory) return false
      val stem = archive?.removeSuffix(".db")
      return dir.listFiles()?.any { file ->
        if (!file.isFile) return@any false
        val isBroken = file.name.startsWith("broken-") || file.name.contains(".broken-")
        if (!isBroken) return@any false
        stem == null || file.name.startsWith("$stem.broken-") || file.name.startsWith("broken-$stem")
      } == true
    }
  }
}
