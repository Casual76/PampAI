package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.ai.memory.AiMemoryLegacyImport
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration7To8Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath("migration-7-8.db").apply {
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
  fun migratesV7ToV8WithoutLoss() {
    val secretRowText = "Il mio codice PIN di prova è 987654"
    assertTrue("La riga finta deve attivare looksSecret", AiMemoryPolicy.looksSecret(secretRowText))

    helper.createDatabase(7).use { db ->
      // Conversazione ad albero con due rami di risposta e un allegato.
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (10, 'Compiti di storia', 1000, 2000, 'groq', 'app', 1, '[\"aria\"]', 1, 'classeviva', 0, 103)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis) " +
          "VALUES (101, 10, 'USER', 'Riassumi il capitolo 4', NULL, 'DONE', NULL, 1001, 'TEXT', NULL, 1001)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis) " +
          "VALUES (102, 10, 'ASSISTANT', 'Prima versione del riassunto', NULL, 'DONE', NULL, 1002, 'TEXT', 101, 1002)",
      )
      db.execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis) " +
          "VALUES (103, 10, 'ASSISTANT', 'Seconda versione del riassunto', NULL, 'DONE', NULL, 1003, 'TEXT', 101, 1003)",
      )
      db.execSQL(
        "INSERT INTO attachments (id, messageId, kind, mime, name, path, bytes) " +
          "VALUES (201, 101, 'DOCUMENT', 'application/pdf', 'capitolo4-prova.pdf', '/tmp/capitolo4-prova.pdf', 4096)",
      )

      // Ricordi legacy inclusa una riga che sembra un segreto.
      db.execSQL(
        "INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned) " +
          "VALUES (1, 'Studia nella classe 4Z del liceo fittizio Galilei', 1500, 10, 1)",
      )
      db.execSQL(
        "INSERT INTO memories (id, text, createdAtMillis, sourceConversationId, pinned) " +
          "VALUES (2, '$secretRowText', 1600, 10, 0)",
      )

      // Profilo della ricerca completo (grants, evidence, profile, dependencies, exclusions).
      db.execSQL(
        "INSERT INTO aria_grants (id, app, authority, account, student, area, year, version, enabled, generationProof, proofExpiresAt) " +
          "VALUES ('grant-cv-1', 'dev.antigravity.classevivaexpressive', 'cv.auth', 'utente-finto', 'Studente Prova', 'grades', '2026-2027', 1, 1, 'gen-1', 999999)",
      )
      db.execSQL(
        "INSERT INTO aria_evidence (id, jobId, grantId, recordKey, periodKey, field, value, unit, periodStart, periodEnd, timeZone, observedAt, syncedAt, coverage, freshness, provenance, contentHash, valid, valueType) " +
          "VALUES ('ev-1', 'job-1', 'grant-cv-1', 'rec-1', '2026-Q1', 'cv.grades', '8.5', NULL, 1000, 2000, 'Europe/Rome', 1900, 1950, 'PARTIAL', 'FRESH', '{}', 'hash-1', 1, 'TEXT')",
      )
      db.execSQL(
        "INSERT INTO aria_profile (id, field, value, kind, jobId, revision, status, generatedProvider, generatedModel, derivation, limitations, valueType) " +
          "VALUES ('prof-1', 'school.grades', 'Media buona in fisica', 'INFERENCE', 'job-1', 1, 'ACTIVE', 'GROQ', 'llama-3.1-8b-instant', 'source-evidence-v1', 'Solo primo quadrimestre', 'TEXT')",
      )
      db.execSQL(
        "INSERT INTO aria_dependencies (itemId, evidenceId) VALUES ('prof-1', 'ev-1')",
      )
      db.execSQL(
        "INSERT INTO aria_exclusions (`key`, field, grantId, recordKey, unmapped) " +
          "VALUES ('excl-1', 'cv.absences', 'grant-cv-1', NULL, 0)",
      )
    }

    helper.runMigrationsAndValidate(8, emptyList()).use { migrated ->
      // Conversazione e albero messaggi intatti, memoryNoticesJson = NULL.
      migrated.prepare("SELECT title, activeLeafId FROM conversations WHERE id = 10").use { c ->
        assertTrue(c.step())
        assertEquals("Compiti di storia", c.getText(0))
        assertEquals(103L, c.getLong(1))
      }
      migrated.prepare("SELECT id, parentId, memoryNoticesJson FROM messages ORDER BY id").use { c ->
        val seen = mutableListOf<Triple<Long, Long?, Boolean>>()
        while (c.step()) {
          seen += Triple(c.getLong(0), if (c.isNull(1)) null else c.getLong(1), c.isNull(2))
        }
        assertEquals(
          listOf(Triple(101L, null, true), Triple(102L, 101L, true), Triple(103L, 101L, true)),
          seen,
        )
      }
      migrated.prepare("SELECT name, bytes FROM attachments WHERE id = 201").use { c ->
        assertTrue(c.step())
        assertEquals("capitolo4-prova.pdf", c.getText(0))
        assertEquals(4096L, c.getLong(1))
      }

      // Ricordi legacy intatti e forgotten = 0.
      migrated.prepare("SELECT id, text, pinned, forgotten FROM memories ORDER BY id").use { c ->
        assertTrue(c.step())
        assertEquals(1L, c.getLong(0))
        assertEquals("Studia nella classe 4Z del liceo fittizio Galilei", c.getText(1))
        assertEquals(1L, c.getLong(2))
        assertEquals(0L, c.getLong(3))

        assertTrue(c.step())
        assertEquals(2L, c.getLong(0))
        assertEquals(secretRowText, c.getText(1))
        assertEquals(0L, c.getLong(2))
        assertEquals(0L, c.getLong(3))
        assertFalse(c.step())
      }

      // Tabelle del profilo intatte sul disco.
      migrated.prepare("SELECT id, field, value, status FROM aria_profile").use { c ->
        assertTrue(c.step())
        assertEquals("prof-1", c.getText(0))
        assertEquals("school.grades", c.getText(1))
        assertEquals("Media buona in fisica", c.getText(2))
        assertEquals("ACTIVE", c.getText(3))
        assertFalse(c.step())
      }
      migrated.prepare("SELECT COUNT(*) FROM aria_dependencies").use { c ->
        assertTrue(c.step()); assertEquals(1L, c.getLong(0))
      }
      migrated.prepare("SELECT COUNT(*) FROM aria_evidence").use { c ->
        assertTrue(c.step()); assertEquals(1L, c.getLong(0))
      }
      migrated.prepare("SELECT COUNT(*) FROM aria_grants").use { c ->
        assertTrue(c.step()); assertEquals(1L, c.getLong(0))
      }
      migrated.prepare("SELECT COUNT(*) FROM aria_exclusions").use { c ->
        assertTrue(c.step()); assertEquals(1L, c.getLong(0))
      }
    }

    // Verifica compatibilita' con il lettore legacy dell'engine dopo la migrazione a v8.
    val legacyRows = AiMemoryLegacyImport.readPampaiRoom(file)
    assertEquals(2, legacyRows.size)
    assertEquals(secretRowText, legacyRows[1].text)
    val profileExport = AiMemoryLegacyImport.readPampaiProfile(file)
    assertEquals(1, profileExport.rows.size)
    assertEquals(1, profileExport.exclusions.size)
    assertEquals(0, profileExport.unmapped)
  }
}
