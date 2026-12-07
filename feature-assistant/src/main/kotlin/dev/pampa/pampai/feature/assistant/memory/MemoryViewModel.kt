package dev.pampa.pampai.feature.assistant.memory

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.memory.MemoryVaultState
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * ViewModel della pagina «Cosa ricordo di te» (`FluidMemoryPage`).
 *
 * Collega tutte le azioni di `FluidMemoryActions` a [MemoryRepository] (`AiMemoryBook`),
 * espone l'eventuale stato di sola lettura della cassaforte ([vaultProblem]) e pubblica
 * avvisi chiari ([feedback]) per esiti R29/R32 (`OutcomeNotFound`, `OutcomeRefused`, ecc.).
 */
@HiltViewModel
class MemoryViewModel private constructor(
  private val memory: MemoryRepository,
  private val appLabelResolver: (String) -> String?,
  private val onRetryMigration: suspend () -> Unit,
) : ViewModel() {

  @Inject
  constructor(
    memory: MemoryRepository,
    migration: MemoryMigrationStartupStep,
    @ApplicationContext context: Context,
  ) : this(
    memory = memory,
    appLabelResolver = { pkg -> ProfileFieldLabels.appLabel(context, pkg) },
    onRetryMigration = { migration.migrateIfReady() },
  )

  internal constructor(
    memory: MemoryRepository,
    appLabel: (String) -> String? = ProfileFieldLabels::knownAppLabel,
  ) : this(memory, appLabel, {})

  init {
    viewModelScope.launch { memory.ensureOpen() }
  }

  /** `null` finche' la cassaforte non ha risposto: la pagina non dice «vuota» prima di saperlo. */
  val memories: StateFlow<List<AiMemory>?> = memory.observeMemories()
    .survivingDatabaseErrors(emptyList(), "memoria")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  val pending: StateFlow<List<AiMemoryNotice>> = memory.observePending()
    .survivingDatabaseErrors(emptyList(), "memoria-domande")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val exclusions: StateFlow<List<AiMemoryExclusion>> = memory.observeExclusions()
    .survivingDatabaseErrors(emptyList(), "memoria-esclusioni")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  val blockedApps: StateFlow<Set<String>> = memory.observeBlockedApps()
    .survivingDatabaseErrors(emptySet(), "memoria-app")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

  val autoSave: StateFlow<Boolean?> = memory.observeAutoSave()
    .survivingDatabaseErrors(null, "memoria-autosave")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  val vaultProblem: StateFlow<MemoryVaultProblem?> = memory.observeVaultProblem()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), memory.currentVaultProblem())

  private val feedbackFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val feedback: SharedFlow<String> = feedbackFlow.asSharedFlow()

  fun appLabel(packageName: String): String? = appLabelResolver(packageName)

  fun add(text: String) = viewModelScope.launch {
    if (text.isBlank()) return@launch
    if (rejectIfReadOnly()) return@launch
    val outcome = memory.remember(
      proposal = AiMemoryProposal(text),
      source = AiMemorySource.Manual,
      confirmed = true,
    )
    MemoryFeedback.forRememberOutcome(outcome.result)?.let { feedbackFlow.tryEmit(it) }
  }

  fun correct(id: String, text: String) = viewModelScope.launch {
    if (text.isBlank()) return@launch
    if (rejectIfReadOnly()) return@launch
    if (AiMemoryPolicy.looksSecret(text)) {
      feedbackFlow.tryEmit(MemoryFeedback.SECRET_REFUSED)
      return@launch
    }
    memory.correct(id, text)
  }

  fun setPinned(id: String, pinned: Boolean) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.setPinned(id, pinned)
  }

  fun forget(id: String) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.forget(id)
  }

  fun forgetAndExclude(id: String) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.forgetAndExclude(id)
  }

  fun forgetAll() = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.forgetAll()
  }

  fun forgetFromApp(app: String) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.forgetFromApp(app)
  }

  fun setAppBlocked(app: String, blocked: Boolean) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.setAppBlocked(app, blocked)
  }

  fun setAutoSave(on: Boolean) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.setAutoSave(on)
  }

  fun include(exclusion: AiMemoryExclusion) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.includeExclusion(exclusion)
  }

  fun answer(noticeId: String, accept: Boolean) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    val outcome = memory.answer(noticeId, accept)
    MemoryFeedback.forAnswerOutcome(outcome.result)?.let { feedbackFlow.tryEmit(it) }
  }

  fun retryOpenVault() = viewModelScope.launch {
    val state = memory.retryOpen()
    if (state is MemoryVaultState.Ready) {
      onRetryMigration()
    } else if (state is MemoryVaultState.Unreadable) {
      feedbackFlow.tryEmit(state.problem.message)
    }
  }

  private fun rejectIfReadOnly(): Boolean {
    if (memory.currentVaultProblem() != null) {
      feedbackFlow.tryEmit(MemoryFeedback.READ_ONLY)
      return true
    }
    return false
  }
}
