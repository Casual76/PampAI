package dev.pampa.pampai.core.assistant.voice

import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * La conferma a voce: quando un'azione aspetta il si' e la domanda era arrivata a voce, Aria legge
 * "…Confermo?" e ascolta sei secondi; "si'" e "no" risolvono il cancello, il resto ripete una volta
 * e poi lascia i tasti (che restano a schermo comunque, con la scadenza dei 60 secondi).
 */
@Singleton
class VoiceConfirmation @Inject constructor(
  private val stt: DualSttEngine,
  private val speaker: AriaSpeaker,
) {

  /** Solo l'ultima domanda a voce conserva il microfono. Le altre hanno ancora i loro tasti. */
  fun attach(scope: CoroutineScope, current: StateFlow<PendingConfirmation?>, microphone: Mutex, resolve: (Long, Boolean) -> Unit) {
    scope.launch {
      current.collectLatest { pending ->
        if (pending != null) ask(pending, current, microphone, resolve)
      }
    }
  }

  private suspend fun ask(
    pending: PendingConfirmation,
    current: StateFlow<PendingConfirmation?>,
    microphone: Mutex,
    resolve: (Long, Boolean) -> Unit,
  ) {
    speaker.speakNow("${pending.title.trimEnd('?', '.')}. Confermo?")
    // Il telefono legge la frase: si aspetta che finisca prima di aprire il microfono, o si ascolta se stesso.
    delay(600)
    while (speaker.speaking.value) delay(100)
    repeat(2) { attempt ->
      if (current.value?.id != pending.id) return
      val heard = runCatching {
        microphone.withLock {
          if (current.value?.id != pending.id) return
          stt.listen(initialSilenceMillis = 5_000, maxDurationMillis = 6_000)
        }
      }.getOrNull()?.text ?: return
      if (current.value?.id != pending.id) return
      when (YesNo.parse(heard)) {
        true -> { resolve(pending.id, true); return }
        false -> { resolve(pending.id, false); return }
        null -> if (attempt == 0) {
          speaker.speakNow("Sì o no?")
          delay(600)
          while (speaker.speaking.value) delay(100)
        }
      }
    }
  }
}
