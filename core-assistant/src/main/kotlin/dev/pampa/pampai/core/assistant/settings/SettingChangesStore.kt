package dev.pampa.pampai.core.assistant.settings

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultSection
import dev.pampa.pampai.core.assistant.memory.readTextOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * F12.pampai.20b · Un cambio di impostazione fatto da Aria (`imposta`), per la card in chat e per «Cosa ho cambiato».
 *
 * [beforePayload] e [afterPayload] sono lo stato serializzato (deterministico) che serve all'«Annulla» vero: mai un segreto o
 * una chiave. Per `come_risponde` portano l'id della versione di `soul.md`.
 */
@Serializable
data class SettingChangeRecord(
  val id: String,
  val key: String,
  val title: String,
  val summary: String,
  val beforeLabel: String,
  val afterLabel: String,
  val beforePayload: String? = null,
  val afterPayload: String? = null,
  val scope: String? = null,
  val conversationId: Long? = null,
  val messageId: Long? = null,
  val atMillis: Long,
  val sourceLabel: String? = null,
  val sticky: Boolean = false,
  val reversible: Boolean = true,
  val undone: Boolean = false,
  val undoneAtMillis: Long? = null,
  val stale: Boolean = false,
  val statusNote: String? = null,
  /** 2.0.2 · G6: la domanda che l'ha fatto annullare e la risposta che l'ha fatto (null dalla card, o a voce senza modello). */
  val undoneFor: Long? = null,
  val undoneBy: Long? = null,
) {
  /** Si puo' ancora annullare: reversibile, non annullato e non superato da un cambio piu' recente. */
  val canUndo: Boolean get() = reversible && !undone && !stale
}

@Serializable
internal data class SettingChangesFile(val version: Int = 1, val changes: List<SettingChangeRecord> = emptyList())

/** Lo stato per la pagina «Cosa ho cambiato»: i cambi dal piu' recente, e se la cassaforte si legge. */
data class SettingChangesSnapshot(
  val changes: List<SettingChangeRecord>,
  val readOnlyProblem: String?,
  val loaded: Boolean,
)

/** Dove sta `setting-changes.json`: la cassaforte vera o, nelle prove, la memoria. */
interface SettingChangesFiles {
  /** Il testo del file [name], o null se non c'e'. Lancia se c'e' ma non si legge (mai un «vuoto» al posto di un errore). */
  suspend fun read(name: String): String?

  /** Scrive [text] al posto del file [name], tutto o niente. */
  suspend fun write(name: String, text: String)
}

/** I file cifrati della sezione `aria-setting-changes` di [FluidVault] (`VaultAccess.Device()`). */
class VaultSettingChangesFiles(private val section: () -> VaultSection) : SettingChangesFiles {
  override suspend fun read(name: String): String? = section().readTextOrNull(name)

  override suspend fun write(name: String, text: String) {
    section().file(name).write(text.toByteArray(Charsets.UTF_8))
  }
}

/** I file in memoria, per le prove: si possono far fallire le letture e le scritture. */
class InMemorySettingChangesFiles : SettingChangesFiles {
  private val files = ConcurrentHashMap<String, String>()

  /** Non nullo: ogni lettura lancia questo errore (una cassaforte che non si decifra). */
  @Volatile var readFailure: Throwable? = null

  /** Non nullo: ogni scrittura lancia questo errore. */
  @Volatile var writeFailure: Throwable? = null

  /** Quante scritture sono riuscite. */
  @Volatile var writes: Int = 0
    private set

  fun peek(name: String): String? = files[name]

  fun put(name: String, text: String) {
    files[name] = text
  }

  override suspend fun read(name: String): String? {
    readFailure?.let { throw it }
    return files[name]
  }

  override suspend fun write(name: String, text: String) {
    writeFailure?.let { throw it }
    files[name] = text
    writes++
  }
}

/**
 * F12.pampai.20b · La cronologia cifrata dei cambi di impostazione fatti da Aria: `setting-changes.json` nella sezione
 * `aria-setting-changes` di [FluidVault], fuori dal backup. Room resta alla v15: le card in chat stanno nella colonna di
 * sempre (`messages.memoryNoticesJson`), qui c'e' la cronologia di «Cosa ho cambiato» e quello che serve all'«Annulla».
 *
 * - **Fail-safe**: se la cassaforte non si legge o il JSON e' rotto, non si cancella e non si sovrascrive mai niente:
 *   [SettingChangesSnapshot.readOnlyProblem] lo dice (la pagina mostra «Riprova») e ogni scrittura e' rifiutata.
 * - Al piu' [MAX_ENTRIES] voci: le piu' vecchie escono in coda.
 * - Tutte le scritture vanno in fila (un [Mutex]), su IO.
 */
@Singleton
class SettingChangesStore(
  private val files: SettingChangesFiles,
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

  @Inject
  constructor(@ApplicationContext context: Context) : this(
    VaultSettingChangesFiles { FluidVault.get(context).section(VAULT_SECTION, VaultAccess.Device()) },
  )

  private val mutex = Mutex()
  @Volatile private var data: SettingChangesFile? = null
  @Volatile private var problem: String? = null

  private val stateFlow = MutableStateFlow(SettingChangesSnapshot(emptyList(), null, loaded = false))

  /** Lo stato per la pagina e per la chat. Si riempie al primo [ensureLoaded]. */
  val state: StateFlow<SettingChangesSnapshot> = stateFlow.asStateFlow()

  /** Legge la cassaforte una volta, su IO. Se non si legge, lo dice e riprova alla chiamata dopo; non scrive mai niente. */
  suspend fun ensureLoaded() {
    if (data != null) return
    mutex.withLock { loadLocked() }
  }

  /** «Riprova» della pagina. */
  suspend fun retry() = ensureLoaded()

  /** I cambi, dal piu' recente; vuoto se la cassaforte non si legge. */
  suspend fun all(): List<SettingChangeRecord> {
    ensureLoaded()
    return data?.changes.orEmpty().asReversed().toList()
  }

  suspend fun get(id: String): SettingChangeRecord? {
    ensureLoaded()
    return data?.changes?.firstOrNull { it.id == id }
  }

  /** Il problema della cassaforte, se non si legge (dopo un tentativo di lettura). */
  suspend fun problem(): String? {
    ensureLoaded()
    return problem
  }

  /** Aggiunge un cambio in coda (le voci oltre [MAX_ENTRIES] escono dalla testa). Falso se non si scrive: niente cambia. */
  suspend fun add(record: SettingChangeRecord): Boolean = write { current ->
    current.copy(changes = (current.changes.filterNot { it.id == record.id } + record).takeLast(MAX_ENTRIES))
  }

  /** Cambia la voce [id] con [transform]; torna la voce nuova, o null se non c'e' o non si scrive. */
  suspend fun update(id: String, transform: (SettingChangeRecord) -> SettingChangeRecord): SettingChangeRecord? {
    var updated: SettingChangeRecord? = null
    val ok = write { current ->
      current.copy(changes = current.changes.map { if (it.id == id) transform(it).also { next -> updated = next } else it })
    }
    return updated.takeIf { ok }
  }

  private suspend fun write(change: (SettingChangesFile) -> SettingChangesFile): Boolean {
    ensureLoaded()
    return mutex.withLock {
      val current = data
      if (current == null || problem != null) return@withLock false
      val next = change(current)
      if (next == current) return@withLock true
      try {
        withContext(dispatcher) { files.write(FILE, json.encodeToString(next)) }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        return@withLock false
      }
      data = next
      publish()
      true
    }
  }

  private suspend fun loadLocked() {
    if (data != null) return
    try {
      val loaded = withContext(dispatcher) {
        files.read(FILE)?.let { json.decodeFromString<SettingChangesFile>(it) } ?: SettingChangesFile()
      }
      data = loaded
      problem = null
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      // Mai un dettaglio del contenuto: solo che non si legge. Niente si scrive finche' non torna leggibile.
      problem = UNREADABLE_MESSAGE
    }
    publish()
  }

  private fun publish() {
    stateFlow.value = SettingChangesSnapshot(
      changes = data?.changes.orEmpty().asReversed().toList(),
      readOnlyProblem = problem,
      loaded = true,
    )
  }

  companion object {
    const val VAULT_SECTION = "aria-setting-changes"
    const val FILE = "setting-changes.json"
    const val MAX_ENTRIES = 200
    const val UNREADABLE_MESSAGE =
      "Non riesco a leggere la cronologia dei cambi. Nessun dato è stato cancellato: riprova tra poco."

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
  }
}
