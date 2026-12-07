package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryInbox
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Motivo leggibile per cui la cassaforte della memoria non si e' potuta aprire.
 * Non contiene mai il contenuto dei ricordi.
 */
data class MemoryVaultProblem(
  val message: String,
  val detail: String,
)

/** Stato corrente della cassaforte della memoria. */
sealed interface MemoryVaultState {
  /** Non ancora aperta: verra' aperta su IO da DataStartup o alla prima richiesta. */
  data object NotOpened : MemoryVaultState

  /** Cassaforte aperta e pronta, con `AiMemoryBook` e `AiMemoryInbox` collegati. */
  data class Ready(val book: AiMemoryBook, val inbox: AiMemoryInbox) : MemoryVaultState

  /**
   * Cassaforte illeggibile (`AiMemoryBook.open` ha lanciato un'eccezione).
   * Il file non viene mai toccato ne' azzerato; la memoria ripiega in sola lettura su Room.
   */
  data class Unreadable(val problem: MemoryVaultProblem) : MemoryVaultState
}

/**
 * Gestore unico e pigro della cassaforte della memoria (`AiMemoryBook`).
 *
 * - Costruzione leggera (nessun I/O sul filo principale, compatibile con `DataStartupWiringTest`).
 * - Apre `AiMemoryBook.open(context, config)` una sola volta su IO dentro un `Mutex`.
 * - Se `open` fallisce, non scrive ne' cancella nulla: espone [MemoryVaultState.Unreadable] cosi'
 *   la UI avvisa l'utente e `MemoryRepository` ripiega in sola lettura sui ricordi non dimenticati di Room.
 */
@Singleton
class MemoryVault internal constructor(
  private val opener: suspend () -> AiMemoryBook,
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

  @Inject
  constructor(
    @ApplicationContext context: Context,
    config: AiMemoryConfig,
  ) : this(
    opener = { AiMemoryBook.open(context, config) },
    dispatcher = Dispatchers.IO,
  )

  private val mutex = Mutex()
  private val stateFlow = MutableStateFlow<MemoryVaultState>(MemoryVaultState.NotOpened)
  private val problemState = MutableStateFlow<MemoryVaultProblem?>(null)

  val state: StateFlow<MemoryVaultState> = stateFlow.asStateFlow()

  val problemFlow: StateFlow<MemoryVaultProblem?> = problemState.asStateFlow()

  val book: AiMemoryBook? get() = (stateFlow.value as? MemoryVaultState.Ready)?.book

  val inbox: AiMemoryInbox? get() = (stateFlow.value as? MemoryVaultState.Ready)?.inbox

  val problem: MemoryVaultProblem? get() = problemState.value

  /** Apre la cassaforte una sola volta su IO; se gia' aperta o gia' rilevata illeggibile, restituisce lo stato. */
  suspend fun ensureOpen(): MemoryVaultState {
    val current = stateFlow.value
    if (current !is MemoryVaultState.NotOpened) return current
    return openLocked(retryIfUnreadable = false)
  }

  /** Riprova l'apertura su IO anche se in precedenza risultava illeggibile. Non scrive ne' azzera mai il file. */
  suspend fun retryOpen(): MemoryVaultState {
    val current = stateFlow.value
    if (current is MemoryVaultState.Ready) return current
    return openLocked(retryIfUnreadable = true)
  }

  /** Restituisce l'inbox collegata allo stesso [AiMemoryBook], aprendo la cassaforte su IO se serve. */
  suspend fun requireInbox(): AiMemoryInbox? = (ensureOpen() as? MemoryVaultState.Ready)?.inbox

  private suspend fun openLocked(retryIfUnreadable: Boolean): MemoryVaultState = withContext(dispatcher) {
    mutex.withLock {
      val current = stateFlow.value
      if (current is MemoryVaultState.Ready) return@withLock current
      if (current is MemoryVaultState.Unreadable && !retryIfUnreadable) return@withLock current
      try {
        val opened = opener()
        val ready = MemoryVaultState.Ready(opened, AiMemoryInbox(opened))
        problemState.value = null
        stateFlow.value = ready
        ready
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        val problem = MemoryVaultProblem(
          message = UNREADABLE_MESSAGE,
          detail = e.message?.take(200) ?: e::class.java.simpleName,
        )
        val unreadable = MemoryVaultState.Unreadable(problem)
        problemState.value = problem
        stateFlow.value = unreadable
        unreadable
      }
    }
  }

  companion object {
    const val UNREADABLE_MESSAGE =
      "Non riesco a leggere la cassaforte della memoria. Nessun dato è stato cancellato o azzerato: puoi leggere i ricordi di prima in sola lettura finché il problema non si risolve."
  }
}

/**
 * Aggancio pronto per il ponte fra app (F12.pampai.4a1): apre la cassaforte su IO e delega all'[AiMemoryInbox]
 * collegato allo stesso [AiMemoryBook]. Se la cassaforte e' illeggibile, rifiuta senza scrivere nulla.
 */
@Singleton
class MemoryInboxHandle @Inject constructor(private val vault: MemoryVault) {
  suspend fun inbox(): AiMemoryInbox? = vault.requireInbox()

  suspend fun handle(method: String, json: String, caller: AiMemoryCaller): String {
    val inbox = vault.requireInbox()
      ?: return AiMemoryProposalResult(AiMemoryProposalResult.OutcomeNotAllowed).toJson()
    return inbox.handle(method, json, caller)
  }
}
