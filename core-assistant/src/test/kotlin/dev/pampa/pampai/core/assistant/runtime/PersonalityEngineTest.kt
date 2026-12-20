package dev.pampa.pampai.core.assistant.runtime

import dev.pampa.pampai.core.assistant.wireText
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
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.memory.MemoryNoticeCodec
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalitySection
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.personality.PersonalityText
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
import dev.pampa.pampai.core.assistant.tools.aria.AggiornaPersonalitaTool
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.tools.summaryOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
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
 * F12.pampai.20a · La personalita' sul motore vero di PampAI: `soul.md` nel prompt di sistema della chat sotto la sua
 * intestazione, mai in una domanda arrivata da un'altra app (PA-21); `aggiorna_personalita` con la validazione stretta
 * (PA-03: argomenti fuori schema → lo strumento non parte) e la card persistita sul messaggio (Room v15).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PersonalityEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private inner class Fixture(private val toolArgs: JsonObject?) : AutoCloseable {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val store = PersonalityStore(InMemoryPersonalityFiles())
    val requests = Collections.synchronizedList(mutableListOf<ChatRequest>())
    val toolResults = Collections.synchronizedList(mutableListOf<String>())
    private var round = 0
    val provider: ChatProvider = mockk<ChatProvider>().also { p ->
      every { p.id } returns ProviderId.GROQ
      coEvery { p.complete(any()) } returns ChatTurn(Message.Assistant("{}"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      every { p.stream(any()) } answers {
        val request = firstArg<ChatRequest>()
        requests += request
        request.messages.filterIsInstance<Message.ToolResult>().forEach { toolResults += it.content }
        flow {
          if (toolArgs != null && ++round == 1) {
            emit(ChatDelta.ToolCallPart(0, "call-1", AggiornaPersonalitaTool.NAME, toolArgs.toString()))
            emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
          } else {
            emit(ChatDelta.Text("Fatto."))
            emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
          }
        }
      }
    }
    val engine: AssistantEngine

    init {
      val registry = ToolRegistry<PampaiToolContext>(listOf(AggiornaPersonalitaTool()), listOf(PampaiGroup.ARIA))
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
        remote, mockk(relaxed = true), OperationLedger(db), mockk(relaxed = true), quiet.budgets, quiet.foreground,
        personality = store)
    }

    suspend fun ask(question: String, configure: (AssistantRequest) -> AssistantRequest = { it }): ExecutionResult {
      val id = repo.createConversation("prova personalita", 1)
      return engine.execute(configure(AssistantRequest(id, question, AskMode.TEXT)), 1)
    }

    fun system(index: Int = 0): String = requests[index].messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }

    suspend fun notices(conversationId: Long): List<PersistedMemoryNotice> =
      db.messages().listByConversation(conversationId).flatMap { MemoryNoticeCodec.decode(raw = it.memoryNoticesJson) }

    override fun close() { db.close() }
  }

  private fun args(parte: String = "imparato", dopo: String = "Ti piacciono gli esempi di cucina.", perche: String? = "l'hai detto tu") =
    buildJsonObject {
      put("parte", parte)
      put("prima", "")
      put("dopo", dopo)
      if (perche != null) put("perche", perche)
    }

  private suspend fun Fixture.withSentinel(): String {
    val soul = PersonalityText.render(
      mapOf(
        PersonalitySection.CARATTERE to "Sono curiosa. Carattere-sentinella-5521.",
        PersonalitySection.CON_TE to "Con-te-sentinella-8810.",
        PersonalitySection.IMPARATO to "",
      ),
    )
    store.applyUserEdit(soul, 1L)
    return soul
  }

  @Test fun soulEntersTheChatSystemPrompt() = runBlocking {
    Fixture(null).use { f ->
      f.withSentinel()
      assertNotNull(f.ask("Ciao, come stai?").answer)
      val system = f.system()
      assertTrue(system.contains(PromptBuilder.SOUL_HEADER + "\n## Il mio carattere\nSono curiosa. Carattere-sentinella-5521."))
      assertTrue(system.contains("Con-te-sentinella-8810."))
      assertTrue(system.contains(PromptBuilder.PERSONALITY_TOOL_LINE))
      assertEquals(PromptBuilder.PROMPT_VERSION + "·" + PromptBuilder.promptFingerprint(f.store.currentSoulForPrompt()), f.engine.promptStamp)
    }
  }

  @Test fun externalAppQuestionHasNoSoul() = runBlocking {
    Fixture(null).use { f ->
      f.withSentinel()
      f.ask("Che tempo fa?") { it.copy(fromExternalApp = true) }
      val sent = f.requests.joinToString("\n") { r -> r.messages.wireText() }
      assertFalse(sent.contains("sentinella"))
      assertFalse(sent.contains(PromptBuilder.SOUL_HEADER))
      assertFalse(sent.contains(PromptBuilder.PERSONALITY_TOOL_LINE))
    }
  }

  @Test fun temporaryChatHasNoPersonalityLine() = runBlocking {
    Fixture(null).use { f ->
      f.ask("Ciao") { it.copy(temporary = true) }
      assertFalse(f.system().contains(PromptBuilder.PERSONALITY_TOOL_LINE))
      assertTrue("la personalita' parla lo stesso", f.system().contains(PromptBuilder.SOUL_HEADER))
    }
  }

  @Test fun strictRejectsBadPartArgument() = runBlocking {
    Fixture(args(parte = "tutto")).use { f ->
      val result = f.ask("Cambia il tuo carattere: più ironica")
      assertNotNull(result.answer)
      assertEquals(f.store.defaultSoul, f.store.currentSoulForPrompt())
      assertTrue("l'errore dello schema torna al modello: ${f.toolResults}", f.toolResults.any { it.contains("errore") })
      assertTrue(f.notices(result.conversationId).isEmpty())
    }
  }

  @Test fun strictRejectsMissingReason() = runBlocking {
    Fixture(args(perche = null)).use { f ->
      val result = f.ask("Cambia il tuo carattere: più ironica")
      assertNotNull(result.answer)
      assertEquals(f.store.defaultSoul, f.store.currentSoulForPrompt())
      assertTrue("l'errore dello schema torna al modello: ${f.toolResults}", f.toolResults.any { it.contains("errore") })
      assertTrue(f.notices(result.conversationId).isEmpty())
    }
  }

  @Test fun validCallAddsCardToTheAnswer() = runBlocking {
    Fixture(args()).use { f ->
      val result = f.ask("Ricordati nella tua personalità che amo cucinare")
      assertNotNull(result.answer)
      assertTrue(f.store.currentSoulForPrompt().contains("Ti piacciono gli esempi di cucina."))
      val card = f.notices(result.conversationId).single()
      assertTrue(card.isPersonality)
      assertEquals("Ti piacciono gli esempi di cucina.", card.text)
      assertEquals("imparato", card.personalitySection)
      // La conversazione non e' «solo comandi rapidi»: la card la tiene in cronologia.
      assertFalse(f.repo.isUtilityOnly(result.conversationId))
    }
  }

  @Test fun lockedSessionGetsOnlyCharacterNoTool() = runBlocking {
    Fixture(null).use { f ->
      f.withSentinel()
      val result = f.ask("Ciao") { it.copy(surface = Surface.SESSION, locked = true) }
      assertNotNull(result.answer)
      val system = f.system()
      assertTrue(system.contains("Carattere-sentinella-5521."))
      assertFalse("niente «Con te» da bloccato", system.contains("Con-te-sentinella-8810."))
      assertFalse(system.contains("## Con te"))
      assertFalse(system.contains(PromptBuilder.PERSONALITY_TOOL_LINE))
      assertTrue(f.requests.all { req -> req.tools.none { it.name == AggiornaPersonalitaTool.NAME } })
    }
  }

  @Test fun dropSiblingsAndDiscardKeepCard() = runBlocking {
    Fixture(null).use { f ->
      val cid = f.repo.createConversation("prova b2", 1L)
      val notice = PersistedMemoryNotice(
        id = "personality-v1",
        kind = PersistedMemoryNotice.KIND_PERSONALITY_UPDATED,
        text = "Ti piacciono gli esempi di cucina.",
        atMillis = 2L,
        personalityVersionId = "v1",
        personalitySection = "imparato",
        personalityReason = "l'hai detto tu",
      )
      // 1) Fallimento senza testo dopo aver scritto la card + riprova riuscita: `dropEmptyFailedSiblings` tiene la card.
      val first = f.repo.startTurn(cid, Anchor.Continue, "Cambia personalità", AskMode.TEXT, emptyList(), 2L)
      f.repo.appendMemoryNotices(first.assistantId, listOf(notice))
      f.repo.fail(first.assistantId, dev.antigravity.fluidengine.ai.orchestrator.FailureKind.NETWORK, null)
      val retry = f.repo.startTurn(cid, Anchor.Regenerate(first.assistantId), "Cambia personalità", AskMode.TEXT, emptyList(), 3L)
      f.repo.complete(retry.assistantId, "Fatto.", emptyList())
      val dropped = f.repo.dropEmptyFailedSiblings(cid, retry.assistantId)
      assertFalse("il fratello con la card resta: $dropped", first.assistantId in dropped)
      assertEquals(listOf(notice), f.repo.message(first.assistantId)!!.memoryNotices)

      // 2) «Modifica e rinvia» annullato prima del testo dopo aver scritto la card: `discardVersion` conserva la riga.
      val edited = f.repo.startTurn(cid, Anchor.Edit(first.questionId), "Cambia ancora", AskMode.TEXT, emptyList(), 4L)
      val notice2 = notice.copy(id = "personality-v2", personalityVersionId = "v2")
      f.repo.appendMemoryNotices(edited.assistantId, listOf(notice2))
      val discarded = f.repo.discardVersion(edited)
      assertFalse("discardVersion non deve cancellare la card", discarded)
      assertEquals(listOf(notice2), f.repo.message(edited.assistantId)!!.memoryNotices)
    }
  }
}
