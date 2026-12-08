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
 * F12.pampai.4b · Migrazione Room `10 -> 11` da `10.json` reale (solo aggiunte, `AutoMigration(from = 10, to = 11)`):
 * - le righe v10 (conversazione ad albero con allegato, ricordo, voce «Dalle app» non fidata, consumo con `callerApp`)
 *   restano intatte;
 * - nascono `assist_chats` (indice su `owner`), `assist_chat_turns` (FK su `assist_chats(chatId)` con `ON DELETE
 *   CASCADE`, indice su `chatId`) e `assist_pending_deletes`;
 * - `7.json`, `8.json`, `9.json`, `10.json` restano quelli di prima e `11.json` e' esportato.
 *
 * Tutte le righe sono inventate e riconoscibili come tali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration10To11Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-10-11.db").apply {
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
  fun migratesV10ToV11KeepingRows() {
    helper.createDatabase(10).use { db ->
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (7, 'Gita inventata a Lucca', 1000, 2000, 'groq', 'app', 1, NULL, 1, NULL, 0, 72)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (71, 7, 'USER', 'Che treno prendo per Lucca?', NULL, 'DONE', NULL, 1000, 'TEXT', NULL, 0, NULL)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (72, 7, 'ASSISTANT', 'Il regionale delle 9:12, inventato.', NULL, 'DONE', NULL, 1100, 'TEXT', 71, 1100, NULL)",
      )
      db.execSQL(
        "INSERT INTO attachments (id, messageId, kind, mime, name, path, bytes) " +
          "VALUES (5, 71, 'DOCUMENT', 'application/pdf', 'orario-finto.pdf', '/data/finto/orario.pdf', 2048)",
      )
      db.execSQL(
        "INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned, forgotten) " +
          "VALUES (3, 'Preferisce il treno (ricordo inventato)', 1200, 7, 0, 0)",
      )
      // Una riga che sembra una chiave: resta com'e', nessuno la legge o la sposta.
      db.execSQL(
        "INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned, forgotten) " +
          "VALUES (4, 'chiave-di-prova-groq-non-vera', 1300, NULL, 0, 1)",
      )
      db.execSQL(
        "INSERT INTO assist_history (requestId, app, appName, atMillis, kind, style, question, inputChars, pageTitle, answer, receiptsJson, outcome, pageAddress, origin, untrusted) " +
          "VALUES ('req-v10-1', 'dev.pampa.mail', 'Pampa Mail', 3000, 'summarize', NULL, 'Riassumi la mail finta', 22, NULL, 'Una mail inventata.', NULL, 'done', NULL, 'foreground', 1)",
      )
      db.execSQL(
        "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens, callerApp) " +
          "VALUES (21, 4000, 'gemini', 'modello-finto', 'CHAT', 90, 30, 0.0, NULL, 350, NULL, NULL, 0, NULL, NULL, 'dev.pampa.archive')",
      )
    }

    helper.runMigrationsAndValidate(11, emptyList()).use { m ->
      // I dati v10 intatti.
      m.prepare("SELECT title, pinned, activeLeafId FROM conversations WHERE id = 7").use { c ->
        assertTrue(c.step())
        assertEquals("Gita inventata a Lucca", c.getText(0))
        assertEquals(1L, c.getLong(1))
        assertEquals(72L, c.getLong(2))
      }
      m.prepare("SELECT parentId, text FROM messages WHERE id = 72").use { c ->
        assertTrue(c.step())
        assertEquals(71L, c.getLong(0))
        assertEquals("Il regionale delle 9:12, inventato.", c.getText(1))
      }
      assertEquals(1L, m.count("SELECT COUNT(*) FROM attachments WHERE messageId = 71"))
      assertEquals(2L, m.count("SELECT COUNT(*) FROM memories"))
      m.prepare("SELECT untrusted, kind FROM assist_history WHERE requestId = 'req-v10-1'").use { c ->
        assertTrue(c.step())
        assertEquals(1L, c.getLong(0))
        assertEquals("summarize", c.getText(1))
      }
      m.prepare("SELECT callerApp FROM usage_events WHERE id = 21").use { c ->
        assertTrue(c.step())
        assertEquals("dev.pampa.archive", c.getText(0))
      }

      // Le tabelle nuove, vuote, coi loro indici.
      val tables = m.names("SELECT name FROM sqlite_master WHERE type = 'table'")
      assertTrue(tables.toString(), "assist_chats" in tables)
      assertTrue(tables.toString(), "assist_chat_turns" in tables)
      assertTrue(tables.toString(), "assist_pending_deletes" in tables)
      assertEquals(0L, m.count("SELECT COUNT(*) FROM assist_chats"))
      val indices = m.names("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name LIKE 'assist_%'")
      assertTrue(indices.toString(), "index_assist_chats_owner" in indices)
      assertTrue(indices.toString(), "index_assist_chat_turns_chatId" in indices)
      val fks = m.names("SELECT \"table\" || ':' || on_delete FROM pragma_foreign_key_list('assist_chat_turns')")
      assertEquals(listOf("assist_chats:CASCADE"), fks)

      // Operative: una chat dei file con due turni, una cancellazione in attesa; la cascata toglie i turni.
      m.execSQL("PRAGMA foreign_keys = ON")
      m.execSQL(
        "INSERT INTO assist_chats (chatId, owner, ready, createdAtMillis, `text`, untrusted, sourceKind, title, toolsEnabled, selectedProvider, selectedModel, " +
          "filePath, fileName, fileType, fileForm, fileMime, fileBytes, fileSha256, filePageFrom, filePageTo, filePageOf, fileChars, fileUntilMillis, fileRemovedAtMillis, " +
          "questions, lastAtMillis, lastQuestion, lastAnswer, lastOutcome, lastRequestId, fileTokens) VALUES " +
          "('chatFintaArchive0001', 'dev.pampa.archive', 1, 5000, 0, 1, 'assist_file', NULL, 0, NULL, NULL, " +
          "'/data/finto/kept/abc.bin', 'bilancio-finto.pdf', 'application/pdf', 'original', 'application/pdf', 4096, 'aa', 3, 6, 12, NULL, 9000, NULL, " +
          "2, 6000, 'Totale?', 'Inventato.', 'done', 'req-finta', 1200)",
      )
      m.execSQL(
        "INSERT INTO assist_chat_turns (chatId, seq, createdAtMillis, origin, question, answer, outcome, untrusted, fence, receiptsJson, requestId) " +
          "VALUES ('chatFintaArchive0001', 1, 5100, 'app', 'Totale?', 'Inventato.', 'done', 1, 'a1b2c3d4e5f6', NULL, 'req-1')",
      )
      m.execSQL(
        "INSERT INTO assist_chat_turns (chatId, seq, createdAtMillis, origin, question, answer, outcome, untrusted, fence, receiptsJson, requestId) " +
          "VALUES ('chatFintaArchive0001', 2, 5200, 'pampai', 'E le spese?', 'Inventate anche loro.', 'done', 1, 'f6e5d4c3b2a1', NULL, NULL)",
      )
      m.execSQL("INSERT INTO assist_pending_deletes (path, createdAtMillis, attempts, lastErrorKind) VALUES ('/data/finto/kept/vecchia.bin', 7000, 1, 'IOException')")
      assertEquals(2L, m.count("SELECT COUNT(*) FROM assist_chat_turns WHERE chatId = 'chatFintaArchive0001'"))
      m.prepare("SELECT fence FROM assist_chat_turns WHERE seq = 1").use { c ->
        assertTrue(c.step())
        assertEquals("a1b2c3d4e5f6", c.getText(0))
      }
      m.execSQL("DELETE FROM assist_chats WHERE chatId = 'chatFintaArchive0001'")
      assertEquals("la cascata toglie i turni", 0L, m.count("SELECT COUNT(*) FROM assist_chat_turns"))
      assertEquals(1L, m.count("SELECT COUNT(*) FROM assist_pending_deletes"))
      // Le chat normali di PampAI non si toccano.
      assertEquals(1L, m.count("SELECT COUNT(*) FROM conversations"))
      assertEquals(2L, m.count("SELECT COUNT(*) FROM messages"))
    }
  }

  @Test
  fun schemasV7ToV10KeptAndV11Exported() {
    // F12.pampai.4c: la versione sale (12); la 11 resta quella scritta qui.
    assertTrue(PAMPAI_DB_VERSION >= 11)
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v11File = File(dir, "11.json")
    assertTrue("manca 11.json esportato", v11File.isFile)
    val v11 = v11File.readText()
    assertTrue(v11.contains("\"version\": 11"))
    assertTrue(v11.contains("\"tableName\": \"assist_chats\""))
    assertTrue(v11.contains("\"tableName\": \"assist_chat_turns\""))
    assertTrue(v11.contains("\"tableName\": \"assist_pending_deletes\""))
    assertTrue(v11.contains("index_assist_chats_owner"))
    assertTrue(v11.contains("\"onDelete\": \"CASCADE\""))

    val hashes = mapOf(
      "7.json" to "bc8b4520aa70d6dde0bd58e521cbff87",
      "8.json" to "9fb6bde5c02feab6d22dfd76e5856cd2",
      "9.json" to "860aaa31d23591ce0b67d8e393f250e8",
      "10.json" to "f7221b1225c2a7d1d180b8a91326d955",
    )
    hashes.forEach { (name, hash) ->
      assertTrue(name, File(dir, name).readText().contains("\"identityHash\": \"$hash\""))
    }
    assertFalse("10.json non deve avere le tabelle nuove", File(dir, "10.json").readText().contains("assist_chats"))
  }
}
