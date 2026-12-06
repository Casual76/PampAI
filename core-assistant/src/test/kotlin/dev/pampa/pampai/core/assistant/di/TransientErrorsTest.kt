package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDiskIOException
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il terzo giro della F12.pampai.1a (la verifica di Neon, D3): **un errore passeggero non offre
 * «Ricomincia con un archivio nuovo»**. Un'apertura che non riesce, un errore di I/O, la memoria finita,
 * il disco pieno, il file occupato: si riprova, e basta. «Ricomincia» resta per le cause che riprovare non
 * fa passare (un archivio che SQLite dice rovinato).
 *
 * Su file veri (Robolectric, SQLite vero), con le firme che c'erano gia' (`openDatabase`, `DatabaseFiles`):
 * rosse sul codice di `4bf90a1`. Tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransientErrorsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!

  private class FakeFiles(val onCopy: (File, File) -> Unit) : DatabaseFiles {
    override fun rename(from: File, to: File): Boolean = from.renameTo(to)

    override fun copy(from: File, to: File) = onCopy(from, to)

    override fun delete(file: File): Boolean = file.delete()
  }

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  private fun SQLiteDatabase.text(sql: String): String = rawQuery(sql, null).use { it.moveToFirst(); it.getString(0) }

  /** L'apertura, che deve fermarsi: torna il problema. */
  private fun problemOf(files: DatabaseFiles = RealDatabaseFiles, migrations: Array<out Migration> = PAMPAI_MIGRATIONS): DatabaseProblem {
    val error = runCatching { openDatabase(context, DatabaseRecovery(context), files = files, now = { 1_000L }, migrations = migrations).close() }.exceptionOrNull()
    assertTrue("l'apertura non si e' fermata: $error", error is DatabaseUnavailableException)
    return (error as DatabaseUnavailableException).problem
  }

  /** Un giornale caldo: il processo e' morto a meta' di una transazione che aveva gia' scritto nel file. */
  private fun hotJournal() {
    val source = context.getDatabasePath("sorgente-giornale.db")
    SQLiteDatabase.openOrCreateDatabase(source, null).use { db ->
      db.execSQL("CREATE TABLE ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      repeat(50) { db.execSQL("INSERT INTO ricordi (testo) VALUES ('ricordo confermato inventato $it ${"x".repeat(200)}')") }
      db.version = PAMPAI_DB_VERSION - 1
    }
    val db = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READWRITE)
    try {
      assertEquals("truncate", db.text("PRAGMA journal_mode = TRUNCATE").lowercase())
      db.execSQL("PRAGMA cache_size = 10")
      db.beginTransaction()
      repeat(2000) { db.execSQL("INSERT INTO ricordi (testo) VALUES ('mezza migrazione inventata $it ${"y".repeat(200)}')") }
      source.copyTo(file, overwrite = true)
      File(source.path + "-journal").copyTo(File(file.path + "-journal"), overwrite = true)
    } finally {
      db.endTransaction()
      db.close()
    }
    SQLITE_SUFFIXES.forEach { File(source.path + it).delete() }
    assertTrue("precondizione: il giornale e' vuoto", File(file.path + "-journal").length() > 0)
  }

  /** Una v2 semplice, con una conversazione, da migrare. */
  private fun v2() {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE conversations (id INTEGER PRIMARY KEY, title TEXT)")
      db.execSQL("INSERT INTO conversations (title) VALUES ('Una chat inventata')")
      db.version = 2
    }
  }

  private fun failingMigration(error: () -> Throwable) = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) = throw error()
  }

  /** SQLite non apre il file (qui e' una cartella), e non dice che e' rovinato: solo «Riprova». */
  @Test
  fun `apertura non riuscita - solo riprova`() {
    assertTrue(File(file, "dentro").mkdirs())

    val problem = problemOf()

    assertTrue("problema: $problem", problem != DatabaseProblem.CORRUPT)
    assertFalse("un'apertura non riuscita offre un archivio nuovo ($problem)", problem.freshStartOffered)
    assertTrue(File(file, "dentro").isDirectory)
  }

  /** Un giornale caldo e la copia grezza che non riesce per un errore di I/O: solo «Riprova». */
  @Test
  fun `giornale caldo e I-O nella grezza - solo riprova`() {
    hotJournal()
    val ioError = FakeFiles(onCopy = { from, to -> if (to.name.contains("-grezza")) throw IOException("I/O error (inventato)") else RealDatabaseFiles.copy(from, to) })

    val problem = problemOf(files = ioError)

    assertFalse("un errore di I/O offre un archivio nuovo ($problem)", problem.freshStartOffered)
    assertTrue(names().toString(), File(file.path + "-journal").length() > 0)
  }

  /** Un giornale caldo e il disco pieno nella copia di prova: «disco pieno», non «rovinato», e solo «Riprova». */
  @Test
  fun `giornale caldo e disco pieno nella prova - solo riprova`() {
    hotJournal()
    val full = FakeFiles(onCopy = { from, to -> if (to.name.contains(".prova.")) throw IOException("No space left on device (inventato)") else RealDatabaseFiles.copy(from, to) })

    val problem = problemOf(files = full)

    assertEquals(DatabaseProblem.DISK_FULL, problem)
    assertFalse(problem.freshStartOffered)
  }

  /** Un errore di I/O durante la migrazione: non e' una migrazione sbagliata, si riprova. */
  @Test
  fun `I-O nella migrazione - solo riprova`() {
    v2()

    val problem = problemOf(migrations = arrayOf(MIGRATION_1_2, failingMigration { SQLiteDiskIOException("disk I/O error (inventato)") }, MIGRATION_3_4))

    assertFalse("un errore di I/O offre un archivio nuovo ($problem)", problem.freshStartOffered)
  }

  /** La memoria finita durante l'apertura: si riprova. */
  @Test
  fun `memoria finita - solo riprova`() {
    v2()

    val problem = problemOf(migrations = arrayOf(MIGRATION_1_2, failingMigration { OutOfMemoryError("memoria finita (inventata)") }, MIGRATION_3_4))

    assertFalse("la memoria finita offre un archivio nuovo ($problem)", problem.freshStartOffered)
  }
}
