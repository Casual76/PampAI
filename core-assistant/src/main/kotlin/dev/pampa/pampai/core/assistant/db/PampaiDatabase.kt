package dev.pampa.pampai.core.assistant.db

import dev.pampa.pampai.core.assistant.durable.*
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Le tabelle di PampAI. Nessuna chiave esterna: le cancellazioni le fa il repository, in ordine,
 * e i messaggi non hanno mai bisogno di sapere della conversazione piu' di quanto dica l'indice.
 * L'unica eccezione (F12.pampai.4b) sono i turni delle chat delle altre app (`assist_chat_turns`, `AssistChats.kt`):
 * cascata su `assist_chats`, e il repository li toglie comunque per primo. F12.pampai.19: anche i fili importati
 * (`assist_imported_threads`, `AssistImportedThreads.kt`), con la stessa cascata e la stessa cancellazione esplicita.
 * F12.pampai.2a: la storia lunga (`exchange_records`, `branch_summaries`, `LongHistory.kt`), in cascata sui messaggi e
 * tolta comunque per prima dal repository.
 */
@Entity(tableName = "conversations", indices = [Index("updatedAtMillis")])
data class ConversationEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val title: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val lastProvider: String? = null,
  /** app, session, share. */
  val source: String = "app",
  val pinned: Boolean = false,
  /** Gli id dei gruppi di strumenti aperti nella conversazione, per ridarli all'orchestratore. */
  val loadedGroupsJson: String? = null,
  /** Vero quando il titolo l'ha scritto il modello, e non e' piu' la prima domanda troncata. */
  val autoTitled: Boolean = false,
  /**
   * Il plugin scelto dall'utente per questa conversazione: l'id di una categoria del catalogo
   * (`classeviva`, `meteo`, `dispositivo`...), o null. Non forza: apre i suoi strumenti in
   * partenza e lo dice al modello, che resta libero di usare altro se la domanda e' altro.
   */
  val plugin: String? = null,
  /**
   * La chat temporanea: non compare in cronologia, non prende un titolo dal modello, non entra
   * nella memoria a lungo termine, e sparisce quando la si lascia. Il nome della colonna e' una
   * parola chiave di SQLite, quindi nelle query scritte a mano va fra apici inversi.
   */
  val temporary: Boolean = false,
  /**
   * La foglia del ramo che si sta guardando. Con le versioni delle risposte la conversazione e' un
   * albero, e il cammino mostrato va dalla prima domanda fino a qui (vedi [MessageTree]). Null =
   * nessuna scelta salvata: vale la foglia scelta per ultima.
   */
  val activeLeafId: Long? = null,
  /**
   * F12.pampai.2a · Gli strumenti caricati uno per uno nella conversazione (`cerca_strumenti`, il precaricamento), per
   * nome, come `loadedGroupsJson`: si ridanno all'orchestratore (`Conversation.loadedTools`) quando si ricostruisce.
   */
  @ColumnInfo(defaultValue = "NULL") val loadedToolsJson: String? = null,
  /**
   * F12.pampai.6b2-bis (§ 6.5, D-2) · La chat da cui e' nata con «Nuova chat da qui», o null. Senza chiave esterna: la mette
   * a NULL `ConversationsRepository.delete` quando quella chat si cancella ([ConversationDao.clearForkedFrom]).
   */
  @ColumnInfo(defaultValue = "NULL") val forkedFromId: Long? = null,
  /**
   * F12.pampai.6b2-bis (§ 6.5, D-2, D-5) · Il titolo della chat di partenza al momento della copia: resta se quella viene
   * cancellata. Una chat e' un ramo se e solo se questo non e' null (un titolo vuoto e' la stringa vuota).
   */
  @ColumnInfo(defaultValue = "NULL") val forkedFromTitle: String? = null,
)

/**
 * Un messaggio e' un nodo di un albero: [parentId] e' il messaggio a cui risponde (la domanda,
 * per una risposta) o che continua (la risposta di prima, per una domanda). I fratelli (stesso
 * padre) sono le versioni, in ordine di (createdAtMillis, id): "rigenera" e "modifica e rinvia"
 * aggiungono un fratello invece di cancellare quello che veniva dopo.
 */
@Entity(tableName = "messages", indices = [Index("conversationId"), Index("parentId")])
data class MessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val conversationId: Long,
  /** USER o ASSISTANT. */
  val role: String,
  val text: String,
  val chipsJson: String? = null,
  /** PENDING, STREAMING, DONE, FAILED, CANCELLED. */
  val status: String,
  val failureKind: String? = null,
  val createdAtMillis: Long,
  /** TEXT o VOICE. */
  val mode: String = "TEXT",
  /** Il padre nell'albero; null = una prima domanda (anche piu' d'una: le versioni della prima domanda). */
  val parentId: Long? = null,
  /**
   * L'ultima volta che il ramo di questa foglia e' stato scelto. Tornando su una versione con le
   * frecce si riapre la foglia piu' recente del suo sottoalbero: il ramo dove si era rimasti.
   */
  @ColumnInfo(defaultValue = "0") val selectedAtMillis: Long = 0L,
  /** Card «Ho ricordato…» / «Vuoi che lo ricordi?» legate alla risposta (JSON), persistenti dopo riavvio. */
  @ColumnInfo(defaultValue = "NULL") val memoryNoticesJson: String? = null,
)

@Entity(tableName = "attachments", indices = [Index("messageId")])
data class AttachmentEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val messageId: Long,
  /** IMAGE, DOCUMENT. */
  val kind: String,
  val mime: String,
  val name: String,
  val path: String,
  val bytes: Long,
)

/** Uno scambio con la sua telemetria: modelli, passi, token, costo, strumenti, contesto. */
@Entity(tableName = "runs", indices = [Index("conversationId"), Index("messageId")])
data class RunEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val conversationId: Long,
  val messageId: Long,
  val startedAtMillis: Long,
  val finishedAtMillis: Long?,
  val steps: Int,
  val provider: String?,
  val routerModel: String?,
  val chatModel: String?,
  val deepModel: String?,
  val tierReached: String?,
  val groupsJson: String?,
  val promptTokens: Int?,
  val completionTokens: Int?,
  val costUsd: Double?,
  val waitedSeconds: Int,
  val toolTracesJson: String?,
  /** ok, failed, cancelled. */
  val outcome: String,
  val error: String?,
  val contextTokens: Int? = null,
  val contextWindow: Int? = null,
)

/** Una chiamata a un provider, per il tracker dei consumi. */
@Entity(tableName = "usage_events", indices = [Index("atMillis"), Index("provider"), Index("callerApp")])
data class UsageEventEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val atMillis: Long,
  val provider: String,
  val model: String,
  /** ROUTER, CHAT, DEEP, STT, TTS, SEARCH. */
  val kind: String,
  val promptTokens: Int?,
  val completionTokens: Int?,
  val costUsd: Double?,
  val audioSeconds: Double? = null,
  val durationMillis: Long,
  val conversationId: Long?,
  val error: String?,
  val rateLimited: Boolean,
  val remainingRequests: Int?,
  val remainingTokens: Int?,
  /** Pacchetto dell'app esterna chiamante (null per le chat interne di PampAI). Solo pacchetto, mai testo utente. */
  val callerApp: String? = null,
  /** F12.pampai.27a: da dove viene [costUsd] per le foto ([OrigineCosto]); null per tutti gli altri consumi. */
  @ColumnInfo(defaultValue = "NULL") val costSource: String? = null,
)

/** Un fatto che Aria ricorda dell'utente. */
@Entity(tableName = "memories")
data class MemoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val text: String,
  val createdAtMillis: Long,
  val sourceConversationId: Long?,
  val pinned: Boolean = false,
  /** Marcato vero quando il ricordo passato (o tutto) e' stato dimenticato: un nuovo passaggio non lo fa tornare. */
  @ColumnInfo(defaultValue = "0") val forgotten: Boolean = false,
)

/** Un promemoria di PampAI: una notifica a un'ora, una volta o ricorrente. */
@Entity(tableName = "reminders", indices = [Index("atMillis")])
data class ReminderEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val text: String,
  val atMillis: Long,
  /** NONE, DAILY, WEEKDAYS, WEEKLY. */
  val repeat: String = "NONE",
  val enabled: Boolean = true,
  val lastFiredAtMillis: Long? = null,
)

// Un processo può morire fra la creazione della chat e la scrittura del primo turno.
private const val HAS_MESSAGES = "EXISTS (SELECT 1 FROM messages m WHERE m.conversationId = c.id)"
private const val IN_HISTORY = "c.`temporary` = 0 AND $HAS_MESSAGES AND NOT ${UtilityChats.UTILITY_ONLY}"
private const val ABANDONED_DRAFT = "c.`temporary` = 0 AND c.pinned = 0 AND c.forkedFromId IS NULL " +
  "AND c.forkedFromTitle IS NULL AND NOT $HAS_MESSAGES"

/**
 * La cronologia esclude sempre le temporanee (`observeAll`, `latest`, `observeCount`): una chat
 * temporanea esiste solo finche' e' aperta, e chi la sta guardando la chiede per id.
 *
 * Esclude anche le chat «solo comandi rapidi» ([UtilityChats.UTILITY_ONLY]): un timer, la torcia, l'ora. Anche quelle si
 * chiedono per id finche' sono aperte; un turno sostanziale le riporta in cronologia da sole.
 */
@Dao
interface ConversationDao {
  @Query("SELECT * FROM conversations c WHERE $IN_HISTORY ORDER BY c.pinned DESC, c.updatedAtMillis DESC")
  fun observeAll(): Flow<List<ConversationEntity>>

  @Query("SELECT * FROM conversations WHERE id = :id")
  fun observe(id: Long): Flow<ConversationEntity?>

  @Query("SELECT * FROM conversations WHERE id = :id")
  suspend fun get(id: Long): ConversationEntity?

  @Query("SELECT * FROM conversations c WHERE $IN_HISTORY ORDER BY c.updatedAtMillis DESC LIMIT 1")
  suspend fun latest(): ConversationEntity?

  @Query("SELECT COUNT(*) FROM conversations c WHERE $IN_HISTORY")
  fun observeCount(): Flow<Int>

  /** F12.pampai.6a · Le conversazioni che la ricerca indicizza (`PampaiSearchIndex`): mai le temporanee, mai le utility. */
  @Query("SELECT c.id FROM conversations c WHERE $IN_HISTORY ORDER BY c.id ASC")
  suspend fun searchableIds(): List<Long>

  @Query("SELECT c.id FROM conversations c WHERE $ABANDONED_DRAFT")
  suspend fun abandonedDraftIds(): List<Long>

  @Query("SELECT EXISTS(SELECT 1 FROM conversations c WHERE c.id = :id AND $ABANDONED_DRAFT)")
  suspend fun isAbandonedDraft(id: Long): Boolean

  /** Vero se la conversazione [id] e' «solo comandi rapidi» ([UtilityChats.UTILITY_ONLY]); falso se non c'e'. */
  @Query("SELECT EXISTS(SELECT 1 FROM conversations c WHERE c.id = :id AND ${UtilityChats.UTILITY_ONLY})")
  suspend fun isUtilityOnly(id: Long): Boolean

  /** Gli id delle chat «solo comandi rapidi», anche quelle con un turno in corso. */
  @Query("SELECT c.id FROM conversations c WHERE ${UtilityChats.UTILITY_ONLY} ORDER BY c.id ASC")
  suspend fun utilityIds(): List<Long>

  /** Le chat «solo comandi rapidi» senza turni in corso ([UtilityChats.ABANDONED_UTILITY]): quelle che si possono buttare. */
  @Query("SELECT c.id FROM conversations c WHERE ${UtilityChats.ABANDONED_UTILITY} ORDER BY c.id ASC")
  suspend fun abandonedUtilityIds(): List<Long>

  /** [abandonedUtilityIds] per una sola: si ricontrolla dentro la transazione che la cancella. */
  @Query("SELECT EXISTS(SELECT 1 FROM conversations c WHERE c.id = :id AND ${UtilityChats.ABANDONED_UTILITY})")
  suspend fun isAbandonedUtility(id: Long): Boolean

  /** Gli id delle temporanee da buttare: i loro messaggi, allegati e passaggi li toglie il repository. */
  @Query("SELECT id FROM conversations WHERE `temporary` = 1")
  suspend fun temporaryIds(): List<Long>

  @Insert
  suspend fun insert(entity: ConversationEntity): Long

  @Update
  suspend fun update(entity: ConversationEntity)

  @Query("DELETE FROM conversations WHERE id = :id")
  suspend fun delete(id: Long)

  // Aggiornamenti di un campo solo, in SQL: leggere la riga, copiarla e riscriverla perdeva le
  // scritture concorrenti (il titolo automatico che arriva mentre si fissa la conversazione).

  @Query("UPDATE conversations SET updatedAtMillis = :nowMillis, lastProvider = COALESCE(:provider, lastProvider) WHERE id = :id")
  suspend fun touch(id: Long, nowMillis: Long, provider: String?)

  /** Il titolo scritto a mano: da qui in poi il modello non lo sostituisce piu'. */
  @Query("UPDATE conversations SET title = :title, autoTitled = 1 WHERE id = :id")
  suspend fun renameManual(id: Long, title: String)

  /** Il titolo dal modello: solo se nessuno ne ha gia' dato uno, e mai a una temporanea. */
  @Query("UPDATE conversations SET title = :title, autoTitled = 1 WHERE id = :id AND autoTitled = 0 AND `temporary` = 0")
  suspend fun renameAuto(id: Long, title: String)

  @Query("UPDATE conversations SET pinned = :pinned WHERE id = :id")
  suspend fun setPinned(id: Long, pinned: Boolean)

  @Query("UPDATE conversations SET plugin = :plugin WHERE id = :id")
  suspend fun setPlugin(id: Long, plugin: String?)

  /** Il ramo mostrato. Da solo: una risposta che finisce mentre si cambia versione non lo riporta indietro. */
  @Query("UPDATE conversations SET activeLeafId = :leafId WHERE id = :id")
  suspend fun setActiveLeaf(id: Long, leafId: Long?)

  /** I gruppi aperti, scritti solo se cambiano: una colonna, non la riga intera. */
  @Query("UPDATE conversations SET loadedGroupsJson = :json WHERE id = :id AND (loadedGroupsJson IS NULL OR loadedGroupsJson != :json)")
  suspend fun setLoadedGroups(id: Long, json: String)

  /** F12.pampai.2a · Gli strumenti caricati dalla ricerca, scritti solo se cambiano. */
  @Query("UPDATE conversations SET loadedToolsJson = :json WHERE id = :id AND (loadedToolsJson IS NULL OR loadedToolsJson != :json)")
  suspend fun setLoadedTools(id: Long, json: String)

  @Query("DELETE FROM conversations")
  suspend fun deleteAll()

  /**
   * F12.pampai.6b2-bis (§ 6.4, D-5) · La chat [id] si cancella: le chat nate da lei non puntano piu' al vuoto. Il titolo
   * (`forkedFromTitle`) resta, e «Continuata da» continua a dire il nome.
   */
  @Query("UPDATE conversations SET forkedFromId = NULL WHERE forkedFromId = :id")
  suspend fun clearForkedFrom(id: Long)
}

@Dao
interface MessageDao {
  @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC, id ASC")
  fun observeByConversation(conversationId: Long): Flow<List<MessageEntity>>

  @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC, id ASC")
  suspend fun listByConversation(conversationId: Long): List<MessageEntity>

  @Query("SELECT * FROM messages WHERE id = :id")
  suspend fun get(id: Long): MessageEntity?

  /** Vero se la risposta [id] e la sua domanda non hanno niente da ritrovare ([UtilityChats.THROWAWAY_TEXT]). */
  @Query("SELECT EXISTS(SELECT 1 FROM messages x WHERE x.id = :id AND ${UtilityChats.THROWAWAY_TEXT})")
  suspend fun isThrowawayText(id: Long): Boolean

  /**
   * F12.pampai.6a · Quanti messaggi la ricerca (`engine-search`, `PampaiSearchIndex`) deve avere nell'indice: quelli
   * conclusi e non vuoti delle conversazioni che non sono temporanee ne' «solo comandi rapidi» ([UtilityChats]). La
   * ricerca nel testo non passa piu' di qui (niente `LIKE`): l'indice e' una copia derivata da Room, e questo numero dice
   * all'avvio se e' rimasto indietro.
   */
  @Query(
    "SELECT COUNT(*) FROM messages m INNER JOIN conversations c ON c.id = m.conversationId " +
      "WHERE c.`temporary` = 0 AND NOT ${UtilityChats.UTILITY_ONLY} AND m.status = :done AND length(m.text) > 0",
  )
  suspend fun countSearchable(done: String): Int

  /** F12.pampai.6b1 (§ 5.2) · Le risposte riuscite e non vuote delle conversazioni che restano: per il consiglio del modello. */
  @Query(
    "SELECT COUNT(*) FROM messages m INNER JOIN conversations c ON c.id = m.conversationId " +
      "WHERE c.`temporary` = 0 AND m.role = :role AND m.status = :done AND length(m.text) > 0",
  )
  suspend fun countAnswers(role: String, done: String): Int

  @Insert
  suspend fun insert(entity: MessageEntity): Long

  @Update
  suspend fun update(entity: MessageEntity)

  /** Il testo che si sta formando, scritto solo se il messaggio e' ancora aperto: la condizione sta qui, non in Kotlin. */
  @Query("UPDATE messages SET text = :text, status = :streaming WHERE id = :id AND status IN (:openStatuses)")
  suspend fun updatePartial(id: Long, text: String, streaming: String, openStatuses: List<String>)

  @Query("UPDATE messages SET status = :status, failureKind = :failureKind WHERE status IN (:staleStatuses)")
  suspend fun failStale(status: String, failureKind: String, staleStatuses: List<String>)

  // La fine di una risposta: solo le colonne della risposta. Leggere la riga, copiarla e
  // riscriverla (com'era) riportava indietro qualunque altra scrittura fatta nel frattempo.

  @Query("UPDATE messages SET text = :text, chipsJson = :chipsJson, status = :status, failureKind = NULL WHERE id = :id")
  suspend fun complete(id: Long, text: String, chipsJson: String?, status: String)

  /** Fallita: il testo parziale, se c'e', prende il posto di quello salvato; altrimenti resta quello. */
  @Query("UPDATE messages SET text = COALESCE(:partial, text), status = :status, failureKind = :failureKind WHERE id = :id")
  suspend fun fail(id: Long, partial: String?, status: String, failureKind: String)

  @Query("UPDATE messages SET text = COALESCE(:partial, text), status = :status WHERE id = :id")
  suspend fun cancel(id: Long, partial: String?, status: String)

  @Query("UPDATE messages SET selectedAtMillis = :atMillis WHERE id = :id")
  suspend fun setSelectedAt(id: Long, atMillis: Long)

  @Query("UPDATE messages SET memoryNoticesJson = :json WHERE id = :id")
  suspend fun setMemoryNotices(id: Long, json: String?)

  @Query("DELETE FROM messages WHERE id IN (:ids)")
  suspend fun deleteByIds(ids: List<Long>)

  @Query("DELETE FROM messages WHERE conversationId = :conversationId")
  suspend fun deleteByConversation(conversationId: Long)

  @Query("DELETE FROM messages")
  suspend fun deleteAll()
}

@Dao
interface AttachmentDao {
  @Query("SELECT * FROM attachments WHERE messageId IN (:messageIds)")
  fun observeByMessages(messageIds: List<Long>): Flow<List<AttachmentEntity>>

  @Query("SELECT a.* FROM attachments a INNER JOIN messages m ON m.id = a.messageId WHERE m.conversationId = :conversationId")
  fun observeByConversation(conversationId: Long): Flow<List<AttachmentEntity>>

  @Query("SELECT * FROM attachments WHERE messageId = :messageId")
  suspend fun listByMessage(messageId: Long): List<AttachmentEntity>

  @Query("SELECT * FROM attachments WHERE messageId IN (:messageIds)")
  suspend fun listByMessages(messageIds: List<Long>): List<AttachmentEntity>

  @Query("SELECT a.* FROM attachments a INNER JOIN messages m ON m.id = a.messageId WHERE m.conversationId = :conversationId")
  suspend fun listByConversation(conversationId: Long): List<AttachmentEntity>

  @Insert
  suspend fun insert(entity: AttachmentEntity): Long

  @Query("DELETE FROM attachments WHERE messageId IN (SELECT id FROM messages WHERE conversationId = :conversationId)")
  suspend fun deleteByConversation(conversationId: Long)

  @Query("DELETE FROM attachments WHERE messageId IN (:messageIds)")
  suspend fun deleteByMessages(messageIds: List<Long>)

  @Query("DELETE FROM attachments")
  suspend fun deleteAll()
}

@Dao
interface RunDao {
  @Query("SELECT * FROM runs WHERE conversationId = :conversationId ORDER BY startedAtMillis ASC")
  fun observeByConversation(conversationId: Long): Flow<List<RunEntity>>

  @Query("SELECT * FROM runs WHERE conversationId = :conversationId ORDER BY startedAtMillis ASC")
  suspend fun listByConversation(conversationId: Long): List<RunEntity>

  @Query("SELECT * FROM runs ORDER BY startedAtMillis DESC LIMIT :limit")
  fun observeRecent(limit: Int): Flow<List<RunEntity>>

  @Query("SELECT COUNT(*) FROM runs")
  fun observeCount(): Flow<Int>

  @Query("SELECT COALESCE(SUM(promptTokens), 0) + COALESCE(SUM(completionTokens), 0) FROM runs")
  fun observeTotalTokens(): Flow<Long>

  @Query("SELECT COALESCE(SUM(costUsd), 0.0) FROM runs")
  fun observeTotalCost(): Flow<Double>

  @Insert
  suspend fun insert(entity: RunEntity): Long

  @Query("DELETE FROM runs WHERE conversationId = :conversationId")
  suspend fun deleteByConversation(conversationId: Long)

  @Query("DELETE FROM runs WHERE messageId IN (:messageIds)")
  suspend fun deleteByMessages(messageIds: List<Long>)

  @Query("DELETE FROM runs")
  suspend fun deleteAll()

  /**
   * F12.pampai.6b2, giro 1 di correzioni (nota 7) · Riscrive l'oggetto JSON di `groupsJson` di un passaggio (una chiave
   * facoltativa in piu', nessuna colonna nuova: lo schema resta quello della v14).
   */
  @Query("UPDATE runs SET groupsJson = :groupsJson WHERE id = :id")
  suspend fun updateGroups(id: Long, groupsJson: String?)

  /** Le tracce degli strumenti pesano: oltre una certa eta' si tengono costi e modelli, non i dettagli. */
  @Query("UPDATE runs SET toolTracesJson = NULL WHERE startedAtMillis < :beforeMillis AND toolTracesJson IS NOT NULL")
  suspend fun dropOldTraces(beforeMillis: Long)
}

@Dao
interface UsageEventDao {
  @Insert
  suspend fun insert(entity: UsageEventEntity): Long

  @Query("SELECT * FROM usage_events WHERE atMillis >= :fromMillis ORDER BY atMillis DESC")
  fun observeSince(fromMillis: Long): Flow<List<UsageEventEntity>>

  @Query("SELECT COUNT(*) FROM usage_events WHERE atMillis >= :fromMillis AND provider = :provider AND error IS NULL")
  suspend fun countSince(fromMillis: Long, provider: String): Int

  @Query("SELECT COALESCE(SUM(costUsd), 0.0) FROM usage_events WHERE callerApp = :pkg AND kind = 'CORRECT'")
  fun correctionCost(pkg: String): Double

  @Query("DELETE FROM usage_events")
  suspend fun deleteAll()

  @Query("DELETE FROM usage_events WHERE atMillis < :beforeMillis")
  suspend fun prune(beforeMillis: Long)
}

@Dao
interface MemoryDao {
  @Query("SELECT * FROM memories WHERE forgotten = 0 ORDER BY pinned DESC, createdAtMillis DESC")
  fun observeAll(): Flow<List<MemoryEntity>>

  @Query("SELECT * FROM memories WHERE forgotten = 0 ORDER BY pinned DESC, createdAtMillis DESC")
  suspend fun listAll(): List<MemoryEntity>

  @Query("SELECT * FROM memories WHERE forgotten = 0 ORDER BY id ASC")
  suspend fun listActiveForMigration(): List<MemoryEntity>

  @Query("SELECT COUNT(*) FROM memories")
  suspend fun countAll(): Int

  @Insert
  suspend fun insert(entity: MemoryEntity): Long

  @Update
  suspend fun update(entity: MemoryEntity)

  /** F12.pampai.3 (R8): aggiorna solo il testo di una riga ancora attiva, senza rischiare di riattivare `forgotten`. */
  @Query("UPDATE memories SET text = :text WHERE id = :id AND forgotten = 0")
  suspend fun updateTextIfActive(id: Long, text: String)

  @Query("UPDATE memories SET forgotten = 1 WHERE id = :id")
  suspend fun markForgotten(id: Long)

  @Query("UPDATE memories SET forgotten = 1")
  suspend fun markAllForgotten()

  @Query("UPDATE memories SET forgotten = 0 WHERE id = :id")
  suspend fun markActive(id: Long)

  @Query("DELETE FROM memories WHERE id = :id")
  suspend fun delete(id: Long)

  @Query("DELETE FROM memories")
  suspend fun deleteAll()
}

@Dao
interface ReminderDao {
  @Query("SELECT * FROM reminders ORDER BY atMillis ASC")
  fun observeAll(): Flow<List<ReminderEntity>>

  @Query("SELECT * FROM reminders WHERE enabled = 1 ORDER BY atMillis ASC")
  suspend fun listEnabled(): List<ReminderEntity>

  @Query("SELECT * FROM reminders WHERE id = :id")
  suspend fun get(id: Long): ReminderEntity?

  @Insert
  suspend fun insert(entity: ReminderEntity): Long

  @Update
  suspend fun update(entity: ReminderEntity)

  @Query("DELETE FROM reminders WHERE id = :id")
  suspend fun delete(id: Long)
}

/**
 * La versione dello schema. Costante e non un numero dentro l'annotazione perche' le migrazioni
 * (in `DatabaseModule`) devono arrivare esattamente fin qui, e un test lo verifica: alzare la
 * versione senza scrivere la migrazione vuol dire buttare le conversazioni dell'utente.
 */
const val PAMPAI_DB_VERSION = 18

@Database(
  autoMigrations = [
    androidx.room.AutoMigration(from = 4, to = 5),
    androidx.room.AutoMigration(from = 5, to = 6),
    androidx.room.AutoMigration(from = 6, to = 7),
    androidx.room.AutoMigration(from = 7, to = 8),
    // F12.pampai.4a1: la tabella `assist_history` («Dalle app»), solo aggiunta. Verificata da Migration8To9Test.
    androidx.room.AutoMigration(from = 8, to = 9),
    // F12.pampai.4a2: colonna `callerApp` + indice in `usage_events`. Verificata da Migration9To10Test.
    androidx.room.AutoMigration(from = 9, to = 10),
    // F12.pampai.4b: `assist_chats`, `assist_chat_turns` (FK CASCADE) e `assist_pending_deletes`, solo aggiunte.
    // Verificata da Migration10To11Test.
    androidx.room.AutoMigration(from = 10, to = 11),
    // F12.pampai.4c: `dictation_receipts` (ricevute senza contenuto per dettatura), solo aggiunta.
    // Verificata da Migration11To12Test.
    androidx.room.AutoMigration(from = 11, to = 12),
    // F12.pampai.19: `assist_imported_threads` (fili importati con `assist_import`, P-04; FK CASCADE su `assist_chats`),
    // solo aggiunta. Verificata da Migration12To13Test.
    androidx.room.AutoMigration(from = 12, to = 13),
    // F12.pampai.2a: `exchange_records` (FK CASCADE su `messages`), `branch_summaries` (FK CASCADE su `messages` e
    // `conversations`) e la colonna `conversations.loadedToolsJson`, solo aggiunte. Verificata da Migration13To14Test.
    androidx.room.AutoMigration(from = 13, to = 14),
    // F12.pampai.6b2-bis: le colonne `conversations.forkedFromId` e `conversations.forkedFromTitle` («Nuova chat da qui»,
    // D-2), nullabili, solo aggiunte. Verificata da Migration14To15Test.
    androidx.room.AutoMigration(from = 14, to = 15),
    // F12.pampai.5a: la trascrizione lunga per Pampa Notes (P-36a) — `assist_results`, `ai_key_states`,
    // `assist_model_approvals`, `assist_transcribe_jobs`, `assist_transcribe_spend`, `assist_transcribe_caps`, solo aggiunte.
    // Verificata da Migration15To16Test.
    androidx.room.AutoMigration(from = 15, to = 16),
    // F12.5b. Nome e durata nei lavori, data iniziale e durata nelle spese. Solo aggiunte.
    androidx.room.AutoMigration(from = 16, to = 17),
    // F12.pampai.27a: la modifica delle foto per le altre app (P-32) — `assist_image_edit_receipts`,
    // `assist_image_edit_policy` e la colonna `usage_events.costSource`, solo aggiunte. Verificata da Migration17To18Test.
    androidx.room.AutoMigration(from = 17, to = 18),
  ],
  entities = [SourceGrant::class, LearningState::class, AreaConfiguration::class, AreaModel::class, ResearchJob::class, JobGrant::class, ResearchStep::class, ResearchEvidence::class, ProfileItem::class, ProfileDependency::class, ProfileExclusion::class, BudgetCap::class, BudgetAttempt::class, ProviderCooldown::class, ForegroundActivity::class, DispatchAuditEntity::class, OperationEntity::class, ConversationEntity::class, MessageEntity::class, AttachmentEntity::class, RunEntity::class, UsageEventEntity::class, MemoryEntity::class, ReminderEntity::class, AssistHistoryEntity::class, AssistChatEntity::class, AssistChatTurnEntity::class, AssistPendingFileDeleteEntity::class, DictationReceiptEntity::class, AssistImportedThreadEntity::class, ExchangeRecordEntity::class, BranchSummaryEntity::class, AssistResultEntity::class, AiKeyStateEntity::class, AssistModelApprovalEntity::class, TranscribeJobEntity::class, TranscribePieceEntity::class, TranscribeSpendEntity::class, TranscribeCapEntity::class, ImageEditReceiptEntity::class, ImageEditPolicyEntity::class],
  version = PAMPAI_DB_VERSION,
  exportSchema = true,
)
abstract class PampaiDatabase : RoomDatabase() {
  abstract fun durable(): DurableDao
  abstract fun conversations(): ConversationDao
  abstract fun messages(): MessageDao
  abstract fun attachments(): AttachmentDao
  abstract fun runs(): RunDao
  abstract fun usageEvents(): UsageEventDao
  abstract fun memories(): MemoryDao
  abstract fun dispatches(): DispatchAuditDao
  abstract fun operations(): OperationDao
  abstract fun reminders(): ReminderDao
  abstract fun assistHistory(): AssistHistoryDao
  abstract fun assistChats(): AssistChatDao
  abstract fun dictationReceipts(): DictationReceiptDao
  abstract fun assistImportedThreads(): AssistImportedThreadDao
  abstract fun exchangeRecords(): ExchangeRecordDao
  abstract fun branchSummaries(): BranchSummaryDao
  /** F12.pampai.5a: la trascrizione lunga (DAO bloccanti, mai dal filo principale). */
  abstract fun assistResults(): AssistResultDao
  abstract fun aiKeyStates(): AiKeyStateDao
  abstract fun modelApprovals(): AssistModelApprovalDao
  abstract fun transcribeJobs(): TranscribeJobDao
  abstract fun transcribeSpend(): TranscribeSpendDao
  abstract fun transcribeCaps(): TranscribeCapDao
  /** F12.pampai.27a: ricevute e regole della modifica delle foto (DAO bloccante, mai dal filo principale). */
  abstract fun imageEdits(): ImageEditDao
}
