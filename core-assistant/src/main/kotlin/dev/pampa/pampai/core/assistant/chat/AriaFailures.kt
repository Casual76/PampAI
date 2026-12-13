package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.FailureDetail
import kotlin.math.roundToInt

/**
 * F12.pampai.6b1 (C3) · Che cosa e' andato storto, nei casi che la persona deve capire: il limite breve, il limite del
 * giorno, un limite di tipo non noto, la chiave rifiutata, la rete che manca. Tutto il resto resta il [FailureKind].
 */
enum class AriaFailureCase {
  /** Un limite al minuto (Groq «per minute», `RPM`, `TPM`; OpenRouter `free-models-per-min`). */
  LIMIT_SHORT,

  /** Le domande gratuite di oggi sono finite (OpenRouter `freeModelCap`, `free-models-per-day`; Groq `RPD`/`TPD`; > 15 min). */
  LIMIT_DAY,

  /** Un limite senza indizi sul tipo, e sempre quello di Gemini (il suo `quotaId` non arriva a PampAI: P-62). */
  LIMIT_UNKNOWN,

  /** Il servizio ha rifiutato la chiave. */
  KEY_REFUSED,

  /** Niente rete. */
  OFFLINE,

  /** Gli altri [FailureKind], con le frasi di sempre. */
  OTHER,
}

/**
 * Un fallimento classificato: il caso, il servizio, l'attesa che il servizio ha detto. **Mai** il testo del servizio: serve
 * solo a scegliere il caso, e qui non arriva.
 */
data class AriaFailure(
  val kind: FailureKind,
  val case: AriaFailureCase,
  val provider: ProviderId? = null,
  /** L'attesa detta dal servizio, in secondi; null se non l'ha detta. */
  val retryAfterSec: Int? = null,
  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 3) · L'istante (orologio di parete, ms) in cui il servizio ha detto che
   * le domande tornano: da `FailureDetail.retryAtMillis` per una risposta salvata, dall'ora del fallimento piu' l'attesa per
   * una viva. Null se non si sa (le risposte salvate prima): allora la frase non dice un tempo.
   */
  val retryAtMillis: Long? = null,
) {
  val isLimit: Boolean get() = case == AriaFailureCase.LIMIT_SHORT || case == AriaFailureCase.LIMIT_DAY || case == AriaFailureCase.LIMIT_UNKNOWN

  /** Il tasto «Usa ‹altro servizio›»: per il limite del giorno e per quello di tipo non noto. */
  val offersOtherProvider: Boolean get() = case == AriaFailureCase.LIMIT_DAY || case == AriaFailureCase.LIMIT_UNKNOWN

  /**
   * Il tasto «Apri le chiavi»: per il limite del giorno, per la chiave rifiutata e (giro 1, Sonnet 5) per il modello senza
   * chiave (`NO_KEYS`): la frase dice di aggiungerne una, e il tasto lo fa.
   */
  val offersKeys: Boolean get() = case == AriaFailureCase.LIMIT_DAY || case == AriaFailureCase.KEY_REFUSED || kind == FailureKind.NO_KEYS
}

/**
 * F12.pampai.6b1 (C3) · **La sola tabella** delle frasi d'errore di Aria: la usano la chat (`AssistantTexts.failure`), la
 * riga del riprovo e la notifica a fine risposta (`AssistantNotifications.showResult`). Prima erano due copie diverse.
 *
 * Kotlin puro, senza Compose. La classificazione legge il messaggio del servizio (`AiError.providerMessage`, o
 * `FailureDetail.message` per una risposta salvata) solo per scegliere il caso: nessuna frase lo contiene.
 *
 * Per **Gemini** il tipo del limite oggi non si sa: il `quotaId` (`…PerDay…`/`…PerMinute…`) sta in
 * `error.details[].violations[]`, che `AiErrorMapper.providerDetails` non legge, e il suo `retryDelay` e' di pochi secondi
 * anche sul limite del giorno. Quindi per Gemini la frase neutra (richiesta P-62 all'engine; quando arriva, la
 * classificazione passa all'engine e le frasi restano qui).
 */
object AriaFailures {

  /** Oltre questa attesa un limite e' quello del giorno, qualunque servizio sia (tranne Gemini). */
  const val DAY_WAIT_SEC: Int = 15 * 60

  /**
   * Il caso di un fallimento.
   *
   * @param httpCode il codice HTTP: oggi non cambia il caso (un 429 senza `RATE_LIMITED` non e' un limite che l'engine ha
   *   visto), resta nella firma per quando P-62 portera' il tipo del limite.
   * @param providerMessage il testo del servizio (`AiError.providerMessage` o `FailureDetail.message`): si legge e basta.
   * @param freeModelCap il tetto giornaliero dei modelli gratuiti di OpenRouter (`AiError.RateLimited.freeModelCap`): vale
   *   prima di tutto. Una risposta salvata non ce l'ha, e allora decidono le parole chiave.
   */
  @Suppress("UNUSED_PARAMETER")
  fun classify(
    kind: FailureKind,
    retryAfterSec: Int? = null,
    provider: ProviderId? = null,
    httpCode: Int? = null,
    providerMessage: String? = null,
    freeModelCap: Boolean = false,
  ): AriaFailure {
    val case = when (kind) {
      FailureKind.RATE_LIMITED -> limitCase(retryAfterSec, provider, providerMessage, freeModelCap)
      FailureKind.UNAUTHORIZED -> AriaFailureCase.KEY_REFUSED
      FailureKind.NETWORK -> AriaFailureCase.OFFLINE
      else -> AriaFailureCase.OTHER
    }
    return AriaFailure(kind, case, provider, retryAfterSec)
  }

  /** Lo stato vivo di una risposta fallita: il servizio, l'attesa e il tetto dei gratuiti dall'errore. */
  fun classify(failed: AssistantState.Failed): AriaFailure = classify(
    kind = failed.kind,
    retryAfterSec = failed.retryAfterSec,
    provider = failed.provider,
    error = failed.error,
  )

  /** Un fallimento con il suo [AiError] (il motore, la notifica). */
  fun classify(kind: FailureKind, retryAfterSec: Int?, provider: ProviderId?, error: AiError?): AriaFailure = classify(
    kind = kind,
    retryAfterSec = retryAfterSec ?: (error as? AiError.RateLimited)?.retryAfterSec?.let { kotlin.math.ceil(it).toInt() },
    provider = provider,
    httpCode = error?.httpCode,
    providerMessage = error?.providerMessage,
    freeModelCap = (error as? AiError.RateLimited)?.freeModelCap == true,
  )

  /**
   * Una risposta salvata: dal `Run.failure` ([detail]) il servizio, il codice e il messaggio; l'attesa che il servizio
   * aveva detto si rilegge dal messaggio («try again in 7m12s») solo per scegliere il caso, perche' per la frase sarebbe
   * vecchia. [liveRetryAfterSec] e' quella dello stato vivo, se c'e' ancora.
   */
  fun classify(kind: FailureKind, detail: FailureDetail?, provider: ProviderId? = detail?.provider, liveRetryAfterSec: Int? = null): AriaFailure {
    val hinted = liveRetryAfterSec ?: detail?.message?.let { retryHint(it) }
    val classified = classify(kind, hinted, provider, detail?.httpCode, detail?.message, freeModelCap = false)
    return classified.copy(retryAfterSec = liveRetryAfterSec, retryAtMillis = detail?.retryAtMillis)
  }

  /**
   * La frase per la persona. Giro 1 (Opus 2, Sonnet 5): PampAI dice cosa fare, con un numero solo e senza contraddirsi.
   * - Il limite breve e' «il limite al minuto», mai «per un minuto» (l'attesa puo' essere di 75 s). Giro 2 (Sonnet 3): lo
   *   stesso verbo della riga di stato, «ha raggiunto il limite», anche per il limite di tipo non noto.
   * - Oltre il minuto l'attesa e' in minuti e secondi ([waitWords]: «1 min 15 s»).
   * - Giro 2 (Sonnet 1) · **Nella chat** ([inChat]) la frase dei limiti brevi o di tipo non noto non porta mai l'attesa: il
   *   numero detto dal servizio vale solo nel momento del fallimento e non scende, quindi dopo «Annulla» o dopo Home sarebbe
   *   falso. Il numero che scende lo da' la riga del conto («Riprovo fra …»), quando c'e'. Cosi' la frase resta la stessa
   *   prima e dopo la partenza del conto, e non si accorcia di colpo. La notifica (di base) dice ancora «Puoi riprovare fra …».
   * - Giro 2 (Sonnet 2) · Con due o piu' servizi al limite la frase e' «Groq e Gemini hanno raggiunto il limite.», senza un
   *   numero, che varrebbe solo per l'ultimo.
   *
   * @param limited gli altri servizi gia' al limite per questa domanda (anche nelle versioni sorelle): con quello che ha
   *   fallito, se sono due o piu' la frase li nomina tutti, perche' consigliarne uno sarebbe sbagliato. Solo i servizi
   *   davvero al limite: un cambio di servizio per un altro motivo non conta.
   * @param nowMillis l'ora di adesso (orologio di parete). Correzioni dopo il collaudo sul Tab S9 (riga 3): con un
   *   [AriaFailure.retryAtMillis] noto la frase del limite del giorno dice quanto manca a quell'istante («Tornano fra circa
   *   7 min.»), uguale da viva e salvata. Giro 2: passato l'istante «Dovrebbero essere già tornate: riprova, o aggiungi la
   *   chiave di un altro servizio.»; un istante piu' lontano dell'attesa detta dal servizio, o di 24 h (l'orologio del
   *   telefono tirato indietro), non vale e resta la frase senza tempo. Senza l'istante resta la frase di prima: l'attesa
   *   detta dal servizio se c'e' (la notifica), altrimenti «più tardi, di solito domani».
   */
  fun text(failure: AriaFailure, limited: Collection<ProviderId> = emptyList(), inChat: Boolean = false, nowMillis: Long? = null): String {
    val who = failure.provider?.label
    val wait = failure.retryAfterSec
    val all = (limited + listOfNotNull(failure.provider?.takeIf { failure.isLimit })).distinct()
    if (failure.isLimit && all.size >= 2) return "${names(all)} hanno raggiunto il limite." + if (inChat) "" else " Puoi riprovare più tardi."
    return when (failure.case) {
      AriaFailureCase.LIMIT_SHORT ->
        "${who ?: "Il servizio"} ha raggiunto il limite al minuto." +
          if (inChat) "" else " " + (wait?.let { retryLater(it) } ?: "Puoi riprovare fra poco.")
      AriaFailureCase.LIMIT_DAY ->
        "Hai finito le domande gratuite di oggi con ${who ?: "questo servizio"}. " + dayReturn(failure, nowMillis)
      AriaFailureCase.LIMIT_UNKNOWN -> "${who ?: "Il servizio"} ha raggiunto il limite." + if (inChat) "" else " " + retryLater(wait)
      AriaFailureCase.KEY_REFUSED ->
        "${who ?: "Il servizio"} ha rifiutato la chiave: forse è scaduta o è stata tolta."
      AriaFailureCase.OFFLINE -> "Niente rete: controlla la connessione. La domanda resta qui."
      AriaFailureCase.OTHER -> otherText(failure.kind, who)
    }
  }

  /**
   * Quando tornano le domande gratuite, e cosa fare: dall'istante se si sa (e vale), poi dall'attesa detta, altrimenti «più
   * tardi». Giro 2: passato l'istante la frase non dice piu' «Puoi aspettare» (si contraddiceva con «già tornate»).
   */
  private fun dayReturn(failure: AriaFailure, nowMillis: Long?): String {
    val at = failure.retryAtMillis
    if (at != null && nowMillis != null) {
      val left = at - nowMillis
      if (left <= 0L) return "Dovrebbero essere già tornate: riprova, o aggiungi la chiave di un altro servizio."
      if (left <= trustedWaitMillis(failure)) return "Tornano fra ${durationWords(((left + 999L) / 1_000L).toInt())}.$WaitOrKey"
      // L'istante e' piu' lontano di quanto il servizio abbia mai detto: l'orologio e' stato tirato indietro.
      return "Tornano più tardi, di solito domani.$WaitOrKey"
    }
    return (failure.retryAfterSec?.let { "Tornano fra ${durationWords(it)}." } ?: "Tornano più tardi, di solito domani.") + WaitOrKey
  }

  /** Il piu' lontano che un istante del ritorno puo' essere: l'attesa detta dal servizio (piu' un minuto), al piu' 24 h. */
  private fun trustedWaitMillis(failure: AriaFailure): Long {
    val day = 24L * 60L * 60L * 1_000L
    return failure.retryAfterSec?.let { minOf(it * 1_000L + 60_000L, day) } ?: day
  }

  /** Giro 2 (Sonnet 3): perche' sotto c'e' «Apri le chiavi». */
  private const val WaitOrKey = " Puoi aspettare, o aggiungere la chiave di un altro servizio."

  /** «Puoi riprovare fra 40 s.», o «più tardi» senza un'attesa detta dal servizio. */
  private fun retryLater(wait: Int?): String = wait?.let { "Puoi riprovare fra ${waitWords(it)}." } ?: "Puoi riprovare più tardi."

  /**
   * Un'attesa breve, al secondo: «40 s», «1 min», «1 min 15 s». La usano la frase, la riga del conto («Riprovo fra …») e la
   * riga di stato dell'attesa dell'engine.
   */
  fun waitWords(seconds: Int): String {
    if (seconds < 60) return "$seconds s"
    val minutes = seconds / 60
    val rest = seconds % 60
    return if (rest == 0) "$minutes min" else "$minutes min $rest s"
  }

  /**
   * Giro 2 (Sonnet 4) · La stessa attesa a parole intere, per TalkBack: «40 secondi», «1 minuto», «1 minuto e 15 secondi».
   * Le sigle «min» e «s» le sintesi vocali le leggono spesso a lettere.
   */
  fun spokenWait(seconds: Int): String {
    fun unit(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
    if (seconds < 60) return unit(seconds, "secondo", "secondi")
    val minutes = unit(seconds / 60, "minuto", "minuti")
    val rest = seconds % 60
    return if (rest == 0) minutes else "$minutes e ${unit(rest, "secondo", "secondi")}"
  }

  /** Le frasi degli altri casi, quelle di sempre ripulite. */
  private fun otherText(kind: FailureKind, who: String?): String = when (kind) {
    FailureKind.NO_KEYS -> "Nessuna chiave verificata: aggiungine una nelle impostazioni."
    FailureKind.TIMEOUT -> "Ci ho messo troppo. Riprova, o dividi la domanda in pezzi più piccoli."
    FailureKind.BLOCKED -> "Il servizio ha rifiutato la richiesta per i suoi filtri: prova a riformularla, o a rigenerare con un altro servizio."
    FailureKind.PROVIDER -> "${who ?: "Il servizio"} ha risposto con un errore: riprova, o rigenera con un altro servizio."
    FailureKind.MODEL_UNAVAILABLE -> "Il modello scelto per ${who ?: "questo servizio"} non è disponibile: scegline un altro o riprova."
    FailureKind.CONTEXT_TOO_LONG -> "La conversazione è troppo lunga per ${who ?: "questo servizio"}: aprine una nuova, o rigenera con un altro servizio."
    FailureKind.MICROPHONE -> "Il microfono non è disponibile: chiudi l'app che lo sta usando."
    FailureKind.TRANSCRIPTION -> "Non sono riuscita a trascrivere: riprova."
    // Questi tre hanno il loro caso; qui solo se qualcuno chiama con un caso costruito a mano.
    FailureKind.RATE_LIMITED -> "${who ?: "Il servizio"} ha raggiunto il limite. Puoi riprovare più tardi."
    FailureKind.UNAUTHORIZED -> "${who ?: "Il servizio"} ha rifiutato la chiave: forse è scaduta o è stata tolta."
    FailureKind.NETWORK -> "Niente rete: controlla la connessione. La domanda resta qui."
    FailureKind.UNKNOWN -> "Qualcosa è andato storto."
  }

  /**
   * «circa 7 minuti», «circa un'ora»: l'attesa lunga a parole, arrotondata (il servizio la dice al secondo, ma qui conta
   * l'ordine). F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 3): a parole intere, niente sigle «min» e «s», che le sintesi
   * vocali leggono a lettere; e' la stessa frase nella bolla, nella notifica e nell'annuncio di TalkBack.
   */
  fun durationWords(seconds: Int): String {
    fun unit(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
    return when {
      seconds < 90 -> "circa ${unit(seconds, "secondo", "secondi")}"
      seconds < 3_600 -> "circa ${unit((seconds / 60.0).roundToInt(), "minuto", "minuti")}"
      else -> (seconds / 3_600.0).roundToInt().let { hours -> if (hours <= 1) "circa un'ora" else "circa $hours ore" }
    }
  }

  private fun limitCase(retryAfterSec: Int?, provider: ProviderId?, message: String?, freeModelCap: Boolean): AriaFailureCase {
    if (freeModelCap) return AriaFailureCase.LIMIT_DAY
    // Gemini: il tipo non arriva (P-62). Niente «per un minuto», niente «di oggi».
    if (provider == ProviderId.GEMINI) return AriaFailureCase.LIMIT_UNKNOWN
    val text = message.orEmpty().lowercase()
    return when {
      DAY_WORDS.any { it.containsMatchIn(text) } -> AriaFailureCase.LIMIT_DAY
      retryAfterSec != null && retryAfterSec > DAY_WAIT_SEC -> AriaFailureCase.LIMIT_DAY
      SHORT_WORDS.any { it.containsMatchIn(text) } -> AriaFailureCase.LIMIT_SHORT
      else -> AriaFailureCase.LIMIT_UNKNOWN
    }
  }

  /** L'attesa scritta nel messaggio del servizio («try again in 7m12s»), con la regola dell'engine. */
  private fun retryHint(message: String): Int? =
    AiErrorMapper.parseRetryAfter(emptyMap(), null, message)?.let { kotlin.math.ceil(it).toInt() }

  private fun names(providers: Collection<ProviderId>): String {
    val labels = providers.map { it.label }
    return if (labels.size <= 1) labels.joinToString() else labels.dropLast(1).joinToString(", ") + " e " + labels.last()
  }

  private val DAY_WORDS = listOf(
    Regex("free-models-per-day"),
    Regex("per day"),
    Regex("\\brpd\\b"),
    Regex("\\btpd\\b"),
    Regex("\\bdaily\\b"),
  )

  private val SHORT_WORDS = listOf(
    Regex("free-models-per-min"),
    Regex("per minute"),
    Regex("\\brpm\\b"),
    Regex("\\btpm\\b"),
  )
}
