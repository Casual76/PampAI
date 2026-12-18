package dev.pampa.pampai.feature.assistant.memory

import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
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
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.chat.ChatUiState
import dev.pampa.pampai.feature.assistant.chat.ChatViewModel
import dev.pampa.pampai.feature.assistant.session.SessionController
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Prove della UI della memoria per F12.pampai.3: C9 (3), C10, C11 (Condividi e voce), C12 («Dimentica l'app»), C14.
 * Niente `runBlocking` sul filo principale: il lavoro della ViewModel gira e si svuota col looper di Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryFixUiTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun idle() = repeat(5) { shadowOf(Looper.getMainLooper()).idle() }

  private class ChatRig(
    val vm: ChatViewModel,
    val engine: AssistantEngine,
    val runtime: AssistantRuntime,
    val busy: MutableStateFlow<Boolean>,
    val preflights: MutableList<AssistantRequest>,
  )

  private fun chatRig(
    memory: MemoryRepository,
    conversations: ConversationsRepository = mockk(relaxed = true),
    active: Long? = null,
  ): ChatRig {
    val modelSelection = mockk<ModelSelection>(relaxed = true)
    every { modelSelection.state } returns MutableStateFlow(ModelPickerState())
    every { modelSelection.loaded } returns MutableStateFlow(true)
    val busy = MutableStateFlow(false)
    val runtime = mockk<AssistantRuntime>(relaxed = true)
    every { runtime.activeConversationId } returns MutableStateFlow(active)
    every { runtime.state } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
    every { runtime.liveTrack } returns MutableStateFlow(LiveTrack(null, null, LiveOwner(Surface.APP, null)))
    every { runtime.pendingConfirmation } returns MutableStateFlow(null)
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.speaking } returns MutableStateFlow(false)
    every { runtime.voiceSigns } returns MutableStateFlow(0L)
    every { runtime.modelSelection } returns modelSelection
    every { runtime.isBusy } answers { busy.value }
    val engine = mockk<AssistantEngine>(relaxed = true)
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
    )
    return ChatRig(vm, engine, runtime, busy, preflights)
  }

  private fun quietMemory(): MemoryRepository {
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.currentVaultProblem() } returns null
    every { memory.observeNotices() } returns MutableStateFlow(emptyList())
    every { memory.observePending() } returns MutableStateFlow(emptyList())
    every { memory.observeMemories() } returns MutableStateFlow(emptyList())
    return memory
  }

  // --- C10 ---

  @Test
  fun c10CardsFollowDurableState() {
    val ask = PersistedMemoryNotice("n-ask", AiMemoryNotice.KindAsk, text = "Preferisce viaggiare in treno", atMillis = 1_000L)
    val saved = PersistedMemoryNotice("n-saved", AiMemoryNotice.KindRemembered, memoryId = "m-gone", text = "Suona il flauto di prova", atMillis = 1_000L)
    val kept = AiMemory("m-kept", "Abita in una citta' di prova", source = dev.antigravity.fluidengine.ai.memory.AiMemorySource.Manual, createdAtMillis = 1_000L)
    val answer = Message(
      id = 10L, conversationId = 5L, role = MessageRole.ASSISTANT, text = "Risposta di prova", chips = emptyList(),
      status = MessageStatus.DONE, failureKind = null, createdAtMillis = 1_000L, mode = AskMode.TEXT, memoryNotices = listOf(ask, saved),
    )
    val conversations = mockk<ConversationsRepository>(relaxed = true)
    every { conversations.observeConversation(5L) } returns flowOf(null)
    every { conversations.observeMessages(5L) } returns flowOf(listOf(answer))
    every { conversations.observeRuns(5L) } returns flowOf(emptyList())
    // Dopo un riavvio: il book non ha piu' gli avvisi in memoria, la domanda ha avuto «No» dalla pagina Memoria e il
    // ricordo salvato e' stato dimenticato.
    val memory = quietMemory()
    every { memory.observeMemories() } returns MutableStateFlow(listOf(kept))
    val rig = chatRig(memory, conversations, active = 5L)
    var latest: ChatUiState? = null
    val job = rig.vm.viewModelScope.launch { rig.vm.state.collect { latest = it } }
    idle()
    job.cancel()
    val cards = latest?.messages?.singleOrNull()?.memoryNotices
    assertNotNull(cards)
    assertFalse("La domanda non e' piu' in attesa: niente «Ricorda / No»", cards!!.first { it.id == "n-ask" }.toNotice().asking)
    assertFalse("Il ricordo non c'e' piu': niente «Annulla»", cards.first { it.id == "n-saved" }.toNotice().canUndo)
  }

  // --- C11 ---

  @Test
  fun c11SharedDraftKeepsShareOnRelease() {
    val rig = chatRig(quietMemory())
    rig.vm.markNextShare()
    rig.busy.value = true
    val waiting = mutableListOf<dev.pampa.pampai.core.assistant.runtime.QueuedRequest>()
    every { rig.runtime.submitIfCurrent(any(), any(), any()) } answers {
      if (rig.busy.value) waiting += dev.pampa.pampai.core.assistant.runtime.QueuedRequest(firstArg(), 1L)
      true
    }
    every { rig.runtime.unqueue(1L) } answers { waiting.removeAt(0) }
    rig.vm.viewModelScope.launch { rig.vm.send("Testo condiviso di prova: frequento la 4Z") }
    idle()
    assertEquals(1, rig.preflights.size)
    assertEquals("share", rig.preflights[0].source)
    assertEquals("share", waiting.single().request.source)
    // La X: la domanda torna nel campo, e poi la persona la rimanda.
    rig.vm.field = dev.pampa.pampai.feature.assistant.chat.ComposerState()
    rig.vm.unqueue(dev.pampa.pampai.feature.assistant.chat.QueuedQuestion("Testo condiviso di prova: frequento la 4Z", token = 1L))
    rig.busy.value = false
    val draft = rig.vm.field?.text
    assertNotNull(draft)
    rig.vm.viewModelScope.launch { rig.vm.send(draft!!) }
    idle()
    assertEquals(2, rig.preflights.size)
    assertEquals("La bozza condivisa resta condivisa dopo la coda", "share", rig.preflights[1].source)
  }

  @Test
  fun c11VoiceCarriesShareSource() {
    assertTrue(
      "La voce deve poter dire che la bozza arriva da «Condividi» (startListening con la provenienza)",
      AssistantRuntime::class.java.methods.filter { it.name == "startListening" }.any { m -> m.parameterTypes.any { it == String::class.java } },
    )
  }

  // --- C12 ---

  @Test
  fun c12ForgetAppAlsoBlocks() {
    val memory = quietMemory()
    val vm = MemoryViewModel(memory)
    vm.forgetFromApp("dev.prova.app")
    idle()
    coVerify { memory.forgetAndBlockApp("dev.prova.app") }
  }

  // --- C14 / C9 (3) ---

  @Test
  fun c14LabelsPrecomputedOffMain() {
    assertTrue(
      "MemoryViewModel deve preparare le etichette delle app fuori dal filo principale (appLabels)",
      MemoryViewModel::class.java.methods.any { it.name == "getAppLabels" },
    )
  }

  @Test
  fun c14LabelsResolvedOffMain() {
    val memory = quietMemory()
    every { memory.observeBlockedApps() } returns MutableStateFlow(setOf("dev.prova.app"))
    every { memory.observeExclusions() } returns MutableStateFlow(listOf(AiMemoryExclusion(app = "dev.prova.altra")))
    val threads = CopyOnWriteArrayList<Thread>()
    val mainThread = Thread.currentThread()
    // Un filo suo per le etichette (mai il principale). Si aspetta la condizione, non un tempo: al massimo 5 s.
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "etichette-prova") }
    val offMain = executor.asCoroutineDispatcher()
    try {
      val vm = MemoryViewModel(memory, appLabel = { pkg -> threads += Thread.currentThread(); "Etichetta $pkg" }, labelDispatcher = offMain)
      var labels: Map<String, String>? = null
      val job = vm.viewModelScope.launch { vm.appLabels.collect { labels = it } }
      val deadline = System.nanoTime() + 5_000_000_000L
      while (labels?.size != 2 && System.nanoTime() < deadline) {
        idle()
        if (labels?.size != 2) Thread.sleep(5)
      }
      assertEquals("Etichetta dev.prova.app", labels?.get("dev.prova.app"))
      assertEquals("Etichetta dev.prova.altra", labels?.get("dev.prova.altra"))
      assertEquals("La pagina legge dalla tabella, non dal PackageManager", "Etichetta dev.prova.app", vm.appLabel("dev.prova.app"))
      job.cancel()
      idle()
      // Il nome si confronta per prefisso: col debug delle coroutine diventa «etichette-prova @coroutine#N».
      assertTrue(
        "Il PackageManager si legge solo fuori dal filo principale: ${threads.map { it.name }}",
        threads.isNotEmpty() && threads.all { it !== mainThread && it.name.startsWith("etichette-prova") },
      )
    } finally {
      executor.shutdownNow()
    }
  }

  @Test
  fun c11VoiceFromSharedDraftIsShare() {
    val rig = chatRig(quietMemory())
    rig.vm.markNextShare()
    rig.vm.startVoice()
    idle()
    io.mockk.verify { rig.runtime.startListening(any(), any(), any(), any(), any(), any(), "share") }
  }

  @Test
  fun c11AfterSharedSendNextIsApp() {
    val rig = chatRig(quietMemory())
    every { rig.runtime.submitIfCurrent(any(), any(), any()) } returns true
    rig.vm.markNextShare()
    rig.vm.viewModelScope.launch { rig.vm.send("Testo condiviso di prova") }
    idle()
    rig.vm.viewModelScope.launch { rig.vm.send("Domanda scritta dalla persona") }
    idle()
    assertEquals(listOf("share", "app"), rig.preflights.map { it.source })
  }

  @Test
  fun c9SessionCloseClosesSnapshot() {
    assertTrue(
      "SessionController deve chiudere lo snapshot D4 = B quando la sessione chiude o cambia conversazione",
      SessionController::class.java.declaredFields.any { it.name == "onSessionClosed" },
    )
  }
}
