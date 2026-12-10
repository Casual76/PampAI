package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.FailureDetail
import dev.pampa.pampai.core.assistant.runtime.ExecutionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b1 (C3, § 9.4) · La tabella unica delle frasi d'errore. **I corpi veri, non stringhe pronte**: ogni 429 ha la
 * forma vera del suo servizio (contenuto inventato) e passa da `AiErrorMapper.map(429, headers, body)`, come al telefono.
 */
class AriaFailuresTest {

  private fun failed(provider: ProviderId, body: String, headers: Map<String?, List<String>> = emptyMap()): AssistantState.Failed {
    val error = AiErrorMapper.map(429, headers, body) as AiError.RateLimited
    val wait = error.retryAfterSec?.let { kotlin.math.ceil(it).toInt() }
    return AssistantState.Failed("domanda di prova", FailureKind.RATE_LIMITED, error, wait, null, provider = provider)
  }

  @Test
  fun groqPerMinuteIsShort() {
    val failure = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_TPM))
    assertEquals(AriaFailureCase.LIMIT_SHORT, failure.case)
    assertEquals(20, failure.retryAfterSec)
    assertEquals("Groq ha raggiunto il limite di richieste al minuto. Puoi riprovare fra 20 s.", AriaFailures.text(failure))
    assertFalse(failure.offersOtherProvider)
  }

  @Test
  fun groqPerDayIsDayWithAboutSevenMinutes() {
    val failure = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
    assertEquals(433, failure.retryAfterSec)
    assertEquals("Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 min.", AriaFailures.text(failure))
    assertTrue(failure.offersOtherProvider)
    assertTrue(failure.offersKeys)
    val tokens = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_TPD))
    assertEquals(AriaFailureCase.LIMIT_DAY, tokens.case)
  }

  @Test
  fun openRouterFreeModelCapIsDay() {
    val state = failed(ProviderId.OPENROUTER, OPENROUTER_DAY)
    assertTrue((state.error as AiError.RateLimited).freeModelCap)
    val failure = AriaFailures.classify(state)
    assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
    assertEquals("Hai finito le domande gratuite di oggi con OpenRouter. Tornano più tardi, di solito domani.", AriaFailures.text(failure))
  }

  @Test
  fun openRouterPerMinuteIsShort() {
    val failure = AriaFailures.classify(failed(ProviderId.OPENROUTER, OPENROUTER_MIN, mapOf("retry-after" to listOf("30"))))
    assertEquals(AriaFailureCase.LIMIT_SHORT, failure.case)
    assertEquals("OpenRouter ha raggiunto il limite di richieste al minuto. Puoi riprovare fra 30 s.", AriaFailures.text(failure))
  }

  @Test
  fun geminiIsUnknownEvenWithPerDayQuota() {
    val state = failed(ProviderId.GEMINI, GEMINI_PER_DAY)
    val failure = AriaFailures.classify(state)
    assertEquals(AriaFailureCase.LIMIT_UNKNOWN, failure.case)
    assertEquals(37, failure.retryAfterSec)
    val text = AriaFailures.text(failure)
    assertEquals("Gemini è al limite. Puoi riprovare fra 37 s.", text)
    assertFalse("per un minuto" in text)
    assertFalse("di oggi" in text)
    assertTrue(failure.offersOtherProvider)
    assertFalse(failure.offersKeys)
  }

  @Test
  fun noHintsTwentyMinutesIsDay() {
    val failure = AriaFailures.classify(failed(ProviderId.GROQ, BARE_429, mapOf("retry-after" to listOf("1200"))))
    assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
    assertEquals("Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 20 min.", AriaFailures.text(failure))
  }

  @Test
  fun noHintsAtAllIsNeutral() {
    val failure = AriaFailures.classify(failed(ProviderId.GROQ, BARE_429))
    assertEquals(AriaFailureCase.LIMIT_UNKNOWN, failure.case)
    assertEquals("Groq è al limite. Puoi riprovare più tardi.", AriaFailures.text(failure))
  }

  @Test
  fun keyRefusedAndOfflineHaveTheirPhrases() {
    val key = AriaFailures.classify(FailureKind.UNAUTHORIZED, provider = ProviderId.GROQ)
    assertEquals(AriaFailureCase.KEY_REFUSED, key.case)
    assertEquals("Groq ha rifiutato la chiave: forse è scaduta o è stata tolta.", AriaFailures.text(key))
    assertTrue(key.offersKeys)
    val offline = AriaFailures.classify(FailureKind.NETWORK)
    assertEquals(AriaFailureCase.OFFLINE, offline.case)
    assertEquals("Niente rete: controlla la connessione. La domanda resta qui.", AriaFailures.text(offline))
  }

  @Test
  fun savedRunClassifiedLikeLive() {
    val bodies = listOf(ProviderId.GROQ to GROQ_TPM, ProviderId.GROQ to GROQ_RPD, ProviderId.GEMINI to GEMINI_PER_DAY, ProviderId.OPENROUTER to OPENROUTER_MIN)
    bodies.forEach { (provider, body) ->
      val state = failed(provider, body)
      val live = AriaFailures.classify(state)
      // Come lo salva il motore: `FailureDetail(provider, reason, httpCode, providerMessage)`.
      val detail = FailureDetail(provider, null, state.error?.httpCode, state.error?.providerMessage)
      val saved = AriaFailures.classify(FailureKind.RATE_LIMITED, detail)
      assertEquals("$provider", live.case, saved.case)
      assertNull("l'attesa vecchia non si ridice", saved.retryAfterSec)
    }
    // Il tetto dei gratuiti di OpenRouter non si salva: decide la parola chiave del messaggio.
    val cap = failed(ProviderId.OPENROUTER, OPENROUTER_DAY)
    val saved = AriaFailures.classify(FailureKind.RATE_LIMITED, FailureDetail(ProviderId.OPENROUTER, null, 429, cap.error?.providerMessage))
    assertEquals(AriaFailureCase.LIMIT_DAY, saved.case)
  }

  @Test
  fun noPhraseContainsTheServiceMessage() {
    val states = listOf(
      failed(ProviderId.GROQ, GROQ_TPM), failed(ProviderId.GROQ, GROQ_RPD), failed(ProviderId.OPENROUTER, OPENROUTER_DAY),
      failed(ProviderId.OPENROUTER, OPENROUTER_MIN), failed(ProviderId.GEMINI, GEMINI_PER_DAY), failed(ProviderId.GROQ, BARE_429),
    )
    states.forEach { state ->
      val text = AriaFailures.text(AriaFailures.classify(state))
      listOf("Rate limit", "org_", "quota", "free-models", "RPD", "TPM", "RESOURCE_EXHAUSTED", "exceeded").forEach { piece ->
        assertFalse("«$piece» in «$text»", piece in text)
      }
    }
    FailureKind.entries.forEach { kind ->
      val text = AriaFailures.text(AriaFailures.classify(kind, provider = ProviderId.GROQ, providerMessage = "messaggio segreto del servizio"))
      assertFalse(text, "segreto" in text)
    }
  }

  @Test
  fun resultCarriesCaseNeverTheMessage() {
    val state = failed(ProviderId.GROQ, GROQ_RPD)
    val classified = AriaFailures.classify(state)
    val result = ExecutionResult(1L, "domanda", null, FailureKind.RATE_LIMITED, cancelled = false,
      provider = ProviderId.GROQ, retryAfterSec = classified.retryAfterSec, failureCase = classified.case)
    assertEquals(classified, result.ariaFailure())
    assertTrue(ExecutionResult::class.java.declaredFields.none { it.name.contains("message", ignoreCase = true) })
  }

  @Test
  fun severalTriedNamesThemAll() {
    val failure = AriaFailures.classify(failed(ProviderId.GEMINI, GEMINI_PER_DAY))
    assertEquals("Sono al limite Groq e Gemini. Puoi riprovare fra 37 s.", AriaFailures.text(failure, listOf(ProviderId.GROQ, ProviderId.GEMINI)))
  }

  /**
   * Giro 1 (Opus 2, Sonnet 5) · Le frasi del limite dicono cosa fare, con un numero solo: mai «riprova» (lo dice PampAI col
   * suo conto, o «Puoi riprovare»), mai «per un minuto» accanto a 75 s, minuti e secondi oltre il minuto, e con il conto del
   * riprovo in corso nessun numero nella frase.
   */
  @Test
  fun limitPhrasesOneNumberAndWhatToDo() {
    val long = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_SHORT, ProviderId.GROQ, 75)
    val text = AriaFailures.text(long)
    assertEquals("Groq ha raggiunto il limite di richieste al minuto. Puoi riprovare fra 1 min 15 s.", text)
    assertFalse("per un minuto" in text)
    assertFalse(Regex("\\briprova\\b").containsMatchIn(text))
    val counting = AriaFailures.text(long, autoRetrying = true)
    assertEquals("Groq ha raggiunto il limite di richieste al minuto.", counting)
    assertFalse("col conto sotto la frase non ridice l'attesa", counting.any { it.isDigit() })
    val unknown = AriaFailures.text(long.copy(case = AriaFailureCase.LIMIT_UNKNOWN, retryAfterSec = 400))
    assertEquals("Groq è al limite. Puoi riprovare fra 6 min 40 s.", unknown)
    assertEquals("Groq è al limite.", AriaFailures.text(long.copy(case = AriaFailureCase.LIMIT_UNKNOWN), autoRetrying = true))
    assertEquals("40 s", AriaFailures.waitWords(40))
    assertEquals("1 min", AriaFailures.waitWords(60))
    assertEquals("1 min 15 s", AriaFailures.waitWords(75))
  }

  /** Giro 1 (Sonnet 5) · Il modello senza chiave dice di aggiungerne una, e ha il tasto «Apri le chiavi». */
  @Test
  fun noKeysOffersTheKeysButton() {
    val failure = AriaFailures.classify(FailureKind.NO_KEYS)
    assertTrue(failure.offersKeys)
    assertTrue(AriaFailures.text(failure).contains("aggiungine una"))
  }

  /** Giro 1 (Sonnet 4) · «Sono al limite X e Y» solo coi servizi davvero al limite: chi ha fallito e gli altri dati. */
  @Test
  fun severalLimitedOnlyWhenTrue() {
    val gemini = AriaFailures.classify(failed(ProviderId.GEMINI, GEMINI_PER_DAY))
    assertEquals("Gemini è al limite. Puoi riprovare fra 37 s.", AriaFailures.text(gemini, emptyList()))
    assertEquals("Sono al limite Groq e Gemini. Puoi riprovare fra 37 s.", AriaFailures.text(gemini, listOf(ProviderId.GROQ)))
    assertEquals("Sono al limite Groq e Gemini.", AriaFailures.text(gemini, listOf(ProviderId.GROQ), autoRetrying = true))
    val day = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    assertEquals("Sono al limite Gemini e Groq. Puoi riprovare più tardi.", AriaFailures.text(day, listOf(ProviderId.GEMINI)))
  }

  private companion object {
    const val GROQ_TPM = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on tokens per minute (TPM): Limit 6000, Used 5990, Requested 120. Please try again in 19.2s. Need more tokens? Visit the billing page.","type":"tokens","code":"rate_limit_exceeded"}}"""
    const val GROQ_RPD = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on requests per day (RPD): Limit 1000, Used 1000, Requested 1. Please try again in 7m12.5s.","type":"requests","code":"rate_limit_exceeded"}}"""
    const val GROQ_TPD = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on tokens per day (TPD): Limit 100000, Used 99900, Requested 400. Please try again in 3m2s.","type":"tokens","code":"rate_limit_exceeded"}}"""
    const val OPENROUTER_DAY = """{"error":{"message":"Rate limit exceeded: free-models-per-day. Add 10 credits to unlock 1000 free model requests per day","code":429,"metadata":{"headers":{"X-RateLimit-Limit":"50","X-RateLimit-Remaining":"0"}}}}"""
    const val OPENROUTER_MIN = """{"error":{"message":"Rate limit exceeded: free-models-per-min. ","code":429,"metadata":{"headers":{"X-RateLimit-Limit":"20","X-RateLimit-Remaining":"0"}}}}"""
    const val GEMINI_PER_DAY = """{"error":{"code":429,"message":"You exceeded your current quota, please check your plan and billing details.","status":"RESOURCE_EXHAUSTED","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaMetric":"generativelanguage.googleapis.com/generate_content_free_tier_requests","quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaValue":"50"}]},{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"36.4s"}]}}"""
    const val BARE_429 = """{"error":{"message":"Too many requests","code":429}}"""
  }
}
