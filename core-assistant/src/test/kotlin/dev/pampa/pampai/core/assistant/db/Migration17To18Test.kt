package dev.pampa.pampai.core.assistant.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import dev.pampa.pampai.core.assistant.di.DatabaseFiles
import dev.pampa.pampai.core.assistant.di.DatabaseModule
import dev.pampa.pampai.core.assistant.di.RealDatabaseFiles
import dev.pampa.pampai.core.assistant.di.openDatabase
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.27a · La migrazione `17 -> 18`: le ricevute e le regole della modifica delle foto, e l'origine del costo
 * nei consumi. Solo aggiunte. Tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration17To18Test {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File = context.getDatabasePath(PAMPAI_DB_NAME).apply {
    parentFile?.mkdirs()
    parentFile?.listFiles()?.forEach { it.deleteRecursively() }
  }
  private val dir: File get() = file.parentFile!!
  private val backup = File(dir, "$PAMPAI_DB_NAME.v17-backup")

  @get:Rule
  val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), file, AndroidSQLiteDriver(), PampaiDatabase::class)

  private val schemas = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
  private fun entities(version: Int): Map<String, JsonObject> =
    Json.parseToJsonElement(File(schemas, "$version.json").readText()).jsonObject.getValue("database").jsonObject
      .getValue("entities").jsonArray.associate { it.jsonObject.getValue("tableName").jsonPrimitive.content to it.jsonObject }

  private fun columns(entity: JsonObject): List<String> =
    entity.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content }

  /** Ogni riga di ogni tabella della v17, con le sole colonne della v17. */
  private fun snapshot(db: SQLiteDatabase): Map<String, List<String>> = entities(17).mapValues { (table, entity) ->
    db.rawQuery("SELECT ${columns(entity).joinToString { "`$it`" }} FROM `$table` ORDER BY rowid", null).use { c ->
      buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "null" }) }
    }
  }

  private fun rows(db: SQLiteDatabase, sql: String): List<String> = db.rawQuery(sql, null).use { c ->
    buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "null" }) }
  }

  private fun <T> read(path: File, block: (SQLiteDatabase) -> T): T =
    SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY).use(block)

  private fun seed17(db: SQLiteDatabase) {
    fun sql(text: String) = db.execSQL(text)
    sql("""INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, source, pinned, autoTitled, `temporary`, activeLeafId, forkedFromId, forkedFromTitle)
      VALUES (1, 'Gita finta', 1000, 5000, 'app', 1, 0, 0, 4, NULL, NULL), (2, 'Gita finta (copia)', 1500, 5500, 'app', 0, 0, 0, NULL, 1, 'Gita finta')""")
    sql("""INSERT INTO messages (id, conversationId, role, text, status, createdAtMillis, mode, parentId, selectedAtMillis)
      VALUES (1, 1, 'USER', 'Che tempo fa al lago finto?', 'DONE', 1000, 'TEXT', NULL, 1000),
      (2, 1, 'ASSISTANT', 'Sole (primo ramo)', 'DONE', 1100, 'TEXT', 1, 1100),
      (3, 1, 'ASSISTANT', 'chiave-di-prova-groq', 'DONE', 1200, 'TEXT', 1, 1200),
      (4, 1, 'USER', 'Allora vado', 'DONE', 1300, 'TEXT', 3, 1300)""")
    sql("INSERT INTO attachments VALUES (1, 1, 'IMAGE', 'image/jpeg', 'lago-finto.jpg', 'finto/lago-finto.jpg', 2048)")
    sql("INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned, forgotten) VALUES (6, 'Il cane finto si chiama Pepe', 3000, 1, 1, 0), (7, 'Ricordo finto dimenticato', 3100, NULL, 0, 1)")
    sql("INSERT INTO ai_key_states (provider, keyPrint, keyRevision, billing, updatedAtMillis) VALUES ('gemini', 'impronta-di-prova', 3, 'billing', 2000)")
    sql("INSERT INTO assist_model_approvals (packageName, service, model, approvedAtMillis, consentRevision) VALUES ('app.note.finta', 'openrouter', 'modello-voce-finto', 2100, 2)")
    sql("""INSERT INTO assist_transcribe_jobs (packageName, jobId, createdAt, state, folderKey, expiresAt, updatedAtMillis, body, folderLabel, durationMillis)
      VALUES ('app.note.finta', 'lavoro-finto', 900, 'paused', 'c1', 5000, 1000, '{}', 'Cartella finta', 60000)""")
    sql("INSERT INTO assist_transcribe_pieces (packageName, jobId, createdAt, piece, page, payload) VALUES ('app.note.finta', 'lavoro-finto', 900, 0, 0, 'pezzo')")
    sql("""INSERT INTO assist_transcribe_spend (attemptId, packageName, folderKey, jobId, service, model, reservedMicros, chargedMicros, outcome, createdAtMillis)
      VALUES ('pezzo-1', 'app.note.finta', 'c1', 'lavoro-finto', 'openrouter', 'modello-voce-finto', 500, 450, 'charged', 1000),
      ('pezzo-2', 'app.note.finta', 'c1', 'lavoro-finto', 'openrouter', 'modello-voce-finto', 700, NULL, 'uncertain', 1100)""")
    sql("INSERT INTO assist_transcribe_caps (packageName, folderKey, capMicros, updatedAtMillis) VALUES ('app.note.finta', 'c1', 12345, 2000)")
    sql("INSERT INTO dictation_receipts (`key`, atMillis, accepted, finished, outcome, spent) VALUES ('impronta-finta-dettatura', 4000, 1, 1, NULL, 1)")
    sql("""INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, durationMillis, conversationId, rateLimited, callerApp)
      VALUES (1, 2000, 'groq', 'modello-finto', 'CHAT', 120, 80, NULL, 900, 1, 0, NULL),
      (2, 2100, 'openrouter', 'modello-finto', 'CORRECT', 10, 5, 0.002, 700, NULL, 0, 'app.note.finta')""")
    sql("""INSERT INTO aria_attempts (attemptId, executionId, jobId, area, provider, model, purpose, quotaKey, background, windowAt, reservedTokens, chargedRequests, chargedTokens, state)
      VALUES ('tentativo-finto', 'esecuzione-finta', NULL, 'interactive', 'GROQ', 'modello-finto', 'chat', 'GROQ/configured-account', 0, 2000, 0, 1, 0, 'UNCAPPED_UNKNOWN')""")
    sql("INSERT INTO aria_budget_caps (id, backgroundOnly, start, `end`, requests, tokens, money) VALUES ('spend-cap-daily', 0, 0, 9000, 20, ${Long.MAX_VALUE}, NULL)")
    sql("INSERT INTO aria_cooldowns (quotaKey, eligibleAt, reason) VALUES ('GROQ/configured-account', 8000, 'OBSERVED_RETRY_ELIGIBILITY')")
  }

  /** Un archivio v17 con le righe **solo nel WAL**, com'e' dopo un processo ucciso. Ritorna le righe di prima. */
  private fun walV17(): Map<String, List<String>> {
    helper.createDatabase(17).close()
    val still = File(dir, "fermo").apply { mkdirs() }
    val before = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING).use { db ->
      db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
      db.rawQuery("PRAGMA wal_autocheckpoint = 0", null).use { it.moveToFirst() }
      db.beginTransaction()
      try { seed17(db); db.setTransactionSuccessful() } finally { db.endTransaction() }
      assertTrue("le righe non sono nel WAL", File(file.path + "-wal").length() > 0)
      listOf("", "-wal").forEach { File(file.path + it).copyTo(File(still, "db$it"), overwrite = true) }
      snapshot(db)
    }
    put(still)
    assertEquals(listOf(4, 1, 2), listOf("messages", "attachments", "usage_events").map { before.getValue(it).size })
    return before
  }

  private fun put(still: File) {
    listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
    listOf("", "-wal").forEach { File(still, "db$it").copyTo(File(file.path + it), overwrite = true) }
  }

  // ── le prove ────────────────────────────────────────────────────────────────────────────────

  @Test fun schema18SoloAggiunte() {
    val old = entities(17)
    val new = entities(18)
    assertEquals(39, old.size)
    assertEquals(41, new.size)
    assertEquals(setOf("assist_image_edit_receipts", "assist_image_edit_policy"), new.keys - old.keys)
    old.forEach { (table, entity) ->
      if (table == "usage_events") {
        assertEquals(columns(entity) + "costSource", columns(new.getValue(table)))
        assertEquals(entity["indices"], new.getValue(table)["indices"])
      } else {
        assertEquals("la tabella $table e' cambiata", entity, new.getValue(table))
      }
    }
    val v17 = File(schemas, "17.json").readText().replace("\r\n", "\n")
    assertTrue(v17.contains("\"identityHash\": \"775e29359675037ddfb821a7cba9a3af\""))
    assertEquals("2f8bcf19912ba7815cf8621ee1cef3f024847f5a3dd816006211c36d2eca110e",
      MessageDigest.getInstance("SHA-256").digest(v17.toByteArray()).joinToString("") { "%02x".format(it) })

    helper.createDatabase(17).close()
    helper.runMigrationsAndValidate(18, emptyList()).use { db ->
      fun info(table: String) = buildList {
        db.prepare("PRAGMA table_info('$table')").use { c ->
          while (c.step()) {
            val default = if (c.isNull(4)) "-" else c.getText(4)
            add("${c.getText(1)} ${c.getText(2)} ${c.getLong(3)} $default ${c.getLong(5)}")
          }
        }
      }
      assertEquals(listOf(
        "key TEXT 1 '' 1", "packageName TEXT 1 '' 0", "opId TEXT 1 '' 0", "atMillis INTEGER 1 0 0", "state TEXT 1 '' 0",
        "accepted INTEGER 1 0 0", "spent INTEGER 1 0 0", "outcome TEXT 0 NULL 0", "reason TEXT 0 NULL 0",
        "retryAfterMillis INTEGER 0 NULL 0", "resultId TEXT 0 NULL 0", "expiresAtMillis INTEGER 0 NULL 0",
        "service TEXT 0 NULL 0", "model TEXT 0 NULL 0", "cost TEXT 0 NULL 0", "mask TEXT 0 NULL 0",
        "recompressed INTEGER 1 0 0", "mime TEXT 0 NULL 0", "width INTEGER 0 NULL 0", "height INTEGER 0 NULL 0",
        "sourceKey TEXT 0 NULL 0", "released INTEGER 1 0 0", "dispatchAtMillis INTEGER 0 NULL 0",
      ), info("assist_image_edit_receipts"))
      assertEquals(listOf("packageName TEXT 1 '' 1", "perDay INTEGER 1 30 0", "consentRevision INTEGER 1 0 0", "revoking INTEGER 1 0 0"),
        info("assist_image_edit_policy"))
      assertEquals("costSource TEXT 0 NULL 0", info("usage_events").last())
      db.prepare("PRAGMA index_list('assist_image_edit_receipts')").use { c ->
        val made = buildList { while (c.step()) if (c.getText(3) == "c") add("${c.getText(1)} ${c.getLong(2)}") }
        assertEquals(listOf("index_assist_image_edit_receipts_packageName_opId 1"), made)
      }
      db.prepare("PRAGMA foreign_key_check").use { assertFalse(it.step()) }
    }
  }

  @Test fun v17ConCopiaEVecchiDati() {
    val before = walV17()
    repeat(2) { opening ->
      val db = DatabaseModule.provideDatabase(context, DatabaseRecovery(context))
      try { assertEquals(PAMPAI_DB_VERSION, db.openHelper.readableDatabase.version) } finally { db.close() }
      read(file) { now ->
        assertEquals("apertura $opening", before, snapshot(now))
        assertEquals(listOf("0"), rows(now, "SELECT COUNT(*) FROM usage_events WHERE costSource IS NOT NULL"))
        assertEquals(listOf("0"), rows(now, "SELECT COUNT(*) FROM assist_image_edit_receipts"))
        assertEquals(listOf("0"), rows(now, "SELECT COUNT(*) FROM assist_image_edit_policy"))
        assertEquals(listOf("ok"), rows(now, "PRAGMA integrity_check"))
        assertEquals(emptyList<String>(), rows(now, "PRAGMA foreign_key_check"))
      }
    }
    // La copia: alla 17, con le righe che stavano solo nel WAL e senza le aggiunte. Una sola, anche alla seconda apertura.
    read(backup) { copy ->
      assertEquals(17, copy.version)
      assertEquals(before, snapshot(copy))
      assertEquals(emptyList<String>(), rows(copy, "SELECT name FROM sqlite_master WHERE name LIKE 'assist_image_edit%'"))
      assertFalse(rows(copy, "PRAGMA table_info('usage_events')").any { "costSource" in it })
    }
    assertEquals(1, dir.list()!!.count { it.contains("-backup") && listOf("-wal", "-shm", "-journal").none(it::endsWith) })
  }

  @Test fun catenaDa7ConRamiEAllegati() {
    helper.createDatabase(7).close()
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
      db.execSQL("""INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, source, pinned, autoTitled, `temporary`, activeLeafId)
        VALUES (10, 'Compiti finti', 1000, 2000, 'app', 1, 1, 0, 103)""")
      db.execSQL("""INSERT INTO messages (id, conversationId, role, text, status, createdAtMillis, mode, parentId, selectedAtMillis)
        VALUES (101, 10, 'USER', 'Riassumi il capitolo finto', 'DONE', 1001, 'TEXT', NULL, 1001),
        (102, 10, 'ASSISTANT', 'Prima versione', 'DONE', 1002, 'TEXT', 101, 1002),
        (103, 10, 'ASSISTANT', 'Seconda versione', 'DONE', 1003, 'TEXT', 101, 1003)""")
      db.execSQL("INSERT INTO attachments (id, messageId, kind, mime, name, path, bytes) VALUES (201, 101, 'DOCUMENT', 'application/pdf', 'finto.pdf', 'finto/finto.pdf', 4096)")
      db.execSQL("INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned) VALUES (1, 'chiave-di-prova-groq', 1500, 10, 1)")
      db.execSQL("""INSERT INTO usage_events (id, atMillis, provider, model, kind, costUsd, durationMillis, conversationId, rateLimited)
        VALUES (1, 2000, 'groq', 'modello-finto', 'CHAT', 0.5, 900, 10, 0)""")
    }
    val db = DatabaseModule.provideDatabase(context, DatabaseRecovery(context))
    try { assertEquals(PAMPAI_DB_VERSION, db.openHelper.readableDatabase.version) } finally { db.close() }
    read(file) { now ->
      assertEquals(listOf("103"), rows(now, "SELECT activeLeafId FROM conversations"))
      assertEquals(listOf("101|null|Riassumi il capitolo finto", "102|101|Prima versione", "103|101|Seconda versione"),
        rows(now, "SELECT id, parentId, text FROM messages ORDER BY id"))
      assertEquals(listOf("101|finto.pdf|4096"), rows(now, "SELECT messageId, name, bytes FROM attachments"))
      assertEquals(listOf("chiave-di-prova-groq"), rows(now, "SELECT text FROM memories"))
      assertEquals(listOf("0.5|null|null"), rows(now, "SELECT costUsd, callerApp, costSource FROM usage_events"))
      assertEquals(listOf("ok"), rows(now, "PRAGMA integrity_check"))
      assertEquals(emptyList<String>(), rows(now, "PRAGMA foreign_key_check"))
    }
    read(File(dir, "$PAMPAI_DB_NAME.v7-backup")) { copy ->
      assertEquals(7, copy.version)
      assertEquals(listOf("3"), rows(copy, "SELECT COUNT(*) FROM messages"))
    }
  }

  @Test fun copiaFallitaNonDiventaValida() {
    val before = walV17()
    val still = File(dir, "fermo")
    class Files(val onCopy: (File, File) -> Unit) : DatabaseFiles by RealDatabaseFiles {
      override fun copy(from: File, to: File) = onCopy(from, to)
    }
    fun open(files: DatabaseFiles): RecoveryKind? {
      val recovery = DatabaseRecovery(context)
      openDatabase(context, recovery, files = files, now = { 5_000L }).close()
      read(file) { assertEquals("i dati restano", before, snapshot(it)) }
      return recovery.notice.value?.kind
    }
    fun names() = dir.list()!!.filter { it.contains("-backup") || it.contains("-grezza") || it.contains(".tmp") }

    // Disco pieno: nessuna copia, e lo si dice.
    assertEquals(RecoveryKind.BACKUP_FAILED, open(Files { _, _ -> throw IOException("disco pieno (finto)") }))
    assertEquals(emptyList<String>(), names())

    // Una copia scritta male due volte: resta la grezza, mai col nome di quella controllata.
    DatabaseRecovery(context).dismiss()
    put(still)
    open(Files { from, to ->
      RealDatabaseFiles.copy(from, to)
      if (to.name.contains("-backup")) RandomAccessFile(to, "rw").use { it.setLength(it.length() / 2) }
    })
    assertTrue("${names()}", names().any { it.startsWith("$PAMPAI_DB_NAME.v17-grezza") })
    assertFalse("${names()}", names().any { it.contains("-backup") })
    assertFalse(backup.exists())
  }
}
