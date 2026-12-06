package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import java.io.File
import kotlin.random.Random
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
 * Il registro delle copie (secondo giro della F12.pampai.1a, Sol N7 e N8): la rotazione e il riuso
 * guardano solo le copie controllate del registro; le copie grezze, quelle di prima e quelle illeggibili
 * non si toccano e non occupano posti; un registro che non si legge ferma rotazione e riuso. E la
 * versione che non si legge con un WAL pieno: copia grezza e fermata. Tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CopyRegistryTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!
  private val registry: CopyRegistry get() = CopyRegistry(dir, PAMPAI_DB_NAME)
  private val day = 24L * 60 * 60 * 1000

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  private fun plain(target: File, version: Int, row: String = "ricordo inventato") {
    SQLiteDatabase.openOrCreateDatabase(target, null).use { db ->
      db.execSQL("CREATE TABLE IF NOT EXISTS ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      db.execSQL("INSERT INTO ricordi (testo) VALUES ('$row')")
      db.version = version
    }
  }

  private fun garbage(size: Int, seed: Int): ByteArray = Random(seed).nextBytes(size).also { it[0] = 0x42 }

  /**
   * Nel registro: una v4 e una v5 controllate (vecchie di 100 e 90 giorni), una grezza della v6 (80) e la
   * voce di una copia che non c'e' piu'; fuori dal registro una «v2» illeggibile. Dopo la copia della v6:
   * si toglie solo la v4 (non fra le due versioni piu' recenti, ne' v3 ne' v7, piu' vecchia di 30
   * giorni); la grezza e la v2 restano; la voce senza file esce dal registro.
   */
  @Test
  fun `rotazione - solo le controllate del registro`() {
    val now = 1_000 * day
    val v4 = File(dir, "$PAMPAI_DB_NAME.v4-backup").also { plain(it, 4) }
    val v5 = File(dir, "$PAMPAI_DB_NAME.v5-backup").also { plain(it, 5) }
    val raw = File(dir, "$PAMPAI_DB_NAME.v6-grezza-1").also { it.writeBytes(garbage(4096, 1)) }
    val stranger = File(dir, "$PAMPAI_DB_NAME.v2-backup").also { it.writeBytes(garbage(4096, 2)) }
    registry.write(
      listOf(
        CopyEntry(v4.name, 4, sha256(v4), verified = true, atMillis = now - 100 * day),
        CopyEntry(v5.name, 5, sha256(v5), verified = true, atMillis = now - 90 * day),
        CopyEntry(raw.name, 6, sha256(raw), verified = false, atMillis = now - 80 * day),
        CopyEntry("$PAMPAI_DB_NAME.v1-backup", 1, "0".repeat(64), verified = true, atMillis = now - 200 * day),
      ),
    )
    plain(file, 6)

    val result = backupBeforeMigration(file, targetVersion = 7, now = now)

    assertTrue("$result", result is BackupResult.Done)
    val copy = (result as BackupResult.Done).file
    assertFalse("la v4 fuori dalle due versioni recenti doveva uscire: ${names()}", v4.exists())
    assertTrue(v5.exists())
    assertTrue("la grezza e' stata toccata", raw.exists())
    assertTrue("una copia che il registro non conosce e' stata toccata", stranger.exists())
    val entries = registry.read()!!
    assertEquals(listOf(v5.name, raw.name, copy.name).sorted(), entries.map { it.name }.sorted())
    assertEquals(true, entries.first { it.name == copy.name }.verified)
    assertEquals(sha256(file), entries.first { it.name == copy.name }.sha256)
  }

  /** Un registro che non si legge: la copia si fa lo stesso, ma niente rotazione, niente riuso, e il registro resta com'era. */
  @Test
  fun `registro illeggibile - niente rotazione ne' riuso`() {
    val now = 1_000 * day
    val old = File(dir, "$PAMPAI_DB_NAME.v4-backup").also { plain(it, 4) }
    old.setLastModified(now - 100 * day)
    registry.file.writeText("una riga senza senso inventata\n")
    plain(file, 6)

    val first = backupBeforeMigration(file, targetVersion = 7, now = now)
    val second = backupBeforeMigration(file, targetVersion = 7, now = now + 1)

    assertTrue("$first", first is BackupResult.Done)
    assertTrue("una copia riusata senza registro: $second", second is BackupResult.Done)
    assertTrue(old.exists())
    assertNull(registry.read())
    assertEquals("una riga senza senso inventata\n", registry.file.readText())
  }

  /** Il riuso: solo una copia controllata del registro, coi byte ancora quelli annotati. */
  @Test
  fun `riuso - solo copia registrata e intatta`() {
    plain(file, 6)
    val first = backupBeforeMigration(file, targetVersion = 7, now = 1_000L) as BackupResult.Done
    assertEquals(BackupResult.AlreadyThere(first.file, 6), backupBeforeMigration(file, targetVersion = 7, now = 2_000L))

    // La copia cambia sul disco (un'altra app, un errore): non si riusa piu', se ne fa una nuova.
    first.file.appendBytes(ByteArray(10))
    val third = backupBeforeMigration(file, targetVersion = 7, now = 3_000L)

    assertTrue("$third", third is BackupResult.Done)
    assertTrue(sameBytes(file, (third as BackupResult.Done).file))
  }

  /**
   * La versione non si legge (SQLite non apre il file) e accanto c'e' un WAL non vuoto: una copia grezza
   * di tutti e due, annotata «grezza» nel registro, e la fermata. I file dell'archivio restano uguali.
   */
  @Test
  fun `versione ignota col WAL - grezza e fermata`() {
    val main = garbage(8192, 3)
    val wal = garbage(5000, 4)
    file.writeBytes(main)
    File(file.path + "-wal").writeBytes(wal)

    val result = backupBeforeMigration(file, targetVersion = 7, now = 4_000L)

    // «Rovinato» se SQLite lo dice, se no la causa vera: in tutti e due i casi una fermata che offre un archivio nuovo.
    assertTrue("$result", result is BackupResult.Stop && result.problem.freshStartOffered && result.problem != DatabaseProblem.ORPHAN_SIDES)
    val raw = (result as BackupResult.Stop).raw
    assertNotNull("manca la copia grezza: ${names()}", raw)
    assertTrue(raw!!.readBytes().contentEquals(main))
    assertTrue(File(raw.path + "-wal").readBytes().contentEquals(wal))
    assertTrue(file.readBytes().contentEquals(main))
    assertTrue(File(file.path + "-wal").readBytes().contentEquals(wal))
    assertEquals(listOf(false), registry.read()!!.map { it.verified })

    // Riprovare non lascia una copia grezza nuova a ogni giro.
    val again = backupBeforeMigration(file, targetVersion = 7, now = 5_000L) as BackupResult.Stop
    assertEquals(raw, again.raw)
  }
}
