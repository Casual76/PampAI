package dev.pampa.pampai.core.assistant.assist.files

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * F12.pampai.4b · L7 (K6) · Il lavoro che una pagina conferma e che deve finire anche se la pagina si chiude (eliminare
 * una chat dei file, «Svuota tutto»): gira su uno scope dell'applicazione, su IO, `NonCancellable`, come le revoche di
 * `AssistRevocationCoordinator`. Chi aspetta puo' andarsene: il lavoro continua; il risultato (o l'errore) torna a chi c'e'.
 */
object AssistDurable {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  suspend fun <T> run(block: suspend () -> T): T = scope.async { withContext(NonCancellable) { block() } }.await()
}
