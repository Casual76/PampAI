package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.provider.ProviderTransportStart
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Vale solo nel controllo preliminare del campo. Né la coda né la cache trattengono il ViewModel. */
private class DraftOwnership(val stillOwned: () -> Boolean) : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<DraftOwnership>

  fun verify() {
    if (!stillOwned()) throw DraftChanged()
  }
}

private class DraftChanged : CancellationException()

/** Dopo un'attesa la foto può essere stata tolta, ritagliata o lasciata in un'altra chat. */
internal suspend fun checkDraftOwnership() {
  val context = currentCoroutineContext()
  val owner = context[DraftOwnership] ?: return
  context.ensureActive()
  owner.verify()
}

/**
 * [stillOwned] legge solo stato sicuro anche dal thread del trasporto. Il controllo di R38 si ripete
 * su ogni tentativo, dopo le attese per il bilancio e la selezione. Restano gli osservatori del chiamante.
 */
suspend fun admitDraftPreflight(stillOwned: () -> Boolean, prepare: suspend () -> Unit): Boolean {
  if (!stillOwned()) return false
  val owner = DraftOwnership(stillOwned)
  val inherited = currentCoroutineContext()[ProviderTransportStart]
  val transport = ProviderTransportStart { attempt ->
    owner.verify()
    inherited?.onDispatch?.invoke(attempt)
  }
  return try {
    withContext(owner + transport) { prepare() }
    stillOwned()
  } catch (_: DraftChanged) {
    currentCoroutineContext().ensureActive()
    false
  }
}
