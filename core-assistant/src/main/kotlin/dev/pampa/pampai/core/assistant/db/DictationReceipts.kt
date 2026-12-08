package dev.pampa.pampai.core.assistant.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/**
 * F12.pampai.4c · Ricevuta senza contenuto di una dettatura (Room v12, protocollo 5):
 * [key] e' l'impronta SHA-256 esadecimale di pacchetto e identificativo calcolata dall'engine
 * (zero testo, zero audio, zero vocabolario, zero `opId` in chiaro). Serve a scartare i doppioni
 * anche dopo un riavvio e viene rimossa dopo 24 ore (`atMillis`).
 */
@Entity(tableName = "dictation_receipts", indices = [Index("atMillis")])
data class DictationReceiptEntity(
  @PrimaryKey val key: String,
  val atMillis: Long,
  val accepted: Boolean,
  val finished: Boolean,
  val outcome: String? = null,
  val spent: Boolean = false,
) {
  /** Mai la chiave nei log (SEC-35). */
  override fun toString(): String =
    "DictationReceiptEntity(accepted=$accepted, finished=$finished, outcome=$outcome, spent=$spent)"
}

/** F12.pampai.4c · Accesso alle ricevute senza contenuto delle dettature. */
@Dao
interface DictationReceiptDao {
  @Query("SELECT * FROM dictation_receipts WHERE `key` = :key")
  suspend fun get(key: String): DictationReceiptEntity?

  @Query("SELECT * FROM dictation_receipts ORDER BY atMillis ASC")
  suspend fun all(): List<DictationReceiptEntity>

  @Upsert
  suspend fun upsert(entity: DictationReceiptEntity)

  @Query("DELETE FROM dictation_receipts WHERE atMillis < :millis")
  suspend fun deleteBefore(millis: Long)
}
