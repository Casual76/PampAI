package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** La pagina conserva solo lo stato visibile e la revisione, mai la chiave o l'impronta. */
data class BillingSelection(val provider: ProviderId, val billing: AiKeyBilling, val revision: Long)

class TranscriptionBilling internal constructor(
  private val keys: AiKeyStore, private val states: PampaiKeyStates, private val parts: () -> TranscribeParts?,
) {
  @Inject constructor(keys: AiKeyStore, db: dagger.Lazy<PampaiDatabase>, hosting: PampaiAssistHosting) :
    this(keys, PampaiKeyStates(db::get), { hosting.transcriptionParts })

  companion object {
    /** Costruttore di prova con orologio controllabile, senza bisogno di un grafo `PampaiAssistHosting`. */
    fun forTest(
      keys: AiKeyStore,
      db: dagger.Lazy<PampaiDatabase>,
      clock: () -> Long = System::currentTimeMillis,
    ): TranscriptionBilling = TranscriptionBilling(keys, PampaiKeyStates(db::get, clock), { null })
  }

  suspend fun current(id: ProviderId): BillingSelection? = withContext(Dispatchers.IO) {
    KeyStoreWriteLock.mutex.withLock {
      if (!AiKeyBilling.applies(id)) return@withLock null
      val print = keys.fingerprint(id) ?: return@withLock null
      val state = states.observe(id, print, keys.billing(id))
      BillingSelection(id, state.billing, state.revision)
    }
  }

  suspend fun set(selection: BillingSelection, billing: AiKeyBilling): Boolean = withContext(Dispatchers.IO) {
    val id = selection.provider
    require(AiKeyBilling.applies(id) && billing != AiKeyBilling.Unknown)
    KeyStoreWriteLock.mutex.withLock {
      val print = keys.fingerprint(id) ?: return@withLock false
      val state = states.observe(id, print, keys.billing(id))
      if (state.revision != selection.revision || state.billing != selection.billing) return@withLock false
      withContext(NonCancellable) {
        if (!keys.setBilling(id, billing, print)) return@withContext false
        states.recordBilling(id, print, billing)
        parts()?.let { p ->
          synchronized(p.jobs) {
            for (job in p.jobs.all()) {
              if (job.finished || job.reason != TranscribeChoices.BILLING) continue
              val target = p.jobs.savedTarget(job) ?: continue
              if (target.provider == id) p.host.billingChanged(job.packageName, job.jobId)
            }
          }
        }
        true
      }
    }
  }
}
