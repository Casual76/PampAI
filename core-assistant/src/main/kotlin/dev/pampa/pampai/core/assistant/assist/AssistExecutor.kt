package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.pampa.pampai.core.assistant.db.UsageEventDao
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import javax.inject.Inject
import javax.inject.Singleton

/** F12.pampai.4a1 · L'esecutore delle domande delle altre app (scheletro). */
@Singleton
class AssistExecutor internal constructor(
  private val catalog: () -> MountedCatalog,
  private val providers: suspend () -> List<ReadyProvider>,
  private val settings: suspend () -> AiSettings,
  private val budgets: RuntimeBudgetCoordinator,
  private val usage: AssistUsage,
  private val contexts: AssistToolContexts,
  private val clock: () -> Long = System::currentTimeMillis,
) : AiAssistExecutor {

  @Inject constructor(
    registry: RegistryHolder,
    providers: ProviderFactory,
    settingsStore: AiSettingsStore,
    budgets: RuntimeBudgetCoordinator,
    freeOnly: FreeOnlyGuard,
    usageEvents: UsageEventDao,
    contexts: AssistToolContexts,
  ) : this(
    catalog = { registry.catalog.value },
    providers = { providers.ordered(ProviderFactory.Kind.CHAT).map(freeOnly::wrap) },
    settings = { settingsStore.current() },
    budgets = budgets,
    usage = AssistUsage(usageEvents),
    contexts = contexts,
  )

  override val untrustedContract: Int get() = CONTRACT

  override suspend fun execute(call: AiAssistCall, sink: AiAssistSink): Unit = TODO("F12.pampai.4a1")

  companion object {
    /** Scheletro: il contratto delle domande non fidate non e' ancora applicato. */
    const val CONTRACT: Int = 0
  }
}
