package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.ProviderSwitch
import dev.antigravity.fluidengine.ai.orchestrator.SwitchReason
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.core.assistant.db.FailureDetail
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 giro 2 (Opus 3, Sonnet 8) · I servizi gia' al limite per una domanda, letti dai run salvati
 * (`ChatViewModel.limitedProviders`), i cambi di servizio che contano (`AssistantTexts.limited`) e il servizio che
 * «Usa ‹servizio›» propone (`alternativeProvider`). Sono la sola difesa contro «Usa …» che rimbalza fra due servizi gia' al
 * limite: sul Tab non si puo' provare (una sola chiave finta).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LimitedProvidersTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() = Dispatchers.resetMain()

  private fun run(
    id: Long,
    messageId: Long,
    started: Long,
    failure: FailureDetail? = null,
    switches: List<ProviderSwitch> = emptyList(),
  ) = Run(
    id = id, conversationId = 1, messageId = messageId, startedAtMillis = started, finishedAtMillis = started + 1, steps = 1,
    provider = failure?.provider ?: ProviderId.GROQ, routerModel = null, chatModel = null, deepModel = null, tierReached = null,
    groups = emptyList(), promptTokens = null, completionTokens = null, costUsd = null, waitedSeconds = 0, tools = emptyList(),
    outcome = "error", error = null, contextTokens = null, contextWindow = null, switches = switches, failure = failure,
  )

  private fun limit(provider: ProviderId, message: String) = FailureDetail(provider, SwitchReason.RATE_LIMITED, 429, message)

  private fun failed(id: Long) = ChatVmFixture.answer(id, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED)

  /**
   * Domanda 10: la risposta 11 e' fallita per il limite del giorno di Groq; la 12, sorella, per il limite di Gemini, dopo un
   * cambio da OpenRouter per un errore del server. Al limite ci sono Groq e Gemini, non OpenRouter.
   */
  @Test
  fun siblingsCountServerSwitchDoesNot() {
    val f = ChatVmFixture(context)
    f.messages.value = listOf(ChatVmFixture.question(10), failed(11), failed(12))
    f.runs.value = listOf(
      run(1, 11, started = 1, failure = limit(ProviderId.GROQ, DAY)),
      run(2, 12, started = 2, failure = limit(ProviderId.GEMINI, "Resource has been exhausted"),
        switches = listOf(ProviderSwitch(ProviderId.OPENROUTER, ProviderId.GEMINI, SwitchReason.SERVER))),
    )
    assertEquals(setOf(ProviderId.GROQ, ProviderId.GEMINI), f.vm.limitedProviders.value[10])
  }

  /**
   * F12.pampai.6b2, giro 1 di correzioni (nota 7 della logica) · N-15 ha tolto il tentativo di Groq fallito per il limite del
   * giorno; la risposta riuscita (OpenRouter) ne porta il servizio (`Run.dayLimitedBefore`). Se la stessa domanda fallisce di
   * nuovo, Groq e' ancora al limite: «Usa Groq» non torna, e la frase lo nomina.
   */
  @Test
  fun droppedDayLimitStaysLimited() {
    val f = ChatVmFixture(context)
    val done = ChatVmFixture.answer(11, 10, "Risposta di OpenRouter.")
    f.messages.value = listOf(ChatVmFixture.question(10), done, failed(12))
    f.runs.value = listOf(
      run(1, 11, started = 1).copy(provider = ProviderId.OPENROUTER, dayLimitedBefore = listOf(ProviderId.GROQ)),
      run(2, 12, started = 2, failure = limit(ProviderId.OPENROUTER, MINUTE)),
    )
    assertEquals(setOf(ProviderId.GROQ, ProviderId.OPENROUTER), f.vm.limitedProviders.value[10])
    // Anche da sola, senza un'altra fallita: il limite del giorno resta per la domanda.
    f.runs.value = listOf(run(1, 11, started = 1).copy(provider = ProviderId.OPENROUTER, dayLimitedBefore = listOf(ProviderId.GROQ)))
    assertEquals(setOf(ProviderId.GROQ), f.vm.limitedProviders.value[10])
  }

  /** Un limite al minuto conta solo nella versione piu' recente: una versione dopo, il servizio torna proponibile. */
  @Test
  fun minuteLimitDoesNotStayForever() {
    val f = ChatVmFixture(context)
    f.messages.value = listOf(ChatVmFixture.question(10), failed(11), failed(12))
    f.runs.value = listOf(
      run(1, 11, started = 1, failure = limit(ProviderId.GROQ, MINUTE),
        switches = listOf(ProviderSwitch(ProviderId.OPENROUTER, ProviderId.GROQ, SwitchReason.RATE_LIMITED))),
    )
    assertEquals(setOf(ProviderId.OPENROUTER, ProviderId.GROQ), f.vm.limitedProviders.value[10])
    f.runs.value = f.runs.value + run(2, 12, started = 2, failure = limit(ProviderId.GEMINI, "Resource has been exhausted"))
    assertEquals(setOf(ProviderId.GEMINI), f.vm.limitedProviders.value[10])
  }

  /** Giro 2 (Sonnet 8, N1) · Solo i cambi per un limite contano: non quelli per il server o per il tempo. */
  @Test
  fun onlyRateLimitSwitchesCount() {
    val switches = listOf(
      ProviderSwitch(ProviderId.GROQ, ProviderId.GEMINI, SwitchReason.RATE_LIMITED),
      ProviderSwitch(ProviderId.GEMINI, ProviderId.OPENROUTER, SwitchReason.SERVER),
      ProviderSwitch(ProviderId.OPENROUTER, ProviderId.GROQ, SwitchReason.TIMEOUT),
    )
    assertEquals(listOf(ProviderId.GROQ), AssistantTexts.limited(switches))
  }

  /** Giro 2 (Sonnet 8) · «Usa ‹servizio›» non propone mai un servizio gia' al limite, ne' chi ha fallito. */
  @Test
  fun alternativeSkipsLimitedServices() {
    val gemini = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_UNKNOWN, ProviderId.GEMINI, 37)
    val ready = listOf(ProviderId.GROQ, ProviderId.GEMINI)
    assertNull("Groq e Gemini tutti e due al limite", alternativeProvider(gemini, ready, tried = listOf(ProviderId.GROQ), AiSettings(), emptyMap()))
    assertEquals(ProviderId.GROQ, alternativeProvider(gemini, ready, tried = emptyList(), AiSettings(), emptyMap()))
    val day = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_DAY, ProviderId.GROQ, null)
    assertEquals(ProviderId.GEMINI, alternativeProvider(day, ready, tried = emptyList(), AiSettings(), emptyMap()))
    val short = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_SHORT, ProviderId.GROQ, 20)
    assertNull("il limite breve si aspetta", alternativeProvider(short, ready, tried = emptyList(), AiSettings(), emptyMap()))
  }

  private companion object {
    const val MINUTE = "Rate limit reached for model `modello-di-prova` on requests per minute (RPM): Limit 30, Used 30, Requested 1."
    const val DAY = "Rate limit reached for model `modello-di-prova` on requests per day (RPD): Limit 1000, Used 1000, Requested 1."
  }
}
