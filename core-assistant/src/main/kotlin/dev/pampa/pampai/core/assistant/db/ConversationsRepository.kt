package dev.pampa.pampai.core.assistant.db

import dev.antigravity.fluidengine.ai.tools.ToolOutcome

import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.receipts.toReceipt
import android.content.Context
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.Exchange
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.AiPrompts
import dev.antigravity.fluidengine.ai.orchestrator.HistorySummary
import dev.antigravity.fluidengine.ai.provider.displayName
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.orchestrator.ProviderSwitch
import dev.antigravity.fluidengine.ai.orchestrator.SwitchReason
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.memory.MemoryNoticeCodec
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.memory.SharedMessageProvenance
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.WebSource
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import dev.pampa.pampai.core.assistant.tools.refusedArguments
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import dev.pampa.pampai.core.assistant.search.PampaiSearchIndex

/** La ricerca in memoria di un repository costruito a mano: una sola, creata alla prima richiesta. */
private fun inMemorySearch(db: PampaiDatabase): () -> PampaiSearchEngine {
  val engine by lazy { PampaiSearchIndex.inMemory(db) }
  return { engine }
}

enum class MessageRole { USER, ASSISTANT }

enum class MessageStatus { PENDING, STREAMING, DONE, FAILED, CANCELLED }

enum class AttachmentKind { IMAGE, DOCUMENT }

data class Conversation(
  val id: Long,
  val title: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val lastProvider: ProviderId?,
  val source: String,
  val pinned: Boolean,
  val loadedGroups: List<String>,
  val autoTitled: Boolean,
  /** L'id della categoria scelta come plugin, o null. */
  val plugin: String? = null,
  /** La chat temporanea: fuori dalla cronologia, senza titolo automatico, cancellata quando la si lascia. */
  val temporary: Boolean = false,
  /** F12.pampai.2a · Gli strumenti caricati dalla ricerca nella conversazione, per nome. */
  val loadedTools: List<String> = emptyList(),
  /**
   * F12.pampai.6b2-bis (§ 6.5, D-2) · La chat da cui e' nata con «Nuova chat da qui», o null: non e' un ramo, o quella chat
   * e' stata cancellata (D-5).
   */
  val forkedFromId: Long? = null,
  /** F12.pampai.6b2-bis · Il titolo della chat di partenza al momento del ramo; non null se e solo se e' un ramo. */
  val forkedFromTitle: String? = null,
) {
  /** F12.pampai.6b2-bis (§ 6.5) · Nata con «Nuova chat da qui», anche se la chat di partenza non c'e' piu'. */
  val isBranch: Boolean get() = forkedFromTitle != null
}

/**
 * F12.pampai.2a · Il ramo come lo rilegge il modello: gli scambi conclusi dalla radice (con i loro messaggi salvati e il
 * sigillo), il riassunto piu' avanzato fra quelli legati a questo cammino (se vale ancora), e gli id delle risposte, in
 * ordine, per legare a ogni scambio il suo riassunto.
 */
data class BranchHistory(
  val exchanges: List<Exchange>,
  val summary: HistorySummary?,
  val answerIds: List<Long>,
)

data class Attachment(
  val id: Long,
  val messageId: Long,
  val kind: AttachmentKind,
  val mime: String,
  val name: String,
  val path: String,
  val bytes: Long,
) {
  /** La parte per il modello, letta dal file: null se il file non c'e' piu'. */
  fun toPart(): ContentPart? {
    val file = File(path)
    if (!file.exists()) return null
    val data = runCatching { file.readBytes() }.getOrNull() ?: return null
    return when (kind) {
      AttachmentKind.IMAGE -> ContentPart.Image(data, mime)
      AttachmentKind.DOCUMENT -> ContentPart.Document(data, mime, name)
    }
  }
}

data class Message(
  val id: Long,
  val conversationId: Long,
  val role: MessageRole,
  val text: String,
  val chips: List<AnswerChip>,
  val status: MessageStatus,
  val failureKind: FailureKind?,
  val createdAtMillis: Long,
  val mode: AskMode,
  val attachments: List<Attachment> = emptyList(),
  /** Il messaggio a cui risponde (o che continua); null = una prima domanda. */
  val parentId: Long? = null,
  /** Quale versione e' fra le sue sorelle ("‹ 2/3 ›"); null quando ce n'e' una sola. */
  val version: Version? = null,
  val receipts: List<ToolReceipt> = emptyList(),
  /** Card «Ho ricordato…» / «Vuoi che lo ricordi?» legate a questa risposta, persistenti dopo riavvio. */
  val memoryNotices: List<PersistedMemoryNotice> = emptyList(),
  /**
   * F12.pampai.6b3 (§ 3.4) · I suggerimenti di seguito di questa risposta (`[[segue:…]]`), separati dai chip d'azione: chi
   * legge [chips] (la bolla, la copia del ramo, l'esportazione) non vede mai un suggerimento. Stanno nella stessa colonna dei
   * chip (`messages.chipsJson`), come chip con `id = "segue"`: niente schema nuovo.
   */
  val followUps: List<AnswerChip> = emptyList(),
)

/**
 * Da dove parte una domanda nell'albero delle versioni. Nessuna cancella niente: "rigenera" e
 * "modifica e rinvia" aggiungono un fratello, e le frecce delle versioni riportano al ramo di prima.
 */
sealed interface Anchor {
  /** Una domanda nuova in fondo al ramo che si sta guardando. */
  data object Continue : Anchor

  /** "Modifica e rinvia": una domanda sorella di [replacing] (un messaggio dell'utente), con un ramo tutto suo. */
  data class Edit(val replacing: Long) : Anchor

  /** "Rigenera": una risposta sorella di [replacing] (una risposta), alla stessa domanda. */
  data class Regenerate(val replacing: Long) : Anchor
}

/**
 * Cio' che [ConversationsRepository.startTurn] ha scritto: la domanda nuova ([userId], null per
 * "rigenera"), la risposta in attesa, la domanda a cui risponde, la foglia che si guardava prima
 * (per tornarci se la versione nuova si butta), e la foglia su cui finisce la storia che il
 * modello deve conoscere (il padre della domanda).
 */
data class Turn(
  val userId: Long?,
  val assistantId: Long,
  val questionId: Long,
  val previousLeafId: Long?,
  val conversationId: Long,
  val historyLeafId: Long?,
)

/** La traccia di uno scambio: quanto e' costato, con cosa, in quanti passi. */
data class Run(
  val id: Long,
  val conversationId: Long,
  val messageId: Long,
  val startedAtMillis: Long,
  val finishedAtMillis: Long?,
  val steps: Int,
  val provider: ProviderId?,
  val routerModel: String?,
  val chatModel: String?,
  val deepModel: String?,
  val tierReached: ModelTier?,
  val groups: List<String>,
  val promptTokens: Int?,
  val completionTokens: Int?,
  val costUsd: Double?,
  val waitedSeconds: Int,
  val tools: List<PampaiToolTrace>,
  val outcome: String,
  val error: String?,
  /** Il contesto a fine risposta: i token (veri se [contextMeasured]) e la finestra; null se la finestra non si sa. */
  val contextTokens: Int?,
  val contextWindow: Int?,
  /**
   * Tutti i modelli che hanno risposto, nell'ordine in cui l'hanno fatto (engine 1.29.0): con un
   * cambio di servizio [routerModel]/[chatModel]/[deepModel] tengono solo l'ultimo per livello,
   * qui si legge "Gemini pro, poi la chat di OpenRouter". Vuoto per le righe salvate prima.
   */
  val models: List<RunModel> = emptyList(),
  /**
   * I cambi di servizio della domanda (engine 2.8.0), per la riga "Ha risposto Gemini: Groq era al
   * limite". Vuoto quando ha risposto il primo, e per le righe salvate prima.
   */
  val switches: List<ProviderSwitch> = emptyList(),
  /** Il dettaglio di un fallimento, per il foglio "Dettagli": chi, con che codice, cosa ha detto. */
  val failure: FailureDetail? = null,
  val imageInterpretations: List<RunImageInterpretation> = emptyList(),
  /**
   * I token di [contextTokens] li ha contati il servizio (true) o sono la stima (false). Null per le righe salvate prima
   * che l'anello contasse tutto: la loro stima non vale, e la chat la rifa'.
   */
  val contextMeasured: Boolean? = null,
  /** Il modello di cui [contextWindow] e' la finestra: dietro un router, quello che ha risposto. */
  val contextModel: String? = null,
  /**
   * F12.pampai.6b2, giro 1 di correzioni (nota 7) · I servizi al **limite del giorno** nei tentativi falliti senza testo che
   * N-15 ha tolto dopo questa risposta ([ConversationsRepository.dropEmptyFailedSiblings]): con loro se ne andavano le loro
   * corse, e «Usa ‹servizio›» tornava a proporre un servizio che per oggi non risponde. Vuoto di solito.
   */
  val dayLimitedBefore: List<ProviderId> = emptyList(),
  /**
   * F12.pampai.7a (B7, P-41) · Le fonti sotto la risposta (pagine web, app apribili, il luogo della cartolina), gia'
   * ricontrollate alla lettura. Vuote per le righe salvate prima, per le domande delle altre app e (app e luogo) da bloccato.
   */
  val sources: AnswerSourceSet = AnswerSourceSet.EMPTY,
) {
  val totalTokens: Int? get() = if (promptTokens == null && completionTokens == null) null else (promptTokens ?: 0) + (completionTokens ?: 0)
  val durationMillis: Long? get() = finishedAtMillis?.let { it - startedAtMillis }
}

/** Un modello che ha risposto in un passaggio: quale servizio, a quale livello, quale modello. */
/** An actual image-to-text conversion; cache reuse is provenance, not a new helper request. */
data class RunImageInterpretation(val provider: ProviderId, val model: String, val cached: Boolean)

data class RunModel(val provider: ProviderId, val tier: ModelTier, val model: String)

/**
 * Perche' una domanda e' fallita, detto dal servizio: il codice HTTP e il suo messaggio (corto, gia'
 * ripulito dalle chiavi dall'engine). "Il servizio ha risposto con un errore" da solo non dice a
 * nessuno cosa fare; questo si', a chi lo va a cercare.
 */
data class FailureDetail(
  val provider: ProviderId?,
  val reason: SwitchReason?,
  val httpCode: Int?,
  val message: String?,
  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 3) · L'istante (ms dell'orologio di parete) in cui il servizio ha detto
   * che le domande tornano: l'ora del fallimento piu' l'attesa che ha dato. Null se non l'ha detta, e per le righe salvate
   * prima. Con lui la frase del limite del giorno dice lo stesso tempo da viva e salvata.
   */
  val retryAtMillis: Long? = null,
)

data class Totals(val conversations: Int, val runs: Int, val tokens: Long, val costUsd: Double)

/** Un passaggio trovato cercando nella cronologia. */
/**
 * Un passaggio trovato. Ritocchi .6a: [snippetHighlights] sono gli intervalli (inclusivi) delle parole trovate dentro
 * [snippet], dati da `engine-search`, per l'evidenza nel cassetto.
 */
data class SearchHit(
  val conversationId: Long,
  val conversationTitle: String,
  val messageId: Long,
  val role: MessageRole,
  val snippet: String,
  val atMillis: Long,
  val snippetHighlights: List<IntRange> = emptyList(),
  /** F12.pampai.6b2-bis (§ 6.8) · Il ramo, dalla riga della conversazione che la ricerca rilegge gia': il segno nel cassetto. */
  val forkedFromId: Long? = null,
  val forkedFromTitle: String? = null,
) {
  val isBranch: Boolean get() = forkedFromTitle != null
}

/** F12.pampai.6b2-bis (§ 6.2) · Com'e' andata «Nuova chat da qui» ([ConversationsRepository.copyBranch]). */
sealed interface CopyResult {
  /** La copia [conversationId]; [missingAttachments] allegati non c'erano piu' (il file sparito o illeggibile). */
  data class Copied(val conversationId: Long, val missingAttachments: Int) : CopyResult

  /** Niente copia: nessuna riga e nessun file nuovo restano. */
  data class Failed(val reason: CopyFailure) : CopyResult
}

/** F12.pampai.6b2-bis (§ 6.7) · Perche' la copia non c'e': lo spazio (la sua frase), o tutto il resto. */
enum class CopyFailure { SPACE, COPY }

/**
 * F12.pampai.6b2-bis (§ 6.2) · I file di «Nuova chat da qui»: lo spazio libero e la copia di un file. Le prove li cambiano
 * (il disco pieno a meta').
 */
internal interface BranchFiles {
  fun usableSpace(dir: File): Long

  /**
   * Copia [from] in [to]. **Falso** se [from] non c'e' o non si apre: l'allegato si salta e si conta. Un errore di scrittura
   * (il disco pieno a meta') **lancia**: la copia intera si ferma.
   */
  fun copy(from: File, to: File): Boolean

  object Disk : BranchFiles {
    override fun usableSpace(dir: File): Long = dir.usableSpace

    override fun copy(from: File, to: File): Boolean {
      val input = try {
        java.io.FileInputStream(from)
      } catch (e: java.io.IOException) {
        return false
      } catch (e: SecurityException) {
        return false
      }
      input.use { source -> java.io.FileOutputStream(to).use { target -> source.copyTo(target) } }
      return true
    }
  }
}

@Serializable
private data class ChipJson(val id: String, val value: String? = null)

@Serializable
private data class TraceJson(val name: String, val millis: Long, val ok: Boolean, val chars: Int, val args: String = "", val preview: String = "", val app: String? = null, val outcome: String? = null, val started: Boolean = true)

private fun PampaiToolTrace.toJson() = TraceJson(name, millis, ok, chars, args, preview, app, outcome?.name, started)

@Serializable
private data class RunModelJson(val provider: String, val tier: String, val model: String)

/**
 * Cosa sta nella colonna `groupsJson` di un passaggio: i gruppi, e dall'engine 1.29.0 anche i
 * modelli usati in ordine. Un oggetto in quella colonna, e non una colonna nuova, perche' non vale
 * una migrazione di Room: le righe vecchie (una lista di stringhe) si leggono come prima.
 */
@Serializable
private data class ResearchCheckpointJson(val questionId: Long, val jobId: String)

@Serializable
private data class GroupsJson(
  val groups: List<String> = emptyList(),
  val models: List<RunModelJson> = emptyList(),
  val switches: List<SwitchJson> = emptyList(),
  val failure: FailureJson? = null,
  val imageInterpretations: List<ImageInterpretationJson> = emptyList(),
  val researchCheckpoint: ResearchCheckpointJson? = null,
  /** Il contatore del contesto: se i token li ha contati il servizio, e di quale modello e' la finestra. */
  val context: ContextJson? = null,
  /** Facoltativo (giro 1 di correzioni, nota 7): [Run.dayLimitedBefore], gli id dei servizi. */
  val dayLimitedBefore: List<String> = emptyList(),
  /**
   * F12.pampai.7a (B7, P-41) · Le fonti della risposta: pagine web ([WebSource]), app apribili ([AppSourceRef]) e al piu' un
   * luogo ([PlacePin]). Facoltative (le righe vecchie non le hanno) e lette voce per voce: una voce rovinata si perde da
   * sola, mai la riga. Nessuna colonna nuova: Room resta alla v15.
   */
  val webSources: List<kotlinx.serialization.json.JsonElement> = emptyList(),
  val appSources: List<kotlinx.serialization.json.JsonElement> = emptyList(),
  val place: kotlinx.serialization.json.JsonElement? = null,
  /** Facoltativo: un turno fermato o fallito che non era riservato ([ConversationsRepository.addFailedRun]). */
  val interrupted: InterruptedJson? = null,
  /** Facoltativo: la prova di un comando rapido riconosciuto a frase intera e riuscito ([UtilityChats]). */
  val quick: Boolean? = null,
)

/** [othersSource]: il turno interrotto aveva letto messaggi di altri («una mail», «le notifiche»); [readSource]: qualunque lettura. */
@Serializable
private data class InterruptedJson(val othersSource: String? = null, val readSource: String? = null)

/**
 * Un turno fermato o fallito **non riservato**: la sua domanda puo' tornare al modello anche se restava solo un'azione
 * fatta, senza testo. [othersSource] tiene la fonte dei messaggi di altri letti prima di fermarsi (DC-18, N1); [readSource]
 * quella dell'ultima lettura, qualunque fosse.
 */
data class InterruptedTurn(val othersSource: String? = null, val readSource: String? = othersSource)

/** Che cosa avevano letto i turni di un cammino che il modello ha ancora in vista ([ConversationsRepository.earlierReadings]). */
class EarlierReadings(
  /** Gli strumenti dei passaggi, nell'ordine: nomi, app, com'e' andata. */
  val tools: List<PampaiToolTrace> = emptyList(),
  /** Le pagine web fonti delle risposte. */
  val addresses: List<String> = emptyList(),
  /** Le fonti dei turni interrotti ([InterruptedTurn]), dalla piu' recente: dei loro strumenti non resta altro. */
  val interruptedOthers: String? = null,
  val interruptedSources: List<String> = emptyList(),
  /** Vero se una di quelle domande era un testo condiviso e non confermato. */
  val shared: Boolean = false,
)

@Serializable
private data class ContextJson(val measured: Boolean, val model: String? = null)

@Serializable
private data class ImageInterpretationJson(val provider: String, val model: String, val cached: Boolean)

@Serializable
private data class SwitchJson(val from: String, val to: String, val reason: String)

@Serializable
private data class FailureJson(
  val provider: String? = null,
  val reason: String? = null,
  val httpCode: Int? = null,
  val message: String? = null,
  /** Facoltativo (JSON dentro `groupsJson`, nessun cambio dello schema di Room): [FailureDetail.retryAtMillis]. */
  val retryAtMillis: Long? = null,
)

/** Un allegato gia' scritto su disco, in attesa della sua riga: i file si scrivono fuori dalla transazione. */
private class StagedFile(val kind: AttachmentKind, val mime: String, val name: String, val path: String, val bytes: Long)

/**
 * Le conversazioni su disco: una riga per conversazione, una per messaggio, una per allegato,
 * una per scambio con la sua telemetria. Il traffico dei tool non si salva (si ricostruisce solo
 * la coppia domanda/risposta, con gli allegati dell'ultima); i gruppi aperti si', perche' con il
 * catalogo gerarchico valgono per tutta la conversazione.
 *
 * I messaggi sono un albero ([MessageTree]): chi osserva una conversazione vede il cammino attivo,
 * con le versioni di ogni messaggio; le operazioni che lo cambiano stanno ciascuna in una
 * transazione, cosi' un processo ucciso a meta' non lascia rami senza radice.
 */
@Singleton
class ConversationsRepository internal constructor(
  private val context: Context,
  private val conversationDao: ConversationDao,
  private val messageDao: MessageDao,
  private val attachmentDao: AttachmentDao,
  private val runDao: RunDao,
  private val json: Json,
  private val db: PampaiDatabase,
  /**
   * F12.pampai.6a · La ricerca (`engine-search`, derivata da Room): pigra, si chiede solo quando serve (una ricerca o una
   * scrittura da segnare), mai costruendo il repository.
   */
  private val searchEngine: () -> PampaiSearchEngine,
) {
  /** Hilt: la ricerca vera (`FluidSearchIndex`, legata da `:feature-assistant`), dietro [dagger.Lazy]. */
  @Inject constructor(
    @ApplicationContext context: Context,
    conversationDao: ConversationDao,
    messageDao: MessageDao,
    attachmentDao: AttachmentDao,
    runDao: RunDao,
    json: Json,
    db: PampaiDatabase,
    search: dagger.Lazy<PampaiSearchEngine>,
  ) : this(context, conversationDao, messageDao, attachmentDao, runDao, json, db, { search.get() })

  /**
   * Senza Hilt (le prove che costruiscono il repository a mano): la ricerca in memoria, pura Kotlin
   * ([PampaiSearchIndex.inMemory]), derivata dallo stesso database alla prima ricerca.
   */
  constructor(
    context: Context,
    conversationDao: ConversationDao,
    messageDao: MessageDao,
    attachmentDao: AttachmentDao,
    runDao: RunDao,
    json: Json,
    db: PampaiDatabase,
  ) : this(context, conversationDao, messageDao, attachmentDao, runDao, json, db, inMemorySearch(db))

  private val shareProvenance = SharedMessageProvenance(context)

  /** F12.pampai.6b2-bis (§ 6.2) · Lo spazio e la copia dei file di [copyBranch]: le prove li cambiano. */
  @Volatile internal var branchFiles: BranchFiles = BranchFiles.Disk

  /** F12.pampai.6b2-bis (§ 6.4) · Il segno della condivisione su una domanda copiata: le prove lo fanno fallire. */
  @Volatile internal var markShared: (Long, Long) -> Boolean = { conversation, question -> shareProvenance.markShared(conversation, question) }

  /** Per le prove (§ 9.5.10): dentro la transazione di [copyBranch], dopo le righe; un errore qui la riporta indietro. */
  @Volatile internal var beforeCopyCommit: (() -> Unit)? = null

  /** Per le prove (giro 2, nota 2 della verifica 3): appena dopo il commit di [copyBranch], prima dei segni della condivisione. */
  @Volatile internal var afterCopyCommit: (() -> Unit)? = null

  /** F12.pampai.6b2 (§ 2.5, I5) · I file della chat condivisa: si cancellano subito con la loro chat. */
  private val shareFiles = dev.pampa.pampai.core.assistant.chat.ChatShareFiles(context)

  /** 2.0.2 (engine E-333) · Le mappe guardate e la cache: le prove lo cambiano. */
  @Volatile internal var leftovers = dev.pampa.pampai.core.assistant.chat.ChatLeftovers(context)

  private val cleanupNoticeFlow = MutableStateFlow<String?>(null)

  /** 2.0.2 · Quello che «Elimina tutto» non e' riuscito a togliere, da dire una volta nella chat ([cleanupNoticeShown]). */
  val cleanupNotice: StateFlow<String?> = cleanupNoticeFlow

  fun cleanupNoticeShown() {
    cleanupNoticeFlow.value = null
  }

  /** La ricerca, per chi la usa dal repository (lo strumento `conversazioni_cerca`, il cassetto). */
  val search: PampaiSearchEngine get() = searchEngine()

  /**
   * Segna una scrittura nell'indice: si accoda e torna subito (anche dentro una transazione), e un indice che non
   * risponde non ferma mai la scrittura in Room, che e' la verita'.
   */
  private suspend fun index(block: suspend PampaiSearchEngine.() -> Unit) {
    try {
      searchEngine().block()
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (ignored: Exception) {
      // L'indice si riallinea alla prossima sincronizzazione; ogni risultato si ricontrolla su Room.
    }
  }

  /**
   * La cronologia: senza le temporanee e senza le chat «solo comandi rapidi» ([UtilityChats]). La query legge anche
   * messaggi e passaggi (una chat utility diventa sostanziale con un turno nuovo), quindi si ripete mentre una risposta
   * scorre: chi raccoglie vede solo le liste che cambiano davvero.
   */
  fun observeConversations(): Flow<List<Conversation>> =
    conversationDao.observeAll().map { list -> list.map { it.toModel() } }.distinctUntilChanged()

  fun observeConversation(id: Long): Flow<Conversation?> = conversationDao.observe(id).map { it?.toModel() }

  /**
   * Il cammino attivo della conversazione, dalla prima domanda alla foglia scelta, con la versione
   * di ogni messaggio. E' cio' che si mostra: gli altri rami esistono, e si raggiungono con le
   * frecce ([selectVersion]).
   */
  fun observeMessages(conversationId: Long): Flow<List<Message>> =
    combine(
      messageDao.observeByConversation(conversationId),
      attachmentDao.observeByConversation(conversationId),
      // Solo la foglia: la riga della conversazione cambia a ogni passaggio (updatedAtMillis), il
      // cammino no.
      conversationDao.observe(conversationId).map { it?.activeLeafId }.distinctUntilChanged(),
      db.operations().observe(conversationId),
    ) { messages, attachments, activeLeafId, operations ->
      val byMessage = attachments.groupBy { it.messageId }
      MessageTree.path(messages, activeLeafId).map { node ->
        node.message.toModel(byMessage[node.message.id].orEmpty().map { it.toModel() }, node.version.takeIf { it.count > 1 }).copy(receipts = operations.filter { it.messageId == node.message.id || (it.isWrite && node.message.role == "ASSISTANT" && it.lineageId == node.message.parentId?.toString() && it.messageId != node.message.parentId) }.toReceipts())
      }
    }

  /** Le ricevute di un messaggio. Un tentativo rifiutato prima di fare qualunque cosa non e' un'operazione: resta nel registro, per il modello. */
  private fun List<OperationEntity>.toReceipts() = map { it.toReceipt() }.filterNot { it.result.refusedArguments }

  /** L'ultimo passaggio di una risposta: quello che l'anello del contesto rilegge riaprendo la chat. */
  suspend fun runFor(conversationId: Long, messageId: Long): Run? =
    runDao.listByConversation(conversationId).filter { it.messageId == messageId && it.outcome != "research_checkpoint" }.maxByOrNull { it.id }?.toModel()

  fun observeRuns(conversationId: Long): Flow<List<Run>> = runDao.observeByConversation(conversationId).map { list -> list.filter { it.outcome != "research_checkpoint" }.map { it.toModel() } }

  fun observeTotals(): Flow<Totals> = combine(conversationDao.observeCount(), runDao.observeCount(), runDao.observeTotalTokens(), runDao.observeTotalCost()) { c, r, t, cost ->
    Totals(c, r, t, cost)
  }

  suspend fun conversation(id: Long): Conversation? = conversationDao.get(id)?.toModel()

  /** F12.pampai.6b1 (§ 5.2) · Quante risposte riuscite ha dato Aria (fuori dalle chat temporanee). */
  suspend fun answeredCount(): Int = messageDao.countAnswers(MessageRole.ASSISTANT.name, MessageStatus.DONE.name)

  /** L'ultima conversazione della cronologia: mai una temporanea, mai una chat «solo comandi rapidi» ([UtilityChats]). */
  suspend fun latest(): Conversation? = conversationDao.latest()?.toModel()

  /** Vero se la conversazione e' «solo comandi rapidi» ([UtilityChats.UTILITY_ONLY]): fuori dalla cronologia e dal titolo. */
  suspend fun isUtilityOnly(conversationId: Long): Boolean = conversationDao.isUtilityOnly(conversationId)

  /** Gli id delle chat «solo comandi rapidi» ([UtilityChats]): non sono nella lista, ma la ricerca le trova. */
  fun observeUtilityChatIds(): Flow<List<Long>> = conversationDao.observeUtilityIds().distinctUntilChanged()

  /** [observeUtilityChatIds] adesso: per chi deve dimenticarle dalla memoria. */
  suspend fun utilityChatIds(): List<Long> = observeUtilityChatIds().first()

  /** Tutte le chat che ci sono adesso, anche temporanee e «Dalle app»: per cancellare solo quelle di un certo momento. */
  suspend fun allIds(): Set<Long> = conversationDao.allIds().toSet()

  suspend fun createConversation(title: String, nowMillis: Long, source: String = "app", temporary: Boolean = false): Long =
    conversationDao.insert(ConversationEntity(title = title.take(80), createdAtMillis = nowMillis, updatedAtMillis = nowMillis, source = source, temporary = temporary))

  /** Un messaggio solo, con i suoi allegati: la domanda di una risposta da rigenerare, per esempio. */
  suspend fun message(id: Long): Message? {
    val entity = messageDao.get(id) ?: return null
    return entity.toModel(attachmentDao.listByMessage(id).map { it.toModel() }, null).copy(receipts = db.operations().forMessage(id).toReceipts())
  }

  /** La foglia su cui finisce il cammino attivo (quella a cui si attacchera' la prossima domanda). */
  suspend fun activeLeaf(conversationId: Long): Long? {
    val conversation = conversationDao.get(conversationId) ?: return null
    return MessageTree.leafOf(messageDao.listByConversation(conversationId), conversation.activeLeafId)
  }

  /**
   * F12.pampai.3 (C8): vero se il messaggio [messageId] esiste ancora ed e' sul ramo attivo della conversazione
   * [conversationId]. Il dopo-turno della memoria non scrive niente per un messaggio cancellato, modificato,
   * rigenerato o lasciato su un altro ramo.
   */
  suspend fun isOnActivePath(conversationId: Long, messageId: Long): Boolean = db.withTransaction {
    val conversation = conversationDao.get(conversationId) ?: return@withTransaction false
    val all = messageDao.listByConversation(conversationId)
    MessageTree.path(all, conversation.activeLeafId).any { it.message.id == messageId }
  }

  /** Gli allegati di un messaggio riletti dal disco, pronti per il modello; quelli spariti si saltano. */
  suspend fun pendingAttachmentsOf(messageId: Long): List<PendingAttachment> {
    val rows = attachmentDao.listByMessage(messageId)
    return withContext(Dispatchers.IO) {
      rows.mapNotNull { row ->
        val kind = AttachmentKind.entries.firstOrNull { it.name == row.kind } ?: AttachmentKind.DOCUMENT
        runCatching { PendingAttachment(kind, row.mime, row.name, File(row.path).readBytes()) }.getOrNull()
      }
    }
  }

  /**
   * Una domanda che parte: scrive in una transazione sola la domanda (se c'e'), i suoi allegati, la
   * risposta in attesa e la foglia attiva, che diventa la risposta nuova.
   *
   * - [Anchor.Continue]: la domanda si attacca alla foglia del cammino che si sta guardando.
   * - [Anchor.Edit]: la domanda nuova e' sorella di quella sostituita (stesso padre). Si ricopiano
   *   gli allegati della domanda di prima, file compresi, e [attachments] si aggiunge: una riga, un
   *   file, e cancellare un ramo non tocca mai i file di un altro.
   * - [Anchor.Regenerate]: nessuna domanda nuova; la risposta e' sorella di quella sostituita. Un
   *   id di una domanda (una domanda rimasta senza risposta) vale come "rispondi di nuovo a questa".
   *
   * @throws IllegalArgumentException se la conversazione o il messaggio sostituito non ci sono.
   */
  suspend fun startTurn(conversationId: Long, anchor: Anchor, question: String, mode: AskMode, attachments: List<PendingAttachment>, now: Long): Turn {
    // I file prima della transazione: scrivere su disco la dentro terrebbe fermo il database.
    val staged = when (anchor) {
      Anchor.Continue -> stage(attachments, now)
      is Anchor.Edit -> stage(attachments, now).let { added -> copyAttachments(anchor.replacing, now) + added }
      is Anchor.Regenerate -> emptyList()
    }
    return try {
      db.withTransaction {
        val conversation = conversationDao.get(conversationId) ?: throw IllegalArgumentException("conversazione $conversationId inesistente")
        val all = messageDao.listByConversation(conversationId)
        val shownLeaf = MessageTree.leafOf(all, conversation.activeLeafId)
        val known = all.associateBy { it.id }
        val userId: Long?
        val questionId: Long
        val historyLeafId: Long?
        when (anchor) {
          Anchor.Continue -> {
            historyLeafId = shownLeaf
            userId = messageDao.insert(userMessage(conversationId, question, mode, now, parentId = shownLeaf))
            questionId = userId
          }
          is Anchor.Edit -> {
            val replaced = known[anchor.replacing]?.takeIf { it.role == MessageRole.USER.name }
              ?: throw IllegalArgumentException("domanda ${anchor.replacing} inesistente")
            // Un padre sparito vale come radice, come per MessageTree.
            historyLeafId = replaced.parentId?.takeIf { it in known }
            userId = messageDao.insert(userMessage(conversationId, question, mode, now, parentId = replaced.parentId))
            questionId = userId
          }
          is Anchor.Regenerate -> {
            val replaced = known[anchor.replacing] ?: throw IllegalArgumentException("messaggio ${anchor.replacing} inesistente")
            val asked = if (replaced.role == MessageRole.USER.name) replaced else replaced.parentId?.let { known[it] }
            if (asked == null || asked.role != MessageRole.USER.name) throw IllegalArgumentException("risposta ${anchor.replacing} senza domanda")
            historyLeafId = asked.parentId?.takeIf { it in known }
            userId = null
            questionId = asked.id
          }
        }
        if (userId != null) {
          staged.forEach { attachmentDao.insert(AttachmentEntity(messageId = userId, kind = it.kind.name, mime = it.mime, name = it.name, path = it.path, bytes = it.bytes)) }
        }
        val assistantId = messageDao.insert(
          MessageEntity(
            conversationId = conversationId, role = MessageRole.ASSISTANT.name, text = "", status = MessageStatus.PENDING.name,
            createdAtMillis = now + 1, parentId = questionId, selectedAtMillis = now,
          ),
        )
        conversationDao.setActiveLeaf(conversationId, assistantId)
        Turn(userId, assistantId, questionId, shownLeaf, conversationId, historyLeafId)
      }
    } catch (e: Throwable) {
      // Le righe non ci sono (la transazione e' tornata indietro): nemmeno i file devono restare.
      withContext(NonCancellable + Dispatchers.IO) { staged.forEach { runCatching { File(it.path).delete() } } }
      throw e
    }.also { turn ->
      // Fuori dal `catch`: qui le righe ci sono, e i loro file restano.
      turn.userId?.let { id -> index { indexMessage(id) } }
    }
  }

  /**
   * Le frecce delle versioni: si passa al ramo di [siblingId], aprendo la sua foglia scelta per
   * ultima (il punto in cui lo si era lasciato). Quella foglia diventa la piu' fresca.
   */
  suspend fun selectVersion(conversationId: Long, siblingId: Long, now: Long = System.currentTimeMillis()) {
    db.withTransaction {
      val all = messageDao.listByConversation(conversationId)
      if (all.none { it.id == siblingId }) return@withTransaction
      val leaf = MessageTree.bestLeaf(all, siblingId) ?: return@withTransaction
      conversationDao.setActiveLeaf(conversationId, leaf)
      messageDao.setSelectedAt(leaf, now)
    }
  }

  /**
   * Un risultato della ricerca nel cassetto: il ramo che contiene [messageId] diventa quello
   * mostrato, cosi' aprendo la conversazione il passaggio trovato c'e'.
   *
   * @return la conversazione del messaggio, o null se il messaggio non c'e' piu'.
   */
  suspend fun activateMessage(messageId: Long, now: Long = System.currentTimeMillis()): Long? = db.withTransaction {
    val message = messageDao.get(messageId) ?: return@withTransaction null
    val all = messageDao.listByConversation(message.conversationId)
    val leaf = MessageTree.bestLeaf(all, messageId) ?: return@withTransaction message.conversationId
    conversationDao.setActiveLeaf(message.conversationId, leaf)
    messageDao.setSelectedAt(leaf, now)
    message.conversationId
  }

  /**
   * La risposta nuova di «Rigenera» fermata prima di dire qualcosa: se ne va (con passaggi e letture) e si torna a quella di
   * prima. **Mai una riga scritta dalla persona**: una domanda nuova o modificata resta nella chat con la sua risposta fermata.
   * Una risposta che ha gia' del testo resta: e' una versione vera, anche se a meta'.
   * @return true se eliminata o gia' assente; false se conservata, con una domanda, del testo o prove di scrittura.
   */
  suspend fun discardVersion(turn: Turn): Boolean {
    var removed: List<Long> = emptyList()
    val (discarded, files) = db.withTransaction {
      val all = messageDao.listByConversation(turn.conversationId)
      val answer = all.firstOrNull { it.id == turn.assistantId } ?: return@withTransaction true to emptyList<String>()
      if (turn.userId != null || answer.text.isNotBlank() || answer.status == MessageStatus.DONE.name) return@withTransaction false to emptyList<String>()
      val ids = MessageTree.subtree(all, turn.assistantId).toList()
      val byId = all.associateBy { it.id }
      if (ids.any { byId[it]?.role == MessageRole.USER.name }) return@withTransaction false to emptyList<String>()
      // Reservation or persisted memory/personality cards (B2) are evidence even before any text was emitted.
      val hasEvidence = ids.any { id ->
        db.operations().forMessage(id).any { it.isWrite } || byId[id]?.hasPersistedNotices() == true
      }
      if (hasEvidence) {
        messageDao.cancel(turn.assistantId, null, MessageStatus.CANCELLED.name)
        return@withTransaction false to emptyList<String>()
      }
      val paths = attachmentDao.listByMessages(ids).map { it.path }
      db.operations().deleteMessages(ids)
      attachmentDao.deleteByMessages(ids)
      runDao.deleteByMessages(ids)
      // F12.pampai.2a: la storia lunga della versione buttata, esplicita (oltre alla cascata).
      db.exchangeRecords().deleteByMessages(ids)
      db.branchSummaries().deleteByMessages(ids)
      messageDao.deleteByIds(ids)
      removed = ids
      val back = turn.previousLeafId?.takeIf { previous -> previous !in ids && all.any { it.id == previous } }
      conversationDao.setActiveLeaf(turn.conversationId, back)
      true to paths
    }
    // F12.pampai.6a: la versione buttata esce subito dall'indice.
    if (discarded && removed.isNotEmpty()) index { removeMessages(turn.conversationId, removed) }
    deleteFiles(files)
    return discarded
  }

  /**
   * F12.pampai.6b2 (N-15 del collaudo del giro 3) · «Riprova» (o il riprovo da solo) e' andato bene: i tentativi falliti o
   * fermati **senza testo** della stessa domanda non sono versioni, e se ne vanno, cosi' la risposta non si mostra «2/2».
   * Restano un tentativo con del testo (e' una versione vera, anche se a meta'), uno con una scrittura nel registro (la prova
   * che un'azione forse c'e' stata) e uno con un seguito (una domanda attaccata sotto). Come [discardVersion], insieme ai suoi
   * passaggi, alle letture e alla storia lunga.
   *
   * Giro 1 di correzioni (nota 7 della verifica della logica):
   * - come [discardVersion], anche i **file** degli allegati dei tentativi tolti, non solo le loro righe;
   * - il **limite del giorno** di un tentativo tolto non si perde: i suoi servizi passano a [Run.dayLimitedBefore] della
   *   corsa della risposta riuscita (una chiave in piu' nel JSON di `groupsJson`, nessuno schema nuovo), dove li legge
   *   «Usa ‹servizio›» (`ChatViewModel.limitedProviders`). Senza una corsa della risposta (non succede dal motore) restano
   *   persi, come prima.
   *
   * @return gli id tolti.
   */
  suspend fun dropEmptyFailedSiblings(conversationId: Long, answerId: Long): List<Long> {
    var paths: List<String> = emptyList()
    val removed = db.withTransaction {
      val all = messageDao.listByConversation(conversationId)
      val answer = all.firstOrNull { it.id == answerId } ?: return@withTransaction emptyList()
      if (answer.role != MessageRole.ASSISTANT.name || answer.status != MessageStatus.DONE.name) return@withTransaction emptyList()
      val question = answer.parentId ?: return@withTransaction emptyList()
      val parents = all.mapNotNullTo(HashSet()) { it.parentId }
      val empty = setOf(MessageStatus.FAILED.name, MessageStatus.CANCELLED.name)
      val dropped = all.filter {
        it.id != answerId && it.parentId == question && it.role == MessageRole.ASSISTANT.name &&
          it.status in empty && it.text.isBlank() && it.id !in parents && !it.hasPersistedNotices()
      }.filter { message -> db.operations().forMessage(message.id).none { it.isWrite } }
      val ids = dropped.map { it.id }
      if (ids.isEmpty()) return@withTransaction emptyList()
      keepDayLimits(conversationId, answerId, dropped)
      paths = attachmentDao.listByMessages(ids).map { it.path }
      db.operations().deleteMessages(ids)
      attachmentDao.deleteByMessages(ids)
      runDao.deleteByMessages(ids)
      db.exchangeRecords().deleteByMessages(ids)
      db.branchSummaries().deleteByMessages(ids)
      messageDao.deleteByIds(ids)
      ids
    }
    if (removed.isNotEmpty()) index { removeMessages(conversationId, removed) }
    deleteFiles(paths)
    return removed
  }

  /** F12.pampai.20a (B2) · Card persistite (ricordo o personalità) su un messaggio: prova da conservare, come `isWrite`. */
  private fun MessageEntity.hasPersistedNotices(): Boolean {
    val raw = memoryNoticesJson?.trim() ?: return false
    return raw.isNotEmpty() && raw != "[]"
  }

  /**
   * Giro 1 di correzioni (nota 7) · I servizi al limite del giorno dei tentativi [dropped] (come li classifica la chat:
   * `AriaFailures.classify` sul tipo del fallimento e sul dettaglio della corsa) vanno nella corsa piu' recente della
   * risposta [answerId], insieme a quelli che aveva gia'. Dentro la transazione di [dropEmptyFailedSiblings].
   */
  private suspend fun keepDayLimits(conversationId: Long, answerId: Long, dropped: List<MessageEntity>) {
    val runs = runDao.listByConversation(conversationId)
    val kinds = dropped.associate { it.id to it.failureKind }
    val limited = runs.filter { it.messageId in kinds.keys }.mapNotNull { entity ->
      val kind = kinds[entity.messageId]?.let { name -> FailureKind.entries.firstOrNull { it.name == name } } ?: return@mapNotNull null
      val run = entity.toModel()
      val provider = run.failure?.provider ?: run.provider ?: return@mapNotNull null
      provider.takeIf { dev.pampa.pampai.core.assistant.chat.AriaFailures.classify(kind, run.failure, provider).case == dev.pampa.pampai.core.assistant.chat.AriaFailureCase.LIMIT_DAY }
    }
    if (limited.isEmpty()) return
    val target = runs.filter { it.messageId == answerId }.maxByOrNull { it.id } ?: return
    val stored = target.groupsJson?.let { decodeGroups(it) } ?: GroupsJson()
    val merged = (stored.dayLimitedBefore + limited.map { it.id }).distinct()
    runDao.updateGroups(target.id, json.encodeToString(stored.copy(dayLimitedBefore = merged)))
  }

  /**
   * F12.pampai.6b2 (§ 5.3) · Il testo della risposta [answerId] da riscrivere con una variante di «Rigenera ▾»: il testo
   * salvato in Room (mai quello della UI). Null per una risposta che non e' finita bene, per un turno privato o di ricerca
   * ([PRIVATE_OUTCOMES]) e per uno scambio col sigillo delle domande non fidate (`ExchangeRecordEntity.fence`): li' va solo
   * la riga della variante.
   */
  suspend fun rewriteSourceOf(conversationId: Long, answerId: Long): String? {
    val answer = messageDao.get(answerId) ?: return null
    if (answer.conversationId != conversationId || answer.role != MessageRole.ASSISTANT.name) return null
    if (answer.status != MessageStatus.DONE.name || answer.text.isBlank()) return null
    if (runDao.listByConversation(conversationId).any { it.messageId == answerId && it.outcome in PRIVATE_OUTCOMES }) return null
    if (db.exchangeRecords().listByMessages(listOf(answerId)).any { it.fence != null }) return null
    return answer.text
  }

  /** Read text/arguments are staged in memory until the enclosing turn privacy transaction accepts them.
   * Writes continue to reserve and settle immediately through OperationLedger. */
  internal suspend fun acceptRead(conversationId: Long, lineage: String, messageId: Long, attempt: String,
    call: dev.antigravity.fluidengine.ai.provider.ToolCall, execution: dev.antigravity.fluidengine.ai.tools.ToolExecution,
    output: dev.antigravity.fluidengine.ai.tools.ToolOutput, now: Long) {
    val result = output.result ?: dev.antigravity.fluidengine.ai.tools.ToolResultDetails(ToolOutcome.ACCEPTED)
    db.operations().reserve(OperationEntity(execution.operationId, conversationId, lineage, messageId, attempt,
      execution.operationId, call.name, call.arguments.toString(), false, result.outcome.name, now, now))
    db.operations().finish(execution.operationId, result.outcome.name, output.text,
      dev.pampa.pampai.core.assistant.receipts.ReceiptCodec.encode(result).toString(), now)
  }

  /** The actual research/chat boundary. No private answer can commit without its replay classification. */
  suspend fun acceptResearch(turn: Turn, answer: dev.pampa.pampai.core.assistant.research.ResearchAnswer,
    startedAt: Long, finishedAt: Long) {
    val acceptance = requireNotNull(answer.acceptance) { "ACCEPTANCE_DESCRIPTOR_MISSING" }
    acceptance.commit {
      val c = conversationDao.get(turn.conversationId) ?: error("CONVERSATION_MISSING")
      val m = messageDao.get(turn.assistantId) ?: error("TURN_MISSING")
      val question = messageDao.get(turn.questionId) ?: error("QUESTION_MISSING")
      check(question.conversationId == c.id && question.role == MessageRole.USER.name &&
        question.text == acceptance.descriptor.objective &&
        acceptance.descriptor.policyKey == dev.pampa.pampai.core.assistant.research.digest(answer.policy.toString())) { "RESEARCH_BINDING_MISMATCH" }
      check(c.activeLeafId == turn.assistantId && m.role == MessageRole.ASSISTANT.name &&
        m.conversationId == c.id && m.parentId == turn.questionId &&
        m.status in setOf(MessageStatus.PENDING.name, MessageStatus.STREAMING.name)) { "TURN_SCOPE_MISMATCH" }
      check(acceptance.descriptor.conversationId == c.id || (c.temporary && acceptance.descriptor.conversationId == null)) { "CONVERSATION_SCOPE_MISMATCH" }
      complete(turn.assistantId, answer.text, emptyList())
      addFailedRun(c.id, turn.assistantId, startedAt, finishedAt, dev.pampa.pampai.core.assistant.runtime.RESEARCH_OUTCOME, null)
      touch(c.id, finishedAt, answer.policy.identity.provider)
    }
  }

  suspend fun recordDispatch(row: DispatchAuditEntity) { db.dispatches().insert(row) }

  suspend fun updatePartial(messageId: Long, text: String) =
    messageDao.updatePartial(messageId, text, MessageStatus.STREAMING.name, listOf(MessageStatus.PENDING.name, MessageStatus.STREAMING.name))

  /** La risposta conclusa. F12.pampai.6b3 (§ 3.4) · I [followUps] vanno nello stesso JSON dei [chips], dopo di loro. */
  suspend fun complete(messageId: Long, text: String, chips: List<AnswerChip>, followUps: List<AnswerChip> = emptyList()) {
    messageDao.complete(messageId, text, json.encodeToString((chips + followUps).map { ChipJson(it.id, it.value) }), MessageStatus.DONE.name)
    // F12.pampai.6a: la risposta conclusa entra nell'indice (mai se la conversazione e' temporanea: lo decide l'indice).
    index { indexMessage(messageId) }
  }

  suspend fun fail(messageId: Long, kind: FailureKind, partial: String?) {
    messageDao.fail(messageId, partial, MessageStatus.FAILED.name, kind.name)
    index { indexMessage(messageId) }
  }

  suspend fun cancel(messageId: Long, partial: String?) {
    messageDao.cancel(messageId, partial, MessageStatus.CANCELLED.name)
    index { indexMessage(messageId) }
  }

  /** Al riavvio: una risposta rimasta aperta non e' piu' "in corso". */
  suspend fun failStale(): List<Long> {
    messageDao.failStale(MessageStatus.FAILED.name, FailureKind.UNKNOWN.name, listOf(MessageStatus.PENDING.name, MessageStatus.STREAMING.name))
    // Anche le domande accodate prima della .6d potevano lasciare solo il titolo. Ricontrolla
    // l'assenza di messaggi dentro la transazione che cancella e restituisci gli id da dimenticare.
    return conversationDao.abandonedDraftIds().filter { id ->
      delete(id, guard = { conversationDao.isAbandonedDraft(id) })
    }
  }

  suspend fun touch(conversationId: Long, nowMillis: Long, provider: ProviderId?) = conversationDao.touch(conversationId, nowMillis, provider?.id)

  /**
   * Il titolo. Quello del modello arriva solo se non ce n'e' gia' uno (e mai a una temporanea: le
   * resta la domanda troncata). Quello scritto a mano vince sempre, anche su un titolo automatico
   * che arriva dopo: prima una rinomina fatta in fretta veniva sovrascritta dal modello.
   */
  suspend fun rename(conversationId: Long, title: String, auto: Boolean) {
    val clean = title.trim().take(80).ifEmpty { return }
    if (auto) conversationDao.renameAuto(conversationId, clean) else conversationDao.renameManual(conversationId, clean)
    // F12.pampai.6a: il titolo nuovo si cerca subito.
    index { indexConversation(conversationId) }
  }

  /** Fissata, una chat «solo comandi rapidi» entra in lista ([UtilityChats]). */
  suspend fun setPinned(conversationId: Long, pinned: Boolean) = conversationDao.setPinned(conversationId, pinned)

  /** Per l'engine: piu' scritture che la cronologia deve vedere insieme (una risposta locale e il suo passaggio). */
  internal suspend fun <T> atomically(block: suspend () -> T): T = db.withTransaction { block() }

  suspend fun setPlugin(conversationId: Long, plugin: String?) = conversationDao.setPlugin(conversationId, plugin)

  /** Manutenzione all'avvio: le tracce dei passaggi piu' vecchi di un mese si alleggeriscono. */
  suspend fun compact(nowMillis: Long) = runDao.dropOldTraces(nowMillis - TRACE_RETENTION_MILLIS)

  /** Una colonna sola: riscrivere la riga intera riportava indietro la foglia scelta nel frattempo. */
  suspend fun setLoadedGroups(conversationId: Long, groupIds: List<String>) =
    conversationDao.setLoadedGroups(conversationId, json.encodeToString(groupIds))

  /** F12.pampai.2a · Gli strumenti caricati dalla ricerca: una colonna sola, scritta solo se cambia. */
  suspend fun setLoadedTools(conversationId: Long, toolNames: List<String>) =
    conversationDao.setLoadedTools(conversationId, json.encodeToString(toolNames))

  suspend fun addRun(conversationId: Long, messageId: Long, log: AiRequestLog, finishedAtMillis: Long, outcome: String, error: String?, traces: List<PampaiToolTrace>, contextTokens: Int?, contextWindow: Int?, imageInterpretations: List<RunImageInterpretation> = emptyList(),
    contextMeasured: Boolean? = null, contextModel: String? = null, sources: AnswerSourceSet = AnswerSourceSet.EMPTY): Long =
    runDao.insertIndexed(messageId, outcome,
      RunEntity(
        conversationId = conversationId,
        messageId = messageId,
        startedAtMillis = log.startedAtMillis,
        finishedAtMillis = finishedAtMillis,
        steps = log.steps,
        provider = (log.switchedTo.lastOrNull() ?: log.provider).id,
        routerModel = log.models[ModelTier.ROUTER],
        chatModel = log.models[ModelTier.CHAT] ?: log.model,
        deepModel = log.models[ModelTier.DEEP],
        tierReached = log.tierReached.name,
        groupsJson = json.encodeToString(GroupsJson(log.groups, log.modelsUsed.map { RunModelJson(it.provider.id, it.tier.name, it.model) }, log.switches.map { it.toJson() }, imageInterpretations = imageInterpretations.map { ImageInterpretationJson(it.provider.id, it.model, it.cached) },
          context = contextMeasured?.let { ContextJson(it, contextModel) },
          webSources = sources.web.map { json.encodeToJsonElement(WebSource.serializer(), it) },
          appSources = sources.apps.map { json.encodeToJsonElement(AppSourceRef.serializer(), it) },
          place = sources.place?.let { json.encodeToJsonElement(PlacePin.serializer(), it) })),
        promptTokens = log.usage?.promptTokens,
        completionTokens = log.usage?.completionTokens,
        costUsd = log.usage?.costUsd,
        waitedSeconds = log.waitedSeconds,
        toolTracesJson = json.encodeToString(
          if (traces.isNotEmpty()) traces.map { it.toJson() }
          else log.tools.map { TraceJson(it.name, it.millis, it.ok, it.chars) },
        ),
        outcome = outcome,
        error = error,
        contextTokens = contextTokens,
        contextWindow = contextWindow,
      ),
    )

  /** F12.pampai.6a: un passaggio privato rende privati nell'indice la risposta e la sua domanda. */
  private suspend fun RunDao.insertIndexed(messageId: Long, outcome: String, entity: RunEntity): Long =
    insert(entity).also {
      if (outcome in PRIVATE_OUTCOMES) index { indexMessage(messageId) }
    }

  suspend fun addFailedRun(
    conversationId: Long,
    messageId: Long,
    startedAtMillis: Long,
    finishedAtMillis: Long,
    outcome: String,
    error: String?,
    traces: List<PampaiToolTrace> = emptyList(),
    failure: FailureDetail? = null,
    switches: List<ProviderSwitch> = emptyList(),
    imageInterpretations: List<RunImageInterpretation> = emptyList(),
    researchCheckpoint: Pair<Long, String>? = null,
    interrupted: InterruptedTurn? = null,
    /** Un comando rapido riconosciuto a frase intera e riuscito: la prova di [UtilityChats]. */
    quick: Boolean = false,
  ): Long =
    runDao.insertIndexed(messageId, outcome,
      RunEntity(
        conversationId = conversationId, messageId = messageId, startedAtMillis = startedAtMillis, finishedAtMillis = finishedAtMillis,
        steps = 0, provider = failure?.provider?.id, routerModel = null, chatModel = null, deepModel = null, tierReached = null,
        groupsJson = if (failure == null && switches.isEmpty() && imageInterpretations.isEmpty() && researchCheckpoint == null && interrupted == null && !quick) null else json.encodeToString(
          GroupsJson(
            researchCheckpoint = researchCheckpoint?.let { ResearchCheckpointJson(it.first, it.second) },
            switches = switches.map { it.toJson() },
            imageInterpretations = imageInterpretations.map { ImageInterpretationJson(it.provider.id, it.model, it.cached) },
            failure = failure?.let { FailureJson(it.provider?.id, it.reason?.name, it.httpCode, it.message, it.retryAtMillis) },
            interrupted = interrupted?.let { InterruptedJson(it.othersSource, it.readSource) },
            quick = true.takeIf { quick },
          ),
        ),
        promptTokens = null, completionTokens = null, costUsd = null, waitedSeconds = 0,
        toolTracesJson = traces.takeIf { it.isNotEmpty() }?.let { list -> json.encodeToString(list.map { it.toJson() }) },
        outcome = outcome, error = error,
      ),
    )

  /** Association is saved before acquisition, survives process death, and carries no private payload. */
  suspend fun associateResearch(turn: Turn, jobId: String, now: Long) = db.withTransaction {
    val c = conversationDao.get(turn.conversationId) ?: error("CONVERSATION_MISSING")
    check(!c.temporary) { "TEMPORARY_RESEARCH_ASSOCIATION" }
    val answer = messageDao.get(turn.assistantId) ?: error("TURN_MISSING")
    check(answer.conversationId == turn.conversationId && answer.parentId == turn.questionId) { "TURN_SCOPE_MISMATCH" }
    addFailedRun(turn.conversationId, turn.assistantId, now, now, "research_checkpoint", null,
      researchCheckpoint = turn.questionId to jobId)
  }

  /** Only an explicitly retried failed/cancelled assistant sibling may carry a checkpoint forward. */
  suspend fun researchRetry(conversationId: Long, replacing: Long, questionId: Long): String? = db.withTransaction {
    val c = conversationDao.get(conversationId) ?: return@withTransaction null
    if (c.temporary) return@withTransaction null
    val answer = messageDao.get(replacing) ?: return@withTransaction null
    check(answer.conversationId == conversationId && answer.parentId == questionId && answer.role == MessageRole.ASSISTANT.name) { "TURN_SCOPE_MISMATCH" }
    if (answer.status !in listOf(MessageStatus.FAILED.name, MessageStatus.CANCELLED.name, MessageStatus.PENDING.name, MessageStatus.STREAMING.name)) return@withTransaction null
    runDao.listByConversation(conversationId).filter { it.messageId == replacing }.sortedByDescending { it.id }
      .firstNotNullOfOrNull { row -> row.groupsJson?.let { decodeGroups(it)?.researchCheckpoint } }
      ?.also { check(it.questionId == questionId) { "TURN_SCOPE_MISMATCH" } }?.jobId
  }

  /** Read-only dispatch context; called before a draft or turn is consumed. */
  suspend fun replayContext(conversationId: Long, anchor: Anchor, supplied: List<PendingAttachment>): Pair<List<Exchange>, List<PendingAttachment>> {
    val questionId = when (anchor) {
      Anchor.Continue -> null
      is Anchor.Edit -> anchor.replacing
      is Anchor.Regenerate -> message(anchor.replacing)?.let { if (it.role == MessageRole.USER) it.id else it.parentId }
        ?: error("La domanda da rigenerare non esiste")
    }
    val current = questionId?.let { pendingAttachmentsOf(it) }.orEmpty() + if (anchor is Anchor.Regenerate) emptyList() else supplied
    // F12.pampai.2a: niente piu' tetto di 8 scambi, il ramo intero.
    return exchanges(conversationId, questionId) to current
  }

  /**
   * Le coppie domanda/risposta concluse, per ricostruire la conversazione in memoria del modello ([branch]). Solo il
   * cammino sopra [questionId] (la domanda esclusa): le altre versioni e la risposta che si sta rigenerando non esistono,
   * per il modello. Con [questionId] nullo, tutto il cammino attivo. F12.pampai.2a: tutto il ramo, di serie; [limit] resta
   * per chi ne vuole solo gli ultimi.
   */
  suspend fun exchanges(conversationId: Long, questionId: Long?, limit: Int = Int.MAX_VALUE): List<Exchange> =
    branch(conversationId, questionId, limit).exchanges

  /**
   * F12.pampai.2a · Il ramo per la storia lunga: gli scambi del cammino (senza i turni privati, `private`, `research`,
   * `privacy_invalidated`), ciascuno coi messaggi salvati in `exchange_records` e il suo sigillo, e il riassunto piu'
   * avanzato legato a questo cammino in `branch_summaries`, se copre ancora esattamente quegli scambi.
   *
   * Gli allegati: per l'ultimo scambio si rileggono dal disco (se il file c'e' ancora, se no la riga di testo); per gli
   * altri non si apre nessun file, il riferimento diventa direttamente la riga `AiPrompts.attachmentEarlier`, come la
   * farebbe l'engine. Un PDF da 10 MB del primo turno non torna in memoria riaprendo una chat lunga.
   */
  suspend fun branch(conversationId: Long, questionId: Long?, limit: Int = Int.MAX_VALUE, locked: Boolean = false): BranchHistory {
    val kept = pathExchanges(conversationId, questionId).takeLast(limit)
    if (kept.isEmpty()) return BranchHistory(emptyList(), null, emptyList())
    val answerIds = kept.map { it.answerId }
    // B2: da bloccato solo domanda e risposta, senza rileggere allegati sbloccati, traffico tool ne' riassunti.
    if (locked) {
      val plain = kept.map { it.exchange.copy(answer = it.lockedAnswer ?: it.exchange.answer, attachments = emptyList(), messages = emptyList(), fence = null) }
      return BranchHistory(plain, null, answerIds)
    }
    val records = answerIds.chunked(SQL_CHUNK).flatMap { db.exchangeRecords().listByMessages(it) }.associateBy { it.messageId }
    val last = kept.last()
    // Solo l'ultimo scambio rilegge i suoi file: le righe di `attachments` della sua domanda.
    val lastRows = attachmentDao.listByMessage(last.questionId)
    val lastParts = withContext(Dispatchers.IO) {
      lastRows.associate { row -> row.id to row.toModel().toPart()?.also { replayFileBytes.addAndGet(row.bytes) } }
    }
    val exchanges = kept.mapIndexed { index, item ->
      val isLast = index == kept.lastIndex
      val record = records[item.answerId]
      val restored = record?.messagesJson?.let { text ->
        ExchangeCodec.decode(text) { ref ->
          val part = if (isLast) lastParts[ref.attachmentId] else null
          // NB-03 (AI-50/F8.123c): su uno scambio non fidato il nome del file non torna in chiaro fuori dal recinto.
          part ?: ContentPart.Text(AiPrompts.attachmentEarlier("it", if (record.fence != null) null else ref.displayName))
        }
      }.orEmpty()
      item.exchange.copy(
        attachments = if (isLast) lastRows.mapNotNull { lastParts[it.id] } else emptyList(),
        messages = restored,
        fence = record?.fence,
      )
    }
    return BranchHistory(exchanges, branchSummary(answerIds, exchanges), answerIds)
  }

  /**
   * Gli scambi del cammino che il modello rilegge, senza leggere ne' la storia lunga ne' i file: quelli conclusi e quelli
   * interrotti ([interruptedExchange]). Mai i turni privati.
   */
  private suspend fun pathExchanges(conversationId: Long, questionId: Long?, upToAnswer: Long? = null): List<PathExchange> {
    val all = messageDao.listByConversation(conversationId)
    val stored = conversationDao.get(conversationId)
    val messages = when {
      upToAnswer != null -> MessageTree.ancestors(all, upToAnswer)
      questionId != null -> MessageTree.ancestors(all, questionId).dropLast(1)
      else -> MessageTree.path(all, stored?.activeLeafId).map { it.message }
    }
    // Chi ha risposto davvero a ciascuna domanda, dai passaggi salvati: prima era "Groq" per tutte,
    // e l'engine lo usa per decidere come riproporre la storia al modello.
    val fallbackProvider = stored?.lastProvider?.let { ProviderId.fromId(it) } ?: ProviderId.defaultOrder.first()
    val runs = runDao.listByConversation(conversationId)
    // Keep the visible history; private evidence is reacquired through the current turn guard.
    val privateMessages = runs.filter { it.outcome in PRIVATE_OUTCOMES }.map { it.messageId }.toSet()
    val providerByMessage = runs.mapNotNull { run -> ProviderId.fromId(run.provider)?.let { run.messageId to it } }.toMap()
    val runsByMessage = runs.groupBy { it.messageId }
    val writes = if (messages.none { it.status in InterruptedTurns.STATUSES }) emptyMap() else db.operations().writesOf(conversationId).groupBy { it.lineageId }
    val found = mutableListOf<PathExchange>()
    var pendingQuestion: MessageEntity? = null
    messages.forEach { message ->
      when (message.role) {
        MessageRole.USER.name -> pendingQuestion = message
        MessageRole.ASSISTANT.name -> {
          val question = pendingQuestion
          val own = runsByMessage[message.id].orEmpty()
          if (question != null && message.status == MessageStatus.DONE.name && message.text.isNotBlank() && message.id !in privateMessages) {
            // F12.pampai.6b3 (tappa 8, § 3.4, P-46): chip d'azione e suggerimenti di seguito separati anche nello scambio R38.
            val (actionOnly, followUps) = splitChips(message.chipsJson)
            found += PathExchange(
              Exchange(
                question.text, message.text, actionOnly, providerByMessage[message.id] ?: fallbackProvider, message.createdAtMillis,
                followUps = followUps,
              ),
              question.id, message.id, own,
            )
          } else if (question != null) {
            interruptedExchange(question, message, own, writes[question.id.toString()].orEmpty(), providerByMessage[message.id] ?: fallbackProvider)
              ?.let { found += it }
          }
          pendingQuestion = null
        }
      }
    }
    return found
  }

  /**
   * Uno scambio fermato dall'utente o interrotto da un errore, se il modello deve ricordarlo (revisione del 21/12/2026): la
   * domanda, il testo che si vede in chat e la nota di [InterruptedTurns], con le azioni della domanda gia' partite (per
   * linea: anche quelle di una versione sorella). Null, cioe' fuori dal discorso:
   * - un turno riservato (F2a, B-01) o una ricerca nelle fonti. Di un turno riservato su disco non c'e' mai il testo
   *   (`AnswerRun.fenced`), ma la domanda si', e non deve tornare;
   * - un turno senza testo. Con una sola eccezione: un'azione era gia' partita, e il modello che non lo sa la rifarebbe.
   *   Senza testo non si vede se il turno era riservato: vale solo col segno [InterruptedTurn] (le righe vecchie restano fuori).
   */
  private fun interruptedExchange(
    question: MessageEntity,
    answer: MessageEntity,
    runs: List<RunEntity>,
    writes: List<OperationEntity>,
    provider: ProviderId,
  ): PathExchange? {
    if (answer.status !in InterruptedTurns.STATUSES) return null
    if (runs.any { it.outcome in PRIVATE_OUTCOMES || it.outcome == RESEARCH_CHECKPOINT }) return null
    val mark = runs.firstNotNullOfOrNull { run -> run.groupsJson?.let { decodeGroups(it)?.interrupted } }
    val actions = InterruptedTurns.actions(writes, answer.memoryNoticesJson)
    if (answer.text.isBlank() && (mark == null || actions.isEmpty())) return null
    // Senza segno (un processo morto a meta', una versione di prima) non si sa che cosa aveva letto: nel dubbio, altri.
    val others = if (mark != null) mark.othersSource else UNKNOWN_SOURCE
    return PathExchange(
      Exchange(question.text, InterruptedTurns.answer(answer.text, answer.status, actions), emptyList(), provider, answer.createdAtMillis),
      question.id, answer.id, runs,
      lockedAnswer = InterruptedTurns.lockedAnswer(answer.text, answer.status, actions.isNotEmpty()),
      othersSource = others,
      readSource = if (mark != null) mark.readSource ?: mark.othersSource else UNKNOWN_SOURCE,
    )
  }

  /**
   * Le domande interrotte sopra [turn], come linee del registro. Conta come interrotta anche una risposta finita, se la stessa
   * domanda ne aveva una versione fermata dopo un'azione («Rigenera»), e la domanda che «Modifica» ha sostituito con quella di
   * adesso.
   *
   * Una domanda nuova guarda quelle subito sopra, finche' le risposte sono interrotte: dopo una risposta finita e' un'altra
   * cosa. Una che chiede solo di continuare non chiede un'azione nuova, e non dice quale cosa riprende: da lei in su si guardano
   * **tutte** le domande interrotte del cammino, qualunque cosa ci sia in mezzo, anche se intanto erano state modificate. Mai le
   * domande di un altro ramo. Vuoto se non si era interrotto niente.
   *
   * [resuming]: lo dicono le parole della persona di adesso. [mayResume] lo legge dal testo di un messaggio salvato, dove puo'
   * esserci anche un testo di altri.
   */
  suspend fun interruptedBefore(turn: Turn, resuming: Boolean, mayResume: (String) -> Boolean): Set<String> {
    val asked = messageDao.get(turn.questionId) ?: return emptySet()
    val cut = interruptedQuestions(turn.conversationId)
    var wholePath = resuming || mayResume(asked.text)
    val lineages = LinkedHashSet(replacedBy(asked, cut))
    var interrupted = lineages.isNotEmpty()
    // Di solito la prima risposta e' conclusa e ci si ferma li': bastano poche righe. La chat intera solo se serve risalire.
    var all = emptyMap<Long, MessageEntity>()
    suspend fun find(id: Long?): MessageEntity? {
      if (wholePath && all.isEmpty()) all = messageDao.listByConversation(turn.conversationId).associateBy { it.id }
      return id?.let { all[it] ?: messageDao.get(it) }
    }
    var answer = find(turn.historyLeafId)
    while (answer != null && answer.role == MessageRole.ASSISTANT.name) {
      val question = find(answer.parentId) ?: break
      val resumes = mayResume(question.text)
      wholePath = wholePath || resumes
      val replaced = if (wholePath) replacedBy(question, cut) else emptyList()
      val stopped = answer.status in InterruptedTurns.STATUSES || replaced.isNotEmpty() || cut.any { it.id == question.id }
      if (stopped || resumes) {
        interrupted = interrupted || stopped
        lineages += question.id.toString()
        lineages += replaced
      } else if (!wholePath) break
      answer = find(question.parentId)
    }
    return if (interrupted) lineages else emptySet()
  }

  /** Le domande con un'azione partita da una risposta interrotta: poche, o nessuna. */
  private suspend fun interruptedQuestions(conversationId: Long): List<MessageEntity> =
    db.operations().interruptedLineages(conversationId, InterruptedTurns.STATUSES).mapNotNull { id -> id.toLongOrNull()?.let { messageDao.get(it) } }

  /** Quelle fra [cut] che «Modifica» ha sostituito con [question]: stesso punto della chat, scritte prima. */
  private fun replacedBy(question: MessageEntity, cut: List<MessageEntity>): List<String> =
    cut.filter { it.parentId == question.parentId && it.id < question.id }.map { it.id.toString() }

  /** Vero se la risposta interrotta [answerId] torna al modello ([interruptedExchange]): la storia in memoria va riletta. */
  suspend fun replaysInterrupted(answerId: Long): Boolean {
    val answer = messageDao.get(answerId) ?: return false
    return pathExchanges(answer.conversationId, null, upToAnswer = answerId).any { it.answerId == answerId }
  }

  /**
   * DC-18 (N1) · Da dove venivano i messaggi di altri letti da un turno interrotto del cammino sopra [questionId]: di quei
   * turni la storia non ha il traffico degli strumenti, quindi il segno si rilegge da qui.
   */
  suspend fun interruptedOthersSource(conversationId: Long, questionId: Long?): String? =
    earlierReadings(conversationId, questionId).interruptedOthers

  /**
   * Che cosa avevano letto i turni del cammino sopra [questionId] che il modello rilegge ([pathExchanges]): dai passaggi
   * salvati, anche dopo un riavvio e da telefono bloccato. Un comando rapido non ha letto niente per il modello.
   */
  suspend fun earlierReadings(conversationId: Long, questionId: Long?): EarlierReadings {
    val path = pathExchanges(conversationId, questionId)
    val runs = path.flatMap { it.runs }.filter { it.outcome != dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME }.map { it.toModel() }
    return EarlierReadings(
      tools = runs.flatMap { it.tools },
      addresses = runs.flatMap { run -> run.sources.web.map { it.url } },
      interruptedOthers = path.lastOrNull { it.othersSource != null }?.othersSource,
      interruptedSources = path.mapNotNull { it.readSource }.reversed(),
      shared = path.any { isSharedQuestion(conversationId, it.questionId) },
    )
  }

  /** Il riassunto piu' avanzato legato a una risposta di questo cammino, se copre ancora esattamente quegli scambi. */
  private suspend fun branchSummary(answerIds: List<Long>, exchanges: List<Exchange>): HistorySummary? {
    val rows = answerIds.chunked(SQL_CHUNK).flatMap { db.branchSummaries().listByMessages(it) }
    return rows.mapNotNull { row ->
      val index = answerIds.indexOf(row.coveredMessageId)
      val covered = exchanges.getOrNull(index) ?: return@mapNotNull null
      if (row.exchanges != index + 1 || row.lastQuestion != covered.question) return@mapNotNull null
      // Il riassunto vale per gli scambi come si rileggono da qui: l'ultimo coperto ha l'ora della sua risposta su disco.
      HistorySummary(row.text, row.exchanges, covered.atMillis, covered.question, row.byModel)
    }.maxByOrNull { it.exchanges }
  }

  /**
   * F12.pampai.2a · Salva lo scambio appena concluso ([exchange], la risposta [answerId] alla domanda [questionId]) per la
   * storia lunga, secondo [ExchangeCodec]: gli allegati della domanda per riferimento alla loro riga in `attachments`, mai
   * byte. Chi chiama ha gia' tolto il blocco dei ricordi (PA-09).
   */
  suspend fun saveExchange(conversationId: Long, questionId: Long, answerId: Long, exchange: Exchange) {
    val rows = attachmentDao.listByMessage(questionId)
    val refs = java.util.IdentityHashMap<ContentPart, AttachmentRef>()
    val used = HashSet<Long>()
    exchange.messages.filterIsInstance<dev.antigravity.fluidengine.ai.provider.Message.User>().flatMap { it.parts }.filter { !it.isText }.forEach { part ->
      val row = matchRow(part, rows, used) ?: return@forEach
      used += row.id
      refs[part] = AttachmentRef(row.id, part.displayName)
    }
    val encoded = if (exchange.messages.isEmpty()) null else ExchangeCodec.encode(exchange.messages, { refs[it] }, untrusted = exchange.fence != null)
    db.exchangeRecords().upsert(ExchangeRecordEntity(answerId, conversationId, encoded, exchange.fence))
  }

  /**
   * F12.pampai.2a · Salva il riassunto [summary] del ramo che finisce in [leafAnswerId], legato alla risposta dell'ultimo
   * scambio coperto. [inMemory] sono gli scambi della conversazione in memoria: si salva solo se il cammino su disco ha gli
   * stessi scambi, nello stesso ordine (se no, alla ricostruzione l'engine lo rifa').
   */
  suspend fun saveBranchSummary(conversationId: Long, leafAnswerId: Long, summary: HistorySummary, inMemory: List<Exchange>): Boolean {
    val leaf = messageDao.get(leafAnswerId) ?: return false
    val questionId = leaf.parentId ?: return false
    // Il ramo fino a questa risposta compresa: gli scambi sopra la sua domanda, piu' lei.
    val above = pathExchanges(conversationId, questionId).map { it.answerId to it.exchange.question }
    val question = messageDao.get(questionId)?.text ?: return false
    val path = above + (leafAnswerId to question)
    if (path.size != inMemory.size || path.map { it.second } != inMemory.map { it.question }) return false
    val index = summary.exchanges - 1
    val (coveredId, coveredQuestion) = path.getOrNull(index) ?: return false
    if (coveredQuestion != summary.lastQuestion) return false
    val coveredAt = messageDao.get(coveredId)?.createdAtMillis ?: return false
    db.branchSummaries().upsert(BranchSummaryEntity(coveredId, conversationId, summary.text, summary.exchanges, coveredAt, coveredQuestion, summary.byModel))
    return true
  }

  /** La riga di `attachments` di una parte binaria: stesso tipo, stessa grandezza; a parita' il nome. */
  private fun matchRow(part: ContentPart, rows: List<AttachmentEntity>, used: Set<Long>): AttachmentEntity? {
    val (kind, size, name) = when (part) {
      is ContentPart.Image -> Triple(AttachmentKind.IMAGE.name, part.bytes.size.toLong(), null)
      is ContentPart.Document -> Triple(AttachmentKind.DOCUMENT.name, part.bytes.size.toLong(), part.name)
      is ContentPart.Text -> return null
    }
    val candidates = rows.filter { it.id !in used && it.kind == kind && it.bytes == size }
    return candidates.firstOrNull { name != null && it.name == name } ?: candidates.firstOrNull()
  }

  /** Per le prove: i byte di allegati riletti dal disco per rigiocare la storia (solo l'ultimo scambio li rilegge). */
  internal val replayFileBytes = java.util.concurrent.atomic.AtomicLong(0)

  /**
   * Cerca nelle conversazioni (F12.pampai.6a): l'indice di `engine-search` derivato da Room, mai piu' un `LIKE` sui
   * messaggi. Titolo e testo, gli errori di battitura, da 2 lettere. Mai le temporanee; con [includePrivate] falso (lo
   * strumento `conversazioni_cerca`) mai un turno privato. Ogni risultato e' ricontrollato su Room.
   */
  suspend fun search(query: String, limit: Int = 20, includePrivate: Boolean = true): List<SearchHit> =
    searchEngine().searchConversations(query, limit, includePrivate)

  /**
   * F12.pampai.6b2-bis (§§ 6.1–6.4) · **«Nuova chat da qui»**: una chat nuova col ramo mostrato dalla prima domanda fino alla
   * risposta [upToAnswerId] compresa (solo quel cammino, non le altre versioni), coi suoi allegati.
   *
   * - **La conversazione**: lo stesso titolo (D-2) con `autoTitled = true` (Aria non lo rinomina), `source`, plugin, gruppi e
   *   strumenti caricati, `temporary` e servizio uguali; non fissata; `createdAt`/`updatedAt` = [now]; la foglia sulla risposta
   *   copiata; `forkedFromId` e `forkedFromTitle` dalla chat di partenza.
   * - **I messaggi** del cammino con id nuovi e i padri rifatti, le ore di prima, senza le card dei ricordi.
   * - **Gli allegati** delle domande coi file **copiati** (ogni chat ha i suoi). Lo spazio prima: sotto la somma dei byte
   *   × 1,1 non comincia ([CopyFailure.SPACE]). Un file che non c'e' o non si apre si salta e si conta; un errore di scrittura
   *   ferma tutto e i file gia' copiati si cancellano ([CopyFailure.SPACE] se e' il disco pieno).
   * - **Le scritture del registro** (§ 6.3b) delle domande copiate, **per linea** (anche quelle di una versione sorella), in
   *   ogni stato: `operationId` nuovo, la linea sulla domanda nuova, il messaggio sulla risposta nuova se e' copiata, se no
   *   sulla domanda (blocca, ma non mette una card sotto una risposta che non l'ha fatta). Le letture no.
   * - **I passaggi** delle risposte copiate (un turno privato resta privato), coi gettoni e il costo a null (i totali non
   *   contano due volte); non il segno di una ricerca in sospeso (`research_checkpoint`, legato alla domanda di partenza).
   * - **La storia lunga**: gli scambi salvati coi riferimenti agli allegati rifatti ([ExchangeCodec.remapRefs]), e i
   *   riassunti del ramo.
   *
   * Le righe in una transazione, i messaggi per primi (le chiavi esterne della storia lunga). Dopo: i segni della
   * condivisione non confermata sulle domande copiate (se non si scrivono, la copia si cancella) e l'indice di ricerca.
   * Non le chiamate ai servizi, i consumi, le letture del registro: sono il registro di quello che e' successo di la'.
   */
  suspend fun copyBranch(conversationId: Long, upToAnswerId: Long, now: Long): CopyResult {
    val before = copyablePath(conversationId, upToAnswerId) ?: return CopyResult.Failed(CopyFailure.COPY)
    val rows = before.filter { it.role == MessageRole.USER.name }.map { it.id }.chunked(SQL_CHUNK).flatMap { attachmentDao.listByMessages(it) }
    val files = branchFiles
    // 1. Lo spazio, prima di cominciare.
    val needed = withContext(Dispatchers.IO) { rows.sumOf { File(it.path).length() } }
    // La somma × 1,1, per eccesso, senza moltiplicare lo spazio libero (che puo' essere enorme e traboccare).
    if (needed > 0 && files.usableSpace(context.filesDir) < needed + (needed + 9) / 10) return CopyResult.Failed(CopyFailure.SPACE)
    // 2. I file, fuori dalla transazione (come `stage`).
    val staged = LinkedHashMap<Long, StagedFile>()
    try {
      withContext(Dispatchers.IO) {
        rows.forEach { row ->
          val target = fileFor(row.name, now)
          val done = try {
            files.copy(File(row.path), target)
          } catch (e: Throwable) {
            runCatching { target.delete() }
            throw e
          }
          if (done) staged[row.id] = StagedFile(AttachmentKind.entries.firstOrNull { it.name == row.kind } ?: AttachmentKind.DOCUMENT, row.mime, row.name, target.absolutePath, target.length())
          else runCatching { target.delete() }
        }
      }
    } catch (e: Exception) {
      withContext(NonCancellable + Dispatchers.IO) { staged.values.forEach { runCatching { File(it.path).delete() } } }
      if (e is kotlinx.coroutines.CancellationException) throw e
      return CopyResult.Failed(if (noSpace(e)) CopyFailure.SPACE else CopyFailure.COPY)
    }
    // Giro 2 (verifica 3, nota 2) · Da qui alla fine dei segni non ci si ferma a meta': una chat chiusa proprio adesso (la
    // coroutine annullata) non deve lasciare una copia senza i segni della condivisione. Anche la transazione: Room fa il
    // commit e poi, se la coroutine e' stata annullata intanto, lancia `CancellationException`; la pulizia qui sotto
    // cancellerebbe allora i file di una copia gia' scritta.
    val copy = withContext(NonCancellable) {
      // 3. Le righe, in una transazione.
      val written = try {
        db.withTransaction { writeBranchCopy(conversationId, upToAnswerId, staged, now) }
      } catch (e: Exception) {
        withContext(Dispatchers.IO) { staged.values.forEach { runCatching { File(it.path).delete() } } }
        return@withContext null
      }
      afterCopyCommit?.invoke()
      deleteFiles(staged.filterKeys { it !in written.usedAttachments }.values.map { it.path })
      // 4. I segni della condivisione non confermata: copiando non si scavalca la guardia. Senza, la copia non resta.
      val marked = withContext(Dispatchers.IO) {
        written.questions.all { (old, new) -> !shareProvenance.isShared(conversationId, old) || markShared(written.conversationId, new) }
      }
      if (!marked) delete(written.conversationId)
      written.takeIf { marked }
    } ?: return CopyResult.Failed(CopyFailure.COPY)
    if (!copy.temporary) index { indexConversation(copy.conversationId) }
    return CopyResult.Copied(copy.conversationId, copy.missingAttachments)
  }

  /** Il cammino da copiare, dalla radice a [answerId]: null se non e' una risposta riuscita o se c'e' qualcosa in corso. */
  private suspend fun copyablePath(conversationId: Long, answerId: Long): List<MessageEntity>? {
    if (conversationDao.get(conversationId) == null) return null
    val path = MessageTree.ancestors(messageDao.listByConversation(conversationId), answerId)
    val answer = path.lastOrNull() ?: return null
    if (answer.role != MessageRole.ASSISTANT.name || answer.status != MessageStatus.DONE.name) return null
    val open = setOf(MessageStatus.PENDING.name, MessageStatus.STREAMING.name)
    return path.takeIf { messages -> messages.none { it.status in open } }
  }

  /** Cio' che [writeBranchCopy] ha scritto: la chat nuova, le domande (vecchia → nuova), gli allegati usati e quelli mancati. */
  private class BranchCopy(
    val conversationId: Long,
    val temporary: Boolean,
    val questions: List<Pair<Long, Long>>,
    val usedAttachments: Set<Long>,
    val missingAttachments: Int,
  )

  /** Le righe di [copyBranch], dentro la sua transazione: il cammino si rilegge qui, e i messaggi vanno per primi. */
  private suspend fun writeBranchCopy(conversationId: Long, upToAnswerId: Long, staged: Map<Long, StagedFile>, now: Long): BranchCopy {
    val source = conversationDao.get(conversationId) ?: error("conversazione $conversationId sparita")
    val path = copyablePath(conversationId, upToAnswerId) ?: error("risposta $upToAnswerId non piu' copiabile")
    val newId = conversationDao.insert(
      ConversationEntity(
        title = source.title, createdAtMillis = now, updatedAtMillis = now, lastProvider = source.lastProvider, source = source.source,
        pinned = false, loadedGroupsJson = source.loadedGroupsJson, autoTitled = true, plugin = source.plugin, temporary = source.temporary,
        loadedToolsJson = source.loadedToolsJson, forkedFromId = source.id, forkedFromTitle = source.title,
      ),
    )
    // I messaggi, coi padri rifatti sulla catena nuova (un padre sparito resta radice, come per MessageTree).
    val ids = HashMap<Long, Long>()
    path.forEach { message ->
      ids[message.id] = messageDao.insert(message.copy(id = 0L, conversationId = newId, parentId = message.parentId?.let { ids[it] }, memoryNoticesJson = null))
    }
    val questions = path.filter { it.role == MessageRole.USER.name }
    // Gli allegati: le righe nuove sui file copiati; uno senza file copiato non nasce (nello scambio salvato diventa -1).
    val attachmentIds = HashMap<Long, Long>()
    var missing = 0
    questions.map { it.id }.chunked(SQL_CHUNK).flatMap { attachmentDao.listByMessages(it) }.forEach { row ->
      val file = staged[row.id]
      if (file == null) {
        missing++
      } else {
        attachmentIds[row.id] = attachmentDao.insert(AttachmentEntity(messageId = ids.getValue(row.messageId), kind = file.kind.name, mime = file.mime, name = file.name, path = file.path, bytes = file.bytes))
      }
    }
    // § 6.3b · Le scritture del registro, per linea.
    val lineages = questions.associate { it.id.toString() to ids.getValue(it.id) }
    // Una domanda modificata porta con se' le azioni partite dalla versione interrotta di prima: valgono come sue. Se la stessa
    // azione l'ha gia' lei ne resta una, col segno: la chat nuova deve sapere che prima c'era stato uno stop.
    val cutQuestions = interruptedQuestions(conversationId)
    val replaced = questions.flatMap { question -> replacedBy(question, cutQuestions).map { it to ids.getValue(question.id) } }.toMap()
    val writes = db.operations().writesOf(conversationId)
    val inherited = writes.filter { it.lineageId in replaced && it.state != ToolOutcome.ERROR.name }
    val stopped = inherited.mapTo(HashSet()) { replaced.getValue(it.lineageId) to it.equivalence }
    val own = writes.filter { it.lineageId in lineages && !(it.state == ToolOutcome.ERROR.name && lineages.getValue(it.lineageId) to it.equivalence in stopped) }
    (own + inherited).forEach { write ->
      val question = lineages[write.lineageId] ?: replaced.getValue(write.lineageId)
      val cut = question to write.equivalence in stopped ||
        (write.messageId !in ids && messageDao.get(write.messageId)?.status in InterruptedTurns.STATUSES)
      val operationId = UUID.randomUUID().toString()
      // Giro 2 (verifica 3, rilievo 1): la ricevuta e' della riga nuova, cosi' la rilettura di una card (una playlist) resta legata.
      val reserved = db.operations().reserve(
        write.copy(
          operationId = operationId, conversationId = newId, lineageId = question.toString(), messageId = ids[write.messageId] ?: question,
          attemptId = if (cut) CUT_COPY + write.attemptId else write.attemptId,
          resultJson = remapReceiptOperation(write.resultJson, write.operationId, operationId),
        ),
      )
      check(reserved != -1L || write.lineageId in replaced) { "scrittura del registro ${write.operationId} non copiata" }
    }
    // I passaggi delle risposte copiate, senza gettoni ne' costo.
    runDao.listByConversation(conversationId).filter { it.messageId in ids && it.outcome != RESEARCH_CHECKPOINT }.forEach { run ->
      runDao.insert(run.copy(id = 0L, conversationId = newId, messageId = ids.getValue(run.messageId), promptTokens = null, completionTokens = null, costUsd = null))
    }
    // La storia lunga: gli scambi salvati coi riferimenti rifatti, e i riassunti del ramo.
    val answers = path.filter { it.role == MessageRole.ASSISTANT.name }.map { it.id }
    answers.chunked(SQL_CHUNK).flatMap { db.exchangeRecords().listByMessages(it) }.forEach { record ->
      db.exchangeRecords().upsert(ExchangeRecordEntity(ids.getValue(record.messageId), newId, record.messagesJson?.let { ExchangeCodec.remapRefs(it, attachmentIds) }, record.fence))
    }
    answers.chunked(SQL_CHUNK).flatMap { db.branchSummaries().listByMessages(it) }.forEach { summary ->
      db.branchSummaries().upsert(summary.copy(coveredMessageId = ids.getValue(summary.coveredMessageId), conversationId = newId))
    }
    conversationDao.setActiveLeaf(newId, ids.getValue(upToAnswerId))
    beforeCopyCommit?.invoke()
    return BranchCopy(newId, source.temporary, questions.map { it.id to ids.getValue(it.id) }, attachmentIds.keys, missing)
  }

  /**
   * Giro 2 (verifica 3, rilievo 1) · La ricevuta di una scrittura copiata da «Nuova chat da qui»: `operation.id` uguale all'id
   * della riga di partenza ([from]) diventa quello della riga nuova ([to]), come [ExchangeCodec.remapRefs] per gli allegati.
   * Cosi' la rilettura di una playlist nella copia passa dal controllo di `SourceBridgeCalls.forReceipt` (l'id della ricevuta
   * e' quello della riga) e non scrive `UNCERTAIN`. Un altro `operation.id` (della fonte), un JSON senza `operation` o che
   * non si legge restano come sono.
   */
  private fun remapReceiptOperation(resultJson: String?, from: String, to: String): String? {
    resultJson ?: return null
    val root = runCatching { Json.parseToJsonElement(resultJson) }.getOrNull() as? JsonObject ?: return resultJson
    val operation = root["operation"] as? JsonObject ?: return resultJson
    if ((operation["id"] as? JsonPrimitive)?.contentOrNull != from) return resultJson
    return JsonObject(root + ("operation" to JsonObject(operation + ("id" to JsonPrimitive(to))))).toString()
  }

  /** Il disco pieno: `ENOSPC` nel messaggio dell'errore o delle sue cause (`ErrnoException`, `IOException`). */
  private fun noSpace(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(8).any { e ->
    val text = e.message.orEmpty()
    "ENOSPC" in text || text.contains("No space left", ignoreCase = true)
  }

  /** Una conversazione intera, con tutti i suoi rami: messaggi, passaggi, allegati e file. */
  suspend fun delete(conversationId: Long) {
    delete(conversationId, guard = null)
  }

  /**
   * [delete], ma solo se [guard] (riletto dentro la transazione) e' ancora vero: falso = non cancellata, nulla toccato.
   */
  private suspend fun delete(conversationId: Long, guard: (suspend () -> Boolean)?): Boolean {
    val files = attachmentDao.listByConversation(conversationId).map { it.path }
    // 2.0.2: una riga che non si legge vale come un luogo, cosi' nel dubbio le mappe si svuotano.
    val hadPlace = runDao.listByConversation(conversationId).any { run ->
      run.groupsJson?.let { raw -> decodeGroups(raw).let { it == null || it.place != null } } ?: false
    }
    val deleted = db.withTransaction {
      if (guard != null && !guard()) return@withTransaction false
      db.dispatches().deleteConversation(conversationId)
      db.operations().deleteConversation(conversationId)
      db.exchangeRecords().deleteByConversation(conversationId)
      db.branchSummaries().deleteByConversation(conversationId)
      attachmentDao.deleteByConversation(conversationId)
      runDao.deleteByConversation(conversationId)
      messageDao.deleteByConversation(conversationId)
      conversationDao.delete(conversationId)
      // F12.pampai.6b2-bis (§ 6.4, D-5): le chat nate da questa non puntano al vuoto; il loro «Continuata da» tiene il nome.
      conversationDao.clearForkedFrom(conversationId)
      true
    }
    if (!deleted) return false
    // F12.pampai.6a: fuori subito anche dall'indice di ricerca.
    index { removeConversation(conversationId) }
    withContext(Dispatchers.IO) {
      files.forEach { runCatching { File(it).delete() } }
      shareProvenance.clearConversation(conversationId)
      // F12.pampai.6b2 (§ 2.5): anche il file condiviso, subito (e quindi anche quello di una temporanea lasciata).
      runCatching { shareFiles.deleteFor(conversationId) }
      if (hadPlace) leftovers.clearPlaces()
    }
    return true
  }

  /**
   * Butta le chat temporanee: la conversazione, i suoi messaggi, gli allegati (anche i file) e i
   * passaggi. Non ci sono chiavi esterne in questo database, quindi niente cascata: si passa da
   * [delete], che l'ordine giusto ce l'ha gia'.
   *
   * F12.pampai.6b2-bis (§ 6.6) · Tranne [keep]: la copia temporanea appena nata con «Nuova chat da qui», che si sta aprendo
   * (aprirla butta le temporanee, e lei nasce prima). Di serie nessuna, come prima.
   *
   * @return **solo** gli id davvero cancellati, cosi' chi chiama puo' dimenticarli anche dalla memoria del processo
   *   (SQLite riusa il ROWID piu' alto dopo una cancellazione: una conversazione in memoria rimasta
   *   su quell'id finirebbe dentro la prossima chat).
   */
  suspend fun deleteTemporary(keep: Long? = null): List<Long> =
    conversationDao.temporaryIds().filter { it != keep }.filter { id ->
      try {
        delete(id)
        true
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (e: Exception) {
        false
      }
    }

  suspend fun deleteAll() {
    val mine = attachmentDao.allPaths()
    db.withTransaction {
      db.dispatches().deleteAll()
      db.operations().deleteAll()
      db.exchangeRecords().deleteAll()
      db.branchSummaries().deleteAll()
      attachmentDao.deleteAll()
      runDao.deleteAll()
      messageDao.deleteAll()
      conversationDao.deleteAll()
    }
    index { clearConversations() }
    withContext(Dispatchers.IO) {
      // 2.0.1 · U7: gli allegati di un archivio messo da parte restano con lui (PA-25), come il suo database.
      // La cartella si svuota solo se e' certo che non ce n'e' uno; se lo stato non si legge, via solo i file di queste chat.
      val setAside = runCatching { lastSetAsideMillis(context) }
      val attachments =
        if (setAside.isSuccess && setAside.getOrNull() == null) listOf(File(context.filesDir, "attachments")) else mine.map(::File)
      shareProvenance.clearAll()
      runCatching { shareFiles.deleteAll() }
      clearLeftovers(attachments)
    }
  }

  /** 2.0.2 (engine E-333) · Con «tutto» se ne vanno anche le mappe guardate e la cache; se qualcosa resta la chat lo dice. */
  suspend fun clearLeftovers(attachments: List<File> = emptyList()) = withContext(Dispatchers.IO) {
    if (!leftovers.clearAll(attachments)) cleanupNoticeFlow.value = dev.pampa.pampai.core.assistant.chat.ChatLeftovers.SOMETHING_LEFT
  }

  private fun userMessage(conversationId: Long, text: String, mode: AskMode, now: Long, parentId: Long?) = MessageEntity(
    conversationId = conversationId, role = MessageRole.USER.name, text = text, status = MessageStatus.DONE.name,
    createdAtMillis = now, mode = mode.name, parentId = parentId, selectedAtMillis = now,
  )

  private fun attachmentsDir(): File = File(context.filesDir, "attachments").apply { mkdirs() }

  private fun fileFor(name: String, now: Long): File =
    File(attachmentsDir(), "$now-${UUID.randomUUID().toString().take(8)}-${name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)}")

  /** Gli allegati nuovi, scritti nella cartella dell'app prima che esista la riga del messaggio. */
  private suspend fun stage(attachments: List<PendingAttachment>, now: Long): List<StagedFile> = withContext(Dispatchers.IO) {
    val written = mutableListOf<StagedFile>()
    try {
      attachments.forEach { a ->
        val file = fileFor(a.name, now)
        file.writeBytes(a.bytes)
        written += StagedFile(a.kind, a.mime, a.name, file.absolutePath, a.bytes.size.toLong())
      }
    } catch (e: Throwable) {
      written.forEach { runCatching { File(it.path).delete() } }
      throw e
    }
    written
  }

  /** Le copie dei file di un messaggio, per una sua versione: quelli che non si leggono piu' si saltano. */
  private suspend fun copyAttachments(messageId: Long, now: Long): List<StagedFile> {
    val rows = attachmentDao.listByMessage(messageId)
    return withContext(Dispatchers.IO) {
      rows.mapNotNull { row ->
        runCatching {
          val target = fileFor(row.name, now)
          File(row.path).copyTo(target, overwrite = true)
          StagedFile(AttachmentKind.entries.firstOrNull { it.name == row.kind } ?: AttachmentKind.DOCUMENT, row.mime, row.name, target.absolutePath, target.length())
        }.getOrNull()
      }
    }
  }

  private suspend fun deleteFiles(paths: List<String>) {
    if (paths.isEmpty()) return
    withContext(Dispatchers.IO) { paths.forEach { runCatching { File(it).delete() } } }
  }

  /**
   * Aggiunge o sostituisce per id le card memoria legate a un messaggio assistente in `messages.memoryNoticesJson`.
   * R9: torna `true` se il messaggio esiste ed e' stato aggiornato (o [added] e' vuoto), `false` se e' sparito.
   */
  suspend fun appendMemoryNotices(messageId: Long, added: List<PersistedMemoryNotice>): Boolean {
    if (added.isEmpty()) return true
    return db.withTransaction {
      val entity = messageDao.get(messageId) ?: return@withTransaction false
      val existing = MemoryNoticeCodec.decode(json, entity.memoryNoticesJson).toMutableList()
      for (item in added) {
        val idx = existing.indexOfFirst { it.id == item.id }
        if (idx >= 0) existing[idx] = item else existing += item
      }
      messageDao.setMemoryNotices(messageId, MemoryNoticeCodec.encode(json, existing))
      true
    }
  }

  /**
   * R9: aggiunge le card memoria su [messageId] nella stessa transazione in cui verifica che la conversazione e il
   * messaggio esistano ancora sul ramo attivo. Torna `false` se la chat e' stata cancellata o il ramo e' cambiato.
   */
  suspend fun appendMemoryNoticesIfOnActivePath(
    conversationId: Long,
    messageId: Long,
    added: List<PersistedMemoryNotice>,
  ): Boolean {
    if (added.isEmpty()) return true
    return db.withTransaction {
      val conversation = conversationDao.get(conversationId) ?: return@withTransaction false
      val all = messageDao.listByConversation(conversationId)
      if (MessageTree.path(all, conversation.activeLeafId).none { it.message.id == messageId }) {
        return@withTransaction false
      }
      val entity = messageDao.get(messageId) ?: return@withTransaction false
      val existing = MemoryNoticeCodec.decode(json, entity.memoryNoticesJson).toMutableList()
      for (item in added) {
        val idx = existing.indexOfFirst { it.id == item.id }
        if (idx >= 0) existing[idx] = item else existing += item
      }
      messageDao.setMemoryNotices(messageId, MemoryNoticeCodec.encode(json, existing))
      true
    }
  }

  /**
   * R9: variante per il replay dell'outbox (con il solo `messageId`): risale alla conversazione nella stessa transazione
   * e scrive solo se il messaggio esiste ed e' ancora sul ramo attivo.
   */
  suspend fun appendMemoryNoticesIfOnActivePath(
    messageId: Long,
    added: List<PersistedMemoryNotice>,
  ): Boolean {
    if (added.isEmpty()) return true
    return db.withTransaction {
      val entity = messageDao.get(messageId) ?: return@withTransaction false
      val conversation = conversationDao.get(entity.conversationId) ?: return@withTransaction false
      val all = messageDao.listByConversation(entity.conversationId)
      if (MessageTree.path(all, conversation.activeLeafId).none { it.message.id == messageId }) {
        return@withTransaction false
      }
      val existing = MemoryNoticeCodec.decode(json, entity.memoryNoticesJson).toMutableList()
      for (item in added) {
        val idx = existing.indexOfFirst { it.id == item.id }
        if (idx >= 0) existing[idx] = item else existing += item
      }
      messageDao.setMemoryNotices(messageId, MemoryNoticeCodec.encode(json, existing))
      true
    }
  }

  /**
   * Vero se la domanda [messageId] porta il testo di un'altra app: lo dice il suo segno, o, se non si e' fatto in tempo a
   * scriverlo, l'essere la prima di una chat nata da una condivisione.
   */
  suspend fun isSharedQuestion(conversationId: Long, messageId: Long): Boolean =
    withContext(Dispatchers.IO) { shareProvenance.isShared(conversationId, messageId) } ||
      (conversationDao.get(conversationId)?.source == "share" && isFirstUserMessage(conversationId, messageId))

  /** R11: vero se [messageId] e' la prima domanda utente (radice) della conversazione [conversationId]. */
  suspend fun isFirstUserMessage(conversationId: Long, messageId: Long): Boolean {
    val firstUser = messageDao.listByConversation(conversationId)
      .firstOrNull { it.role == MessageRole.USER.name && it.parentId == null }
    return firstUser?.id == messageId
  }

  /** Aggiorna una singola card memoria persistita su [messageId] (es. dopo Annulla, Ricorda, No, scadenza o rifiuto). */
  suspend fun updateMemoryNotice(messageId: Long, noticeId: String, transform: (PersistedMemoryNotice) -> PersistedMemoryNotice) {
    db.withTransaction {
      val entity = messageDao.get(messageId) ?: return@withTransaction
      val existing = MemoryNoticeCodec.decode(json, entity.memoryNoticesJson)
      if (existing.none { it.id == noticeId }) return@withTransaction
      val updated = existing.map { if (it.id == noticeId) transform(it) else it }
      messageDao.setMemoryNotices(messageId, MemoryNoticeCodec.encode(json, updated))
    }
  }

  private fun decodeChips(raw: String?): List<AnswerChip> =
    raw?.let { runCatching { json.decodeFromString<List<ChipJson>>(it) }.getOrNull() }?.map { AnswerChip(it.id, it.value) } ?: emptyList()

  private fun ConversationEntity.toModel() = Conversation(
    id = id, title = title, createdAtMillis = createdAtMillis, updatedAtMillis = updatedAtMillis,
    lastProvider = ProviderId.fromId(lastProvider), source = source, pinned = pinned,
    loadedGroups = loadedGroupsJson?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() } ?: emptyList(),
    autoTitled = autoTitled,
    plugin = plugin,
    temporary = temporary,
    loadedTools = loadedToolsJson?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() } ?: emptyList(),
    forkedFromId = forkedFromId,
    forkedFromTitle = forkedFromTitle,
  )

  private fun AttachmentEntity.toModel() = Attachment(id, messageId, AttachmentKind.entries.firstOrNull { it.name == kind } ?: AttachmentKind.DOCUMENT, mime, name, path, bytes)

  private fun MessageEntity.toModel(attachments: List<Attachment>, version: Version?): Message {
    val (actionOnly, followUps) = splitChips(chipsJson)
    return Message(
      id = id,
      conversationId = conversationId,
      role = MessageRole.entries.firstOrNull { it.name == role } ?: MessageRole.ASSISTANT,
      text = text,
      chips = actionOnly,
      status = MessageStatus.entries.firstOrNull { it.name == status } ?: MessageStatus.DONE,
      failureKind = failureKind?.let { name -> FailureKind.entries.firstOrNull { it.name == name } },
      createdAtMillis = createdAtMillis,
      mode = AskMode.entries.firstOrNull { it.name == mode } ?: AskMode.TEXT,
      attachments = attachments,
      parentId = parentId,
      version = version,
      memoryNotices = MemoryNoticeCodec.decode(json, memoryNoticesJson),
      followUps = followUps,
    )
  }

  /** F12.pampai.6b3 (§ 3.4) · Separa chip d'azione (first) e suggerimenti di seguito (second) dalla colonna `chipsJson`. */
  private fun splitChips(raw: String?): Pair<List<AnswerChip>, List<AnswerChip>> {
    val (followUps, actionOnly) = decodeChips(raw).partition {
      it.id == dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.FOLLOW_UP_ID
    }
    return actionOnly to followUps
  }

  private fun RunEntity.toModel(): Run {
    val stored = groupsJson?.let { decodeGroups(it) }
    return Run(
      id = id, conversationId = conversationId, messageId = messageId, startedAtMillis = startedAtMillis, finishedAtMillis = finishedAtMillis,
      steps = steps, provider = ProviderId.fromId(provider), routerModel = routerModel, chatModel = chatModel, deepModel = deepModel,
      tierReached = tierReached?.let { name -> ModelTier.entries.firstOrNull { it.name == name } },
      groups = stored?.groups ?: emptyList(),
      imageInterpretations = stored?.imageInterpretations?.mapNotNull { i -> ProviderId.fromId(i.provider)?.let { RunImageInterpretation(it, i.model, i.cached) } }.orEmpty(),
      models = stored?.models?.mapNotNull { m ->
        val provider = ProviderId.fromId(m.provider) ?: return@mapNotNull null
        val tier = ModelTier.entries.firstOrNull { it.name == m.tier } ?: return@mapNotNull null
        RunModel(provider, tier, m.model)
      } ?: emptyList(),
      switches = stored?.switches?.mapNotNull { sw ->
        val from = ProviderId.fromId(sw.from) ?: return@mapNotNull null
        val to = ProviderId.fromId(sw.to) ?: return@mapNotNull null
        ProviderSwitch(from, to, SwitchReason.entries.firstOrNull { it.name == sw.reason } ?: SwitchReason.BAD_REQUEST)
      } ?: emptyList(),
      failure = stored?.failure?.let { f ->
        FailureDetail(ProviderId.fromId(f.provider), f.reason?.let { name -> SwitchReason.entries.firstOrNull { it.name == name } }, f.httpCode, f.message, f.retryAtMillis)
      },
      promptTokens = promptTokens, completionTokens = completionTokens, costUsd = costUsd, waitedSeconds = waitedSeconds,
      tools = toolTracesJson?.let { runCatching { json.decodeFromString<List<TraceJson>>(it) }.getOrNull() }?.map { PampaiToolTrace(it.name, it.args, it.millis, it.ok, it.chars, it.preview, it.app, it.outcome?.let { name -> ToolOutcome.entries.firstOrNull { it.name == name } }, it.started) } ?: emptyList(),
      outcome = outcome, error = error, contextTokens = contextTokens, contextWindow = contextWindow,
      contextMeasured = stored?.context?.measured, contextModel = stored?.context?.model,
      dayLimitedBefore = stored?.dayLimitedBefore?.mapNotNull { ProviderId.fromId(it) }.orEmpty(),
      sources = stored?.let(::decodeSources) ?: AnswerSourceSet.EMPTY,
    )
  }

  /** F12.pampai.7a · Le fonti salvate, voce per voce e ricontrollate con le regole di quando sono entrate. */
  private fun decodeSources(stored: GroupsJson): AnswerSourceSet {
    if (stored.webSources.isEmpty() && stored.appSources.isEmpty() && stored.place == null) return AnswerSourceSet.EMPTY
    val web = stored.webSources.mapNotNull { runCatching { json.decodeFromJsonElement(WebSource.serializer(), it) }.getOrNull() }
    val apps = stored.appSources.mapNotNull { runCatching { json.decodeFromJsonElement(AppSourceRef.serializer(), it) }.getOrNull() }
    val place = stored.place?.let { runCatching { json.decodeFromJsonElement(PlacePin.serializer(), it) }.getOrNull() }
    return runCatching { AnswerSources.revalidate(web, apps, place) }.getOrDefault(AnswerSourceSet.EMPTY)
  }

  private fun ProviderSwitch.toJson() = SwitchJson(from.id, to.id, reason.name)

  /** Le due forme di `groupsJson`: l'oggetto di adesso, o la lista di stringhe di prima. */
  private fun decodeGroups(raw: String): GroupsJson? =
    runCatching { json.decodeFromString<GroupsJson>(raw) }.getOrNull()
      ?: runCatching { GroupsJson(groups = json.decodeFromString<List<String>>(raw)) }.getOrNull()
}

/** Uno scambio del cammino: lo scambio com'e' su disco, la sua domanda e la sua risposta. */
private class PathExchange(
  val exchange: Exchange,
  val questionId: Long,
  val answerId: Long,
  /** I passaggi salvati della risposta. */
  val runs: List<RunEntity>,
  /** Solo per uno scambio interrotto: la risposta da telefono bloccato, senza dire quali azioni. */
  val lockedAnswer: String? = null,
  /** Solo per uno scambio interrotto: [InterruptedTurn.othersSource] e [InterruptedTurn.readSource]. */
  val othersSource: String? = null,
  val readSource: String? = null,
)

/** La fonte di un turno interrotto di cui non si sa che cosa aveva letto. */
private const val UNKNOWN_SOURCE = "qualcosa in una risposta interrotta"

/** I passaggi dei turni privati: fuori dal replay, dal riassunto e dalla storia lunga. */
internal val PRIVATE_OUTCOMES = setOf("private", dev.pampa.pampai.core.assistant.runtime.RESEARCH_OUTCOME, "privacy_invalidated")

/** Il segno di una ricerca in sospeso legata a una domanda (`associateResearch`): non si copia in un ramo. */
private const val RESEARCH_CHECKPOINT = "research_checkpoint"

/** Quanti id per `IN (...)`: sotto il tetto delle variabili di SQLite. */
private const val SQL_CHUNK = 500

/** Quanto restano le tracce complete degli strumenti di un passaggio. */
private const val TRACE_RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
