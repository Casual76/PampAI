package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.assist.AssistExecutor
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import javax.inject.Inject
import javax.inject.Singleton

/** F12.pampai.4b · Scheletro di «Continua in PampAI»: le domande scritte in PampAI in una chat dei file. */
@Singleton
class AssistFileChatService internal constructor(
  private val host: () -> AiAssistHost,
  private val store: AssistChatStore,
  private val executor: () -> AiAssistExecutor,
  private val capabilities: suspend (owner: String, chatId: String) -> AiAssistFileCapabilities?,
  private val callerOf: (String) -> AiAssistCaller,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  @Inject constructor(
    hosting: PampaiAssistHosting,
    store: AssistChatStore,
    executor: dagger.Lazy<AssistExecutor>,
    models: PampaiAssistFileModels,
    registry: RegistryHolder,
  ) : this(
    host = { hosting.host },
    store = store,
    executor = { executor.get() },
    capabilities = { _, chatId -> models.choose(chatId)?.capabilities },
    callerOf = { pkg -> AiAssistCaller(pkg, hosting.host.policy.entryFor(pkg)?.name ?: pkg, null) },
  )

  /** Com'e' andata una domanda scritta in PampAI. */
  sealed interface Outcome {
    data class Done(val answer: String) : Outcome
    /** Il modello di adesso non legge la chat cosi' com'e' (`file_needs_text`, `file_no_reader`, `file_pages`). */
    data class Blocked(val error: AiAssistError) : Outcome
    data class Failed(val code: String) : Outcome
    data object NotFound : Outcome
  }

  suspend fun check(chatId: String): AiAssistError? = TODO("F12.pampai.4b")

  suspend fun ask(chatId: String, question: String, onQueued: () -> Unit = {}, onText: (String) -> Unit = {}): Outcome = TODO("F12.pampai.4b")

  fun busy(chatId: String): Boolean = host().chatQueue.busy(chatId)
}
