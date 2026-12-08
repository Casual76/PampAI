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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.19 · Migrazione Room `12 -> 13` da `12.json` reale (`AutoMigration(from = 12, to = 13)`):
 * - le righe v12 (`conversations`, `messages`, `assist_history`, `assist_chats`, `assist_chat_turns`,
 *   `assist_pending_deletes`, `usage_events`, `dictation_receipts`) sopravvivono intatte;
 * - nasce `assist_imported_threads` vuota, PK `(owner, externalId)`, indice unico su `chatId`, FK `ON DELETE CASCADE`
 *   su `assist_chats`; `@Upsert` del DAO aggiorna senza duplicare;
 * - `7.json..12.json` restano identici (identityHash + SHA-256) e `13.json` e' esportato.
 *
 * Tutte le righe sono inventate e riconoscibili come tali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration12To13Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-12-13.db").apply {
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
  fun migratesV12ToV13KeepingRows() {
    helper.createDatabase(12).use { db ->
      db.execSQL("PRAGMA foreign_keys = ON")
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (12, 'Gita finta a Lucca', 1000, 2000, 'groq', 'app', 0, NULL, 1, NULL, 0, 122)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (121, 12, 'USER', 'Quanto costa il treno finto?', NULL, 'DONE', NULL, 1000, 'TEXT', NULL, 0, NULL)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (122, 12, 'ASSISTANT', 'Circa otto euro inventati.', NULL, 'DONE', NULL, 1100, 'TEXT', 121, 1100, NULL)",
      )
      db.execSQL(
        "INSERT INTO assist_history (requestId, app, appName, atMillis, kind, style, question, inputChars, pageTitle, answer, receiptsJson, outcome, pageAddress, origin, untrusted) " +
          "VALUES ('req-v12-1', 'dev.antigravity.classevivaexpressive', 'ClasseViva Expressive', 3000, 'answer', NULL, 'Perche il voto finto pesa?', 26, NULL, 'Pesa il doppio, per finta.', NULL, 'done', NULL, 'foreground', 0)",
      )
      db.execSQL(
        "INSERT INTO assist_chats (chatId, owner, ready, createdAtMillis, `text`, untrusted, sourceKind, title, toolsEnabled, selectedProvider, selectedModel, " +
          "filePath, fileName, fileType, fileForm, fileMime, fileBytes, fileSha256, filePageFrom, filePageTo, filePageOf, fileChars, fileUntilMillis, fileRemovedAtMillis, " +
          "questions, lastAtMillis, lastQuestion, lastAnswer, lastOutcome, lastRequestId, fileTokens) VALUES " +
          "('chatFintaV12Tastiera', 'dev.pampa.keyboard', 1, 5000, 1, 0, 'assist_text', 'Email finta al prof', 1, 'groq', 'modello-finto', " +
          "NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, " +
          "1, 6000, 'Come inizio?', 'Gentile professore (finto).', 'done', 'req-k1', NULL)",
      )
      db.execSQL(
        "INSERT INTO assist_chat_turns (chatId, seq, createdAtMillis, origin, question, answer, outcome, untrusted, fence, receiptsJson, requestId) " +
          "VALUES ('chatFintaV12Tastiera', 1, 5100, 'app', 'Come inizio?', 'Gentile professore (finto).', 'done', 0, NULL, NULL, 'req-k1')",
      )
      db.execSQL(
        "INSERT INTO assist_pending_deletes (path, createdAtMillis, attempts, lastErrorKind) " +
          "VALUES ('/data/finto/kept/pending-v12.bin', 7000, 1, 'IOException')",
      )
      db.execSQL(
        "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens, callerApp) " +
          "VALUES (41, 4000, 'gemini', 'modello-finto', 'CHAT', 80, 30, 0.0, NULL, 300, NULL, NULL, 0, NULL, NULL, 'dev.pampa.keyboard')",
      )
      db.execSQL(
        "INSERT INTO dictation_receipts (`key`, atMillis, accepted, finished, outcome, spent) " +
          "VALUES ('aaaabbbbccccddddaaaabbbbccccddddaaaabbbbccccddddaaaabbbbccccdddd', 9000, 1, 1, 'clean', 1)",
      )
    }

    helper.runMigrationsAndValidate(13, emptyList()).use { m ->
      m.execSQL("PRAGMA foreign_keys = ON")
      // Righe v12 intatte.
      m.prepare("SELECT title, activeLeafId FROM conversations WHERE id = 12").use { c ->
        assertTrue(c.step())
        assertEquals("Gita finta a Lucca", c.getText(0))
        assertEquals(122L, c.getLong(1))
      }
      assertEquals(2L, m.count("SELECT COUNT(*) FROM messages WHERE conversationId = 12"))
      m.prepare("SELECT id, role, text, parentId FROM messages WHERE conversationId = 12 ORDER BY id ASC").use { c ->
        assertTrue(c.step())
        assertEquals(121L, c.getLong(0))
        assertEquals("USER", c.getText(1))
        assertEquals("Quanto costa il treno finto?", c.getText(2))
        assertTrue(c.isNull(3))
        assertTrue(c.step())
        assertEquals(122L, c.getLong(0))
        assertEquals("ASSISTANT", c.getText(1))
        assertEquals("Circa otto euro inventati.", c.getText(2))
        assertEquals(121L, c.getLong(3))
      }
      m.prepare("SELECT app, question, answer FROM assist_history WHERE requestId = 'req-v12-1'").use { c ->
        assertTrue(c.step())
        assertEquals("dev.antigravity.classevivaexpressive", c.getText(0))
        assertEquals("Perche il voto finto pesa?", c.getText(1))
        assertEquals("Pesa il doppio, per finta.", c.getText(2))
      }
      m.prepare("SELECT owner, sourceKind, title, toolsEnabled, selectedModel, questions FROM assist_chats WHERE chatId = 'chatFintaV12Tastiera'").use { c ->
        assertTrue(c.step())
        assertEquals("dev.pampa.keyboard", c.getText(0))
        assertEquals("assist_text", c.getText(1))
        assertEquals("Email finta al prof", c.getText(2))
        assertEquals(1L, c.getLong(3))
        assertEquals("modello-finto", c.getText(4))
        assertEquals(1L, c.getLong(5))
      }
      m.prepare("SELECT question, answer, requestId FROM assist_chat_turns WHERE chatId = 'chatFintaV12Tastiera'").use { c ->
        assertTrue(c.step())
        assertEquals("Come inizio?", c.getText(0))
        assertEquals("Gentile professore (finto).", c.getText(1))
        assertEquals("req-k1", c.getText(2))
      }
      m.prepare("SELECT path, attempts FROM assist_pending_deletes").use { c ->
        assertTrue(c.step())
        assertEquals("/data/finto/kept/pending-v12.bin", c.getText(0))
        assertEquals(1L, c.getLong(1))
      }
      m.prepare("SELECT callerApp, promptTokens FROM usage_events WHERE id = 41").use { c ->
        assertTrue(c.step())
        assertEquals("dev.pampa.keyboard", c.getText(0))
        assertEquals(80L, c.getLong(1))
      }
      m.prepare("SELECT outcome, spent FROM dictation_receipts").use { c ->
        assertTrue(c.step())
        assertEquals("clean", c.getText(0))
        assertEquals(1L, c.getLong(1))
      }

      // La tabella nuova: vuota, indice unico su chatId, FK con cascata.
      val tables = m.names("SELECT name FROM sqlite_master WHERE type = 'table'")
      assertTrue(tables.toString(), "assist_imported_threads" in tables)
      assertEquals(0L, m.count("SELECT COUNT(*) FROM assist_imported_threads"))
      val indices = m.names("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'assist_imported_threads'")
      assertTrue(indices.toString(), "index_assist_imported_threads_chatId" in indices)
      m.prepare("PRAGMA index_list('assist_imported_threads')").use { c ->
        var uniqueChatId = false
        while (c.step()) {
          if (c.getText(1) == "index_assist_imported_threads_chatId") uniqueChatId = c.getLong(2) == 1L
        }
        assertTrue("indice su chatId unico", uniqueChatId)
      }
      val pk = m.prepare("PRAGMA table_info('assist_imported_threads')").use { c ->
        val out = sortedMapOf<Long, String>()
        while (c.step()) {
          val position = c.getLong(5)
          if (position > 0) out[position] = c.getText(1)
        }
        out.values.toList()
      }
      assertEquals(listOf("owner", "externalId"), pk)
      m.prepare("PRAGMA foreign_key_list('assist_imported_threads')").use { c ->
        assertTrue(c.step())
        assertEquals("assist_chats", c.getText(2))
        assertEquals("chatId", c.getText(3))
        assertEquals("chatId", c.getText(4))
        assertEquals("CASCADE", c.getText(6))
      }

      // La cascata, in SQL sulla tabella migrata: togliere la chat toglie il filo.
      m.execSQL(
        "INSERT INTO assist_chats (chatId, owner, ready, createdAtMillis, `text`, untrusted, sourceKind, toolsEnabled, questions) " +
          "VALUES ('chatImportFinta01', 'dev.antigravity.classevivaexpressive', 1, 100, 1, 0, 'assist_import', 0, 1)",
      )
      m.execSQL(
        "INSERT INTO assist_imported_threads (owner, externalId, chatId, title, createdAtMillis, updatedAtMillis, turnsJson) " +
          "VALUES ('dev.antigravity.classevivaexpressive', 'filo-finto-1', 'chatImportFinta01', '', 100, 200, '[]')",
      )
      assertEquals(1L, m.count("SELECT COUNT(*) FROM assist_imported_threads"))
      m.execSQL("DELETE FROM assist_chats WHERE chatId = 'chatImportFinta01'")
      assertEquals("ON DELETE CASCADE", 0L, m.count("SELECT COUNT(*) FROM assist_imported_threads"))
    }

    // Room v13 sul database migrato: @Upsert sulla stessa chiave, cascata dalla chat, chat v12 intatta.
    val roomDb = androidx.room.Room.databaseBuilder(context, PampaiDatabase::class.java, file.name)
      .allowMainThreadQueries()
      .build()
    try {
      kotlinx.coroutines.runBlocking {
        val chats = roomDb.assistChats()
        val dao = roomDb.assistImportedThreads()
        assertNotNull(chats.get("chatFintaV12Tastiera"))
        chats.upsert(AssistChatEntity("chatImportFinta02", "dev.antigravity.classevivaexpressive", ready = true, createdAtMillis = 100L, text = true, sourceKind = ASSIST_SOURCE_IMPORT))
        val first = AssistImportedThreadEntity("dev.antigravity.classevivaexpressive", "filo-finto-2", "chatImportFinta02", "Compiti finti", 100L, 200L, """[{"role":"user","text":"Ciao","timestampMillis":1}]""")
        dao.upsert(first)
        val updatedJson = """[{"role":"user","text":"Ciao","timestampMillis":1},{"role":"assistant","text":"Ciao!","timestampMillis":2}]"""
        dao.upsert(first.copy(updatedAtMillis = 300L, turnsJson = updatedJson))
        assertEquals("upsert aggiorna senza duplicare", 1, dao.metaByOwner("dev.antigravity.classevivaexpressive").size)
        val updated = dao.getMeta("dev.antigravity.classevivaexpressive", "filo-finto-2")!!
        assertEquals(300L, updated.updatedAtMillis)
        assertEquals(updatedJson.codePointCount(0, updatedJson.length), updated.turnsChars)
        assertEquals(updatedJson, dao.turnsSlice("dev.antigravity.classevivaexpressive", "filo-finto-2", 1, updated.turnsChars))
        assertEquals("chatImportFinta02", dao.metaByChatId("chatImportFinta02")?.chatId)
        assertFalse("toString senza dati (SEC-35)", updated.toString().contains("filo-finto-2") || updated.toString().contains("Compiti"))
        chats.delete("chatImportFinta02")
        assertNull("cascata via Room", dao.getMeta("dev.antigravity.classevivaexpressive", "filo-finto-2"))
        assertNotNull("chat v12 intatta", chats.get("chatFintaV12Tastiera"))
      }
    } finally {
      roomDb.close()
    }
  }

  @Test
  fun schemasV7ToV12KeptAndV13Exported() {
    assertTrue(PAMPAI_DB_VERSION >= 13)
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v13File = File(dir, "13.json")
    assertTrue("manca 13.json esportato", v13File.isFile)
    val v13 = v13File.readText()
    assertTrue(v13.contains("\"version\": 13"))
    assertTrue(v13.contains("\"tableName\": \"assist_imported_threads\""))
    assertTrue(v13.contains("index_assist_imported_threads_chatId"))
    assertTrue(v13.contains("\"onDelete\": \"CASCADE\""))

    val expected = mapOf(
      "7.json" to ("bc8b4520aa70d6dde0bd58e521cbff87" to "59ce21f4f5068d7db4a338308147fc041bc8420247dddac6edbf85efc41ae6e2"),
      "8.json" to ("9fb6bde5c02feab6d22dfd76e5856cd2" to "80a057a19b98eb1cfa99c1cd2c9d2eab2e2c1e55febea22f80dc482e71b8db55"),
      "9.json" to ("860aaa31d23591ce0b67d8e393f250e8" to "937c48fc2097b8afac320ff4417a93bffc3ca21e0ce329035f185e4a3b710d4f"),
      "10.json" to ("f7221b1225c2a7d1d180b8a91326d955" to "2c26faf402cdf407505f70294e09055b2022d88c8a9c7bb048dd80e583180969"),
      "11.json" to ("7d02b32b19f4ec27e445615b9946cfe1" to "a53995f74367e683198342bb36647e16bb12220b95e3bc2d4e3a3541f674c0b6"),
      "12.json" to ("b71d4bf74f8949c786b17a9bc338b039" to "682ee1926604bee71870efc91fa817467ddda3fc3ac6cb1fb35820e46042d3d1"),
    )
    expected.forEach { (name, pair) ->
      val (identityHash, sha256) = pair
      val content = File(dir, name).readText().replace("\r\n", "\n")
      assertTrue(name, content.contains("\"identityHash\": \"$identityHash\""))
      val digest = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
      assertEquals("blob SHA-256 immutato per $name", sha256, digest)
    }
    assertFalse("12.json non deve avere assist_imported_threads", File(dir, "12.json").readText().contains("assist_imported_threads"))
  }
}
