package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.pampa.pampai.core.assistant.settings.ThinkingChoice

/**
 * F12.pampai.2a (PA-12) · Quanto pensa Aria in una domanda. L'ordine e' tassativo:
 * 1. la scelta della conversazione (`ModelPolicy.effort`);
 * 2. un'impostazione esplicita dell'utente (un livello fisso: [ThinkingChoice.EXPLICIT], o `thinkingAuto` spento salvato
 *    prima della 2a), che resta finche' l'utente non sceglie uno stile o passa ad «Automatico»;
 * 3. lo stile scelto (`AiModelStyles.thinking`), se l'utente non ha poi scelto «Automatico»;
 * 4. l'euristica di PampAI ([heuristic]).
 *
 * Prima della 2a il ramo 2 valeva solo con `modelPolicy == null`: con un modello scelto per la conversazione ma senza un
 * suo livello l'impostazione dell'utente spariva.
 */
object ThinkingPolicy {

  fun resolve(
    conversation: ThinkingLevel?,
    choice: ThinkingChoice?,
    thinkingAuto: Boolean,
    fixed: ThinkingLevel,
    style: AiModelStyleChoice,
    heuristic: () -> ThinkingLevel,
  ): ThinkingLevel {
    conversation?.let { return it }
    val explicit = choice == ThinkingChoice.EXPLICIT || (choice == null && !thinkingAuto)
    if (explicit) return fixed
    if (choice != ThinkingChoice.AUTO && style.chosen) return AiModelStyles.thinking(style.style)
    return heuristic()
  }

  /**
   * L'euristica di PampAI: alto quando la domanda e' profonda o l'utente ha chiesto di pensarci di piu', basso su una
   * domanda secca che finisce in uno strumento, medio nel mezzo.
   */
  fun heuristic(deep: Boolean, confident: Boolean, hasAttachments: Boolean, question: String): ThinkingLevel = when {
    deep -> ThinkingLevel.HIGH
    confident && !hasAttachments && question.length < 90 -> ThinkingLevel.LOW
    else -> ThinkingLevel.MEDIUM
  }
}
