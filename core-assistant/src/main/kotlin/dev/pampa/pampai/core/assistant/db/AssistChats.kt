package dev.pampa.pampai.core.assistant.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** F12.pampai.4b · Da dove viene una chat di `assist_chats`: i file (.4b), le chat di testo (.4c), i fili importati (.19). */
const val ASSIST_SOURCE_FILE = "assist_file"
const val ASSIST_SOURCE_TEXT = "assist_text"
const val ASSIST_SOURCE_IMPORT = "assist_import"

/**
 * F12.pampai.4b · Una chat di un'altra app (Room v11): la voce `AiAssistChatRecord` dell'engine campo per campo (la
 * copia del file appiattita nelle colonne `file*`, l'ultima domanda nelle colonne `last*`), piu' i metadati di PampAI
 * pensati anche per .4c (chat di testo) e .19 (import): da dove viene ([sourceKind]), il titolo, gli strumenti
 * (**spenti di serie**, [toolsEnabled]) e il modello scelto per la chat.
 *
 * [filePath] e' il percorso della copia, con un nome a caso: mai il nome del file dell'utente (SEC-35). [fileName] e
 * [fileType] restano anche dopo la scadenza della copia ([fileRemovedAtMillis]), come `AiAssistChatRecord.fileName`.
 * [untrusted] e' il segno non fidato della chat (promessa 4 del contratto): resta per sempre.
 */
@Entity(tableName = "assist_chats", indices = [Index("owner")])
data class AssistChatEntity(
  @PrimaryKey val chatId: String,
  /** Il pacchetto dell'app che l'ha creata, dal sistema. */
  val owner: String,
  val ready: Boolean,
  val createdAtMillis: Long,
  @ColumnInfo(defaultValue = "0") val text: Boolean = false,
  @ColumnInfo(defaultValue = "0") val untrusted: Boolean = false,
  @ColumnInfo(defaultValue = "'$ASSIST_SOURCE_FILE'") val sourceKind: String = ASSIST_SOURCE_FILE,
  val title: String? = null,
  @ColumnInfo(defaultValue = "0") val toolsEnabled: Boolean = false,
  val selectedProvider: String? = null,
  val selectedModel: String? = null,
  val filePath: String? = null,
  val fileName: String? = null,
  val fileType: String? = null,
  val fileForm: String? = null,
  val fileMime: String? = null,
  val fileBytes: Long? = null,
  val fileSha256: String? = null,
  val filePageFrom: Int? = null,
  val filePageTo: Int? = null,
  val filePageOf: Int? = null,
  val fileChars: Int? = null,
  val fileUntilMillis: Long? = null,
  val fileRemovedAtMillis: Long? = null,
  @ColumnInfo(defaultValue = "0") val questions: Int = 0,
  val lastAtMillis: Long? = null,
  val lastQuestion: String? = null,
  val lastAnswer: String? = null,
  val lastOutcome: String? = null,
  /** `AiAssistChatLast.requestId` (R6-C2): l'identita' dell'ultima domanda, per riprendere solo il proprio biglietto. */
  val lastRequestId: String? = null,
  val fileTokens: Int? = null,
) {
  /** Il nome e il percorso non vanno nei log (SEC-35). */
  override fun toString(): String = "AssistChatEntity(ready=$ready, untrusted=$untrusted, form=$fileForm, questions=$questions)"
}

/**
 * F12.pampai.4b · Un turno di una chat (l'engine tiene solo l'ultimo: la storia la salva PampAI). [origin] e'
 * `AiAssistChatTurn.OriginApp` («app») o `OriginPampai` («pampai»). [fence] e' il sigillo dei blocchi di dati con cui il
 * turno e' partito se era non fidato (`Exchange.fence`, promessa 7 del contratto): ricostruendo la storia l'orchestratore
 * rifa' quei blocchi col sigillo nuovo. Si cancella insieme alla chat (`ON DELETE CASCADE`).
 */
@Entity(
  tableName = "assist_chat_turns",
  foreignKeys = [ForeignKey(entity = AssistChatEntity::class, parentColumns = ["chatId"], childColumns = ["chatId"], onDelete = ForeignKey.CASCADE)],
  indices = [Index("chatId")],
)
data class AssistChatTurnEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val chatId: String,
  val seq: Int,
  val createdAtMillis: Long,
  val origin: String,
  val question: String,
  val answer: String,
  /** done, o il codice dell'errore. */
  val outcome: String,
  val untrusted: Boolean,
  val fence: String?,
  val receiptsJson: String? = null,
  val requestId: String? = null,
) {
  override fun toString(): String = "AssistChatTurnEntity(seq=$seq, origin=$origin, done=${outcome == "done"}, untrusted=$untrusted)"
}

/**
 * F12.pampai.4b · Una cancellazione di una copia non riuscita (P-15): resta qui, anche dopo un riavvio, finche' il file
 * non e' davvero sparito. [lastErrorKind] e' solo il tipo dell'errore, mai il messaggio.
 */
@Entity(tableName = "assist_pending_deletes")
data class AssistPendingFileDeleteEntity(
  @PrimaryKey val path: String,
  val createdAtMillis: Long,
  val attempts: Int,
  val lastErrorKind: String?,
) {
  override fun toString(): String = "AssistPendingFileDeleteEntity(attempts=$attempts, error=$lastErrorKind)"
}

/**
 * F12.pampai.6a · Un turno di una chat come lo legge l'indice di ricerca: domanda e risposta **tagliate in SQL**
 * (`substr`), cosi' anche un turno enorme non riempie mai una `CursorWindow` (la guardia di F12.pampai.19).
 */
data class AssistChatTurnExcerpt(
  val origin: String,
  val question: String,
  val answer: String,
) {
  /** Mai testi nei log (SEC-35). */
  override fun toString(): String = "AssistChatTurnExcerpt(origin=$origin)"
}

/** F12.pampai.4b · Le chat delle altre app, i loro turni e le cancellazioni da riprovare. */
@Dao
interface AssistChatDao {
  @Query("SELECT * FROM assist_chats WHERE chatId = :chatId")
  suspend fun get(chatId: String): AssistChatEntity?

  @Query("SELECT * FROM assist_chats ORDER BY COALESCE(lastAtMillis, createdAtMillis) DESC, chatId DESC")
  suspend fun all(): List<AssistChatEntity>

  @Query("SELECT * FROM assist_chats WHERE owner = :owner ORDER BY createdAtMillis DESC")
  suspend fun byOwner(owner: String): List<AssistChatEntity>

  @Query("SELECT * FROM assist_chats ORDER BY COALESCE(lastAtMillis, createdAtMillis) DESC, chatId DESC")
  fun observeAll(): Flow<List<AssistChatEntity>>

  @Query("SELECT * FROM assist_chats WHERE chatId = :chatId")
  fun observe(chatId: String): Flow<AssistChatEntity?>

  /**
   * Inserisce o aggiorna la riga **senza cancellarla**: un `INSERT OR REPLACE` toglierebbe la riga di prima e con lei,
   * per la cascata, tutti i turni della chat.
   */
  @Upsert
  suspend fun upsert(entity: AssistChatEntity)

  @Query("DELETE FROM assist_chats WHERE chatId = :chatId")
  suspend fun delete(chatId: String)

  @Query("SELECT filePath FROM assist_chats WHERE filePath IS NOT NULL")
  suspend fun filePaths(): List<String>

  @Query("UPDATE assist_chats SET toolsEnabled = :enabled WHERE chatId = :chatId AND untrusted = 0")
  suspend fun setToolsEnabled(chatId: String, enabled: Boolean): Int

  @Query("UPDATE assist_chats SET selectedProvider = :provider, selectedModel = :model WHERE chatId = :chatId")
  suspend fun setSelectedModel(chatId: String, provider: String?, model: String?)

  /** Il termine nuovo della copia, solo se la copia c'e' ancora. */
  @Query("UPDATE assist_chats SET fileUntilMillis = :untilMillis WHERE chatId = :chatId AND filePath IS NOT NULL")
  suspend fun renewFileExpiry(chatId: String, untilMillis: Long): Int

  @Query("UPDATE assist_chats SET fileTokens = :tokens WHERE chatId = :chatId")
  suspend fun setFileTokens(chatId: String, tokens: Int)

  /** F12.pampai.4c: salva il titolo di una chat di testo una sola volta, alla prima domanda (se ancora assente). */
  @Query("UPDATE assist_chats SET title = :title WHERE chatId = :chatId AND title IS NULL")
  suspend fun setTitleIfAbsent(chatId: String, title: String): Int

  @Query(
    "UPDATE assist_chats SET questions = questions + 1, lastAtMillis = :atMillis, lastQuestion = :question, lastAnswer = :answer, " +
      "lastOutcome = :outcome, lastRequestId = :requestId WHERE chatId = :chatId",
  )
  suspend fun recordQuestion(chatId: String, question: String, answer: String, outcome: String, atMillis: Long, requestId: String?)

  /**
   * G2-02: aggiorna `last*` senza incrementare `questions` quando `recordTextChat` dell'host (es. «Ferma»/watchdog)
   * ha gia' contato questa `requestId` prima del `finally` di `saveTextTurn`.
   */
  @Query(
    "UPDATE assist_chats SET lastAtMillis = :atMillis, lastQuestion = :question, lastAnswer = :answer, " +
      "lastOutcome = :outcome, lastRequestId = :requestId WHERE chatId = :chatId",
  )
  suspend fun updateLastWithoutCount(chatId: String, question: String, answer: String, outcome: String, atMillis: Long, requestId: String?)

  /** G2-02: allinea `lastOutcome` e l'esito del turno a `timeout` quando il watchdog dell'host arriva dopo `saveTextTurn`. */
  @Query("UPDATE assist_chats SET lastOutcome = :outcome WHERE chatId = :chatId AND lastRequestId = :requestId")
  suspend fun updateLastOutcome(chatId: String, requestId: String, outcome: String)

  @Query("UPDATE assist_chat_turns SET outcome = :outcome WHERE chatId = :chatId AND requestId = :requestId")
  suspend fun updateTurnOutcome(chatId: String, requestId: String, outcome: String)

  /** L4: una domanda contata senza toccare `last` (ne e' gia' arrivata una piu' nuova). */
  @Query("UPDATE assist_chats SET questions = questions + 1 WHERE chatId = :chatId")
  suspend fun countQuestion(chatId: String)

  /** L9: la copia non c'e' piu' (scaduta o sparita dal disco): la chat continua senza il file. */
  @Query("UPDATE assist_chats SET filePath = NULL, fileRemovedAtMillis = :atMillis WHERE chatId = :chatId AND filePath IS NOT NULL")
  suspend fun expireFile(chatId: String, atMillis: Long): Int

  /** L4: il numero del turno della domanda [requestId] nella chat, se c'e'. */
  @Query("SELECT MAX(seq) FROM assist_chat_turns WHERE chatId = :chatId AND requestId = :requestId")
  suspend fun turnSeq(chatId: String, requestId: String): Int?

  /** F12.pampai.4c: deduplicazione turno per `(chatId, requestId)` dentro la transazione di `appendTurn`. */
  @Query("SELECT * FROM assist_chat_turns WHERE chatId = :chatId AND requestId = :requestId LIMIT 1")
  suspend fun turnByRequestId(chatId: String, requestId: String): AssistChatTurnEntity?

  @Query("SELECT * FROM assist_chat_turns WHERE chatId = :chatId ORDER BY seq ASC, id ASC")
  suspend fun turns(chatId: String): List<AssistChatTurnEntity>

  @Query("SELECT * FROM assist_chat_turns WHERE chatId = :chatId ORDER BY seq ASC, id ASC")
  fun observeTurns(chatId: String): Flow<List<AssistChatTurnEntity>>

  @Query("SELECT COALESCE(MAX(seq), 0) FROM assist_chat_turns WHERE chatId = :chatId")
  suspend fun lastSeq(chatId: String): Int

  @Query("SELECT COUNT(*) FROM assist_chat_turns WHERE chatId = :chatId")
  suspend fun countTurns(chatId: String): Int

  /** F12.pampai.19: controlla in O(1) se la chat ha gia' turni locali di PampAI senza caricarne il testo. */
  @Query("SELECT EXISTS(SELECT 1 FROM assist_chat_turns WHERE chatId = :chatId AND origin = :origin)")
  suspend fun hasTurnWithOrigin(chatId: String, origin: String): Boolean

  @Insert
  suspend fun insertTurn(turn: AssistChatTurnEntity): Long

  @Query("DELETE FROM assist_chat_turns WHERE chatId = :chatId")
  suspend fun deleteTurns(chatId: String)

  /** F12.pampai.6a · Gli id delle chat pronte, per l'indice di ricerca (`PampaiSearchIndex`). */
  @Query("SELECT chatId FROM assist_chats WHERE ready = 1 ORDER BY createdAtMillis ASC, chatId ASC")
  suspend fun chatIds(): List<String>

  /** F12.pampai.6a · Quante chat pronte: l'indice di ricerca confronta il suo conto all'avvio. */
  @Query("SELECT COUNT(*) FROM assist_chats WHERE ready = 1")
  suspend fun count(): Int

  /**
   * F12.pampai.6a · I turni della chat per l'indice di ricerca, al piu' [limit], con domanda e risposta tagliate a
   * [chars] caratteri **dentro SQLite** (mai una riga intera in una `CursorWindow`).
   */
  @Query(
    "SELECT origin, substr(question, 1, :chars) AS question, substr(answer, 1, :chars) AS answer " +
      "FROM assist_chat_turns WHERE chatId = :chatId ORDER BY seq ASC, id ASC LIMIT :limit",
  )
  suspend fun turnExcerpts(chatId: String, chars: Int, limit: Int): List<AssistChatTurnExcerpt>

  /**
   * F12.pampai.6a (B3) · I turni locali scritti in PampAI («Continua in PampAI», `origin != :excludedOrigin`),
   * filtrati **in SQL** cosi' un filo importato con oltre [limit] turni dell'app non taglia mai fuori i turni locali;
   * domanda e risposta tagliate a [chars] caratteri dentro SQLite (guardia `CursorWindow`).
   */
  @Query(
    "SELECT origin, substr(question, 1, :chars) AS question, substr(answer, 1, :chars) AS answer " +
      "FROM assist_chat_turns WHERE chatId = :chatId AND origin != :excludedOrigin " +
      "ORDER BY seq DESC, id DESC LIMIT :limit",
  )
  suspend fun localTurnExcerpts(chatId: String, excludedOrigin: String, chars: Int, limit: Int): List<AssistChatTurnExcerpt>

  @Query("SELECT * FROM assist_pending_deletes WHERE path = :path")
  suspend fun pending(path: String): AssistPendingFileDeleteEntity?

  @Query("SELECT path FROM assist_pending_deletes ORDER BY createdAtMillis ASC, path ASC")
  suspend fun pendingPaths(): List<String>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPending(entity: AssistPendingFileDeleteEntity)

  @Query("DELETE FROM assist_pending_deletes WHERE path = :path")
  suspend fun deletePending(path: String)
}
