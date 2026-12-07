package dev.pampa.pampai.core.assistant.memory

import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Rappresentazione serializzabile di un [AiMemoryNotice] salvata in `messages.memoryNoticesJson`,
 * cosi' le card «Ho ricordato…» / «Vuoi che lo ricordi?» sopravvivono al riavvio dell'app con
 * Annulla / Ricorda / No e l'eventuale esito di scadenza o rifiuto ([statusNote]).
 */
@Serializable
data class PersistedMemoryNotice(
  val id: String,
  val kind: String,
  val memoryId: String = "",
  val text: String,
  val previousText: String? = null,
  val sourceKind: String = AiMemorySource.KindChat,
  val sourceConversationId: Long? = null,
  val sourceApp: String? = null,
  val sourceAppLabel: String? = null,
  val atMillis: Long,
  val undone: Boolean = false,
  val stale: Boolean = false,
  val declined: Boolean = false,
  val statusNote: String? = null,
) {
  fun toNotice(): AiMemoryNotice = AiMemoryNotice(
    id = id,
    kind = kind,
    memoryId = memoryId,
    text = text,
    previousText = previousText,
    source = AiMemorySource(
      kind = sourceKind,
      conversationId = sourceConversationId,
      app = sourceApp,
      appLabel = sourceAppLabel,
    ),
    atMillis = atMillis,
    undone = undone,
    stale = stale,
    declined = declined,
  )

  companion object {
    fun from(notice: AiMemoryNotice, statusNote: String? = null): PersistedMemoryNotice = PersistedMemoryNotice(
      id = notice.id,
      kind = notice.kind,
      memoryId = notice.memoryId,
      text = notice.text,
      previousText = notice.previousText,
      sourceKind = notice.source.kind,
      sourceConversationId = notice.source.conversationId,
      sourceApp = notice.source.app,
      sourceAppLabel = notice.source.appLabel,
      atMillis = notice.atMillis,
      undone = notice.undone,
      stale = notice.stale,
      declined = notice.declined,
      statusNote = statusNote,
    )
  }
}

object MemoryNoticeCodec {
  private val fallbackJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  fun encode(json: Json = fallbackJson, notices: List<PersistedMemoryNotice>): String? =
    if (notices.isEmpty()) null else json.encodeToString(notices)

  fun decode(json: Json = fallbackJson, raw: String?): List<PersistedMemoryNotice> =
    raw?.takeIf { it.isNotBlank() }?.let {
      runCatching { json.decodeFromString<List<PersistedMemoryNotice>>(it) }.getOrNull()
    }.orEmpty()
}
