package dev.pampa.pampai.core.assistant.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** No destructive recovery: a dispatched row is evidence that an effect MAY have happened. */
@Entity(tableName = "tool_operations", indices = [Index(value = ["conversationId", "lineageId", "equivalence"], unique = true), Index("messageId")])
data class OperationEntity(
  @PrimaryKey val operationId: String,
  val conversationId: Long,
  val lineageId: String,
  val messageId: Long,
  val attemptId: String,
  val equivalence: String,
  val toolName: String,
  val argumentsJson: String,
  val isWrite: Boolean,
  val state: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val outputText: String? = null,
  val resultJson: String? = null,
)

/** Davanti al tentativo di una scrittura copiata, se nella chat di partenza l'aveva fatta una risposta interrotta che non si copia. */
internal const val CUT_COPY = "interrotta:"

@Dao
interface OperationDao {
  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun reserve(row: OperationEntity): Long
  @Query("SELECT * FROM tool_operations WHERE conversationId = :conversationId AND lineageId = :lineage AND equivalence = :key")
  suspend fun equivalent(conversationId: Long, lineage: String, key: String): OperationEntity?
  /** Le scritture che possono fermarne un'altra, dalla prima: quali non contano lo decide il registro (`LedgerAttempt.prepare`). */
  @Query("SELECT * FROM tool_operations WHERE conversationId = :conversationId AND lineageId = :lineage AND isWrite = 1 AND (attemptId != :attempt OR (toolName = :tool AND state IN ('DISPATCHED', 'UNCERTAIN', 'ACCEPTED', 'PARTIAL'))) ORDER BY rowid")
  suspend fun priorWrites(conversationId: Long, lineage: String, attempt: String, tool: String): List<OperationEntity>
  /**
   * Le domande con un'azione partita da una versione interrotta ([statuses]) della loro risposta. Nella copia di una chat quella
   * versione non c'e': lo dice il segno messo copiando la riga ([CUT_COPY]). Una scrittura respinta non era partita.
   */
  @Query("SELECT DISTINCT o.lineageId FROM tool_operations o LEFT JOIN messages m ON m.id = o.messageId WHERE o.conversationId = :conversationId" +
    " AND o.isWrite = 1 AND o.state != 'ERROR' AND (m.status IN (:statuses) OR instr(o.attemptId, '$CUT_COPY') = 1)")
  suspend fun interruptedLineages(conversationId: Long, statuses: Set<String>): List<String>
  @Query("SELECT * FROM tool_operations WHERE operationId = :id")
  suspend fun get(id: String): OperationEntity?
  @Query("UPDATE tool_operations SET state = :state, outputText = :text, resultJson = :result, updatedAtMillis = :now WHERE operationId = :id")
  suspend fun finish(id: String, state: String, text: String, result: String?, now: Long)
  @Query("SELECT * FROM tool_operations WHERE conversationId = :conversationId ORDER BY createdAtMillis, operationId")
  fun observe(conversationId: Long): Flow<List<OperationEntity>>
  @Query("SELECT * FROM tool_operations WHERE messageId = :messageId ORDER BY createdAtMillis, operationId")
  suspend fun forMessage(messageId: Long): List<OperationEntity>
  /**
   * F12.pampai.6b2-bis (§ 6.3b) · Le scritture di una conversazione, in **ogni** stato: «Nuova chat da qui» le copia per
   * linea, perche' nella copia il registro blocchi le stesse azioni (`priorWrites`).
   */
  @Query("SELECT * FROM tool_operations WHERE conversationId = :conversationId AND isWrite = 1 ORDER BY rowid")
  suspend fun writesOf(conversationId: Long): List<OperationEntity>
  @Query("DELETE FROM tool_operations WHERE messageId IN (:ids)")
  suspend fun deleteMessages(ids: List<Long>)
  @Query("DELETE FROM tool_operations WHERE conversationId = :id")
  suspend fun deleteConversation(id: Long)
  @Query("DELETE FROM tool_operations")
  suspend fun deleteAll()
}
