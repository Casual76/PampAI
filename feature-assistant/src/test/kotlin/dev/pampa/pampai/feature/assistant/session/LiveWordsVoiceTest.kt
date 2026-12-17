package dev.pampa.pampai.feature.assistant.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.voice.AriaSpeaker
import dev.pampa.pampai.core.assistant.voice.SttState
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Giro 4 (R3) · Prendere le parole dal vivo tiene zitta la risposta di prima; annullare la dettatura la fa riprendere. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveWordsVoiceTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test fun takenWordsKeepPreviousVoiceQuiet() = closeDictation(taken = true)
  @Test fun cancelledWordsResumePreviousVoice() = closeDictation(taken = false)

  @Suppress("INVISIBLE_REFERENCE")
  private fun closeDictation(taken: Boolean) = runBlocking {
    val heard = MutableStateFlow<SttState>(SttState.Idle)
    val speaker = mockk<AriaSpeaker>(relaxed = true) {
      every { speaking } returns MutableStateFlow(false)
      every { signs } returns MutableStateFlow(0L)
    }
    val runtime = AssistantRuntime(
      context = context,
      settingsStore = mockk(relaxed = true) { every { settings } returns MutableStateFlow(AiSettings(speakReplies = true)) },
      modelSelection = mockk(relaxed = true) {
        every { state } returns MutableStateFlow(ModelPickerState())
        every { activeAttempt } returns MutableStateFlow(null)
      },
      keyStore = mockk(relaxed = true), gate = mockk(relaxed = true), conversations = mockk(relaxed = true),
      stt = mockk(relaxed = true) {
        every { state } returns heard
        every { micLevel } returns MutableStateFlow(MicLevel())
        coEvery { listen(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
      },
      speaker = speaker, usage = mockk(relaxed = true), budgets = mockk(relaxed = true),
      notifications = mockk(relaxed = true), voiceConfirmation = mockk(relaxed = true),
    )
    try {
      runtime.submit(AssistantRequest(1, "prova", AskMode.VOICE))
      val token = checkNotNull(runtime.takePendingRequest()).token
      runtime.attach(token, Job())
      runtime.publish(token, AssistantState.Answering("prova", "Inizio.", ProviderId.GROQ))
      verify(timeout = 5_000) { speaker.speakNewSentences("Inizio.", false, any()) }
      val controller = SessionController(runtime, mockk(relaxed = true), ScreenContextStore(), runtime.scope)
      assertTrue(runtime.startDictation(onResult = {}))
      heard.value = SttState.Listening(1_000L, "ciao", speaking = true, heardSomething = true)
      withTimeout(5_000) { runtime.partialTranscript.first { it == "ciao" } }
      delay(200)
      clearMocks(speaker, answers = false)
      if (taken) assertTrue(controller.commitLiveDictation()) else controller.cancelDictation()
      assertEquals(AssistantState.Idle, runtime.sessionState.value)
      assertEquals(if (taken) "Ciao" else "", controller.draft.value)
      if (taken) {
        delay(1_000)
        verify(exactly = 0) { speaker.speakNewSentences(any(), any(), any()) }
      } else verify(timeout = 5_000) { speaker.speakNewSentences("Inizio.", false, any()) }
    } finally { runtime.scope.cancel() }
  }
}
