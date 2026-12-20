package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.AssistTimeout
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.search.PampaiSearchCorpus
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import dev.pampa.pampai.feature.assistant.search.FluidPampaiSearchBackends
import dev.antigravity.fluidengine.search.FluidSearchIndex
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Un gruppo di voci «Dalle app» per una singola app (PA-15). */
data class FromAppsGroup(
  val app: String,
  val label: String,
  val icon: ImageBitmap? = null,
  val entries: List<AiAssistHistoryEntry>,
  /** F12.pampai.4b: le chat dei file (protocollo 4) dell'app, pronte. */
  val chats: List<FromAppsFileChat> = emptyList(),
  val timeouts: Map<String, AssistTimeout> = emptyMap(),
)

/**
 * ViewModel di «Dalle app» (F12.pampai.4a2 § C, K6; F12.pampai.4b: anche le chat dei file di `assist_chats`):
 * legge in tempo reale `AssistHistoryStore.observeAll()` e `AssistHistoryStore.diagnostics`, raggruppa le voci
 * per app con nome e icona caricati su `Dispatchers.IO` (cache in memoria), senza mai cancellare nulla da solo
 * e gestendo sempre eventuali errori DB/vault esponendo [actionError] senza mai crashare.
 */
@HiltViewModel
class FromAppsViewModel internal constructor(
  context: Context,
  hostProvider: () -> AiAssistHost,
  private val historyStore: AssistHistoryStore,
  private val revocations: AssistRevocationCoordinator,
  /** F12.pampai.4b: le chat dei file (`assist_chats`); vuoto nelle prove di .4a2. */
  chats: Flow<List<AssistChatEntity>> = flowOf(emptyList()),
  private val deleteChat: suspend (String) -> Boolean = { false },
  private val deleteAllChats: suspend () -> Unit = {},
  private val clock: () -> Long = System::currentTimeMillis,
  /** F12.pampai.19: alza la guardia globale fin dall'inizio di «Svuota tutto» (prima di `historyStore.clear()`). */
  private val beginAllClear: () -> Unit = {},
  private val endAllClear: () -> Unit = {},
  /**
   * F12.pampai.6a · L'indice di ricerca di «Dalle app» (`engine-search`, solo i tipi `assist_history`, `assist_chat`,
   * `assist_import`), gia' allineato a Room; null: nessuna ricerca (le prove di .4a/.4b/.4c/.19).
   */
  private val openSearchIndex: suspend () -> FluidSearchIndex? = { null },
) : ViewModel() {

  @Inject constructor(
    @ApplicationContext context: Context,
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    revocations: AssistRevocationCoordinator,
    chats: AssistChatRepository,
    search: dagger.Lazy<PampaiSearchEngine>,
    searchBackends: FluidPampaiSearchBackends,
  ) : this(
    context = context,
    hostProvider = { hosting.host },
    historyStore = historyStore,
    revocations = revocations,
    chats = chats.observeChats(),
    deleteChat = chats::deleteChat,
    deleteAllChats = { chats.deleteAllChats() },
    beginAllClear = chats::beginAllClear,
    endAllClear = chats::endAllClear,
    // Prima le scritture in fila e l'allineamento a Room (la fila parte dopo `DataStartup.usable`), poi l'indice.
    openSearchIndex = {
      search.get().flush()
      searchBackends.open(PampaiSearchCorpus.FromApps).index
    },
  )

  private val metaCache = AppMetaCache(context, hostProvider().policy)
  private val refreshTick = MutableStateFlow(0)
  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  val groups: StateFlow<List<FromAppsGroup>> = combine(
    historyStore.observeItems().survivingDatabaseErrors(emptyList(), "dalle-app"),
    // F12.pampai.4b (L11): le chat dei file pronte con l'orologio corrente (scadenza immediata anche prima del worker).
    chats.survivingDatabaseErrors(emptyList(), "dalle-app-chat"),
    refreshTick,
  ) { entries, rawChats, _ ->
    val fileChats = fileChatSummaries(rawChats, now = clock())
    val byApp = entries.groupBy { it.entry.app }
    val chatsByApp = fileChats.groupBy { it.app }
    (byApp.keys + chatsByApp.keys)
      .map { pkg ->
        val items = byApp[pkg].orEmpty()
        val sorted = items.map { it.entry }.sortedWith(compareByDescending<AiAssistHistoryEntry> { it.atMillis }.thenByDescending { it.requestId })
        val meta = metaCache.resolve(pkg, sorted.firstOrNull()?.appName)
        FromAppsGroup(
          app = pkg,
          label = meta.label,
          icon = meta.icon,
          entries = sorted,
          chats = chatsByApp[pkg].orEmpty(),
          timeouts = items.mapNotNull { item -> item.timeout?.let { item.entry.requestId to it } }.toMap(),
        )
      }
      .sortedByDescending { group ->
        maxOf(group.entries.firstOrNull()?.atMillis ?: 0L, group.chats.firstOrNull()?.lastAtMillis ?: 0L)
      }
  }
    .flowOn(Dispatchers.IO)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

  val diagnostics: StateFlow<List<String>> = historyStore.diagnostics

  private val _searchIndex = MutableStateFlow<FluidSearchIndex?>(null)

  /** F12.pampai.6a · L'indice di «Dalle app» per `rememberFluidSearchState` (null finche' si apre, o senza ricerca). */
  val searchIndex: StateFlow<FluidSearchIndex?> = _searchIndex.asStateFlow()

  init {
    viewModelScope.launch(Dispatchers.IO) {
      _searchIndex.value = try {
        openSearchIndex()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // Senza indice la pagina resta quella di sempre: niente campo che cerca nel vuoto.
        null
      }
    }
  }

  /** L11: rilegge la scadenza delle copie con l'orologio di adesso (es. al ritorno sulla pagina). */
  fun refresh() {
    refreshTick.update { it + 1 }
  }

  fun clearActionError() {
    _actionError.value = null
  }

  fun deleteEntry(requestId: String) {
    runAction("Non sono riuscito a eliminare questa voce") {
      historyStore.delete(requestId)
    }
  }

  /** F12.pampai.4b: toglie una chat dei file, i suoi turni e subito la copia del file (L7: durevole, su IO). */
  fun deleteFileChat(chatId: String) {
    runAction("Non sono riuscito a eliminare questa chat") {
      deleteChat(chatId)
    }
  }

  fun deleteApp(app: String) {
    runAction("Non sono riuscito a togliere le voci dell'app") {
      revocations.clearAppHistory(app)
    }
  }

  fun clearAll() {
    runAction("Non sono riuscito a svuotare «Dalle app»") {
      // L7 (K6): durevole, su IO: finisce anche se la pagina si chiude a meta'.
      // F12.pampai.19: la guardia globale parte PRIMA di `historyStore.clear()` e resta attiva fino alla fine di
      // `deleteAllChats()`, cosi' nessun filo importato viene confermato in mezzo e poi cancellato subito dopo.
      dev.pampa.pampai.core.assistant.assist.files.AssistDurable.run {
        beginAllClear()
        try {
          historyStore.clear()
          // F12.pampai.4b: anche le chat dei file, coi turni e subito le copie.
          deleteAllChats()
        } finally {
          endAllClear()
        }
      }
    }
  }

  private fun runAction(fallbackMessage: String, block: suspend () -> Unit) {
    viewModelScope.launch {
      _actionError.value = null
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        _actionError.value = "$fallbackMessage (${e::class.java.simpleName})."
      }
    }
  }
}
