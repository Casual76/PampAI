package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import dev.pampa.pampai.core.assistant.voice.SttResult
import dev.pampa.pampai.core.assistant.voice.SttSource
import dev.pampa.pampai.core.assistant.voice.SttState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.8a · La dettatura del campo nel pop-up (P-80): lo stesso microfono della voce di Aria, ma il testo va nel
 * campo e non al modello. In incognito niente suggerimento del vocabolario; «annulla» chiude pulito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SessionDictationRuntimeTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val sttState = MutableStateFlow<SttState>(SttState.Idle)
  private val stt = mockk<DualSttEngine>(relaxed = true).also {
    every { it.state } returns sttState
    every { it.micLevel } returns MutableStateFlow(MicLevel())
  }
  private val selection = mockk<ModelSelection>(relaxed = true).also {
    every { it.state } returns MutableStateFlow(ModelPickerState())
    every { it.activeAttempt } returns MutableStateFlow(null)
  }
  private val runtime = AssistantRuntime(
    context = context,
    settingsStore = mockk(relaxed = true) { every { settings } returns flowOf(AiSettings()) },
    modelSelection = selection,
    keyStore = mockk(relaxed = true),
    gate = mockk(relaxed = true) { every { current } returns MutableStateFlow<PendingConfirmation?>(null) },
    conversations = mockk(relaxed = true),
    stt = stt,
    speaker = mockk(relaxed = true) { every { speaking } returns MutableStateFlow(false) },
    usage = mockk(relaxed = true),
    budgets = mockk(relaxed = true),
    notifications = mockk(relaxed = true),
    voiceConfirmation = mockk(relaxed = true),
  )

  @After fun tearDown() {
    runtime.scope.cancel()
  }

  private fun <T> CompletableDeferred<T>.awaitShort(): T = runBlocking { withTimeout(5_000) { await() } }

  private fun awaitState(predicate: (AssistantState) -> Boolean) = runBlocking { withTimeout(5_000) { runtime.sessionState.first(predicate) } }

  @Test fun resultGoesToCallbackNotToTheModel() {
    coEvery { stt.listen(any(), any(), any(), any()) } returns SttResult("metti latte nella lista", SttSource.SYSTEM, 1.2)
    val heard = CompletableDeferred<String>()
    assertTrue(runtime.startDictation(onResult = { heard.complete(it) }))
    assertEquals("metti latte nella lista", heard.awaitShort())
    awaitState { it == AssistantState.Idle }
    // Nessuna domanda accodata: niente turno del modello, niente servizio.
    assertNull(runtime.takePendingRequest())
    assertEquals(Surface.SESSION, runtime.liveOwner.value.surface)
  }

  @Test fun incognitoDictationSendsNoHint() {
    val hints = mutableListOf<String?>()
    coEvery { stt.listen(any(), any(), any(), any()) } answers {
      hints += secondArg<String?>()
      SttResult("ok", SttSource.SYSTEM, 0.5)
    }
    val first = CompletableDeferred<String>()
    runtime.startDictation(incognito = true, onResult = { first.complete(it) })
    first.awaitShort()
    awaitState { it == AssistantState.Idle }
    val second = CompletableDeferred<String>()
    runtime.startDictation(incognito = false, onResult = { second.complete(it) })
    second.awaitShort()
    assertEquals(2, hints.size)
    assertNull("in incognito nessun vocabolario", hints[0])
    assertNotNull("fuori dall'incognito il suggerimento c'e'", hints[1])
  }

  @Test fun oneMicrophoneSharedWithVoiceQuestion() {
    val open = AtomicInteger(0)
    val most = AtomicInteger(0)
    val started = AtomicInteger(0)
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers {
      most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
      started.incrementAndGet()
      try { awaitCancellation() } finally { open.decrementAndGet() }
    }
    runtime.startListening(null, Surface.SESSION)
    runBlocking { withTimeout(5_000) { while (started.get() < 1) kotlinx.coroutines.delay(5) } }
    assertTrue(runtime.startDictation(onResult = {}))
    runBlocking { withTimeout(5_000) { while (started.get() < 2) kotlinx.coroutines.delay(5) } }
    assertEquals("mai due microfoni aperti insieme", 1, most.get())
    assertTrue(runtime.sessionState.value is AssistantState.Listening)
    runtime.cancelListening()
  }

  @Test fun busyTurnIsNeverReplacedByDictation() {
    runtime.submit(AssistantRequest(null, "domanda", AskMode.TEXT, surface = Surface.SESSION))
    assertFalse(runtime.startDictation(onResult = {}))
    assertTrue(runtime.sessionState.value is AssistantState.Working)
    coVerify(exactly = 0) { stt.listen(any(), any(), any(), any()) }
  }

  @Test fun cancelListeningStopsDictationCleanly() {
    val listening = CompletableDeferred<Unit>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers { listening.complete(Unit); awaitCancellation() }
    var results = 0
    var silent = 0
    runtime.startDictation(onResult = { results++ }, onNoSpeech = { silent++ })
    listening.awaitShort()
    runtime.cancelListening()
    assertEquals(AssistantState.Idle, runtime.sessionState.value)
    verify(timeout = 5_000) { stt.reset() }
    verify { stt.stopNow() }
    assertEquals(0, results)
    assertEquals(0, silent)
  }

  @Test fun noSpeechPublishesIdleAndCallsBack() {
    coEvery { stt.listen(any(), any(), any(), any()) } returns null
    val silent = CompletableDeferred<Unit>()
    runtime.startDictation(onResult = { error("niente testo") }, onNoSpeech = { silent.complete(Unit) })
    silent.awaitShort()
    // Il callback precede la pubblicazione, come verifica noSpeechAndFailureRunBeforeIdle.
    awaitState { it == AssistantState.Idle }
  }

  @Test fun failureGoesToCallbackWithItsKind() {
    coEvery { stt.listen(any(), any(), any(), any()) } throws AssistantFailure(FailureKind.NETWORK, null)
    val failed = CompletableDeferred<AssistantFailure>()
    runtime.startDictation(onResult = { error("niente testo") }, onFailure = { failed.complete(it) })
    assertEquals(FailureKind.NETWORK, failed.awaitShort().kind)
    // Il callback precede Idle (C-2): attendere entrambi, anche se il test riprende fra le due pubblicazioni.
    awaitState { it == AssistantState.Idle }
  }

  @Test fun listeningStateIsMirroredFromStt() {
    val gate = CompletableDeferred<Unit>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers {
      sttState.value = SttState.Transcribing("ciao")
      gate.await()
      SttResult("ciao", SttSource.WHISPER, 1.0)
    }
    val heard = CompletableDeferred<String>()
    runtime.startDictation(onResult = { heard.complete(it) })
    awaitState { it == AssistantState.Transcribing }
    gate.complete(Unit)
    assertEquals("ciao", heard.awaitShort())
  }

  @Test fun lockedDictationSendsNoHint() {
    var seenHint: String? = "non-null"
    coEvery { stt.listen(any(), any(), any(), any()) } answers {
      seenHint = secondArg<String?>()
      SttResult("ok", SttSource.SYSTEM, 0.5)
    }
    val heard = CompletableDeferred<String>()
    runtime.startDictation(locked = true, onResult = { heard.complete(it) })
    heard.awaitShort()
    assertNull("sul telefono bloccato nessun vocabolario", seenHint)
  }

  @Test fun noSpeechAndFailureRunBeforeIdle() {
    coEvery { stt.listen(any(), any(), any(), any()) } returns null
    val noSpeechState = CompletableDeferred<AssistantState>()
    runtime.startDictation(onResult = { error("niente testo") }, onNoSpeech = { noSpeechState.complete(runtime.sessionState.value) })
    assertTrue("C-2: onNoSpeech gira prima di Idle", noSpeechState.awaitShort() is AssistantState.Listening)
    awaitState { it == AssistantState.Idle }

    coEvery { stt.listen(any(), any(), any(), any()) } throws AssistantFailure(FailureKind.NETWORK, null)
    val failureState = CompletableDeferred<AssistantState>()
    runtime.startDictation(onResult = { error("niente testo") }, onFailure = { failureState.complete(runtime.sessionState.value) })
    assertTrue("C-2: onFailure gira prima di Idle", failureState.awaitShort() is AssistantState.Listening)
    awaitState { it == AssistantState.Idle }
  }

  @Test fun promoteListeningRedirectsToDictation() {
    val gate = CompletableDeferred<Unit>()
    val listening = CompletableDeferred<Unit>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers {
      listening.complete(Unit)
      gate.await()
      SttResult("testo promosso", SttSource.SYSTEM, 1.0)
    }
    runtime.startListening(null, Surface.SESSION)
    listening.awaitShort()
    val heard = CompletableDeferred<String>()
    assertTrue(runtime.promoteListeningToDictation(Surface.SESSION, onResult = { heard.complete(it) }))
    gate.complete(Unit)
    assertEquals("testo promosso", heard.awaitShort())
    awaitState { it == AssistantState.Idle }
    assertNull("C-1: l'ascolto promosso non va mai al modello", runtime.takePendingRequest())
  }

  @Test fun cancelInvokesOnCancelledCallback() {
    val listening = CompletableDeferred<Unit>()
    val cancelled = CompletableDeferred<Unit>()
    coEvery { stt.listen(any(), any(), any(), any()) } coAnswers { listening.complete(Unit); awaitCancellation() }
    runtime.startDictation(onResult = {}, onCancelled = { cancelled.complete(Unit) })
    listening.awaitShort()
    runtime.cancelSession()
    cancelled.awaitShort()
  }
}
