package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.orchestrator.AiRequestPreview
import dev.antigravity.fluidengine.ai.orchestrator.AskResult
import dev.antigravity.fluidengine.ai.orchestrator.Conversation
import dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ModelRouting
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Quanto contesto vede il modello in una domanda, e quanto ne regge.
 *
 * @param tokens tutto quello che il modello legge: istruzioni, ricordi, strumenti, storia, allegati (anche quelli
 *   rimandati con la storia) e la domanda; dopo la risposta anche la risposta.
 * @param window la finestra del modello che risponde, dal suo catalogo; null quando non si sa (un modello fuori
 *   catalogo, o un router come `openrouter/free` che sceglie il modello a ogni richiesta). Mai un numero di ripiego.
 * @param measured i token li ha contati il servizio (l'uso dell'ultima chiamata della risposta); false e' una stima.
 * @param model il modello a cui si riferisce la finestra.
 */
data class ContextEstimate(val tokens: Int, val window: Int?, val measured: Boolean = false, val model: String? = null) {
  /** La parte di finestra usata; null se la finestra non si sa. */
  val fraction: Float? get() = window?.takeIf { it > 0 }?.let { (tokens.toFloat() / it).coerceIn(0f, 1f) }
}

/** Il contesto della domanda in corso: la stima appena prima di mandarla, poi il conto finale. */
data class TurnContext(val conversationId: Long, val estimate: ContextEstimate)

/** Le voci della stima, in token: da dove viene il numero dell'anello. */
data class ContextParts(
  val system: Int,
  val tools: Int,
  val history: Int,
  val historyAttachments: Int,
  val attachments: Int,
  val question: Int,
) {
  val total: Int get() = system + tools + history + historyAttachments + attachments + question
}

/**
 * Il contatore del contesto. Due strade:
 *
 * - **prima della risposta, una stima** di quello che parte davvero: il prompt di sistema (con i ricordi), gli schemi
 *   degli strumenti come li offre l'orchestratore (anche `apri_categoria` e compagni), la storia compattata come la
 *   compatta l'engine (con gli allegati dell'ultima domanda, che si rimandano), gli allegati nuovi pesati per servizio e
 *   per dimensione, e la domanda;
 * - **dopo la risposta, il conto del servizio**: i token letti e scritti nell'ultima chiamata ([measured]).
 *
 * La finestra e' quella del modello che risponde, dal catalogo; quando non si sa resta null e la riga lo dice.
 */
object ContextMeter {

  private const val PER_MESSAGE = 4

  /** Gli id che non sono un modello ma un instradatore: dietro c'e' un modello diverso a ogni richiesta. */
  val ROUTERS: Set<String> = setOf("openrouter/free", "openrouter/auto")

  fun estimate(
    systemPrompt: String,
    conversation: Conversation,
    question: String,
    attachments: List<ContentPart>,
    specs: List<ToolSpec>,
    ready: ReadyProvider,
    tier: ModelTier = ModelTier.CHAT,
    historyBudget: Int = historyBudget(ready),
    longHistory: Boolean = true,
  ): ContextEstimate {
    val model = ready.model(tier)
    val parts = parts(systemPrompt, conversation, question, attachments, specs, ready, tier, historyBudget, longHistory)
    return ContextEstimate(parts.total, window(ready, model), measured = false, model = model)
  }

  /**
   * F12.pampai.2a (P-09) · La stima dal primo giro vero dell'engine (`AiOrchestrator.previewRequest` per la bozza,
   * `askWithRequestPreview` al primo invio): gli stessi messaggi, gli stessi schemi, la stessa storia (dopo router,
   * precaricamento, riassunto e ripieghi degli allegati). La finestra e' quella del modello del giro (anche in caso di
   * failover allo stadio 1), mai quella di un router: dietro `openrouter/free` non si sa quale modello rispondera'.
   */
  fun fromPreview(preview: AiRequestPreview, ready: ReadyProvider, candidates: List<ReadyProvider> = listOf(ready)): ContextEstimate {
    val model = preview.modelId
    val isRouterId = isRouter(ready.provider.id, model) || candidates.any { isRouter(it.provider.id, model) } || model.startsWith("openrouter/")
    val resolvedWindow = if (isRouterId) null else {
      preview.contextWindow?.takeIf { it > 0 }
        ?: candidates.firstNotNullOfOrNull { window(it, model) }
        ?: window(ready, model)
    }
    return ContextEstimate(preview.breakdown.total, resolvedWindow, measured = false, model = model)
  }

  /**
   * F12.pampai.2a (PA-02) · Il conto a fine risposta dall'engine: l'uso dell'ultima chiamata ([AskResult.lastCallUsage]), il
   * modello che ha risposto davvero ([AskResult.lastCallModel], dietro un router quello servito) e la sua finestra
   * ([AskResult.lastCallContextWindow]), che resta null se l'ultimo modello e' ancora un router (il servizio non ha detto
   * chi c'era dietro). Senza uso dal servizio, la stima [fallback] piu' la risposta, che da adesso e' nella storia.
   */
  fun fromResult(result: AskResult, fallback: ContextEstimate?): ContextEstimate? {
    val model = result.lastCallModel
    if (model != null) {
      val window = result.lastCallContextWindow?.takeIf { it > 0 && !isRouter(result.provider, model) }
      measured(result.lastCallUsage, model, window)?.let { return it }
    }
    return fallback?.copy(tokens = fallback.tokens + HistoryCompactor.estimateTokens(result.answer))
  }

  /** Un id che non e' un modello ma un instradatore ([ModelRouting], piu' gli id noti di [ROUTERS]). */
  fun isRouter(provider: ProviderId, model: String?): Boolean = model != null && (model in ROUTERS || ModelRouting.isRouter(provider, model))

  fun parts(
    systemPrompt: String,
    conversation: Conversation,
    question: String,
    attachments: List<ContentPart>,
    specs: List<ToolSpec>,
    ready: ReadyProvider,
    tier: ModelTier = ModelTier.CHAT,
    historyBudget: Int = historyBudget(ready),
    longHistory: Boolean = true,
  ): ContextParts {
    val provider = ready.provider.id
    val model = ready.model(tier)
    val capabilities = ready.capabilities(model)
    // La storia esattamente come la manda l'orchestratore: con la storia lunga (F12.pampai.2a, di serie) il riassunto e
    // ogni scambio com'e' partito ([HistoryCompactor.replay]); senza, le coppie compattate di prima. Gli allegati che si
    // rimandano si pesano per servizio e per dimensione.
    val history = if (longHistory) HistoryCompactor.replay(conversation) else HistoryCompactor.compact(conversation, historyBudget)
    var historyText = 0
    var historyFiles = 0
    history.forEach { message ->
      historyText += textTokens(message)
      if (message is Message.User) message.parts.filter { !it.isText }.forEach { historyFiles += AttachmentTokens.of(it, provider, model, capabilities) }
    }
    return ContextParts(
      system = HistoryCompactor.estimateTokens(systemPrompt) + PER_MESSAGE,
      tools = specs.sumOf { toolTokens(it) },
      history = historyText,
      historyAttachments = historyFiles,
      attachments = attachments.sumOf { AttachmentTokens.of(it, provider, model, capabilities) },
      question = if (question.isEmpty() && attachments.isEmpty()) 0 else HistoryCompactor.estimateTokens(question) + PER_MESSAGE,
    )
  }

  /**
   * Gli strumenti che l'orchestratore offre al primo giro (la sua `specsFor`): quelli dei gruppi gia' aperti nella
   * conversazione, entro il tetto di [maxLoadedTools], piu' gli strumenti per aprirne altri e, con [deepOffered],
   * `modello_avanzato` (che l'engine 4.0 non offre piu': PampAI passa `false`). Con una conversazione nuova sono solo quelli
   * d'ingresso: non zero.
   */
  fun <C> toolSpecs(
    registry: ToolRegistry<C>,
    conversation: Conversation,
    actionsEnabled: Boolean,
    deepOffered: Boolean,
    extraGroups: Collection<AiToolGroup> = emptyList(),
    extraCategories: Collection<AiToolCategory> = emptyList(),
    maxLoadedTools: Int = 80,
  ): List<ToolSpec> {
    val loaded = LinkedHashSet(conversation.loadedGroups).apply { extraGroups.forEach { remove(it); add(it) } }
    val visible = loaded.filter { actionsEnabled || it != registry.actionGroup }
    val kept = mutableListOf<AiToolGroup>()
    var count = 0
    for (group in visible.asReversed()) {
      val size = registry.toolCount(setOf(group))
      if (kept.isNotEmpty() && count + size > maxLoadedTools) break
      kept += group
      count += size
    }
    val groups = kept.toSet()
    val groupSpecs = registry.specsFor(groups)
    val offered = groupSpecs.mapTo(HashSet()) { it.name }
    val searched = conversation.loadedTools.mapNotNull { name ->
      if (name in offered) null else registry.find(name)?.takeIf { actionsEnabled || it.group != registry.actionGroup }?.spec
    }
    val specs = groupSpecs + searched
    val search = registry.searchTool.takeIf { registry.searchable }
    if (registry.hierarchical) {
      val categories = (conversation.loadedCategories + extraCategories).toSet()
      val categoriesMissing = registry.categories.any { it !in categories }
      return specs + listOfNotNull(
        registry.openCategoryTool.takeIf { categoriesMissing },
        registry.openGroupTool(categories, groups, actionsEnabled),
        search,
        registry.deepTool.takeIf { deepOffered },
      )
    }
    val missing = registry.visibleGroups(actionsEnabled).any { it !in groups }
    return specs + listOfNotNull(registry.moreTools.takeIf { missing }, search, registry.deepTool.takeIf { deepOffered })
  }

  /**
   * Il livello con cui parte la risposta, come lo sceglie l'orchestratore: il profondo se chiesto, o se un allegato lo
   * regge solo lui. Col modello scelto a mano i livelli sono lo stesso modello.
   */
  fun startTier(ready: ReadyProvider, deep: Boolean, attachments: List<ContentPart>): ModelTier {
    if (deep) return ModelTier.DEEP
    val chat = ready.capabilities(ready.model(ModelTier.CHAT))
    val deepCaps = ready.capabilities(ready.model(ModelTier.DEEP))
    val deepIsDifferent = ready.model(ModelTier.DEEP) != ready.model(ModelTier.CHAT)
    return if (deepIsDifferent && attachments.any { !chat.accepts(it) && deepCaps.accepts(it) }) ModelTier.DEEP else ModelTier.CHAT
  }

  /**
   * Il conto del servizio per l'ultima chiamata di una risposta: quanto ha letto e quanto ha scritto. E' il contesto
   * pieno a fine risposta, e la finestra di un modello e' il tetto di tutti e due. Null se il servizio non l'ha detto.
   */
  fun measured(usage: Usage?, model: String, window: Int?): ContextEstimate? {
    val counted = usage ?: return null
    if (counted.promptTokens <= 0) return null
    return ContextEstimate(counted.promptTokens + counted.completionTokens.coerceAtLeast(0), window, measured = true, model = model)
  }

  /**
   * Quanta storia l'anello conta per questo servizio: poca su Groq, dove il limite di token al
   * minuto del piano gratuito e' il vero tetto, larga altrove. Sono i budget dell'orchestratore
   * (`AiOrchestratorConfig.historyBudgetGroq` e `historyBudgetOther`), che PampAI non cambia.
   */
  fun historyBudget(ready: ReadyProvider): Int = when (ready.provider.id) {
    ProviderId.GROQ -> 5_000
    ProviderId.GEMINI, ProviderId.OPENROUTER, ProviderId.MISTRAL -> 60_000
  }

  /**
   * La finestra di [model] nel catalogo del servizio. Null se il catalogo non la dice, e per i router: il numero del
   * router non e' quello del modello che rispondera'.
   */
  fun window(ready: ReadyProvider, model: String = ready.model(ModelTier.CHAT)): Int? {
    if (isRouter(ready.provider.id, model)) return null
    return ready.catalogue?.chat(model)?.contextWindow?.takeIf { it > 0 }
  }

  /**
   * La riga del contatore: «contesto 13k di 1M · 1%» dopo una risposta, «contesto ~7,9k di 1M · <1%» per una stima,
   * «contesto ~7,9k token · finestra del modello non nota» quando la finestra non si sa. Sotto l'1% scrive «<1%»: con
   * le finestre da un milione di Gemini l'arrotondamento per difetto di prima dava sempre «0%».
   */
  fun label(estimate: ContextEstimate): String {
    val used = (if (estimate.measured) "" else "~") + compact(estimate.tokens)
    val window = estimate.window?.takeIf { it > 0 } ?: return "contesto $used token · finestra del modello non nota"
    return "contesto $used di ${compact(window)} · ${percent(estimate.tokens, window)}"
  }

  fun percent(tokens: Int, window: Int): String = when {
    tokens <= 0 -> "0%"
    tokens >= window -> "100%"
    else -> {
      val share = tokens * 100.0 / window
      if (share < 1.0) "<1%" else "${min(99, share.roundToInt())}%"
    }
  }

  /** 950, 7,9k, 13k, 131k, 1M, 1,2M: corto, per una riga sotto il titolo. */
  fun compact(value: Int): String {
    fun oneDecimal(v: Double): String {
      val rounded = (v * 10).roundToInt() / 10.0
      return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else String.format(Locale.ITALIAN, "%.1f", rounded)
    }
    return when {
      value < 1_000 -> value.toString()
      value < 10_000 -> oneDecimal(value / 1_000.0) + "k"
      value < 1_000_000 -> (value / 1_000.0).roundToInt().let { if (it >= 1_000) "1M" else "${it}k" }
      else -> oneDecimal(value / 1_000_000.0) + "M"
    }
  }

  private fun textTokens(message: Message): Int {
    val chars = when (message) {
      is Message.System -> message.text.length
      is Message.User -> message.text.length
      is Message.Assistant -> (message.text?.length ?: 0) + message.toolCalls.sumOf { it.name.length + it.arguments.toString().length + 12 }
      is Message.ToolResult -> message.content.length + message.name.length + 12
    }
    return (chars / HistoryCompactor.CHARS_PER_TOKEN).toInt() + PER_MESSAGE
  }

  /** Uno schema JSON di strumento: denso di simboli, si conta piu' fitto del testo. */
  private fun toolTokens(spec: ToolSpec): Int = (spec.name.length + spec.description.length + spec.parameters.toString().length + 40) / 3
}

/**
 * Quanto pesa un allegato per il modello che lo riceve. Le regole pubbliche dei servizi, approssimate:
 *
 * - **Gemini**: dai modelli 3 un'immagine vale 1.120 token e una pagina di PDF 560 (la risoluzione di serie); prima 258
 *   token per ogni tassello da 768 pixel e 258 a pagina;
 * - **Groq e OpenRouter** (le API alla OpenAI): un'immagine vale 85 + 170 token per ogni tassello da 512 pixel, dopo averla
 *   portata entro 2048 e con il lato corto a 768; un PDF su OpenRouter diventa testo (circa 800 token a pagina);
 * - **un allegato che il modello non legge** l'app lo traduce in testo (`AttachmentReader.fallbackText`), entro i 12.000
 *   caratteri dell'orchestratore; un'immagine che non vede diventa una riga che dice che c'era.
 */
object AttachmentTokens {
  const val UNKNOWN_IMAGE = 1_000
  const val UNREADABLE_NOTE = 20
  /** `AiOrchestratorConfig.attachmentTextChars`: quanto testo di un allegato tradotto entra nel giro. */
  const val FALLBACK_TEXT_CHARS = 12_000
  private const val CHARS_PER_PAGE = 2_800
  private const val INTRO = 20

  fun of(part: ContentPart, provider: ProviderId, model: String, capabilities: ModelCapabilities): Int = when (part) {
    is ContentPart.Text -> HistoryCompactor.estimateTokens(part.text)
    is ContentPart.Image -> if (capabilities.accepts(part)) image(part.bytes, provider, model) else UNREADABLE_NOTE
    is ContentPart.Document -> document(part, provider, model, capabilities.accepts(part))
  }

  fun image(bytes: ByteArray, provider: ProviderId, model: String): Int {
    val (width, height) = ImageSize.of(bytes) ?: return UNKNOWN_IMAGE
    return when (provider) {
      ProviderId.GEMINI -> if (geminiGeneration(model) >= 3) 1_120 else geminiTiles(width, height) * 258
      ProviderId.GROQ, ProviderId.OPENROUTER, ProviderId.MISTRAL -> openAiStyle(width, height)
    }
  }

  fun document(part: ContentPart.Document, provider: ProviderId, model: String, accepted: Boolean): Int {
    val pdf = part.mime.contains("pdf", ignoreCase = true)
    if (!pdf) {
      val chars = part.bytes.size
      return if (accepted) (chars / HistoryCompactor.CHARS_PER_TOKEN).toInt() else (min(chars, FALLBACK_TEXT_CHARS) / HistoryCompactor.CHARS_PER_TOKEN).toInt() + INTRO
    }
    val pages = PdfPages.count(part.bytes)
    return when {
      !accepted -> (min(pages * CHARS_PER_PAGE, FALLBACK_TEXT_CHARS) / HistoryCompactor.CHARS_PER_TOKEN).toInt() + INTRO
      provider == ProviderId.GEMINI -> pages * if (geminiGeneration(model) >= 3) 560 else 258
      else -> pages * (CHARS_PER_PAGE / HistoryCompactor.CHARS_PER_TOKEN).toInt()
    }
  }

  /** «gemini-3.5-flash» -> 3; gli alias senza numero («gemini-flash-latest») sono i modelli di adesso. */
  private fun geminiGeneration(model: String): Int =
    Regex("gemini-(\\d+)").find(model.lowercase())?.groupValues?.get(1)?.toIntOrNull() ?: 3

  private fun geminiTiles(width: Int, height: Int): Int {
    if (width <= 384 && height <= 384) return 1
    val unit = (min(width, height) / 1.5).toInt().coerceIn(256, 768)
    return ceil(width / unit.toDouble()).toInt() * ceil(height / unit.toDouble()).toInt()
  }

  private fun openAiStyle(width: Int, height: Int): Int {
    var w = width.toDouble()
    var h = height.toDouble()
    val fit = min(1.0, 2_048.0 / max(w, h))
    w *= fit; h *= fit
    val shortSide = min(w, h)
    if (shortSide > 768) { val s = 768.0 / shortSide; w *= s; h *= s }
    val tiles = ceil(w / 512).toInt() * ceil(h / 512).toInt()
    return 85 + 170 * tiles
  }
}

/** Le dimensioni di un'immagine dalla sua intestazione (PNG, JPEG, GIF, WebP), senza decodificarla. */
object ImageSize {
  fun of(bytes: ByteArray): Pair<Int, Int>? = runCatching { png(bytes) ?: jpeg(bytes) ?: gif(bytes) ?: webp(bytes) }.getOrNull()?.takeIf { it.first > 0 && it.second > 0 }

  private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
  private fun be16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
  private fun le16(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)
  private fun le24(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8) or (u8(b, i + 2) shl 16)
  private fun be32(b: ByteArray, i: Int) = (u8(b, i) shl 24) or (u8(b, i + 1) shl 16) or (u8(b, i + 2) shl 8) or u8(b, i + 3)
  private fun ascii(b: ByteArray, i: Int, s: String) = b.size >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }

  private fun png(b: ByteArray): Pair<Int, Int>? {
    if (b.size < 24 || u8(b, 0) != 0x89 || !ascii(b, 1, "PNG") || !ascii(b, 12, "IHDR")) return null
    return be32(b, 16) to be32(b, 20)
  }

  private fun jpeg(b: ByteArray): Pair<Int, Int>? {
    if (b.size < 4 || u8(b, 0) != 0xFF || u8(b, 1) != 0xD8) return null
    var i = 2
    while (i + 3 < b.size) {
      if (u8(b, i) != 0xFF) { i++; continue }
      val marker = u8(b, i + 1)
      if (marker == 0xFF) { i++; continue }
      if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) { i += 2; continue }
      if (marker == 0xD9 || marker == 0xDA) return null
      val length = be16(b, i + 2)
      val frame = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
      if (frame && i + 8 < b.size) return be16(b, i + 7) to be16(b, i + 5)
      i += 2 + length
    }
    return null
  }

  private fun gif(b: ByteArray): Pair<Int, Int>? {
    if (b.size < 10 || !ascii(b, 0, "GIF8")) return null
    return le16(b, 6) to le16(b, 8)
  }

  private fun webp(b: ByteArray): Pair<Int, Int>? {
    if (b.size < 30 || !ascii(b, 0, "RIFF") || !ascii(b, 8, "WEBP")) return null
    return when {
      ascii(b, 12, "VP8X") -> (le24(b, 24) + 1) to (le24(b, 27) + 1)
      ascii(b, 12, "VP8 ") -> (le16(b, 26) and 0x3FFF) to (le16(b, 28) and 0x3FFF)
      ascii(b, 12, "VP8L") -> {
        val bits = u8(b, 21) or (u8(b, 22) shl 8) or (u8(b, 23) shl 16) or (u8(b, 24) shl 24)
        ((bits and 0x3FFF) + 1) to (((bits ushr 14) and 0x3FFF) + 1)
      }
      else -> null
    }
  }
}

/** Le pagine di un PDF, contate dagli oggetti pagina; se sono compressi, dal conto dell'albero o dalla grandezza. */
object PdfPages {
  fun count(bytes: ByteArray): Int {
    val text = String(bytes, Charsets.ISO_8859_1)
    val pages = Regex("/Type\\s*/Page(?![A-Za-z])").findAll(text).count()
    if (pages > 0) return pages
    val counted = Regex("/Count\\s+(\\d+)").findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull()
    if (counted != null && counted > 0) return counted
    return (bytes.size / 60_000).coerceAtLeast(1)
  }
}
