package dev.pampa.pampai.core.assistant.usage

import dev.pampa.pampai.core.assistant.durable.DurableDao
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Stato del tetto giornaliero di richieste (AI-06: 80% avviso, 100% blocco duro prima della rete). */
sealed interface SpendCapStatus {
  data object None : SpendCapStatus
  data class Ok(val used: Int, val cap: Int, val percent: Int) : SpendCapStatus
  data class Warning80(val used: Int, val cap: Int, val percent: Int) : SpendCapStatus
  data class Blocked100(val used: Int, val cap: Int) : SpendCapStatus {
    val percent: Int get() = 100
  }
}

/**
 * F12.pampai.4a2 · Coordinatore del tetto giornaliero di spesa/richieste (scheletro API per le prove rosse).
 */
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
    db: dagger.Lazy<dev.pampa.pampai.core.assistant.db.PampaiDatabase>,
  ) : this(settings, budgets, { db.get().durable() })

  suspend fun setDailyRequestCap(limit: Int?) {
    TODO("F12.pampai.4a2")
  }

  suspend fun syncFromSettings() {
    TODO("F12.pampai.4a2")
  }

  fun observeStatus(): Flow<SpendCapStatus> = flowOf(SpendCapStatus.None)

  suspend fun currentStatus(): SpendCapStatus = SpendCapStatus.None

  companion object {
    const val SPEND_CAP_ID = "spend-cap-daily"
  }
}
