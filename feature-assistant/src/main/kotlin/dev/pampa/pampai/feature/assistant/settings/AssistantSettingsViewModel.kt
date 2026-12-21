package dev.pampa.pampai.feature.assistant.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.pampa.pampai.core.assistant.assist.foto.PhotoEditSettings
import dev.pampa.pampai.core.assistant.assist.foto.PhotoSettingsRuntimeStatus
import dev.pampa.pampai.core.assistant.assist.transcribe.BillingSelection
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionBilling
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.keys.applyModelStyle
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.OpenRouterKeyInfo
import dev.antigravity.fluidengine.ai.provider.OpenRouterDataPolicy
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.ModelStyleEdits
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.TODAY_SECTIONS
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.settings.SttMode
import dev.pampa.pampai.core.assistant.settings.TtsEngine
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

data class AssistantSettingsUiState(
  val settings: AiSettings = AiSettings(),
  val keys: Map<ProviderId, KeyState> = emptyMap(),
  val catalogues: Map<ProviderId, ModelCatalogue> = emptyMap(),
  val keyInfo: Map<ProviderId, OpenRouterKeyInfo> = emptyMap(),
  val recent: List<AiRequestLog> = emptyList(),
  val pampai: PampaiSettings = PampaiSettings(),
  val engine: EngineSettings = EngineSettings(),
  val photoStatus: PhotoSettingsRuntimeStatus = PhotoSettingsRuntimeStatus(),
) {
  val verified: Set<ProviderId> get() = keys.filterValues { it.verified }.keys
  val enabled: Boolean get() = settings.enabled && verified.isNotEmpty()
}

/**
 * Le impostazioni di Aria: le chiavi, l'ordine dei provider, i modelli per livello, le
 * preferenze, la voce, l'aspetto. Tutto passa dagli store (dell'engine e di PampAI); il ViewModel
 * li unisce in uno stato solo e traduce i tocchi in scritture.
 */
@HiltViewModel
class AssistantSettingsViewModel @Inject constructor(
  private val settingsStore: AiSettingsStore,
  private val keyStore: AiKeyStore,
  private val verifier: AiKeyVerifier,
  private val catalogs: ModelCatalogStore,
  private val diagnostics: AiDiagnosticsLog,
  private val pampaiStore: PampaiSettingsStore,
  registryHolder: RegistryHolder,
  private val remoteCatalogs: RemoteCatalogs,
  private val engineStore: EngineSettingsStore,
  private val modelApprovals: dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeModelApprovals? = null,
  private val billing: TranscriptionBilling? = null,
  private val photoSettings: PhotoEditSettings? = null,
) : ViewModel() {

  private val core = combine(settingsStore.settings, keyStore.states, catalogs.catalogues, verifier.keyInfo) { settings, keys, catalogues, info ->
    AssistantSettingsUiState(settings = settings, keys = keys, catalogues = catalogues, keyInfo = info)
  }

  private val photoStatusFlow: Flow<PhotoSettingsRuntimeStatus> =
    photoSettings?.observeSettingsStatus(pampaiStore.settings.map { it.photoEdit }.distinctUntilChanged())
      ?.survivingDatabaseErrors(PhotoSettingsRuntimeStatus(), "impostazioni-foto")
      ?: flowOf(PhotoSettingsRuntimeStatus())

  val state: StateFlow<AssistantSettingsUiState> = combine(core, diagnostics.entries, pampaiStore.settings, engineStore.settings, photoStatusFlow) { base, recent, pampai, engine, photoStatus ->
    base.copy(recent = recent, pampai = pampai, engine = engine, photoStatus = photoStatus)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantSettingsUiState())

  init {
    // I cataloghi si leggono dal disco all'apertura e si rinfrescano se vecchi di un giorno.
    viewModelScope.launch {
      keyStore.currentStates().filterValues { it.verified }.keys.forEach { provider ->
        launch { runCatching { verifier.refreshIfStale(provider) } }
      }
    }
  }

  fun setEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setEnabled(enabled) }

  /** Il consenso e l'accensione insieme: e' la pagina di consenso a chiamarlo. */
  /**
   * Consenso e accensione, insieme e fino in fondo. La pagina del consenso si chiude subito dopo il
   * tocco, e con lei questo ViewModel: le due scritture giravano nel suo scope e la seconda veniva
   * cancellata a meta' — consenso salvato, Aria ancora spenta, e "Aria e' spenta" in chat subito
   * dopo averla accesa. Chi chiude la pagina aspetta il [Job].
   */
  fun acceptConsentAndEnable(): Job = viewModelScope.launch {
    withContext(NonCancellable) {
      settingsStore.setConsentAccepted(System.currentTimeMillis())
      settingsStore.setEnabled(true)
    }
  }

  /** Serializza le scritture di stile e dei modelli (C7): due tocchi ravvicinati non intrecciano i 5 DataStore.edit. */
  private val styleLock = Mutex()
  private val styleGeneration = AtomicLong(0L)

  /** Ultimo lavoro di scrittura dello stile, esposto per l'attesa deterministica nelle prove. */
  internal var lastStyleJob: Job? = null
    private set

  suspend fun saveAndVerify(provider: ProviderId, key: String?): VerifyResult {
    val statesBefore = KeyStoreWriteLock.mutex.withLock {
      val before = keyStore.currentStates()
      if (!key.isNullOrBlank()) keyStore.set(provider, key)
      before
    }
    if (!key.isNullOrBlank() && AiKeyBilling.applies(provider)) {
      try {
        billing?.current(provider)
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (_: Exception) {
        // La prossima lettura della chiave riallinea Room. La verifica può continuare.
      }
    }
    val wasVerified = statesBefore[provider]?.verified == true
    val verifiedBefore = statesBefore.filterValues { it.verified }.keys
    val result = verifier.verify(provider)
    // PA-05 / C7: una chiave NUOVA (prima non verificata) dopo che la persona ha scelto uno stile prende i modelli di
    // quello stile, a meno che i servizi gia' verificati non siano in «Su misura». Riverificare una chiave gia'
    // configurata non sovrascrive mai i modelli scelti dall'utente.
    if (result is VerifyResult.Ok && !wasVerified) {
      styleLock.withLock {
        val current = settingsStore.current()
        val choice = current.modelStyle
        if (choice.chosen) {
          val customBefore = verifiedBefore.any { other ->
            val cat = catalogs.catalogues.value[other] ?: catalogs.load(other)
            cat != null && AiModelStyles.current(current, other, cat) == null
          }
          if (!customBefore) {
            val pampai = pampaiStore.current()
            val keepExplicit = pampai.thinkingChoice == dev.pampa.pampai.core.assistant.settings.ThinkingChoice.EXPLICIT ||
              (pampai.thinkingChoice == null && !pampai.thinkingAuto)
            // La verifica non cambia la scelta. Dopo la lettura dei cataloghi si applica quella corrente.
            ModelStyleEdits.update(settingsStore, write = { latest ->
              if (latest.chosen) {
                settingsStore.applyModelStyle(latest, mapOf(provider to result.catalogue), listOf(provider))
                // PA-12 (NB-05/N3): non cancellare un livello di ragionamento esplicito.
                if (keepExplicit) settingsStore.setThinking(current.thinking)
              }
            }) { it }
          }
        }
      }
    }
    return result
  }

  /**
   * PA-05: uno stile toccato nelle impostazioni (Veloce, Bilanciata, Accurata, o un interruttore della scelta con uno stile):
   * i modelli di ogni servizio verificato, il ragionamento e la scelta, scritti dall'engine. Serializzato con [styleLock]
   * e scartato se nel frattempo e' arrivata una scelta piu' recente ([styleGeneration]).
   */
  fun applyModelStyle(choice: AiModelStyleChoice): Job {
    val gen = styleGeneration.incrementAndGet()
    return viewModelScope.launch {
      styleLock.withLock {
        if (gen != styleGeneration.get()) return@withLock
        applyModelStyleNow(choice, settingsStore, keyStore, catalogs, pampaiStore) { gen == styleGeneration.get() }
      }
    }.also { lastStyleJob = it }
  }

  /** PA-05: la scelta salvata senza toccare i modelli (un modello scelto a mano, un interruttore in «Su misura»). */
  fun saveModelStyle(choice: AiModelStyleChoice): Job {
    val gen = styleGeneration.incrementAndGet()
    return viewModelScope.launch {
      styleLock.withLock {
        if (gen != styleGeneration.get()) return@withLock
        val pampai = pampaiStore.current()
        val wasChosen = ModelStyleEdits.update(settingsStore) { choice }.chosen
        // N3: scegliere un modello a mano («Su misura») senza aver mai scelto uno stile lascia l'euristica automatica attiva.
        if (!wasChosen && choice.chosen && pampai.thinkingChoice == null && pampai.thinkingAuto) {
          pampaiStore.setThinkingAuto(true)
        }
      }
    }.also { lastStyleJob = it }
  }

  fun removeKey(provider: ProviderId) = viewModelScope.launch {
    KeyStoreWriteLock.mutex.withLock { keyStore.set(provider, null) }
  }

  suspend fun billingFor(id: ProviderId) = billing?.current(id)

  suspend fun setBilling(shown: BillingSelection, answer: AiKeyBilling) = billing?.set(shown, answer) == true

  /**
   * F12.pampai.27a · Salva insieme la fatturazione della chiave e (se salvata e richiesta) la scelta del modello foto
   * su [viewModelScope] dentro [NonCancellable]: premere Indietro o ruotare subito dopo il tocco non spezza le due
   * scritture (analogo a [acceptConsentAndEnable]).
   */
  suspend fun setBillingAndPhotoEditModel(
    shown: BillingSelection,
    answer: AiKeyBilling,
    modelIfSelected: String? = null,
  ): Boolean = viewModelScope.async {
    withContext(NonCancellable) {
      val ok = try {
        billing?.set(shown, answer) == true
      } catch (_: Exception) {
        false
      }
      if (ok && modelIfSelected != null) {
        pampaiStore.setPhotoEditModel(shown.provider, modelIfSelected)
      }
      ok
    }
  }.await()

  fun setChatOrder(order: List<ProviderId>) = viewModelScope.launch { settingsStore.setChatOrder(order) }
  fun setSttOrder(order: List<ProviderId>) = viewModelScope.launch { settingsStore.setSttOrder(order) }

  fun setModel(provider: ProviderId, tier: ModelTier, model: String?) = viewModelScope.launch {
    styleLock.withLock { settingsStore.setModel(provider, tier, model) }
  }
  fun setSttModel(provider: ProviderId, model: String?) = viewModelScope.launch {
    KeyStoreWriteLock.mutex.withLock {
      if (settingsStore.current().sttModels[provider] != model) {
        modelApprovals?.clearService(provider)
        settingsStore.setSttModel(provider, model)
      }
    }
  }
  fun setOpenRouterFallbacks(models: List<String>) = viewModelScope.launch { settingsStore.setOpenRouterFallbacks(models) }
  fun setOpenRouterDataPolicy(policy: OpenRouterDataPolicy) = viewModelScope.launch { settingsStore.setOpenRouterDataPolicy(policy) }

  /** PA-12: un livello scelto a mano e' una scelta esplicita: vale sopra lo stile e l'euristica finche' non si cambia. */
  fun setThinking(level: ThinkingLevel) = viewModelScope.launch {
    styleLock.withLock {
      settingsStore.setThinking(level)
      pampaiStore.markThinkingExplicit()
    }
  }
  fun setSpeakReplies(speak: Boolean) = viewModelScope.launch { settingsStore.setSpeakReplies(speak) }
  fun setActionsEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setActionsEnabled(enabled) }

  fun refreshCatalogue(provider: ProviderId) = viewModelScope.launch { runCatching { verifier.refreshIfStale(provider, force = true) } }

  // Voce.
  /**
   * I tool con conferma che si possono fidare: nome e descrizione. Segue il catalogo: le app
   * collegate si montano dopo l'avvio, e una lista letta una volta sola non le vedeva mai.
   */
  val trustable: StateFlow<List<Pair<String, String>>> = registryHolder.catalog
    .map { catalog ->
      catalog.registry.tools
        .filter { it.needsConfirmation && PampaiConfirmationGate.canTrust(it.name) }
        .map { it.name to it.description }
        .sortedBy { it.first }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val connected = remoteCatalogs.state
  val connectedRefreshing = remoteCatalogs.isRefreshing
  fun refreshConnected() = remoteCatalogs.refreshAsync()

  fun setTrusted(tool: String, trusted: Boolean) = viewModelScope.launch { pampaiStore.setTrusted(tool, trusted) }

  /** F12.pampai.6d · Un rifiuto dato da qui vale anche per la riga in chat: PampAI non lo richiede più da sola. */
  fun onAlertsDenied() {
    viewModelScope.launch { pampaiStore.setAlertsAnswer(AlertsAnswer.Denied) }
  }

  fun setSttMode(mode: SttMode) = viewModelScope.launch { pampaiStore.setSttMode(mode) }
  fun setStartInText(enabled: Boolean) = viewModelScope.launch { pampaiStore.setStartInText(enabled) }
  fun setThinkingAuto(auto: Boolean) = viewModelScope.launch { styleLock.withLock { pampaiStore.setThinkingAuto(auto) } }
  fun setFailoverEnabled(enabled: Boolean) = viewModelScope.launch { pampaiStore.setFailoverEnabled(enabled) }

  /** F12.pampai.6b1 (DC-1b) · «Vibrazione mentre scrive». */
  fun setTypingHaptics(choice: dev.pampa.pampai.core.assistant.settings.TypingHaptics) = viewModelScope.launch { pampaiStore.setTypingHaptics(choice) }
  fun setQuickCommands(enabled: Boolean) = viewModelScope.launch { pampaiStore.setQuickCommands(enabled) }

  /** F12.pampai.6b3 (§ 3.7) · «Suggerimenti dopo la risposta». */
  fun setFollowUps(enabled: Boolean) = viewModelScope.launch { pampaiStore.setFollowUps(enabled) }

  /** F12.pampai.7b · Serializza le scritture degli interruttori di «Oggi». */
  private val todayLock = Mutex()

  /** F12.pampai.7b · Accende o spegne una sezione di «Oggi» (solo fra [TODAY_SECTIONS]). */
  fun setTodaySection(section: String, enabled: Boolean): Job = viewModelScope.launch {
    if (section !in TODAY_SECTIONS) return@launch
    todayLock.withLock {
      val current = pampaiStore.current().todaySections
      val next = if (enabled) current + section else current - section
      if (next != current) pampaiStore.setTodaySections(next)
    }
  }
  fun setTtsEngine(engine: TtsEngine) = viewModelScope.launch { pampaiStore.setTtsEngine(engine) }
  fun setOnboardingDone() = viewModelScope.launch { pampaiStore.setOnboardingDone(true) }

  /** F12.pampai.27a · Scelta manuale del modello unico per la modifica delle foto delle altre app. */
  fun setPhotoEditModel(provider: ProviderId, model: String) = viewModelScope.launch {
    pampaiStore.setPhotoEditModel(provider, model)
  }

  fun clearPhotoEditModel() = viewModelScope.launch {
    pampaiStore.clearPhotoEditModel()
  }

  /** Aspetto: la sezione dell'engine passa le [EngineSettings] intere e nuove, e il tema, che le osserva, fa il resto. */
  fun setEngineSettings(next: EngineSettings) = viewModelScope.launch { engineStore.update { next } }
}
