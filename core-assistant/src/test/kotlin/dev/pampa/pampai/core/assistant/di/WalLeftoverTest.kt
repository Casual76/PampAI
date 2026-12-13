package dev.pampa.pampai.core.assistant.di

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import java.io.RandomAccessFile
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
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
 * D-G1 della `.6b2` (collaudo sul Galaxy Tab S9): dopo la migrazione 14 → 15, `FrameworkSQLiteOpenHelper` chiude e
 * riapre il database; sul SQLite di Samsung la chiusura lascia al posto del `-wal` un file che non e' un WAL (firma a
 * zero, sale e checksum di prima ai byte 16–31, dati casuali da 4096, 102 × 4096 byte) e la riapertura una memoria
 * condivisa nuova (`mxFrame` 0, sale a zero). SQLite lo ignora; la guardia del WAL invece fermava ogni avvio dopo.
 *
 * Qui lo stato del Tab si rifa' coi suoi byte (l'intestazione della memoria condivisa e' quella vera, presa dal Tab;
 * nel WAL i dati casuali sono di un `Random` con seme fisso, non quelli del Tab) e righe inventate. Le prime due prove
 * erano **rosse** prima della correzione (D-G1 nel report della `.6b2`): la prima si fermava su «firma WAL non
 * riconosciuta (0x0)», la seconda trovava dopo l'apertura il WAL senza firma ancora sul disco.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WalLeftoverTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!
  private val wal: File get() = File(file.path + "-wal")
  private val shm: File get() = File(file.path + "-shm")

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  /** Un archivio Room vero alla versione dell'app, in modo WAL, con una chat inventata tutta nel file principale. */
  private fun mainFileV15() {
    val source = Room.databaseBuilder(context, PampaiDatabase::class.java, "sorgente-g1.db").build()
    val origin = context.getDatabasePath("sorgente-g1.db")
    try {
      val db = source.openHelper.writableDatabase
      assertEquals("wal", db.query("PRAGMA journal_mode").use { it.moveToFirst(); it.getString(0) }.lowercase())
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (1, 'Chat del collaudo inventata', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, NULL)",
      )
      db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
      origin.copyTo(file, overwrite = true)
    } finally {
      source.close()
    }
    SQLITE_SUFFIXES.forEach { File(origin.path + it).delete() }
    assertEquals("precondizione: versione nel file principale", PAMPAI_DB_VERSION, readHeaderVersion(file))
  }

  /**
   * Un archivio Room vero alla versione dell'app con una chat nel file principale e un ricordo confermato **solo nel
   * WAL**: i file come li lascerebbe un processo ucciso, compresa la memoria condivisa (che dice quanti frame ha).
   */
  private fun withRealFrames() {
    val source = Room.databaseBuilder(context, PampaiDatabase::class.java, "sorgente-g1.db").build()
    val origin = context.getDatabasePath("sorgente-g1.db")
    try {
      val db = source.openHelper.writableDatabase
      db.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (1, 'Chat confermata inventata', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, NULL)",
      )
      db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
      db.execSQL("INSERT INTO memories (text, createdAtMillis, sourceConversationId, pinned) VALUES ('Ricordo inventato solo nel WAL', 2000, 1, 0)")
      assertTrue("precondizione: frame nel WAL", File(origin.path + "-wal").length() > 32L + 24 + 4096)
      listOf("", "-wal", "-shm").forEach { suffix -> File(origin.path + suffix).copyTo(File(file.path + suffix), overwrite = true) }
    } finally {
      source.close()
    }
    SQLITE_SUFFIXES.forEach { File(origin.path + it).delete() }
  }

  /** Il `-wal` del Tab: 102 × 4096 byte, firma a zero, sale e checksum di prima ai byte 16–31, dati casuali da 4096. */
  private fun tabWal(): ByteArray = ByteArray(102 * 4096).also { bytes ->
    hex(TAB_OLD_SALT_AND_CHECKSUM).copyInto(bytes, 16)
    val noise = Random(20261213).nextBytes(bytes.size - 4096)
    noise.copyInto(bytes, 4096)
  }

  /** La memoria condivisa del Tab dopo la sessione v15: i suoi primi 136 byte veri, il resto a zero (32 KiB). */
  private fun tabShm(): ByteArray = ByteArray(32_768).also { hex(TAB_SHM_HEAD).copyInto(it, 0) }

  /** Lo stato del Tab al primo avvio dopo `force-stop`. */
  private fun tabState() {
    mainFileV15()
    wal.writeBytes(tabWal())
    shm.writeBytes(tabShm())
  }

  private fun chatTitle(database: PampaiDatabase): String? =
    database.openHelper.readableDatabase.query("SELECT title FROM conversations WHERE id = 1").use { if (it.moveToFirst()) it.getString(0) else null }

  /** Il WAL sul disco in questo momento (quello che troverebbe il prossimo avvio dopo un `force-stop`) e' vuoto o valido. */
  private fun assertWalCleanOnDisk(label: String) {
    val length = wal.takeIf { it.exists() }?.length() ?: 0L
    assertTrue("$label: sul disco resta un WAL senza firma valida ($length byte, ${checkWalHeader(file)})", length == 0L || checkWalHeader(file) == WalHeaderCheck.Ok)
  }

  @Test
  fun `D-G1 - il WAL del Tab non ferma l'avvio`() {
    tabState()

    val database = openDatabase(context, DatabaseRecovery(context), now = { 1_000L })
    try {
      assertEquals("le righe del file principale ci sono tutte", "Chat del collaudo inventata", chatTitle(database))
    } finally {
      database.close()
    }
  }

  @Test
  fun `D-G1 - dopo l'apertura il WAL e' pulito`() {
    tabState()

    val database = openDatabase(context, DatabaseRecovery(context), now = { 1_000L })
    val atKill: Map<String, ByteArray>
    try {
      assertWalCleanOnDisk("subito dopo l'apertura")
      // Un `force-stop` adesso: i file come sono sul disco, senza la chiusura.
      atKill = listOf("", "-wal", "-shm").mapNotNull { suffix -> File(file.path + suffix).takeIf { it.exists() }?.let { suffix to it.readBytes() } }.toMap()
    } finally {
      database.close()
    }
    SQLITE_SUFFIXES.forEach { File(file.path + it).delete() }
    atKill.forEach { (suffix, bytes) -> File(file.path + suffix).writeBytes(bytes) }

    val again = openDatabase(context, DatabaseRecovery(context), now = { 2_000L })
    try {
      assertEquals("Chat del collaudo inventata", chatTitle(again))
    } finally {
      again.close()
    }
  }

  @Test
  fun `D-G1 - frame veri - ferma`() {
    withRealFrames()
    // La firma a zero come sul Tab, e una memoria condivisa che dice zero frame (vecchia o di un'altra sessione):
    // i frame col sale dell'intestazione ci sono, e la guardia li protegge.
    RandomAccessFile(wal, "rw").use { it.write(ByteArray(16)) }
    shm.writeBytes(tabShm())
    val before = listOf("", "-wal").associateWith { File(file.path + it).readBytes() }

    val error = runCatching { openDatabase(context, DatabaseRecovery(context), now = { 1_000L }).close() }.exceptionOrNull()

    assertTrue("un WAL con frame veri non ha fermato Room: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
    before.forEach { (suffix, bytes) -> assertArrayEquals("$PAMPAI_DB_NAME$suffix ha cambiato byte", bytes, File(file.path + suffix).readBytes()) }
    val raw = names().firstOrNull { Regex("""${Regex.escape(PAMPAI_DB_NAME)}\.v$PAMPAI_DB_VERSION-grezza-\d+(-\d+)?""").matches(it) }
    assertNotNull("manca la copia grezza: ${names()}", raw)
    assertArrayEquals(before.getValue("-wal"), File(dir, "$raw-wal").readBytes())
  }

  @Test
  fun `D-G1 - shm con frame - ferma`() {
    mainFileV15()
    wal.writeBytes(tabWal())
    shm.writeBytes(ByteArray(32_768).also { shmHeader(mxFrame = 3).let { head -> head.copyInto(it, 0); head.copyInto(it, 48) } })

    val error = runCatching { openDatabase(context, DatabaseRecovery(context), now = { 1_000L }).close() }.exceptionOrNull()

    assertTrue("con mxFrame 3 Room non si e' fermato: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
  }

  @Test
  fun `D-G1 - senza shm - ferma`() {
    mainFileV15()
    wal.writeBytes(tabWal())

    val error = runCatching { openDatabase(context, DatabaseRecovery(context), now = { 1_000L }).close() }.exceptionOrNull()

    assertTrue("senza -shm Room non si e' fermato: $error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.CORRUPT)
  }

  @Test
  fun `D-G1 - riga del collaudo`() {
    tabState()

    val line = databaseFilesFacts(file, shmCounters = true)

    assertTrue(line, line.contains("-wal 417792 B"))
    assertTrue(line, line.contains("intestazione=" + "00".repeat(16) + TAB_OLD_SALT_AND_CHECKSUM))
    assertTrue(line, line.contains("mxFrame=0"))
    assertFalse("la riga porta il contenuto: $line", line.contains("Chat del collaudo"))
    assertFalse("senza contatori la riga legge il -shm: $line", databaseFilesFacts(file, shmCounters = false).contains("mxFrame"))
  }

  @Test
  fun `D-G1 - shm come quella del Tab`() {
    assertArrayEquals(hex(TAB_SHM_HEAD).copyOfRange(0, 48), shmHeader(mxFrame = 0))
  }

  /**
   * L'intestazione della memoria condivisa come la scrive SQLite (`WalIndexHdr`, 48 byte, ordine dei byte del
   * telefono), col checksum dei primi 40 byte.
   */
  private fun shmHeader(mxFrame: Int): ByteArray {
    val head = ByteArray(48)
    fun putLE(offset: Int, value: Int) {
      for (i in 0 until 4) head[offset + i] = (value ushr (8 * i)).toByte()
    }
    putLE(0, 3007000)
    head[12] = 1
    putLE(16, mxFrame)
    var s1 = 0
    var s2 = 0
    for (offset in 0 until 40 step 8) {
      s1 += le(head, offset) + s2
      s2 += le(head, offset + 4) + s1
    }
    putLE(40, s1)
    putLE(44, s2)
    return head
  }

  private fun le(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8) or ((bytes[offset + 2].toInt() and 0xFF) shl 16) or ((bytes[offset + 3].toInt() and 0xFF) shl 24)

  private fun hex(text: String): ByteArray = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

  private companion object {
    /** I byte 16–31 del `-wal` del Tab (`db\dopo\pampai.db-wal`): sale e checksum del WAL v14 di prima. */
    const val TAB_OLD_SALT_AND_CHECKSUM = "8adbb26638605a8b3d99de9d82dc167a"

    /** I primi 136 byte del `-shm` del Tab (`db\dopo\pampai.db-shm`): le due intestazioni e i segni dei lettori. */
    const val TAB_SHM_HEAD =
      "18e22d00000000000000000001000000000000000000000000000000000000000000000000000000380718063593db09" +
        "18e22d00000000000000000001000000000000000000000000000000000000000000000000000000380718063593db09" +
        "0000000000000000ffffffffffffffffffffffffffffffff00000000000000000000000000000000"
  }
}
