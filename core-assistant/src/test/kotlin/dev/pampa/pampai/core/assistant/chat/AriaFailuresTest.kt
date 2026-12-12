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
    assertEquals("Groq ha raggiunto il limite al minuto. Puoi riprovare fra 20 s.", AriaFailures.text(failure))
    assertFalse(failure.offersOtherProvider)
  }

  @Test
  fun groqPerDayIsDayWithAboutSevenMinutes() {
    val failure = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
    assertEquals(433, failure.retryAfterSec)
    assertEquals("Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 minuti. Puoi aspettare, o aggiungere la chiave di un altro servizio.", AriaFailures.text(failure))
    assertTrue(failure.offersOtherProvider)
    assertTrue(failure.offersKeys)
    val tokens = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_TPD))
    assertEquals(AriaFailureCase.LIMIT_DAY, tokens.case)
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 3) · La frase del limite del giorno si conta dall'istante del ritorno: da
   * viva e salvata dice lo stesso tempo, scende coi minuti, e passato l'istante dice che dovrebbero essere tornate. Senza
   * l'istante (le risposte salvate prima) resta la frase senza tempo.
   */
  @Test
  fun dayReturnCountsFromInstant() {
    val live = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    val failedAt = 1_000_000L
    val at = failedAt + live.retryAfterSec!! * 1_000L
    val withInstant = live.copy(retryAtMillis = at)
    val saved = AriaFailures.classify(FailureKind.RATE_LIMITED, FailureDetail(ProviderId.GROQ, null, 429, GROQ_RPD, retryAtMillis = at))
    val now = failedAt + 30_000L
    assertEquals("viva e salvata, la stessa frase", AriaFailures.text(withInstant, inChat = true, nowMillis = now), AriaFailures.text(saved, inChat = true, nowMillis = now))
    assertTrue(AriaFailures.text(saved, inChat = true, nowMillis = now).contains("Tornano fra circa 7 minuti."))
    assertTrue("dopo 4 minuti", AriaFailures.text(saved, inChat = true, nowMillis = failedAt + 240_000L).contains("Tornano fra circa 3 minuti."))
    // Giro 2: passato l'istante la frase non dice piu' «Puoi aspettare» (vedi dayReturnAfterInstantAndClockBack).
    assertEquals(
      "Hai finito le domande gratuite di oggi con Groq. Dovrebbero essere già tornate: riprova, o aggiungi la chiave di un altro servizio.",
      AriaFailures.text(saved, inChat = true, nowMillis = at + 1L),
    )
    val old = AriaFailures.classify(FailureKind.RATE_LIMITED, FailureDetail(ProviderId.GROQ, null, 429, GROQ_RPD))
    assertNull(old.retryAtMillis)
    assertTrue(AriaFailures.text(old, inChat = true, nowMillis = now).contains("Tornano più tardi, di solito domani."))
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9, giro 2 · Dopo l'istante la frase non si contraddice («già tornate» e «Puoi
   * aspettare»); con l'orologio tirato indietro (l'istante piu' lontano dell'attesa del servizio, o di 24 h) niente tempo.
   */
  @Test
  fun dayReturnAfterInstantAndClockBack() {
    val live = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    val failedAt = 100_000_000L
    val at = failedAt + live.retryAfterSec!! * 1_000L
    val withInstant = live.copy(retryAtMillis = at)
    val saved = AriaFailures.classify(FailureKind.RATE_LIMITED, FailureDetail(ProviderId.GROQ, null, 429, GROQ_RPD, retryAtMillis = at))
    val after = AriaFailures.text(saved, inChat = true, nowMillis = at + 60_000L)
    assertTrue(after, after.endsWith("Dovrebbero essere già tornate: riprova, o aggiungi la chiave di un altro servizio."))
    assertFalse(after, after.contains("aspettare"))
    val timeless = "Hai finito le domande gratuite di oggi con Groq. Tornano più tardi, di solito domani. Puoi aspettare, o aggiungere la chiave di un altro servizio."
    // Da viva l'attesa del servizio e' 7 min: due ore indietro sono troppe.
    assertEquals(timeless, AriaFailures.text(withInstant, inChat = true, nowMillis = failedAt - 2 * 3_600_000L))
    // Da salvata l'attesa non c'e': vale il tetto delle 24 h.
    assertEquals(timeless, AriaFailures.text(saved, inChat = true, nowMillis = failedAt - 25 * 3_600_000L))
    assertTrue(AriaFailures.text(saved, inChat = true, nowMillis = failedAt).contains("Tornano fra circa 7 minuti."))
  }

  @Test
  fun openRouterFreeModelCapIsDay() {
    val state = failed(ProviderId.OPENROUTER, OPENROUTER_DAY)
    assertTrue((state.error as AiError.RateLimited).freeModelCap)
    val failure = AriaFailures.classify(state)
    assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
    assertEquals("Hai finito le domande gratuite di oggi con OpenRouter. Tornano più tardi, di solito domani. Puoi aspettare, o aggiungere la chiave di un altro servizio.", AriaFailures.text(failure))
  }

  @Test
  fun openRouterPerMinuteIsShort() {
    val failure = AriaFailures.classify(failed(ProviderId.OPENROUTER, OPENROUTER_MIN, mapOf("retry-after" to listOf("30"))))
    assertEquals(AriaFailureCase.LIMIT_SHORT, failure.case)
    assertEquals("OpenRouter ha raggiunto il limite al minuto. Puoi riprovare fra 30 s.", AriaFailures.text(failure))
  }

  @Test
  fun geminiIsUnknownEvenWithPerDayQuota() {
    val state = failed(ProviderId.GEMINI, GEMINI_PER_DAY)
    val failure = AriaFailures.classify(state)
    assertEquals(AriaFailureCase.LIMIT_UNKNOWN, failure.case)
    assertEquals(37, failure.retryAfterSec)
    val text = AriaFailures.text(failure)
    assertEquals("Gemini ha raggiunto il limite. Puoi riprovare fra 37 s.", text)
    assertFalse("per un minuto" in text)
    assertFalse("di oggi" in text)
    assertTrue(failure.offersOtherProvider)
    assertFalse(failure.offersKeys)
  }

  @Test
  fun noHintsTwentyMinutesIsDay() {
    val failure = AriaFailures.classify(failed(ProviderId.GROQ, BARE_429, mapOf("retry-after" to listOf("1200"))))
    assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
    assertEquals("Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 20 minuti. Puoi aspettare, o aggiungere la chiave di un altro servizio.", AriaFailures.text(failure))
  }

  @Test
  fun noHintsAtAllIsNeutral() {
    val failure = AriaFailures.classify(failed(ProviderId.GROQ, BARE_429))
    assertEquals(AriaFailureCase.LIMIT_UNKNOWN, failure.case)
    assertEquals("Groq ha raggiunto il limite. Puoi riprovare più tardi.", AriaFailures.text(failure))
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
    assertEquals("Groq e Gemini hanno raggiunto il limite. Puoi riprovare più tardi.", AriaFailures.text(failure, listOf(ProviderId.GROQ, ProviderId.GEMINI)))
  }

  /**
   * Giro 1 (Opus 2, Sonnet 5) · Le frasi del limite dicono cosa fare, con un numero solo: mai «riprova» (lo dice PampAI col
   * suo conto, o «Puoi riprovare»), mai «per un minuto» accanto a 75 s, minuti e secondi oltre il minuto. Giro 2 (Sonnet 1):
   * nella chat nessun numero nella frase, con o senza il conto sotto (dopo «Annulla» o Home sarebbe falso, e la frase non
   * cambia quando il conto parte); la notifica lo dice ancora.
   */
  @Test
  fun limitPhrasesOneNumberAndWhatToDo() {
    val long = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_SHORT, ProviderId.GROQ, 75)
    val text = AriaFailures.text(long)
    assertEquals("Groq ha raggiunto il limite al minuto. Puoi riprovare fra 1 min 15 s.", text)
    assertFalse("per un minuto" in text)
    assertFalse(Regex("\\briprova\\b").containsMatchIn(text))
    val chat = AriaFailures.text(long, inChat = true)
    assertEquals("Groq ha raggiunto il limite al minuto.", chat)
    assertFalse("nella chat la frase non dice l'attesa", chat.any { it.isDigit() })
    val unknown = AriaFailures.text(long.copy(case = AriaFailureCase.LIMIT_UNKNOWN, retryAfterSec = 400))
    assertEquals("Groq ha raggiunto il limite. Puoi riprovare fra 6 min 40 s.", unknown)
    assertEquals("Groq ha raggiunto il limite.", AriaFailures.text(long.copy(case = AriaFailureCase.LIMIT_UNKNOWN), inChat = true))
    assertEquals("40 s", AriaFailures.waitWords(40))
    assertEquals("1 min", AriaFailures.waitWords(60))
    assertEquals("1 min 15 s", AriaFailures.waitWords(75))
  }

  /** Giro 2 (Sonnet 4) · Per TalkBack l'attesa a parole intere, senza sigle. */
  @Test
  fun spokenWaitUsesWholeWords() {
    assertEquals("1 secondo", AriaFailures.spokenWait(1))
    assertEquals("40 secondi", AriaFailures.spokenWait(40))
    assertEquals("1 minuto", AriaFailures.spokenWait(60))
    assertEquals("1 minuto e 15 secondi", AriaFailures.spokenWait(75))
    assertEquals("2 minuti e 1 secondo", AriaFailures.spokenWait(121))
  }

  /** Giro 2 (Sonnet 3) · Il limite del giorno dice perche' c'e' «Apri le chiavi». */
  @Test
  fun dayLimitExplainsTheKeysButton() {
    val day = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    assertTrue(day.offersKeys)
    assertTrue(AriaFailures.text(day, inChat = true).endsWith("Puoi aspettare, o aggiungere la chiave di un altro servizio."))
  }

  /** Giro 1 (Sonnet 5) · Il modello senza chiave dice di aggiungerne una, e ha il tasto «Apri le chiavi». */
  @Test
  fun noKeysOffersTheKeysButton() {
    val failure = AriaFailures.classify(FailureKind.NO_KEYS)
    assertTrue(failure.offersKeys)
    assertTrue(AriaFailures.text(failure).contains("aggiungine una"))
  }

  /**
   * Giro 1 (Sonnet 4) · «X e Y hanno raggiunto il limite» solo coi servizi davvero al limite: chi ha fallito e gli altri
   * dati. Giro 2 (Sonnet 2): la stessa forma della frase singola, e nessun numero, che varrebbe solo per l'ultimo.
   */
  @Test
  fun severalLimitedOnlyWhenTrue() {
    val gemini = AriaFailures.classify(failed(ProviderId.GEMINI, GEMINI_PER_DAY))
    assertEquals("Gemini ha raggiunto il limite. Puoi riprovare fra 37 s.", AriaFailures.text(gemini, emptyList()))
    assertEquals("Groq e Gemini hanno raggiunto il limite. Puoi riprovare più tardi.", AriaFailures.text(gemini, listOf(ProviderId.GROQ)))
    assertEquals("Groq e Gemini hanno raggiunto il limite.", AriaFailures.text(gemini, listOf(ProviderId.GROQ), inChat = true))
    val day = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    assertEquals("Gemini e Groq hanno raggiunto il limite. Puoi riprovare più tardi.", AriaFailures.text(day, listOf(ProviderId.GEMINI)))
  }

  /**
   * F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 3) · Le frasi del limite del giorno dicono l'attesa a parole intere, nella
   * bolla, nella notifica e nell'annuncio: nessuna sigla «min» o «s», che le sintesi vocali leggono a lettere.
   */
  @Test
  fun dayWaitsInWholeWords() {
    val sigle = Regex("""\b(min|s)\b""")
    listOf(40, 89, 433, 1_200, 3_599, 5_400, 7_200 * 3).forEach { seconds ->
      val words = AriaFailures.durationWords(seconds)
      assertFalse("$seconds s: $words", sigle.containsMatchIn(words))
    }
    assertEquals("circa 2 minuti", AriaFailures.durationWords(120))
    assertEquals("circa 40 secondi", AriaFailures.durationWords(40))
    val day = AriaFailures.classify(failed(ProviderId.GROQ, GROQ_RPD))
    listOf(AriaFailures.text(day), AriaFailures.text(day, inChat = true)).forEach { text ->
      assertTrue(text, text.contains("Tornano fra circa 7 minuti."))
      assertFalse(text, sigle.containsMatchIn(text))
    }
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
