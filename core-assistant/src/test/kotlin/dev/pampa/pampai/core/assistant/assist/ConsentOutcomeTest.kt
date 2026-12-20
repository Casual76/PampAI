package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChoiceOutcome
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistTranscribeJobs
import dev.pampa.pampai.core.assistant.settings.AppSettingPorts
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39 · Una scelta non salvata non passa per fatta, ne' da Aria ne' da «App che usano PampAI». L'ospite e' quello vero e gli
 * esiti sono provocati: MockK non distingue i due `setAppConsent` della R39 (con e senza esito), che nella JVM hanno lo
 * stesso nome e gli stessi parametri.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConsentOutcomeTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val target = "dev.pampa.prova.app"

  /** L'ospite apre gli archivi una volta sola, alla nascita: per provare «non pronto» deve nascere cosi'. */
  private val ready = AtomicBoolean(false)

  /** Senza la revisione della trascrizione, cosi' un sì aspetta gli archivi. [beforeRead] scatta una volta sola. */
  private class ProvaStore(private val real: AiAssistConsentStore = InMemoryAiAssistConsentStore()) : AiAssistConsentStore by real {
    @Volatile var beforeRead: (() -> Unit)? = null
    @Volatile var broken = false

    override fun needConsent(packageName: String, need: String): AiAssistConsentState {
      beforeRead?.let { hook -> beforeRead = null; hook() }
      return real.needConsent(packageName, need)
    }

    override fun setAppConsent(packageName: String, consent: AiAssistConsentState) {
      check(!broken) { "registro di prova rotto" }
      real.setAppConsent(packageName, consent)
    }
  }

  private val store = ProvaStore()
  private val bridge = AiAssistHost(
    { _, _ -> }, store,
    results = AiAssistResultRegistry("${context.packageName}.ai.result", context.cacheDir.resolve("esiti"), uidOf = { 71 }),
    parts = listOf(
      AiAssistTranscriptionHost(InMemoryAiAssistTranscribeJobs(), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), clock = System::currentTimeMillis).deferUntil { ready.get() },
    ),
  )
  private val hosting = mockk<PampaiAssistHosting> { every { host } returns bridge }
  private val history = mockk<AssistHistoryStore>(relaxed = true)

  private inline fun <reified T : Any> lazyMock(): dagger.Lazy<T> = dagger.Lazy { mockk<T>(relaxed = true) }

  private val ports = AppSettingPorts(
    context, mockk(relaxed = true), mockk(relaxed = true),
    lazyMock(), { hosting }, lazyMock(), { history }, lazyMock(), lazyMock(),
  )
  private val coordinator = AssistRevocationCoordinator({ bridge }, history, mockk(relaxed = true), {})

  /** Un blocco che arriva mentre il sì si sta salvando. */
  private fun blockDuringNextYes() {
    store.beforeRead = { bridge.setAppConsent(target, AiAssistConsentState.Denied) }
  }

  private fun change(state: AiAssistConsentState): Throwable? =
    runBlocking { runCatching { coordinator.changeAppConsent(target, state) }.exceptionOrNull() }

  @Test fun ariaSaysDoneOnlyWhenSaved() {
    assertFalse("archivi in apertura", ports.setAppConsent(target, AiAssistConsentState.Allowed))
    assertEquals(AiAssistConsentState.NotAsked, store.appConsent(target))
    ready.set(true)
    blockDuringNextYes()
    assertFalse("bloccata nel frattempo", ports.setAppConsent(target, AiAssistConsentState.Allowed))
    assertEquals(AiAssistConsentState.Denied, store.appConsent(target))
    assertTrue(ports.setAppConsent(target, AiAssistConsentState.Allowed))
    assertEquals(AiAssistConsentState.Allowed, store.appConsent(target))
  }

  @Test fun failedDenialStillDropsMeasures() {
    store.broken = true
    assertFalse(ports.setAppConsent(target, AiAssistConsentState.Denied))
    verify(exactly = 1) { history.discardTimings(target) }
  }

  @Test fun coordinatorReportsUnsavedChoice() {
    assertEquals(AiAssistChoiceOutcome.NotReady, (change(AiAssistConsentState.Allowed) as ConsentNotSavedException).outcome)
    ready.set(true)
    blockDuringNextYes()
    assertEquals(AiAssistChoiceOutcome.Stale, (change(AiAssistConsentState.Allowed) as ConsentNotSavedException).outcome)
    assertEquals(null, change(AiAssistConsentState.Allowed))
    assertEquals(AiAssistConsentState.Allowed, store.appConsent(target))
  }

  @Test fun savedDenialWithFailedCleanupIsNotAFailedDenial() {
    every { history.discardTimings(target) } throws IllegalStateException("pulizia di prova")
    val error = change(AiAssistConsentState.Denied)
    assertTrue("$error", error is ConsentCleanupException)
    assertTrue((error as ConsentCleanupException).userMessage.startsWith("Il permesso è cambiato"))
    assertEquals(AiAssistConsentState.Denied, store.appConsent(target))
  }

  @Test fun cleanupErrorNeverHidesTheChoiceError() {
    store.broken = true
    every { history.discardTimings(target) } throws IllegalStateException("pulizia di prova")
    val error = change(AiAssistConsentState.Denied)!!
    assertFalse("$error", error is ConsentCleanupException)
    assertEquals("Scelta di consenso non salvata", error.message)
    // `await` puo' copiare l'eccezione: l'errore della pulizia sta su quella originale.
    val hidden = generateSequence(error) { it.cause }.flatMap { it.suppressed.asSequence() }.map { it.message }.toList()
    assertTrue("$hidden", "pulizia di prova" in hidden)
  }
}
