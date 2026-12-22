package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.cards.SelectedSmartCard
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.cards.SmartCardSelector
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.feature.assistant.chat.cards.SmartCardView

/**
 * La scheda di un timer dice gia' tutto (durata, nome, quando finisce, e apre Orologio): la riga dell'esito sotto la ripete.
 * Se l'esito e' dubbio o c'e' un errore la riga resta, perche' lo dice solo lei.
 */
internal fun timerSaidByCard(selected: SelectedSmartCard): Boolean =
  selected.card is SmartCard.ClockTimer && selected.receipt.result.error == null &&
    selected.receipt.result.outcome in setOf(ToolOutcome.ACCEPTED, ToolOutcome.COMPLETED)

/**
 * F12.pampai.7a + 7b (piano § .6, § .7b) · Le prove sotto il testo di una risposta, sempre nello stesso ordine:
 * la cartolina della mappa (al piu' una) → la scheda intelligente principale (al piu' una, [SmartCardView]) →
 * le ricevute → le app da cui viene la risposta e la pillola «Fonti · N». Dopo vengono le azioni, al piu' una
 * card e la fila dei chip (`AssistantMessage`). Lo stesso blocco, compatto, nel pop-up (`SessionCard`).
 *
 * @param locked il telefono e' bloccato: niente cartolina, scheda intelligente ne' app (solo le pagine web),
 *   anche per una risposta di prima.
 */
@Composable
internal fun AnswerEvidence(
  receipts: List<ToolReceipt>,
  sources: AnswerSourceSet,
  compact: Boolean = false,
  locked: Boolean = false,
) {
  val shown = remember(sources, locked) { AnswerSources.isolate(sources, external = false, locked = locked) }
  val selectedCard = remember(receipts, shown, locked) {
    SmartCardSelector.select(receipts, shown, locked = locked, external = false)
  }
  val visibleReceipts = remember(receipts, selectedCard) {
    if (selectedCard != null && (!selectedCard.receipt.isWrite || timerSaidByCard(selectedCard))) {
      receipts.filterNot { it.operationId == selectedCard.receipt.operationId }
    } else {
      receipts
    }
  }
  shown.place?.let { AnswerMapPostcard(it, height = if (compact) AnswerMapCompactHeight else AnswerMapHeight) }
  selectedCard?.let { SmartCardView(it, compact = compact) }
  if (!locked) ToolResultCards(visibleReceipts, shown.apps)
  val coveredTools = remember(visibleReceipts, shown, locked) {
    if (locked) emptySet()
    else visibleReceipts.filter { receiptVisible(it, shown.apps) }.mapTo(HashSet()) { it.toolName }
  }
  val coveredSources = remember(shown, selectedCard, locked) {
    if (locked || selectedCard == null || (selectedCard.appPackage == null && selectedCard.appLabel == null)) {
      emptySet()
    } else {
      val pkg = selectedCard.appPackage
      shown.apps.filterTo(HashSet()) { ref ->
        val sameUri = ref.uri == null || ref.uri == selectedCard.openUri
        if (pkg != null) {
          ref.appPackage == pkg && sameUri
        } else {
          ref.system != null && ref.toolName == selectedCard.receipt.toolName && sameUri
        }
      }
    }
  }
  AnswerSourcesRow(shown, coveredTools, coveredSources = coveredSources)
}
