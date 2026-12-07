package dev.pampa.pampai.core.assistant.research

import dev.antigravity.fluidengine.ai.memory.AiMemoryPrompt
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import io.mockk.coEvery
import io.mockk.every

/**
 * F12.pampai.3 (C13, Opus M3): il motore non ripiega piu' su `promptBlock()` quando un finto `MemoryRepository` lancia
 * `MockKException`. Le prove con un finto severo dicono quindi cosa la memoria risponde davvero alle chiamate del turno:
 * il blocco del prompt, l'elenco dei ricordi vivi (D4 = B), quelli dimenticati a mano e il registro degli avvisi.
 */
internal fun stubMemoryPrompt(memory: MemoryRepository, text: String) {
  coEvery { memory.prompt(any(), any(), any()) } returns AiMemoryPrompt(text, text.length / 4, emptyList())
  coEvery { memory.listAiMemories() } returns emptyList()
  coEvery { memory.bookReady() } returns false
  coEvery { memory.verifySourcedLive(any()) } returns true
  coEvery { memory.verifySourcedLiveNoOpen(any()) } returns true
  every { memory.manuallyForgottenIds() } returns emptySet()
  coEvery { memory.pendingOutbox() } returns emptyList()
}
