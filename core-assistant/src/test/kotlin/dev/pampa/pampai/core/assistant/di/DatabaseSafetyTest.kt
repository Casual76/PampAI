package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteFullException
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Le difese del database dopo il giro di correzioni della F12.pampai.1a, con le firme nuove: i casi che
 * le prove rosse (`DatabaseCorrectionsTest`, scritte con le sole firme di prima) non potevano
 * raggiungere. Su file veri (Robolectric, SQLite vero); tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseSafetyTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!

  private class FakeFiles(
    val onRename: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
    val onCopy: (File, File) -> Unit = { from, to -> RealDatabaseFiles.copy(from, to) },
  ) : DatabaseFiles {
    override fun rename(from: File, to: File): Boolean = onRename(from, to)

    override fun copy(from: File, to: File) = onCopy(from, to)

    override fun delete(file: File): Boolean = file.delete()
  }

  @Before
  fun pulisci() {
    // Robolectric mette il nome della prova nella cartella: oltre i 259 caratteri di Windows SQLite non apre i file.
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  private fun rows(database: File, sql: String): List<String> =
    SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
      db.rawQuery(sql, null).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
    }

  /**
   * Il disco che si riempie durante la migrazione (la 2 -> 3, sostituita da una che lancia
   * `SQLiteFullException`): la migrazione si annulla da sola, il file resta dov'e', alla sua versione,
   * con le sue righe, e l'apertura si ferma con il motivo giusto. Niente messo da parte, niente vuoto.
   */
  @Test
  fun `disco pieno nella migrazione - file al suo posto`() {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE conversations (id INTEGER PRIMARY KEY, title TEXT)")
      db.execSQL("INSERT INTO conversations (title) VALUES ('Una chat inventata da tenere')")
      db.version = 2
    }
    val full = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) = throw SQLiteFullException("database or disk is full (inventato)")
    }
    val recovery = DatabaseRecovery(context)

    val error = runCatching { openDatabase(context, recovery, now = { 3_000L }, migrations = arrayOf(MIGRATION_1_2, full, MIGRATION_3_4)) }.exceptionOrNull()

    assertTrue("$error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.DISK_FULL)
    assertTrue(error!!.message!!, error.message!!.contains("spazio"))
    assertEquals(listOf("Una chat inventata da tenere"), rows(file, "SELECT title FROM conversations"))
    assertEquals(2, SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version })
    assertTrue(names().toString(), names().none { it.contains("broken") })
    assertNull(recovery.notice.value)
    // La copia di sicurezza della v2 c'e', controllata.
    assertEquals(listOf("Una chat inventata da tenere"), rows(File(dir, "$PAMPAI_DB_NAME.v2-backup"), "SELECT title FROM conversations"))
  }

  /**
   * Un file alla versione dell'app ma con uno schema che Room non riconosce: la validazione di Room
   * fallisce. Non e' un file rovinato: resta dov'e', con le sue righe, e l'apertura si ferma.
   */
  @Test
  fun `schema che Room non valida - file al suo posto`() {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      db.execSQL("INSERT INTO ricordi (testo) VALUES ('ricordo inventato da tenere')")
      db.version = dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
    }
    val recovery = DatabaseRecovery(context)

    val error = runCatching { openDatabase(context, recovery, now = { 3_000L }) }.exceptionOrNull()

    assertTrue("$error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.OPEN_FAILED)
    assertEquals(listOf("ricordo inventato da tenere"), rows(file, "SELECT testo FROM ricordi"))
    assertTrue(names().toString(), names().none { it.contains("broken") })
    assertNull(recovery.notice.value)
  }

  /**
   * Uno spostamento da parte che si ferma a meta' e non si riesce nemmeno ad annullare (il WAL e'
   * uscito, il database non esce e il WAL non rientra): il segno resta, e finche' lo spostamento non si
   * completa non si apre niente. Quando il disco torna a posto, l'avvio lo completa: il gruppo intero
   * nella destinazione, e l'avviso.
   */
  @Test
  fun `spostamento bloccato - niente si apre finche' non finisce`() {
    val main = "un database inventato rovinato".toByteArray()
    val wal = "il suo WAL inventato".toByteArray()
    file.writeBytes(main)
    File(file.path + "-wal").writeBytes(wal)
    val blocked = FakeFiles(
      onRename = { from, to -> from.name.endsWith("-wal") && to.name.contains("broken") && from.renameTo(to) },
      onCopy = { _, _ -> throw IOException("No space left on device (inventato)") },
    )

    val result = moveAside(file, 1_000L, blocked, reason = "rovinato (inventato)")

    assertTrue("$result", result is MoveAsideResult.Incomplete)
    assertTrue("manca il segno dello spostamento: ${names()}", movingMarker(file).exists())

    val stuck = runCatching { openDatabase(context, DatabaseRecovery(context), files = blocked, now = { 2_000L }) }.exceptionOrNull()
    assertTrue("$stuck", stuck is DatabaseUnavailableException && stuck.problem == DatabaseProblem.KEPT_IN_PLACE)
    assertTrue("si e' aperto un database: ${names()}", file.readBytes().contentEquals(main))

    val recovery = DatabaseRecovery(context)
    openDatabase(context, recovery, now = { 3_000L }).close()

    assertTrue(File(dir, "$PAMPAI_DB_NAME.broken-1000").readBytes().contentEquals(main))
    assertTrue(File(dir, "$PAMPAI_DB_NAME.broken-1000-wal").readBytes().contentEquals(wal))
    assertFalse(movingMarker(file).exists())
    assertEquals(RecoveryKind.RESET, recovery.notice.value?.kind)
  }

  /**
   * Un `-wal` rimasto senza il suo database (un processo ucciso a meta' dello spostamento di prima, che
   * spostava il database per primo): si mette da parte, e il database nuovo non lo legge come suo.
   */
  @Test
  fun `un -wal orfano si mette da parte, non sul database nuovo`() {
    val orphan = ByteArray(4096) { (it % 7).toByte() }
    File(file.path + "-wal").writeBytes(orphan)

    openDatabase(context, DatabaseRecovery(context), now = { 4_000L }).close()

    assertTrue(names().toString(), File(dir, "$PAMPAI_DB_NAME.orphan-4000-wal").readBytes().contentEquals(orphan))
    assertFalse("il WAL orfano e' rimasto accanto al database nuovo", File(file.path + "-wal").let { it.exists() && it.readBytes().contentEquals(orphan) })
  }

  /** Un database segnato rovinato che passa `quick_check`: il segno si toglie, con una copia grezza fatta prima. */
  @Test
  fun `segno di rovina e quick_check buono - il segno si toglie`() {
    openDatabase(context, DatabaseRecovery(context), now = { 1_000L }).close()
    writeAtomically(corruptMarker(file), "1000\n")
    val recovery = DatabaseRecovery(context)

    openDatabase(context, recovery, now = { 2_000L }).close()

    assertFalse("il segno e' rimasto: ${names()}", corruptMarker(file).exists())
    assertTrue("manca la copia grezza: ${names()}", names().any { it.contains("-grezza-2000") })
    assertTrue(file.exists())
    assertNull(recovery.notice.value)
  }

  /**
   * Una pagina rovinata trovata dopo l'apertura (il segno), poi il riavvio: `quick_check` dice che e'
   * rovinato davvero, quindi il file va da parte intero, dopo una copia grezza, e si riparte con l'avviso.
   */
  @Test
  fun `pagina rovinata - al riavvio da parte intero, con la grezza`() {
    val first = openDatabase(context, DatabaseRecovery(context), now = { 1_000L })
    try {
      val db = first.openHelper.writableDatabase
      db.beginTransaction()
      try {
        repeat(1500) {
          db.execSQL("INSERT INTO memories (text, createdAtMillis, sourceConversationId, pinned) VALUES ('ricordo inventato numero $it ${"x".repeat(150)}', $it, NULL, 0)")
        }
        db.setTransactionSuccessful()
      } finally {
        db.endTransaction()
      }
      db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    } finally {
      first.close()
    }
    val pages = file.length() / 4096
    RandomAccessFile(file, "rw").use { raf ->
      for (page in (pages - 20) until (pages - 10)) {
        raf.seek(page * 4096)
        raf.write(ByteArray(4096) { 0x5A })
      }
    }
    val seen = openDatabase(context, DatabaseRecovery(context), now = { 2_000L })
    try {
      runCatching { seen.openHelper.readableDatabase.query("SELECT text FROM memories").use { c -> while (c.moveToNext()) c.getString(0) } }
    } finally {
      seen.close()
    }
    val damaged = file.readBytes()
    assertTrue("manca il segno: ${names()}", corruptMarker(file).exists())
    val recovery = DatabaseRecovery(context)
    assertEquals(RecoveryKind.CORRUPTION_SEEN, recovery.notice.value?.kind)

    val fresh = openDatabase(context, recovery, now = { 3_000L })
    try {
      assertEquals(0L, fresh.openHelper.readableDatabase.query("SELECT COUNT(*) FROM memories").use { it.moveToFirst(); it.getLong(0) })
      assertNotNull("il database nuovo non si dice degradato", fresh.degradedReason)
    } finally {
      fresh.close()
    }
    assertTrue("il file rovinato non e' da parte intero: ${names()}", File(dir, "$PAMPAI_DB_NAME.broken-3000").readBytes().contentEquals(damaged))
    assertTrue("manca la copia grezza: ${names()}", names().any { it.contains("-grezza-3000") })
    assertFalse(corruptMarker(file).exists())
    assertEquals(RecoveryKind.RESET, recovery.notice.value?.kind)
  }

  /** Il lucchetto: un'apertura alla volta, e il file del lucchetto accanto al database. */
  @Test
  fun `il lucchetto lascia lavorare uno alla volta`() {
    val inside = AtomicInteger()
    val most = AtomicInteger()
    val start = CountDownLatch(1)
    val workers = (1..4).map {
      thread {
        start.await()
        DatabaseLock.withLock(file) {
          most.accumulateAndGet(inside.incrementAndGet(), ::maxOf)
          Thread.sleep(30)
          inside.decrementAndGet()
        }
      }
    }
    start.countDown()
    workers.forEach { it.join() }

    assertEquals(1, most.get())
    assertTrue(names().toString(), File(dir, "$PAMPAI_DB_NAME.lock").exists())
  }

  /** Una copia grezza con gli stessi byte non si rifa': un avvio che fallisce a ogni «Riprova» non riempie il disco. */
  @Test
  fun `copia grezza con gli stessi byte - non si rifa'`() {
    file.writeBytes("un database inventato che SQLite non apre".toByteArray())
    File(file.path + "-wal").writeBytes("il suo WAL inventato".toByteArray())

    val first = rawCopy(file, 6, 1_000L)
    val second = rawCopy(file, 6, 2_000L)
    File(file.path + "-wal").appendText(" (cambiato)")
    val third = rawCopy(file, 6, 3_000L)

    assertEquals("$PAMPAI_DB_NAME.v6-grezza-1000", first.name)
    assertEquals(first, second)
    assertEquals("$PAMPAI_DB_NAME.v6-grezza-3000", third.name)
    assertEquals(2, names().count { Regex("""${Regex.escape(PAMPAI_DB_NAME)}\.v6-grezza-\d+""").matches(it) })
  }

  /** Un nome temporaneo con un giornale rimasto accanto non si usa: la copia non erediterebbe quel giornale. */
  @Test
  fun `un nome temporaneo con un resto accanto si salta`() {
    File(dir, "$PAMPAI_DB_NAME.v6-backup.0.tmp-journal").writeText("giornale rimasto (inventato)")

    val first = exclusiveTemp(dir, "$PAMPAI_DB_NAME.v6-backup.")
    val second = exclusiveTemp(dir, "$PAMPAI_DB_NAME.v6-backup.")

    assertEquals("$PAMPAI_DB_NAME.v6-backup.1.tmp", first.name)
    assertEquals("$PAMPAI_DB_NAME.v6-backup.2.tmp", second.name)
  }
}
