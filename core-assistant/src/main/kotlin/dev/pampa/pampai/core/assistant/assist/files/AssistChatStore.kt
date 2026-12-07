package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatRecord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatStore
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow

/** F12.pampai.4b · La coda durevole delle cancellazioni fallite (`assist_pending_deletes`, P-15). */
interface AssistPendingDeletes {
  fun addPending(path: String, errorKind: String)
  fun removePending(path: String)
  fun pendingPaths(): List<String>
}

/** F12.pampai.4b · Scheletro del registro delle chat dei file sopra Room. */
@Singleton
class AssistChatStore internal constructor(
  private val database: () -> PampaiDatabase,
  private val ready: () -> Boolean = { true },
  private val awaitReady: suspend (Long) -> Boolean = { true },
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : AiAssistChatStore, AssistPendingDeletes {

  @Inject constructor(database: dagger.Lazy<PampaiDatabase>, startup: DataStartup) : this({ database.get() }, { startup.usable })

  override fun get(chatId: String): AiAssistChatRecord? = TODO("F12.pampai.4b")
  override fun put(record: AiAssistChatRecord): Unit = TODO("F12.pampai.4b")
  override fun remove(chatId: String): Unit = TODO("F12.pampai.4b")
  override fun all(): List<AiAssistChatRecord> = TODO("F12.pampai.4b")

  override fun addPending(path: String, errorKind: String): Unit = TODO("F12.pampai.4b")
  override fun removePending(path: String): Unit = TODO("F12.pampai.4b")
  override fun pendingPaths(): List<String> = TODO("F12.pampai.4b")

  suspend fun <T> duringStartup(block: suspend () -> T): T = block()
  suspend fun chat(chatId: String): AssistChatEntity? = TODO("F12.pampai.4b")
  suspend fun chats(): List<AssistChatEntity> = TODO("F12.pampai.4b")
  suspend fun chatsOf(owner: String): List<AssistChatEntity> = TODO("F12.pampai.4b")
  fun observeChats(): Flow<List<AssistChatEntity>> = TODO("F12.pampai.4b")
  fun observeChat(chatId: String): Flow<AssistChatEntity?> = TODO("F12.pampai.4b")
  suspend fun turns(chatId: String): List<AssistChatTurnEntity> = TODO("F12.pampai.4b")
  fun observeTurns(chatId: String): Flow<List<AssistChatTurnEntity>> = TODO("F12.pampai.4b")
  suspend fun appendTurn(turn: AssistChatTurnEntity): AssistChatTurnEntity = TODO("F12.pampai.4b")
  suspend fun setToolsEnabled(chatId: String, enabled: Boolean): Boolean = TODO("F12.pampai.4b")
  suspend fun setSelectedModel(chatId: String, provider: String?, model: String?): Unit = TODO("F12.pampai.4b")
  suspend fun renewFileExpiry(chatId: String, untilMillis: Long): Boolean = TODO("F12.pampai.4b")
  suspend fun setFileTokens(chatId: String, tokens: Int): Unit = TODO("F12.pampai.4b")
  suspend fun recordQuestion(chatId: String, question: String, answer: String, outcome: String, atMillis: Long, requestId: String?): Unit = TODO("F12.pampai.4b")
  suspend fun referencedPaths(): Set<String> = TODO("F12.pampai.4b")
  suspend fun deleteChatRow(chatId: String): Unit = TODO("F12.pampai.4b")
}
