package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistToolRules
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.declaredGroups
import java.util.UUID

/**
 * F12.pampai.4a1 · Il catalogo di una domanda di un'altra app, nell'ordine del contratto dell'engine (F8.123b/c/d):
 * 1. gli strumenti **grezzi** del catalogo montato ([MountedCatalog.rawLocal], [MountedCatalog.assistSets]) passano dalla
 *    tabella di PampAI ([AssistToolTable]);
 * 2. poi dalle regole dell'engine (`AiAssistCall.rules.registry`), che riconoscono gli strumenti remoti dell'app che
 *    chiede, li avvolgono nella loro guardia e, in una domanda non fidata, scrivono i nomi ammessi nel segno;
 * 3. solo alla fine ogni strumento rimasto si avvolge in [TracedTool], che dice cosa avvolge e delega davvero.
 *
 * Lo stesso catalogo vale per tutta la domanda (lo tiene [AssistToolGuard]). F12.pampai.4d: con [allowConfirmedWrites]
 * la tabella ammette anche le scritture confermate dell'app che chiede ([AssistToolTable.isConfirmedCallerWrite]).
 */
object AssistCatalog {
  fun registry(catalog: MountedCatalog, rules: AiAssistToolRules, allowConfirmedWrites: Boolean = false): ToolRegistry<PampaiToolContext> {
    if (rules.tools == AiAssistRequest.ToolsNone) return ToolRegistry(emptyList(), emptyList(), actionGroup = null)
    // C3: le app collegate come le vede l'assistenza (le fonti protette sul loro ponte di sola lettura).
    val sets = catalog.assistSets
    val raw: List<AiTool<PampaiToolContext>> =
      catalog.rawLocal.filter { AssistToolTable.admits(rules, it, allowConfirmedWrites) } +
        sets.flatMap { set -> set.tools.filter { AssistToolTable.admits(rules, it, allowConfirmedWrites) } }
    val filtered = rules.registry(ToolRegistry(raw, declaredGroups(raw, sets), actionGroup = null))
    val labels = sets.flatMap { set -> set.tools.map { it.name to set.catalog.appLabel } }.toMap()
    val traced = filtered.tools.map { TracedTool(it, app = labels[it.name]) }
    return ToolRegistry(traced, filtered.groups, actionGroup = filtered.actionGroup)
  }
}

/** Uno strumento che la tabella non ammette in questa domanda. Il messaggio ha solo il nome scelto dal modello. */
class AssistToolRefused(name: String) : Exception("strumento non consentito in questa domanda: $name")

/**
 * F12.pampai.4a1 · Il secondo controllo, in `prepareToolExecution`: lo strumento deve stare nel catalogo **di questa
 * domanda** ([registry], lo stesso per tutta la domanda) e passare ancora la tabella. Se no lancia [AssistToolRefused]:
 * l'orchestratore non fa partire lo strumento e il modello riceve un errore.
 */
class AssistToolGuard(
  private val rules: AiAssistToolRules,
  private val registry: ToolRegistry<PampaiToolContext>,
  /** F12.pampai.4d: le scritture confermate dell'app che chiede (lo stesso valore del catalogo della domanda). */
  private val allowConfirmedWrites: Boolean = false,
) {
  suspend fun prepare(call: ToolCall): ToolExecution {
    val tool = registry.find(call.name) ?: throw AssistToolRefused(call.name)
    if (!AssistToolTable.admits(rules, tool, allowConfirmedWrites)) throw AssistToolRefused(call.name)
    return ToolExecution(UUID.randomUUID().toString())
  }
}
