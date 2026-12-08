package dev.pampa.pampai.core.assistant.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * F12.pampai.4a1 · Una domanda di un'altra app come la ricorda PampAI («Dalle app»): una riga per
 * `AiAssistHistoryEntry` dell'engine, con tutti i suoi campi. La consegna l'ospite (`AiAssistHost`) a
 * fine domanda; l'esecutore non scrive qui. Le ricevute stanno in [receiptsJson] (una lista JSON di
 * `{line, app, outcome}`), la pagina **mai**: solo il suo titolo e il suo indirizzo, se l'app li ha mandati.
 *
 * [untrusted] e' il segno della domanda non fidata (contratto F8.123d, promessa 4): una voce con quel
 * segno resta non fidata anche riletta.
 */
@Entity(tableName = "assist_history", indices = [Index("app"), Index("atMillis")])
data class AssistHistoryEntity(
  @PrimaryKey val requestId: String,
  /** Il pacchetto dell'app che ha chiesto, dal sistema. */
  val app: String,
  val appName: String,
  val atMillis: Long,
  /** answer, rewrite, summarize, translate. */
  val kind: String,
  val style: String?,
  /** La domanda (o il testo di partenza) intera, gia' ripulita dall'ospite. */
  val question: String,
  val inputChars: Int,
  val pageTitle: String?,
  val answer: String,
  val receiptsJson: String?,
  /** done, o il codice dell'errore (anche cancelled). */
  val outcome: String,
  val pageAddress: String?,
  /** foreground o background. */
  val origin: String,
  val untrusted: Boolean,
)

/** Riepilogo aggregato delle voci «Dalle app» per pacchetto (senza caricare testi di domande o risposte). */
data class AssistAppHistoryCount(
  val app: String,
  val count: Int,
  val appName: String?,
)

@Dao
interface AssistHistoryDao {
  /** La stessa domanda consegnata due volte resta una riga sola. */
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: AssistHistoryEntity)

  @Query("SELECT * FROM assist_history ORDER BY atMillis DESC, requestId DESC")
  suspend fun listAll(): List<AssistHistoryEntity>

  @Query("SELECT * FROM assist_history WHERE app = :app ORDER BY atMillis DESC, requestId DESC")
  suspend fun listByApp(app: String): List<AssistHistoryEntity>

  @Query("SELECT * FROM assist_history WHERE requestId = :requestId")
  suspend fun get(requestId: String): AssistHistoryEntity?

  @Query("SELECT * FROM assist_history ORDER BY atMillis DESC, requestId DESC")
  fun observeAll(): Flow<List<AssistHistoryEntity>>

  @Query("SELECT app, COUNT(*) AS count, MAX(appName) AS appName FROM assist_history GROUP BY app")
  fun observeAppCounts(): Flow<List<AssistAppHistoryCount>>

  /** F12.pampai.6a · Gli id delle voci, per l'indice di ricerca (`PampaiSearchIndex`), senza caricarne i testi. */
  @Query("SELECT requestId FROM assist_history ORDER BY atMillis DESC, requestId DESC")
  suspend fun requestIds(): List<String>

  /** F12.pampai.6a · Quante voci: l'indice di ricerca confronta il suo conto all'avvio. */
  @Query("SELECT COUNT(*) FROM assist_history")
  suspend fun count(): Int

  /** F12.pampai.6a · Il nome dell'app piu' recente che l'ospite ha consegnato per [app] (per le chat nell'indice). */
  @Query("SELECT appName FROM assist_history WHERE app = :app ORDER BY atMillis DESC LIMIT 1")
  suspend fun latestAppName(app: String): String?

  @Query("DELETE FROM assist_history WHERE requestId = :requestId")
  suspend fun deleteById(requestId: String)

  @Query("DELETE FROM assist_history WHERE app = :app")
  suspend fun deleteByApp(app: String)

  @Query("DELETE FROM assist_history")
  suspend fun deleteAll()
}
