package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.serialization.json.Json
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
 * F12.pampai.6b2-bis (§ 6.5, § 9.5b) · Migrazione Room `14 -> 15` da `14.json` reale (`AutoMigration(from = 14, to = 15)`):
 * - un database v14 con righe inventate ma realistiche (una conversazione ad albero con una versione sorella, una
 *   temporanea, un allegato, uno scambio salvato, un riassunto del ramo, una scrittura nel registro, una riga che sembra una
 *   chiave) migrato: `forkedFromId` e `forkedFromTitle` ci sono, nullabili e NULL sulle righe di prima;
 * - tutte le tabelle e le righe di prima uguali (contate e confrontate riga per riga), `foreign_key_check` vuoto,
 *   `integrity_check = ok`, lo schema che Room apre combacia con `15.json` (`runMigrationsAndValidate`);
 * - il database migrato si usa con Room: una chat coi due campi si scrive e si rilegge, e cancellando la chat di partenza
 *   dal repository il legame va a NULL (il titolo resta);
 * - `7.json..14.json` restano identici (identityHash + SHA-256) e `15.json` e' esportato.
 *
 * Tutte le righe sono inventate e riconoscibili come tali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration14To15Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-14-15.db").apply {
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

  /** Le righe di [table], colonne [columns] (tutte di serie), in ordine di rowid, come testo. */
  private fun SQLiteConnection.rows(table: String, columns: String = "*"): List<String> = prepare("SELECT $columns FROM `$table` ORDER BY rowid").use { c ->
    val out = mutableListOf<String>()
    while (c.step()) out += (0 until c.getColumnCount()).joinToString("|") { if (c.isNull(it)) "NULL" else c.getText(it) }
    out
  }

  /** Le tabelle dei dati (non quelle di SQLite e di Room) col numero delle loro righe. */
  private fun SQLiteConnection.tableCounts(): Map<String, Long> =
    names("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT IN ('room_master_table', 'android_metadata', 'sqlite_sequence') ORDER BY name")
      .associateWith { count("SELECT COUNT(*) FROM `$it`") }

  /** Le colonne di `conversations` prima della v15. */
  private val v14Columns = "id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId, loadedToolsJson"

  /** Le tabelle con righe inventate: si confrontano riga per riga. */
  private val filled = listOf("messages", "attachments", "runs", "tool_operations", "exchange_records", "branch_summaries", "usage_events", "memories")

  private fun seedV14(db: SQLiteConnection) {
    db.execSQL("PRAGMA foreign_keys = ON")
    // Una chat ad albero: due domande, la seconda risposta con una versione sorella; e una temporanea.
    db.execSQL(
      "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId, loadedToolsJson) " +
        "VALUES (14, 'Viaggio finto a Lisbona', 1000, 5000, 'groq', 'app', 1, '[\"aria\"]', 1, 'meteo', 0, 144, '[\"meteo_oggi\"]')",
    )
    db.execSQL(
      "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId, loadedToolsJson) " +
        "VALUES (15, 'Temporanea finta', 6000, 6000, NULL, 'app', 0, NULL, 0, NULL, 1, NULL, NULL)",
    )
    val messages = listOf(
      "(141, 14, 'USER', 'Che tempo fara'' a Lisbona inventata?', NULL, 'DONE', NULL, 1000, 'TEXT', NULL, 1000, NULL)",
      "(142, 14, 'ASSISTANT', 'Sole finto e 22 gradi.', '[{\"id\":\"apri\",\"value\":\"Meteo\"}]', 'DONE', NULL, 1100, 'TEXT', 141, 1100, NULL)",
      "(143, 14, 'USER', 'Metti una sveglia finta alle 7, token: prova-finta-0123456789abcdef', NULL, 'DONE', NULL, 2000, 'VOICE', 142, 2000, NULL)",
      "(144, 14, 'ASSISTANT', 'Fatto: sveglia finta alle 7.', NULL, 'DONE', NULL, 2100, 'TEXT', 143, 4000, '[{\"id\":\"n1\"}]')",
      "(145, 14, 'ASSISTANT', '', NULL, 'FAILED', 'NETWORK', 2050, 'TEXT', 143, 2050, NULL)",
      "(151, 15, 'USER', 'Domanda temporanea finta', NULL, 'DONE', NULL, 6000, 'TEXT', NULL, 6000, NULL)",
    )
    messages.forEach { values ->
      db.execSQL("INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) VALUES $values")
    }
    db.execSQL("INSERT INTO attachments (id, messageId, kind, mime, name, path, bytes) VALUES (9, 141, 'IMAGE', 'image/jpeg', 'mappa-finta.jpg', '/data/finto/mappa.jpg', 2048)")
    db.execSQL(
      "INSERT INTO runs (id, conversationId, messageId, startedAtMillis, finishedAtMillis, steps, provider, routerModel, chatModel, deepModel, tierReached, groupsJson, promptTokens, completionTokens, costUsd, waitedSeconds, toolTracesJson, outcome, error, contextTokens, contextWindow) " +
        "VALUES (7, 14, 144, 2000, 2100, 2, 'groq', NULL, 'modello-finto', NULL, 'CHAT', '{\"groups\":[\"sveglie\"]}', 120, 30, 0.0001, 0, NULL, 'ok', NULL, 150, 8000)",
    )
    db.execSQL(
      "INSERT INTO tool_operations (operationId, conversationId, lineageId, messageId, attemptId, equivalence, toolName, argumentsJson, isWrite, state, createdAtMillis, updatedAtMillis, outputText, resultJson) " +
        "VALUES ('op-finta-1', 14, '143', 144, 'tentativo-finto', 'impronta-finta', 'sveglia_imposta', '{\"ora\":\"07:00\"}', 1, 'COMPLETED', 2050, 2060, 'Sveglia finta impostata', '{\"outcome\":\"COMPLETED\"}')",
    )
    db.execSQL("INSERT INTO exchange_records (messageId, conversationId, messagesJson, fence) VALUES (142, 14, '{\"v\":1,\"m\":[{\"r\":\"user\",\"parts\":[{\"kind\":\"attachmentRef\",\"attachmentId\":9}]}]}', NULL)")
    db.execSQL("INSERT INTO branch_summaries (coveredMessageId, conversationId, text, exchanges, lastAtMillis, lastQuestion, byModel) VALUES (142, 14, 'Riassunto finto del viaggio', 1, 1100, 'Che tempo fara'' a Lisbona inventata?', 1)")
    db.execSQL(
      "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens, callerApp) " +
        "VALUES (3, 2000, 'groq', 'modello-finto', 'CHAT', 120, 30, 0.0001, NULL, 900, 14, NULL, 0, NULL, NULL, NULL)",
    )
    db.execSQL("INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned, forgotten) VALUES (5, 'Ricordo finto: preferisce il mare', 3000, 14, 0, 0)")
  }

  @Test
  fun migratesV14ToV15KeepingRows() {
    val countsBefore: Map<String, Long>
    val rowsBefore: Map<String, List<String>>
    val conversationsBefore: List<String>
    helper.createDatabase(14).use { db ->
      seedV14(db)
      countsBefore = db.tableCounts()
      rowsBefore = filled.associateWith { db.rows(it) }
      conversationsBefore = db.rows("conversations", v14Columns)
    }

    helper.runMigrationsAndValidate(15, emptyList()).use { m ->
      m.execSQL("PRAGMA foreign_keys = ON")
      assertEquals(15L, m.count("PRAGMA user_version"))
      // Le due colonne nuove: nullabili, NULL sulle righe di prima.
      m.prepare("PRAGMA table_info('conversations')").use { c ->
        val columns = mutableMapOf<String, Pair<String, Boolean>>()
        while (c.step()) columns[c.getText(1)] = c.getText(2) to (c.getLong(3) == 1L)
        assertEquals("INTEGER" to false, columns["forkedFromId"])
        assertEquals("TEXT" to false, columns["forkedFromTitle"])
      }
      assertEquals(2L, m.count("SELECT COUNT(*) FROM conversations WHERE forkedFromId IS NULL AND forkedFromTitle IS NULL"))
      // Tutte le tabelle e le righe di prima uguali.
      assertEquals(countsBefore, m.tableCounts())
      filled.forEach { table -> assertEquals(table, rowsBefore.getValue(table), m.rows(table)) }
      assertEquals(conversationsBefore, m.rows("conversations", v14Columns))
      assertEquals(0, m.names("PRAGMA foreign_key_check").size)
      assertEquals(listOf("ok"), m.names("PRAGMA integrity_check"))
      // Nessun indice nuovo su conversations (§ 6.5: niente indice ne' chiave esterna).
      assertEquals(listOf("index_conversations_updatedAtMillis"), m.names("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'conversations' AND name NOT LIKE 'sqlite_%'"))
      assertTrue(m.names("PRAGMA foreign_key_list('conversations')").isEmpty())
    }

    // Room v15 sul database migrato: un ramo coi due campi si scrive e si rilegge; cancellando la chat di partenza dal
    // repository il legame va a NULL e il titolo resta.
    val roomDb = androidx.room.Room.databaseBuilder(context, PampaiDatabase::class.java, file.name)
      .allowMainThreadQueries()
      .build()
    try {
      kotlinx.coroutines.runBlocking {
        val repo = ConversationsRepository(context, roomDb.conversations(), roomDb.messages(), roomDb.attachments(), roomDb.runs(), Json { ignoreUnknownKeys = true; encodeDefaults = true }, roomDb)
        val old = repo.conversation(14)!!
        assertNull(old.forkedFromId)
        assertFalse(old.isBranch)
        val branch = roomDb.conversations().insert(ConversationEntity(title = "Viaggio finto a Lisbona", createdAtMillis = 7000, updatedAtMillis = 7000, autoTitled = true, forkedFromId = 14, forkedFromTitle = "Viaggio finto a Lisbona"))
        val read = repo.conversation(branch)!!
        assertEquals(14L, read.forkedFromId)
        assertEquals("Viaggio finto a Lisbona", read.forkedFromTitle)
        assertTrue(read.isBranch)
        repo.delete(14)
        val after = repo.conversation(branch)!!
        assertNull("il legame va a NULL", after.forkedFromId)
        assertEquals("il nome resta", "Viaggio finto a Lisbona", after.forkedFromTitle)
        assertTrue("resta un ramo", after.isBranch)
      }
    } finally {
      roomDb.close()
    }
  }

  @Test
  fun schemasV7ToV14KeptAndV15Exported() {
    // F12.pampai.5a: la v16 viene dopo; questa prova resta sul passo 14 -> 15.
    assertTrue(PAMPAI_DB_VERSION >= 15)
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v15 = File(dir, "15.json").also { assertTrue("manca 15.json esportato", it.isFile) }.readText()
    assertTrue(v15.contains("\"version\": 15"))
    assertTrue(v15.contains("`forkedFromId` INTEGER DEFAULT NULL"))
    assertTrue(v15.contains("`forkedFromTitle` TEXT DEFAULT NULL"))
    val expected = mapOf(
      "7.json" to ("bc8b4520aa70d6dde0bd58e521cbff87" to "59ce21f4f5068d7db4a338308147fc041bc8420247dddac6edbf85efc41ae6e2"),
      "8.json" to ("9fb6bde5c02feab6d22dfd76e5856cd2" to "80a057a19b98eb1cfa99c1cd2c9d2eab2e2c1e55febea22f80dc482e71b8db55"),
      "9.json" to ("860aaa31d23591ce0b67d8e393f250e8" to "937c48fc2097b8afac320ff4417a93bffc3ca21e0ce329035f185e4a3b710d4f"),
      "10.json" to ("f7221b1225c2a7d1d180b8a91326d955" to "2c26faf402cdf407505f70294e09055b2022d88c8a9c7bb048dd80e583180969"),
      "11.json" to ("7d02b32b19f4ec27e445615b9946cfe1" to "a53995f74367e683198342bb36647e16bb12220b95e3bc2d4e3a3541f674c0b6"),
      "12.json" to ("b71d4bf74f8949c786b17a9bc338b039" to "682ee1926604bee71870efc91fa817467ddda3fc3ac6cb1fb35820e46042d3d1"),
      "13.json" to ("9ff64085fbbcc282ac6d482bdb0de850" to "c0cb641388bd81d72f4e81fd8443e3142c590489b2a94285c7224e0d0a79db8b"),
      // F12.pampai.6b2-bis: 14.json fra gli immutabili, coi valori del file di `main` (identityHash e SHA-256 a fine riga LF).
      "14.json" to ("33b6f441acfc69e010ff2ea26139177a" to "f166dc2a7fcd66c7d960511a59ac8dba6f4401167a93a31f80b2f190b3a1b450"),
    )
    expected.forEach { (name, pair) ->
      val (identityHash, sha256) = pair
      val content = File(dir, name).readText().replace("\r\n", "\n")
      assertTrue(name, content.contains("\"identityHash\": \"$identityHash\""))
      val digest = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
      assertEquals("blob SHA-256 immutato per $name", sha256, digest)
    }
    assertFalse("14.json non deve avere forkedFromId", File(dir, "14.json").readText().contains("forkedFrom"))
  }
}
