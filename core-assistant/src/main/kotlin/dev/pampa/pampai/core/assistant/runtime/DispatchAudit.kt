package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.*
import dev.pampa.pampai.core.assistant.db.DispatchAuditEntity
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * F12.pampai.2a · `keepTurnModel` dietro un router di modelli (`openrouter/free`, `openrouter/auto`): al primo giro il
 * servizio sceglie un modello e lo dice (`servedModel`); dal secondo l'orchestratore chiede proprio quello, sullo stesso
 * servizio, per tenere calda la cache. Qui si ricordano, per la domanda in corso, i modelli serviti dietro **quello
 * specifico** router: il controllo del modello scelto ([audited]) e quello del bilancio (`RuntimeBudgetCoordinator`) li
 * ammettono **solo** se il modello scelto dall'utente e' esattamente quel router ([ModelRouting.isRouter]) e il servizio e'
 * lo stesso. Un modello concreto resta blindato; dietro `openrouter/free` si annotano solo modelli gratuiti;
 * «Solo modelli gratuiti» (`FreeOnlyGuard`) controlla comunque ogni invio, anche quello del modello servito.
 */
internal class RouterServedModels : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<RouterServedModels>

  private val served = ConcurrentHashMap.newKeySet<String>()

  /** Il servizio [provider], chiesto [requested], ha risposto con [model]: si ricorda solo se [requested] e' un router. */
  fun note(provider: ProviderId, requested: String, model: String?, catalogue: ModelCatalogue? = null) {
    if (model.isNullOrBlank() || model == requested) return
    if (!ModelRouting.isRouter(provider, requested) || ModelRouting.isRouter(provider, model)) return
    // Difesa in profondita' (NB-08): dietro il router dei gratuiti non si annotano modelli a pagamento nemmeno con freeOnly spento.
    if (provider == ProviderId.OPENROUTER && requested == AiDefaults.OPENROUTER_FREE_ROUTER && !AiFreeOnly.isFree(model, catalogue)) return
    served += key(provider, requested, model)
  }

  /** Vero se [model] su [provider] e' il modello scelto, o quello servito dietro quello stesso router in questa domanda. */
  fun allows(identity: ExactModel, provider: ProviderId, model: String): Boolean =
    provider == identity.provider && (model == identity.model ||
      (ModelRouting.isRouter(identity.provider, identity.model) && key(provider, identity.model, model) in served))

  private fun key(provider: ProviderId, router: String, model: String) = "${provider.name}|$router|$model"
}

/** Each call keeps its immutable requested policy; provider callback includes its wire retries. */
internal fun ReadyProvider.audited(attempt: String, conversation: Long, message: Long, policy: ModelPolicy?,
  persist: suspend (DispatchAuditEntity) -> Unit): ReadyProvider {
  val inner = provider
  val catalog = catalogue
  // Senza il contesto del bilancio (prove, strade senza `foreground`) i modelli serviti si ricordano qui, per questa domanda.
  val local = RouterServedModels()
  suspend fun served(): RouterServedModels = currentCoroutineContext()[RouterServedModels] ?: local
  fun attach(request: ChatRequest) = request.copy(beforeDispatch = { wire ->
    val groqSearch = request.webSearch && wire.provider == ProviderId.GROQ &&
      policy?.identity?.provider == ProviderId.GROQ && wire.model == GroqProvider.SEARCH_MODEL
    check(policy == null || groqSearch || served().allows(policy.identity, wire.provider, wire.model)) { "Il provider ha tentato di cambiare il modello scelto" }
    persist(DispatchAuditEntity(attemptId = attempt, conversationId = conversation, messageId = message,
      atMillis = System.currentTimeMillis(), provider = wire.provider.name, model = wire.model,
      requested = policy?.effort?.name ?: "AUTO", resolved = wire.resolved.name,
      effective = wire.effective, support = wire.support, adaptation = wire.adaptation))
    request.beforeDispatch(wire)
  })
  return copy(provider = object : ChatProvider by inner {
    override suspend fun complete(request: ChatRequest): ChatTurn =
      reportChatLimit { inner.complete(attach(request)) }
        .also { turn -> served().note(inner.id, request.model, turn.servedModel, catalog) }

    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      reportChatLimit {
        inner.stream(attach(request)).collect { delta ->
          if (delta is ChatDelta.Finish) served().note(inner.id, request.model, delta.servedModel, catalog)
          emit(delta)
        }
      }
    }
  })
}

/** Un limite comune segue la stessa politica del 429. I dinieghi di spesa e di selezione restano definitivi. */
private suspend inline fun <T> reportChatLimit(block: () -> T): T = try {
  block()
} catch (denied: ProviderAdmissionDenied) {
  currentCoroutineContext().ensureActive()
  val limit = denied.cause as? AiError.RateLimited
  if (denied.reason == "COOLDOWN" && limit != null) throw limit
  throw denied
}
