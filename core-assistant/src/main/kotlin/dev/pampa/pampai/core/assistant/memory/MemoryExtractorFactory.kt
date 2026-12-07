package dev.pampa.pampai.core.assistant.memory

import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractor
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractorConfig
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.orchestrator.AiUsageSink
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Bersaglio pronto per il dopo-turno: provider effettivo, modello del router, policy di budget ed estrattore. */
data class MemoryExtractorTarget(
  val providerId: ProviderId,
  val model: String,
  val policy: ModelPolicy,
  val extractor: AiMemoryExtractor,
)

/**
 * Costruisce l'[AiMemoryExtractor] per il dopo-turno:
 * - usa il modello del router (`provider.model(ModelTier.ROUTER)`) del provider effettivo;
 * - avvolge sempre il provider in [FreeOnlyGuard] (PA-06: «Solo modelli gratuiti»);
 * - disattiva `openRouterFallbacks` cosi' `RuntimeBudgetCoordinator` verifica il modello esatto senza ripieghi a pagamento;
 * - contabilizza i consumi in [UsageRepository] con soli numeri (mai testo del turno, dei ricordi o del messaggio d'errore del provider);
 * - non e' mai collegato ad `AiDiagnosticsLog` ne' ai log `Log.*`.
 */
@Singleton
class MemoryExtractorFactory @Inject constructor(
  private val providers: ProviderFactory,
  private val settingsStore: AiSettingsStore,
  private val freeOnly: FreeOnlyGuard,
  private val usage: UsageRepository,
) {

  suspend fun create(
    preferred: ReadyProvider?,
    config: AiMemoryExtractorConfig = AiMemoryExtractorConfig(),
    zone: ZoneId = ZoneId.systemDefault(),
  ): MemoryExtractorTarget? {
    val base = preferred ?: providers.ordered(ProviderFactory.Kind.CHAT).firstOrNull() ?: return null
    val settings = settingsStore.current()
    val clean = providers.build(base.provider.id, settings.copy(openRouterFallbacks = emptyList())) ?: base
    val guarded = freeOnly.wrap(clean)
    val routerModel = guarded.model(ModelTier.ROUTER)
    val extractor = AiMemoryExtractor(
      provider = guarded.provider,
      model = routerModel,
      config = config,
      usageSink = sanitizedUsageSink(usage),
      zone = zone,
    )
    return MemoryExtractorTarget(
      providerId = guarded.provider.id,
      model = routerModel,
      policy = ModelPolicy(ExactModel(guarded.provider.id, routerModel)),
      extractor = extractor,
    )
  }

  companion object {
    /**
     * Sink dei consumi per la memoria: solo numeri di gettoni/durata/limiti, mai testo dei ricordi
     * ne' `providerMessage` restituito dal fornitore.
     */
    internal fun sanitizedUsageSink(usage: UsageRepository): AiUsageSink = AiUsageSink { event ->
      usage.onTurn(
        event.copy(
          error = event.error?.let(::stripText),
        ),
      )
    }

    private fun stripText(error: AiError): AiError = when (error) {
      is AiError.Unauthorized -> AiError.Unauthorized(GENERIC_ERROR, error.httpCode, providerMessage = null)
      is AiError.RateLimited -> AiError.RateLimited(
        retryAfterSec = error.retryAfterSec,
        rateLimit = error.rateLimit,
        freeModelCap = error.freeModelCap,
        message = GENERIC_ERROR,
        httpCode = error.httpCode,
        providerMessage = null,
      )
      is AiError.Server -> AiError.Server(error.code, GENERIC_ERROR, providerMessage = null)
      is AiError.BadRequest -> AiError.BadRequest(
        code = error.code,
        message = GENERIC_ERROR,
        reason = error.reason,
        providerMessage = null,
        failedGeneration = null,
      )
      is AiError.Network -> AiError.Network(GENERIC_ERROR)
      is AiError.Timeout -> AiError.Timeout(GENERIC_ERROR)
      is AiError.Parse -> AiError.Parse(GENERIC_ERROR)
    }

    private const val GENERIC_ERROR = "memory_extract_error"
  }
}
