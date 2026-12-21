package dev.pampa.pampai.prova

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.Citation
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.ImageEditProvider
import dev.antigravity.fluidengine.ai.provider.ImageEditRequest
import dev.antigravity.fluidengine.ai.provider.ImageEditResult
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderAttempt
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptKind
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptLifecycle
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderDispatch
import dev.antigravity.fluidengine.ai.provider.ProviderDispatchCertainty
import dev.antigravity.fluidengine.ai.provider.ProviderExecutionContext
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderObserverFailure
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.ProviderTransportStart
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.TranscriptSegment
import dev.antigravity.fluidengine.ai.provider.TranscriptWord
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.ToolArgumentValidator
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** I copioni del servizio finto (PA-18). [wire] e' la parola del broadcast. */
enum class Copione(val wire: String) {
  /** Una risposta di testo. */
  TESTO("testo"),

  /** Una chiamata a uno strumento di lettura ([ScriptedProvider.READ_TOOLS]), poi una risposta che dice cosa ha letto. */
  STRUMENTO("strumento"),

  /** Un errore del servizio (503), come lo darebbe un servizio vero che non risponde. */
  ERRORE("errore"),

  /**
   * F12.pampai.6b1 · Una risposta di circa 4.000 caratteri con un elenco, una tabella e un blocco di codice, a pezzi da 12
   * caratteri ogni 15 ms (il passo di Groq): il testo che arriva, il tick per carattere, i fotogrammi.
   */
  LUNGO("lungo"),

  /**
   * F12.pampai.6b1 · La prima chiamata un 429 al minuto col `retry-after` di 20 s, la seconda la risposta: l'attesa
   * **dell'engine** («… riprovo fra 20 s», coi `WaitTick`).
   */
  LIMITE_BREVE("limite_breve"),

  /**
   * F12.pampai.6b1 · La prima chiamata un 429 al minuto col `retry-after` di **75 s**, la seconda la risposta: l'engine
   * non aspetta oltre i 60 s, quindi si vede **il riprovo di PampAI** («Riprovo fra 75 s · Annulla»).
   */
  LIMITE("limite"),

  /** F12.pampai.6b1 · Sempre un 429 «requests per day (RPD)» nella forma di Groq, con 7 minuti d'attesa: il limite del giorno. */
  LIMITE_GIORNO("limite_giorno"),

  /**
   * F12.pampai.6b1 (giro 1) · Sempre un 401 nella forma di Groq, passato dal mapper dell'engine: «Groq ha rifiutato la
   * chiave…» col tasto «Apri le chiavi».
   */
  CHIAVE("chiave"),

  /** F12.pampai.6b1 (giro 1) · Sempre la rete che manca, prima di qualunque testo: «Niente rete…» e «Riprova». */
  RETE("rete"),

  /**
   * F12.pampai.6b1 (giro 1) · Il modello senza chiave (`NO_KEYS`): «Nessuna chiave verificata…» col tasto «Apri le chiavi».
   * Nell'app vera succede prima di chiamare il servizio; qui il servizio finto lo dice con lo stesso fallimento
   * dell'orchestratore (`AssistantFailure(NO_KEYS)`), che l'engine lascia passare cosi' com'e'.
   */
  SENZA_CHIAVE("senza_chiave"),

  /**
   * F12.pampai.6b2 (§ 10.1) · Una risposta con un blocco Python pieno di parentesi quadre doppie (`np.array([[1, 2]])`,
   * `grid[[0]]`, `[[0] * 3 for _ in range(3)]`) e due righe vuote fra due funzioni, lo stesso codice in linea e in fondo
   * il chip `[[apri:Meteo]]`: il ripiego di P-60, «Copia» e «Leggi» che salta il codice. **Niente link.**
   */
  CODICE("codice"),

  /**
   * F12.pampai.6b2 (§ 10.1) · La risposta dice quale variante di «Rigenera ▾» ha letto nel contesto in coda all'ultima
   * domanda («Versione: più breve», …, «Versione: di nuovo»), più un paragrafo e un piccolo blocco di codice: le versioni
   * si riconoscono e «Leggi» ha del codice da saltare. **Niente link.**
   */
  VARIANTI("varianti"),

  /** F12.pampai.6b2 (§ 10.1) · Una risposta con un link Markdown e un indirizzo nudo. **Solo per l'emulatore** (passo B3b). */
  LINK("link"),

  /**
   * F12.pampai.6b3 (§ 10.1) · Una risposta coi suggerimenti di seguito ([ScriptedProvider.FOLLOW_UPS_TEXT]): un `[[segue:…]]`
   * dentro un blocco di codice, uno a meta' frase, e in fondo `[[apri:Meteo]]`, tre `segue` validi e uno troppo lungo.
   * **Niente link.** Sulla R36 si vede solo «Apri Meteo»; con la R38 anche i tre suggerimenti validi.
   */
  SEGUITI("seguiti"),

  /**
   * F12.pampai.6b3 (§ 10.1) · La prima chiamata chiede lo strumento `app_collegate` (un lettore esterno), la seconda risponde
   * col testo di `seguiti`: dopo una lettura esterna nessun suggerimento, solo «Apri Meteo».
   */
  SEGUITI_LETTURA("seguiti_lettura"),

  /**
   * F12.pampai.6b3 (§ 10.1) · Il testo di `lungo` a pezzi di 12 caratteri **ogni 60 ms** (circa 20 s): il tempo per i gesti
   * sul Tab e sull'emulatore (la risalita, la pillola, la rotazione).
   */
  LENTO("lento"),

  /** F12.pampai.6d · Il testo di `lungo` a pezzi di 12 caratteri ogni 400 ms, circa due minuti per il collaudo di tre chat. */
  LENTISSIMO("lentissimo"),

  /** F12.pampai.6d · Come `testo`, ma la prossima domanda inviata fallisce prima di arrivare in Room, una volta sola ([lockNextQuestion]). */
  CONTROLLO("controllo"),

  /**
   * F12.pampai.7a (collaudo combinato con la .20b) · Al primo giro chiama `imposta` con
   * `{"chiave":"suggerimenti","valore":"spento"}` (se e' fra gli strumenti offerti), al secondo conferma con una frase breve:
   * la card «Ho cambiato un'impostazione», Annulla e «Cosa ho cambiato» senza rete ne' chiavi.
   */
  IMPOSTA("imposta"),

  /**
   * F12.pampai.7a (B7, P-41) · Al primo giro chiama `cerca_web` con `{"domanda":"Firenze"}`; la ricerca del provider
   * (`webSearch = true`) torna tre fonti fisse ([ScriptedProvider.FONTI_CITATIONS], una e' un rinvio del grounding di Gemini
   * col titolo «ansa.it»); al secondo giro un testo breve. Sotto la risposta «Fonti · 3» e il foglio, senza rete.
   */
  FONTI("fonti"),

  /**
   * F12.pampai.7a · Apre il gruppo info se serve e chiama `posizione`, che legge [CopionePlaceSource.PLACE] al posto del GPS.
   */
  LUOGO("luogo");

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
 * - `transcribe` (la voce) segue anch'esso il copione: restituisce [TRANSCRIPT] su `testo`/`strumento`, e 503 su `errore`;
 *   F12.pampai.5a: un pezzo della trascrizione lunga (`longJob`) riceve tre frasi con le parole e i tempi ([piece]),
 *   cosi' col copione acceso la dettatura non tocca mai la rete reale.
 */
open class ScriptedProvider(
  private val real: ChatProvider,
  protected val copione: Copione,
  /**
   * F12.pampai.6b1 · Il numero di questa chiamata (1, 2, …) dall'accensione del copione: lo tiene il `CopioneState`, perche'
   * il client si costruisce a ogni domanda. Contano solo le domande vere (non quelle del router).
   */
  protected val nextCall: () -> Int = { 1 },
  /** Il passo fra un pezzo e l'altro del copione `lungo` (le prove lo azzerano). */
  protected val pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
  private val savedCatalogue: suspend () -> ModelCatalogue?,
) : ChatProvider by real {

  // Le richieste di servizio non consumano passi del copione, nemmeno nei copioni di errore o di limite.
  private fun serviceReply(request: ChatRequest): String? {
    if (request.jsonSchema != null) return "{}"
    val system = request.messages.firstOrNull() as? Message.System ?: return null
    if (request.tools.isNotEmpty() || request.webSearch || !system.text.startsWith("Scrivi un titolo di 3-6 parole")) return null
    return copione.wire.replace('_', ' ').replaceFirstChar { it.uppercase() }
  }

  override suspend fun complete(request: ChatRequest): ChatTurn {
    serviceReply(request)?.let { return turn(request, Message.Assistant(it), FinishReason.STOP) }
    return when (val step = step(request)) {
      is Step.Text -> turn(request, Message.Assistant(step.text), FinishReason.STOP, step.citations)
      is Step.Tool -> turn(request, Message.Assistant(null, listOf(ToolCall(step.id, step.name, step.args))), FinishReason.TOOL_CALLS)
    }
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    serviceReply(request)?.let {
      emit(ChatDelta.Text(it))
      emit(finish(request, FinishReason.STOP))
      return@flow
    }
    when (val step = step(request)) {
      is Step.Text -> {
        // A pezzi, come uno stream vero: l'interfaccia deve vedere arrivare il testo. Il copione `lungo` va al passo di
        // Groq (12 caratteri ogni 15 ms), `lento` (F12.pampai.6b3) a 12 caratteri ogni 60 ms.
        val pace = when (copione) {
          Copione.LUNGO -> LONG_PIECE_MILLIS
          Copione.LENTO -> SLOW_PIECE_MILLIS
          Copione.LENTISSIMO -> 400L
          else -> null
        }
        if (pace != null) {
          step.text.chunked(LONG_PIECE_CHARS).forEach { emit(ChatDelta.Text(it)); pause(pace) }
        } else {
          step.text.chunked(24).forEach { emit(ChatDelta.Text(it)) }
        }
        emit(finish(request, FinishReason.STOP, step.citations))
      }
      is Step.Tool -> {
        emit(ChatDelta.ToolCallPart(0, step.id, step.name, step.args.toString()))
        emit(finish(request, FinishReason.TOOL_CALLS))
      }
    }
  }

  override suspend fun listModels(): ModelCatalogue = savedCatalogue() ?: ModelCatalogue(
    chat = listOfNotNull(AiDefaults.chatModel(id), AiDefaults.classifierModel(id)).distinct().map { ModelInfo(it, it, ModelKind.CHAT) },
    stt = listOf(AiDefaults.sttModel(id)).map { ModelInfo(it, it, ModelKind.STT) },
    image = defaultImageModels(),
  )

  private fun defaultImageModels(): List<ModelInfo> = when (id) {
    ProviderId.GEMINI -> listOf(
      ModelInfo(
        id = COPIONE_GEMINI_IMAGE_MODEL,
        displayName = COPIONE_GEMINI_IMAGE_MODEL,
        kind = ModelKind.IMAGE,
        supportsTools = false,
        supportsVision = true,
        free = false,
      ),
    )
    ProviderId.OPENROUTER -> listOf(
      ModelInfo(
        id = COPIONE_ROUTER_FREE_IMAGE_MODEL,
        displayName = "Copione Foto Gratuita",
        kind = ModelKind.IMAGE,
        supportsTools = false,
        supportsVision = true,
        free = true,
        pricing = ZERO_IMAGE_PRICING,
        imageOnly = false,
      ),
      ModelInfo(
        id = COPIONE_ROUTER_UNKNOWN_IMAGE_MODEL,
        displayName = "Copione Foto Prezzo Ignoto",
        kind = ModelKind.IMAGE,
        supportsTools = false,
        supportsVision = true,
        free = false,
        pricing = emptyMap(),
        imageOnly = false,
      ),
    )
    else -> emptyList()
  }

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = when (copione) {
    Copione.ERRORE -> throw AiError.Server(503, "copione: trascrizione finta non disponibile (503)")
    else -> if (options.longJob) piece(audio, options) else Transcript(text = TRANSCRIPT, language = options.language)
  }

  /**
   * F12.pampai.5a · Un pezzo della trascrizione lunga a copione (`longJob`): tre frasi inventate dentro la durata del pezzo
   * (stimata dal peso: AAC a 48 kbps), con le parole e i tempi se il lavoro li chiede, solo le frasi coi tempi se chiede
   * le frasi. Tempi relativi al pezzo, come li da' un servizio vero; li rende assoluti l'engine. Niente rete, niente chiavi.
   */
  internal fun piece(audio: File, options: TranscribeOptions): Transcript {
    val duration = (audio.length() * 8 / 48).coerceAtLeast(3_000L)
    val index = Regex("^p(\\d+)").find(audio.name)?.groupValues?.get(1) ?: "0"
    val sentences = listOf("Pezzo $index di prova", "dal copione di PampAI", "con le parole e i tempi")
    val step = duration / sentences.size
    val segments = when (options.timestamps) {
      TranscriptionTiming.NONE -> emptyList()
      else -> sentences.mapIndexed { i, sentence ->
        val start = i * step
        val words = sentence.split(" ")
        val slot = step / words.size
        TranscriptSegment(
          text = sentence,
          startMillis = start,
          endMillis = start + step,
          words = if (options.timestamps != TranscriptionTiming.WORD) emptyList() else words.mapIndexed { j, word ->
            TranscriptWord(if (i == 0 && j == 0) word else " $word", start + j * slot, start + (j + 1) * slot - 1)
          },
        )
      }
    }
    return Transcript(
      text = sentences.joinToString(" "),
      language = options.language,
      segments = segments,
      durationMillis = duration,
      detectedLanguage = if (options.language == null) "it" else null,
    )
  }

  private sealed interface Step {
    /** Un testo; con [citations] le fonti della ricerca del provider (solo per `webSearch = true`). */
    data class Text(val text: String, val citations: List<Citation> = emptyList()) : Step
    data class Tool(val name: String, val args: JsonObject = JsonObject(emptyMap()), val id: String = CALL_ID) : Step
  }

  // Il pre-router puo' avere aperto un'altra area. Segui solo i passaggi ammessi dal catalogo
  // di questo giro, una volta ciascuno, anche se il gruppo richiesto rimane indisponibile.
  private fun openFor(request: ChatRequest, group: PampaiGroup): Step.Tool? {
    val last = (request.messages.lastOrNull() as? Message.ToolResult)?.name
    if (last == ToolRegistry.OPEN_GROUP) return null
    fun open(name: String, key: String, value: String): Step.Tool? {
      val spec = request.tools.firstOrNull { it.name == name } ?: return null
      val args = JsonObject(mapOf(key to JsonPrimitive(value)))
      if (ToolArgumentValidator.error(args, spec.parameters) != null) return null
      return Step.Tool(name, args, "copione-$name")
    }
    return open(ToolRegistry.OPEN_GROUP, "sottocategoria", group.id)
      ?: if (last == ToolRegistry.OPEN_CATEGORY) null else open(ToolRegistry.OPEN_CATEGORY, "categoria", group.category.id)
  }

  /**
   * F12.pampai.7a · I copioni a due giri con uno strumento ([tool] coi suoi [args]): se l'ultimo messaggio e' il risultato
   * dello strumento, il testo [done]; se lo strumento e' offerto, la chiamata; altrimenti una frase che lo dice.
   */
  private fun twoRounds(request: ChatRequest, tool: String, args: JsonObject, done: String): Step = when {
    request.messages.lastOrNull() is Message.ToolResult -> Step.Text(done)
    request.tools.any { it.name == tool } -> Step.Tool(tool, args)
    else -> Step.Text("Copione «${copione.wire}»: lo strumento «$tool» non è fra quelli offerti.")
  }

  /** Il passo del copione per questa richiesta. L'errore si lancia qui, prima di qualunque risposta. */
  private fun step(request: ChatRequest): Step = when (copione) {
    Copione.ERRORE -> throw AiError.Server(503, "copione: servizio finto non disponibile (503)")
    Copione.TESTO, Copione.CONTROLLO -> Step.Text(TEXT)
    Copione.LUNGO, Copione.LENTO, Copione.LENTISSIMO -> Step.Text(LONG_TEXT)
    Copione.SEGUITI -> Step.Text(FOLLOW_UPS_TEXT)
    Copione.SEGUITI_LETTURA -> when {
      request.messages.lastOrNull() is Message.ToolResult -> Step.Text(FOLLOW_UPS_TEXT)
      request.tools.any { it.name == EXTERNAL_READ_TOOL } -> Step.Tool(EXTERNAL_READ_TOOL)
      else -> Step.Text("Copione «seguiti_lettura»: lo strumento «$EXTERNAL_READ_TOOL» non è fra quelli offerti.")
    }
    Copione.CODICE -> Step.Text(CODE_TEXT)
    Copione.VARIANTI -> Step.Text(variantText(request, nextCall()))
    Copione.LINK -> Step.Text(LINK_TEXT)
    Copione.LIMITE_BREVE -> if (nextCall() == 1) throw limit(retryAfterSec = 20, body = MINUTE_BODY_20) else Step.Text(AFTER_LIMIT_TEXT)
    Copione.LIMITE -> if (nextCall() == 1) throw limit(retryAfterSec = 75, body = MINUTE_BODY_75) else Step.Text(AFTER_LIMIT_TEXT)
    Copione.LIMITE_GIORNO -> { nextCall(); throw limit(retryAfterSec = 432, body = DAY_BODY) }
    Copione.CHIAVE -> throw AiErrorMapper.map(401, emptyMap(), KEY_BODY)
    Copione.RETE -> throw AiError.Network("copione: niente rete")
    Copione.SENZA_CHIAVE -> throw dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure(dev.antigravity.fluidengine.ai.orchestrator.FailureKind.NO_KEYS, null)
    Copione.IMPOSTA -> twoRounds(request, IMPOSTA_TOOL, IMPOSTA_ARGS, IMPOSTA_DONE_TEXT)
    // La ricerca del provider (`cerca_web` col provider in uso) e' una chiamata a parte con `webSearch = true`, senza strumenti.
    Copione.FONTI -> if (request.webSearch) Step.Text(FONTI_SEARCH_TEXT, FONTI_CITATIONS)
      else twoRounds(request, FONTI_TOOL, FONTI_ARGS, FONTI_DONE_TEXT)
    Copione.LUOGO -> when {
      (request.messages.lastOrNull() as? Message.ToolResult)?.name == LUOGO_TOOL -> Step.Text(LUOGO_DONE_TEXT)
      request.tools.any { it.name == LUOGO_TOOL } -> Step.Tool(LUOGO_TOOL)
      else -> openFor(request, PampaiGroup.INFO)
        ?: Step.Text("Copione «luogo»: lo strumento «$LUOGO_TOOL» non è fra quelli offerti.")
    }
    Copione.STRUMENTO -> {
      val result = request.messages.lastOrNull() as? Message.ToolResult
      if (result != null && result.name in READ_TOOLS) {
        Step.Text("Copione «strumento»: ho chiamato «${result.name}» e ho letto: ${result.content.take(160)}")
      } else {
        val offered = request.tools.map { it.name }.toSet()
        // Il precaricamento puo' aver trovato solo aiuto. Prima cerca la lettura con ricevuta.
        if (EXTERNAL_READ_TOOL in offered) Step.Tool(EXTERNAL_READ_TOOL)
        else openFor(request, PampaiGroup.ARIA)
          ?: READ_TOOLS.firstOrNull { it in offered }?.let { Step.Tool(it) }
          ?: Step.Text("Copione «strumento»: nessuno strumento di lettura del copione fra quelli offerti (${READ_TOOLS.joinToString()}).")
      }
    }
  }

  /**
   * F12.pampai.6b2 · Il testo del copione `varianti`. La riga della variante sta nel contesto in coda alla domanda
   * (`AskInput.turnContext`), cioe' nell'**ultimo** messaggio dell'utente: le domande di prima nella storia tornano col loro
   * contesto, e non contano.
   */
  private fun variantText(request: ChatRequest, call: Int): String {
    val last = request.messages.lastOrNull { it is Message.User } as? Message.User
    val variant = dev.pampa.pampai.core.assistant.runtime.AnswerRewrite.entries.firstOrNull { last != null && it.line in last.text }
    val version = when {
      variant != null -> variant.label.replaceFirstChar { it.lowercase() }
      call <= 1 -> "la prima"
      else -> "di nuovo"
    }
    return "Versione: $version (risposta $call del copione).\n\n$VARIANT_BODY"
  }

  /** Un 429 nella forma vera, passato dal mapper dell'engine: il copione prova la stessa strada di un servizio vero. */
  protected fun limit(retryAfterSec: Int, body: String): AiError =
    AiErrorMapper.map(429, mapOf("retry-after" to listOf(retryAfterSec.toString())), body)

  private fun turn(request: ChatRequest, message: Message.Assistant, reason: FinishReason, citations: List<Citation> = emptyList()) =
    ChatTurn(message, reason, USAGE, RateLimitInfo.EMPTY, citations = citations, servedModel = request.model)

  private fun finish(request: ChatRequest, reason: FinishReason, citations: List<Citation> = emptyList()) =
    ChatDelta.Finish(reason, USAGE, RateLimitInfo.EMPTY, citations = citations, servedModel = request.model)

  companion object {
    const val TEXT = "Risposta di prova dal copione: il servizio finto funziona, niente rete e niente chiavi."
    const val TRANSCRIPT = "Trascrizione di prova dal copione."

    /** Lettore locale del catalogo, disponibile anche quando non ci sono app collegate. */
    const val EXTERNAL_READ_TOOL = "app_collegate"

    /** Letture senza argomenti del gruppo ARIA, in ordine di preferenza. */
    val READ_TOOLS = listOf(EXTERNAL_READ_TOOL, "aiuto", "memoria_elenco")

    const val CALL_ID = "copione-1"

    /** Il passo di Groq per il copione `lungo`. */
    const val LONG_PIECE_CHARS = 12
    const val LONG_PIECE_MILLIS = 15L

    /** F12.pampai.6b3 · Il passo del copione `lento`: 12 caratteri ogni 60 ms. */
    const val SLOW_PIECE_MILLIS = 60L

    /**
     * F12.pampai.6b3 (§ 10.1) · Il testo del copione `seguiti`: un paragrafo, un blocco di codice con un `[[segue:…]]` dentro,
     * un paragrafo con un `[[segue:…]]` a meta' frase, un paragrafo finale e, una riga ciascuno, `[[apri:Meteo]]`, tre
     * suggerimenti validi e uno oltre i 60 caratteri. Niente link.
     */
    val FOLLOW_UPS_TEXT: String = buildString {
      append("Risposta di prova del copione «seguiti»: serve a vedere i suggerimenti di seguito sotto la risposta.\n\n")
      append("```kotlin\n")
      append("val nota = \"[[segue:Dentro il codice]]\"\n")
      append("```\n\n")
      append("Un paragrafo con [[segue:Nel mezzo]] a metà frase, che non conta come suggerimento.\n\n")
      append("Il paragrafo finale della risposta di prova.\n\n")
      append("[[apri:Meteo]]\n")
      append("[[segue:Fammi un esempio]]\n")
      append("[[segue:E per domani?]]\n")
      append("[[segue:Spiegalo più semplice]]\n")
      append("[[segue:Questo suggerimento è troppo lungo perché supera di molto i sessanta caratteri]]")
    }

    const val AFTER_LIMIT_TEXT = "Risposta di prova dopo il limite: il copione ha lasciato passare la seconda chiamata."

    /** Un 429 al minuto di Groq (contenuto inventato, forma vera), 20 s. */
    const val MINUTE_BODY_20 = """{"error":{"message":"Rate limit reached for model `copione-modello` in organization `org_copione` service tier `on_demand` on tokens per minute (TPM): Limit 6000, Used 5990, Requested 120. Please try again in 20s.","type":"tokens","code":"rate_limit_exceeded"}}"""

    /** Un 429 al minuto di Groq (contenuto inventato, forma vera), 75 s. */
    const val MINUTE_BODY_75 = """{"error":{"message":"Rate limit reached for model `copione-modello` in organization `org_copione` service tier `on_demand` on requests per minute (RPM): Limit 30, Used 30, Requested 1. Please try again in 1m15s.","type":"requests","code":"rate_limit_exceeded"}}"""

    /** Un 429 del giorno di Groq (contenuto inventato, forma vera), 7 minuti. */
    const val DAY_BODY = """{"error":{"message":"Rate limit reached for model `copione-modello` in organization `org_copione` service tier `on_demand` on requests per day (RPD): Limit 1000, Used 1000, Requested 1. Please try again in 7m12s.","type":"requests","code":"rate_limit_exceeded"}}"""

    /** Un 401 di Groq (contenuto inventato, forma vera). */
    const val KEY_BODY = """{"error":{"message":"Invalid API Key","type":"invalid_request_error","code":"invalid_api_key"}}"""

    /** Il testo del copione `lungo`: circa 4.000 caratteri, con un elenco, una tabella, un blocco di codice e un chip. */
    val LONG_TEXT: String = buildString {
      append("## Una risposta lunga di prova\n\n")
      append("Questo e' il copione «lungo» del servizio finto: serve a vedere il testo che arriva a pezzi, al passo di un ")
      append("servizio veloce, con dentro un elenco, una tabella e un blocco di codice. Nessuna rete, nessuna chiave.\n\n")
      append("Le cose da guardare mentre arriva:\n\n")
      append("- il testo compare morbido, carattere per carattere, senza salti;\n")
      append("- l'elenco nasce elenco, non come una riga che poi diventa elenco;\n")
      append("- la tabella si forma riga per riga, con le colonne allineate;\n")
      append("- il blocco di codice resta in un riquadro, con il suo carattere;\n")
      append("- sotto il dito, un tocco leggero per ogni carattere, al piu' dodici al secondo.\n\n")
      append("| Prova | Cosa si guarda | Quanto |\n")
      append("|---|---|---|\n")
      append("| Ritardo | il testo dietro l'arrivo | entro mezzo secondo |\n")
      append("| Tick | i tocchi al secondo | al piu' 12 |\n")
      append("| Fotogrammi | quelli lenti a 120 Hz | pochi |\n")
      append("| Fine | il colpo della risposta pronta | uno |\n\n")
      append("```kotlin\n")
      append("fun prova(pezzi: List<String>): Int {\n")
      append("  var caratteri = 0\n")
      append("  for (pezzo in pezzi) {\n")
      append("    caratteri += pezzo.count { !it.isWhitespace() }\n")
      append("  }\n")
      append("  return caratteri\n")
      append("}\n")
      append("```\n\n")
      var paragraph = 1
      while (length < 3_900) {
        append("Paragrafo $paragraph di riempimento: una frase inventata che parla di una giornata qualunque, di un ")
        append("autobus in ritardo, di una lista della spesa con il pane e le mele, e di una lezione di storia sui comuni ")
        append("medievali. Serve solo ad allungare la risposta perche' il collaudo veda un testo vero.\n\n")
        paragraph++
      }
      append("Fine della risposta lunga di prova. [[impostazioni:chiavi]]")
    }
    /** F12.pampai.6b2 · Il testo del copione `codice` (§ 10.1): niente link, il chip in fondo su una riga da solo. */
    val CODE_TEXT: String = buildString {
      append("Ecco un esempio in Python con le parentesi quadre doppie, che devono restare come sono:\n\n")
      append("```python\n")
      append("import numpy as np\n")
      append("\n\n")
      append("def griglia(n):\n")
      append("    return [[0] * 3 for _ in range(3)]\n")
      append("\n\n")
      append("def prima_riga(grid):\n")
      append("    righe = np.array([[1, 2]])\n")
      append("    return grid[[0]], righe\n")
      append("```\n\n")
      append("In linea: `np.array([[1, 2]])` crea una matrice con una riga sola. Copiala e incollala: deve restare uguale.\n\n")
      append("[[apri:Meteo]]")
    }

    /** F12.pampai.6b2 · Il corpo del copione `varianti`, dopo la riga «Versione: …». Niente link. */
    val VARIANT_BODY: String = buildString {
      append("Questo e' il copione «varianti»: la prima riga dice quale variante di «Rigenera» ho letto nel contesto della ")
      append("domanda, cosi' le versioni si riconoscono a colpo d'occhio. Sotto c'e' un piccolo blocco di codice, che ")
      append("«Leggi ad alta voce» salta.\n\n")
      append("```kotlin\n")
      append("fun saluta(nome: String) = \"Ciao, \" + nome\n")
      append("```\n\n")
      append("Fine della risposta di prova.")
    }

    /** F12.pampai.6b2 · Il testo del copione `link`, **solo per l'emulatore**: un link Markdown e un indirizzo nudo, finti. */
    const val LINK_TEXT = "Copione «link», solo per l'emulatore: un link scritto in Markdown, [la pagina di prova](https://example.com/pampai/prova), " +
      "e un indirizzo nudo, https://example.org/aria. Toccarli apre il browser."

    /** F12.pampai.7a · Il copione `imposta`: lo strumento, i suoi argomenti fissi e la frase del secondo giro. */
    const val IMPOSTA_TOOL = "imposta"
    val IMPOSTA_ARGS: JsonObject = JsonObject(mapOf("chiave" to JsonPrimitive("suggerimenti"), "valore" to JsonPrimitive("spento")))
    const val IMPOSTA_DONE_TEXT = "Fatto: ho spento i suggerimenti. Se vuoi, puoi annullare dalla scheda qui sotto."

    /** F12.pampai.7a · Il copione `fonti`: lo strumento, la domanda fissa, il testo della ricerca e quello del secondo giro. */
    const val FONTI_TOOL = "cerca_web"
    val FONTI_ARGS: JsonObject = JsonObject(mapOf("domanda" to JsonPrimitive("Firenze")))
    const val FONTI_SEARCH_TEXT = "Firenze e' il capoluogo della Toscana (testo di prova della ricerca del copione)."
    const val FONTI_DONE_TEXT = "Ecco cosa ho trovato su Firenze: le fonti sono qui sotto (risposta di prova del copione)."

    /** F12.pampai.7a · Le tre fonti fisse della ricerca del copione `fonti`: una pagina, un rinvio di Gemini, un sito. */
    val FONTI_CITATIONS: List<Citation> = listOf(
      Citation("https://www.wikipedia.org/wiki/Firenze", "Firenze - Wikipedia", "La voce di prova su Firenze."),
      Citation("https://vertexaisearch.cloud.google.com/grounding-api-redirect/prova-f7a", "ansa.it"),
      Citation("https://openfreemap.org/", "OpenFreeMap"),
    )

    /** F12.pampai.7a · Il copione `luogo`: lo strumento e la frase del secondo giro. */
    const val LUOGO_TOOL = "posizione"
    const val LUOGO_DONE_TEXT = "Sei in Piazza della Signoria, a Firenze (posizione di prova del copione)."

    /** F12.pampai.27a · Modelli foto finti esposti dal copione quando manca il catalogo salvato. */
    const val COPIONE_GEMINI_IMAGE_MODEL = "gemini-3.1-flash-lite-image"
    const val COPIONE_ROUTER_FREE_IMAGE_MODEL = "copione/foto-gratis:free"
    const val COPIONE_ROUTER_UNKNOWN_IMAGE_MODEL = "copione/foto-prezzo-ignoto"

    /** Ritardi simulati per `editImage` sui copioni `lento` e `lentissimo` (azzerabili nelle prove via `pause`). */
    const val IMAGE_SLOW_MILLIS = 3_000L
    const val IMAGE_VERY_SLOW_MILLIS = 15_000L

    private val ZERO_IMAGE_PRICING: Map<String, Double> = mapOf(
      "prompt" to 0.0,
      "completion" to 0.0,
      "request" to 0.0,
      "image" to 0.0,
      "image_output" to 0.0,
      "image_token" to 0.0,
      "web_search" to 0.0,
    )

    internal val IMAGE_USAGE = Usage(promptTokens = 256, completionTokens = 1_024, totalTokens = 1_280)

    private val USAGE = Usage(promptTokens = 12, completionTokens = 18, totalTokens = 30)
  }
}

/**
 * F12.pampai.27a · Variante di [ScriptedProvider] per i provider che supportano la modifica foto (`Gemini`, `OpenRouter`):
 * espone [ImageEditProvider] senza mai toccare `real` ne' la rete, ma guidando per intero il ciclo pubblico di
 * `engine-ai` (`ProviderExecutionContext`, `ProviderTransportStart`, `beforeDispatch`, `beforeAttempt`, `onDispatch`,
 * `afterAttempt` in `NonCancellable`).
 */
class ScriptedImageProvider(
  real: ChatProvider,
  copione: Copione,
  nextCall: () -> Int = { 1 },
  pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
  savedCatalogue: suspend () -> ModelCatalogue?,
) : ScriptedProvider(real, copione, nextCall, pause, savedCatalogue), ImageEditProvider {

  override suspend fun editImage(request: ImageEditRequest): ImageEditResult {
    val context = currentCoroutineContext()[ProviderExecutionContext]
    val binaryBytes = request.bytes.size.toLong() + (request.mask?.size ?: 0)
    val payloadBytes = (binaryBytes + request.instruction.toByteArray(Charsets.UTF_8).size)
      .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val attempt = ProviderAttempt(
      attemptId = UUID.randomUUID().toString(),
      executionId = context?.executionId,
      purpose = context?.purpose,
      dispatch = ProviderDispatch(id, request.model, ReasoningLevel.NONE, effective = null, support = "OMITTED"),
      streaming = false,
      payloadBytes = payloadBytes,
      maxOutputTokens = null,
      toolCount = 0,
      binaryInputBytes = binaryBytes,
      webSearch = false,
      webSearchMaxResults = null,
      documents = false,
      structuredOutput = false,
      modelCandidates = listOf(request.model),
      inputTokenUpperBound = null,
      kind = ProviderAttemptKind.IMAGE_EDIT,
    )

    try {
      context?.beforeDispatch?.invoke(attempt.dispatch)
    } catch (t: Throwable) {
      if (t is CancellationException) throw t
      throw ProviderObserverFailure(attempt.attemptId, t)
    }

    val admitted = mutableListOf<ProviderAttemptLifecycle>()
    val inherited = context?.lifecycle
    val observers = listOfNotNull(inherited, request.lifecycle.takeUnless { it === inherited })
      .filter { it !== ProviderAttemptLifecycle.None }
    try {
      observers.forEach { observer ->
        currentCoroutineContext().ensureActive()
        observer.beforeAttempt(attempt)
        admitted += observer
      }
    } catch (t: Throwable) {
      settleObservers(
        attempt = attempt,
        observers = admitted,
        outcome = ProviderAttemptOutcome.NOT_DISPATCHED,
        certainty = ProviderDispatchCertainty.NOT_DISPATCHED,
        usage = null,
        rateLimit = RateLimitInfo.EMPTY,
        httpStatus = null,
        retryAfterSec = null,
        failure = t,
      )
      if (t is CancellationException) throw t
      throw ProviderObserverFailure(attempt.attemptId, t)
    }

    var certainty = ProviderDispatchCertainty.NOT_DISPATCHED
    var usage: Usage? = null
    var rateLimit = RateLimitInfo.EMPTY
    var httpStatus: Int? = null
    var failure: Throwable? = null
    try {
      val ctx = currentCoroutineContext()
      ctx.ensureActive()
      try {
        ctx[ProviderTransportStart]?.onDispatch?.invoke(attempt)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        throw ProviderObserverFailure(attempt.attemptId, e)
      }
      ctx.ensureActive()
      certainty = ProviderDispatchCertainty.MAY_HAVE_DISPATCHED

      val result = simulateEdit(request)
      certainty = ProviderDispatchCertainty.RESPONSE_RECEIVED
      httpStatus = 200
      usage = result.usage
      return result
    } catch (t: Throwable) {
      failure = t
      if (t is AiError && certainty != ProviderDispatchCertainty.NOT_DISPATCHED) {
        if (httpStatus == null) t.httpCode?.let { code ->
          certainty = ProviderDispatchCertainty.RESPONSE_RECEIVED
          httpStatus = code
        }
        if (t is AiError.RateLimited) rateLimit = t.rateLimit
      }
      throw t
    } finally {
      val outcome = when {
        certainty == ProviderDispatchCertainty.NOT_DISPATCHED -> ProviderAttemptOutcome.NOT_DISPATCHED
        failure is CancellationException -> ProviderAttemptOutcome.CANCELLED
        failure != null -> ProviderAttemptOutcome.FAILED
        else -> ProviderAttemptOutcome.SUCCESS
      }
      settleObservers(
        attempt = attempt,
        observers = admitted,
        outcome = outcome,
        certainty = certainty,
        usage = usage,
        rateLimit = rateLimit,
        httpStatus = httpStatus,
        retryAfterSec = (failure as? AiError.RateLimited)?.retryAfterSec,
        failure = failure,
      )
    }
  }

  private suspend fun simulateEdit(request: ImageEditRequest): ImageEditResult = when (copione) {
    Copione.LENTO -> {
      pause(IMAGE_SLOW_MILLIS)
      currentCoroutineContext().ensureActive()
      syntheticResult(request)
    }
    Copione.LENTISSIMO -> {
      pause(IMAGE_VERY_SLOW_MILLIS)
      currentCoroutineContext().ensureActive()
      syntheticResult(request)
    }
    Copione.ERRORE -> throw AiError.Server(503, "copione: modifica foto finta non disponibile (503)")
    Copione.LIMITE_BREVE ->
      if (nextCall() == 1) throw limit(retryAfterSec = 20, body = MINUTE_BODY_20) else syntheticResult(request)
    Copione.LIMITE ->
      if (nextCall() == 1) throw limit(retryAfterSec = 75, body = MINUTE_BODY_75) else syntheticResult(request)
    Copione.LIMITE_GIORNO -> {
      nextCall()
      throw limit(retryAfterSec = 432, body = DAY_BODY)
    }
    Copione.CHIAVE -> throw AiErrorMapper.map(401, emptyMap(), KEY_BODY)
    Copione.RETE -> throw AiError.Network("copione: niente rete")
    else -> syntheticResult(request)
  }

  private suspend fun settleObservers(
    attempt: ProviderAttempt,
    observers: List<ProviderAttemptLifecycle>,
    outcome: ProviderAttemptOutcome,
    certainty: ProviderDispatchCertainty,
    usage: Usage?,
    rateLimit: RateLimitInfo,
    httpStatus: Int?,
    retryAfterSec: Double?,
    failure: Throwable?,
  ) {
    if (observers.isEmpty()) return
    val settlement = ProviderSettlement(
      attempt = attempt,
      outcome = outcome,
      certainty = certainty,
      usage = usage,
      rateLimit = rateLimit,
      httpStatus = httpStatus,
      retryAfterSec = retryAfterSec,
      errorType = failure?.javaClass?.simpleName,
      partialResponse = false,
      applicationStatus = (failure as? AiError)?.httpCode?.takeIf { (httpStatus ?: 0) in 200..299 && it in 400..599 },
    )
    var observerFailure: Throwable? = null
    withContext(NonCancellable) {
      observers.forEach { observer ->
        try {
          observer.afterAttempt(settlement)
        } catch (t: Throwable) {
          if (observerFailure == null) observerFailure = t else observerFailure!!.addSuppressed(t)
        }
      }
    }
    observerFailure?.let {
      throw ProviderObserverFailure(attempt.attemptId, it).also { signal -> failure?.let(signal::addSuppressed) }
    }
  }

  private fun syntheticResult(request: ImageEditRequest): ImageEditResult {
    val (w, h) = targetSize(request.bytes)
    val bytes = encodeSyntheticPng(w, h)
    return ImageEditResult(
      bytes = bytes,
      mime = "image/png",
      text = null,
      servedModel = request.model,
      usage = IMAGE_USAGE,
    )
  }

  private companion object {
    /** Conserva le proporzioni dell'ingresso entro 256 px sul lato lungo (512 px su rapporti estremi > 8:1, sempre entro AlignTolerance 2%). */
    fun targetSize(input: ByteArray): Pair<Int, Int> {
      val dims = sniffDimensions(input) ?: return 64 to 64
      val (w, h) = dims
      val longSide = max(w, h)
      val shortSide = minOf(w, h)
      val maxLongSide = if (longSide > shortSide * 8) 512 else 256
      if (longSide <= maxLongSide) return w to h
      val scale = maxLongSide.toDouble() / longSide
      return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
    }

    fun sniffDimensions(b: ByteArray): Pair<Int, Int>? {
      fun u8(i: Int) = b[i].toInt() and 0xFF
      fun u16be(i: Int) = (u8(i) shl 8) or u8(i + 1)
      fun u32be(i: Int) = (u16be(i) shl 16) or u16be(i + 2)
      fun ascii(offset: Int, len: Int) = String(b, offset, len, Charsets.US_ASCII)
      if (b.size >= 24 && b[0] == (-119).toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte() && b[3] == 'G'.code.toByte()) {
        val w = u32be(16)
        val h = u32be(20)
        if (w in 1..65_535 && h in 1..65_535) return w to h
      }
      if (b.size >= 4 && u8(0) == 0xFF && u8(1) == 0xD8) {
        var i = 2
        while (i + 4 <= b.size) {
          if (u8(i) != 0xFF) break
          var marker = u8(i + 1)
          while (marker == 0xFF && i + 2 < b.size) { i++; marker = u8(i + 1) }
          if (marker == 0xD8 || marker in 0xD0..0xD7 || marker == 0x01) { i += 2; continue }
          if (marker == 0xD9 || marker == 0xDA || i + 4 > b.size) break
          val size = u16be(i + 2)
          if (size < 2) break
          if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC && i + 9 <= b.size) {
            val h = u16be(i + 5)
            val w = u16be(i + 7)
            if (w > 0 && h > 0) return w to h
          }
          i += 2 + size
        }
      }
      if (b.size >= 25 && ascii(0, 4) == "RIFF" && ascii(8, 4) == "WEBP") {
        val chunk = ascii(12, 4)
        when {
          chunk == "VP8X" && b.size >= 30 -> {
            val w = (u8(24) or (u8(25) shl 8) or (u8(26) shl 16)) + 1
            val h = (u8(27) or (u8(28) shl 8) or (u8(29) shl 16)) + 1
            if (w in 1..65_535 && h in 1..65_535) return w to h
          }
          chunk == "VP8L" && u8(20) == 0x2F -> {
            val bits = u8(21) or (u8(22) shl 8) or (u8(23) shl 16) or (u8(24) shl 24)
            val w = (bits and 0x3FFF) + 1
            val h = ((bits ushr 14) and 0x3FFF) + 1
            if (w in 1..65_535 && h in 1..65_535) return w to h
          }
          chunk == "VP8 " && b.size >= 30 && u8(23) == 0x9D && u8(24) == 0x01 && u8(25) == 0x2A -> {
            val w = (u8(26) or (u8(27) shl 8)) and 0x3FFF
            val h = (u8(28) or (u8(29) shl 8)) and 0x3FFF
            if (w in 1..65_535 && h in 1..65_535) return w to h
          }
        }
      }
      return null
    }

    /** Codifica PNG RGB 8 bit pulito (IHDR + IDAT + IEND, zero metadati EXIF/GPS/XMP), valido su JVM e Android. */
    fun encodeSyntheticPng(width: Int, height: Int): ByteArray {
      val raw = ByteArray(height * (1 + width * 3))
      var pos = 0
      for (y in 0 until height) {
        raw[pos++] = 0 // filtro None
        val g = ((y * 160) / max(1, height - 1) + 48).coerceIn(0, 255).toByte()
        for (x in 0 until width) {
          raw[pos++] = ((x * 120) / max(1, width - 1) + 32).coerceIn(0, 255).toByte()
          raw[pos++] = g
          raw[pos++] = 210.toByte()
        }
      }
      val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
      val compressed = ByteArrayOutputStream()
      try {
        deflater.setInput(raw)
        deflater.finish()
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
          val n = deflater.deflate(buf)
          if (n > 0) compressed.write(buf, 0, n)
        }
      } finally {
        deflater.end()
      }

      val ihdr = ByteArrayOutputStream().also { out ->
        DataOutputStream(out).apply {
          writeInt(width)
          writeInt(height)
          writeByte(8) // bit depth
          writeByte(2) // RGB
          writeByte(0) // deflate
          writeByte(0) // adaptive filter
          writeByte(0) // no interlace
        }
      }.toByteArray()

      val png = ByteArrayOutputStream()
      png.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
      writeChunk(png, "IHDR", ihdr)
      writeChunk(png, "IDAT", compressed.toByteArray())
      writeChunk(png, "IEND", ByteArray(0))
      return png.toByteArray()
    }

    fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
      val typeBytes = type.toByteArray(Charsets.US_ASCII)
      val crc = CRC32().apply {
        update(typeBytes)
        update(data)
      }.value.toInt()
      DataOutputStream(out).apply {
        writeInt(data.size)
        write(typeBytes)
        write(data)
        writeInt(crc)
      }
    }
  }
}
