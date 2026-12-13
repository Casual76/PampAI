package dev.pampa.pampai.core.assistant.di

import dev.pampa.pampai.core.assistant.durable.*
import android.content.Context
import android.content.pm.ApplicationInfo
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
import dev.pampa.pampai.core.assistant.db.InvalidArchiveState
import dev.pampa.pampai.core.assistant.db.MemoryDao
import dev.pampa.pampai.core.assistant.db.MessageDao
import dev.pampa.pampai.core.assistant.db.OpenArchives
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import dev.pampa.pampai.core.assistant.db.ReminderDao
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.db.RunDao
import dev.pampa.pampai.core.assistant.db.UsageEventDao
import java.io.File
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
   * vuoto al posto di quello dell'utente: un archivio nuovo solo dopo la scelta esplicita della persona
   * («Ricomincia con un archivio nuovo»), con un altro nome di file (vedi [openDatabase]).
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
  @Provides fun assistHistory(db: PampaiDatabase): dev.pampa.pampai.core.assistant.db.AssistHistoryDao = db.assistHistory()
  @Provides fun dictationReceipts(db: PampaiDatabase): dev.pampa.pampai.core.assistant.db.DictationReceiptDao = db.dictationReceipts()

  @Provides
  @Singleton
  fun provideJson(): Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
}

/**
 * L'apertura vera, tutta dentro il lucchetto dei database ([DatabaseLock], che copre la copia e
 * l'apertura: PampAI ha un processo solo), in quest'ordine:
 *
 * 1. **quale archivio**: lo dice lo stato ([readArchiveState]); se non ha senso ci si ferma e si offre
 *    un archivio nuovo, se non si legge (il disco) ci si ferma e si riprova;
 * 2. **i resti** nostri (temporanei di copie e file di stato), prima di ogni uscita anticipata, mai la
 *    `v3-backup` ([removeLeftovers]);
 * 3. un archivio segnato rovinato dopo un'apertura (`<nome>.corrupt`) si controlla in sola lettura:
 *    integro, il segno si toglie; rovinato (lo dice SQLite), ci si ferma con [DatabaseProblem.CORRUPT];
 *    controllo non disponibile, ci si ferma con la causa e si riprova;
 * 4. la versione e la copia di sicurezza ([backupBeforeMigration]): con i dati di una PampAI piu' nuova,
 *    o un archivio che non si puo' guardare senza rischi, ci si ferma qui senza scrivere niente;
 * 5. Room, senza nessun ritorno indietro distruttivo. L'archivio aperto si annota ([OpenArchives]): finche'
 *    e' aperto, lo stato non cambia.
 * 6. **D-G1 (.6b2)**: se dopo l'apertura sul disco c'e' un `-wal` che non e' un WAL (lo lascia il SQLite di Samsung
 *    quando Room chiude e riapre dopo una migrazione o una creazione), lo svuota SQLite col suo punto di controllo
 *    `TRUNCATE` ([settleWalAfterOpen]). SQLite l'aveva gia' buttato: non cambia una riga. Non e' PampAI che tronca un
 *    file dell'archivio: e' SQLite, sull'archivio che ha aperto, come fa da solo a ogni punto di controllo.
 *
 * **Niente si rinomina, si sposta, si tronca o si cancella** dei file dell'archivio, in nessun ramo. Se
 * Room non apre, si chiude e si lancia [DatabaseUnavailableException] con la causa vera: «rovinato» solo
 * se SQLite lo dice; una migrazione fallita dice se la copia controllata c'e' davvero. L'avvio dei dati
 * lo trasforma in un fallimento che si riprova, e la pagina offre «Ricomincia con un archivio nuovo»
 * quando la causa non passa ([DatabaseProblem.freshStartOffered]): mai per un errore passeggero (I/O,
 * memoria, disco pieno, occupato).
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
  val dir = context.getDatabasePath(PAMPAI_DB_NAME).parentFile ?: throw DatabaseUnavailableException(DatabaseProblem.OPEN_FAILED, "cartella dei database sconosciuta")
  return DatabaseLock.withLock(dir) { openLocked(context, dir, recovery, targetVersion, files, now, migrations) }
}

private fun openLocked(
  context: Context,
  dir: File,
  recovery: DatabaseRecovery,
  targetVersion: Int,
  files: DatabaseFiles,
  now: () -> Long,
  migrations: Array<out Migration>,
): PampaiDatabase {
  // 1. Quale archivio.
  val state = try {
    readArchiveState(dir)
  } catch (e: InvalidArchiveState) {
    throw DatabaseUnavailableException(DatabaseProblem.ARCHIVE_STATE, describe(e), e)
  } catch (e: Exception) {
    // Il disco, non il contenuto: si riprova.
    throw DatabaseUnavailableException(DatabaseProblem.CHECK_UNAVAILABLE, "lo stato dell'archivio non si legge: ${describe(e)}", e)
  }
  val name = state.inUse
  val file = File(dir, name)
  // D-G1: nelle build che si possono collegare (debug), una riga sui file dell'archivio a ogni passo dell'apertura.
  // I contatori del -shm solo quando nessuna connessione e' aperta (avvio, prima di Room).
  val debuggable = isDebuggable(context)
  val traceClosed: (String) -> Unit = { stage -> if (debuggable) Log.i(TAG, "file [$stage]: ${databaseFilesFacts(file, shmCounters = true)}") }
  val trace: (String) -> Unit = { stage -> if (debuggable) Log.i(TAG, "file [$stage]: ${databaseFilesFacts(file, shmCounters = false)}") }
  traceClosed("avvio")

  // 2. I resti nostri, prima di ogni uscita anticipata.
  try {
    (listOf(name, PAMPAI_DB_NAME) + state.setAside.map { it.name }).distinct().forEach { removeLeftovers(dir, it, files) }
    removeDirectoryLeftovers(dir, files)
  } catch (e: Exception) {
    Log.w(TAG, "pulizia dei resti non riuscita: restano", e)
  }

  // 2b. Guardia sull'intestazione WAL prima di qualunque apertura in sola lettura (anche `.corrupt`):
  // un WAL danneggiato non viene mai saltato da `quick_check`, non toglie `.corrupt` ne' l'avviso,
  // e tenta sempre la copia grezza prima di fermare Room.
  guardWalBeforeRead(file, now(), files)?.let { stop ->
    throw DatabaseUnavailableException(stop.problem, stop.reason + (stop.raw?.let { " · copia grezza in ${it.name}" } ?: ""))
  }

  // 3. Un archivio segnato rovinato dopo un'apertura: tre esiti.
  when (val check = checkMarkedCorruption(file, files)) {
    CorruptionCheck.None -> Unit
    CorruptionCheck.Healthy -> {
      Log.i(TAG, "$name segnato rovinato passa quick_check: tolgo il segno")
      files.delete(corruptMarker(file))
      recovery.clear(RecoveryKind.CORRUPTION_SEEN)
    }
    is CorruptionCheck.Damaged -> throw DatabaseUnavailableException(DatabaseProblem.CORRUPT, check.reason)
    is CorruptionCheck.Unavailable -> throw DatabaseUnavailableException(check.problem, "controllo non disponibile: ${check.reason}", check.error)
  }

  // 4. La versione e la copia di sicurezza.
  val backup = try {
    backupBeforeMigration(file, targetVersion, now(), files)
  } catch (e: Exception) {
    BackupResult.Failed(describe(e))
  }
  when (backup) {
    is BackupResult.Newer -> throw DatabaseUnavailableException(DatabaseProblem.NEWER_DATA, "versione ${backup.version} sul telefono, $targetVersion in questa PampAI")
    is BackupResult.Stop -> throw DatabaseUnavailableException(backup.problem, backup.reason + (backup.raw?.let { " · copia grezza in ${it.name}" } ?: ""))
    is BackupResult.Done -> Log.i(TAG, "copia di sicurezza della versione ${backup.version} in ${backup.file.name}")
    is BackupResult.AlreadyThere -> Log.i(TAG, "copia di sicurezza della versione ${backup.version} gia' fatta: ${backup.file.name}")
    is BackupResult.Raw -> Log.w(TAG, "copia controllata non riuscita (${backup.reason}): copia grezza in ${backup.file.name}")
    is BackupResult.Failed -> {
      Log.w(TAG, "copia di sicurezza non riuscita, si va avanti: ${backup.reason}")
      recovery.report(RecoveryNotice(now(), "", backup.reason, RecoveryKind.BACKUP_FAILED, archive = name))
    }
    BackupResult.NotNeeded -> Unit
  }
  val verifiedCopy = backup is BackupResult.Done || backup is BackupResult.AlreadyThere

  // 5. Room.
  traceClosed("prima di Room")
  val database = buildDatabase(context, name, file, recovery, now, migrations, trace)
  try {
    val opened = database.openHelper.writableDatabase
    trace("Room aperto")
    // 6. D-G1: dopo una migrazione o una creazione Room chiude e riapre; il SQLite di Samsung lascia al posto del WAL
    // un file che non e' un WAL. SQLite lo ha gia' buttato: qui lo svuota il suo punto di controllo.
    if (settleWalAfterOpen(file, opened, now(), files)) trace("WAL svuotato")
  } catch (e: Throwable) {
    runCatching { database.close() }
    val problem = when {
      isCorruption(e) -> DatabaseProblem.CORRUPT
      else -> classify(e, file, targetVersion).let { if (it == DatabaseProblem.MIGRATION_FAILED && !verifiedCopy) DatabaseProblem.MIGRATION_FAILED_NO_COPY else it }
    }
    Log.e(TAG, "$name non si apre ($problem): resta dov'e', intero", e)
    throw DatabaseUnavailableException(problem, describe(e), e)
  }
  OpenArchives.opened(dir, name, database)
  return database
}

/**
 * La causa di un'apertura fallita che non e' una corruzione, per l'avviso giusto. Gli errori passeggeri
 * (disco pieno, occupato, memoria finita Java o SQLite, sola lettura, I/O) vengono prima della
 * migrazione: una migrazione interrotta dal disco o dalla memoria non e' una migrazione sbagliata, e non
 * offre un archivio nuovo (terzo e quarto giro, D3/B3).
 */
private fun classify(error: Throwable, file: File, targetVersion: Int): DatabaseProblem = when {
  isDiskFull(error) -> DatabaseProblem.DISK_FULL
  isBusy(error) -> DatabaseProblem.BUSY
  readVersion(file) > targetVersion -> DatabaseProblem.NEWER_DATA
  isOutOfMemory(error) || isReadOnly(error) || isIoError(error) -> DatabaseProblem.OPEN_FAILED
  readVersion(file) in 1 until targetVersion -> DatabaseProblem.MIGRATION_FAILED
  else -> DatabaseProblem.OPEN_FAILED
}

private fun buildDatabase(context: Context, name: String, file: File, recovery: DatabaseRecovery, now: () -> Long, migrations: Array<out Migration>, trace: (String) -> Unit): PampaiDatabase =
  Room.databaseBuilder(context, PampaiDatabase::class.java, name)
    // Un file rovinato non si cancella mai: prima dell'apertura lo guarda openDatabase, dopo lascia un
    // segno per il prossimo avvio (vedi KeepCorruptOpenHelperFactory).
    .openHelperFactory(KeepCorruptOpenHelperFactory(onCorruptionAfterOpen = { markCorrupted(file, recovery, now()) }, trace = trace))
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
  recovery.report(RecoveryNotice(at, "", "SQLite ha trovato una pagina rovinata", RecoveryKind.CORRUPTION_SEEN, archive = file.name))
}

/**
 * L'open helper di Room con una differenza sola: **un database rovinato non si cancella**.
 *
 * Quando SQLite dice «corrotto» (anche «questo non e' un database»), Android chiama `onCorruption`
 * del callback dell'open helper; quello di serie di `SupportSQLiteOpenHelper.Callback`, che Room non
 * cambia, cancella il file (con WAL e giornale) e ne apre uno vuoto.
 *
 * Qui `onCorruption` non cancella niente. Durante l'apertura lo scrive nel registro e basta: Android
 * riprova una volta, fallisce di nuovo, e l'errore arriva a [openDatabase], che si ferma e non tocca niente.
 * Dopo un'apertura riuscita (una query che trova una pagina rovinata) chiama [onCorruptionAfterOpen],
 * che lascia il segno per il prossimo avvio e avvisa la UI; l'errore arriva a chi ha fatto la query.
 */
internal class KeepCorruptOpenHelperFactory(
  private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
  private val onCorruptionAfterOpen: () -> Unit = {},
  /**
   * D-G1: una riga sui file a ogni configurazione di una connessione e dopo una migrazione (solo debug). Dopo
   * `onUpgrade` o `onCreate` `FrameworkSQLiteOpenHelper` chiude e riapre: la seconda «configura» mostra il `-wal`
   * come l'ha lasciato la chiusura.
   */
  private val trace: (String) -> Unit = {},
) : SupportSQLiteOpenHelper.Factory {

  override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
    val room = configuration.callback
    val keeping = object : SupportSQLiteOpenHelper.Callback(room.version) {
      @Volatile private var opened = false
      private var configured = 0

      override fun onConfigure(db: SupportSQLiteDatabase) {
        trace("configura ${++configured}")
        room.onConfigure(db)
      }

      override fun onCreate(db: SupportSQLiteDatabase) {
        room.onCreate(db)
        trace("dopo la creazione, prima di chiudere e riaprire")
      }

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
        room.onUpgrade(db, oldVersion, newVersion)
        trace("dopo la migrazione $oldVersion → $newVersion, prima di chiudere e riaprire")
      }

      override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)

      override fun onOpen(db: SupportSQLiteDatabase) {
        room.onOpen(db)
        opened = true
      }

      override fun onCorruption(db: SupportSQLiteDatabase) {
        if (!opened) {
          Log.e(TAG, "SQLite dice che il database e' rovinato: non lo cancello, l'apertura si fermera'")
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

/** Le build che si possono collegare (debug): solo li' le righe sui file dell'archivio (D-G1). */
private fun isDebuggable(context: Context): Boolean =
  runCatching { (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }.getOrDefault(false)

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
