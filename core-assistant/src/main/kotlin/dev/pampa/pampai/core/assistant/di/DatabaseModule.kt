package dev.pampa.pampai.core.assistant.di

import dev.pampa.pampai.core.assistant.durable.*
import android.content.Context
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
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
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
import javax.inject.Singleton
import kotlinx.serialization.json.Json

private const val TAG = "PampaiDatabase"

/** Il database di PampAI e i suoi DAO, piu' il Json con cui si scrivono le colonne serializzate. */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

  /**
   * Il database, aperto subito e non alla prima query: e' l'unico modo di vedere un errore di
   * migrazione in un punto solo. Aperto alla prima query, l'errore saltava fuori dentro qualche
   * `runCatching` (e le conversazioni sembravano sparite) o, peggio, faceva cadere l'app a ogni
   * avvio. Dalla F12.pampai.1a la prima richiesta arriva dall'avvio dei dati (`DataStartup`), su
   * IO: chi lo inietta sul filo principale prima di lui lo fa aprire li' (e il registro lo dice).
   *
   * Prima di aprirlo, la copia di sicurezza ([backupBeforeMigration]) quando la versione sul disco
   * non e' quella dell'app: l'app non fa backup (`allowBackup=false`) e una migrazione andata male
   * non deve costare le conversazioni. Se l'apertura fallisce lo stesso, i file rotti si mettono da
   * parte ([moveAside]) senza mai cancellarli, si riparte da un database vuoto e [DatabaseRecovery]
   * lo dice alla UI: mai un'app che non parte piu'.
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
 * L'apertura vera, con le sue parti come parametri per le prove: la versione dell'app ([targetVersion]),
 * le operazioni sui file ([files], per simulare un disco pieno o un file che non si rinomina) e l'ora.
 */
internal fun openDatabase(
  context: Context,
  recovery: DatabaseRecovery,
  targetVersion: Int = PAMPAI_DB_VERSION,
  files: DatabaseFiles = RealDatabaseFiles,
  now: () -> Long = System::currentTimeMillis,
): PampaiDatabase {
  warnIfMainThread()
  val file = context.getDatabasePath(PAMPAI_DB_NAME)
  val backup = try {
    backupBeforeMigration(file, targetVersion, now(), files)
  } catch (e: Throwable) {
    BackupResult.Failed(e.message ?: e::class.java.simpleName)
  }
  when (backup) {
    is BackupResult.Done -> Log.i(TAG, "copia di sicurezza della versione ${backup.version} in ${backup.file.name}")
    is BackupResult.Failed -> {
      Log.w(TAG, "copia di sicurezza non riuscita, si va avanti: ${backup.reason}")
      recovery.report(RecoveryNotice(now(), "", backup.reason, RecoveryKind.BACKUP_FAILED))
    }
    BackupResult.NotNeeded -> Unit
  }
  val database = buildDatabase(context)
  return try {
    database.openHelper.writableDatabase
    database
  } catch (e: Throwable) {
    Log.e(TAG, "il database non si apre: lo metto da parte e ne apro uno nuovo", e)
    runCatching { database.close() }
    val at = now()
    val reason = e.message ?: e::class.java.simpleName
    when (val moved = moveAside(file, at, files)) {
      is MoveAsideResult.Moved -> recovery.report(RecoveryNotice(at, moved.name, reason, RecoveryKind.RESET))
      is MoveAsideResult.KeptInPlace -> {
        Log.e(TAG, "il database non si sposta: resta dov'e', intero (${moved.reason})")
        recovery.report(RecoveryNotice(at, "", "$reason · ${moved.reason}", RecoveryKind.KEPT_IN_PLACE))
      }
    }
    val fresh = buildDatabase(context)
    // Se non si apre nemmeno questo (disco pieno, o il file rimasto al suo posto) gli errori usciranno
    // alle query, dove sono gia' gestiti: qui l'importante e' non cadere, e non cancellare niente.
    runCatching { fresh.openHelper.writableDatabase }.onFailure { Log.e(TAG, "anche il database nuovo non si apre", it) }
    fresh
  }
}

private fun buildDatabase(context: Context): PampaiDatabase =
  Room.databaseBuilder(context, PampaiDatabase::class.java, PAMPAI_DB_NAME)
    // Un file rovinato non si cancella: lo mette da parte openDatabase (vedi KeepCorruptOpenHelperFactory).
    .openHelperFactory(KeepCorruptOpenHelperFactory())
    .addMigrations(*PAMPAI_MIGRATIONS)
    // Solo all'indietro (una versione vecchia installata sopra una nuova) si ricomincia da zero, dopo
    // la copia di sicurezza. In avanti ogni versione ha la sua migrazione, verificata sugli schemi in
    // core-assistant/schemas: un buco deve fallire in sviluppo, non cancellare in silenzio le
    // conversazioni dell'utente.
    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
    .build()

/**
 * L'open helper di Room con una differenza sola: **un database rovinato non si cancella**.
 *
 * Quando SQLite dice «corrotto» (anche «questo non e' un database»), Android chiama `onCorruption`
 * del callback dell'open helper; quello di serie di `SupportSQLiteOpenHelper.Callback`, che Room non
 * cambia, cancella il file (con WAL e giornale) e ne apre uno vuoto. Cosi' l'apertura «riusciva» e
 * [moveAside] non vedeva mai il file: le conversazioni sparivano senza avviso e senza copia. (Lo
 * stesso faceva la lettura della versione prima della copia di sicurezza: vedi `openReadOnly` in
 * `DatabaseSafety.kt`.)
 *
 * Qui `onCorruption` lo scrive nel registro e basta: all'apertura Android riprova una volta, fallisce
 * di nuovo, e l'errore arriva a [openDatabase], che mette i file da parte e lo dice alla UI. Durante
 * una query l'errore arriva a chi l'ha fatta, come prima, ma il file resta.
 */
internal class KeepCorruptOpenHelperFactory(
  private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
) : SupportSQLiteOpenHelper.Factory {

  override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
    val room = configuration.callback
    val keeping = object : SupportSQLiteOpenHelper.Callback(room.version) {
      override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)

      override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)

      override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)

      override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)

      override fun onCorruption(db: SupportSQLiteDatabase) {
        Log.e(TAG, "SQLite dice che il database e' rovinato: non lo cancello, lo mettera' da parte l'apertura")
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
