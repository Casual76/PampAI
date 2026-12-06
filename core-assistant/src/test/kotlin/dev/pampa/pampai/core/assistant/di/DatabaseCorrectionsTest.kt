package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * I difetti delle difese del database trovati dalle due critiche della F12.pampai.1a (Opus e Sol), una
 * prova per difetto, su file veri (Robolectric, SQLite vero). Ognuna era **rossa** sul codice della .1a
 * (953c704; gli esiti sono nel report `docs/piano-4.0/F1a-correzioni-report.md`) e deve restare verde.
 *
 * Usano solo le firme che c'erano gia' (`openDatabase`, `backupBeforeMigration`, `DatabaseFiles`), cosi'
 * compilano anche sul codice di prima. Tutte le righe sono inventate.
 *
 * Nel secondo giro di correzioni e' uscita la prova dello spostamento interrotto (`moveAside` non c'e'
 * piu': niente si sposta, e le prove dei file che restano al loro posto sono in `ArchiveSafetyTest`), e
 * i resti di una copia interrotta si tolgono all'apertura, sotto il lucchetto, non dentro la copia.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseCorrectionsTest {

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

  @Before
  fun pulisci() {
    // Robolectric mette il nome della prova nella cartella dei dati: con un nome lungo i file temporanei
    // superano i 259 caratteri di Windows e SQLite non li apre (la prova fallirebbe per il percorso).
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + LONGEST_NAME < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.setWritable(true); it.deleteRecursively() }
  }

  @After
  fun rimettiScrivibili() {
    dir.listFiles()?.forEach { it.setWritable(true) }
  }

  // --- gli attrezzi -----------------------------------------------------------------------------

  private fun names(): List<String> = dir.list().orEmpty().sorted()

  private fun SQLiteDatabase.text(sql: String): String = rawQuery(sql, null).use { it.moveToFirst(); it.getString(0) }

  private fun rows(database: File, sql: String): List<String> =
    SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
      db.rawQuery(sql, null).use { cursor ->
        buildList { while (cursor.moveToNext()) add((0 until cursor.columnCount).joinToString("|") { cursor.getString(it) ?: "null" }) }
      }
    }

  /** Le righe, o la riga dell'errore se il file non si legge (o la tabella non c'e' piu'). */
  private fun rowsOrError(database: File, sql: String): List<String> = runCatching { rows(database, sql) }.getOrElse { listOf("errore: ${it.message}") }

  private fun version(database: File): Int = SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }

  /** Un database semplice, senza Room, scritto a una versione data. */
  private fun plain(version: Int, row: String = "ricordo inventato") {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE IF NOT EXISTS ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      db.execSQL("INSERT INTO ricordi (testo) VALUES ('$row')")
      db.version = version
    }
  }

  private fun setVersion(version: Int) = SQLiteDatabase.openOrCreateDatabase(file, null).use { it.version = version }

  /** I nomi delle copie controllate (solo il file principale) di una versione. */
  private fun copiesOf(version: Int): List<String> = names().filter { Regex("""${Regex.escape(PAMPAI_DB_NAME)}\.v$version-backup(\.\d+)?""").matches(it) }

  /**
   * Un database semplice in WAL, fotografato mentre e' aperto: [committed] sta nel file principale,
   * [inWal] solo nel WAL (com'e' dopo un processo ucciso). I file finiscono al posto di quelli dell'app.
   */
  private fun plainWal(committed: SQLiteDatabase.() -> Unit, inWal: SQLiteDatabase.() -> Unit) {
    val source = context.getDatabasePath("sorgente.db")
    val db = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
    try {
      assertEquals("wal", db.text("PRAGMA journal_mode").lowercase())
      db.committed()
      db.text("PRAGMA wal_checkpoint(TRUNCATE)")
      db.inWal()
      assertTrue("niente nel WAL", File(source.path + "-wal").length() > 0)
      SQLITE_SUFFIXES.forEach { suffix -> File(source.path + suffix).takeIf { it.exists() }?.copyTo(File(file.path + suffix), overwrite = true) }
    } finally {
      db.close()
    }
    SQLITE_SUFFIXES.forEach { File(source.path + it).delete() }
  }

  /** Come [plainWal], ma con lo schema vero della v7 scritto da Room. */
  private fun roomWal(committed: SupportSQLiteDatabase.() -> Unit, inWal: SupportSQLiteDatabase.() -> Unit) {
    val source = Room.databaseBuilder(context, PampaiDatabase::class.java, "sorgente.db").build()
    val origin = context.getDatabasePath("sorgente.db")
    try {
      val db = source.openHelper.writableDatabase
      assertEquals("wal", db.query("PRAGMA journal_mode").use { it.moveToFirst(); it.getString(0) }.lowercase())
      db.committed()
      db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
      db.inWal()
      assertTrue("niente nel WAL", File(origin.path + "-wal").length() > 0)
      SQLITE_SUFFIXES.forEach { suffix -> File(origin.path + suffix).takeIf { it.exists() }?.copyTo(File(file.path + suffix), overwrite = true) }
    } finally {
      source.close()
    }
    SQLITE_SUFFIXES.forEach { File(origin.path + it).delete() }
  }

  private fun SupportSQLiteDatabase.seed() {
    execSQL(
      "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
        "VALUES (1, 'Gita inventata al lago', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, NULL)",
    )
    for (id in 1..4) {
      execSQL(
        "INSERT INTO messages (id, conversationId, role, text, chipsJson, status, failureKind, createdAtMillis, mode, parentId, selectedAtMillis) " +
          "VALUES ($id, 1, 'USER', 'Messaggio inventato $id', NULL, 'DONE', NULL, ${id * 1000}, 'TEXT', NULL, ${id * 1000})",
      )
    }
    execSQL("INSERT INTO reminders (id, text, atMillis, `repeat`, enabled, lastFiredAtMillis) VALUES (1, 'Annaffiare le piante inventate', 9000, 'DAILY', 1, NULL)")
    execSQL(
      "INSERT INTO aria_profile (id, field, value, kind, jobId, revision, status, generatedProvider, generatedModel, derivation, limitations, valueType) " +
        "VALUES ('p1', 'citta', 'Citta inventata', 'FACT', NULL, 1, 'ACTIVE', NULL, NULL, NULL, NULL, 'TEXT')",
    )
  }

  // --- 1. niente ritorno indietro distruttivo (Sol G1, Opus G2) --------------------------------------

  /**
   * I dati di una PampAI piu' nuova (v8: la versione e due righe stanno solo nel WAL) e la copia di
   * sicurezza che fallisce. Prima Room cancellava tutte le tabelle (`fallbackToDestructiveMigrationOnDowngrade`)
   * e l'unica cosa rimasta era una copia che non c'era.
   */
  @Test
  fun `dati piu' nuovi col WAL e copia fallita - intatti`() {
    val newer = PAMPAI_DB_VERSION + 1
    plainWal(
      committed = {
        execSQL("CREATE TABLE ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
        execSQL("INSERT INTO ricordi (testo) VALUES ('ricordo confermato inventato')")
        version = PAMPAI_DB_VERSION
      },
      inWal = {
        execSQL("INSERT INTO ricordi (testo) VALUES ('ricordo nuovo inventato')")
        execSQL("INSERT INTO ricordi (testo) VALUES ('altro ricordo nuovo inventato')")
        version = newer
      },
    )
    val full = FakeFiles(onCopy = { _, _ -> throw IOException("No space left on device (inventato)") })

    val result = runCatching { openDatabase(context, DatabaseRecovery(context), files = full, now = { 4_000L }) }
    result.getOrNull()?.close()

    assertEquals(
      listOf("ricordo confermato inventato", "ricordo nuovo inventato", "altro ricordo nuovo inventato"),
      rowsOrError(file, "SELECT testo FROM ricordi ORDER BY id"),
    )
    assertEquals(newer, version(file))
    assertTrue("i dati di una versione piu' nuova si sono aperti", result.isFailure)
  }

  @Test
  fun `dati piu' nuovi senza WAL - il file resta com'era`() {
    plain(PAMPAI_DB_VERSION + 1, "ricordo di una PampAI piu nuova")

    val result = runCatching { openDatabase(context, DatabaseRecovery(context), now = { 4_000L }) }
    result.getOrNull()?.close()

    assertEquals(listOf("ricordo di una PampAI piu nuova"), rowsOrError(file, "SELECT testo FROM ricordi"))
    assertEquals(PAMPAI_DB_VERSION + 1, version(file))
    assertTrue("i dati di una versione piu' nuova si sono aperti", result.isFailure)
  }

  // --- 2. da parte solo un file davvero rovinato (Opus G1, Sol M2) ------------------------------------

  /**
   * Una migrazione che lancia (la 2 -> 3 aggiunge una colonna che c'e' gia'): e' gia' annullata dalla
   * sua transazione. Prima l'apertura metteva da parte il file sano e ripartiva da un database vuoto.
   */
  @Test
  fun `migrazione che lancia - file al suo posto, niente vuoto`() {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE conversations (id INTEGER PRIMARY KEY, title TEXT, `temporary` INTEGER NOT NULL DEFAULT 0)")
      db.execSQL("INSERT INTO conversations (title) VALUES ('Una chat inventata')")
      db.version = 2
    }
    val recovery = DatabaseRecovery(context)

    val result = runCatching { openDatabase(context, recovery, now = { 3_000L }) }
    result.getOrNull()?.close()

    assertEquals(listOf("Una chat inventata"), rowsOrError(file, "SELECT title FROM conversations"))
    assertEquals(2, version(file))
    assertTrue(names().toString(), names().none { it.contains("broken") })
    assertNotEquals(RecoveryKind.RESET, recovery.notice.value?.kind)
    assertTrue("si e' aperto un database al posto di quello vero", result.isFailure)
  }

  /**
   * Una scrittura che fallisce durante la migrazione (il file e' in sola lettura: lo stesso giro di un
   * disco pieno o di un errore di I/O). Prima: il file sano messo da parte e un database vuoto.
   */
  @Test
  fun `scrittura fallita in migrazione - file al suo posto`() {
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL("CREATE TABLE conversations (id INTEGER PRIMARY KEY, title TEXT)")
      db.execSQL("INSERT INTO conversations (title) VALUES ('Una chat inventata da non perdere')")
      db.version = 2
    }
    SQLITE_SUFFIXES.drop(1).forEach { File(file.path + it).delete() }
    assertTrue(file.setReadOnly())
    val recovery = DatabaseRecovery(context)

    val result = runCatching { openDatabase(context, recovery, now = { 3_000L }) }
    result.getOrNull()?.close()
    file.setWritable(true)

    assertEquals(listOf("Una chat inventata da non perdere"), rowsOrError(file, "SELECT title FROM conversations"))
    assertTrue(names().toString(), names().none { it.contains("broken") })
    assertNotEquals(RecoveryKind.RESET, recovery.notice.value?.kind)
    assertTrue("si e' aperto un database al posto di quello vero", result.isFailure)
  }

  /** Il file occupato da un'altra connessione: l'apertura fallisce, si riprova, e niente si sposta. */
  @Test
  fun `file occupato - apertura fallita, niente spostato`() {
    plain(PAMPAI_DB_VERSION, "ricordo occupato inventato")
    val holder = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
    val recovery = DatabaseRecovery(context)
    val result = try {
      assertEquals("exclusive", holder.text("PRAGMA locking_mode = EXCLUSIVE").lowercase())
      holder.beginTransaction()
      holder.execSQL("INSERT INTO ricordi (testo) VALUES ('scrittura in corso inventata')")
      runCatching { openDatabase(context, recovery, now = { 5_000L }) }
    } finally {
      holder.endTransaction()
      holder.close()
    }
    result.getOrNull()?.close()

    assertEquals(listOf("ricordo occupato inventato"), rowsOrError(file, "SELECT testo FROM ricordi"))
    assertTrue(names().toString(), names().none { it.contains("broken") })
    val kind = recovery.notice.value?.kind
    assertTrue("avviso sbagliato: $kind", kind != RecoveryKind.RESET && kind != RecoveryKind.KEPT_IN_PLACE)
    assertTrue("con il file occupato l'apertura e' «riuscita»", result.isFailure)
  }

  // --- 5. la copia controllata davvero (Sol G3, Opus P2-P5, M6) ---------------------------------------

  /**
   * Un WAL con **soli aggiornamenti** a righe che esistono gia' (una chat rinominata, una riga di
   * `aria_profile`, l'ora di un promemoria) e una copia che perde il WAL: le righe sono tante quante
   * prima, e il vecchio controllo (versione e conteggi) la dava per buona. Dal terzo giro i byte del
   * gruppo si copiano e si confrontano (Neon D2): la copia che perde il WAL non passa, si toglie, e la
   * seconda (qui intera) li contiene.
   */
  @Test
  fun `WAL di soli aggiornamenti - la copia li contiene`() {
    roomWal(
      committed = { seed() },
      inWal = {
        execSQL("UPDATE conversations SET title = 'Gita inventata al lago (rinominata)' WHERE id = 1")
        execSQL("UPDATE aria_profile SET value = 'Altra citta inventata', revision = 2 WHERE id = 'p1'")
        execSQL("UPDATE reminders SET atMillis = 12345 WHERE id = 1")
      },
    )
    var lost = 0
    val walLost = FakeFiles(onCopy = { from, to ->
      if (from.name.endsWith("-wal") && lost == 0) {
        lost++
        to.writeBytes(ByteArray(0))
      } else {
        RealDatabaseFiles.copy(from, to)
      }
    })

    val result = backupBeforeMigration(file, targetVersion = PAMPAI_DB_VERSION + 1, now = 1_000L, files = walLost)

    assertEquals("la copia che perde il WAL non c'e' stata", 1, lost)
    assertTrue("$result", result is BackupResult.Done)
    val backup = (result as BackupResult.Done).file
    assertEquals(listOf("Gita inventata al lago (rinominata)"), rowsOrError(backup, "SELECT title FROM conversations"))
    assertEquals(listOf("Altra citta inventata|2"), rowsOrError(backup, "SELECT value, revision FROM aria_profile"))
    assertEquals(listOf("12345"), rowsOrError(backup, "SELECT atMillis FROM reminders"))
  }

  /**
   * Un giornale caldo (`-journal`): il processo e' morto a meta' di una transazione che aveva gia'
   * scritto pagine nel file. Prima della .1a corretta si copiavano insieme file e giornale in una copia
   * che in sola lettura non si apriva; nel primo giro la copia controllata veniva dall'originale aperto
   * in scrittura (il giornale annullato sul file vero). Dal secondo giro l'originale non si scrive prima
   * di Room (lo annulla Room, aprendolo): la copia e' **grezza**, file e giornale byte per byte, e
   * aperta (su una sua copia) da' i dati confermati, leggibili.
   */
  @Test
  fun `giornale caldo - copia dei dati confermati, leggibile`() {
    val older = PAMPAI_DB_VERSION - 1
    val source = context.getDatabasePath("sorgente-giornale.db")
    SQLiteDatabase.openOrCreateDatabase(source, null).use { db ->
      db.execSQL("CREATE TABLE ricordi (id INTEGER PRIMARY KEY, testo TEXT)")
      repeat(50) { db.execSQL("INSERT INTO ricordi (testo) VALUES ('ricordo confermato inventato $it ${"x".repeat(200)}')") }
      db.version = older
    }
    val db = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READWRITE)
    try {
      assertEquals("truncate", db.text("PRAGMA journal_mode = TRUNCATE").lowercase())
      db.execSQL("PRAGMA cache_size = 10")
      db.beginTransaction()
      db.version = PAMPAI_DB_VERSION
      repeat(2000) { db.execSQL("INSERT INTO ricordi (testo) VALUES ('mezza migrazione inventata $it ${"y".repeat(200)}')") }
      // Il processo muore qui: si fotografano il file e il giornale con la transazione aperta.
      source.copyTo(file, overwrite = true)
      File(source.path + "-journal").copyTo(File(file.path + "-journal"), overwrite = true)
    } finally {
      db.endTransaction()
      db.close()
    }
    SQLITE_SUFFIXES.forEach { File(source.path + it).delete() }
    assertTrue("precondizione: il giornale e' vuoto", File(file.path + "-journal").length() > 0)

    val before = listOf("", "-journal").associateWith { File(file.path + it).readBytes() }

    val result = backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 1_000L)

    assertTrue("$result", result is BackupResult.Raw)
    val raw = (result as BackupResult.Raw).file
    before.forEach { (suffix, bytes) ->
      assertTrue("l'originale$suffix e' cambiato prima di Room", File(file.path + suffix).readBytes().contentEquals(bytes))
      assertTrue("la grezza$suffix non ha i byte dell'originale", File(raw.path + suffix).readBytes().contentEquals(bytes))
    }
    // Aperta in scrittura su una sua copia (come farebbe una persona), SQLite annulla il giornale: restano i dati confermati.
    val restored = File(dir, "ripristino.db")
    listOf("", "-journal").forEach { File(raw.path + it).copyTo(File(restored.path + it), overwrite = true) }
    SQLiteDatabase.openDatabase(restored.path, null, SQLiteDatabase.OPEN_READWRITE).close()
    assertEquals(listOf("50"), rowsOrError(restored, "SELECT COUNT(*) FROM ricordi"))
    assertEquals(older, runCatching { version(restored) }.getOrDefault(-1))
  }

  /**
   * Un originale che SQLite non legge, con un'intestazione valida (v6): la sua copia e' grezza e non
   * deve far ruotare via le copie controllate di prima (v4 e v5, vecchie di 60 e 50 giorni).
   */
  @Test
  fun `copia non controllata - le altre non ruotano`() {
    val day = 24L * 3600 * 1000
    val start = 1_000L * day
    plain(4)
    assertTrue(backupBeforeMigration(file, 5, now = start - 60 * day) is BackupResult.Done)
    setVersion(5)
    assertTrue(backupBeforeMigration(file, 6, now = start - 50 * day) is BackupResult.Done)
    val header = file.readBytes().copyOf(100)
    header[60] = 0; header[61] = 0; header[62] = 0; header[63] = 6
    SQLITE_SUFFIXES.forEach { File(file.path + it).delete() }
    file.writeBytes(header + ByteArray(3 * 4096 - 100) { 0x37 })

    backupBeforeMigration(file, PAMPAI_DB_VERSION, now = start)

    assertEquals(listOf("$PAMPAI_DB_NAME.v4-backup"), copiesOf(4))
    assertEquals(listOf("$PAMPAI_DB_NAME.v5-backup"), copiesOf(5))
    assertTrue("una copia grezza passata per controllata: ${names()}", copiesOf(6).isEmpty())
  }

  /** Una migrazione che fallisce a ogni avvio non deve lasciare una copia nuova a ogni avvio. */
  @Test
  fun `stessi byte gia' copiati - nessuna copia doppia`() {
    plain(PAMPAI_DB_VERSION - 1)

    assertTrue(backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 1_000L) is BackupResult.Done)
    backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 2_000L)
    backupBeforeMigration(file, PAMPAI_DB_VERSION, now = 3_000L)

    assertEquals(listOf("$PAMPAI_DB_NAME.v${PAMPAI_DB_VERSION - 1}-backup"), copiesOf(PAMPAI_DB_VERSION - 1))
  }

  /** La copia della v7, l'ultima prima della 4.0, resta anche dopo due versioni nuove. */
  @Test
  fun `la copia della v7 resta dopo due versioni nuove`() {
    val day = 24L * 3600 * 1000
    plain(7)
    assertTrue(backupBeforeMigration(file, 8, now = 100 * day) is BackupResult.Done)
    setVersion(8)
    assertTrue(backupBeforeMigration(file, 9, now = 140 * day) is BackupResult.Done)
    setVersion(9)
    assertTrue(backupBeforeMigration(file, 10, now = 180 * day) is BackupResult.Done)

    assertEquals(listOf("$PAMPAI_DB_NAME.v7-backup"), copiesOf(7))
    assertEquals(listOf("$PAMPAI_DB_NAME.v8-backup"), copiesOf(8))
    assertEquals(listOf("$PAMPAI_DB_NAME.v9-backup"), copiesOf(9))
  }

  /** Nessuna copia controllata si cancella prima di 30 giorni, anche se le versioni cambiano in fretta. */
  @Test
  fun `nessuna copia cancellata prima di 30 giorni`() {
    val day = 24L * 3600 * 1000
    plain(4)
    assertTrue(backupBeforeMigration(file, 5, now = 100 * day) is BackupResult.Done)
    setVersion(5)
    assertTrue(backupBeforeMigration(file, 6, now = 101 * day) is BackupResult.Done)
    setVersion(6)
    assertTrue(backupBeforeMigration(file, 7, now = 102 * day) is BackupResult.Done)

    assertEquals(listOf("$PAMPAI_DB_NAME.v4-backup"), copiesOf(4))
    assertEquals(listOf("$PAMPAI_DB_NAME.v5-backup"), copiesOf(5))
    assertEquals(listOf("$PAMPAI_DB_NAME.v6-backup"), copiesOf(6))
  }

  /**
   * I resti di una copia interrotta: un giornale col nome temporaneo (`.tmp-journal`) e i file accanto
   * di una promozione a meta' (`-wal` e `-shm` senza il loro database). L'apertura li toglie prima della
   * copia, la copia nuova prende il nome vero, e la `v3-backup` storica, coi suoi file, non si tocca.
   * (Il database inventato non ha lo schema vero: la migrazione dopo la copia fallisce, e non conta qui.)
   */
  @Test
  fun `resti di una copia interrotta - tolti, v3 intatta`() {
    plain(PAMPAI_DB_VERSION - 1)
    val older = PAMPAI_DB_VERSION - 1
    val leftovers = listOf(
      "$PAMPAI_DB_NAME.v$older-backup.tmp-journal",
      "$PAMPAI_DB_NAME.v$older-backup-wal",
      "$PAMPAI_DB_NAME.v$older-backup-shm",
      "$PAMPAI_DB_NAME.v5-backup.2000.tmp-journal",
    )
    leftovers.forEach { File(dir, it).writeText("resto inventato") }
    File(dir, "$PAMPAI_DB_NAME.v3-backup").writeText("la copia storica inventata della v3")
    File(dir, "$PAMPAI_DB_NAME.v3-backup-wal").writeText("il suo WAL inventato")

    runCatching { openDatabase(context, DatabaseRecovery(context), now = { 1_000L }) }.getOrNull()?.close()

    val left = leftovers.filter { File(dir, it).exists() }
    assertTrue("resti rimasti: $left", left.isEmpty())
    assertEquals(listOf("$PAMPAI_DB_NAME.v$older-backup"), copiesOf(older))
    assertEquals(listOf("ricordo inventato"), rowsOrError(File(dir, "$PAMPAI_DB_NAME.v$older-backup"), "SELECT testo FROM ricordi"))
    assertEquals("la copia storica inventata della v3", File(dir, "$PAMPAI_DB_NAME.v3-backup").readText())
    assertEquals("il suo WAL inventato", File(dir, "$PAMPAI_DB_NAME.v3-backup-wal").readText())
  }

  // --- 7. il database che si rovina dopo l'apertura (Opus M3, Sol M3) ---------------------------------

  /**
   * Una pagina di dati rovinata, trovata da una query dopo un'apertura riuscita: il file resta intero,
   * e c'e' il segno su disco perche' il prossimo avvio lo controlli. Prima: solo una riga nel registro.
   */
  @Test
  fun `pagina rovinata dopo l'apertura - segno e file intero`() {
    val first = openDatabase(context, DatabaseRecovery(context))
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
    val bytes = file.readBytes()

    val reopened = openDatabase(context, DatabaseRecovery(context))
    val error = try {
      runCatching { reopened.openHelper.readableDatabase.query("SELECT text FROM memories").use { c -> while (c.moveToNext()) c.getString(0) } }.exceptionOrNull()
    } finally {
      reopened.close()
    }

    assertNotNull("la query doveva trovare la pagina rovinata", error)
    assertTrue("il file rovinato e' cambiato o sparito", file.exists() && file.readBytes().contentEquals(bytes))
    assertTrue("manca il segno del database rovinato: ${names()}", File(dir, "$PAMPAI_DB_NAME.corrupt").exists())
  }

  private companion object {
    /** Il nome di file piu' lungo che le difese scrivono in queste prove (una copia temporanea col suo giornale). */
    const val LONGEST_NAME = 54
  }
}
