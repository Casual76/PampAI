package dev.pampa.pampai.core.assistant.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Upsert

/**
 * F12.pampai.19 · Un filo importato da un'altra app col contratto `assist_import` (P-04, Room v13): la fotografia
 * integrale del filo com'e' arrivata ([turnsJson]: ruolo, testo, ora, `requestId` e `outcome` grezzi di ogni turno) per
 * confrontare al bit idempotenza, estensioni e conflitti, e la chat di «Dalle app» che lo mostra ([chatId]).
 *
 * - La chiave e' `(owner, externalId)`: [owner] e' il pacchetto verificato dal sistema (mai dal JSON), [externalId] l'id
 *   stabile del filo nell'app sorgente. Due app con lo stesso [externalId] hanno due righe e due chat separate.
 * - [chatId] e' unico e punta a `assist_chats` con `ON DELETE CASCADE`: togliere la chat toglie anche il filo.
 * - [title] e' il titolo normalizzato dall'engine, verbatim (anche `""`).
 *
 * SEC-35: [externalId], [chatId], [title] e [turnsJson] non vanno mai nei log.
 */
@Entity(
  tableName = "assist_imported_threads",
  primaryKeys = ["owner", "externalId"],
  foreignKeys = [
    ForeignKey(
      entity = AssistChatEntity::class,
      parentColumns = ["chatId"],
      childColumns = ["chatId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index(value = ["chatId"], unique = true)],
)
data class AssistImportedThreadEntity(
  val owner: String,
  val externalId: String,
  val chatId: String,
  val title: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val turnsJson: String,
) {
  /** Solo metadati neutri (SEC-35). */
  override fun toString(): String = "AssistImportedThreadEntity(createdAt=$createdAtMillis, updatedAt=$updatedAtMillis)"
}

/** F12.pampai.19 · I fili importati (`assist_imported_threads`). */
@Dao
interface AssistImportedThreadDao {
  @Query("SELECT * FROM assist_imported_threads WHERE owner = :owner AND externalId = :externalId")
  suspend fun get(owner: String, externalId: String): AssistImportedThreadEntity?

  @Query("SELECT * FROM assist_imported_threads WHERE chatId = :chatId")
  suspend fun byChatId(chatId: String): AssistImportedThreadEntity?

  @Query("SELECT * FROM assist_imported_threads WHERE owner = :owner ORDER BY createdAtMillis ASC, externalId ASC")
  suspend fun byOwner(owner: String): List<AssistImportedThreadEntity>

  /** Inserisce o aggiorna **senza cancellare** la riga (un `REPLACE` sarebbe un DELETE + INSERT). */
  @Upsert
  suspend fun upsert(entity: AssistImportedThreadEntity)

  @Query("DELETE FROM assist_imported_threads WHERE owner = :owner AND externalId = :externalId")
  suspend fun delete(owner: String, externalId: String)

  @Query("DELETE FROM assist_imported_threads WHERE chatId = :chatId")
  suspend fun deleteByChatId(chatId: String)
}
