package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.provider.*
import dev.pampa.pampai.core.assistant.db.DispatchAuditEntity
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * F12.pampai.2a · `keepTurnModel` dietro un router di modelli (`openrouter/free`, `openrouter/auto`): al primo giro il
 * servizio sceglie un modello e lo dice (`servedModel`); dal secondo l'orchestratore chiede proprio quello, sullo stesso
 * servizio, per tenere calda la cache. Qui si ricordano, per la domanda in corso, i modelli serviti dietro un router: il
 * controllo del modello scelto ([audited]) e quello del bilancio (`RuntimeBudgetCoordinator`) li ammettono **solo** se il
 * modello scelto dall'utente e' un router ([ModelRouting.isRouter]) e il servizio e' lo stesso. Un modello concreto resta
 * blindato; «Solo modelli gratuiti» (`FreeOnlyGuard`) controlla comunque ogni invio, anche quello del modello servito.
 */
internal class RouterServedModels : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<RouterServedModels>

  private val served = ConcurrentHashMap.newKeySet<String>()

  /** Il servizio [provider], chiesto [requested], ha risposto con [model]: si ricorda solo se [requested] e' un router. */
  fun note(provider: ProviderId, requested: String, model: String?) {
    if (model.isNullOrBlank() || model == requested) return
    if (!ModelRouting.isRouter(provider, requested) || ModelRouting.isRouter(provider, model)) return
    served += key(provider, model)
  }

  /** Vero se [model] su [provider] e' il modello scelto, o quello servito dietro il router scelto in questa domanda. */
  fun allows(identity: ExactModel, provider: ProviderId, model: String): Boolean =
    provider == identity.provider && (model == identity.model ||
      (ModelRouting.isRouter(identity.provider, identity.model) && key(provider, model) in served))

  private fun key(provider: ProviderId, model: String) = "${provider.name}|$model"
}

/** Each call keeps its immutable requested policy; provider callback includes its wire retries. */
internal fun ReadyProvider.audited(attempt: String, conversation: Long, message: Long, policy: ModelPolicy?,
  persist: suspend (DispatchAuditEntity) -> Unit): ReadyProvider {
  val inner = provider
  // Senza il contesto del bilancio (prove, strade senza `foreground`) i modelli serviti si ricordano qui, per questa domanda.
  val local = RouterServedModels()
  suspend fun served(): RouterServedModels = currentCoroutineContext()[RouterServedModels] ?: local
  fun attach(request: ChatRequest) = request.copy(beforeDispatch = { wire ->
    check(policy == null || served().allows(policy.identity, wire.provider, wire.model)) { "Il provider ha tentato di cambiare il modello scelto" }
    persist(DispatchAuditEntity(attemptId = attempt, conversationId = conversation, messageId = message,
      atMillis = System.currentTimeMillis(), provider = wire.provider.name, model = wire.model,
      requested = policy?.effort?.name ?: "AUTO", resolved = wire.resolved.name,
      effective = wire.effective, support = wire.support, adaptation = wire.adaptation))
    request.beforeDispatch(wire)
  })
  return copy(provider = object : ChatProvider by inner {
    override suspend fun complete(request: ChatRequest): ChatTurn =
      inner.complete(attach(request)).also { turn -> served().note(inner.id, request.model, turn.servedModel) }

    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      inner.stream(attach(request)).collect { delta ->
        if (delta is ChatDelta.Finish) served().note(inner.id, request.model, delta.servedModel)
        emit(delta)
      }
    }
  })
}
