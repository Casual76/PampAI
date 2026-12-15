package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBudgetStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCloudFailure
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
import dev.antigravity.fluidengine.ai.provider.ProviderObserverFailure
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.ProviderTransportStart
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.TranscriptionModels
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistTranscriber
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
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
  private val capsTimeoutMillis: Long = 5_000L,
) : AiAssistLongTranscriber {

  override fun capabilities(packageName: String): AiAssistTranscribeCapabilities {
    if (!dataUsable()) return notReady()
    return runCatching {
      runBlocking(io) {
        withTimeoutOrNull(capsTimeoutMillis) {
          val current = settings()
          if (!current.enabled) return@withTimeoutOrNull notReady()
          AiAssistTranscribeCapabilities(services(), CURRENCY, freeOnly = current.modelStyle.freeOnly, ready = true)
        }
      }
    }.getOrNull() ?: notReady()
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
    if (TranscriptionModels.cost(id, ready.billing, model, catalogue) == AiKeyCost.Unavailable) return null
    val info = catalogue?.stt?.firstOrNull { it.id == model }
    val state = keyState(id)
    val price = observedMicrosPerMinute(id.id, model)
    // Il costo del modello. Per Gemini e Groq la chiave conta a parte (billing): la regola la applica l'engine.
    val modelCost = if (AiKeyBilling.applies(id)) TranscriptionModels.cost(id, AiKeyBilling.Free, model, catalogue)
    else TranscriptionModels.cost(id, ready.billing, model, catalogue)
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
    if (!file.isFile) throw AiAssistNotDispatched()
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
    val dispatched = AtomicBoolean(false)
    val capture = SettlementCapture()
    val start = ProviderTransportStart { if (dispatched.compareAndSet(false, true)) onDispatch() }
    val transcript: Transcript = try {
      withContext(io + ProviderExecutionContext(attempt.attemptId, PURPOSE, capture) + start) {
        ready.provider.transcribe(file, MIME, options)
      }
    } catch (e: ProviderAdmissionDenied) {
      // Diniego locale (`key_billing`, `selection_changed`, `timing_unavailable`, `not_ready`): nessun byte e' partito.
      if (dispatched.get()) throw AiAssistCloudFailure.uncertain(0)
      throw AiAssistNotDispatched()
    } catch (e: ProviderObserverFailure) {
      if (dispatched.get()) throw AiAssistCloudFailure.uncertain(0)
      throw AiAssistNotDispatched()
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiError) {
      throw failure(e, attempt, dispatched.get(), capture.settlement)
    } catch (e: Throwable) {
      if (dispatched.get()) throw AiAssistCloudFailure.uncertain(0)
      throw AiAssistNotDispatched()
    }
    // Una risposta c'e': se il trasporto non ha segnato la partenza (un fornitore senza HttpStart), la si segna adesso.
    if (dispatched.compareAndSet(false, true)) onDispatch()
    return piece(transcript, attempt, requested, capture.settlement)
  }

  private fun failure(e: AiError, attempt: AiAssistTranscribeAttempt, dispatched: Boolean, settlement: ProviderSettlement?): Exception {
    val charged = settlement?.usage?.costUsd?.let(::micros)
    val free = attempt.service.cost == FREE
    return when (e) {
      is AiError.RateLimited -> {
        if (e.httpCode == null && !dispatched) return AiAssistNotDispatched()
        val eligible = e.retryAfterSec?.takeIf { it.isFinite() && it >= 0 }?.let { clock() + (it * 1_000).toLong() }
        AiAssistCloudFailure.refused(429, eligible)
      }
      is AiError.Unauthorized -> if (!dispatched) AiAssistNotDispatched() else AiAssistCloudFailure.refused(e.httpCode ?: 401)
      is AiError.BadRequest -> if (!dispatched) AiAssistNotDispatched() else AiAssistCloudFailure.refused(if (e.code == 413) 413 else 400)
      // Un 5xx e' una risposta definitiva senza trascrizione: i servizi di P-37 non la fatturano.
      is AiError.Server -> if (!dispatched) AiAssistNotDispatched() else if (charged != null && charged > 0) AiAssistCloudFailure.billed(e.code, charged) else AiAssistCloudFailure.refused(e.code)
      // Un 2xx illeggibile: con un modello gratuito costa zero, altrimenti il costo e' quello attestato o ignoto.
      is AiError.Parse -> when {
        !dispatched -> AiAssistNotDispatched()
        free -> AiAssistCloudFailure.response(200, null, 0, null)
        else -> AiAssistCloudFailure.response(200, null, charged, null)
      }
      // Rete caduta o tempo scaduto dopo la partenza: esito economico ignoto (mai ripetuto da solo).
      is AiError.Network, is AiError.Timeout -> if (!dispatched) AiAssistNotDispatched() else AiAssistCloudFailure.uncertain(settlement?.httpStatus ?: 0)
    }
  }

  private fun piece(t: Transcript, attempt: AiAssistTranscribeAttempt, requested: String?, settlement: ProviderSettlement?): AiAssistPiece {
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
    val charged = when {
      attempt.service.cost == FREE -> 0L
      else -> (t.usage?.costUsd ?: settlement?.usage?.costUsd)?.let(::micros)
    }
    return AiAssistPiece(
      text = t.text.trim(),
      segments = segments,
      language = language,
      chargedMicros = charged,
      languageSource = source,
      timing = t.timing.name.lowercase(),
    )
  }

  private fun notReady() = AiAssistTranscribeCapabilities(emptyList(), CURRENCY, ready = false, reason = "not_ready")

  /** Il saldo del tentativo fisico, per il costo attestato e il codice HTTP. */
  private class SettlementCapture : ProviderAttemptLifecycle {
    @Volatile var settlement: ProviderSettlement? = null
    override suspend fun afterAttempt(settlement: ProviderSettlement) {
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
