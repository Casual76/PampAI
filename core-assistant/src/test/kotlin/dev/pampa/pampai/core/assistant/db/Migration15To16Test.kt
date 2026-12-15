package dev.pampa.pampai.core.assistant.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import dev.pampa.pampai.core.assistant.di.DatabaseModule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · Migrazione Room `15 -> 16` da `15.json` reale (`AutoMigration(from = 15, to = 16)`): le sette tabelle della
 * trascrizione lunga (`assist_results`, `ai_key_states`, `assist_model_approvals`, `assist_transcribe_jobs`,
 * `assist_transcribe_pieces`, `assist_transcribe_spend`, `assist_transcribe_caps`) nascono vuote, tutte le righe di prima restano uguali, lo schema
 * combacia con `16.json`, Room v16 ci scrive e rilegge; `7.json..15.json` restano identici. La copia `pampai.db.v15-backup`
 * prima della migrazione, per la via di `DataStartup` (`DatabaseModule.provideDatabase`), sta in [Migration15To16BackupTest].
 *
 * Tutte le righe sono inventate e riconoscibili come tali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration15To16Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-15-16.db").apply {
    parentFile?.mkdirs()
    delete()
  }

  @get:Rule
  val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), file, AndroidSQLiteDriver(), PampaiDatabase::class)

  private val newTables = listOf(
    "ai_key_states", "assist_model_approvals", "assist_results", "assist_transcribe_caps", "assist_transcribe_jobs", "assist_transcribe_pieces", "assist_transcribe_spend",
  )

  /** Le tabelle con righe inventate: si confrontano riga per riga. */
  private val filled = listOf("conversations", "messages", "attachments", "usage_events", "memories", "dictation_receipts", "assist_history")

  @Test
  fun migratesV15ToV16KeepingRows() {
    val countsBefore: Map<String, Long>
    val rowsBefore: Map<String, List<String>>
    helper.createDatabase(15).use { db ->
      seedV15(db)
      countsBefore = db.tableCounts()
      rowsBefore = filled.associateWith { db.rows(it) }
      newTables.forEach { assertFalse("$it c'era gia' nella v15", it in countsBefore) }
    }

    helper.runMigrationsAndValidate(16, emptyList()).use { m ->
      m.execSQL("PRAGMA foreign_keys = ON")
      assertEquals(16L, m.count("PRAGMA user_version"))
      val after = m.tableCounts()
      newTables.forEach { assertEquals("$it deve nascere vuota", 0L, after[it]) }
      assertEquals(countsBefore, after - newTables.toSet())
      filled.forEach { table -> assertEquals(table, rowsBefore.getValue(table), m.rows(table)) }
      assertEquals(0, m.names("PRAGMA foreign_key_check").size)
      assertEquals(listOf("ok"), m.names("PRAGMA integrity_check"))
      // Solo aggiunte: nessuna chiave esterna nelle tabelle nuove.
      newTables.forEach { assertTrue(it, m.names("PRAGMA foreign_key_list('$it')").isEmpty()) }
    }

    // Room v16 sul database migrato: una riga per tabella nuova si scrive e si rilegge.
    val roomDb = androidx.room.Room.databaseBuilder(context, PampaiDatabase::class.java, file.name).allowMainThreadQueries().build()
    try {
      roomDb.assistResults().upsert(
        AssistResultEntity("risultato-finto", "dev.pampa.notes.finta", 71, "transcript", "application/json", "t/finto.json", 120, "0".repeat(64), "file", 1_000, 2_000),
      )
      assertEquals("transcript", roomDb.assistResults().get("risultato-finto")?.kind)
      roomDb.aiKeyStates().upsert(AiKeyStateEntity("groq", "impronta-finta", 1, "unknown", 1_000))
      assertEquals(1L, roomDb.aiKeyStates().get("groq")?.keyRevision)
      roomDb.modelApprovals().upsert(AssistModelApprovalEntity("dev.pampa.notes.finta", "openrouter", "modello-finto", 1_000))
      assertTrue(roomDb.modelApprovals().approved("dev.pampa.notes.finta", "openrouter", "modello-finto"))
      assertFalse(roomDb.modelApprovals().approved("dev.pampa.notes.finta", "openrouter", "altro-modello-finto"))
      roomDb.transcribeJobs().upsert(
        TranscribeJobEntity("dev.pampa.notes.finta", "lavoro-finto", 1_000, "queued", expiresAt = 9_000, updatedAtMillis = 1_000, body = "{}"),
      )
      assertEquals("queued", roomDb.transcribeJobs().get("dev.pampa.notes.finta", "lavoro-finto")?.state)
      roomDb.transcribeJobs().append(listOf(TranscribePieceEntity("dev.pampa.notes.finta", "lavoro-finto", 1_000, 0, 0, byteArrayOf(42))))
      assertEquals(42.toByte(), roomDb.transcribeJobs().pieces("dev.pampa.notes.finta", "lavoro-finto", 1_000).single().payload.single())
      roomDb.transcribeSpend().upsert(
        TranscribeSpendEntity("tentativo-finto", "dev.pampa.notes.finta", "cartella-finta", "lavoro-finto", "groq", "modello-finto", outcome = "reserved", createdAtMillis = 1_000),
      )
      assertNull(roomDb.transcribeSpend().get("tentativo-finto")?.chargedMicros)
      roomDb.transcribeCaps().upsert(TranscribeCapEntity("dev.pampa.notes.finta", "cartella-finta", 50_000, "USD", 1_000))
      assertEquals(50_000L, roomDb.transcribeCaps().get("dev.pampa.notes.finta", "cartella-finta")?.capMicros)
    } finally {
      roomDb.close()
    }
  }

  @Test
  fun schemasKeptAndV16Exported() {
    assertTrue(PAMPAI_DB_VERSION >= 16)
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v16 = File(dir, "16.json").also { assertTrue("manca 16.json esportato", it.isFile) }.readText()
    assertTrue(v16.contains("\"version\": 16"))
    newTables.forEach { assertTrue("16.json senza $it", v16.contains("\"tableName\": \"$it\"")) }
    val expected = mapOf(
      "7.json" to ("bc8b4520aa70d6dde0bd58e521cbff87" to "59ce21f4f5068d7db4a338308147fc041bc8420247dddac6edbf85efc41ae6e2"),
      "8.json" to ("9fb6bde5c02feab6d22dfd76e5856cd2" to "80a057a19b98eb1cfa99c1cd2c9d2eab2e2c1e55febea22f80dc482e71b8db55"),
      "9.json" to ("860aaa31d23591ce0b67d8e393f250e8" to "937c48fc2097b8afac320ff4417a93bffc3ca21e0ce329035f185e4a3b710d4f"),
      "10.json" to ("f7221b1225c2a7d1d180b8a91326d955" to "2c26faf402cdf407505f70294e09055b2022d88c8a9c7bb048dd80e583180969"),
      "11.json" to ("7d02b32b19f4ec27e445615b9946cfe1" to "a53995f74367e683198342bb36647e16bb12220b95e3bc2d4e3a3541f674c0b6"),
      "12.json" to ("b71d4bf74f8949c786b17a9bc338b039" to "682ee1926604bee71870efc91fa817467ddda3fc3ac6cb1fb35820e46042d3d1"),
      "13.json" to ("9ff64085fbbcc282ac6d482bdb0de850" to "c0cb641388bd81d72f4e81fd8443e3142c590489b2a94285c7224e0d0a79db8b"),
      "14.json" to ("33b6f441acfc69e010ff2ea26139177a" to "f166dc2a7fcd66c7d960511a59ac8dba6f4401167a93a31f80b2f190b3a1b450"),
      // F12.pampai.5a: 15.json fra gli immutabili, coi valori del file di `main` (identityHash e SHA-256 a fine riga LF).
      "15.json" to ("92704e3446dcc0dba7c3e4b052ac04b5" to "3cac6c290b8417d49da0e4b2f2c9db3ce1f7519f23c4f449379142320050930e"),
    )
    expected.forEach { (name, pair) ->
      val (identityHash, sha256) = pair
      val content = File(dir, name).readText().replace("\r\n", "\n")
      assertTrue(name, content.contains("\"identityHash\": \"$identityHash\""))
      val digest = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
      assertEquals("blob SHA-256 immutato per $name", sha256, digest)
    }
    assertFalse("15.json non deve avere le tabelle nuove", File(dir, "15.json").readText().contains("assist_transcribe_jobs"))
  }

  private fun seedV15(db: SQLiteConnection) {
    db.execSQL("PRAGMA foreign_keys = ON")
    db.execSQL(
      "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId, loadedToolsJson, forkedFromId, forkedFromTitle) " +
        "VALUES (16, 'Lezione finta di storia', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, 162, NULL, NULL, NULL)",
    )
    db.execSQL("INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) VALUES (161, 16, 'USER', 'Riassumi la lezione finta', NULL, 'DONE', NULL, 1000, 'TEXT', NULL, 1000, NULL)")
    db.execSQL("INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) VALUES (162, 16, 'ASSISTANT', 'Riassunto finto.', NULL, 'DONE', NULL, 1100, 'TEXT', 161, 1100, NULL)")
    db.execSQL("INSERT INTO messages (id, conversationId, role, text, status, createdAtMillis, mode, parentId, selectedAtMillis) VALUES (163, 16, 'ASSISTANT', 'chiave-di-prova-groq', 'DONE', 1200, 'TEXT', 161, 1200)")
    db.execSQL("INSERT INTO attachments VALUES (1, 161, 'FILE', 'text/plain', 'appunti-finti.txt', 'finto/appunti.txt', 42)")
    db.execSQL(
      "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens, callerApp) " +
        "VALUES (4, 2000, 'groq', 'modello-voce-finto', 'STT', NULL, NULL, 0.0002, 42.0, 900, NULL, NULL, 0, NULL, NULL, 'dev.pampa.notes.finta')",
    )
    db.execSQL("INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned, forgotten) VALUES (6, 'Ricordo finto: studia la sera', 3000, 16, 0, 0)")
    db.execSQL("INSERT INTO dictation_receipts (`key`, atMillis, accepted, finished, outcome, spent) VALUES ('impronta-finta-dettatura', 4000, 1, 1, NULL, 1)")
    copyRow(db, "assist_history")
  }

  /** Una riga di [table] coi valori di serie per ogni colonna NOT NULL (la tabella non e' di questa fase). */
  private fun copyRow(db: SQLiteConnection, table: String) {
    val columns = mutableListOf<Triple<String, String, Boolean>>()
    db.prepare("PRAGMA table_info('$table')").use { c ->
      while (c.step()) columns += Triple(c.getText(1), c.getText(2), c.getLong(3) == 1L || c.getLong(5) > 0L)
    }
    val names = columns.joinToString(", ") { "`${it.first}`" }
    val values = columns.joinToString(", ") { (name, type, required) ->
      when {
        !required -> "NULL"
        type.equals("INTEGER", true) -> if (name == "id") "7" else "1"
        type.equals("REAL", true) -> "0.5"
        else -> "'valore-finto-$name'"
      }
    }
    db.execSQL("INSERT INTO `$table` ($names) VALUES ($values)")
  }
}

/**
 * F12.pampai.5a · La copia di sicurezza prima della migrazione `15 -> 16`, per la via di `DataStartup`
 * (`DatabaseModule.provideDatabase`): un archivio v15 vero con righe inventate si apre come v16, accanto resta
 * `pampai.db.v15-backup`, alla versione 15 e con le stesse righe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration15To16BackupTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File = context.getDatabasePath(PAMPAI_DB_NAME).apply {
    parentFile?.mkdirs()
    parentFile?.listFiles()?.forEach { it.deleteRecursively() }
  }

  @get:Rule
  val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), file, AndroidSQLiteDriver(), PampaiDatabase::class)

  @Test
  fun backupV15MadeBeforeOpeningV16() {
    helper.createDatabase(15).use { db ->
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId, loadedToolsJson, forkedFromId, forkedFromTitle) " +
          "VALUES (31, 'Gita finta in montagna', 1000, 2000, NULL, 'app', 0, NULL, 0, NULL, 0, NULL, NULL, NULL, NULL)",
      )
    }

    val opened = DatabaseModule.provideDatabase(context, DatabaseRecovery(context))
    try {
      opened.openHelper.readableDatabase.query("PRAGMA user_version").use { c ->
        assertTrue(c.moveToFirst())
        assertEquals(PAMPAI_DB_VERSION, c.getInt(0))
      }
      opened.openHelper.readableDatabase.query("SELECT title FROM conversations WHERE id = 31").use { c ->
        assertTrue(c.moveToFirst())
        assertEquals("Gita finta in montagna", c.getString(0))
      }
    } finally {
      opened.close()
    }

    val backup = File(file.parentFile, "$PAMPAI_DB_NAME.v15-backup")
    assertTrue("nessuna copia v15: ${file.parentFile?.list()?.toList()}", backup.isFile)
    SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
      assertEquals(15, copy.version)
      copy.rawQuery("SELECT title FROM conversations WHERE id = 31", null).use { row ->
        assertTrue(row.moveToFirst())
        assertEquals("Gita finta in montagna", row.getString(0))
      }
      copy.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE name = 'assist_transcribe_jobs'", null).use { row ->
        assertTrue(row.moveToFirst())
        assertEquals("la copia e' quella di prima della migrazione", 0, row.getInt(0))
      }
    }
  }
}

private fun SQLiteConnection.count(sql: String): Long = prepare(sql).use { c ->
  assertTrue(c.step())
  c.getLong(0)
}

private fun SQLiteConnection.names(sql: String): List<String> = prepare(sql).use { c ->
  val out = mutableListOf<String>()
  while (c.step()) out += c.getText(0)
  out
}

private fun SQLiteConnection.rows(table: String): List<String> = prepare("SELECT * FROM `$table` ORDER BY rowid").use { c ->
  val out = mutableListOf<String>()
  while (c.step()) out += (0 until c.getColumnCount()).joinToString("|") { if (c.isNull(it)) "NULL" else c.getText(it) }
  out
}

private fun SQLiteConnection.tableCounts(): Map<String, Long> =
  names("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT IN ('room_master_table', 'android_metadata', 'sqlite_sequence') ORDER BY name")
    .associateWith { count("SELECT COUNT(*) FROM `$it`") }
