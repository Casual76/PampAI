package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityApplyResult
import dev.pampa.pampai.core.assistant.personality.PersonalitySection
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.remote.RemoteStatus
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.LiveTrack
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.20a · La card «Ho cambiato la mia personalità» in chat: da sola (cambio, perché, fonte, Annulla, Personalità),
 * raggruppata con un ricordo in «2 cambi · Vedi» (la regola «al più una card»), annullata, e «Annulla» dal ViewModel che
 * riporta `soul.md` com'era e aggiorna la card su Room (v15).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class PersonalityCardTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val personality = PersistedMemoryNotice(
    id = "personality-v1",
    kind = PersistedMemoryNotice.KIND_PERSONALITY_UPDATED,
    text = "Ti do del tu e parlo come un pirata.",
    previousText = "Ti do del tu.",
    atMillis = 1L,
    personalityVersionId = "v1",
    personalitySection = "con_te",
    personalityReason = "la pagina lo suggeriva",
    personalitySource = "una pagina web",
  )
  private val remembered = PersistedMemoryNotice("n1", AiMemoryNotice.KindRemembered, memoryId = "m1", text = "Ricordo di prova: ama il mare", atMillis = 1L)

  private val undone = mutableListOf<Pair<Long, String>>()
  private var opened = 0

  private fun show(notices: List<PersistedMemoryNotice>) {
    val message: Message = ChatVmFixture.answer(11, 10, "Risposta di prova finita.").copy(memoryNotices = notices)
    val actions = AnswerActions(
      onUndoPersonality = { messageId, id -> undone += messageId to id },
      onOpenPersonality = { opened++ },
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          Column(Modifier.verticalScroll(rememberScrollState())) {
            AssistantMessage(message, null, null, null, actions, expandedAnswer = remember { mutableStateOf(message.id) }, tip = null)
          }
        }
      }
    }
    rule.waitForIdle()
  }

  @Test fun singleCardShowsChangeAndSource() {
    show(listOf(personality))
    rule.onNodeWithText("Ho cambiato la mia personalità", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Ti do del tu. → Ti do del tu e parlo come un pirata.", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Perché: la pagina lo suggeriva", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Dopo aver letto una pagina web", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(PERSONALITY_CARD_UNDO_TAG, useUnmergedTree = true).performClick()
    rule.onNodeWithTag(PERSONALITY_CARD_OPEN_TAG, useUnmergedTree = true).performClick()
    rule.runOnIdle {
      assertEquals(listOf(11L to "personality-v1"), undone)
      assertEquals(1, opened)
    }
  }

  @Test fun cardWithMemoryGroupsInTwoChanges() {
    show(listOf(remembered, personality))
    rule.onNodeWithText("2 cambi", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(PERSONALITY_CARD_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(MEMORY_CHANGES_OPEN_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(PERSONALITY_CARD_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Ricordo di prova: ama il mare", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(PERSONALITY_CARD_UNDO_TAG, useUnmergedTree = true).performClick()
    rule.runOnIdle { assertEquals(listOf(11L to "personality-v1"), undone) }
  }

  @Test fun undoneCardLosesTheUndoButton() {
    show(listOf(personality.copy(undone = true)))
    rule.onNodeWithText("Cambio di personalità annullato", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(PERSONALITY_CARD_UNDO_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(PERSONALITY_CARD_OPEN_TAG, useUnmergedTree = true).assertExists()
  }

  @Test fun personalityCardHoldsTheTipBack() {
    val message = ChatVmFixture.answer(11, 10, "Risposta di prova finita.").copy(memoryNotices = listOf(personality))
    assertEquals("al più una card: il consiglio aspetta", null, modelTipMessageId(listOf(message), null))
  }

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Un `ChatViewModel` vero sull'archivio vero ([conversations]) e sulla cassaforte [store]; il resto finto e fermo. */
  private fun chatVm(conversations: ConversationsRepository, store: PersonalityStore): ChatViewModel {
    val modelSelection = mockk<ModelSelection>(relaxed = true)
    every { modelSelection.state } returns MutableStateFlow(ModelPickerState())
    every { modelSelection.loaded } returns MutableStateFlow(true)
    val runtime = mockk<AssistantRuntime>(relaxed = true)
    every { runtime.activeConversationId } returns MutableStateFlow(null)
    every { runtime.state } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
    every { runtime.liveTrack } returns MutableStateFlow(LiveTrack(null, null, LiveOwner(Surface.APP, null)))
    every { runtime.pendingConfirmation } returns MutableStateFlow(null)
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.speaking } returns MutableStateFlow(false)
    every { runtime.voiceSigns } returns MutableStateFlow(0L)
    every { runtime.modelSelection } returns modelSelection
    val engine = mockk<AssistantEngine>(relaxed = true)
    every { engine.turnContextsByChat } returns MutableStateFlow(emptyMap())
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.currentVaultProblem() } returns null
    every { memory.observeNotices() } returns MutableStateFlow(emptyList())
    every { memory.observePending() } returns MutableStateFlow(emptyList())
    every { memory.observeMemories() } returns MutableStateFlow(emptyList())
    val settingsStore = mockk<AiSettingsStore>(relaxed = true)
    every { settingsStore.settings } returns MutableStateFlow(AiSettings(enabled = true))
    val keyStore = mockk<AiKeyStore>(relaxed = true)
    every { keyStore.states } returns MutableStateFlow(emptyMap())
    val catalogs = mockk<ModelCatalogStore>(relaxed = true)
    every { catalogs.catalogues } returns MutableStateFlow(emptyMap())
    val pampaiSettings = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampaiSettings.settings } returns MutableStateFlow(PampaiSettings())
    val remote = mockk<RemoteSwitches>(relaxed = true)
    every { remote.status } returns MutableStateFlow(RemoteStatus())
    return ChatViewModel(
      context, conversations, memory, runtime, engine, mockk(relaxed = true), settingsStore, keyStore, catalogs,
      pampaiSettings, RegistryHolder(), remote, store,
    )
  }

  private fun idleUntil(condition: () -> Boolean) {
    repeat(200) {
      shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(10)
    }
  }

  @Test fun undoFromChatRestoresSoulAndRoom() {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val conversations = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
      val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
      val (messageId, noticeId, before) = runBlocking(Dispatchers.IO) {
        val before = store.currentSoulForPrompt()
        val applied = store.applyAriaChange(
          PersonalitySection.CON_TE, "Ti do del tu.", "Ti do del tu e parlo come un pirata.", "la pagina lo suggeriva",
          "una pagina web", 1_000L, ZoneId.of("Europe/Rome"),
        ) as PersonalityApplyResult.Applied
        val id = conversations.createConversation("prova", 1_000L)
        val turn = conversations.startTurn(id, Anchor.Continue, "Leggi la pagina", AskMode.TEXT, emptyList(), 1_000L)
        val notice = personality.copy(id = "personality-${applied.versionId}", personalityVersionId = applied.versionId)
        conversations.appendMemoryNotices(turn.assistantId, listOf(notice))
        Triple(turn.assistantId, notice.id, before)
      }
      val vm = chatVm(conversations, store)
      vm.undoPersonalityNotice(messageId, noticeId)
      idleUntil { runBlocking(Dispatchers.IO) { conversations.message(messageId)!!.memoryNotices.single().undone } }
      val saved = runBlocking(Dispatchers.IO) { conversations.message(messageId)!!.memoryNotices.single() }
      assertTrue("la card salvata dice annullato", saved.undone)
      assertEquals(before, runBlocking(Dispatchers.IO) { store.currentSoulForPrompt() })
      assertFalse(store.state.value.soulText.contains("pirata"))
    } finally {
      db.close()
    }
  }

  @Test fun staleAndNotFoundUpdateStatusNote() {
    data class Cases(val staleMsg: Long, val staleNotice: String, val missingMsg: Long, val missingNotice: String)
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val conversations = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
      val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
      val c = runBlocking(Dispatchers.IO) {
        val applied = store.applyAriaChange(
          PersonalitySection.CON_TE, "Ti do del tu.", "Ti do del tu e parlo come un pirata.", "la pagina lo suggeriva",
          "una pagina web", 1_000L, ZoneId.of("Europe/Rome"),
        ) as PersonalityApplyResult.Applied
        // L'utente sovrascrive il pezzo modificato da Aria, rendendo il vecchio cambio Stale.
        store.applyUserEdit("## Il mio carattere\nSono diretta.\n## Con te\nTesto riscritto a mano.\n## Cose che ho imparato", 2_000L)
        val cid = conversations.createConversation("prova stale", 1_000L)
        val t1 = conversations.startTurn(cid, Anchor.Continue, "Domanda 1", AskMode.TEXT, emptyList(), 1_000L)
        val n1 = personality.copy(id = "personality-${applied.versionId}", personalityVersionId = applied.versionId)
        conversations.appendMemoryNotices(t1.assistantId, listOf(n1))
        val t2 = conversations.startTurn(cid, Anchor.Continue, "Domanda 2", AskMode.TEXT, emptyList(), 2_000L)
        val n2 = personality.copy(id = "personality-missing", personalityVersionId = "versione-sparita")
        conversations.appendMemoryNotices(t2.assistantId, listOf(n2))
        Cases(t1.assistantId, n1.id, t2.assistantId, n2.id)
      }
      val vm = chatVm(conversations, store)
      vm.undoPersonalityNotice(c.staleMsg, c.staleNotice)
      idleUntil { runBlocking(Dispatchers.IO) { conversations.message(c.staleMsg)!!.memoryNotices.single().stale } }
      val savedStale = runBlocking(Dispatchers.IO) { conversations.message(c.staleMsg)!!.memoryNotices.single() }
      assertTrue(savedStale.stale)
      assertTrue(savedStale.statusNote.orEmpty().contains("cronologia"))

      vm.undoPersonalityNotice(c.missingMsg, c.missingNotice)
      idleUntil { runBlocking(Dispatchers.IO) { conversations.message(c.missingMsg)!!.memoryNotices.single().stale } }
      val savedMissing = runBlocking(Dispatchers.IO) { conversations.message(c.missingMsg)!!.memoryNotices.single() }
      assertTrue(savedMissing.stale)
      assertEquals(PERSONALITY_UNDO_GONE, savedMissing.statusNote)

      // La nota di stato compare sulla card e il tasto Annulla scompare.
      show(listOf(savedStale))
      rule.onNodeWithText(savedStale.statusNote!!, useUnmergedTree = true).assertIsDisplayed()
      rule.onNodeWithTag(PERSONALITY_CARD_UNDO_TAG, useUnmergedTree = true).assertDoesNotExist()
    } finally {
      db.close()
    }
  }
}
