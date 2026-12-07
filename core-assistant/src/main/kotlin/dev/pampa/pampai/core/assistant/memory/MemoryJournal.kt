package dev.pampa.pampai.core.assistant.memory

import dev.pampa.pampai.core.assistant.di.writeAtomically
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Una revoca chiesta mentre la cassaforte era illeggibile (F12.pampai.3, C3): resta scritta su disco finche' la
 * cassaforte non torna leggibile, e si applica **prima** che qualcuno veda la cassaforte pronta. [archive] e' l'archivio
 * delle conversazioni in uso quando e' nata: una revoca dell'archivio messo da parte non tocca quello nuovo.
 */
@Serializable
data class MemoryIntent(
  val id: String,
  val op: String,
  val archive: String? = null,
  val app: String? = null,
  val grant: String? = null,
  val record: String? = null,
  val onlyProposed: Boolean = false,
  val blocked: Boolean = false,
) {
  companion object {
    const val FORGET_ALL = "forget_all"
    const val FORGET_APP = "forget_app"
    const val FORGET_GRANT = "forget_grant"
    const val BLOCK_APP = "block_app"
  }
}

/**
 * Gli avvisi di un dopo-turno gia' entrati nella cassaforte ma non ancora scritti sul messaggio [messageId] (C8): se il
 * processo muore fra i due, al giro dopo si riscrivono (l'aggiunta su Room e' per id, quindi rifarla non duplica).
 */
@Serializable
data class MemoryOutboxEntry(
  val messageId: Long,
  val archive: String? = null,
  val notices: List<PersistedMemoryNotice>,
)

@Serializable
private data class JournalState(
  val intents: List<MemoryIntent> = emptyList(),
  val outbox: List<MemoryOutboxEntry> = emptyList(),
)

/**
 * Il registro durevole della memoria: le revoche in attesa e gli avvisi da consegnare. Un file solo, scritto in modo
 * atomico ([writeAtomically]); senza file (le prove) vive in memoria. Non contiene mai chiavi dei servizi; contiene il
 * testo degli avvisi (gli stessi che finiscono sul messaggio) solo finche' non sono consegnati.
 */
class MemoryJournal(private val file: File?) {
  private val mutex = Mutex()
  private var cached: JournalState? = null
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  private fun load(): JournalState {
    cached?.let { return it }
    // Un registro che non si legge non blocca la memoria: si riparte vuoti (il caso e' nel report, F3-correzioni).
    val loaded = file?.takeIf { it.exists() }?.let { f ->
      runCatching { json.decodeFromString<JournalState>(f.readText()) }.getOrNull()
    } ?: JournalState()
    cached = loaded
    return loaded
  }

  private fun save(next: JournalState) {
    file?.let { writeAtomically(it, json.encodeToString(next)) }
    cached = next
  }

  private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

  /** Le revoche in attesa per l'archivio [archive] (tutte se l'archivio non si sa). */
  suspend fun intents(archive: String?): List<MemoryIntent> = locked {
    load().intents.filter { archive == null || it.archive == null || it.archive == archive }
  }

  /** Vero se c'e' un «Dimentica tutto» in attesa per [archive]: la sola lettura non mostra piu' i ricordi di prima. */
  suspend fun forgetAllPending(archive: String?): Boolean = intents(archive).any { it.op == MemoryIntent.FORGET_ALL }

  suspend fun addIntent(intent: MemoryIntent) = locked {
    val state = load()
    save(state.copy(intents = state.intents.filterNot { it.id == intent.id } + intent))
  }

  suspend fun removeIntent(id: String) = locked {
    val state = load()
    if (state.intents.any { it.id == id }) save(state.copy(intents = state.intents.filterNot { it.id == id }))
  }

  suspend fun outbox(archive: String?): List<MemoryOutboxEntry> = locked {
    load().outbox.filter { archive == null || it.archive == null || it.archive == archive }
  }

  suspend fun addOutbox(entry: MemoryOutboxEntry) = locked {
    val state = load()
    save(state.copy(outbox = state.outbox.filterNot { it.messageId == entry.messageId } + entry))
  }

  suspend fun removeOutbox(messageId: Long) = locked {
    val state = load()
    if (state.outbox.any { it.messageId == messageId }) save(state.copy(outbox = state.outbox.filterNot { it.messageId == messageId }))
  }

  companion object {
    const val FILE_NAME = "memory-journal.json"
  }
}
