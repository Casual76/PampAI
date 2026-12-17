package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.SourceProofValidator
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.TurnPrivacy
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json

/** Il motore vero sopra Room e il runtime della prova. Il servizio è finto: dà una risposta dopo [beforeAnswer]. */
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
internal fun realEngine(
  context: Context, db: PampaiDatabase, conversations: ConversationsRepository, runtime: AssistantRuntime,
  beforeAnswer: suspend () -> Unit,
): AssistantEngine {
  val app = PampaiSettings(quickCommands = false)
  val appSettings = mockk<PampaiSettingsStore>()
  coEvery { appSettings.current() } returns app
  every { appSettings.settings } returns MutableStateFlow(app)
  val settings = mockk<AiSettingsStore>()
  coEvery { settings.current() } returns AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
  val remote = mockk<RemoteSwitches>(relaxed = true)
  coEvery { remote.stopMessage() } returns null

  val provider = mockk<ChatProvider>()
  every { provider.id } returns ProviderId.GROQ
  coEvery { provider.complete(any()) } returns
    ChatTurn(Message.Assistant("""{"gruppi":[]}"""), FinishReason.STOP, Usage(1, 1, 2), RateLimitInfo.EMPTY)
  every { provider.stream(any()) } returns flow {
    beforeAnswer()
    emit(ChatDelta.Text("Risposta di prova."))
    emit(ChatDelta.Finish(FinishReason.STOP, Usage(1, 1, 2), RateLimitInfo.EMPTY))
  }
  val ready = ReadyProvider(provider, "chat-finto", null, "router-finto", "chat-finto", null)
  val factory = mockk<ProviderFactory>()
  coEvery { factory.ordered(any()) } returns listOf(ready)
  coEvery { factory.build(any(), any()) } returns ready

  val foundation = mockk<DurableFoundation>(relaxed = true)
  coEvery { foundation.withLocalTransaction<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
  coEvery { foundation.withTurnPrivacy<Any?>(any(), any(), any(), any(), any(), any()) } coAnswers { arg<suspend () -> Any?>(5).invoke() }
  val clock = object : ResearchClock { override fun wall() = 1_000L; override fun tick() = 1_000L }
  val research = mockk<ResearchForeground>()
  coEvery { research.select(any(), any(), any()) } returns null
  coEvery { research.captureTurn(any(), any(), any()) } answers {
    TurnPrivacy(firstArg(), 0L, emptyList(), emptyList(), "", foundation, mockk(relaxed = true), clock) { emptyList() }
  }
  every { research.guarded(any(), any()) } answers { firstArg() }
  val freeOnly = FreeOnlyGuard(settings)
  val vault = MemoryVault({ AiMemoryBook.open(AiMemoryStore.inMemory(), AiMemoryConfig(autoSave = true)) }, Dispatchers.IO)
  return AssistantEngine(
    context, runtime, RegistryHolder(), factory, settings, appSettings, conversations,
    MemoryRepository(vault, db.memories(), db.durable()), mockk(relaxed = true), PampaiConfirmationGate(AiConfirmationGate(), appSettings),
    AiDiagnosticsLog(capacity = 30), UsageRepository(db.usageEvents()), AiHttp("test"), ScreenContextStore(), PermissionGate(context),
    ReminderRepository(context, db.reminders()), FluidifyClient(context), remote, mockk(relaxed = true), OperationLedger(db),
    mockk(relaxed = true), RuntimeBudgetCoordinator(BudgetLedger(db, proofs = SourceProofValidator.Deny), db, freeOnly, System::currentTimeMillis),
    research, freeOnly,
  )
}
