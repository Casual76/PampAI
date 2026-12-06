package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il terzo giro della F12.pampai.1a (la verifica di Neon, D2): **l'originale non si apre mai in scrittura
 * prima di Room**, nemmeno per portare il WAL nel file principale. Prima la fotografia di un archivio con
 * un WAL pieno apriva l'originale in scrittura e faceva `wal_checkpoint(TRUNCATE)` dopo aver letto solo la
 * versione: con un WAL dall'intestazione rovinata SQLite lo svuotava (i suoi byte sparivano), con una
 * pagina interna rovinata lo versava nel file rovinato. Ora si copiano i byte del gruppo, e il controllo e
 * il punto di controllo si fanno sulla copia.
 *
 * Su file veri (Robolectric, SQLite vero), con le firme che c'erano gia' (`backupBeforeMigration`): rosse
 * sul codice di `4bf90a1`. Tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SnapshotCopyTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  private fun SQLiteDatabase.text(sql: String): String = rawQuery(sql, null).use { it.moveToFirst(); it.getString(0) }

  private fun rows(database: File, sql: String): List<String> =
    SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
      db.rawQuery(sql, null).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
    }

  /** I file del gruppo che portano dati (non la `-shm`), coi loro byte. */
  private fun group(): Map<String, ByteArray> =
    listOf("", "-wal", "-journal").mapNotNull { suffix -> File(file.path + suffix).takeIf { it.exists() }?.let { suffix to it.readBytes() } }.toMap()

  private fun assertSameGroup(before: Map<String, ByteArray>, label: String) {
    val after = group()
    assertEquals("$label: i file del gruppo sono cambiati (cartella: ${names()})", before.keys, after.keys)
    before.forEach { (suffix, bytes) -> assertTrue("$label: $PAMPAI_DB_NAME$suffix ha cambiato byte", bytes.contentEquals(after.getValue(suffix))) }
  }

  /** La copia grezza della v6 (il file principale), se c'e'. */
  private fun rawCopy(): File? = names().firstOrNull { Regex("""${Regex.escape(PAMPAI_DB_NAME)}\.v6-grezza-\d+(-\d+)?""").matches(it) }?.let { File(dir, it) }

  /**
   * Una v6 in WAL, fotografata mentre e' aperta: 300 ricordi nel file principale (piu' pagine, con una
   * radice interna), una tabella e una nota **solo nel WAL**. Torna il numero della pagina radice dei
   * ricordi e la grandezza delle pagine.
   */
  private fun walV6(): Pair<Int, Int> {
    val source = context.getDatabasePath("sorgente.db")
    val db = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
    val layout = try {
      assertEquals("wal", db.text("PRAGMA journal_mode").lowercase())
      db.execSQL("CREATE TABLE ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      repeat(300) { db.execSQL("INSERT INTO ricordi (testo) VALUES ('ricordo inventato $it ${"r".repeat(300)}')") }
      db.version = 6
      db.text("PRAGMA wal_checkpoint(TRUNCATE)")
      val root = db.text("SELECT rootpage FROM sqlite_master WHERE name = 'ricordi'").toInt()
      val pageSize = db.text("PRAGMA page_size").toInt()
      db.execSQL("CREATE TABLE note (id INTEGER PRIMARY KEY, testo TEXT)")
      db.execSQL("INSERT INTO note (testo) VALUES ('nota inventata solo nel WAL')")
      assertTrue("niente nel WAL", File(source.path + "-wal").length() > 0)
      SQLITE_SUFFIXES.forEach { suffix -> File(source.path + suffix).takeIf { it.exists() }?.copyTo(File(file.path + suffix), overwrite = true) }
      root to pageSize
    } finally {
      db.close()
    }
    SQLITE_SUFFIXES.forEach { File(source.path + it).delete() }
    assertTrue("la radice dei ricordi non e' una pagina interna", layout.first > 1)
    return layout
  }

  /**
   * Vero se SQLite dice rovinato l'archivio, letto attraverso il suo WAL: su una copia del gruppo (mai
   * l'originale), aperta in sola lettura con un gestore d'errore che non cancella niente.
   */
  private fun damagedForSqlite(): Boolean = sqliteView().startsWith("rovinato")

  /** Cosa dice SQLite del gruppo, su una copia: «rovinato: …» o «sano: …», con le righe di quick_check. */
  private fun sqliteView(): String {
    val probe = File(dir, "sonda.db")
    listOf("", "-wal").forEach { suffix -> File(file.path + suffix).takeIf { it.exists() }?.copyTo(File(probe.path + suffix), overwrite = true) }
    return try {
      SQLiteDatabase.openDatabase(probe.path, null, SQLiteDatabase.OPEN_READONLY, DatabaseErrorHandler { }).use { db ->
        val check = db.rawQuery("PRAGMA quick_check", null).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        val count = runCatching { db.text("SELECT COUNT(*) FROM ricordi") }.getOrElse { "errore ${it::class.java.simpleName}" }
        (if (check != listOf("ok")) "rovinato" else "sano") + ": quick_check=${check.take(3)}, ricordi=$count"
      }
    } catch (e: SQLiteException) {
      "rovinato: ${e::class.java.simpleName} ${e.message}"
    } finally {
      SQLITE_SUFFIXES.forEach { File(probe.path + it).delete() }
    }
  }

  /** Le pagine che il WAL dell'originale contiene (il numero in testa a ogni frame). */
  private fun pagesInWal(): Set<Int> {
    val wal = File(file.path + "-wal")
    if (!wal.exists() || wal.length() < 32) return emptySet()
    return RandomAccessFile(wal, "r").use { raf ->
      raf.seek(8)
      val walPageSize = raf.readInt()
      buildSet {
        var at = 32L
        while (at + 24 + walPageSize <= raf.length()) {
          raf.seek(at)
          add(raf.readInt())
          at += 24 + walPageSize
        }
      }
    }
  }

  /**
   * Una v6 sana col WAL pieno, prima di una migrazione: la copia controllata ha anche la nota che sta solo
   * nel WAL, e l'originale e il suo WAL hanno ancora i loro byte. Prima il WAL si versava nell'originale.
   */
  @Test
  fun `WAL sano - copia controllata, originale intatto`() {
    walV6()
    val before = group()

    val result = backupBeforeMigration(file, targetVersion = 7, now = 1_000L)

    assertSameGroup(before, "dopo la copia")
    assertTrue("$result", result is BackupResult.Done)
    val copy = (result as BackupResult.Done).file
    assertEquals(listOf("nota inventata solo nel WAL"), rows(copy, "SELECT testo FROM note"))
    assertEquals(listOf("300"), rows(copy, "SELECT COUNT(*) FROM ricordi"))
    assertTrue("la copia controllata ha ancora un WAL: ${names()}", !File(copy.path + "-wal").exists() || File(copy.path + "-wal").length() == 0L)
  }

  /**
   * Una v6 col WAL dall'intestazione rovinata. Prima: il punto di controllo sull'originale lo trattava come
   * vuoto e lo svuotava, e i suoi byte sparivano prima di qualunque copia. Ora l'originale e il WAL restano
   * coi loro byte, e c'e' la copia grezza dei due.
   */
  @Test
  fun `WAL con l'intestazione rovinata - byte intatti e grezza`() {
    walV6()
    RandomAccessFile(File(file.path + "-wal"), "rw").use { it.write(ByteArray(32) { 0x42 }) }
    val before = group()

    backupBeforeMigration(file, targetVersion = 7, now = 1_000L)

    assertSameGroup(before, "dopo la preparazione")
    val raw = rawCopy()
    assertNotNull("manca la copia grezza: ${names()}", raw)
    assertTrue("la grezza non ha i byte del WAL", File(raw!!.path + "-wal").readBytes().contentEquals(before.getValue("-wal")))
    assertTrue("la grezza non ha i byte del file", raw.readBytes().contentEquals(before.getValue("")))
  }

  /**
   * Una v6 con una pagina interna rovinata (una pagina dei ricordi in mezzo al file) e il WAL pieno. Prima:
   * l'originale si apriva in scrittura e il WAL si versava nel file rovinato; solo dopo la copia non passava
   * il controllo. Ora l'originale e il WAL restano coi loro byte, e c'e' la copia grezza.
   *
   * La pagina e' una che il WAL non ha. Android costruisce SQLite con l'auto_vacuum: creare `note` sposta
   * una pagina dei ricordi in fondo e riscrive la loro radice nel WAL. Nella prima versione si rovinava la
   * radice nel file principale, e per SQLite non cambiava niente (la radice buona stava nel WAL): la
   * precondizione ora lo controlla.
   */
  @Test
  fun `pagina interna rovinata e WAL pieno - byte intatti e grezza`() {
    val (root, pageSize) = walV6()
    val inWal = pagesInWal()
    val candidates = ((root + 1)..(file.length() / pageSize).toInt()).filter { it !in inWal }
    val page = candidates[candidates.size / 2]
    RandomAccessFile(file, "rw").use { raf ->
      raf.seek((page - 1).toLong() * pageSize)
      raf.write(ByteArray(12) { 0xFF.toByte() })
    }
    assertTrue("precondizione: per SQLite la pagina $page rovinata non lo e' (nel WAL: ${inWal.sorted()}; ${sqliteView()})", damagedForSqlite())
    val before = group()

    backupBeforeMigration(file, targetVersion = 7, now = 1_000L)

    assertSameGroup(before, "dopo la preparazione")
    val raw = rawCopy()
    assertNotNull("manca la copia grezza: ${names()}", raw)
    assertTrue("la grezza non ha i byte del file", raw!!.readBytes().contentEquals(before.getValue("")))
    assertTrue("la grezza non ha i byte del WAL", File(raw.path + "-wal").readBytes().contentEquals(before.getValue("-wal")))
  }
}
