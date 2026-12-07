package dev.pampa.pampai.core.assistant.usage

import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.DurableDao
import dev.pampa.pampai.core.assistant.durable.USER_DAILY_CAP_ID
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
 * sincronizza `PampaiSettingsStore.spendCapDailyRequests` con la riga puramente additiva
 * `BudgetCap(id = USER_DAILY_CAP_ID)` in `BudgetLedger`, cosi' `RuntimeBudgetCoordinator` applica il blocco duro
 * al 100% **prima della rete** sia per la chat di PampAI sia per tutte le domande delle app esterne (foreground e
 * background), senza mai sostituire la finestra globale di Profilo ne' inventare token fittizi.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SpendCapCoordinator internal constructor(
  private val settings: PampaiSettingsStore,
  private val budgets: RuntimeBudgetCoordinator,
  private val durableDao: () -> DurableDao,
  private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
  private val clock: () -> Long = System::currentTimeMillis,
  private val rolloverDelay: suspend (Long) -> Unit = { ms -> delay(ms) },
) {
  @Inject constructor(
    settings: PampaiSettingsStore,
    budgets: RuntimeBudgetCoordinator,
    db: dagger.Lazy<PampaiDatabase>,
  ) : this(settings, budgets, { db.get().durable() })

  private val syncLock = Mutex()
  private var synced: Boolean = false
  private var activeLimit: Int? = null
  private var activeWindowStart: Long = Long.MIN_VALUE
  private var activeWindowEnd: Long = Long.MIN_VALUE
  private var activeZone: ZoneId? = null

  private val dayTick = MutableStateFlow(0L)

  /** Scatta a ogni cambio finestra (mezzanotte, orologio indietro, cambio fuso o aggiornamento del tetto). */
  val dayTicks: StateFlow<Long> = dayTick.asStateFlow()

  /**
   * Imposta (o rimuove se [limit] e' null) il tetto giornaliero di richieste, serializzato sotto [syncLock]:
   * aggiorna **prima** il ledger e **solo se riesce** persiste su `PampaiSettingsStore` (ripristinando il ledger
   * in caso di errore DataStore). Eventuali errori o cancellazioni si propagano al chiamante.
   */
  suspend fun setDailyRequestCap(limit: Int?) {
    if (limit != null) require(limit > 0) { "Il tetto giornaliero deve essere maggiore di zero" }
    syncLock.withLock {
      val now = clock()
      val zone = zoneProvider()
      val prevSynced = synced
      val prevLimit = if (synced) activeLimit else runCatching { settings.current().spendCapDailyRequests }.getOrNull()
      val prevStart = activeWindowStart
      val prevEnd = activeWindowEnd
      val prevZone = activeZone
      applyLimitLocked(limit, now, zone)
      try {
        settings.setSpendCapDailyRequests(limit)
      } catch (t: Throwable) {
        withContext(NonCancellable) {
          runCatching {
            if (prevLimit == null) {
              budgets.removeCap(USER_DAILY_CAP_ID)
              budgets.setBeforeReserveHook(null)
              activeLimit = null
              activeWindowStart = Long.MIN_VALUE
              activeWindowEnd = Long.MIN_VALUE
              activeZone = null
            } else {
              val restoreZone = prevZone ?: zone
              val (s, e) = if (prevStart != Long.MIN_VALUE && prevEnd > prevStart) prevStart to prevEnd else dayWindow(now, restoreZone)
              budgets.configure(dailyCap(prevLimit, s, e))
              activeLimit = prevLimit
              activeWindowStart = s
              activeWindowEnd = e
              activeZone = restoreZone
              budgets.setBeforeReserveHook { attemptNow -> refreshIfDayChanged(attemptNow) }
            }
            synced = prevSynced
          }
        }
        throw t
      }
      synced = true
      dayTick.update { it + 1L }
    }
  }

  /** Allinea `BudgetLedger` allo stato salvato in `PampaiSettingsStore` (chiamato all'avvio dei dati). */
  suspend fun syncFromSettings() = syncLock.withLock {
    val now = clock()
    val zone = zoneProvider()
    val limit = settings.current().spendCapDailyRequests
    applyLimitLocked(limit, now, zone)
    synced = true
    dayTick.update { it + 1L }
  }

  /** Stato reattivo del tetto giornaliero nella finestra attiva, con aggiornamento live a mezzanotte. */
  fun observeStatus(): Flow<SpendCapStatus> =
    combine(
      settings.settings.map { it.spendCapDailyRequests }.distinctUntilChanged(),
      dayTick,
      dayRolloverFlow(),
    ) { cap, _, _ ->
      val (start, end) = dayWindow(clock(), zoneProvider())
      Triple(cap, start, end)
    }
      .distinctUntilChanged()
      .flatMapLatest { (cap, start, end) ->
        if (cap == null || cap <= 0) {
          flowOf(SpendCapStatus.None)
        } else {
          durableDao().observeChargedRequests(start, end).map { used ->
            evaluate(used.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), cap)
          }
        }
      }

  /** Lettura puntuale dello stato nella finestra attiva. */
  suspend fun currentStatus(): SpendCapStatus {
    val cap = settings.current().spendCapDailyRequests ?: return SpendCapStatus.None
    val (start, end) = dayWindow(clock(), zoneProvider())
    val used = durableDao().chargedRequests(start, end).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return evaluate(used, cap)
  }

  /** Da chiamare solo sotto [syncLock]. Aggiorna prima Room e aggiorna lo stato in memoria solo se riesce. */
  private suspend fun applyLimitLocked(limit: Int?, now: Long, zone: ZoneId) {
    if (limit == null) {
      budgets.removeCap(USER_DAILY_CAP_ID)
      budgets.setBeforeReserveHook(null)
      activeLimit = null
      activeWindowStart = Long.MIN_VALUE
      activeWindowEnd = Long.MIN_VALUE
      activeZone = null
    } else {
      val (start, end) = dayWindow(now, zone)
      budgets.configure(dailyCap(limit, start, end))
      activeLimit = limit
      activeWindowStart = start
      activeWindowEnd = end
      activeZone = zone
      budgets.setBeforeReserveHook { attemptNow -> refreshIfDayChanged(attemptNow) }
    }
  }

  /**
   * Rinnova la finestra giornaliera sotto [syncLock] rileggendo il limite autoritativo:
   * copre passaggio di mezzanotte (`now >= end`), orologio spostato indietro (`now < start`) e cambio fuso orario.
   */
  internal suspend fun refreshIfDayChanged(now: Long = clock()) = syncLock.withLock {
    val zone = zoneProvider()
    if (!synced) {
      val limit = settings.current().spendCapDailyRequests
      applyLimitLocked(limit, now, zone)
      synced = true
      dayTick.update { it + 1L }
      return@withLock
    }
    val limit = activeLimit ?: return@withLock
    val changed = now >= activeWindowEnd || now < activeWindowStart || zone != activeZone
    if (!changed) return@withLock
    applyLimitLocked(limit, now, zone)
    dayTick.update { it + 1L }
  }

  private fun dayRolloverFlow(): Flow<Long> = flow {
    var seq = 0L
    emit(seq)
    while (true) {
      val now = clock()
      val zone = zoneProvider()
      val (_, end) = dayWindow(now, zone)
      val waitMs = (end - now).coerceAtLeast(1L)
      rolloverDelay(waitMs)
      seq += 1L
      emit(seq)
    }
  }

  internal fun dayWindow(nowMillis: Long, zone: ZoneId = zoneProvider()): Pair<Long, Long> {
    val date = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return start to end
  }

  private fun dailyCap(limit: Int, start: Long, end: Long) = BudgetCap(
    id = USER_DAILY_CAP_ID,
    backgroundOnly = false,
    start = start,
    end = end,
    requests = limit.toLong(),
    tokens = Long.MAX_VALUE,
    money = null,
  )

  companion object {
    const val SPEND_CAP_ID = USER_DAILY_CAP_ID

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
