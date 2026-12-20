package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.pampa.pampai.core.assistant.assist.transcribe.ModelApproval
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSettings
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.ConsentChoiceException
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.foto.PhotoAppState
import dev.pampa.pampai.core.assistant.assist.foto.PhotoEditSettings
import dev.pampa.pampai.core.assistant.assist.foto.PhotoModelApproval
import dev.pampa.pampai.core.assistant.assist.foto.RegoleFoto
import dev.pampa.pampai.core.assistant.assist.requireSaved
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Stato di un'app nella pagina «App che usano PampAI». */
data class AssistAppItem(
  val packageName: String,
  val label: String,
  val icon: ImageBitmap? = null,
  val installed: Boolean = false,
  val appConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val pageConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val fileConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val supportsPage: Boolean = false,
  val supportsFile: Boolean = false,
  val fileHostReady: Boolean = false,
  val memoryProposalAllowed: Boolean = true,
  val memoryAvailable: Boolean = true,
  val historyCount: Int = 0,
  val approvals: List<ModelApproval> = emptyList(),
  val correction: AiAssistConsentState? = null,
  val imageEdit: AiAssistConsentState? = null,
  val imageEditPerDay: Int = RegoleFoto.PER_GIORNO,
  val photoApprovals: List<PhotoModelApproval> = emptyList(),
  val isKeyboard: Boolean = false,
)

/**
 * ViewModel di «App che usano PampAI» (F12.pampai.4a2 § B, K6/K7/K9):
 * - osserva live le `SharedPreferences` dei consensi (`PampaiAssistHosting.CONSENTS`) + `refresh()` su `ON_RESUME`;
 * - usa la query aggregata `COUNT(*) GROUP BY app` di `AssistHistoryStore.observeAppCounts()` senza caricare testi;
 * - osserva `memoryRepository.observeVaultProblem()` disabilitando il toggle memoria se il vault e' illeggibile;
 * - sbloccare un'app la riporta a `NotAsked` (mai `Allowed`, K7);
 * - gestisce sempre le eccezioni delle azioni utente esponendo [actionError] senza mai far crashare l'app (K6).
 */
@HiltViewModel
class AssistAppsViewModel internal constructor(
  context: Context,
  private val hostProvider: () -> AiAssistHost,
  private val historyStore: AssistHistoryStore,
  private val memoryRepository: MemoryRepository,
  private val revocations: AssistRevocationCoordinator,
  private val variant: PampaiVariant,
  private val transcription: TranscriptionSettings? = null,
  private val photoSettings: PhotoEditSettings? = null,
) : ViewModel() {

  @Inject constructor(
    @ApplicationContext context: Context,
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    memoryRepository: MemoryRepository,
    revocations: AssistRevocationCoordinator,
    variant: PampaiVariant,
    transcription: TranscriptionSettings,
    photoSettings: PhotoEditSettings,
  ) : this(context, { hosting.host }, historyStore, memoryRepository, revocations, variant, transcription, photoSettings)

  private val metaCache = AppMetaCache(context, hostProvider().policy)
  private val consentPrefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE)
  private val revision = MutableStateFlow(0)
  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val consentListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> bump() }

  private val host: AiAssistHost get() = hostProvider()

  init {
    consentPrefs.registerOnSharedPreferenceChangeListener(consentListener)
    viewModelScope.launch {
      runCatching { memoryRepository.ensureOpen() }
    }
  }

  override fun onCleared() {
    consentPrefs.unregisterOnSharedPreferenceChangeListener(consentListener)
    super.onCleared()
  }

  fun refresh() {
    bump()
  }

  fun clearActionError() {
    _actionError.value = null
  }

  private val modelStates = combine(
    transcription?.approvalChanges()?.survivingDatabaseErrors(emptyList(), "assist-models")
      ?: kotlinx.coroutines.flow.flowOf(emptyList()),
    photoSettings?.observeAppState()?.survivingDatabaseErrors(PhotoAppState(), "assist-photo-models")
      ?: kotlinx.coroutines.flow.flowOf(PhotoAppState()),
  ) { approvals, photoState -> approvals to photoState }

  val apps: StateFlow<List<AssistAppItem>> = combine(
    revision,
    historyStore.observeAppCounts().survivingDatabaseErrors(emptyList(), "assist-apps-history"),
    memoryRepository.observeBlockedApps().survivingDatabaseErrors(emptySet(), "assist-apps-memory"),
    memoryRepository.observeVaultProblem().survivingDatabaseErrors(null, "assist-apps-vault"),
    modelStates,
  ) { _, counts, blockedMemoryApps, vaultProblem, (approvals, photoState) ->
    val memoryAvailable = vaultProblem == null
    val policy = host.policy
    val historyByApp = counts.associateBy { it.app }
    val packages = linkedSetOf<String>()
    packages.addAll(policy.apps.keys)
    if (variant.testBuild) {
      policy.apps.keys.forEach { base ->
        val debugPkg = "$base.debug"
        if (metaCache.isInstalled(debugPkg)) packages.add(debugPkg)
      }
    }
    packages.addAll(host.consents.known())
    packages.addAll(historyByApp.keys)
    packages.addAll(blockedMemoryApps)
    packages.addAll(approvals.map { it.pkg })
    packages.addAll(photoState.approvals.map { it.pkg })
    packages.addAll(photoState.perDayByApp.keys)

    packages.map { pkg ->
      val fallbackName = historyByApp[pkg]?.appName
      val meta = metaCache.resolve(pkg, fallbackName)
      AssistAppItem(
        packageName = pkg,
        label = meta.label,
        icon = meta.icon,
        installed = meta.installed,
        appConsent = host.consents.appConsent(pkg),
        pageConsent = host.consents.pageConsent(pkg),
        fileConsent = host.consents.fileConsent(pkg),
        supportsPage = policy.allows(pkg, AiAssistPolicy.ScopePage),
        supportsFile = policy.allows(pkg, AiAssistPolicy.ScopeFile),
        fileHostReady = host.files != null,
        memoryProposalAllowed = memoryAvailable && pkg !in blockedMemoryApps,
        memoryAvailable = memoryAvailable,
        historyCount = historyByApp[pkg]?.count ?: 0,
        approvals = approvals.filter { it.pkg == pkg },
        correction = if (policy.allows(pkg, AiAssistPolicy.ScopeCorrect) && host.parts.any { it is AiAssistCorrectHost })
          host.consents.needConsent(pkg, AiAssistError.NeedsCorrect) else null,
        imageEdit = if (policy.allows(pkg, AiAssistPolicy.ScopeImageEdit))
          host.consents.needConsent(pkg, AiAssistError.NeedsImageEdit) else null,
        imageEditPerDay = photoState.perDayByApp[pkg] ?: RegoleFoto.PER_GIORNO,
        photoApprovals = photoState.approvals.filter { it.pkg == pkg },
        isKeyboard = NotificheFoto.eTastiera(pkg),
      )
    }.sortedWith(
      compareByDescending<AssistAppItem> { it.appConsent == AiAssistConsentState.Allowed || it.historyCount > 0 }
        .thenByDescending { it.installed }
        .thenBy { it.label.lowercase() },
    )
  }
    .flowOn(Dispatchers.IO)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  suspend fun revocationWarning(pkg: String): String? = try {
    revocations.warning(pkg)
  } catch (_: Exception) {
    "Non è possibile leggere la spesa. La revoca annulla anche le trascrizioni in corso."
  }

  suspend fun photoRevocationWarning(pkg: String): String? = try {
    revocations.photoWarning(pkg)
  } catch (_: Exception) {
    NotificheFoto.AVVISO_REVOCA
  }

  fun setImageEditConsent(pkg: String, consent: AiAssistConsentState) {
    runAsyncAction("Non sono riuscito ad aggiornare il permesso per la modifica delle foto") {
      revocations.changeImageEditConsent(pkg, consent)
    }
  }

  fun setImageEditPerDay(pkg: String, perDay: Int) {
    runAsyncAction("Non sono riuscito a salvare il limite giornaliero delle foto") {
      requireNotNull(photoSettings).setPerDay(pkg, perDay)
    }
  }

  fun revokePhotoApproval(approval: PhotoModelApproval) {
    runAsyncAction("Non sono riuscito a revocare il permesso per il modello foto") {
      requireNotNull(photoSettings).revokeApproval(approval)
    }
  }

  fun setAppConsent(packageName: String, consent: AiAssistConsentState) {
    runAsyncAction("Non sono riuscito ad aggiornare il permesso dell'app") {
      revocations.changeAppConsent(packageName, consent)
    }
  }

  fun setBlocked(packageName: String, blocked: Boolean) {
    // K7: sbloccare riporta a «Da chiedere», mai ad Allowed.
    setAppConsent(packageName, if (blocked) AiAssistConsentState.Denied else AiAssistConsentState.NotAsked)
  }

  fun setPageConsent(packageName: String, consent: AiAssistConsentState) {
    runSyncAction("Non sono riuscito ad aggiornare il permesso per la pagina") {
      host.setPageConsent(packageName, consent)
      if (consent != AiAssistConsentState.Allowed) historyStore.discardTimings(packageName)
    }
  }

  fun setFileConsent(packageName: String, consent: AiAssistConsentState) {
    runSyncAction("Non sono riuscito ad aggiornare il permesso per i file") {
      host.setFileConsent(packageName, consent)
    }
  }

  fun revokeApproval(approval: ModelApproval) {
    runAsyncAction("Non sono riuscito a revocare la scelta del prezzo") {
      requireNotNull(transcription).revoke(approval)
    }
  }

  fun setCorrection(pkg: String, consent: AiAssistConsentState) {
    runAsyncAction("Non sono riuscito ad aggiornare il permesso per la correzione") {
      kotlinx.coroutines.withContext(Dispatchers.IO) {
        host.setNeedConsent(pkg, AiAssistError.NeedsCorrect, consent).requireSaved()
      }
    }
  }

  fun setMemoryProposalAllowed(packageName: String, allowed: Boolean) {
    runAsyncAction("Non sono riuscito ad aggiornare il permesso memoria") {
      memoryRepository.setAppBlocked(packageName, !allowed)
    }
  }

  fun clearHistory(packageName: String) {
    runAsyncAction("Non sono riuscito a togliere la cronologia dell'app") {
      revocations.clearAppHistory(packageName)
    }
  }

  fun forgetMemories(packageName: String) {
    runAsyncAction("Non sono riuscito a togliere i ricordi dell'app") {
      revocations.forgetAppMemories(packageName)
    }
  }

  fun forgetApp(packageName: String) {
    runAsyncAction("Alcuni passi di «Dimentica l'app» non sono riusciti") {
      revocations.forgetApp(packageName)
    }
  }

  private fun runSyncAction(fallbackMessage: String, block: () -> Unit) {
    _actionError.value = null
    try {
      block()
    } catch (e: Throwable) {
      _actionError.value = "$fallbackMessage (${e::class.java.simpleName})."
    } finally {
      bump()
    }
  }

  private fun runAsyncAction(fallbackMessage: String, block: suspend () -> Unit) {
    viewModelScope.launch {
      _actionError.value = null
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: ConsentChoiceException) {
        _actionError.value = e.userMessage
      } catch (e: Throwable) {
        _actionError.value = "$fallbackMessage (${e::class.java.simpleName})."
      } finally {
        bump()
      }
    }
  }

  private fun bump() {
    revision.update { it + 1 }
  }
}
