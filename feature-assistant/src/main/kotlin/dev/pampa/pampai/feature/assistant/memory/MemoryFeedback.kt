package dev.pampa.pampai.feature.assistant.memory

import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult

/** Frasi italiane chiare per gli esiti della memoria (R29/R32), usate sia in chat sia in «Cosa ricordo di te». */
internal object MemoryFeedback {
  const val EXPIRED = "Questa proposta è scaduta."
  const val SECRET_REFUSED = "Non salvo ciò che sembra una chiave o una password."
  const val EXCLUDED = "Questo argomento è tra quelli che hai escluso."
  const val NOT_ALLOWED = "Non è possibile salvare questo ricordo in questo momento."
  const val LIMIT_REACHED = "La memoria è piena: dimentica qualcosa per fare spazio."
  const val DUPLICATE = "Lo ricordo già."
  const val KEPT = "Tengo il ricordo più recente."
  const val READ_ONLY = "La cassaforte è in sola lettura: nessuna modifica salvata."
  const val UNDO_EXPIRED = "Non è più possibile annullare questa modifica."

  fun forAnswerOutcome(result: String): String? = when (result) {
    AiMemoryProposalResult.OutcomeNotFound -> EXPIRED
    AiMemoryProposalResult.OutcomeRefused -> SECRET_REFUSED
    AiMemoryProposalResult.OutcomeExcluded -> EXCLUDED
    AiMemoryProposalResult.OutcomeNotAllowed -> NOT_ALLOWED
    AiMemoryProposalResult.OutcomeLimitReached -> LIMIT_REACHED
    AiMemoryProposalResult.OutcomeDuplicate -> DUPLICATE
    AiMemoryProposalResult.OutcomeKept -> KEPT
    else -> null
  }

  fun forRememberOutcome(result: String): String? = when (result) {
    AiMemoryProposalResult.OutcomeRefused -> SECRET_REFUSED
    AiMemoryProposalResult.OutcomeExcluded -> EXCLUDED
    AiMemoryProposalResult.OutcomeNotAllowed -> NOT_ALLOWED
    AiMemoryProposalResult.OutcomeLimitReached -> LIMIT_REACHED
    AiMemoryProposalResult.OutcomeDuplicate -> DUPLICATE
    AiMemoryProposalResult.OutcomeKept -> KEPT
    else -> null
  }
}
