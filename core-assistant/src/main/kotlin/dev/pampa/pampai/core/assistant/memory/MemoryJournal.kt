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
  val key: String? = null,
) {
  companion object {
    const val FORGET_ALL = "forget_all"
    const val FORGET_APP = "forget_app"
    const val FORGET_GRANT = "forget_grant"
    const val BLOCK_APP = "block_app"
    const val FORGET_KEY = "forget_key"
    const val FORGET_AND_BLOCK_APP = "forget_and_block_app"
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
    // R5: fail-closed. Se il file esiste ma e' illeggibile/corrotto non si riparte vuoti (potrebbero esserci revoche).
    val loaded = file?.takeIf { it.exists() }?.let { f ->
      val raw = f.readText()
      if (raw.isBlank()) throw java.io.IOException("Registro memoria vuoto o troncato")
      json.decodeFromString<JournalState>(raw)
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

  /** Vero se la revoca [id] e' ancora nel registro. */
  suspend fun hasIntent(id: String): Boolean = locked {
    load().intents.any { it.id == id }
  }

  /** Vero se c'e' un «Dimentica tutto» in attesa per [archive]: la sola lettura non mostra piu' i ricordi di prima. */
  suspend fun forgetAllPending(archive: String?): Boolean = intents(archive).any { it.op == MemoryIntent.FORGET_ALL }

  suspend fun addIntent(intent: MemoryIntent) = locked {
    val state = load()
    save(state.copy(intents = state.intents.filterNot { it.id == intent.id } + intent))
  }

  /**
   * R4/R5: scrive [intent] nel registro e legge atomicamente lo stato della cassaforte sotto lo stesso lucchetto di
   * [drainCheckOrPublish]. Senza prendere il lucchetto della cassaforte evita deadlock con una `retryOpen` in corso,
   * garantendo che l'intento sia visto prima della pubblicazione di `Ready` oppure veda `Ready` gia' pubblicato.
   */
  suspend fun <S> addIntentAndReadState(intent: MemoryIntent, readState: () -> S): S = locked {
    val state = load()
    save(state.copy(intents = state.intents.filterNot { it.id == intent.id } + intent))
    readState()
  }

  /**
   * R5: controlla se restano revoche per [archive]; se non ne restano esegue [onEmpty] (pubblica `Ready`) dentro lo
   * stesso lucchetto di [addIntentAndReadState], chiudendo la finestra di gara fra `retryOpen` e una revoca concorrente.
   */
  suspend fun drainCheckOrPublish(archive: String?, onEmpty: () -> Unit): List<MemoryIntent> = locked {
    val pending = load().intents.filter { archive == null || it.archive == null || it.archive == archive }
    if (pending.isEmpty()) onEmpty()
    pending
  }

  suspend fun removeIntent(id: String) = locked {
    val state = load()
    if (state.intents.any { it.id == id }) save(state.copy(intents = state.intents.filterNot { it.id == id }))
  }

  /**
   * R5: esegue [onPending] su Room solo se l'intento [id] e' ancora presente nel registro e la cassaforte non e' gia'
   * passata a `Ready` (evita che un `onUnreadable` tardivo cancelli dati nuovi dopo che `retryOpen` ha gia' drenato).
   */
  suspend fun <T> runIfIntentPending(
    id: String,
    isReady: () -> Boolean,
    onPending: suspend () -> T,
    onAlreadyApplied: () -> T,
  ): T = withContext(Dispatchers.IO) {
    mutex.withLock {
      val stillPresent = load().intents.any { it.id == id }
      if (!stillPresent || isReady()) onAlreadyApplied() else onPending()
    }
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
