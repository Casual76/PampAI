package dev.pampa.pampai.core.assistant.search

import dev.pampa.pampai.core.assistant.db.SearchHit

/**
 * F12.pampai.6a · La ricerca di PampAI: la cronologia del cassetto, lo strumento `conversazioni_cerca` e «Dalle app».
 *
 * **Niente Compose qui.** L'indice vero e' `FluidSearchIndex` di `engine-search` (SQLite FTS4, l'italiano, gli errori di
 * battitura, i pezzi evidenziati), ma `engine-search` porta con se' `engine-ui` e quindi Compose, che `:core-assistant`
 * non deve conoscere. Per questo qui stanno solo i tipi puri Kotlin e il contratto ([PampaiSearchEngine],
 * [PampaiSearchBackend]); l'adattatore a `FluidSearchIndex` vive in `:feature-assistant` e lo collega Hilt. Le prove di
 * `:core-assistant` che costruiscono `ConversationsRepository` a mano usano [InMemorySearchBackend].
 *
 * **L'indice e' derivato da Room.** Mai l'originale: si rifa' da capo quando serve ([PampaiSearchEngine.syncAll]) e ogni
 * risultato si ricontrolla su Room prima di uscire (una conversazione tolta, diventata privata o temporanea non esce mai,
 * anche se l'indice non lo sapesse ancora).
 */
object PampaiSearchKinds {
  /** Un messaggio di una conversazione normale (mai temporanea). */
  const val Chat: String = "chat"

  /** Una voce di `assist_history` (protocollo 3, «Dalle app»). */
  const val AssistHistory: String = "assist_history"

  /** Una chat dei file o di testo di un'altra app (`assist_chats` + `assist_chat_turns`). */
  const val AssistChat: String = "assist_chat"

  /** Un filo importato da un'altra app (`assist_imported_threads`, F12.pampai.19). */
  const val AssistImport: String = "assist_import"

  /** I tipi di «Dalle app». */
  val FromApps: Set<String> = setOf(AssistHistory, AssistChat, AssistImport)
}

/** I nomi dei campi dei documenti, gli stessi negli schemi di `FluidSearchIndex` e in [InMemorySearchBackend]. */
object PampaiSearchFields {
  /** Il titolo: il titolo della conversazione, della pagina, della chat. Pesa piu' del corpo. */
  const val Title: String = "title"

  /** Il nome dell'app che ha chiesto («Dalle app»). */
  const val AppName: String = "appName"

  /** Il testo: il messaggio, la domanda e la risposta, i turni. */
  const val Body: String = "body"
}

/** I metadati esatti dei documenti (filtri, mai cercati per parola). */
object PampaiSearchAttributes {
  const val ConversationId: String = "conversationId"
  const val MessageId: String = "messageId"
  const val Role: String = "role"

  /** `"true"` se il messaggio appartiene a un turno privato (`private`, `research`, `privacy_invalidated`). */
  const val Private: String = "private"
  const val App: String = "app"
  const val RequestId: String = "requestId"
  const val ChatId: String = "chatId"

  /** `"true"` per una voce o una chat non fidata (promessa 6: si mostra in testo semplice). */
  const val Untrusted: String = "untrusted"
}

/**
 * I due indici: le conversazioni e «Dalle app» stanno in due file separati, cosi' la pagina «Dalle app» cerca solo nei
 * suoi tipi anche quando la persona non sceglie nessun gettone, e una conversazione non finisce mai fra le app.
 */
enum class PampaiSearchCorpus(val indexName: String, val version: Int) {
  Conversations("pampai-conversations", 1),
  FromApps("pampai-from-apps", 1),
}

/** Un documento dell'indice: la copia, derivata da Room, di un messaggio o di una voce di «Dalle app». */
data class PampaiSearchDocument(
  val id: String,
  val kind: String,
  val fields: Map<String, String>,
  val timestamp: Long? = null,
  val attributes: Map<String, Set<String>> = emptyMap(),
) {
  /** Mai testo nei log (SEC-35). */
  override fun toString(): String = "PampaiSearchDocument(kind=$kind, fields=${fields.keys})"
}

/** Una domanda a un [PampaiSearchBackend]. */
data class PampaiSearchRequest(
  val text: String,
  val kinds: Set<String> = emptySet(),
  val attributes: Map<String, Set<String>> = emptyMap(),
  val limit: Int = 50,
  val offset: Int = 0,
  val typos: Boolean = true,
)

/**
 * Un risultato di un [PampaiSearchBackend]: [title] e [snippet] in testo semplice, [bodyMatched] vero se una parola
 * della domanda sta nel corpo (e non solo nel titolo).
 *
 * Ritocchi .6a (collaudo Tab S9): [snippetHighlights] sono gli intervalli (inclusivi) delle parole trovate dentro
 * [snippet], quelli di `FluidSearchSnippet.highlights` di `engine-search`: la UI li disegna con
 * l'evidenza dell'engine (`toAnnotatedString(fluidSearchHighlight())`). Solo posizioni, mai altro testo.
 */
data class PampaiSearchMatch(
  val id: String,
  val kind: String,
  val score: Float,
  val title: String?,
  val snippet: String?,
  val bodyMatched: Boolean,
  val fields: Map<String, String>,
  val attributes: Map<String, Set<String>>,
  val timestamp: Long?,
  val snippetHighlights: List<IntRange> = emptyList(),
) {
  fun attribute(name: String): String? = attributes[name]?.firstOrNull()

  override fun toString(): String = "PampaiSearchMatch(kind=$kind, score=$score)"
}

/**
 * Un indice di ricerca (uno per [PampaiSearchCorpus]): `FluidSearchIndex` in produzione, [InMemorySearchBackend] nelle
 * prove di `:core-assistant`. Le chiamate sono `suspend` e una alla volta le fa [PampaiSearchIndex].
 */
interface PampaiSearchBackend {
  /** Vero se all'apertura l'indice era nuovo o e' stato buttato (schema cambiato): va rifatto da Room. */
  val rebuilt: Boolean

  suspend fun put(documents: List<PampaiSearchDocument>)

  suspend fun delete(ids: Collection<String>)

  suspend fun deleteAll()

  /** F12.pampai.6a (B4) · Dimentica le ricerche recenti salvate nell'indice (su «Svuota tutto», «Dimentica», «Ricomincia»). */
  suspend fun clearRecents() {}

  suspend fun count(): Int

  /** Gli id dei documenti di [kind] (null: tutti) con questi metadati esatti. */
  suspend fun ids(kind: String?, attributes: Map<String, Set<String>> = emptyMap()): List<String>

  suspend fun search(request: PampaiSearchRequest): List<PampaiSearchMatch>

  /** Il segno della sincronizzazione completa (null: mai fatta, o l'indice e' stato svuotato). */
  suspend fun marker(): String?

  suspend fun setMarker(value: String?)
}

/** Chi apre gli indici: `FluidSearchIndex.open` in produzione, la memoria nelle prove. */
fun interface PampaiSearchBackends {
  suspend fun open(corpus: PampaiSearchCorpus): PampaiSearchBackend

  companion object {
    /** Due [InMemorySearchBackend], uno per corpus (le prove, e il ripiego di `ConversationsRepository`). */
    fun inMemory(): PampaiSearchBackends {
      val backends = PampaiSearchCorpus.entries.associateWith { InMemorySearchBackend() }
      return PampaiSearchBackends { corpus -> backends.getValue(corpus) }
    }
  }
}

/**
 * Un risultato di «Dalle app», gia' ricontrollato su Room: la voce o la chat c'e' ancora. Solo testo semplice (promessa
 * 6): nessun indirizzo, nessuna anteprima.
 */
data class FromAppsSearchHit(
  val kind: String,
  /** `requestId` per [PampaiSearchKinds.AssistHistory], `chatId` per le chat. */
  val key: String,
  val app: String,
  val title: String,
  val snippet: String,
  val untrusted: Boolean,
) {
  override fun toString(): String = "FromAppsSearchHit(kind=$kind, untrusted=$untrusted)"
}

/**
 * F12.pampai.6a · La ricerca di PampAI sopra `engine-search`, derivata da Room.
 *
 * **Le scritture si accodano e tornano subito** (mai un'attesa dentro una transazione di Room): una fila sola le applica
 * nell'ordine, e [searchConversations], [searchFromApps] e [flush] aspettano che la fila sia vuota, cosi' una
 * cancellazione appena fatta non si ritrova mai in una ricerca dopo. Prima di [syncAll] (l'avvio dei dati,
 * `DataStartup.usable`) nessuna scrittura tocca Room: la prima ricerca o [syncAll] rifanno l'indice da Room.
 */
interface PampaiSearchEngine {
  /**
   * Le conversazioni che contengono [query] (titolo e testo, con gli errori di battitura), dal piu' pertinente. Mai le
   * temporanee; con [includePrivate] falso mai un messaggio di un turno privato (`private`, `research`,
   * `privacy_invalidated`): lo strumento `conversazioni_cerca`.
   */
  suspend fun searchConversations(query: String, limit: Int, includePrivate: Boolean): List<SearchHit>

  /** «Dalle app»: le voci e le chat che contengono [query], ricontrollate su Room. */
  suspend fun searchFromApps(query: String, limit: Int): List<FromAppsSearchHit>

  suspend fun indexConversation(conversationId: Long)

  /** Un messaggio solo (la domanda appena scritta, la risposta conclusa, un turno appena classificato privato). */
  suspend fun indexMessage(messageId: Long)

  suspend fun removeMessages(conversationId: Long, messageIds: Collection<Long>)

  suspend fun removeConversation(conversationId: Long)

  suspend fun clearConversations()

  suspend fun indexAssistHistory(requestId: String)

  suspend fun removeAssistHistory(requestId: String)

  /** Tutte le voci di `assist_history` di [app] («Togli la cronologia», «Dimentica l'app»). */
  suspend fun removeAssistApp(app: String)

  /** Tutte le voci di `assist_history` («Svuota tutto»: le chat vanno via una per una con [removeAssistChat]). */
  suspend fun clearAssist()

  suspend fun indexAssistChat(chatId: String)

  /** Toglie la chat, qualunque sia il suo tipo (file, testo, filo importato). */
  suspend fun removeAssistChat(chatId: String)

  suspend fun indexAssistImport(chatId: String)

  suspend fun removeAssistImport(chatId: String)

  /** Allinea gli indici a Room (rifacendoli da capo se serve). Solo dopo l'avvio dei dati. */
  suspend fun syncAll()

  /** Aspetta che le scritture in fila siano fatte. */
  suspend fun flush()
}

/**
 * Ritocchi .6a · Ripulisce un pezzo trovato per il cassetto (via i «…» e gli spazi ai bordi, gli a capo diventano spazi)
 * e sposta con lui gli intervalli evidenziati: quelli che finivano nei bordi tolti cadono.
 */
internal fun cleanSnippet(text: String, highlights: List<IntRange>): Pair<String, List<IntRange>> {
  val lead = text.length - text.trimStart('…', ' ').length
  val clean = text.trim('…', ' ').replace('\n', ' ')
  val moved = highlights
    .map { (it.first - lead)..(it.last - lead) }
    .filter { it.first >= 0 && it.last < clean.length && !it.isEmpty() }
    .sortedBy { it.first }
  return clean to moved
}
