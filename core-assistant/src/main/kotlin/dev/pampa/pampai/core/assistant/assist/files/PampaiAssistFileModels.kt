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
import dev.antigravity.fluidengine.ai.provider.AiFileCost
import dev.antigravity.fluidengine.ai.provider.AiFileReading
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.runtime.FreeOnly
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

/**
 * F12.pampai.4b · Le capacita' dei file del modello che PampAI usera' per la prossima domanda di una chat dei file
 * (`AiAssistFileModels`, F9.12), con le API dell'engine: `AiFileReading.of`, `AiOrchestratorConfig.fileTextChars`,
 * `AiFileCost.of`, `AiAssistFileCapabilities.forModel`.
 *
 * Il modello ([choose]):
 * - per una chat che c'e' gia', quello scelto per la chat (`selectedProvider`/`selectedModel`) se il servizio ha ancora la
 *   chiave verificata e «Solo modelli gratuiti» lo ammette;
 * - altrimenti il modello per i documenti e le domande difficili (il profondo, o quello della chat se il profondo non e'
 *   scelto) del primo servizio nell'ordine dell'utente con la chiave verificata e ammesso da «Solo modelli gratuiti»,
 *   come `ModelSelection` e `AssistExecutor.providersFor`.
 * - Null: nessun servizio pronto, i file ora non si leggono.
 *
 * `officeVerified` resta spento (Office non e' provato su un servizio vero) e il «Supporto visivo» non entra: nessuna
 * foto si fa descrivere da un altro modello in una chat dei file. L'ospite chiama [capabilities] in modo sincrono (dai
 * fili del provider e dalle sue coroutine): il calcolo gira lì, una lettura delle impostazioni e del catalogo salvato.
 */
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
  ) {
    override fun toString(): String = "Choice(provider=$provider, routed=${reading.routed})"
  }

  suspend fun choose(chatId: String?): Choice? {
    val current = settings()
    val states = keyStates()
    val verified = current.chatOrder.filter { states[it]?.verified == true }
    if (verified.isEmpty()) return null
    chatId?.let { id -> runCatching { chatModel(id) }.getOrNull() }?.let { (providerName, model) ->
      val provider = ProviderId.entries.firstOrNull { it.name == providerName }
      if (provider != null && provider in verified && model.isNotBlank()) {
        choice(current, provider, model)?.let { return it }
      }
    }
    for (provider in verified) {
      val model = (current.deepModel(provider) ?: current.chatModel(provider))?.takeIf { it.isNotBlank() } ?: continue
      choice(current, provider, model)?.let { return it }
    }
    return null
  }

  override fun capabilities(caller: AiAssistCaller, chatId: String?): AiAssistFileCapabilities? = try {
    runBlocking { choose(chatId)?.capabilities }
  } catch (e: CancellationException) {
    null
  }

  /** Il modello [model] di [provider], se «Solo modelli gratuiti» lo ammette. */
  private suspend fun choice(current: AiSettings, provider: ProviderId, model: String): Choice? {
    val cat = runCatching { catalogue(provider) }.getOrNull()
    if (FreeOnly.blocksAttempt(current, provider, model, listOf(model), webSearch = false, catalogue = cat) != null) return null
    val info = cat?.chat(model)
    val reading = AiFileReading.of(provider, model, cat, visionHelper = false, officeVerified = false)
    val textChars = config.fileTextChars(provider, info?.contextWindow)
    val caps = AiAssistFileCapabilities.forModel(reading, textChars, AiFileCost.of(provider, info))
    return Choice(provider, model, reading, caps, info)
  }
}
