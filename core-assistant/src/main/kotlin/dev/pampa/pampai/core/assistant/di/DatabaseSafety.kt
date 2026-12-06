package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteFullException
import android.util.Log
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

private const val TAG = "PampaiDatabase"

/*
 * Le difese dei dati dell'archivio (F12.pampai.1a, secondo giro di correzioni dopo la verifica di Sol).
 * La regola, per ogni riga qui sotto e in DatabaseModule:
 *
 * **PampAI non rinomina, non sposta, non tronca e non cancella mai in automatico i file di un archivio**
 * (il database e i suoi `-wal`, `-shm`, `-journal`). Fa solo:
 *
 * - **copie**, verso file nuovi: un temporaneo con un nome solo suo, promosso col nome vero dopo i
 *   controlli e annotato nel registro delle copie ([CopyRegistry]);
 * - **aperture**, quando tutto e' in ordine. Prima dell'apertura l'unica scrittura sull'originale e' il
 *   punto di controllo del WAL della fotografia ([takeSnapshot]), e solo su un file che si apre e di cui
 *   si conosce la versione;
 * - **fermate**: l'apertura lancia [DatabaseUnavailableException] con la causa vera, e si puo' riprovare.
 *
 * Un archivio davvero rovinato non si sposta: l'app si ferma e offre la scelta esplicita «Ricomincia con
 * un archivio nuovo» (`startFreshArchive`): un altro nome di file, e il vecchio resta dov'e', intero.
 *
 * Si cancellano solo file **nostri**: i temporanei (delle copie, delle prove, dei file di stato) e le
 * copie controllate che la rotazione del registro toglie. Mai la `v3-backup` storica, mai una copia che
 * il registro non conosce.
 *
 * Tutto gira dentro [DatabaseLock], prima che Room apra l'archivio, e l'apertura di Room pure.
 */

/** I file di un database SQLite: lui, il WAL, la memoria condivisa, il giornale. Vanno sempre insieme. */
internal val SQLITE_SUFFIXES = listOf("", "-wal", "-shm", "-journal")

/** I file accanto. */
private val SIDE_SUFFIXES = listOf("-wal", "-shm", "-journal")

/** I file accanto che portano dati (la memoria condivisa SQLite la rifa' a ogni apertura). */
private val DATA_SIDES = listOf("-wal", "-journal")

/** La copia storica della versione 3: c'era gia' prima di queste regole, e non si tocca mai. */
private const val V3_BACKUP = ".v3-backup"

/** La versione dell'ultima PampAI prima della 4.0: la sua copia controllata si tiene sempre. */
internal const val LAST_VERSION_BEFORE_4_0 = 7

/** Una copia controllata non si cancella prima di questo tempo, qualunque sia la sua versione. */
internal const val KEEP_COPIES_MILLIS = 30L * 24 * 60 * 60 * 1000

/** Quanto si aspetta il lucchetto dei file dei database prima di fermarsi. */
internal const val DATABASE_LOCK_WAIT_MILLIS = 5_000L

/** Il file del lucchetto: uno per la cartella dei database, qualunque sia l'archivio in uso. */
internal const val DATABASE_LOCK_FILE = "pampai.db.lock"

/**
 * Le operazioni sui file che le copie usano: un parametro, cosi' le prove simulano un disco pieno, un
 * nome che non si rinomina, un file che non si cancella o un processo che muore. Si usano **solo** sui
 * file nostri (temporanei e copie): mai sui file di un archivio.
 */
internal interface DatabaseFiles {
  fun rename(from: File, to: File): Boolean

  /** Copia [from] in [to], fino al disco; lancia un errore se non ci riesce (disco pieno). */
  fun copy(from: File, to: File)

  fun delete(file: File): Boolean
}

internal object RealDatabaseFiles : DatabaseFiles {
  override fun rename(from: File, to: File): Boolean = from.renameTo(to)

  override fun copy(from: File, to: File) {
    FileInputStream(from).use { input ->
      FileOutputStream(to).use { output ->
        input.copyTo(output)
        output.flush()
        // Fino al disco: una copia di sicurezza che resta nella cache non sopravvive a un riavvio.
        output.fd.sync()
      }
    }
  }

  override fun delete(file: File): Boolean = file.delete()
}

/** Com'e' andata la preparazione prima di Room: la versione, e la copia di sicurezza se serve. */
internal sealed interface BackupResult {
  /** Niente da copiare: nessun archivio ancora, o gia' alla versione dell'app. */
  data object NotNeeded : BackupResult

  /**
   * La copia c'e' ed e' controllata: [file] e' un database solo (il WAL e' gia' dentro), con gli stessi
   * byte dell'originale, `quick_check` buono e `user_version` uguale a [version]. E' nel registro.
   */
  data class Done(val file: File, val version: Int) : BackupResult

  /** Il registro ha gia' una copia controllata della stessa versione con gli stessi byte: non se ne fa un'altra. */
  data class AlreadyThere(val file: File, val version: Int) : BackupResult

  /** La copia controllata non si e' potuta fare: c'e' una copia **grezza** di tutti i file, byte per byte, in [file]. */
  data class Raw(val file: File, val reason: String) : BackupResult

  /** I dati sono di una PampAI piu' nuova (versione [version]): non si copia, non si apre, non si scrive. */
  data class Newer(val version: Int) : BackupResult

  /** Nessuna copia (disco pieno, una copia che non passa il controllo e nemmeno quella grezza riesce). */
  data class Failed(val reason: String) : BackupResult

  /**
   * L'archivio non si puo' nemmeno guardare senza rischi (SQLite non lo apre in sola lettura, la versione
   * non si sa, dei file accanto senza il loro database): l'apertura si ferma con [problem]. [raw] e' la
   * copia grezza fatta prima di fermarsi, se c'e'.
   */
  data class Stop(val problem: DatabaseProblem, val reason: String, val raw: File?) : BackupResult
}

/** Il controllo all'avvio di un archivio segnato rovinato dopo un'apertura (il segno `<nome>.corrupt`): tre esiti. */
internal sealed interface CorruptionCheck {
  data object None : CorruptionCheck

  /** «Integro»: `quick_check` dice «ok». Il segno si toglie. */
  data object Healthy : CorruptionCheck

  /** «Rovinato», e lo dice SQLite: l'apertura si ferma e offre un archivio nuovo. */
  data class Damaged(val reason: String) : CorruptionCheck

  /** «Controllo non disponibile» (occupato, I/O, disco pieno): una fermata riprovabile che non cambia niente. */
  data class Unavailable(val problem: DatabaseProblem, val reason: String, val error: Throwable) : CorruptionCheck
}

// --- il lucchetto e le scritture atomiche -----------------------------------------------------------

/**
 * Il lucchetto dei file dei database. **PampAI ha un processo solo**: dentro il processo basta il
 * `synchronized`. Il lucchetto su file (`pampai.db.lock`, uno per la cartella) e' per un secondo
 * processo che non dovrebbe esserci (un componente spostato in un altro processo per sbaglio, uno
 * strumento, una prova): **copre la copia e l'apertura**, cioe' tutto quello che fa [openDatabase]
 * (la lettura della versione, i controlli, le copie, la rotazione, Room) e il cambio d'archivio.
 *
 * Il lucchetto su file si chiede con `tryLock` fino a [DATABASE_LOCK_WAIT_MILLIS]: se non arriva (o il
 * file del lucchetto non si apre) l'apertura si ferma con [DatabaseProblem.BUSY], che si puo' riprovare.
 * **Mai un giro senza lucchetto.** Non e' rientrante: chi lo tiene non lo richiede.
 */
internal object DatabaseLock {
  private val inProcess = Any()

  fun <T> withLock(dir: File, block: () -> T): T = synchronized(inProcess) {
    val channel = try {
      dir.mkdirs()
      RandomAccessFile(File(dir, DATABASE_LOCK_FILE), "rw").channel
    } catch (e: IOException) {
      throw DatabaseUnavailableException(if (isDiskFull(e)) DatabaseProblem.DISK_FULL else DatabaseProblem.BUSY, "il lucchetto dei database non si apre: ${describe(e)}", e)
    }
    channel.use {
      val lock = acquire(it) ?: throw DatabaseUnavailableException(DatabaseProblem.BUSY, "il lucchetto dei database e' tenuto da un altro")
      try {
        block()
      } finally {
        runCatching { lock.release() }
      }
    }
  }

  private fun acquire(channel: FileChannel): FileLock? {
    val deadline = System.nanoTime() + DATABASE_LOCK_WAIT_MILLIS * 1_000_000
    while (true) {
      // Nella stessa JVM un lucchetto gia' preso da un altro canale e' un'eccezione: e' lo stesso «occupato».
      val lock = try {
        channel.tryLock()
      } catch (e: OverlappingFileLockException) {
        null
      } catch (e: IOException) {
        Log.w(TAG, "il lucchetto dei database non si prende", e)
        null
      }
      if (lock != null) return lock
      if (System.nanoTime() >= deadline) return null
      Thread.sleep(50)
    }
  }
}

/** Il segno di un archivio che SQLite ha trovato rovinato dopo un'apertura riuscita. */
internal fun corruptMarker(file: File): File = File(file.parentFile, "${file.name}.corrupt")

/**
 * Scrive [text] in [target] in modo atomico: un file temporaneo con un nome solo suo, fino al disco, e
 * poi una rinomina che sostituisce il vecchio. Chi legge trova il file vecchio o quello nuovo, mai uno a
 * meta'. Lancia se non ci riesce. Solo per i file nostri (stato, segni, registro, avvisi).
 */
internal fun writeAtomically(target: File, text: String) {
  val dir = target.parentFile ?: throw IOException("cartella sconosciuta per ${target.name}")
  dir.mkdirs()
  val temp = exclusiveTemp(dir, "${target.name}.")
  try {
    FileOutputStream(temp).use { output ->
      output.write(text.toByteArray(Charsets.UTF_8))
      output.flush()
      output.fd.sync()
    }
    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
  } finally {
    if (temp.exists()) temp.delete()
  }
}

/**
 * Un file temporaneo nuovo, solo nostro: `<prefisso><n>.tmp` con il primo `n` per cui ne' il file ne' i
 * suoi file accanto esistono, creato in modo esclusivo (`createNewFile` fallisce se un altro l'ha appena
 * creato). Un resto che non si e' potuto togliere non si riusa: si salta.
 */
internal fun exclusiveTemp(dir: File, prefix: String): File {
  for (n in 0 until 10_000) {
    val candidate = File(dir, "$prefix$n.tmp")
    if (SQLITE_SUFFIXES.any { File(candidate.path + it).exists() }) continue
    if (candidate.createNewFile()) return candidate
  }
  throw IOException("nessun nome temporaneo libero per $prefix")
}

// --- il registro delle copie ------------------------------------------------------------------------

/** Una copia annotata nel registro: [verified] vero per una copia controllata, falso per una grezza. */
internal data class CopyEntry(val name: String, val version: Int, val sha256: String, val verified: Boolean, val atMillis: Long)

/**
 * Il registro delle copie di un archivio (`<nome>.copie`, scritto in modo atomico): una riga per copia,
 * `nome|versione|sha256|controllata o grezza|ora`. E' l'unica fonte per la rotazione e per il riuso: una
 * copia che non c'e' (fatta da una PampAI di prima, da una persona, rovinata) non si tocca mai e non
 * occupa posti. Un registro che non si legge vale «non so»: niente rotazione, niente riuso, e non si
 * riscrive.
 */
internal class CopyRegistry(private val dir: File, private val name: String) {
  val file: File get() = File(dir, "$name.copie")

  /** Le voci, o null se il registro c'e' e non si legge. */
  fun read(): List<CopyEntry>? = try {
    if (!file.exists()) {
      emptyList()
    } else {
      file.readLines().filter { it.isNotBlank() }.map { line ->
        val parts = line.split('|')
        if (parts.size != 5) throw IOException("riga del registro delle copie non valida")
        CopyEntry(parts[0], parts[1].toInt(), parts[2], parts[3] == "controllata", parts[4].toLong())
      }
    }
  } catch (e: Exception) {
    Log.w(TAG, "il registro delle copie non si legge: niente rotazione e niente riuso", e)
    null
  }

  fun write(entries: List<CopyEntry>) {
    writeAtomically(file, entries.joinToString("") { "${it.name}|${it.version}|${it.sha256}|${if (it.verified) "controllata" else "grezza"}|${it.atMillis}\n" })
  }

  /** Aggiunge una voce; se il registro non si legge o non si scrive, la copia resta fuori dal registro (e quindi non si tocca mai). */
  fun add(entry: CopyEntry) {
    val entries = read() ?: return
    try {
      write(entries.filter { it.name != entry.name } + entry)
    } catch (e: Exception) {
      Log.w(TAG, "la copia ${entry.name} non entra nel registro: resta, e la rotazione non la tocca", e)
    }
  }
}

// --- la firma di prima ----------------------------------------------------------------------------

/** La firma di prima, per le prove: il database [name] dell'app, verso la versione dell'app. */
internal fun backupBeforeMigration(context: Context, name: String): BackupResult =
  backupBeforeMigration(context.getDatabasePath(name), PAMPAI_DB_VERSION)

// --- la preparazione e la copia di sicurezza -------------------------------------------------------

/**
 * Quello che si fa prima che Room tocchi l'archivio [file]: la versione e, se l'app la cambia, la copia
 * di sicurezza. Non scrive mai sull'originale, salvo il punto di controllo del WAL nella fotografia.
 *
 * - **Nessun file**: Room ne creera' uno. Ma dei file accanto senza il loro database non si toccano: ci
 *   si ferma ([DatabaseProblem.ORPHAN_SIDES]). Cosi' anche un database vuoto con un WAL o un giornale
 *   pieni (SQLite li toglierebbe): copia grezza e fermata.
 * - **La versione** si legge in sola lettura (SQLite legge anche il WAL).
 *   - Se la sola lettura non riesce per un **giornale caldo** (un'interruzione in modo giornale), si fa
 *     una copia grezza e la versione si legge su una copia di prova (aperta in scrittura e tolta dopo):
 *     l'originale lo ripristina l'apertura di Room, come fa SQLite.
 *   - Se no, ci si ferma ([BackupResult.Stop]): «rovinato» se SQLite lo dice, se no la causa vera; con
 *     un WAL o un giornale non vuoti prima si fa una copia grezza. Niente si apre in scrittura.
 * - **Piu' nuova** di quella dell'app: [BackupResult.Newer], e ci si ferma senza scrivere niente.
 * - **Uguale**, o 0 (mai preparato da Room): niente copia.
 * - **Piu' vecchia**: la fotografia coerente e la copia controllata ([copyBeforeMigration]).
 */
internal fun backupBeforeMigration(
  file: File,
  targetVersion: Int,
  now: Long = System.currentTimeMillis(),
  files: DatabaseFiles = RealDatabaseFiles,
): BackupResult {
  if (file.parentFile == null) return BackupResult.Failed("cartella del database sconosciuta")
  if (!file.exists()) {
    val orphans = SIDE_SUFFIXES.filter { File(file.path + it).exists() }
    if (orphans.isEmpty()) return BackupResult.NotNeeded
    return BackupResult.Stop(DatabaseProblem.ORPHAN_SIDES, "file accanto senza il loro database: ${orphans.joinToString { file.name + it }}", null)
  }
  val fullSides = DATA_SIDES.filter { File(file.path + it).length() > 0 }
  if (file.length() == 0L && fullSides.isNotEmpty()) {
    val raw = rawCopyOrNull(file, -1, now, files)
    return BackupResult.Stop(DatabaseProblem.ORPHAN_SIDES, "database vuoto con ${fullSides.joinToString { file.name + it }} non vuoti", raw)
  }

  val version = try {
    openReadOnly(file).use { it.version }
  } catch (e: Exception) {
    return if (hasHotJournal(file)) afterHotJournal(file, targetVersion, now, files) else stopUnreadable(file, e, fullSides, now, files)
  }
  return when {
    version > targetVersion -> BackupResult.Newer(version)
    version <= 0 || version == targetVersion -> BackupResult.NotNeeded
    else -> copyBeforeMigration(file, version, targetVersion, now, files)
  }
}

/** La sola lettura non riesce e non e' un giornale caldo: copia grezza (se c'e' qualcosa accanto) e fermata. */
private fun stopUnreadable(file: File, error: Exception, fullSides: List<String>, now: Long, files: DatabaseFiles): BackupResult.Stop {
  val problem = when {
    isCorruption(error) -> DatabaseProblem.CORRUPT
    isBusy(error) -> DatabaseProblem.BUSY
    isDiskFull(error) -> DatabaseProblem.DISK_FULL
    else -> DatabaseProblem.OPEN_FAILED
  }
  Log.w(TAG, "${file.name} non si apre in sola lettura ($problem): non lo tocco", error)
  // Occupato o disco pieno: la causa passa, e una copia di un file che un altro scrive non servirebbe.
  val raw = if (fullSides.isNotEmpty() && problem != DatabaseProblem.BUSY && problem != DatabaseProblem.DISK_FULL) rawCopyOrNull(file, -1, now, files) else null
  return BackupResult.Stop(problem, "sola lettura: ${describe(error)}", raw)
}

/**
 * Un giornale caldo: l'originale si ripristina solo aprendolo in scrittura (lo fara' Room). Prima la
 * copia grezza di tutto, poi la versione letta su una copia di prova.
 */
private fun afterHotJournal(file: File, targetVersion: Int, now: Long, files: DatabaseFiles): BackupResult {
  val raw = try {
    rawCopy(file, readHeaderVersion(file), now, files)
  } catch (e: Exception) {
    val problem = if (isDiskFull(e)) DatabaseProblem.DISK_FULL else DatabaseProblem.OPEN_FAILED
    return BackupResult.Stop(problem, "giornale caldo, e la copia grezza non riesce: ${describe(e)}", null)
  }
  val version = try {
    onTrialCopy(raw, files) { it.version }
  } catch (e: Exception) {
    val problem = if (isCorruption(e)) DatabaseProblem.CORRUPT else DatabaseProblem.OPEN_FAILED
    return BackupResult.Stop(problem, "giornale caldo, e la copia di prova non si apre: ${describe(e)}", raw)
  }
  return if (version > targetVersion) BackupResult.Newer(version) else BackupResult.Raw(raw, "giornale caldo: copia grezza prima che l'apertura lo annulli")
}

/**
 * Una copia di prova di [source] (con i suoi file accanto) in un temporaneo, aperta in scrittura (SQLite
 * ripristina il giornale caldo sulla copia), letta con [read] e tolta.
 */
private fun <T> onTrialCopy(source: File, files: DatabaseFiles, read: (SQLiteDatabase) -> T): T {
  val dir = source.parentFile ?: throw IOException("cartella sconosciuta")
  val trial = exclusiveTemp(dir, "${source.name}.prova.")
  try {
    for (suffix in SQLITE_SUFFIXES.filter { it != "-shm" && File(source.path + it).exists() }) files.copy(File(source.path + suffix), File(trial.path + suffix))
    val params = SQLiteDatabase.OpenParams.Builder()
      .setOpenFlags(SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
      .setErrorHandler(KeepFileOnCorruption)
      .build()
    return SQLiteDatabase.openDatabase(trial, params).use(read)
  } finally {
    deleteGroup(trial, files)
  }
}

/**
 * La copia controllata prima di una migrazione, da [version] a [targetVersion].
 *
 * - **La fotografia coerente** ([takeSnapshot]): senza WAL si legge in sola lettura; con un WAL non
 *   vuoto si apre in scrittura e si porta il WAL nel file principale (`wal_checkpoint(TRUNCATE)`): l'unica
 *   scrittura sull'originale prima di Room. Poi si copia il solo file principale.
 * - La copia e' buona solo con **gli stessi byte** (SHA-256), `quick_check` = `ok`, la `user_version`
 *   giusta e le stesse righe. Si scrive in un temporaneo solo suo e prende il nome vero
 *   (`<nome>.v<versione>-backup`, o `….<ora>` se e' preso, anche da un file che il registro non conosce)
 *   solo dopo il controllo; poi va nel registro.
 * - Se il registro ha gia' una copia controllata della stessa versione con gli stessi byte (ricontrollati
 *   sul file), non se ne fa un'altra.
 * - Se la fotografia o la copia non riescono: una **copia grezza** di tutti i file.
 * - Dopo una copia controllata, la rotazione del registro ([pruneCopies]).
 */
private fun copyBeforeMigration(file: File, version: Int, targetVersion: Int, now: Long, files: DatabaseFiles): BackupResult {
  val dir = file.parentFile ?: return BackupResult.Failed("cartella del database sconosciuta")
  val snapshot = try {
    takeSnapshot(file)
  } catch (e: Exception) {
    Log.w(TAG, "la fotografia del database non si fa: copia grezza", e)
    return rawCopyResult(file, version, now, files, "fotografia non riuscita: ${describe(e)}")
  }
  if (snapshot.version > targetVersion) return BackupResult.Newer(snapshot.version)
  if (snapshot.version == targetVersion || snapshot.version <= 0) return BackupResult.NotNeeded

  val digest = try {
    sha256(file)
  } catch (e: Exception) {
    return rawCopyResult(file, snapshot.version, now, files, "l'originale non si legge: ${describe(e)}")
  }
  val registry = CopyRegistry(dir, file.name)
  reusableCopy(dir, registry, snapshot.version, digest)?.let { return BackupResult.AlreadyThere(it, snapshot.version) }

  var reason = "la copia non passa il controllo"
  var promoted: File? = null
  for (attempt in 1..2) {
    val temp = try {
      exclusiveTemp(dir, "${file.name}.v${snapshot.version}-backup.")
    } catch (e: IOException) {
      reason = describe(e)
      break
    }
    try {
      files.copy(file, temp)
      val problem = verifyCopy(temp, snapshot.version, digest, snapshot.facts)
      if (problem == null) {
        deleteSides(temp, files)
        val target = freeName(dir, "${file.name}.v${snapshot.version}-backup") { base, n -> "$base.${now + n}" }
        if (!files.rename(temp, target)) throw IOException("la copia non prende il suo nome")
        target.setLastModified(now)
        promoted = target
        break
      }
      reason = problem
    } catch (e: Exception) {
      reason = describe(e)
    } finally {
      // Una copia che non passa si toglie: aveva un nome temporaneo solo suo, non e' di nessuno.
      deleteGroup(temp, files)
    }
  }
  val done = promoted ?: return rawCopyResult(file, snapshot.version, now, files, reason)
  registry.add(CopyEntry(done.name, snapshot.version, digest, verified = true, atMillis = now))
  // La rotazione e' fuori dal giro della copia: un suo errore non deve togliere la copia appena fatta.
  try {
    pruneCopies(dir, file.name, now, files)
  } catch (e: Exception) {
    Log.w(TAG, "rotazione delle copie non riuscita: restano tutte", e)
  }
  return BackupResult.Done(done, snapshot.version)
}

/** Quello che si legge dell'originale per controllare la copia. */
private class Snapshot(val version: Int, val facts: DatabaseFacts)

/**
 * La fotografia coerente dell'originale. Senza un WAL non vuoto: sola lettura, niente si scrive (in
 * modo giornale, senza un giornale caldo, il file principale ha gia' tutto). Con un WAL non vuoto: si
 * apre in scrittura col WAL, senza mai cancellare (il gestore d'errore che lascia il file com'e', e
 * `NO_LOCALIZED_COLLATORS`: Android non scrive la lingua in `android_metadata`), si porta tutto il WAL
 * nel file principale con `PRAGMA wal_checkpoint(TRUNCATE)`, si leggono versione e righe e si chiude.
 * Lancia se qualcosa non va: occupato, o il WAL che non si svuota.
 */
private fun takeSnapshot(file: File): Snapshot {
  if (File(file.path + "-wal").length() == 0L) return openReadOnly(file).use { Snapshot(it.version, readFacts(it)) }
  val params = SQLiteDatabase.OpenParams.Builder()
    .setOpenFlags(SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
    .setErrorHandler(KeepFileOnCorruption)
    .build()
  return SQLiteDatabase.openDatabase(file, params).use { db ->
    db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
      if (!cursor.moveToFirst() || cursor.getInt(0) != 0) throw IOException("il WAL non si porta nel file principale (occupato)")
    }
    Snapshot(db.version, readFacts(db))
  }.also {
    // Chiuso l'ultimo collegamento il WAL e' vuoto: il file principale ha tutto.
    if (File(file.path + "-wal").length() > 0) throw IOException("dopo il punto di controllo il WAL non e' vuoto")
  }
}

/** Un giornale caldo comincia con la sua firma: uno svuotato (TRUNCATE o PERSIST) no. */
private fun hasHotJournal(file: File): Boolean = runCatching {
  val journal = File(file.path + "-journal")
  if (!journal.exists()) return@runCatching false
  RandomAccessFile(journal, "r").use { raf ->
    val head = ByteArray(8)
    raf.length() >= 8 && raf.read(head) == 8 && head.contentEquals(JOURNAL_MAGIC)
  }
}.getOrDefault(false)

private val JOURNAL_MAGIC = byteArrayOf(0xd9.toByte(), 0xd5.toByte(), 0x05, 0xf9.toByte(), 0x20, 0xa1.toByte(), 0x63, 0xd7.toByte())

/**
 * Il controllo della copia: gli stessi byte, `quick_check`, la versione, le righe. Null se va bene,
 * altrimenti il motivo. La copia si apre in sola lettura (anche lei senza mai cancellarla).
 */
private fun verifyCopy(copy: File, version: Int, digest: String, facts: DatabaseFacts): String? {
  if (sha256(copy) != digest) return "la copia non ha gli stessi byte"
  return try {
    openReadOnly(copy).use { db ->
      val check = quickCheckLines(db)
      when {
        check != listOf("ok") -> "quick_check della copia: ${check.take(3).joinToString("; ").ifEmpty { "nessuna risposta" }}"
        db.version != version -> "la copia e' alla versione ${db.version}, non alla $version"
        readFacts(db) != facts -> "la copia non ha le stesse righe"
        else -> null
      }
    }
  } catch (e: Exception) {
    "la copia non si apre: ${describe(e)}"
  }
}

/**
 * Una copia controllata del registro, della stessa versione, con lo stesso SHA-256 annotato e ancora
 * quello sul file (ricontrollato), senza file accanto con dati. Solo cosi' si riusa.
 */
private fun reusableCopy(dir: File, registry: CopyRegistry, version: Int, digest: String): File? {
  val entries = registry.read() ?: return null
  return entries.asSequence()
    .filter { it.verified && it.version == version && it.sha256 == digest }
    .map { File(dir, it.name) }
    .firstOrNull { copy ->
      copy.isFile && DATA_SIDES.none { File(copy.path + it).length() > 0 } && runCatching { sha256(copy) == digest }.getOrDefault(false)
    }
}

private fun rawCopyResult(file: File, version: Int, now: Long, files: DatabaseFiles, reason: String): BackupResult = try {
  BackupResult.Raw(rawCopy(file, version, now, files), reason)
} catch (e: Exception) {
  BackupResult.Failed("$reason; nemmeno la copia grezza: ${describe(e)}")
}

private fun rawCopyOrNull(file: File, version: Int, now: Long, files: DatabaseFiles): File? = try {
  rawCopy(file, version, now, files)
} catch (e: Exception) {
  Log.w(TAG, "copia grezza di ${file.name} non riuscita", e)
  null
}

/**
 * La copia grezza: tutti i file del gruppo che portano dati, byte per byte, controllati coi byte e
 * basta, in `<nome>.v<versione>-grezza-<ora>`. Per quando SQLite non apre l'originale o la copia
 * controllata non riesce: e' meglio di niente, ma non e' controllata, e la rotazione non la tocca mai.
 * Va nel registro come «grezza».
 */
internal fun rawCopy(file: File, version: Int, now: Long, files: DatabaseFiles = RealDatabaseFiles): File {
  val dir = file.parentFile ?: throw IOException("cartella del database sconosciuta")
  val label = if (version > 0) "$version" else "x"
  // Un avvio che fallisce e si riprova non lascia una copia grezza nuova a ogni giro.
  existingRawCopy(file, label)?.let { return it }
  val temp = exclusiveTemp(dir, "${file.name}.v$label-grezza.")
  try {
    val present = (listOf("") + DATA_SIDES).filter { File(file.path + it).exists() }
    for (suffix in present) {
      val source = File(file.path + suffix)
      val destination = File(temp.path + suffix)
      files.copy(source, destination)
      if (!sameBytes(source, destination)) throw IOException("la copia grezza di ${source.name} non ha gli stessi byte")
    }
    val target = freeName(dir, "${file.name}.v$label-grezza-$now") { base, n -> "$base-$n" }
    // Prima i file accanto, il database per ultimo: un'interruzione lascia al piu' dei file accanto
    // soli, che i resti riconoscono come nostri.
    for (suffix in present.filter { it.isNotEmpty() } + "") {
      if (!files.rename(File(temp.path + suffix), File(target.path + suffix))) throw IOException("la copia grezza non prende il suo nome")
    }
    val digest = runCatching { sha256(target) }.getOrDefault("")
    CopyRegistry(dir, file.name).add(CopyEntry(target.name, version, digest, verified = false, atMillis = now))
    return target
  } finally {
    deleteGroup(temp, files)
  }
}

/**
 * Una copia grezza gia' fatta degli stessi file con gli stessi byte (`<nome>.v<versione>-grezza-<ora>`,
 * i file accanto compresi, ne' uno in piu' ne' uno in meno), se c'e'.
 */
private fun existingRawCopy(file: File, label: String): File? {
  val dir = file.parentFile ?: return null
  val pattern = Regex("""${Regex.escape(file.name)}\.v$label-grezza-\d+(-\d+)?""")
  val wanted = listOf("") + DATA_SIDES
  val present = wanted.filter { File(file.path + it).exists() }.toSet()
  return dir.listFiles().orEmpty().filter { it.isFile && pattern.matches(it.name) }.firstOrNull { copy ->
    wanted.all { suffix ->
      val copied = File(copy.path + suffix)
      if (suffix in present) sameBytes(File(file.path + suffix), copied) else !copied.exists()
    }
  }
}

// --- il controllo dopo un archivio segnato rovinato --------------------------------------------------

/**
 * Al primo avvio dopo che SQLite ha trovato una pagina rovinata (il segno `<nome>.corrupt`): `PRAGMA
 * quick_check` in sola lettura (con un giornale caldo, su una copia di prova). Tre esiti, e nessuno
 * tocca l'archivio: «integro» ([CorruptionCheck.Healthy], chi chiama toglie il segno), «rovinato» solo
 * se SQLite lo dice ([CorruptionCheck.Damaged]), «controllo non disponibile» per ogni altro errore
 * ([CorruptionCheck.Unavailable]: il segno resta, e si riprova).
 */
internal fun checkMarkedCorruption(file: File, files: DatabaseFiles = RealDatabaseFiles): CorruptionCheck {
  if (!corruptMarker(file).exists()) return CorruptionCheck.None
  // Il segno senza il suo archivio: lo guardera' la preparazione (file accanto, o un archivio da creare).
  if (!file.exists()) return CorruptionCheck.Healthy
  return try {
    val lines = if (hasHotJournal(file)) onTrialCopy(file, files, ::quickCheckLines) else openReadOnly(file).use(::quickCheckLines)
    if (lines == listOf("ok")) CorruptionCheck.Healthy else CorruptionCheck.Damaged("quick_check: ${lines.take(3).joinToString("; ").ifEmpty { "nessuna risposta" }}")
  } catch (e: Exception) {
    when {
      isCorruption(e) -> CorruptionCheck.Damaged(describe(e))
      isBusy(e) -> CorruptionCheck.Unavailable(DatabaseProblem.BUSY, describe(e), e)
      isDiskFull(e) -> CorruptionCheck.Unavailable(DatabaseProblem.DISK_FULL, describe(e), e)
      else -> CorruptionCheck.Unavailable(DatabaseProblem.CHECK_UNAVAILABLE, describe(e), e)
    }
  }
}

private fun quickCheckLines(db: SQLiteDatabase): List<String> =
  db.rawQuery("PRAGMA quick_check", null).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }

// --- le letture ----------------------------------------------------------------------------------

/** Quello che serve per controllare una copia: la versione e le righe di ogni tabella. */
internal data class DatabaseFacts(val version: Int, val rows: Map<String, Long>)

/**
 * `user_version` e le righe di ogni tabella, in sola lettura (SQLite legge anche il WAL, se c'e').
 * Null se SQLite non lo apre. Una tabella che non si conta vale -1, da tutte e due le parti: per questo
 * le righe sono solo una prova in piu', mai l'unico controllo.
 */
internal fun readFacts(file: File): DatabaseFacts? = runCatching { openReadOnly(file).use { readFacts(it) } }.getOrNull()

private fun readFacts(db: SQLiteDatabase): DatabaseFacts {
  val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'", null).use { cursor ->
    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
  }
  val rows = tables.sorted().associateWith { table ->
    runCatching {
      db.rawQuery("SELECT COUNT(*) FROM `${table.replace("`", "``")}`", null).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else -1L }
    }.getOrDefault(-1L)
  }
  return DatabaseFacts(db.version, rows)
}

/** `user_version`, con un'apertura in sola lettura chiusa subito; se SQLite non la apre, dall'intestazione. */
internal fun readVersion(file: File): Int = runCatching {
  openReadOnly(file).use { it.version }
}.getOrElse { readHeaderVersion(file) }

/**
 * Un'apertura in sola lettura che non cancella mai il file. Senza un gestore d'errore Android usa
 * `DefaultDatabaseErrorHandler`, che davanti a un file rovinato **lo cancella**, anche in sola
 * lettura e anche solo per leggere la versione.
 */
private fun openReadOnly(file: File): SQLiteDatabase =
  SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS, KeepFileOnCorruption)

/** Il gestore d'errore che lascia il file com'e': lo dice nel registro e basta. */
private val KeepFileOnCorruption = DatabaseErrorHandler { db ->
  Log.w(TAG, "SQLite dice che ${File(db.path).name} e' rovinato: qui non si tocca")
}

/**
 * La versione scritta nell'intestazione del file, dove `user_version` sta in 4 byte all'offset 60:
 * per quando SQLite non apre il database in sola lettura. -1 se il file e' troppo corto o non comincia
 * come un database SQLite: i byte di un file rovinato non sono una versione.
 */
internal fun readHeaderVersion(file: File): Int = runCatching {
  RandomAccessFile(file, "r").use { raf ->
    if (raf.length() < 64) return@use -1
    val magic = ByteArray(SQLITE_MAGIC.size).also { raf.readFully(it) }
    if (!magic.contentEquals(SQLITE_MAGIC)) return@use -1
    raf.seek(60)
    raf.readInt()
  }
}.getOrDefault(-1)

/** L'inizio di ogni database SQLite: «SQLite format 3» e uno zero. */
private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

// --- i resti e la rotazione ------------------------------------------------------------------------

/**
 * I resti di una copia o di una scrittura interrotte (un processo ucciso a meta'), **tutti nostri**,
 * accanto all'archivio [name]:
 *
 * - i temporanei delle copie, con i loro file accanto (`….v6-backup.tmp` di prima delle correzioni,
 *   `….v6-backup.<n>.tmp`, `….vx-grezza.<n>.tmp-wal`…), e quelli delle copie di prova;
 * - i temporanei dei file di stato scritti in modo atomico (`<nome>.recovered.<n>.tmp`, `.copie`, …);
 * - i file accanto di una copia rimasti senza la loro copia (una promozione interrotta).
 *
 * Mai la `v3-backup` storica, coi suoi file; mai le copie, i file degli archivi e quelli dell'app. Un
 * resto che non si toglie resta li': nessuno lo riusa ([exclusiveTemp] lo salta).
 */
internal fun removeLeftovers(dir: File, name: String, files: DatabaseFiles) {
  val escaped = Regex.escape(name)
  val copyTemp = Regex("""$escaped\.v(\d+|x)-(backup|grezza)[^/]*\.tmp(-wal|-shm|-journal)?""")
  val trialTemp = Regex("""$escaped\.prova\.\d+\.tmp(-wal|-shm|-journal)?""")
  val stateTemp = Regex("""$escaped\.(moving|corrupt|recovered|copie|storia|storia-vista)\.\d+\.tmp""")
  val copySide = Regex("""($escaped\.v(\d+|x)-(backup|grezza)[^/]*?)(-wal|-shm|-journal)""")
  for (candidate in dir.listFiles().orEmpty()) {
    if (!candidate.isFile) continue
    val fileName = candidate.name
    if (fileName.startsWith("$name$V3_BACKUP")) continue
    val orphanSide = copySide.matchEntire(fileName)?.let { !File(dir, it.groupValues[1]).exists() } ?: false
    if (copyTemp.matches(fileName) || trialTemp.matches(fileName) || stateTemp.matches(fileName) || orphanSide) {
      if (!files.delete(candidate)) Log.w(TAG, "resto $fileName non tolto")
    }
  }
}

/** I temporanei dello stato dell'archivio e del lucchetto, che non dipendono da un archivio. */
internal fun removeDirectoryLeftovers(dir: File, files: DatabaseFiles) {
  val stateTemp = Regex("""pampai-archivio\.txt\.\d+\.tmp""")
  for (candidate in dir.listFiles().orEmpty()) {
    if (candidate.isFile && stateTemp.matches(candidate.name) && !files.delete(candidate)) Log.w(TAG, "resto ${candidate.name} non tolto")
  }
}

/**
 * La rotazione delle copie **controllate del registro** dell'archivio [name]. Si tengono sempre:
 *
 * - le copie delle **ultime due versioni diverse** fra quelle del registro;
 * - la copia della **v7**, l'ultima prima della 4.0 (e la `v3-backup` storica, che non e' nel registro);
 * - ogni copia piu' giovane di **30 giorni** (l'ora e' quella del registro).
 *
 * Le altre si tolgono, prima i file accanto e il database per ultimo, e escono dal registro. Una voce il
 * cui file non c'e' piu' esce dal registro. Tutto quello che il registro non conosce (copie grezze,
 * copie di prima, file di altri) non si tocca e non occupa posti. Con un registro che non si legge, niente.
 */
internal fun pruneCopies(dir: File, name: String, now: Long, files: DatabaseFiles = RealDatabaseFiles) {
  val registry = CopyRegistry(dir, name)
  val entries = registry.read() ?: return
  val present = entries.filter { File(dir, it.name).isFile }
  val verified = present.filter { it.verified }
  val latest = verified.map { it.version }.distinct().sortedDescending().take(2).toSet()
  val removed = verified.filter { entry ->
    entry.version != 3 && entry.version != LAST_VERSION_BEFORE_4_0 && entry.version !in latest && now - entry.atMillis > KEEP_COPIES_MILLIS
  }.filter { entry ->
    Log.i(TAG, "rotazione: tolgo la copia della v${entry.version} (${entry.name})")
    deleteGroup(File(dir, entry.name), files)
    !File(dir, entry.name).exists()
  }
  val kept = present - removed.toSet()
  if (kept != entries) registry.write(kept)
}

/** Toglie un gruppo di file **nostri** (un temporaneo, una copia): prima i file accanto, il database per ultimo. */
private fun deleteGroup(base: File, files: DatabaseFiles) {
  (SIDE_SUFFIXES + "").forEach { suffix -> File(base.path + suffix).takeIf { it.exists() }?.let { files.delete(it) } }
}

/** Toglie i file accanto che un'apertura in sola lettura lascia vicino a una copia nostra (vuoti). */
private fun deleteSides(base: File, files: DatabaseFiles) {
  SIDE_SUFFIXES.forEach { suffix -> File(base.path + suffix).takeIf { it.exists() }?.let { files.delete(it) } }
}

/** Il primo nome libero (con i file accanto): [base], poi quelli che [next] costruisce. */
private fun freeName(dir: File, base: String, next: (String, Int) -> String): File {
  fun taken(candidate: File) = SQLITE_SUFFIXES.any { File(candidate.path + it).exists() }
  var candidate = File(dir, base)
  var n = 0
  while (taken(candidate)) candidate = File(dir, next(base, n++))
  return candidate
}

// --- gli errori ----------------------------------------------------------------------------------

private fun chain(error: Throwable): List<Throwable> = generateSequence(error) { it.cause.takeIf { cause -> cause !== it } }.take(10).toList()

/**
 * Vero solo per un file davvero rovinato: SQLite dice «corrotto» (`SQLITE_CORRUPT`) o «questo non e' un
 * database» (`SQLITE_NOTADB`), che Android traduce tutti e due in `SQLiteDatabaseCorruptException`.
 * Si guarda tutta la catena delle cause (Room e l'open helper a volte avvolgono l'errore).
 */
internal fun isCorruption(error: Throwable): Boolean = chain(error).any { e ->
  e is android.database.sqlite.SQLiteDatabaseCorruptException ||
    (e is android.database.sqlite.SQLiteException && e.message.orEmpty().let { it.contains("file is not a database") || it.contains("database disk image is malformed") })
}

internal fun isBusy(error: Throwable): Boolean = chain(error).any { it is SQLiteDatabaseLockedException || it.message.orEmpty().contains("database is locked") }

internal fun isDiskFull(error: Throwable): Boolean = chain(error).any {
  it is SQLiteFullException || it.message.orEmpty().contains("No space left", ignoreCase = true) || it.message.orEmpty().contains("disk is full")
}

// --- i byte ---------------------------------------------------------------------------------------

/** Lo SHA-256 di un file, in esadecimale. */
internal fun sha256(file: File): String {
  val digest = MessageDigest.getInstance("SHA-256")
  FileInputStream(file).use { input ->
    val buffer = ByteArray(64 * 1024)
    while (true) {
      val read = input.read(buffer)
      if (read < 0) break
      digest.update(buffer, 0, read)
    }
  }
  return digest.digest().joinToString("") { "%02x".format(it) }
}

/** Gli stessi byte, letti a pezzi: per controllare una copia di un file che SQLite non apre. */
internal fun sameBytes(a: File, b: File): Boolean {
  if (!a.exists() || !b.exists() || a.length() != b.length()) return false
  FileInputStream(a).buffered().use { left ->
    FileInputStream(b).buffered().use { right ->
      val l = ByteArray(64 * 1024)
      val r = ByteArray(64 * 1024)
      while (true) {
        val n = left.readNBytesCompat(l)
        val m = right.readNBytesCompat(r)
        if (n != m) return false
        if (n <= 0) return true
        for (i in 0 until n) if (l[i] != r[i]) return false
      }
    }
  }
}

/** Legge finche' il buffer e' pieno o il file e' finito (readNBytes c'e' solo da Android 13). */
private fun java.io.InputStream.readNBytesCompat(buffer: ByteArray): Int {
  var total = 0
  while (total < buffer.size) {
    val read = read(buffer, total, buffer.size - total)
    if (read < 0) break
    total += read
  }
  return total
}

/** L'errore in breve: il tipo e il messaggio, su una riga. */
internal fun describe(e: Throwable): String = "${e::class.java.simpleName}: ${e.message.orEmpty()}".replace('\n', ' ').take(300)
