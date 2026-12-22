package dev.pampa.pampai.feature.assistant.personality

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Le scritture della personalita' chieste dalla persona. Durano quanto l'app e non quanto la pagina: chi esce mentre si salva
 * e rientra subito ritrova il testo nuovo, lo stato «sto salvando» e l'esito. Tutto sul thread principale.
 */
@Singleton
class PersonalityWrites @Inject constructor() {
  internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val savingText = MutableStateFlow<String?>(null)

  /** L'ultimo testo mandato a «Salva» e non ancora scritto, o null. */
  val saving: StateFlow<String?> = savingText.asStateFlow()

  private val feedback = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
  val messages: SharedFlow<String> = feedback.asSharedFlow()

  /** Quanti «Salva» finora: con tre salvataggi in fila lo stato si spegne solo alla fine dell'ultimo, anche se il testo e' uguale. */
  private var saves = 0L

  internal suspend fun <T> saving(text: String, write: suspend () -> T): T {
    val mine = ++saves
    savingText.value = text
    try {
      return write()
    } finally {
      if (saves == mine) savingText.value = null
    }
  }

  internal fun say(message: String) {
    feedback.tryEmit(message)
  }
}
