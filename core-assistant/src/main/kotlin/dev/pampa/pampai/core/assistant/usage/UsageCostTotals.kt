package dev.pampa.pampai.core.assistant.usage

import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * F12.pampai.27a · Aggregazione onesta dei costi di un insieme di [UsageEvent], condivisa tra la pagina Consumi e lo
 * strumento `consumo` di Aria (N9).
 *
 * Regole invarianti:
 * - Un costo non noto (`OrigineCosto.IGNOTO` o `costUsd == null` non gratuito) non si somma mai come zero.
 * - Un addebito da verificare (`OrigineCosto.INCERTO`) non si somma mai come zero.
 * - Una stima (`OrigineCosto.STIMATO` o listino legacy) non si assimila mai a un addebito dichiarato ([declaredUsd]).
 */
data class UsageCostTotals(
  val declaredUsd: Double = 0.0,
  val declaredCount: Int = 0,
  val estimatedUsd: Double = 0.0,
  val estimatedCount: Int = 0,
  val freeCount: Int = 0,
  val unknownCount: Int = 0,
  val uncertainCount: Int = 0,
) {
  val hasDeclared: Boolean get() = declaredCount > 0 && declaredUsd > 0.0
  val hasEstimated: Boolean get() = estimatedCount > 0 && estimatedUsd > 0.0
  val hasMissingCosts: Boolean get() = unknownCount > 0 || uncertainCount > 0
  val hasOnlyFree: Boolean get() =
    freeCount > 0 && declaredCount == 0 && estimatedCount == 0 && unknownCount == 0 && uncertainCount == 0
  val isEmpty: Boolean get() =
    declaredCount == 0 && estimatedCount == 0 && freeCount == 0 && unknownCount == 0 && uncertainCount == 0

  companion object {
    fun of(events: Iterable<UsageEvent>): UsageCostTotals {
      var declaredUsd = 0.0
      var declaredCount = 0
      var estimatedUsd = 0.0
      var estimatedCount = 0
      var freeCount = 0
      var unknownCount = 0
      var uncertainCount = 0

      for (event in events) {
        val usd = event.costUsd?.takeIf { it.isFinite() && it >= 0.0 }
        when (event.costSource) {
          OrigineCosto.DICHIARATO -> if (usd != null && usd > 0.0) {
            declaredUsd += usd
            declaredCount++
          } else {
            unknownCount++
          }
          OrigineCosto.STIMATO -> if (usd != null && usd > 0.0) {
            estimatedUsd += usd
            estimatedCount++
          } else {
            unknownCount++
          }
          OrigineCosto.GRATUITO -> freeCount++
          OrigineCosto.IGNOTO -> unknownCount++
          OrigineCosto.INCERTO -> uncertainCount++
          null -> classifyLegacy(event, usd)?.let { kind ->
            when (kind) {
              LegacyKind.DECLARED -> {
                declaredUsd += usd!!
                declaredCount++
              }
              LegacyKind.ESTIMATED -> {
                estimatedUsd += usd!!
                estimatedCount++
              }
              LegacyKind.FREE -> freeCount++
              LegacyKind.UNKNOWN -> unknownCount++
            }
          }
          else -> unknownCount++
        }
      }
      return UsageCostTotals(
        declaredUsd = declaredUsd,
        declaredCount = declaredCount,
        estimatedUsd = estimatedUsd,
        estimatedCount = estimatedCount,
        freeCount = freeCount,
        unknownCount = unknownCount,
        uncertainCount = uncertainCount,
      )
    }

    private enum class LegacyKind { DECLARED, ESTIMATED, FREE, UNKNOWN }

    private fun classifyLegacy(event: UsageEvent, usd: Double?): LegacyKind {
      if (event.kind == RicevuteFoto.CONSUMO) {
        // Per le foto senza costSource esplicito: uno zero non provato non vale gratuito.
        return when {
          usd == null || usd == 0.0 -> LegacyKind.UNKNOWN
          event.provider == ProviderId.OPENROUTER -> LegacyKind.DECLARED
          else -> LegacyKind.ESTIMATED
        }
      }
      if (event.kind == "CORRECT" || event.provider == ProviderId.OPENROUTER) {
        return when {
          usd == null -> LegacyKind.UNKNOWN
          usd > 0.0 -> LegacyKind.DECLARED
          else -> LegacyKind.FREE
        }
      }
      return when {
        usd == null -> LegacyKind.UNKNOWN
        usd > 0.0 -> LegacyKind.ESTIMATED
        else -> LegacyKind.FREE
      }
    }

    /** Formato italiano per testi e strumenti di Aria: mai 0 per importi positivi piccolissimi. */
    fun formatUsd(usd: Double): String {
      if (!usd.isFinite() || usd < 0.0) return "non noto"
      if (usd == 0.0) return "0 USD"
      if (usd < 0.0001) return "< 0,0001 USD"
      val text = if (usd >= 0.01) {
        String.format(Locale.US, "%.2f", usd)
      } else {
        BigDecimal.valueOf(usd).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
      }
      return text.replace('.', ',') + " USD"
    }
  }
}
