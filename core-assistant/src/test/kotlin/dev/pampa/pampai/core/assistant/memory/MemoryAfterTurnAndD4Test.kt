package dev.pampa.pampai.core.assistant.memory

import dev.pampa.pampai.core.assistant.wireText
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractor
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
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
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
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
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.durable.SourceProofValidator
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchRunner
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.TurnPrivacy
import dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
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
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import kotlinx.coroutines.flow.MutableStateFlow
import dev.pampa.pampai.core.assistant.tools.aria.RicordaTool
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryAfterTurnAndD4Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var bgScope: CoroutineScope
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }

  @After
  fun tearDown() {
    bgScope.cancel()
    db.close()
  }

  private data class Harness(
    val store: AiMemoryStore,
    val vault: MemoryVault,
    val memory: MemoryRepository,
    val conversations: ConversationsRepository,
    val diagnostics: AiDiagnosticsLog,
    val usage: UsageRepository,
    val engine: AssistantEngine,
    val streamPrompts: MutableList<String>,
    val extractRequests: MutableList<ChatRequest>,
    val research: ResearchForeground,
  )

  private fun harness(
    providerId: ProviderId = ProviderId.GROQ,
    routerModel: String = "llama-router-finto",
    freeOnlyOn: Boolean = true,
    autoSave: Boolean = true,
    catalogue: ModelCatalogue? = null,
    extractReplyJson: String = """{"fatti":[{"testo":"Frequenta la 4Z al liceo immaginario Volta","chiave":"scuola.classe","argomenti":["scuola","classe"],"scade":null,"sempre":false}]}""",
    emitExternalTool: Boolean = false,
    externalTool: String = "cerca_web",
    extractorFactory: ((MemoryExtractorFactory) -> MemoryExtractorFactory)? = null,
  ): Harness {
    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = autoSave)) }, Dispatchers.IO)
    val memory = MemoryRepository(vault, db.memories(), db.durable())
    val conversations = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db)
    val diagnostics = AiDiagnosticsLog(capacity = 30)
    val usage = UsageRepository(db.usageEvents())

    val runtime = mockk<AssistantRuntime>(relaxed = true)
    every { runtime.attach(any(), any()) } returns true
    coEvery { runtime.preflight(any()) } returns Unit
    every { runtime.scope } returns bgScope

    val settingsStore = mockk<AiSettingsStore>()
    val aiSettings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = freeOnlyOn))
    coEvery { settingsStore.current() } returns aiSettings

    val appSettings = mockk<PampaiSettingsStore>()
    coEvery { appSettings.current() } returns PampaiSettings(quickCommands = false)

    val remote = mockk<RemoteSwitches>(relaxed = true)
    coEvery { remote.stopMessage() } returns null

    val streamPrompts = mutableListOf<String>()
    val extractRequests = mutableListOf<ChatRequest>()
    val provider = mockk<ChatProvider>()
    every { provider.id } returns providerId
    coEvery { provider.complete(any()) } coAnswers {
      val req = firstArg<ChatRequest>()
      when {
        req.jsonSchema == AiMemoryExtractor.Schema -> {
          extractRequests += req
          ChatTurn(
            Message.Assistant(extractReplyJson),
            FinishReason.STOP,
            Usage(promptTokens = 40, completionTokens = 20, totalTokens = 60),
            RateLimitInfo.EMPTY,
          )
        }
        req.jsonSchema != null -> {
          val groups = if (emitExternalTool) """{"gruppi":["aria"]}""" else """{"gruppi":[]}"""
          ChatTurn(Message.Assistant(groups), FinishReason.STOP, null, RateLimitInfo.EMPTY)
        }
        else -> {
          ChatTurn(Message.Assistant("Titolo di prova"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
        }
      }
    }
    var round = 0
    every { provider.stream(any()) } answers {
      val req = firstArg<ChatRequest>()
      streamPrompts += req.messages.wireText()
      val currentRound = ++round
      flow {
        if (emitExternalTool && currentRound == 1) {
          emit(ChatDelta.ToolCallPart(0, "c1", externalTool, "{}"))
          emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
        } else {
          emit(ChatDelta.Text("Risposta di prova da Aria."))
          emit(ChatDelta.Finish(FinishReason.STOP, Usage(10, 5, 15), RateLimitInfo.EMPTY))
        }
      }
    }

    val ready = ReadyProvider(provider, "chat-finto", "deep-finto", routerModel, catalogue = catalogue)
    val factory = mockk<ProviderFactory>()
    coEvery { factory.ordered(any()) } returns listOf(ready)
    coEvery { factory.build(any(), any()) } returns ready

    val freeOnly = FreeOnlyGuard(settingsStore)
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = SourceProofValidator.Deny), db, freeOnly)
    val research = mockk<ResearchForeground>()
    val mockFoundation = mockk<DurableFoundation>(relaxed = true)
    coEvery { mockFoundation.withLocalTransaction<Any?>(any()) } coAnswers {
      firstArg<suspend () -> Any?>().invoke()
    }
    coEvery { mockFoundation.withTurnPrivacy<Any?>(any(), any(), any(), any(), any(), any()) } coAnswers {
      arg<suspend () -> Any?>(5).invoke()
    }
    val mockSources = mockk<ResearchSources>(relaxed = true)
    val fakeClock = object : ResearchClock { override fun wall() = 1_000L; override fun tick() = 1_000L }
    coEvery { research.select(any(), any(), any()) } returns null
    coEvery { research.captureTurn(any(), any(), any()) } answers {
      TurnPrivacy(
        question = firstArg(),
        epoch = 0L,
        selected = emptyList(),
        profile = emptyList(),
        promptBlock = "",
        foundation = mockFoundation,
        sources = mockSources,
        clock = fakeClock,
        currentReads = { emptyList() },
      )
    }
    every { research.guarded(any(), any()) } answers { firstArg() }

    val registry = if (emitExternalTool) {
      val ext = object : AiTool<PampaiToolContext> {
        override val name = externalTool
        override val group = PampaiGroup.ARIA
        override val description = "lettura esterna finta"
        override val parameters = Schema.obj(emptyMap())
        override suspend fun run(args: JsonObject, ctx: PampaiToolContext) = ToolOutput("testo pagina esterna")
      }
      val reg = ToolRegistry(listOf(ext), listOf(PampaiGroup.ARIA))
      val holder = mockk<RegistryHolder>()
      every { holder.catalog } returns MutableStateFlow(MountedCatalog(reg, ariaRouter(reg), "", emptyList(), emptySet()))
      holder
    } else {
      RegistryHolder()
    }

    val engine = AssistantEngine(
      context, runtime, registry, factory, settingsStore, appSettings, conversations, memory,
      mockk(relaxed = true), PampaiConfirmationGate(AiConfirmationGate(), appSettings),
      diagnostics, usage, AiHttp("test"), ScreenContextStore(), PermissionGate(context),
      ReminderRepository(context, db.reminders()), FluidifyClient(context), remote,
      mockk(relaxed = true), OperationLedger(db), mockk(relaxed = true), budgets, research,
      freeOnly, PampaiVariant.Release,
      MemoryExtractorFactory(factory, settingsStore, freeOnly, usage).let { real -> extractorFactory?.invoke(real) ?: real },
    )
    return Harness(store, vault, memory, conversations, diagnostics, usage, engine, streamPrompts, extractRequests, research)
  }

  @Test
  fun afterTurnPersistsCardAndUndoSurvivesRestart() = runBlocking {
    val h = harness(autoSave = true)
    val cid = h.conversations.createConversation("scuola", 1_000L)
    h.conversations.rename(cid, "scuola", auto = true)

    val res = h.engine.execute(AssistantRequest(cid, "Frequento la 4Z al liceo immaginario Volta", AskMode.TEXT), 1L)
    assertEquals("Risposta di prova da Aria.", res.answer)

    // Attende il dopo-turno asincrono su IO e verifica la persistenza in messages.memoryNoticesJson.
    val messages = withTimeout(5_000L) {
      while (true) {
        val list = h.conversations.observeMessages(cid).first()
        val assistant = list.lastOrNull { it.role.name == "ASSISTANT" }
        if (assistant != null && assistant.memoryNotices.isNotEmpty()) return@withTimeout list
        delay(25L)
      }
      @Suppress("UNREACHABLE_CODE")
      emptyList()
    }

    val notice = messages.last().memoryNotices.single()
    assertEquals(AiMemoryNotice.KindRemembered, notice.kind)
    assertTrue(notice.text.contains("4Z"))
    assertEquals(1, h.extractRequests.size)

    // Mai in AiDiagnosticsLog: l'unico record presente e' quello del turno di chat (10+5), mai l'estrattore (40+20).
    assertEquals("Solo il turno di chat in AiDiagnosticsLog, mai l'estrattore", 1, h.diagnostics.entries.value.size)
    assertEquals(10, h.diagnostics.entries.value.single().usage?.promptTokens)
    assertEquals(5, h.diagnostics.entries.value.single().usage?.completionTokens)
    // Consumi contabilizzati senza testo dei ricordi.
    val usageEvents = withTimeout(3_000L) {
      while (true) {
        val list = h.usage.observeSince(0L).first()
        if (list.any { it.model == "llama-router-finto" }) return@withTimeout list
        delay(25L)
      }
      @Suppress("UNREACHABLE_CODE")
      emptyList()
    }
    val memUsage = usageEvents.first { it.model == "llama-router-finto" }
    assertEquals(40, memUsage.promptTokens)
    assertEquals(20, memUsage.completionTokens)
    assertFalse(memUsage.error.orEmpty().contains("Volta"))

    // Simula un riavvio dell'app: nuovo AiMemoryBook sullo stesso store e nuova istanza MemoryRepository.
    val restartedVault = MemoryVault({ AiMemoryBook.open(h.store, AiMemoryConfig(autoSave = true)) }, Dispatchers.IO)
    val restartedRepo = MemoryRepository(restartedVault, db.memories(), db.durable())
    val persistedNotice = h.conversations.observeMessages(cid).first().last().memoryNotices.single()
    assertTrue("Annulla deve funzionare dopo riavvio", restartedRepo.undo(persistedNotice.id))
    assertTrue("Dopo Annulla il ricordo sparisce dal book", restartedRepo.listAiMemories().isEmpty())
  }

  @Test
  fun afterTurnBlockedOnAllGuardsAndExternalApp() = runBlocking {
    val h = harness(autoSave = true)
    h.memory.remember(AiMemoryProposal("Studia nella classe 4Z", always = true), AiMemorySource.Manual, confirmed = true)

    // 1. Chat temporanea
    assertNotNull(h.engine.execute(AssistantRequest(null, "Sono allergico alle fragole finte", AskMode.TEXT, temporary = true), 1L).answer)
    // 2. Schermo bloccato
    assertNotNull(h.engine.execute(AssistantRequest(null, "Sono allergico alle fragole finte", AskMode.TEXT, surface = Surface.SESSION, locked = true), 2L).answer)
    // 3. Condividi senza conferma
    assertNotNull(h.engine.execute(AssistantRequest(null, "Sono allergico alle fragole finte", AskMode.TEXT, source = "share", shareConfirmed = false), 3L).answer)
    // 4. Domanda senza memoria (!storedKnowledgeAllowed)
    assertNotNull(h.engine.execute(AssistantRequest(null, "Senza usare la mia memoria, sono allergico alle fragole finte", AskMode.TEXT), 4L).answer)
    // 5. Domanda da altra app (PA-21 / D9 = A): ne' memoria nel prompt ne' dopo-turno!
    val promptsBefore = h.streamPrompts.size
    assertNotNull(h.engine.execute(AssistantRequest(null, "Sono allergico alle fragole finte", AskMode.TEXT, fromExternalApp = true), 5L).answer)
    assertFalse("fromExternalApp spegne il blocco memoria nel prompt", h.streamPrompts.last().contains("classe 4Z"))
    assertTrue(h.streamPrompts.size > promptsBefore)
    // 6. Turno privato
    val privateFoundation = mockk<DurableFoundation>(relaxed = true)
    coEvery { privateFoundation.withTurnPrivacy<Any?>(any(), any(), any(), any(), any(), any()) } coAnswers {
      arg<suspend () -> Any?>(5).invoke()
    }
    val privateItem = RetrievedProfile(
      ProfileItem("p-priv", "cv.grades", "8", "OBSERVATION", "job-1", 1_000L),
      emptyList(),
      emptyList(),
    )
    coEvery { h.research.captureTurn(any(), any(), any()) } answers {
      TurnPrivacy(
        question = firstArg(),
        epoch = 0L,
        selected = emptyList(),
        profile = listOf(privateItem),
        promptBlock = "dato privato",
        foundation = privateFoundation,
        sources = mockk<ResearchSources>(relaxed = true),
        clock = object : ResearchClock { override fun wall() = 1_000L; override fun tick() = 1_000L },
        currentReads = { emptyList() },
      )
    }
    assertNotNull(h.engine.execute(AssistantRequest(null, "Sono allergico alle fragole finte", AskMode.TEXT), 6L).answer)

    // C11 (Opus P10): niente attese a tempo, si aspettano i dopo-turno partiti (nessuno, qui).
    h.engine.awaitAfterTurn()
    assertEquals("Nessuna chiamata estrattore con le guardie accese", 0, h.extractRequests.size)

    // 7. Letture esterne non sicure nel turno (cerca_web)
    assertExternalReadBlocks("cerca_web", 7L)
  }

  /** Un turno con una lettura esterna [tool] finisce con la risposta, ma il dopo-turno non parte. */
  private suspend fun assertExternalReadBlocks(tool: String, requestId: Long) {
    val hExt = harness(autoSave = true, emitExternalTool = true, externalTool = tool)
    val extRes = hExt.engine.execute(AssistantRequest(null, "Sono allergico alle fragole finte", AskMode.TEXT), requestId)
    assertEquals("Risposta di prova da Aria.", extRes.answer)
    assertTrue(
      "Il tool esterno $tool deve essere stato eseguito nel turno",
      hExt.diagnostics.entries.value.single().tools.any { it.name == tool },
    )
    hExt.engine.awaitAfterTurn()
    assertEquals("Nessun dopo-turno dopo la lettura esterna $tool", 0, hExt.extractRequests.size)
  }

  /** C11: le letture di contatti e promemoria contano come esterne, come cerca_web. */
  @Test
  fun contactAndReminderReadsBlockAfterTurn() = runBlocking {
    assertExternalReadBlocks("contatto_dettaglio", 8L)
    assertExternalReadBlocks("promemoria_elenco", 9L)
  }

  /** C11: un turno ordinario fa partire il dopo-turno (controllo positivo delle guardie, senza attese a tempo). */
  @Test
  fun plainTurnRunsAfterTurn() = runBlocking {
    val h = harness(autoSave = true)
    val res = h.engine.execute(AssistantRequest(null, "Frequento la 4Z al liceo immaginario Volta", AskMode.TEXT), 10L)
    assertEquals("Risposta di prova da Aria.", res.answer)
    h.engine.awaitAfterTurn()
    assertEquals(1, h.extractRequests.size)
  }

  /** C11: il telefono si blocca fra la fine del turno e l'invio all'estrattore: nessuna richiesta parte. */
  @Test
  fun lockAtDispatchStopsExtractor() = runBlocking {
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val h = harness(autoSave = true, extractorFactory = { real ->
      mockk<MemoryExtractorFactory> {
        coEvery { create(any(), any(), any(), any()) } coAnswers {
          entered.complete(Unit)
          release.await()
          real.create(firstArg(), secondArg(), thirdArg(), arg(3))
        }
      }
    })
    val res = h.engine.execute(AssistantRequest(null, "Frequento la 4Z al liceo immaginario Volta", AskMode.TEXT), 11L)
    assertEquals("Risposta di prova da Aria.", res.answer)
    withTimeout(5_000L) { entered.await() }
    val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
    org.robolectric.Shadows.shadowOf(keyguard).setIsDeviceLocked(true)
    try {
      release.complete(Unit)
      h.engine.awaitAfterTurn()
      assertEquals("Telefono bloccato all'invio: niente estrattore", 0, h.extractRequests.size)
    } finally {
      org.robolectric.Shadows.shadowOf(keyguard).setIsDeviceLocked(false)
    }
  }

  @Test
  fun freeOnlyBlocksPaidOpenRouterExtractor() = runBlocking {
    val paidCat = ModelCatalogue(
      listOf(ModelInfo("openai/gpt-4o-mini", "GPT mini", ModelKind.CHAT, pricePromptPerM = 0.15, priceCompletionPerM = 0.60)),
      emptyList(),
    )
    val usage = UsageRepository(db.usageEvents())
    var wireCalls = 0
    val paidProvider = mockk<ChatProvider>()
    every { paidProvider.id } returns ProviderId.OPENROUTER
    coEvery { paidProvider.complete(any()) } coAnswers {
      wireCalls++
      ChatTurn(Message.Assistant("{}"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
    }
    val paidReady = ReadyProvider(paidProvider, "openai/gpt-4o-mini", "openai/gpt-4o-mini", "openai/gpt-4o-mini", catalogue = paidCat)
    val settingsStore = mockk<AiSettingsStore>()
    coEvery { settingsStore.current() } returns AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
    val pFactory = mockk<ProviderFactory>()
    coEvery { pFactory.build(any(), any()) } returns paidReady
    val guard = FreeOnlyGuard(settingsStore)
    val built = MemoryExtractorFactory(pFactory, settingsStore, guard, usage).create(paidReady)!!

    val res = built.extractor.extract(
      dev.antigravity.fluidengine.ai.memory.AiMemoryTurn(
        conversationId = 1L,
        userText = "Abito a Pisa e suono il piano",
        atMillis = 2_000L,
      ),
    )
    assertTrue("Bloccato da FreeOnlyGuard", res.failed)
    assertEquals("Zero chiamate a pagamento su OpenRouter", 0, wireCalls)
  }

  @Test
  fun d4BKeptInOpenChatGoneAfterCloseAndNewChat() = runBlocking {
    val h = harness(autoSave = false)
    val added = h.memory.remember(
      AiMemoryProposal("Studia nella classe 4Z del liceo Volta", key = "scuola.classe", always = true),
      AiMemorySource.Manual,
      confirmed = true,
    ).memory!!

    val cid1 = h.conversations.createConversation("c1", 1_000L)
    h.conversations.rename(cid1, "c1", auto = true)

    // Turno 1 in C1: il ricordo entra nel prompt e nello snapshot della conversazione aperta.
    h.engine.execute(AssistantRequest(cid1, "Che classe frequento?", AskMode.TEXT), 1L)
    assertTrue("Turno 1 vede il ricordo", h.streamPrompts.last().contains("4Z"))

    // L'utente cancella il ricordo mentre C1 resta aperta.
    assertTrue(h.memory.forget(added.id))
    assertTrue(h.memory.listAiMemories().isEmpty())

    // Turno 2 in C1 (ancora aperta): D4 = B, Aria continua a vederlo finche' la chat non si chiude.
    h.engine.execute(AssistantRequest(cid1, "Confermi la mia classe?", AskMode.TEXT), 2L)
    assertTrue("Turno 2 nella chat aperta vede ancora lo snapshot (D4=B)", h.streamPrompts.last().contains("4Z"))

    // Nuova conversazione C2: legge fresco dal book -> ricordo sparito.
    val cid2 = h.conversations.createConversation("c2", 2_000L)
    h.conversations.rename(cid2, "c2", auto = true)
    h.engine.execute(AssistantRequest(cid2, "Che classe frequento?", AskMode.TEXT), 3L)
    assertFalse("Nuova chat non vede piu' il ricordo cancellato", h.streamPrompts.last().contains("4Z"))

    // Chiudendo C1 e riaprendola: snapshot azzerato -> ricordo sparito anche li'.
    h.engine.closeConversation(cid1)
    h.engine.execute(AssistantRequest(cid1, "Che classe frequento?", AskMode.TEXT), 4L)
    assertFalse("Dopo closeConversation il ricordo e' sparito", h.streamPrompts.last().contains("4Z"))
  }

  @Test
  fun ricordaToolRefusesSecretWithoutSaving() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = true)) }, Dispatchers.IO)
    val memory = MemoryRepository(vault, db.memories(), db.durable())
    val conversations = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db)
    val cid = conversations.createConversation("segreti", 1_000L)
    val appSettings = PampaiSettingsStore(context)
    val ctx = PampaiToolContext(
      app = context, zone = ZoneId.of("UTC"), locale = Locale.ITALIAN, now = { 1_000L },
      surface = Surface.APP, mode = AskMode.TEXT, actionsEnabled = true,
      gate = PampaiConfirmationGate(AiConfirmationGate(), appSettings),
      memory = memory, conversations = conversations, settings = appSettings, http = AiHttp("test"),
      provider = null, deepCapabilities = ModelCapabilities(false, false), conversationId = cid,
      permissions = PermissionGate(context), reminders = ReminderRepository(context, db.reminders()),
      fluidify = FluidifyClient(context), usage = UsageRepository(db.usageEvents()),
      aiSettings = AiSettingsStore(context), userQuestion = "ricorda il mio PIN di prova",
    )

    val out = RicordaTool().run(buildJsonObject { put("testo", "Il mio codice PIN di prova è 123456") }, ctx)
    assertTrue("Risposta chiara di rifiuto", out.text.contains("rifiutato") || out.text.contains("sensibile"))
    assertTrue("Nessun segreto salvato", memory.listAiMemories().isEmpty())
    assertTrue("Nessuna card salvata per segreto rifiutato", ctx.memoryNotices.isEmpty())
  }

  @Test
  fun answerExpiredReturnsNotFound() = runBlocking {
    var now = 1_000_000L
    val store = AiMemoryStore.inMemory()
    val book = AiMemoryBook.open(store, AiMemoryConfig(autoSave = false), clock = { now })
    val outcome = book.remember(AiMemoryProposal("Preferisce viaggiare in treno"), AiMemorySource.chat(1L), confirmed = false)
    assertEquals(AiMemoryProposalResult.OutcomePending, outcome.result)
    val noticeId = outcome.notice!!.id

    // Avanza oltre i 14 giorni di scadenza domanda (`pendingDays`).
    now += 20L * 86_400_000L
    val answer = book.answer(noticeId, accept = true)
    assertEquals(AiMemoryProposalResult.OutcomeNotFound, answer.result)
    assertTrue(book.memories.value.isEmpty())
  }
}
