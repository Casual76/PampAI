package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources

/**
 * F12.pampai.7a (piano § .6) · Le prove sotto il testo di una risposta, sempre nello stesso ordine: la cartolina della mappa
 * (al piu' una) → le ricevute → le app da cui viene la risposta e la pillola «Fonti · N». Dopo vengono le azioni, al piu' una
 * card e la fila dei chip (`AssistantMessage`). Lo stesso blocco, compatto, nel pop-up (`SessionCard`).
 *
 * @param locked il telefono e' bloccato: niente cartolina ne' app (solo le pagine web), anche per una risposta di prima.
 */
@Composable
internal fun AnswerEvidence(
  receipts: List<ToolReceipt>,
  sources: AnswerSourceSet,
  compact: Boolean = false,
  locked: Boolean = false,
) {
  val shown = remember(sources, locked) { AnswerSources.isolate(sources, external = false, locked = locked) }
  shown.place?.let { AnswerMapPostcard(it, height = if (compact) AnswerMapCompactHeight else AnswerMapHeight) }
  if (!locked) ToolResultCards(receipts, shown.apps)
  val covered = remember(receipts, shown, locked) {
    if (locked) emptySet() else receipts.filter { receiptVisible(it, shown.apps) }.mapTo(HashSet()) { it.toolName }
  }
  AnswerSourcesRow(shown, covered)
}
