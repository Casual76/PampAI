package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · Da `8.json` (lo schema vero, esportato) a 9: le conversazioni, i messaggi, i ricordi e i consumi
 * restano; nasce `assist_history`, vuota, con i suoi indici, e ci si scrive e si rilegge ogni campo di
 * `AiAssistHistoryEntry` (anche `untrusted`, `pageAddress`, `origin`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration8To9Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-8-9.db").apply {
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

  @Test
  fun migratesV8ToV9KeepingRows() {
    helper.createDatabase(8).use { db ->
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (7, 'Ripasso di chimica', 1000, 2000, 'groq', 'app', 0, NULL, 1, NULL, 0, 72)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (71, 7, 'USER', 'Spiegami le ossidoriduzioni', NULL, 'DONE', NULL, 1001, 'TEXT', NULL, 1001, NULL)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis, memoryNoticesJson) " +
          "VALUES (72, 7, 'ASSISTANT', 'Una ossidoriduzione e uno scambio di elettroni', NULL, 'DONE', NULL, 1002, 'TEXT', 71, 1002, '[]')",
      )
      db.execSQL(
        "INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned, forgotten) " +
          "VALUES (3, 'Ha un esame di chimica immaginario a giugno', 1500, 7, 0, 0)",
      )
      db.execSQL(
        "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens) " +
          "VALUES (5, 1700, 'groq', 'modello-finto', 'CHAT', 10, 5, NULL, NULL, 300, 7, NULL, 0, NULL, NULL)",
      )
    }

    helper.runMigrationsAndValidate(9, emptyList()).use { migrated ->
      migrated.prepare("SELECT title, activeLeafId FROM conversations WHERE id = 7").use { c ->
        assertTrue(c.step())
        assertEquals("Ripasso di chimica", c.getText(0))
        assertEquals(72L, c.getLong(1))
      }
      migrated.prepare("SELECT COUNT(*) FROM messages").use { c -> assertTrue(c.step()); assertEquals(2L, c.getLong(0)) }
      migrated.prepare("SELECT text FROM memories WHERE id = 3").use { c ->
        assertTrue(c.step())
        assertEquals("Ha un esame di chimica immaginario a giugno", c.getText(0))
      }
      migrated.prepare("SELECT COUNT(*) FROM usage_events").use { c -> assertTrue(c.step()); assertEquals(1L, c.getLong(0)) }
      migrated.prepare("SELECT COUNT(*) FROM assist_history").use { c -> assertTrue(c.step()); assertEquals(0L, c.getLong(0)) }
      migrated.prepare("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'assist_history' ORDER BY name").use { c ->
        val names = mutableListOf<String>()
        while (c.step()) names += c.getText(0)
        assertTrue(names.toString(), names.containsAll(listOf("index_assist_history_app", "index_assist_history_atMillis")))
      }
    }

    // Il database migrato si apre con Room e la tabella nuova regge ogni campo.
    val room = Room.databaseBuilder(context, PampaiDatabase::class.java, file.absolutePath).build()
    try {
      runBlocking {
        val row = AssistHistoryEntity(
          requestId = "req-prova-1", app = "dev.antigravity.fluidweather", appName = "Fluid Weather", atMillis = 5_000L,
          kind = "answer", style = null, question = "Piove domani a Pisa?", inputChars = 20, pageTitle = "Previsioni",
          answer = "Domani sereno.", receiptsJson = null, outcome = "done", pageAddress = "fluid://meteo/pisa",
          origin = "background", untrusted = true,
        )
        room.assistHistory().upsert(row)
        assertEquals(listOf(row), room.assistHistory().listAll())
        assertEquals(listOf(row), room.assistHistory().listByApp("dev.antigravity.fluidweather"))
        assertTrue(room.assistHistory().listByApp("dev.prova.altra").isEmpty())
        assertEquals("Ripasso di chimica", room.conversations().get(7)?.title)
      }
    } finally {
      room.close()
    }
  }

  @Test
  fun schemasV7V8KeptAndV9Exported() {
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v9 = File(dir, "9.json").readText()
    assertTrue(v9.contains("\"version\": 9"))
    assertTrue(v9.contains("\"tableName\": \"assist_history\""))
    listOf("requestId", "app", "appName", "atMillis", "kind", "style", "question", "inputChars", "pageTitle", "answer",
      "receiptsJson", "outcome", "pageAddress", "origin", "untrusted").forEach { column ->
      assertTrue("manca $column", v9.contains("\"columnName\": \"$column\""))
    }
    // 8.json non sa niente della tabella nuova: non e' stato riscritto.
    val v8 = File(dir, "8.json").readText()
    assertTrue(v8.contains("\"version\": 8"))
    assertFalse(v8.contains("assist_history"))
    // C13: anche 7.json e' quello di prima (stessa identita' dello schema, stesse 24 tabelle, niente di .4a1).
    val v7 = File(dir, "7.json").readText()
    assertTrue(v7.contains("\"version\": 7"))
    assertTrue(v7.contains("\"identityHash\": \"bc8b4520aa70d6dde0bd58e521cbff87\""))
    assertTrue(v8.contains("\"identityHash\": \"9fb6bde5c02feab6d22dfd76e5856cd2\""))
    assertFalse(v7.contains("assist_history"))
    assertEquals(24, Regex("\"tableName\": ").findAll(v7).count())
    assertEquals(24, Regex("\"tableName\": ").findAll(v8).count())
    assertEquals(25, Regex("\"tableName\": ").findAll(v9).count())
  }
}
