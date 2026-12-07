package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistToolRules
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext

/** F12.pampai.4a1 · Il catalogo di una domanda di un'altra app (scheletro). */
object AssistCatalog {
  fun registry(catalog: MountedCatalog, rules: AiAssistToolRules): ToolRegistry<PampaiToolContext> = TODO("F12.pampai.4a1")
}

/** Uno strumento che la tabella non ammette in questa domanda. */
class AssistToolRefused(name: String) : Exception("strumento non consentito in questa domanda: $name")

/** F12.pampai.4a1 · Il secondo controllo, in `prepareToolExecution` (scheletro). */
class AssistToolGuard(private val rules: AiAssistToolRules, private val registry: ToolRegistry<PampaiToolContext>) {
  suspend fun prepare(call: ToolCall): ToolExecution = TODO("F12.pampai.4a1")
}
