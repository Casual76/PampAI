package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Dove porta un risultato della ricerca: la chat, il passaggio se c'è un punto da mostrare, e quello che la persona deve sapere. */
@Immutable
internal data class SearchDestination(val conversationId: Long, val found: FoundPassage? = null, val notice: String? = null)

/** Il passaggio trovato nel messaggio [messageId]: il pezzo di testo del risultato e, dentro, la parola trovata. */
@Immutable
internal data class FoundPassage(val messageId: Long, val snippet: String, val word: IntRange)

/** Il messaggio trovato non c'è più, o sta in un'altra versione di una chat dove Aria sta lavorando. */
internal const val HIT_GONE = "Quel messaggio non c'è più. Ecco la chat."
internal const val HIT_OTHER_VERSION = "Il messaggio è in un'altra versione della chat: ora vedi quella."
internal const val HIT_BUSY = "Quel messaggio è in un'altra versione della chat. Riprova quando Aria ha finito."

/**
 * Il messaggio a cui si arriva dalla ricerca. Si illumina per un attimo, con la riga trovata un po' più accesa. Se è una
 * domanda lunga, che di solito si vede in breve, resta aperta finché la persona non la chiude.
 */
@Stable
internal class ChatSpotlight(messageId: Long? = null, questionOpen: Boolean = true) {
  var messageId by mutableStateOf(messageId)
    private set
  private var questionOpen by mutableStateOf(questionOpen)

  /** Vero nei pochi fotogrammi in cui la pagina appena aperta cerca il punto: ancora non si disegna. */
  var aiming by mutableStateOf(false)

  /** Cresce a ogni arrivo, e fa partire la luce. */
  var arrivals by mutableIntStateOf(0)
    private set
  internal val light = Animatable(0f)
  internal var message: LayoutCoordinates? = null

  /** La riga trovata, dentro il messaggio. Null se non si sa dov'è: si illumina il messaggio e basta. */
  internal var line by mutableStateOf<Rect?>(null)

  fun point(id: Long) {
    messageId = id
    questionOpen = true
    line = null
  }

  fun arrived(at: Spot?) {
    val origin = message?.takeIf { it.isAttached }?.positionInRoot()
    line = if (origin == null || at?.exact != true) null else at.line.translate(-origin)
    arrivals++
  }

  /** Per la bolla della domanda [id]: aperta o chiusa da qui, o null se si regola da sé. */
  fun questionOpen(id: Long): Boolean? = questionOpen.takeIf { messageId == id }

  fun onQuestionOpen(id: Long, open: Boolean) {
    if (messageId == id) questionOpen = open
  }

  companion object {
    val Saver: Saver<ChatSpotlight, Any> = listSaver(
      save = { listOf(it.messageId, it.questionOpen) },
      restore = { ChatSpotlight(it[0] as Long?, it[1] as Boolean) },
    )
  }
}

@Composable
internal fun rememberChatSpotlight(scrollKey: String): ChatSpotlight = rememberSaveable(scrollKey, saver = ChatSpotlight.Saver) { ChatSpotlight() }

/**
 * La luce sul messaggio [id], se è quello trovato. [lineOnly] per una domanda, che occupa tutta la riga ma si vede nella sua
 * bolla: se il punto trovato si conosce, si illumina solo lui.
 */
@Composable
internal fun Modifier.spotlight(spotlight: ChatSpotlight, id: Long, lineOnly: Boolean = false): Modifier {
  if (spotlight.messageId != id) return this
  val colour = MaterialTheme.colorScheme.primary
  return onGloballyPositioned { spotlight.message = it }.drawWithContent {
    drawContent()
    val light = spotlight.light.value
    if (light <= 0f) return@drawWithContent
    val corner = CornerRadius(8.dp.toPx())
    val bleed = 4.dp.toPx()
    val line = spotlight.line
    if (line == null || !lineOnly) drawRoundRect(colour, Offset(-bleed, -bleed), Size(size.width + 2 * bleed, size.height + 2 * bleed), corner, alpha = MESSAGE_LIGHT * light)
    if (line != null) {
      drawRoundRect(colour, Offset(line.left - bleed, line.top), Size(line.width + 2 * bleed, line.height), corner, alpha = LINE_LIGHT * light)
    }
  }
}

/**
 * L'arrivo da un risultato della ricerca: aspetta che il messaggio sia nel cammino mostrato, ci porta la lista
 * ([FluidChatScroll.requestReadingPosition], che ferma il seguito del fondo) e aggiusta finché il passaggio si vede fra
 * [top] e [bottom], in pixel della radice. Un messaggio che ci sta parte dalla cima del suo turno, con la domanda.
 */
@Composable
internal fun ChatSearchArrival(
  destination: SearchDestination?,
  conversationId: Long?,
  scroll: FluidChatScroll,
  spotlight: ChatSpotlight,
  turns: List<ChatTurn>,
  itemsBefore: Int,
  answering: Boolean,
  top: () -> Float,
  bottom: () -> Float,
  onArrived: () -> Unit,
  onNotice: (String) -> Unit,
) {
  val root = LocalView.current as? RootForTest
  val shown by rememberUpdatedState(turns)
  val before by rememberUpdatedState(itemsBefore)
  val busy by rememberUpdatedState(answering)
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  LaunchedEffect(destination, conversationId, scroll) {
    val target = destination?.takeIf { it.conversationId == conversationId } ?: return@LaunchedEffect
    val found = target.found
    val turn = found?.let {
      withTimeoutOrNull(PATH_WAIT_MS) {
        snapshotFlow { shown.indexOfFirst { turn -> turn.question?.id == it.messageId || turn.answer?.id == it.messageId } }.first { at -> at >= 0 }
      }
    }
    if (found == null || turn == null) {
      onNotice(target.notice ?: HIT_GONE)
      onArrived()
      return@LaunchedEffect
    }
    spotlight.point(found.messageId)
    spotlight.aiming = !scroll.positioned
    val text = shown[turn].let { if (it.question?.id == found.messageId) it.question else it.answer }?.text.orEmpty()
    val spot = try {
      scroll.requestReadingPosition(before + turn)
      aim(scroll, shown[turn].key, top, bottom) { root?.let { spotlight.lineOf(it, found) }?.let { Spot(it, exact = true) } ?: spotlight.guess(text, found) }
    } finally {
      spotlight.aiming = false
    }
    // Una chat corta sta tutta sullo schermo: non c'è un fondo dove tornare, e il seguito riparte.
    if (!busy && (scroll.list.distanceToEnd() ?: 1) <= 0) scroll.jumpToEndAndFollow()
    spotlight.arrived(spot)
    target.notice?.let(onNotice)
    onArrived()
  }
  LaunchedEffect(spotlight, spotlight.arrivals) {
    if (spotlight.arrivals == 0) return@LaunchedEffect
    val light = spotlight.light
    if (reduced) light.snapTo(1f) else light.animateTo(1f, FluidMotion.fadeIn())
    delay(LIGHT_MS)
    if (reduced) light.snapTo(0f) else light.animateTo(0f, FluidMotion.fadeOut(LIGHT_FADE_MS))
  }
}

/**
 * Porta la riga trovata in vista, e rende dov'è. Un turno appena arrivato si misura un fotogramma dopo, e una domanda che si
 * apre cresce per qualche fotogramma, anche in larghezza: si riprova finché tutto è fermo. Un dito sulla lista vince.
 */
private suspend fun aim(scroll: FluidChatScroll, key: String, top: () -> Float, bottom: () -> Float, locate: () -> Spot?): Spot? {
  val list = scroll.list
  var spot: Spot? = null
  var still = 0
  var asked: Int? = null
  var last: Triple<Int, Int, Rect>? = null
  repeat(AIM_FRAMES) {
    withFrameNanos { }
    if (list.isScrollInProgress) return spot
    // La schermata può avere righe sue prima dei turni: il posto vero è quello della riga misurata.
    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@repeat
    val at = locate()?.also { spot = it }?.line ?: return@repeat
    val low = bottom().takeIf { it.isFinite() } ?: return@repeat
    val high = top()
    // Con il turno in cima si vede già? Allora si parte da lì, come una domanda appena mandata. Se no la riga va a un terzo
    // dello spazio libero.
    val goal = if (at.bottom - item.offset <= low) 0 else (at.top - item.offset - high - (low - high) / 3f).roundToInt().coerceAtLeast(0)
    val now = Triple(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, at)
    val there = now.first == item.index && abs(now.second - goal) <= 1 && at == last?.third
    // In fondo alla chat la lista non può salire di più: chiesta la stessa cosa e rimasta ferma, è arrivata.
    if (there || asked == goal && now == last) {
      if (++still >= 2) return spot
    } else {
      still = 0
      asked = goal
      scroll.requestReadingPosition(item.index, goal)
    }
    last = now
  }
  return spot
}

/** Dove sta il passaggio, in pixel della radice. Non [exact]: è solo una stima, buona per scorrere e non per illuminare. */
internal class Spot(val line: Rect, val exact: Boolean)

/**
 * Dove dovrebbe stare un passaggio che i testi disegnati non dicono (un blocco di codice): in proporzione a quanto testo del
 * messaggio [text] viene prima.
 */
private fun ChatSpotlight.guess(text: String, found: FoundPassage): Spot? {
  val area = message?.takeIf { it.isAttached } ?: return null
  val before = findPassage(listOf(text), found)?.second?.first ?: 0
  val y = area.positionInRoot().y + area.size.height * (before.toFloat() / text.length.coerceAtLeast(1))
  return Spot(Rect(0f, y, area.size.width.toFloat(), y), exact = false)
}

/** Le righe della parola trovata fra i testi già disposti del messaggio, in pixel della radice. */
private fun ChatSpotlight.lineOf(root: RootForTest, found: FoundPassage): Rect? {
  val area = message?.takeIf { it.isAttached } ?: return null
  val top = area.positionInRoot().y
  val nodes = ArrayList<SemanticsNode>()
  root.semanticsOwner.unmergedRootSemanticsNode.collectTexts(nodes, top, top + area.size.height)
  // Alla stessa altezza può passare altro, come un cassetto che si chiude: valgono solo i testi del messaggio.
  nodes.removeAll { node -> generateSequence(node.layoutInfo.coordinates) { it.parentCoordinates }.none { it === area } }
  val at = findPassage(nodes.map { node -> node.config[SemanticsProperties.Text].joinToString(" ") { it.text } }, found)
  val node = at?.let { nodes[it.first] }
  val layout = node?.let {
    val results = ArrayList<TextLayoutResult>(1)
    it.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    results.firstOrNull()
  }
  if (node == null || layout == null) return null
  val length = layout.layoutInput.text.length
  if (length == 0) return null
  val origin = node.positionInRoot
  val first = layout.getLineForOffset(at.second.first.coerceIn(0, length - 1))
  val last = layout.getLineForOffset(at.second.last.coerceIn(0, length - 1))
  return Rect(origin.x, origin.y + layout.getLineTop(first), origin.x + layout.size.width, origin.y + layout.getLineBottom(last))
}

private fun SemanticsNode.collectTexts(into: MutableList<SemanticsNode>, top: Float, bottom: Float) {
  if (config.contains(SemanticsProperties.Text)) {
    val y = positionInRoot.y
    if (y >= top - 1f && y < bottom) into += this
  }
  children.forEach { it.collectTexts(into, top, bottom) }
}

/**
 * In quale dei [texts] sta il passaggio [found], e dove. Il risultato della ricerca viene dal testo scritto col Markdown, i
 * testi disegnati no: si confrontano le parole, senza segni. Vale il posto con più parole uguali attorno.
 */
internal fun findPassage(texts: List<String>, found: FoundPassage): Pair<Int, IntRange>? {
  val asked = wordsOf(found.snippet)
  val at = asked.indexOfFirst { it.range.last >= found.word.first }
  if (at < 0) return null
  val drawn = texts.map(::wordsOf)
  for (around in CONTEXT_WORDS downTo 0) {
    val from = (at - around).coerceAtLeast(0)
    val wanted = asked.subList(from, (at + around + 1).coerceAtMost(asked.size)).map { it.value.lowercase() }
    drawn.forEachIndexed { index, words ->
      for (start in 0..words.size - wanted.size) {
        if (wanted.indices.all { words[start + it].value.lowercase() == wanted[it] }) return index to words[start + at - from].range
      }
    }
  }
  return null
}

private fun wordsOf(text: String): List<MatchResult> = Word.findAll(text).toList()

private val Word = Regex("[\\p{L}\\p{N}]+")

/** Quante parole per lato servono, al più, per riconoscere il passaggio giusto fra due uguali. */
private const val CONTEXT_WORDS = 4

/** Quanto aspettare che il messaggio compaia nella chat: il ramo appena scelto arriva da Room. */
private const val PATH_WAIT_MS = 3_000L

/** I fotogrammi per mettersi a posto: l'apertura di una domanda lunga ne prende una ventina. */
private const val AIM_FRAMES = 60

private const val MESSAGE_LIGHT = 0.06f
private const val LINE_LIGHT = 0.16f
private const val LIGHT_MS = 1_400L
private const val LIGHT_FADE_MS = 500
