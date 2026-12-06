package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La copia di sicurezza vera (F12.pampai.1a, G1 delle critiche, e i giri di correzioni dopo), su file
 * veri (Robolectric, SQLite vero): un database v7 scritto da Room con le righe solo nel WAL, la copia
 * controllata, la copia grezza, il disco pieno, i dati di una versione piu' nuova, le copie da tenere, un
 * file rovinato che ferma l'apertura e il ripristino dalla copia.
 *
 * Nel secondo giro di correzioni sono uscite le prove dello spostamento da parte (`moveAside`): niente
 * si sposta piu'. Le prove dei file che restano al loro posto sono in `ArchiveSafetyTest`.
 *
 * Tutte le righe sono inventate: una conversazione ad albero con due versioni di una risposta, un
 * allegato, dei ricordi (uno ha la faccia di una chiave, ma non lo e'), un consumo, un promemoria.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseBackupTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!

  /** Le operazioni sui file, guastabili una per una. */
  private class TestFiles(
    val onRename: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
    val onCopy: (File, File) -> Unit = { from, to -> RealDatabaseFiles.copy(from, to) },
    val onDelete: (File) -> Boolean = { it.delete() },
  ) : DatabaseFiles {
    val copies = mutableListOf<String>()
    val targets = mutableListOf<String>()

    override fun rename(from: File, to: File): Boolean = onRename(from, to)

    override fun copy(from: File, to: File) {
      copies += from.name
      targets += to.name
      onCopy(from, to)
    }

    override fun delete(file: File): Boolean = onDelete(file)
  }

  @Before
  fun pulisci() {
    // Robolectric mette il nome della prova nella cartella: oltre i 259 caratteri di Windows SQLite non apre i file.
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  // --- gli attrezzi -----------------------------------------------------------------------------

  private fun SupportSQLiteDatabase.seed() {
    execSQL(
      "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
        "VALUES (1, 'Gita inventata al lago', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, 4)",
    )
    // L'albero: 1 la domanda, 2 e 3 due versioni della risposta, 4 la domanda dopo, sotto la 3.
    message(1, null, "USER", "Che tempo fara'' sabato al lago inventato?", 1000)
    message(2, 1, "ASSISTANT", "Sole e 24 gradi (risposta inventata).", 2000)
    message(3, 1, "ASSISTANT", "Nuvoloso con schiarite (seconda versione inventata).", 3000)
    message(4, 3, "USER", "Allora porto l''ombrello?", 4000)
    execSQL("INSERT INTO attachments (id, messageId, kind, mime, name, path, bytes) VALUES (1, 1, 'IMAGE', 'image/jpeg', 'lago-inventato.jpg', 'allegati/lago-inventato.jpg', 2048)")
    execSQL("INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned) VALUES (1, 'Il cane inventato si chiama Pepe', 900, 1, 1)")
    execSQL("INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned) VALUES (2, 'chiave-di-prova-groq', 950, NULL, 0)")
    execSQL(
      "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens) " +
        "VALUES (1, 2000, 'groq', 'modello-inventato', 'CHAT', 120, 80, NULL, NULL, 900, 1, NULL, 0, NULL, NULL)",
    )
    execSQL("INSERT INTO reminders (id, text, atMillis, `repeat`, enabled, lastFiredAtMillis) VALUES (1, 'Annaffiare le piante inventate', 9000, 'DAILY', 1, NULL)")
  }

  private fun SupportSQLiteDatabase.message(id: Long, parent: Long?, role: String, text: String, at: Long) = execSQL(
    "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis) " +
      "VALUES ($id, 1, '$role', '$text', NULL, 'DONE', NULL, $at, 'TEXT', ${parent ?: "NULL"}, $at)",
  )

  /**
   * Un database v7 vero, scritto da Room, fotografato mentre e' aperto: le tabelle stanno nel file
   * principale, le righe inventate **solo nel WAL** (com'e' dopo un processo ucciso). I file finiscono
   * al posto di quelli dell'app.
   */
  private fun walDatabaseV7() {
    val source = Room.databaseBuilder(context, PampaiDatabase::class.java, "sorgente.db").build()
    try {
      val db = source.openHelper.writableDatabase
      assertEquals("wal", db.query("PRAGMA journal_mode").use { it.moveToFirst(); it.getString(0) }.lowercase())
      db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
      db.seed()
      val origin = context.getDatabasePath("sorgente.db")
      assertTrue("le righe non sono nel WAL", File(origin.path + "-wal").length() > 0)
      origin.copyTo(file, overwrite = true)
      File(origin.path + "-wal").copyTo(File(file.path + "-wal"), overwrite = true)
    } finally {
      source.close()
    }
    // Il file principale da solo non ha le righe: senza il WAL, la copia le perderebbe.
    val alone = File(dir, "solo-principale.db")
    file.copyTo(alone, overwrite = true)
    assertEquals(0L, readFacts(alone)!!.rows.getValue("messages"))
    SQLITE_SUFFIXES.forEach { File(alone.path + it).delete() }
    assertEquals(4L, readFacts(file)!!.rows.getValue("messages"))
  }

  private fun rows(database: File, sql: String): List<String> =
    SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
      db.rawQuery(sql, null).use { cursor ->
        buildList { while (cursor.moveToNext()) add((0 until cursor.columnCount).joinToString("|") { cursor.getString(it) ?: "null" }) }
      }
    }

  /** Le righe inventate ci sono tutte, uguali: l'albero, l'allegato, i ricordi, il consumo, il promemoria. */
  private fun assertSeeded(database: File) {
    assertEquals(listOf("1|null", "2|1", "3|1", "4|3"), rows(database, "SELECT id, parentId FROM messages ORDER BY id"))
    assertEquals(listOf("4"), rows(database, "SELECT activeLeafId FROM conversations"))
    assertEquals(listOf("lago-inventato.jpg"), rows(database, "SELECT name FROM attachments"))
    assertEquals(listOf("Il cane inventato si chiama Pepe", "chiave-di-prova-groq"), rows(database, "SELECT text FROM memories ORDER BY id"))
    assertEquals(listOf("modello-inventato"), rows(database, "SELECT model FROM usage_events"))
    assertEquals(listOf("Annaffiare le piante inventate"), rows(database, "SELECT text FROM reminders"))
  }

  /** Un database semplice a una versione data, scritto senza Room. */
  private fun plainDatabase(version: Int, rows: Int = 1) {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE IF NOT EXISTS ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      repeat(rows) { db.execSQL("INSERT INTO ricordi (testo) VALUES ('ricordo inventato $it')") }
      db.version = version
    }
  }

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  // --- la copia ----------------------------------------------------------------------------------

  /** Una v7 in WAL: la copia ha anche le righe che stanno solo nel WAL, senza temporanei rimasti, e l'originale e' com'era. */
  @Test
  fun `v7 in WAL - la copia ha le righe che stanno solo nel WAL`() {
    walDatabaseV7()

    val result = backupBeforeMigration(file, targetVersion = PAMPAI_DB_VERSION + 1, now = 1_000L)

    assertTrue("$result", result is BackupResult.Done)
    val backup = (result as BackupResult.Done).file
    assertEquals("$PAMPAI_DB_NAME.v$PAMPAI_DB_VERSION-backup", backup.name)
    assertEquals(PAMPAI_DB_VERSION, readFacts(backup)!!.version)
    assertSeeded(backup)
    // Niente nomi temporanei rimasti, e l'originale e' com'era.
    assertTrue(names().toString(), names().none { it.contains(".tmp") })
    assertSeeded(file)
  }

  /**
   * Una copia controllata che non passa il controllo due volte (qui si rovina scrivendola): si toglie,
   * si ritenta una volta, e alla fine resta una copia **grezza**, coi byte giusti ma senza il nome di
   * una copia controllata. Prima della correzione: «Failed» e nessuna copia.
   */
  @Test
  fun `due copie che non passano il controllo - resta la grezza`() {
    walDatabaseV7()
    val spoiled = TestFiles(onCopy = { from, to ->
      RealDatabaseFiles.copy(from, to)
      if (to.name.contains("-backup")) RandomAccessFile(to, "rw").use { it.setLength(it.length() / 2) }
    })

    val result = backupBeforeMigration(file, targetVersion = PAMPAI_DB_VERSION + 1, now = 1_000L, files = spoiled)

    assertTrue("$result", result is BackupResult.Raw)
    assertEquals(2, spoiled.targets.count { it.contains("-backup") })
    assertTrue(names().toString(), names().none { it.contains("-backup") || it.contains(".tmp") })
    val raw = (result as BackupResult.Raw).file
    assertEquals("$PAMPAI_DB_NAME.v$PAMPAI_DB_VERSION-grezza-1000", raw.name)
    assertTrue("la grezza non ha i byte dell'originale", sameBytes(file, raw))
    assertSeeded(raw)
    assertSeeded(file)
  }

  /** Una copia rovinata si toglie, e la seconda, buona, prende il nome vero. */
  @Test
  fun `copia rovinata tolta - la seconda, buona, prende il nome`() {
    walDatabaseV7()
    var first = true
    val oneBadCopy = TestFiles(onCopy = { from, to ->
      RealDatabaseFiles.copy(from, to)
      if (from.name == PAMPAI_DB_NAME && first) {
        first = false
        RandomAccessFile(to, "rw").use { it.setLength(it.length() / 2) }
      }
    })

    val result = backupBeforeMigration(file, targetVersion = PAMPAI_DB_VERSION + 1, now = 1_000L, files = oneBadCopy)

    assertTrue("$result", result is BackupResult.Done)
    assertEquals(2, oneBadCopy.copies.count { it == PAMPAI_DB_NAME })
    assertSeeded((result as BackupResult.Done).file)
    assertTrue(names().toString(), names().none { it.contains(".tmp") })
  }

  /** Il disco pieno durante la copia, prima di una migrazione: nessuna copia, l'avviso, e il database (intero) si apre. */
  @Test
  fun `disco pieno nella copia - avviso, e il database si apre`() {
    walDatabaseV7()
    val full = TestFiles(onCopy = { _, _ -> throw IOException("No space left on device (inventato)") })
    val recovery = DatabaseRecovery(context)

    val database = openDatabase(context, recovery, targetVersion = PAMPAI_DB_VERSION + 1, files = full, now = { 5_000L })
    try {
      assertTrue(database.isOpen)
      assertEquals(4L, database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM messages").use { it.moveToFirst(); it.getLong(0) })
    } finally {
      database.close()
    }
    val notice = recovery.notice.value
    assertEquals(RecoveryKind.BACKUP_FAILED, notice?.kind)
    assertEquals("Copia di sicurezza non riuscita", notice?.title)
    assertTrue(names().toString(), names().none { it.contains("-backup") || it.contains("-grezza") || it.contains(".tmp") })
    // L'avviso resta anche se il processo muore prima che la UI lo mostri.
    assertEquals(RecoveryKind.BACKUP_FAILED, DatabaseRecovery(context).notice.value?.kind)
  }

  /**
   * I dati di una PampAI piu' nuova: niente copia (non serve, non si tocca niente), e l'apertura si
   * ferma con il suo motivo. Prima: una copia e poi Room che cancellava tutte le tabelle.
   */
  @Test
  fun `dati di una versione piu' nuova - niente copia, apertura ferma`() {
    plainDatabase(PAMPAI_DB_VERSION + 1, rows = 3)
    val before = file.readBytes()

    assertEquals(BackupResult.Newer(PAMPAI_DB_VERSION + 1), backupBeforeMigration(context, PAMPAI_DB_NAME))
    val error = runCatching { openDatabase(context, DatabaseRecovery(context)) }.exceptionOrNull()

    assertTrue("$error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.NEWER_DATA)
    assertTrue(error!!.message!!, error.message!!.contains("aggiorna PampAI"))
    assertTrue("il file e' cambiato", file.readBytes().contentEquals(before))
    assertEquals(listOf("3"), rows(file, "SELECT COUNT(*) FROM ricordi"))
    assertTrue(names().toString(), names().none { it.contains("-backup") || it.contains("broken") })
  }

  @Test
  fun `alla versione dell'app, o senza database, non si copia niente`() {
    assertEquals(BackupResult.NotNeeded, backupBeforeMigration(context, PAMPAI_DB_NAME))
    plainDatabase(PAMPAI_DB_VERSION)
    assertEquals(BackupResult.NotNeeded, backupBeforeMigration(context, PAMPAI_DB_NAME))
    assertTrue(names().toString(), names().none { it.contains("-backup") })
  }

  /**
   * Una copia fatta non si sovrascrive (una riga in piu', come una migrazione interrotta e ripresa: la
   * copia nuova prende un altro nome), una copia con gli stessi byte non si rifa', la v3 non si tocca.
   * La rotazione vera (due versioni, 30 giorni, la v7) e' in `DatabaseCorrectionsTest`.
   */
  @Test
  fun `una copia fatta non si sovrascrive, la v3 non si tocca`() {
    val older = PAMPAI_DB_VERSION - 1
    plainDatabase(older, rows = 1)
    val v3 = File(dir, "$PAMPAI_DB_NAME.v3-backup").apply { writeText("la copia storica inventata della v3"); setLastModified(10L) }

    val first = backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 1_000_000L) as BackupResult.Done
    assertEquals("$PAMPAI_DB_NAME.v$older-backup", first.file.name)
    plainDatabase(older, rows = 1)
    val second = backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 2_000_000L) as BackupResult.Done
    assertEquals("$PAMPAI_DB_NAME.v$older-backup.2000000", second.file.name)
    assertEquals(listOf("1"), rows(first.file, "SELECT COUNT(*) FROM ricordi"))
    assertEquals(listOf("2"), rows(second.file, "SELECT COUNT(*) FROM ricordi"))

    val third = backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 3_000_000L)

    assertEquals(BackupResult.AlreadyThere(second.file, older), third)
    val backups = names().filter { it.contains("-backup") && SQLITE_SUFFIXES.drop(1).none { suffix -> it.endsWith(suffix) } }
    assertEquals(listOf(v3.name, first.file.name, second.file.name).sorted(), backups)
    assertEquals("la copia storica inventata della v3", v3.readText())
  }

  // --- la fermata --------------------------------------------------------------------------------

  /**
   * Un file rovinato: resta dov'e', intero, e l'apertura si ferma con il suo motivo, che offre un
   * archivio nuovo. Prima si spostava da parte e si apriva un database nuovo.
   */
  @Test
  fun `file rovinato - apertura ferma, file intero`() {
    val garbage = ByteArray(8192) { (it % 251).toByte() }.also { it.fill(0x41, 0, 100) }
    file.writeBytes(garbage)
    val recovery = DatabaseRecovery(context)

    val error = runCatching { openDatabase(context, recovery, now = { 7_000L }) }.exceptionOrNull()

    assertTrue("$error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    assertTrue("l'originale non c'e' piu'", file.readBytes().contentEquals(garbage))
    assertTrue(names().toString(), names().none { it.contains("broken") || it.endsWith(".moving") })
    assertNull(recovery.notice.value)
  }

  // --- tutto il giro ----------------------------------------------------------------------------

  /**
   * La copia prima della migrazione, poi il file principale rovinato davvero (l'intestazione azzerata:
   * «file is not a database»): l'apertura si ferma e il file resta com'e'; rimettendo la copia al suo
   * posto (a mano, come farebbe una persona) tutto torna, anche le righe che stavano nel WAL.
   */
  @Test
  fun `file rovinato dopo la copia - la copia lo ripristina`() {
    walDatabaseV7()
    val backup = (backupBeforeMigration(file, targetVersion = PAMPAI_DB_VERSION + 1, now = 1_000L) as BackupResult.Done).file
    // La migrazione «interrotta»: il file principale rovinato, il WAL rimasto.
    RandomAccessFile(file, "rw").use { it.write(ByteArray(100)) }

    val damaged = file.readBytes()
    val error = runCatching { openDatabase(context, DatabaseRecovery(context), now = { 9_000L }) }.exceptionOrNull()
    assertTrue("$error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    assertTrue("il file rovinato e' cambiato", file.readBytes().contentEquals(damaged))

    // Il ripristino: la copia (con il suo WAL) al posto del database.
    SQLITE_SUFFIXES.forEach { File(file.path + it).delete() }
    SQLITE_SUFFIXES.forEach { suffix -> File(backup.path + suffix).takeIf { it.exists() }?.copyTo(File(file.path + suffix)) }
    val restored = openDatabase(context, DatabaseRecovery(context))
    try {
      val db = restored.openHelper.readableDatabase
      assertEquals(4L, db.query("SELECT COUNT(*) FROM messages").use { it.moveToFirst(); it.getLong(0) })
      assertEquals("chiave-di-prova-groq", db.query("SELECT text FROM memories WHERE id = 2").use { it.moveToFirst(); it.getString(0) })
      assertEquals(3L, db.query("SELECT parentId FROM messages WHERE id = 4").use { it.moveToFirst(); it.getLong(0) })
    } finally {
      restored.close()
    }
  }

  // --- l'avviso ---------------------------------------------------------------------------------

  /**
   * Fra due problemi di adesso resta il piu' grave (una copia non riuscita non copre una pagina
   * rovinata); un avviso scritto prima della 4.0 (tre righe, «ripartite da zero») si legge ancora, ma
   * nella storia, non fra i problemi.
   */
  @Test
  fun `avvisi - il piu' grave resta, uno di prima si legge`() {
    val recovery = DatabaseRecovery(context)
    recovery.report(RecoveryNotice(1L, "", "pagina rovinata", RecoveryKind.CORRUPTION_SEEN))
    recovery.report(RecoveryNotice(2L, "", "disco pieno", RecoveryKind.BACKUP_FAILED))
    assertEquals(RecoveryKind.CORRUPTION_SEEN, recovery.notice.value?.kind)
    assertEquals(RecoveryKind.CORRUPTION_SEEN, DatabaseRecovery(context).notice.value?.kind)

    // Il file di un avviso scritto prima della 4.0 ha tre righe: era sempre «ripartite da zero».
    File(dir, "$PAMPAI_DB_NAME.recovered").writeText("3\n$PAMPAI_DB_NAME.broken-3\nvecchio errore")
    val old = DatabaseRecovery(context)
    assertNull(old.notice.value)
    assertEquals(RecoveryKind.RESET, old.history.value?.kind)
    assertEquals("Conversazioni ripartite da zero", old.history.value?.title)
    assertEquals(RecoveryKind.RESET, DatabaseRecovery(context).history.value?.kind)

    DatabaseRecovery(context).dismissHistory()
    assertNull(DatabaseRecovery(context).history.value)
  }
}
