package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Correzioni dopo il collaudo sul Tab S9, giro 2 (N5) · La scelta del modello letta e poi riscritta, una alla volta.
 *
 * `AiSettingsStore` (engine) non ha un aggiornamento atomico della scelta (niente sul modello di `DataStore.updateData`):
 * solo `current()` e poi `setModelStyle(…)`, due passi. Fra i due, un altro scrittore puo' passare, e la copia letta prima
 * gli cancella quello che ha scritto: `FreeOnlyStartupStep` (che scrive `freeOnly`) poteva cancellare il `tipShown` appena
 * scritto dalla chat, e il consiglio tornava dopo un riavvio. Qui i due passi stanno sotto un lucchetto solo per tutta
 * l'app, che prendono tutti gli scrittori di PampAI che leggono e riscrivono un campo della scelta.
 *
 * Restano fuori le impostazioni e la scelta guidata (`applyModelStyleNow`, `saveModelStyle`): scrivono una scelta intera
 * fatta dalla persona (`chosen`), e dopo una scelta il consiglio non compare piu', con o senza `tipShown`. Nota per
 * l'engine nel report: un `updateModelStyle { … }` atomico chiuderebbe anche quella finestra.
 */
object ModelStyleEdits {
  private val lock = Mutex()

  /** Rilegge la scelta e la riscrive cambiata da [change], senza che un altro scrittore di PampAI passi in mezzo. */
  suspend fun update(store: AiSettingsStore, change: (AiModelStyleChoice) -> AiModelStyleChoice) {
    lock.withLock { store.setModelStyle(change(store.current().modelStyle)) }
  }
}
