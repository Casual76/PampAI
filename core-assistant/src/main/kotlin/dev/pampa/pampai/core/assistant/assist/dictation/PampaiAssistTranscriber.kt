package dev.pampa.pampai.core.assistant.assist.dictation

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriber
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscript
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscription
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.GeminiProvider
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderObserverFailure
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.startup.DataStartup
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * F12.pampai.4c · Trascrittore cloud di PampAI per la dettatura delle altre app (`AiAssistDictationHost`):
 * - **PA-22 (costruzione pigra):** tutte le dipendenze che toccano il database ([RuntimeBudgetCoordinator],
 *   [ProviderFactory], [FreeOnlyGuard], [AiSettingsStore]) arrivano dietro [dagger.Lazy] e si risolvono **solo** dopo
 *   `dataUsable()`, cosi' costruire l'ospite sul filo Binder non apre mai Room prima di `DataStartup`.
 * - [capabilities] verifica su [io] (con timeout prudente e fallback `null`) se Aria e' accesa e se esiste almeno un
 *   provider STT verificato e ammesso da [FreeOnlyGuard]; senza, restituisce `null` cosi' la strada solo testo resta
 *   attiva e le richieste audio ricevono `not_ready` prima di aprire l'URI.
 * - [transcribe] per Groq/OpenRouter chiama `ready.provider.transcribe(...)` con lingua ISO-639-1 (`primaryLanguage`)
 *   dentro [RuntimeBudgetCoordinator.foregroundSpeech]; per [GeminiProvider] usa `complete()` dentro
 *   [RuntimeBudgetCoordinator.foreground] cosi' ogni singolo POST (incluso eventuale fallback a
 *   [GeminiProvider.FALLBACK_TRANSCRIBE_MODEL]) ha una prenotazione AI-06 separata e non puo' mai sforare il tetto.
 *   Da R36 (P-28b) anche `OpenRouterProvider.transcribe` manda `options.prompt` sul filo (tagliato a 800 caratteri come
 *   Groq); il vocabolario resta usato anche nella pulizia di `AiAssistDictation.prompt` per tutti i provider.
 */
@Singleton
class PampaiAssistTranscriber internal constructor(
  private val providers: suspend () -> List<ReadyProvider>,
  private val settings: suspend () -> AiSettings,
  private val freeOnly: () -> FreeOnlyGuard,
  private val budgets: () -> RuntimeBudgetCoordinator,
  private val dataUsable: () -> Boolean = { true },
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val capsTimeoutMillis: Long = CAPS_TIMEOUT_MILLIS,
) : AiAssistTranscriber {

  internal constructor(
    providers: suspend () -> List<ReadyProvider>,
    settings: suspend () -> AiSettings,
    freeOnly: FreeOnlyGuard,
    budgets: RuntimeBudgetCoordinator,
    dataUsable: () -> Boolean = { true },
    io: CoroutineDispatcher = Dispatchers.IO,
    capsTimeoutMillis: Long = CAPS_TIMEOUT_MILLIS,
  ) : this(providers, settings, { freeOnly }, { budgets }, dataUsable, io, capsTimeoutMillis)

  @Inject constructor(
    providers: dagger.Lazy<ProviderFactory>,
    settingsStore: dagger.Lazy<AiSettingsStore>,
    freeOnly: dagger.Lazy<FreeOnlyGuard>,
    budgets: dagger.Lazy<RuntimeBudgetCoordinator>,
    dataStartup: DataStartup,
  ) : this(
    providers = { providers.get().ordered(ProviderFactory.Kind.STT) },
    settings = { settingsStore.get().current() },
    freeOnly = { freeOnly.get() },
    budgets = { budgets.get() },
    dataUsable = { dataStartup.usable },
  )

  override fun capabilities(caller: AiAssistCaller): AiAssistDictationCapabilities? {
    if (!dataUsable()) return null
    return runCatching {
      runBlocking(io) {
        withTimeoutOrNull(capsTimeoutMillis) {
          val current = settings()
          if (!current.enabled) return@withTimeoutOrNull null
          val guard = freeOnly()
          val primary = providers().firstOrNull { ready ->
            val model = ready.sttModel?.takeIf { it.isNotBlank() } ?: return@firstOrNull false
            guard.blocksStt(ready.provider.id, model) == null
          } ?: return@withTimeoutOrNull null
          AiAssistDictationCapabilities(
            audio = true,
            formats = formatsFor(primary.provider.id),
            maxBytes = AiAssistDictation.MaxWavBytes,
            languages = emptyList(),
            auto = true,
            vocabularyTokens = AiAssistDictation.DefaultVocabularyTokens,
            text = true,
          )
        }
      }
    }.getOrNull()
  }

  override suspend fun transcribe(call: AiAssistTranscription): AiAssistTranscript {
    if (!dataUsable()) throw refusal(AiAssistError.NotReady)
    val current = try {
      settings()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      throw refusal(AiAssistError.NotReady)
    }
    if (!current.enabled) throw refusal(AiAssistError.NotReady)

    val mime = AiAssistDictation.mime(call.mime)
    val guard = freeOnly()
    val ordered = try {
      providers()
        .filter { ready -> !ready.sttModel.isNullOrBlank() && supportsMime(ready.provider.id, mime) }
        .map(guard::wrap)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      throw refusal(AiAssistError.NotReady)
    }
    if (ordered.isEmpty()) throw refusal(AiAssistError.NotReady)

    val budgetCoordinator = budgets()
    var sawRateLimit = false
    var retryAfterMillis: Long? = null
    var sawUnauthorized = false
    var sawFreeOnly = false

    for (ready in ordered) {
      val sttModel = ready.sttModel?.takeIf { it.isNotBlank() } ?: continue
      try {
        val transcript = if (ready.provider is GeminiProvider) {
          transcribeGeminiSinglePost(ready.provider as GeminiProvider, sttModel, call, mime, budgetCoordinator)
        } else {
          val providerLang = providerLanguage(ready.provider.id, call.language)
          val options = TranscribeOptions(
            model = sttModel,
            language = providerLang,
            prompt = call.hint.takeIf { it.isNotBlank() },
          )
          budgetCoordinator.foregroundSpeech(ready.provider.id, sttModel, PURPOSE_DICTATE) { onDispatch ->
            // G2-04: passa sul dispatcher IO prima del marker `onDispatch`, cosi' una cancellazione durante la
            // preparazione o il cambio dispatcher rilascia la riserva a zero senza consumare il tetto AI-06.
            withContext(io) {
              currentCoroutineContext().ensureActive()
              onDispatch()
              ready.provider.transcribe(call.audio, mime, options)
            }
          }
        }
        val text = transcript.text.trim()
        if (text.isEmpty()) throw refusal(AiAssistError.NoSpeech)
        // G2-10: se il provider Whisper restituisce il solo codice primario della lingua chiesta (es. `en` per `en-GB`),
        // preserva il tag regionale negoziato con la tastiera per il progresso e la pulizia.
        // G2-10: se il provider Whisper restituisce il solo codice primario/mappato della lingua chiesta (es. `en` per
        // `en-GB`, o `tl` per `fil`), preserva il tag negoziato con la tastiera per il progresso e la pulizia.
        val requestedLang = call.language
        val rawDetected = transcript.language?.trim()?.takeIf { AiAssistWriting.validLanguage(it) }
        val sentLang = providerLanguage(ready.provider.id, requestedLang)
        val detected = when {
          rawDetected == null -> requestedLang
          requestedLang != null && (
            AiAssistDictation.primaryLanguage(requestedLang).equals(rawDetected, ignoreCase = true) ||
              (sentLang != null && sentLang.equals(rawDetected, ignoreCase = true))
            ) -> requestedLang
          else -> rawDetected
        }
        return AiAssistTranscript(text = text, language = detected)
      } catch (e: AiAssistException) {
        throw e
      } catch (_: ProviderObserverFailure) {
        // Errore di contabilizzazione Room: mai fare failover dopo una scrittura budget fallita.
        throw refusal(AiAssistError.Failed)
      } catch (e: CancellationException) {
        if (!currentCoroutineContext().isActive) throw e
        if (e is ProviderAdmissionDenied) {
          when (e.reason) {
            COOLDOWN -> {
              sawRateLimit = true
              continue
            }
            FREE_ONLY -> {
              sawFreeOnly = true
              continue
            }
            in LIMIT_REASONS -> throw refusal(AiAssistError.LimitReached)
            else -> throw refusal(AiAssistError.Failed)
          }
        }
        throw refusal(AiAssistError.Failed)
      } catch (e: AiError.RateLimited) {
        if (e.freeModelCap && e.httpCode == null) {
          sawFreeOnly = true
          continue
        }
        sawRateLimit = true
        e.retryAfterSec?.takeIf { it.isFinite() && it >= 0.0 }?.let { sec ->
          val ms = (sec * 1_000.0).toLong()
          retryAfterMillis = if (retryAfterMillis == null) ms else minOf(retryAfterMillis!!, ms)
        }
        continue
      } catch (_: AiError.Unauthorized) {
        sawUnauthorized = true
        continue
      } catch (e: AiError.BadRequest) {
        if (call.language != null && isLanguageUnsupported(e)) {
          throw refusal(AiAssistError.LanguageUnsupported)
        }
        throw refusal(AiAssistError.Failed)
      } catch (_: AiError.Timeout) {
        // SpendFence: errore a spesa incerta, NON riprovare altri provider.
        throw refusal(AiAssistError.Timeout)
      } catch (_: AiError.Network) {
        throw refusal(AiAssistError.Failed)
      } catch (_: AiError.Server) {
        throw refusal(AiAssistError.Failed)
      } catch (_: AiError.Parse) {
        throw refusal(AiAssistError.Failed)
      } catch (_: Throwable) {
        throw refusal(AiAssistError.Failed)
      }
    }

    if (sawRateLimit) throw refusal(AiAssistError.LimitReached, retryAfterMillis)
    if (sawFreeOnly || sawUnauthorized) throw refusal(AiAssistError.NotReady)
    throw refusal(AiAssistError.NotReady)
  }

  /**
   * Sol #4: [GeminiProvider.transcribe] in R35 su un 400 fa un secondo POST silenzioso verso
   * [GeminiProvider.FALLBACK_TRANSCRIBE_MODEL] fuori dal budget. Qui usiamo [GeminiProvider.complete] con
   * `ContentPart.Document` (che `GeminiCodec.userParts` serializza nello stesso `inlineData` base64) dentro
   * [RuntimeBudgetCoordinator.foreground]: ogni singolo POST (incluso eventuale ripiego esplicito al fallback) viene
   * prenotato separatamente sul `BudgetLedger` / tetto AI-06.
   *
   * R36 (P-28c): ora `GeminiProvider.transcribe` fa una sola POST per modello sotto `ProviderWireAttempt`, ma resta questa
   * strada perche' (1) [RuntimeBudgetCoordinator.foregroundSpeech] prenota una volta sola e non mette un
   * `ProviderExecutionContext`, quindi il ripiego dell'engine sarebbe una seconda POST sulla stessa prenotazione, e (2)
   * l'engine ripiega su ogni `AiError.BadRequest`, mentre qui un blocco di sicurezza e una lingua rifiutata non ripiegano.
   * Passare la trascrizione al budget «sul filo» e' un lavoro a se', non dell'adozione.
   */
  private suspend fun transcribeGeminiSinglePost(
    provider: GeminiProvider,
    model: String,
    call: AiAssistTranscription,
    mime: String,
    budgetCoordinator: RuntimeBudgetCoordinator,
  ): Transcript {
    val prompt = buildString {
      append("Transcribe the speech in this audio verbatim")
      call.language?.let { append(" (language: $it)") }
      append(". Reply with the transcript only, no comments.")
      call.hint.takeIf { it.isNotBlank() }?.let { append(" Context: ").append(it) }
    }
    val audioBytes = call.audio.readBytes()
    val timeoutMs = call.timeoutMillis.coerceIn(5_000L, 60_000L).toInt()
    suspend fun send(targetModel: String): Transcript {
      val request = ChatRequest(
        model = targetModel,
        messages = listOf(
          Message.User(
            listOf(
              ContentPart.Text(prompt),
              ContentPart.Document(audioBytes, mime, "audio"),
            ),
          ),
        ),
        reasoning = ReasoningLevel.NONE,
        temperature = 0.0,
        readTimeoutMillis = timeoutMs,
      )
      val turn = budgetCoordinator.foreground(ModelPolicy(ExactModel(ProviderId.GEMINI, targetModel)), PURPOSE_DICTATE) {
        provider.complete(request)
      }
      return Transcript(text = turn.message.text.orEmpty().trim(), language = call.language)
    }
    return try {
      send(model)
    } catch (e: AiError.BadRequest) {
      // G2-06 (Opus N2): HTTP 200 con `promptFeedback.blockReason` (filtro sicurezza) non ripete sul modello di ripiego
      // e si comporta come `GeminiProvider.transcribe` R35 (trascrizione vuota -> `no_speech`).
      if (e.reason == BadReason.BLOCKED) return Transcript(text = "", language = call.language)
      if (call.language != null && isLanguageUnsupported(e)) throw e
      // R3-01 (Opus giro 3): HTTP 404 Gemini ("models/... is not found for API version v1beta") e' `MODEL_UNAVAILABLE`.
      if (e.reason != BadReason.GENERIC && e.reason != BadReason.MODEL_UNAVAILABLE) throw e
      if (model == GeminiProvider.FALLBACK_TRANSCRIBE_MODEL) throw e
      // Ripiego esplicito con una seconda prenotazione AI-06 separata: con cap residuo 0 viene bloccato prima della rete.
      send(GeminiProvider.FALLBACK_TRANSCRIBE_MODEL)
    }
  }

  private fun refusal(code: String, retryAfterMillis: Long? = null): AiAssistException =
    AiAssistException(AiAssistError(code, retryAfterMillis))

  private fun isLanguageUnsupported(error: AiError.BadRequest): Boolean {
    val raw = (error.providerMessage ?: error.message).orEmpty().lowercase()
    return "language" in raw && ("unsupported" in raw || "not supported" in raw || "invalid" in raw || "unrecognized" in raw)
  }

  internal companion object {
    const val CAPS_TIMEOUT_MILLIS = 2_500L
    const val PURPOSE_DICTATE = "dictate"
    private const val COOLDOWN = "COOLDOWN"
    private const val FREE_ONLY = "FREE_ONLY"
    private val LIMIT_REASONS = setOf(
      "CAP_EXCEEDED",
      "MONEY_CAP_EXCEEDED",
      "UNKNOWN_PRIOR_TOKENS",
      "UNKNOWN_PRIOR_MONEY",
      "UNBOUNDED_INPUT",
      "NO_GLOBAL_WINDOW",
    )

    private val GROQ_FORMATS = listOf(AiAssistDictation.Wav)
    private val GEMINI_FORMATS = listOf(AiAssistDictation.Wav, "audio/ogg", "audio/flac", "audio/mp4", "audio/mpeg")
    private val OPENROUTER_FORMATS = listOf(AiAssistDictation.Wav, "audio/ogg", "audio/mp4", "audio/mpeg")

    /**
     * Opus #3 + G2-10: Groq e OpenRouter (API Whisper) vogliono il codice ISO-639-1 a 2 lettere (`it`, `en`, `tl`),
     * non tag regionali (`it-IT`/`en-GB`) ne' codici a 3 lettere (`fil` -> `tl`; altri 3-lettere -> `null` auto-detect).
     * Gemini riceve il tag BCP-47 intero nel testo della richiesta.
     */
    internal fun providerLanguage(id: ProviderId, language: String?): String? {
      val clean = language?.trim()?.takeIf { it.isNotEmpty() } ?: return null
      return when (id) {
        ProviderId.GROQ, ProviderId.OPENROUTER, ProviderId.MISTRAL -> {
          val primary = AiAssistDictation.primaryLanguage(clean).lowercase()
          when {
            primary == "fil" -> "tl"
            primary.length == 2 -> primary
            else -> null
          }
        }
        ProviderId.GEMINI -> clean
      }
    }

    fun formatsFor(id: ProviderId): List<String> = when (id) {
      ProviderId.GROQ -> GROQ_FORMATS
      ProviderId.GEMINI -> GEMINI_FORMATS
      ProviderId.OPENROUTER -> OPENROUTER_FORMATS
      ProviderId.MISTRAL -> OPENROUTER_FORMATS
    }

    fun supportsMime(id: ProviderId, mime: String): Boolean =
      AiAssistDictation.mime(mime) in formatsFor(id)
  }
}
