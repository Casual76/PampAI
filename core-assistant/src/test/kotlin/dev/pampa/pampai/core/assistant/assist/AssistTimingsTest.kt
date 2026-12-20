package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistOrigin
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.pampa.pampai.core.assistant.assist.AssistTimeout.Step
import java.lang.reflect.Modifier
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistTimingsTest {
  private val sink = RecordingSink()
  private fun request(
    id: String = UUID.randomUUID().toString(),
    app: String = CALLER,
    history: String? = null,
    chat: AiAssistChatTurn? = null,
    untrusted: Boolean = false,
    origin: String = AiAssistOrigin.Foreground,
    kind: String = AiAssistTask.KindAnswer,
  ) = AiAssistCall(id, AiAssistCaller(app, "sentinella-app"), AiAssistTask(kind, "sentinella-domanda"),
    null, AiAssistRequest.ToolsNone, "it", 60_000, chat = chat, history = history, untrusted = untrusted, origin = origin)

  private fun row(call: AiAssistCall) = AiAssistHistoryEntry(
    call.requestId, call.caller.packageName, call.caller.label, 123, call.task.kind, null, call.task.text,
    1, null, "sentinella-risposta", emptyList(), AiAssistError.Timeout,
  )

  @Test fun exclusionsDoNotReadClock() = runTest {
    var reads = 0
    val times = AssistTimings(backgroundScope) { ++reads; 0L }
    val chat = AiAssistChatTurn("chat", false, null, null, null)
    listOf(
      request(history = AiAssistRequest.HistoryNone),
      request(history = AiAssistRequest.HistoryFull, chat = chat),
      request(chat = chat),
      request(untrusted = true),
      request(origin = AiAssistOrigin.Background),
      request(kind = AiAssistTask.KindRewrite),
      request(kind = AiAssistTask.KindSummarize),
      request(id = "id-non-dell-ospite"),
    ).forEach {
      assertSame(sink, times.start(it, sink))
      assertNull(times.finish(row(it)))
    }
    assertNull(times.finish(row(request())))
    assertEquals(0, reads)
  }

  @Test fun parallelToolsAndFrozenSnapshot() = runTest {
    var now = 15L
    val times = AssistTimings(backgroundScope) { now }
    val call = request()
    val timing = (times.start(call, sink) as TimedAssistSink).timing
    timing.preparing()
    timing.toolStarted()
    timing.toolStarted()
    timing.toolFinished()
    assertEquals(Step.TOOL_STARTED, timing.snapshot(now).step)
    timing.toolFinished()
    now += 1_003
    val entry = row(call)
    val pending = checkNotNull(times.finish(entry))
    times.cancel(timing)
    timing.waiting()
    now += 35_000
    assertNull(times.forEntry(entry))
    times.stored(pending, true)
    assertEquals(AssistTimeout(Step.TOOL_FINISHED, 1_003), times.forEntry(entry))
    assertNull(times.forEntry(entry.copy(untrusted = true)))
    assertNull(times.forEntry(entry.copy(origin = AiAssistOrigin.Background)))
    assertNull(times.forEntry(entry.copy(requestId = UUID.randomUUID().toString())))
    assertNull(times.forEntry(entry.copy(app = OTHER)))
    assertNull(times.forEntry(entry.copy(outcome = AiAssistError.Failed)))
    times.delete(entry.requestId)
    assertNull(times.forEntry(entry))
  }

  @Test fun revocationAndFailureDuringSave() = runTest {
    val times = AssistTimings(backgroundScope) { 0 }
    fun pending(app: String): Pair<AiAssistHistoryEntry, AssistTiming> {
      val call = request(app = app)
      times.start(call, sink)
      val entry = row(call)
      return entry to checkNotNull(times.finish(entry))
    }
    val (first, a) = pending(CALLER)
    val (second, b) = pending(OTHER)
    times.deleteApp(CALLER)
    times.stored(a, true)
    times.stored(b, true)
    assertNull(times.forEntry(first))
    assertEquals(Step.ENTERED, times.forEntry(second)?.step)
    val (failed, c) = pending(CALLER)
    times.stored(c, false)
    times.stored(c, true)
    assertNull(times.forEntry(failed))
    times.clear()
    assertNull(times.forEntry(second))
  }

  @Test fun cancellationOrAmbiguousEntry() = runTest {
    val times = AssistTimings(backgroundScope) { 0 }
    val call = request()
    val timing = (times.start(call, sink) as TimedAssistSink).timing
    times.cancel(timing)
    assertNull(times.finish(row(call)))
    times.start(call, sink)
    assertSame(sink, times.start(call, sink))
    assertNull(times.finish(row(call)))
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test fun staggeredTimeoutsNotifyOpenPageAtEachDeadline() = runTest {
    val times = AssistTimings(backgroundScope) { testScheduler.currentTime }
    fun storeTimeout(): AiAssistHistoryEntry {
      val call = request()
      times.start(call, sink)
      val entry = row(call)
      times.stored(checkNotNull(times.finish(entry)), true)
      return entry
    }
    val a = storeTimeout()
    advanceTimeBy(1_000)
    val b = storeTimeout()
    advanceTimeBy(599_001)
    assertNull(times.forEntry(a))
    assertEquals(Step.ENTERED, times.forEntry(b)?.step)
    val afterA = times.changes.value
    advanceTimeBy(1_000)
    assertTrue("anche B deve sparire dalla pagina aperta", times.changes.value > afterA)
    assertNull(times.forEntry(b))
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test fun boundedAndExpires() = runTest {
    var now = 0L
    val times = AssistTimings(backgroundScope) { now }
    val rows = List(40) {
      val call = request()
      times.start(call, sink)
      val entry = row(call)
      times.stored(checkNotNull(times.finish(entry)), true)
      entry
    }
    assertEquals(32, rows.count { times.forEntry(it) != null })
    assertNull(times.forEntry(rows.first()))
    now = 600_000L
    assertTrue(rows.all { times.forEntry(it) == null })
    val changes = times.changes.value
    advanceTimeBy(30_001)
    assertTrue(times.changes.value > changes)
  }

  @Test fun onlyPrimitiveValuesAndSteps() {
    for (type in listOf(AssistTimeout::class.java, AssistTiming::class.java)) {
      val fields = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
      assertTrue(fields.isNotEmpty())
      assertTrue(fields.all { it.type.isPrimitive || it.type == Step::class.java })
    }
  }
}
