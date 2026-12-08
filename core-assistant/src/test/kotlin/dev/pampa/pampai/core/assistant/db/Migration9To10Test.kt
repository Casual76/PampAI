package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
 * F12.pampai.4a2 · Migrazione Room `9 -> 10` da `9.json` reale:
 * `usage_events` guadagna `callerApp: String? = null` e l'indice `index_usage_events_callerApp`;
 * le righe preesistenti hanno `callerApp == null`, `assist_history` resta intatta, e `7.json`, `8.json`, `9.json`
 * restano identici mentre `10.json` e' esportato.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration9To10Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-9-10.db").apply {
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
  fun migratesV9ToV10KeepingRows() {
    helper.createDatabase(9).use { db ->
      db.execSQL(
        "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens) " +
          "VALUES (11, 2000, 'groq', 'modello-finto', 'CHAT', 120, 40, 0.001, NULL, 450, 9, NULL, 0, NULL, NULL)",
      )
      db.execSQL(
        "INSERT INTO assist_history (requestId, app, appName, atMillis, kind, style, question, inputChars, pageTitle, answer, receiptsJson, outcome, pageAddress, origin, untrusted) " +
          "VALUES ('req-v9-1', 'dev.pampa.fluidweather', 'Fluid Weather', 3000, 'answer', NULL, 'Piove a Pisa?', 13, 'Meteo', 'No, sereno.', NULL, 'done', 'fluid://meteo/pisa', 'background', 0)",
      )
    }

    helper.runMigrationsAndValidate(10, emptyList()).use { migrated ->
      migrated.prepare("SELECT id, model, callerApp FROM usage_events WHERE id = 11").use { c ->
        assertTrue(c.step())
        assertEquals(11L, c.getLong(0))
        assertEquals("modello-finto", c.getText(1))
        assertTrue("righe vecchie hanno callerApp NULL", c.isNull(2))
      }
      migrated.prepare("SELECT requestId, app, origin FROM assist_history WHERE requestId = 'req-v9-1'").use { c ->
        assertTrue(c.step())
        assertEquals("req-v9-1", c.getText(0))
        assertEquals("dev.pampa.fluidweather", c.getText(1))
        assertEquals("background", c.getText(2))
      }
      migrated.prepare("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'usage_events' ORDER BY name").use { c ->
        val names = mutableListOf<String>()
        while (c.step()) names += c.getText(0)
        assertTrue("manca index_usage_events_callerApp: $names", "index_usage_events_callerApp" in names)
      }
      migrated.execSQL(
        "INSERT INTO usage_events (id, atMillis, provider, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, conversationId, error, rateLimited, remainingRequests, remainingTokens, callerApp) " +
          "VALUES (12, 4000, 'gemini', 'modello-app', 'CHAT', 80, 20, 0.002, NULL, 300, NULL, NULL, 0, NULL, NULL, 'dev.pampa.fluidweather')",
      )
      migrated.prepare("SELECT callerApp FROM usage_events WHERE id = 12").use { c ->
        assertTrue(c.step())
        assertEquals("dev.pampa.fluidweather", c.getText(0))
      }
    }

    val room = Room.databaseBuilder(context, PampaiDatabase::class.java, file.absolutePath).build()
    try {
      runBlocking {
        val history = room.assistHistory().listAll()
        assertEquals(1, history.size)
        assertEquals("req-v9-1", history.single().requestId)
        val usageRepo = dev.pampa.pampai.core.assistant.usage.UsageRepository(room.usageEvents())
        val observed = usageRepo.observeSince(0L).first()
        assertEquals(2, observed.size)
        val byModel = observed.associateBy { it.model }
        assertNull(byModel.getValue("modello-finto").callerApp)
        assertEquals("dev.pampa.fluidweather", byModel.getValue("modello-app").callerApp)
      }
    } finally {
      room.close()
    }
  }

  @Test
  fun schemasV7ToV9KeptAndV10Exported() {
    // F12.pampai.4b: la versione sale (11); la 10 resta quella scritta qui.
    assertTrue(PAMPAI_DB_VERSION >= 10)
    val dir = File("schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase")
    assertTrue("manca la cartella degli schemi: ${dir.absolutePath}", dir.isDirectory)
    val v10File = File(dir, "10.json")
    assertTrue("manca 10.json esportato", v10File.isFile)
    val v10 = v10File.readText()
    assertTrue(v10.contains("\"version\": 10"))
    assertTrue(v10.contains("\"columnName\": \"callerApp\""))
    assertTrue(v10.contains("index_usage_events_callerApp"))

    val v7 = File(dir, "7.json").readText()
    val v8 = File(dir, "8.json").readText()
    val v9 = File(dir, "9.json").readText()
    assertTrue(v7.contains("\"identityHash\": \"bc8b4520aa70d6dde0bd58e521cbff87\""))
    assertTrue(v8.contains("\"identityHash\": \"9fb6bde5c02feab6d22dfd76e5856cd2\""))
    assertTrue(v9.contains("\"identityHash\": \"860aaa31d23591ce0b67d8e393f250e8\""))
    assertFalse("9.json non deve contenere callerApp", v9.contains("\"columnName\": \"callerApp\""))
  }
}
