package dev.pampa.pampai.core.assistant.usage

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.Admission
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
 * Errore sollevato quando l'aggiornamento del tetto giornaliero fallisce e anche la compensazione dello stato
 * precedente non riesce: la UI segnala che lo stato va verificato invece di garantire il limite precedente (K3).
 */
class SpendCapSyncFailure(
  val primaryError: Throwable,
  val rollbackError: Throwable,
) : IllegalStateException(
  "Aggiornamento del tetto giornaliero non allineato",
  primaryError,
)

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
  appContext: Context? = null,
  private val readPersistedCap: suspend () -> Int? = { settings.current().spendCapDailyRequests },
  private val writePersistedCap: suspend (Int?) -> Unit = { settings.setSpendCapDailyRequests(it) },
) {
  @Inject constructor(
    @ApplicationContext context: Context,
    settings: PampaiSettingsStore,
    budgets: RuntimeBudgetCoordinator,
    db: dagger.Lazy<PampaiDatabase>,
  ) : this(settings, budgets, { db.get().durable() }, appContext = context.applicationContext)

  private val syncLock = Mutex()
  private var synced: Boolean = false
  private var activeLimit: Int? = null
  private var activeWindowStart: Long = Long.MIN_VALUE
  private var activeWindowEnd: Long = Long.MIN_VALUE
  private var activeZone: ZoneId? = null
  /** Limite fail-closed da ripristinare/applicare in Room dopo un doppio fallimento in-process (K3). */
  private var pendingFailClosedLimit: Int? = null

  private val dayTick = MutableStateFlow(0L)

  /** Scatta a ogni cambio finestra (mezzanotte, orologio indietro, cambio fuso o aggiornamento del tetto). */
  val dayTicks: StateFlow<Long> = dayTick.asStateFlow()

  init {
    budgets.setReserveGuard(::guardReserve)
    budgets.setBeforeReserveHook(::refreshIfDayChanged)
    appContext?.let { ctx ->
      val filter = IntentFilter().apply {
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_DATE_CHANGED)
      }
      runCatching {
        ContextCompat.registerReceiver(
          ctx,
          object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
              notifyTimeOrZoneChanged()
            }
          },
          filter,
          ContextCompat.RECEIVER_NOT_EXPORTED,
        )
      }
    }
  }

  /** Segnala cambio di fuso, data o orologio di sistema: aggiorna subito i flussi reattivi e ricalcola la mezzanotte. */
  fun notifyTimeOrZoneChanged() {
    dayTick.update { it + 1L }
  }

  /**
   * Imposta (o rimuove se [limit] e' null) il tetto giornaliero di richieste, serializzato sotto [syncLock]
   * insieme a tutte le riserve ([guardReserve]) e dentro `NonCancellable`:
   * - **Rimozione (`limit == null`)**: rimuove prima Room, poi scrive `null` su DataStore. Se DataStore fallisce,
   *   DataStore conserva il limite precedente sul disco (quindi anche al riavvio `syncFromSettings` lo ripristina);
   *   tenta il ripristino di Room e, se fallisce anche quello, arma [pendingFailClosedLimit] e lancia [SpendCapSyncFailure].
   * - **Impostazione/modifica (`limit != null`)**: scrive prima DataStore (cosi' su doppio errore al riavvio vige
   *   comunque il limite positivo), poi aggiorna Room; su errore Room ripristina DataStore e verifica Room, o arma
   *   [pendingFailClosedLimit] e lancia [SpendCapSyncFailure].
   */
  suspend fun setDailyRequestCap(limit: Int?) {
    if (limit != null) require(limit > 0) { "Il tetto giornaliero deve essere maggiore di zero" }
    syncLock.withLock {
      currentCoroutineContext().ensureActive()
      withContext(NonCancellable) {
        val now = clock()
        val zone = zoneProvider()
        val prevLimit = pendingFailClosedLimit ?: if (synced) activeLimit else readPersistedCap()
        if (limit == null) {
          // Rimozione fail-closed: DataStore scrive null SOLO dopo che Room ha rimosso la riga.
          try {
            applyLimitLocked(null, now, zone)
          } catch (roomErr: Throwable) {
            try {
              verifyOrRestoreRoomLocked(prevLimit, now, zone)
            } catch (restoreErr: Throwable) {
              roomErr.addSuppressed(restoreErr)
              pendingFailClosedLimit = prevLimit
              throw SpendCapSyncFailure(roomErr, restoreErr)
            }
            throw roomErr
          }
          try {
            writePersistedCap(null)
          } catch (dsErr: Throwable) {
            try {
              applyLimitLocked(prevLimit, now, zone)
            } catch (rollbackErr: Throwable) {
              dsErr.addSuppressed(rollbackErr)
              // DataStore ha ancora `prevLimit` sul disco (salvo anche al riavvio!); in-process resta fail-closed.
              pendingFailClosedLimit = prevLimit
              throw SpendCapSyncFailure(dsErr, rollbackErr)
            }
            throw dsErr
          }
          pendingFailClosedLimit = null
          synced = true
          dayTick.update { it + 1L }
        } else {
          // Impostazione/modifica: DataStore prima (positivo sul disco), poi Room.
          writePersistedCap(limit)
          try {
            applyLimitLocked(limit, now, zone)
          } catch (roomErr: Throwable) {
            try {
              writePersistedCap(prevLimit)
            } catch (rollbackErr: Throwable) {
              roomErr.addSuppressed(rollbackErr)
              // DataStore tiene `limit` (>0) sul disco; in-process resta fail-closed finche' Room non si riallinea.
              pendingFailClosedLimit = limit
              throw SpendCapSyncFailure(roomErr, rollbackErr)
            }
            try {
              verifyOrRestoreRoomLocked(prevLimit, now, zone)
            } catch (restoreErr: Throwable) {
              roomErr.addSuppressed(restoreErr)
              pendingFailClosedLimit = prevLimit
              throw SpendCapSyncFailure(roomErr, restoreErr)
            }
            throw roomErr
          }
          pendingFailClosedLimit = null
          synced = true
          dayTick.update { it + 1L }
        }
      }
    }
    currentCoroutineContext().ensureActive()
  }

  /** Allinea `BudgetLedger` allo stato salvato in `PampaiSettingsStore` (chiamato all'avvio dei dati). */
  suspend fun syncFromSettings() = syncLock.withLock {
    val now = clock()
    val zone = zoneProvider()
    val limit = readPersistedCap()
    applyLimitLocked(limit, now, zone)
    pendingFailClosedLimit = null
    synced = true
    dayTick.update { it + 1L }
  }

  /** Stato reattivo del tetto giornaliero nella finestra attiva, con aggiornamento live a mezzanotte e su cambio fuso. */
  fun observeStatus(): Flow<SpendCapStatus> =
    combine(
      settings.settings.map { it.spendCapDailyRequests }.distinctUntilChanged(),
      dayTick.flatMapLatest { tick -> dayRolloverFlow().map { seq -> tick to seq } },
    ) { cap, _ ->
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
    val cap = readPersistedCap() ?: return SpendCapStatus.None
    val (start, end) = dayWindow(clock(), zoneProvider())
    val used = durableDao().chargedRequests(start, end).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return evaluate(used, cap)
  }

  /**
   * Serializza sotto [syncLock] il rinnovo della finestra giornaliera e la chiamata a `BudgetLedger.reserve`
   * con lo stesso istante `now`: impedisce sia il salto del tetto al cambio giorno sia le riserve scoperte
   * durante un cambio o rimozione del limite (K3).
   */
  private suspend fun guardReserve(reserve: suspend (Long) -> Admission): Admission = syncLock.withLock {
    val now = clock()
    val failClosed = pendingFailClosedLimit
    if (failClosed != null) {
      val zone = zoneProvider()
      try {
        applyLimitLocked(failClosed, now, zone)
        pendingFailClosedLimit = null
        synced = true
      } catch (_: Throwable) {
        // Room non ha potuto ripristinare la riga del tetto dopo un doppio fallimento: fail-closed duro.
        return@withLock Admission(false, "CAP_EXCEEDED")
      }
    }
    refreshIfDayChangedLocked(now)
    reserve(now)
  }

  /** Da chiamare solo sotto [syncLock]. Aggiorna prima Room e aggiorna lo stato in memoria solo se riesce. */
  private suspend fun applyLimitLocked(limit: Int?, now: Long, zone: ZoneId) {
    if (limit == null) {
      budgets.removeCap(USER_DAILY_CAP_ID)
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
    }
  }

  private suspend fun verifyOrRestoreRoomLocked(prevLimit: Int?, now: Long, zone: ZoneId) {
    val current = durableDao().caps().firstOrNull { it.id == USER_DAILY_CAP_ID }
    val matches = if (prevLimit == null) current == null else current != null && current.requests == prevLimit.toLong()
    if (!matches) {
      applyLimitLocked(prevLimit, now, zone)
    } else {
      activeLimit = prevLimit
      if (current == null) {
        activeWindowStart = Long.MIN_VALUE
        activeWindowEnd = Long.MIN_VALUE
        activeZone = null
      } else {
        activeWindowStart = current.start
        activeWindowEnd = current.end
      }
    }
  }

  /**
   * Rinnova la finestra giornaliera sotto [syncLock] rileggendo il limite autoritativo:
   * copre passaggio di mezzanotte (`now >= end`), orologio spostato indietro (`now < start`) e cambio fuso orario.
   */
  internal suspend fun refreshIfDayChanged(now: Long = clock()) = syncLock.withLock {
    refreshIfDayChangedLocked(now)
  }

  private suspend fun refreshIfDayChangedLocked(now: Long) {
    val zone = zoneProvider()
    if (!synced) {
      val limit = readPersistedCap()
      applyLimitLocked(limit, now, zone)
      synced = true
      if (limit != null) dayTick.update { it + 1L }
      return
    }
    val limit = activeLimit ?: return
    val changed = now >= activeWindowEnd || now < activeWindowStart || zone != activeZone
    if (!changed) return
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
