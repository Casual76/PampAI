package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistToolRules
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolWrapper
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy

/**
 * F12.pampai.4a1 · La tabella degli strumenti delle domande delle altre app (§ C del brief). Vale **due volte**: quando
 * si costruisce il catalogo della domanda ([AssistCatalog.registry]) e subito prima di ogni chiamata
 * ([AssistToolGuard.prepare], in `prepareToolExecution`).
 *
 * | domanda                        | strumenti                                                                       |
 * |--------------------------------|---------------------------------------------------------------------------------|
 * | `tools = none`                 | nessuno                                                                         |
 * | non fidata (qualunque `tools`) | solo le **letture** dell'app che chiede                                         |
 * | `caller_only`                  | solo le letture dell'app che chiede                                             |
 * | `caller` (di serie)            | le letture dell'app che chiede e delle altre app collegate, e il web ([WebTools]) |
 *
 * Mai, in nessuna riga: scritture e azioni (neanche confermate), lavori lunghi, gli strumenti del telefono (contatti,
 * calendario, SMS, notifiche, sveglie, schermo, dispositivo), la memoria e il profilo di Aria (PA-21: chi chiede da
 * un'altra app non legge la persona). Nel dubbio: no.
 */
object AssistToolTable {

  /** Gli strumenti locali che una domanda fidata con `caller` puo' usare: il web pubblico e i conti, niente del telefono. */
  val WebTools: Set<String> = setOf("cerca_web", "leggi_pagina", "wikipedia", "definizione", "valuta")

  /** Quanti involucri si attraversano al piu' (come l'orchestratore dell'engine). */
  private const val MAX_DEPTH = 8

  /** Lo strumento vero sotto gli involucri (la traccia, la guardia dell'engine). */
  fun base(tool: AiTool<*>): AiTool<*> = chain(tool).last()

  /**
   * [tool] legge e basta: lui e ogni involucro non sono azioni, non chiedono conferme, non sono lavori lunghi; il nome
   * non e' una scrittura nota di una fonte ([SourceBridgePolicy]); il gruppo dell'app non e' un gruppo di azioni.
   */
  fun isRead(tool: AiTool<*>): Boolean {
    val chain = chain(tool)
    if (chain.any { it.isAction || it.needsConfirmation || it.longRunning || it.awaitsConfirmation }) return false
    val base = chain.last()
    if (SourceBridgePolicy.actionFor(base.name, false)) return false
    if (base is RemoteTool<*> && base.catalog.groups.any { it.id == base.info.group && it.action }) return false
    return true
  }

  /** [tool] puo' girare per questa domanda? */
  fun admits(rules: AiAssistToolRules, tool: AiTool<*>): Boolean {
    if (rules.tools == AiAssistRequest.ToolsNone || !rules.allowsTools) return false
    if (!isRead(tool)) return false
    val base = base(tool)
    if (ownedByCaller(rules, base)) return true
    // Fuori dall'app che chiede: solo una domanda fidata con `caller`.
    if (rules.untrusted || rules.tools != AiAssistRequest.ToolsCaller) return false
    return when (base) {
      is RemoteTool<*> -> rules.allowsOtherApps
      else -> rules.allowsNetwork && base.name in WebTools
    }
  }

  /** Uno strumento remoto dell'app che chiede: l'autorita' e il pacchetto che il sistema ha dato per chi chiama. */
  private fun ownedByCaller(rules: AiAssistToolRules, base: AiTool<*>): Boolean {
    val remote = base as? RemoteTool<*> ?: return false
    val authority = rules.caller.toolsAuthority ?: return false
    return remote.catalog.authority == authority && remote.catalog.packageName == rules.caller.packageName
  }

  private fun chain(tool: AiTool<*>): List<AiTool<*>> {
    val out = ArrayList<AiTool<*>>(2)
    var current: AiTool<*> = tool
    out += current
    var depth = 0
    while (current is AiToolWrapper && depth++ < MAX_DEPTH) {
      current = current.wrapped
      out += current
    }
    return out
  }
}
