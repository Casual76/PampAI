package dev.pampa.pampai.core.assistant.runtime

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
import dev.antigravity.fluidengine.ai.orchestrator.AskInput
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.attachments.AttachmentReader
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.durable.SourceProofValidator
import dev.pampa.pampai.core.assistant.memory.MemoryExtractorFactory
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.receipts.ReceiptActions
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.TurnPrivacy
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.InMemorySettingChangesFiles
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.settings.SettingChangesStore
import dev.pampa.pampai.core.assistant.settings.SettingPorts
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.serialization.json.Json

/**
 * F12.pampai.2a · Il motore vero ([AssistantEngine]) su Room (anche su file, per i riavvii), con un servizio finto che
 * registra ogni richiesta: per le prove della storia lunga, del prompt fermo, del contesto in coda, della ricerca degli
 * strumenti e del contatore. Un "riavvio" e' un altro [HistoryHarness] sullo stesso database e sullo stesso [store]: un
 * motore nuovo, con `memoryConversations` vuota.
 */
internal class HistoryHarness(
  val context: Context,
  val db: PampaiDatabase,
  val scope: CoroutineScope,
  val store: AiMemoryStore = AiMemoryStore.inMemory(),
  catalogue: ModelCatalogue? = null,
  val holder: RegistryHolder = RegistryHolder(),
  val providerId: ProviderId = ProviderId.GROQ,
  chatModel: String = "chat-finto",
  attachmentReader: AttachmentReader = mockk(relaxed = true),
  transports: List<ReadyProvider>? = null,
  budgetClock: () -> Long = System::currentTimeMillis,
  liveRuntime: AssistantRuntime? = null,
  search: dev.pampa.pampai.core.assistant.search.PampaiSearchEngine? = null,
  http: AiHttp = AiHttp("test"),
  settingChanges: SettingChangeExecutor? = null,
) {
  val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
  val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = true)) }, Dispatchers.IO)
  val memory = MemoryRepository(vault, db.memories(), db.durable())
  val conversations = if (search == null) ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db)
    else ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db, { search })

  /** Ogni giro di chat, com'e' partito. */
  val streamRequests = CopyOnWriteArrayList<ChatRequest>()

  /** Le chiamate senza stream: router, riassunto, titolo, estrattore. */
  val completeRequests = CopyOnWriteArrayList<ChatRequest>()
  /** Ogni stato pubblicato verso il runtime (compresi `Done` con `chips` e `followUps`). */
  val published = CopyOnWriteArrayList<AssistantState>()
  /** Ogni [AskInput] preparato dall'engine (domande e `estimateContext`). */
  val askInputs = CopyOnWriteArrayList<AskInput<dev.pampa.pampai.core.assistant.tools.PampaiToolContext>>()
  val routerCalls = AtomicInteger()
  val summaryCalls = AtomicInteger()

  @Volatile var titleHandler: suspend () -> String = { "Titolo di prova" }
  @Volatile var streamHandler: suspend (ChatRequest) -> List<ChatDelta> = { listOf(text("Risposta di prova."), finish()) }

  /** Al posto di [streamHandler], per fermare la risposta a metà. */
  @Volatile var streamFlow: ((ChatRequest) -> kotlinx.coroutines.flow.Flow<ChatDelta>)? = null

  /** Il riassunto finto ripete tutto quello che riceve: se un ricordo ci entrasse, si vedrebbe. */
  @Volatile var summaryHandler: (ChatRequest) -> String = { req -> "Riassunto finto. " + req.messages.joinToString(" ") { (it as? Message.User)?.text.orEmpty() }.takeLast(1_500) }
  @Volatile var pampai = PampaiSettings(quickCommands = false)
  @Volatile var ai = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
  @Volatile var turnPrivacy: (String) -> TurnPrivacy = { q -> publicTurn(q) }

  /** Le domande lette per decidere una ricerca nelle fonti della persona o i dati del suo profilo. */
  val researchQuestions = CopyOnWriteArrayList<String>()
  @Volatile var webSearchHandler: (suspend (ChatRequest) -> ChatTurn)? = null

  /** Il cancello delle conferme della chat: le prove rispondono da qui. */
  val confirmations = AiConfirmationGate()

  val remote: RemoteSwitches = mockk(relaxed = true)
  val mockFoundation: DurableFoundation = mockk(relaxed = true)
  val engine: AssistantEngine

  init {
    val appSettings = mockk<PampaiSettingsStore>()
    coEvery { appSettings.current() } answers { pampai }
    coEvery { appSettings.setFollowUps(any()) } answers { pampai = pampai.copy(followUps = firstArg<Boolean>()) }
    every { appSettings.settings } answers { MutableStateFlow(pampai) }
    val gate = PampaiConfirmationGate(confirmations, appSettings)
    val runtime = liveRuntime ?: mockk<AssistantRuntime>(relaxed = true).also { rt ->
      val selection = mockk<ModelSelection>(relaxed = true)
      every { selection.state } returns MutableStateFlow(ModelPickerState())
      every { rt.modelSelection } returns selection
      every { rt.attach(any(), any()) } returns true
      every { rt.publish(any(), any()) } answers { published += secondArg<AssistantState>(); true }
      coEvery { rt.preflight(any()) } returns Unit
      every { rt.scope } returns scope
    }
    val settingsStore = mockk<AiSettingsStore>()
    coEvery { settingsStore.current() } answers { ai }
    coEvery { remote.stopMessage() } returns null

    val provider = mockk<ChatProvider>()
    every { provider.id } returns providerId
    coEvery { provider.complete(any()) } coAnswers {
      val req = firstArg<ChatRequest>()
      completeRequests += req
      if (req.webSearch) webSearchHandler?.let { return@coAnswers it(req) }
      val reply = when {
        req.jsonSchema == AiMemoryExtractor.Schema -> """{"fatti":[]}"""
        req.jsonSchema != null -> { routerCalls.incrementAndGet(); """{"gruppi":[]}""" }
        req.maxOutputTokens == 24 -> titleHandler()
        else -> { summaryCalls.incrementAndGet(); summaryHandler(req) }
      }
      ChatTurn(Message.Assistant(reply), FinishReason.STOP, Usage(30, 10, 40), RateLimitInfo.EMPTY)
    }
    every { provider.stream(any()) } answers {
      val req = firstArg<ChatRequest>()
      streamRequests += req
      streamFlow?.invoke(req) ?: flow { streamHandler(req).forEach { emit(it) } }
    }
    val ready = ReadyProvider(provider, chatModel, null, "router-finto", chatModel, catalogue)
    val factory = mockk<ProviderFactory>()
    coEvery { factory.ordered(any()) } returns (transports ?: listOf(ready))
    coEvery { factory.build(any(), any()) } returns (transports?.first() ?: ready)

    val freeOnly = FreeOnlyGuard(settingsStore)
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = SourceProofValidator.Deny), db, freeOnly, budgetClock)
    coEvery { mockFoundation.withLocalTransaction<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
    coEvery { mockFoundation.withTurnPrivacy<Any?>(any(), any(), any(), any(), any(), any()) } coAnswers { arg<suspend () -> Any?>(5).invoke() }
    val research = mockk<ResearchForeground>()
    coEvery { research.select(any(), any(), any()) } answers { researchQuestions += firstArg<String>(); null }
    coEvery { research.captureTurn(any(), any(), any()) } answers { researchQuestions += firstArg<String>(); turnPrivacy(firstArg()) }
    every { research.guarded(any(), any()) } answers { firstArg() }
    val usage = UsageRepository(db.usageEvents())
    val personality = PersonalityStore(InMemoryPersonalityFiles())
    engine = AssistantEngine(
      context, runtime, holder, factory, settingsStore, appSettings, conversations, memory,
      attachmentReader, gate,
      AiDiagnosticsLog(capacity = 30), usage, http, ScreenContextStore(), PermissionGate(context),
      ReminderRepository(context, db.reminders()), FluidifyClient(context), remote,
      mockk(relaxed = true), OperationLedger(db),
      // Nessuna fonte da rileggere: un esito incerto resta incerto.
      mockk<ReceiptActions>(relaxed = true) { coEvery { reconcile(any()) } returns null }, budgets, research,
      freeOnly, PampaiVariant.Release, MemoryExtractorFactory(factory, settingsStore, freeOnly, usage),
      personality,
      settingChanges ?: SettingChangeExecutor(
        appSettings, settingsStore, EngineSettingsStore(context), personality, SettingChangesStore(InMemorySettingChangesFiles()),
        conversations, SettingPorts.None, System::currentTimeMillis, { java.util.UUID.randomUUID().toString() },
      ),
    ).also { built -> built.observeAskInput = { askInputs += it } }
  }

  private val fakeClock = object : ResearchClock { override fun wall() = 1_000L; override fun tick() = 1_000L }

  fun publicTurn(question: String, profile: List<RetrievedProfile> = emptyList(), block: String = ""): TurnPrivacy = TurnPrivacy(
    question = question, epoch = 0L, selected = emptyList(), profile = profile, promptBlock = block,
    foundation = mockFoundation, sources = mockk<ResearchSources>(relaxed = true), clock = fakeClock, currentReads = { emptyList() },
  )

  private var token = 100L

  suspend fun ask(conversationId: Long?, question: String, configure: (AssistantRequest) -> AssistantRequest = { it }): ExecutionResult =
    engine.execute(configure(AssistantRequest(conversationId, question, AskMode.TEXT)), ++token)

  suspend fun newChat(title: String = "prova"): Long {
    val id = conversations.createConversation(title, 1_000L)
    conversations.rename(id, title, auto = true)
    return id
  }

  /** Aspetta il lavoro lanciato nello scope del runtime (titoli, dopo-turno). */
  suspend fun settle() {
    while (true) {
      val running = scope.coroutineContext.job.children.filter { it.isActive }.toList()
      if (running.isEmpty()) return
      running.forEach { it.join() }
    }
  }

  /** Tutto il testo dei messaggi di una richiesta (sistema, storia, domanda, risultati). */
  fun ChatRequest.allText(): String = messages.joinToString("\n") { m ->
    when (m) {
      is Message.System -> m.text
      is Message.User -> m.text
      is Message.Assistant -> m.text.orEmpty() + m.toolCalls.joinToString { it.name + it.arguments }
      is Message.ToolResult -> m.content
    }
  }

  companion object {
    fun text(value: String): ChatDelta = ChatDelta.Text(value)
    fun finish(usage: Usage? = Usage(10, 5, 15), served: String? = null): ChatDelta =
      ChatDelta.Finish(FinishReason.STOP, usage, RateLimitInfo.EMPTY, servedModel = served)
    fun toolCall(name: String, args: String = "{}", id: String = "c-$name"): List<ChatDelta> = listOf(
      ChatDelta.ToolCallPart(0, id, name, args),
      ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY),
    )
  }
}
