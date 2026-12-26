package dev.pampa.pampai.feature.assistant.session

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.imelink.FluidImeLinkTrust
import dev.pampa.pampai.core.assistant.bridge.ConnectedApp
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.ImageCapability
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.ModelOption
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.runtime.SessionTrack
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.tools.Surface
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager

/**
 * F12.pampai.8a · Il banco delle prove del pop-up: un [SessionController] vero sopra un runtime finto che tiene lo stato,
 * i parziali, il livello e la dettatura (un microfono solo: conta le aperture), e le app collegate.
 */
internal class SessionRig(
  scope: CoroutineScope,
  micGranted: Boolean = true,
  connected: List<ConnectedApp> = emptyList(),
  settings: AiSettings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true)),
) {
  val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
  val partial = MutableStateFlow<String?>(null)
  val micLevel = MutableStateFlow(MicLevel())
  val owner = MutableStateFlow(LiveOwner(Surface.SESSION, null))
  val conversation = MutableStateFlow<Long?>(null)
  val apps = MutableStateFlow(connected)
  val screen = ScreenContextStore()
  val speaking = MutableStateFlow(false)
  val voiceSigns = MutableStateFlow(0L)
  val runtime = mockk<AssistantRuntime>(relaxed = true)
  val conversations = mockk<ConversationsRepository>(relaxed = true)

  /** Quante volte si e' aperto il microfono della dettatura, e con quale incognito l'ultima. */
  var dictations = 0
  var promotions = 0
  var lastIncognito: Boolean? = null
  var stops = 0
  var cancels = 0
  /** N-1: consente di simulare il reset asincrono di `partial` nel runtime vero su `cancelListening`. */
  var clearPartialOnCancel = true
  private var onResult: ((String) -> Unit)? = null
  private var onNoSpeech: (() -> Unit)? = null
  private var onFailure: ((AssistantFailure) -> Unit)? = null
  private var onCancelled: (() -> Unit)? = null

  val paid = ExactModel(ProviderId.OPENROUTER, "fornitore/modello-a-pagamento")
  val free = ExactModel(ProviderId.OPENROUTER, "fornitore/modello-gratuito:free")

  val controller: SessionController

  init {
    val selection = mockk<ModelSelection>(relaxed = true)
    every { selection.state } returns MutableStateFlow(
      ModelPickerState(options = listOf(paid, free).map { ModelOption(it, it.model, ImageCapability.NO) }, last = ModelPolicy(free)),
    )
    every { selection.catalogues } returns MutableStateFlow(
      mapOf(
        ProviderId.OPENROUTER to ModelCatalogue(
          listOf(
            ModelInfo(paid.model, "Modello a pagamento", ModelKind.CHAT, pricePromptPerM = 0.3, priceCompletionPerM = 0.6),
            ModelInfo(free.model, "Modello gratuito", ModelKind.CHAT, free = true),
          ),
          emptyList(),
        ),
      ),
    )
    every { selection.imageChoiceNeeded } returns MutableStateFlow(false)
    every { selection.activeAttempt } returns MutableStateFlow(null)
    every { selection.loaded } returns MutableStateFlow(true)
    every { runtime.sessionState } returns state
    every { runtime.sessionTrack } returns combine(conversation, state) { id, live ->
      SessionTrack(id ?: -2L, 1L, live)
    }.stateIn(scope, SharingStarted.Eagerly, SessionTrack(-2L, 1L, state.value))
    every { runtime.sessionAttempt } returns MutableStateFlow(null)
    every { runtime.liveOwner } returns owner
    every { runtime.sessionConversationId } returns conversation
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.modelSelection } returns selection
    every { runtime.settings } returns flowOf(settings)
    every { runtime.micLevel } returns micLevel
    every { runtime.partialTranscript } returns partial
    every { runtime.sessionConfirmation } returns MutableStateFlow<PendingConfirmation?>(null)
    every { runtime.speaking } returns speaking
    every { runtime.voiceSigns } returns voiceSigns
    every { runtime.sessionBusy } answers { state.value.isBusy }
    every { runtime.sessionGeneration } returns 0L
    every { runtime.submitIfCurrent(any(), any(), any()) } returns true
    every { runtime.startDictation(any(), any(), any(), any(), any(), any(), any()) } answers {
      val now = state.value
      if (now.isBusy && now !is AssistantState.Listening && now != AssistantState.Transcribing) {
        false
      } else {
        dictations += 1
        lastIncognito = thirdArg()
        onResult = arg(3)
        onNoSpeech = arg(4)
        onFailure = arg(5)
        onCancelled = arg(6)
        state.value = AssistantState.Listening(0L)
        true
      }
    }
    every { runtime.promoteListeningToDictation(any(), any(), any(), any(), any()) } answers {
      if (state.value is AssistantState.Listening) {
        promotions += 1
        onResult = arg(1)
        onNoSpeech = arg(2)
        onFailure = arg(3)
        onCancelled = arg(4)
        true
      } else {
        false
      }
    }
    every { runtime.cancelSession() } answers {
      cancels += 1
      val prev = state.value
      if (prev.isBusy) state.value = AssistantState.Cancelled(null, null)
      if (clearPartialOnCancel) partial.value = null
      onCancelled?.invoke()
    }
    every { runtime.stopSessionTurn(any()) } answers { runtime.cancelSession(); true }
    val endListening = {
      cancels += 1
      if (state.value is AssistantState.Listening || state.value == AssistantState.Transcribing) state.value = AssistantState.Idle
      if (clearPartialOnCancel) partial.value = null
    }
    every { runtime.cancelListening(Surface.SESSION) } answers { endListening() }
    every { runtime.takeDictation(Surface.SESSION) } answers { endListening() }
    every { runtime.selectSessionConversation(any()) } answers { conversation.value = firstArg() }
    every { runtime.stopListening() } answers { stops += 1 }
    every { conversations.observeMessages(any()) } returns flowOf(emptyList())
    every { conversations.observeRuns(any()) } returns flowOf(emptyList())
    controller = SessionController(
      runtime, conversations, screen, scope,
      microphoneGranted = { micGranted },
      connectedApps = apps,
    )
  }

  /** La trascrizione finisce: il runtime chiama il richiamo, poi torna a riposo (come `AssistantRuntime.startDictation`). */
  fun finishDictation(text: String) {
    requireNotNull(onResult) { "nessuna dettatura aperta" }(text)
    partial.value = null
    state.value = AssistantState.Idle
  }

  fun noSpeech() {
    requireNotNull(onNoSpeech)()
    state.value = AssistantState.Idle
  }

  companion object {
    fun app(packageName: String, label: String, domain: String, availability: RemoteAvailability = RemoteAvailability.INSTALLED_OK) =
      ConnectedApp(packageName, label, domain, "1.0", availability, toolCount = 3, hint = null)
  }
}

/** La Fluid Keyboard come IME attivo, con la firma Pampa (l'ombra qui sotto), e chi registra cosa le manda l'app. */
internal object PampaKeyboardRig {
  fun activate(context: Context) {
    Settings.Secure.putString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, "${FluidImeLinkTrust.KeyboardPackage}/.FluidKeyboardService")
  }

  fun record(context: Context, into: MutableList<Pair<String, Bundle?>>) {
    shadowOf(context.getSystemService(InputMethodManager::class.java)).setAppPrivateCommandListener { _, action, data -> into += action to data }
  }

  /** Gli stati mandati alla tastiera, in ordine. */
  fun states(sent: List<Pair<String, Bundle?>>): List<String> =
    sent.filter { it.first == "dev.pampa.voice.state" }.map { it.second!!.getString("value")!! }
}

/**
 * `hasSigningCertificate` (Android 9+) passa da `IPackageManager`, che Robolectric non simula: qui la sola Fluid Keyboard
 * ha la firma Pampa. Nient'altro della fiducia cambia (elenco dei pacchetti, IME attivo).
 */
@Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
class PampaSignedKeyboardShadow : ShadowApplicationPackageManager() {
  @Implementation(minSdk = Build.VERSION_CODES.P)
  protected fun hasSigningCertificate(packageName: String, certificate: ByteArray, type: Int): Boolean =
    packageName == FluidImeLinkTrust.KeyboardPackage
}
