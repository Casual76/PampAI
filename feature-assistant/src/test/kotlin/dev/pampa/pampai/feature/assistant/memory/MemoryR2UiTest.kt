package dev.pampa.pampai.feature.assistant.memory

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.remote.RemoteStatus
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.LiveTrack
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.chat.ChatUiState
import dev.pampa.pampai.feature.assistant.chat.ChatViewModel
import dev.pampa.pampai.feature.assistant.chat.ComposerState
import dev.pampa.pampai.feature.assistant.profile.ProfileScreen
import dev.pampa.pampai.feature.assistant.profile.ProfileState
import dev.pampa.pampai.feature.assistant.session.SessionController
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Prove rosse → verdi UI del giro finale: R2 (Profilo), R9 (outbox all'apertura), R10 (overlay + card corretta), R11 (bozza + voce).
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalCoroutinesApi::class)
class MemoryR2UiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun idle() = repeat(8) { shadowOf(Looper.getMainLooper()).idle() }

  private class ChatRig(
    val vm: ChatViewModel,
    val runtime: AssistantRuntime,
    val engine: AssistantEngine,
    val preflights: MutableList<AssistantRequest>,
  )

  private fun chatRig(
    memory: MemoryRepository,
    conversations: ConversationsRepository = mockk(relaxed = true),
    engine: AssistantEngine = mockk(relaxed = true),
    active: Long? = null,
    savedStateHandle: SavedStateHandle = SavedStateHandle(),
  ): ChatRig {
    val modelSelection = mockk<ModelSelection>(relaxed = true)
    every { modelSelection.state } returns MutableStateFlow(ModelPickerState())
    every { modelSelection.loaded } returns MutableStateFlow(true)
    val runtime = mockk<AssistantRuntime>(relaxed = true)
    every { runtime.activeConversationId } returns MutableStateFlow(active)
    every { runtime.state } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
    every { runtime.liveTrack } returns MutableStateFlow(LiveTrack(null, null, LiveOwner(Surface.APP, null)))
    every { runtime.pendingConfirmation } returns MutableStateFlow(null)
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.speaking } returns MutableStateFlow(false)
    every { runtime.voiceSigns } returns MutableStateFlow(0L)
    every { runtime.modelSelection } returns modelSelection
    every { runtime.isBusy } returns false
    every { engine.turnContextsByChat } returns MutableStateFlow(emptyMap())
    val preflights = CopyOnWriteArrayList<AssistantRequest>()
    coEvery { engine.preflight(any()) } answers { preflights += firstArg<AssistantRequest>(); Unit }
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
    val vm = ChatViewModel(
      context = context, conversations = conversations, memory = memory, runtime = runtime, engine = engine,
      reader = mockk(relaxed = true), settingsStore = settingsStore, keyStore = keyStore, catalogs = catalogs,
      pampaiSettings = pampaiSettings, registryHolder = RegistryHolder(), remote = remote,
      savedStateHandle = savedStateHandle,
    )
    return ChatRig(vm, runtime, engine, preflights)
  }

  private fun quietMemory(): MemoryRepository {
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.currentVaultProblem() } returns null
    every { memory.observeNotices() } returns MutableStateFlow(emptyList())
    every { memory.observePending() } returns MutableStateFlow(emptyList())
    every { memory.observeMemories() } returns MutableStateFlow(emptyList())
    return memory
  }

  // --- R2 (Profilo: PENDING nascosto + titolo distinto "Come iniziare") ---

  @Test
  fun r2ProfileHidesPendingAndTitle() {
    val pendingItem = ProfileItem("p-pend", "fluidify.history_records", "Fatto ancora in attesa", "INFERENCE", "j1", 1L, status = "PENDING")
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        ProfileScreen(
          state = ProfileState(loading = false, items = listOf(pendingItem)),
          onBack = {},
          onOpen = {},
          onMemory = {},
          onDetail = {},
        )
      }
    }
    rule.onNodeWithText("Fatto ancora in attesa").assertDoesNotExist()
    rule.onNodeWithText("Da aggiornare · non utilizzabile").assertDoesNotExist()
    rule.onNodeWithText("Come iniziare").assertIsDisplayed()
    assertEquals("Una sola card intitolata «Da sapere»", 1, rule.onAllNodesWithText("Da sapere").fetchSemanticsNodes().size)
  }

  // --- R9 (replay outbox all'apertura della chat senza inviare domande) ---

  @Test
  fun r9ChatLoadReplaysOutbox() {
    val engine = mockk<AssistantEngine>(relaxed = true)
    chatRig(quietMemory(), engine = engine)
    idle()
    coVerify(atLeast = 1) { engine.replayOutboxOnce() }
  }

  // --- R10 (onHide/onDestroy overlay + card corretta disattiva Annulla dopo riavvio) ---

  @Test
  fun r10HideAndDestroyCloseSession() = runTest {
    val runtime = mockk<AssistantRuntime>(relaxed = true)
    val selection = mockk<ModelSelection>(relaxed = true)
    val conversations = mockk<ConversationsRepository>(relaxed = true)
    val session = MutableStateFlow<Long?>(42L)
    every { runtime.sessionState } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
    every { runtime.sessionAttempt } returns MutableStateFlow(null)
    every { runtime.liveOwner } returns MutableStateFlow(LiveOwner(Surface.SESSION, 42L))
    every { runtime.sessionConversationId } returns session
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.modelSelection } returns selection
    every { selection.state } returns MutableStateFlow(ModelPickerState())
    every { selection.loaded } returns MutableStateFlow(true)
    every { conversations.observeMessages(any()) } returns flowOf(emptyList())
    every { conversations.observeRuns(any()) } returns flowOf(emptyList())
    val closed = mutableListOf<Long>()
    val controller = SessionController(runtime, conversations, ScreenContextStore(), backgroundScope, onSessionClosed = { closed += it })
    runCurrent()
    controller.onShow(startVoice = false)
    controller.onHide()
    runCurrent()
    assertEquals("onHide chiude lo snapshot D4 della conversazione attiva", listOf(42L), closed)
    controller.onDestroy()
    runCurrent()
    assertEquals("onDestroy chiude lo snapshot D4 della conversazione attiva", listOf(42L, 42L), closed)
  }

  @Test
  fun r10EditedCardDisablesUndo() {
    val store = AiMemoryStore.inMemory()
    val persistedNotice: PersistedMemoryNotice = runBlocking {
      val book1 = AiMemoryBook.open(store, AiMemoryConfig(autoSave = true))
      try {
        val out = book1.remember(AiMemoryProposal("Suona il flauto di prova", key = "musica.strumento"), AiMemorySource.chat(5L), confirmed = true)
        assertNotNull(book1.correct(out.memory!!.id, "Suona il violino di prova"))
        PersistedMemoryNotice.from(out.notice!!)
      } finally {
        book1.close()
      }
    }

    // Simula un riavvio: nuovo AiMemoryBook sullo stesso store (live notices vuoti, ricordo edited=true).
    val book2 = runBlocking { AiMemoryBook.open(store, AiMemoryConfig(autoSave = true)) }
    try {
      val repo2 = mockk<MemoryRepository>(relaxed = true)
      every { repo2.currentVaultProblem() } returns null
      every { repo2.observeNotices() } returns book2.notices
      every { repo2.observePending() } returns book2.pending
      every { repo2.observeMemories() } returns book2.memories

      val answer = Message(
        id = 10L, conversationId = 5L, role = MessageRole.ASSISTANT, text = "Risposta di prova", chips = emptyList(),
        status = MessageStatus.DONE, failureKind = null, createdAtMillis = 1_000L, mode = AskMode.TEXT,
        memoryNotices = listOf(persistedNotice),
      )
      val conversations = mockk<ConversationsRepository>(relaxed = true)
      every { conversations.observeConversation(5L) } returns flowOf(null)
      every { conversations.observeMessages(5L) } returns flowOf(listOf(answer))
      every { conversations.observeRuns(5L) } returns flowOf(emptyList())

      val rig = chatRig(repo2, conversations, active = 5L)
      var latest: ChatUiState? = null
      val job = rig.vm.viewModelScope.launch { rig.vm.state.collect { latest = it } }
      val deadline = System.nanoTime() + 5_000_000_000L
      while (latest?.messages.isNullOrEmpty() && System.nanoTime() < deadline) {
        idle()
        Thread.sleep(5)
      }
      job.cancel()
      val card = latest?.messages?.singleOrNull()?.memoryNotices?.singleOrNull()
      assertNotNull(card)
      assertFalse("Dopo Correggi + riavvio la card non offre piu' Annulla", card!!.toNotice().canUndo)
      assertTrue("La card e' marcata stale", card.stale)
    } finally {
      book2.close()
    }
  }

  // --- R11 (SavedStateHandle/ComposerState.Saver + reset in startVoice) ---

  @Test
  fun r11DraftSourceSurvivesProcess() {
    // 1. SavedStateHandle conserva draftSource attraverso ricreazione del ChatViewModel (morte del processo).
    val handle = SavedStateHandle()
    val rig1 = chatRig(quietMemory(), savedStateHandle = handle)
    rig1.vm.markNextShare()
    val rig2 = chatRig(quietMemory(), savedStateHandle = handle)
    every { rig2.runtime.submitIfCurrent(any(), any(), any()) } returns true
    rig2.vm.viewModelScope.launch { rig2.vm.send("Bozza condivisa ripristinata") }
    idle()
    assertEquals("Dopo morte del processo SavedStateHandle conserva source=share", listOf("share"), rig2.preflights.map { it.source })

    // 2. ComposerState.Saver conserva sia text sia source.
    val original = ComposerState("Testo condiviso da salvare", ComposerState.SOURCE_SHARE)
    val scope = SaverScope { true }
    val saved = with(ComposerState.Saver) { scope.save(original) }
    assertNotNull(saved)
    val restored = ComposerState.Saver.restore(saved!!)
    assertNotNull(restored)
    assertEquals("Testo condiviso da salvare", restored!!.text)
    assertEquals(ComposerState.SOURCE_SHARE, restored.source)
  }

  @Test
  fun r11StartVoiceResetsDraftSource() {
    val rig = chatRig(quietMemory())
    every { rig.runtime.submitIfCurrent(any(), any(), any()) } returns true
    rig.vm.markNextShare()
    rig.vm.startVoice()
    idle()
    rig.vm.viewModelScope.launch { rig.vm.send("Domanda scritta dopo la voce") }
    idle()
    assertEquals("Dopo startVoice il turno testuale successivo torna app", listOf("app"), rig.preflights.map { it.source })
  }

  @Test
  fun r11VoiceWithComposerTextKeepsShare() {
    // Sol R11 + Opus m6: se il testo condiviso resta nel composer mentre la voce viene avviata e annullata,
    // l'invio di quella bozza deve comunque partire con source = "share".
    val rig = chatRig(quietMemory())
    every { rig.runtime.submitIfCurrent(any(), any(), any()) } returns true
    val composer = ComposerState()
    composer.fill("Sono nato a Firenze", ComposerState.SOURCE_SHARE)
    rig.vm.markNextShare()

    // Caso 1: voce avviata dal tasto assistente (senza parametro composer), poi annullata; il composer tiene ancora il testo.
    rig.vm.startVoice()
    idle()
    rig.vm.cancelVoice()
    idle()
    rig.vm.viewModelScope.launch { rig.vm.send(composer.text, sourceOverride = composer.source.takeIf { composer.text.isNotBlank() }) }
    idle()
    assertEquals("La bozza condivisa rimasta nel composer parte ancora come share", listOf("share"), rig.preflights.map { it.source })

    // Caso 2: voce avviata con hasComposerText = true conserva draftSource = share anche nel ViewModel.
    rig.preflights.clear()
    rig.vm.markNextShare()
    rig.vm.startVoice(hasComposerText = true)
    idle()
    rig.vm.viewModelScope.launch { rig.vm.send("Altro testo condiviso nel campo") }
    idle()
    assertEquals("startVoice(hasComposerText=true) conserva draftSource=share", listOf("share"), rig.preflights.map { it.source })
  }
}
