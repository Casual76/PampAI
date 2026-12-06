package dev.pampa.pampai.core.assistant.runtime

import kotlinx.coroutines.sync.Mutex

/**
 * Serializza le scritture su `AiKeyStore` in PampAI (impostazioni/onboarding UI, `KeysImportReceiver` in debug e
 * `CopioneReceiver` in `diProva`) cosi' un controllo-e-scrittura del copione (`saveFake` / `removeFake`) non puo'
 * intrecciarsi con un salvataggio reale dalla UI e cancellare o sovrascrivere una chiave appena salvata (Sol V3).
 */
object KeyStoreWriteLock {
  val mutex = Mutex()
}
