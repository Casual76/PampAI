package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4c · Migrazione Room `11 -> 12` da `11.json` reale (`AutoMigration(from = 11, to = 12)`):
 * - le righe v11 (`conversations`, `messages`, `assist_history`, `assist_chats`, `assist_chat_turns`,
 *   `assist_pending_deletes`, `usage_events`) sopravvivono intatte;
 * - nasce `dictation_receipts` con PK `key` e indice su `atMillis`, senza contenuto;
 * - `7.json..11.json` restano identici e `12.json` e' esportato.
 *
 * Tutte le righe sono inventate e riconoscibili come tali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration11To12Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-11-12.db").apply {
    parentFile?.mkdirs()
    delete()
  }

  @get:Rule
  val helper = MigrationTestHelper(
    InstrumentationRegistry.getInstrumentation(),
    file,
    AndroidSQLiteDriver(),
    PampaiDatabase::class,
  )

  private fun SQLiteConnection.count(sql: String): Long = prepare(sql).use { c ->
    assertTrue(c.step())
    c.getLong(0)
  }

  private fun SQLiteConnection.names(sql: String): List<String> = prepare(sql).use { c ->
    val out = mutableListOf<String>()
    while (c.step()) out += c.getText(0)
    out
  }

  @Test
  fun migratesV11ToV12KeepingRows() {
    helper.createDatabase(11).use { db ->
      db.execSQL("PRAGMA foreign_keys = ON")
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (9, 'Viaggio finto a Siena', 1000, 2000, 'groq', 'app', 1, NULL, 1, NULL, 0, 92)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (91, 9, 'USER', 'Quanto dista Siena?', NULL, 'DONE', NULL, 1000, 'TEXT', NULL, 0, NULL)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (92, 9, 'ASSISTANT', 'Circa un ora inventata.', NULL, 'DONE', NULL, 1100, 'TEXT', 91, 1100, NULL)",
      )
      db.execSQL(
        "INSERT INTO assist_history (requestId, app, appName, atMillis, kind, style, question, inputChars, pageTitle, answer, receiptsJson, outcome, pageAddress, origin, untrusted) " +
          "VALUES ('req-v11-1', 'dev.pampa.mail', 'Pampa Mail', 3000, 'summarize', NULL, 'Riassumi la bozza finta', 23, NULL, 'Bozza inventata.', NULL, 'done', NULL, 'foreground', 1)",
      )
      db.execSQL(
        "INSERT INTO assist_chats (chatId, owner, ready, createdAtMillis, `text`, untrusted, sourceKind, title, toolsEnabled, selectedProvider, selectedModel, " +
          "filePath, fileName, fileType, fileForm, fileMime, fileBytes, fileSha256, filePageFrom, filePageTo, filePageOf, fileChars, fileUntilMillis, fileRemovedAtMillis, " +
          "questions, lastAtMillis, lastQuestion, lastAnswer, lastOutcome, lastRequestId, fileTokens) VALUES " +
          "('chatFintaV11Archive1', 'dev.pampa.archive', 1, 5000, 0, 1, 'assist_file', NULL, 0, NULL, NULL, " +
          "'/data/finto/kept/v11.bin', 'nota-finta.pdf', 'application/pdf', 'original', 'application/pdf', 2048, 'bb', 1, 2, 4, NULL, 9000, NULL, " +
          "1, 6000, 'Contenuto?', 'Inventato.', 'done', 'req-c1', 600)",
      )
      db.execSQL(
        "INSERT INTO assist_chat_turns (chatId, seq, createdAtMillis, origin, question, answer, outcome, untrusted, fence, receiptsJson, requestId) " +
          "VALUES ('chatFintaV11Archive1', 1, 5100, 'app', 'Contenuto?', 'Inventato.', 'done', 1, 'a1b2c3d4e5f6', NULL, 'req-c1')",
      )
      db.execSQL(
        "INSERT INTO assist_pending_deletes (path, createdAtMillis, attempts, lastErrorKind) " +
          "VALUES ('/data/finto/kept/pending-v11.bin', 7000, 2, 'IOException')",
      )
      db.execSQL(
        "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens, callerApp) " +
          "VALUES (31, 4000, 'gemini', 'modello-finto', 'CHAT', 70, 20, 0.0, NULL, 250, NULL, NULL, 0, NULL, NULL, 'dev.pampa.archive')",
      )
    }

    helper.runMigrationsAndValidate(12, emptyList()).use { m ->
      // Righe v11 intatte.
      m.prepare("SELECT title, activeLeafId FROM conversations WHERE id = 9").use { c ->
        assertTrue(c.step())
        assertEquals("Viaggio finto a Siena", c.getText(0))
        assertEquals(92L, c.getLong(1))
      }
      assertEquals(2L, m.count("SELECT COUNT(*) FROM messages WHERE conversationId = 9"))
      m.prepare("SELECT app, question, answer, untrusted FROM assist_history WHERE requestId = 'req-v11-1'").use { c ->
        assertTrue(c.step())
        assertEquals("dev.pampa.mail", c.getText(0))
        assertEquals("Riassumi la bozza finta", c.getText(1))
        assertEquals("Bozza inventata.", c.getText(2))
        assertEquals(1L, c.getLong(3))
      }
      m.prepare("SELECT owner, fileName, questions, untrusted FROM assist_chats WHERE chatId = 'chatFintaV11Archive1'").use { c ->
        assertTrue(c.step())
        assertEquals("dev.pampa.archive", c.getText(0))
        assertEquals("nota-finta.pdf", c.getText(1))
        assertEquals(1L, c.getLong(2))
        assertEquals(1L, c.getLong(3))
      }
      m.prepare("SELECT question, answer, fence, requestId FROM assist_chat_turns WHERE chatId = 'chatFintaV11Archive1'").use { c ->
        assertTrue(c.step())
        assertEquals("Contenuto?", c.getText(0))
        assertEquals("Inventato.", c.getText(1))
        assertEquals("a1b2c3d4e5f6", c.getText(2))
        assertEquals("req-c1", c.getText(3))
      }
      m.prepare("SELECT path, attempts, lastErrorKind FROM assist_pending_deletes").use { c ->
        assertTrue(c.step())
        assertEquals("/data/finto/kept/pending-v11.bin", c.getText(0))
        assertEquals(2L, c.getLong(1))
        assertEquals("IOException", c.getText(2))
      }
      m.prepare("SELECT callerApp, promptTokens, completionTokens FROM usage_events WHERE id = 31").use { c ->
        assertTrue(c.step())
        assertEquals("dev.pampa.archive", c.getText(0))
        assertEquals(70L, c.getLong(1))
        assertEquals(20L, c.getLong(2))
      }

      // Nuova tabella dictation_receipts vuota, con indice su atMillis.
      val tables = m.names("SELECT name FROM sqlite_master WHERE type = 'table'")
      assertTrue(tables.toString(), "dictation_receipts" in tables)
      assertEquals(0L, m.count("SELECT COUNT(*) FROM dictation_receipts"))
      val indices = m.names("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'dictation_receipts'")
      assertTrue(indices.toString(), "index_dictation_receipts_atMillis" in indices)

      // Operativita' SQL + vero @Upsert sulla stessa chiave tramite Room DAO (Sol #13).
      val k1 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
      val k2 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
      m.execSQL(
        "INSERT INTO dictation_receipts (`key`, atMillis, accepted, finished, outcome, spent) " +
          "VALUES ('$k1', 10000, 1, 0, NULL, 0)",
      )
      m.execSQL(
        "INSERT INTO dictation_receipts (`key`, atMillis, accepted, finished, outcome, spent) " +
          "VALUES ('$k2', 50000, 1, 0, NULL, 0)",
      )
      assertEquals(2L, m.count("SELECT COUNT(*) FROM dictation_receipts"))
      m.execSQL("DELETE FROM dictation_receipts WHERE atMillis < 20000")
      assertEquals(1L, m.count("SELECT COUNT(*) FROM dictation_receipts"))
    }

    // Apre il DB migrato con Room v12 e verifica @Upsert sulla stessa chiave tramite DictationReceiptDao.
    val k2 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
    val roomDb = androidx.room.Room.databaseBuilder(context, PampaiDatabase::class.java, file.name)
      .allowMainThreadQueries()
      .build()
    try {
      kotlinx.coroutines.runBlocking {
        val dao = roomDb.dictationReceipts()
        val before = dao.get(k2)
        assertTrue("riga k2 presente dopo migrazione", before != null && !before.finished)
        dao.upsert(DictationReceiptEntity(k2, 55000L, accepted = true, finished = true, outcome = "clean", spent = true))
        val all = dao.all()
        assertEquals("upsert aggiorna senza duplicare", 1, all.size)
        val updated = dao.get(k2)!!
        assertEquals(55000L, updated.atMillis)
        assertTrue(updated.finished)
        assertEquals("clean", updated.outcome)
        assertTrue(updated.spent)
      }
    } finally {
      roomDb.close()
    }
  }

  @Test
  fun schemasV7ToV11KeptAndV12Exported() {
    // F12.pampai.19: la versione corrente e' andata avanti (13, Migration12To13Test).
    assertTrue(PAMPAI_DB_VERSION >= 12)
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v12File = File(dir, "12.json")
    assertTrue("manca 12.json esportato", v12File.isFile)
    val v12 = v12File.readText()
    assertTrue(v12.contains("\"version\": 12"))
    assertTrue(v12.contains("\"tableName\": \"dictation_receipts\""))
    assertTrue(v12.contains("index_dictation_receipts_atMillis"))

    val expected = mapOf(
      "7.json" to ("bc8b4520aa70d6dde0bd58e521cbff87" to "59ce21f4f5068d7db4a338308147fc041bc8420247dddac6edbf85efc41ae6e2"),
      "8.json" to ("9fb6bde5c02feab6d22dfd76e5856cd2" to "80a057a19b98eb1cfa99c1cd2c9d2eab2e2c1e55febea22f80dc482e71b8db55"),
      "9.json" to ("860aaa31d23591ce0b67d8e393f250e8" to "937c48fc2097b8afac320ff4417a93bffc3ca21e0ce329035f185e4a3b710d4f"),
      "10.json" to ("f7221b1225c2a7d1d180b8a91326d955" to "2c26faf402cdf407505f70294e09055b2022d88c8a9c7bb048dd80e583180969"),
      "11.json" to ("7d02b32b19f4ec27e445615b9946cfe1" to "a53995f74367e683198342bb36647e16bb12220b95e3bc2d4e3a3541f674c0b6"),
    )
    expected.forEach { (name, pair) ->
      val (identityHash, sha256) = pair
      val content = File(dir, name).readText().replace("\r\n", "\n")
      assertTrue(name, content.contains("\"identityHash\": \"$identityHash\""))
      val digest = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
      assertEquals("blob SHA-256 immutato per $name", sha256, digest)
    }
    assertFalse("11.json non deve avere dictation_receipts", File(dir, "11.json").readText().contains("dictation_receipts"))
  }
}
