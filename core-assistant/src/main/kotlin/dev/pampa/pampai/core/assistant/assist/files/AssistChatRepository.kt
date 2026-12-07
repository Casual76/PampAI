package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatQueue
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** F12.pampai.4b · Scheletro delle operazioni di PampAI sulle chat dei file. */
@Singleton
class AssistChatRepository internal constructor(
  private val store: AssistChatStore,
  private val storage: AiAssistFileStorage,
  private val queue: () -> AiAssistChatQueue,
  private val keepDays: () -> Int = { AiAssistFileCapabilities.DefaultKeepDays },
) {
  @Inject constructor(store: AssistChatStore, storage: PampaiAssistFileStorage, hosting: dagger.Lazy<PampaiAssistHosting>) :
    this(store, storage, { hosting.get().host.chatQueue }, { hosting.get().host.fileKeepDays })

  suspend fun deleteChat(chatId: String): Boolean = TODO("F12.pampai.4b")
  suspend fun deleteAppChats(packageName: String): Int = TODO("F12.pampai.4b")
  suspend fun renewFileExpiry(chatId: String, nowMillis: Long, keepDays: Int = this.keepDays()): Boolean = TODO("F12.pampai.4b")
  fun observeChats(): Flow<List<AssistChatEntity>> = store.observeChats()
}
