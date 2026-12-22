package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.assist.files.AssistPendingQuestions
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileModels
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * F12.pampai.4b · La pagina della chat dei file: la riga di `assist_chats` e i turni dal database, in tempo reale; le
 * domande scritte qui passano da [AssistFileChatService] (la fila della chat, il controllo del modello, il termine della
 * copia). Il nome dell'app dalla tabella o dal sistema (su IO). Un errore mostra solo parole di PampAI, mai il messaggio.
 *
 * Una domanda tolta dal campo e' inviata, salvata o torna nel campo ([AssistFileChatUi.returned]): mai persa, mai doppia.
 * Finche' non si sa com'e' finita la tiene [AssistPendingQuestions], che vale anche se la pagina o l'app si chiudono.
 *
 * Correzioni giro 1: la copia scaduta per l'ora si vede subito (L11); il nome del modello di adesso per
 * `FluidAssistFileModelSwitch`; [refresh] anche al ritorno sulla pagina; i giorni della copia dell'ospite; «cambia» sulla
 * pillola e' un avviso ([AssistFileChatUi.notice]), non un errore. L7: [delete] non chiama indietro (la pagina esce una
 * volta sola, quando la chat manca) e l'eliminazione e' durevole (`AssistChatRepository`).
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
  private val modelNameOf: suspend (chatId: String) -> String? = { null },
  private val clock: () -> Long = System::currentTimeMillis,
  private val inspectModel: (suspend (chatId: String) -> ModelSnapshot)? = null,
  private val isTextChat: (suspend (chatId: String) -> Boolean)? = null,
  private val questions: AssistPendingQuestions = AssistPendingQuestions(null),
) : ViewModel() {

  internal data class ModelSnapshot(val switch: AiAssistError?, val cost: String?, val modelName: String?)

  @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    hosting: PampaiAssistHosting,
    store: AssistChatStore,
    service: AssistFileChatService,
    repository: AssistChatRepository,
    models: PampaiAssistFileModels,
    questions: AssistPendingQuestions,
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
    modelNameOf = { id -> models.choose(id)?.let { it.info?.displayName?.takeIf { name -> name.isNotBlank() } ?: it.model } },
    inspectModel = { id ->
      val chat = store.chat(id)
      if (chat == null || chat.text) {
        ModelSnapshot(null, null, null)
      } else {
        val choice = models.choose(id)
        val switch = service.check(id, choice)
        val cost = choice?.capabilities?.cost
        val name = choice?.let { it.info?.displayName?.takeIf { n -> n.isNotBlank() } ?: it.model }
        ModelSnapshot(switch, cost, name)
      }
    },
    isTextChat = { id -> store.chat(id)?.text == true },
    questions = questions,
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
    val notice: String? = null,
    val modelName: String? = null,
    val asking: Asking? = null,
    val back: List<AssistPendingQuestions.Question> = emptyList(),
    val backCount: Int = 0,
    val tick: Int = 0,
  )

  /** Una domanda in corso. [after]: l'ultimo turno che c'era quando e' partita (il suo, salvato, viene dopo); null: non e' partita. */
  private class Asking(val text: String, @Volatile var after: Int? = null) {
    fun savedIn(seq: Int, fromApp: Boolean) = !fromApp && after.let { it != null && seq > it }
  }

  private val chatFlowRef = chatFlow
  private val turnsFlowRef = turnsFlow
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
      val switch = if (chat.text) null else switchOf(l.switch)
      val ui = assistFileChatUi(chat, turns, label, keepDays, if (chat.text) null else l.cost, now = clock())
      // Il turno appena salvato prende il posto della domanda in corso, nello stesso fotogramma.
      val asking = l.asking?.takeUnless { now -> ui.turns.any { now.savedIn(it.seq, it.fromApp) } }
      ui.copy(
        switchReason = switch?.first,
        pageLimit = switch?.second,
        // «Invia» torna solo quando la richiesta e' chiusa davvero: prima, la domanda dopo non potrebbe partire.
        busy = l.busy,
        closing = l.asking != null && asking == null,
        queued = l.queued,
        asking = asking?.text,
        streaming = l.streaming.takeIf { asking != null },
        error = l.error,
        notice = l.notice,
        modelName = if (chat.text) null else l.modelName,
        returned = l.back.joinToString("\n\n") { it.text }.ifEmpty { null },
        returnedCount = l.backCount,
      )
    }
  }
    .flowOn(Dispatchers.IO)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistFileChatUi(chatId = chatId, app = "", appLabel = "", fileName = "", loaded = false))

  /** Ferma la domanda in corso; null se non ce n'e' una. */
  private var stopAsking: (() -> Unit)? = null

  /** Le domande di questa pagina: quelle di prima le riprende [recover]. */
  private val asked = mutableSetOf<String>()

  init {
    recover()
    refresh()
  }

  /**
   * Le domande rimaste a meta' quando la pagina o l'app si sono chiuse. La richiesta di prima puo' essere ancora in chiusura:
   * si aspetta, poi si guarda se il suo turno c'e'. Se Aria ha risposto, o la domanda e' stata fermata e sta nella chat, e'
   * finita li'; se no torna nel campo.
   */
  private fun recover() {
    val before = questions.answering(chatId)
    viewModelScope.launch {
      before?.join()
      val left = withContext(Dispatchers.IO) { questions.of(chatId) }.filter { it.id !in asked }
      if (left.isEmpty()) return@launch
      val turns = turnsNow() ?: return@launch
      left.forEach { question ->
        val turn = turns.firstOrNull { it.origin == AiAssistChatTurn.OriginPampai && it.seq > (question.after ?: Int.MAX_VALUE) }
        if (turn?.outcome == DONE || turn?.outcome == CANCELLED) questions.remove(chatId, question.id) else giveBack(question)
      }
    }
  }

  private fun giveBack(question: AssistPendingQuestions.Question) = local.update { it.giveBack(question) }

  private fun Local.giveBack(question: AssistPendingQuestions.Question) = copy(back = back + question, backCount = backCount + 1)

  /**
   * Il modello di adesso legge ancora la chat? Il costo a parole per «Cosa vede Aria» e il nome del modello. Anche al
   * ritorno sulla pagina (L11: chiavi o modello cambiati nelle impostazioni).
   */
  fun refresh() {
    viewModelScope.launch {
      // F12.pampai.4c: una chat di testo non ha allegati ne' modello file — non interroga PampaiAssistFileModels.
      val textOnly = if (isTextChat != null) {
        runCatching { withContext(Dispatchers.IO) { isTextChat.invoke(chatId) } }.getOrDefault(false)
      } else {
        runCatching { withTimeoutOrNull(200L) { chatFlowRef.first() }?.text == true }.getOrDefault(false)
      }
      val snapshot = if (textOnly) {
        ModelSnapshot(null, null, null)
      } else if (inspectModel != null) {
        runCatching { withContext(Dispatchers.IO) { inspectModel.invoke(chatId) } }.getOrNull()
      } else {
        val switch = runCatching { withContext(Dispatchers.IO) { check(chatId) } }.getOrNull()
        val cost = runCatching { withContext(Dispatchers.IO) { costOf(chatId) } }.getOrNull()
        val model = runCatching { withContext(Dispatchers.IO) { modelNameOf(chatId) } }.getOrNull()
        ModelSnapshot(switch, cost, model)
      }
      // L11/R8: `tick` forza una nuova emissione di `combine` cosi' `clock()` rileva la scadenza anche a DB/modello fermi.
      local.update {
        it.copy(
          switch = snapshot?.switch?.takeIf { e -> switchOf(e) != null },
          cost = snapshot?.cost,
          modelName = snapshot?.modelName,
          tick = it.tick + 1,
        )
      }
    }
  }

  fun send(question: String) {
    val text = question.trim()
    if (text.isEmpty()) return
    val mine = questions.add(chatId, text)
    asked += mine.id
    // Una domanda alla volta. La precedente si sta ancora chiudendo: questa non si perde, torna nel campo.
    if (local.value.busy) return giveBack(mine)
    val asking = Asking(text)
    // Una richiesta di prima (la pagina chiusa e riaperta subito) puo' salvare ancora il suo turno: si aspetta, per non
    // scambiarlo con quello di questa.
    val before = questions.answering(chatId)
    local.update { it.copy(busy = true, queued = before != null, asking = asking, streaming = null, error = null, notice = null) }
    questions.answering(chatId, viewModelScope.launch {
      // Null: l'ha fermata la persona. La richiesta si chiude davvero, e quello che era arrivato e' gia' salvato nel suo turno.
      val outcome = supervisorScope {
        val work = async(Dispatchers.IO) {
          before?.join()
          local.update { it.copy(queued = false) }
          val after = turnsNow()?.maxOfOrNull { it.seq } ?: state.value.turns.maxOfOrNull { it.seq } ?: 0
          asking.after = after
          questions.started(chatId, mine.id, after)
          ask(chatId, text, { local.update { it.copy(queued = true) } }, { partial -> local.update { it.copy(queued = false, streaming = partial) } })
        }
        stopAsking = { work.cancel() }
        try {
          work.await()
        } catch (e: CancellationException) {
          currentCoroutineContext().ensureActive()
          null
        } catch (e: Throwable) {
          AssistFileChatService.Outcome.Failed(AiAssistError.Failed)
        }
      }
      stopAsking = null
      val inChat = turnsNow().orEmpty().any { asking.savedIn(it.seq, fromApp = it.origin != AiAssistChatTurn.OriginPampai) }
      // La pagina passa dalla domanda in corso al suo turno in un colpo solo: prima si aspetta che lo veda.
      if (inChat) withTimeoutOrNull(TURN_SEEN_MILLIS) { state.first { ui -> ui.turns.any { asking.savedIn(it.seq, it.fromApp) } } }
      val ended = when (outcome) {
        is AssistFileChatService.Outcome.Done, AssistFileChatService.Outcome.NotFound -> true
        null -> inChat
        else -> false
      }
      if (ended) questions.remove(chatId, mine.id)
      local.update { l ->
        when (outcome) {
          is AssistFileChatService.Outcome.Done -> l.copy(switch = null)
          is AssistFileChatService.Outcome.Blocked -> l.copy(switch = outcome.error)
          is AssistFileChatService.Outcome.Failed -> l.copy(error = failureText(outcome.code, isText = state.value.isText))
          AssistFileChatService.Outcome.NotFound -> l.copy(deleted = true)
          is AssistFileChatService.Outcome.PersistenceFailed -> l.copy(error = PERSISTENCE_FAILED)
          null -> l
        }.copy(busy = false, queued = false, asking = null, streaming = null).let { if (ended) it else it.giveBack(mine) }
      }
    })
  }

  /** «Ferma»: chiude la richiesta. Il testo gia' arrivato resta nella chat; una domanda non ancora partita torna nel campo. */
  fun stop() {
    stopAsking?.invoke()
  }

  /** Il campo riprende le domande di [AssistFileChatUi.returned]. Una sola volta, anche con due pagine aperte sulla stessa chat. */
  fun takeReturned(): String? =
    local.getAndUpdate { it.copy(back = emptyList()) }.back.filter { questions.remove(chatId, it.id) }
      .joinToString("\n\n") { it.text }.ifEmpty { null }

  /** I turni di adesso, o null se il database non risponde. */
  private suspend fun turnsNow(): List<AssistChatTurnEntity>? = try {
    withContext(Dispatchers.IO) { turnsFlowRef.first() }
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    null
  }

  fun setTools(enabled: Boolean) {
    viewModelScope.launch {
      runCatching { withContext(Dispatchers.IO) { setToolsEnabled(chatId, enabled) } }
        .onFailure { local.update { it.copy(error = "Non sono riuscita a cambiare gli strumenti di questa chat.") } }
    }
  }

  /**
   * Toglie la chat (durevole: finisce anche se la pagina si chiude). La pagina esce da se' quando la chat manca
   * ([AssistFileChatUi.missing]): un solo passo indietro (L7). Aria smette subito: l'eliminazione aspetta la sua richiesta.
   */
  fun delete() {
    stop()
    viewModelScope.launch {
      val ok = runCatching { withContext(Dispatchers.IO) { deleteChat(chatId) } }.isSuccess
      if (ok) {
        local.update { it.copy(deleted = true) }
      } else {
        local.update { it.copy(error = "Non sono riuscita a eliminare questa chat.") }
      }
    }
  }

  /** «cambia» sulla pillola: in PampAI le pagine sono quelle che l'app ha mandato (un avviso, non un errore: L11). */
  fun explainPages() {
    local.update { it.copy(notice = "Le pagine le sceglie l'app: per altre pagine, chiedi di nuovo dal file nell'app.") }
  }

  fun clearError() {
    local.update { it.copy(error = null) }
  }

  fun clearNotice() {
    local.update { it.copy(notice = null) }
  }

  companion object {
    /** L'argomento della rotta (`assist-chat/{chatId}`). */
    const val CHAT_ID = "chatId"

    private const val DONE = "done"
    private const val CANCELLED = AiAssistError.Cancelled

    /** Quanto si aspetta, al piu', che la pagina veda il turno appena salvato. */
    private const val TURN_SEEN_MILLIS = 1_000L

    internal fun failureText(code: String, isText: Boolean = false): String = when (code) {
      AiAssistError.LimitReached -> "Hai raggiunto il limite di spesa o di domande: riprova più tardi."
      AiAssistError.NotReady -> if (isText) {
        "Aria non è pronta: controlla le chiavi nelle impostazioni."
      } else {
        "Aria non è pronta: controlla le chiavi e il modello per i documenti."
      }
      AiAssistError.Timeout -> "Aria ci ha messo troppo: riprova."
      AiAssistError.FileExpired -> "La copia del file non c'è più: la chat continua senza il file."
      else -> "Aria non è riuscita a rispondere: riprova."
    }

    /** L6: la risposta e' arrivata ma non si e' salvata (la domanda non riparte da sola). */
    internal const val PERSISTENCE_FAILED =
      "Aria ha risposto, ma non sono riuscita a salvare la domanda in questa chat. La domanda è ancora qui: riprova."
  }
}
