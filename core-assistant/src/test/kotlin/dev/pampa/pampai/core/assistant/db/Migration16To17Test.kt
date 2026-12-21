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
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Migration16To17Test {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file = context.getDatabasePath(PAMPAI_DB_NAME).apply {
    parentFile?.mkdirs()
    context.deleteDatabase(name)
  }
  private val backup = File(file.parentFile, "$PAMPAI_DB_NAME.v16-backup").apply { delete() }
  @get:Rule val helper = MigrationTestHelper(
    InstrumentationRegistry.getInstrumentation(), file, AndroidSQLiteDriver(), PampaiDatabase::class)

  private fun seed(db: SQLiteConnection) {
    db.execSQL("""INSERT INTO assist_transcribe_jobs
      (packageName, jobId, createdAt, state, folderKey, expiresAt, updatedAtMillis, body)
      VALUES ('app.prova', 'lavoro', 900, 'paused', 'c1', 5000, 1000, '{}')""")
    db.execSQL("""INSERT INTO assist_transcribe_spend
      (attemptId, packageName, folderKey, jobId, service, model, chargedMicros, outcome, createdAtMillis)
      VALUES ('prova', 'app.prova', 'c1', 'lavoro', 'groq', 'modello', 450, 'charged', 1000)""")
    db.execSQL("""INSERT INTO assist_transcribe_caps (packageName, folderKey, capMicros, updatedAtMillis)
      VALUES ('app.prova', 'c1', 12345, 2000)""")
    db.execSQL("""INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, source, pinned, autoTitled, temporary, activeLeafId)
      VALUES (1, 'Prova', 1000, 5000, 'app', 0, 0, 0, 3)""")
    db.execSQL("""INSERT INTO messages (id, conversationId, role, text, status, createdAtMillis, mode, parentId, selectedAtMillis)
      VALUES (1, 1, 'USER', 'Prova', 'DONE', 1000, 'TEXT', NULL, 1000),
      (2, 1, 'ASSISTANT', 'Ramo finto', 'DONE', 1100, 'TEXT', 1, 1100),
      (3, 1, 'ASSISTANT', 'chiave-di-prova-groq', 'DONE', 1200, 'TEXT', 1, 1200)""")
    db.execSQL("INSERT INTO attachments VALUES (1, 1, 'FILE', 'text/plain', 'prova.txt', 'finto/prova.txt', 42)")
    db.execSQL("INSERT INTO memories (id, text, createdAtMillis, pinned, forgotten) VALUES (6, 'Prova', 3000, 0, 0)")
  }

  @Test fun v16RowsAndBackupKept() {
    helper.createDatabase(16).use(::seed)
    val db = DatabaseModule.provideDatabase(context, DatabaseRecovery(context))
    try {
      val opened = db.openHelper.readableDatabase
      assertEquals(PAMPAI_DB_VERSION, opened.version)
      opened.query("SELECT folderKey, folderLabel, durationMillis FROM assist_transcribe_jobs").use {
        assertTrue(it.moveToFirst())
        assertEquals("c1", it.getString(0))
        assertTrue(it.isNull(1) && it.isNull(2))
      }
      opened.query("SELECT * FROM assist_transcribe_spend").use {
        assertTrue(it.moveToFirst())
        assertEquals(450L, it.getLong(it.getColumnIndexOrThrow("chargedMicros")))
        assertTrue(it.isNull(it.getColumnIndexOrThrow("jobDurationMillis")))
        assertTrue(it.isNull(it.getColumnIndexOrThrow("jobCreatedAtMillis")))
        assertEquals(-1, it.getColumnIndex("folderLabel"))
      }
      opened.query("SELECT * FROM assist_transcribe_caps").use {
        assertTrue(it.moveToFirst())
        assertEquals(12345L, it.getLong(it.getColumnIndexOrThrow("capMicros")))
        assertEquals(-1, it.getColumnIndex("folderLabel"))
      }
      for ((table, count) in mapOf("conversations" to 1, "messages" to 3, "attachments" to 1, "memories" to 1)) {
        opened.query("SELECT COUNT(*) FROM $table").use { assertTrue(it.moveToFirst()); assertEquals(count, it.getInt(0)) }
      }
    } finally {
      db.close()
    }
    SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
      assertEquals(16, copy.version)
      copy.rawQuery("SELECT * FROM assist_transcribe_spend", null).use {
        assertTrue(it.moveToFirst())
        assertEquals(-1, it.getColumnIndex("jobDurationMillis"))
        assertEquals(450L, it.getLong(it.getColumnIndexOrThrow("chargedMicros")))
      }
    }
  }

  @Test fun autoMigrationMatchesExport() {
    helper.createDatabase(16).use(::seed)
    helper.runMigrationsAndValidate(17, emptyList()).use { db ->
      db.prepare("PRAGMA foreign_key_check").use { assertFalse(it.step()) }
    }
  }
}
