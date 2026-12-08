package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.pampa.pampai.core.assistant.settings.ThinkingChoice
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F12.pampai.2a (PA-12) · La precedenza del ragionamento: la scelta della conversazione > un'impostazione esplicita
 * dell'utente > lo stile > l'euristica di PampAI. Pura, senza motore.
 */
class ThinkingPolicyTest {
  private val fast = AiModelStyleChoice(style = AiModelStyle.FAST, chosenAtMillis = 1L)
  private val noStyle = AiModelStyleChoice()
  private val heuristic = { ThinkingLevel.MEDIUM }

  private fun resolve(
    conversation: ThinkingLevel? = null,
    choice: ThinkingChoice? = null,
    auto: Boolean = true,
    fixed: ThinkingLevel = ThinkingLevel.HIGH,
    style: AiModelStyleChoice = fast,
  ) = ThinkingPolicy.resolve(conversation, choice, auto, fixed, style, heuristic)

  @Test fun conversationChoiceBeatsEverything() {
    assertEquals(ThinkingLevel.LOW, resolve(conversation = ThinkingLevel.LOW, choice = ThinkingChoice.EXPLICIT, auto = false))
    assertEquals(ThinkingLevel.HIGH, resolve(conversation = ThinkingLevel.HIGH, choice = ThinkingChoice.STYLE))
    assertEquals(ThinkingLevel.MEDIUM, resolve(conversation = ThinkingLevel.MEDIUM, choice = ThinkingChoice.AUTO))
  }

  @Test fun explicitBeatsStyleAndHeuristic() {
    assertEquals(ThinkingLevel.HIGH, resolve(choice = ThinkingChoice.EXPLICIT, auto = false))
    // Il caso del bug: un modello scelto per la conversazione senza un suo livello non spegne la scelta esplicita.
    assertEquals(ThinkingLevel.HIGH, resolve(conversation = null, choice = ThinkingChoice.EXPLICIT, auto = false))
    // Un livello esplicito salvato prima della 2a (`thinkingAuto` spento, nessuna scelta nuova) resta.
    assertEquals(ThinkingLevel.HIGH, resolve(choice = null, auto = false))
  }

  @Test fun styleBeatsHeuristic() {
    assertEquals(ThinkingLevel.LOW, resolve(choice = ThinkingChoice.STYLE))
    // Chi ha scelto uno stile e non ha mai toccato il ragionamento: lo stile.
    assertEquals(ThinkingLevel.LOW, resolve(choice = null, auto = true))
    assertEquals(ThinkingLevel.HIGH, resolve(choice = null, style = AiModelStyleChoice(style = AiModelStyle.ACCURATE, chosenAtMillis = 2L)))
  }

  @Test fun automaticUsesHeuristic() {
    assertEquals(ThinkingLevel.MEDIUM, resolve(choice = ThinkingChoice.AUTO))
    assertEquals(ThinkingLevel.MEDIUM, resolve(choice = null, style = noStyle))
    // Uno stile mai scelto non conta.
    assertEquals(ThinkingLevel.MEDIUM, resolve(choice = ThinkingChoice.STYLE, style = noStyle))
  }

  @Test fun switchesBetweenExplicitStyleAndAuto() {
    // Esplicito -> stile -> Automatico -> esplicito di nuovo: vale sempre l'ultima scelta, nell'ordine di PA-12.
    assertEquals(ThinkingLevel.HIGH, resolve(choice = ThinkingChoice.EXPLICIT, auto = false))
    assertEquals(ThinkingLevel.LOW, resolve(choice = ThinkingChoice.STYLE, auto = true))
    assertEquals(ThinkingLevel.MEDIUM, resolve(choice = ThinkingChoice.AUTO, auto = true))
    assertEquals(ThinkingLevel.LOW, resolve(choice = ThinkingChoice.EXPLICIT, auto = false, fixed = ThinkingLevel.LOW))
  }

  @Test fun heuristicFollowsTheQuestion() {
    assertEquals(ThinkingLevel.HIGH, ThinkingPolicy.heuristic(deep = true, confident = true, hasAttachments = false, question = "corta"))
    assertEquals(ThinkingLevel.LOW, ThinkingPolicy.heuristic(deep = false, confident = true, hasAttachments = false, question = "timer di 5 minuti"))
    assertEquals(ThinkingLevel.MEDIUM, ThinkingPolicy.heuristic(deep = false, confident = true, hasAttachments = true, question = "e questa?"))
    assertEquals(ThinkingLevel.MEDIUM, ThinkingPolicy.heuristic(deep = false, confident = false, hasAttachments = false, question = "ciao"))
  }
}
