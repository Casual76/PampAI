package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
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
 * I difetti delle difese del database: i due trovati dalle critiche del piano 4.0 (G1 di Opus e di
 * Sol) e uno trovato lavorando (il file rovinato cancellato da Android). Ogni prova era **rossa**
 * prima della sua correzione (gli esiti sono nel report `docs/piano-4.0/F1a-report.md`) e deve
 * restare verde.
 *
 * Usano solo le firme che c'erano gia' (`backupBeforeMigration(context, nome)`,
 * `moveAside(context, nome, ora)`, `DatabaseModule.provideDatabase`), cosi' compilano anche sul
 * codice di prima.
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
   * fallita**. Qui il nome dove andrebbe e' occupato da una cartella non vuota: col codice di prima non
   * si rinominava e non si copiava; dal giro di correzioni il nome occupato si salta e se ne prende un
   * altro. In tutti e due i casi i byte dell'originale devono esserci ancora, al loro posto o spostati.
   */
  @Test
  fun `nome occupato da una cartella - l'originale non si perde`() {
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

  /** Un file che non e' un database SQLite: i primi byte non sono l'intestazione. */
  private val damaged = ByteArray(8192) { (it % 251).toByte() }.also { it.fill(0x41, 0, 100) }

  /**
   * Un file rovinato, dall'apertura di sempre. Due strade lo cancellavano prima che `moveAside` lo
   * vedesse, tutte e due per mano di Android davanti a SQLite che dice «corrotto»: la lettura della
   * versione prima della copia (in sola lettura, col gestore d'errore di serie) e l'open helper di
   * Room (`onCorruption` di serie). L'apertura «riusciva» su un database nuovo e vuoto. Trovato in
   * F12.pampai.1a, rossa prima delle due correzioni (`openReadOnly`, `KeepCorruptOpenHelperFactory`).
   */
  @Test
  fun `un database rovinato non si cancella, si mette da parte`() {
    file.writeBytes(damaged)

    DatabaseModule.provideDatabase(context, DatabaseRecovery(context)).close()

    val survivors = dir.walkTopDown().filter { it.isFile && it.readBytes().contentEquals(damaged) }.toList()
    assertTrue("il file rovinato e' stato cancellato: ${dir.list()?.toList()}", survivors.isNotEmpty())
  }

  /**
   * La prima strada da sola: leggere la versione per decidere la copia non deve toccare il file.
   * Prima la lettura apriva il database in sola lettura senza gestore d'errore, e Android usava
   * `DefaultDatabaseErrorHandler`, che davanti a un file rovinato lo cancella.
   */
  @Test
  fun `leggere la versione prima della copia non cancella un file rovinato`() {
    file.writeBytes(damaged)

    backupBeforeMigration(context, PAMPAI_DB_NAME)

    assertTrue("il file rovinato e' stato cancellato: ${dir.list()?.toList()}", file.exists())
    assertTrue("il file rovinato e' cambiato", file.readBytes().contentEquals(damaged))
  }
}
