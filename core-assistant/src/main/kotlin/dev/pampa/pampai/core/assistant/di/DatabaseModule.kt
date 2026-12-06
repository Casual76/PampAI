package dev.pampa.pampai.core.assistant.di

import dev.pampa.pampai.core.assistant.durable.*
import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.os.Looper
import android.util.Log
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.execSQL
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.pampa.pampai.core.assistant.db.AttachmentDao
import dev.pampa.pampai.core.assistant.db.ConversationDao
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.MemoryDao
import dev.pampa.pampai.core.assistant.db.MessageDao
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import dev.pampa.pampai.core.assistant.db.ReminderDao
import dev.pampa.pampai.core.assistant.db.RunDao
import dev.pampa.pampai.core.assistant.db.UsageEventDao
import java.io.File
import java.io.IOException
import javax.inject.Singleton
import kotlinx.serialization.json.Json

private const val TAG = "PampaiDatabase"

/** Il database di PampAI e i suoi DAO, piu' il Json con cui si scrivono le colonne serializzate. */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

  /**
   * Il database, aperto subito e non alla prima query: e' l'unico modo di vedere un errore di
   * migrazione in un punto solo. La prima richiesta arriva dall'avvio dei dati (`DataStartup`), su IO.
   *
   * Se il database non si apre, qui **si lancia** ([DatabaseUnavailableException]): Hilt non tiene da
   * parte un singleton che non e' nato, l'avvio dei dati finisce in un fallimento con la causa, e la
   * prossima richiesta (il «Riprova» della UI, il prossimo avvio) ritenta da capo. Mai un database
   * vuoto al posto di quello dell'utente, salvo un file davvero rovinato, messo da parte intero
   * (vedi [openDatabase]).
   */
  @Provides
  @Singleton
  fun provideDatabase(@ApplicationContext context: Context, recovery: DatabaseRecovery): PampaiDatabase = openDatabase(context, recovery)

  @Provides @Singleton fun durableFoundation(db: PampaiDatabase, proofs: dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache): DurableFoundation = DurableFoundation(db, proofs)
  @Provides @Singleton fun budgetLedger(db: PampaiDatabase, proofs: dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache): BudgetLedger = BudgetLedger(db, proofs = proofs)

  @Provides fun conversations(db: PampaiDatabase): ConversationDao = db.conversations()
  @Provides fun messages(db: PampaiDatabase): MessageDao = db.messages()
  @Provides fun attachments(db: PampaiDatabase): AttachmentDao = db.attachments()
  @Provides fun runs(db: PampaiDatabase): RunDao = db.runs()
  @Provides fun usageEvents(db: PampaiDatabase): UsageEventDao = db.usageEvents()
  @Provides fun memories(db: PampaiDatabase): MemoryDao = db.memories()
  @Provides fun reminders(db: PampaiDatabase): ReminderDao = db.reminders()

  @Provides
  @Singleton
  fun provideJson(): Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
}

/**
 * L'apertura vera, tutta dentro il lucchetto del database ([DatabaseLock]), in quest'ordine:
 *
 * 1. uno spostamento da parte rimasto a meta' si completa (o si annulla) prima di tutto: se non si
 *    puo', non si apre niente;
 * 2. un `-wal`, `-shm` o `-journal` senza il suo database si mette da parte;
 * 3. un database segnato rovinato dopo un'apertura (`<nome>.corrupt`) si controlla: copia grezza e
 *    `quick_check`; davvero rovinato, si mette da parte;
 * 4. la versione e la copia di sicurezza ([backupBeforeMigration]): con i dati di una PampAI piu' nuova
 *    ci si ferma qui, senza scrivere niente;
 * 5. Room, senza nessun ritorno indietro distruttivo.
 *
 * Se Room non apre: **solo un file davvero rovinato** (SQLite dice «corrotto» o «non e' un database»)
 * si mette da parte, tutto intero, e se ne apre uno nuovo con l'avviso per la UI. Per ogni altro errore
 * (disco pieno, I/O, file occupato, memoria finita, una migrazione che lancia, la validazione di Room)
 * il file resta dov'e' e si lancia [DatabaseUnavailableException] con la causa vera. Lo stesso se lo
 * spostamento da parte non si completa.
 *
 * Il database aperto porta [PampaiDatabase.degradedReason] quando e' quello nuovo al posto di uno messo
 * da parte (adesso o in un avvio di prima, finche' l'avviso e' aperto): l'avvio dei dati non fa girare
 * su di lui i passi che si fanno una volta sola.
 *
 * Le parti sono parametri per le prove: la versione dell'app ([targetVersion]), le operazioni sui file
 * ([files]), l'ora ([now]) e le migrazioni ([migrations]).
 */
internal fun openDatabase(
  context: Context,
  recovery: DatabaseRecovery,
  targetVersion: Int = PAMPAI_DB_VERSION,
  files: DatabaseFiles = RealDatabaseFiles,
  now: () -> Long = System::currentTimeMillis,
  migrations: Array<out Migration> = PAMPAI_MIGRATIONS,
): PampaiDatabase {
  warnIfMainThread()
  val file = context.getDatabasePath(PAMPAI_DB_NAME)
  return DatabaseLock.withLock(file) { openLocked(context, file, recovery, targetVersion, files, now, migrations) }
}

private fun openLocked(
  context: Context,
  file: File,
  recovery: DatabaseRecovery,
  targetVersion: Int,
  files: DatabaseFiles,
  now: () -> Long,
  migrations: Array<out Migration>,
): PampaiDatabase {
  // 1. Uno spostamento interrotto.
  when (val pending = completePendingMove(file, files)) {
    PendingMove.None -> Unit
    is PendingMove.Completed -> {
      Log.w(TAG, "spostamento interrotto completato: ${pending.target}")
      recovery.report(RecoveryNotice(now(), pending.target, pending.reason.ifBlank { "spostamento interrotto, completato all'avvio" }, RecoveryKind.RESET))
    }
    is PendingMove.RolledBack -> Log.w(TAG, pending.reason)
    is PendingMove.Stuck -> throw DatabaseUnavailableException(DatabaseProblem.KEPT_IN_PLACE, pending.reason)
  }

  // 2. I file accanto rimasti senza il loro database.
  when (val orphans = moveOrphans(file, now(), files)) {
    null -> Unit
    is MoveAsideResult.Moved -> Log.w(TAG, "file accanto senza database messi da parte: ${orphans.name}")
    is MoveAsideResult.KeptInPlace -> throw DatabaseUnavailableException(DatabaseProblem.KEPT_IN_PLACE, "file accanto senza database: ${orphans.reason}")
    is MoveAsideResult.Incomplete -> throw DatabaseUnavailableException(DatabaseProblem.KEPT_IN_PLACE, "file accanto senza database: ${orphans.reason}")
  }

  // 3. Un database segnato rovinato dopo un'apertura.
  when (val check = checkMarkedCorruption(file, now(), files)) {
    CorruptionCheck.None -> Unit
    is CorruptionCheck.Healthy -> {
      Log.i(TAG, "il database segnato rovinato passa quick_check: tolgo il segno (copia grezza: ${check.rawCopy?.name})")
      recovery.clear(RecoveryKind.CORRUPTION_SEEN)
    }
    is CorruptionCheck.Damaged -> {
      setAside(file, check.reason, recovery, now(), files)
      files.delete(corruptMarker(file))
    }
  }

  // 4. La versione e la copia di sicurezza.
  val backup = try {
    backupBeforeMigration(file, targetVersion, now(), files)
  } catch (e: Exception) {
    BackupResult.Failed(describe(e))
  }
  when (backup) {
    is BackupResult.Newer -> throw DatabaseUnavailableException(DatabaseProblem.NEWER_DATA, "versione ${backup.version} sul telefono, ${targetVersion} in questa PampAI")
    is BackupResult.Done -> Log.i(TAG, "copia di sicurezza della versione ${backup.version} in ${backup.file.name}")
    is BackupResult.AlreadyThere -> Log.i(TAG, "copia di sicurezza della versione ${backup.version} gia' fatta: ${backup.file.name}")
    is BackupResult.Raw -> Log.w(TAG, "copia controllata non riuscita (${backup.reason}): copia grezza in ${backup.file.name}")
    is BackupResult.Failed -> {
      Log.w(TAG, "copia di sicurezza non riuscita, si va avanti: ${backup.reason}")
      recovery.report(RecoveryNotice(now(), "", backup.reason, RecoveryKind.BACKUP_FAILED))
    }
    BackupResult.NotNeeded -> Unit
  }

  // 5. Room.
  val database = buildDatabase(context, file, recovery, now, migrations)
  try {
    database.openHelper.writableDatabase
  } catch (e: Throwable) {
    runCatching { database.close() }
    if (!isCorruption(e)) {
      Log.e(TAG, "il database non si apre: resta dov'e', intero", e)
      throw DatabaseUnavailableException(classify(e, file, targetVersion), describe(e), e)
    }
    Log.e(TAG, "il database e' rovinato: lo metto da parte intero e ne apro uno nuovo", e)
    setAside(file, describe(e), recovery, now(), files)
    val fresh = buildDatabase(context, file, recovery, now, migrations)
    try {
      fresh.openHelper.writableDatabase
    } catch (again: Throwable) {
      runCatching { fresh.close() }
      throw DatabaseUnavailableException(classify(again, file, targetVersion), describe(again), again)
    }
    return fresh.also { it.degradedReason = degradedReason(recovery) }
  }
  return database.also { it.degradedReason = degradedReason(recovery) }
}

/**
 * Mette da parte un database davvero rovinato e lo dice alla UI ([RecoveryKind.RESET]). Se lo
 * spostamento non si completa, lancia: niente database nuovo accanto a un gruppo diviso o rimasto.
 */
private fun setAside(file: File, reason: String, recovery: DatabaseRecovery, at: Long, files: DatabaseFiles) {
  when (val moved = moveAside(file, at, files, reason = reason)) {
    is MoveAsideResult.Moved -> recovery.report(RecoveryNotice(at, moved.name, reason, RecoveryKind.RESET))
    is MoveAsideResult.KeptInPlace -> throw DatabaseUnavailableException(DatabaseProblem.KEPT_IN_PLACE, "$reason · ${moved.reason}")
    is MoveAsideResult.Incomplete -> throw DatabaseUnavailableException(DatabaseProblem.KEPT_IN_PLACE, "$reason · ${moved.reason}")
  }
}

/** Il database e' quello nuovo al posto di uno messo da parte finche' l'avviso «ripartite da zero» e' aperto. */
private fun degradedReason(recovery: DatabaseRecovery): String? =
  recovery.notice.value?.takeIf { it.kind == RecoveryKind.RESET }?.let { "conversazioni ripartite da zero: le vecchie sono in ${it.movedTo.ifBlank { "una copia" }}" }

/**
 * Vero solo per un file davvero rovinato: SQLite dice «corrotto» (`SQLITE_CORRUPT`) o «questo non e' un
 * database» (`SQLITE_NOTADB`), che Android traduce tutti e due in [SQLiteDatabaseCorruptException].
 * Si guarda tutta la catena delle cause (Room e l'open helper a volte avvolgono l'errore).
 */
internal fun isCorruption(error: Throwable): Boolean = generateSequence(error) { it.cause.takeIf { cause -> cause !== it } }.take(10).any { e ->
  e is SQLiteDatabaseCorruptException ||
    (e is SQLiteException && e.message.orEmpty().let { it.contains("file is not a database") || it.contains("database disk image is malformed") })
}

/** La causa di un'apertura fallita, per l'avviso giusto. */
private fun classify(error: Throwable, file: File, targetVersion: Int): DatabaseProblem {
  val chain = generateSequence(error) { it.cause.takeIf { cause -> cause !== it } }.take(10).toList()
  return when {
    chain.any { it is SQLiteFullException || it.message.orEmpty().contains("No space left", ignoreCase = true) || it.message.orEmpty().contains("disk is full") } -> DatabaseProblem.DISK_FULL
    chain.any { it is SQLiteDatabaseLockedException || it.message.orEmpty().contains("database is locked") } -> DatabaseProblem.BUSY
    readVersion(file) > targetVersion -> DatabaseProblem.NEWER_DATA
    chain.any { it is OutOfMemoryError } -> DatabaseProblem.OPEN_FAILED
    readVersion(file) in 1 until targetVersion -> DatabaseProblem.MIGRATION_FAILED
    chain.any { it is IOException } -> DatabaseProblem.OPEN_FAILED
    else -> DatabaseProblem.OPEN_FAILED
  }
}

private fun buildDatabase(context: Context, file: File, recovery: DatabaseRecovery, now: () -> Long, migrations: Array<out Migration>): PampaiDatabase =
  Room.databaseBuilder(context, PampaiDatabase::class.java, PAMPAI_DB_NAME)
    // Un file rovinato non si cancella mai: prima dell'apertura lo mette da parte openDatabase, dopo
    // lascia un segno per il prossimo avvio (vedi KeepCorruptOpenHelperFactory).
    .openHelperFactory(KeepCorruptOpenHelperFactory { markCorrupted(file, recovery, now()) })
    .addMigrations(*migrations)
    // Nessun fallbackToDestructiveMigration*, nemmeno all'indietro: una versione sul disco piu' nuova
    // la ferma gia' openDatabase, e se Room la vede lo stesso (un'intestazione vecchia) lancia, e il
    // file resta. In avanti ogni versione ha la sua migrazione, verificata sugli schemi in
    // core-assistant/schemas: un buco deve fallire, non cancellare le conversazioni dell'utente.
    .build()

/**
 * SQLite ha trovato una pagina rovinata dopo un'apertura riuscita (una query): un segno su disco
 * (`<nome>.corrupt`, scritto in modo atomico) perche' il prossimo avvio controlli il file, e l'avviso
 * alla UI. Il file non si tocca.
 */
private fun markCorrupted(file: File, recovery: DatabaseRecovery, at: Long) {
  try {
    writeAtomically(corruptMarker(file), "$at\n")
  } catch (e: Exception) {
    Log.e(TAG, "il segno del database rovinato non si scrive", e)
  }
  recovery.report(RecoveryNotice(at, "", "SQLite ha trovato una pagina rovinata", RecoveryKind.CORRUPTION_SEEN))
}

/**
 * L'open helper di Room con una differenza sola: **un database rovinato non si cancella**.
 *
 * Quando SQLite dice «corrotto» (anche «questo non e' un database»), Android chiama `onCorruption`
 * del callback dell'open helper; quello di serie di `SupportSQLiteOpenHelper.Callback`, che Room non
 * cambia, cancella il file (con WAL e giornale) e ne apre uno vuoto.
 *
 * Qui `onCorruption` non cancella niente. Durante l'apertura lo scrive nel registro e basta: Android
 * riprova una volta, fallisce di nuovo, e l'errore arriva a [openDatabase], che mette i file da parte.
 * Dopo un'apertura riuscita (una query che trova una pagina rovinata) chiama [onCorruptionAfterOpen],
 * che lascia il segno per il prossimo avvio e avvisa la UI; l'errore arriva a chi ha fatto la query.
 */
internal class KeepCorruptOpenHelperFactory(
  private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
  private val onCorruptionAfterOpen: () -> Unit = {},
) : SupportSQLiteOpenHelper.Factory {

  override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
    val room = configuration.callback
    val keeping = object : SupportSQLiteOpenHelper.Callback(room.version) {
      @Volatile private var opened = false

      override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)

      override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)

      override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)

      override fun onOpen(db: SupportSQLiteDatabase) {
        room.onOpen(db)
        opened = true
      }

      override fun onCorruption(db: SupportSQLiteDatabase) {
        if (!opened) {
          Log.e(TAG, "SQLite dice che il database e' rovinato: non lo cancello, lo mettera' da parte l'apertura")
          return
        }
        Log.e(TAG, "SQLite ha trovato una pagina rovinata: non cancello niente, il prossimo avvio controlla il file")
        runCatching { onCorruptionAfterOpen() }.onFailure { Log.e(TAG, "segno del database rovinato non lasciato", it) }
      }
    }
    return delegate.create(
      SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
        .name(configuration.name)
        .callback(keeping)
        .noBackupDirectory(configuration.useNoBackupDirectory)
        .allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
        .build(),
    )
  }
}

/** Una riga nel registro se il database si apre sul filo principale: vuol dire che qualcuno l'ha chiesto prima dell'avvio dei dati. */
private fun warnIfMainThread() {
  val onMain = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
  if (onMain) Log.w(TAG, "il database si apre sul filo principale: qualcuno l'ha chiesto prima dell'avvio dei dati")
}

/**
 * Una migrazione fatta solo di comandi SQL, eseguibile in tutti e due i modi di Room: sul
 * `SupportSQLiteDatabase` (l'app) e su una connessione di un driver (i test con
 * `MigrationTestHelper`, che su Windows funziona solo con un driver: quello "support" confronta i
 * percorsi tagliando a '/').
 */
private class SqlMigration(start: Int, end: Int, private val statements: List<String>) : Migration(start, end) {
  override fun migrate(db: SupportSQLiteDatabase) = statements.forEach { db.execSQL(it) }

  override fun migrate(connection: SQLiteConnection) = statements.forEach { connection.execSQL(it) }
}

/** 1 -> 2: il plugin scelto per la conversazione. Una colonna in piu', tutto il resto uguale. */
internal val MIGRATION_1_2: Migration = SqlMigration(1, 2, listOf("ALTER TABLE conversations ADD COLUMN plugin TEXT"))

/**
 * Il comando della 2 -> 3, a parte perche' un test lo legge: `temporary` e' una parola chiave di
 * SQLite e va fra apici inversi, e il `DEFAULT 0` e' cio' che rende la migrazione innocua — le
 * conversazioni gia' su disco restano dove sono, semplicemente non sono temporanee.
 */
internal const val SQL_ADD_TEMPORARY = "ALTER TABLE conversations ADD COLUMN `temporary` INTEGER NOT NULL DEFAULT 0"

/** 2 -> 3: la chat temporanea. Una colonna in piu', e le vecchie righe valgono 0 (non temporanee). */
internal val MIGRATION_2_3: Migration = SqlMigration(2, 3, listOf(SQL_ADD_TEMPORARY))

/**
 * I comandi della 3 -> 4, le versioni delle risposte: i messaggi diventano un albero. A parte
 * perche' un test li legge: solo colonne aggiunte, righe aggiornate e un indice, niente di
 * cancellato. Ogni conversazione vecchia diventa una catena, il padre di un messaggio e' quello
 * che lo precedeva (a parita' di millisecondo decide l'id, come nell'ordine di prima), e la foglia
 * attiva e' l'ultimo messaggio: il cammino mostrato e' esattamente la lista di prima.
 */
internal val SQL_MIGRATION_3_4 = listOf(
  "ALTER TABLE messages ADD COLUMN parentId INTEGER",
  "ALTER TABLE messages ADD COLUMN selectedAtMillis INTEGER NOT NULL DEFAULT 0",
  "ALTER TABLE conversations ADD COLUMN activeLeafId INTEGER",
  "UPDATE messages SET parentId = (SELECT p.id FROM messages p WHERE p.conversationId = messages.conversationId AND (p.createdAtMillis < messages.createdAtMillis OR (p.createdAtMillis = messages.createdAtMillis AND p.id < messages.id)) ORDER BY p.createdAtMillis DESC, p.id DESC LIMIT 1)",
  "UPDATE messages SET selectedAtMillis = createdAtMillis",
  "UPDATE conversations SET activeLeafId = (SELECT m.id FROM messages m WHERE m.conversationId = conversations.id ORDER BY m.createdAtMillis DESC, m.id DESC LIMIT 1)",
  // Il nome e' quello che Room da' a `@Index("parentId")`: con un altro la validazione fallisce.
  "CREATE INDEX IF NOT EXISTS `index_messages_parentId` ON `messages` (`parentId`)",
)

/** 3 -> 4: l'albero dei messaggi. */
internal val MIGRATION_3_4: Migration = SqlMigration(3, 4, SQL_MIGRATION_3_4)

/**
 * Tutte le migrazioni, in ordine: devono coprire ogni passo fino a PAMPAI_DB_VERSION, perche'
 * un buco fa fallire l'apertura del database: meglio in sviluppo che con i dati di qualcuno.
 */
internal val PAMPAI_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
