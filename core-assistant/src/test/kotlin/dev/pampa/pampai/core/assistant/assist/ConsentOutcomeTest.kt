package dev.pampa.pampai.core.assistant.assist

import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChoiceOutcome
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.settings.AppSettingPorts
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R39 · Una scelta non salvata non passa per fatta, ne' da Aria ne' da «App che usano PampAI». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConsentOutcomeTest {
  private val target = "dev.pampa.prova.app"
  private val bridge = mockk<AiAssistHost>(relaxed = true)
  private val hosting = mockk<PampaiAssistHosting> { every { host } returns bridge }
  private val history = mockk<AssistHistoryStore>(relaxed = true)

  private fun answering(outcome: AiAssistChoiceOutcome) {
    every { bridge.setAppConsent(target, any()) } returns outcome
  }

  private inline fun <reified T : Any> lazyMock(): dagger.Lazy<T> = dagger.Lazy { mockk<T>(relaxed = true) }

  private val ports = AppSettingPorts(
    ApplicationProvider.getApplicationContext(), mockk(relaxed = true), mockk(relaxed = true),
    lazyMock(), { hosting }, lazyMock(), { history }, lazyMock(), lazyMock(),
  )

  @Test fun ariaSaysDoneOnlyWhenSaved() {
    for (outcome in AiAssistChoiceOutcome.entries) {
      answering(outcome)
      assertEquals(outcome.name, outcome == AiAssistChoiceOutcome.Applied,
        ports.setAppConsent(target, AiAssistConsentState.Allowed))
    }
  }

  @Test fun failedDenialStillDropsMeasures() {
    every { bridge.setAppConsent(target, any()) } throws IllegalStateException("prova")
    assertFalse(ports.setAppConsent(target, AiAssistConsentState.Denied))
    verify(exactly = 1) { history.discardTimings(target) }
  }

  @Test fun coordinatorReportsUnsavedChoice() = runBlocking {
    val coordinator = AssistRevocationCoordinator({ bridge }, history, mockk(relaxed = true), {})
    answering(AiAssistChoiceOutcome.Applied)
    coordinator.changeAppConsent(target, AiAssistConsentState.Allowed)
    for (outcome in AiAssistChoiceOutcome.entries - AiAssistChoiceOutcome.Applied) {
      answering(outcome)
      val error = runCatching { coordinator.changeAppConsent(target, AiAssistConsentState.Allowed) }.exceptionOrNull()
      assertTrue("$outcome: $error", error is ConsentNotSavedException)
      assertEquals(outcome, (error as ConsentNotSavedException).outcome)
    }
  }

  @Test fun savedDenialWithFailedCleanupIsNotAFailedDenial() = runBlocking {
    val coordinator = AssistRevocationCoordinator({ bridge }, history, mockk(relaxed = true), {})
    answering(AiAssistChoiceOutcome.Applied)
    every { history.discardTimings(target) } throws IllegalStateException("pulizia di prova")
    val error = runCatching { coordinator.changeAppConsent(target, AiAssistConsentState.Denied) }.exceptionOrNull()
    assertTrue("$error", error is ConsentCleanupException)
    assertTrue((error as ConsentCleanupException).userMessage.startsWith("Il permesso è cambiato"))
    verify(exactly = 1) { bridge.setAppConsent(target, AiAssistConsentState.Denied) }
  }

  @Test fun cleanupErrorNeverHidesTheChoiceError() = runBlocking {
    val coordinator = AssistRevocationCoordinator({ bridge }, history, mockk(relaxed = true), {})
    answering(AiAssistChoiceOutcome.Stale)
    every { history.discardTimings(target) } throws IllegalStateException("pulizia di prova")
    val error = runCatching { coordinator.changeAppConsent(target, AiAssistConsentState.Denied) }.exceptionOrNull()
    assertTrue("$error", error is ConsentNotSavedException)
    assertEquals(listOf("pulizia di prova"), error!!.suppressed.map { it.message })
  }
}
