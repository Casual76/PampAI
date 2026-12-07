package dev.pampa.pampai.core.assistant.db

/** F12.pampai.4b · Da dove viene una chat di `assist_chats`: i file (.4b), le chat di testo (.4c), i fili importati (.19). */
const val ASSIST_SOURCE_FILE = "assist_file"
const val ASSIST_SOURCE_TEXT = "assist_text"
const val ASSIST_SOURCE_IMPORT = "assist_import"

/** F12.pampai.4b · Scheletro: una chat di un'altra app (`AiAssistChatRecord`) piu' i metadati di PampAI. */
data class AssistChatEntity(
  val chatId: String,
  val owner: String,
  val ready: Boolean,
  val createdAtMillis: Long,
  val text: Boolean = false,
  val untrusted: Boolean = false,
  val sourceKind: String = ASSIST_SOURCE_FILE,
  val title: String? = null,
  val toolsEnabled: Boolean = false,
  val selectedProvider: String? = null,
  val selectedModel: String? = null,
  val filePath: String? = null,
  val fileName: String? = null,
  val fileType: String? = null,
  val fileForm: String? = null,
  val fileMime: String? = null,
  val fileBytes: Long? = null,
  val fileSha256: String? = null,
  val filePageFrom: Int? = null,
  val filePageTo: Int? = null,
  val filePageOf: Int? = null,
  val fileChars: Int? = null,
  val fileUntilMillis: Long? = null,
  val fileRemovedAtMillis: Long? = null,
  val questions: Int = 0,
  val lastAtMillis: Long? = null,
  val lastQuestion: String? = null,
  val lastAnswer: String? = null,
  val lastOutcome: String? = null,
  val lastRequestId: String? = null,
  val fileTokens: Int? = null,
)

/** F12.pampai.4b · Scheletro: un turno di una chat. */
data class AssistChatTurnEntity(
  val id: Long = 0L,
  val chatId: String,
  val seq: Int,
  val createdAtMillis: Long,
  val origin: String,
  val question: String,
  val answer: String,
  val outcome: String,
  val untrusted: Boolean,
  val fence: String?,
  val receiptsJson: String? = null,
  val requestId: String? = null,
)

/** F12.pampai.4b · Scheletro: una cancellazione di una copia da riprovare. */
data class AssistPendingFileDeleteEntity(
  val path: String,
  val createdAtMillis: Long,
  val attempts: Int,
  val lastErrorKind: String?,
)
