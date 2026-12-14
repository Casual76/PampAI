package dev.pampa.pampai.core.assistant.search

import android.util.Log
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_IMPORT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MessageEntity
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PRIVATE_OUTCOMES
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.SearchHit
import androidx.room.withTransaction
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * F12.pampai.6a · La ricerca di PampAI ([PampaiSearchEngine]) sopra due indici ([PampaiSearchCorpus]) derivati da Room.
 *
 * - **Una fila sola.** Ogni operazione (scrittura, sincronizzazione, ricerca) passa da una fila servita da un solo
 *   lavoratore: le scritture si accodano e tornano subito (anche da dentro una transazione di Room, che cosi' non aspetta
 *   mai l'indice), le ricerche aspettano il loro turno e quindi vedono ogni scrittura accodata prima.
 * - **Pigra.** Nessun indice si apre e nessuna riga di Room si legge prima del primo uso ([syncAll], una ricerca, [flush])
 *   e prima di [awaitReady] (`DataStartup.usable`, PA-22). Le scritture arrivate prima si buttano e segnano l'indice da
 *   rifare: la sincronizzazione lo rifa' da Room.
 * - **La sincronizzazione** ([syncAll]) rifa' un indice da capo quando e' nuovo, quando lo schema e' cambiato, quando non
 *   ha il segno di una sincronizzazione completa o quando il numero dei suoi documenti non e' quello che Room dice.
 * - **La privacy.** Le conversazioni temporanee non entrano mai; i messaggi dei turni privati (`private`, `research`,
 *   `privacy_invalidated`, la domanda e la risposta) portano `private = true` e una ricerca con `includePrivate = false`
 *   li filtra nell'indice **e** li ricontrolla su Room, come ogni risultato (la conversazione c'e' ancora, non e'
 *   temporanea, il messaggio e' concluso).
 * - **«Dalle app».** Le voci di `assist_history`, le chat di `assist_chats` (coi turni letti tagliati in SQL) e i fili
 *   importati (solo l'inizio della fotografia, `substr` in SQLite: mai `turnsJson` intero, la guardia `CursorWindow` di
 *   F12.pampai.19).
 *
 * Mai testi, titoli o id nei log (SEC-35): solo il tipo dell'errore.
 */
class PampaiSearchIndex(
  private val database: () -> PampaiDatabase,
  private val backends: PampaiSearchBackends,
  private val awaitReady: suspend () -> Unit = {},
  private val appLabel: (String) -> String? = { null },
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PampaiSearchEngine {

  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private val ops = Channel<Op>(Channel.UNLIMITED)
  private val started = AtomicBoolean(false)
  private val dirty: MutableSet<PampaiSearchCorpus> = ConcurrentHashMap.newKeySet()
  private val startLock = Mutex()

  /** Le scritture segnate dentro una transazione di Room, in attesa del commit per essere rilette (vedi [enqueue]). */
  private val afterCommit: MutableSet<Job> = ConcurrentHashMap.newKeySet()

  // Solo il lavoratore li tocca: niente lucchetti.
  private val opened = HashMap<PampaiSearchCorpus, PampaiSearchBackend>()
  private val freshChecked = HashSet<PampaiSearchCorpus>()

  private sealed interface Op {
    data class IndexConversation(val id: Long) : Op
    data class IndexMessage(val id: Long) : Op
    data class RemoveMessages(val conversationId: Long, val ids: List<Long>) : Op
    data class RemoveConversation(val id: Long) : Op
    data object ClearConversations : Op
    data class IndexAssistHistory(val requestId: String) : Op
    data class RemoveAssistHistory(val requestId: String) : Op
    data class RemoveAssistApp(val app: String) : Op
    data object ClearAssist : Op
    data class IndexAssistChat(val chatId: String) : Op
    data class RemoveAssistChat(val chatId: String) : Op
    data class Sync(val force: Boolean) : Op
    class Run(val block: suspend () -> Unit) : Op
  }

  // ── il contratto ───────────────────────────────────────────────────────────────────────────────────────────

  override suspend fun searchConversations(query: String, limit: Int, includePrivate: Boolean): List<SearchHit> {
    val text = query.trim()
    if (text.isEmpty() || limit <= 0) return emptyList()
    return inQueue { conversationsQuery(text, limit, includePrivate) }
  }

  override suspend fun searchFromApps(query: String, limit: Int): List<FromAppsSearchHit> {
    val text = query.trim()
    if (text.isEmpty() || limit <= 0) return emptyList()
    return inQueue { fromAppsQuery(text, limit) }
  }

  override suspend fun indexConversation(conversationId: Long) = enqueue(Op.IndexConversation(conversationId))

  override suspend fun indexMessage(messageId: Long) = enqueue(Op.IndexMessage(messageId))

  override suspend fun removeMessages(conversationId: Long, messageIds: Collection<Long>) =
    enqueue(Op.RemoveMessages(conversationId, messageIds.toList()))

  override suspend fun removeConversation(conversationId: Long) = enqueue(Op.RemoveConversation(conversationId))

  override suspend fun clearConversations() = enqueue(Op.ClearConversations)

  override suspend fun indexAssistHistory(requestId: String) = enqueue(Op.IndexAssistHistory(requestId))

  override suspend fun removeAssistHistory(requestId: String) = enqueue(Op.RemoveAssistHistory(requestId))

  override suspend fun removeAssistApp(app: String) = enqueue(Op.RemoveAssistApp(app))

  override suspend fun clearAssist() = enqueue(Op.ClearAssist)

  override suspend fun indexAssistChat(chatId: String) = enqueue(Op.IndexAssistChat(chatId))

  override suspend fun removeAssistChat(chatId: String) = enqueue(Op.RemoveAssistChat(chatId))

  override suspend fun indexAssistImport(chatId: String) = enqueue(Op.IndexAssistChat(chatId))

  override suspend fun removeAssistImport(chatId: String) = enqueue(Op.RemoveAssistChat(chatId))

  override suspend fun syncAll() {
    // La prima volta la sincronizzazione e' gia' in testa alla fila; dopo si rifa' il confronto coi conti di Room.
    if (!ensureStarted()) enqueue(Op.Sync(force = false))
    flush()
  }

  override suspend fun flush() {
    inQueue { }
  }

  /**
   * L'indice [corpus] gia' allineato a Room (per la pagina «Dalle app», che lo cerca con `rememberFluidSearchState`):
   * aspetta l'avvio e le scritture in fila, poi lo restituisce.
   */
  suspend fun backend(corpus: PampaiSearchCorpus): PampaiSearchBackend = inQueue { backendOf(corpus) }

  // ── la fila ────────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * Accoda [op] senza aspettare. Prima dell'avvio non la tiene: segna solo che l'indice va rifatto.
   *
   * **Dopo il commit.** Chi scrive spesso lo fa dentro una transazione di Room (la risposta conclusa e il suo passaggio,
   * `TurnPrivacy.commit`): il lavoratore, rileggendo Room subito, vedrebbe la riga di prima del commit (WAL). Le
   * operazioni che rileggono Room passano quindi prima da una transazione vuota, che aspetta il suo turno di scrittura,
   * cioe' la fine di quella in corso; le cancellazioni (che non rileggono niente) vanno subito in fila. Rileggere Room e'
   * idempotente: l'ordine fra un indice e una cancellazione arrivata dopo non conta, vince sempre Room. Le ricerche
   * aspettano anche queste operazioni ([inQueue]).
   */
  private fun enqueue(op: Op) {
    if (!started.get()) {
      markDirty(op)
      // Ricontrolla: se l'avvio e' arrivato nel frattempo la sincronizzazione potrebbe aver gia' letto il segno.
      if (!started.get()) return
    }
    if (!op.readsRoom) {
      ops.trySend(op)
      return
    }
    val job = scope.launch(start = CoroutineStart.LAZY) {
      try {
        database().withTransaction { }
      } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
      } catch (ignored: Exception) {
        // Il database chiuso o rifiutato: l'operazione si rilegge lo stesso, e al peggio la prossima sincronizzazione.
      }
      ops.trySend(op)
    }
    afterCommit += job
    job.invokeOnCompletion { afterCommit -= job }
    job.start()
  }

  private fun markDirty(op: Op) {
    val corpus = op.corpus
    if (corpus != null) dirty += corpus else dirty += PampaiSearchCorpus.entries
  }

  private val Op.corpus: PampaiSearchCorpus?
    get() = when (this) {
      is Op.IndexConversation, is Op.IndexMessage, is Op.RemoveMessages, is Op.RemoveConversation, Op.ClearConversations ->
        PampaiSearchCorpus.Conversations
      is Op.IndexAssistHistory, is Op.RemoveAssistHistory, is Op.RemoveAssistApp, Op.ClearAssist, is Op.IndexAssistChat, is Op.RemoveAssistChat ->
        PampaiSearchCorpus.FromApps
      is Op.Sync, is Op.Run -> null
    }

  private val Op.readsRoom: Boolean
    get() = this is Op.IndexConversation || this is Op.IndexMessage || this is Op.IndexAssistHistory || this is Op.IndexAssistChat

  /** Avvia la fila (una volta): aspetta i dati, mette la sincronizzazione in testa. Vero se l'ha avviata adesso. */
  private suspend fun ensureStarted(): Boolean {
    if (started.get()) return false
    return startLock.withLock {
      if (started.get()) return@withLock false
      awaitReady()
      ops.trySend(Op.Sync(force = false))
      started.set(true)
      scope.launch {
        for (op in ops) {
          try {
            run(op)
          } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            note("operazione dell'indice annullata (${e::class.java.simpleName})")
          } catch (e: Throwable) {
            note("operazione dell'indice non riuscita (${e::class.java.simpleName})")
          }
        }
      }
      true
    }
  }

  private suspend fun <T> inQueue(block: suspend () -> T): T {
    ensureStarted()
    // Prima le scritture che aspettavano il commit della loro transazione: una ricerca dopo le vede.
    // La copia passa da `toArray()` della ConcurrentHashMap, che regge i lavori che finiscono mentre si copia. `toList()`
    // di Kotlin no: con un solo lavoro legge `size` e poi `first()`, e se nel mezzo il lavoro finisce lancia
    // NoSuchElementException (la suite del 9/12, `chatsAndHugeImportIndexedSafely`).
    ArrayList(afterCommit).forEach { it.join() }
    val done = CompletableDeferred<T>()
    ops.send(
      Op.Run {
        try {
          done.complete(block())
        } catch (e: Throwable) {
          done.completeExceptionally(e)
        }
      },
    )
    return done.await()
  }

  private suspend fun run(op: Op) {
    when (op) {
      is Op.Run -> op.block()
      is Op.Sync -> sync(op.force)
      is Op.IndexConversation -> reindexConversation(op.id)
      is Op.IndexMessage -> reindexMessage(op.id)
      is Op.RemoveMessages -> chats().delete(op.ids.map { chatDocId(op.conversationId, it) })
      is Op.RemoveConversation -> chats().let { it.delete(it.ids(PampaiSearchKinds.Chat, conversationFilter(op.id))) }
      Op.ClearConversations -> chats().let { backend ->
        backend.deleteAll()
        backend.clearRecents()
        backend.setMarker(currentMarker())
      }
      is Op.IndexAssistHistory -> {
        val row = db().assistHistory().get(op.requestId)
        if (row == null) apps().delete(listOf(historyDocId(op.requestId))) else apps().put(listOf(historyDoc(row)))
      }
      is Op.RemoveAssistHistory -> apps().delete(listOf(historyDocId(op.requestId)))
      is Op.RemoveAssistApp -> apps().let {
        it.delete(it.ids(PampaiSearchKinds.AssistHistory, mapOf(PampaiSearchAttributes.App to setOf(op.app))))
        // B4: «Dimentica l'app» e «Togli la cronologia» puliscono anche le ricerche recenti dell'indice.
        it.clearRecents()
      }
      Op.ClearAssist -> apps().let {
        it.delete(it.ids(PampaiSearchKinds.AssistHistory))
        it.clearRecents()
      }
      is Op.IndexAssistChat -> reindexAssistChat(op.chatId)
      is Op.RemoveAssistChat -> apps().delete(listOf(assistChatDocId(op.chatId), assistImportDocId(op.chatId)))
    }
  }

  private fun db(): PampaiDatabase = database()

  private suspend fun backendOf(corpus: PampaiSearchCorpus): PampaiSearchBackend =
    opened[corpus] ?: backends.open(corpus).also { opened[corpus] = it }

  private suspend fun chats(): PampaiSearchBackend = backendOf(PampaiSearchCorpus.Conversations)

  private suspend fun apps(): PampaiSearchBackend = backendOf(PampaiSearchCorpus.FromApps)

  // ── la sincronizzazione ────────────────────────────────────────────────────────────────────────────────────

  /** Il segno legato anche al nome dell'archivio attivo: dopo «Ricomincia» l'indice si rifa' e pulisce le recenti. */
  private fun currentMarker(): String = "$Marker:${db().openHelper.databaseName ?: "memory"}"

  private suspend fun sync(force: Boolean) {
    val targetMarker = currentMarker()
    PampaiSearchCorpus.entries.forEach { corpus ->
      val wasDirty = dirty.remove(corpus)
      try {
        val backend = backendOf(corpus)
        val fresh = freshChecked.add(corpus) && backend.rebuilt
        val expected = expectedCount(corpus)
        val stale = force || wasDirty || fresh || backend.marker() != targetMarker || backend.count() != expected
        if (stale) rebuild(corpus, backend, targetMarker)
      } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        note("sincronizzazione dell'indice annullata (${e::class.java.simpleName})")
      } catch (e: Throwable) {
        // Un indice che non si allinea resta com'e': ogni risultato si ricontrolla comunque su Room.
        note("sincronizzazione dell'indice non riuscita (${e::class.java.simpleName})")
      }
    }
  }

  private suspend fun expectedCount(corpus: PampaiSearchCorpus): Int = when (corpus) {
    PampaiSearchCorpus.Conversations -> db().messages().countSearchable(MessageStatus.DONE.name)
    PampaiSearchCorpus.FromApps -> db().assistHistory().count() + db().assistChats().count()
  }

  private suspend fun rebuild(corpus: PampaiSearchCorpus, backend: PampaiSearchBackend, marker: String) {
    backend.deleteAll()
    // B4: una ricostruzione completa (incluso «Ricomincia con un archivio nuovo») pulisce anche le recenti.
    backend.clearRecents()
    val batch = ArrayList<PampaiSearchDocument>(BatchSize)
    suspend fun add(docs: List<PampaiSearchDocument>) {
      batch += docs
      if (batch.size >= BatchSize) {
        backend.put(batch.toList())
        batch.clear()
      }
    }
    when (corpus) {
      PampaiSearchCorpus.Conversations -> db().conversations().searchableIds().forEach { id ->
        conversationDocs(id)?.let { add(it) }
      }
      PampaiSearchCorpus.FromApps -> {
        db().assistHistory().requestIds().forEach { requestId ->
          db().assistHistory().get(requestId)?.let { add(listOf(historyDoc(it))) }
        }
        db().assistChats().chatIds().forEach { chatId ->
          db().assistChats().get(chatId)?.takeIf { it.ready }?.let { add(listOf(assistChatDoc(it))) }
        }
      }
    }
    if (batch.isNotEmpty()) backend.put(batch.toList())
    backend.setMarker(marker)
  }

  // ── le conversazioni ───────────────────────────────────────────────────────────────────────────────────────

  /**
   * I documenti di una conversazione, o null se non va nell'indice (tolta, temporanea, o «solo comandi rapidi»: vedi
   * [dev.pampa.pampai.core.assistant.db.UtilityChats]).
   */
  private suspend fun conversationDocs(conversationId: Long): List<PampaiSearchDocument>? {
    val conversation = db().conversations().get(conversationId) ?: return null
    if (conversation.temporary) return null
    if (db().conversations().isUtilityOnly(conversationId)) return null
    val messages = db().messages().listByConversation(conversationId)
    val private = privateMessageIds(conversationId, messages.associateBy { it.id })
    val titlePrivate = hasPrivateDefaultTitle(conversation, messages, private)
    return messages.filter(::searchable).map { chatDoc(conversation, it, it.id in private, titlePrivate) }
  }

  private suspend fun reindexConversation(conversationId: Long) {
    val backend = chats()
    val existing = backend.ids(PampaiSearchKinds.Chat, conversationFilter(conversationId))
    val docs = conversationDocs(conversationId)
    if (docs == null) {
      backend.delete(existing)
      return
    }
    val keep = docs.map { it.id }.toSet()
    backend.delete(existing.filter { it !in keep })
    backend.put(docs)
  }

  private suspend fun reindexMessage(messageId: Long) {
    val backend = chats()
    val message = db().messages().get(messageId)
    if (message == null) {
      backend.delete(backend.ids(PampaiSearchKinds.Chat, mapOf(PampaiSearchAttributes.MessageId to setOf(messageId.toString()))))
      return
    }
    val conversation = db().conversations().get(message.conversationId)
    if (conversation == null || conversation.temporary || db().conversations().isUtilityOnly(conversation.id)) {
      backend.delete(backend.ids(PampaiSearchKinds.Chat, conversationFilter(message.conversationId)))
      return
    }
    val parent = message.parentId?.let { db().messages().get(it) }
    // Una chat «solo comandi rapidi» appena diventata sostanziale (UtilityChats): i suoi turni di prima non sono
    // nell'indice. Entrano tutti adesso, primo turno compreso.
    val indexed = backend.ids(PampaiSearchKinds.Chat, conversationFilter(conversation.id)).toHashSet()
    val touchedIds = setOfNotNull(message.id, parent?.id)
    if (db().messages().listByConversation(conversation.id).any { it.id !in touchedIds && searchable(it) && chatDocId(conversation.id, it.id) !in indexed }) {
      reindexConversation(conversation.id)
      return
    }
    val private = privateMessageIds(conversation.id, null)
    // Se il primo turno e' appena diventato privato senza un titolo esplicito, rinfresca tutta la conversazione
    // cosi' il titolo derivato dalla prima domanda privata non resta sui turni pubblici successivi.
    if (!conversation.autoTitled && message.id in private && (parent == null || parent.parentId == null)) {
      reindexConversation(conversation.id)
      return
    }
    val titlePrivate = hasPrivateDefaultTitle(conversation, null, private)
    // La risposta e la sua domanda: la privacy di una domanda dipende dal turno della sua risposta.
    val touched = listOfNotNull(message, parent)
    val (indexable, gone) = touched.partition(::searchable)
    backend.delete(gone.map { chatDocId(conversation.id, it.id) })
    backend.put(indexable.map { chatDoc(conversation, it, it.id in private, titlePrivate) })
  }

  /**
   * Vero se il titolo della conversazione e' ancora quello grezzo della prima domanda (`!autoTitled`) e quella prima
   * domanda appartiene a un turno privato: sui turni pubblici non deve esporre parole della domanda privata.
   */
  private suspend fun hasPrivateDefaultTitle(
    conversation: ConversationEntity,
    knownMessages: List<MessageEntity>?,
    privateIds: Set<Long>,
  ): Boolean {
    if (conversation.autoTitled || privateIds.isEmpty()) return false
    val messages = knownMessages ?: db().messages().listByConversation(conversation.id)
    val firstUser = messages.firstOrNull { it.role == MessageRole.USER.name } ?: return false
    return firstUser.id in privateIds
  }

  /** Le risposte dei turni privati e le loro domande. [known]: i messaggi gia' letti, se ci sono. */
  private suspend fun privateMessageIds(conversationId: Long, known: Map<Long, MessageEntity>?): Set<Long> {
    val answers = db().runs().listByConversation(conversationId).filter { it.outcome in PRIVATE_OUTCOMES }.map { it.messageId }.toSet()
    if (answers.isEmpty()) return emptySet()
    val questions = answers.mapNotNull { id -> (known?.get(id) ?: db().messages().get(id))?.parentId }
    return answers + questions
  }

  private fun searchable(message: MessageEntity): Boolean = message.status == MessageStatus.DONE.name && message.text.isNotEmpty()

  private fun chatDoc(conversation: ConversationEntity, message: MessageEntity, private: Boolean, titlePrivate: Boolean) = PampaiSearchDocument(
    id = chatDocId(conversation.id, message.id),
    kind = PampaiSearchKinds.Chat,
    fields = mapOf(
      PampaiSearchFields.Title to if (!private && titlePrivate) "" else conversation.title,
      PampaiSearchFields.Body to message.text.take(BodyChars),
    ),
    timestamp = message.createdAtMillis,
    attributes = mapOf(
      PampaiSearchAttributes.ConversationId to setOf(conversation.id.toString()),
      PampaiSearchAttributes.MessageId to setOf(message.id.toString()),
      PampaiSearchAttributes.Role to setOf(message.role),
      PampaiSearchAttributes.Private to setOf(private.toString()),
    ),
  )

  private suspend fun conversationsQuery(text: String, limit: Int, includePrivate: Boolean): List<SearchHit> {
    val attrs = if (includePrivate) emptyMap() else mapOf(PampaiSearchAttributes.Private to setOf(false.toString()))
    // La verita' e' Room: ogni risultato si ricontrolla (tolto, temporaneo, non concluso, diventato privato).
    val conversations = HashMap<Long, ConversationEntity?>()
    val utility = HashMap<Long, Boolean>()
    val privates = HashMap<Long, Set<Long>>()
    val privateTitles = HashMap<Long, Boolean>()
    // B2: una conversazione con un match nel corpo non emette mai un secondo passaggio irrilevante solo-titolo;
    // se un passaggio solo-titolo arriva prima di uno nel corpo, il passaggio nel corpo lo sostituisce sul posto.
    val seenConversations = HashSet<Long>()
    val titleOnlySlot = HashMap<Long, Int>()
    val out = ArrayList<SearchHit>()
    var offset = 0
    var pageSize = (limit * Overfetch).coerceIn(limit, MaxRequest)
    while (out.size < limit && offset < MaxScanDocs) {
      val matches = chats().search(
        PampaiSearchRequest(
          text = text,
          kinds = setOf(PampaiSearchKinds.Chat),
          // Il filtro nell'indice viene prima del limite: i turni privati non mangiano i posti dei risultati.
          attributes = attrs,
          limit = pageSize,
          offset = offset,
        ),
      )
      if (matches.isEmpty()) break
      for (match in matches) {
        val conversationId = match.attribute(PampaiSearchAttributes.ConversationId)?.toLongOrNull() ?: continue
        if (!match.bodyMatched && conversationId in seenConversations) continue
        if (out.size >= limit && (!match.bodyMatched || conversationId !in titleOnlySlot)) continue
        val messageId = match.attribute(PampaiSearchAttributes.MessageId)?.toLongOrNull() ?: continue
        val conversation = conversations.getOrPut(conversationId) { db().conversations().get(conversationId) } ?: continue
        if (conversation.temporary) continue
        // Una chat «solo comandi rapidi» non si trova mai, anche se l'indice e' rimasto indietro.
        if (utility.getOrPut(conversationId) { db().conversations().isUtilityOnly(conversationId) }) continue
        val message = db().messages().get(messageId) ?: continue
        if (message.conversationId != conversationId || !searchable(message)) continue
        var titleHidden = false
        if (!includePrivate) {
          val priv = privates.getOrPut(conversationId) { privateMessageIds(conversationId, null) }
          if (messageId in priv) continue
          titleHidden = privateTitles.getOrPut(conversationId) { hasPrivateDefaultTitle(conversation, null, priv) }
          if (titleHidden && !match.bodyMatched) continue
        }
        // Ritocchi .6a: le parole trovate (gli intervalli di engine-search) viaggiano col pezzo fino al cassetto.
        val (snippet, highlights) = if (match.snippet != null) {
          cleanSnippet(match.snippet, match.snippetHighlights)
        } else {
          cleanSnippet(message.text.take(SnippetChars), emptyList())
        }
        val hit = SearchHit(
          conversationId = conversationId,
          conversationTitle = if (titleHidden) RedactedTitle else conversation.title,
          messageId = messageId,
          role = MessageRole.entries.firstOrNull { it.name == message.role } ?: MessageRole.USER,
          snippet = snippet,
          atMillis = message.createdAtMillis,
          snippetHighlights = highlights,
          // F12.pampai.6b2-bis (§ 6.8) · Il segno del ramo, dalla riga gia' riletta. Il titolo della chat di partenza e' quello
          // di questa al momento del ramo: con il titolo nascosto resta nascosto anche lui.
          forkedFromId = conversation.forkedFromId,
          forkedFromTitle = conversation.forkedFromTitle?.let { if (titleHidden) RedactedTitle else it },
        )
        if (!match.bodyMatched) {
          if (out.size >= limit) continue
          // Una parola solo nel titolo trova la conversazione una sola volta, e mai se ha gia' un match nel corpo.
          if (!seenConversations.add(conversationId)) continue
          titleOnlySlot[conversationId] = out.size
          out += hit
        } else {
          seenConversations.add(conversationId)
          val slot = titleOnlySlot.remove(conversationId)
          if (slot != null) {
            out[slot] = hit
          } else if (out.size < limit) {
            out += hit
          }
        }
        if (out.size >= limit && titleOnlySlot.isEmpty()) break
      }
      if (matches.size < pageSize) break
      offset += matches.size
      // B2: se la prima pagina non basta (es. chat lunga col titolo corrispondente), le pagine dopo avanzano a passo pieno.
      pageSize = MaxRequest
    }
    return out
  }

  // ── «Dalle app» ────────────────────────────────────────────────────────────────────────────────────────────

  private suspend fun appNameOf(app: String): String =
    db().assistHistory().latestAppName(app)?.takeIf { it.isNotBlank() } ?: appLabel(app)?.takeIf { it.isNotBlank() } ?: app

  private fun historyDoc(row: AssistHistoryEntity) = PampaiSearchDocument(
    id = historyDocId(row.requestId),
    kind = PampaiSearchKinds.AssistHistory,
    fields = mapOf(
      PampaiSearchFields.Title to row.pageTitle.orEmpty(),
      PampaiSearchFields.AppName to row.appName,
      PampaiSearchFields.Body to (row.question.take(BodyChars / 2) + "\n" + row.answer.take(BodyChars / 2)).trim(),
    ),
    timestamp = row.atMillis,
    attributes = mapOf(
      PampaiSearchAttributes.App to setOf(row.app),
      PampaiSearchAttributes.RequestId to setOf(row.requestId),
      PampaiSearchAttributes.Untrusted to setOf(row.untrusted.toString()),
    ),
  )

  private suspend fun reindexAssistChat(chatId: String) {
    val backend = apps()
    val chat = db().assistChats().get(chatId)
    if (chat == null || !chat.ready) {
      backend.delete(listOf(assistChatDocId(chatId), assistImportDocId(chatId)))
      return
    }
    val doc = assistChatDoc(chat)
    backend.delete(listOf(assistChatDocId(chatId), assistImportDocId(chatId)).filter { it != doc.id })
    backend.put(listOf(doc))
  }

  /** Una chat di un'altra app: i turni tagliati in SQL; un filo importato solo con l'inizio della sua fotografia. */
  private suspend fun assistChatDoc(chat: AssistChatEntity): PampaiSearchDocument {
    val imported = chat.sourceKind == ASSIST_SOURCE_IMPORT
    val chats = db().assistChats()
    val title: String
    val bodyText: String
    var timestamp = chat.lastAtMillis ?: chat.createdAtMillis
    if (imported) {
      val excerpt = db().assistImportedThreads().excerptByChatId(chat.chatId, ImportExcerptChars)
      title = excerpt?.title?.takeIf { it.isNotBlank() } ?: chat.title.orEmpty()
      excerpt?.let { timestamp = maxOf(timestamp, it.updatedAtMillis) }
      // B3: i turni locali («Continua in PampAI») si filtrano in SQL (mai tagliati fuori da 64+ turni dell'app) e
      // hanno una quota garantita nel testo indicizzato, prima del resto dello spazio destinato alla fotografia.
      val local = StringBuilder()
      chats.localTurnExcerpts(chat.chatId, OriginApp, TurnChars, MaxTurns).forEach { turn ->
        if (local.length < ImportLocalChars) local.appendLine(turn.question).appendLine(turn.answer)
      }
      val localPart = local.toString().trim().take(ImportLocalChars)
      val snapshotBudget = (BodyChars - localPart.length - if (localPart.isEmpty()) 0 else 1).coerceAtLeast(0)
      val snapshot = StringBuilder()
      excerpt?.excerpt?.let {
        for (text in importTexts(it)) {
          if (snapshot.length >= snapshotBudget) break
          snapshot.appendLine(text)
        }
      }
      val snapshotPart = snapshot.toString().trim().take(snapshotBudget)
      bodyText = listOf(localPart, snapshotPart).filter { it.isNotEmpty() }.joinToString("\n")
    } else {
      title = chat.title ?: chat.fileName.orEmpty()
      val body = StringBuilder()
      val turns = chats.turnExcerpts(chat.chatId, TurnChars, MaxTurns)
      turns.forEach { turn -> body.appendLine(turn.question).appendLine(turn.answer) }
      if (turns.isEmpty()) {
        chat.lastQuestion?.let { body.appendLine(it.take(TurnChars)) }
        chat.lastAnswer?.let { body.appendLine(it.take(TurnChars)) }
      }
      bodyText = body.toString().trim().take(BodyChars)
    }
    return PampaiSearchDocument(
      id = if (imported) assistImportDocId(chat.chatId) else assistChatDocId(chat.chatId),
      kind = if (imported) PampaiSearchKinds.AssistImport else PampaiSearchKinds.AssistChat,
      fields = mapOf(
        PampaiSearchFields.Title to title,
        PampaiSearchFields.AppName to appNameOf(chat.owner),
        PampaiSearchFields.Body to bodyText,
      ),
      timestamp = timestamp,
      attributes = mapOf(
        PampaiSearchAttributes.App to setOf(chat.owner),
        PampaiSearchAttributes.ChatId to setOf(chat.chatId),
        PampaiSearchAttributes.Untrusted to setOf(chat.untrusted.toString()),
      ),
    )
  }

  private suspend fun fromAppsQuery(text: String, limit: Int): List<FromAppsSearchHit> {
    val out = ArrayList<FromAppsSearchHit>()
    var offset = 0
    var pageSize = (limit * Overfetch).coerceIn(limit, MaxRequest)
    while (out.size < limit && offset < MaxScanDocs) {
      val matches = apps().search(
        PampaiSearchRequest(text = text, kinds = PampaiSearchKinds.FromApps, limit = pageSize, offset = offset),
      )
      if (matches.isEmpty()) break
      for (match in matches) {
        if (out.size >= limit) break
        val snippet = (match.snippet ?: "").trim('…', ' ').replace('\n', ' ')
        when (match.kind) {
          PampaiSearchKinds.AssistHistory -> {
            val requestId = match.attribute(PampaiSearchAttributes.RequestId) ?: continue
            val row = db().assistHistory().get(requestId) ?: continue
            out += FromAppsSearchHit(match.kind, requestId, row.app, row.pageTitle?.takeIf { it.isNotBlank() } ?: row.question.take(TitleChars), snippet, row.untrusted)
          }
          PampaiSearchKinds.AssistChat, PampaiSearchKinds.AssistImport -> {
            val chatId = match.attribute(PampaiSearchAttributes.ChatId) ?: continue
            val chat = db().assistChats().get(chatId)?.takeIf { it.ready } ?: continue
            out += FromAppsSearchHit(match.kind, chatId, chat.owner, match.title ?: chat.title ?: chat.fileName.orEmpty(), snippet, chat.untrusted)
          }
        }
      }
      if (matches.size < pageSize) break
      offset += matches.size
      pageSize = MaxRequest
    }
    return out
  }

  private fun note(line: String) {
    try {
      Log.w(TAG, line)
    } catch (ignored: RuntimeException) {
      // Fuori da Android (prove JVM) Log non c'e'.
    }
  }

  companion object {
    private const val TAG = "PampaiSearch"

    /** Il segno di una sincronizzazione completa: cambia se cambia il modo in cui si scrivono i documenti. */
    const val Marker: String = "pampai-room-sync-2"

    private const val BatchSize = 200
    private const val BodyChars = 32_000
    private const val ImportLocalChars = BodyChars / 2
    private const val SnippetChars = 200
    private const val TitleChars = 120
    private const val RedactedTitle = "Conversazione"

    /** Quanto di un turno di una chat dei file entra nell'indice (tagliato da `substr` in SQLite). */
    internal const val TurnChars = 4_000

    /** Quanti turni di una chat al piu'. */
    internal const val MaxTurns = 64

    /** Quanto della fotografia di un filo importato si legge: mai `turnsJson` intero (guardia `CursorWindow`). */
    const val ImportExcerptChars: Int = 32_768

    private const val Overfetch = 4
    private const val MaxRequest = 500
    private const val MaxScanDocs = 5_000
    private const val OriginApp = "app"

    fun chatDocId(conversationId: Long, messageId: Long): String = "chat:$conversationId:$messageId"
    fun historyDocId(requestId: String): String = "assist_h:$requestId"
    fun assistChatDocId(chatId: String): String = "assist_c:$chatId"
    fun assistImportDocId(chatId: String): String = "assist_i:$chatId"

    private fun conversationFilter(id: Long) = mapOf(PampaiSearchAttributes.ConversationId to setOf(id.toString()))

    /** Una ricerca in memoria su [database], senza attese: il ripiego di `ConversationsRepository` e delle prove. */
    fun inMemory(database: PampaiDatabase): PampaiSearchIndex = PampaiSearchIndex({ database }, PampaiSearchBackends.inMemory())

    /**
     * I testi dei turni dall'inizio della fotografia di un filo importato (`[{"role":…,"text":"…",…},…]`, P-04): un
     * lettore tollerante che si ferma dove il pezzo e' tagliato. Mai un JSON intero in memoria.
     */
    fun importTexts(excerpt: String): List<String> {
      val out = ArrayList<String>()
      var i = 0
      while (i < excerpt.length) {
        val key = excerpt.indexOf("\"text\"", i)
        if (key < 0) break
        var j = key + 6
        while (j < excerpt.length && excerpt[j].isWhitespace()) j++
        if (j >= excerpt.length || excerpt[j] != ':') {
          i = key + 6
          continue
        }
        j++
        while (j < excerpt.length && excerpt[j].isWhitespace()) j++
        if (j >= excerpt.length || excerpt[j] != '"') {
          i = j
          continue
        }
        j++
        val text = StringBuilder()
        var closed = false
        while (j < excerpt.length) {
          val c = excerpt[j]
          if (c == '"') {
            closed = true
            j++
            break
          }
          if (c == '\\') {
            if (j + 1 >= excerpt.length) break
            when (val e = excerpt[j + 1]) {
              'n' -> text.append('\n')
              't' -> text.append('\t')
              'r' -> text.append('\r')
              'b', 'f' -> text.append(' ')
              'u' -> {
                if (j + 6 > excerpt.length) break
                excerpt.substring(j + 2, j + 6).toIntOrNull(16)?.let { text.append(it.toChar()) }
                j += 4
              }
              else -> text.append(e)
            }
            j += 2
            continue
          }
          text.append(c)
          j++
        }
        if (text.isNotEmpty()) out += text.toString()
        if (!closed) break
        i = j
      }
      return out
    }
  }
}
