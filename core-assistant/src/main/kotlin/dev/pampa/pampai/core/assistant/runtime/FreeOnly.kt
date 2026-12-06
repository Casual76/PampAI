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
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import javax.inject.Inject
import javax.inject.Singleton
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
  fun blocks(settings: AiSettings, provider: ProviderId, request: ChatRequest, catalogue: ModelCatalogue?): String? {
    if (!AiFreeOnly.applies(settings, provider)) return null
    if (!AiFreeOnly.isFree(request.model, catalogue)) return "${request.model} e' a pagamento"
    if (request.webSearch) return "la ricerca web di OpenRouter e' a pagamento"
    return null
  }

  /**
   * [model] e' **sicuramente** a pagamento secondo il [catalogue] di OpenRouter (D1): c'e' nel catalogo, non e' `:free`, non
   * e' il router dei gratuiti, e un suo prezzo e' maggiore di zero. Un prezzo sconosciuto, un modello che il catalogo non
   * ha o un catalogo assente non sono «sicuramente»: nei casi incerti l'interruttore resta acceso.
   */
  fun surelyPaid(model: String, catalogue: ModelCatalogue?): Boolean {
    if (AiFreeOnly.isFree(model, catalogue)) return false
    val info = catalogue?.chat(model) ?: return false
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
  @Suppress("unused") private val catalogue: suspend (ProviderId) -> ModelCatalogue?,
  private val clock: () -> Long,
) {
  @Inject constructor(store: AiSettingsStore, catalogs: ModelCatalogStore) : this(
    settings = { store.current() },
    catalogue = { catalogs.load(it) },
    clock = System::currentTimeMillis,
  )

  internal constructor(store: AiSettingsStore) : this({ store.current() }, { null }, System::currentTimeMillis)

  /** Lo stesso [ready], col client di OpenRouter avvolto dal limite (gli altri servizi restano com'erano). */
  fun wrap(ready: ReadyProvider): ReadyProvider =
    if (ready.provider.id != ProviderId.OPENROUTER || ready.provider is Guarded) ready
    else ready.copy(provider = Guarded(ready.provider, ready.catalogue))

  private inner class Guarded(private val inner: ChatProvider, private val catalogue: ModelCatalogue?) : ChatProvider by inner {
    private suspend fun check(request: ChatRequest) {
      val reason = FreeOnly.blocks(settings(), inner.id, request, catalogue) ?: return
      throw FreeOnly.refusal(reason, clock())
    }

    override suspend fun complete(request: ChatRequest): ChatTurn {
      check(request)
      return inner.complete(request)
    }

    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      check(request)
      emitAll(inner.stream(request))
    }
  }
}
