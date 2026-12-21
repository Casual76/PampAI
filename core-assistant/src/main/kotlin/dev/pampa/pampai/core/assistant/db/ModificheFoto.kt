package dev.pampa.pampai.core.assistant.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import dev.pampa.pampai.core.assistant.durable.BudgetAttempt

/*
 * F12.pampai.27a · Room v18: le tabelle della modifica delle foto per le altre app (`assist_image_edit` v1, P-32), solo
 * aggiunte (`AutoMigration(17, 18)`, verificata da `Migration17To18Test`). I DAO sono **bloccanti** come quelli della
 * trascrizione: le ricevute dell'engine non sono `suspend`, e ricevuta, prenotazione e saldo si scrivono in una sola
 * transazione. Non si chiamano mai dal filo principale.
 *
 * Privacy: mai foto, maschere, istruzioni, indirizzi o frasi del servizio. Nessun `toString` stampa chiavi o `opId`.
 */

/**
 * La ricevuta durevole di una modifica: i 22 campi di `AiAssistImageEditReceipt`, e in piu' [dispatchAtMillis], l'ora in
 * cui il trasporto e' partito, scritta **prima del primo byte**. E' quello che distingue, dopo la morte del processo, una
 * modifica mai partita da una che puo' essere costata.
 */
@Entity(
  tableName = "assist_image_edit_receipts",
  primaryKeys = ["key"],
  indices = [Index(value = ["packageName", "opId"], unique = true)],
)
data class ImageEditReceiptEntity(
  @ColumnInfo(defaultValue = "") val key: String,
  @ColumnInfo(defaultValue = "") val packageName: String,
  @ColumnInfo(defaultValue = "") val opId: String,
  @ColumnInfo(defaultValue = "0") val atMillis: Long,
  @ColumnInfo(defaultValue = "") val state: String,
  @ColumnInfo(defaultValue = "0") val accepted: Boolean,
  @ColumnInfo(defaultValue = "0") val spent: Boolean,
  @ColumnInfo(defaultValue = "NULL") val outcome: String? = null,
  @ColumnInfo(defaultValue = "NULL") val reason: String? = null,
  @ColumnInfo(defaultValue = "NULL") val retryAfterMillis: Long? = null,
  @ColumnInfo(defaultValue = "NULL") val resultId: String? = null,
  @ColumnInfo(defaultValue = "NULL") val expiresAtMillis: Long? = null,
  @ColumnInfo(defaultValue = "NULL") val service: String? = null,
  @ColumnInfo(defaultValue = "NULL") val model: String? = null,
  @ColumnInfo(defaultValue = "NULL") val cost: String? = null,
  @ColumnInfo(defaultValue = "NULL") val mask: String? = null,
  @ColumnInfo(defaultValue = "0") val recompressed: Boolean = false,
  @ColumnInfo(defaultValue = "NULL") val mime: String? = null,
  @ColumnInfo(defaultValue = "NULL") val width: Int? = null,
  @ColumnInfo(defaultValue = "NULL") val height: Int? = null,
  @ColumnInfo(defaultValue = "NULL") val sourceKey: String? = null,
  @ColumnInfo(defaultValue = "0") val released: Boolean = false,
  @ColumnInfo(defaultValue = "NULL") val dispatchAtMillis: Long? = null,
) {
  override fun toString() = "ImageEditReceiptEntity(state=$state, accepted=$accepted, spent=$spent, partita=${dispatchAtMillis != null})"
}

/**
 * Le regole della modifica delle foto per un'app: quante in 24 ore, la revisione del consenso (cresce a ogni revoca) e se
 * una revoca e' cominciata e non ancora finita. Il sì e il no restano nel deposito dei consensi dell'engine (P-31c).
 */
@Entity(tableName = "assist_image_edit_policy", primaryKeys = ["packageName"])
data class ImageEditPolicyEntity(
  @ColumnInfo(defaultValue = "") val packageName: String,
  @ColumnInfo(defaultValue = "30") val perDay: Int = 30,
  @ColumnInfo(defaultValue = "0") val consentRevision: Long = 0,
  @ColumnInfo(defaultValue = "0") val revoking: Boolean = false,
)

@Dao
interface ImageEditDao {
  @Query("SELECT * FROM assist_image_edit_receipts WHERE `key` = :key")
  fun receipt(key: String): ImageEditReceiptEntity?

  @Query("SELECT * FROM assist_image_edit_receipts ORDER BY atMillis ASC, `key` ASC")
  fun receipts(): List<ImageEditReceiptEntity>

  /** Solo una riga nuova: sopra una che c'e' gia' lancia. */
  @Insert
  fun insert(receipt: ImageEditReceiptEntity)

  @Update
  fun update(receipt: ImageEditReceiptEntity)

  /**
   * Il segno della partenza: una volta sola, su una ricevuta viva in `editing` di un'app che non si sta revocando e col
   * consenso di quando la modifica e' stata presa. Zero righe: non si parte.
   */
  @Query("""UPDATE assist_image_edit_receipts SET dispatchAtMillis = :at
    WHERE `key` = :key AND dispatchAtMillis IS NULL AND state = 'editing'
    AND NOT EXISTS (SELECT 1 FROM assist_image_edit_policy p WHERE p.packageName = assist_image_edit_receipts.packageName AND p.revoking = 1)
    AND COALESCE((SELECT p.consentRevision FROM assist_image_edit_policy p WHERE p.packageName = assist_image_edit_receipts.packageName), 0) = :consentRevision""")
  fun markDispatch(key: String, consentRevision: Long, at: Long): Int

  /** Toglie le ricevute concluse di prima di [millis], mai quelle col conto ancora aperto nel registro. */
  @Query("""DELETE FROM assist_image_edit_receipts WHERE atMillis < :millis AND state IN ('done', 'failed')
    AND NOT EXISTS (SELECT 1 FROM aria_attempts a WHERE a.attemptId = 'foto/' || assist_image_edit_receipts.`key` AND a.settlementKey IS NULL)""")
  fun deleteConcludedBefore(millis: Long)

  /** Le prenotazioni delle foto senza saldo (`aria_attempts`, id `foto/<chiave della ricevuta>`). */
  @Query("SELECT * FROM aria_attempts WHERE attemptId LIKE 'foto/%' AND settlementKey IS NULL ORDER BY attemptId")
  fun openAttempts(): List<BudgetAttempt>

  /** Segna rilasciate tutte le ricevute concluse di un'app: la spesa resta, le copie non tornano. */
  @Query("UPDATE assist_image_edit_receipts SET released = 1 WHERE packageName = :packageName AND state IN ('done', 'failed')")
  fun releaseConcluded(packageName: String)

  /**
   * Toglie dall'indice dei risultati le foto che nessuno deve piu' leggere: la ricevuta e' rilasciata o chiusa con uno
   * [scarti], o l'app si sta revocando. Una foto senza ricevuta resta.
   */
  @Query("""DELETE FROM assist_results WHERE kind = 'edit' AND (
    packageName IN (SELECT p.packageName FROM assist_image_edit_policy p WHERE p.revoking = 1)
    OR EXISTS (SELECT 1 FROM assist_image_edit_receipts r WHERE r.packageName = assist_results.packageName AND r.opId = assist_results.opId
      AND (r.released = 1 OR (r.state = 'failed' AND r.outcome IN (:scarti)))))""")
  fun deleteDiscardedResults(scarti: Collection<String>)

  /** Le modifiche di un'app accettate dopo [millis], comunque siano finite: quello che il ponte conta per i suoi limiti. */
  @Query("SELECT COUNT(*) FROM assist_image_edit_receipts WHERE packageName = :packageName AND accepted = 1 AND atMillis > :millis")
  fun acceptedAfter(packageName: String, millis: Long): Int

  @Query("SELECT COUNT(*) FROM assist_image_edit_receipts WHERE packageName = :packageName AND state NOT IN ('done', 'failed')")
  fun liveReceipts(packageName: String): Int

  @Query("SELECT * FROM assist_image_edit_policy WHERE packageName = :packageName")
  fun policy(packageName: String): ImageEditPolicyEntity?

  @Query("SELECT * FROM assist_image_edit_policy ORDER BY packageName")
  fun policies(): List<ImageEditPolicyEntity>

  @Query("SELECT * FROM usage_events WHERE kind = 'IMAGE_EDIT' AND provider = :provider AND model = :model ORDER BY atMillis DESC, id DESC LIMIT 1")
  fun latestPhotoUsage(provider: String, model: String): UsageEventEntity?

  @Query("SELECT packageName FROM assist_image_edit_policy WHERE revoking = 1 ORDER BY packageName")
  fun revoking(): List<String>

  @Upsert
  fun upsert(policy: ImageEditPolicyEntity)

  /** I sì per modello delle foto (H4) di un'app: stanno accanto a quelli di Notes, col servizio che comincia per `foto/`. */
  @Query("DELETE FROM assist_model_approvals WHERE packageName = :packageName AND service LIKE 'foto/%'")
  fun clearPhotoApprovals(packageName: String)

  /** Il sì di un'app per un solo modello delle foto. */
  @Query("DELETE FROM assist_model_approvals WHERE packageName = :packageName AND service = :service AND model = :model")
  fun clearPhotoApproval(packageName: String, service: String, model: String)
}

/** Da dove viene il costo di un consumo delle foto (`usage_events.costSource`; nullo per tutti gli altri consumi). */
object OrigineCosto {
  /** Detto dal servizio nella risposta. */
  const val DICHIARATO = "dichiarato"

  /** Calcolato da PampAI col suo listino: non e' un addebito certo. */
  const val STIMATO = "stimato"

  /** Zero, perche' il modello e' provatamente gratuito. */
  const val GRATUITO = "gratuito"

  /** «Costo non noto»: mai zero. */
  const val IGNOTO = "ignoto"

  /** «Addebito da verificare»: forse partita, senza risposta. */
  const val INCERTO = "incerto"
}
