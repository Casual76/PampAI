package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.pampa.pampai.core.assistant.cards.SmartCardSelector
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.feature.assistant.chat.cards.SmartCardView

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
    if (selectedCard != null && !selectedCard.receipt.isWrite) {
      receipts.filterNot { it.operationId == selectedCard.receipt.operationId }
    } else {
      receipts
    }
  }
  shown.place?.let { AnswerMapPostcard(it, height = if (compact) AnswerMapCompactHeight else AnswerMapHeight) }
  selectedCard?.let { SmartCardView(it, compact = compact) }
  if (!locked) ToolResultCards(visibleReceipts, shown.apps)
  val covered = remember(visibleReceipts, shown, selectedCard, locked) {
    if (locked) {
      emptySet()
    } else {
      buildSet {
        visibleReceipts.filter { receiptVisible(it, shown.apps) }.forEach { add(it.toolName) }
        if (selectedCard != null && (selectedCard.appPackage != null || selectedCard.appLabel != null)) {
          add(selectedCard.receipt.toolName)
          val pkg = selectedCard.appPackage
          if (pkg != null) {
            shown.apps
              .filter { it.system == null && it.appPackage == pkg && (it.uri == null || it.uri == selectedCard.openUri) }
              .forEach { add(it.toolName) }
          }
        }
      }
    }
  }
  AnswerSourcesRow(shown, covered)
}
