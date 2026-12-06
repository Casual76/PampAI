package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * I due difetti delle difese del database trovati dalle critiche del piano 4.0 (G1 di Opus e di
 * Sol), provati sul codice di prima: tutte e due queste prove erano **rosse** prima di F12.pampai.1a
 * (l'esito e' nel report `docs/piano-4.0/F1a-report.md`) e devono restare verdi.
 *
 * Usano solo le due firme che c'erano gia' (`backupBeforeMigration(context, nome)` e
 * `moveAside(context, nome, ora)`), cosi' compilano anche sul codice di prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseDefectsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!

  @Before
  fun pulisci() {
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  /** Prima la copia si faceva solo se il database era alla versione 3: dalla v7 in avanti, nessuna. */
  @Test
  fun `prima di una migrazione la copia si fa anche da una versione diversa dalla 3`() {
    val older = PAMPAI_DB_VERSION - 1
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      db.execSQL("INSERT INTO ricordi (testo) VALUES ('Il gatto inventato si chiama Briciola')")
      db.version = older
    }

    backupBeforeMigration(context, PAMPAI_DB_NAME)

    val backup = File(dir, "$PAMPAI_DB_NAME.v$older-backup")
    assertTrue("nessuna copia: ${dir.list()?.toList()}", backup.exists())
    SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
      assertEquals(older, copy.version)
      copy.rawQuery("SELECT testo FROM ricordi", null).use { row ->
        assertTrue(row.moveToFirst())
        assertEquals("Il gatto inventato si chiama Briciola", row.getString(0))
      }
    }
  }

  /**
   * Prima, se rinominare falliva, si copiava e si cancellava l'originale **anche se la copia era
   * fallita**. Qui il posto dove andrebbe e' occupato da una cartella non vuota: non si rinomina e
   * non si copia. I byte dell'originale devono esserci ancora, al loro posto o spostati.
   */
  @Test
  fun `se non si riesce ne' a spostare ne' a copiare, l'originale non si perde`() {
    val original = "un database inventato che non deve sparire".toByteArray()
    file.writeBytes(original)
    File(dir, "$PAMPAI_DB_NAME.broken-1000").apply {
      mkdirs()
      File(this, "occupato").writeText("questa cartella blocca il nome")
    }

    moveAside(context, PAMPAI_DB_NAME, 1000L)

    val survivors = dir.walkTopDown().filter { it.isFile && it.readBytes().contentEquals(original) }.toList()
    assertTrue("l'originale e' sparito: ${dir.list()?.toList()}", survivors.isNotEmpty())
  }
}
