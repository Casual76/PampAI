package dev.pampa.pampai.feature.assistant.usage

import android.content.res.Resources
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSpend
import dev.pampa.pampai.core.assistant.usage.UsageCostTotals
import dev.pampa.pampai.core.assistant.usage.UsageEvent
import dev.pampa.pampai.feature.assistant.R
import java.math.BigDecimal
import java.math.RoundingMode

private val cent = BigDecimal.valueOf(1, 2)

internal fun aggregateUsageCosts(events: Iterable<UsageEvent>): UsageCostTotals = UsageCostTotals.of(events)

internal fun Resources.cost(usd: Double): String =
  if (usd.isFinite()) cost(BigDecimal.valueOf(usd)) else getString(R.string.ledger_unknown)

// Una spesa positiva, anche piccolissima, non deve sembrare gratuita.
private fun Resources.cost(usd: BigDecimal): String {
  if (usd.signum() > 0 && usd < cent) return getString(R.string.usage_under_cent, cost(cent))
  val amount = if (usd.signum() <= 0) BigDecimal.ZERO else usd.setScale(2, RoundingMode.HALF_UP)
  return getString(R.string.usage_dollars, amount.toPlainString().replace('.', ','))
}

internal fun Resources.listPrice(usd: Double): String = getString(R.string.usage_list_price, cost(usd))

/**
 * Valore mostrato nel riquadro «Speso»: solo importi dichiarati, mai stime sommate al dichiarato e mai «0 $» per
 * costi non noti o addebiti da verificare.
 */
internal fun Resources.spentStatLabel(summary: UsageSummary): String {
  val amounts = summary.amounts ?: return cost(summary.paidUsd)
  return when {
    amounts.isEmpty -> cost(0.0)
    amounts.hasDeclared -> cost(amounts.declaredUsd)
    amounts.uncertainCount > 0 && amounts.unknownCount == 0 && !amounts.hasEstimated -> "Da verificare"
    amounts.hasMissingCosts -> "Non noto"
    amounts.hasEstimated -> "Solo stime"
    amounts.hasOnlyFree -> "Gratuito"
    else -> cost(0.0)
  }
}

/** Riga di dettaglio sotto i contatori principali quando ci sono stime, costi non noti o addebiti da verificare. */
internal fun Resources.usageTotalsNote(summary: UsageSummary): String? {
  val amounts = summary.amounts
  if (amounts == null) {
    return if (summary.costUsd > summary.paidUsd) getString(R.string.usage_list_estimate, cost(summary.costUsd)) else null
  }
  if (!amounts.hasEstimated && !amounts.hasMissingCosts) return null
  return formatUsageAmounts(amounts, includeDeclared = amounts.hasDeclared)
}

/**
 * Etichetta onesta dei costi di un'app, un servizio o un modello: separa sempre dichiarato, stimato, gratuito,
 * costo non noto e addebito da verificare, senza mai assimilare importi mancanti a zero.
 */
internal fun Resources.formatUsageAmounts(
  amounts: UsageCostTotals,
  includeDeclared: Boolean = true,
  listPriceWhenOnlyEstimated: Boolean = false,
): String {
  if (amounts.isEmpty) return cost(0.0)
  if (amounts.hasOnlyFree) return "Gratuito"
  return buildList {
    if (includeDeclared && amounts.hasDeclared) {
      add("Dichiarato ${cost(amounts.declaredUsd)}")
    }
    if (amounts.hasEstimated) {
      val label = if (listPriceWhenOnlyEstimated && !amounts.hasDeclared && !amounts.hasMissingCosts && amounts.freeCount == 0) {
        listPrice(amounts.estimatedUsd)
      } else {
        "Stimato ${cost(amounts.estimatedUsd)}"
      }
      add(label)
    }
    if (amounts.freeCount > 0) {
      add(if (amounts.freeCount == 1) "1 gratuito" else "${amounts.freeCount} gratuiti")
    }
    if (amounts.unknownCount > 0) {
      add(if (amounts.unknownCount == 1) "Costo non noto" else "${amounts.unknownCount} costi non noti")
    }
    if (amounts.uncertainCount > 0) {
      add(if (amounts.uncertainCount == 1) "Addebito da verificare" else "${amounts.uncertainCount} addebiti da verificare")
    }
  }.joinToString(" · ")
}

internal fun Resources.spendSummary(spend: TranscriptionSpend, total: Boolean = false): String = buildList {
  fun amount(micros: Long) = cost(BigDecimal.valueOf(micros, 6))
  if (spend.unknown) add(getString(R.string.ledger_unknown))
  if (!spend.unknown || spend.spent > 0) {
    val label = when {
      spend.unknown -> R.string.ledger_known
      spend.estimated -> R.string.ledger_estimate
      total -> R.string.ledger_total
      else -> R.string.ledger_spent
    }
    add(getString(label, amount(spend.spent)))
  }
  if (spend.uncertain > 0) add(getString(R.string.ledger_uncertain, amount(spend.uncertain)))
  if (spend.reserved > 0) add(getString(R.string.ledger_reserved, amount(spend.reserved)))
}.joinToString(" · ")
