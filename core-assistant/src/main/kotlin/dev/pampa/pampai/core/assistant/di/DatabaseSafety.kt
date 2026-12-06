package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

private const val TAG = "PampaiDatabase"

/*
 * Le difese dei dati del database (F12.pampai.1a e il giro di correzioni dopo le due critiche): la
 * copia di sicurezza prima di ogni cambio di versione, lo spostamento da parte di un file davvero
 * rovinato, il recupero di uno spostamento interrotto. Le regole, che valgono per ogni riga qui sotto:
 *
 * - **un file dell'utente non si cancella mai**: si sposta (rinominandolo, o copiandolo e controllando
 *   i byte prima di togliere l'originale), e solo se e' davvero rovinato;
 * - **il database e i suoi file accanto stanno sempre insieme** (`-wal`, `-shm`, `-journal`): un WAL
 *   rimasto accanto a un database che non e' il suo lo rovina;
 * - **una copia gia' fatta non si sovrascrive**, e una copia si chiama «controllata» solo se lo e'.
 *
 * Tutto quello che tocca questi file gira dentro [DatabaseLock], prima che Room apra il database.
 */

/**
 * I file di un database SQLite: lui, il suo WAL e la memoria condivisa, e il giornale di ritorno
 * (`-journal`, se il database non e' in WAL): vanno sempre insieme.
 */
internal val SQLITE_SUFFIXES = listOf("", "-wal", "-shm", "-journal")

/** I file accanto, nell'ordine in cui si spostano: prima loro, il database per ultimo. */
private val SIDE_SUFFIXES = listOf("-wal", "-shm", "-journal")

/** La copia storica della versione 3: c'era gia' prima di queste regole, e non si tocca mai. */
private const val V3_BACKUP = ".v3-backup"

/** La versione dell'ultima PampAI prima della 4.0: la sua copia controllata si tiene sempre. */
internal const val LAST_VERSION_BEFORE_4_0 = 7

/** Una copia controllata non si cancella prima di questo tempo, qualunque sia la sua versione. */
internal const val KEEP_COPIES_MILLIS = 30L * 24 * 60 * 60 * 1000

/**
 * Le operazioni sui file che la copia e lo spostamento usano: un parametro, cosi' le prove simulano
 * un disco pieno, un nome che non si rinomina, un file che non si cancella o un processo che muore.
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

/** Com'e' andata la copia di sicurezza. */
internal sealed interface BackupResult {
  /** Niente da copiare: nessun database, o gia' alla versione dell'app. */
  data object NotNeeded : BackupResult

  /**
   * La copia c'e' ed e' controllata: [file] e' un database solo (il WAL e' gia' dentro), con gli stessi
   * byte dell'originale, `quick_check` buono e `user_version` uguale a [version].
   */
  data class Done(val file: File, val version: Int) : BackupResult

  /** C'era gia' una copia controllata della stessa versione con gli stessi byte: non se ne fa un'altra. */
  data class AlreadyThere(val file: File, val version: Int) : BackupResult

  /**
   * La copia controllata non si e' potuta fare (l'originale non si apre, o e' occupato): c'e' una copia
   * **grezza** di tutti i file, byte per byte, in [file]. Non e' controllata e non entra nella rotazione.
   */
  data class Raw(val file: File, val reason: String) : BackupResult

  /** I dati sono di una PampAI piu' nuova (versione [version]): non si copia, non si apre, non si scrive. */
  data class Newer(val version: Int) : BackupResult

  /** Nessuna copia (disco pieno, una copia che non passa il controllo e nemmeno quella grezza riesce). */
  data class Failed(val reason: String) : BackupResult
}

/** Com'e' andato lo spostamento da parte di un database rovinato. */
internal sealed interface MoveAsideResult {
  /** I file sono ora `<nome>.<etichetta>-<ora>` (piu' i file accanto): al loro posto si puo' aprire un database nuovo. */
  data class Moved(val name: String) : MoveAsideResult

  /** Non si e' potuto spostarli: sono rimasti dov'erano, interi, tutti insieme. */
  data class KeptInPlace(val reason: String) : MoveAsideResult

  /**
   * Lo spostamento si e' fermato a meta' e non si e' potuto nemmeno annullare: il segno su disco resta,
   * e il prossimo avvio lo completa prima di aprire qualunque cosa. Intanto niente database nuovo.
   */
  data class Incomplete(val reason: String) : MoveAsideResult
}

/** Com'e' andato il recupero di uno spostamento rimasto a meta' (il segno `<nome>.moving`). */
internal sealed interface PendingMove {
  data object None : PendingMove

  /** Completato: il gruppo intero e' in [target]. */
  data class Completed(val target: String, val reason: String) : PendingMove

  /** Non si poteva completare: tutto e' tornato com'era. */
  data class RolledBack(val reason: String) : PendingMove

  /** Ne' completato ne' annullato: non si apre niente. */
  data class Stuck(val reason: String) : PendingMove
}

/** Il controllo all'avvio di un database segnato come rovinato dopo l'apertura (il segno `<nome>.corrupt`). */
internal sealed interface CorruptionCheck {
  data object None : CorruptionCheck

  /** `quick_check` dice «ok»: il segno si toglie. [rawCopy] e' la copia grezza fatta prima del controllo. */
  data class Healthy(val rawCopy: File?) : CorruptionCheck

  /** Davvero rovinato: va messo da parte. */
  data class Damaged(val reason: String, val rawCopy: File?) : CorruptionCheck
}

// --- il lucchetto e i segni ------------------------------------------------------------------------

/**
 * Il lucchetto dei file del database: dentro lo stesso processo un `synchronized`, fra processi un
 * `FileChannel.lock` su `<nome>.lock`. PampAI ha un processo solo, ma un secondo processo (un
 * componente spostato in un altro, un test) non deve mai leggere la versione, copiare o spostare
 * mentre un altro apre. Se il sistema non concede il lucchetto su file si va avanti col solo
 * `synchronized` (e il registro lo dice): meglio che non aprire mai.
 */
internal object DatabaseLock {
  private val inProcess = Any()

  fun <T> withLock(file: File, block: () -> T): T = synchronized(inProcess) {
    val dir = file.parentFile
    dir?.mkdirs()
    val channel = runCatching { RandomAccessFile(File(dir, "${file.name}.lock"), "rw").channel }
      .onFailure { Log.w(TAG, "il lucchetto su file non si apre: solo quello del processo", it) }
      .getOrNull()
    try {
      val lock = channel?.let { runCatching { it.lock() }.onFailure { e -> Log.w(TAG, "il lucchetto su file non si prende", e) }.getOrNull() }
      try {
        block()
      } finally {
        runCatching { lock?.release() }
      }
    } finally {
      runCatching { channel?.close() }
    }
  }
}

/** Il segno di uno spostamento in corso: dove vanno i file e quali, scritto prima di spostarne uno. */
internal fun movingMarker(file: File): File = File(file.parentFile, "${file.name}.moving")

/** Il segno di un database che SQLite ha trovato rovinato dopo un'apertura riuscita. */
internal fun corruptMarker(file: File): File = File(file.parentFile, "${file.name}.corrupt")

/**
 * Scrive [text] in [target] in modo atomico: un file temporaneo con un nome solo suo, fino al disco, e
 * poi una rinomina che sostituisce il vecchio. Chi legge trova il file vecchio o quello nuovo, mai uno a
 * meta'. Lancia se non ci riesce.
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
 * creato). Un `-journal` rimasto da un processo ucciso accanto a un nome libero non finisce attaccato
 * alla copia nuova. Nomi corti: il percorso intero resta lontano dai limiti del sistema.
 */
internal fun exclusiveTemp(dir: File, prefix: String): File {
  for (n in 0 until 10_000) {
    val candidate = File(dir, "$prefix$n.tmp")
    if (SQLITE_SUFFIXES.any { File(candidate.path + it).exists() }) continue
    if (candidate.createNewFile()) return candidate
  }
  throw IOException("nessun nome temporaneo libero per $prefix")
}

/** Il piano di uno spostamento, com'e' scritto nel segno: la destinazione, il motivo, i file in ordine. */
private data class MovePlan(val target: String, val reason: String, val suffixes: List<String>) {
  fun encode(): String = buildString {
    append("destinazione=").append(target).append('\n')
    append("motivo=").append(reason.replace('\n', ' ').take(300)).append('\n')
    suffixes.forEach { append("file=").append(it).append('\n') }
  }

  companion object {
    fun decode(text: String): MovePlan? {
      var target: String? = null
      var reason = ""
      val suffixes = mutableListOf<String>()
      text.lineSequence().filter { it.isNotEmpty() }.forEach { line ->
        val key = line.substringBefore('=', "")
        val value = line.substringAfter('=', "")
        when (key) {
          "destinazione" -> target = value
          "motivo" -> reason = value
          "file" -> if (value in SQLITE_SUFFIXES) suffixes += value else return null
          else -> return null
        }
      }
      val name = target?.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') } ?: return null
      return MovePlan(name, reason, suffixes)
    }
  }
}

// --- le firme di prima ----------------------------------------------------------------------------

/** La firma di prima, per le prove: il database [name] dell'app, verso la versione dell'app. */
internal fun backupBeforeMigration(context: Context, name: String): BackupResult =
  backupBeforeMigration(context.getDatabasePath(name), PAMPAI_DB_VERSION)

/** La firma di prima, per le prove: sposta da parte il database [name] dell'app. */
internal fun moveAside(context: Context, name: String, now: Long): MoveAsideResult = moveAside(context.getDatabasePath(name), now)

// --- la copia di sicurezza ------------------------------------------------------------------------

/**
 * La copia di sicurezza prima che Room tocchi il database, quando la versione sul disco non e' quella
 * dell'app ([targetVersion]).
 *
 * - **La versione**: si legge in sola lettura (e con il WAL). Se la sola lettura non riesce si usa
 *   l'intestazione del file, ma se accanto c'e' un `-wal` o un `-journal` non vuoto l'intestazione puo'
 *   essere vecchia: allora la versione vera la dice l'apertura della fotografia qui sotto.
 * - **Piu' nuova** di quella dell'app ([BackupResult.Newer]): non si copia, non si scrive, e
 *   l'apertura si ferma. Una PampAI vecchia installata sopra una nuova non tocca i dati.
 * - **La fotografia coerente**: si apre l'originale con SQLite (in scrittura, perche' un giornale caldo
 *   si annulla e il WAL si porta nel file principale con `PRAGMA wal_checkpoint(TRUNCATE)`), si chiude,
 *   e si copia il solo file principale, che ora contiene tutto. La copia e' buona solo con **gli stessi
 *   byte** (SHA-256), `PRAGMA quick_check` = `ok` e la `user_version` giusta; le righe di ogni tabella,
 *   uguali, sono una prova in piu'. Si scrive con un nome temporaneo solo suo e prende il nome vero
 *   (`<nome>.v<versione>-backup`, o `….<ora>` se e' gia' preso) solo dopo il controllo.
 * - Se c'e' gia' una copia controllata della stessa versione con gli stessi byte, non se ne fa un'altra.
 * - Se la fotografia non si puo' fare (file rovinato, occupato) o la copia non passa il controllo, si fa
 *   una **copia grezza** di tutti i file (`<nome>.v<versione>-grezza-<ora>`), che non entra nella rotazione.
 * - Dopo una copia controllata, la rotazione ([pruneCopies]), fuori dal giro della copia.
 */
internal fun backupBeforeMigration(
  file: File,
  targetVersion: Int,
  now: Long = System.currentTimeMillis(),
  files: DatabaseFiles = RealDatabaseFiles,
): BackupResult {
  if (!file.exists()) return BackupResult.NotNeeded
  val dir = file.parentFile ?: return BackupResult.Failed("cartella del database sconosciuta")
  val readOnly = runCatching { openReadOnly(file).use { it.version } }
  val headerVersion = readHeaderVersion(file)
  val known = readOnly.getOrNull() ?: headerVersion
  val sidesPending = SIDE_SUFFIXES.filter { it != "-shm" }.any { File(file.path + it).length() > 0 }
  if (known > targetVersion) return BackupResult.Newer(known)
  // 0: un database mai preparato da Room; -1: un'intestazione illeggibile (non e' un database: lo vedra' Room).
  if (known <= 0) return BackupResult.NotNeeded
  if (known == targetVersion && (readOnly.isSuccess || !sidesPending)) return BackupResult.NotNeeded

  removeLeftovers(dir, file.name, files)
  val snapshot = try {
    takeSnapshot(file)
  } catch (e: Exception) {
    Log.w(TAG, "la fotografia del database non si fa: copia grezza", e)
    return rawCopyResult(file, known, now, files, "fotografia non riuscita: ${describe(e)}")
  }
  if (snapshot.version > targetVersion) return BackupResult.Newer(snapshot.version)
  if (snapshot.version == targetVersion || snapshot.version <= 0) return BackupResult.NotNeeded

  val version = snapshot.version
  val digest = try {
    sha256(file)
  } catch (e: Exception) {
    return rawCopyResult(file, version, now, files, "l'originale non si legge: ${describe(e)}")
  }
  existingCopy(dir, file.name, version, digest)?.let { return BackupResult.AlreadyThere(it, version) }

  var reason = "la copia non passa il controllo"
  var promoted: File? = null
  for (attempt in 1..2) {
    val temp = try {
      exclusiveTemp(dir, "${file.name}.v$version-backup.")
    } catch (e: IOException) {
      reason = describe(e)
      break
    }
    try {
      files.copy(file, temp)
      val problem = verifyCopy(temp, version, digest, snapshot.facts)
      if (problem == null) {
        deleteSides(temp, files)
        val target = freeName(dir, "${file.name}.v$version-backup") { base, n -> "$base.${now + n}" }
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
  val done = promoted ?: return rawCopyResult(file, version, now, files, reason)
  // La rotazione e' fuori dal giro della copia: un suo errore non deve togliere la copia appena fatta.
  try {
    pruneCopies(dir, file.name, now, files)
  } catch (e: Exception) {
    Log.w(TAG, "rotazione delle copie non riuscita: restano tutte", e)
  }
  return BackupResult.Done(done, version)
}

/** Quello che si legge dell'originale dopo il punto di controllo. */
private class Snapshot(val version: Int, val facts: DatabaseFacts)

/**
 * Apre l'originale in scrittura senza mai cancellarlo (il gestore d'errore che lascia il file com'e'),
 * nello stesso modo di giornale che ha sul disco, annulla un giornale caldo (lo fa SQLite alla prima
 * lettura), porta tutto il WAL nel file principale e lo svuota, legge versione e righe e chiude. Lancia
 * se qualcosa non va: il file e' rovinato, occupato, o il WAL non si svuota. `NO_LOCALIZED_COLLATORS`:
 * Android non scrive la lingua in `android_metadata`, quindi l'apertura non cambia una riga dei dati.
 */
private fun takeSnapshot(file: File): Snapshot {
  val wal = isWal(file)
  val params = SQLiteDatabase.OpenParams.Builder()
    .setOpenFlags(SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS or if (wal) SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING else 0)
    .setErrorHandler(KeepFileOnCorruption)
    .apply { if (!wal) setJournalMode("DELETE") }
    .build()
  return SQLiteDatabase.openDatabase(file, params).use { db ->
    val version = db.version
    if (wal) {
      db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
        if (!cursor.moveToFirst() || cursor.getInt(0) != 0) throw IOException("il WAL non si porta nel file principale (occupato)")
      }
    }
    Snapshot(version, readFacts(db))
  }.also {
    // Chiuso l'ultimo collegamento il WAL e' vuoto (o non c'e' piu'): il file principale ha tutto.
    if (File(file.path + "-wal").length() > 0) throw IOException("dopo il punto di controllo il WAL non e' vuoto")
    if (File(file.path + "-journal").length() > 0 && hasHotJournal(file)) throw IOException("il giornale e' ancora caldo")
  }
}

/** Il file e' in WAL secondo la sua intestazione (byte 18 e 19 a 2), o ha un WAL non vuoto accanto. */
private fun isWal(file: File): Boolean {
  val header = runCatching {
    RandomAccessFile(file, "r").use { raf ->
      if (raf.length() < 20) return@use false
      raf.seek(18)
      raf.read() == 2 && raf.read() == 2
    }
  }.getOrDefault(false)
  return header || File(file.path + "-wal").length() > 0
}

/** Un giornale caldo comincia con la sua firma: uno svuotato (TRUNCATE o PERSIST) no. */
private fun hasHotJournal(file: File): Boolean = runCatching {
  RandomAccessFile(File(file.path + "-journal"), "r").use { raf ->
    val head = ByteArray(8)
    raf.length() >= 8 && raf.read(head) == 8 && head.contentEquals(JOURNAL_MAGIC)
  }
}.getOrDefault(true)

private val JOURNAL_MAGIC = byteArrayOf(0xd9.toByte(), 0xd5.toByte(), 0x05, 0xf9.toByte(), 0x20, 0xa1.toByte(), 0x63, 0xd7.toByte())

/**
 * Il controllo della copia: gli stessi byte, `quick_check`, la versione, le righe. Null se va bene,
 * altrimenti il motivo. La copia si apre in sola lettura (anche lei senza mai cancellarla).
 */
private fun verifyCopy(copy: File, version: Int, digest: String, facts: DatabaseFacts): String? {
  if (sha256(copy) != digest) return "la copia non ha gli stessi byte"
  return try {
    openReadOnly(copy).use { db ->
      val check = db.rawQuery("PRAGMA quick_check", null).use { if (it.moveToFirst()) it.getString(0) else null }
      when {
        check != "ok" -> "quick_check della copia: ${check ?: "nessuna risposta"}"
        db.version != version -> "la copia e' alla versione ${db.version}, non alla $version"
        readFacts(db) != facts -> "la copia non ha le stesse righe"
        else -> null
      }
    }
  } catch (e: Exception) {
    "la copia non si apre: ${describe(e)}"
  }
}

/** Una copia controllata gia' fatta della stessa versione con gli stessi byte, se c'e'. */
private fun existingCopy(dir: File, name: String, version: Int, digest: String): File? {
  val pattern = Regex("""${Regex.escape(name)}\.v$version-backup(\.\d+)?""")
  return dir.listFiles().orEmpty()
    .filter { it.isFile && pattern.matches(it.name) && SIDE_SUFFIXES.none { suffix -> File(it.path + suffix).length() > 0 } }
    .firstOrNull { runCatching { sha256(it) == digest }.getOrDefault(false) }
}

private fun rawCopyResult(file: File, version: Int, now: Long, files: DatabaseFiles, reason: String): BackupResult = try {
  BackupResult.Raw(rawCopy(file, version, now, files), reason)
} catch (e: Exception) {
  BackupResult.Failed("$reason; nemmeno la copia grezza: ${describe(e)}")
}

/**
 * La copia grezza: tutti i file del gruppo, byte per byte, controllati coi byte e basta, in
 * `<nome>.v<versione>-grezza-<ora>`. Per quando SQLite non apre l'originale: e' meglio di niente, ma non
 * e' una copia controllata, e la rotazione non la tocca mai.
 */
internal fun rawCopy(file: File, version: Int, now: Long, files: DatabaseFiles = RealDatabaseFiles): File {
  val dir = file.parentFile ?: throw IOException("cartella del database sconosciuta")
  val label = if (version > 0) "$version" else "x"
  // Un avvio che fallisce e si riprova non lascia una copia grezza nuova a ogni giro.
  existingRawCopy(file, label)?.let { return it }
  val temp = exclusiveTemp(dir, "${file.name}.v$label-grezza.")
  try {
    val present = SQLITE_SUFFIXES.filter { File(file.path + it).exists() }
    for (suffix in present) {
      val source = File(file.path + suffix)
      val destination = File(temp.path + suffix)
      files.copy(source, destination)
      if (!sameBytes(source, destination)) throw IOException("la copia grezza di ${source.name} non ha gli stessi byte")
    }
    val target = freeName(dir, "${file.name}.v$label-grezza-$now") { base, n -> "$base-$n" }
    // Prima i file accanto, il database per ultimo: un'interruzione lascia al piu' dei file accanto
    // soli, che i resti riconoscono.
    for (suffix in SIDE_SUFFIXES.filter { it in present } + "") {
      if (!files.rename(File(temp.path + suffix), File(target.path + suffix))) throw IOException("la copia grezza non prende il suo nome")
    }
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
  val present = SQLITE_SUFFIXES.filter { File(file.path + it).exists() }.toSet()
  return dir.listFiles().orEmpty().filter { it.isFile && pattern.matches(it.name) }.firstOrNull { copy ->
    SQLITE_SUFFIXES.all { suffix ->
      val copied = File(copy.path + suffix)
      if (suffix in present) sameBytes(File(file.path + suffix), copied) else !copied.exists()
    }
  }
}

// --- lo spostamento da parte ------------------------------------------------------------------------

/**
 * Sposta i file del database rovinato in `<nome>.<label>-<ora>`, senza mai dividere il gruppo:
 *
 * 1. prima di toccare un file si scrive il segno `<nome>.moving` (in modo atomico), con la destinazione
 *    e l'elenco dei file;
 * 2. si spostano **prima i file accanto** (`-wal`, `-shm`, `-journal`) e **per ultimo il database**:
 *    finche' il database e' al suo posto nessuno ci apre sopra un database nuovo;
 * 3. un file si rinomina; se non si puo', si copia, si controllano i byte e solo allora si toglie
 *    l'originale;
 * 4. alla fine si toglie il segno.
 *
 * Se un file non si sposta, tutto torna com'era ([MoveAsideResult.KeptInPlace]). Se nemmeno tornare
 * indietro riesce, il segno resta e [completePendingMove] finisce il lavoro al prossimo avvio
 * ([MoveAsideResult.Incomplete]). Un processo ucciso a meta' lascia il segno: lo stesso.
 */
internal fun moveAside(
  file: File,
  now: Long,
  files: DatabaseFiles = RealDatabaseFiles,
  reason: String = "",
  label: String = "broken",
): MoveAsideResult {
  val dir = file.parentFile ?: return MoveAsideResult.KeptInPlace("cartella del database sconosciuta")
  val suffixes = (SIDE_SUFFIXES + "").filter { File(file.path + it).exists() }
  val target = freeName(dir, "${file.name}.$label-$now") { base, n -> "$base-$n" }
  if (suffixes.isEmpty()) return MoveAsideResult.Moved(target.name)
  val plan = MovePlan(target.name, reason, suffixes)
  try {
    writeAtomically(movingMarker(file), plan.encode())
  } catch (e: Exception) {
    return MoveAsideResult.KeptInPlace("il segno dello spostamento non si scrive: ${describe(e)}")
  }
  val moved = mutableListOf<String>()
  for (suffix in plan.suffixes) {
    if (moveOne(File(file.path + suffix), File(dir, plan.target + suffix), files)) {
      moved += suffix
      continue
    }
    val failed = "${file.name}$suffix non si sposta"
    return if (putBack(file, plan, moved, files) && files.delete(movingMarker(file))) {
      MoveAsideResult.KeptInPlace(failed)
    } else {
      MoveAsideResult.Incomplete("$failed, e non si rimette tutto al suo posto: lo finisco al prossimo avvio")
    }
  }
  // Se il segno non si toglie, il prossimo avvio trova tutto gia' spostato e lo toglie lui.
  if (!files.delete(movingMarker(file))) Log.w(TAG, "il segno dello spostamento non si toglie: lo togliera' il prossimo avvio")
  return MoveAsideResult.Moved(plan.target)
}

/**
 * Prima di qualunque apertura: se c'e' il segno di uno spostamento rimasto a meta', lo si completa (il
 * file era rovinato, e il gruppo va tutto nello stesso posto); se non si puo', si rimette tutto com'era.
 * Se non riesce nessuna delle due, [PendingMove.Stuck]: non si apre niente.
 */
internal fun completePendingMove(file: File, files: DatabaseFiles = RealDatabaseFiles): PendingMove {
  val marker = movingMarker(file)
  if (!marker.exists()) return PendingMove.None
  val dir = file.parentFile ?: return PendingMove.Stuck("cartella del database sconosciuta")
  val plan = runCatching { MovePlan.decode(marker.readText()) }.getOrNull()
    ?: return PendingMove.Stuck("il segno dello spostamento (${marker.name}) non si legge")
  val forward = plan.suffixes.all { suffix -> moveOne(File(file.path + suffix), File(dir, plan.target + suffix), files) }
  if (forward) {
    if (!files.delete(marker)) Log.w(TAG, "il segno dello spostamento non si toglie")
    return PendingMove.Completed(plan.target, plan.reason)
  }
  if (putBack(file, plan, plan.suffixes, files) && files.delete(marker)) {
    return PendingMove.RolledBack("lo spostamento interrotto non si completa: tutto e' tornato al suo posto")
  }
  return PendingMove.Stuck("lo spostamento interrotto in ${plan.target} non si completa e non si annulla")
}

/**
 * Un `-wal`, `-shm` o `-journal` senza il suo database (un processo ucciso a meta' di uno spostamento
 * fatto col codice di prima, che spostava il database per primo): si mette da parte in
 * `<nome>.orphan-<ora>`, cosi' SQLite non lo attacca al database nuovo. Null se non ce ne sono.
 */
internal fun moveOrphans(file: File, now: Long, files: DatabaseFiles = RealDatabaseFiles): MoveAsideResult? {
  if (file.exists()) return null
  if (SIDE_SUFFIXES.none { File(file.path + it).exists() }) return null
  return moveAside(file, now, files, reason = "file accanto senza il loro database", label = "orphan")
}

/**
 * Sposta un file: rinominandolo, o copiandolo, controllando i byte e togliendo l'originale. Vero se
 * alla fine il file sta in [destination] e non piu' in [source] (anche se c'era gia', per un lavoro
 * ripreso). Un file che non c'e' da nessuna parte (una memoria condivisa tolta da SQLite) conta come
 * spostato. Una copia a meta' in [destination] e' nostra (il nome era libero quando si e' scritto il
 * piano) e si toglie.
 */
private fun moveOne(source: File, destination: File, files: DatabaseFiles): Boolean {
  if (!source.exists()) return true
  if (destination.exists()) {
    if (sameBytes(source, destination)) return files.delete(source)
    if (!files.delete(destination)) return false
  }
  if (files.rename(source, destination)) return true
  val copied = try {
    files.copy(source, destination)
    sameBytes(source, destination)
  } catch (e: Exception) {
    Log.w(TAG, "${source.name} non si copia", e)
    false
  }
  if (copied && files.delete(source)) return true
  if (destination.exists() && source.exists()) files.delete(destination)
  return false
}

/** Rimette al loro posto i file gia' spostati ([moved]), dall'ultimo al primo. Vero se ci riesce con tutti. */
private fun putBack(file: File, plan: MovePlan, moved: List<String>, files: DatabaseFiles): Boolean {
  val dir = file.parentFile ?: return false
  return moved.reversed().map { suffix -> moveOne(File(dir, plan.target + suffix), File(file.path + suffix), files) }.all { it }
}

// --- il controllo dopo un database segnato rovinato --------------------------------------------------

/**
 * Al primo avvio dopo che SQLite ha trovato una pagina rovinata (il segno `<nome>.corrupt`): prima una
 * copia grezza a byte, poi `PRAGMA quick_check`. Se dice «ok» il segno si toglie; se no il database e'
 * davvero rovinato e va messo da parte (lo fa chi chiama).
 */
internal fun checkMarkedCorruption(file: File, now: Long, files: DatabaseFiles = RealDatabaseFiles): CorruptionCheck {
  val marker = corruptMarker(file)
  if (!marker.exists()) return CorruptionCheck.None
  if (!file.exists()) {
    files.delete(marker)
    return CorruptionCheck.None
  }
  val raw = try {
    rawCopy(file, readHeaderVersion(file), now, files)
  } catch (e: Exception) {
    Log.w(TAG, "copia grezza del database segnato rovinato non riuscita: controllo lo stesso", e)
    null
  }
  val check = try {
    quickCheck(file)
  } catch (e: Exception) {
    describe(e)
  }
  if (check == "ok") {
    files.delete(marker)
    return CorruptionCheck.Healthy(raw)
  }
  return CorruptionCheck.Damaged("quick_check: $check", raw)
}

/** `PRAGMA quick_check` sull'originale, aperto come per la fotografia (senza mai cancellarlo). */
private fun quickCheck(file: File): String {
  val wal = isWal(file)
  val params = SQLiteDatabase.OpenParams.Builder()
    .setOpenFlags(SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS or if (wal) SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING else 0)
    .setErrorHandler(KeepFileOnCorruption)
    .apply { if (!wal) setJournalMode("DELETE") }
    .build()
  return SQLiteDatabase.openDatabase(file, params).use { db ->
    db.rawQuery("PRAGMA quick_check", null).use { cursor ->
      val lines = buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
      lines.singleOrNull() ?: lines.take(3).joinToString("; ")
    }
  }
}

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
  SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, KeepFileOnCorruption)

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
 * I resti di una copia o di una scrittura interrotte (un processo ucciso a meta'), tutti nostri:
 *
 * - i nomi temporanei delle copie, con i loro file accanto (anche `.tmp-journal`): quelli di prima
 *   della correzione (`….v6-backup.tmp`) e quelli nuovi (`….v6-backup.<numero>.tmp`);
 * - i temporanei dei segni scritti in modo atomico (`<nome>.moving.<numero>.tmp` e simili);
 * - i file accanto di una copia rimasti senza la loro copia (una promozione o una rotazione interrotte).
 *
 * Mai la `v3-backup` storica, coi suoi file; mai le copie, gli spostamenti da parte e i file dell'app.
 */
private fun removeLeftovers(dir: File, name: String, files: DatabaseFiles) {
  val escaped = Regex.escape(name)
  val temp = Regex("""$escaped\.v(\d+|x)-(backup|grezza)[^/]*\.tmp(-wal|-shm|-journal)?""")
  val markerTemp = Regex("""$escaped\.(moving|corrupt|recovered)\.\d+\.tmp""")
  val copySide = Regex("""($escaped\.v(\d+|x)-(backup|grezza)[^/]*?)(-wal|-shm|-journal)""")
  for (candidate in dir.listFiles().orEmpty()) {
    if (!candidate.isFile) continue
    val fileName = candidate.name
    if (fileName.startsWith("$name$V3_BACKUP")) continue
    val orphanSide = copySide.matchEntire(fileName)?.let { !File(dir, it.groupValues[1]).exists() } ?: false
    if (temp.matches(fileName) || markerTemp.matches(fileName) || orphanSide) {
      if (!files.delete(candidate)) Log.w(TAG, "resto $fileName non tolto")
    }
  }
}

/**
 * La rotazione delle copie controllate (`<nome>.v<N>-backup` e `….<ora>`). Si tengono sempre:
 *
 * - le copie delle **ultime due versioni diverse**;
 * - la copia della **v7**, l'ultima prima della 4.0, e la `v3-backup` storica;
 * - ogni copia piu' giovane di **30 giorni**.
 *
 * Le altre si tolgono, prima i file accanto e il database per ultimo. Le copie grezze e i file messi da
 * parte non si toccano mai.
 */
internal fun pruneCopies(dir: File, name: String, now: Long, files: DatabaseFiles = RealDatabaseFiles) {
  val pattern = Regex("""${Regex.escape(name)}\.v(\d+)-backup(\.\d+)?""")
  val copies = dir.listFiles().orEmpty().filter { it.isFile }.mapNotNull { copy ->
    pattern.matchEntire(copy.name)?.let { copy to it.groupValues[1].toInt() }
  }
  val latest = copies.map { it.second }.distinct().sortedDescending().take(2).toSet()
  copies
    .filter { (copy, version) -> version != 3 && version != LAST_VERSION_BEFORE_4_0 && version !in latest && now - copy.lastModified() > KEEP_COPIES_MILLIS }
    .forEach { (copy, version) ->
      Log.i(TAG, "rotazione: tolgo la copia della v$version (${copy.name})")
      deleteGroup(copy, files)
    }
}

/** Toglie un gruppo di file nostri: prima i file accanto, il database per ultimo. */
private fun deleteGroup(base: File, files: DatabaseFiles) {
  (SIDE_SUFFIXES + "").forEach { suffix -> File(base.path + suffix).takeIf { it.exists() }?.let { files.delete(it) } }
}

/** Toglie i file accanto che un'apertura in sola lettura lascia vicino a una copia (vuoti: sono nostri). */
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
