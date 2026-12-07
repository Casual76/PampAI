package dev.pampa.pampai.feature.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileFacts
import dev.antigravity.fluidengine.aiui.chat.FluidAssistSwitchReason
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity

/** F12.pampai.4b · Una chat dei file in «Dalle app»: il nome del file, le domande, la copia, il segno non fidato. */
data class FromAppsFileChat(
  val chatId: String,
  val app: String,
  val fileName: String,
  val questions: Int,
  val lastAtMillis: Long?,
  val fileActive: Boolean,
  val fileExpired: Boolean,
  val untrusted: Boolean,
)

/** F12.pampai.4b · Un turno della chat dei file, come lo mostra PampAI: dall'app («Da <app>») o scritto in PampAI. */
data class AssistFileChatTurnUi(
  val seq: Int,
  val fromApp: Boolean,
  val question: String,
  val answer: String,
  val outcome: String,
  val atMillis: Long,
)

/** F12.pampai.4b · Lo stato della pagina della chat dei file. */
data class AssistFileChatUi(
  val chatId: String,
  val app: String,
  val appLabel: String,
  val fileName: String,
  val facts: FluidAssistFileFacts? = null,
  val pages: IntRange? = null,
  val pageCount: Int? = null,
  val fileExpired: Boolean = false,
  val untrusted: Boolean = false,
  val toolsOn: Boolean = false,
  val turns: List<AssistFileChatTurnUi> = emptyList(),
  val switchReason: FluidAssistSwitchReason? = null,
  val pageLimit: Int? = null,
  val busy: Boolean = false,
  val queued: Boolean = false,
  val streaming: String? = null,
  val error: String? = null,
  val missing: Boolean = false,
  /** L11: un avviso che non e' un errore (le pagine scelte dall'app). */
  val notice: String? = null,
  /** L11: il nome del modello di adesso, per «chiedi da <app>» in `FluidAssistFileModelSwitch`. */
  val modelName: String? = null,
  /** L11: i giorni della copia dell'ospite. */
  val keepDays: Int = 30,
  /** L11: quante domande sono partite davvero da qui (la bozza si svuota solo allora). */
  val sent: Int = 0,
)

/** Le chat pronte di «Dalle app» (le chat in attesa e quelle di testo del protocollo 5 no), le piu' recenti prima. */
internal fun fileChatSummaries(chats: List<AssistChatEntity>, @Suppress("UNUSED_PARAMETER") now: Long? = null): List<FromAppsFileChat> =
  chats.filter { it.ready && !it.text }
    .sortedWith(compareByDescending<AssistChatEntity> { it.lastAtMillis ?: it.createdAtMillis }.thenByDescending { it.chatId })
    .map { chat ->
      FromAppsFileChat(
        chatId = chat.chatId,
        app = chat.owner,
        fileName = chat.fileName?.takeIf { it.isNotBlank() } ?: DEFAULT_FILE_NAME,
        questions = chat.questions,
        lastAtMillis = chat.lastAtMillis ?: chat.createdAtMillis,
        fileActive = chat.filePath != null,
        fileExpired = chat.filePath == null && chat.fileRemovedAtMillis != null,
        untrusted = chat.untrusted,
      )
    }

/**
 * Lo stato della pagina dalla riga di `assist_chats` e dai suoi turni: «Cosa vede Aria» ([FluidAssistFileFacts]) solo
 * finche' la copia c'e'; a copia scaduta la chat resta leggibile ([AssistFileChatUi.fileExpired]). Gli strumenti si
 * vedono accesi solo in una chat fidata.
 */
internal fun assistFileChatUi(
  chat: AssistChatEntity,
  turns: List<AssistChatTurnEntity>,
  appLabel: String,
  keepDays: Int = 30,
  cost: String? = null,
  @Suppress("UNUSED_PARAMETER") now: Long? = null,
): AssistFileChatUi {
  val active = chat.filePath != null
  val type = chat.fileType ?: chat.fileMime.orEmpty()
  val original = chat.fileForm == AiAssistFileForm.Original
  val from = chat.filePageFrom
  val to = chat.filePageTo
  val pages = if (from != null && to != null) from..to else null
  val name = chat.fileName?.takeIf { it.isNotBlank() } ?: DEFAULT_FILE_NAME
  val facts = if (!active) null else FluidAssistFileFacts(
    name = name,
    sizeBytes = chat.fileBytes,
    original = original,
    photo = original && AiAssistFileTypes.isPhoto(type),
    pdf = AiAssistFileTypes.isPdf(type),
    pages = pages,
    pageCount = chat.filePageOf,
    textChars = chat.fileChars,
    cost = cost,
    keepDays = keepDays,
  )
  return AssistFileChatUi(
    chatId = chat.chatId,
    app = chat.owner,
    appLabel = appLabel,
    fileName = name,
    facts = facts,
    pages = if (active) pages else null,
    pageCount = chat.filePageOf,
    fileExpired = !active && chat.fileRemovedAtMillis != null,
    untrusted = chat.untrusted,
    toolsOn = chat.toolsEnabled && !chat.untrusted,
    turns = turns.sortedBy { it.seq }.map { t ->
      AssistFileChatTurnUi(
        seq = t.seq,
        fromApp = t.origin != AiAssistChatTurn.OriginPampai,
        question = t.question,
        answer = t.answer,
        outcome = t.outcome,
        atMillis = t.createdAtMillis,
      )
    },
  )
}

/** Il motivo di `FluidAssistFileModelSwitch` per un errore di `AiAssistFileChecks.formFor`, con le pagine. */
internal fun switchOf(error: AiAssistError?): Pair<FluidAssistSwitchReason, Int?>? = when (error?.code) {
  AiAssistError.FileNeedsText -> FluidAssistSwitchReason.NeedsText to null
  AiAssistError.FileNoReader -> FluidAssistSwitchReason.NoReader to null
  AiAssistError.FilePages -> FluidAssistSwitchReason.Pages to error?.pages
  else -> null
}

private const val DEFAULT_FILE_NAME = "File"
