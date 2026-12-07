package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistory
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import dev.pampa.pampai.core.assistant.memory.MemoryInboxHandle
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** F12.pampai.4a1 · L'ospite dell'assistenza di PampAI, uno per processo (scheletro). */
@Singleton
class PampaiAssistHosting @Inject constructor(
  @ApplicationContext private val context: Context,
  private val executor: dagger.Lazy<AssistExecutor>,
  private val history: AssistHistoryStore,
  private val readiness: AssistReadiness,
  private val variant: PampaiVariant,
  private val memoryInbox: dagger.Lazy<MemoryInboxHandle>,
) {
  val host: AiAssistHost get() = TODO("F12.pampai.4a1")

  suspend fun memory(method: String, json: String, caller: AiMemoryCaller): String = TODO("F12.pampai.4a1")

  companion object {
    fun build(
      context: Context,
      executor: AiAssistExecutor,
      history: AiAssistHistory?,
      ready: () -> ReadyState,
      devBuild: Boolean,
    ): AiAssistHost = TODO("F12.pampai.4a1")
  }
}
