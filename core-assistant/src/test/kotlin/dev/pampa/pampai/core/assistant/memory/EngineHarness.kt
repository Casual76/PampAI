package dev.pampa.pampai.core.assistant.memory

import dev.pampa.pampai.core.assistant.wireText
import android.content.Context
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractor
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.durable.SourceProofValidator
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.TurnPrivacy
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ExecutionResult
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Un fatto personale di prova che l'estrattore finto propone (dati inventati). */
internal const val FAKE_FACT_REPLY =
  """{"fatti":[{"testo":"Frequenta la 4Z al liceo immaginario Volta","chiave":"scuola.classe","argomenti":["scuola","classe"],"scade":null,"sempre":false}]}"""

internal const val NO_FACT_REPLY = """{"fatti":[]}"""

/** Uno strumento di lettura finto: restituisce [output] e non tocca niente. */
internal fun fakeReader(name: String, output: String): AiTool<PampaiToolContext> = object : AiTool<PampaiToolContext> {
  override val name = name
  override val group = PampaiGroup.ARIA
  override val description = "lettura finta di prova"
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: PampaiToolContext) = ToolOutput(output)
}

/**
 * Un motore vero ([AssistantEngine]) su Room in memoria e una cassaforte di prova, con un provider finto
 * scriptabile: per le prove deterministiche della memoria (F12.pampai.3, C1–C14). Niente `delay`: il dopo-turno
 * si aspetta con [awaitAfterTurn], che attende tutto il lavoro lanciato nello scope del runtime.
 */
internal class EngineHarness(
  val context: Context,
  val db: PampaiDatabase,
  val scope: CoroutineScope,
  autoSave: Boolean = true,
  val store: AiMemoryStore = AiMemoryStore.inMemory(),
  tools: List<AiTool<PampaiToolContext>>? = null,
  memoryOverride: MemoryRepository? = null,
  vaultOverride: MemoryVault? = null,
) {
  val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
  val vault: MemoryVault = vaultOverride ?: MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = autoSave)) }, Dispatchers.IO)
  val memory: MemoryRepository = memoryOverride ?: MemoryRepository(vault, db.memories(), db.durable())
  val conversations = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db)
  val streamPrompts = CopyOnWriteArrayList<String>()
  val extractRequests = CopyOnWriteArrayList<ChatRequest>()
  val extractCalls = AtomicInteger(0)
  val appSettings: PampaiSettingsStore = mockk()
  val gate: PampaiConfirmationGate

  /** Cosa risponde l'estrattore alla chiamata numero `index` (da 0). Puo' sospendersi (C8). */
  @Volatile var extractHandler: suspend (index: Int, req: ChatRequest) -> String = { _, _ -> FAKE_FACT_REPLY }

  /** Cosa fa il modello a ogni giro di stream: di serie una risposta di testo. */
  @Volatile var streamHandler: suspend (req: ChatRequest) -> List<ChatDelta> = { listOf(text("Risposta di prova da Aria."), finish()) }

  /** Gira dentro la chiamata del router (prima dello stream). */
  @Volatile var onRouter: suspend () -> Unit = {}

  /** La privacy del turno: di serie pubblica, senza profilo. */
  @Volatile var turnPrivacy: (question: String) -> TurnPrivacy = { q -> publicTurn(q) }

  val mockFoundation: DurableFoundation = mockk(relaxed = true)
  val engine: AssistantEngine

  init {
    coEvery { appSettings.current() } returns PampaiSettings(quickCommands = false)
    every { appSettings.settings } returns MutableStateFlow(PampaiSettings(quickCommands = false))
    gate = PampaiConfirmationGate(AiConfirmationGate(), appSettings)

    val runtime = mockk<AssistantRuntime>(relaxed = true)
    every { runtime.attach(any(), any()) } returns true
    coEvery { runtime.preflight(any()) } returns Unit
    every { runtime.scope } returns scope

    val settingsStore = mockk<AiSettingsStore>()
    coEvery { settingsStore.current() } returns AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))

    val remote = mockk<RemoteSwitches>(relaxed = true)
    coEvery { remote.stopMessage() } returns null

    val hasTools = !tools.isNullOrEmpty()
    val provider = mockk<ChatProvider>()
    every { provider.id } returns ProviderId.GROQ
    coEvery { provider.complete(any()) } coAnswers {
      val req = firstArg<ChatRequest>()
      when {
        req.jsonSchema == AiMemoryExtractor.Schema -> {
          extractRequests += req
          val reply = extractHandler(extractCalls.getAndIncrement(), req)
          ChatTurn(Message.Assistant(reply), FinishReason.STOP, Usage(promptTokens = 40, completionTokens = 20, totalTokens = 60), RateLimitInfo.EMPTY)
        }
        req.jsonSchema != null -> {
          onRouter()
          ChatTurn(Message.Assistant(if (hasTools) """{"gruppi":["aria"]}""" else """{"gruppi":[]}"""), FinishReason.STOP, null, RateLimitInfo.EMPTY)
        }
        else -> ChatTurn(Message.Assistant("Titolo di prova"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      }
    }
    every { provider.stream(any()) } answers {
      val req = firstArg<ChatRequest>()
      streamPrompts += req.messages.wireText()
      flow { streamHandler(req).forEach { emit(it) } }
    }

    val ready = ReadyProvider(provider, "chat-finto", "deep-finto", "llama-router-finto")
    val factory = mockk<ProviderFactory>()
    coEvery { factory.ordered(any()) } returns listOf(ready)
    coEvery { factory.build(any(), any()) } returns ready

    val freeOnly = FreeOnlyGuard(settingsStore)
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = SourceProofValidator.Deny), db, freeOnly)
    coEvery { mockFoundation.withLocalTransaction<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
    coEvery { mockFoundation.withTurnPrivacy<Any?>(any(), any(), any(), any(), any(), any()) } coAnswers { arg<suspend () -> Any?>(5).invoke() }
    val research = mockk<ResearchForeground>()
    coEvery { research.select(any(), any(), any()) } returns null
    coEvery { research.captureTurn(any(), any(), any()) } answers { turnPrivacy(firstArg()) }
    every { research.guarded(any(), any()) } answers { firstArg() }

    val registry = if (hasTools) {
      // Come in produzione (RegistryBuilder): ogni strumento passa da TracedTool, che annota le tracce del turno.
      val reg = ToolRegistry(tools!!.map { TracedTool(it) }, listOf(PampaiGroup.ARIA))
      val holder = mockk<RegistryHolder>()
      every { holder.catalog } returns MutableStateFlow(MountedCatalog(reg, ariaRouter(reg), "", emptyList(), emptySet()))
      holder
    } else {
      RegistryHolder()
    }
    val usage = UsageRepository(db.usageEvents())
    engine = AssistantEngine(
      context, runtime, registry, factory, settingsStore, appSettings, conversations, memory,
      mockk(relaxed = true), gate,
      AiDiagnosticsLog(capacity = 30), usage, AiHttp("test"), ScreenContextStore(), PermissionGate(context),
      ReminderRepository(context, db.reminders()), FluidifyClient(context), remote,
      mockk(relaxed = true), OperationLedger(db), mockk(relaxed = true), budgets, research,
      freeOnly, PampaiVariant.Release, MemoryExtractorFactory(factory, settingsStore, freeOnly, usage),
    )
  }

  private val fakeClock = object : ResearchClock { override fun wall() = 1_000L; override fun tick() = 1_000L }

  fun publicTurn(
    question: String,
    profile: List<RetrievedProfile> = emptyList(),
    block: String = "",
    currentReads: suspend () -> List<dev.pampa.pampai.core.assistant.research.ResearchRead> = { emptyList() },
  ): TurnPrivacy = TurnPrivacy(
    question = question,
    epoch = 0L,
    selected = emptyList(),
    profile = profile,
    promptBlock = block,
    foundation = mockFoundation,
    sources = mockk<ResearchSources>(relaxed = true),
    clock = fakeClock,
    currentReads = currentReads,
  )

  private var token = 100L

  suspend fun ask(conversationId: Long?, question: String, configure: (AssistantRequest) -> AssistantRequest = { it }): ExecutionResult =
    engine.execute(configure(AssistantRequest(conversationId, question, AskMode.TEXT)), ++token)

  suspend fun newChat(title: String = "prova"): Long {
    val id = conversations.createConversation(title, 1_000L)
    conversations.rename(id, title, auto = true)
    return id
  }

  /** Aspetta tutto il lavoro lanciato nello scope del runtime (dopo-turno, titoli), senza ritardi a tempo. */
  suspend fun awaitAfterTurn() {
    while (true) {
      val running = scope.coroutineContext.job.children.filter { it.isActive }.toList()
      if (running.isEmpty()) return
      running.forEach { it.join() }
    }
  }

  fun toolContext(conversationId: Long, fromExternalApp: Boolean = false, question: String = ""): PampaiToolContext = PampaiToolContext(
    app = context, zone = ZoneId.of("UTC"), locale = Locale.ITALIAN, now = { 1_000L },
    surface = Surface.APP, mode = AskMode.TEXT, actionsEnabled = true,
    gate = gate, memory = memory, conversations = conversations, settings = appSettings, http = AiHttp("test"),
    provider = null, deepCapabilities = ModelCapabilities(false, false), conversationId = conversationId,
    permissions = PermissionGate(context), reminders = ReminderRepository(context, db.reminders()),
    fluidify = FluidifyClient(context), usage = UsageRepository(db.usageEvents()),
    aiSettings = mockk(relaxed = true), userQuestion = question, fromExternalApp = fromExternalApp,
  )

  companion object {
    fun text(value: String): ChatDelta = ChatDelta.Text(value)
    fun finish(): ChatDelta = ChatDelta.Finish(FinishReason.STOP, Usage(10, 5, 15), RateLimitInfo.EMPTY)
    fun toolCall(name: String): List<ChatDelta> = listOf(
      ChatDelta.ToolCallPart(0, "c-$name", name, "{}"),
      ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY),
    )

    /** Primo giro: chiama [tool]; dopo il risultato: risponde [answer]. */
    fun callThenAnswer(tool: String, answer: String): suspend (ChatRequest) -> List<ChatDelta> = { req ->
      if (req.messages.lastOrNull() is Message.ToolResult) listOf(text(answer), finish()) else toolCall(tool)
    }
  }
}
