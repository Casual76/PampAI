package dev.pampa.pampai.core.assistant.usage

import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.DurableDao
import dev.pampa.pampai.core.assistant.runtime.RuntimeAttemptBounds
import dev.pampa.pampai.core.assistant.runtime.RuntimeAttemptPolicy
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Stato del tetto giornaliero di richieste (AI-06):
 * - [None]: nessun tetto configurato;
 * - [Ok]: sotto l'80%;
 * - [Warning80]: dall'80% al 99% (avviso Warning in Consumi);
 * - [Blocked100]: al 100% o oltre (blocco duro prima del trasporto per chat e app esterne).
 */
sealed interface SpendCapStatus {
  data object None : SpendCapStatus
  data class Ok(val used: Int, val cap: Int, val percent: Int) : SpendCapStatus
  data class Warning80(val used: Int, val cap: Int, val percent: Int) : SpendCapStatus
  data class Blocked100(val used: Int, val cap: Int) : SpendCapStatus {
    val percent: Int get() = 100
  }
}

/**
 * F12.pampai.4a2 · Coordinatore del tetto giornaliero di spesa/richieste (AI-06):
 * sincronizza `PampaiSettingsStore.spendCapDailyRequests` con una finestra globale reale in `BudgetLedger`
 * (`BudgetCap(id = SPEND_CAP_ID)`), cosi' `RuntimeBudgetCoordinator` applica il blocco duro al 100% **prima della rete**
 * sia per la chat di PampAI sia per tutte le domande delle app esterne (foreground e background).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SpendCapCoordinator internal constructor(
  private val settings: PampaiSettingsStore,
  private val budgets: RuntimeBudgetCoordinator,
  private val durableDao: () -> DurableDao,
  private val zone: ZoneId = ZoneId.systemDefault(),
  private val clock: () -> Long = System::currentTimeMillis,
) {
  @Inject constructor(
    settings: PampaiSettingsStore,
    budgets: RuntimeBudgetCoordinator,
    db: dagger.Lazy<PampaiDatabase>,
  ) : this(settings, budgets, { db.get().durable() })

  private val syncLock = Mutex()
  @Volatile private var activeLimit: Int? = null
  @Volatile private var activeWindowEnd: Long = Long.MIN_VALUE

  /** Imposta (o rimuove se [limit] e' null) il tetto giornaliero di richieste, aggiornando subito `BudgetLedger`. */
  suspend fun setDailyRequestCap(limit: Int?) {
    if (limit != null) require(limit > 0) { "Il tetto giornaliero deve essere maggiore di zero" }
    settings.setSpendCapDailyRequests(limit)
    applyLimit(limit, clock())
  }

  /** Allinea `BudgetLedger` allo stato salvato in `PampaiSettingsStore` (chiamato all'avvio dei dati). */
  suspend fun syncFromSettings() {
    applyLimit(settings.current().spendCapDailyRequests, clock())
  }

  /** Stato reattivo del tetto giornaliero nella finestra attiva (oggi in [zone]). */
  fun observeStatus(): Flow<SpendCapStatus> =
    settings.settings
      .map { it.spendCapDailyRequests }
      .distinctUntilChanged()
      .flatMapLatest { cap ->
        if (cap == null || cap <= 0) {
          flowOf(SpendCapStatus.None)
        } else {
          val (start, end) = dayWindow(clock())
          durableDao().observeChargedRequests(start, end).map { used ->
            evaluate(used.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), cap)
          }
        }
      }

  /** Lettura puntuale dello stato nella finestra attiva. */
  suspend fun currentStatus(): SpendCapStatus {
    val cap = settings.current().spendCapDailyRequests ?: return SpendCapStatus.None
    val (start, end) = dayWindow(clock())
    val used = durableDao().chargedRequests(start, end).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return evaluate(used, cap)
  }

  private suspend fun applyLimit(limit: Int?, now: Long) = syncLock.withLock {
    if (limit == null) {
      activeLimit = null
      activeWindowEnd = Long.MIN_VALUE
      budgets.configureForegroundFallbackBounds(null)
      budgets.setBeforeReserveHook(null)
      budgets.removeCap(SPEND_CAP_ID)
    } else {
      val (start, end) = dayWindow(now)
      budgets.configureForegroundFallbackBounds(FOREGROUND_REQUEST_CAP_BOUNDS)
      budgets.configure(
        BudgetCap(
          id = SPEND_CAP_ID,
          backgroundOnly = false,
          start = start,
          end = end,
          requests = limit.toLong(),
          tokens = Long.MAX_VALUE,
          money = null,
        ),
      )
      activeLimit = limit
      activeWindowEnd = end
      budgets.setBeforeReserveHook { attemptNow -> refreshIfDayChanged(attemptNow) }
    }
  }

  /** Se la giornata e' avanzata oltre la finestra configurata, rinnova la finestra del tetto giornaliero. */
  private suspend fun refreshIfDayChanged(now: Long) {
    val limit = activeLimit ?: return
    if (now < activeWindowEnd) return
    applyLimit(limit, now)
  }

  internal fun dayWindow(nowMillis: Long): Pair<Long, Long> {
    val date = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return start to end
  }

  companion object {
    const val SPEND_CAP_ID = "spend-cap-daily"

    /** Limiti conservativi per la prenotazione foreground quando il tetto giornaliero a richieste e' attivo. */
    private val FOREGROUND_REQUEST_CAP_BOUNDS = RuntimeAttemptPolicy { attempt ->
      val output = attempt.maxOutputTokens?.takeIf { it > 0 } ?: return@RuntimeAttemptPolicy null
      RuntimeAttemptBounds(inputTokens = 128_000L, totalOutputTokens = output.toLong())
    }

    /** Calcola lo stato 0-79% ([Ok]), 80-99% ([Warning80]), >=100% ([Blocked100]). */
    fun evaluate(used: Int, cap: Int?): SpendCapStatus {
      if (cap == null || cap <= 0) return SpendCapStatus.None
      val safeUsed = used.coerceAtLeast(0)
      if (safeUsed >= cap) return SpendCapStatus.Blocked100(safeUsed, cap)
      val percent = ((safeUsed.toLong() * 100L) / cap.toLong()).toInt().coerceIn(0, 99)
      return if (percent >= 80) {
        SpendCapStatus.Warning80(safeUsed, cap, percent)
      } else {
        SpendCapStatus.Ok(safeUsed, cap, percent)
      }
    }
  }
}

/**
 * Passo d'avvio dati (PA-22): riallinea il tetto giornaliero utente in `BudgetLedger` prima che chat o app esterne
 * vengano ammesse. Leggero da costruire (`Provider`), gira su IO dentro `DataStartup`.
 */
class SpendCapStartupStep @Inject constructor(
  private val coordinator: Provider<SpendCapCoordinator>,
) : DataStartupStep {
  override val key: String = "spend_cap_sync"
  override val order: Int = 30
  override val once: Boolean = false

  override suspend fun run() {
    coordinator.get().syncFromSettings()
  }
}
