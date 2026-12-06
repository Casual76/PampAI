package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import dev.pampa.pampai.core.assistant.startup.DatabaseStartupStep
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Provider
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il secondo giro di correzioni della F12.pampai.1a (la verifica di Sol, `revisioni/F1a-verifica-sol.md`,
 * e il brief `F1a-correzioni-2.md`): **PampAI non rinomina, non sposta, non tronca e non cancella mai in
 * automatico i file del database** (il file e i suoi `-wal` e `-journal`; la `-shm` e' la memoria
 * condivisa che SQLite ricostruisce a ogni apertura e non ha dati). Fa solo copie, aperture e fermate
 * che si possono riprovare.
 *
 * Una prova per ramo, su file veri (Robolectric, SQLite vero), rossa sul codice di `910cc27`. Usano solo
 * le firme che c'erano gia' (`openDatabase`, `backupBeforeMigration`, `DatabaseFiles`,
 * `DatabaseRecovery`, `DataStartup`), cosi' compilano sul codice di prima. Tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ArchiveSafetyTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!

  /** Le operazioni sui file, guastabili una per una. */
  private class FakeFiles(
    val onRename: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
    val onCopy: (File, File) -> Unit = { from, to -> RealDatabaseFiles.copy(from, to) },
    val onDelete: (File) -> Boolean = { it.delete() },
  ) : DatabaseFiles {
    override fun rename(from: File, to: File): Boolean = onRename(from, to)

    override fun copy(from: File, to: File) = onCopy(from, to)

    override fun delete(file: File): Boolean = onDelete(file)
  }

  /** Il processo che muore a meta' di un'operazione: nessuno lo prende, come un'uccisione vera. */
  private class ProcessDeath : Error("processo ucciso (inventato)")

  @Before
  fun pulisci() {
    // Robolectric mette il nome della prova nella cartella dei dati: oltre i 259 caratteri di Windows SQLite non apre i file.
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.setWritable(true); it.deleteRecursively() }
  }

  // --- gli attrezzi -----------------------------------------------------------------------------

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  /** I file del gruppo originale che contano (non la `-shm`), con i loro byte. */
  private fun group(): Map<String, ByteArray> =
    listOf("", "-wal", "-journal").mapNotNull { suffix -> File(file.path + suffix).takeIf { it.exists() }?.let { PAMPAI_DB_NAME + suffix to it.readBytes() } }.toMap()

  /** Il gruppo e' quello di prima: gli stessi nomi, gli stessi byte. */
  private fun assertSameGroup(before: Map<String, ByteArray>, label: String) {
    val after = group()
    assertEquals("$label: i file del gruppo sono cambiati (cartella: ${names()})", before.keys, after.keys)
    before.forEach { (name, bytes) -> assertTrue("$label: $name ha cambiato byte", bytes.contentEquals(after.getValue(name))) }
  }

  /** Vero se un file qualunque della cartella ha esattamente questi byte. */
  private fun bytesSurvive(bytes: ByteArray): Boolean = dir.listFiles().orEmpty().any { it.isFile && it.readBytes().contentEquals(bytes) }

  private fun garbage(size: Int, seed: Int): ByteArray = Random(seed).nextBytes(size).also { it[0] = 0x42 }

  /** Un database vero della v7, scritto da Room, con una conversazione; poi chiuso. */
  private fun roomV7(title: String = "Una chat inventata da tenere") {
    val database = openDatabase(context, DatabaseRecovery(context), now = { 500L })
    try {
      database.openHelper.writableDatabase.execSQL(
        "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
          "VALUES (1, '$title', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, NULL)",
      )
    } finally {
      database.close()
    }
    // Il segno di una pagina rovinata o gli avvisi di prima non c'entrano con le prove.
    File(dir, "$PAMPAI_DB_NAME.recovered").delete()
  }

  private fun titles(database: PampaiDatabase): List<String> =
    database.openHelper.readableDatabase.query("SELECT title FROM conversations").use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }

  /** Un database semplice, senza Room, a una versione data, in un file qualunque. */
  private fun plain(target: File, version: Int, row: String = "ricordo inventato") {
    SQLiteDatabase.openOrCreateDatabase(target, null).use { db ->
      db.execSQL("CREATE TABLE IF NOT EXISTS ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      db.execSQL("INSERT INTO ricordi (testo) VALUES ('$row')")
      db.version = version
    }
  }

  // --- N1-N3: corruzione, controllo, ripresa ---------------------------------------------------------

  /**
   * Un file che SQLite dice rovinato («non e' un database»), con il suo `-wal`. Prima della correzione
   * il gruppo si spostava in `pampai.db.broken-…` e al suo posto si apriva un database vuoto. Ora
   * l'apertura si ferma, e il gruppo resta col suo nome e i suoi byte.
   */
  @Test
  fun `corruzione - il gruppo resta col suo nome e i suoi byte`() {
    file.writeBytes(garbage(8192, 1))
    File(file.path + "-wal").writeBytes(garbage(4096, 2))
    val before = group()

    val error = runCatching { openDatabase(context, DatabaseRecovery(context), now = { 1000L }).close() }.exceptionOrNull()

    assertSameGroup(before, "dopo l'apertura")
    assertTrue("l'apertura non si e' fermata: $error", error is DatabaseUnavailableException)
  }

  /**
   * N3: un database sano segnato rovinato (`pampai.db.corrupt`) e una connessione che lo occupa
   * durante il controllo e lo lascia subito dopo. Prima: un controllo che non parte valeva «rovinato»,
   * il gruppo si spostava e PampAI ripartiva vuota. Ora il controllo non disponibile ferma l'apertura
   * senza toccare niente, e al giro dopo il controllo passa e la conversazione c'e'.
   */
  @Test
  fun `controllo non disponibile - niente si muove`() {
    roomV7()
    // In modalita' giornale: la connessione che occupa prende il lucchetto esclusivo senza scrivere.
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).close()
    File(dir, "$PAMPAI_DB_NAME.corrupt").writeText("1000\n")
    val holder = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
    holder.beginTransaction()
    fun release() {
      if (holder.isOpen) {
        holder.endTransaction()
        holder.close()
      }
    }
    val before = group()
    // L'occupazione finisce quando qualcuno prova a spostare un file del gruppo (com'era nel codice di prima).
    val files = FakeFiles(onRename = { from, to ->
      if (from.name == PAMPAI_DB_NAME || from.name.startsWith("$PAMPAI_DB_NAME-")) release()
      from.renameTo(to)
    })

    val error = runCatching { openDatabase(context, DatabaseRecovery(context), files = files, now = { 2000L }).close() }.exceptionOrNull()
    release()

    assertSameGroup(before, "dopo il controllo occupato")
    assertTrue("l'apertura non si e' fermata: $error", error is DatabaseUnavailableException)
    val again = openDatabase(context, DatabaseRecovery(context), now = { 3000L })
    try {
      assertEquals(listOf("Una chat inventata da tenere"), titles(again))
    } finally {
      again.close()
    }
  }

  /**
   * N1: un file rovinato, e il segno di un'operazione che non si toglie una volta. Prima: il file si
   * spostava, si apriva un database nuovo, e al riavvio il segno rimasto faceva spostare il database
   * nuovo sopra quello archiviato, cancellandone i byte. Ora niente si sposta: i byte restano al loro
   * posto dopo due aperture.
   */
  @Test
  fun `segno rimasto al riavvio - archivio intero`() {
    val original = garbage(8192, 3)
    file.writeBytes(original)
    var failedOnce = false
    val files = FakeFiles(onDelete = { target ->
      if (target.name == "$PAMPAI_DB_NAME.moving" && !failedOnce) {
        failedOnce = true
        false
      } else {
        target.delete()
      }
    })

    runCatching { openDatabase(context, DatabaseRecovery(context), files = files, now = { 1000L }).close() }
    runCatching { openDatabase(context, DatabaseRecovery(context), files = files, now = { 2000L }).close() }

    assertTrue("i byte del file rovinato non ci sono piu' in nessun file: ${names()}", bytesSurvive(original))
    assertTrue("pampai.db non ha piu' i suoi byte: ${names()}", file.readBytes().contentEquals(original))
  }

  /**
   * N2: un file rovinato col suo WAL; il processo muore mentre si copia il WAL, e al riavvio la copia a
   * meta' non si lascia togliere. Prima: la ripresa all'indietro cancellava il WAL intero e ci copiava
   * sopra quello corto. Ora nessun file del gruppo si copia sopra un altro: il WAL intero resta.
   */
  @Test
  fun `copia interrotta e ripresa - il WAL intero resta`() {
    file.writeBytes(garbage(8192, 4))
    val wal = garbage(6000, 5)
    File(file.path + "-wal").writeBytes(wal)
    val before = group()
    var died = false
    val dying = FakeFiles(
      onRename = { _, _ -> false },
      onCopy = { from, to ->
        if (from.name == "$PAMPAI_DB_NAME-wal" && !died) {
          died = true
          to.writeBytes(from.readBytes().copyOf(from.length().toInt() / 2))
          throw ProcessDeath()
        }
        RealDatabaseFiles.copy(from, to)
      },
    )

    runCatching { openDatabase(context, DatabaseRecovery(context), files = dying, now = { 1000L }).close() }
    assertTrue("il WAL doveva cominciare a copiarsi: ${names()}", died)
    // Al riavvio le copie a meta' (tutto quello che non e' del gruppo originale) non si lasciano togliere.
    val stubborn = FakeFiles(
      onRename = { _, _ -> false },
      onDelete = { target -> if (target.name == PAMPAI_DB_NAME || target.name.startsWith("$PAMPAI_DB_NAME-")) target.delete() else false },
    )
    runCatching { openDatabase(context, DatabaseRecovery(context), files = stubborn, now = { 2000L }).close() }

    assertTrue("il WAL intero non c'e' piu' in nessun file: ${names()}", bytesSurvive(wal))
    assertSameGroup(before, "dopo la ripresa")
  }

  /**
   * N5: il lucchetto dei file del database tenuto da un altro (qui la stessa JVM, che per Java e' lo
   * stesso caso). Prima: se il lucchetto non si prendeva si andava avanti senza. Ora l'apertura si
   * ferma con una causa che si puo' riprovare, e quando il lucchetto torna libero si apre.
   */
  @Test
  fun `lucchetto non ottenuto - niente si apre, niente cambia`() {
    roomV7()
    val before = group()
    val channel = RandomAccessFile(File(dir, "$PAMPAI_DB_NAME.lock"), "rw").channel
    val error = try {
      channel.lock().use { runCatching { openDatabase(context, DatabaseRecovery(context), now = { 2000L }).close() }.exceptionOrNull() }
    } finally {
      channel.close()
    }

    assertTrue("l'apertura e' andata avanti senza lucchetto: $error", error is DatabaseUnavailableException)
    assertSameGroup(before, "con il lucchetto di un altro")
    val again = openDatabase(context, DatabaseRecovery(context), now = { 3000L })
    try {
      assertEquals(listOf("Una chat inventata da tenere"), titles(again))
    } finally {
      again.close()
    }
  }

  // --- N7, N8, N12: le copie -------------------------------------------------------------------------

  /**
   * N7: una copia storica buona della v4 e una «v6» illeggibile, tutte e due vecchie di 40 giorni e mai
   * registrate; poi la copia della v5. Prima la rotazione contava la v6 illeggibile fra le due versioni
   * recenti e toglieva la v4 buona. Ora conta solo le copie controllate del suo registro: quelle che
   * non conosce non si toccano.
   */
  @Test
  fun `copie non registrate - non contano, non si tolgono`() {
    val day = 24L * 60 * 60 * 1000
    val now = 100 * day
    val v4 = File(dir, "$PAMPAI_DB_NAME.v4-backup").also { plain(it, 4, "ricordo della v4 inventato") }
    val v6 = File(dir, "$PAMPAI_DB_NAME.v6-backup").also { it.writeBytes(garbage(4096, 6)) }
    listOf(v4, v6).forEach { it.setLastModified(now - 40 * day) }
    plain(file, 5)

    val result = backupBeforeMigration(file, targetVersion = 7, now = now)

    assertTrue("$result", result is BackupResult.Done)
    assertTrue("la copia buona della v4 e' stata tolta: ${names()}", v4.exists())
    assertTrue("la copia illeggibile e' stata toccata: ${names()}", v6.exists())
  }

  /**
   * N7: una copia della v5 con gli stessi byte dell'originale, ma che nessun registro dice controllata.
   * Prima bastavano il nome e lo SHA-256 per riusarla. Ora si fa una copia nuova, controllata.
   */
  @Test
  fun `copia non registrata coi byte giusti - non si riusa`() {
    plain(file, 5)
    file.copyTo(File(dir, "$PAMPAI_DB_NAME.v5-backup"))

    val result = backupBeforeMigration(file, targetVersion = 7, now = 2000L)

    assertTrue("una copia mai controllata e' stata riusata: $result", result is BackupResult.Done)
  }

  /**
   * N8: la copia di sicurezza non riesce (disco pieno) e poi la migrazione fallisce. Prima la pagina
   * diceva «sono al loro posto, con una copia di sicurezza», che non c'era. Ora il testo dice il vero.
   */
  @Test
  fun `migrazione fallita senza copia - nessuna promessa`() {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE conversations (id INTEGER PRIMARY KEY, title TEXT)")
      db.execSQL("INSERT INTO conversations (title) VALUES ('Una chat inventata')")
      db.version = 2
    }
    val full = FakeFiles(onCopy = { _, _ -> throw IOException("No space left on device (inventato)") })
    val broken = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) = throw IllegalStateException("migrazione inventata che fallisce")
    }

    val error = runCatching { openDatabase(context, DatabaseRecovery(context), files = full, now = { 1000L }, migrations = arrayOf(MIGRATION_1_2, broken, MIGRATION_3_4)).close() }.exceptionOrNull()

    assertTrue("$error", error is DatabaseUnavailableException)
    assertFalse("promette una copia che non c'e': ${error!!.message}", error.message!!.contains("con una copia di sicurezza"))
    assertTrue(names().toString(), names().none { it.contains("-backup") || it.contains("-grezza") })
  }

  /**
   * N12: i resti di una copia e di un avviso interrotti, con il database gia' alla versione dell'app.
   * Prima la pulizia veniva dopo l'uscita anticipata e i resti restavano a ogni avvio. Ora si tolgono
   * sempre, e mai la `v3-backup` storica.
   */
  @Test
  fun `resti alla versione giusta - tolti, v3 intatta`() {
    roomV7()
    val leftovers = listOf("$PAMPAI_DB_NAME.v6-backup.0.tmp", "$PAMPAI_DB_NAME.v6-backup.0.tmp-journal", "$PAMPAI_DB_NAME.recovered.3.tmp")
    leftovers.forEach { File(dir, it).writeText("resto inventato") }
    val v3 = listOf("$PAMPAI_DB_NAME.v3-backup", "$PAMPAI_DB_NAME.v3-backup-journal")
    v3.forEach { File(dir, it).writeText("copia storica inventata") }

    openDatabase(context, DatabaseRecovery(context), now = { 2000L }).close()

    assertTrue("resti rimasti: ${names()}", leftovers.none { File(dir, it).exists() })
    assertTrue("la v3 e' stata toccata: ${names()}", v3.all { File(dir, it).exists() })
  }

  // --- N4, N10: lo stato e gli avvisi ---------------------------------------------------------------

  /**
   * N10: un avviso di prima («ripartite da zero») e poi un problema nuovo (una pagina rovinata). Prima
   * il problema nuovo, meno «grave», restava nascosto dietro quello vecchio. Ora il problema di adesso
   * si vede sempre, separato dalla storia.
   */
  @Test
  fun `problema nuovo dopo uno vecchio - si vede`() {
    val recovery = DatabaseRecovery(context)
    recovery.report(RecoveryNotice(1000L, "$PAMPAI_DB_NAME.broken-1000", "file rovinato (inventato)", RecoveryKind.RESET))
    recovery.report(RecoveryNotice(2000L, "", "pagina rovinata (inventata)", RecoveryKind.CORRUPTION_SEEN))

    assertEquals(RecoveryKind.CORRUPTION_SEEN, recovery.notice.value?.kind)
    assertEquals(RecoveryKind.CORRUPTION_SEEN, DatabaseRecovery(context).notice.value?.kind)
  }

  /**
   * N4: un file rovinato, un passo «una volta», l'avviso chiuso e un riavvio. Prima: il file si
   * metteva da parte, l'avviso chiuso cancellava l'unico segno che il database era quello nuovo, e al
   * riavvio il passo girava (e si segnava fatto) sul database vuoto. Ora nessun database prende il
   * posto di quello vero senza una scelta, e il passo non gira mai sul vuoto.
   */
  @Test
  fun `reset e avviso chiuso - nessun passo sul vuoto`() = runBlocking {
    file.writeBytes(garbage(8192, 7))
    val runs = AtomicInteger()
    val step = object : DataStartupStep {
      override val key = "memoria-inventata"
      override val order = 10

      override suspend fun run() {
        runs.incrementAndGet()
      }
    }
    val marks = object : DataStartupMarks {
      private val done = mutableSetOf<String>()

      override fun isDone(key: String) = key in done

      override fun markDone(key: String) {
        done += key
      }
    }
    var opened: PampaiDatabase? = null
    fun startup(recovery: DatabaseRecovery, at: Long) = DataStartup(
      setOf(DatabaseStartupStep(Provider { openDatabase(context, recovery, now = { at }).also { opened = it } }), step),
      marks,
      Dispatchers.IO,
    )

    val first = DatabaseRecovery(context)
    startup(first, 1000L).ensureStarted()
    first.dismiss()
    opened?.close()
    startup(DatabaseRecovery(context), 2000L).ensureStarted()
    opened?.close()

    assertEquals("il passo «una volta» e' girato su un database che ha preso il posto di quello vero", 0, runs.get())
  }
}
