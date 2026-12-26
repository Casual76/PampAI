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
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.memory.MemoryNoticeCodec
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.FakeSettingPorts
import dev.pampa.pampai.core.assistant.settings.InMemorySettingChangesFiles
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.settings.SettingChangesStore
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.aria.ImpostaTool
import dev.pampa.pampai.core.assistant.tools.aria.ImpostazioniPampaiTool
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.tools.summaryOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.20b · `imposta` sul motore vero: il modello cambia un'impostazione (card sul messaggio, Room v15), e il turno a
 * voce dopo, «annulla», lo annulla davvero **in locale**, senza chiamare il modello. La riga delle impostazioni nel prompt
 * c'e' nella chat di Aria e non in una temporanea.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingVoiceUndoEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private inner class Fixture(private val toolValue: String?) : AutoCloseable {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val pampai = PampaiSettingsStore(context)
    val requests = Collections.synchronizedList(mutableListOf<ChatRequest>())
    private var round = 0
    val executor = SettingChangeExecutor(
      pampai, AiSettingsStore(context), EngineSettingsStore(context, null), PersonalityStore(InMemoryPersonalityFiles()),
      SettingChangesStore(InMemorySettingChangesFiles(), Dispatchers.Unconfined), repo, FakeSettingPorts(),
      System::currentTimeMillis, { "v${System.nanoTime()}" },
    )
    val provider: ChatProvider = mockk<ChatProvider>().also { p ->
      every { p.id } returns ProviderId.GROQ
      coEvery { p.complete(any()) } returns ChatTurn(Message.Assistant("{}"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      every { p.stream(any()) } answers {
        requests += firstArg<ChatRequest>()
        flow {
          if (toolValue != null && ++round == 1) {
            val args = buildJsonObject { put("chiave", "suggerimenti"); put("valore", toolValue) }
            emit(ChatDelta.ToolCallPart(0, "call-1", ImpostaTool.NAME, args.toString()))
            emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
          } else {
            emit(ChatDelta.Text("Fatto. Di' \"annulla\" per tornare indietro."))
            emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
          }
        }
      }
    }
    val engine: AssistantEngine

    init {
      val registry = ToolRegistry<PampaiToolContext>(listOf(ImpostazioniPampaiTool(), ImpostaTool()), listOf(PampaiGroup.ARIA))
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
        personality = PersonalityStore(InMemoryPersonalityFiles()), settingChanges = executor)
    }

    fun system(index: Int = 0): String = requests[index].messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }

    override fun close() { db.close() }
  }

  @Test fun spokenUndoRunsLocally() = runBlocking {
    val before = PampaiSettingsStore(context).current().followUps
    Fixture(if (before) "off" else "on").use { f ->
      val chat = f.repo.createConversation("prova impostazioni", 1)
      val first = f.engine.execute(AssistantRequest(chat, "spegni i suggerimenti", AskMode.VOICE), 1)
      assertTrue(first.answer.orEmpty().isNotEmpty())
      assertEquals(!before, f.pampai.current().followUps)
      val cards = f.db.messages().listByConversation(chat).flatMap { MemoryNoticeCodec.decode(raw = it.memoryNoticesJson) }
      assertTrue("la card del cambio e' sul messaggio", cards.single().isSettingChange)
      val calls = f.requests.size

      val second = f.engine.execute(AssistantRequest(chat, "Annulla!", AskMode.VOICE), 1)
      assertEquals("Fatto, ho annullato il cambio.", second.answer)
      assertEquals("l'«annulla» non chiama il modello", calls, f.requests.size)
      assertEquals(before, f.pampai.current().followUps)
      val undone = f.db.messages().listByConversation(chat).flatMap { MemoryNoticeCodec.decode(raw = it.memoryNoticesJson) }
      assertTrue(undone.single { it.isSettingChange }.undone)
    }
  }

  @Test fun editingTheFirstQuestionDoesNotUndoAnotherBranch() = runBlocking {
    val before = PampaiSettingsStore(context).current().followUps
    Fixture(if (before) "off" else "on").use { f ->
      val chat = f.repo.createConversation("prova", 1)
      f.engine.execute(AssistantRequest(chat, "cambia i suggerimenti", AskMode.TEXT), 1)
      assertEquals(!before, f.pampai.current().followUps)
      val first = f.db.messages().listByConversation(chat).first().id
      f.engine.execute(AssistantRequest(chat, "raccontami una storia", AskMode.TEXT), 2)
      val calls = f.requests.size
      val edited = f.engine.execute(AssistantRequest(chat, "annulla", AskMode.TEXT, anchor = Anchor.Edit(first)), 3)
      assertTrue("il ramo nuovo passa dal modello", f.requests.size > calls)
      assertFalse(edited.answer == "Fatto, ho annullato il cambio.")
      assertEquals(!before, f.pampai.current().followUps)
      assertFalse(f.executor.changes.all().single().undone)
    }
  }

  @Test fun plainAnnullaWithoutChangesAsksModel() = runBlocking {
    Fixture(null).use { f ->
      val chat = f.repo.createConversation("prova", 1)
      f.engine.execute(AssistantRequest(chat, "annulla", AskMode.VOICE), 1)
      assertEquals("senza cambi da annullare la domanda va al modello", 1, f.requests.size)
    }
  }

  @Test fun settingsLineOnlyInAriaChat() = runBlocking {
    Fixture(null).use { f ->
      val chat = f.repo.createConversation("prova", 1)
      f.engine.execute(AssistantRequest(chat, "che impostazioni ho?", AskMode.TEXT), 1)
      assertTrue(f.system(0).contains(PromptBuilder.SETTINGS_TOOL_LINE))
      val temp = f.repo.createConversation("temporanea", 1)
      f.engine.execute(AssistantRequest(temp, "che impostazioni ho?", AskMode.TEXT, temporary = true), 1)
      assertFalse(f.system(1).contains(PromptBuilder.SETTINGS_TOOL_LINE))
    }
  }

  @Test fun cleanupClearsSessionConversationId() = runBlocking {
    // C-2: EngineConversationCleanup azzera sia activeConversationId sia sessionConversationId.
    Fixture(null).use { f ->
      val chat = f.repo.createConversation("nel pop-up", 1)
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      every { runtime.activeConversationId } returns MutableStateFlow(chat)
      every { runtime.sessionConversationId } returns MutableStateFlow(chat)
      every { runtime.attach(any(), any()) } returns true
      every { runtime.scope } returns CoroutineScope(Job().apply { cancel() })
      coEvery { runtime.preflight(any()) } returns Unit
      val holder = mockk<RegistryHolder>()
      val registry = ToolRegistry<PampaiToolContext>(listOf(ImpostazioniPampaiTool(), ImpostaTool()), listOf(PampaiGroup.ARIA))
      every { holder.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
      val factory = mockk<ProviderFactory>()
      coEvery { factory.ordered(any()) } returns listOf(ReadyProvider(f.provider, "m", "m", null))
      val quiet = QuietResearch(context, f.db)
      AssistantEngine(context, runtime, holder, factory, mockk(relaxed = true), mockk(relaxed = true), f.repo, MemoryRepository(f.db.memories()),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        ScreenContextStore(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), mockk(relaxed = true), OperationLedger(f.db), mockk(relaxed = true), quiet.budgets, quiet.foreground,
        personality = PersonalityStore(InMemoryPersonalityFiles()), settingChanges = f.executor)

      f.executor.cleanup.deleteConversation(chat)
      io.mockk.verify { runtime.selectConversation(null) }
      io.mockk.verify { runtime.selectSessionConversation(null) }
      assertEquals(null, f.repo.conversation(chat))

      val other = f.repo.createConversation("altra", 2)
      f.executor.cleanup.deleteAll()
      io.mockk.verify(atLeast = 2) { runtime.selectSessionConversation(null) }
      assertEquals(null, f.repo.conversation(other))
    }
  }
}
