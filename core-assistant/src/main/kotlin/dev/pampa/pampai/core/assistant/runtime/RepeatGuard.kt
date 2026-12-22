package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.DelegatingAiTool
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.receipts.LedgerAttempt
import dev.pampa.pampai.core.assistant.receipts.PreviousOperationRequiresDecision
import dev.pampa.pampai.core.assistant.receipts.notStarted
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RepeatNotice
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * Le scritture del turno passano da qui prima di partire. Quella che il registro ferma ([LedgerAttempt]) non diventa un
 * errore qualunque: lo strumento non gira, e il modello riceve la ricevuta di prima o «non partita», con l'esito giusto.
 * [canAsk] falso dove il foglio non si puo' mostrare: li' una ripetizione da confermare non parte, e il modello lo dice.
 */
internal class RepeatGuard(private val attempt: LedgerAttempt, private val canAsk: Boolean) : AbstractCoroutineContextElement(Key) {

  private val answered = ConcurrentHashMap<String, ToolOutput>()
  private val notices = ConcurrentHashMap<String, RepeatNotice>()

  suspend fun prepare(call: ToolCall, tool: AiTool<PampaiToolContext>?, ctx: PampaiToolContext): ToolExecution {
    var notice: RepeatNotice? = null
    return try {
      val execution = attempt.prepare(call) { doubt ->
        if (!canAsk) throw PreviousOperationRequiresDecision(doubt.before.last(), notStarted(CANNOT_ASK))
        val asking = RepeatNotice(RepeatSheet.TITLE, RepeatSheet.detail(doubt), RepeatSheet.already(doubt))
        // Un foglio solo: chi chiede gia' da se' ci mette dentro l'avviso.
        if (tool?.needsConfirmation == true || call.name in OWN_SHEET) { notice = asking; true }
        else ctx.confirmSafety(PampaiConfirmationGate.REPEAT, asking.title, asking.detail) == null
      }
      notice?.let { notices[execution.operationId] = it }
      execution
    } catch (e: PreviousOperationRequiresDecision) {
      ToolExecution(UUID.randomUUID().toString()).also { answered[it.operationId] = e.output }
    }
  }

  /** Il catalogo del turno. Dopo una risposta interrotta ogni scrittura puo' fermarsi ad aspettare la persona. */
  fun guarded(registry: ToolRegistry<PampaiToolContext>): ToolRegistry<PampaiToolContext> =
    (if (attempt.afterInterruption) waiting else plain).getOrPut(registry) {
      ToolRegistry(registry.tools.map { if (SourceBridgePolicy.actionFor(it.name, it.isAction)) Guarded(it, attempt.afterInterruption) else it },
        registry.groups, registry.actionGroup, registry.deferred, registry.searchTerms)
    }

  private class Guarded(private val inner: AiTool<PampaiToolContext>, waits: Boolean) : DelegatingAiTool<PampaiToolContext>(inner) {
    override val awaitsConfirmation = waits || inner.awaitsConfirmation

    override suspend fun run(args: JsonObject, ctx: PampaiToolContext, execution: ToolExecution): ToolOutput {
      val guard = currentCoroutineContext()[Key] ?: return inner.run(args, ctx, execution)
      guard.answered.remove(execution.operationId)?.let { return it }
      val notice = guard.notices.remove(execution.operationId) ?: return inner.run(args, ctx, execution)
      return withContext(notice) { inner.run(args, ctx, execution) }
    }
  }

  companion object Key : CoroutineContext.Key<RepeatGuard> {
    /** Chiedono da se' solo in certi casi, e negli altri chiamano [PampaiToolContext.confirmRepeat]. */
    private val OWN_SHEET = setOf("ricorda", "apri_url")

    private const val CANNOT_ASK = "prima che la risposta si fermasse lo stesso strumento era gia' partito, e da qui l'utente non puo' confermare " +
      "sullo schermo. Digli che questa non e' partita: se la vuole, basta che la chieda di nuovo nella chat di PampAI."

    // Un catalogo cambia di rado: l'involucro si rifa' solo allora.
    private val plain = Collections.synchronizedMap(WeakHashMap<ToolRegistry<PampaiToolContext>, ToolRegistry<PampaiToolContext>>())
    private val waiting = Collections.synchronizedMap(WeakHashMap<ToolRegistry<PampaiToolContext>, ToolRegistry<PampaiToolContext>>())
  }
}
