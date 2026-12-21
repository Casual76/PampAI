package dev.pampa.pampai.core.assistant.assist.transcribe

import android.util.Log
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBudgetStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectOutput
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectionBudget
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectionReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrector
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPrompt
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptLifecycle
import dev.antigravity.fluidengine.ai.provider.ProviderDispatchCertainty
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderObserverFailure
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.pampa.pampai.core.assistant.assist.AssistExecutor
import dev.pampa.pampai.core.assistant.assist.AssistUsage
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.FreeOnly
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** P-40. Il ponte controlla ingresso, consenso, concorrenza e sostituzioni. Nessuna sessione di chat. */
class PampaiCorrections internal constructor(
  private val db: () -> PampaiDatabase,
  private val providers: suspend () -> List<ReadyProvider>,
  private val settings: suspend () -> AiSettings,
  private val budgets: () -> RuntimeBudgetCoordinator,
) : AiAssistCorrector {
  @Inject constructor(
    database: dagger.Lazy<PampaiDatabase>,
    factory: dagger.Lazy<ProviderFactory>,
    keys: AiKeyStore,
    store: AiSettingsStore,
    guard: dagger.Lazy<FreeOnlyGuard>,
    coordinator: dagger.Lazy<RuntimeBudgetCoordinator>,
  ) : this(database::get, { AssistExecutor.providersFor(factory.get(), keys, store.current(), guard.get()) },
    store::current, coordinator::get)

  // Solo per le correzioni, per la durata del processo. Nessun testo del rifiuto o della richiesta.
  private val withoutSchema = android.util.LruCache<Pair<ProviderId, String>, Boolean>(128)

  // Il protocollo della correzione non trasporta una cartella. Solo le spese dell'app
  // nel periodo conservato dal tracker, senza riutilizzare i tetti in denaro dell'audio.
  fun part() = AiAssistCorrectHost(this, AiAssistCorrectionBudget { pkg, key ->
    val usd = if (key == null) db().usageEvents().correctionCost(pkg) else 0.0
    AiAssistBudgetStatus(java.math.BigDecimal.valueOf(usd).movePointRight(6)
      .setScale(0, java.math.RoundingMode.HALF_UP).longValueExact(), null, "USD")
  })

  override suspend fun correct(caller: AiAssistCaller, opId: String, prompt: AiAssistPrompt): AiAssistCorrectOutput {
    val current = settings()
    if (!current.enabled) fail(AiAssistError.NotReady)
    val ready = providers().firstOrNull { it.chatModel.isNotBlank() } ?: fail(AiAssistError.NotReady)
    val id = ready.provider.id
    val model = ready.chatModel
    val attempted = AtomicBoolean()
    var dispatched: ProviderSettlement? = null
    val request = ChatRequest(
      model = model,
      messages = listOf(Message.System(requireNotNull(prompt.system)), Message.User(prompt.user)),
      reasoning = ReasoningLevel.NONE,
      jsonSchema = SCHEMA.takeUnless { withoutSchema.get(id to model) == true },
      readTimeoutMillis = 60_000,
      // Anche un adattatore che prova a togliere un parametro dopo un 400 può inviare una sola volta.
      beforeDispatch = { dispatch ->
        if (!attempted.compareAndSet(false, true)) {
          // Il client ha identificato il parametro da omettere. La modifica vale dalla prossima
          // correzione, senza un secondo invio né un altro consumo per questa richiesta.
          val previous = dispatched
          if (previous?.httpStatus == 400 && previous.certainty == ProviderDispatchCertainty.RESPONSE_RECEIVED &&
            previous.attempt.structuredOutput && dispatch.provider == id && dispatch.model == model &&
            "response_format" in dispatch.adaptation.orEmpty().split(',')) {
            withoutSchema.put(id to model, true)
          }
          throw ProviderAdmissionDenied("CORRECT_ALREADY_SENT")
        }
      },
      // beforeDispatch precede la prenotazione AI-06 e la verifica finale delle chiavi.
      // Solo il saldo del trasporto distingue una chiamata da un rifiuto locale.
      lifecycle = object : ProviderAttemptLifecycle {
        override suspend fun afterAttempt(settlement: ProviderSettlement) {
          if (settlement.certainty != ProviderDispatchCertainty.NOT_DISPATCHED) dispatched = settlement
        }
      },
    )
    if (FreeOnly.blocks(current, id, request, ready.catalogue) != null) fail(AiAssistError.NotReady)
    val start = System.currentTimeMillis()
    var turn: ChatTurn? = null
    var error: AiError? = null
    try {
      val answer = budgets().foreground(ModelPolicy(ExactModel(id, model)), "correct") {
        ready.provider.complete(request).also { turn = it }
      }
      val cost = when {
        (answer.usage?.costUsd ?: 0.0) > 0 -> "paid"
        AiKeyBilling.applies(id) && ready.billing in setOf(AiKeyBilling.Billing, AiKeyBilling.BillingAssumed) -> "unknown"
        id != ProviderId.OPENROUTER || AiFreeOnly.isFree(model, ready.catalogue) -> "free"
        answer.usage?.costUsd == null -> "unknown"
        else -> "paid"
      }
      return AiAssistCorrectOutput(answer.message.text.orEmpty(), AiAssistCorrectionReceipt(id.label, cost, true))
    } catch (e: ProviderAdmissionDenied) {
      fail(AssistExecutor.admissionError(e.reason))
    } catch (_: ProviderObserverFailure) {
      fail(AiAssistError.Failed)
    } catch (e: AiError) {
      error = e
      fail(when (e) {
        is AiError.RateLimited -> if (e.freeModelCap && e.httpCode == null) AiAssistError.NotReady else AiAssistError.LimitReached
        is AiError.Unauthorized -> AiAssistError.NotReady
        is AiError.Timeout -> AiAssistError.Timeout
        else -> AiAssistError.Failed
      })
    } finally {
      // Saldo prima del callback, anche se il JSON non passerà la validazione di R38.
      val wire = dispatched
      val failure = error?.let(AssistUsage::code)
      if (wire != null || turn != null) withContext(NonCancellable) {
        val usage = turn?.usage ?: wire?.usage
        val limits = turn?.rateLimit ?: wire?.rateLimit
        val now = System.currentTimeMillis()
        try {
          db().usageEvents().insert(UsageEventEntity(
            atMillis = now, provider = id.id, model = model, kind = "CORRECT", callerApp = caller.packageName,
            promptTokens = usage?.promptTokens, completionTokens = usage?.completionTokens,
            // Il totale dato a Notes è una spesa. Il listino di un modello gratuito non è un addebito.
            costUsd = usage?.costUsd?.takeIf { it.isFinite() && it >= 0.0 },
            durationMillis = (now - start).coerceAtLeast(0), conversationId = null,
            error = when {
              turn != null -> null
              failure != null -> failure
              wire?.httpStatus == 400 -> "BAD_REQUEST"
              else -> "INTERRUPTED"
            },
            rateLimited = error is AiError.RateLimited, remainingRequests = limits?.remainingRequests,
            remainingTokens = limits?.remainingTokens,
          ))
        } catch (e: Exception) {
          // La correzione arrivata, o il suo errore vero, vale più della riga dei consumi. Solo il tipo, mai un testo.
          Log.w("Correzioni", "consumo non scritto: ${e.javaClass.simpleName}")
        }
      }
    }
  }

  private fun fail(code: String): Nothing = throw AiAssistException(AiAssistError(code))

  private companion object {
    // Con lo schema stretto tutte le proprietà devono essere obbligatorie. L'occorrenza
    // è ammessa solo nella seconda variante, mai null (R38 la scarterebbe).
    val SCHEMA = Json.parseToJsonElement("""
      {"type":"object","additionalProperties":false,"required":["replacements"],
       "properties":{"replacements":{"type":"array","items":{"anyOf":[
        {"type":"object","additionalProperties":false,"required":["segment","from","to"],
         "properties":{"segment":{"type":"string"},"from":{"type":"string"},"to":{"type":"string"}}},
        {"type":"object","additionalProperties":false,"required":["segment","from","to","occurrence"],
         "properties":{"segment":{"type":"string"},"from":{"type":"string"},"to":{"type":"string"},"occurrence":{"type":"integer"}}}
       ]}}}}
    """).jsonObject
  }
}
