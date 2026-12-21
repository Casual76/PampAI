package dev.pampa.pampai.core.assistant.cards

import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri

/**
 * F12.pampai.7b · La sola scheda principale selezionata per una risposta, con metadati verificati dell'app.
 */
data class SelectedSmartCard(
  val card: SmartCard,
  val receipt: ToolReceipt,
  val appPackage: String?,
  val appLabel: String?,
  val openUri: String?,
)

/**
 * F12.pampai.7b · Regola della scheda unica per risposta (scelta B):
 * - mai su `locked` né in «Dalle app» (`external`);
 * - ignora ricevute non concluse (`!settled`), `ToolOutcome.ERROR`, schede invalide;
 * - deduplica `places/place` se la risposta ha gia' la cartolina mappa (`sources.place != null`);
 * - sceglie al piu' 1 scheda: `WeatherAlert` (3) > scrittura confermata (2) > lettura (1); a parita' vince l'ultima ricevuta valida;
 * - `appPackage` / `appLabel` solo da `sources.apps` (catalogo verificato) o mapping di sistema fissi;
 * - `openUri` solo se verificato da `SafeSourceUri.deepLink` (o `AnswerSources.calendarEventUri` per il calendario di sistema).
 */
object SmartCardSelector {

  private const val PRIORITY_ALERT = 3
  private const val PRIORITY_WRITE = 2
  private const val PRIORITY_READ = 1

  private data class Candidate(
    val card: SmartCard,
    val rawCard: ToolCard,
    val receipt: ToolReceipt,
    val priority: Int,
  )

  private data class VerifiedApp(
    val appPackage: String?,
    val appLabel: String?,
    val system: String?,
  )

  fun select(
    receipts: List<ToolReceipt>,
    sources: AnswerSourceSet,
    locked: Boolean = false,
    external: Boolean = false,
  ): SelectedSmartCard? {
    if (locked || external) return null
    var best: Candidate? = null
    for (receipt in receipts) {
      if (!receipt.settled) continue
      if (receipt.result.outcome == ToolOutcome.ERROR) continue
      val rawCard = receipt.result.card?.validated() ?: continue
      val referenceTime = receipt.createdAtMillis.takeIf { it > 0L }
        ?: receipt.updatedAtMillis.takeIf { it > 0L }
        ?: 0L
      val parsed = SmartCardCatalog.parse(rawCard, referenceTime) ?: continue
      if (parsed is SmartCard.PlaceCard && sources.place != null) continue
      val priority = priorityOf(parsed, receipt)
      if (best == null || priority >= best.priority) {
        best = Candidate(parsed, rawCard, receipt, priority)
      }
    }
    val winner = best ?: return null
    val app = resolveApp(winner.receipt, winner.rawCard, sources)
    val openUri = resolveOpenUri(winner.card, winner.rawCard, app)
    return SelectedSmartCard(
      card = winner.card,
      receipt = winner.receipt,
      appPackage = app.appPackage,
      appLabel = app.appLabel,
      openUri = openUri,
    )
  }

  private fun priorityOf(card: SmartCard, receipt: ToolReceipt): Int = when {
    card is SmartCard.WeatherAlert -> PRIORITY_ALERT
    receipt.isWrite && receipt.result.outcome != ToolOutcome.UNCERTAIN -> PRIORITY_WRITE
    else -> PRIORITY_READ
  }

  private fun resolveApp(receipt: ToolReceipt, rawCard: ToolCard, sources: AnswerSourceSet): VerifiedApp {
    // 1. Corrispondenza diretta per toolName nelle fonti verificate della risposta.
    val directMatches = sources.apps.filter { it.toolName == receipt.toolName }
    val exact = directMatches.firstOrNull { rawCard.open != null && it.uri == rawCard.open } ?: directMatches.firstOrNull()
    if (exact != null) {
      if (exact.system != null) {
        return fromSystem(exact.system) ?: VerifiedApp(null, null, null)
      }
      val pkg = exact.appPackage?.takeIf(SafeSourceUri::isPackageName)
      if (pkg != null) {
        return VerifiedApp(pkg, AnswerSources.clean(exact.appLabel, AnswerSources.MAX_LABEL) ?: pkg, null)
      }
    }

    // 2. Fonti di sistema fisse (Calendario, Orologio, Fluidify), come in AnswerSources.appSourcesOf.
    systemFromReceipt(receipt)?.let { return it }

    // 3. App del ponte gia' deduplicata in AnswerSourceCollector sotto un altro tool della stessa app:
    //    solo corrispondenza verificata su operation.source oppure su URI open univoco.
    val bridgeApps = sources.apps.filter { it.system == null && SafeSourceUri.isPackageName(it.appPackage) }
    val opSource = receipt.result.operation?.source?.takeIf(SafeSourceUri::isPackageName)
    if (opSource != null) {
      bridgeApps.firstOrNull { it.appPackage == opSource }?.let { matched ->
        return VerifiedApp(opSource, AnswerSources.clean(matched.appLabel, AnswerSources.MAX_LABEL) ?: opSource, null)
      }
    }
    rawCard.open?.let { open ->
      val matchingByUri = bridgeApps.filter { it.uri == open }
      val uniquePkg = matchingByUri.mapNotNull { it.appPackage }.distinct().singleOrNull()
      if (uniquePkg != null) {
        val label = matchingByUri.firstOrNull { it.appPackage == uniquePkg }?.appLabel
        return VerifiedApp(uniquePkg, AnswerSources.clean(label, AnswerSources.MAX_LABEL) ?: uniquePkg, null)
      }
    }

    return VerifiedApp(null, null, null)
  }

  private fun fromSystem(system: String?): VerifiedApp? = when (system) {
    AnswerSources.SYSTEM_CALENDAR -> VerifiedApp(null, "Calendario", AnswerSources.SYSTEM_CALENDAR)
    AnswerSources.SYSTEM_CLOCK -> VerifiedApp(null, "Orologio", AnswerSources.SYSTEM_CLOCK)
    AnswerSources.SYSTEM_FLUIDIFY -> VerifiedApp(AnswerSources.FLUIDIFY_PACKAGE, "Fluidify", AnswerSources.SYSTEM_FLUIDIFY)
    else -> null
  }

  private fun systemFromReceipt(receipt: ToolReceipt): VerifiedApp? {
    val result = receipt.result
    val isCalendar = result.sources.any { it.id == AnswerSources.SYSTEM_CALENDAR } ||
      result.entities.any { it.source == AnswerSources.SYSTEM_CALENDAR }
    if (isCalendar) return fromSystem(AnswerSources.SYSTEM_CALENDAR)
    if (result.sources.any { it.id == AnswerSources.SYSTEM_CLOCK }) return fromSystem(AnswerSources.SYSTEM_CLOCK)
    val isFluidify = result.sources.any { it.id == AnswerSources.SYSTEM_FLUIDIFY } ||
      result.entities.any { it.source == AnswerSources.SYSTEM_FLUIDIFY || (it.source == "spotify" && it.type == "playlist") }
    if (isFluidify) return fromSystem(AnswerSources.SYSTEM_FLUIDIFY)
    return null
  }

  private fun resolveOpenUri(card: SmartCard, rawCard: ToolCard, app: VerifiedApp): String? {
    if (app.system == AnswerSources.SYSTEM_CALENDAR) {
      return (card as? SmartCard.CalendarEvent)?.let { AnswerSources.calendarEventUri(it.id) }
    }
    val pkg = app.appPackage ?: return null
    return SafeSourceUri.deepLink(rawCard.open, pkg)?.toString()
  }
}
