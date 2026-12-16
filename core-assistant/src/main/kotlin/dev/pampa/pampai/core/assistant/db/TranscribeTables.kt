package dev.pampa.pampai.core.assistant.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query
import androidx.room.Upsert

/*
 * F12.pampai.5a · Room v16: le tabelle della trascrizione lunga per Pampa Notes (`assist_transcribe` v1, P-36a), solo
 * aggiunte (`AutoMigration(15, 16)`, verificata da `Migration15To16Test`). I DAO sono **bloccanti**: le interfacce
 * dell'engine (`AiAssistAtomicTranscribeJobs`, `AiAssistResultIndex`) non sono `suspend`, e la riga, la prenotazione e il
 * saldo si scrivono in una sola transazione (`runInTransaction`). Non si chiamano mai dal filo principale.
 *
 * Privacy: nessun `toString` stampa testo, titoli, indirizzi dell'audio o il corpo di un lavoro.
 */

/**
 * L'indice durevole dei risultati `edit` e `transcript` (`AiAssistResultIndex`, P-31a): una riga per voce, scritta a ogni
 * pubblicazione, rinnovo, rilascio, revoca e scadenza. All'avvio di PampAI lo legge `AiAssistResultRegistry.sweep`.
 */
@Entity(tableName = "assist_results", primaryKeys = ["id"], indices = [Index("packageName"), Index("expiresAtMillis")])
data class AssistResultEntity(
  val id: String,
  val packageName: String,
  val uid: Int,
  val kind: String,
  val mime: String,
  val file: String,
  val bytes: Long,
  val sha256: String,
  val mode: String,
  val createdAtMillis: Long,
  val expiresAtMillis: Long,
  @ColumnInfo(defaultValue = "NULL") val grantUntilMillis: Long? = null,
  @ColumnInfo(defaultValue = "NULL") val opId: String? = null,
  @ColumnInfo(defaultValue = "aria") val name: String = "aria",
  @ColumnInfo(defaultValue = "NULL") val need: String? = null,
) {
  override fun toString(): String = "AssistResultEntity(kind=$kind, mime=$mime, bytes=$bytes, mode=$mode)"
}

@Dao
interface AssistResultDao {
  @Query("SELECT * FROM assist_results WHERE id = :id")
  fun get(id: String): AssistResultEntity?

  @Query("SELECT * FROM assist_results ORDER BY createdAtMillis ASC")
  fun all(): List<AssistResultEntity>

  @Upsert
  fun upsert(entity: AssistResultEntity)

  @Query("DELETE FROM assist_results WHERE id = :id")
  fun delete(id: String)
}

/**
 * Lo stato di una chiave Gemini o Groq (P-31c, decisioni G3 e H5): l'impronta **dell'impronta** della chiave (mai la
 * chiave, mai l'impronta dell'engine), la revisione che cresce a ogni chiave nuova (`AiAssistTranscribeService.keyRevision`,
 * stabile fra i riavvii) e la copia della risposta dell'utente (`AiKeyBilling.id`). Una chiave nuova riparte da `unknown`.
 */
@Entity(tableName = "ai_key_states", primaryKeys = ["provider"])
data class AiKeyStateEntity(
  val provider: String,
  val keyPrint: String,
  val keyRevision: Long,
  @ColumnInfo(defaultValue = "unknown") val billing: String = "unknown",
  val updatedAtMillis: Long,
) {
  override fun toString(): String = "AiKeyStateEntity(provider=$provider, keyRevision=$keyRevision, billing=$billing)"
}

@Dao
interface AiKeyStateDao {
  @Query("SELECT * FROM ai_key_states WHERE provider = :provider")
  fun get(provider: String): AiKeyStateEntity?

  @Query("SELECT * FROM ai_key_states")
  fun all(): List<AiKeyStateEntity>

  @Upsert
  fun upsert(entity: AiKeyStateEntity)
}

/**
 * Il sì permanente al prezzo sconosciuto («Non chiedere più», P-36 § 4, decisione G2): per app, servizio **e modello**. Un
 * altro modello dello stesso servizio richiede di nuovo la conferma.
 */
@Entity(tableName = "assist_model_approvals", primaryKeys = ["packageName", "service", "model"])
data class AssistModelApprovalEntity(
  val packageName: String,
  val service: String,
  val model: String,
  val approvedAtMillis: Long,
  @ColumnInfo(defaultValue = "0") val consentRevision: Long = 0,
)

@Dao
interface AssistModelApprovalDao {
  @Query("SELECT COUNT(*) > 0 FROM assist_model_approvals WHERE packageName = :packageName AND service = :service AND model = :model")
  fun approved(packageName: String, service: String, model: String): Boolean

  @Query("SELECT * FROM assist_model_approvals WHERE packageName = :pkg AND service = :service AND model = :model")
  fun get(pkg: String, service: String, model: String): AssistModelApprovalEntity?

  @Query("DELETE FROM assist_model_approvals WHERE service = :service AND model != :selected")
  fun clearOtherModels(service: String, selected: String)

  @Query("DELETE FROM assist_model_approvals WHERE service = :service")
  fun clearService(service: String)

  @Query("SELECT * FROM assist_model_approvals ORDER BY approvedAtMillis ASC")
  fun all(): List<AssistModelApprovalEntity>

  @Upsert
  fun upsert(entity: AssistModelApprovalEntity)

  @Query("""DELETE FROM assist_model_approvals WHERE packageName = :pkg AND service = :service
    AND model = :model AND approvedAtMillis = :since""")
  fun revoke(pkg: String, service: String, model: String, since: Long)

  @Query("DELETE FROM assist_model_approvals WHERE packageName = :packageName")
  fun deleteFor(packageName: String)
}

/**
 * Un lavoro di trascrizione (`AiAssistAtomicTranscribeJobs`): le colonne che servono a cercare e a contare (stato, pezzi
 * fatti, spesa attestata, scadenza, tentativo aperto, risultato parziale) e i metadati dell'engine in [body]. Il testo e le parole stanno in blocchi separati.
 */
@Entity(
  tableName = "assist_transcribe_jobs",
  primaryKeys = ["packageName", "jobId"],
  indices = [Index("state"), Index("attemptId")],
)
data class TranscribeJobEntity(
  val packageName: String,
  val jobId: String,
  val createdAt: Long,
  val state: String,
  @ColumnInfo(defaultValue = "NULL") val reason: String? = null,
  @ColumnInfo(defaultValue = "NULL") val folderKey: String? = null,
  @ColumnInfo(defaultValue = "0") val chunksDone: Int = 0,
  @ColumnInfo(defaultValue = "0") val chunksTotal: Int = 0,
  @ColumnInfo(defaultValue = "0") val spentMicros: Long = 0,
  @ColumnInfo(defaultValue = "0") val reservedMicros: Long = 0,
  @ColumnInfo(defaultValue = "0") val uncertainMicros: Long = 0,
  @ColumnInfo(defaultValue = "USD") val currency: String = "USD",
  val expiresAt: Long,
  @ColumnInfo(defaultValue = "NULL") val finishedAt: Long? = null,
  @ColumnInfo(defaultValue = "NULL") val attemptId: String? = null,
  @ColumnInfo(defaultValue = "0") val dispatched: Boolean = false,
  @ColumnInfo(defaultValue = "NULL") val partialAt: Long? = null,
  @ColumnInfo(defaultValue = "NULL") val resultId: String? = null,
  @ColumnInfo(defaultValue = "0") val released: Boolean = false,
  val updatedAtMillis: Long,
  val body: String,
  @ColumnInfo(defaultValue = "0") val segmentCount: Int = 0,
  @ColumnInfo(defaultValue = "NULL") val folderLabel: String? = null,
  @ColumnInfo(defaultValue = "NULL") val durationMillis: Long? = null,
) {
  override fun toString(): String =
    "TranscribeJobEntity(state=$state, reason=$reason, chunksDone=$chunksDone/$chunksTotal, released=$released)"
}

/** Blocco di un pezzo, limitato a 128 KiB anche se un solo segmento contiene migliaia di parole. */
@Entity(tableName = "assist_transcribe_pieces", primaryKeys = ["packageName", "jobId", "createdAt", "piece", "page"])
class TranscribePieceEntity(
  val packageName: String,
  val jobId: String,
  val createdAt: Long,
  val piece: Int,
  val page: Int,
  val payload: ByteArray,
)

/** Solo i metadati che il registro può leggere, anche per un lavoro ancora senza tentativi. */
class TranscriptionHeader(
  val packageName: String, val jobId: String, val createdAt: Long, val folderKey: String?,
  val folderLabel: String?, val durationMillis: Long?, val reason: String?,
)

@Dao
interface TranscribeJobDao {
  @Query("""SELECT packageName, jobId, createdAt, folderKey, folderLabel, durationMillis, reason
    FROM assist_transcribe_jobs WHERE released = 0 ORDER BY createdAt""")
  fun headers(): List<TranscriptionHeader>

  @Query("UPDATE assist_transcribe_jobs SET folderLabel = NULL WHERE packageName = :pkg AND folderLabel IS NOT NULL")
  fun clearLabels(pkg: String)

  @Query("SELECT * FROM assist_transcribe_jobs WHERE packageName = :packageName AND jobId = :jobId")
  fun get(packageName: String, jobId: String): TranscribeJobEntity?

  @Query("SELECT * FROM assist_transcribe_jobs ORDER BY createdAt ASC, jobId ASC")
  fun all(): List<TranscribeJobEntity>

  @androidx.room.Insert
  fun append(pages: List<TranscribePieceEntity>)

  @Query("SELECT * FROM assist_transcribe_pieces WHERE packageName = :pkg AND jobId = :id AND createdAt = :created ORDER BY piece, page")
  fun pieces(pkg: String, id: String, created: Long): List<TranscribePieceEntity>

  /** Le pagine negative contengono solo il testo dei pezzi, le altre i segmenti con le parole. */
  @Query("""SELECT * FROM assist_transcribe_pieces WHERE packageName = :pkg AND jobId = :id
    AND createdAt = :created AND (page < 0) = :texts ORDER BY piece, page""")
  fun pages(pkg: String, id: String, created: Long, texts: Boolean): List<TranscribePieceEntity>

  @Query("DELETE FROM assist_transcribe_pieces WHERE packageName = :pkg AND jobId = :id")
  fun clearPieces(pkg: String, id: String)

  @Query("SELECT EXISTS(SELECT 1 FROM assist_transcribe_jobs WHERE packageName = :pkg AND reason = 'uncertain_spend' AND jobId != :id)")
  fun unresolved(pkg: String, id: String): Boolean

  @Upsert
  fun upsert(entity: TranscribeJobEntity)

  @Query("DELETE FROM assist_transcribe_jobs WHERE packageName = :packageName AND jobId = :jobId")
  fun delete(packageName: String, jobId: String)
}

/**
 * Il registro delle spese della trascrizione: un tentativo per riga (l'`attemptId` dell'engine), con app, cartella
 * (`budget.key`) e lavoro. [outcome]: `reserved` (prenotato), `dispatched` (partito: il marcatore prima del primo byte),
 * `charged` (risposta, costo attestato o stimato), `not_dispatched` (mai partito, spesa zero), `uncertain` (esito economico
 * ignoto: conta come speso finche' l'utente non decide, e ferma i lavori a pagamento della stessa app, `charge_unresolved`).
 */
@Entity(
  tableName = "assist_transcribe_spend",
  primaryKeys = ["attemptId"],
  indices = [Index("packageName", "folderKey"), Index("packageName", "jobId"), Index("service", "model", "settledAtMillis")],
)
data class TranscribeSpendEntity(
  val attemptId: String,
  val packageName: String,
  @ColumnInfo(defaultValue = "NULL") val folderKey: String? = null,
  val jobId: String,
  val service: String,
  val model: String,
  @ColumnInfo(defaultValue = "0") val keyRevision: Long = 0,
  @ColumnInfo(defaultValue = "0") val pieceIndex: Int = 0,
  @ColumnInfo(defaultValue = "0") val durationMillis: Long = 0,
  @ColumnInfo(defaultValue = "0") val reservedMicros: Long = 0,
  @ColumnInfo(defaultValue = "NULL") val chargedMicros: Long? = null,
  @ColumnInfo(defaultValue = "USD") val currency: String = "USD",
  val outcome: String,
  val createdAtMillis: Long,
  @ColumnInfo(defaultValue = "NULL") val settledAtMillis: Long? = null,
  @ColumnInfo(defaultValue = "0") val tariffSample: Boolean = false,
  @ColumnInfo(defaultValue = "NULL") val folderLabel: String? = null,
  @ColumnInfo(defaultValue = "NULL") val jobCreatedAtMillis: Long? = null,
  @ColumnInfo(defaultValue = "NULL") val jobDurationMillis: Long? = null,
) {
  override fun toString() = "TranscribeSpendEntity(outcome=$outcome)"
}

class TranscribeTotals(
  val spent: Long, val reserved: Long, val uncertain: Long, val estimated: Boolean, val unknown: Boolean,
)

@Dao
interface TranscribeSpendDao {
  /** Stesse regole del registro, senza caricare i tentativi nella pagina Consumi. */
  @Query("""SELECT
    COALESCE(SUM(CASE outcome WHEN 'charged' THEN COALESCE(chargedMicros, reservedMicros)
      WHEN 'uncertain' THEN reservedMicros ELSE 0 END), 0) AS spent,
    COALESCE(SUM(CASE WHEN outcome IN ('reserved','dispatched') THEN reservedMicros ELSE 0 END), 0) AS reserved,
    COALESCE(SUM(CASE WHEN outcome = 'uncertain' THEN reservedMicros ELSE 0 END), 0) AS uncertain,
    COUNT(CASE WHEN outcome = 'charged' AND chargedMicros IS NULL AND reservedMicros > 0 THEN 1 END) > 0 AS estimated,
    COUNT(CASE WHEN outcome IN ('charged','uncertain') AND chargedMicros IS NULL AND reservedMicros = 0 THEN 1 END) > 0 AS unknown
    FROM assist_transcribe_spend""")
  fun totals(): kotlinx.coroutines.flow.Flow<TranscribeTotals>

  @Query("""SELECT * FROM assist_transcribe_spend WHERE packageName = :pkg AND jobId = :job
    AND jobCreatedAtMillis = :created AND pieceIndex = :piece AND outcome = 'uncertain'
    ORDER BY rowid DESC LIMIT 1""")
  fun lastUncertain(pkg: String, job: String, created: Long, piece: Int): TranscribeSpendEntity?

  @Query("UPDATE assist_transcribe_spend SET folderLabel = NULL WHERE packageName = :pkg AND folderLabel IS NOT NULL")
  fun clearLabels(pkg: String)

  @Query("""SELECT * FROM assist_transcribe_spend WHERE packageName = :pkg AND service = :service AND model = :model
    AND COALESCE(settledAtMillis, createdAtMillis) >= :start AND COALESCE(settledAtMillis, createdAtMillis) < :end""")
  fun monthly(pkg: String, service: String, model: String, start: Long, end: Long): List<TranscribeSpendEntity>

  @Query("SELECT * FROM assist_transcribe_spend WHERE attemptId = :attemptId")
  fun get(attemptId: String): TranscribeSpendEntity?

  @Query("SELECT * FROM assist_transcribe_spend ORDER BY createdAtMillis ASC")
  fun all(): List<TranscribeSpendEntity>

  @Query("SELECT * FROM assist_transcribe_spend WHERE packageName = :packageName ORDER BY createdAtMillis ASC")
  fun forApp(packageName: String): List<TranscribeSpendEntity>

  @Query("""SELECT * FROM assist_transcribe_spend WHERE service = :service AND model = :model
    AND outcome = 'charged' AND chargedMicros > 0 AND durationMillis > 0 AND tariffSample
    ORDER BY settledAtMillis DESC, attemptId DESC LIMIT 5""")
  fun observations(service: String, model: String): List<TranscribeSpendEntity>

  @Upsert
  fun upsert(entity: TranscribeSpendEntity)

  @Query("DELETE FROM assist_transcribe_spend WHERE createdAtMillis < :millis AND outcome IN ('charged', 'not_dispatched')")
  fun deleteSettledBefore(millis: Long)
}

/**
 * Tetti cumulativi per app ([folderKey] vuoto) o per cartella. Solo il nome fornito dall'app si mostra nel registro.
 */
@Entity(tableName = "assist_transcribe_caps", primaryKeys = ["packageName", "folderKey"])
data class TranscribeCapEntity(
  val packageName: String,
  @ColumnInfo(defaultValue = "") val folderKey: String = "",
  val capMicros: Long,
  @ColumnInfo(defaultValue = "USD") val currency: String = "USD",
  val updatedAtMillis: Long,
  @ColumnInfo(defaultValue = "NULL") val folderLabel: String? = null,
) {
  override fun toString() = "TranscribeCapEntity(capMicros=$capMicros)"
}

@Dao
interface TranscribeCapDao {
  @Query("UPDATE assist_transcribe_caps SET folderLabel = NULL WHERE packageName = :pkg AND folderLabel IS NOT NULL")
  fun clearLabels(pkg: String)

  @Query("SELECT * FROM assist_transcribe_caps")
  fun all(): List<TranscribeCapEntity>

  @Query("SELECT * FROM assist_transcribe_caps WHERE packageName = :packageName AND folderKey = :folderKey")
  fun get(packageName: String, folderKey: String): TranscribeCapEntity?

  @Upsert
  fun upsert(entity: TranscribeCapEntity)

  @Query("DELETE FROM assist_transcribe_caps WHERE packageName = :packageName AND folderKey = :folderKey")
  fun delete(packageName: String, folderKey: String)
}
