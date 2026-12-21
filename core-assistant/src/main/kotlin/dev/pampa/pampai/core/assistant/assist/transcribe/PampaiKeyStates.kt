package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.AiKeyStateEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.security.MessageDigest

/**
 * F12.pampai.5a · Lo stato delle chiavi per la trascrizione lunga (P-31c, decisioni G3 e H5), in `ai_key_states`.
 *
 * - **La revisione** (`AiAssistTranscribeService.keyRevision`): cresce a ogni chiave nuova e resta uguale fra i riavvii.
 *   Si accorge del cambio dall'impronta che l'engine tiene accanto alla chiave (`AiKeyStore.fingerprint`), di cui qui si
 *   salva **solo un'impronta in piu'** (mai la chiave, mai l'impronta dell'engine).
 * - **La fatturazione**: la fonte e' `AiKeyStore.billing` (l'engine la azzera quando la chiave cambia); la riga ne tiene la
 *   copia, cosi' una chiave nuova riparte da `unknown` anche qui.
 *
 * [observe] si chiama fuori dal filo principale, con l'impronta e la fatturazione lette dall'engine.
 */
class PampaiKeyStates(
  private val db: () -> PampaiDatabase,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  data class State(val revision: Long, val billing: AiKeyBilling)

  /** Allinea la riga di [provider] alla chiave di adesso ([fingerprint] null: nessuna chiave) e ne da' lo stato. */
  fun observe(provider: ProviderId, fingerprint: String?, billing: AiKeyBilling): State {
    val d = db()
    var state = State(0, billing)
    d.runInTransaction {
      val row = d.aiKeyStates().get(provider.id)
      if (fingerprint == null) {
        state = State(row?.keyRevision ?: 0, AiKeyBilling.Unknown)
        return@runInTransaction
      }
      val print = print(provider, fingerprint)
      val next = when {
        row == null -> AiKeyStateEntity(provider.id, print, 1, billing.id, clock())
        row.keyPrint != print -> AiKeyStateEntity(provider.id, print, row.keyRevision + 1, billing.id, clock())
        // `updatedAtMillis` resta legato all'installazione di questa impronta (serve anche a PhotoEditSettings per
        // azzerare vecchi avvisi 429 solo quando la chiave cambia davvero, non su un cambio di sola risposta fatturazione).
        row.billing != billing.id -> row.copy(billing = billing.id)
        else -> row
      }
      if (next !== row) d.aiKeyStates().upsert(next)
      state = State(next.keyRevision, AiKeyBilling.of(next.billing))
    }
    return state
  }

  /** La risposta dell'utente nel foglio della chiave, per la chiave con [fingerprint] (gia' salvata nell'engine). */
  fun recordBilling(provider: ProviderId, fingerprint: String, billing: AiKeyBilling) {
    observe(provider, fingerprint, billing)
  }

  internal fun matches(target: BillingTarget, fingerprint: String): Boolean {
    val row = db().aiKeyStates().get(target.provider.id) ?: return false
    return row.billing == AiKeyBilling.Unknown.id && row.keyRevision == target.revision &&
      row.keyPrint == target.print && target.print == print(target.provider, fingerprint)
  }

  private fun print(provider: ProviderId, fingerprint: String): String =
    MessageDigest.getInstance("SHA-256").digest("pampai.keystate|${provider.id}|$fingerprint".toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }.take(32)
}
