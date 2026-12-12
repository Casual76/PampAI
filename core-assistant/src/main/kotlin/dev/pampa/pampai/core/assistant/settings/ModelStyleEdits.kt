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
 * Anche la guida e le impostazioni possono mandare una copia precedente alla comparsa della card.
 * La scelta della persona prevale in tutti i campi tranne il segno «gia' mostrato», che non si cancella.
 */
object ModelStyleEdits {
  private val lock = Mutex()

  /** Anche quando [write] applica lo stile ai modelli, il lucchetto copre fino all'ultima scrittura dell'engine. */
  suspend fun update(
    store: AiSettingsStore,
    write: suspend (AiModelStyleChoice) -> Unit = store::setModelStyle,
    change: (AiModelStyleChoice) -> AiModelStyleChoice,
  ): AiModelStyleChoice = lock.withLock {
    val saved = store.current().modelStyle
    val next = change(saved)
    write(if (saved.tipShown) next.copy(tipShown = true) else next)
    saved
  }
}
