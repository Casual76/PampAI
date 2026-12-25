package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.RoomDatabase
import dev.pampa.pampai.core.assistant.di.DatabaseLock
import dev.pampa.pampai.core.assistant.di.SQLITE_SUFFIXES
import dev.pampa.pampai.core.assistant.di.writeAtomically
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference

/**
 * L'archivio delle conversazioni (F12.pampai.1a, secondo giro di correzioni): **quale file** e' il
 * database in uso. Di solito `pampai.db`; dopo un «Ricomincia con un archivio nuovo» scelto dalla
 * persona, un altro nome (`pampai-2.db`, `pampai-3.db`…). L'archivio di prima resta dov'era, con il suo
 * nome, intero: nessun file si rinomina, si sposta o si cancella.
 *
 * Lo stato sta in `pampai-archivio.txt`, nella cartella dei database, scritto in modo atomico e fino al
 * disco ([writeAtomically]). E' lui, non un avviso della UI, a dire che l'archivio e' nuovo: chiudere un
 * banner non lo cambia.
 *
 * ```
 * in-uso=pampai-2.db
 * da-parte=pampai.db|<ora in ms>|<perche', su una riga>
 * ```
 */
data class ArchiveState(val inUse: String, val setAside: List<SetAsideArchive> = emptyList())

/** Un archivio messo da parte con «Ricomincia»: il file [name] resta li', intero. */
data class SetAsideArchive(val name: String, val atMillis: Long, val reason: String)

/** Il file dello stato dell'archivio, nella cartella dei database. */
internal const val ARCHIVE_STATE_FILE = "pampai-archivio.txt"

/** I nomi che un archivio puo' avere: `pampai.db`, `pampai-2.db`, `pampai-3.db`… */
private val ARCHIVE_NAME = Regex("""pampai(-\d+)?\.db""")

internal fun archiveStateFile(dir: File): File = File(dir, ARCHIVE_STATE_FILE)

/**
 * Lo stato dell'archivio c'e' e si legge, ma non ha senso (una riga sconosciuta, un nome che non e' di un
 * archivio): riprovare non lo fa passare. Un errore di lettura del disco, invece, e' un [IOException]
 * qualunque, e si riprova (terzo giro, Neon D3).
 */
internal class InvalidArchiveState(message: String) : IOException(message)

/**
 * Lo stato dell'archivio. Senza file: `pampai.db`, come sempre. Con un file che non si legge lancia
 * [IOException], con uno che non ha senso [InvalidArchiveState]: non si ripiega mai in silenzio su
 * `pampai.db`, che dopo un «Ricomincia» e' l'archivio messo da parte.
 */
internal fun readArchiveState(dir: File): ArchiveState {
  val file = archiveStateFile(dir)
  if (!file.exists()) return ArchiveState(PAMPAI_DB_NAME)
  var inUse: String? = null
  val aside = mutableListOf<SetAsideArchive>()
  for (line in file.readLines()) {
    if (line.isBlank()) continue
    val value = line.substringAfter('=', "")
    when (line.substringBefore('=', "")) {
      "in-uso" -> inUse = value.trim()
      "da-parte" -> {
        val parts = value.split('|', limit = 3)
        val at = parts.getOrNull(1)?.toLongOrNull() ?: throw InvalidArchiveState("riga dello stato dell'archivio senza l'ora")
        aside += SetAsideArchive(parts[0].trim(), at, parts.getOrNull(2).orEmpty())
      }
      else -> throw InvalidArchiveState("riga sconosciuta nello stato dell'archivio")
    }
  }
  val name = inUse ?: throw InvalidArchiveState("lo stato dell'archivio non dice quale file e' in uso")
  if (!ARCHIVE_NAME.matches(name) || aside.any { !ARCHIVE_NAME.matches(it.name) }) throw InvalidArchiveState("nome d'archivio non valido nello stato")
  return ArchiveState(name, aside)
}

private fun encode(state: ArchiveState): String = buildString {
  append("in-uso=").append(state.inUse).append('\n')
  state.setAside.forEach { append("da-parte=").append(it.name).append('|').append(it.atMillis).append('|').append(it.reason.replace('\n', ' ').replace('\r', ' ').take(300)).append('\n') }
}

/**
 * L'archivio che Room ha aperto in questo processo, per cartella (terzo giro, Neon D1). Il database
 * dell'app e' un singleton: il primo archivio che si apre resta aperto per tutto il processo. L'apertura
 * lo annota qui, dentro [DatabaseLock]; il cambio d'archivio ([startFreshArchive]), dentro lo stesso
 * lucchetto, lo guarda e **si rifiuta** finche' l'archivio e' aperto: lo stato non puo' mai indicare un
 * archivio diverso da quello su cui l'app scrive. Un riferimento debole: un database chiuso (o perso) non
 * conta piu'.
 */
internal object OpenArchives {
  private val open = HashMap<String, Pair<String, WeakReference<RoomDatabase>>>()

  fun opened(dir: File, name: String, database: RoomDatabase) {
    synchronized(open) { open[key(dir)] = name to WeakReference(database) }
  }

  /** Il nome dell'archivio aperto in [dir], o null se nessuno lo e'. */
  fun current(dir: File): String? = synchronized(open) {
    val entry = open[key(dir)]
    if (entry != null && entry.second.get()?.isOpen == true) {
      entry.first
    } else {
      open.remove(key(dir))
      null
    }
  }

  private fun key(dir: File): String = dir.absoluteFile.normalize().path
}

/** Il cambio d'archivio rifiutato: l'archivio [name] e' aperto da Room in questo processo. */
internal class ArchiveInUseException(name: String) : IllegalStateException("l'archivio $name e' aperto: non si cambia sotto Room")

/**
 * «Ricomincia con un archivio nuovo», **solo dopo il si' della persona**: sceglie un nome che nessun
 * file usa ancora (`pampai-<n>.db`, n da 2), lo scrive nello stato come archivio in uso e annota quello
 * di prima fra i messi da parte, con l'ora e il perche'. Non apre, non rinomina, non tocca nessun file
 * degli archivi. Dentro [DatabaseLock], come l'apertura; con un archivio aperto da Room si rifiuta
 * ([ArchiveInUseException], vedi [OpenArchives]). Di solito lo chiama l'avvio dei dati, in fila con i suoi
 * giri (`DataStartup.replaceArchive`).
 *
 * Se lo stato di prima non si legge, il nuovo lo sostituisce, e fra i messi da parte vanno tutti gli
 * archivi che ci sono nella cartella (terzo giro, Neon D6): la storia dice ancora dove sono le
 * conversazioni di prima, e i loro file restano tutti dove sono.
 */
internal fun startFreshArchive(dir: File, reason: String, now: Long): ArchiveState = DatabaseLock.withLock(dir) {
  OpenArchives.current(dir)?.let { throw ArchiveInUseException(it) }
  val current = runCatching { readArchiveState(dir) }.getOrNull()
  val previous = if (current != null) {
    current.setAside + SetAsideArchive(current.inUse, now, reason)
  } else {
    archivesOnDisk(dir).map { SetAsideArchive(it, now, reason) }
  }
  val used = (previous.map { it.name } + listOfNotNull(current?.inUse)).toSet()
  var n = 2
  while (true) {
    val candidate = "pampai-$n.db"
    val taken = candidate in used || SQLITE_SUFFIXES.any { File(dir, candidate + it).exists() } || File(dir, "$candidate.corrupt").exists()
    if (!taken) break
    n++
  }
  ArchiveState("pampai-$n.db", previous).also { writeAtomically(archiveStateFile(dir), encode(it)) }
}

/**
 * 2.0.1 · U7: quando la persona ha scelto l'ultima volta «Ricomincia con un archivio nuovo», o null se mai. I file di
 * prima di quell'ora possono essere dell'archivio messo da parte: il database in uso non li conosce.
 */
internal fun lastSetAsideMillis(context: Context): Long? =
  readArchiveState(context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!).setAside.maxOfOrNull { it.atMillis }

/**
 * Gli archivi che ci sono nella cartella (anche solo con un loro file accanto), dal meno al piu' recente
 * secondo l'ultima modifica: per quando lo stato non si legge.
 */
private fun archivesOnDisk(dir: File): List<String> {
  val suffixes = SQLITE_SUFFIXES.sortedByDescending { it.length }
  val names = dir.list().orEmpty().mapNotNull { fileName ->
    suffixes.firstOrNull { fileName.endsWith(it) }?.let { fileName.removeSuffix(it) }?.takeIf { ARCHIVE_NAME.matches(it) }
  }.distinct()
  return names.sortedWith(compareBy({ name -> SQLITE_SUFFIXES.maxOf { File(dir, name + it).lastModified() } }, { it }))
}
