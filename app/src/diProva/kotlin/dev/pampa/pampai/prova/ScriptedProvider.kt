package dev.pampa.pampai.prova

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.Usage
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject

/** I copioni del servizio finto (PA-18). [wire] e' la parola del broadcast. */
enum class Copione(val wire: String) {
  /** Una risposta di testo. */
  TESTO("testo"),

  /** Una chiamata a uno strumento di lettura ([ScriptedProvider.READ_TOOLS]), poi una risposta che dice cosa ha letto. */
  STRUMENTO("strumento"),

  /** Un errore del servizio (503), come lo darebbe un servizio vero che non risponde. */
  ERRORE("errore");

  companion object {
    fun of(wire: String?): Copione? = entries.firstOrNull { it.wire == wire?.trim()?.lowercase() }
  }
}

/**
 * Il servizio IA finto «a copione» (PA-18): prende il posto del client vero che `ProviderFactory` costruisce e risponde
 * dal [copione], **senza rete e senza chiavi** (la chiave del client non si legge mai). Solo nelle build di prova
 * (`app/src/diProva`, `debug` e `prova`); la release non ha questa classe.
 *
 * - Le domande del router (quelle con `jsonSchema`) ricevono `{}`: il router dell'engine lo legge come «nessuna scelta» e
 *   ripiega sui gruppi di serie (`AiRouter.parse`, poi `fallback`), cioe' il gruppo ARIA di PampAI. Cosi' l'errore del
 *   copione `errore` arriva sulla domanda vera, non sul router.
 * - `listModels` (la verifica di una chiave, il rinfresco del catalogo) risponde col catalogo salvato di quel servizio
 *   ([savedCatalogue]), o con uno piccolo coi modelli di serie: il rinfresco riscrive lo stesso catalogo, non lo sporca.
 * - `transcribe` (la voce) segue anch'esso il copione: restituisce [TRANSCRIPT] su `testo`/`strumento`, e 503 su `errore`,
 *   cosi' col copione acceso la dettatura non tocca mai la rete reale.
 */
class ScriptedProvider(
  private val real: ChatProvider,
  private val copione: Copione,
  private val savedCatalogue: suspend () -> ModelCatalogue?,
) : ChatProvider by real {

  override suspend fun complete(request: ChatRequest): ChatTurn {
    if (request.jsonSchema != null) return turn(request, Message.Assistant("{}"), FinishReason.STOP)
    return when (val step = step(request)) {
      is Step.Text -> turn(request, Message.Assistant(step.text), FinishReason.STOP)
      is Step.Tool -> turn(request, Message.Assistant(null, listOf(ToolCall(CALL_ID, step.name, JsonObject(emptyMap())))), FinishReason.TOOL_CALLS)
    }
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    if (request.jsonSchema != null) {
      emit(ChatDelta.Text("{}"))
      emit(finish(request, FinishReason.STOP))
      return@flow
    }
    when (val step = step(request)) {
      is Step.Text -> {
        // A pezzi, come uno stream vero: l'interfaccia deve vedere arrivare il testo.
        step.text.chunked(24).forEach { emit(ChatDelta.Text(it)) }
        emit(finish(request, FinishReason.STOP))
      }
      is Step.Tool -> {
        emit(ChatDelta.ToolCallPart(0, CALL_ID, step.name, "{}"))
        emit(finish(request, FinishReason.TOOL_CALLS))
      }
    }
  }

  override suspend fun listModels(): ModelCatalogue = savedCatalogue() ?: ModelCatalogue(
    chat = listOfNotNull(AiDefaults.chatModel(id), AiDefaults.classifierModel(id)).distinct().map { ModelInfo(it, it, ModelKind.CHAT) },
    stt = listOf(AiDefaults.sttModel(id)).map { ModelInfo(it, it, ModelKind.STT) },
  )

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = when (copione) {
    Copione.ERRORE -> throw AiError.Server(503, "copione: trascrizione finta non disponibile (503)")
    Copione.TESTO, Copione.STRUMENTO -> Transcript(text = TRANSCRIPT, language = options.language)
  }

  private sealed interface Step {
    data class Text(val text: String) : Step
    data class Tool(val name: String) : Step
  }

  /** Il passo del copione per questa richiesta. L'errore si lancia qui, prima di qualunque risposta. */
  private fun step(request: ChatRequest): Step = when (copione) {
    Copione.ERRORE -> throw AiError.Server(503, "copione: servizio finto non disponibile (503)")
    Copione.TESTO -> Step.Text(TEXT)
    Copione.STRUMENTO -> {
      val result = request.messages.lastOrNull() as? Message.ToolResult
      if (result != null) {
        Step.Text("Copione «strumento»: ho chiamato «${result.name}» e ho letto: ${result.content.take(160)}")
      } else {
        val offered = request.tools.map { it.name }.toSet()
        READ_TOOLS.firstOrNull { it in offered }?.let { Step.Tool(it) }
          ?: Step.Text("Copione «strumento»: nessuno strumento di lettura del copione fra quelli offerti (${READ_TOOLS.joinToString()}).")
      }
    }
  }

  private fun turn(request: ChatRequest, message: Message.Assistant, reason: FinishReason) =
    ChatTurn(message, reason, USAGE, RateLimitInfo.EMPTY, servedModel = request.model)

  private fun finish(request: ChatRequest, reason: FinishReason) =
    ChatDelta.Finish(reason, USAGE, RateLimitInfo.EMPTY, servedModel = request.model)

  companion object {
    const val TEXT = "Risposta di prova dal copione: il servizio finto funziona, niente rete e niente chiavi."
    const val TRANSCRIPT = "Trascrizione di prova dal copione."

    /** Strumenti di sola lettura, senza argomenti, del gruppo ARIA (quello di serie del router). In ordine di preferenza. */
    val READ_TOOLS = listOf("aiuto", "memoria_elenco", "app_collegate")

    const val CALL_ID = "copione-1"
    private val USAGE = Usage(promptTokens = 12, completionTokens = 18, totalTokens = 30)
  }
}
