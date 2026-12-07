package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileModels
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestratorConfig
import dev.antigravity.fluidengine.ai.provider.AiFileReading
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import javax.inject.Inject
import javax.inject.Singleton

/** F12.pampai.4b · Scheletro delle capacita' dei file del modello di PampAI. */
@Singleton
class PampaiAssistFileModels internal constructor(
  private val settings: suspend () -> AiSettings,
  private val keyStates: suspend () -> Map<ProviderId, KeyState>,
  private val catalogue: suspend (ProviderId) -> ModelCatalogue?,
  private val chatModel: suspend (String) -> Pair<String, String>?,
  private val config: AiOrchestratorConfig = AiOrchestratorConfig(),
) : AiAssistFileModels {

  @Inject constructor(settingsStore: AiSettingsStore, keys: AiKeyStore, catalogs: ModelCatalogStore, store: AssistChatStore) : this(
    settings = { settingsStore.current() },
    keyStates = { keys.currentStates() },
    catalogue = { catalogs.load(it) },
    chatModel = { id -> store.chat(id)?.let { e -> e.selectedProvider?.let { p -> e.selectedModel?.let { m -> p to m } } } },
  )

  /** Il modello scelto per i file: il servizio, il modello, cosa legge e le capacita' annunciate. */
  data class Choice(
    val provider: ProviderId,
    val model: String,
    val reading: AiFileReading,
    val capabilities: AiAssistFileCapabilities,
    val info: ModelInfo? = null,
  )

  suspend fun choose(chatId: String?): Choice? = TODO("F12.pampai.4b")

  override fun capabilities(caller: AiAssistCaller, chatId: String?): AiAssistFileCapabilities? = TODO("F12.pampai.4b")
}
