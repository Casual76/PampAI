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

/**
 * F12.pampai.19 · Metadati di un filo importato senza caricare `turnsJson` intero in una `CursorWindow` Android (2 MiB):
 * `turnsChars` e' il numero di caratteri Unicode (`length(turnsJson)` in SQLite), `turnsBytes` e' la lunghezza reale in
 * byte (`length(CAST(turnsJson AS BLOB))`) e `hasNul` rileva eventuali byte `0x00` (che farebbero troncare `length`/`substr`
 * in SQLite nascondendo una coda corrotta, G2-03).
 *
 * SEC-35: mai `externalId`, `chatId` o `title` in [toString].
 */
data class AssistImportedThreadMeta(
  val owner: String,
  val externalId: String,
  val chatId: String,
  val title: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val turnsChars: Int,
  val turnsBytes: Int,
  val hasNul: Boolean,
) {
  override fun toString(): String =
    "AssistImportedThreadMeta(createdAt=$createdAtMillis, updatedAt=$updatedAtMillis, chars=$turnsChars, bytes=$turnsBytes, hasNul=$hasNul)"
}

/**
 * F12.pampai.6a · Un filo importato come lo legge l'indice di ricerca: i metadati e solo l'inizio della fotografia
 * ([excerpt], al piu' i caratteri chiesti, tagliati da `substr` dentro SQLite). Mai `turnsJson` intero (guardia
 * `CursorWindow` di F12.pampai.19): anche un filo da 8 MiB si indicizza leggendo poche decine di KB.
 *
 * SEC-35: mai `chatId`, titolo o testo in [toString].
 */
data class AssistImportedThreadExcerpt(
  val owner: String,
  val chatId: String,
  val title: String,
  val updatedAtMillis: Long,
  val excerpt: String?,
) {
  override fun toString(): String = "AssistImportedThreadExcerpt(updatedAt=$updatedAtMillis, chars=${excerpt?.length ?: 0})"
}

/**
 * F12.pampai.19 · I fili importati (`assist_imported_threads`). Nessuna query seleziona l'intera colonna `turnsJson`
 * (che puo' arrivare a 8 MiB secondo P-04, superando i 2 MiB della `CursorWindow` Android): si leggono prima i metadati
 * ([getMeta], [metaByChatId], [metaByOwner]) e poi il JSON a fette con [turnsSlice].
 */
@Dao
interface AssistImportedThreadDao {
  @Query(
    "SELECT owner, externalId, chatId, title, createdAtMillis, updatedAtMillis, " +
      "length(turnsJson) AS turnsChars, length(CAST(turnsJson AS BLOB)) AS turnsBytes, " +
      "(instr(CAST(turnsJson AS BLOB), X'00') > 0) AS hasNul " +
      "FROM assist_imported_threads WHERE owner = :owner AND externalId = :externalId",
  )
  suspend fun getMeta(owner: String, externalId: String): AssistImportedThreadMeta?

  @Query(
    "SELECT owner, externalId, chatId, title, createdAtMillis, updatedAtMillis, " +
      "length(turnsJson) AS turnsChars, length(CAST(turnsJson AS BLOB)) AS turnsBytes, " +
      "(instr(CAST(turnsJson AS BLOB), X'00') > 0) AS hasNul " +
      "FROM assist_imported_threads WHERE chatId = :chatId",
  )
  suspend fun metaByChatId(chatId: String): AssistImportedThreadMeta?

  @Query(
    "SELECT owner, externalId, chatId, title, createdAtMillis, updatedAtMillis, " +
      "length(turnsJson) AS turnsChars, length(CAST(turnsJson AS BLOB)) AS turnsBytes, " +
      "(instr(CAST(turnsJson AS BLOB), X'00') > 0) AS hasNul " +
      "FROM assist_imported_threads WHERE owner = :owner ORDER BY createdAtMillis ASC, externalId ASC",
  )
  suspend fun metaByOwner(owner: String): List<AssistImportedThreadMeta>

  /**
   * F12.pampai.6a · Per l'indice di ricerca: i metadati e i primi [chars] caratteri della fotografia, tagliati da `substr`
   * in SQLite (proiezione leggera: mai `turnsJson` intero, anche su una riga oltre i 2 MiB della `CursorWindow`).
   */
  @Query(
    "SELECT owner, chatId, title, updatedAtMillis, substr(turnsJson, 1, :chars) AS excerpt " +
      "FROM assist_imported_threads WHERE chatId = :chatId",
  )
  suspend fun excerptByChatId(chatId: String, chars: Int): AssistImportedThreadExcerpt?

  /** Fetta 1-based in caratteri Unicode (`substr` SQLite), sempre sotto il limite di `CursorWindow`. */
  @Query("SELECT substr(turnsJson, :offset, :limit) FROM assist_imported_threads WHERE owner = :owner AND externalId = :externalId")
  suspend fun turnsSlice(owner: String, externalId: String, offset: Int, limit: Int): String?

  /** Inserisce o aggiorna **senza cancellare** la riga (un `REPLACE` sarebbe un DELETE + INSERT). */
  @Upsert
  suspend fun upsert(entity: AssistImportedThreadEntity)

  @Query("DELETE FROM assist_imported_threads WHERE owner = :owner AND externalId = :externalId")
  suspend fun delete(owner: String, externalId: String)

  @Query("DELETE FROM assist_imported_threads WHERE chatId = :chatId")
  suspend fun deleteByChatId(chatId: String)
}
