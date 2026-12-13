package dev.pampa.pampai.core.assistant.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import dev.antigravity.fluidengine.ai.orchestrator.AiPrompts
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.provider.displayName
import dev.antigravity.fluidengine.ai.tools.ToolText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * F12.pampai.2a · Lo scambio com'e' partito verso il modello (`Exchange.messages`) e il suo sigillo (`Exchange.fence`,
 * F8.123d), per la storia lunga dopo un riavvio. Una riga per risposta, in una tabella sua: `messages` resta leggera per
 * `observeAll` e le sue `CursorWindow`.
 *
 * [messagesJson] segue la politica di [ExchangeCodec]: gli allegati per riferimento (`attachmentRef`, la riga di
 * `attachments`), mai byte ne' base64; il blocco dei ricordi gia' tolto (PA-09); al piu' 128 KiB, se no null (si rilegge
 * domanda e risposta). La riga sparisce con la risposta (`ON DELETE CASCADE`), e il repository la toglie comunque per primo.
 */
@Entity(
  tableName = "exchange_records",
  foreignKeys = [ForeignKey(entity = MessageEntity::class, parentColumns = ["id"], childColumns = ["messageId"], onDelete = ForeignKey.CASCADE)],
  indices = [Index("conversationId")],
)
data class ExchangeRecordEntity(
  /** L'id della risposta (`ASSISTANT`) dello scambio. */
  @PrimaryKey val messageId: Long,
  val conversationId: Long,
  val messagesJson: String?,
  val fence: String?,
)

/**
 * F12.pampai.2a · Il riassunto dei turni vecchi (`Conversation.summary`) legato al **ramo**: [coveredMessageId] e' la risposta
 * dell'ultimo scambio coperto, e in un albero il cammino dalla radice a un nodo e' uno solo. Un ramo fratello non lo vede
 * mai, a meno che il riassunto copra solo la parte che hanno in comune. Sparisce con quella risposta o con la conversazione.
 */
@Entity(
  tableName = "branch_summaries",
  foreignKeys = [
    ForeignKey(entity = MessageEntity::class, parentColumns = ["id"], childColumns = ["coveredMessageId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = ConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"], onDelete = ForeignKey.CASCADE),
  ],
  indices = [Index("conversationId")],
)
data class BranchSummaryEntity(
  @PrimaryKey val coveredMessageId: Long,
  val conversationId: Long,
  val text: String,
  val exchanges: Int,
  val lastAtMillis: Long,
  val lastQuestion: String,
  val byModel: Boolean,
)

@Dao
interface ExchangeRecordDao {
  @Upsert
  suspend fun upsert(entity: ExchangeRecordEntity)

  @Query("SELECT * FROM exchange_records WHERE messageId IN (:messageIds)")
  suspend fun listByMessages(messageIds: List<Long>): List<ExchangeRecordEntity>

  @Query("SELECT * FROM exchange_records WHERE messageId = :messageId")
  suspend fun get(messageId: Long): ExchangeRecordEntity?

  @Query("DELETE FROM exchange_records WHERE messageId IN (:messageIds)")
  suspend fun deleteByMessages(messageIds: List<Long>)

  @Query("DELETE FROM exchange_records WHERE conversationId = :conversationId")
  suspend fun deleteByConversation(conversationId: Long)

  @Query("DELETE FROM exchange_records")
  suspend fun deleteAll()
}

@Dao
interface BranchSummaryDao {
  @Upsert
  suspend fun upsert(entity: BranchSummaryEntity)

  @Query("SELECT * FROM branch_summaries WHERE coveredMessageId IN (:messageIds)")
  suspend fun listByMessages(messageIds: List<Long>): List<BranchSummaryEntity>

  @Query("SELECT * FROM branch_summaries WHERE conversationId = :conversationId")
  suspend fun listByConversation(conversationId: Long): List<BranchSummaryEntity>

  @Query("DELETE FROM branch_summaries WHERE coveredMessageId IN (:messageIds)")
  suspend fun deleteByMessages(messageIds: List<Long>)

  @Query("DELETE FROM branch_summaries WHERE conversationId = :conversationId")
  suspend fun deleteByConversation(conversationId: Long)

  @Query("DELETE FROM branch_summaries")
  suspend fun deleteAll()
}

/** Un allegato dell'utente gia' salvato in `attachments`: nello scambio salvato c'e' solo questo, mai il file. */
data class AttachmentRef(val attachmentId: Long, val displayName: String?)

/**
 * F12.pampai.2a · La politica di salvataggio di `Exchange.messages` (D4 = B, C3, PA-09; § 2.2 del brief):
 * - ogni immagine o documento dell'utente diventa `{"kind":"attachmentRef","attachmentId":…,"displayName":…}`; una parte
 *   binaria senza riga in `attachments` diventa la riga di testo `AiPrompts.attachmentEarlier` (mai byte, mai base64);
 * - `Message.Assistant.raw` oltre [MAX_RAW_CHARS] caratteri non si salva (restano testo e chiamate);
 * - oltre [MAX_EXCHANGE_JSON_BYTES] (UTF-8) si accorciano i risultati degli strumenti piu' lunghi, a meta' per volta, con le
 *   coppie chiamata/risultato intere; se non basta il JSON e' null e lo scambio si rilegge come domanda e risposta.
 */
object ExchangeCodec {
  /** 128 KiB: ben sotto i 2 MiB di una `CursorWindow` di Android. */
  const val MAX_EXCHANGE_JSON_BYTES = 131_072
  const val MAX_RAW_CHARS = 4_096
  private const val MIN_TOOL_CHARS = 200
  private const val VERSION = 1
  private val json = Json { ignoreUnknownKeys = true }

  private val closingFence = Regex("""\n?</[a-z]+-[0-9a-f]+>\s*$""")

  /** Il JSON dello scambio, o null se non sta nel tetto nemmeno coi risultati accorciati. */
  fun encode(
    messages: List<Message>,
    refOf: (ContentPart) -> AttachmentRef?,
    language: String = "it",
    untrusted: Boolean = false,
  ): String? {
    val working = messages.map { message ->
      if (message is Message.Assistant && message.raw != null && message.raw.toString().length > MAX_RAW_CHARS) {
        message.copy(raw = null, rawProvider = null)
      } else {
        message
      }
    }.toMutableList()
    var strippedResidualRaw = false
    while (true) {
      val text = encodeAll(working, refOf, language, untrusted)
      if (text.toByteArray(Charsets.UTF_8).size <= MAX_EXCHANGE_JSON_BYTES) return text
      // N5: prima di tagliare i risultati degli strumenti (o rinunciare al JSON), togli gli eventuali `raw` residui <= 4096 char.
      if (!strippedResidualRaw && working.any { it is Message.Assistant && it.raw != null }) {
        strippedResidualRaw = true
        for (i in working.indices) {
          val m = working[i]
          if (m is Message.Assistant && m.raw != null) working[i] = m.copy(raw = null, rawProvider = null)
        }
        continue
      }
      val longest = working.indices
        .filter { (working[it] as? Message.ToolResult)?.content?.let { c -> c.length > MIN_TOOL_CHARS } == true }
        .maxByOrNull { (working[it] as Message.ToolResult).content.length } ?: return null
      val result = working[longest] as Message.ToolResult
      val shorter = trimToolContent(result.content, (result.content.length / 2).coerceAtLeast(MIN_TOOL_CHARS))
      if (shorter.length >= result.content.length) return null
      working[longest] = result.copy(content = shorter)
    }
  }

  /** Accorcia il contenuto di un risultato preservando l'eventuale tag di chiusura del sigillo (`</tool-…>`). */
  private fun trimToolContent(content: String, target: Int): String {
    val tail = closingFence.find(content)?.value
    if (tail != null && target > tail.length + 16) {
      val body = content.removeSuffix(tail)
      val bodyTarget = target - tail.length
      val cut = ToolText.limit(body, bodyTarget).takeIf { it.length < body.length } ?: body.take(bodyTarget)
      return cut + tail
    }
    return ToolText.limit(content, target).takeIf { it.length < content.length } ?: content.take(target)
  }

  /**
   * I messaggi dal JSON; [resolve] decide cosa diventa un riferimento a un allegato (il file, o la sua riga di testo).
   * Null se il JSON non si legge: allora lo scambio torna come domanda e risposta.
   */
  fun decode(text: String, resolve: (AttachmentRef) -> ContentPart): List<Message>? = runCatching {
    val root = json.parseToJsonElement(text).jsonObject
    root["m"]!!.jsonArray.map { element -> decodeMessage(element.jsonObject, resolve) }
  }.getOrNull()

  /** Gli allegati a cui il JSON rimanda, in ordine. */
  fun refs(text: String): List<AttachmentRef> = runCatching {
    val root = json.parseToJsonElement(text).jsonObject
    root["m"]!!.jsonArray.flatMap { element ->
      (element.jsonObject["parts"] as? JsonArray).orEmpty().mapNotNull { part ->
        part.jsonObject.takeIf { it.string("kind") == "attachmentRef" }?.let { ref(it) }
      }
    }
  }.getOrDefault(emptyList())

  /**
   * F12.pampai.6b2-bis (§ 6.3) · Lo stesso JSON con gli id degli allegati rifatti per una copia («Nuova chat da qui»):
   * ogni `attachmentRef` prende l'id nuovo di [oldToNew]; uno che non c'e' (l'allegato non copiato: il file non c'era piu')
   * diventa `-1`, che alla lettura da' la riga «allegato di prima». Tutto il resto resta com'e'. Null se il JSON non si legge
   * (lo scambio si rilegge come domanda e risposta, come per un JSON rotto).
   */
  fun remapRefs(text: String, oldToNew: Map<Long, Long>): String? = runCatching {
    val root = json.parseToJsonElement(text).jsonObject
    val messages = root["m"]!!.jsonArray.map { element ->
      val message = element.jsonObject
      val parts = message["parts"] as? JsonArray ?: return@map message
      JsonObject(message + ("parts" to JsonArray(parts.map { part ->
        val o = part.jsonObject
        if (o.string("kind") != "attachmentRef") return@map o
        val old = o["attachmentId"]?.jsonPrimitive?.longOrNull
        JsonObject(o + ("attachmentId" to JsonPrimitive(old?.let { oldToNew[it] } ?: -1L)))
      })))
    }
    JsonObject(root + ("m" to JsonArray(messages))).toString()
  }.getOrNull()

  private fun encodeAll(messages: List<Message>, refOf: (ContentPart) -> AttachmentRef?, language: String, untrusted: Boolean): String =
    buildJsonObject {
      put("v", VERSION)
      put("m", buildJsonArray { messages.forEach { add(encodeMessage(it, refOf, language, untrusted)) } })
    }.toString()

  private fun encodeMessage(message: Message, refOf: (ContentPart) -> AttachmentRef?, language: String, untrusted: Boolean): JsonObject = when (message) {
    is Message.System -> buildJsonObject {
      put("r", "system")
      put("text", message.text)
    }
    is Message.User -> buildJsonObject {
      put("r", "user")
      put("parts", buildJsonArray {
        message.parts.forEach { part ->
          add(
            when (part) {
              is ContentPart.Text -> buildJsonObject { put("kind", "text"); put("text", part.text) }
              else -> refOf(part)?.let { ref ->
                buildJsonObject {
                  put("kind", "attachmentRef")
                  put("attachmentId", ref.attachmentId)
                  ref.displayName?.let { put("displayName", it) }
                }
              } ?: buildJsonObject {
                put("kind", "text")
                // NB-03: su uno scambio non fidato non lasciare il nome del file fuori dal recinto.
                put("text", AiPrompts.attachmentEarlier(language, if (untrusted) null else part.displayName))
              }
            },
          )
        }
      })
    }
    is Message.Assistant -> buildJsonObject {
      put("r", "assistant")
      message.text?.let { put("text", it) }
      if (message.toolCalls.isNotEmpty()) {
        put("toolCalls", buildJsonArray {
          message.toolCalls.forEach { call ->
            add(buildJsonObject {
              put("id", call.id)
              put("name", call.name)
              put("arguments", call.arguments)
              call.thoughtSignature?.let { put("thoughtSignature", it) }
            })
          }
        })
      }
      message.raw?.let { put("raw", it) }
      message.rawProvider?.let { put("rawProvider", it.id) }
    }
    is Message.ToolResult -> buildJsonObject {
      put("r", "tool")
      put("callId", message.callId)
      put("name", message.name)
      put("content", message.content)
    }
  }

  private fun decodeMessage(o: JsonObject, resolve: (AttachmentRef) -> ContentPart): Message = when (o.string("r")) {
    "system" -> Message.System(o.string("text").orEmpty())
    "user" -> Message.User(
      o["parts"]!!.jsonArray.map { element ->
        val part = element.jsonObject
        when (part.string("kind")) {
          "attachmentRef" -> resolve(ref(part))
          else -> ContentPart.Text(part.string("text").orEmpty())
        }
      },
    )
    "assistant" -> Message.Assistant(
      text = o.string("text"),
      toolCalls = (o["toolCalls"] as? JsonArray).orEmpty().map { element ->
        val call = element.jsonObject
        ToolCall(call.string("id").orEmpty(), call.string("name").orEmpty(), call["arguments"] as? JsonObject ?: JsonObject(emptyMap()), call.string("thoughtSignature"))
      },
      raw = o["raw"]?.takeUnless { it is JsonNull },
      rawProvider = ProviderId.fromId(o.string("rawProvider")),
    )
    "tool" -> Message.ToolResult(o.string("callId").orEmpty(), o.string("name").orEmpty(), o.string("content").orEmpty())
    else -> error("ruolo sconosciuto")
  }

  private fun ref(part: JsonObject) = AttachmentRef(part["attachmentId"]!!.jsonPrimitive.longOrNull ?: -1L, part.string("displayName"))

  private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull
}
