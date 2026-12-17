package dev.pampa.pampai.core.assistant.runtime

import androidx.room.withTransaction
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.durable.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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

/**
 * F12.pampai.27a · Una modifica di foto da inviare **una volta sola**: di quale ricevuta, con quale modello e con quale
 * revisione del consenso. Nessun contenuto.
 */
internal class PhotoDispatch(
  val receiptKey: String,
  val provider: ProviderId,
  /** L'ID canonico, quello del catalogo. */
  val model: String,
  val consentRevision: Long,
  /** L'ultimo no di chi ha fatto il piano (scelta, chiave, gratuita'), o null. Si chiede prima e dopo la prenotazione. */
  val veto: suspend () -> String?,
  /** La riga dei consumi di un invio partito o forse partito. */
  val usage: (settlement: ProviderSettlement, durationMillis: Long) -> UsageEventEntity,
  /** Il conto e' rimasto aperto perche' Room non ha scritto, e questa esecuzione e' finita: ora lo puo' chiudere chi riconcilia. */
  val onUnsettled: () -> Unit = {},
)

/** I token detti dal servizio, se sono numeri possibili per una foto: gli stessi per il registro e per i consumi. */
internal fun ProviderSettlement.photoTokens(): Usage? =
  usage?.takeIf { listOf(it.promptTokens, it.completionTokens, it.totalTokens).all { n -> n in 0..10_000_000 } }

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
  /** Le esecuzioni vive. Si cambia con [lock], si legge anche senza. */
  private val active: MutableSet<String> = ConcurrentHashMap.newKeySet()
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

  /**
   * C'e' un lavoro vivo in primo piano? Una riga rimasta da uno finito, o da un processo morto, fermerebbe gli
   * aggiornamenti automatici fino al riavvio: si toglie qui. Se Room non la toglie la risposta resta si', e si richiede dopo.
   */
  suspend fun hasForeground(): Boolean = lock.withLock {
    val rows = ledger.foregroundExecutions()
    rows.any { it in active } || rows.any { !removed(it) }
  }
  private suspend fun removed(id: String): Boolean =
    try { ledger.setForeground(id, false); true } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

  /**
   * Fine di un'esecuzione. Un errore qui non prende il posto di quello che e' successo: la riga rimasta la toglie [hasForeground].
   * L'ID e la riga vanno via insieme, sotto [lock]: chi guarda non trova fra le abbandonate una che sta finendo.
   */
  private suspend fun end(id: String) = withContext(NonCancellable) {
    try { lock.withLock { active.remove(id); ledger.setForeground(id, false) } } catch (_: Exception) { }
  }

  suspend fun abandonedForeground(): List<String> = lock.withLock { ledger.foregroundExecutions().filter { it !in active } }
  /** Mette in pari le ricevute delle foto. Non tocca le esecuzioni **vive**; una finita senza conto la chiude, anche se e' nata qui. */
  internal suspend fun reconcilePhotos(receipts: RicevuteFoto) = receipts.riconcilia(ledger) { it in active }

  /** Explicit process-restart reconciliation. Never ends work owned by this live process; a row [hasForeground] already removed is fine. */
  suspend fun recoverAbandonedForeground(ids: Set<String>) = lock.withLock {
    require(ids.none { it in active })
    ledger.foregroundExecutions().filter { it in ids }.forEach { ledger.setForeground(it, false) }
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
      end(id)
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
        reserve(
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
      if (t is ProviderAdmissionDenied) stop.value = RuntimeBudgetStop(executionId, t.reason, false)
      try {
        if (admitted || t !is ProviderAdmissionDenied) {
          withContext(NonCancellable) { ledger.releaseIfReserved(attemptId, executionId, reason) }
        }
      } finally {
        end(executionId)
      }
      throw t
    }

    var dispatched = false
    try {
      val value = block { dispatched = true }
      withContext(NonCancellable) {
        arrived(executionId) { ledger.settle(attemptId, ObservedSettlement(attemptId, "RESPONSE_RECEIVED", null, null, null)) }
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
            val delay = observedDelay?.times(1000)?.coerceAtMost(MAX_COOLDOWN_MILLIS.toDouble())?.toLong()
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
      end(executionId)
    }
  }

  /** Scrive il conto di una risposta **arrivata**. Se Room non lo scrive la risposta resta buona: e' gia' pagata. */
  private suspend fun arrived(executionId: String, write: suspend () -> Unit): Boolean = try {
    write()
    true
  } catch (_: Exception) {
    stop.value = RuntimeBudgetStop(executionId, "OBSERVER_STORAGE_FAILURE", true)
    false
  }

  /** Come [BudgetLedger.reserve], con le attese troppo lontane gia' accorciate. */
  private suspend fun reserve(request: AttemptReservation, now: Long): Admission {
    ledger.quotaEligibility(request.quotaKey, now)
    return ledger.reserve(request, now)
  }

  /**
   * F12.pampai.27a · La via delle foto per le altre app: **una prenotazione, un trasporto, un saldo**.
   *
   * - L'id nel registro e' `foto/<chiave della ricevuta>`, quindi la stessa ricevuta non si prenota due volte, nemmeno dopo
   *   un riavvio o un annullamento: un invio dubbio non riparte mai.
   * - La quota e' `foto/<servizio>/<modello>`: un 429 ferma quel modello per le foto, non le chat e non gli altri modelli.
   *   Il tetto giornaliero (AI-06) e' quello di tutti, una richiesta per invio.
   * - Subito prima del primo byte si scrive nella ricevuta l'ora della partenza. Se non si scrive non si parte.
   * - Saldo, attesa e riga dei consumi stanno in una sola transazione. Nel registro il denaro resta ignoto.
   * - Una foto arrivata si consegna sempre, anche se il conto o la pulizia non si scrivono: il conto resta aperto e lo chiude
   *   la prossima [reconcilePhotos]. Un errore di scrittura **prima** della partenza invece ferma tutto.
   */
  internal suspend fun <T> photo(photo: PhotoDispatch, block: suspend () -> T): T {
    val id = "$process/foto/${UUID.randomUUID()}"
    val lane = PhotoLane(id, photo)
    try {
      lock.withLock { ledger.setForeground(id, true); active.add(id) }
      return withContext(ProviderExecutionContext(id, "image_edit", lane) + ProviderTransportStart(lane::onDispatch)) { block() }
    } catch (e: ProviderAdmissionDenied) {
      stop.value = RuntimeBudgetStop(id, e.reason, false)
      throw e
    } catch (e: ProviderObserverFailure) {
      stop.value = RuntimeBudgetStop(id, "OBSERVER_STORAGE_FAILURE", true)
      throw e
    } finally {
      active.remove(id)
      if (lane.unsettled) photo.onUnsettled()
      end(id)
    }
  }

  /** Quanto manca prima che [model] possa modificare un'altra foto; null se puo' adesso. */
  internal suspend fun photoWait(provider: ProviderId, model: String): Long? =
    clock().let { now -> (ledger.quotaEligibility(photoQuota(provider, model), now) - now).takeIf { it > 0 } }

  /**
   * I limiti globali salvati nel Profilo, anche scaduti o non ancora cominciati. Chiedono un massimo di token che per una
   * foto nessuno garantisce. Non contano il tetto giornaliero e i limiti dei soli aggiornamenti automatici.
   */
  internal suspend fun profileCaps(): List<BudgetCap> = db.durable().caps().filter { !it.backgroundOnly && it.id != USER_DAILY_CAP_ID }

  private inner class PhotoLane(val id: String, val photo: PhotoDispatch) : ProviderAttemptLifecycle {
    private val attemptId = RicevuteFoto.idTentativo(photo.receiptKey)
    private val quotaKey = photoQuota(photo.provider, photo.model)
    /** L'unico invio fisico ammesso, dopo la prenotazione. */
    @Volatile private var admitted: ProviderAttempt? = null
    private var startedAt = 0L
    /** Room non ha scritto il saldo o la liberazione. */
    @Volatile var unsettled = false
      private set

    override suspend fun beforeAttempt(attempt: ProviderAttempt) {
      val wire = attempt.dispatch
      // Anche se il registro lo rifiuterebbe: se qui sotto Room fallisse, si libererebbe il posto di quello gia' partito.
      if (admitted != null) throw ProviderAdmissionDenied("DUPLICATE_ATTEMPT")
      if (attempt.kind != ProviderAttemptKind.IMAGE_EDIT || wire.provider != photo.provider || wire.model != photo.model ||
        attempt.modelCandidates != listOf(photo.model) || attempt.toolCount != 0 || attempt.webSearch || attempt.documents) {
        throw ProviderAdmissionDenied("MODEL_NOT_ALLOWED")
      }
      photo.veto()?.let { throw ProviderAdmissionDenied(it) }
      var reserved = false
      try {
        // La ricevuta e la prenotazione nella stessa transazione: una modifica chiusa non prende un posto.
        val doReserve: suspend (Long) -> Admission = { now ->
          db.withTransaction {
            denial()?.let { Admission(false, it) } ?: reserve(
              AttemptReservation(attemptId, id, null, "interactive", wire.provider.name, wire.model, "image_edit", quotaKey,
                background = false, inputTokenBound = null, outputTokenBound = null, allowUncappedForeground = true), now)
          }
        }
        val guard = reserveGuard
        val result = if (guard != null) guard(doReserve) else clock().let { beforeReserveHook?.invoke(it); doReserve(it) }
        if (!result.admitted) throw ProviderAdmissionDenied(result.reason)
        reserved = true
        photo.veto()?.let { throw ProviderAdmissionDenied(it) }
        startedAt = System.nanoTime()
        admitted = attempt
      } catch (t: Throwable) {
        // Chi non e' ancora ammesso non riceve il saldo: la riserva, se c'e', si libera qui.
        if (reserved || t !is ProviderAdmissionDenied) withContext(NonCancellable) {
          account {
            ledger.releaseIfReserved(attemptId, id, when (t) {
              is ProviderAdmissionDenied -> t.reason
              is CancellationException -> "CANCELLED_BEFORE_DISPATCH"
              else -> "BEFORE_ATTEMPT_ERROR"
            })
          }
        }
        throw t
      }
    }

    private suspend fun account(write: suspend () -> Unit) = try { write() } catch (t: Throwable) { unsettled = true; throw t }

    private fun receipt() = db.imageEdits().receipt(photo.receiptKey)?.takeIf { it.state == AiAssistImageEdit.StateEditing }

    /** Dentro la transazione della prenotazione. Il consenso lo guarda l'ultimo istante, [onDispatch]. */
    private suspend fun denial(): String? = when {
      receipt() == null -> PHOTO_CLOSED
      profileCaps().isNotEmpty() -> PHOTO_PROFILE_CAP
      else -> null
    }

    /** Sul filo di rete, un attimo prima del primo byte. */
    fun onDispatch(attempt: ProviderAttempt) {
      if (attempt.attemptId != admitted?.attemptId) throw ProviderAdmissionDenied("DUPLICATE_ATTEMPT")
      if (db.imageEdits().markDispatch(photo.receiptKey, photo.consentRevision, clock()) != 1) {
        val open = receipt() ?: throw ProviderAdmissionDenied(PHOTO_CLOSED)
        throw ProviderAdmissionDenied(if (open.dispatchAtMillis != null) "DUPLICATE_ATTEMPT" else "CONSENT_REVOKED")
      }
    }

    override suspend fun afterAttempt(settlement: ProviderSettlement) {
      val tokens = settlement.photoTokens()?.let { maxOf(it.totalTokens.toLong(), it.promptTokens.toLong() + it.completionTokens) }
      val duration = (System.nanoTime() - startedAt) / 1_000_000
      val write: suspend () -> Unit = { db.withTransaction {
        val first = requireNotNull(ledger.attempt(attemptId)).settlementKey == null
        // Uguale a quello gia' scritto: non cambia niente. Diverso: lancia.
        ledger.settle(attemptId, ObservedSettlement(attemptId, settlement.certainty.name, tokens, null, settlement.errorType))
        if (!first) return@withTransaction
        photoDelay(settlement)?.let { (millis, reason) -> ledger.cooldown(quotaKey, clock() + millis, reason) }
        if (settlement.certainty != ProviderDispatchCertainty.NOT_DISPATCHED) db.usageEvents().insert(photo.usage(settlement, duration))
      } }
      if (settlement.outcome != ProviderAttemptOutcome.SUCCESS) account(write) else if (!arrived(id, write)) unsettled = true
    }
  }

  /** L'attesa dopo un 429, con le regole della chat: quella detta dal servizio (al massimo un giorno), o un ritardo prudente. */
  private fun photoDelay(settlement: ProviderSettlement): Pair<Long, String>? {
    val limits = settlement.rateLimit
    val observed = listOfNotNull(settlement.retryAfterSec, limits.resetRequestsSec?.takeIf { limits.remainingRequests == 0 },
      limits.resetTokensSec?.takeIf { limits.remainingTokens == 0 }).filter { it.isFinite() && it >= 0 }.maxOrNull()
    return when {
      observed != null -> (observed * 1000).coerceAtMost(MAX_COOLDOWN_MILLIS.toDouble()).toLong() to "OBSERVED_RETRY_ELIGIBILITY"
      settlement.httpStatus == 429 || settlement.applicationStatus == 429 ->
        kotlin.random.Random.nextLong(30_000, 60_001) to "LOCAL_BACKOFF_UNKNOWN_RESET"
      else -> null
    }
  }

  private fun photoQuota(provider: ProviderId, model: String) = "${RicevuteFoto.PREFISSO}${provider.id}/$model"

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
        val now = clock()
        listOfNotNull(job.provider, job.helperProvider).map { ledger.quotaEligibility(quota(ProviderId.valueOf(it)), now) }
          .maxOrNull()?.takeIf { it > now }
      } else null
      BudgetExecutionResult.Yielded(e.reason, eligibility)
    } catch (e: ProviderObserverFailure) {
      stop.value = RuntimeBudgetStop(id, "OBSERVER_STORAGE_FAILURE", true)
      BudgetExecutionResult.StorageFailure(e.attemptId)
    } finally {
      if (foreground) end(id)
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
          reserve(AttemptReservation(attempt.attemptId, id, lease?.job?.id, lease?.job?.area ?: "interactive",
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

    /** Senza saldo una risposta arrivata resta nel registro come alla prenotazione: una richiesta fatta, che i limiti contano. */
    override suspend fun afterAttempt(settlement: ProviderSettlement) {
      if (settlement.outcome != ProviderAttemptOutcome.SUCCESS) account(settlement) else arrived(id) { account(settlement) }
    }

    private suspend fun account(settlement: ProviderSettlement) {
      val now = clock()
      val r = settlement.rateLimit
      val observedDelay = listOfNotNull(settlement.retryAfterSec,
        r.resetRequestsSec?.takeIf { r.remainingRequests == 0 }, r.resetTokensSec?.takeIf { r.remainingTokens == 0 })
        .filter { it.isFinite() && it >= 0 }.maxOrNull()
      val rateLimited = settlement.httpStatus == 429
      if (observedDelay != null || rateLimited) {
        // Unknown reset: local bounded jitter, clearly labelled, never presented as provider reset.
        val delay = observedDelay?.times(1000)?.coerceAtMost(MAX_COOLDOWN_MILLIS.toDouble())?.toLong()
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

  internal companion object {
    /** Il no per un limite globale salvato nel Profilo. */
    const val PHOTO_PROFILE_CAP = "PROFILE_CAP"

    /** Il no per una modifica chiusa nel frattempo, di solito annullata. */
    const val PHOTO_CLOSED = "RECEIPT_CLOSED"
  }
}
