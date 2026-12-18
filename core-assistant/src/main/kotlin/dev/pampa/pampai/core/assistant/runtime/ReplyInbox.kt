package dev.pampa.pampai.core.assistant.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReplyBatch(val ids: List<Long>, val failed: Set<Long>)

/** Dopo la finestra di 400 ms restano solo gli id. Il richiamo per la notifica è temporaneo. */
class ReplyInbox(private val scope: CoroutineScope, private val inApp: () -> Boolean = { true }) {
  private class Pending(val failed: Boolean, val onExit: suspend () -> Unit)
  private val ids = MutableStateFlow<Set<Long>>(emptySet())
  val unread = ids.asStateFlow()
  private val events = Channel<ReplyBatch>(Channel.BUFFERED)
  val notices = events.receiveAsFlow()
  private val batch = linkedMapOf<Long, Pending>()
  private var scheduled = false

  @Synchronized fun open(id: Long) {
    ids.value -= id
    batch.remove(id)
  }

  /** Vero quando spetta al servizio inviare la notifica di sistema. */
  @Synchronized fun complete(
    id: Long,
    visible: Boolean,
    foreground: Boolean,
    failed: Boolean = false,
    onExit: suspend () -> Unit = {},
  ): Boolean {
    batch.remove(id)
    if (visible && foreground) return false
    ids.value += id
    if (!foreground) return true
    batch[id] = Pending(failed, onExit)
    if (!scheduled) {
      scheduled = true
      scope.launch {
        delay(400)
        val ready = synchronized(this@ReplyInbox) {
          scheduled = false
          batch.toMap().also { batch.clear() }
        }
        if (ready.isEmpty()) return@launch
        if (inApp()) {
          events.send(ReplyBatch(ready.keys.toList(), ready.filterValues { it.failed }.keys.toSet()))
        } else {
          ready.values.forEach { it.onExit() }
        }
      }
    }
    return false
  }
}
