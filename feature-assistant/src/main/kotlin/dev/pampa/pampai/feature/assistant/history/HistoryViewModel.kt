package dev.pampa.pampai.feature.assistant.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.SearchHit
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.NewChat
import dev.pampa.pampai.feature.assistant.chat.FoundPassage
import dev.pampa.pampai.feature.assistant.chat.HIT_BUSY
import dev.pampa.pampai.feature.assistant.chat.HIT_GONE
import dev.pampa.pampai.feature.assistant.chat.HIT_OTHER_VERSION
import dev.pampa.pampai.feature.assistant.chat.SearchDestination
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Il risultato di una ricerca nel cassetto: per quale domanda (gia' ripulita) e cosa ha trovato. */
data class HistorySearch(
  val query: String = "",
  val hits: List<SearchHit> = emptyList(),
  /** La ricerca di [query] non e' riuscita: non si sa se c'e' qualcosa, quindi mai «Niente per…». */
  val failed: Boolean = false,
  /** Ci sono altri passaggi oltre a questi: «Mostra altri». */
  val more: Boolean = false,
)

internal data class ReplyTitle(val id: Long, val title: String)

/** Le righe senza id hanno solo l'azione di apertura. Non partecipano alle operazioni su Room. */
internal data class ChatRows(val saved: List<Conversation> = emptyList(), val pending: List<NewChat> = emptyList())

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun ConversationsRepository.chatRows(runtime: AssistantRuntime) =
  runtime.liveTrack.map { it.newChats }.distinctUntilChanged().flatMapLatest { pending ->
    // Rileggi dopo la prima scrittura prima di togliere la riga provvisoria. Se Room arriva
    // prima del cambio di chiave, il suo id in preparazione esclude già il doppione.
    observeConversations().survivingDatabaseErrors(emptyList(), "cronologia")
      .filter { runtime.liveTrack.value.newChats == pending }
      .map { saved ->
        // Con un id resta solo la chat che Room non elenca: quella di soli comandi, se ha una domanda non partita.
        ChatRows(saved, pending.filterNot { draft -> saved.any { it.id == draft.creatingId || it.id == draft.key } })
      }
  }

/**
 * Un risultato può precedere l'ultima emissione di Room, per esempio dopo una cancellazione. [unlisted]: le chat che la lista non
 * mostra ma la ricerca trova, quelle di soli comandi rapidi.
 */
internal fun HistorySearch.forExistingChats(items: List<Conversation>, unlisted: Collection<Long> = emptyList()): HistorySearch {
  if (hits.isEmpty()) return this
  val live = items.mapTo(unlisted.toHashSet()) { it.id }
  return copy(hits = hits.filter { it.conversationId in live })
}

/**
 * La lista delle conversazioni, dalla piu' recente, e la ricerca dentro di esse.
 *
 * F12.pampai.6a: la ricerca passa da `engine-search` ([ConversationsRepository.search]: l'indice derivato da Room, mai
 * piu' un `LIKE`), aspetta che si smetta di scrivere ([SearchDebounceMillis]) e parte da [DrawerSearchMinChars] lettere,
 * con gli errori di battitura.
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
  private val conversations: ConversationsRepository,
  private val runtime: AssistantRuntime,
  private val engine: AssistantEngine,
) : ViewModel() {

  internal val rows = conversations.chatRows(runtime)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatRows())

  /** Le chat di soli comandi rapidi: fuori dalla lista, ma la ricerca le trova. */
  internal val unlisted = conversations.observeUtilityChatIds().survivingDatabaseErrors(emptyList(), "comandi rapidi")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  /** Le domande in coda o non inviate, di qualunque chat: in Room non ci sono, e «Elimina tutto» le porta via. */
  internal val unsent = runtime.liveTrack.map { it.outsideRoom }.distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

  val unread get() = runtime.replies.unread
  val replyNotices get() = runtime.replies.notices
  internal suspend fun answeredChats(ids: List<Long>): List<ReplyTitle> = try {
    val chats = if (ids.any { it > 0 }) conversations.observeConversations().first()
      .associate { it.id to ReplyTitle(it.id, it.title) }.toMutableMap() else mutableMapOf()
    // Una chat di soli comandi non è nella lista, ma può avere una domanda non inviata.
    ids.filter { it > 0 && it !in chats }.forEach { id -> conversations.conversation(id)?.let { chats[id] = ReplyTitle(id, it.title) } }
    runtime.liveTrack.value.newChats.filter { it.failed }.forEach { chats.putIfAbsent(it.key, ReplyTitle(it.key, it.title)) }
    ids.filter { it in unread.value }.mapNotNull { chats[it] }
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    android.util.Log.w("HistoryViewModel", "Lettura dei titoli delle chat non riuscita")
    emptyList()
  }
  val activeConversationId = runtime.liveTrack.map { it.pageKey }.distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  private val queryFlow = MutableStateFlow("")
  val query: StateFlow<String> = queryFlow

  private val resultsFlow = MutableStateFlow(HistorySearch())

  /** Cresce a ogni «Riprova»: la stessa parola si cerca di nuovo. */
  private val searchRetries = MutableStateFlow(0)

  /** Quanti passaggi cercare per una parola, dopo «Mostra altri». Per un'altra parola si riparte da [SearchLimit]. */
  private val wanted = MutableStateFlow("" to SearchLimit)

  /** L'ultima ricerca fatta: [HistorySearch.query] dice a quale domanda rispondono i risultati. */
  val results: StateFlow<HistorySearch> = resultsFlow

  /** I passaggi trovati dall'ultima ricerca. */
  val hits: StateFlow<List<SearchHit>> = results.map { it.hits }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  init {
    viewModelScope.launch {
      val words = queryFlow.map { it.trim() }.debounce(SearchDebounceMillis).distinctUntilChanged()
      combine(words, searchRetries, wanted) { q, _, (word, limit) -> q to (if (word == q) limit else SearchLimit) }.collectLatest { (q, limit) ->
        resultsFlow.value = if (q.length < DrawerSearchMinChars) {
          HistorySearch(q)
        } else {
          try {
            // Uno in più di quelli che si mostrano: dice se ce ne sono altri.
            val found = conversations.search(q, limit = limit + 1)
            HistorySearch(q, found.take(limit), more = found.size > limit)
          } catch (e: CancellationException) {
            throw e
          } catch (ignored: Exception) {
            // Se non riesce «Mostra altri», quelli già trovati restano.
            resultsFlow.value.takeIf { it.query == q }?.copy(failed = true, more = false) ?: HistorySearch(q, failed = true)
          }
        }
      }
    }
  }

  fun setQuery(query: String) {
    if (query != queryFlow.value) cancelOpening()
    queryFlow.value = query
  }

  /** «Riprova» sotto una ricerca non riuscita. Intanto la pagina dice che sta cercando. */
  fun retrySearch() {
    cancelOpening()
    resultsFlow.value = HistorySearch()
    searchRetries.update { it + 1 }
  }

  /** «Mostra altri»: la stessa parola, con il doppio dei passaggi. Intanto restano quelli di prima. */
  fun showMore() {
    cancelOpening()
    val now = results.value
    if (now.more) wanted.value = now.query to now.hits.size * 2
  }

  fun pin(id: Long, pinned: Boolean) = viewModelScope.launch { conversations.setPinned(id, pinned) }

  fun rename(id: Long, title: String) = viewModelScope.launch { conversations.rename(id, title, auto = false) }

  /**
   * Un passaggio trovato cercando: [open] apre la conversazione su quel messaggio (passando dalla chat, che tiene plugin e
   * temporanea). Se sta in un'altra versione, il ramo che lo contiene diventa quello mostrato. Se non c'e' piu' si apre lo
   * stesso la conversazione, dicendolo.
   *
   * Vale l'ultima scelta: un altro risultato, una chat o «Nuova chat» toccati intanto annullano questa apertura, come ogni altro
   * tocco nella pagina ([cancelOpening]).
   */
  internal fun openHit(hit: SearchHit, open: (SearchDestination) -> Unit): Job {
    val before = opening
    val openings = runtime.openings
    return viewModelScope.launch {
      before?.cancelAndJoin()
      val wanted = { runtime.openings == openings }
      val destination = destinationOf(hit, wanted) ?: return@launch
      // Cancellata nel frattempo: non si apre una pagina vuota. Si chiede al database: una chat di soli comandi rapidi non e' in lista.
      if (tried { conversations.conversation(hit.conversationId) } != null && wanted()) open(destination)
    }.also { opening = it }
  }

  private var opening: Job? = null

  /** La persona ha scelto altro, o è uscita: il risultato che si stava aprendo si lascia perdere. */
  internal fun cancelOpening() {
    opening?.cancel()
  }

  /** Null se intanto la persona ha scelto altro: il ramo di una chat non si cambia per niente. */
  private suspend fun destinationOf(hit: SearchHit, wanted: () -> Boolean): SearchDestination? {
    val id = hit.conversationId
    // Trovata solo per il titolo: il messaggio e' uno qualunque, e non c'e' un punto da mostrare.
    val word = hit.snippetHighlights.firstOrNull() ?: return SearchDestination(id)
    val shown = tried { conversations.observeMessages(id).first().any { it.id == hit.messageId } } == true
    // Come le frecce delle versioni: mentre Aria lavora in quella chat il ramo non si cambia.
    if (!shown && runtime.workingOn(id)) return SearchDestination(id, notice = HIT_BUSY)
    val found = FoundPassage(hit.messageId, hit.snippet, word)
    if (shown) return SearchDestination(id, found)
    if (!wanted()) return null
    if (tried { conversations.activateMessage(hit.messageId) } == null) return SearchDestination(id, notice = HIT_GONE)
    // C8: come con le frecce, il dopo-turno di una risposta rimasta fuori dal ramo mostrato non scrive piu' niente.
    tried { engine.invalidateAfterTurn(id) }
    return SearchDestination(id, found, notice = HIT_OTHER_VERSION)
  }

  private suspend fun <T> tried(read: suspend () -> T): T? = try {
    read()
  } catch (e: CancellationException) {
    throw e
  } catch (ignored: Exception) {
    null
  }

  fun delete(id: Long) = viewModelScope.launch {
    cancelOpening()
    // Si ferma solo il lavoro su questa conversazione: una risposta dell'overlay su un'altra resta.
    runtime.cancelBeforeDelete(id)
    if (runtime.sessionConversationId.value == id) runtime.selectSessionConversation(null)
    if (runtime.activeConversationId.value == id) runtime.selectConversation(null)
    engine.forget(id)
    conversations.delete(id)
  }

  fun deleteUnsent(row: NewChat) {
    cancelOpening()
    runtime.deleteUnsent(row)
  }

  fun deleteAll() = viewModelScope.launch {
    cancelOpening()
    runtime.cancelAllBeforeDelete()
    runtime.selectSessionConversation(null)
    runtime.selectConversation(null)
    rows.value.saved.forEach { engine.forget(it.id) }
    // La lista non contiene nemmeno le chat «solo comandi rapidi» (UtilityChats), anche quella forse aperta nell'overlay:
    // `deleteAll` cancella anche loro, e l'engine le dimentica.
    runCatching { conversations.utilityChatIds() }.getOrDefault(emptyList()).forEach { engine.forget(it) }
    // La lista non contiene le temporanee, ma `deleteAll` le cancella comunque: cosi' l'engine non
    // resta con la loro storia in memoria su un id che SQLite puo' riassegnare.
    engine.dropTemporary()
    conversations.deleteAll()
    queryFlow.value = ""
    resultsFlow.value = HistorySearch()
  }
}

/** Quanto aspettare dopo l'ultima lettera prima di cercare. */
internal const val SearchDebounceMillis = 200L

/** Quanti passaggi si mostrano prima di «Mostra altri». */
internal const val SearchLimit = 40
