package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
)

/**
 * ViewModel di «App che usano PampAI» (F12.pampai.4a2 § B):
 * unisce le app della policy (e varianti `.debug` su build di prova), i consensi dell'ospite, la cronologia
 * «Dalle app» e i blocchi memoria. Ogni cambio passa da [AiAssistHost], [MemoryRepository] o
 * [AssistRevocationCoordinator].
 */
@HiltViewModel
class AssistAppsViewModel internal constructor(
  context: Context,
  private val hostProvider: () -> AiAssistHost,
  private val historyStore: AssistHistoryStore,
  private val memoryRepository: MemoryRepository,
  private val revocations: AssistRevocationCoordinator,
  private val variant: PampaiVariant,
) : ViewModel() {

  @Inject constructor(
    @ApplicationContext context: Context,
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    memoryRepository: MemoryRepository,
    revocations: AssistRevocationCoordinator,
    variant: PampaiVariant,
  ) : this(context, { hosting.host }, historyStore, memoryRepository, revocations, variant)

  private val metaCache = AppMetaCache(context, hostProvider().policy)
  private val revision = MutableStateFlow(0)
  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError

  private val host: AiAssistHost get() = hostProvider()

  fun clearActionError() {
    _actionError.value = null
  }

  fun refresh() {}

  init {
    viewModelScope.launch { memoryRepository.ensureOpen() }
  }

  val apps: StateFlow<List<AssistAppItem>> = combine(
    revision,
    historyStore.observeAll().survivingDatabaseErrors(emptyList(), "assist-apps-history"),
    memoryRepository.observeBlockedApps().survivingDatabaseErrors(emptySet(), "assist-apps-memory"),
  ) { _, entries, blockedMemoryApps ->
    val policy = host.policy
    val historyByApp = entries.groupBy { it.app }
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

    packages.map { pkg ->
      val fallbackName = historyByApp[pkg]?.firstOrNull()?.appName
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
        memoryProposalAllowed = pkg !in blockedMemoryApps,
        historyCount = historyByApp[pkg]?.size ?: 0,
      )
    }.sortedWith(
      compareByDescending<AssistAppItem> { it.appConsent == AiAssistConsentState.Allowed || it.historyCount > 0 }
        .thenByDescending { it.installed }
        .thenBy { it.label.lowercase() },
    )
  }
    .flowOn(Dispatchers.IO)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  fun setAppConsent(packageName: String, consent: AiAssistConsentState) {
    host.setAppConsent(packageName, consent)
    bump()
  }

  fun setBlocked(packageName: String, blocked: Boolean) {
    host.setBlocked(packageName, blocked)
    bump()
  }

  fun setPageConsent(packageName: String, consent: AiAssistConsentState) {
    host.setPageConsent(packageName, consent)
    bump()
  }

  fun setFileConsent(packageName: String, consent: AiAssistConsentState) {
    host.setFileConsent(packageName, consent)
    bump()
  }

  fun setMemoryProposalAllowed(packageName: String, allowed: Boolean) {
    viewModelScope.launch {
      memoryRepository.setAppBlocked(packageName, !allowed)
      bump()
    }
  }

  fun clearHistory(packageName: String) {
    viewModelScope.launch {
      revocations.clearAppHistory(packageName)
      bump()
    }
  }

  fun forgetMemories(packageName: String) {
    viewModelScope.launch {
      revocations.forgetAppMemories(packageName)
      bump()
    }
  }

  fun forgetApp(packageName: String) {
    viewModelScope.launch {
      revocations.forgetApp(packageName)
      bump()
    }
  }

  private fun bump() {
    revision.update { it + 1 }
  }
}
