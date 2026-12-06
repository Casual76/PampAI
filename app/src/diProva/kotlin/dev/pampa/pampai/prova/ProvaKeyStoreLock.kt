package dev.pampa.pampai.prova

import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import kotlinx.coroutines.sync.Mutex

/**
 * Fila condivisa fra [CopioneReceiver] (`app/src/diProva`, presente in `debug` e `prova`),
 * `KeysImportReceiver` (`app/src/debug`) e le scritture UI (`AssistantSettingsViewModel`): delega a
 * [KeyStoreWriteLock.mutex] cosi' nessun comando del copione o import puo' intrecciarsi con un salvataggio reale
 * (C8 · Sol M2 + Neon N-08 + Sol V3).
 */
internal object ProvaKeyStoreLock {
  val mutex: Mutex get() = KeyStoreWriteLock.mutex
}
