package dev.pampa.pampai.core.assistant.memory

import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractor
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractorConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.orchestrator.AiUsageSink
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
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

/**
 * Il cancello del dopo-turno (F12.pampai.3, C8/C11): [beforeDispatch] e [afterReply] lanciano una
 * `CancellationException` quando il dopo-turno non vale piu' (il telefono si e' bloccato, la chat e' stata cancellata,
 * il messaggio non e' piu' sul ramo attivo); [dispatch] fa girare l'invio dove serve (il lavoro del dopo-turno, che si
 * puo' fermare).
 */
interface MemoryExtractorGate {
  suspend fun beforeDispatch()
  suspend fun afterReply()
  suspend fun <T> dispatch(block: suspend () -> T): T = block()
}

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
    gate: MemoryExtractorGate? = null,
  ): MemoryExtractorTarget? {
    val base = preferred ?: providers.ordered(ProviderFactory.Kind.CHAT).firstOrNull() ?: return null
    val settings = settingsStore.current()
    val plain = settings.copy(openRouterFallbacks = emptyList())
    val builtProvider = providers.build(base.provider.id, plain)
    val guarded = if (builtProvider != null) freeOnly.wrap(builtProvider, built = plain) else freeOnly.wrap(base, built = settings)
    val routerModel = guarded.model(ModelTier.ROUTER)
    val extractor = AiMemoryExtractor(
      provider = ExtractorShield(guarded.provider, gate),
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

  /**
   * Lo scudo davanti al provider dell'estrattore (F12.pampai.3):
   * - C4: nessuna riga che sembra un segreto parte mai verso il modello (difesa in piu' oltre ai filtri della memoria);
   * - C8/C11: il [MemoryExtractorGate] decide prima dell'invio e a risposta arrivata se il dopo-turno vale ancora
   *   (telefono bloccato, chat cancellata, ramo cambiato), e l'invio stesso gira dove il cancello vuole.
   */
  internal class ExtractorShield(private val inner: ChatProvider, private val gate: MemoryExtractorGate?) : ChatProvider by inner {
    override suspend fun complete(request: ChatRequest): ChatTurn {
      gate?.beforeDispatch()
      val clean = scrub(request)
      val reply = if (gate != null) gate.dispatch { inner.complete(clean) } else inner.complete(clean)
      gate?.afterReply()
      return reply
    }
  }

  companion object {
    private const val HIDDEN = "[dato sensibile nascosto]"

    /** La richiesta senza le righe che sembrano segreti (le virgolette del messaggio restano al loro posto). */
    internal fun scrub(request: ChatRequest): ChatRequest = request.copy(
      messages = request.messages.map { message ->
        when (message) {
          is Message.User -> Message.User(message.parts.map { part -> if (part is ContentPart.Text) ContentPart.Text(scrubText(part.text)) else part })
          is Message.System -> Message.System(scrubText(message.text))
          else -> message
        }
      },
    )

    internal fun scrubText(text: String): String = text.lines().joinToString("\n") { line ->
      if (!AiMemoryPolicy.looksSecret(line)) {
        line
      } else {
        buildString {
          if (line.trimStart().startsWith("«")) append("«")
          if (line.trimStart().startsWith("- [")) append(line.substringBefore("]") + "] ")
          append(HIDDEN)
          if (line.trimEnd().endsWith("»")) append("»")
        }
      }
    }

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
