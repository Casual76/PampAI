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
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Un gruppo di voci «Dalle app» per una singola app (PA-15). */
data class FromAppsGroup(
  val app: String,
  val label: String,
  val icon: ImageBitmap? = null,
  val entries: List<AiAssistHistoryEntry>,
  /** F12.pampai.4b: le chat dei file (protocollo 4) dell'app, pronte. */
  val chats: List<FromAppsFileChat> = emptyList(),
)

/**
 * ViewModel di «Dalle app» (F12.pampai.4a2 § C, K6):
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
) : ViewModel() {

  @Inject constructor(
    @ApplicationContext context: Context,
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    revocations: AssistRevocationCoordinator,
  ) : this(context, { hosting.host }, historyStore, revocations)

  private val metaCache = AppMetaCache(context, hostProvider().policy)
  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  val groups: StateFlow<List<FromAppsGroup>> = historyStore.observeAll()
    .survivingDatabaseErrors(emptyList(), "dalle-app")
    .map { entries ->
      entries
        .groupBy { it.app }
        .map { (pkg, list) ->
          val sorted = list.sortedWith(compareByDescending<AiAssistHistoryEntry> { it.atMillis }.thenByDescending { it.requestId })
          val meta = metaCache.resolve(pkg, sorted.firstOrNull()?.appName)
          FromAppsGroup(
            app = pkg,
            label = meta.label,
            icon = meta.icon,
            entries = sorted,
          )
        }
        .sortedByDescending { it.entries.firstOrNull()?.atMillis ?: 0L }
    }
    .flowOn(Dispatchers.IO)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val diagnostics: StateFlow<List<String>> = historyStore.diagnostics

  fun clearActionError() {
    _actionError.value = null
  }

  fun deleteEntry(requestId: String) {
    runAction("Non sono riuscito a eliminare questa voce") {
      historyStore.delete(requestId)
    }
  }

  fun deleteApp(app: String) {
    runAction("Non sono riuscito a togliere le voci dell'app") {
      revocations.clearAppHistory(app)
    }
  }

  fun clearAll() {
    runAction("Non sono riuscito a svuotare «Dalle app»") {
      historyStore.clear()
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
