package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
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
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2 (§ 5.2–5.5, § 9.4.2, § 9.4.4, § 9.4.7) · Le varianti di «Rigenera ▾» sul motore vero (Room in memoria, un
 * servizio finto): la domanda parte con la validazione stretta, porta la riga della variante e la risposta di prima riletta
 * da Room; la risposta di prima **non** resta nella storia (`exchange_records`) ne' nella domanda dopo; e una variante di una
 * risposta che ha fatto un'azione non la rifa' (la barriera e' il registro, `priorWrite`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RewriteEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Uno strumento di prova che conta le volte che parte; [action] lo fa passare dal registro come una scrittura. */
  private class Recorder(override val name: String, private val action: Boolean) : AiTool<PampaiToolContext> {
    val runs = Collections.synchronizedList(mutableListOf<JsonObject>())
    override val group = PampaiGroup.ARIA
    override val description = "strumento di prova"
    override val isAction: Boolean get() = action
    override val parameters: JsonObject = buildJsonObject {
      put("type", "object")
      put("properties", buildJsonObject { put("voto", buildJsonObject { put("type", "integer"); put("minimum", 1); put("maximum", 10) }) })
      put("required", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("voto"))))
    }
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      runs += args
      return ToolOutput("fatto")
    }
  }

  /**
   * Il servizio finto: ai giri in [toolRounds] chiede lo strumento [tool] con [toolArgs], agli altri risponde [answer]. Ogni
   * richiesta lascia in [requests] il testo di tutti i messaggi dell'utente che ha mandato.
   */
  private inner class Fixture(
    private val tool: String,
    private val toolArgs: JsonObject,
    private val toolRounds: Set<Int>,
    action: Boolean,
    private val answer: String = "Per quattro persone ti servono 400 g di spaghetti e 6 uova.",
  ) : AutoCloseable {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val recorder = Recorder(tool, action)
    val requests = Collections.synchronizedList(mutableListOf<String>())
    @Volatile var lastToolResults: List<String> = emptyList()
    var round = 0
      private set
    private val provider: ChatProvider = mockk<ChatProvider>().also { p ->
      every { p.id } returns ProviderId.GROQ
      coEvery { p.complete(any()) } returns ChatTurn(Message.Assistant("{}"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      every { p.stream(any()) } answers {
        val request = firstArg<ChatRequest>()
        requests += request.messages.filterIsInstance<Message.User>().joinToString("\n") { it.text }
        lastToolResults = request.messages.filterIsInstance<Message.ToolResult>().map { it.content }
        flow {
          if (++round in toolRounds) {
            emit(ChatDelta.ToolCallPart(0, "call-$round", tool, toolArgs.toString()))
            emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
          } else {
            emit(ChatDelta.Text(answer))
            emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
          }
        }
      }
    }
    val engine: AssistantEngine

    init {
      val registry = ToolRegistry<PampaiToolContext>(listOf(recorder), listOf(PampaiGroup.ARIA))
      val holder = mockk<RegistryHolder>()
      every { holder.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
      val settings = mockk<AiSettingsStore>()
      coEvery { settings.current() } returns AiSettings(enabled = true, actionsEnabled = true)
      val appSettings = mockk<PampaiSettingsStore>()
      coEvery { appSettings.current() } returns PampaiSettings(quickCommands = false)
      val remote = mockk<RemoteSwitches>(relaxed = true)
      coEvery { remote.stopMessage() } returns null
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      every { runtime.attach(any(), any()) } returns true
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

    suspend fun lastAnswer(conversation: Long) = repo.observeMessages(conversation).first().last { it.role == MessageRole.ASSISTANT }

    override fun close() { db.close() }
  }

  /**
   * § 9.4.2 · Una variante passa dalla stessa strada di «Rigenera»: con la validazione stretta un argomento sbagliato non fa
   * partire lo strumento; la richiesta porta la riga della variante e la risposta di prima.
   */
  @Test
  fun variantIsStrictAndCarriesItsLine() = runBlocking {
    // Il giro 1 e' la prima risposta; il giro 2 e' il primo della variante: chiede lo strumento con un voto che non e' un numero.
    Fixture("segna_voto", buildJsonObject { put("voto", "dieci") }, toolRounds = setOf(2), action = false).use { f ->
      val conversation = f.repo.createConversation("varianti", 1)
      f.engine.execute(AssistantRequest(conversation, "Come si fa la carbonara per quattro?", AskMode.TEXT), 1)
      val first = f.lastAnswer(conversation)
      val again = f.engine.execute(AssistantRequest(conversation, "Come si fa la carbonara per quattro?", AskMode.TEXT,
        anchor = Anchor.Regenerate(first.id), rewrite = AnswerRewrite.SHORTER), 2)
      assertNotNull("la variante arriva: ${again.failure}", again.answer)
      assertEquals("lo strumento non parte con un argomento sbagliato", emptyList<JsonObject>(), f.recorder.runs.toList())
      assertTrue("il modello riceve l'errore dello schema: ${f.lastToolResults}", f.lastToolResults.any { it.contains("errore") })
      val sent = f.requests[1]
      assertTrue(sent, AnswerRewrite.SHORTER.line in sent)
      assertTrue("la risposta di prima, dal testo salvato", PromptBuilder.REWRITE_SOURCE_HEADER in sent && "400 g di spaghetti" in sent)
      val versions = f.repo.observeMessages(conversation).first().last().version
      assertEquals("una versione nuova", 2, versions?.count)
    }
  }

  /** § 9.4.4 · La risposta di prima non resta in `exchange_records` ne' nella domanda dopo; la riga della variante si'. */
  @Test
  fun sourceDoesNotStayInHistory() = runBlocking {
    Fixture("segna_voto", buildJsonObject { put("voto", 7) }, toolRounds = emptySet(), action = false).use { f ->
      val conversation = f.repo.createConversation("varianti", 1)
      f.engine.execute(AssistantRequest(conversation, "Come si fa la carbonara per quattro?", AskMode.TEXT), 1)
      val first = f.lastAnswer(conversation)
      f.engine.execute(AssistantRequest(conversation, "Come si fa la carbonara per quattro?", AskMode.TEXT,
        anchor = Anchor.Regenerate(first.id), rewrite = AnswerRewrite.FORMAL), 2)
      val variant = f.lastAnswer(conversation)
      val stored = f.db.exchangeRecords().listByMessages(listOf(variant.id)).joinToString { it.messagesJson.orEmpty() }
      assertTrue("lo scambio e' salvato", stored.isNotEmpty())
      assertFalse("niente risposta di prima nella storia salvata", PromptBuilder.REWRITE_SOURCE_HEADER in stored)
      assertTrue("la riga della variante resta", AnswerRewrite.FORMAL.line in stored)
      f.engine.execute(AssistantRequest(conversation, "E per sei persone?", AskMode.TEXT), 3)
      val next = f.requests.last()
      assertFalse("la domanda dopo non ripete la risposta di prima", PromptBuilder.REWRITE_SOURCE_HEADER in next)
      assertTrue("la domanda dopo sa perche' la risposta e' diversa", AnswerRewrite.FORMAL.line in next)
    }
  }

  /**
   * § 9.4.7 (§ 5.5) · La risposta ha fatto un'azione: nel registro c'e' la sua scrittura (la riga `DISPATCHED` che il
   * registro scrive prima di eseguire, legata alla domanda). «Più breve» su di lei: il modello richiede lo strumento che
   * scrive, ma il registro lo ferma (`priorWrite`, «serve un nuovo comando esplicito»). Nessuna chiamata allo strumento,
   * nessuna seconda scrittura.
   */
  @Test
  fun variantDoesNotRedoTheAction() = runBlocking {
    // Uno strumento che il registro tratta come una scrittura (`SourceBridgePolicy.actionFor`); il giro 2 e' il primo della
    // variante, e lo chiede.
    Fixture("fluidify_playlist_create", buildJsonObject { put("voto", 7) }, toolRounds = setOf(2), action = false).use { f ->
      val conversation = f.repo.createConversation("varianti", 1)
      f.engine.execute(AssistantRequest(conversation, "Fammi una playlist per correre", AskMode.TEXT), 1)
      val first = f.lastAnswer(conversation)
      val call = dev.antigravity.fluidengine.ai.provider.ToolCall("prima", "fluidify_playlist_create", buildJsonObject { put("voto", 7) })
      OperationLedger(f.db).attempt(conversation, first.parentId!!.toString(), first.id, { true }).prepare(call)
      f.engine.execute(AssistantRequest(conversation, "Fammi una playlist per correre", AskMode.TEXT,
        anchor = Anchor.Regenerate(first.id), rewrite = AnswerRewrite.SHORTER), 2)
      assertEquals("lo strumento non parte", emptyList<JsonObject>(), f.recorder.runs.toList())
      assertTrue("l'ha fermato il registro: ${f.lastToolResults}", f.lastToolResults.any { "comando esplicito" in it })
      val writes = f.db.operations().observe(conversation).first().filter { it.isWrite }
      assertEquals("una sola scrittura nel registro: $writes", 1, writes.size)
    }
  }

  /** Una scrittura del registro fatta dalla risposta [answer] (la sua linea e' la domanda), chiusa con lo stato [state]. */
  private suspend fun write(f: Fixture, conversation: Long, answer: dev.pampa.pampai.core.assistant.db.Message, state: String) {
    val call = dev.antigravity.fluidengine.ai.provider.ToolCall("prima-${answer.id}", "fluidify_playlist_create", buildJsonObject { put("voto", 7) })
    val execution = OperationLedger(f.db).attempt(conversation, answer.parentId!!.toString(), answer.id, { true }).prepare(call)
    f.db.operations().finish(execution.operationId, state, "Playlist finta ($state)", "{\"outcome\":\"$state\"}", 2)
  }

  /**
   * `.6b2-bis` (§ 6.3b, § 9.5.6, B2) · «Nuova chat da qui» copia le scritture del registro per linea. Nella copia «Rigenera» e
   * «Più breve» sulle due risposte copiate (un'azione fatta, una con l'esito incerto) non chiamano lo strumento, non scrivono
   * righe nuove e finiscono col rifiuto del registro; le card delle ricevute stanno sotto le due risposte copiate.
   */
  @Test
  fun copyDoesNotRedoTheActions() = runBlocking {
    // Giri 1 e 2: le due risposte. Poi ogni rigenerazione chiede lo strumento (giri dispari) e risponde (giri pari).
    Fixture("fluidify_playlist_create", buildJsonObject { put("voto", 7) }, toolRounds = setOf(3, 5, 7, 9), action = false).use { f ->
      val conversation = f.repo.createConversation("azioni", 1)
      f.engine.execute(AssistantRequest(conversation, "Fammi una playlist per correre", AskMode.TEXT), 1)
      val first = f.lastAnswer(conversation)
      f.engine.execute(AssistantRequest(conversation, "E una per studiare", AskMode.TEXT), 2)
      val second = f.lastAnswer(conversation)
      write(f, conversation, first, "COMPLETED")
      write(f, conversation, second, "UNCERTAIN")
      val copy = (f.repo.copyBranch(conversation, second.id, 3) as dev.pampa.pampai.core.assistant.db.CopyResult.Copied).conversationId
      val copied = f.repo.observeMessages(copy).first().filter { it.role == MessageRole.ASSISTANT }
      assertEquals("le card sotto le due risposte copiate", listOf(1, 1), copied.map { it.receipts.size })
      val before = f.db.operations().observe(copy).first().map { it.operationId }.toSet()
      assertEquals(2, before.size)
      var token = 10L
      copied.zip(listOf("Fammi una playlist per correre", "E una per studiare")).forEach { (answer, question) ->
        listOf(null, AnswerRewrite.SHORTER).forEach { rewrite ->
          f.engine.execute(AssistantRequest(copy, question, AskMode.TEXT, anchor = Anchor.Regenerate(answer.id), rewrite = rewrite), ++token)
          assertTrue("l'ha fermato il registro ($rewrite): ${f.lastToolResults}", f.lastToolResults.any { "comando esplicito" in it })
        }
      }
      assertEquals("lo strumento non parte", emptyList<JsonObject>(), f.recorder.runs.toList())
      val after = f.db.operations().observe(copy).first()
      assertEquals("nessuna riga nuova nel registro della copia", before, after.map { it.operationId }.toSet())
      assertTrue("nessuna riga DISPATCHED: $after", after.none { it.state == "DISPATCHED" })
    }
  }

  /**
   * `.6b2-bis` (§ 6.3b, § 9.5.6) · La scrittura l'aveva fatta una versione sorella, non copiata: nella copia la rigenerazione
   * e' bloccata lo stesso, e nessuna card compare sotto la risposta copiata (non l'ha fatta lei).
   */
  @Test
  fun copiedSisterWriteStillBlocks() = runBlocking {
    Fixture("fluidify_playlist_create", buildJsonObject { put("voto", 7) }, toolRounds = setOf(2, 4), action = false).use { f ->
      val conversation = f.repo.createConversation("sorella", 1)
      f.engine.execute(AssistantRequest(conversation, "Fammi una playlist per correre", AskMode.TEXT), 1)
      val first = f.lastAnswer(conversation)
      write(f, conversation, first, "COMPLETED")
      f.engine.execute(AssistantRequest(conversation, "Fammi una playlist per correre", AskMode.TEXT, anchor = Anchor.Regenerate(first.id)), 2)
      val sister = f.lastAnswer(conversation)
      assertTrue("la versione mostrata e' l'altra", sister.id != first.id)
      val copy = (f.repo.copyBranch(conversation, sister.id, 3) as dev.pampa.pampai.core.assistant.db.CopyResult.Copied).conversationId
      val copied = f.lastAnswer(copy)
      assertTrue("nessuna card sotto una risposta che non l'ha fatta: ${copied.receipts}", copied.receipts.isEmpty())
      f.engine.execute(AssistantRequest(copy, "Fammi una playlist per correre", AskMode.TEXT, anchor = Anchor.Regenerate(copied.id)), 3)
      assertTrue("l'ha fermato il registro: ${f.lastToolResults}", f.lastToolResults.any { "comando esplicito" in it })
      assertEquals("lo strumento non parte", emptyList<JsonObject>(), f.recorder.runs.toList())
      assertEquals(1, f.db.operations().observe(copy).first().size)
    }
  }
}
