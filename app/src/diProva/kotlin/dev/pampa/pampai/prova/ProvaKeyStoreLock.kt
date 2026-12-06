package dev.pampa.pampai.prova

import kotlinx.coroutines.sync.Mutex

/**
 * Fila condivisa fra [CopioneReceiver] (`app/src/diProva`, presente in `debug` e `prova`) e
 * `KeysImportReceiver` (`app/src/debug`): un comando del copione e un import/clear delle chiavi non
 * toccano mai `AiKeyStore` contemporaneamente (C8 · Sol M2 + Neon N-08).
 */
internal object ProvaKeyStoreLock {
  val mutex = Mutex()
}
