package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidChatScrollKeys
import dev.pampa.pampai.core.assistant.runtime.PageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** F12.pampai.6d · La lista della chat resta la stessa quando una chat nuova prende il suo id, e solo allora. */
class ChatPageKeysTest {
  private val keys = ChatPageKeys(FluidChatScrollKeys())
  private val working = AssistantState.Working("prova", 0, 1, "thinking", 0, ProviderId.GROQ)

  private fun new(key: Long, bornAs: Long? = null, live: Boolean = false) =
    keys.keyFor(ChatUiState(page = PageId(key, bornAs), live = working.takeIf { live }))

  private fun saved(id: Long, bornAs: Long? = null) =
    keys.keyFor(ChatUiState(page = PageId(id, bornAs), conversation = ChatVmFixture.conversation(id), live = working))

  /** La quarta: fra «in coda» e la riga in Room la pagina non ha mai mostrato la bolla viva. */
  @Test fun queuedQuestionKeepsList() {
    val before = new(-9)
    assertEquals(before, saved(5, bornAs = -9))
    assertEquals(before, saved(5))
  }

  @Test fun firstQuestionKeepsList() {
    val before = new(-9)
    assertEquals(before, new(-9, bornAs = -9, live = true))
    // L'id del runtime arriva prima della conversazione letta da Room.
    assertEquals(before, keys.keyFor(ChatUiState(page = PageId(5, -9), live = working)))
    assertEquals(before, saved(5, bornAs = -9))
  }

  /** Dalla pagina in attesa si apre un'altra chat, anche lei nata in questo processo: ha la sua lista. */
  @Test fun otherChatHasItsOwnList() {
    val waiting = new(-9)
    assertNotEquals(waiting, saved(7, bornAs = -3))
    val running = new(-12, bornAs = -12, live = true)
    assertNotEquals(running, saved(8))
  }

  /** Dopo una rotazione la pagina non sa da dove viene, e la lista salvata resta. */
  @Test fun restoredListStays() {
    val restored = ChatPageKeys(FluidChatScrollKeys(epoch = 2, last = 5, adopted = 5))
    assertEquals("nuova-2", restored.keyFor(ChatUiState(page = PageId(5, 5), conversation = ChatVmFixture.conversation(5))))
  }
}
