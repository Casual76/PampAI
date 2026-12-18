package dev.pampa.pampai.feature.assistant.session

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.tools.Surface
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F12.pampai.3 (C9 prova 3): la sessione dell'overlay chiude lo snapshot D4 = B della conversazione che lascia. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class SessionCloseTest {
  @Test fun leavingConversationClosesSnapshot() = runTest {
    val runtime = mockk<AssistantRuntime>(relaxed = true)
    val selection = mockk<ModelSelection>(relaxed = true)
    val conversations = mockk<ConversationsRepository>(relaxed = true)
    val session = MutableStateFlow<Long?>(null)
    every { runtime.sessionState } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
    every { runtime.sessionAttempt } returns MutableStateFlow(null)
    every { runtime.liveOwner } returns MutableStateFlow(LiveOwner(Surface.SESSION, null))
    every { runtime.sessionConversationId } returns session
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.modelSelection } returns selection
    every { selection.state } returns MutableStateFlow(ModelPickerState())
    every { selection.loaded } returns MutableStateFlow(true)
    every { conversations.observeMessages(any()) } returns flowOf(emptyList())
    every { conversations.observeRuns(any()) } returns flowOf(emptyList())
    val closed = mutableListOf<Long>()
    SessionController(runtime, conversations, ScreenContextStore(), backgroundScope, onSessionClosed = { closed += it })
    runCurrent()
    session.value = 10L // la conversazione nasce: non si chiude niente
    runCurrent()
    assertEquals(emptyList<Long>(), closed)
    session.value = null // riaperta oltre i due minuti, o a telefono bloccato
    runCurrent()
    assertEquals(listOf(10L), closed)
    session.value = 11L
    runCurrent()
    session.value = 12L // cambio di conversazione
    runCurrent()
    assertEquals(listOf(10L, 11L), closed)
  }
}
