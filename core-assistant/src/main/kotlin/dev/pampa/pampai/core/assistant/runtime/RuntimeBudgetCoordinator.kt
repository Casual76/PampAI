package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.pampa.pampai.core.assistant.durable.*
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Validated policy supplies a total input bound including media/reasoning, never payload bytes.
 * Default denies bounded dispatch. No historical tariffs or live account lookup is consulted. */
fun interface RuntimeAttemptPolicy {
  fun bounds(attempt: ProviderAttempt): RuntimeAttemptBounds?
  companion object { val Deny = RuntimeAttemptPolicy { null } }
}
data class RuntimeAttemptBounds(val inputTokens: Long, val totalOutputTokens: Long)
data class RuntimeBudgetStop(val executionId: String, val reason: String, val storageFailure: Boolean)
/** Preparation boundary error: callers display it while retaining their unconsumed draft. */
class RuntimeBudgetRefusal(val reason: String, cause: Throwable) : IllegalStateException(
  "Esecuzione sospesa ($reason). La bozza è conservata; verifica limiti e disponibilità prima di riprovare.", cause)


sealed interface BudgetExecutionResult<out T> {
  data class Completed<T>(val value: T) : BudgetExecutionResult<T>
  data class Yielded(val reason: String, val eligibleAt: Long?) : BudgetExecutionResult<Nothing>
  data class StorageFailure(val attemptId: String) : BudgetExecutionResult<Nothing>
}

/** App-owned lifecycle around every transport. No content, credentials or profile rows are stored. */
@Singleton
class RuntimeBudgetCoordinator private constructor(
  private val ledger: BudgetLedger,
  private val db: dev.pampa.pampai.core.assistant.db.PampaiDatabase,
  private val checkFreeOnly: (suspend (ProviderAttempt) -> String?)?,
  private val checkFreeOnlyStt: (suspend (ProviderId, String) -> String?)? = null,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  @Inject constructor(
    ledger: BudgetLedger,
    db: dev.pampa.pampai.core.assistant.db.PampaiDatabase,
    freeOnly: FreeOnlyGuard,
  ) : this(ledger, db, freeOnly::blocksAttempt, freeOnly::blocksStt)

  constructor(ledger: BudgetLedger, db: dev.pampa.pampai.core.assistant.db.PampaiDatabase) : this(ledger, db, null, null)

  internal constructor(
    ledger: BudgetLedger,
    db: dev.pampa.pampai.core.assistant.db.PampaiDatabase,
    clock: () -> Long,
  ) : this(ledger, db, null, null, clock)

  internal constructor(
    ledger: BudgetLedger,
    db: dev.pampa.pampai.core.assistant.db.PampaiDatabase,
    freeOnly: FreeOnlyGuard,
    clock: () -> Long,
  ) : this(ledger, db, freeOnly::blocksAttempt, freeOnly::blocksStt, clock)
  private val process = UUID.randomUUID().toString()
  private val lock = Mutex()
  private val active = mutableSetOf<String>()
  private val stop = kotlinx.coroutines.flow.MutableStateFlow<RuntimeBudgetStop?>(null)
  val lastStop: kotlinx.coroutines.flow.StateFlow<RuntimeBudgetStop?> = stop
  @Volatile private var boundsPolicy: RuntimeAttemptPolicy = RuntimeAttemptPolicy.Deny
  @Volatile private var beforeReserveHook: (suspend (Long) -> Unit)? = null
  @Volatile private var reserveGuard: (suspend (suspend (Long) -> Admission) -> Admission)? = null

  /** Install only validated local model metadata/policy. Does not enable autonomous work. */
  fun configureBounds(policy: RuntimeAttemptPolicy) { boundsPolicy = policy }

  /** Hook prima della riserva (es. rinnovo finestra giornaliera del tetto utente a cambio data). */
  internal fun setBeforeReserveHook(hook: (suspend (Long) -> Unit)?) { beforeReserveHook = hook }

  /**
   * Guardia atomica attorno a [BudgetLedger.reserve] (K3): serializza il rinnovo della finestra giornaliera e le
   * modifiche del tetto utente con la riserva, passando a [BudgetLedger.reserve] l'istante coerente letto sotto lock.
   */
  internal fun setReserveGuard(guard: (suspend (suspend (Long) -> Admission) -> Admission)?) { reserveGuard = guard }

  /** Invoca l'eventuale hook di preparazione prima del preflight/riserva (es. cambio giorno a mezzanotte). */
  internal suspend fun prepareForReserve(now: Long = clock()) { beforeReserveHook?.invoke(now) }

  /** All global caps apply to foreground too; an expired configured cap closes dispatch.
   * Only absence of ANY configured global cap permits explicitly uncapped foreground telemetry. */
  suspend fun configure(cap: BudgetCap) = ledger.configure(cap)

  suspend fun removeCap(id: String) = ledger.removeCap(id)

  suspend fun hasForeground(): Boolean = lock.withLock { ledger.foregroundExecutions().isNotEmpty() }
  suspend fun abandonedForeground(): List<String> = lock.withLock {
    ledger.foregroundExecutions().filter { it !in active && !it.startsWith("$process/") }
  }
  /** Vero per le esecuzioni di questo processo: una riconciliazione non le tocca mai. */
  internal fun ownsExecution(executionId: String): Boolean = executionId.startsWith("$process/")

  /** Explicit process-restart reconciliation. Never ends work owned by this live process. */
  suspend fun recoverAbandonedForeground(ids: Set<String>) = lock.withLock {
    val abandoned = ledger.foregroundExecutions().filter { it !in active && !it.startsWith("$process/") }.toSet()
    require(ids.all { it in abandoned })
    ids.forEach { ledger.setForeground(it, false) }
  }

  suspend fun <T> foreground(policy: ModelPolicy?, purpose: String = "chat", block: suspend () -> T): T {
    // Nested preflight inherits the original execution and priority marker.
    currentCoroutineContext()[ProviderExecutionContext]?.let {
      if (it.lifecycle !is Adapter) throw ProviderAdmissionDenied("APP_EXECUTION_CONTEXT_REQUIRED")
      return block()
    }
    val id = "$process/${UUID.randomUUID()}"
    lock.withLock { ledger.setForeground(id, true); active.add(id) }
    try {
      // F12.pampai.2a: i modelli serviti dietro un router in questa domanda (keepTurnModel), per l'Adapter e per l'audit.
      return withContext(context(id, purpose, policy?.identity, null, true) + RouterServedModels()) { block() }
    } catch (e: ProviderAdmissionDenied) {
      stop.value = RuntimeBudgetStop(id, e.reason, false)
      throw e
    } catch (e: ProviderObserverFailure) {
      stop.value = RuntimeBudgetStop(id, "OBSERVER_STORAGE_FAILURE", true)
      throw e
    } finally {
      withContext(NonCancellable) { lock.withLock { ledger.setForeground(id, false); active.remove(id) } }
    }
  }

  /**
   * F12.pampai.4c · Budget condiviso per la trascrizione vocale (STT), che non passa da `ProviderWireAttempt`:
   * controlla `FreeOnlyGuard.blocksStt`, prenota su `BudgetLedger` tramite `reserveGuard`/`beforeReserveHook`
   * (tetto giornaliero AI-06 + cooldown 429) e liquida in `NonCancellable` su `aria_attempts` (zero `usage_events`).
   *
   * Sol #5/#8: distingue la preparazione dal confine del trasporto tramite `onDispatch` (cancellazione prima dell'invio
   * -> `releaseIfReserved` a spesa 0) e non assorbe mai errori Room in `cooldown`/`settle` sul ramo di fallimento
   * (lancia [ProviderObserverFailure] bloccando eventuali ripieghi).
   */
  suspend fun <T> foregroundSpeech(
    provider: ProviderId,
    model: String,
    purpose: String = "dictate",
    block: suspend (onDispatch: () -> Unit) -> T,
  ): T {
    if (checkFreeOnlyStt?.invoke(provider, model) != null) {
      throw ProviderAdmissionDenied("FREE_ONLY")
    }
    val executionId = "$process/stt/${UUID.randomUUID()}"
    val attemptId = UUID.randomUUID().toString()
    val quotaKey = quota(provider)
    lock.withLock { ledger.setForeground(executionId, true); active.add(executionId) }
    var admitted = false
    try {
      val doReserve: suspend (Long) -> Admission = { attemptNow ->
        ledger.reserve(
          AttemptReservation(
            attemptId = attemptId,
            executionId = executionId,
            jobId = null,
            area = "interactive",
            provider = provider.name,
            model = model,
            purpose = purpose,
            quotaKey = quotaKey,
            background = false,
            inputTokenBound = null,
            outputTokenBound = null,
            allowUncappedForeground = true,
          ),
          attemptNow,
        )
      }
      val guard = reserveGuard
      val result = if (guard != null) {
        guard(doReserve)
      } else {
        val now = clock()
        beforeReserveHook?.invoke(now)
        doReserve(now)
      }
      if (!result.admitted) throw ProviderAdmissionDenied(result.reason)
      admitted = true
      if (checkFreeOnlyStt?.invoke(provider, model) != null) throw ProviderAdmissionDenied("FREE_ONLY")
      currentCoroutineContext().ensureActive()
    } catch (t: Throwable) {
      val reason = when (t) {
        is ProviderAdmissionDenied -> t.reason
        is CancellationException -> "CANCELLED_BEFORE_DISPATCH"
        else -> "BEFORE_ATTEMPT_ERROR"
      }
      if (admitted || t !is ProviderAdmissionDenied) {
        withContext(NonCancellable) { ledger.releaseIfReserved(attemptId, executionId, reason) }
      }
      if (t is ProviderAdmissionDenied) stop.value = RuntimeBudgetStop(executionId, t.reason, false)
      withContext(NonCancellable) { lock.withLock { ledger.setForeground(executionId, false); active.remove(executionId) } }
      throw t
    }

    var dispatched = false
    try {
      val value = block { dispatched = true }
      withContext(NonCancellable) {
        try {
          ledger.settle(attemptId, ObservedSettlement(attemptId, "RESPONSE_RECEIVED", null, null, null))
        } catch (err: Throwable) {
          stop.value = RuntimeBudgetStop(executionId, "OBSERVER_STORAGE_FAILURE", true)
          throw ProviderObserverFailure(attemptId, err)
        }
      }
      return value
    } catch (t: Throwable) {
      if (t is ProviderObserverFailure) throw t
      withContext(NonCancellable) {
        if (!dispatched && t is CancellationException) {
          try {
            ledger.releaseIfReserved(attemptId, executionId, "CANCELLED_BEFORE_DISPATCH")
          } catch (err: Throwable) {
            stop.value = RuntimeBudgetStop(executionId, "OBSERVER_STORAGE_FAILURE", true)
            throw ProviderObserverFailure(attemptId, err)
          }
          return@withContext
        }
        try {
          if (t is dev.antigravity.fluidengine.ai.net.AiError.RateLimited && t.httpCode == 429) {
            val now = clock()
            val r = t.rateLimit
            val observedDelay = listOfNotNull(
              t.retryAfterSec,
              r.resetRequestsSec?.takeIf { r.remainingRequests == 0 },
              r.resetTokensSec?.takeIf { r.remainingTokens == 0 },
            ).filter { it.isFinite() && it >= 0 }.maxOrNull()
            val delay = observedDelay?.times(1000)?.coerceAtMost((Long.MAX_VALUE - now).toDouble())?.toLong()
              ?: kotlin.random.Random.nextLong(30_000, 60_001)
            ledger.cooldown(
              quotaKey,
              Math.addExact(now, delay),
              if (observedDelay != null) "OBSERVED_RETRY_ELIGIBILITY" else "LOCAL_BACKOFF_UNKNOWN_RESET",
            )
          }
          val localFreeOnly = t is dev.antigravity.fluidengine.ai.net.AiError.RateLimited && t.freeModelCap && t.httpCode == null
          val certainty = when {
            localFreeOnly || !dispatched -> "NOT_DISPATCHED"
            t is dev.antigravity.fluidengine.ai.net.AiError && t.httpCode != null -> "RESPONSE_RECEIVED"
            else -> "MAY_HAVE_DISPATCHED"
          }
          val tokens = if (localFreeOnly || !dispatched) 0L else null
          val money = if (localFreeOnly || !dispatched) 0L else null
          val errorType = if (t is CancellationException) "CANCELLED" else t::class.java.simpleName
          ledger.settle(attemptId, ObservedSettlement(attemptId, certainty, tokens, money, errorType))
        } catch (err: Throwable) {
          stop.value = RuntimeBudgetStop(executionId, "OBSERVER_STORAGE_FAILURE", true)
          throw ProviderObserverFailure(attemptId, err)
        }
      }
      throw t
    } finally {
      withContext(NonCancellable) {
        lock.withLock { ledger.setForeground(executionId, false); active.remove(executionId) }
      }
    }
  }

  /** Runner-facing fenced execution. Denials yield once; the runner checkpoints and schedules.
   * Background never falls back into uncapped mode. Foreground is uncapped only before global setup.
   * Lease/source vectors are checked by ledger before either admission path. */
  suspend fun <T> job(lease: JobLease, purpose: String, block: suspend () -> T): BudgetExecutionResult<T> {
    val job = lease.job
    val identity = ExactModel(ProviderId.valueOf(job.provider), job.model)
    val id = "$process/job/${job.id}/${lease.fence}/${UUID.randomUUID()}"
    val foreground = job.execution != "BACKGROUND"
    if (foreground) lock.withLock { ledger.setForeground(id, true); active.add(id) }
    return try {
      BudgetExecutionResult.Completed(withContext(context(id, purpose, identity, lease, foreground)) { block() })
    } catch (e: ProviderAdmissionDenied) {
      stop.value = RuntimeBudgetStop(id, e.reason, false)
      val eligibility = if (e.reason == "COOLDOWN") {
        listOfNotNull(job.provider, job.helperProvider).map { ledger.quotaEligibility(quota(ProviderId.valueOf(it))) }
          .maxOrNull()?.takeIf { it > System.currentTimeMillis() }
      } else null
      BudgetExecutionResult.Yielded(e.reason, eligibility)
    } catch (e: ProviderObserverFailure) {
      stop.value = RuntimeBudgetStop(id, "OBSERVER_STORAGE_FAILURE", true)
      BudgetExecutionResult.StorageFailure(e.attemptId)
    } finally {
      if (foreground) withContext(NonCancellable) { lock.withLock { ledger.setForeground(id, false); active.remove(id) } }
    }
  }

  /** Explicit helper identity, sharing execution/lease/priority and accounting. Cache hits never enter here. */
  suspend fun <T> helper(identity: ExactModel, block: suspend () -> T): T {
    val parent = currentCoroutineContext()[ProviderExecutionContext]
      ?: throw ProviderAdmissionDenied("EXECUTION_CONTEXT_REQUIRED")
    val adapter = parent.lifecycle as? Adapter ?: throw ProviderAdmissionDenied("APP_EXECUTION_CONTEXT_REQUIRED")
    if (adapter.lease != null) {
      val j = adapter.lease.job
      if (identity.provider.name != j.helperProvider || identity.model != j.helperModel) throw ProviderAdmissionDenied("HELPER_NOT_ALLOWED")
    }
    // B3: l'helper usa un RouterServedModels isolato, cosi' un modello servito dall'helper non autorizza il padre e viceversa.
    val child = context(parent.executionId, "image-helper", identity, adapter.lease, adapter.uncapped, adapter.chat)
    return try {
      withContext(child + RouterServedModels()) { block() }
    } catch (limit: AiError.RateLimited) {
      // Storia e controllo immagini possono precedere l'orchestratore. Anche lì serve la categoria del limite.
      // Solo il limite condiviso del registro. La guardia dei gratuiti usa lo stesso tipo di
      // errore con freeModelCap e chi la chiama deve continuare a riconoscerla.
      if (!adapter.chat || limit.freeModelCap || limit.httpCode != null) throw limit
      throw dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure.of(limit, provider = identity.provider)
    }
  }

  private fun context(id: String, purpose: String, identity: ExactModel?, lease: JobLease?, uncapped: Boolean,
    chat: Boolean = lease == null && purpose == "chat") =
    ProviderExecutionContext(id, purpose, Adapter(id, purpose, identity, lease, uncapped, chat))

  private inner class Adapter(val id: String, val purpose: String, val identity: ExactModel?, val lease: JobLease?,
    val uncapped: Boolean, val chat: Boolean) : ProviderAttemptLifecycle {
    override suspend fun beforeAttempt(attempt: ProviderAttempt) {
      val wire = attempt.dispatch
      // F12.pampai.2a: dietro un router scelto dall'utente, anche il modello che il router ha servito al primo giro di
      // questa domanda (keepTurnModel), sullo stesso servizio; un modello concreto resta l'unico ammesso.
      val served = currentCoroutineContext()[RouterServedModels]
      fun allowed(model: String): Boolean = when (identity) {
        null -> model == wire.model
        else -> model == identity.model ||
          (attempt.webSearch && wire.provider == ProviderId.GROQ && identity.provider == ProviderId.GROQ && model == GroqProvider.SEARCH_MODEL) ||
          served?.allows(identity, wire.provider, model) == true
      }
      if (attempt.modelCandidates.isEmpty() || attempt.modelCandidates.any { !allowed(it) } ||
        (identity != null && (wire.provider != identity.provider || !allowed(wire.model)))) {
        throw ProviderAdmissionDenied("MODEL_NOT_ALLOWED")
      }
      if (checkFreeOnly?.invoke(attempt) != null) throw ProviderAdmissionDenied("FREE_ONLY")
      val bounds = boundsPolicy.bounds(attempt)
      val output = attempt.maxOutputTokens?.toLong()
      // Policy must explicitly cover reasoning/media; the encoded limit cannot have been dropped.
      val valid = bounds?.takeIf { it.inputTokens >= 0 && output != null && output > 0 && it.totalOutputTokens >= output }
      var admitted = false
      try {
        val doReserve: suspend (Long) -> Admission = { attemptNow ->
          ledger.reserve(AttemptReservation(attempt.attemptId, id, lease?.job?.id, lease?.job?.area ?: "interactive",
            wire.provider.name, wire.model, if (attempt.webSearch) "web-helper" else purpose, quota(wire.provider), lease?.job?.execution == "BACKGROUND",
            valid?.inputTokens, valid?.totalOutputTokens, jobFence = lease?.fence, jobOwner = lease?.owner,
            allowUncappedForeground = uncapped), attemptNow)
        }
        val guard = reserveGuard
        val result = if (guard != null) {
          guard(doReserve)
        } else {
          val now = clock()
          beforeReserveHook?.invoke(now)
          doReserve(now)
        }
        if (!result.admitted) {
          val denied = ProviderAdmissionDenied(result.reason)
          // Il trasporto avvolge gli errori degli osservatori. Attraversiamo quel confine col
          // diniego e restituiamo il limite all'orchestratore solo nel client della chat.
          if (chat && result.reason == "COOLDOWN" && result.retryAfterMillis != null) {
            denied.initCause(AiError.RateLimited(result.retryAfterMillis / 1000.0, RateLimitInfo.EMPTY,
              message = "Il servizio ha raggiunto il limite.", httpCode = null, providerMessage = null))
          }
          throw denied
        }
        admitted = true
        if (checkFreeOnly?.invoke(attempt) != null) throw ProviderAdmissionDenied("FREE_ONLY")
        lease?.let {
          val d = attempt.dispatch
          db.dispatches().insert(dev.pampa.pampai.core.assistant.db.DispatchAuditEntity(attemptId = attempt.attemptId,
            conversationId = it.job.conversationId ?: -1L, messageId = -1L, atMillis = System.currentTimeMillis(),
            provider = d.provider.name, model = d.model, requested = it.job.effort ?: "AUTO", resolved = d.resolved.name,
            effective = d.effective, support = d.support, adaptation = d.adaptation))
          if (checkFreeOnly?.invoke(attempt) != null) throw ProviderAdmissionDenied("FREE_ONLY")
        }
      } catch (t: Throwable) {
        val reason = when (t) {
          is ProviderAdmissionDenied -> t.reason
          is CancellationException -> "CANCELLED_BEFORE_DISPATCH"
          else -> "BEFORE_ATTEMPT_ERROR"
        }
        // Anche se la cancellazione arriva dopo il commit di Room in `ledger.reserve` e prima del ritorno al chiamante,
        // `releaseIfReserved` controlla la riga di questa esecuzione in NonCancellable e la liquida a zero (Sol V2).
        if (admitted || t !is ProviderAdmissionDenied) {
          releaseIfReserved(attempt.attemptId, reason)
        }
        throw t
      }
    }

    private suspend fun releaseIfReserved(attemptId: String, reason: String) {
      withContext(NonCancellable) {
        ledger.releaseIfReserved(attemptId, id, reason)
      }
    }

    override suspend fun afterAttempt(settlement: ProviderSettlement) {
      val now = clock()
      val r = settlement.rateLimit
      val observedDelay = listOfNotNull(settlement.retryAfterSec,
        r.resetRequestsSec?.takeIf { r.remainingRequests == 0 }, r.resetTokensSec?.takeIf { r.remainingTokens == 0 })
        .filter { it.isFinite() && it >= 0 }.maxOrNull()
      val rateLimited = settlement.httpStatus == 429
      if (observedDelay != null || rateLimited) {
        // Unknown reset: local bounded jitter, clearly labelled, never presented as provider reset.
        val delay = observedDelay?.times(1000)?.coerceAtMost((Long.MAX_VALUE - now).toDouble())?.toLong()
          ?: kotlin.random.Random.nextLong(30_000, 60_001)
        ledger.cooldown(quota(settlement.attempt.dispatch.provider), Math.addExact(now, delay),
          if (observedDelay != null) "OBSERVED_RETRY_ELIGIBILITY" else "LOCAL_BACKOFF_UNKNOWN_RESET")
      }
      val usage = settlement.usage
      val tokens = usage?.takeIf { it.promptTokens >= 0 && it.completionTokens >= 0 && it.totalTokens >= 0 }
        ?.let { maxOf(it.totalTokens.toLong(), it.promptTokens.toLong() + it.completionTokens) }
      // No configured currency/provenance authority exists yet. Money remains unknown, never zero.
      ledger.settle(settlement.attempt.attemptId, ObservedSettlement(settlement.attempt.attemptId,
        settlement.certainty.name, tokens, null, settlement.errorType))
    }
  }
  // Shared conservative bucket across key rotations: no secret/account identifiers persisted.
  private fun quota(provider: ProviderId) = "${provider.name}/configured-account"
}
