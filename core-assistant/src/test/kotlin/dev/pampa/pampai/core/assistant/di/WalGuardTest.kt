package dev.pampa.pampai.core.assistant.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Quarto giro della F12.pampai.1a (terza verifica di Sol, B1): un WAL sospetto o rovinato deve
 * sempre fermare Room prima di ogni apertura o uscita veloce, anche alla versione corrente (v7),
 * anche se la copia grezza fallisce e anche quando la firma del WAL e' intatta ma il checksum
 * dell'intestazione e' danneggiato. Un errore di I/O leggendo il WAL e' una fermata riprovabile.
 *
 * Tutte le prove attraversano [openDatabase] su file veri (Robolectric, SQLite vero) con righe
 * inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WalGuardTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!

  private val noop6To7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) = Unit
  }

  private class FailingCopyFiles : DatabaseFiles {
    override fun rename(from: File, to: File): Boolean = from.renameTo(to)

    override fun copy(from: File, to: File) = throw IOException("disco pieno nella grezza (inventato)")

    override fun delete(file: File): Boolean = file.delete()
  }

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  private fun group(): Map<String, ByteArray> =
    listOf("", "-wal", "-journal").mapNotNull { suffix -> File(file.path + suffix).takeIf { it.exists() }?.let { suffix to it.readBytes() } }.toMap()

  private fun assertSameGroup(before: Map<String, ByteArray>, label: String) {
    val after = group()
    assertEquals("$label: i file del gruppo sono cambiati (cartella: ${names()})", before.keys, after.keys)
    before.forEach { (suffix, bytes) -> assertTrue("$label: $PAMPAI_DB_NAME$suffix ha cambiato byte", bytes.contentEquals(after.getValue(suffix))) }
  }

  private fun rawCopy(version: Int): File? =
    names().firstOrNull { Regex("""${Regex.escape(PAMPAI_DB_NAME)}\.v$version-grezza-\d+(-\d+)?""").matches(it) }?.let { File(dir, it) }

  /**
   * Un archivio Room reale in modo WAL alla versione [version] nel file principale, con una riga
   * confermata nel file principale e un ricordo confermato **solo nel WAL**.
   */
  private fun roomWal(version: Int) {
    val source = Room.databaseBuilder(context, PampaiDatabase::class.java, "sorgente-b1.db").build()
    val origin = context.getDatabasePath("sorgente-b1.db")
    try {
      val db = source.openHelper.writableDatabase
      assertEquals("wal", db.query("PRAGMA journal_mode").use { it.moveToFirst(); it.getString(0) }.lowercase())
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (1, 'Chat confermata inventata', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, NULL)",
      )
      if (version != PAMPAI_DB_VERSION) {
        db.execSQL("PRAGMA user_version = $version")
      }
      db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
      db.execSQL("INSERT INTO memories (text, createdAtMillis, sourceConversationId, pinned) VALUES ('Ricordo inventato solo nel WAL', 2000, 1, 0)")
      assertTrue("precondizione: WAL vuoto", File(origin.path + "-wal").length() >= 32L)
      listOf("", "-wal").forEach { suffix -> File(origin.path + suffix).copyTo(File(file.path + suffix), overwrite = true) }
    } finally {
      source.close()
    }
    SQLITE_SUFFIXES.forEach { File(origin.path + it).delete() }
    // Giro 3 della .6b2 (verifica del D-G1, rilievo 2): una memoria condivisa che dice zero frame (vecchia, o rifatta come sul
    // Tab). Senza, ogni fermata qui scattava gia' per il `-shm` che manca; cosi' si ferma per i frame veri.
    File(file.path + "-shm").writeBytes(WalTestBytes.shm(mxFrame = 0))
    assertEquals("precondizione: versione nel file principale", version, readHeaderVersion(file))
  }

  /**
   * Giro 3 (verifica del D-G1, rilievo 2) · Il motivo giusto: il `-shm` c'e' e dice zero frame, quindi la guardia si ferma per
   * i frame del ricordo, che hanno il sale dell'intestazione.
   */
  private fun assertStopsForTheFrames() {
    assertEquals("il -shm c'e' e dice zero frame", 0, shmFrameCount(file))
    assertTrue("i frame veri hanno il sale", hasSaltedFrames(File(file.path + "-wal"), 24L + 4096))
    assertFalse("niente da perdere?", walHasNothingToLose(file))
  }

  @Test
  fun `v6 con magic WAL rovinato - ferma Room e fa grezza`() {
    roomWal(version = 6)
    RandomAccessFile(File(file.path + "-wal"), "rw").use { it.write(byteArrayOf(0x42, 0x42, 0x42, 0x42)) }
    assertStopsForTheFrames()
    val before = group()

    val error = runCatching {
      openDatabase(context, DatabaseRecovery(context), now = { 1_000L }, migrations = arrayOf(noop6To7)).close()
    }.exceptionOrNull()

    assertTrue("Room non si e' fermato con CORRUPT: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    assertSameGroup(before, "v6 magic WAL rovinato")
    assertEquals("la versione e' cambiata: Room ha migrato", 6, readHeaderVersion(file))
    val raw = rawCopy(6)
    assertNotNull("manca la copia grezza: ${names()}", raw)
    assertTrue(raw!!.readBytes().contentEquals(before.getValue("")))
    assertTrue(File(raw.path + "-wal").readBytes().contentEquals(before.getValue("-wal")))
  }

  @Test
  fun `v6 con WAL rovinato e grezza fallita - ferma comunque`() {
    roomWal(version = 6)
    RandomAccessFile(File(file.path + "-wal"), "rw").use { it.write(byteArrayOf(0x42, 0x42, 0x42, 0x42)) }
    assertStopsForTheFrames()
    val before = group()

    val error = runCatching {
      openDatabase(context, DatabaseRecovery(context), files = FailingCopyFiles(), now = { 1_000L }, migrations = arrayOf(noop6To7)).close()
    }.exceptionOrNull()

    assertTrue("con grezza fallita Room non si e' fermato con CORRUPT: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    assertSameGroup(before, "v6 grezza fallita")
    assertEquals("la versione e' cambiata: Room ha migrato", 6, readHeaderVersion(file))
  }

  @Test
  fun `v7 con magic WAL rovinato - ferma Room e fa grezza`() {
    roomWal(version = PAMPAI_DB_VERSION)
    RandomAccessFile(File(file.path + "-wal"), "rw").use { it.write(byteArrayOf(0x42, 0x42, 0x42, 0x42)) }
    assertStopsForTheFrames()
    val before = group()

    val error = runCatching {
      openDatabase(context, DatabaseRecovery(context), now = { 1_000L }).close()
    }.exceptionOrNull()

    assertTrue("su v7 corrente Room non si e' fermato con CORRUPT: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    assertSameGroup(before, "v7 magic WAL rovinato")
    val raw = rawCopy(PAMPAI_DB_VERSION)
    assertNotNull("manca la copia grezza: ${names()}", raw)
    assertTrue(raw!!.readBytes().contentEquals(before.getValue("")))
    assertTrue(File(raw.path + "-wal").readBytes().contentEquals(before.getValue("-wal")))
  }

  @Test
  fun `WAL magic intatto e checksum rovinato - ferma Room`() {
    roomWal(version = 6)
    val wal = File(file.path + "-wal")
    RandomAccessFile(wal, "rw").use { raf ->
      raf.seek(24)
      val checksum = ByteArray(8).also { raf.readFully(it) }
      for (i in checksum.indices) checksum[i] = (checksum[i].toInt() xor 0xFF).toByte()
      raf.seek(24)
      raf.write(checksum)
    }
    assertStopsForTheFrames()
    val before = group()

    val error = runCatching {
      openDatabase(context, DatabaseRecovery(context), now = { 1_000L }, migrations = arrayOf(noop6To7)).close()
    }.exceptionOrNull()

    assertTrue("con checksum WAL danneggiato Room non si e' fermato con CORRUPT: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    assertSameGroup(before, "checksum WAL rovinato")
    assertEquals("la versione e' cambiata: Room ha migrato", 6, readHeaderVersion(file))
  }

  @Test
  fun `errore I-O leggendo il WAL - fermata riprovabile`() {
    roomWal(version = PAMPAI_DB_VERSION)
    // Una cartella al posto del file -wal provoca IOException in lettura senza essere corruzione SQLite.
    val wal = File(file.path + "-wal")
    assertTrue(wal.delete())
    assertTrue(wal.mkdirs())

    val error = runCatching {
      openDatabase(context, DatabaseRecovery(context), now = { 1_000L }).close()
    }.exceptionOrNull()

    assertTrue("Room doveva fermarsi con errore riprovabile: $error", error is DatabaseUnavailableException)
    val problem = (error as DatabaseUnavailableException).problem
    assertFalse("un errore di I/O leggendo il WAL offre Ricomincia ($problem)", problem.freshStartOffered)
    assertTrue(wal.isDirectory)
  }

  @Test
  fun `checkWalHeader su WAL reale SQLite - Ok`() {
    roomWal(version = PAMPAI_DB_VERSION)

    assertEquals(WalHeaderCheck.Ok, checkWalHeader(file))
  }

  @Test
  fun `checkWalHeader distingue IoError e vari casi Damaged`() {
    roomWal(version = PAMPAI_DB_VERSION)
    val wal = File(file.path + "-wal")
    val validWal = wal.readBytes()

    // Versione formato WAL sbagliata (byte 4-7)
    val badVersion = validWal.copyOf().also { it[7] = (it[7].toInt() xor 1).toByte() }
    wal.writeBytes(badVersion)
    assertTrue(checkWalHeader(file) is WalHeaderCheck.Damaged)

    // Dimensione pagina WAL diversa dal principale (byte 8-11)
    val badPageSize = validWal.copyOf().also { it[10] = (it[10].toInt() xor 0x10).toByte() }
    wal.writeBytes(badPageSize)
    assertTrue(checkWalHeader(file) is WalHeaderCheck.Damaged)

    // Ripristinato: torna Ok
    wal.writeBytes(validWal)
    assertEquals(WalHeaderCheck.Ok, checkWalHeader(file))

    // Errore di I/O (cartella al posto del file -wal): IoError, non Damaged
    assertTrue(wal.delete())
    assertTrue(wal.mkdirs())
    assertTrue(checkWalHeader(file) is WalHeaderCheck.IoError)
  }

  @Test
  fun `corrupt marker e WAL rovinato - ferma e fa grezza`() {
    roomWal(version = PAMPAI_DB_VERSION)
    RandomAccessFile(File(file.path + "-wal"), "rw").use { it.write(byteArrayOf(0x42, 0x42, 0x42, 0x42)) }
    assertStopsForTheFrames()
    val before = group()
    val marker = corruptMarker(file)
    marker.writeText("1000\n")
    val recovery = DatabaseRecovery(context)
    recovery.report(RecoveryNotice(1_000L, "", "pagina rovinata inventata", RecoveryKind.CORRUPTION_SEEN, archive = PAMPAI_DB_NAME))

    val error = runCatching {
      openDatabase(context, recovery, now = { 2_000L }).close()
    }.exceptionOrNull()

    assertTrue("con .corrupt e WAL rovinato Room non si e' fermato con CORRUPT: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    assertTrue("il marcatore .corrupt e' stato tolto prima della guardia WAL", marker.exists())
    assertEquals("l'avviso CORRUPTION_SEEN e' stato tolto prima della guardia WAL", RecoveryKind.CORRUPTION_SEEN, recovery.notice.value?.kind)
    assertSameGroup(before, ".corrupt + WAL rovinato")
    val raw = rawCopy(PAMPAI_DB_VERSION)
    assertNotNull("manca la copia grezza con .corrupt e WAL rovinato: ${names()}", raw)
    assertTrue(raw!!.readBytes().contentEquals(before.getValue("")))
    assertTrue(File(raw.path + "-wal").readBytes().contentEquals(before.getValue("-wal")))
  }

  @Test
  fun `checkWalHeader big-endian e pagina 65536`() {
    val dbBytes = ByteArray(100)
    "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(dbBytes, 0)
    // pageSize = 1 nel file SQLite significa 65536 byte.
    dbBytes[16] = 0
    dbBytes[17] = 1
    dbBytes[18] = 2
    dbBytes[19] = 2
    file.writeBytes(dbBytes)

    fun putIntBE(buf: ByteArray, off: Int, v: Int) {
      buf[off] = (v ushr 24).toByte()
      buf[off + 1] = (v ushr 16).toByte()
      buf[off + 2] = (v ushr 8).toByte()
      buf[off + 3] = v.toByte()
    }
    val walBytes = ByteArray(32)
    putIntBE(walBytes, 0, 0x377f0683) // big-endian checksums
    putIntBE(walBytes, 4, 3007000)
    putIntBE(walBytes, 8, 65536)
    putIntBE(walBytes, 12, 1)
    putIntBE(walBytes, 16, 0x11223344)
    putIntBE(walBytes, 20, 0x55667788)
    var s0 = 0
    var s1 = 0
    for (i in 0 until 24 step 8) {
      val x0 = ((walBytes[i].toInt() and 0xFF) shl 24) or ((walBytes[i + 1].toInt() and 0xFF) shl 16) or ((walBytes[i + 2].toInt() and 0xFF) shl 8) or (walBytes[i + 3].toInt() and 0xFF)
      val x1 = ((walBytes[i + 4].toInt() and 0xFF) shl 24) or ((walBytes[i + 5].toInt() and 0xFF) shl 16) or ((walBytes[i + 6].toInt() and 0xFF) shl 8) or (walBytes[i + 7].toInt() and 0xFF)
      s0 += x0 + s1
      s1 += x1 + s0
    }
    putIntBE(walBytes, 24, s0)
    putIntBE(walBytes, 28, s1)

    val wal = File(file.path + "-wal")
    wal.writeBytes(walBytes)
    assertEquals(WalHeaderCheck.Ok, checkWalHeader(file))

    walBytes[31] = (walBytes[31].toInt() xor 1).toByte()
    wal.writeBytes(walBytes)
    assertTrue(checkWalHeader(file) is WalHeaderCheck.Damaged)
  }

  @Test
  fun `corrupt marker e WAL orfano - ORPHAN_SIDES`() {
    File(file.path + "-wal").writeBytes(byteArrayOf(1, 2, 3, 4))
    val marker = corruptMarker(file)
    marker.writeText("1000\n")
    val recovery = DatabaseRecovery(context)
    recovery.report(RecoveryNotice(1_000L, "", "pagina rovinata inventata", RecoveryKind.CORRUPTION_SEEN, archive = PAMPAI_DB_NAME))

    val error = runCatching {
      openDatabase(context, recovery, now = { 2_000L }).close()
    }.exceptionOrNull()

    assertTrue("atteso ORPHAN_SIDES: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.ORPHAN_SIDES)
    assertTrue("il marcatore .corrupt e' stato cancellato con WAL orfano", marker.exists())
    assertEquals("l'avviso CORRUPTION_SEEN e' stato tolto con WAL orfano", RecoveryKind.CORRUPTION_SEEN, recovery.notice.value?.kind)
  }
}
