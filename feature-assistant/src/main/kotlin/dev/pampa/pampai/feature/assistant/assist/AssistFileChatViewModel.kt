package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileModels
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * F12.pampai.4b · La pagina della chat dei file: la riga di `assist_chats` e i turni dal database, in tempo reale; le
 * domande scritte qui passano da [AssistFileChatService] (la fila della chat, il controllo del modello, il termine della
 * copia). Il nome dell'app dalla tabella o dal sistema (su IO). Un errore mostra solo parole di PampAI, mai il messaggio.
 */
@HiltViewModel
class AssistFileChatViewModel internal constructor(
  private val chatId: String,
  context: Context,
  hostProvider: () -> AiAssistHost,
  chatFlow: Flow<AssistChatEntity?>,
  turnsFlow: Flow<List<AssistChatTurnEntity>>,
  private val ask: suspend (chatId: String, question: String, onQueued: () -> Unit, onText: (String) -> Unit) -> AssistFileChatService.Outcome,
  private val check: suspend (chatId: String) -> AiAssistError?,
  private val setToolsEnabled: suspend (chatId: String, enabled: Boolean) -> Boolean,
  private val deleteChat: suspend (chatId: String) -> Boolean,
  private val costOf: suspend (chatId: String) -> String?,
  @Suppress("UNUSED_PARAMETER") modelNameOf: suspend (chatId: String) -> String? = { null },
  @Suppress("UNUSED_PARAMETER") clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

  @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    hosting: PampaiAssistHosting,
    store: AssistChatStore,
    service: AssistFileChatService,
    repository: AssistChatRepository,
    models: PampaiAssistFileModels,
  ) : this(
    chatId = savedState.get<String>(CHAT_ID).orEmpty(),
    context = context,
    hostProvider = { hosting.host },
    chatFlow = store.observeChat(savedState.get<String>(CHAT_ID).orEmpty()),
    turnsFlow = store.observeTurns(savedState.get<String>(CHAT_ID).orEmpty()),
    ask = { id, q, queued, text -> service.ask(id, q, queued, text) },
    check = service::check,
    setToolsEnabled = store::setToolsEnabled,
    deleteChat = repository::deleteChat,
    costOf = { id -> models.choose(id)?.capabilities?.cost },
  )

  /** Quello che la pagina sa oltre al database: la domanda in corso, l'errore, il modello che non legge la chat. */
  private data class Local(
    val busy: Boolean = false,
    val queued: Boolean = false,
    val streaming: String? = null,
    val error: String? = null,
    val switch: AiAssistError? = null,
    val cost: String? = null,
    val deleted: Boolean = false,
  )

  private val metaCache = AppMetaCache(context, hostProvider().policy)
  private val keepDays = runCatching { hostProvider().fileKeepDays }.getOrDefault(AiAssistFileCapabilities.DefaultKeepDays)
  private val local = MutableStateFlow(Local())

  val state: StateFlow<AssistFileChatUi> = combine(
    chatFlow.survivingDatabaseErrors(null, "chat-file"),
    turnsFlow.survivingDatabaseErrors(emptyList(), "chat-file-turni"),
    local,
  ) { chat, turns, l ->
    if (chat == null || !chat.ready || l.deleted) {
      AssistFileChatUi(chatId = chatId, app = chat?.owner.orEmpty(), appLabel = "", fileName = "", missing = true)
    } else {
      val label = metaCache.resolve(chat.owner).label
      val switch = switchOf(l.switch)
      assistFileChatUi(chat, turns, label, keepDays, l.cost).copy(
        switchReason = switch?.first,
        pageLimit = switch?.second,
        busy = l.busy,
        queued = l.queued,
        streaming = l.streaming,
        error = l.error,
      )
    }
  }
    .flowOn(Dispatchers.IO)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistFileChatUi(chatId = chatId, app = "", appLabel = "", fileName = ""))

  init {
    refresh()
  }

  /** Il modello di adesso legge ancora la chat? Il costo a parole per «Cosa vede Aria». */
  private fun refresh() {
    viewModelScope.launch {
      val switch = runCatching { withContext(Dispatchers.IO) { check(chatId) } }.getOrNull()?.takeIf { switchOf(it) != null }
      val cost = runCatching { withContext(Dispatchers.IO) { costOf(chatId) } }.getOrNull()
      local.update { it.copy(switch = switch, cost = cost) }
    }
  }

  fun send(question: String) {
    val text = question.trim()
    if (text.isEmpty() || local.value.busy) return
    local.update { it.copy(busy = true, queued = false, streaming = null, error = null) }
    viewModelScope.launch {
      val outcome = try {
        withContext(Dispatchers.IO) {
          ask(chatId, text, { local.update { it.copy(queued = true) } }, { partial -> local.update { it.copy(queued = false, streaming = partial) } })
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        AssistFileChatService.Outcome.Failed(AiAssistError.Failed)
      }
      local.update { l ->
        when (outcome) {
          is AssistFileChatService.Outcome.Done -> l.copy(switch = null)
          is AssistFileChatService.Outcome.Blocked -> l.copy(switch = outcome.error)
          is AssistFileChatService.Outcome.Failed -> l.copy(error = failureText(outcome.code))
          AssistFileChatService.Outcome.NotFound -> l.copy(deleted = true)
          is AssistFileChatService.Outcome.PersistenceFailed -> l.copy(error = failureText(AiAssistError.Failed))
        }.copy(busy = false, queued = false, streaming = null)
      }
    }
  }

  fun setTools(enabled: Boolean) {
    viewModelScope.launch {
      runCatching { withContext(Dispatchers.IO) { setToolsEnabled(chatId, enabled) } }
        .onFailure { local.update { it.copy(error = "Non sono riuscito a cambiare gli strumenti di questa chat.") } }
    }
  }

  fun delete(onDone: () -> Unit) {
    viewModelScope.launch {
      val ok = runCatching { withContext(Dispatchers.IO) { deleteChat(chatId) } }.isSuccess
      if (ok) {
        local.update { it.copy(deleted = true) }
        onDone()
      } else {
        local.update { it.copy(error = "Non sono riuscito a eliminare questa chat.") }
      }
    }
  }

  /** «cambia» sulla pillola: in PampAI le pagine sono quelle che l'app ha mandato. */
  fun explainPages() {
    local.update { it.copy(error = "Le pagine le sceglie l'app: per altre pagine, chiedi di nuovo dal file nell'app.") }
  }

  fun clearError() {
    local.update { it.copy(error = null) }
  }

  companion object {
    /** L'argomento della rotta (`assist-chat/{chatId}`). */
    const val CHAT_ID = "chatId"

    internal fun failureText(code: String): String = when (code) {
      AiAssistError.LimitReached -> "Hai raggiunto il limite di spesa o di domande: riprova più tardi."
      AiAssistError.NotReady -> "Aria non è pronta: controlla le chiavi e il modello per i documenti."
      AiAssistError.Timeout -> "Aria ci ha messo troppo: riprova."
      AiAssistError.FileExpired -> "La copia del file non c'è più: la chat continua senza il file."
      else -> "Aria non è riuscita a rispondere: riprova."
    }
  }
}
