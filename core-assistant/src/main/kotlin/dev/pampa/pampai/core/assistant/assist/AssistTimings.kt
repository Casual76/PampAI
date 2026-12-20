package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistOrigin
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Dall'ingresso nell'esecutore alla consegna dell'esito all'archivio. R38 non espone l'attesa prima del job. */
data class AssistTimeout(val step: Step, val observedMillis: Long) {
  enum class Step { ENTERED, PREPARING, WAITING, REASONING, RECEIVING, TOOL_STARTED, TOOL_FINISHED, WAITING_AFTER_TOOL }
}

/** Il collegamento vive solo nella chiamata. Il registro non trattiene mai il sink o la domanda. */
internal class TimedAssistSink(sink: AiAssistSink, val timing: AssistTiming) : AiAssistSink by sink

internal class AssistTiming(val owner: Int, val started: Long) {
  @Volatile private var step = AssistTimeout.Step.ENTERED
  private var tools = 0
  private var usedTool = false

  fun preparing() { step = AssistTimeout.Step.PREPARING }

  @Synchronized fun waiting() {
    step = if (usedTool) AssistTimeout.Step.WAITING_AFTER_TOOL else AssistTimeout.Step.WAITING
  }

  /** R39: il modello ha mandato pensieri ma ancora niente di utilizzabile. Del pensiero non si tiene niente. */
  fun reasoning() { step = AssistTimeout.Step.REASONING }

  fun received() { step = AssistTimeout.Step.RECEIVING }

  @Synchronized fun toolStarted() {
    usedTool = true
    tools++
    step = AssistTimeout.Step.TOOL_STARTED
  }

  @Synchronized fun toolFinished() {
    // Con più letture in parallelo l'uscita di una sola non chiude il passaggio.
    if (tools == 0) return
    tools--
    if (tools == 0) step = AssistTimeout.Step.TOOL_FINISHED
  }

  fun snapshot(now: Long) = AssistTimeout(step, now - started)
}

/**
 * Una sola tabella limitata per chiamate, scritture in attesa e misure visibili. Chiave esatta UUID
 * generata dall'host. Il numero dell'app serve solo a scartare (una collisione può togliere una
 * misura in più). Nessun riferimento al chiamante, alla pagina o ai dati dell'esecutore.
 */
internal class AssistTimings(
  private val scope: CoroutineScope,
  private val now: () -> Long,
) {
  private class Slot(val timing: AssistTiming) {
    var timeout: AssistTimeout? = null
    var saved = false
  }

  private val slots = linkedMapOf<UUID, Slot>()
  private var sweeping = false
  val changes = MutableStateFlow(0)

  // Solo il formato canonico prodotto da AiAssistHost. Niente ripieghi su app, orario o testo.
  private fun key(id: String): UUID? {
    if (id.length != 36) return null
    return runCatching { UUID.fromString(id) }.getOrNull()?.takeIf {
      it.version() == 4 && it.variant() == 2 && it.toString() == id
    }
  }

  @Synchronized fun start(call: AiAssistCall, sink: AiAssistSink): AiAssistSink {
    if (call.history != null || call.chat != null || call.untrusted ||
      call.origin != AiAssistOrigin.Foreground || call.task.kind != AiAssistTask.KindAnswer) return sink
    return runCatching {
      val id = key(call.requestId) ?: return sink
      val timing = AssistTiming(call.caller.packageName.hashCode(), now())
      if (drop(id)) return sink
      if (slots.size >= LIMIT) drop(slots.keys.first())
      slots[id] = Slot(timing)
      if (!sweeping) {
        sweeping = true
        scope.launch {
          var next = SWEEP_MILLIS
          while (next > 0) {
            delay(next)
            next = sweep()
          }
        }
      }
      TimedAssistSink(sink, timing)
    }.getOrDefault(sink)
  }

  /** R38 chiama record prima di annullare il job. Congela ora, prima di entrare nella FIFO. */
  @Synchronized fun finish(entry: AiAssistHistoryEntry): AssistTiming? {
    val id = key(entry.requestId) ?: return null
    val slot = slots[id] ?: return null
    if (slot.timeout == null && eligible(entry) && slot.timing.owner == entry.app.hashCode()) {
      val result = runCatching { slot.timing.snapshot(now()) }.getOrNull()
      if (result != null && result.observedMillis in 0L until KEEP_MILLIS) {
        slot.timeout = result
        return slot.timing
      }
    }
    drop(id)
    return null
  }

  /** Pubblica solo dopo l'upsert riuscito. Una revoca nel frattempo ha già tolto lo slot. */
  @Synchronized fun stored(timing: AssistTiming, saved: Boolean) {
    val slot = slots.values.firstOrNull { it.timing === timing } ?: return
    if (!saved) slots.values.remove(slot)
    else {
      slot.saved = true
      changes.value++
    }
  }

  /** L'annullamento può incrociare l'ingresso. Un timeout già consegnato a record resta congelato. */
  @Synchronized fun cancel(timing: AssistTiming) {
    slots.values.removeAll { it.timing === timing && it.timeout == null }
  }

  @Synchronized fun forEntry(entry: AiAssistHistoryEntry): AssistTimeout? {
    if (!eligible(entry)) return null
    return runCatching {
      val slot = slots[key(entry.requestId) ?: return null] ?: return null
      slot.timeout?.takeIf {
        slot.saved && slot.timing.owner == entry.app.hashCode() && now() - slot.timing.started in 0L until KEEP_MILLIS
      }
    }.getOrNull()
  }

  private fun eligible(entry: AiAssistHistoryEntry) = entry.outcome == AiAssistError.Timeout &&
    entry.kind == AiAssistTask.KindAnswer && entry.origin == AiAssistOrigin.Foreground && !entry.untrusted

  private fun drop(id: UUID): Boolean {
    val slot = slots.remove(id) ?: return false
    if (slot.saved) changes.value++
    return true
  }

  @Synchronized fun delete(id: String) { key(id)?.let(::drop) }
  @Synchronized fun deleteApp(app: String) = remove { it.owner == app.hashCode() }
  @Synchronized fun clear() = remove { true }

  @Synchronized private fun sweep(): Long {
    val time = runCatching { now() }.getOrNull()
    remove { time == null || time - it.started !in 0L until KEEP_MILLIS }
    sweeping = slots.isNotEmpty()
    if (!sweeping || time == null) return 0L
    // Notifica anche la pagina già aperta al primo termine, senza aspettare
    // il controllo periodico successivo per le richieste partite a pochi secondi di distanza.
    val first = slots.values.minOf { it.timing.started }
    return (KEEP_MILLIS - (time - first)).coerceIn(1L, SWEEP_MILLIS)
  }

  private fun remove(matches: (AssistTiming) -> Boolean) {
    if (slots.values.removeAll { matches(it.timing) }) changes.value++
  }

  private companion object {
    const val LIMIT = 32
    const val KEEP_MILLIS = 10 * 60_000L
    const val SWEEP_MILLIS = 30_000L
  }
}
