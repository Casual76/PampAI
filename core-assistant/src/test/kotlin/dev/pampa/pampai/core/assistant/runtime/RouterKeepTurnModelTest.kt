package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestrator
import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestratorConfig
import dev.antigravity.fluidengine.ai.orchestrator.AiRouter
import dev.antigravity.fluidengine.ai.orchestrator.AskInput
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.Conversation
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.db.DispatchAuditEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.2a · `keepTurnModel` con un router di OpenRouter scelto per la conversazione: al primo giro il servizio dice
 * quale modello ha usato (`servedModel`), dal secondo l'orchestratore chiede proprio quello. Il controllo del modello scelto
 * ([audited]), quello del bilancio ([RuntimeBudgetCoordinator]) e «Solo modelli gratuiti» ([FreeOnlyGuard]) lo lasciano
 * passare solo dietro un router, sullo stesso servizio, e solo se e' gratuito. Trasporto vero su un server locale finto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RouterKeepTurnModelTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private val catalogue = ModelCatalogue(listOf(
    ModelInfo("openrouter/free", "Free Models Router", ModelKind.CHAT, contextWindow = 200_000, free = true),
    ModelInfo("vendor/modello:free", "Gratuito", ModelKind.CHAT, contextWindow = 65_536, free = true),
    ModelInfo("vendor/concreto:free", "Concreto", ModelKind.CHAT, contextWindow = 32_768, free = true),
    ModelInfo("vendor/costoso", "A pagamento", ModelKind.CHAT, contextWindow = 32_768),
  ), emptyList())

  private object Reader : AiTool<Unit> {
    override val name = "lettura_finta"
    override val group = PampaiGroup.ARIA
    override val description = "una lettura finta"
    override val parameters = Schema.obj(emptyMap())
    override suspend fun run(args: JsonObject, ctx: Unit) = ToolOutput("letto: niente di vero")
  }

  private fun sse(model: String, toolCall: Boolean): String = if (toolCall) {
    "data: {\"model\":\"$model\",\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"lettura_finta\",\"arguments\":\"{}\"}}]},\"finish_reason\":null}]}\n\n" +
      "data: {\"model\":\"$model\",\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}],\"usage\":{\"prompt_tokens\":20,\"completion_tokens\":5,\"total_tokens\":25}}\n\n" +
      "data: [DONE]\n\n"
  } else {
    "data: {\"model\":\"$model\",\"choices\":[{\"delta\":{\"content\":\"Fatto, risposta finta.\"},\"finish_reason\":null}]}\n\n" +
      "data: {\"model\":\"$model\",\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":30,\"completion_tokens\":6,\"total_tokens\":36}}\n\n" +
      "data: [DONE]\n\n"
  }

  private class Outcome(val bodies: List<String>, val audits: List<DispatchAuditEntity>, val attempts: List<String>, val answer: String?, val failure: Throwable?)

  /** Una domanda in due giri (uno strumento, poi la risposta) con [chosen] scelto per la conversazione; il servizio dice [served]. */
  private fun turn(chosen: String, served: String): Outcome = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val server = TinyHttpServer()
    try {
      val bodies = CopyOnWriteArrayList<String>()
      server.handle("/chat/completions") { request, response ->
        val body = String(request.body)
        bodies += body
        response.begin(200, mapOf("Content-Type" to "text/event-stream"))
        // Il router sceglie [served] al primo giro; chi chiede un modello preciso riceve quello.
        val asked = Regex("\"model\":\"([^\"]+)\"").find(body)?.groupValues?.get(1).orEmpty()
        val answering = if (asked.startsWith("openrouter/")) served else asked
        response.write(sse(answering, toolCall = bodies.size == 1))
      }
      val provider = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova") {
        override val id = ProviderId.OPENROUTER
        override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
        override suspend fun listModels() = catalogue
        override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
      }
      val settings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
      val freeOnly = FreeOnlyGuard({ settings }, { catalogue }, System::currentTimeMillis)
      val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db, freeOnly)
      val identity = ExactModel(ProviderId.OPENROUTER, chosen)
      val policy = ModelPolicy(identity)
      val audits = CopyOnWriteArrayList<DispatchAuditEntity>()
      val ready = freeOnly.wrap(ReadyProvider(provider, chosen, null, chosen, chosen, catalogue).pinTo(identity))
        .audited("tentativo-1", 1L, 2L, policy) { audits += it }
      val registry = ToolRegistry(listOf<AiTool<Unit>>(Reader), listOf(PampaiGroup.ARIA))
      val router = AiRouter(groups = registry.groups, actionGroup = null, domainHint = "prova", defaultGroups = emptyList(), categories = registry.categories)
      val orchestrator = AiOrchestrator(registry, router, AiDiagnosticsLog(), config = AiOrchestratorConfig(maxRounds = 4))
      val input = AskInput(
        question = "leggi e rispondi", mode = AskMode.TEXT, language = "it", settings = settings, providers = listOf(ready),
        toolContext = Unit, systemPrompt = "Prompt finto.", conversation = Conversation(1L, 0L), actionsEnabled = true,
        preselectedGroups = setOf(PampaiGroup.ARIA), pinProvider = true, strictToolExecution = true,
      )
      val result = runCatching { budgets.foreground(policy) { orchestrator.ask(input, MutableStateFlow(AssistantState.Idle)) } }
      val attempts = db.durable().attempts(0, Long.MAX_VALUE).map { it.model }
      Outcome(bodies.toList(), audits.toList(), attempts, result.getOrNull()?.answer, result.exceptionOrNull())
    } finally {
      server.close()
      db.close()
    }
  }

  private fun modelOf(body: String) = Regex("\"model\":\"([^\"]+)\"").find(body)?.groupValues?.get(1)

  @Test fun routerKeepsServedModelOnSecondStep() {
    val outcome = turn(chosen = "openrouter/free", served = "vendor/modello:free")
    assertEquals(null, outcome.failure?.message)
    assertEquals("Fatto, risposta finta.", outcome.answer)
    // Primo giro al router, secondo giro al modello servito, sullo stesso servizio.
    assertEquals(listOf("openrouter/free", "vendor/modello:free"), outcome.bodies.map { modelOf(it) })
    assertEquals(listOf("openrouter/free", "vendor/modello:free"), outcome.audits.map { it.model })
    assertEquals(listOf("OPENROUTER", "OPENROUTER"), outcome.audits.map { it.provider })
    assertEquals(setOf("openrouter/free", "vendor/modello:free"), outcome.attempts.toSet())
  }

  @Test fun concreteModelNeverChangesInTurn() {
    val outcome = turn(chosen = "vendor/concreto:free", served = "vendor/altro:free")
    assertEquals("Fatto, risposta finta.", outcome.answer)
    assertTrue(outcome.bodies.isNotEmpty())
    assertTrue(outcome.bodies.all { modelOf(it) == "vendor/concreto:free" })
    assertTrue(outcome.audits.all { it.model == "vendor/concreto:free" })
  }

  @Test fun paidServedModelNeverLeavesTheDevice() {
    val outcome = turn(chosen = "openrouter/free", served = "vendor/costoso")
    // «Solo modelli gratuiti» resta acceso: il modello a pagamento servito dietro il router non parte mai.
    assertFalse(outcome.bodies.any { modelOf(it) == "vendor/costoso" })
    assertFalse(outcome.audits.any { it.model == "vendor/costoso" })
    assertFalse(outcome.attempts.contains("vendor/costoso"))
    assertTrue(outcome.bodies.isNotEmpty())
    assertEquals("openrouter/free", modelOf(outcome.bodies.first()))
  }

  @Test fun servedModelsAllowedOnlyBehindRouter() {
    val served = RouterServedModels()
    val router = ExactModel(ProviderId.OPENROUTER, "openrouter/free")
    val concrete = ExactModel(ProviderId.OPENROUTER, "vendor/concreto:free")
    assertFalse(served.allows(router, ProviderId.OPENROUTER, "vendor/modello:free"))
    served.note(ProviderId.OPENROUTER, "openrouter/free", "vendor/modello:free")
    assertTrue(served.allows(router, ProviderId.OPENROUTER, "vendor/modello:free"))
    assertTrue(served.allows(router, ProviderId.OPENROUTER, "openrouter/free"))
    // Mai un modello che il router non ha servito, mai un altro servizio, mai dietro un modello concreto.
    assertFalse(served.allows(router, ProviderId.OPENROUTER, "vendor/altro:free"))
    assertFalse(served.allows(router, ProviderId.GROQ, "vendor/modello:free"))
    assertFalse(served.allows(concrete, ProviderId.OPENROUTER, "vendor/modello:free"))
    // Un modello concreto che risponde con un altro nome non apre niente.
    served.note(ProviderId.OPENROUTER, "vendor/concreto:free", "vendor/intruso:free")
    assertFalse(served.allows(router, ProviderId.OPENROUTER, "vendor/intruso:free"))
  }

  @Test fun routerServedModelsBoundPerRouterAndHelper() = runBlocking {
    // B3: il modello servito dietro openrouter/auto non autorizza mai openrouter/free (e viceversa).
    val served = RouterServedModels()
    val freeRouter = ExactModel(ProviderId.OPENROUTER, "openrouter/free")
    val autoRouter = ExactModel(ProviderId.OPENROUTER, "openrouter/auto")
    served.note(ProviderId.OPENROUTER, "openrouter/auto", "vendor/modello-a-pagamento")
    assertTrue(served.allows(autoRouter, ProviderId.OPENROUTER, "vendor/modello-a-pagamento"))
    assertFalse(served.allows(freeRouter, ProviderId.OPENROUTER, "vendor/modello-a-pagamento"))
    // NB-08: dietro openrouter/free un modello a pagamento non viene nemmeno annotato (difesa in profondita').
    served.note(ProviderId.OPENROUTER, "openrouter/free", "vendor/costoso")
    assertFalse(served.allows(freeRouter, ProviderId.OPENROUTER, "vendor/costoso"))
    // B3: `budgets.helper(...)` gira con un `RouterServedModels` isolato dal `foreground` padre.
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    try {
      val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
      budgets.foreground(ModelPolicy(freeRouter)) {
        val parentServed = kotlin.coroutines.coroutineContext[RouterServedModels]!!
        parentServed.note(ProviderId.OPENROUTER, "openrouter/free", "vendor/padre:free")
        budgets.helper(autoRouter) {
          val helperServed = kotlin.coroutines.coroutineContext[RouterServedModels]!!
          assertFalse("helper non eredita il padre", helperServed.allows(freeRouter, ProviderId.OPENROUTER, "vendor/padre:free"))
          helperServed.note(ProviderId.OPENROUTER, "openrouter/auto", "vendor/helper-pagato")
        }
        assertFalse("padre non eredita l'helper", parentServed.allows(autoRouter, ProviderId.OPENROUTER, "vendor/helper-pagato"))
        assertFalse("freeRouter resta isolato", parentServed.allows(freeRouter, ProviderId.OPENROUTER, "vendor/helper-pagato"))
      }
    } finally {
      db.close()
    }
  }
}
