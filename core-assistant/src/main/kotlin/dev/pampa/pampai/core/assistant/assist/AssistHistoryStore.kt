package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistory
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** F12.pampai.4a1 · Il registro «Dalle app» (scheletro). */
@Singleton
class AssistHistoryStore internal constructor(
  private val dao: () -> AssistHistoryDao,
  private val io: CoroutineDispatcher,
  private val log: (String) -> Unit,
) : AiAssistHistory {
  @Inject constructor(dao: dagger.Lazy<AssistHistoryDao>) : this({ dao.get() }, Dispatchers.IO, {})

  override fun record(entry: AiAssistHistoryEntry): Unit = TODO("F12.pampai.4a1")

  suspend fun all(): List<AiAssistHistoryEntry> = TODO("F12.pampai.4a1")

  suspend fun byApp(app: String): List<AiAssistHistoryEntry> = TODO("F12.pampai.4a1")

  suspend fun delete(requestId: String): Unit = TODO("F12.pampai.4a1")

  suspend fun deleteApp(app: String): Unit = TODO("F12.pampai.4a1")

  suspend fun clear(): Unit = TODO("F12.pampai.4a1")

  /** Aspetta le scritture in coda (per le prove e per chi deve rileggere subito). */
  suspend fun flush(): Unit = TODO("F12.pampai.4a1")
}
