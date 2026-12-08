package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import java.io.File
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * F12.pampai.4b · Cio' che serve all'esecutore per una domanda di una chat dei file (`AiAssistCall.chat`): il registro
 * delle chat (la storia e il turno salvato), il modello dei file della chat, il servizio fissato su quel modello e (L3)
 * il conteggio delle pagine di un PDF tenuto, per controllare che la copia sia davvero il taglio.
 */
class AssistFileTurns(
  val chats: AssistChatStore,
  val model: suspend (chatId: String) -> PampaiAssistFileModels.Choice?,
  val providers: suspend (PampaiAssistFileModels.Choice) -> List<ReadyProvider>,
  /** L3: le pagine del PDF [File]; un errore (o un numero diverso da quello del taglio) e' un file illeggibile. */
  val pdfPages: (File) -> Int = { -1 },
)

/**
 * F12.pampai.4b · L5 · La decisione del modello gia' presa per questa domanda (da «Continua in PampAI»): l'esecutore la
 * usa invece di sceglierne un'altra, cosi' il controllo della forma, il tetto del testo e il servizio sono di **una sola**
 * decisione.
 */
class AssistFileChoice(val choice: PampaiAssistFileModels.Choice) : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<AssistFileChoice>

  override fun toString(): String = "AssistFileChoice($choice)"
}

/**
 * F12.pampai.4b · L6 · La risposta e' arrivata (la spesa c'e' stata) ma il turno non si e' salvato: non e' un successo, e
 * il fornitore non si richiama. Nessun testo dell'utente nel messaggio.
 */
class AssistFilePersistenceException(cause: Throwable? = null) : IllegalStateException("turno della chat non salvato", cause)
