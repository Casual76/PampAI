package dev.pampa.pampai.core.assistant

import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolCall
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue
import org.junit.Test

/** Se un giorno l'engine nascondesse altro, questa cade prima che le prove di riservatezza passino a vuoto. */
class WireTextTest {
  @Test fun everyPartOfAMessageIsReadable() {
    val call = ToolCall("c-1", "strumento_di_prova", buildJsonObject { put("campo", "argomento-sentinella") })
    val sent = listOf(
      Message.System("sistema-sentinella"),
      Message.User("domanda-sentinella"),
      Message.Assistant("risposta-sentinella", listOf(call), JsonPrimitive("grezzo-sentinella"), ProviderId.GEMINI),
      Message.ToolResult("c-1", "strumento_di_prova", "esito-sentinella"),
    ).wireText()
    for (part in listOf("sistema", "domanda", "risposta", "argomento", "grezzo", "esito")) {
      assertTrue(part, sent.contains("$part-sentinella"))
    }
  }
}
