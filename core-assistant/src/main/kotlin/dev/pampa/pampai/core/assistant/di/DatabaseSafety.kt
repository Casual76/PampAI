package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteOutOfMemoryException
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import android.database.sqlite.SQLiteTableLockedException
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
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
 * - **aperture**, quando tutto e' in ordine. **Prima di Room l'originale non si apre mai in scrittura**
 *   (terzo giro, Neon D2), nemmeno per il WAL: si leggono i suoi byte e, in sola lettura, le sue righe; il
 *   punto di controllo si fa sulla copia ([walCopy]);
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
   * byte dell'originale (o, se l'originale ha un WAL con dati, i suoi byte copiati e poi consolidati sulla
   * copia), `quick_check` buono, `user_version` uguale a [version] e le stesse righe. E' nel registro.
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

/**
 * Una copia annotata nel registro: [verified] vero per una copia controllata, falso per una grezza.
 * [sha256] e' l'impronta del file della copia; [source] quella dell'originale da cui viene (il file e il
 * suo WAL, vedi [groupDigest]): senza WAL sono uguali.
 */
internal data class CopyEntry(val name: String, val version: Int, val sha256: String, val verified: Boolean, val atMillis: Long, val source: String = sha256)

/**
 * Il registro delle copie di un archivio (`<nome>.copie`, scritto in modo atomico): una riga per copia,
 * `nome|versione|sha256|controllata o grezza|ora|sha256 dell'originale` (l'ultimo campo manca nelle righe
 * del secondo giro, e vale come il terzo). E' l'unica fonte per la rotazione e per il riuso: una copia che
 * non c'e' (fatta da una PampAI di prima, da una persona, rovinata) non si tocca mai e non occupa posti.
 * Un registro che non si legge, o con una riga che non torna (un tipo che non e' «controllata» o «grezza»,
 * un nome che non e' di una copia di questo archivio: terzo giro, Neon D8), vale «non so»: niente
 * rotazione, niente riuso, e non si riscrive.
 */
internal class CopyRegistry(private val dir: File, private val name: String) {
  val file: File get() = File(dir, "$name.copie")

  /** Le voci, o null se il registro c'e' e non si legge o ha metadati incoerenti. */
  fun read(): List<CopyEntry>? = try {
    if (!file.exists()) {
      emptyList()
    } else {
      file.readLines().filter { it.isNotBlank() }.map { line ->
        val parts = line.split('|')
        if (parts.size != 5 && parts.size != 6) throw IOException("riga del registro delle copie non valida")
        val entryName = parts[0]
        val match = copyName.matchEntire(entryName) ?: throw IOException("nome di copia non valido nel registro")
        if (SIDE_SUFFIXES.any { entryName.endsWith(it) }) throw IOException("nome di copia non valido nel registro")
        val nameVersion = match.groupValues[1]
        val nameFamily = match.groupValues[2]
        val version = parts[1].toInt()
        val verified = when (parts[3]) {
          "controllata" -> true
          "grezza" -> false
          else -> throw IOException("tipo di copia sconosciuto nel registro")
        }
        val expectedFamily = if (verified) "backup" else "grezza"
        if (nameFamily != expectedFamily) throw IOException("famiglia del nome incoerente col tipo nel registro")
        val versionMatches = if (nameVersion == "x") version <= 0 else version > 0 && nameVersion == version.toString()
        if (!versionMatches || (verified && version <= 0)) throw IOException("versione incoerente col nome nel registro")
        val digest = parts[2]
        val source = parts.getOrNull(5) ?: digest
        if (!isValidDigest(digest, verified) || !isValidDigest(source, verified)) throw IOException("impronta non valida nel registro")
        CopyEntry(entryName, version, digest, verified, parts[4].toLong(), source)
      }
    }
  } catch (e: Exception) {
    Log.w(TAG, "il registro delle copie non si legge: niente rotazione e niente riuso", e)
    null
  }

  fun write(entries: List<CopyEntry>) {
    writeAtomically(file, entries.joinToString("") { "${it.name}|${it.version}|${it.sha256}|${if (it.verified) "controllata" else "grezza"}|${it.atMillis}|${it.source}\n" })
  }

  private fun isValidDigest(value: String, verified: Boolean): Boolean =
    SHA256_HEX.matches(value) || (!verified && value.isEmpty())

  private val copyName = Regex("""${Regex.escape(name)}\.v(\d+|x)-(backup|grezza)[A-Za-z0-9.\-]*""")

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
 * di sicurezza. **Non apre mai l'originale in scrittura**: ne legge i byte e, in sola lettura, le righe.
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
 * - **Piu' vecchia**: la fotografia in sola lettura e la copia controllata ([copyBeforeMigration]); se
 *   SQLite dice che l'archivio e' rovinato, copia grezza e fermata.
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
  guardWalBeforeRead(file, now, files)?.let { return it }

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

/**
 * Controlla l'intestazione del WAL prima di qualunque apertura in sola lettura (compreso il controllo
 * del marcatore `.corrupt` in `openLocked`) o uscita veloce su versione corrente: un WAL sospetto o
 * danneggiato tenta sempre la copia grezza e ferma Room con [DatabaseProblem.CORRUPT]; un errore di
 * I/O in lettura ferma con causa riprovabile. Null se non c'e' un WAL con dati (o se il file principale
 * non esiste / e' vuoto, gestito dai rami orfani).
 *
 * **D-G1 (.6b2)**: null anche per un file che SQLite butterebbe per intero (firma, dimensione della pagina o
 * checksum dell'intestazione non validi: [WalHeaderCheck.Damaged.sqliteIgnoresWal]) e che non ha niente da
 * perdere ([walHasNothingToLose]): e' quello che il SQLite di Samsung lascia al posto del WAL quando Room chiude e
 * riapre dopo una migrazione. La copia grezza si tenta lo stesso. Un WAL con frame veri si ferma come prima.
 */
internal fun guardWalBeforeRead(file: File, now: Long, files: DatabaseFiles = RealDatabaseFiles): BackupResult.Stop? {
  if (!file.exists() || file.length() == 0L) return null
  val wal = File(file.path + "-wal")
  if (!wal.exists() || (!wal.isDirectory && wal.length() == 0L)) return null
  val walCheck = checkWalHeader(file)
  if (walCheck is WalHeaderCheck.Damaged && walCheck.sqliteIgnoresWal && walHasNothingToLose(file)) {
    // D-G1 (.6b2): il file al posto del WAL non e' un WAL, SQLite lo butta per intero, e non ha un frame da perdere.
    // La copia grezza si tenta lo stesso (si riusa se c'e' gia' coi suoi byte); poi si apre: SQLite lo ignora, e dopo
    // l'apertura [settleWalAfterOpen] lo svuota col punto di controllo di SQLite.
    Log.w(TAG, "il WAL di ${file.name} non e' un WAL (${walCheck.reason}) ma non ha frame da perdere: SQLite lo ignora, si apre")
    rawCopyOrNull(file, readHeaderVersion(file), now, files)
    return null
  }
  return when (walCheck) {
    WalHeaderCheck.Ok -> null
    is WalHeaderCheck.Damaged -> {
      Log.w(TAG, "il WAL di ${file.name} non e' valido (${walCheck.reason}): copia grezza e fermata")
      val raw = rawCopyOrNull(file, readHeaderVersion(file), now, files)
      BackupResult.Stop(DatabaseProblem.CORRUPT, "WAL non valido: ${walCheck.reason}", raw)
    }
    is WalHeaderCheck.IoError -> {
      Log.w(TAG, "controllo WAL di ${file.name} non riuscito", walCheck.error)
      BackupResult.Stop(transientProblem(walCheck.error), "controllo WAL non riuscito: ${describe(walCheck.error)}", null)
    }
  }
}

/** La sola lettura non riesce e non e' un giornale caldo: copia grezza (se c'e' qualcosa accanto) e fermata. */
private fun stopUnreadable(file: File, error: Exception, fullSides: List<String>, now: Long, files: DatabaseFiles): BackupResult.Stop {
  val problem = if (isCorruption(error)) DatabaseProblem.CORRUPT else transientProblem(error)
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
    return BackupResult.Stop(transientProblem(e), "giornale caldo, e la copia grezza non riesce: ${describe(e)}", null)
  }
  val version = try {
    onTrialCopy(raw, files) { it.version }
  } catch (e: Exception) {
    val problem = if (isCorruption(e)) DatabaseProblem.CORRUPT else transientProblem(e)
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
 * La copia controllata prima di una migrazione, da [version] a [targetVersion]. **L'originale non si apre
 * mai in scrittura** (terzo giro, Neon D2): se ne leggono i byte e, in sola lettura, le righe.
 *
 * - **La fotografia** ([takeSnapshot]): la versione e le righe dell'originale, in sola lettura (anche quelle
 *   che stanno solo nel WAL). Una connessione in sola lettura non fa il punto di controllo.
 * - **Senza un WAL con dati** ([plainCopy]): si copia il file principale; la copia e' buona solo con gli
 *   stessi byte (SHA-256), `quick_check` = `ok`, la versione giusta e le stesse righe.
 * - **Con un WAL con dati** ([walCopy]): si copiano i byte di tutto il gruppo e si confrontano file per
 *   file; il controllo si fa sulla copia, e il punto di controllo **della copia** porta il suo WAL nel suo
 *   file. Un WAL che SQLite non riconosce ([walTrusted]) SQLite lo scarterebbe: i suoi byte vanno in una
 *   copia grezza, e non si consolida niente.
 * - La copia si scrive in un temporaneo solo suo e prende il nome vero (`<nome>.v<versione>-backup`, o
 *   `….<ora>` se e' preso, anche da un file che il registro non conosce) solo dopo il controllo; poi va nel
 *   registro, con l'impronta dell'originale da cui viene ([groupDigest]).
 * - **Rovinato**: se SQLite dice rovinata la copia che ha i byte dell'originale (o l'originale stesso),
 *   l'archivio lo e': copia grezza e fermata ([DatabaseProblem.CORRUPT]), senza migrare un file rovinato.
 * - Se il registro ha gia' una copia controllata della stessa versione, fatta dagli stessi byte (e ancora
 *   coi suoi, ricontrollati), non se ne fa un'altra.
 * - Se la copia non riesce: una **copia grezza** di tutti i file.
 * - Dopo una copia controllata, la rotazione del registro ([pruneCopies]).
 */
private fun copyBeforeMigration(file: File, version: Int, targetVersion: Int, now: Long, files: DatabaseFiles): BackupResult {
  val dir = file.parentFile ?: return BackupResult.Failed("cartella del database sconosciuta")
  val withWal = File(file.path + "-wal").length() > 0L
  val snapshot = try {
    takeSnapshot(file)
  } catch (e: Exception) {
    Log.w(TAG, "la fotografia del database non si fa", e)
    if (isCorruption(e)) return stopDamaged(file, version, now, files, "fotografia: ${describe(e)}")
    return rawCopyResult(file, version, now, files, "fotografia non riuscita: ${describe(e)}")
  }
  if (snapshot.version > targetVersion) return BackupResult.Newer(snapshot.version)
  if (snapshot.version == targetVersion || snapshot.version <= 0) return BackupResult.NotNeeded

  val source = try {
    groupDigest(file)
  } catch (e: Exception) {
    return rawCopyResult(file, snapshot.version, now, files, "l'originale non si legge: ${describe(e)}")
  }
  val registry = CopyRegistry(dir, file.name)
  reusableCopy(dir, registry, snapshot.version, source)?.let { return BackupResult.AlreadyThere(it, snapshot.version) }

  var reason = "la copia non passa il controllo"
  var promoted: Pair<File, String>? = null
  var damaged: String? = null
  for (attempt in 1..2) {
    val temp = try {
      exclusiveTemp(dir, "${file.name}.v${snapshot.version}-backup.")
    } catch (e: IOException) {
      reason = describe(e)
      break
    }
    try {
      when (val check = if (withWal) walCopy(file, temp, snapshot, files) else plainCopy(file, temp, snapshot, source, files)) {
        is CopyCheck.Good -> {
          deleteSides(temp, files)
          val target = freeName(dir, "${file.name}.v${snapshot.version}-backup") { base, n -> "$base.${now + n}" }
          if (!files.rename(temp, target)) throw IOException("la copia non prende il suo nome")
          target.setLastModified(now)
          promoted = target to check.digest
        }
        is CopyCheck.Damaged -> damaged = check.reason
        is CopyCheck.Bad -> reason = check.reason
      }
    } catch (e: Exception) {
      reason = describe(e)
    } finally {
      // Una copia che non passa si toglie: aveva un nome temporaneo solo suo, non e' di nessuno.
      deleteGroup(temp, files)
    }
    if (promoted != null || damaged != null) break
  }
  damaged?.let { return stopDamaged(file, snapshot.version, now, files, it) }
  val (done, digest) = promoted ?: return rawCopyResult(file, snapshot.version, now, files, reason)
  registry.add(CopyEntry(done.name, snapshot.version, digest, verified = true, atMillis = now, source = source))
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

/** Com'e' andata una copia controllata. */
private sealed interface CopyCheck {
  /** Buona; [digest] e' lo SHA-256 del suo file. */
  data class Good(val digest: String) : CopyCheck

  /** Coi byte dell'originale, SQLite la dice rovinata: l'originale lo e'. */
  data class Damaged(val reason: String) : CopyCheck

  /** Non va (byte diversi, un'altra versione, altre righe, un errore): se ne fa un'altra, o una grezza. */
  data class Bad(val reason: String) : CopyCheck
}

/**
 * La fotografia dell'originale, **in sola lettura**: la versione e le righe di ogni tabella, lette anche
 * attraverso il WAL. Una connessione in sola lettura non fa il punto di controllo e non tocca il WAL; il
 * gestore d'errore non cancella mai il file. Lancia se SQLite non lo legge.
 */
private fun takeSnapshot(file: File): Snapshot = openReadOnly(file).use { Snapshot(it.version, readFacts(it)) }

/** La copia del solo file principale (senza un WAL con dati): gli stessi byte, poi il controllo. */
private fun plainCopy(file: File, temp: File, snapshot: Snapshot, digest: String, files: DatabaseFiles): CopyCheck {
  files.copy(file, temp)
  if (sha256(temp) != digest) return CopyCheck.Bad("la copia non ha gli stessi byte")
  return inspect(temp, snapshot) ?: CopyCheck.Good(digest)
}

/**
 * La copia di un archivio col WAL pieno, **senza scrivere l'originale**:
 *
 * 1. i byte del gruppo (il file, il WAL, la memoria condivisa se c'e') nel temporaneo [temp], e il
 *    confronto file per file (SHA-256);
 * 2. il controllo della copia **in sola lettura** (`quick_check`, la versione, le righe): una connessione
 *    in sola lettura non tocca il suo WAL, quindi i byte controllati sono quelli dell'originale. Se SQLite
 *    la dice rovinata, l'originale lo e';
 * 3. il punto di controllo **della copia** (`wal_checkpoint(TRUNCATE)`): il suo WAL va nel suo file;
 * 4. il controllo della copia consolidata, di nuovo: `quick_check`, la versione e le stesse righe.
 */
private fun walCopy(file: File, temp: File, snapshot: Snapshot, files: DatabaseFiles): CopyCheck {
  for (suffix in listOf("", "-wal", "-shm").filter { File(file.path + it).exists() }) {
    val original = File(file.path + suffix)
    val copy = File(temp.path + suffix)
    files.copy(original, copy)
    if (sha256(original) != sha256(copy)) return CopyCheck.Bad("la copia di ${original.name} non ha gli stessi byte")
  }
  inspect(temp, snapshot)?.let { return it }
  checkpoint(temp)
  deleteSides(temp, files)
  return when (val after = inspect(temp, snapshot)) {
    null -> CopyCheck.Good(sha256(temp))
    is CopyCheck.Damaged -> CopyCheck.Bad("dopo il punto di controllo della copia: ${after.reason}")
    else -> after
  }
}

/**
 * Il controllo di una copia, in sola lettura: `quick_check`, la versione, le righe. Null se va bene. Una
 * copia che SQLite dice rovinata e' [CopyCheck.Damaged]; una risposta vuota di `quick_check` no (e' un
 * controllo che non si e' potuto fare).
 */
private fun inspect(copy: File, snapshot: Snapshot): CopyCheck? = try {
  openReadOnly(copy).use { db ->
    val check = quickCheckLines(db)
    when {
      check.isEmpty() -> CopyCheck.Bad("quick_check della copia senza risposta")
      check != listOf("ok") -> CopyCheck.Damaged("quick_check: ${check.take(3).joinToString("; ")}")
      db.version != snapshot.version -> CopyCheck.Bad("la copia e' alla versione ${db.version}, non alla ${snapshot.version}")
      readFacts(db) != snapshot.facts -> CopyCheck.Bad("la copia non ha le stesse righe")
      else -> null
    }
  }
} catch (e: Exception) {
  if (isCorruption(e)) CopyCheck.Damaged(describe(e)) else CopyCheck.Bad("la copia non si apre: ${describe(e)}")
}

/**
 * Il punto di controllo di una **copia** nostra: aperta in scrittura col WAL (senza mai cancellarla, e con
 * `NO_LOCALIZED_COLLATORS`: Android non scrive la lingua in `android_metadata`), `PRAGMA
 * wal_checkpoint(TRUNCATE)` e chiusa. Lancia se il WAL non si svuota.
 */
private fun checkpoint(copy: File) {
  val params = SQLiteDatabase.OpenParams.Builder()
    .setOpenFlags(SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
    .setErrorHandler(KeepFileOnCorruption)
    .build()
  SQLiteDatabase.openDatabase(copy, params).use { db ->
    db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
      if (!cursor.moveToFirst() || cursor.getInt(0) != 0) throw IOException("il WAL della copia non si porta nel suo file (occupato)")
    }
  }
  if (File(copy.path + "-wal").length() > 0) throw IOException("dopo il punto di controllo il WAL della copia non e' vuoto")
}

/** Esito della verifica dell'intestazione del gruppo database + WAL (quarto giro, B1). */
internal sealed interface WalHeaderCheck {
  data object Ok : WalHeaderCheck

  /**
   * [sqliteIgnoresWal] vero quando SQLite, aprendo, butta il WAL per intero e legge solo il file principale
   * (`walIndexRecover`: meno di 32 byte, firma sconosciuta, dimensione della pagina non valida, checksum
   * dell'intestazione sbagliato). Falso per gli altri danni (una versione del formato che SQLite rifiuta, una pagina
   * diversa dal file principale, l'intestazione del file principale).
   */
  data class Damaged(val reason: String, val sqliteIgnoresWal: Boolean = false) : WalHeaderCheck
  data class IoError(val error: Exception) : WalHeaderCheck
}

/**
 * Controlla l'intestazione del database principale (almeno 100 byte, firma SQLite, dimensione pagina
 * valida, modo WAL ai byte 18-19) e quella del `-wal` (almeno 32 byte, magic `0x377f0682` o
 * `0x377f0683`, versione formato `3007000`, dimensione pagina uguale al principale e checksum
 * cumulativo SQLite sui primi 24 byte uguale ai byte 24-31). Distingue danno strutturale ([WalHeaderCheck.Damaged])
 * da errore di lettura I/O ([WalHeaderCheck.IoError]). Non rifiuta frame vecchi o code non confermate.
 */
internal fun checkWalHeader(file: File): WalHeaderCheck {
  val mainHeader = ByteArray(100)
  val mainRead = try {
    RandomAccessFile(file, "r").use { raf ->
      if (raf.length() < 100L) return WalHeaderCheck.Damaged("intestazione del database piu' corta di 100 byte")
      readUpTo(raf, mainHeader)
    }
  } catch (e: Exception) {
    return WalHeaderCheck.IoError(e)
  }
  if (mainRead < 100) return WalHeaderCheck.Damaged("intestazione del database incompleta")
  if (!mainHeader.copyOfRange(0, SQLITE_MAGIC.size).contentEquals(SQLITE_MAGIC)) {
    return WalHeaderCheck.Damaged("firma SQLite non valida con WAL presente")
  }
  val rawPageSize = ((mainHeader[16].toInt() and 0xFF) shl 8) or (mainHeader[17].toInt() and 0xFF)
  val mainPageSize = if (rawPageSize == 1) 65536 else rawPageSize
  if (mainPageSize !in 512..65536 || (mainPageSize and (mainPageSize - 1)) != 0) {
    return WalHeaderCheck.Damaged("dimensione pagina SQLite non valida ($mainPageSize)")
  }
  if (mainHeader[18].toInt() != 2 || mainHeader[19].toInt() != 2) {
    return WalHeaderCheck.Damaged("database non in modo WAL (${mainHeader[18].toInt() and 0xFF}, ${mainHeader[19].toInt() and 0xFF}) con WAL presente")
  }
  return checkWalFileHeader(File(file.path + "-wal"), mainPageSize)
}

/**
 * Solo l'intestazione del `-wal` [walFile], per un database con pagine di [mainPageSize] byte. Apre soltanto il `-wal`:
 * si puo' chiamare anche con l'archivio aperto da SQLite, che sul `-wal` non tiene lucchetti (li tiene sul file
 * principale e sul `-shm`, e chiudere un nostro descrittore su quei due li toglierebbe al processo intero).
 */
internal fun checkWalFileHeader(walFile: File, mainPageSize: Int): WalHeaderCheck {
  val walHeader = ByteArray(32)
  val walRead = try {
    RandomAccessFile(walFile, "r").use { raf ->
      if (raf.length() < 32L) return WalHeaderCheck.Damaged("intestazione WAL piu' corta di 32 byte", sqliteIgnoresWal = true)
      readUpTo(raf, walHeader)
    }
  } catch (e: Exception) {
    return WalHeaderCheck.IoError(e)
  }
  if (walRead < 32) return WalHeaderCheck.Damaged("intestazione WAL incompleta")
  // Nell'ordine di `walIndexRecover`: la firma e la dimensione della pagina (SQLite butta il WAL), poi la versione
  // (SQLite non apre), poi il checksum (SQLite butta il WAL).
  val magic = intBE(walHeader, 0)
  val littleEndian = when (magic) {
    0x377f0682 -> true
    0x377f0683 -> false
    else -> return WalHeaderCheck.Damaged("firma WAL non riconosciuta (0x${magic.toUInt().toString(16)})", sqliteIgnoresWal = true)
  }
  val walPageSize = intBE(walHeader, 8)
  if (walPageSize !in 512..65536 || (walPageSize and (walPageSize - 1)) != 0) {
    return WalHeaderCheck.Damaged("dimensione pagina WAL non valida ($walPageSize)", sqliteIgnoresWal = true)
  }
  val formatVersion = intBE(walHeader, 4)
  if (formatVersion != 3007000) {
    return WalHeaderCheck.Damaged("versione formato WAL non riconosciuta ($formatVersion)")
  }
  if (walPageSize != mainPageSize) {
    return WalHeaderCheck.Damaged("dimensione pagina WAL ($walPageSize) diversa dal database ($mainPageSize)")
  }
  var s0 = 0
  var s1 = 0
  for (offset in 0 until 24 step 8) {
    val x0 = if (littleEndian) intLE(walHeader, offset) else intBE(walHeader, offset)
    val x1 = if (littleEndian) intLE(walHeader, offset + 4) else intBE(walHeader, offset + 4)
    s0 += x0 + s1
    s1 += x1 + s0
  }
  if (s0 != intBE(walHeader, 24) || s1 != intBE(walHeader, 28)) {
    return WalHeaderCheck.Damaged("checksum dell'intestazione WAL non valido", sqliteIgnoresWal = true)
  }
  return WalHeaderCheck.Ok
}

// --- D-G1: il file che il SQLite di Samsung lascia al posto del WAL ----------------------------------

/**
 * Vero se il `-wal` di [file] non puo' avere un frame da perdere (D-G1, `.6b2`). Serve solo per un `-wal` che SQLite
 * butterebbe per intero ([WalHeaderCheck.Damaged.sqliteIgnoresWal]): la domanda e' se dietro l'intestazione rovinata
 * ci sono frame veri, scritti e confermati, che SQLite perderebbe in silenzio.
 *
 * - **Nessun frame intero** (meno di 32 + 24 + pagina byte): niente da perdere.
 * - Se no servono **tutte e due** le prove:
 *   1. la memoria condivisa (`-shm`) c'e', le sue due intestazioni sono uguali, inizializzate, col checksum giusto, e
 *      dicono **zero frame** (`mxFrame` 0): l'ultimo processo che ha usato l'archivio non aveva niente nel WAL. Senza
 *      `-shm`, o con una che non torna, non si sa: vale «da proteggere»;
 *   2. **nessun frame** porta il sale dell'intestazione, e nessun sale si ripete fra due frame: i frame veri di una
 *      sessione hanno tutti lo stesso sale (8 byte), dei byte a caso no.
 *
 * Sul Tab (D-G1) il `-shm` dice `mxFrame` 0 e nessuno dei 101 posti di frame ha il sale dell'intestazione o un sale
 * ripetuto. Un WAL vero con la firma rovinata ha i suoi frame col sale dell'intestazione (o lo stesso sale fra loro),
 * e il `-shm` del processo che li ha scritti dice quanti sono: resta fermo. Ogni errore di lettura vale «da proteggere».
 */
internal fun walHasNothingToLose(file: File): Boolean = try {
  val pageSize = mainPageSize(file)
  val wal = File(file.path + "-wal")
  val frameSize = 24L + (pageSize ?: 0)
  when {
    pageSize == null -> false
    wal.length() < 32L + frameSize -> true
    shmFrameCount(file) != 0 -> false
    else -> !hasSaltedFrames(wal, frameSize)
  }
} catch (e: Exception) {
  Log.w(TAG, "il WAL di ${file.name} non si legge per intero: resta da proteggere", e)
  false
}

/** La dimensione della pagina dall'intestazione del file principale, o null se non e' un database SQLite valido. */
private fun mainPageSize(file: File): Int? = RandomAccessFile(file, "r").use { raf ->
  val head = ByteArray(100)
  if (raf.length() < 100L || readUpTo(raf, head) < 100) return@use null
  if (!head.copyOfRange(0, SQLITE_MAGIC.size).contentEquals(SQLITE_MAGIC)) return@use null
  val raw = ((head[16].toInt() and 0xFF) shl 8) or (head[17].toInt() and 0xFF)
  val size = if (raw == 1) 65536 else raw
  size.takeIf { it in 512..65536 && (it and (it - 1)) == 0 }
}

/**
 * Quanti frame dice la memoria condivisa di [file] (`mxFrame` dell'intestazione `WalIndexHdr`), o null se il `-shm`
 * manca o non torna: piu' corto di 96 byte, le due copie dell'intestazione diverse, non inizializzata, un'altra
 * versione o il checksum sbagliato. Il `-shm` e' nell'ordine dei byte del telefono (piccolo, su Android).
 */
internal fun shmFrameCount(file: File): Int? {
  val shm = File(file.path + "-shm")
  if (!shm.isFile || shm.length() < 96L) return null
  val head = ByteArray(96)
  if (RandomAccessFile(shm, "r").use { readUpTo(it, head) } < 96) return null
  if (!head.copyOfRange(0, 48).contentEquals(head.copyOfRange(48, 96))) return null
  if (intLE(head, 0) != 3007000 || head[12].toInt() != 1) return null
  var s1 = 0
  var s2 = 0
  for (offset in 0 until 40 step 8) {
    s1 += intLE(head, offset) + s2
    s2 += intLE(head, offset + 4) + s1
  }
  if (s1 != intLE(head, 40) || s2 != intLE(head, 44)) return null
  return intLE(head, 16)
}

/**
 * Vero se nel `-wal` c'e' almeno un frame che sembra vero: col sale dell'intestazione (byte 16–23, se non e' a zero), o
 * con lo stesso sale di un altro frame. Si leggono solo i 24 byte d'intestazione di ogni frame, mai le pagine; apre solo il
 * `-wal`, quindi si puo' chiamare anche ad archivio aperto (vedi [checkWalFileHeader]).
 *
 * Le due regole sono indipendenti, e ognuna ha la sua prova (`WalGuardRulesTest`): il sale dell'intestazione ferma anche un
 * frame solo; il sale ripetuto ferma i frame veri quando l'intestazione ha perso anche il sale.
 *
 * Giro 3 (verifica del D-G1, nota 7) · I sali sono `Long` (gli 8 byte del sale), in un `LongArray` ordinato alla fine: 8 byte
 * per frame, niente oggetti per frame, anche su un `-wal` grande di byte a caso, dove non si esce presto.
 */
internal fun hasSaltedFrames(wal: File, frameSize: Long): Boolean = RandomAccessFile(wal, "r").use { raf ->
  val header = ByteArray(32)
  if (readUpTo(raf, header) < 32) return@use false
  val headerSalt = longBE(header, 16)
  val length = raf.length()
  val frames = if (length < 32L + frameSize) 0L else (length - 32L) / frameSize
  val salts = LongArray(frames.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
  var count = 0
  val frameHeader = ByteArray(24)
  var offset = 32L
  while (count < salts.size && offset + frameSize <= length) {
    raf.seek(offset)
    if (readUpTo(raf, frameHeader) < 24) break
    val salt = longBE(frameHeader, 8)
    if (salt != 0L) {
      if (salt == headerSalt) return@use true
      salts[count++] = salt
    }
    offset += frameSize
  }
  salts.sort(0, count)
  (1 until count).any { salts[it] == salts[it - 1] }
}

/** Otto byte in ordine big-endian, come stanno nel `-wal` (i sali). */
private fun longBE(bytes: ByteArray, offset: Int): Long =
  (intBE(bytes, offset).toLong() shl 32) or (intBE(bytes, offset + 4).toLong() and 0xFFFFFFFFL)

/**
 * Dopo l'apertura di Room (D-G1, `.6b2`): se sul disco c'e' un `-wal` che non e' un WAL (quello che il SQLite di Samsung
 * lascia quando `FrameworkSQLiteOpenHelper` chiude e riapre dopo una migrazione o una creazione), lo svuota SQLite stesso
 * col punto di controllo `TRUNCATE`. SQLite l'ha gia' buttato aprendo (zero frame), e lo sovrascriverebbe alla prima
 * scrittura: se la sessione non scrive niente e il processo muore, restava sul disco e la guardia fermava l'avvio dopo.
 * Non cambia una riga. Vero se l'ha svuotato; un errore si scrive nel registro e basta (la guardia rivista lo lascia
 * passare al prossimo avvio, e il riordino si rifa').
 *
 * Con l'archivio aperto per decidere si legge **solo il `-wal`** ([checkWalFileHeader] e [hasSaltedFrames], la pagina la
 * dice SQLite): un nostro descrittore sul file principale o sul `-shm`, chiuso, toglierebbe a SQLite i suoi lucchetti POSIX
 * su quel file. Si svuota solo un file che SQLite butta per intero ([WalHeaderCheck.Damaged.sqliteIgnoresWal]).
 *
 * Giro 3 (verifica del D-G1, rilievo 1) · **Niente `TRUNCATE` se nel file ci sono frame col sale** ([hasSaltedFrames]): sono
 * frame veri (della stessa generazione, col sale dei byte 16–23) che SQLite non vede piu', e il `TRUNCATE` ne cancellerebbe
 * l'unica traccia. Al loro posto la **copia grezza** ([rawCopyOrNull], con [now] e [files]) e una riga nel registro; il file
 * resta, e al prossimo avvio la guardia ([guardWalBeforeRead]) si ferma come per ogni WAL da proteggere, riusando la copia.
 * La copia legge anche il file principale ad archivio aperto: e' l'unico ramo che lo fa, ed e' raro. PampAI ha un processo
 * solo e qui tiene il lucchetto dei database ([DatabaseLock]), e il `-shm` non si apre: un lucchetto POSIX tolto sul file
 * principale conta solo fra processi. Se la copia non riesce, l'apertura va avanti lo stesso (la guardia ferma dopo).
 */
internal fun settleWalAfterOpen(file: File, db: SupportSQLiteDatabase, now: Long, files: DatabaseFiles = RealDatabaseFiles): Boolean {
  val wal = File(file.path + "-wal")
  if (!wal.isFile || wal.length() == 0L) return false
  val pageSize = db.pageSize.toInt()
  val check = runCatching { checkWalFileHeader(wal, pageSize) }.getOrNull()
  if (check !is WalHeaderCheck.Damaged || !check.sqliteIgnoresWal) return false
  // Un errore leggendo i frame vale «da proteggere», come nella guardia.
  if (runCatching { hasSaltedFrames(wal, 24L + pageSize) }.getOrDefault(true)) {
    val raw = rawCopyOrNull(file, db.version, now, files)
    Log.e(TAG, "dopo l'apertura il -wal di ${file.name} non e' un WAL (${check.reason}) ma ha frame col sale: niente TRUNCATE, copia grezza ${raw?.name ?: "non riuscita"}; al prossimo avvio la guardia si ferma")
    return false
  }
  return try {
    val busy = db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor -> !cursor.moveToFirst() || cursor.getInt(0) != 0 }
    val after = wal.length()
    Log.w(TAG, "dopo l'apertura il -wal di ${file.name} non era un WAL (${check.reason}): punto di controllo TRUNCATE ${if (busy) "occupato" else "fatto"}, ora $after byte")
    !busy && after == 0L
  } catch (e: Exception) {
    Log.w(TAG, "il -wal di ${file.name} non si svuota: ci riprova la prossima apertura", e)
    false
  }
}

/**
 * Una riga sui file dell'archivio [file] per il collaudo (D-G1): nomi, dimensioni, ore, i 32 byte d'intestazione del
 * `-wal` (firma, versione, pagina, sequenza, sale, checksum), i contatori del `-shm` e i descrittori aperti dal processo
 * su quei file. **Mai il contenuto**: niente pagine, niente righe. Solo nelle build che si possono collegare (debug).
 *
 * Del file principale e del `-shm` solo dimensione e ora (`stat`, nessun descrittore). I contatori del `-shm` si
 * leggono solo con [shmCounters] vero, cioe' quando nessuna connessione SQLite e' aperta: chiudere un nostro descrittore
 * sul `-shm` toglierebbe a SQLite i suoi lucchetti.
 */
internal fun databaseFilesFacts(file: File, shmCounters: Boolean): String = buildString {
  append(file.name).append(' ').append(file.length()).append(" B @").append(file.lastModified())
  val wal = File(file.path + "-wal")
  if (wal.isFile) {
    val head = ByteArray(32)
    val read = runCatching { RandomAccessFile(wal, "r").use { readUpTo(it, head) } }.getOrDefault(0)
    append("; -wal ").append(wal.length()).append(" B @").append(wal.lastModified())
    append(" intestazione=").append(head.copyOf(read).joinToString("") { "%02x".format(it) })
  } else {
    append("; -wal assente")
  }
  val shm = File(file.path + "-shm")
  if (shm.isFile) {
    append("; -shm ").append(shm.length()).append(" B @").append(shm.lastModified())
    if (shmCounters) append(" mxFrame=").append(runCatching { shmFrameCount(file) }.getOrNull() ?: "non valido")
  } else {
    append("; -shm assente")
  }
  append("; descrittori: ").append(openDescriptors(file))
}

/**
 * I descrittori del processo aperti sui file di [file] (da `/proc/self/fd`): «numero→nome», o «nessuno». Si confrontano
 * la cartella e il nome, non il percorso intero: `/proc` dice `/data/data/<app>/databases/…`, `getDatabasePath`
 * `/data/user/0/<app>/databases/…` (lo stesso posto).
 */
private fun openDescriptors(file: File): String {
  val entries = File("/proc/self/fd").listFiles().orEmpty().mapNotNull { fd ->
    val target = runCatching { File(android.system.Os.readlink(fd.path)) }.getOrNull() ?: return@mapNotNull null
    if (target.parentFile?.name == file.parentFile?.name && target.name.startsWith(file.name)) "${fd.name}→${target.name}" else null
  }
  return if (entries.isEmpty()) "nessuno" else entries.sortedBy { it.substringBefore('→').toIntOrNull() ?: 0 }.joinToString(",")
}

private fun readUpTo(raf: RandomAccessFile, buffer: ByteArray): Int {
  var total = 0
  while (total < buffer.size) {
    val n = raf.read(buffer, total, buffer.size - total)
    if (n < 0) break
    total += n
  }
  return total
}

private fun intBE(bytes: ByteArray, offset: Int): Int =
  ((bytes[offset].toInt() and 0xFF) shl 24) or
    ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
    ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
    (bytes[offset + 3].toInt() and 0xFF)

private fun intLE(bytes: ByteArray, offset: Int): Int =
  (bytes[offset].toInt() and 0xFF) or
    ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
    ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
    ((bytes[offset + 3].toInt() and 0xFF) shl 24)

private val SHA256_HEX = Regex("""[0-9a-fA-F]{64}""")

/**
 * L'impronta dell'originale: lo SHA-256 del file e, se ha dati, del suo WAL, uno dopo l'altro. Senza WAL
 * e' lo SHA-256 del file, e una copia coi suoi byte ha la stessa.
 */
private fun groupDigest(file: File): String {
  val wal = File(file.path + "-wal")
  return if (wal.length() > 0L) sha256(file, wal) else sha256(file)
}

/** SQLite dice rovinato l'archivio (o la sua copia coi suoi byte): una copia grezza e la fermata. */
private fun stopDamaged(file: File, version: Int, now: Long, files: DatabaseFiles, reason: String): BackupResult.Stop {
  Log.w(TAG, "${file.name} e' rovinato ($reason): copia grezza e fermata, non lo tocco")
  return BackupResult.Stop(DatabaseProblem.CORRUPT, reason, rawCopyOrNull(file, version, now, files))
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
 * Una copia controllata del registro, della stessa versione, fatta dagli stessi byte dell'originale (la sua
 * impronta [source], o la copia stessa coi byte dell'originale) e ancora coi suoi (ricontrollati sul file),
 * senza file accanto con dati. Solo cosi' si riusa.
 */
private fun reusableCopy(dir: File, registry: CopyRegistry, version: Int, source: String): File? {
  val entries = registry.read() ?: return null
  return entries.asSequence()
    .filter { it.verified && it.version == version && (it.source == source || it.sha256 == source) }
    .firstOrNull { entry ->
      val copy = File(dir, entry.name)
      copy.isFile && DATA_SIDES.none { File(copy.path + it).length() > 0 } && runCatching { sha256(copy) == entry.sha256 }.getOrDefault(false)
    }
    ?.let { File(dir, it.name) }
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
  // Il segno senza il suo archivio: se restano file accanto (o un DB vuoto con dati accanto),
  // non e' sano — lascia il segno e l'avviso intatti, e li fermera' `backupBeforeMigration` con ORPHAN_SIDES.
  if (!file.exists()) return if (SIDE_SUFFIXES.any { File(file.path + it).exists() }) CorruptionCheck.None else CorruptionCheck.Healthy
  if (file.length() == 0L && DATA_SIDES.any { File(file.path + it).length() > 0L }) return CorruptionCheck.None
  return try {
    corruptionCheckOf(if (hasHotJournal(file)) onTrialCopy(file, files, ::quickCheckLines) else openReadOnly(file).use(::quickCheckLines))
  } catch (e: Exception) {
    when {
      isCorruption(e) -> CorruptionCheck.Damaged(describe(e))
      isBusy(e) -> CorruptionCheck.Unavailable(DatabaseProblem.BUSY, describe(e), e)
      isDiskFull(e) -> CorruptionCheck.Unavailable(DatabaseProblem.DISK_FULL, describe(e), e)
      else -> CorruptionCheck.Unavailable(DatabaseProblem.CHECK_UNAVAILABLE, describe(e), e)
    }
  }
}

/**
 * Le righe di `quick_check` in uno dei tre esiti: «ok» e' integro; una risposta vuota e' un controllo che
 * non si e' potuto fare (terzo giro, Neon D3), non un archivio rovinato; ogni altra riga e' SQLite che dice
 * «rovinato».
 */
internal fun corruptionCheckOf(lines: List<String>): CorruptionCheck = when {
  lines == listOf("ok") -> CorruptionCheck.Healthy
  lines.isEmpty() -> IOException("quick_check senza risposta").let { CorruptionCheck.Unavailable(DatabaseProblem.CHECK_UNAVAILABLE, describe(it), it) }
  else -> CorruptionCheck.Damaged("quick_check: ${lines.take(3).joinToString("; ")}")
}

private fun quickCheckLines(db: SQLiteDatabase): List<String> =
  db.rawQuery("PRAGMA quick_check", null).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }

// --- le letture ----------------------------------------------------------------------------------

/** Quello che serve per controllare una copia: la versione e le righe di ogni tabella. */
internal data class DatabaseFacts(val version: Int, val rows: Map<String, Long>)

/**
 * `user_version` e le righe di ogni tabella, in sola lettura (SQLite legge anche il WAL, se c'e').
 * Null se SQLite non lo apre o se manca anche un solo conteggio.
 */
internal fun readFacts(file: File): DatabaseFacts? = runCatching { openReadOnly(file).use { readFacts(it) } }.getOrNull()

private fun readFacts(db: SQLiteDatabase): DatabaseFacts {
  val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'", null).use { cursor ->
    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
  }
  val rows = tables.sorted().associateWith { table ->
    // Due letture fallite sulla stessa tabella non devono mai risultare uguali.
    db.rawQuery("SELECT COUNT(*) FROM `${table.replace("`", "``")}`", null).use { cursor ->
      if (!cursor.moveToFirst() || cursor.getType(0) != Cursor.FIELD_TYPE_INTEGER) throw IOException("COUNT(*) senza risposta valida")
      val count = cursor.getLong(0)
      if (count < 0) throw IOException("COUNT(*) negativo")
      count
    }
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

/**
 * Un errore di I/O: del disco (`SQLiteDiskIOException`, un `IOException`) o un file che SQLite non riesce
 * ad aprire. Passeggero: si riprova.
 */
internal fun isIoError(error: Throwable): Boolean =
  chain(error).any { it is SQLiteDiskIOException || it is SQLiteCantOpenDatabaseException || it is IOException }

internal fun isOutOfMemory(error: Throwable): Boolean =
  chain(error).any { it is OutOfMemoryError || it is SQLiteOutOfMemoryException }

internal fun isReadOnly(error: Throwable): Boolean =
  chain(error).any { it is SQLiteReadOnlyDatabaseException }

/**
 * Il problema di un errore che **non** e' «rovinato»: occupato, disco pieno, o un'apertura che non riesce
 * (I/O, memoria, sola lettura, altro). Tutti si riprovano, e nessuno offre un archivio nuovo (terzo e
 * quarto giro, D3/B3).
 */
internal fun transientProblem(error: Throwable): DatabaseProblem = when {
  isDiskFull(error) -> DatabaseProblem.DISK_FULL
  isBusy(error) -> DatabaseProblem.BUSY
  isOutOfMemory(error) || isReadOnly(error) -> DatabaseProblem.OPEN_FAILED
  else -> DatabaseProblem.OPEN_FAILED
}

internal fun isBusy(error: Throwable): Boolean = chain(error).any { e ->
  e is SQLiteDatabaseLockedException ||
    e is SQLiteTableLockedException ||
    e.message.orEmpty().let { it.contains("database is locked") || it.contains("table is locked") }
}

internal fun isDiskFull(error: Throwable): Boolean = chain(error).any {
  it is SQLiteFullException || it.message.orEmpty().contains("No space left", ignoreCase = true) || it.message.orEmpty().contains("disk is full")
}

// --- i byte ---------------------------------------------------------------------------------------

/** Lo SHA-256 di un file (o di piu' file, uno dopo l'altro), in esadecimale. */
internal fun sha256(vararg parts: File): String {
  val digest = MessageDigest.getInstance("SHA-256")
  val buffer = ByteArray(64 * 1024)
  for (file in parts) {
    FileInputStream(file).use { input ->
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
      }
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
