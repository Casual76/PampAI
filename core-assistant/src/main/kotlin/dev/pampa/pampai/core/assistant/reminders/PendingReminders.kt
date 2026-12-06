package dev.pampa.pampai.core.assistant.reminders

import android.content.Context
import android.util.Log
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
 * Il file (`files/promemoria-in-sospeso.txt`, righe `id|azione|ora`) si scrive in modo atomico, fuori
 * dal database: si legge e si scrive anche quando il database non si apre.
 */
internal class PendingReminders(private val file: File) {

  constructor(context: Context) : this(File(context.filesDir, FILE))

  data class Entry(val id: Long, val action: String, val atMillis: Long)

  /** Le righe; un file che non si legge vale «nessuna» (e lo dice il registro). */
  fun all(): List<Entry> = synchronized(LOCK) {
    try {
      read()
    } catch (e: Exception) {
      Log.w(ReminderReceiver.TAG, "i promemoria in sospeso non si leggono", e)
      emptyList()
    }
  }

  /** Aggiunge (o aggiorna) la riga di [id] per [action]. Lancia se non si salva. */
  fun put(id: Long, action: String, atMillis: Long) = synchronized(LOCK) {
    val entries = read().filterNot { it.id == id && it.action == action } + Entry(id, action, atMillis)
    write(entries)
  }

  /** Toglie le righe di [id] (per [action], o tutte). Un errore si scrive nel registro e basta. */
  fun remove(id: Long, action: String? = null) = synchronized(LOCK) {
    try {
      val entries = read()
      val kept = entries.filterNot { it.id == id && (action == null || it.action == action) }
      if (kept.size != entries.size) write(kept)
    } catch (e: Exception) {
      Log.w(ReminderReceiver.TAG, "promemoria $id in sospeso non tolto", e)
    }
  }

  private fun read(): List<Entry> {
    if (!file.exists()) return emptyList()
    return file.readLines().filter { it.isNotBlank() }.map { line ->
      val parts = line.split('|')
      if (parts.size != 3) throw IOException("riga dei promemoria in sospeso non valida")
      Entry(parts[0].toLong(), parts[1], parts[2].toLong())
    }
  }

  private fun write(entries: List<Entry>) {
    writeAtomically(file, entries.joinToString("") { "${it.id}|${it.action}|${it.atMillis}\n" })
  }

  private companion object {
    const val FILE = "promemoria-in-sospeso.txt"

    /** Uno per il processo: il ricevitore e il repository ne fanno ognuno una copia. */
    val LOCK = Any()
  }
}
