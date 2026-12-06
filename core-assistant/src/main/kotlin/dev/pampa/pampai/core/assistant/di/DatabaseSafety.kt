package dev.pampa.pampai.core.assistant.di

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile

private const val TAG = "PampaiDatabase"

/*
 * Le difese dei dati del database (F12.pampai.1a): la copia di sicurezza prima di ogni cambio di
 * versione e lo spostamento da parte di un database che non si apre. Due regole, che valgono per
 * ogni riga qui sotto: **un file dell'utente non si cancella mai prima che ce ne sia una copia
 * controllata**, e **una copia gia' fatta non si sovrascrive**.
 */

/**
 * I file di un database SQLite: lui, il suo WAL e la memoria condivisa, e il giornale di ritorno
 * (`-journal`, se Room non e' in WAL): vanno sempre insieme, perche' un WAL o un giornale rimasti
 * accanto a un database che non e' il loro lo rovinano.
 */
internal val SQLITE_SUFFIXES = listOf("", "-wal", "-shm", "-journal")

/** La copia storica della versione 3: c'era gia' prima di questa regola, e non si tocca mai. */
private const val V3_BACKUP = ".v3-backup"

/**
 * Le operazioni sui file che la copia e lo spostamento usano: un parametro, cosi' le prove simulano
 * un disco pieno, un nome che non si rinomina o un file che non si cancella.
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

  /** La copia c'e' ed e' controllata: [file] (piu' `-wal` e `-shm`, se c'erano) e' la versione [version]. */
  data class Done(val file: File, val version: Int) : BackupResult

  /** La copia non si e' potuta fare (disco pieno, copia che non passa il controllo due volte). */
  data class Failed(val reason: String) : BackupResult
}

/** Com'e' andato lo spostamento da parte di un database che non si apre. */
internal sealed interface MoveAsideResult {
  /** I file sono ora `<nome>.broken-<ora>` (piu' `-wal` e `-shm`): al loro posto si apre un database nuovo. */
  data class Moved(val name: String) : MoveAsideResult

  /** Non si e' potuto spostarli ne' copiarli: sono rimasti dov'erano, interi. */
  data class KeptInPlace(val reason: String) : MoveAsideResult
}

/** La firma di prima, per l'apertura e per le prove: il database [name] dell'app, verso la versione dell'app. */
internal fun backupBeforeMigration(context: Context, name: String): BackupResult =
  backupBeforeMigration(context.getDatabasePath(name), PAMPAI_DB_VERSION)

/** La firma di prima, per le prove: sposta da parte il database [name] dell'app. */
internal fun moveAside(context: Context, name: String, now: Long): MoveAsideResult = moveAside(context.getDatabasePath(name), now)

/**
 * La copia di sicurezza prima che Room tocchi il database: se la versione sul disco (`user_version`,
 * letta in sola lettura prima che Room lo apra) e' diversa da [targetVersion], si copia [file] (piu'
 * `-wal` e `-shm`) in `<nome>.v<versione>-backup`.
 *
 * - **Piu' vecchia**: c'e' una migrazione davanti. **Piu' nuova**: una versione vecchia installata
 *   sopra una nuova cancella tutte le tabelle (`fallbackToDestructiveMigrationOnDowngrade`), e la
 *   copia e' l'unica cosa che resta.
 * - La copia si scrive con un nome temporaneo e si **controlla**: si apre in sola lettura, si
 *   rilegge `user_version` e si contano le righe di ogni tabella, che devono essere quelle
 *   dell'originale letto col suo WAL (cosi' anche le righe che stanno solo nel WAL ci sono). Una copia
 *   che non passa si toglie e si ritenta una volta; solo una copia buona prende il nome vero.
 * - Una copia gia' fatta non si sovrascrive mai: se il nome e' preso (una migrazione interrotta e
 *   ripresa, una versione vecchia installata e poi tolta) la nuova si chiama `….v<versione>-backup.<ora>`.
 * - Si tengono le ultime [keep] copie (la nuova e le piu' recenti); `<nome>.v3-backup`, la copia
 *   storica, non si tocca.
 */
internal fun backupBeforeMigration(
  file: File,
  targetVersion: Int,
  now: Long = System.currentTimeMillis(),
  files: DatabaseFiles = RealDatabaseFiles,
  keep: Int = 2,
): BackupResult {
  if (!file.exists()) return BackupResult.NotNeeded
  val dir = file.parentFile ?: return BackupResult.Failed("cartella del database sconosciuta")
  // A ogni avvio si legge solo la versione (com'era prima); le righe si contano solo se serve la copia.
  val version = readVersion(file)
  // 0: un database mai preparato da Room; -1: un'intestazione illeggibile (lo spostera' moveAside).
  if (version <= 0 || version == targetVersion) return BackupResult.NotNeeded
  val original = readFacts(file)

  removeLeftovers(dir, file.name, files)
  val target = freeName(dir, "${file.name}.v$version-backup") { base, n -> "$base.${now + n}" }
  val temp = File(dir, "${target.name}.tmp")
  var reason = "la copia non passa il controllo"
  repeat(2) {
    try {
      copyAll(file, temp, files)
      if (verifyBackup(temp, version, original, file)) {
        promote(temp, target, files)
        target.setLastModified(now)
        prune(dir, file.name, target, keep, files)
        return BackupResult.Done(target, version)
      }
      reason = "la copia non passa il controllo"
    } catch (e: Throwable) {
      reason = e.message ?: e::class.java.simpleName
    }
    // Una copia che non passa si toglie (aveva un nome temporaneo: non e' di nessuno).
    deleteAll(temp, files)
    deleteAll(target, files)
  }
  return BackupResult.Failed(reason)
}

/**
 * Sposta i file del database che non si apre in `<nome>.broken-<ora>`: restano, ma non bloccano
 * l'app. Prima si prova a rinominare; se non si puo', si copia e si controlla che la copia abbia
 * gli stessi byte, e solo allora si cancella l'originale. Se un file non si riesce ne' a rinominare
 * ne' a copiare, o un originale copiato non si cancella, **tutto torna com'era** (anche il WAL: un
 * WAL vecchio accanto a un database nuovo lo rovinerebbe) e l'originale resta dov'e'.
 */
internal fun moveAside(file: File, now: Long, files: DatabaseFiles = RealDatabaseFiles): MoveAsideResult {
  val dir = file.parentFile ?: return MoveAsideResult.KeptInPlace("cartella del database sconosciuta")
  val target = freeName(dir, "${file.name}.broken-$now") { base, n -> "$base-$n" }
  val sources = SQLITE_SUFFIXES.map { File(file.path + it) }.filter { it.exists() }
  val moves = mutableListOf<Pair<File, File>>()
  val copies = mutableListOf<Pair<File, File>>()
  for (source in sources) {
    val destination = File(target.path + source.name.removePrefix(file.name))
    if (files.rename(source, destination)) {
      moves += source to destination
      continue
    }
    val copied = runCatching { files.copy(source, destination); sameBytes(source, destination) }.getOrDefault(false)
    if (copied) {
      copies += source to destination
      continue
    }
    if (destination.exists()) files.delete(destination)
    undo(moves + copies, files)
    return MoveAsideResult.KeptInPlace("${source.name} non si rinomina e non si copia")
  }
  // Gli originali copiati si cancellano solo ora, con tutte le copie controllate: prima i file
  // accanto (giornale, WAL, memoria condivisa), per ultimo il database.
  for ((source, _) in copies.sortedByDescending { it.first.name.length }) {
    if (!files.delete(source)) {
      undo(moves + copies, files)
      return MoveAsideResult.KeptInPlace("${source.name} copiato ma non si cancella")
    }
  }
  return MoveAsideResult.Moved(target.name)
}

/**
 * Torna com'era: gli originali al loro posto, le copie fatte (con nomi che erano liberi) tolte. Una
 * copia si toglie solo se l'originale c'e' (o e' stato rimesso con gli stessi byte).
 */
private fun undo(pairs: List<Pair<File, File>>, files: DatabaseFiles) {
  for ((source, destination) in pairs) {
    if (!source.exists() && destination.exists() && !files.rename(destination, source)) {
      runCatching { files.copy(destination, source) }
    }
    if (source.exists() && destination.exists() && sameBytes(source, destination)) files.delete(destination)
  }
}

/** Quello che serve per controllare una copia: la versione e le righe di ogni tabella. */
internal data class DatabaseFacts(val version: Int, val rows: Map<String, Long>)

/**
 * `user_version` e le righe di ogni tabella, in sola lettura (SQLite legge anche il WAL, se c'e').
 * Null se SQLite non lo apre. Una tabella che non si conta vale -1, da tutte e due le parti.
 */
internal fun readFacts(file: File): DatabaseFacts? = runCatching {
  openReadOnly(file).use { db ->
    val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'", null).use { cursor ->
      buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }
    val rows = tables.sorted().associateWith { table ->
      runCatching {
        db.rawQuery("SELECT COUNT(*) FROM `${table.replace("`", "``")}`", null).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else -1L }
      }.getOrDefault(-1L)
    }
    DatabaseFacts(db.version, rows)
  }
}.getOrNull()

/** `user_version`, con un'apertura in sola lettura chiusa subito; se SQLite non la apre, dall'intestazione. */
internal fun readVersion(file: File): Int = runCatching {
  openReadOnly(file).use { it.version }
}.getOrElse { readHeaderVersion(file) }

/**
 * Un'apertura in sola lettura che non cancella mai il file. Senza un gestore d'errore Android usa
 * `DefaultDatabaseErrorHandler`, che davanti a un file rovinato **lo cancella**, anche in sola
 * lettura e anche solo per leggere la versione. Il codice di prima della F12.pampai.1a leggeva
 * cosi' la versione, a ogni avvio: un database rovinato spariva prima ancora che Room lo vedesse.
 */
private fun openReadOnly(file: File): SQLiteDatabase =
  SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, KeepFileOnCorruption)

/** Il gestore d'errore che lascia il file com'e': lo dice nel registro e basta. */
private val KeepFileOnCorruption = DatabaseErrorHandler { db ->
  Log.w(TAG, "SQLite dice che ${File(db.path).name} e' rovinato: in sola lettura non si tocca")
}

/**
 * La versione scritta nell'intestazione del file, dove `user_version` sta in 4 byte all'offset 60:
 * per quando SQLite non apre il database in sola lettura (un database in WAL senza `-shm` puo' non
 * aprirsi cosi'). Cambia solo con una migrazione. -1 se il file e' troppo corto o non comincia come
 * un database SQLite: i byte di un file rovinato non sono una versione.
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

/** La copia e' buona se SQLite la apre e ci trova la versione e le stesse righe dell'originale. */
private fun verifyBackup(copy: File, version: Int, original: DatabaseFacts?, originalFile: File): Boolean {
  if (original == null) {
    // SQLite non ha aperto nemmeno l'originale: almeno la stessa intestazione e gli stessi byte.
    return readHeaderVersion(copy) == version &&
      SQLITE_SUFFIXES.all { suffix -> File(originalFile.path + suffix).let { !it.exists() || sameBytes(it, File(copy.path + suffix)) } }
  }
  val facts = readFacts(copy) ?: return false
  return facts.version == version && facts.rows == original.rows
}

private fun copyAll(from: File, to: File, files: DatabaseFiles) {
  deleteAll(to, files)
  SQLITE_SUFFIXES.forEach { suffix ->
    val source = File(from.path + suffix)
    if (source.exists()) files.copy(source, File(to.path + suffix))
  }
}

/** Dal nome temporaneo a quello vero: prima `-wal` e `-shm`, il database per ultimo. */
private fun promote(temp: File, target: File, files: DatabaseFiles) {
  for (suffix in SQLITE_SUFFIXES.reversed()) {
    val from = File(temp.path + suffix)
    if (from.exists() && !files.rename(from, File(target.path + suffix))) error("la copia non prende il suo nome (${from.name})")
  }
}

private fun deleteAll(base: File, files: DatabaseFiles) {
  SQLITE_SUFFIXES.forEach { suffix -> File(base.path + suffix).takeIf { it.exists() }?.let { files.delete(it) } }
}

/** I resti di una copia interrotta (un processo ucciso a meta'): nomi temporanei, di nessuno. */
private fun removeLeftovers(dir: File, name: String, files: DatabaseFiles) {
  val pattern = Regex("""${Regex.escape(name)}\.v\d+-backup(\.\d+)?\.tmp(-wal|-shm)?""")
  dir.listFiles().orEmpty().filter { it.isFile && pattern.matches(it.name) }.forEach { files.delete(it) }
}

/** Le copie oltre le ultime [keep] si tolgono; quella appena fatta e `.v3-backup` restano sempre. */
private fun prune(dir: File, name: String, newest: File, keep: Int, files: DatabaseFiles) {
  val pattern = Regex("""${Regex.escape(name)}\.v\d+-backup(\.\d+)?""")
  dir.listFiles().orEmpty()
    .filter { it.isFile && pattern.matches(it.name) && it.name != "$name$V3_BACKUP" && it.name != newest.name }
    .sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
    .drop((keep - 1).coerceAtLeast(0))
    .forEach { deleteAll(it, files) }
}

/** Il primo nome libero (con `-wal` e `-shm`): [base], poi quelli che [next] costruisce. */
private fun freeName(dir: File, base: String, next: (String, Int) -> String): File {
  fun taken(candidate: File) = SQLITE_SUFFIXES.any { File(candidate.path + it).exists() } || File("${candidate.path}.tmp").exists()
  var candidate = File(dir, base)
  var n = 0
  while (taken(candidate)) candidate = File(dir, next(base, n++))
  return candidate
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
