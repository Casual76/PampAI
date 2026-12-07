package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.research.ResearchSources
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.4a2 · Tabella delle revoche (scheletro API per le prove rosse).
 */
@Singleton
class AssistRevocationCoordinator internal constructor(
  private val host: () -> AiAssistHost,
  private val historyStore: AssistHistoryStore,
  private val memoryRepository: MemoryRepository,
  private val revokeGrant: suspend (String) -> Unit,
  private val onForgetChats: suspend (String) -> Unit = {},
  private val clock: () -> Long = System::currentTimeMillis,
) {
  @Inject constructor(
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    memoryRepository: MemoryRepository,
    researchSources: ResearchSources,
  ) : this(
    host = { hosting.host },
    historyStore = historyStore,
    memoryRepository = memoryRepository,
    revokeGrant = { id -> researchSources.revoke(id) },
  )

  suspend fun forgetApp(packageName: String) {
    TODO("F12.pampai.4a2")
  }

  suspend fun clearAppHistory(packageName: String) {
    TODO("F12.pampai.4a2")
  }

  suspend fun forgetAppMemories(packageName: String) {
    TODO("F12.pampai.4a2")
  }

  suspend fun revokeSourceGrant(grantId: String) {
    TODO("F12.pampai.4a2")
  }
}
