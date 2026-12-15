package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBudgetStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCloudFailure
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistLongTranscriber
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistNotDispatched
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPiece
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedSegment
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedWord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAttempt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeService
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptLifecycle
import dev.antigravity.fluidengine.ai.provider.ProviderExecutionContext
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderAttempt
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptKind
import dev.antigravity.fluidengine.ai.provider.ProviderDispatchCertainty
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.ProviderTransportStart
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.TranscriptionModels
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistTranscriber
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * F12.pampai.5a · Il trascrittore dei pezzi della trascrizione lunga (`AiAssistLongTranscriber`, P-36a) sopra i servizi
 * di P-37: l'ordine di «Voce» (`sttOrder`, da `ProviderFactory.ordered(STT)`), «Solo modelli gratuiti» (`freeOnly`), lo
 * stato delle chiavi ([PampaiKeyStates]) e il sì per modello («Non chiedere più»).
 *
 * - [capabilities]: un servizio per fornitore, col modello di voce scelto. Il costo e' quello **del modello**
 *   (`TranscriptionModels.cost`): gratuito, a pagamento con la tariffa al minuto osservata nel registro delle spese, o
 *   sconosciuto. Nessun prezzo scritto nel codice. Per Gemini e Groq la fatturazione della chiave va in `billing`: la
 *   domanda «Questa chiave ha la fatturazione attiva?» (`key_billing`) la fa l'engine.
 * - [transcribe]: una sola richiesta per pezzo, con `ProviderExecutionContext` (l'`attemptId` dell'engine) e
 *   `ProviderTransportStart`: `onDispatch` scatta immediatamente prima del primo byte. Un diniego locale senza rete e'
 *   [AiAssistNotDispatched]; un errore dopo la partenza distingue il rifiuto senza costo dall'esito economico ignoto.
 * - Mai il testo o l'audio nei log.
 */
class PampaiLongTranscriber(
  private val providers: suspend () -> List<ReadyProvider>,
  private val settings: suspend () -> AiSettings,
  private val keyState: suspend (ProviderId) -> PampaiKeyStates.State,
  private val budgets: (packageName: String, key: String?) -> AiAssistBudgetStatus,
  private val approvals: (packageName: String, service: String, model: String) -> Boolean,
  private val observedMicrosPerMinute: (service: String, model: String) -> Long?,
  private val pieceFile: (AiAssistTranscribeAttempt) -> File,
  private val dataUsable: () -> Boolean = { true },
  private val online: () -> Boolean = { true },
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val clock: () -> Long = System::currentTimeMillis,
  private val attest: (String, Long, Boolean) -> Unit = { _, _, _ -> },
  private val capsTimeoutMillis: Long = 5_000L,
) : AiAssistLongTranscriber {

  // Il ponte seleziona e mette in pausa sullo stesso filo, sotto il monitor dei lavori.
  // Non rileggere il catalogo nel mezzo: potrebbe essere già cambiato.
  private val offered = ThreadLocal<Pair<String, List<AiAssistTranscribeService>>>()
  internal fun offeredTo(pkg: String) = offered.get()?.takeIf { it.first == pkg }?.second.orEmpty()

  override fun capabilities(packageName: String): AiAssistTranscribeCapabilities {
    offered.remove()
    if (!dataUsable()) return notReady()
    return runCatching {
      runBlocking(io) {
        withTimeoutOrNull(capsTimeoutMillis) {
          val current = settings()
          if (!current.enabled) return@withTimeoutOrNull notReady()
          AiAssistTranscribeCapabilities(services(), CURRENCY, freeOnly = current.modelStyle.freeOnly, ready = true)
        }
      }
    }.getOrNull()?.also { offered.set(packageName to it.services) } ?: notReady()
  }

  override fun budget(packageName: String, key: String?, kind: String): AiAssistBudgetStatus = budgets(packageName, key)

  override fun approved(packageName: String, service: AiAssistTranscribeService): Boolean =
    runCatching { approvals(packageName, service.service, service.model) }.getOrDefault(false)

  override fun blockedBy(job: AiAssistTranscribeJob): String? = if (!online()) WAITING_NETWORK else null

  /** I servizi di adesso, nell'ordine di «Voce». */
  internal suspend fun services(): List<AiAssistTranscribeService> = providers().mapNotNull { service(it) }

  private suspend fun service(ready: ReadyProvider): AiAssistTranscribeService? {
    val id = ready.provider.id
    val model = ready.sttModel?.takeIf { it.isNotBlank() } ?: return null
    val catalogue = ready.catalogue
    val info = catalogue?.stt?.firstOrNull { it.id == model }
    val state = keyState(id)
    if (AiKeyBilling.applies(id) && state.billing != ready.billing) return null
    val modelCost = TranscriptionModels.cost(id, state.billing, model, catalogue)
    val price = if (modelCost == AiKeyCost.Paid) observedMicrosPerMinute(id.id, model) else null
    val cost = when (modelCost) {
      AiKeyCost.Free -> FREE
      AiKeyCost.Unavailable -> return null
      else -> if (price != null) PAID else UNKNOWN
    }
    return AiAssistTranscribeService(
      service = id.id,
      model = model,
      timing = (info?.timing ?: defaultTiming(id)).name.lowercase(),
      cost = cost,
      vocabulary = info?.vocabulary ?: (id != ProviderId.GEMINI),
      auto = true,
      microsPerMinute = price.takeIf { cost == PAID },
      maxBytes = if (id == ProviderId.GEMINI) GEMINI_MAX_BYTES else DEFAULT_MAX_BYTES,
      billing = if (AiKeyBilling.applies(id)) state.billing else AiKeyBilling.Unknown,
      keyRevision = state.revision,
      minimumBillableMillis = if (id == ProviderId.GROQ) 10_000 else 0,
    )
  }

  override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece {
    if (!dataUsable()) throw AiAssistNotDispatched()
    val id = ProviderId.fromId(attempt.service.service) ?: throw AiAssistNotDispatched()
    val ready = try {
      providers().firstOrNull { it.provider.id == id && it.sttModel == attempt.service.model }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      null
    } ?: throw AiAssistNotDispatched()
    val file = pieceFile(attempt)
    if (!withContext(io) { PampaiTranscribeTemps.valid(file, attempt.part) }) throw AiAssistNotDispatched()
    val request = attempt.request
    val requested = request.language.takeUnless { it == AUTO }
    val wanted = TranscriptionTiming.valueOf(request.timestamps.uppercase())
    val offered = TranscriptionTiming.valueOf(attempt.service.timing.uppercase())
    val options = TranscribeOptions(
      model = attempt.service.model,
      language = PampaiAssistTranscriber.providerLanguage(id, requested),
      prompt = request.vocabulary.takeIf { attempt.service.vocabulary && it.isNotEmpty() }?.joinToString(", ")?.take(VOCABULARY_CHARS),
      timestamps = minOf(wanted, offered),
      longJob = true,
    )
    val capture = SettlementCapture(attempt, id)
    val start = ProviderTransportStart { physical ->
      capture.requireAttempt(physical)
      check(!capture.started)
      onDispatch()
      capture.started = true
    }
    // withContext può scartare il valore al ritorno per cancellazione. Conservare il riscontro
    // dentro al blocco, prima di cambiare dispatcher, così il ponte chiude comunque il conto.
    val returned = AtomicReference<AiAssistPiece?>()
    try {
      withContext(io + ProviderExecutionContext(attempt.attemptId, PURPOSE, capture) + start) {
        val transcript = ready.provider.transcribe(file, MIME, options)
        if (!capture.started) {
          if (capture.settlement != null) throw AiAssistNotDispatched()
          onDispatch() // Solo il copione locale non installa HttpStart.
          capture.started = true
        }
        returned.set(piece(transcript, attempt, requested, capture.settlement, options.timestamps))
      }
    } catch (e: Exception) {
      if (returned.get() == null) {
        val error = failure(e, attempt, capture)
        if (error is AiAssistCloudFailure) error.chargedMicros?.let { attest(attempt.attemptId, it, false) }
        if (error is AiAssistException && error.error.code == AiAssistError.LanguageUnsupported) attest(attempt.attemptId, 0, false)
        throw error
      }
    }
    return checkNotNull(returned.get()).also { piece ->
      piece.chargedMicros?.let { attest(attempt.attemptId, it, true) }
    }
  }

  private fun failure(e: Exception, attempt: AiAssistTranscribeAttempt, capture: SettlementCapture): Exception {
    val proof = capture.settlement
    if (proof?.certainty == ProviderDispatchCertainty.NOT_DISPATCHED ||
      proof == null && !capture.started) return AiAssistNotDispatched()
    val http = proof?.httpStatus ?: (e as? AiError)?.httpCode ?: if (e is AiError.Parse) 200 else 0
    val application = proof?.applicationStatus
    val code = application ?: http
    val seconds = proof?.retryAfterSec ?: (e as? AiError.RateLimited)?.retryAfterSec
    val eligible = seconds?.takeIf { it.isFinite() && it >= 0 }?.let {
      val now = clock()
      now + ceil(it * 1_000).toLong().coerceAtMost(Long.MAX_VALUE - now)
    }
    val billed = proof?.usage?.costUsd?.let(::micros)
    val language = e is AiError.BadRequest && e.message == "language_unsupported" && code in setOf(400, 422)
    val refused = (proof == null || proof.certainty == ProviderDispatchCertainty.RESPONSE_RECEIVED) &&
      (language || http in setOf(400, 401, 403, 413, 429))
    val charged = billed ?: when {
      refused -> 0L
      (code in 200..299 || code == 429) && attempt.service.isFree() -> 0L
      else -> null // Anche 408, 5xx o un 429 applicativo senza prova di gratuità.
    }
    if (language && charged == 0L) return AiAssistException(AiAssistError(AiAssistError.LanguageUnsupported))
    return AiAssistCloudFailure.response(http, application, charged, eligible)
  }

  private fun piece(
    t: Transcript,
    attempt: AiAssistTranscribeAttempt,
    requested: String?,
    settlement: ProviderSettlement?,
    agreed: TranscriptionTiming,
  ): AiAssistPiece {
    val length = attempt.part.endMillis - attempt.part.startMillis
    fun clamp(v: Long) = v.coerceIn(0, length)
    val segments = t.segments.map { s ->
      val start = clamp(s.startMillis)
      val end = clamp(s.endMillis).coerceAtLeast(start)
      AiAssistTimedSegment(
        startMillis = start,
        endMillis = end,
        text = s.text,
        words = s.words.map { w ->
          val ws = clamp(w.startMillis)
          AiAssistTimedWord(w.text, ws, clamp(w.endMillis).coerceAtLeast(ws))
        },
        chunk = attempt.index,
      )
    }.sortedBy { it.startMillis }
    val detected = (t.detectedLanguage ?: t.language)?.takeIf { requested == null && AiAssistWriting.validLanguage(it) }
    val (language, source) = when {
      requested != null -> requested to SOURCE_REQUESTED
      detected != null -> detected to SOURCE_SERVICE
      else -> null to SOURCE_UNKNOWN
    }
    val charged = listOfNotNull(t.usage?.costUsd, settlement?.usage?.costUsd)
      .mapNotNull(::micros).maxOrNull() ?: 0L.takeIf { attempt.service.isFree() }
    return AiAssistPiece(
      text = t.text,
      segments = segments,
      language = language,
      chargedMicros = charged,
      languageSource = source,
      // Il servizio può restituire dettagli aggiuntivi, ma non garantire una precisione
      // superiore a quella offerta e accettata per questo pezzo.
      timing = minOf(t.timing, agreed).name.lowercase(),
    )
  }

  private fun notReady() = AiAssistTranscribeCapabilities(emptyList(), CURRENCY, ready = false, reason = "not_ready")

  /** Il saldo del tentativo fisico, per il costo attestato e il codice HTTP. */
  private class SettlementCapture(
    private val request: AiAssistTranscribeAttempt,
    private val provider: ProviderId,
  ) : ProviderAttemptLifecycle {
    private val physical = AtomicReference<ProviderAttempt?>()
    @Volatile var started = false
    @Volatile var settlement: ProviderSettlement? = null
      private set

    override suspend fun beforeAttempt(attempt: ProviderAttempt) {
      if (attempt.executionId != request.attemptId || attempt.kind != ProviderAttemptKind.TRANSCRIPTION ||
        attempt.dispatch.provider != provider || attempt.dispatch.model != request.service.model ||
        !physical.compareAndSet(null, attempt)) throw ProviderAdmissionDenied("selection_changed")
    }

    fun requireAttempt(attempt: ProviderAttempt) {
      if (physical.get() != attempt) throw ProviderAdmissionDenied("selection_changed")
    }

    override suspend fun afterAttempt(settlement: ProviderSettlement) {
      requireAttempt(settlement.attempt)
      this.settlement = settlement
    }
  }

  internal companion object {
    const val CURRENCY = "USD"
    const val FREE = "free"
    const val PAID = "paid"
    const val UNKNOWN = "unknown"
    const val AUTO = "auto"
    const val MIME = "audio/mp4"
    const val PURPOSE = "transcribe_piece"
    const val WAITING_NETWORK = "waiting_network"
    const val SOURCE_SERVICE = "service"
    const val SOURCE_REQUESTED = "requested"
    const val SOURCE_UNKNOWN = "unknown"
    const val DEFAULT_MAX_BYTES = 25_000_000L
    const val GEMINI_MAX_BYTES = 18_000_000L
    const val VOCABULARY_CHARS = 800

    fun micros(usd: Double): Long? = usd.takeIf { it.isFinite() && it >= 0 }?.let { ceil(it * 1_000_000).toLong() }

    fun defaultTiming(id: ProviderId): TranscriptionTiming = when (id) {
      ProviderId.GROQ, ProviderId.GEMINI -> TranscriptionTiming.WORD
      ProviderId.OPENROUTER, ProviderId.MISTRAL -> TranscriptionTiming.SEGMENT
    }
  }
}

internal fun AiAssistTranscribeService.isFree(): Boolean {
  val id = ProviderId.fromId(service) ?: return false
  return cost == "free" && (!AiKeyBilling.applies(id) || billing == AiKeyBilling.Free)
}
