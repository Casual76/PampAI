package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewModelScope
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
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
import dev.pampa.pampai.core.assistant.today.TodayBriefing
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.robolectric.Shadows.shadowOf

/**
 * F12.pampai.6b1 · Un `ChatViewModel` vero sopra un runtime e un archivio finti: lo stato del runtime, la conversazione
 * aperta e i messaggi si cambiano a mano; le domande mandate al runtime si contano in [submitted]. Le prove lo usano con
 * `Dispatchers.setMain(Dispatchers.Unconfined)`.
 */
internal class ChatVmFixture(
  context: Context,
  conversationId: Long? = 1L,
  pampai: PampaiSettings = PampaiSettings(),
  /** Lo stato del runtime quando il ViewModel nasce (una risposta gia' finita, per «tornare nella chat»). */
  initial: AssistantState = AssistantState.Idle,
  /** La conversazione aperta e' temporanea. */
  temporary: Boolean = false,
  /** Le impostazioni dell'IA (lo stile del modello, per il consiglio). */
  val aiSettings: MutableStateFlow<AiSettings> = MutableStateFlow(AiSettings()),
  verifiedForLayout: Boolean = false,
  /** F12.pampai.6b2-bis · Altri servizi con la chiave verificata: «Chiedi a…», il menu di «Riprova». */
  verifiedProviders: List<dev.antigravity.fluidengine.ai.provider.ProviderId> = emptyList(),
  queueRuntime: AssistantRuntime? = null,
  queueRepository: ConversationsRepository? = null,
  /** Quello che Android ha salvato di un ViewModel di prima, se ricrea l'Activity. */
  val savedState: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle(),
  /** F12.pampai.7b · Motore «Oggi» opzionale per le prove della pagina vuota. */
  todayBriefing: TodayBriefing? = null,
  /** Registro strumenti condiviso (es. per `TodayStripTest`). */
  val registryHolder: RegistryHolder = RegistryHolder(),
  /** Store PampAI opzionale (se null usa il mock in memoria). */
  pampaiStoreOverride: PampaiSettingsStore? = null,
  /** Ritocchi all'archivio finto prima che il ViewModel nasca. */
  repoSetup: (ConversationsRepository) -> Unit = {},
) {
  val runtimeState = MutableStateFlow<AssistantState>(initial)
  val active = MutableStateFlow(conversationId)

  /** Chi possiede lo stato vivo e quale conversazione mostra la chat: si cambia con [showConversation]. */
  val track = MutableStateFlow(LiveTrack(conversationId, null, LiveOwner(Surface.APP, conversationId)))

  /**
   * La chat mostra un'altra conversazione senza passare dal ViewModel (una notifica, l'overlay che passa la mano): cambia
   * solo quella aperta, il padrone dello stato vivo resta.
   */
  fun showConversation(id: Long?) {
    active.value = id
    track.value = track.value.copy(app = id, pageKey = id)
  }
  val messages = MutableStateFlow<List<Message>>(emptyList())
  val runs = MutableStateFlow<List<Run>>(emptyList())
  val pending = MutableStateFlow<PendingConfirmation?>(null)
  val speaking = MutableStateFlow(false)
  /** F12.pampai.6b2, giro 1 di correzioni (D-1) · I segni della voce finta. */
  val voiceSigns = MutableStateFlow(0L)
  val pampaiSettings = MutableStateFlow(pampai)
  val submitted = mutableListOf<AssistantRequest>()
  val resolved = mutableListOf<Pair<Long, Boolean>>()
  var foreground = true

  val conversations = mockk<ConversationsRepository>(relaxed = true).also { repo ->
    every { repo.observeConversation(any()) } answers {
      val id = firstArg<Long>()
      flowOf(conversation(id, temporary))
    }
    every { repo.observeMessages(any()) } returns messages
    every { repo.observeRuns(any()) } returns runs
    coEvery { repo.message(any()) } answers { messages.value.firstOrNull { it.id == firstArg<Long>() } }
    coEvery { repo.conversation(any()) } answers { conversation(firstArg(), temporary) }
    every { repo.cleanupNotice } returns MutableStateFlow(null)
    repoSetup(repo)
  }

  private var serial = 0L
  fun startNextQueued() {
    val item = track.value.queued.first()
    submitted += item.request
    track.value = track.value.copy(queued = track.value.queued.drop(1), queuedStart = item.token)
  }

  val runtime = mockk<AssistantRuntime>(relaxed = true).also { rt ->
    val selection = mockk<ModelSelection>(relaxed = true)
    every { selection.state } returns MutableStateFlow(ModelPickerState())
    every { selection.loaded } returns MutableStateFlow(true)
    every { selection.imageChoiceNeeded } returns MutableStateFlow(false)
    every { selection.activeAttempt } returns MutableStateFlow(null)
    every { rt.modelSelection } returns selection
    every { rt.state } returns runtimeState
    every { rt.replies.unread } returns MutableStateFlow(emptySet<Long>())
    every { rt.activeConversationId } returns active
    every { rt.liveTrack } returns track
    every { rt.pendingConfirmation } returns pending
    every { rt.voiceEvents } returns MutableSharedFlow()
    every { rt.speaking } returns speaking
    every { rt.voiceSigns } returns voiceSigns
    every { rt.micLevel } returns MutableStateFlow(dev.antigravity.fluidengine.ai.orchestrator.MicLevel())
    every { rt.partialTranscript } returns MutableStateFlow(null)
    every { rt.lastMode } returns MutableStateFlow(AskMode.TEXT)
    every { rt.sttState } returns MutableStateFlow(dev.pampa.pampai.core.assistant.voice.SttState.Idle)
    every { rt.isBusy } answers { runtimeState.value.isBusy }
    every { rt.appInForeground } answers { foreground }
    every { rt.requestGeneration } returns 1L
    every { rt.submitIfCurrent(any(), any(), any()) } answers {
      val request = firstArg<AssistantRequest>()
      if (runtimeState.value.isBusy && !thirdArg<Boolean>()) {
        val item = dev.pampa.pampai.core.assistant.runtime.QueuedRequest(request, ++serial)
        track.value = track.value.copy(queued = track.value.queued + item)
      } else submitted += request
      true
    }
    every { rt.unqueue(any()) } answers {
      val token = firstArg<Long>()
      val item = track.value.queued.firstOrNull { it.token == token }
      track.value = track.value.copy(queued = track.value.queued.filterNot { it.token == token })
      item
    }
    every { rt.resolveConfirmation(any(), any()) } answers { resolved += firstArg<Long>() to secondArg<Boolean>() }
  }

  val memory = mockk<MemoryRepository>(relaxed = true).also { m ->
    every { m.observeNotices() } returns MutableStateFlow(emptyList())
    every { m.observePending() } returns MutableStateFlow(emptyList())
    every { m.observeMemories() } returns MutableStateFlow(null)
    every { m.currentVaultProblem() } returns null
  }

  val engine = mockk<AssistantEngine>(relaxed = true).also { e ->
    every { e.turnContextsByChat } returns MutableStateFlow(emptyMap())
  }

  val aiSettingsStore = mockk<AiSettingsStore>(relaxed = true).also { s ->
    every { s.settings } returns aiSettings
    coEvery { s.current() } answers { aiSettings.value }
    // Lo stile scritto si rilegge dallo stesso «archivio» (le prove del consiglio ricreano il ViewModel su di lui).
    coEvery { s.setModelStyle(any()) } answers { aiSettings.value = aiSettings.value.copy(modelStyle = firstArg()) }
  }
  private val keyStore = mockk<AiKeyStore>(relaxed = true).also { k ->
    val keys = if (verifiedForLayout) mapOf(
      dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ to dev.antigravity.fluidengine.ai.keys.KeyState(true, 1L),
    ) else emptyMap()
    every { k.states } returns MutableStateFlow(keys + verifiedProviders.associateWith { dev.antigravity.fluidengine.ai.keys.KeyState(true, 1L) })
  }
  private val catalogs = mockk<ModelCatalogStore>(relaxed = true).also { c -> every { c.catalogues } returns MutableStateFlow(emptyMap()) }
  val pampaiStore = pampaiStoreOverride ?: mockk<PampaiSettingsStore>(relaxed = true).also { p ->
    every { p.settings } returns pampaiSettings
    coEvery { p.current() } answers { pampaiSettings.value }
    coEvery { p.setAlertsAnswer(any()) } answers { pampaiSettings.value = pampaiSettings.value.copy(alertsAnswer = firstArg()) }
    coEvery { p.countAlertsOffer() } answers { pampaiSettings.value = pampaiSettings.value.let { it.copy(alertsOffers = it.alertsOffers + 1) } }
  }

  /** F12.pampai.6d · La richiesta delle notifiche, sullo stesso archivio finto delle impostazioni. */
  val alerts = dev.pampa.pampai.core.assistant.service.AlertsOffer(context, pampaiStore)
  /** Il file di controllo remoto finto: l'avviso in cima alla chat. */
  val remoteStatus = MutableStateFlow(RemoteStatus())
  private val remote = mockk<RemoteSwitches>(relaxed = true).also { r -> every { r.status } returns remoteStatus }

  /** Il lettore degli allegati: le immagini restano coi loro byte (giro 3, N-F). */
  val reader = mockk<dev.pampa.pampai.core.assistant.attachments.AttachmentReader>(relaxed = true).also { r ->
    coEvery { r.shrinkImage(any(), any(), any()) } answers { firstArg() }
  }

  val vm = ChatViewModel(
    context = context,
    conversations = queueRepository ?: conversations,
    memory = memory,
    runtime = queueRuntime ?: runtime,
    engine = engine,
    reader = reader,
    settingsStore = aiSettingsStore,
    keyStore = keyStore,
    catalogs = catalogs,
    pampaiSettings = pampaiStore,
    registryHolder = registryHolder,
    remote = remote,
    savedStateHandle = savedState,
    alerts = alerts,
    todayBriefing = todayBriefing?.let { b -> dagger.Lazy { b } },
  ).also { vm -> queueRuntime?.let { onRealData += it to vm } }

  companion object {
    /** I ViewModel nati su un runtime e un archivio veri: li ferma [stopWork]. */
    private val onRealData = mutableListOf<Pair<AssistantRuntime, ChatViewModel>>()

    /**
     * Da chiamare prima di chiudere l'archivio: ferma i ViewModel e il runtime, e aspetta che abbiano finito davvero. Chi sta
     * ancora leggendo mentre il database si chiude fa cadere la prova che viene dopo, in un'altra classe.
     */
    suspend fun stopWork(runtime: AssistantRuntime) = withContext(NonCancellable) {
      val mine = onRealData.filter { it.first === runtime }.also { onRealData -= it.toSet() }
      mine.forEach { (_, vm) ->
        val job = vm.viewModelScope.coroutineContext[Job] ?: return@forEach
        job.cancel()
        // Il loro lavoro torna sul filo principale, che è questo: va fatto girare.
        val limit = System.nanoTime() + 30_000_000_000L
        while (!job.isCompleted) {
          check(System.nanoTime() < limit) { "Un ViewModel della prova non si è fermato" }
          shadowOf(Looper.getMainLooper()).idle()
          Thread.sleep(1)
        }
      }
      runtime.scope.coroutineContext[Job]?.cancelAndJoin()
    }

    fun conversation(id: Long, temporary: Boolean = false) = Conversation(
      id = id, title = "Conversazione di prova", createdAtMillis = 1L, updatedAtMillis = 1L, lastProvider = null, source = "app",
      pinned = false, loadedGroups = emptyList(), autoTitled = true, temporary = temporary,
    )

    fun question(id: Long, text: String = "Domanda di prova", conversationId: Long = 1L) = Message(
      id = id, conversationId = conversationId, role = MessageRole.USER, text = text, chips = emptyList(),
      status = MessageStatus.DONE, failureKind = null, createdAtMillis = id, mode = AskMode.TEXT,
    )

    fun answer(
      id: Long,
      parentId: Long,
      text: String = "",
      status: MessageStatus = MessageStatus.DONE,
      failureKind: FailureKind? = null,
      conversationId: Long = 1L,
    ) = Message(
      id = id, conversationId = conversationId, role = MessageRole.ASSISTANT, text = text, chips = emptyList(),
      status = status, failureKind = failureKind, createdAtMillis = id, mode = AskMode.TEXT, parentId = parentId,
    )
  }
}

/** Un testo di un'altra app in una chat nuova, qualunque cosa ci fosse nel campo. */
internal fun ChatViewModel.quoteShared(text: String) {
  receiveShare(text, emptyList())
  openIncoming()
}
