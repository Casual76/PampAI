package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.tools.summaryOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PA-03 · La validazione stretta, sul motore vero di PampAI (Room, orchestratore dell'engine, comandi rapidi): un argomento
 * che lo schema dello strumento non ammette **non fa partire lo strumento**, in ogni percorso. Il modello lo riceve come
 * errore e risponde; il comando rapido lascia la domanda al modello.
 *
 * Rosse sul codice di prima: l'orchestratore senza `strictToolExecution` passava gli argomenti cosi' com'erano, e il
 * comando rapido chiamava lo strumento senza guardare lo schema.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StrictToolExecutionTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Uno strumento di prova che vuole un voto intero fra 1 e 10, e conta le volte che parte. */
  private class Recorder(override val name: String, required: String, type: String) : AiTool<PampaiToolContext> {
    val runs = Collections.synchronizedList(mutableListOf<JsonObject>())
    override val group = PampaiGroup.ARIA
    override val description = "strumento di prova"
    override val parameters: JsonObject = buildJsonObject {
      put("type", "object")
      put("properties", buildJsonObject { put(required, buildJsonObject { put("type", type); put("minimum", 1); put("maximum", 10) }) })
      put("required", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive(required))))
    }
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      runs += args
      return ToolOutput("fatto")
    }
  }

  private inner class Fixture(quickCommands: Boolean, private val badArgs: JsonObject?, private val badRounds: Set<Int> = setOf(1)) : AutoCloseable {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val voto = Recorder("segna_voto", "voto", "integer")
    /** Lo stesso nome dello strumento del timer: lo schema di prova vuole `secondi`, che il comando rapido non da'. */
    val timer = Recorder("timer_crea", "secondi", "integer")
    val toolResults = Collections.synchronizedList(mutableListOf<String>())
    /** I risultati degli strumenti nell'ultima richiesta al modello. */
    @Volatile var lastToolResults: List<String> = emptyList()
    var round = 0
      private set
    val provider: ChatProvider = mockk<ChatProvider>().also { p ->
      every { p.id } returns ProviderId.GROQ
      coEvery { p.complete(any()) } returns ChatTurn(Message.Assistant("{}"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      every { p.stream(any()) } answers {
        val request = firstArg<ChatRequest>()
        request.messages.filterIsInstance<Message.ToolResult>().forEach { toolResults += it.content }
        lastToolResults = request.messages.filterIsInstance<Message.ToolResult>().map { it.content }
        flow {
          if (badArgs != null && ++round in badRounds) {
            emit(ChatDelta.ToolCallPart(0, "call-1", "segna_voto", badArgs.toString()))
            emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
          } else {
            emit(ChatDelta.Text("Risposta di prova."))
            emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
          }
        }
      }
    }
    val engine: AssistantEngine

    init {
      val registry = ToolRegistry<PampaiToolContext>(listOf(voto, timer), listOf(PampaiGroup.ARIA))
      val holder = mockk<RegistryHolder>()
      every { holder.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
      val settings = mockk<AiSettingsStore>()
      coEvery { settings.current() } returns AiSettings(enabled = true, actionsEnabled = true)
      val appSettings = mockk<PampaiSettingsStore>()
      coEvery { appSettings.current() } returns PampaiSettings(quickCommands = quickCommands)
      val remote = mockk<RemoteSwitches>(relaxed = true)
      coEvery { remote.stopMessage() } returns null
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      every { runtime.attach(any(), any()) } returns true
      // Il titolo della conversazione (lanciato a parte, dopo la risposta) non e' di queste prove: uno scope gia' chiuso.
      every { runtime.scope } returns CoroutineScope(Job().apply { cancel() })
      coEvery { runtime.preflight(any()) } returns Unit
      val factory = mockk<ProviderFactory>()
      val ready = ReadyProvider(provider, "modello-di-prova", "modello-di-prova", null)
      coEvery { factory.ordered(any()) } returns listOf(ready)
      coEvery { factory.build(any(), any()) } returns ready
      val quiet = QuietResearch(context, db)
      engine = AssistantEngine(context, runtime, holder, factory, settings, appSettings, repo, MemoryRepository(db.memories()),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        ScreenContextStore(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        remote, mockk(relaxed = true), OperationLedger(db), mockk(relaxed = true), quiet.budgets, quiet.foreground)
    }

    suspend fun ask(question: String, surface: Surface) =
      engine.execute(AssistantRequest(repo.createConversation("prova stretta", 1), question, AskMode.TEXT, surface = surface), 1)
    override fun close() { db.close() }
  }

  private fun wrongVote() = buildJsonObject { put("voto", "dieci") }

  @Test fun `chat - un argomento sbagliato non fa partire lo strumento`() = runBlocking {
    Fixture(quickCommands = false, badArgs = wrongVote()).use { f ->
      val result = f.ask("segna il voto di matematica", Surface.APP)
      assertNotNull("la domanda finisce con una risposta del modello: ${result.failure}", result.answer)
      assertEquals("lo strumento non deve partire con un voto che non e' un numero", emptyList<JsonObject>(), f.voto.runs.toList())
      assertTrue("il modello riceve l'errore dello schema: ${f.toolResults}", f.toolResults.any { it.contains("errore") && it.contains("voto") })
    }
  }

  /**
   * F12.pampai.6b1 (giro 1, Opus 9) · «Rigenera» (la strada di «Riprova» e del riprovo da solo) passa dallo stesso `AskInput`
   * con la validazione stretta: un argomento sbagliato nella risposta rigenerata non fa partire lo strumento.
   */
  @Test fun `rigenera - un argomento sbagliato non parte`() = runBlocking {
    Fixture(quickCommands = false, badArgs = wrongVote(), badRounds = setOf(1, 3)).use { f ->
      val conversation = f.repo.createConversation("prova stretta", 1)
      f.engine.execute(AssistantRequest(conversation, "segna il voto di matematica", AskMode.TEXT), 1)
      val answer = f.repo.observeMessages(conversation).first().last { it.role == dev.pampa.pampai.core.assistant.db.MessageRole.ASSISTANT }
      val again = f.engine.execute(
        AssistantRequest(conversation, "segna il voto di matematica", AskMode.TEXT, anchor = dev.pampa.pampai.core.assistant.db.Anchor.Regenerate(answer.id)),
        2,
      )
      assertNotNull("la risposta rigenerata arriva: ${again.failure}", again.answer)
      assertEquals("il giro rigenerato ha chiesto lo strumento", 4, f.round)
      assertEquals("lo strumento non parte mai", emptyList<JsonObject>(), f.voto.runs.toList())
      assertTrue("il modello riceve l'errore dello schema: ${f.lastToolResults}", f.lastToolResults.any { it.contains("errore") && it.contains("voto") })
    }
  }

  @Test fun `overlay - un argomento sbagliato non fa partire lo strumento`() = runBlocking {
    Fixture(quickCommands = false, badArgs = buildJsonObject { put("voto", 42) }).use { f ->
      val result = f.ask("segna il voto di matematica", Surface.SESSION)
      assertNotNull("la domanda finisce con una risposta del modello: ${result.failure}", result.answer)
      assertEquals("lo strumento non deve partire con un voto fuori dall'intervallo", emptyList<JsonObject>(), f.voto.runs.toList())
      assertTrue("il modello riceve l'errore dello schema: ${f.toolResults}", f.toolResults.any { it.contains("errore") && it.contains("voto") })
    }
  }

  @Test fun `comando rapido - argomenti che lo schema non ammette non fanno partire lo strumento`() = runBlocking {
    Fixture(quickCommands = true, badArgs = null).use { f ->
      val result = f.ask("timer 5 minuti", Surface.APP)
      assertEquals("il comando rapido non deve chiamare lo strumento senza l'argomento richiesto", emptyList<JsonObject>(), f.timer.runs.toList())
      // La domanda passa al modello, come per ogni comando rapido non riuscito in modo pulito.
      assertEquals("Risposta di prova.", result.answer)
    }
  }

  /**
   * L'altra faccia: i comandi rapidi veri restano rapidi. Ogni frase che oggi fa partire uno strumento senza modello da'
   * argomenti che lo schema vero di quello strumento (il registry di PampAI) ammette, cosi' il controllo nuovo non li manda
   * tutti al modello.
   */
  @Test fun `i comandi rapidi veri passano lo schema dei loro strumenti`() {
    val registry = RegistryHolder().catalog.value.registry
    val phrases = listOf(
      "imposta un timer di 10 minuti", "timer 5 minuti", "timer di un'ora e mezza", "metti un timer di 45 secondi",
      "fai partire un timer di 12 minuti per la pasta", "10 minuti di timer", "conto alla rovescia di 2 minuti",
      "svegliami alle 7 di mattina", "metti una sveglia alle 06:45", "sveglia alle 15",
      "accendi la torcia", "spegni la torcia",
      "alza il volume", "abbassa un po' il volume", "volume al 40%",
      "attiva non disturbare", "disattiva il non disturbare",
      "metti il telefono in silenzioso", "metti il telefono in vibrazione", "togli il silenzioso",
      "metti in pausa la musica", "riprendi la musica", "canzone precedente", "prossima canzone",
      "apri WhatsApp", "apri la calcolatrice",
      "a che ora suona la sveglia?", "quanta batteria ho?", "quanto fa 12*7?", "2 + 2",
    )
    val checked = phrases.mapNotNull { phrase ->
      val match = dev.pampa.pampai.core.assistant.prompt.QuickCommands.match(phrase, java.time.LocalTime.of(22, 0)) ?: error("non e' piu' un comando rapido: $phrase")
      val name = match.tool ?: return@mapNotNull null
      val tool = registry.find(name) ?: error("lo strumento $name del comando rapido non c'e' nel registry")
      val args = buildJsonObject { match.args.forEach { (key, value) -> put(key, value) } }
      assertEquals("«$phrase» -> $name $args", null, dev.antigravity.fluidengine.ai.tools.ToolArgumentValidator.error(args, tool.parameters))
      name
    }
    assertTrue("le frasi coprono gli strumenti dei comandi rapidi: $checked", checked.toSet().size >= 10)
  }
}
