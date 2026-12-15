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
 *
 * F12.pampai.20a · La stessa colonna porta anche la card «Ho cambiato la mia personalità» ([KIND_PERSONALITY_UPDATED]):
 * i campi `personality*` sono facoltativi, con valori di serie, cosi' lo schema Room resta alla v15 e le righe di prima si
 * leggono come prima. La card partecipa da sola alla regola «al più una card» (`AnswerCard`) e tiene la chat fuori dalla
 * pulizia delle chat solo-utility (`UtilityChats`).
 *
 * F12.pampai.20b · E anche la card «Ho cambiato un'impostazione» ([KIND_SETTING_CHANGED]), una per cambio (al più 3 per
 * messaggio), mai raggruppata con le card dei ricordi: i campi `setting*` sono facoltativi, Room resta alla v15.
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
  /** F12.pampai.20a · La versione di `soul.md` creata dal cambio: «Annulla» la usa. */
  val personalityVersionId: String? = null,
  /** F12.pampai.20a · La parte cambiata (`carattere`, `con_te`, `imparato`). */
  val personalitySection: String? = null,
  /** F12.pampai.20a · Il perché del cambio, detto da Aria. */
  val personalityReason: String? = null,
  /** F12.pampai.20a · Da dove viene il cambio («una pagina web», «Fluid Weather»), se da una lettura. */
  val personalitySource: String? = null,
  /** F12.pampai.20b · L'id del cambio in `SettingChangesStore`: «Annulla» lo usa. */
  val settingChangeId: String? = null,
  /** F12.pampai.20b · La chiave del catalogo (`tema`, `suggerimenti`…). */
  val settingKey: String? = null,
  /** F12.pampai.20b · Il valore di prima, leggibile («Sistema»). */
  val settingBefore: String? = null,
  /** F12.pampai.20b · Il valore di dopo, leggibile («Scuro»). */
  val settingAfter: String? = null,
  /** F12.pampai.20b · Da dove viene il cambio («una pagina web», «Fluid Weather»), se dopo una lettura. */
  val settingSource: String? = null,
  /** F12.pampai.20b · Dopo una lettura: la card resta finché l'utente non tocca «Chiudi». */
  val settingSticky: Boolean = false,
  /** F12.pampai.20b · L'utente ha chiuso la card («Chiudi»). */
  val settingDismissed: Boolean = false,
  /** F12.pampai.20b · Falso per le aperture di pagina e le cancellazioni: niente «Annulla». */
  val settingReversible: Boolean = true,
) {
  /** F12.pampai.20a · Vero per la card «Ho cambiato la mia personalità». */
  val isPersonality: Boolean get() = kind == KIND_PERSONALITY_UPDATED

  /** F12.pampai.20b · Vero per la card «Ho cambiato un'impostazione». */
  val isSettingChange: Boolean get() = kind == KIND_SETTING_CHANGED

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
    /** F12.pampai.20a · La card «Ho cambiato la mia personalità» (`aggiorna_personalita`). */
    const val KIND_PERSONALITY_UPDATED = "personality_updated"

    /** F12.pampai.20b · La card «Ho cambiato un'impostazione» (`imposta`). */
    const val KIND_SETTING_CHANGED = "setting_changed"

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
