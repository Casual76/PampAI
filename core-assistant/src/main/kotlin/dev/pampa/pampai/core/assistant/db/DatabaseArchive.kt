package dev.pampa.pampai.core.assistant.db

import dev.pampa.pampai.core.assistant.di.DatabaseLock
import dev.pampa.pampai.core.assistant.di.SQLITE_SUFFIXES
import dev.pampa.pampai.core.assistant.di.writeAtomically
import java.io.File
import java.io.IOException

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
 * Lo stato dell'archivio. Senza file: `pampai.db`, come sempre. Con un file che non si legge o non ha
 * senso **lancia** [IOException]: non si ripiega mai in silenzio su `pampai.db`, che dopo un
 * «Ricomincia» e' l'archivio messo da parte.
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
        val at = parts.getOrNull(1)?.toLongOrNull() ?: throw IOException("riga dello stato dell'archivio senza l'ora")
        aside += SetAsideArchive(parts[0].trim(), at, parts.getOrNull(2).orEmpty())
      }
      else -> throw IOException("riga sconosciuta nello stato dell'archivio")
    }
  }
  val name = inUse ?: throw IOException("lo stato dell'archivio non dice quale file e' in uso")
  if (!ARCHIVE_NAME.matches(name) || aside.any { !ARCHIVE_NAME.matches(it.name) }) throw IOException("nome d'archivio non valido nello stato")
  return ArchiveState(name, aside)
}

private fun encode(state: ArchiveState): String = buildString {
  append("in-uso=").append(state.inUse).append('\n')
  state.setAside.forEach { append("da-parte=").append(it.name).append('|').append(it.atMillis).append('|').append(it.reason.replace('\n', ' ').replace('\r', ' ').take(300)).append('\n') }
}

/**
 * «Ricomincia con un archivio nuovo», **solo dopo il si' della persona**: sceglie un nome che nessun
 * file usa ancora (`pampai-<n>.db`, n da 2), lo scrive nello stato come archivio in uso e annota quello
 * di prima fra i messi da parte, con l'ora e il perche'. Non apre, non rinomina, non tocca nessun file
 * degli archivi. Dentro [DatabaseLock], come l'apertura. Se lo stato di prima non si legge, il nuovo lo
 * sostituisce (i file degli archivi restano tutti dove sono).
 */
internal fun startFreshArchive(dir: File, reason: String, now: Long): ArchiveState = DatabaseLock.withLock(dir) {
  val current = runCatching { readArchiveState(dir) }.getOrNull()
  val used = current?.let { it.setAside.map { aside -> aside.name } + it.inUse }.orEmpty().toSet()
  var n = 2
  while (true) {
    val candidate = "pampai-$n.db"
    val taken = candidate in used || SQLITE_SUFFIXES.any { File(dir, candidate + it).exists() } || File(dir, "$candidate.corrupt").exists()
    if (!taken) break
    n++
  }
  val previous = current?.let { it.setAside + SetAsideArchive(it.inUse, now, reason) }.orEmpty()
  ArchiveState("pampai-$n.db", previous).also { writeAtomically(archiveStateFile(dir), encode(it)) }
}
