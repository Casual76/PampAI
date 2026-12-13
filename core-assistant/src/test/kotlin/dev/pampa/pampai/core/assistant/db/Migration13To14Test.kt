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
 * F12.pampai.2a · Migrazione Room `13 -> 14` da `13.json` reale (`AutoMigration(from = 13, to = 14)`):
 * - le righe v13 (`conversations`, `messages`, `attachments`, `runs`, `assist_imported_threads`) sopravvivono intatte;
 * - nascono `exchange_records` (PK `messageId`, FK `ON DELETE CASCADE` su `messages`) e `branch_summaries`
 *   (PK `coveredMessageId`, FK `ON DELETE CASCADE` su `messages` e `conversations`), vuote;
 * - `conversations.loadedToolsJson` nasce NULL sulle righe vecchie;
 * - `PRAGMA foreign_key_check` e `PRAGMA integrity_check` puliti, e la cascata funziona sul file migrato;
 * - `7.json..13.json` restano identici (identityHash + SHA-256) e `14.json` e' esportato.
 *
 * Tutte le righe sono inventate e riconoscibili come tali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration13To14Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-13-14.db").apply {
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

  private fun SQLiteConnection.fks(table: String): List<List<String>> = prepare("PRAGMA foreign_key_list('$table')").use { c ->
    val out = mutableListOf<List<String>>()
    while (c.step()) out += listOf(c.getText(2), c.getText(3), c.getText(4), c.getText(6))
    out
  }

  @Test
  fun migratesV13ToV14KeepingRows() {
    helper.createDatabase(13).use { db ->
      db.execSQL("PRAGMA foreign_keys = ON")
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (13, 'Ripasso finto di storia', 1000, 2000, 'gemini', 'app', 1, '[\"aria\"]', 1, NULL, 0, 132)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (131, 13, 'USER', 'Quando fini la guerra finta?', NULL, 'DONE', NULL, 1000, 'TEXT', NULL, 0, NULL)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (132, 13, 'ASSISTANT', 'Nel 1918 inventato.', NULL, 'DONE', NULL, 1100, 'TEXT', 131, 1100, NULL)",
      )
      db.execSQL(
        "INSERT INTO attachments (id, messageId, kind, mime, name, path, bytes) " +
          "VALUES (7, 131, 'DOCUMENT', 'application/pdf', 'appunti-finti.pdf', '/data/finto/appunti.pdf', 1234)",
      )
      db.execSQL(
        "INSERT INTO runs (id, conversationId, messageId, startedAtMillis, finishedAtMillis, steps, provider, routerModel, chatModel, deepModel, tierReached, groupsJson, promptTokens, completionTokens, costUsd, waitedSeconds, toolTracesJson, outcome, error, contextTokens, contextWindow) " +
          "VALUES (5, 13, 132, 1000, 1100, 1, 'gemini', NULL, 'modello-finto', NULL, 'CHAT', NULL, 10, 5, 0.0, 0, NULL, 'ok', NULL, 15, 1000)",
      )
      db.execSQL(
        "INSERT INTO assist_chats (chatId, owner, ready, createdAtMillis, `text`, untrusted, sourceKind, toolsEnabled, questions) " +
          "VALUES ('chatFintaV13', 'dev.antigravity.classevivaexpressive', 1, 100, 1, 0, 'assist_import', 0, 1)",
      )
      db.execSQL(
        "INSERT INTO assist_imported_threads (owner, externalId, chatId, title, createdAtMillis, updatedAtMillis, turnsJson) " +
          "VALUES ('dev.antigravity.classevivaexpressive', 'filo-finto-13', 'chatFintaV13', 'Filo finto', 100, 200, '[]')",
      )
    }

    helper.runMigrationsAndValidate(14, emptyList()).use { m ->
      m.execSQL("PRAGMA foreign_keys = ON")
      // Righe v13 intatte; la colonna nuova e' NULL.
      m.prepare("SELECT title, activeLeafId, loadedGroupsJson, loadedToolsJson FROM conversations WHERE id = 13").use { c ->
        assertTrue(c.step())
        assertEquals("Ripasso finto di storia", c.getText(0))
        assertEquals(132L, c.getLong(1))
        assertEquals("[\"aria\"]", c.getText(2))
        assertTrue(c.isNull(3))
      }
      assertEquals(2L, m.count("SELECT COUNT(*) FROM messages WHERE conversationId = 13"))
      assertEquals(1L, m.count("SELECT COUNT(*) FROM attachments WHERE messageId = 131"))
      assertEquals(1L, m.count("SELECT COUNT(*) FROM runs WHERE messageId = 132"))
      assertEquals(1L, m.count("SELECT COUNT(*) FROM assist_imported_threads"))

      // Le tabelle nuove: vuote, con le loro chiavi.
      val tables = m.names("SELECT name FROM sqlite_master WHERE type = 'table'")
      assertTrue(tables.toString(), "exchange_records" in tables && "branch_summaries" in tables)
      assertEquals(0L, m.count("SELECT COUNT(*) FROM exchange_records"))
      assertEquals(0L, m.count("SELECT COUNT(*) FROM branch_summaries"))
      assertEquals(listOf(listOf("messages", "messageId", "id", "CASCADE")), m.fks("exchange_records"))
      val summaryFks = m.fks("branch_summaries").map { it.joinToString("|") }.toSet()
      assertEquals(setOf("messages|coveredMessageId|id|CASCADE", "conversations|conversationId|id|CASCADE"), summaryFks)
      assertTrue("index_exchange_records_conversationId" in m.names("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'exchange_records'"))
      assertTrue("index_branch_summaries_conversationId" in m.names("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'branch_summaries'"))

      // Righe nuove sul file migrato, e i controlli di SQLite.
      m.execSQL("INSERT INTO exchange_records (messageId, conversationId, messagesJson, fence) VALUES (132, 13, '{\"v\":1,\"m\":[]}', NULL)")
      m.execSQL("INSERT INTO branch_summaries (coveredMessageId, conversationId, text, exchanges, lastAtMillis, lastQuestion, byModel) VALUES (132, 13, 'Riassunto finto', 1, 1100, 'Quando fini la guerra finta?', 1)")
      assertEquals(0L, m.names("PRAGMA foreign_key_check").size.toLong())
      assertEquals(listOf("ok"), m.names("PRAGMA integrity_check"))

      // La cascata: togliere la risposta toglie lo scambio salvato e il riassunto del suo ramo.
      m.execSQL("DELETE FROM messages WHERE id = 132")
      assertEquals("ON DELETE CASCADE su exchange_records", 0L, m.count("SELECT COUNT(*) FROM exchange_records"))
      assertEquals("ON DELETE CASCADE su branch_summaries", 0L, m.count("SELECT COUNT(*) FROM branch_summaries"))
      assertEquals(1L, m.count("SELECT COUNT(*) FROM messages WHERE id = 131"))
    }

    // Room v14 sul database migrato: i DAO nuovi, la colonna nuova, la cascata dalla conversazione.
    val roomDb = androidx.room.Room.databaseBuilder(context, PampaiDatabase::class.java, file.name)
      .allowMainThreadQueries()
      .build()
    try {
      kotlinx.coroutines.runBlocking {
        val answer = roomDb.messages().insert(MessageEntity(conversationId = 13, role = "ASSISTANT", text = "Risposta finta nuova", status = "DONE", createdAtMillis = 3000, parentId = 131))
        roomDb.exchangeRecords().upsert(ExchangeRecordEntity(answer, 13, null, "sigillo-finto"))
        roomDb.exchangeRecords().upsert(ExchangeRecordEntity(answer, 13, "{\"v\":1,\"m\":[]}", "sigillo-finto"))
        assertEquals("upsert senza duplicare", 1, roomDb.exchangeRecords().listByMessages(listOf(answer)).size)
        assertEquals("sigillo-finto", roomDb.exchangeRecords().get(answer)?.fence)
        roomDb.branchSummaries().upsert(BranchSummaryEntity(answer, 13, "Riassunto finto", 1, 3000, "Quando fini la guerra finta?", false))
        roomDb.conversations().setLoadedTools(13, "[\"meteo_oggi\"]")
        assertEquals("[\"meteo_oggi\"]", roomDb.conversations().get(13)?.loadedToolsJson)
        assertNotNull(roomDb.conversations().get(13))
        roomDb.conversations().delete(13)
        assertNull("cascata dalla conversazione", roomDb.branchSummaries().listByConversation(13).firstOrNull())
      }
    } finally {
      roomDb.close()
    }
  }

  @Test
  fun schemasV7ToV13KeptAndV14Exported() {
    // F12.pampai.6b2-bis: la v15 e' venuta dopo (Migration14To15Test), come per le prove 9 -> 10 ... 12 -> 13.
    assertTrue(PAMPAI_DB_VERSION >= 14)
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v14 = File(dir, "14.json").also { assertTrue("manca 14.json esportato", it.isFile) }.readText()
    assertTrue(v14.contains("\"version\": 14"))
    assertTrue(v14.contains("\"tableName\": \"exchange_records\""))
    assertTrue(v14.contains("\"tableName\": \"branch_summaries\""))
    assertTrue(v14.contains("`loadedToolsJson` TEXT DEFAULT NULL"))
    val expected = mapOf(
      "7.json" to ("bc8b4520aa70d6dde0bd58e521cbff87" to "59ce21f4f5068d7db4a338308147fc041bc8420247dddac6edbf85efc41ae6e2"),
      "8.json" to ("9fb6bde5c02feab6d22dfd76e5856cd2" to "80a057a19b98eb1cfa99c1cd2c9d2eab2e2c1e55febea22f80dc482e71b8db55"),
      "9.json" to ("860aaa31d23591ce0b67d8e393f250e8" to "937c48fc2097b8afac320ff4417a93bffc3ca21e0ce329035f185e4a3b710d4f"),
      "10.json" to ("f7221b1225c2a7d1d180b8a91326d955" to "2c26faf402cdf407505f70294e09055b2022d88c8a9c7bb048dd80e583180969"),
      "11.json" to ("7d02b32b19f4ec27e445615b9946cfe1" to "a53995f74367e683198342bb36647e16bb12220b95e3bc2d4e3a3541f674c0b6"),
      "12.json" to ("b71d4bf74f8949c786b17a9bc338b039" to "682ee1926604bee71870efc91fa817467ddda3fc3ac6cb1fb35820e46042d3d1"),
      "13.json" to ("9ff64085fbbcc282ac6d482bdb0de850" to "c0cb641388bd81d72f4e81fd8443e3142c590489b2a94285c7224e0d0a79db8b"),
    )
    expected.forEach { (name, pair) ->
      val (identityHash, sha256) = pair
      val content = File(dir, name).readText().replace("\r\n", "\n")
      assertTrue(name, content.contains("\"identityHash\": \"$identityHash\""))
      val digest = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
      assertEquals("blob SHA-256 immutato per $name", sha256, digest)
    }
    assertFalse("13.json non deve avere exchange_records", File(dir, "13.json").readText().contains("exchange_records"))
  }
}
