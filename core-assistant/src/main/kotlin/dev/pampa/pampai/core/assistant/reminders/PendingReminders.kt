package dev.pampa.pampai.core.assistant.reminders

import android.content.Context
import android.util.Log
import dev.pampa.pampai.core.assistant.db.OpenArchives
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.di.writeAtomically
import java.io.File
import java.io.IOException

/**
 * Le sveglie dei promemoria che il database non ricorda (F12.pampai.1a, secondo giro, Sol N9): il
 * rinvio «Fra 10 min» di un promemoria che si ripete, o di uno qualunque quando i dati non sono pronti.
 * Una sveglia di sistema sola non basta: sparisce con un riavvio, e se alla sua ora i dati non ci sono
 * ancora l'unica cosa che resta e' la notifica generica. Qui ogni rinvio e' una riga durevole (id,
 * azione, orario), senza doppioni per (id, azione): quando i dati tornano
 * [ReminderRepository.rescheduleAll] rimette la sveglia, e alla sua ora il promemoria arriva col suo
 * testo; poi la riga si toglie.
 *
 * **Ogni riga e' dell'archivio in uso quando e' nata** (terzo giro, Neon D8): l'id di un promemoria vale
 * solo nel suo archivio. Dopo un «Ricomincia con un archivio nuovo» i rinvii dell'archivio di prima non si
 * vedono piu' (e [ReminderRepository.rescheduleAll] li toglie): con lo stesso numero, non fanno suonare un
 * promemoria nuovo dell'archivio nuovo.
 *
 * Il file (`files/promemoria-in-sospeso.txt`, righe `id|azione|ora|archivio`; quelle di tre campi, del
 * secondo giro, sono di `pampai.db`) si scrive in modo atomico, fuori dal database: si legge e si scrive
 * anche quando il database non si apre.
 */
internal class PendingReminders(private val file: File, private val archive: () -> String? = { PAMPAI_DB_NAME }) {

  constructor(context: Context, archive: () -> String? = { currentArchiveName(context) }) : this(File(context.filesDir, FILE), archive)

  data class Entry(val id: Long, val action: String, val atMillis: Long)

  /** Una riga del file: il rinvio e il suo archivio. */
  private data class Line(val entry: Entry, val archive: String)

  /** Le righe dell'archivio in uso; un file che non si legge (o un archivio che non si sa) vale «nessuna», e lo dice il registro. */
  fun all(): List<Entry> = synchronized(LOCK) {
    try {
      val name = archive() ?: throw IOException("non so quale archivio e' in uso")
      read().filter { it.archive == name }.map { it.entry }
    } catch (e: Exception) {
      Log.w(ReminderReceiver.TAG, "i promemoria in sospeso non si leggono", e)
      emptyList()
    }
  }

  /** Aggiunge (o aggiorna) la riga di [id] per [action], nell'archivio in uso. Lancia se non si salva. */
  fun put(id: Long, action: String, atMillis: Long) {
    synchronized(LOCK) {
      val name = archive() ?: throw IOException("non so quale archivio e' in uso: il rinvio non si salva")
      val lines = read().filterNot { it.archive == name && it.entry.id == id && it.entry.action == action } + Line(Entry(id, action, atMillis), name)
      write(lines)
    }
  }

  /** Toglie le righe di [id] (per [action], o tutte) dell'archivio in uso. Un errore si scrive nel registro e basta. */
  fun remove(id: Long, action: String? = null) {
    synchronized(LOCK) {
      try {
        val name = archive() ?: throw IOException("non so quale archivio e' in uso")
        val lines = read()
        val kept = lines.filterNot { it.archive == name && it.entry.id == id && (action == null || it.entry.action == action) }
        if (kept.size != lines.size) write(kept)
      } catch (e: Exception) {
        Log.w(ReminderReceiver.TAG, "promemoria $id in sospeso non tolto", e)
      }
    }
  }

  /** Toglie le righe degli archivi che non sono quello in uso: erano rinvii di promemoria che qui non ci sono. */
  fun forgetOtherArchives() {
    synchronized(LOCK) {
      try {
        val name = archive() ?: return
        val lines = read()
        val kept = lines.filter { it.archive == name }
        if (kept.size != lines.size) write(kept)
      } catch (e: Exception) {
        Log.w(ReminderReceiver.TAG, "i promemoria in sospeso degli archivi di prima non si tolgono", e)
      }
    }
  }

  private fun read(): List<Line> {
    if (!file.exists()) return emptyList()
    return file.readLines().filter { it.isNotBlank() }.map { line ->
      val parts = line.split('|')
      if (parts.size != 3 && parts.size != 4) throw IOException("riga dei promemoria in sospeso non valida")
      Line(Entry(parts[0].toLong(), parts[1], parts[2].toLong()), parts.getOrNull(3) ?: PAMPAI_DB_NAME)
    }
  }

  private fun write(lines: List<Line>) {
    writeAtomically(file, lines.joinToString("") { "${it.entry.id}|${it.entry.action}|${it.entry.atMillis}|${it.archive}\n" })
  }

  private companion object {
    const val FILE = "promemoria-in-sospeso.txt"

    /** Uno per il processo: il ricevitore e il repository ne fanno ognuno una copia. */
    val LOCK = Any()
  }
}

/**
 * L'archivio in uso: se Room ha gia' aperto un archivio in questo processo ([OpenArchives.current]),
 * usa quello (e' il singleton vivo, immutabile per tutto il processo e non fallisce per I/O temporanei);
 * altrimenti legge lo stato su disco, null se lo stato non si legge.
 */
internal fun currentArchiveName(context: Context): String? {
  val dir = context.getDatabasePath(PAMPAI_DB_NAME).parentFile ?: return null
  OpenArchives.current(dir)?.let { return it }
  return try {
    readArchiveState(dir).inUse
  } catch (e: Exception) {
    null
  }
}
