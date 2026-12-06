package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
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
 * `DatabaseModule.provideDatabase`), cosi' compilano anche sul codice di prima. La prova del nome
 * occupato da una cartella (lo spostamento da parte) e' uscita nel secondo giro di correzioni con
 * `moveAside`: niente si sposta piu'.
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

  /** Un file che non e' un database SQLite: i primi byte non sono l'intestazione. */
  private val damaged = ByteArray(8192) { (it % 251).toByte() }.also { it.fill(0x41, 0, 100) }

  /**
   * Un file rovinato, dall'apertura di sempre. Due strade lo cancellavano, tutte e due per mano di
   * Android davanti a SQLite che dice «corrotto»: la lettura della versione prima della copia (in sola
   * lettura, col gestore d'errore di serie) e l'open helper di Room (`onCorruption` di serie).
   * L'apertura «riusciva» su un database nuovo e vuoto. Trovato in F12.pampai.1a, rossa prima delle due
   * correzioni (`openReadOnly`, `KeepCorruptOpenHelperFactory`). Dal secondo giro l'apertura si ferma, e
   * il file resta al suo posto, col suo nome.
   */
  @Test
  fun `un database rovinato non si cancella e resta al suo posto`() {
    file.writeBytes(damaged)

    val error = runCatching { DatabaseModule.provideDatabase(context, DatabaseRecovery(context)).close() }.exceptionOrNull()

    assertTrue("l'apertura doveva fermarsi: $error", error is DatabaseUnavailableException)
    assertTrue("il file rovinato non e' piu' al suo posto: ${dir.list()?.toList()}", file.readBytes().contentEquals(damaged))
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
