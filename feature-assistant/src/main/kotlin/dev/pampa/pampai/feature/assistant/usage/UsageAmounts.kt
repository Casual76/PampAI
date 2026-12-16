package dev.pampa.pampai.feature.assistant.usage

import android.content.res.Resources
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSpend
import dev.pampa.pampai.feature.assistant.R
import java.math.BigDecimal
import java.math.RoundingMode

private val cent = BigDecimal.valueOf(1, 2)

internal fun Resources.cost(usd: Double): String =
  if (usd.isFinite()) cost(BigDecimal.valueOf(usd)) else getString(R.string.ledger_unknown)

// Una spesa positiva, anche piccolissima, non deve sembrare gratuita.
private fun Resources.cost(usd: BigDecimal): String {
  if (usd.signum() > 0 && usd < cent) return getString(R.string.usage_under_cent, cost(cent))
  val amount = if (usd.signum() <= 0) BigDecimal.ZERO else usd.setScale(2, RoundingMode.HALF_UP)
  return getString(R.string.usage_dollars, amount.toPlainString().replace('.', ','))
}

internal fun Resources.listPrice(usd: Double): String = getString(R.string.usage_list_price, cost(usd))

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
