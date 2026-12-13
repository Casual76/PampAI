package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.MatrixCursor
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.di.WalTestBytes.FRAME
import dev.pampa.pampai.core.assistant.di.WalTestBytes.frame
import dev.pampa.pampai.core.assistant.di.WalTestBytes.mainHeader
import dev.pampa.pampai.core.assistant.di.WalTestBytes.shm
import dev.pampa.pampai.core.assistant.di.WalTestBytes.walHeader
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.io.IOException
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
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
 * Giro 3 della `.6b2` (verifica della correzione D-G1, rilievi 1 e 2) · Le regole della guardia del WAL una per una, su file
 * fatti a mano ([WalTestBytes]):
 *
 * - le due regole dei frame, **separate**: il sale dell'intestazione (un frame solo basta) e il sale ripetuto (quando
 *   l'intestazione ha perso anche il sale). Togliendone una cade almeno una prova;
 * - il WAL piu' corto di un frame, e quello troncato a meta' di un frame;
 * - la memoria condivisa (`-shm`) con le due copie diverse, col checksum sbagliato o non inizializzata;
 * - il `TRUNCATE` dopo l'apertura: non su un WAL valido, niente danni se e' occupato o se fallisce, e **niente `TRUNCATE`**
 *   (ma la copia grezza) se nel file ci sono frame col sale.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WalGuardRulesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!
  private val wal: File get() = File(file.path + "-wal")
  private val shmFile: File get() = File(file.path + "-shm")

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length})", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  /** I file: il principale (solo l'intestazione), il `-wal` coi suoi byte, e il `-shm` se c'e'. */
  private fun files(walBytes: ByteArray, shmBytes: ByteArray? = shm(mxFrame = 0)) {
    file.writeBytes(mainHeader())
    wal.writeBytes(walBytes)
    if (shmBytes != null) shmFile.writeBytes(shmBytes) else shmFile.delete()
  }

  private fun bytesOf(vararg parts: ByteArray): ByteArray = parts.fold(ByteArray(0)) { all, part -> all + part }

  /** Un frame di byte a caso, come i blocchi del file del Tab: nessun sale vero. */
  private fun noise(seed: Int): ByteArray = Random(seed).nextBytes(FRAME)

  /** Il sale di una generazione inventata. */
  private val salt1 = 0x5A17_0001
  private val salt2 = 0x5A17_0002

  // --- le due regole dei frame -------------------------------------------------------------------------

  /** Solo la regola del sale dell'intestazione: un frame solo, col sale dei byte 16–23, e il `-shm` che dice zero. */
  @Test
  fun `un frame solo col sale dell'intestazione - ferma`() {
    files(bytesOf(walHeader(salt1, salt2), frame(salt1, salt2), noise(1)))
    assertEquals(0, shmFrameCount(file))
    assertTrue(hasSaltedFrames(wal, FRAME.toLong()))
    assertFalse("un frame vero passa", walHasNothingToLose(file))
  }

  /**
   * Solo la regola del sale ripetuto: i primi 4096 byte a zero (l'intestazione ha perso anche il sale, e il primo frame la sua
   * intestazione), poi due frame veri della stessa generazione. Il `-shm` dice zero.
   */
  @Test
  fun `intestazione rovinata col suo sale - ferma`() {
    val bytes = bytesOf(walHeader(salt1, salt2), frame(salt1, salt2, page = 1), frame(salt1, salt2, page = 2), frame(salt1, salt2, page = 3))
    ByteArray(4096).copyInto(bytes, 0)
    files(bytes)
    assertEquals(0, shmFrameCount(file))
    assertTrue(hasSaltedFrames(wal, FRAME.toLong()))
    assertFalse("i frame della stessa generazione passano", walHasNothingToLose(file))
  }

  /** Il file del Tab, in piccolo: intestazione senza firma, frame di byte a caso, `-shm` a zero. Passa. */
  @Test
  fun `frame a caso senza sale - passa`() {
    files(bytesOf(walHeader(salt1, salt2), noise(1), noise(2), noise(3)))
    assertFalse(hasSaltedFrames(wal, FRAME.toLong()))
    assertTrue(walHasNothingToLose(file))
  }

  // --- WAL corti ----------------------------------------------------------------------------------------

  /** Piu' corto di un frame intero: niente che SQLite possa applicare, passa anche senza `-shm`. */
  @Test
  fun `WAL piu' corto di un frame - passa`() {
    files(bytesOf(walHeader(salt1, salt2), frame(salt1, salt2).copyOf(FRAME - 1)), shmBytes = null)
    assertTrue(walHasNothingToLose(file))
  }

  /** Troncato a meta' del secondo frame: il primo, intero e col sale, ferma; un mezzo frame col sale non si conta. */
  @Test
  fun `WAL troncato a meta' di un frame`() {
    files(bytesOf(walHeader(salt1, salt2), frame(salt1, salt2), frame(salt1, salt2).copyOf(FRAME / 2)))
    assertFalse("il frame intero col sale ferma", walHasNothingToLose(file))
    files(bytesOf(walHeader(salt1, salt2), noise(1), frame(salt1, salt2).copyOf(FRAME / 2)))
    assertTrue("il mezzo frame non si legge", walHasNothingToLose(file))
  }

  // --- la memoria condivisa ----------------------------------------------------------------------------

  /** Il `-shm` che non torna vale «da proteggere», anche col file del Tab (che con un `-shm` buono passa). */
  @Test
  fun `shm che non torna - ferma`() {
    val tab = bytesOf(walHeader(salt1, salt2), noise(1), noise(2), noise(3))
    files(tab, shm(mxFrame = 0))
    assertEquals(0, shmFrameCount(file))
    assertTrue("controllo: col -shm buono passa", walHasNothingToLose(file))
    for ((label, bytes) in listOf(
      "le due copie diverse" to shm(mxFrame = 0, sameCopies = false),
      "il checksum sbagliato" to shm(mxFrame = 0, goodChecksum = false),
      "non inizializzata" to shm(mxFrame = 0, initialized = false),
      "troppo corta" to shm(mxFrame = 0).copyOf(95),
    )) {
      files(tab, bytes)
      assertNull("$label: il -shm non dice niente", shmFrameCount(file))
      assertFalse("$label: passa", walHasNothingToLose(file))
    }
    files(tab, shm(mxFrame = 3))
    assertEquals(3, shmFrameCount(file))
    assertFalse("un -shm con frame ferma", walHasNothingToLose(file))
  }

  // --- il TRUNCATE dopo l'apertura -----------------------------------------------------------------------

  /** Un database finto che risponde al punto di controllo con [busy] (o lancia [error]) e conta le domande. */
  private fun fakeDb(busy: Int = 0, error: Exception? = null): SupportSQLiteDatabase = mockk(relaxed = true) {
    every { pageSize } returns WalTestBytes.PAGE.toLong()
    every { version } returns 15
    every { query(any<String>()) } answers {
      if (error != null) throw error
      MatrixCursor(arrayOf("busy", "log", "checkpointed")).apply { addRow(arrayOf<Any>(busy, 0, 0)) }
    }
  }

  private fun rawCopies(): List<String> = dir.list().orEmpty().filter { Regex("""${Regex.escape(PAMPAI_DB_NAME)}\.v(\d+|x)-grezza-\d+(-\d+)?""").matches(it) }

  /** Rilievo 1 · Frame col sale dietro un'intestazione da buttare: niente `TRUNCATE`, la copia grezza col `-wal` di adesso. */
  @Test
  fun `frame col sale dopo l'apertura - niente TRUNCATE`() {
    val bytes = bytesOf(walHeader(salt1, salt2), frame(salt1, salt2), noise(1))
    files(bytes)
    val db = fakeDb()

    assertFalse(settleWalAfterOpen(file, db, now = 1_000L))

    verify(exactly = 0) { db.query(any<String>()) }
    assertArrayEquals("il -wal resta com'era", bytes, wal.readBytes())
    val raw = rawCopies().singleOrNull()
    assertNotNull("manca la copia grezza: ${dir.list()?.toList()}", raw)
    assertArrayEquals("la copia grezza ha il -wal", bytes, File(dir, "$raw-wal").readBytes())
    // Al prossimo avvio la guardia si ferma, e riusa la stessa copia.
    val stop = guardWalBeforeRead(file, now = 2_000L)
    assertNotNull("la guardia del prossimo avvio non si ferma", stop)
    assertEquals(listOf(raw), rawCopies())
  }

  /** Rilievo 1 · Se la copia grezza non riesce, niente `TRUNCATE` lo stesso, e l'apertura va avanti (nessun errore). */
  @Test
  fun `copia grezza fallita - niente TRUNCATE`() {
    files(bytesOf(walHeader(salt1, salt2), frame(salt1, salt2)))
    val db = fakeDb()
    val failing = object : DatabaseFiles {
      override fun rename(from: File, to: File) = from.renameTo(to)
      override fun copy(from: File, to: File) = throw IOException("disco pieno inventato")
      override fun delete(file: File) = file.delete()
    }

    assertFalse(settleWalAfterOpen(file, db, now = 1_000L, files = failing))

    verify(exactly = 0) { db.query(any<String>()) }
    assertTrue(rawCopies().isEmpty())
  }

  /** Il file del Tab: il punto di controllo si chiede, una volta. */
  @Test
  fun `file del Tab - TRUNCATE chiesto`() {
    files(bytesOf(walHeader(salt1, salt2), noise(1), noise(2)))
    val db = fakeDb()

    settleWalAfterOpen(file, db, now = 1_000L)

    verify(exactly = 1) { db.query("PRAGMA wal_checkpoint(TRUNCATE)") }
    assertTrue("nessuna copia grezza per il file del Tab", rawCopies().isEmpty())
  }

  /** Occupato, o un errore: falso, nessuna eccezione, il `-wal` com'era. */
  @Test
  fun `TRUNCATE occupato o fallito - niente danni`() {
    val bytes = bytesOf(walHeader(salt1, salt2), noise(1), noise(2))
    files(bytes)
    assertFalse("occupato", settleWalAfterOpen(file, fakeDb(busy = 1), now = 1_000L))
    assertArrayEquals(bytes, wal.readBytes())
    assertFalse("errore", settleWalAfterOpen(file, fakeDb(error = IllegalStateException("inventato")), now = 1_000L))
    assertArrayEquals(bytes, wal.readBytes())
  }

  /** Un WAL valido con frame confermati (Room vero, processo «ucciso» prima del punto di controllo): non si tocca. */
  @Test
  fun `WAL valido - nessun TRUNCATE`() {
    val database = Room.databaseBuilder(context, PampaiDatabase::class.java, PAMPAI_DB_NAME).build()
    try {
      val db = database.openHelper.writableDatabase
      db.execSQL("INSERT INTO memories (text, createdAtMillis, sourceConversationId, pinned) VALUES ('Ricordo inventato nel WAL', 2000, NULL, 0)")
      val before = wal.readBytes()
      assertTrue("precondizione: frame nel WAL", before.size > 32 + FRAME)
      assertEquals(WalHeaderCheck.Ok, checkWalFileHeader(wal, db.pageSize.toInt()))

      assertFalse(settleWalAfterOpen(file, db, now = 1_000L))

      assertArrayEquals("il WAL valido non si tocca", before, wal.readBytes())
      assertEquals(1, db.query("SELECT COUNT(*) FROM memories").use { it.moveToFirst(); it.getInt(0) })
    } finally {
      database.close()
    }
  }

  /** Nota 7 · Un `-wal` grande di byte a caso (16 MiB, 4.096 posti di frame): si legge senza esplodere, e passa. */
  @Test
  fun `WAL grande di byte a caso`() {
    file.writeBytes(mainHeader())
    shmFile.writeBytes(shm(mxFrame = 0))
    val random = Random(7)
    java.io.RandomAccessFile(wal, "rw").use { raf ->
      raf.write(walHeader(salt1, salt2))
      val block = ByteArray(FRAME * 64)
      repeat(64) { random.nextBytes(block); raf.write(block) }
    }
    assertFalse(hasSaltedFrames(wal, FRAME.toLong()))
    assertTrue(walHasNothingToLose(file))
  }
}
