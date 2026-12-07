package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.provider.ReadyProvider

/**
 * F12.pampai.4b · Cio' che serve all'esecutore per una domanda di una chat dei file (`AiAssistCall.chat`): il registro
 * delle chat (la storia e il turno salvato), il modello dei file della chat e il servizio fissato su quel modello.
 */
class AssistFileTurns(
  val chats: AssistChatStore,
  val model: suspend (chatId: String) -> PampaiAssistFileModels.Choice?,
  val providers: suspend (PampaiAssistFileModels.Choice) -> List<ReadyProvider>,
  /** L3: le pagine di un PDF tenuto (scheletro). */
  val pdfPages: (java.io.File) -> Int = { -1 },
)
