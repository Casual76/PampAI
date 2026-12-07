package dev.pampa.pampai.feature.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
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
)

/** Le chat pronte di «Dalle app», le piu' recenti prima. */
internal fun fileChatSummaries(chats: List<AssistChatEntity>): List<FromAppsFileChat> = TODO("F12.pampai.4b")

/** Lo stato della pagina dalla riga di `assist_chats` e dai suoi turni. */
internal fun assistFileChatUi(
  chat: AssistChatEntity,
  turns: List<AssistChatTurnEntity>,
  appLabel: String,
  keepDays: Int = 30,
  cost: String? = null,
): AssistFileChatUi = TODO("F12.pampai.4b")

/** Il motivo di `FluidAssistFileModelSwitch` per un errore di `AiAssistFileChecks.formFor`, con le pagine. */
internal fun switchOf(error: AiAssistError?): Pair<FluidAssistSwitchReason, Int?>? = TODO("F12.pampai.4b")
