package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.db.OperationEntity
import dev.pampa.pampai.core.assistant.receipts.RepeatDoubt
import dev.pampa.pampai.core.assistant.receipts.outcome
import dev.pampa.pampai.core.assistant.tools.Text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Le parole del foglio per un'azione che dopo uno stop forse si ripete: che cosa era gia' partito e che cosa partirebbe. */
internal object RepeatSheet {

  private val names = mapOf(
    "timer_crea" to "un timer", "sveglia_crea" to "una sveglia", "promemoria_crea" to "un promemoria", "torcia" to "la torcia",
    "evento_crea" to "un evento nel calendario", "messaggio_prepara" to "un messaggio", "email_prepara" to "un'email",
    "chiama" to "una telefonata", "volume" to "il volume", "apri_app" to "aprire un'app", "apri_url" to "aprire un link",
    "musica_riproduci" to "la musica", "musica_controllo" to "un comando alla musica", "condividi" to "una condivisione",
    "ricorda" to "una cosa da ricordare",
  )

  const val TITLE = "Fare di nuovo questa azione?"

  /** Il foglio intero: che cosa era gia' partito, e che cosa partirebbe adesso. */
  fun detail(doubt: RepeatDoubt): String = already(doubt) + "\nAdesso partirebbe:\n• " + action(doubt.call.name, doubt.call.arguments)

  /** Solo che cosa era gia' partito: per il foglio di uno strumento che chiede gia' da se'. */
  fun already(doubt: RepeatDoubt): String {
    val shown = doubt.before.takeLast(MAX_SHOWN).map { "\n• " + action(it.toolName, runCatching { Json.parseToJsonElement(it.argumentsJson) }.getOrNull()) + ", " + end(it) }
    val more = doubt.before.size - shown.size
    return "Prima che la risposta si fermasse era già partito:" + shown.joinToString("") + if (more > 0) "\n• e altre $more" else ""
  }

  private fun end(row: OperationEntity): String = when (row.outcome) {
    ToolOutcome.COMPLETED -> "già fatto"
    ToolOutcome.ACCEPTED -> "già inviato"
    ToolOutcome.PARTIAL -> "fatto solo in parte"
    else -> "ma non so com'è finito"
  }

  private fun action(tool: String, arguments: JsonElement?): String {
    val said = if (arguments == null || AiMemoryPolicy.looksSecret(arguments.toString())) "" else Text.oneLine(values(arguments).joinToString(", "), 120)
    return (names[tool] ?: tool.replace('_', ' ')) + if (said.isEmpty()) "" else " ($said)"
  }

  private fun values(element: JsonElement): List<String> = when (element) {
    is JsonObject -> element.values.flatMap(::values)
    is JsonArray -> element.flatMap(::values)
    is JsonPrimitive -> listOfNotNull(element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() })
  }

  private const val MAX_SHOWN = 3
}
