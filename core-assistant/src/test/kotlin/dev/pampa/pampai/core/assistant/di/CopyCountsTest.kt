package dev.pampa.pampai.core.assistant.di

import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDiskIOException
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [CopyCountsTest.CountQueries::class])
class CopyCountsTest {
  @get:Rule val folder = TemporaryFolder()

  /** Stesso guasto su originale e copia, tranne per `solo_copia`. Le altre query vanno a SQLite. */
  @Implements(SQLiteDatabase::class)
  class CountQueries {
    @RealObject lateinit var db: SQLiteDatabase

    @Implementation
    fun rawQuery(sql: String, args: Array<String>?): Cursor {
      when (sql) {
        "SELECT COUNT(*) FROM `errore`" -> throw SQLiteDiskIOException("conteggio non leggibile")
        "SELECT COUNT(*) FROM `vuoto`" -> return MatrixCursor(arrayOf("n"))
        "SELECT COUNT(*) FROM `negativo`" -> return db.rawQuery("SELECT -1", null, null)
        "SELECT COUNT(*) FROM `solo_copia`" -> if (db.path.endsWith(".tmp")) return db.rawQuery("SELECT NULL", null, null)
      }
      return db.rawQuery(sql, args, null)
    }
  }

  @Test
  fun `errore su entrambi i conteggi`() = verificaGrezza("errore")

  @Test
  fun `cursore vuoto su entrambi i conteggi`() = verificaGrezza("vuoto")

  @Test
  fun `due conteggi negativi non valgono`() = verificaGrezza("negativo")

  @Test
  fun `NULL sulla copia non vale zero e si ritenta`() = verificaGrezza("solo_copia", tentativi = 2)

  private fun verificaGrezza(tabella: String, tentativi: Int = 0) {
    val file = File(folder.root, "pampai.db")
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE $tabella (id INTEGER PRIMARY KEY)")
      db.version = 15
    }
    val files = object : DatabaseFiles by RealDatabaseFiles {
      var copie = 0
      val rinomine = mutableListOf<String>()

      override fun copy(from: File, to: File) {
        if (from == file && "-backup." in to.name) copie++
        RealDatabaseFiles.copy(from, to)
      }

      override fun rename(from: File, to: File): Boolean {
        rinomine += to.name
        return RealDatabaseFiles.rename(from, to)
      }
    }

    val result = backupBeforeMigration(file, targetVersion = 16, files = files)

    assertTrue("$result, rinomine: ${files.rinomine}", result is BackupResult.Raw)
    assertFalse(files.rinomine.any { "-backup" in it })
    assertEquals(tentativi, files.copie)
    assertFalse(CopyRegistry(folder.root, file.name).read()!!.single().verified)
  }
}
