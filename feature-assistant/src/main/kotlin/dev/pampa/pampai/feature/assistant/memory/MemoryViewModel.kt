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
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStatus
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
  migrationStatus: Flow<MemoryMigrationStatus>,
  private val labelDispatcher: CoroutineDispatcher,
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
    migrationStatus = migration.status,
    labelDispatcher = Dispatchers.IO,
  )

  internal constructor(
    memory: MemoryRepository,
    appLabel: (String) -> String? = ProfileFieldLabels::knownAppLabel,
    migrationStatus: Flow<MemoryMigrationStatus> = flowOf(MemoryMigrationStatus()),
    labelDispatcher: CoroutineDispatcher = Dispatchers.IO,
  ) : this(memory, appLabel, {}, migrationStatus, labelDispatcher)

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

  /**
   * F12.pampai.3 (C5, Opus P6): perche' i ricordi di prima non sono ancora passati nella cassaforte, se il passaggio
   * e' fermo (avviso di recupero, archivio sospetto, scrittura o verifica fallita). `null` quando e' tutto a posto.
   */
  val migrationBlocked: StateFlow<String?> = migrationStatus
    .map { it.blockedReason?.takeUnless { reason -> reason == MemoryMigrationStartupStep.BLOCKED_UNMAPPED_EXCLUSIONS } }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  /**
   * F12.pampai.3 (C14, Sol P13): i nomi delle app di tutti i pacchetti che la pagina puo' mostrare (ricordi, domande,
   * esclusioni, app bloccate), letti dal `PackageManager` fuori dal filo principale. La pagina li usa come una
   * semplice tabella in memoria: nessuna chiamata al sistema durante la composizione.
   */
  val appLabels: StateFlow<Map<String, String>> = combine(
    memory.observeMemories().survivingDatabaseErrors(emptyList(), "memoria-etichette"),
    memory.observePending().survivingDatabaseErrors(emptyList(), "memoria-etichette-domande"),
    memory.observeExclusions().survivingDatabaseErrors(emptyList(), "memoria-etichette-esclusioni"),
    memory.observeBlockedApps().survivingDatabaseErrors(emptySet(), "memoria-etichette-app"),
  ) { memories, pending, exclusions, blocked ->
    buildSet {
      memories.orEmpty().forEach { m -> m.source.app?.let(::add); m.evidence.forEach { e -> e.app?.let(::add) } }
      pending.forEach { n -> n.source.app?.let(::add) }
      exclusions.forEach { e -> e.app?.let(::add) }
      addAll(blocked)
    }.filter { it.isNotBlank() }.toSet()
  }
    .distinctUntilChanged()
    .scanLabels()
    .flowOn(labelDispatcher)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

  /** I nomi gia' letti restano: un pacchetto nuovo costa una sola lettura del `PackageManager`. */
  private fun Flow<Set<String>>.scanLabels(): Flow<Map<String, String>> {
    val known = HashMap<String, String?>()
    return map { packages ->
      packages.associateWith { pkg -> known.getOrPut(pkg) { runCatching { appLabelResolver(pkg) }.getOrNull() } }
        .mapNotNull { (pkg, label) -> label?.let { pkg to it } }
        .toMap()
    }
  }

  /** Lookup in memoria (C14): mai `PackageManager` qui, che si chiama dalla composizione. */
  fun appLabel(packageName: String): String? = appLabels.value[packageName]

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

  /**
   * «Dimentica l'app» (F12.pampai.3, C12): toglie i ricordi arrivati da quell'app **e** le toglie il permesso di
   * proporne altri, cosi' la stessa app non li ripropone di nascosto al giro dopo. Per rimettere il permesso c'e'
   * l'interruttore dell'app nella stessa pagina ([setAppBlocked]).
   */
  fun forgetFromApp(app: String) = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    memory.forgetFromApp(app)
    memory.setAppBlocked(app, true)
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

  /** «Riprova» sul banner del passaggio fermo per una scrittura o una verifica non riuscita (C5). */
  fun retryMigration() = viewModelScope.launch {
    if (rejectIfReadOnly()) return@launch
    onRetryMigration()
  }

  private fun rejectIfReadOnly(): Boolean {
    if (memory.currentVaultProblem() != null) {
      feedbackFlow.tryEmit(MemoryFeedback.READ_ONLY)
      return true
    }
    return false
  }
}
