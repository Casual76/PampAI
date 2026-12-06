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
 * La copia di sicurezza vera e lo spostamento che non cancella (F12.pampai.1a, G1 delle critiche),
 * su file veri (Robolectric, SQLite vero): un database v7 scritto da Room con le righe solo nel WAL,
 * la copia controllata, il disco pieno, le copie da tenere, una migrazione andata male e il ripristino.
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

    override fun rename(from: File, to: File): Boolean = onRename(from, to)

    override fun copy(from: File, to: File) {
      copies += from.name
      onCopy(from, to)
    }

    override fun delete(file: File): Boolean = onDelete(file)
  }

  @Before
  fun pulisci() {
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

  @Test
  fun `una v7 in WAL - la copia ha anche le righe che stanno solo nel WAL`() {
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

  @Test
  fun `una copia senza il WAL non passa il controllo - si toglie, si ritenta una volta e si dice`() {
    walDatabaseV7()
    val withoutWal = TestFiles(onCopy = { from, to -> if (!from.name.endsWith("-wal")) RealDatabaseFiles.copy(from, to) })

    val result = backupBeforeMigration(file, targetVersion = PAMPAI_DB_VERSION + 1, now = 1_000L, files = withoutWal)

    assertTrue("$result", result is BackupResult.Failed)
    assertEquals(2, withoutWal.copies.count { it == PAMPAI_DB_NAME })
    assertTrue(names().toString(), names().none { it.contains("-backup") })
    assertSeeded(file)
  }

  @Test
  fun `una copia rovinata si toglie e la seconda, buona, prende il nome vero`() {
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

  @Test
  fun `disco pieno - niente copia, un avviso per la UI e il database si apre lo stesso`() {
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
    assertTrue(names().toString(), names().none { it.contains("-backup") })
    // L'avviso resta anche se il processo muore prima che la UI lo mostri.
    assertEquals(RecoveryKind.BACKUP_FAILED, DatabaseRecovery(context).notice.value?.kind)
  }

  @Test
  fun `una versione piu' nuova di quella dell'app si copia prima che Room cancelli tutto`() {
    plainDatabase(PAMPAI_DB_VERSION + 1)

    val result = backupBeforeMigration(context, PAMPAI_DB_NAME)

    assertTrue("$result", result is BackupResult.Done)
    assertEquals("$PAMPAI_DB_NAME.v${PAMPAI_DB_VERSION + 1}-backup", (result as BackupResult.Done).file.name)
  }

  @Test
  fun `alla versione dell'app, o senza database, non si copia niente`() {
    assertEquals(BackupResult.NotNeeded, backupBeforeMigration(context, PAMPAI_DB_NAME))
    plainDatabase(PAMPAI_DB_VERSION)
    assertEquals(BackupResult.NotNeeded, backupBeforeMigration(context, PAMPAI_DB_NAME))
    assertTrue(names().toString(), names().none { it.contains("-backup") })
  }

  @Test
  fun `si tengono le ultime due copie, una copia fatta non si sovrascrive, la v3 non si tocca`() {
    val older = PAMPAI_DB_VERSION - 1
    plainDatabase(older, rows = 1)
    val v3 = File(dir, "$PAMPAI_DB_NAME.v3-backup").apply { writeText("la copia storica inventata della v3"); setLastModified(10L) }

    val first = backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 1_000_000L) as BackupResult.Done
    assertEquals("$PAMPAI_DB_NAME.v$older-backup", first.file.name)
    // Una riga in piu' (una migrazione interrotta e ripresa, per dire): la prima copia non cambia.
    plainDatabase(older, rows = 1)
    val second = backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 2_000_000L) as BackupResult.Done
    assertEquals("$PAMPAI_DB_NAME.v$older-backup.2000000", second.file.name)
    assertEquals(listOf("1"), rows(first.file, "SELECT COUNT(*) FROM ricordi"))
    assertEquals(listOf("2"), rows(second.file, "SELECT COUNT(*) FROM ricordi"))

    val third = backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 3_000_000L) as BackupResult.Done

    val backups = names().filter { it.contains("-backup") && SQLITE_SUFFIXES.drop(1).none { suffix -> it.endsWith(suffix) } }
    assertEquals(listOf(v3.name, second.file.name, third.file.name).sorted(), backups)
    assertEquals("la copia storica inventata della v3", v3.readText())
    assertFalse(first.file.exists())
    assertTrue(names().toString(), names().none { it.startsWith(first.file.name + "-") })
  }

  // --- lo spostamento ---------------------------------------------------------------------------

  private fun brokenFiles(): Map<String, ByteArray> {
    val contents = mapOf(
      "" to "un database inventato che non si apre".toByteArray(),
      "-wal" to "il suo WAL inventato".toByteArray(),
    )
    contents.forEach { (suffix, bytes) -> File(file.path + suffix).writeBytes(bytes) }
    return contents
  }

  private fun assertInPlace(contents: Map<String, ByteArray>) =
    contents.forEach { (suffix, bytes) -> assertTrue("manca $suffix al suo posto", File(file.path + suffix).readBytes().contentEquals(bytes)) }

  @Test
  fun `se rinominare non si puo' si copia, si controlla e solo allora si cancella l'originale`() {
    val contents = brokenFiles()

    val moved = moveAside(file, 1_000L, TestFiles(onRename = { _, _ -> false }))

    assertEquals(MoveAsideResult.Moved("$PAMPAI_DB_NAME.broken-1000"), moved)
    contents.forEach { (suffix, bytes) ->
      assertFalse(File(file.path + suffix).exists())
      assertTrue(File(dir, "$PAMPAI_DB_NAME.broken-1000$suffix").readBytes().contentEquals(bytes))
    }
  }

  @Test
  fun `ne' rinominato ne' copiato - l'originale resta dov'e', intero, senza copie a meta'`() {
    val contents = brokenFiles()
    val stuck = TestFiles(onRename = { _, _ -> false }, onCopy = { _, to -> to.writeText("mezza copia"); throw IOException("No space left on device (inventato)") })

    val result = moveAside(file, 1_000L, stuck)

    assertTrue("$result", result is MoveAsideResult.KeptInPlace)
    assertInPlace(contents)
    assertEquals(contents.keys.map { PAMPAI_DB_NAME + it }.sorted(), names())
  }

  @Test
  fun `il database spostato torna indietro se il suo WAL non si sposta`() {
    val contents = brokenFiles()
    // Il database si rinomina, il WAL no (e non si copia): un WAL vecchio accanto a un database nuovo
    // lo rovinerebbe, quindi tutto torna al suo posto.
    val walStuck = TestFiles(
      onRename = { from, to -> !from.name.endsWith("-wal") && from.renameTo(to) },
      onCopy = { from, _ -> throw IOException("${from.name}: No space left on device (inventato)") },
    )

    val result = moveAside(file, 1_000L, walStuck)

    assertTrue("$result", result is MoveAsideResult.KeptInPlace)
    assertInPlace(contents)
    assertEquals(contents.keys.map { PAMPAI_DB_NAME + it }.sorted(), names())
  }

  @Test
  fun `un originale copiato che non si cancella - tutto torna com'era`() {
    val contents = brokenFiles()
    val undeletable = TestFiles(onRename = { _, _ -> false }, onDelete = { f -> f.name != PAMPAI_DB_NAME && f.delete() })

    val result = moveAside(file, 1_000L, undeletable)

    assertTrue("$result", result is MoveAsideResult.KeptInPlace)
    assertInPlace(contents)
    assertEquals(contents.keys.map { PAMPAI_DB_NAME + it }.sorted(), names())
  }

  @Test
  fun `apertura fallita e file bloccato - l'avviso dice che e' rimasto al suo posto`() {
    val garbage = ByteArray(8192) { (it % 251).toByte() }.also { it.fill(0x41, 0, 100) }
    file.writeBytes(garbage)
    val recovery = DatabaseRecovery(context)
    val stuck = TestFiles(onRename = { _, _ -> false }, onCopy = { _, _ -> throw IOException("No space left on device (inventato)") })

    openDatabase(context, recovery, files = stuck, now = { 7_000L }).close()

    assertTrue("l'originale non c'e' piu'", file.readBytes().contentEquals(garbage))
    assertEquals(RecoveryKind.KEPT_IN_PLACE, recovery.notice.value?.kind)
    assertEquals("Conversazioni non leggibili", recovery.notice.value?.title)
  }

  // --- tutto il giro ----------------------------------------------------------------------------

  /**
   * La copia prima della migrazione, poi la migrazione che va male e rovina il file: l'app riparte
   * vuota con l'avviso, e rimettendo la copia al suo posto tutto torna, anche le righe del WAL.
   */
  @Test
  fun `una migrazione andata male e il ripristino dalla copia`() {
    walDatabaseV7()
    val backup = (backupBeforeMigration(file, targetVersion = PAMPAI_DB_VERSION + 1, now = 1_000L) as BackupResult.Done).file
    // La migrazione «interrotta»: il file principale rovinato, il WAL rimasto.
    RandomAccessFile(file, "rw").use { it.write(ByteArray(100)) }

    val recovery = DatabaseRecovery(context)
    val fresh = openDatabase(context, recovery, now = { 9_000L })
    try {
      assertEquals(0L, fresh.openHelper.readableDatabase.query("SELECT COUNT(*) FROM messages").use { it.moveToFirst(); it.getLong(0) })
    } finally {
      fresh.close()
    }
    assertEquals(RecoveryKind.RESET, recovery.notice.value?.kind)
    assertTrue(names().toString(), File(dir, "$PAMPAI_DB_NAME.broken-9000").exists())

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

  @Test
  fun `copia non riuscita non copre un avviso piu' grave, e un avviso di prima si legge ancora`() {
    val recovery = DatabaseRecovery(context)
    recovery.report(RecoveryNotice(1L, "$PAMPAI_DB_NAME.broken-1", "file rovinato", RecoveryKind.RESET))
    recovery.report(RecoveryNotice(2L, "", "disco pieno", RecoveryKind.BACKUP_FAILED))
    assertEquals(RecoveryKind.RESET, recovery.notice.value?.kind)
    assertEquals(RecoveryKind.RESET, DatabaseRecovery(context).notice.value?.kind)

    // Il file di un avviso scritto prima della 4.0 ha tre righe: era sempre «ripartite da zero».
    File(dir, "$PAMPAI_DB_NAME.recovered").writeText("3\n$PAMPAI_DB_NAME.broken-3\nvecchio errore")
    val old = DatabaseRecovery(context).notice.value
    assertEquals(RecoveryKind.RESET, old?.kind)
    assertEquals("Conversazioni ripartite da zero", old?.title)

    DatabaseRecovery(context).dismiss()
    assertNull(DatabaseRecovery(context).notice.value)
  }
}
