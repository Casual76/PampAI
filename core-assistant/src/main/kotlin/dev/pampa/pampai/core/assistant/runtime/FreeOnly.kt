package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderAttempt
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptLifecycle
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * «Solo modelli gratuiti» per PampAI (PA-06, risposta D1 = A di Alessio).
 *
 * L'engine 4.0 accende l'interruttore di serie e lo applica quando costruisce il servizio (`ProviderFactory.build`,
 * `AiFreeOnly.limit`): chat, profondo, router e riserve di OpenRouter diventano gratuiti. Ma PampAI dopo rimette i suoi
 * modelli (il modello scelto per la conversazione con `pinTo`, «Rigenera con…», l'aiuto per le immagini, la ricerca), e
 * una richiesta a pagamento partiva lo stesso. Qui ci sono le due regole di PampAI:
 * - [blocks]: il limite sul **modello effettivo, subito prima dell'invio** ([FreeOnlyGuard]);
 * - [surelyPaid]: per il passo dell'avvio dei dati che scrive la preferenza di chi aggiorna
 *   (`startup/FreeOnlyStartupStep.kt`).
 *
 * Solo OpenRouter, come nell'engine: Groq e Gemini sono gratuiti fino al tetto del giorno della chiave.
 */
internal object FreeOnly {

  /**
   * Il perche' di un blocco, o null se [request] puo' partire. Con l'interruttore acceso, su OpenRouter, il modello deve
   * essere sicuramente gratuito (`:free`, il router dei gratuiti, o gratuito nel catalogo; senza catalogo vale solo il
   * nome). Anche la ricerca web di OpenRouter (il plugin `web`) si paga a parte con qualunque modello: con l'interruttore
   * acceso non parte nemmeno quella (la ricerca web ripiega su DuckDuckGo).
   */
  fun blocks(settings: AiSettings, provider: ProviderId, request: ChatRequest, catalogue: ModelCatalogue?): String? =
    blocksAttempt(settings, provider, request.model, listOf(request.model), request.webSearch, catalogue)

  /**
   * Il perche' di un blocco sul tentativo effettivo al trasporto (compresi tutti i [modelCandidates], cioe' il primario e
   * le riserve `models` montate dal client OpenRouter, e [webSearch]), o null se puo' partire.
   */
  fun blocksAttempt(
    settings: AiSettings,
    provider: ProviderId,
    model: String,
    modelCandidates: List<String>,
    webSearch: Boolean,
    catalogue: ModelCatalogue?,
  ): String? {
    if (!AiFreeOnly.applies(settings, provider)) return null
    val candidates = (listOf(model) + modelCandidates).distinct()
    val paid = candidates.firstOrNull { !AiFreeOnly.isFree(it, catalogue) }
    if (paid != null) return "$paid e' a pagamento"
    if (webSearch) return "la ricerca web di OpenRouter e' a pagamento"
    return null
  }

  /** Vero se [model] STT e' gratuito (`:free`, router dei gratuiti, o gratuito nel catalogo `chat`/`stt`). */
  fun isFreeStt(model: String, catalogue: ModelCatalogue?): Boolean =
    AiFreeOnly.isFree(model, catalogue) || catalogue?.stt?.firstOrNull { it.id == model }?.free == true

  /** Il perche' di un blocco per una trascrizione vocale su [provider], o null se puo' partire. */
  fun blocksStt(settings: AiSettings, provider: ProviderId, model: String?, catalogue: ModelCatalogue?): String? {
    if (!AiFreeOnly.applies(settings, provider)) return null
    val effective = model?.takeIf { it.isNotBlank() } ?: settings.sttModel(provider)
    if (!isFreeStt(effective, catalogue)) return "$effective (trascrizione) e' a pagamento"
    return null
  }

  /**
   * [model] e' **sicuramente** a pagamento secondo il [catalogue] di OpenRouter (D1): c'e' nel catalogo (`chat` o `stt`),
   * non e' `:free`, non e' il router dei gratuiti, e un suo prezzo e' maggiore di zero. Un prezzo sconosciuto, un modello
   * che il catalogo non ha o un catalogo assente non sono «sicuramente»: nei casi incerti l'interruttore resta acceso.
   */
  fun surelyPaid(model: String, catalogue: ModelCatalogue?): Boolean {
    if (isFreeStt(model, catalogue)) return false
    val info = catalogue?.chat(model) ?: catalogue?.stt?.firstOrNull { it.id == model } ?: return false
    return (info.pricePromptPerM ?: 0.0) > 0.0 || (info.priceCompletionPerM ?: 0.0) > 0.0
  }

  /**
   * L'errore di una richiesta fermata: lo stesso che l'engine da' quando non c'e' un gratuito (`NoFreeModels`), cosi' i
   * consumi lo contano come «tetto giornaliero gratuito» e un altro servizio verificato prende la domanda, come per un 429.
   */
  fun refusal(reason: String, now: Long): AiError.RateLimited {
    val day = 86_400_000L
    val message = "Solo modelli gratuiti: $reason, la richiesta non parte"
    return AiError.RateLimited(
      retryAfterSec = ((now / day + 1) * day - now) / 1000.0,
      rateLimit = RateLimitInfo.EMPTY,
      freeModelCap = true,
      message = message,
      httpCode = null,
      providerMessage = null,
    )
  }
}

/**
 * Il limite di «Solo modelli gratuiti» sul modello effettivo, **subito prima dell'invio** (PA-06). Avvolge il client di
 * OpenRouter di ogni [ReadyProvider] che PampAI usa per mandare una domanda: quelli della chat e della sessione (anche
 * col modello scelto per la conversazione e con «Rigenera con…», `AssistantEngine.orderedProviders`, da cui vengono anche
 * il titolo e la ricerca web), l'aiuto per le immagini (`ModelSelection.interpretImages`) e la ricerca
 * (`ProviderResearchModel`). Controlla il modello di **ogni** richiesta, qualunque modello ci abbia messo PampAI dopo
 * l'engine. Una richiesta fermata non manda niente a OpenRouter.
 *
 * Non sta nel `decorate` del `ProviderFactory`: li' nasconderebbe il tipo del client anche alla verifica della chiave, e la
 * build vera non leggerebbe piu' i crediti di OpenRouter. Le riserve di OpenRouter (`models` nella richiesta) le filtra gia'
 * l'engine quando costruisce il client.
 */
@Singleton
class FreeOnlyGuard internal constructor(
  private val settings: suspend () -> AiSettings,
  private val catalogue: suspend (ProviderId) -> ModelCatalogue?,
  private val clock: () -> Long,
) {
  @Inject constructor(store: AiSettingsStore, catalogs: ModelCatalogStore) : this(
    settings = { store.current() },
    catalogue = { catalogs.load(it) },
    clock = System::currentTimeMillis,
  )

  internal constructor(store: AiSettingsStore) : this({ store.current() }, { null }, System::currentTimeMillis)

  /**
   * Verifica un [ProviderAttempt] effettivo al confine del trasporto contro le impostazioni correnti (per
   * `RuntimeBudgetCoordinator.Adapter.beforeAttempt`, anche dopo sospensioni o retry).
   */
  suspend fun blocksAttempt(attempt: ProviderAttempt): String? {
    val current = settings()
    val provider = attempt.dispatch.provider
    if (!AiFreeOnly.applies(current, provider)) return null
    return FreeOnly.blocksAttempt(current, provider, attempt.dispatch.model, attempt.modelCandidates, attempt.webSearch, catalogue(provider))
  }

  /** Lo stesso [ready], col client di OpenRouter avvolto dal limite (gli altri servizi restano com'erano). */
  fun wrap(ready: ReadyProvider): ReadyProvider =
    if (ready.provider.id != ProviderId.OPENROUTER || ready.provider is Guarded) ready
    else ready.copy(provider = Guarded(ready.provider, ready.catalogue))

  private class AttemptBlocked(val refusal: AiError.RateLimited) : CancellationException(refusal.message)

  private inner class Guarded(private val inner: ChatProvider, private val catalogue: ModelCatalogue?) : ChatProvider by inner {
    private suspend fun effectiveCatalogue(): ModelCatalogue? = catalogue ?: this@FreeOnlyGuard.catalogue(inner.id)

    private suspend fun check(request: ChatRequest) {
      val reason = FreeOnly.blocks(settings(), inner.id, request, effectiveCatalogue()) ?: return
      throw FreeOnly.refusal(reason, clock())
    }

    /**
     * Aggancia la guardia sul tentativo effettivo (`ProviderWireAttempt.begin`), cosi' controlla anche le riserve
     * `openRouterFallbacks` gia' montate nel client, ogni retry interno (es. dopo 400) e i cambi a runtime.
     */
    private fun withAttemptGuard(request: ChatRequest): ChatRequest {
      val existing = request.lifecycle
      val gate = object : ProviderAttemptLifecycle {
        override suspend fun beforeAttempt(attempt: ProviderAttempt) {
          val reason = FreeOnly.blocksAttempt(
            settings(),
            attempt.dispatch.provider,
            attempt.dispatch.model,
            attempt.modelCandidates,
            attempt.webSearch,
            effectiveCatalogue(),
          )
          if (reason != null) throw AttemptBlocked(FreeOnly.refusal(reason, clock()))
          existing.beforeAttempt(attempt)
        }

        override suspend fun afterAttempt(settlement: ProviderSettlement) {
          existing.afterAttempt(settlement)
        }
      }
      return request.copy(lifecycle = gate)
    }

    override suspend fun complete(request: ChatRequest): ChatTurn {
      check(request)
      return try {
        inner.complete(withAttemptGuard(request))
      } catch (e: AttemptBlocked) {
        throw e.refusal
      }
    }

    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      check(request)
      try {
        emitAll(inner.stream(withAttemptGuard(request)))
      } catch (e: AttemptBlocked) {
        throw e.refusal
      }
    }

    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
      val reason = FreeOnly.blocksStt(settings(), inner.id, options.model, effectiveCatalogue())
      if (reason != null) throw FreeOnly.refusal(reason, clock())
      return inner.transcribe(audio, mime, options)
    }
  }
}
