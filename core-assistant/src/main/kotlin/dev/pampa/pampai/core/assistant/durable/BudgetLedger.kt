package dev.pampa.pampai.core.assistant.durable

import androidx.room.withTransaction
import dev.pampa.pampai.core.assistant.db.PampaiDatabase

/** Identificativo riservato al tetto giornaliero utente (Consumi AI-06), puramente additivo rispetto ai limiti di Profilo. */
const val USER_DAILY_CAP_ID = "spend-cap-daily"

/** La piu' lunga attesa creduta dopo un limite del servizio: nessuna schermata la puo' togliere. */
internal const val MAX_COOLDOWN_MILLIS = 24 * 3_600_000L

/**
 * Quando la quota [key] torna libera, o null. Un'attesa piu' lontana di [MAX_COOLDOWN_MILLIS] da [now] viene da un orologio
 * spostato o da una versione di prima: si accorcia e si salva, altrimenti non scorrerebbe mai. Dentro una transazione.
 */
internal suspend fun DurableDao.eligibility(key: String, now: Long): Long? {
  val row = cooldown(key) ?: return null
  val last = now + MAX_COOLDOWN_MILLIS
  if (row.eligibleAt > last) cooldown(row.copy(eligibleAt = last))
  return minOf(row.eligibleAt, last)
}

/** Integer micro-units in one configured currency; never floating-point prices. */
data class TariffProof(val id: String, val provider: String, val model: String, val expiresAt: Long,
  val inputPerToken: Long, val outputPerToken: Long, val boundedFeatureCharge: Long, val allFeaturesBounded: Boolean)
fun interface TariffValidator {
  fun trusted(proof: TariffProof): Boolean
  companion object { val Deny = TariffValidator { false } }
}
data class AttemptReservation(val attemptId: String, val executionId: String, val jobId: String?, val area: String,
  val provider: String, val model: String, val purpose: String, val quotaKey: String, val background: Boolean,
  val inputTokenBound: Long?, val outputTokenBound: Long?, val tariff: TariffProof? = null, val jobFence: Long? = null, val jobOwner: String? = null, val allowUncappedForeground: Boolean = false)
data class Admission(val admitted: Boolean, val reason: String, val attempt: BudgetAttempt? = null, val retryAfterMillis: Long? = null)
data class ObservedSettlement(val key: String, val certainty: String, val tokens: Long?, val money: Long?, val error: String? = null)

open class BudgetLedger(private val db: PampaiDatabase, private val tariffs: TariffValidator = TariffValidator.Deny, private val proofs: SourceProofValidator = SourceProofValidator.Deny) {
  private val dao get() = db.durable()
  open suspend fun configure(cap: BudgetCap) = db.withTransaction {
    require(cap.id.isNotBlank() && !cap.id.startsWith("area:") && cap.end > cap.start && cap.requests >= 0 && cap.tokens >= 0 && (cap.money == null || cap.money >= 0))
    dao.cap(cap)
  }
  open suspend fun removeCap(id: String) = db.withTransaction {
    require(id.isNotBlank())
    dao.deleteCap(id)
  }
  suspend fun setForeground(execution: String, active: Boolean) = db.withTransaction {
    require(execution.isNotBlank()); if (active) dao.foreground(ForegroundActivity(execution)) else dao.endForeground(execution)
  }
  /** Pass only verified provider/account Retry-After or reset eligibility. Never guesses midnight. */
  open suspend fun cooldown(quotaKey: String, eligibleAt: Long, reason: String) = db.withTransaction {
    val old = dao.cooldown(quotaKey)
    dao.cooldown(ProviderCooldown(quotaKey, maxOf(old?.eligibleAt ?: 0, eligibleAt), reason))
  }
  /** Recovery caller supplies only reconciled abandoned IDs; active IDs are excluded atomically by coordinator. */
  suspend fun foregroundExecutions(): List<String> = db.withTransaction { dao.foregroundExecutions() }
  /** Da chiedere anche prima di [reserve], che crede a quello che trova scritto. */
  suspend fun quotaEligibility(key: String, now: Long): Long = db.withTransaction { dao.eligibility(key, now) ?: 0L }
  suspend fun attempt(id: String) = db.withTransaction { dao.attempt(id) }
  open suspend fun reserve(request: AttemptReservation, now: Long): Admission = db.withTransaction {
    fun deny(reason: String) = Admission(false, reason)
    require(listOf(request.attemptId, request.executionId, request.provider, request.model, request.purpose, request.quotaKey).all { it.isNotBlank() })
    if (dao.attempt(request.attemptId) != null) return@withTransaction deny("DUPLICATE_ATTEMPT")
    val eligibleAt = dao.cooldown(request.quotaKey)?.eligibleAt
    if (eligibleAt != null && eligibleAt > now) {
      return@withTransaction Admission(false, "COOLDOWN", retryAfterMillis = eligibleAt - now)
    }
    if (request.background && dao.foregroundCount() > 0) return@withTransaction deny("FOREGROUND_PRIORITY")
    if (request.jobId != null) {
      val job = dao.job(request.jobId) ?: return@withTransaction deny("JOB_REQUIRED")
      if (job.fence != request.jobFence || job.owner != request.jobOwner || job.state != "RUNNING" || job.leaseUntil <= now || job.learningEpoch != (dao.state()?.epoch ?: 0L) || job.area != request.area || (job.execution == "BACKGROUND") != request.background) return@withTransaction deny("JOB_FENCE")
      if (job.conversationId != null && dao.durableConversation(job.conversationId) != 1) return@withTransaction deny("TEMPORARY_CONVERSATION")
      if (!((job.provider == request.provider && job.model == request.model) || (job.helperProvider == request.provider && job.helperModel == request.model))) return@withTransaction deny("JOB_MODEL_MISMATCH")
      for (v in dao.vectors(job.id)) {
        val g = dao.grant(v.grantId) ?: return@withTransaction deny("SOURCE_PROOF")
        if (!g.enabled || g.version != v.version || g.generationProof != v.generationProof || g.generationProof.isNullOrBlank() || (g.proofExpiresAt ?: 0) <= now || !proofs.valid(g, now)) return@withTransaction deny("SOURCE_PROOF")
      }
    }
    val allCaps = dao.caps()
    val researchGlobals = allCaps.filter { !it.backgroundOnly && it.id != USER_DAILY_CAP_ID }
    val caps = allCaps.filter { now >= it.start && now < it.end && (!it.backgroundOnly || request.background) }.toMutableList()
    val activeResearchGlobals = caps.filter { !it.backgroundOnly && it.id != USER_DAILY_CAP_ID }
    val uncappedByProfile = !request.background && request.allowUncappedForeground && researchGlobals.isEmpty()
    if (activeResearchGlobals.isEmpty() && !uncappedByProfile) return@withTransaction deny("NO_GLOBAL_WINDOW")
    val userDaily = allCaps.firstOrNull { it.id == USER_DAILY_CAP_ID }
    if (userDaily != null && (now < userDaily.start || now >= userDaily.end)) {
      return@withTransaction deny("USER_CAP_WINDOW_STALE")
    }
    if (uncappedByProfile && caps.isEmpty()) {
      // Zero is an internal storage placeholder, NEVER an observed token count or a bound.
      val row = BudgetAttempt(request.attemptId, request.executionId, request.jobId, request.area, request.provider, request.model,
        request.purpose, request.quotaKey, false, now, 0, null, chargedTokens = 0, chargedMoney = null, state = "UNCAPPED_UNKNOWN")
      dao.reserve(row)
      return@withTransaction Admission(true, "UNCAPPED_NO_GUARANTEE", row)
    }
    if (request.background) {
      if (caps.none { it.backgroundOnly }) return@withTransaction deny("NO_BACKGROUND_WINDOW")
      val area = dao.area(request.area) ?: return@withTransaction deny("SETUP_REQUIRED")
      if (!area.enabled || !area.setupComplete || now < area.windowStart || now >= area.windowEnd) return@withTransaction deny("SETUP_REQUIRED")
      if (dao.models(request.area).none { it.provider == request.provider && it.model == request.model }) return@withTransaction deny("MODEL_NOT_ALLOWED")
      val job = request.jobId?.let { dao.job(it) } ?: return@withTransaction deny("JOB_REQUIRED")
      if (job.fence != request.jobFence || job.owner != request.jobOwner || job.execution != "BACKGROUND" || job.area != request.area || job.state != "RUNNING" || job.leaseUntil <= now || job.learningEpoch != (dao.state()?.epoch ?: 0L)) return@withTransaction deny("JOB_FENCE")
      caps += BudgetCap("area:${area.area}", true, area.windowStart, area.windowEnd, area.requestCap, area.tokenCap, area.moneyCap)
    }
    val needsTokenOrMoneyBounds = caps.any { it.tokens < Long.MAX_VALUE || it.money != null }
    if (!needsTokenOrMoneyBounds) {
      if ((request.inputTokenBound != null && request.inputTokenBound < 0) ||
        (request.outputTokenBound != null && request.outputTokenBound < 0)) {
        return@withTransaction deny("INVALID_BOUND")
      }
      for (cap in caps) {
        val rows = dao.attempts(cap.start, cap.end).filter { (!cap.backgroundOnly || it.background) && (!cap.id.startsWith("area:") || it.area == request.area) }
        try {
          val usedRequests = rows.fold(0L) { acc, it -> Math.addExact(acc, it.chargedRequests) }
          if (Math.addExact(usedRequests, 1) > cap.requests) return@withTransaction deny("CAP_EXCEEDED")
        } catch (_: ArithmeticException) { return@withTransaction deny("OVERFLOW") }
      }
      // Request-only admission: zero is an internal placeholder, NEVER a verified token bound.
      val row = BudgetAttempt(request.attemptId, request.executionId, request.jobId, request.area, request.provider, request.model,
        request.purpose, request.quotaKey, request.background, now, 0, null, chargedTokens = 0, chargedMoney = null, state = "UNCAPPED_UNKNOWN")
      dao.reserve(row)
      return@withTransaction Admission(true, "RESERVED", row)
    }
    val input = request.inputTokenBound ?: return@withTransaction deny("UNBOUNDED_INPUT")
    val output = request.outputTokenBound ?: return@withTransaction deny("UNBOUNDED_OUTPUT")
    if (input < 0 || output < 0) return@withTransaction deny("INVALID_BOUND")
    val tokens = try { Math.addExact(input, output) } catch (_: ArithmeticException) { return@withTransaction deny("OVERFLOW") }
    val proof = request.tariff
    val money = if (proof != null && proof.provider == request.provider && proof.model == request.model && proof.expiresAt > now && proof.allFeaturesBounded && tariffs.trusted(proof) && proof.inputPerToken >= 0 && proof.outputPerToken >= 0 && proof.boundedFeatureCharge >= 0) {
      try { Math.addExact(Math.addExact(Math.multiplyExact(input, proof.inputPerToken), Math.multiplyExact(output, proof.outputPerToken)), proof.boundedFeatureCharge) }
      catch (_: ArithmeticException) { return@withTransaction deny("OVERFLOW") }
    } else null
    if (caps.any { it.money != null } && money == null) return@withTransaction deny("UNTRUSTED_OR_UNBOUNDED_TARIFF")
    for (cap in caps) {
      val rows = dao.attempts(cap.start, cap.end).filter { (!cap.backgroundOnly || it.background) && (!cap.id.startsWith("area:") || it.area == request.area) }
      try {
        val enforceTokens = cap.tokens < Long.MAX_VALUE
        if (enforceTokens && rows.any { it.state == "UNCAPPED_UNKNOWN" }) return@withTransaction deny("UNKNOWN_PRIOR_TOKENS")
        val usedRequests = rows.fold(0L) { acc, it -> Math.addExact(acc, it.chargedRequests) }
        if (Math.addExact(usedRequests, 1) > cap.requests) return@withTransaction deny("CAP_EXCEEDED")
        if (enforceTokens) {
          val usedTokens = rows.fold(0L) { acc, it -> Math.addExact(acc, it.chargedTokens) }
          if (Math.addExact(usedTokens, tokens) > cap.tokens) return@withTransaction deny("CAP_EXCEEDED")
        }
        val ceiling = cap.money
        if (ceiling != null) {
          if (rows.any { it.chargedMoney == null && it.chargedRequests != 0L }) return@withTransaction deny("UNKNOWN_PRIOR_MONEY")
          val usedMoney = rows.fold(0L) { acc, it -> Math.addExact(acc, it.chargedMoney ?: 0) }
          if (Math.addExact(usedMoney, requireNotNull(money)) > ceiling) return@withTransaction deny("MONEY_CAP_EXCEEDED")
        }
      } catch (_: ArithmeticException) { return@withTransaction deny("OVERFLOW") }
    }
    val row = BudgetAttempt(request.attemptId, request.executionId, request.jobId, request.area, request.provider, request.model, request.purpose, request.quotaKey,
      request.background, now, tokens, money, chargedTokens = tokens, chargedMoney = money, tariffId = proof?.id)
    dao.reserve(row); Admission(true, "RESERVED", row)
  }
  /** Unknown usage keeps every reserved bound. NOT_DISPATCHED releases only with no observed charge. */
  open suspend fun settle(attemptId: String, settlement: ObservedSettlement): BudgetAttempt = db.withTransaction {
    require(settlement.key.isNotBlank() && settlement.certainty in setOf("NOT_DISPATCHED", "MAY_HAVE_DISPATCHED", "RESPONSE_RECEIVED"))
    require(settlement.tokens == null || settlement.tokens >= 0); require(settlement.money == null || settlement.money >= 0)
    val old = requireNotNull(dao.attempt(attemptId))
    // Persist complete settlement fingerprint, so a reused callback key cannot hide conflicting usage.
    val fingerprint = listOf(settlement.key, settlement.certainty, settlement.tokens, settlement.money, settlement.error).joinToString("|") { it?.toString()?.let { s -> "${s.length}:$s" } ?: "null" }
    if (old.settlementKey != null) { require(old.settlementKey == fingerprint) { "Conflicting settlement" }; return@withTransaction old }
    val released = settlement.certainty == "NOT_DISPATCHED"
    require(!released || ((settlement.tokens ?: 0) == 0L && (settlement.money ?: 0) == 0L))
    val tokens = if (released) 0 else settlement.tokens ?: old.reservedTokens
    val money = if (released) 0L else settlement.money ?: old.reservedMoney
    val overrun = tokens > old.reservedTokens || (money != null && old.reservedMoney != null && money > old.reservedMoney)
    val row = old.copy(chargedRequests = if (released) 0 else 1, chargedTokens = tokens, chargedMoney = money,
      state = when { !released && old.state == "UNCAPPED_UNKNOWN" && settlement.tokens == null -> "UNCAPPED_UNKNOWN"; released -> "NOT_DISPATCHED"; old.state == "UNCAPPED_UNKNOWN" -> "UNCAPPED_OBSERVED"; overrun -> "OVERRUN"; settlement.tokens == null || (old.reservedMoney != null && settlement.money == null) -> "UNCERTAIN"; settlement.error != null -> "ERROR_OBSERVED"; else -> "SETTLED" },
      settlementKey = fingerprint, error = settlement.error)
    dao.attempt(row); row
  }

  /**
   * Liquida a zero una riserva di [executionId] se e' gia' stata persistita e non ancora chiusa
   * (es. cancellazione tra il commit di Room in [reserve] e la ripresa del chiamante, Sol V2).
   */
  suspend fun releaseIfReserved(attemptId: String, executionId: String, reason: String): Boolean = db.withTransaction {
    val old = dao.attempt(attemptId) ?: return@withTransaction false
    if (old.executionId != executionId || old.settlementKey != null) return@withTransaction false
    val settlement = ObservedSettlement(attemptId, "NOT_DISPATCHED", 0L, 0L, reason)
    val fingerprint = listOf(settlement.key, settlement.certainty, settlement.tokens, settlement.money, settlement.error)
      .joinToString("|") { it?.toString()?.let { s -> "${s.length}:$s" } ?: "null" }
    dao.attempt(old.copy(chargedRequests = 0, chargedTokens = 0, chargedMoney = 0L, state = "NOT_DISPATCHED", settlementKey = fingerprint, error = reason))
    true
  }
}
