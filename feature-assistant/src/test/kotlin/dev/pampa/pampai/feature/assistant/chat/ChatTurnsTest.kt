package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.MessageStatus
import io.mockk.every
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b3 (tappa 7, § 2.2, § 2.3, § 9.7.1, § 9.7.3) · Raggruppamento puro in turni ([chatTurns]),
 * stabilita' della chiave sulle nuove versioni, e garanzia di `onStarted` / `queuedStarts` in [ChatViewModel].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class ChatTurnsTest {

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  @Before
  fun setUp() {
    Dispatchers.setMain(Dispatchers.Unconfined)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** § 9.7.1 · Tre turni -> chiavi turn-0, turn-<risposta 1>, turn-<risposta 2>. */
  @Test
  fun threeTurnsStableKeys() {
    val messages = listOf(
      ChatVmFixture.question(10, "D1").copy(parentId = null),
      ChatVmFixture.answer(11, 10, "R1"),
      ChatVmFixture.question(20, "D2").copy(parentId = 11L),
      ChatVmFixture.answer(21, 20, "R2"),
      ChatVmFixture.question(30, "D3").copy(parentId = 21L),
      ChatVmFixture.answer(31, 30, "R3"),
    )
    val turns = chatTurns(messages)
    assertEquals(3, turns.size)
    assertEquals(listOf("turn-0", "turn-11", "turn-21"), turns.map { it.key })
    assertEquals(10L, turns[0].question?.id)
    assertEquals(11L, turns[0].answer?.id)
    assertEquals(30L, turns[2].question?.id)
    assertEquals(31L, turns[2].answer?.id)
  }

  /** § 9.7.1 · Una versione nuova della domanda o della risposta non cambia la chiave del turno. */
  @Test
  fun versionsKeepSameTurnKey() {
    val base = listOf(
      ChatVmFixture.question(10, "D1").copy(parentId = null),
      ChatVmFixture.answer(11, 10, "R1"),
      ChatVmFixture.question(20, "D2").copy(parentId = 11L),
      ChatVmFixture.answer(21, 20, "R2"),
    )
    val editedQuestion = listOf(
      base[0], base[1],
      ChatVmFixture.question(200, "D2 corretta").copy(parentId = 11L),
      ChatVmFixture.answer(201, 200, "R2 nuova"),
    )
    val regeneratedAnswer = listOf(
      base[0], base[1], base[2],
      ChatVmFixture.answer(22, 20, "R2 rigenerata"),
    )
    assertEquals(chatTurns(base).map { it.key }, chatTurns(editedQuestion).map { it.key })
    assertEquals(chatTurns(base).map { it.key }, chatTurns(regeneratedAnswer).map { it.key })
    assertEquals("turn-11", regenerateTurnKey(base, base[3]))
    assertEquals("turn-0", regenerateTurnKey(base, base[1]))
  }

  /** § 9.7.1 · Domanda senza risposta e risposta orfana formano turni distinti senza collisioni di chiave. */
  @Test
  fun partialAndOrphanTurns() {
    val pending = listOf(
      ChatVmFixture.question(10, "D1").copy(parentId = null),
      ChatVmFixture.answer(11, 10, "R1"),
      ChatVmFixture.question(20, "D2 senza risposta").copy(parentId = 11L),
    )
    val turns = chatTurns(pending)
    assertEquals(2, turns.size)
    assertEquals("turn-11", turns[1].key)
    assertEquals(20L, turns[1].question?.id)
    assertNull(turns[1].answer)

    val orphan = listOf(
      ChatVmFixture.answer(5, 4, "Risposta orfana"),
      ChatVmFixture.question(10, "D1").copy(parentId = null),
    )
    val orphanTurns = chatTurns(orphan)
    assertEquals(2, orphanTurns.size)
    assertNull(orphanTurns[0].question)
    assertEquals(5L, orphanTurns[0].answer?.id)
    assertTrue("chiavi distinte", orphanTurns[0].key != orphanTurns[1].key)
  }

  /** § 9.7.3 · `onStarted` scatta solo quando `send` o `editAndResend` parte subito, MAI in coda o su rifiuto. */
  @Test
  fun onStartedNeverFiresWhenQueued() = runTest {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    backgroundScope.launch(Dispatchers.Unconfined) { f.vm.state.collect {} }
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val q1 = ChatVmFixture.question(10, "Prima").copy(parentId = null)
    f.messages.value = listOf(q1, ChatVmFixture.answer(11, 10, "Risposta"))
    f.vm.onChatVisible()

    // 1. Invio con Aria ferma: parte subito -> onStarted scatta.
    var started = 0
    assertTrue(f.vm.send("Seconda", onStarted = { started++ }))
    assertEquals(1, started)
    assertEquals(1, f.submitted.size)

    // 2. Invio con Aria al lavoro: va in coda -> onStarted NON scatta.
    f.runtimeState.value = AssistantState.Working("Seconda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    assertTrue(f.vm.send("In coda", onStarted = { started++ }))
    assertEquals("in coda non chiama onStarted", 1, started)
    assertEquals(1, f.vm.state.value.queued.size)

    // 3. Modifica e rinvia con Aria al lavoro: va in coda -> onStarted NON scatta.
    assertTrue(f.vm.editAndResend(q1, "Prima corretta", onStarted = { started++ }))
    assertEquals("modifica in coda non chiama onStarted", 1, started)
    assertEquals(2, f.vm.state.value.queued.size)

    // 4. Annullare con X una domanda in coda NON fa scattare queuedStarts.
    val secondQueued = f.vm.state.value.queued.last()
    f.vm.field = ComposerState()
    f.vm.unqueue(secondQueued)
    assertEquals(0L, f.vm.queuedStarts.value)
    assertEquals(1, f.vm.state.value.queued.size)

    // 5. Aria finisce -> la prima in coda parte davvero -> queuedStarts passa a 1.
    f.runtimeState.value = AssistantState.Idle
    f.startNextQueued()
    f.vm.onChatVisible()
    assertEquals("domanda in coda partita davvero", 1L, f.vm.queuedStarts.value)
    assertEquals(0, f.vm.state.value.queued.size)

    // 6. Modifica e rinvia con Aria ferma: parte subito -> onStarted scatta.
    assertTrue(f.vm.editAndResend(q1, "Prima corretta 2", onStarted = { started++ }))
    assertEquals(2, started)

    // 7. Fallimento prima di Room (submitIfCurrent = false): onStarted NON scatta.
    every { f.runtime.submitIfCurrent(any(), any(), any()) } returns false
    assertFalse(f.vm.send("Rifiutata", onStarted = { started++ }))
    assertEquals("rifiuto non chiama onStarted", 2, started)
  }
}
