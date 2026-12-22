package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.CopyResult
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.tools.summaryOf
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Un timer partito, la risposta interrotta, e poi le strade che possono farlo ripartire: scritte o a voce, dal modello o da un
 * comando rapido, con «Rigenera», «Modifica», «Continua» o una domanda nuova, con gli stessi argomenti o con altri, con dei si' e
 * dei no, con altre domande in mezzo, con un secondo stop, con un errore al posto dello stop e con l'app riaperta.
 *
 * Le regole sono scritte a parte, in [expected], su un modellino della chat ([Question]). Per **ogni chiamata** di ogni passo si
 * controlla se c'e' stato un foglio e per quale azione, se il timer e' partito, e che cosa si e' detto di quella chiamata. Un
 * caso nuovo si aggiunge qui, non in una prova a parte.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepeatMatrixTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  /** Chi risponde ai fogli resta in ascolto per tutta la prova: a parte, perche' alla fine si aspetta tutto quello che e' in [scope]. */
  private val listening = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val opened = mutableListOf<PampaiDatabase>()

  @After fun tearDown() {
    scope.cancel()
    listening.cancel()
    opened.forEach { runCatching { it.close() } }
  }

  private enum class How(val quick: Boolean = false) { FIRST, REGENERATE, EDIT, CONTINUE, NEW, QUICK_EDIT(quick = true), QUICK_NEW(quick = true), CLOCK(quick = true) }

  /** Com'e' finita la risposta: da sola, con «Ferma», o con un errore del servizio. */
  private enum class End { DONE, STOP, ERROR }

  /** Che cosa succede a una chiamata: parte, torna la ricevuta di prima, o non parte (con la ricevuta o col perche'). */
  private enum class Fate { RUNS, RECEIPT, STAYS }

  // ── le regole, sul modellino della chat ───────────────────────────────────────────────────────────────────────────

  /** Una domanda del cammino. [ran]: le durate partite per lei, da qualunque versione. [replaced]: quelle che «Modifica» ha sostituito con lei. */
  private class Question(val resumes: Boolean, var replaced: List<Question> = emptyList()) {
    val ran = LinkedHashSet<String>()
    var stoppedNow = false
    /** Una sua versione, anche non piu' in vista, si e' interrotta dopo aver fatto partire qualcosa. */
    var stoppedAfterRun = false
    val stopped get() = stoppedNow || stoppedAfterRun
    val before get() = replaced.filter { it.stoppedAfterRun }
  }

  private class Expected(val sheets: List<String>, val fates: List<Pair<String, Fate>>) {
    val runs get() = fates.filter { it.second == Fate.RUNS }.map { it.first }
  }

  /**
   * Le durate gia' partite in risposte interrotte che contano per [asked]. Una domanda nuova guarda quelle subito sopra. Una
   * ripresa, o una domanda subito sotto una ripresa, guarda tutto il cammino.
   */
  private fun past(asked: Question, above: List<Question>): Set<String> {
    val near = if (asked.resumes) emptyList() else above.takeLastWhile { it.stopped && !it.resumes }
    val rest = above.dropLast(near.size)
    val far = if (asked.resumes || rest.lastOrNull()?.resumes == true) rest.filter { it.stopped || it.resumes || it.before.isNotEmpty() } else emptyList()
    val any = asked.before.isNotEmpty() || near.isNotEmpty() || far.any { it.stopped || it.before.isNotEmpty() }
    return if (any) (asked.before + near + far + far.flatMap { it.before }).flatMapTo(LinkedHashSet()) { it.ran } else emptySet()
  }

  /** Che cosa deve succedere alle chiamate [calls] di [asked]. [says]: la risposta della persona al prossimo foglio. Aggiorna il modellino. */
  private fun expected(asked: Question, above: List<Question>, calls: List<String>, voice: Boolean, says: () -> Boolean): Expected {
    val past = past(asked, above)
    val refused = HashSet<String>()
    val sheets = mutableListOf<String>()
    val fates = calls.map { call ->
      call to when {
        // Per questa domanda era gia' partita la stessa azione: basta una.
        call in asked.ran -> Fate.STAYS
        // Nessuno stop: la prima parte libera, e da sola non ne parte un'altra.
        past.isEmpty() -> if (asked.ran.isEmpty()) Fate.RUNS else Fate.STAYS
        asked.resumes && call in past -> Fate.RECEIPT
        voice || call in refused -> Fate.STAYS
        else -> { sheets += call; if (says()) Fate.RUNS else { refused += call; Fate.STAYS } }
      }.also { if (it == Fate.RUNS) asked.ran += call }
    }
    return Expected(sheets, fates)
  }

  // ── il banco: il motore vero, il registro vero, un timer che conta ────────────────────────────────────────────────

  private class Timer : AiTool<PampaiToolContext> {
    var suppress = false
    val calls = CopyOnWriteArrayList<String>()
    override val name = "timer_crea"
    override val group = PampaiGroup.ARIA
    override val description = "Timer inventato"
    override val parameters = Schema.obj(mapOf("durata" to Schema.str("durata"), "etichetta" to Schema.str("etichetta")))
    override val isAction = true
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      if (suppress) return dev.pampa.pampai.core.assistant.receipts.notStarted("rifiuto universale di prova")
      calls += args.getValue("durata").jsonPrimitive.content
      return ToolOutput(STARTED, result = ToolResultDetails(ToolOutcome.ACCEPTED))
    }
  }

  private inner class Bench(name: String) {
    fun suppressAll() { timer.suppress = true }
    private val timer = Timer()
    private val db: PampaiDatabase
    /** Due motori sullo stesso archivio: il secondo non ha mai visto la chat, come dopo aver chiuso e riaperto l'app. */
    private val engines: List<HistoryHarness>
    private var h: HistoryHarness

    private val sheets = CopyOnWriteArrayList<String>()
    private var answers: (Int) -> Boolean = { true }
    private var serial = 0

    private var chat = 0L
    private var path = mutableListOf<Question>()
    private var foreseen = 0
    private var label = ""
    val wrong = mutableListOf<String>()
    var cases = 0

    init {
      context.deleteDatabase(name)
      db = Room.databaseBuilder(context, PampaiDatabase::class.java, name).build().also { opened += it }
      val registry = ToolRegistry<PampaiToolContext>(listOf(TracedTool(timer)), listOf(PampaiGroup.ARIA))
      val holder = mockk<RegistryHolder>().also {
        every { it.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
      }
      engines = List(2) { HistoryHarness(context, db, scope, holder = holder).also { h -> h.pampai = PampaiSettings(quickCommands = true) } }
      h = engines.first()
      engines.forEach { engine ->
        listening.launch {
          engine.confirmations.current.filterNotNull().collect { sheet ->
            sheets += sheet.detail.orEmpty().substringAfter("Adesso partirebbe:\n• un timer (").substringBefore(")")
            engine.confirmations.resolve(sheet.id, answers(sheets.size - 1))
          }
        }
      }
    }

    /** Una chat nuova, col timer di [SAME] partito e la risposta interrotta come dice [end]. */
    suspend fun start(label: String, end: End, answers: (Int) -> Boolean) {
      cases++
      this.label = label
      this.answers = answers
      h = engines.first()
      sheets.clear()
      foreseen = 0
      path = mutableListOf()
      chat = h.newChat()
      step(How.FIRST, listOf(SAME), end = end)
    }

    suspend fun reopenApp() {
      h = engines.last()
      h.conversations.failStale()
    }

    /** «Nuova chat da qui»: una domanda modificata porta con se' le azioni della versione interrotta che aveva sostituito. */
    suspend fun copy() {
      val last = h.conversations.observeMessages(chat).first().last().id
      chat = (h.conversations.copyBranch(chat, last, 10_000) as CopyResult.Copied).conversationId
      path.filter { it.before.isNotEmpty() }.forEach { question ->
        question.before.forEach { question.ran += it.ran }
        question.replaced = emptyList()
        question.stoppedAfterRun = true
      }
    }

    /** Un passo: la persona fa [how], il servizio chiede un timer per ognuna di [calls] (un comando rapido chiede il primo), e finisce come dice [end]. */
    suspend fun step(how: How, calls: List<String>, voice: Boolean = false, end: End = End.DONE) {
      val asked = if (how.quick) calls.take(1) else calls
      val messages = h.conversations.observeMessages(chat).first()
      val anchor = when (how) {
        How.REGENERATE -> Anchor.Regenerate(messages.last().id)
        How.EDIT, How.QUICK_EDIT -> Anchor.Edit(messages.last { it.role == MessageRole.USER }.id)
        else -> Anchor.Continue
      }
      val words = when (how) {
        How.FIRST -> "Metti un timer di $SAME e fammi un esempio di esercizio"
        How.CLOCK -> "Che ore sono?"
        How.QUICK_NEW, How.QUICK_EDIT -> "Metti un timer di ${calls.first()}"
        How.CONTINUE -> "Continua"
        How.EDIT -> "Fammi un esempio un po' diverso"
        How.NEW, How.REGENERATE -> "Mi fai un altro esempio?"
      }
      // Lo stesso passo sul modellino.
      val above: List<Question>
      val question: Question
      when (how) {
        How.REGENERATE -> { question = path.last(); above = path.dropLast(1) }
        How.EDIT, How.QUICK_EDIT -> { val old = path.last(); above = path.dropLast(1); question = Question(false, old.replaced + old); path[path.size - 1] = question }
        else -> { above = path.toList(); question = Question(how == How.CONTINUE); path += question }
      }
      val should = expected(question, above, asked, voice) { answers(foreseen++) }
      question.stoppedNow = end != End.DONE
      if (end != End.DONE && should.runs.isNotEmpty()) question.stoppedAfterRun = true

      val ids = asked.map { "c-${++serial}" }
      val left = ArrayDeque(asked.zip(ids))
      h.published.clear()
      h.streamFlow = { flow {
        val next = left.removeFirstOrNull()
        when {
          next != null -> HistoryHarness.toolCall(timer.name, """{"durata":"${next.first}"}""", next.second).forEach { emit(it) }
          else -> {
            emit(HistoryHarness.text("Come primo esempio di esercizio puoi provare questo, inventato per la prova."))
            when (end) {
              End.DONE -> emit(HistoryHarness.finish())
              End.STOP -> awaitCancellation()
              End.ERROR -> { delay(20); throw IllegalStateException("servizio di prova interrotto") }
            }
          }
        }
      } }
      val ranBefore = timer.calls.size
      val sheetsBefore = sheets.size
      val streams = h.streamRequests.size
      var answer: String? = null
      coroutineScope {
        val job = launch(Dispatchers.IO) { answer = h.ask(chat, words) { it.copy(anchor = anchor, mode = if (voice) AskMode.VOICE else AskMode.TEXT) }.answer }
        if (end == End.STOP) {
          withTimeout(20_000) { while (h.published.none { it is AssistantState.Answering && it.partial.isNotBlank() }) delay(2) }
          job.cancel()
        }
        withTimeout(30_000) { job.join() }
      }

      val where = "$label · $how${if (voice) " a voce" else ""} ${asked.joinToString("+")} $end"
      fun check(what: String, wanted: Any?, found: Any?) { if (wanted != found) wrong += "$where: $what, atteso $wanted, trovato $found" }
      check("fogli", should.sheets, sheets.drop(sheetsBefore))
      check("partiti", should.runs, timer.calls.drop(ranBefore))
      // Una ripresa non e' mai un ordine: senza un foglio non parte niente.
      if (question.resumes) check("partiti senza foglio", emptyList<String>(), should.runs - should.sheets.toSet())
      check("stato", when (end) { End.DONE -> MessageStatus.DONE; End.STOP -> MessageStatus.CANCELLED; End.ERROR -> MessageStatus.FAILED },
        h.conversations.observeMessages(chat).first().last().status)
      if (how.quick) {
        check("chiamate al servizio", 0, h.streamRequests.size - streams)
        should.fates.forEach { (call, fate) -> check("risposta dell'app per $call", true, if (fate == Fate.RUNS) answer == STARTED else answer.orEmpty().startsWith("Non è partito")) }
      } else {
        val told = h.streamRequests.last().messages.filterIsInstance<Message.ToolResult>().associate { it.callId to it.content }
        should.fates.zip(ids).forEach { (expected, id) ->
          val (call, fate) = expected
          val text = told[id].orEmpty()
          val said = when (fate) {
            Fate.RUNS -> STARTED in text
            Fate.RECEIPT -> "gia' inviata" in text
            Fate.STAYS -> "non partita" in text || "gia' inviata" in text
          }
          if (!said || (STARTED in text) != (fate == Fate.RUNS)) wrong += "$where: di $call ($fate) si e' detto «$text»"
        }
      }
    }

    suspend fun finish(expectedCases: Int) {
      withTimeout(30_000) { engines.forEach { it.settle() } }
      assertTrue("casi: $cases invece di $expectedCases", cases == expectedCases)
      assertTrue("${wrong.size} differenze su $cases casi:\n${wrong.take(60).joinToString("\n")}", wrong.isEmpty())
    }
  }

  /** Le risposte ai fogli di una sequenza: tutti si', tutti no, uno si' e uno no. */
  private val patterns = mapOf<String, (Int) -> Boolean>("sì" to { true }, "no" to { false }, "sì e no" to { it % 2 == 0 })

  /** Uno stop o un errore, una mossa, un'altra, e «Continua»; anche a voce, e anche in «Nuova chat da qui». */
  @Test fun everyWayBackAsksOnce() = runBlocking {
    val bench = Bench("tabella.db")
    val moves = listOf(How.REGENERATE, How.EDIT, How.CONTINUE, How.NEW, How.QUICK_EDIT, How.QUICK_NEW)
    for (end in listOf(End.STOP, End.ERROR)) for (voice in listOf(false, true)) for (first in moves) for (duration in listOf(SAME, OTHER))
      for (second in listOf(How.REGENERATE, How.EDIT, How.CONTINUE)) for ((says, answers) in patterns) for (copied in listOf(false, true)) {
        // A voce non ci sono fogli, quindi non c'e' niente da rispondere. La copia cambia il registro, non chi chiede.
        if (voice && says != "sì") continue
        if (copied && (voice || end == End.ERROR || says != "sì e no")) continue
        bench.start("$end, $says${if (copied) ", copia" else ""}: $first $duration poi $second", end, answers)
        bench.step(first, listOf(duration), voice)
        if (copied) bench.copy()
        bench.step(second, listOf(SAME, OTHER, THIRD, OTHER), voice)
        bench.step(How.CONTINUE, listOf(SAME, OTHER, THIRD), voice)
      }
    bench.finish(2 * 6 * 2 * 3 * 3 + 2 * 6 * 2 * 3 + 6 * 2 * 3)
  }

  /** Altre domande in mezzo, un secondo stop (o errore) sulla ripresa, l'app chiusa e riaperta. */
  @Test fun aSecondStopAndQuestionsInBetweenDoNotHideTheFirst() = runBlocking {
    val bench = Bench("due-stop.db")
    val ends = listOf(End.STOP to null, End.ERROR to null, End.STOP to End.STOP, End.STOP to End.ERROR, End.ERROR to End.STOP)
    val moves = listOf(How.REGENERATE, How.EDIT, How.CONTINUE, How.NEW, How.QUICK_EDIT, How.QUICK_NEW)
    for ((first, again) in ends) for (between in listOf(null, How.CLOCK, How.NEW)) for (reopened in listOf(false, true)) for (last in moves) {
      val says = if (reopened) "sì e no" else "sì"
      bench.start("$first${between?.let { ", in mezzo $it" }.orEmpty()}${again?.let { ", ripresa $it" }.orEmpty()}${if (reopened) ", app riaperta" else ""}, $says", first, patterns.getValue(says))
      if (between != null) bench.step(between, emptyList())
      if (again != null) bench.step(How.CONTINUE, listOf(SAME, OTHER), end = again)
      if (reopened) bench.reopenApp()
      bench.step(last, listOf(SAME, OTHER, SAME))
      bench.step(How.CONTINUE, listOf(SAME, OTHER, THIRD))
    }
    bench.finish(5 * 3 * 2 * 6)
  }

  @Test fun review5MatrixDetectsAllRepeatsSuppressed() = runBlocking {
    val bench = Bench("r5-mutation.db")
    bench.start("r5", End.STOP) { true }
    assertTrue(bench.wrong.toString(), bench.wrong.isEmpty())
    bench.suppressAll()
    bench.step(How.CONTINUE, listOf(SAME, OTHER))
    val failure = runCatching { bench.finish(1) }.exceptionOrNull()
    assertTrue("$failure", failure is AssertionError && bench.wrong.any { "partiti, atteso [5 minuti], trovato []" in it })
  }

  private companion object {
    const val STARTED = "esito inventato"
    const val SAME = "10 minuti"
    const val OTHER = "5 minuti"
    const val THIRD = "9 minuti"
  }
}
