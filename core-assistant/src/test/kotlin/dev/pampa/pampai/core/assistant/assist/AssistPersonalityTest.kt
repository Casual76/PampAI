package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting
import dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.personality.AriaPersonalityResources
import dev.pampa.pampai.core.assistant.personality.PersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.tools.aria.AggiornaPersonalitaTool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.20a (PA-21, prove in stile .4a1) · Nelle risposte a «Chiedi ad Aria» delle altre app entra **solo** la base
 * corta (`base-app.md`, al piu' 80 gettoni), una volta, in testa alle regole; **mai** `soul.md` (ne' dipendenze da
 * [PersonalityStore] su [AssistExecutor] / [AssistToolContexts]), mai la base lunga, mai `aggiorna_personalita`. Negli
 * strumenti di scrittura (`rewrite`, ecc.) non entra neppure `base-app.md`. Copre anche i rami `OriginPampai` (protocolli 4 e 5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistPersonalityTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @After fun close() {
    scope.cancel()
    db.close()
  }

  @Test fun answerCarriesOnlyTheShortBase() = runBlocking {
    // Isolamento strutturale PA-21: ne' AssistExecutor ne' AssistToolContexts possono ricevere o leggere `soul.md`.
    val forbidden = setOf(PersonalityStore::class.java, PersonalityFiles::class.java)
    listOf(AssistExecutor::class.java, AssistToolContexts::class.java).forEach { clazz ->
      val ctorTypes = clazz.declaredConstructors.flatMap { it.parameterTypes.toList() }
      val fieldTypes = clazz.declaredFields.map { it.type }
      assertTrue("${clazz.simpleName} non deve dipendere dalla personalità", (ctorTypes + fieldTypes).none { it in forbidden })
    }
    val kit = ExecutorKit(context, db, scope)
    kit.executor.execute(assistCall(), RecordingSink())
    val request = kit.model.requests.first()
    val system = request.messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }
    val baseApp = AriaPersonalityResources.externalAppBasePrompt()
    assertTrue("la base corta in testa: $system", system.startsWith(baseApp + "\n\n"))
    assertEquals("«Sei Aria» una volta sola", 1, Regex("Sei Aria").findAll(system).count())
    assertTrue("le regole PA-21 restano", system.contains("Questa domanda arriva da un'altra app del telefono"))
    val sent = kit.model.sent(0)
    assertFalse(sent.contains(PromptBuilder.SOUL_HEADER))
    assertFalse(sent.contains("## Il mio carattere"))
    assertFalse("mai la base lunga", sent.contains(AriaPersonalityResources.basePrompt().lines().first()))
    assertTrue(request.tools.none { it.name == AggiornaPersonalitaTool.NAME })
    assertTrue(HistoryCompactor.estimateTokens(baseApp) <= 80)
  }

  @Test fun writingTaskHasNeitherBaseNorSoul() = runBlocking {
    val kit = ExecutorKit(context, db, scope)
    val task = AiAssistTask.rewrite("Testo da sistemare in breve.")
    val call = assistCall(
      text = "Testo da sistemare in breve.",
      tools = AiAssistRequest.ToolsNone,
      task = task,
      prompt = AiAssistWriting.promptV3(task, page = null, untrusted = false),
    )
    kit.executor.execute(call, RecordingSink())
    val sent = kit.model.sent(0)
    assertFalse("niente base corta negli strumenti di scrittura", sent.contains(AriaPersonalityResources.externalAppBasePrompt()))
    assertFalse("niente base lunga", sent.contains(AriaPersonalityResources.basePrompt().lines().first()))
    assertFalse("niente soul.md", sent.contains(PromptBuilder.SOUL_HEADER))
    assertTrue(kit.model.requests.first().tools.none { it.name == AggiornaPersonalitaTool.NAME })
  }

  @Test fun originPampaiChatsCarryOnlyShortBase() {
    val kit = ExecutorKit(context, db, scope)
    val baseApp = AriaPersonalityResources.externalAppBasePrompt()
    val turn = AiAssistWriting.promptV3(AiAssistTask.answer("Riassumi"), page = null, untrusted = false)
    val base = assistCall(text = "Riassumi", tools = AiAssistRequest.ToolsNone)

    // Protocollo 4 (chat dei file continuata in PampAI, OriginPampai) e Protocollo 5 (chat di testo continuata in PampAI).
    listOf(false to "file", true to "text").forEach { (isTextChat, kind) ->
      val chat = AiAssistChatTurn("chat-$kind", newChat = false, file = null, textChars = 40, intro = null, origin = AiAssistChatTurn.OriginPampai)
      val call = AiAssistCall(
        base.requestId, base.caller, base.task, base.page, base.tools, base.language, base.timeoutMillis,
        chat = chat, history = if (isTextChat) AiAssistRequest.HistoryFull else null, prompt = turn, untrusted = false,
      )
      val system = kit.executor.systemPrompt(call, turn, language = "it", isTextChat = isTextChat)
      assertTrue("$kind: base corta in testa", system.startsWith(baseApp + "\n\n"))
      assertEquals("$kind: «Sei Aria» una volta sola", 1, Regex("Sei Aria").findAll(system).count())
      assertFalse("$kind: mai soul.md", system.contains(PromptBuilder.SOUL_HEADER))
      assertFalse("$kind: mai base lunga", system.contains(AriaPersonalityResources.basePrompt().lines().first()))
    }
  }
}
