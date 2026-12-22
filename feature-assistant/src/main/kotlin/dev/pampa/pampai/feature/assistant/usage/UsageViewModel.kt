package dev.pampa.pampai.feature.assistant.usage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSettings
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSpend
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import dev.pampa.pampai.core.assistant.usage.SpendCapSyncFailure
import dev.pampa.pampai.core.assistant.usage.UsageCostTotals
import dev.pampa.pampai.core.assistant.usage.UsageEvent
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.feature.assistant.assist.AppMetaCache
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Il periodo del tracker. */
enum class UsagePeriod(val label: String, val days: Int) { DAY("Oggi", 1), WEEK("7 giorni", 7), MONTH("30 giorni", 30) }

data class ModelUsage(
  val model: String,
  val kind: String,
  val requests: Int,
  val tokens: Int,
  val costUsd: Double,
  val audioSeconds: Double,
  val errors: Int,
  val amounts: UsageCostTotals? = null,
)

data class ProviderUsage(
  val provider: ProviderId,
  val requests: Int,
  val tokens: Int,
  /** Il valore a listino di quello che si e' consumato. Sui piani gratuiti non e' un costo: e' quanto sarebbe costato. */
  val costUsd: Double,
  /** Per questo servizio il tracker usa importi dichiarati per tutte le richieste. */
  val billed: Boolean,
  val rateLimited: Int,
  val errors: Int,
  val remainingRequests: Int?,
  val remainingTokens: Int?,
  val models: List<ModelUsage>,
  val amounts: UsageCostTotals? = null,
)

/** Che cosa si sa dei consumi di [period]: i numeri, un errore di lettura ([failed]) o, se mancano tutti e due, si sta leggendo. */
data class UsageLoad(val period: UsagePeriod, val summary: UsageSummary? = null, val failed: Boolean = false)

/** Lo stesso per il tetto, che non dipende dal periodo. */
data class SpendCapLoad(val status: SpendCapStatus? = null, val failed: Boolean = false)

/** Consumi aggregati per app chiamante (`callerApp == null` indica le richieste interne di PampAI). */
data class AppUsage(
  val callerApp: String?,
  val label: String,
  val requests: Int,
  val tokens: Int,
  val costUsd: Double,
  val billedUsd: Double = 0.0,
  val amounts: UsageCostTotals? = null,
)

data class UsageSummary(
  val period: UsagePeriod = UsagePeriod.DAY,
  val requests: Int = 0,
  val tokens: Int = 0,
  /** Il valore a listino di tutto il periodo, gratuiti compresi. */
  val costUsd: Double = 0.0,
  /** Quello speso davvero: solo importi dichiarati dai servizi. */
  val paidUsd: Double = 0.0,
  val rateLimited: Int = 0,
  val providers: List<ProviderUsage> = emptyList(),
  val apps: List<AppUsage> = emptyList(),
  val spendCap: SpendCapStatus = SpendCapStatus.None,
  /** I token per intervallo (ore del giorno, o giorni), per il grafico. */
  val series: List<Float> = emptyList(),
  val seriesLabel: String = "",
  /** Le richieste a Gemini oggi: il free tier non manda i limiti negli header, si contano qui. */
  val geminiToday: Int = 0,
  val amounts: UsageCostTotals? = null,
)

/**
 * Il tracker dei consumi: gli eventi del periodo, aggregati per servizio, modello e app chiamante, piu' una serie
 * per il grafico e lo stato del tetto giornaliero (AI-06: avviso all'80%, blocco duro al 100%, rollover live a mezzanotte).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UsageViewModel internal constructor(
  private val usage: UsageRepository,
  private val spendCap: SpendCapCoordinator? = null,
  private val resolveAppLabel: (String) -> String = { pkg -> AppMetaCache.knownPolicyName(pkg) ?: pkg },
  private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
  private val clock: () -> Long = System::currentTimeMillis,
  private val rolloverDelay: suspend (Long) -> Unit = { ms -> delay(ms) },
  transcription: TranscriptionSettings? = null,
) : ViewModel() {

  @Inject
  constructor(
    usage: UsageRepository,
    spendCap: SpendCapCoordinator,
    @ApplicationContext context: Context,
    transcription: TranscriptionSettings,
  ) : this(
    usage = usage,
    transcription = transcription,
    spendCap = spendCap,
    resolveAppLabel = { pkg ->
      AppMetaCache.knownPolicyName(pkg) ?: ProfileFieldLabels.appLabel(context, pkg) ?: pkg
    },
    zoneProvider = ZoneId::systemDefault,
  )

  private val labelCache = ConcurrentHashMap<String, String>()
  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  val period = MutableStateFlow(UsagePeriod.DAY)
  val transcriptionTotal: StateFlow<TranscriptionSpend?> = transcription?.totalSpend()
    ?.survivingDatabaseErrors(null, "uso-trascrizione")
    ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null) ?: MutableStateFlow(null)

  private fun start(period: UsagePeriod, nowMillis: Long, zone: ZoneId): ZonedDateTime =
    Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().minusDays((period.days - 1).toLong()).atStartOfDay(zone)

  private fun dayRolloverFlow(): Flow<Long> = flow {
    var seq = 0L
    emit(seq)
    while (true) {
      val now = clock()
      val zone = zoneProvider()
      val nextMidnight = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
      val waitMs = (nextMidnight - now).coerceAtLeast(1L)
      rolloverDelay(waitMs)
      seq += 1L
      emit(seq)
    }
  }

  private val localTimeTick = MutableStateFlow(0L)

  fun refreshTimeWindow() {
    spendCap?.notifyTimeOrZoneChanged()
    localTimeTick.update { it + 1L }
  }

  private val timeChangeTicks: Flow<Long> = combine(
    localTimeTick,
    spendCap?.dayTicks ?: flowOf(0L),
  ) { local, capTick -> local + capTick }

  private val dayTrigger: Flow<Pair<Long, Long>> = timeChangeTicks.flatMapLatest { tick ->
    dayRolloverFlow().map { seq -> tick to seq }
  }

  private fun events(p: UsagePeriod): Flow<List<UsageEvent>> = dayTrigger
    .map { start(p, clock(), zoneProvider()).toInstant().toEpochMilli() }
    .distinctUntilChanged()
    .flatMapLatest { since -> usage.observeSince(since) }

  private val todayEvents = dayTrigger
    .map {
      val zone = zoneProvider()
      Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    }
    .distinctUntilChanged()
    .flatMapLatest { todayStart ->
      usage.observeSince(todayStart)
    }

  /** Sale a ogni «Riprova»: le letture ripartono da capo. */
  private val attempt = MutableStateFlow(0)

  /**
   * I consumi, sempre insieme al periodo di cui sono: la pagina li mostra solo se e' quello scelto. Un errore di lettura e'
   * un errore, non un caricamento che non finisce.
   */
  val load: StateFlow<UsageLoad> = combine(period, attempt) { p, _ -> p }
    .flatMapLatest { p ->
      combine(events(p), todayEvents) { list, today -> summarize(p, list, today.count { it.provider == ProviderId.GEMINI }) }
        .flowOn(Dispatchers.IO)
        .map { UsageLoad(p, it) }
        .survivingDatabaseErrors(UsageLoad(p, failed = true), "uso")
        .onStart { if (readFailed()) emit(UsageLoad(p)) }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UsageLoad(UsagePeriod.DAY))

  /** Il tetto, letto a parte: se non si legge lo si dice, e non diventa «nessun limite». */
  val cap: StateFlow<SpendCapLoad> = attempt
    .flatMapLatest {
      (spendCap?.observeStatus() ?: flowOf(SpendCapStatus.None))
        .flowOn(Dispatchers.IO)
        .map { SpendCapLoad(it) }
        .survivingDatabaseErrors(SpendCapLoad(failed = true), "uso-tetto")
        .onStart { if (capFailed()) emit(SpendCapLoad()) }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpendCapLoad())

  fun setPeriod(p: UsagePeriod) {
    period.value = p
  }

  // Dopo un errore «Riprova» torna a dire che sta leggendo; altrimenti i numeri di prima restano finche' arrivano i nuovi.
  private fun readFailed() = load.value.failed
  private fun capFailed() = cap.value.failed

  /** «Riprova» dopo un errore di lettura. */
  fun retry() = attempt.update { it + 1 }

  fun clearActionError() {
    _actionError.value = null
  }

  fun setDailyCap(limit: Int?) {
    viewModelScope.launch {
      _actionError.value = null
      try {
        spendCap?.setDailyRequestCap(limit)
      } catch (e: CancellationException) {
        throw e
      } catch (_: SpendCapSyncFailure) {
        _actionError.value = "Non sono riuscita ad aggiornare il tetto giornaliero e il salvataggio non è allineato. Riprova a impostare il limite."
      } catch (e: Throwable) {
        _actionError.value = "Non sono riuscita ad aggiornare il tetto giornaliero. Il limite precedente resta attivo."
      }
    }
  }

  fun clear() {
    viewModelScope.launch {
      _actionError.value = null
      try {
        usage.clear()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        _actionError.value = "Non sono riuscita ad azzerare i consumi. Riprova."
      }
    }
  }

  private fun appLabelOf(callerApp: String?): String {
    if (callerApp == null) return PAMPAI_CHAT_LABEL
    return labelCache.computeIfAbsent(callerApp) { pkg ->
      runCatching { resolveAppLabel(pkg) }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
    }
  }

  private fun summarize(
    period: UsagePeriod,
    list: List<UsageEvent>,
    geminiToday: Int,
  ): UsageSummary {
    val zone = zoneProvider()
    val totalAmounts = aggregateUsageCosts(list)
    val providers = list.groupBy { it.provider }.map { (provider, events) ->
      val latestLimit = events.maxByOrNull { it.atMillis }?.takeIf { it.remainingRequests != null }
      val providerAmounts = aggregateUsageCosts(events)
      ProviderUsage(
        provider = provider,
        requests = events.size,
        tokens = events.sumOf { it.tokens },
        costUsd = events.sumOf { it.costUsd ?: 0.0 },
        billed = provider == ProviderId.OPENROUTER && !providerAmounts.hasMissingCosts && !providerAmounts.hasEstimated,
        rateLimited = events.count { it.rateLimited },
        errors = events.count { it.error != null && !it.rateLimited },
        remainingRequests = latestLimit?.remainingRequests,
        remainingTokens = latestLimit?.remainingTokens,
        models = events.groupBy { it.model to it.kind }.map { (key, byModel) ->
          ModelUsage(
            model = key.first,
            kind = key.second,
            requests = byModel.size,
            tokens = byModel.sumOf { it.tokens },
            costUsd = byModel.sumOf { it.costUsd ?: 0.0 },
            audioSeconds = byModel.sumOf { it.audioSeconds ?: 0.0 },
            errors = byModel.count { it.error != null },
            amounts = aggregateUsageCosts(byModel),
          )
        }.sortedByDescending { it.requests },
        amounts = providerAmounts,
      )
    }.sortedByDescending { it.requests }

    val apps = list.groupBy { it.callerApp }.map { (callerApp, byApp) ->
      val appAmounts = aggregateUsageCosts(byApp)
      AppUsage(
        callerApp = callerApp,
        label = appLabelOf(callerApp),
        requests = byApp.size,
        tokens = byApp.sumOf { it.tokens },
        costUsd = byApp.sumOf { it.costUsd ?: 0.0 },
        billedUsd = appAmounts.declaredUsd,
        amounts = appAmounts,
      )
    }.sortedWith(
      compareByDescending<AppUsage> { it.requests }
        .thenBy { it.callerApp != null }
        .thenBy { it.label.lowercase() },
    )

    val from = start(period, clock(), zone)
    val buckets = if (period == UsagePeriod.DAY) 24 else period.days
    val series = FloatArray(buckets)
    list.forEach { event ->
      val at = ZonedDateTime.ofInstant(Instant.ofEpochMilli(event.atMillis), zone)
      val index = if (period == UsagePeriod.DAY) at.hour else java.time.temporal.ChronoUnit.DAYS.between(from.toLocalDate(), at.toLocalDate()).toInt()
      if (index in 0 until buckets) series[index] += event.tokens.toFloat()
    }
    return UsageSummary(
      period = period,
      requests = list.size,
      tokens = list.sumOf { it.tokens },
      costUsd = list.sumOf { it.costUsd ?: 0.0 },
      paidUsd = totalAmounts.declaredUsd,
      rateLimited = list.count { it.rateLimited },
      providers = providers,
      apps = apps,
      series = series.toList(),
      seriesLabel = if (period == UsagePeriod.DAY) "token per ora" else "token per giorno",
      geminiToday = geminiToday,
      amounts = totalAmounts,
    )
  }

  companion object {
    const val PAMPAI_CHAT_LABEL = "PampAI"
  }
}
