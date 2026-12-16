package dev.pampa.pampai.core.assistant.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Solo id in memoria. Finestra fissa per riunire risposte vicine senza rimandare l'avviso indefinitamente. */
class ReplyInbox(private val scope: CoroutineScope) {
  private val ids = MutableStateFlow<Set<Long>>(emptySet())
  val unread = ids.asStateFlow()
  private val events = MutableSharedFlow<List<Long>>(extraBufferCapacity = 4)
  val notices = events.asSharedFlow()
  private val batch = linkedSetOf<Long>()
  private var scheduled = false

  @Synchronized fun open(id: Long) {
    ids.value -= id
    batch.remove(id)
  }

  /** Vero quando spetta al servizio inviare la notifica di sistema. */
  @Synchronized fun complete(id: Long, visible: Boolean, foreground: Boolean): Boolean {
    if (visible && foreground) return false
    ids.value += id
    if (!foreground) return true
    batch += id
    if (!scheduled) {
      scheduled = true
      scope.launch {
        delay(400)
        synchronized(this@ReplyInbox) {
          scheduled = false
          if (batch.isNotEmpty()) events.tryEmit(batch.toList())
          batch.clear()
        }
      }
    }
    return false
  }
}
