package dev.pampa.pampai.core.assistant.runtime

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReplyInboxTest {
  @Test fun unreadUntilOpened() = runTest {
    val inbox = ReplyInbox(this)
    assertFalse(inbox.complete(1, visible = true, foreground = true))
    assertTrue(inbox.unread.value.isEmpty())
    assertFalse(inbox.complete(2, visible = false, foreground = true))
    assertEquals(setOf(2L), inbox.unread.value)
    inbox.open(2)
    assertTrue(inbox.unread.value.isEmpty())
  }

  @Test fun burstCoalescesAndSkipsOpened() = runTest {
    val inbox = ReplyInbox(this)
    val seen = mutableListOf<ReplyBatch>()
    inbox.notices.onEach { seen += it }.launchIn(backgroundScope)
    runCurrent()
    for (id in 1L..3L) inbox.complete(id, false, true, failed = id != 1L)
    inbox.open(2)
    advanceUntilIdle()
    runCurrent()
    assertEquals(listOf(ReplyBatch(listOf(1L, 3L), setOf(3L))), seen)
  }

  @Test fun outsideUsesSystemAndKeepsDot() = runTest {
    val inbox = ReplyInbox(this)
    val seen = mutableListOf<ReplyBatch>()
    inbox.notices.onEach { seen += it }.launchIn(backgroundScope)
    runCurrent()
    assertTrue(inbox.complete(9, visible = true, foreground = false))
    advanceUntilIdle()
    runCurrent()
    assertEquals(setOf(9L), inbox.unread.value)
    assertTrue(seen.isEmpty())
  }
}
