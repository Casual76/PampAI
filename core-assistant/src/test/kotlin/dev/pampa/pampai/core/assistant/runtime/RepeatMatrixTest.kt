package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.CopyResult
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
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
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Un timer partito, la risposta interrotta, e poi **tutte** le strade che possono farlo ripartire, due di fila e poi ancora
 * «Continua»: scritte o a voce, dal modello o da un comando rapido, con «Rigenera», «Modifica», «Continua» o una domanda nuova,
 * con gli stessi argomenti o con altri, con un si' o con un no. In ogni caso il timer riparte al piu' tante volte quanti sono i
 * si' della persona, e quello che non e' partito si dice. Un caso nuovo si aggiunge qui, non in una prova a parte.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepeatMatrixTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val opened = mutableListOf<PampaiDatabase>()

  @After fun tearDown() {
    scope.cancel()
    opened.forEach { runCatching { it.close() } }
  }

  private enum class How(val quick: Boolean = false) { REGENERATE, EDIT, CONTINUE, NEW, QUICK_EDIT(quick = true), QUICK_NEW(quick = true) }

  private class Timer : AiTool<PampaiToolContext> {
    val runs = AtomicInteger()
    override val name = "timer_crea"
    override val group = PampaiGroup.ARIA
    override val description = "Timer inventato"
    override val parameters = Schema.obj(mapOf("durata" to Schema.str("durata")))
    override val isAction = true
    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      runs.incrementAndGet()
      return ToolOutput(STARTED, result = ToolResultDetails(ToolOutcome.ACCEPTED))
    }
  }

  private inner class Bench(name: String) {
    val timer = Timer()
    val yeses = AtomicInteger()
    @Volatile var yes = true
    val h: HistoryHarness

    init {
      context.deleteDatabase(name)
      val db = Room.databaseBuilder(context, PampaiDatabase::class.java, name).build().also { opened += it }
      val registry = ToolRegistry<PampaiToolContext>(listOf(TracedTool(timer)), listOf(PampaiGroup.ARIA))
      val holder = mockk<RegistryHolder>().also {
        every { it.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
      }
      h = HistoryHarness(context, db, scope, holder = holder)
      h.pampai = PampaiSettings(quickCommands = true)
    }

    /** Una chat col timer di [SAME] partito, e la risposta interrotta da uno stop o da un errore. */
    suspend fun interrupted(error: Boolean): Long {
      timer.runs.set(0)
      yeses.set(0)
      val cid = h.newChat()
      val turn = h.conversations.startTurn(cid, Anchor.Continue, "Metti un timer e fammi un esempio di esercizio", AskMode.TEXT, emptyList(), 2_000)
      // Dal registro vero, cosi' «gli stessi argomenti» sono proprio gli stessi.
      val call = ToolCall("prima-$cid", timer.name, buildJsonObject { put("durata", SAME) })
      val attempt = OperationLedger(h.db).attempt(cid, turn.questionId.toString(), turn.assistantId, { true })
      attempt.onOutput(call, attempt.prepare(call), ToolOutput(STARTED, result = ToolResultDetails(ToolOutcome.ACCEPTED)))
      val partial = "Come primo esempio di esercizio puoi provare"
      if (error) h.conversations.fail(turn.assistantId, FailureKind.NETWORK, partial) else h.conversations.cancel(turn.assistantId, partial)
      h.conversations.addFailedRun(cid, turn.assistantId, 1, 2, if (error) "network" else "cancelled", null)
      return cid
    }

    /** Un passo: la persona fa [how], e il timer chiesto dura [durations] (un comando rapido chiede solo il primo). Torna che cosa si e' detto di ognuno. */
    suspend fun step(cid: Long, how: How, voice: Boolean, durations: List<String>): List<String> {
      val asked = if (how.quick) durations.take(1) else durations
      val left = ArrayDeque(asked)
      h.streamHandler = {
        left.removeFirstOrNull()?.let { HistoryHarness.toolCall(timer.name, """{"durata":"$it"}""", "c-${java.util.UUID.randomUUID()}") }
          ?: listOf(HistoryHarness.text("Ecco una risposta inventata."), HistoryHarness.finish())
      }
      val messages = h.conversations.observeMessages(cid).first()
      val anchor = when (how) {
        How.REGENERATE -> Anchor.Regenerate(messages.last().id)
        How.EDIT, How.QUICK_EDIT -> Anchor.Edit(messages.last { it.role == MessageRole.USER }.id)
        else -> Anchor.Continue
      }
      val question = when {
        how.quick -> "Metti un timer di ${durations.first()}"
        how == How.CONTINUE -> "Continua"
        how == How.EDIT -> "Fammi un esempio un po' diverso"
        else -> "Mi fai un altro esempio?"
      }
      val before = h.streamRequests.size
      val answer = h.ask(cid, question) { it.copy(anchor = anchor, mode = if (voice) AskMode.VOICE else AskMode.TEXT) }.answer
      if (h.streamRequests.size == before) return listOf(answer.orEmpty())
      return h.streamRequests.last().messages.filterIsInstance<Message.ToolResult>().takeLast(asked.size).map { it.content }
    }
  }

  /** Risponde ai fogli di [bench] finche' dura [block]. */
  private suspend fun answering(bench: Bench, sheets: AtomicInteger, block: suspend () -> Unit) {
    val watching = scope.launch {
      bench.h.confirmations.current.filterNotNull().collect {
        sheets.incrementAndGet()
        val yes = bench.yes
        if (yes) bench.yeses.incrementAndGet()
        bench.h.confirmations.resolve(it.id, yes)
      }
    }
    try { block() } finally { watching.cancelAndJoin() }
  }

  private fun said(text: String): Boolean = STARTED in text || SAID.any { it in text }

  @Test fun theTimerNeverStartsMoreOftenThanThePersonSaysYes() = runBlocking {
    val bench = Bench("tabella.db")
    val sheets = AtomicInteger()
    val wrong = mutableListOf<String>()
    var cases = 0
    answering(bench, sheets) {
      for (error in listOf(false, true)) for (voice in listOf(false, true)) for (first in How.entries) for (duration in listOf(SAME, OTHER))
        for (yes in listOf(true, false)) for (second in listOf(How.REGENERATE, How.EDIT, How.CONTINUE)) for (copied in listOf(false, true)) {
          // «Nuova chat da qui» cambia il registro, non chi chiede: basta provarla scritta e dopo uno stop.
          if (copied && (error || voice)) continue
          val label = "${if (error) "errore" else "stop"}, ${if (voice) "voce" else "scritto"}, $first di $duration (${if (yes) "sì" else "no"}), ${if (copied) "copia, " else ""}$second"
          bench.yes = yes
          sheets.set(0)
          var cid = bench.interrupted(error)
          val texts = bench.step(cid, first, voice, listOf(duration)).toMutableList()
          if (bench.timer.runs.get() > bench.yeses.get()) wrong += "$label: dopo il primo passo ${bench.timer.runs} volte con ${bench.yeses} sì"
          if (copied) cid = (bench.h.conversations.copyBranch(cid, bench.h.conversations.observeMessages(cid).first().last().id, 10_000) as CopyResult.Copied).conversationId
          for (how in listOf(second, How.CONTINUE)) {
            texts += bench.step(cid, how, voice, listOf(SAME, OTHER, "9 minuti"))
            if (bench.timer.runs.get() > bench.yeses.get()) wrong += "$label, poi $how: ${bench.timer.runs} volte con ${bench.yeses} sì"
          }
          // Ogni si' fa partire la sua azione, e ognuna delle altre e' stata detta.
          if (bench.timer.runs.get() < bench.yeses.get()) wrong += "$label: ${bench.yeses} sì, ma e' partito solo ${bench.timer.runs} volte"
          if (texts.size != 7 || !texts.all(::said)) wrong += "$label: non detto ${texts.filterNot(::said)} (${texts.size})"
          if (voice && sheets.get() != 0) wrong += "$label: un foglio a voce"
          cases++
        }
    }
    bench.h.settle()
    assertEquals(2 * 2 * 6 * 2 * 2 * 3 + 6 * 2 * 2 * 3, cases)
    assertTrue("${wrong.size} casi su $cases:\n${wrong.joinToString("\n")}", wrong.isEmpty())
  }

  private companion object {
    const val STARTED = "esito inventato"
    const val SAME = "10 minuti"
    const val OTHER = "5 minuti"
    val SAID = listOf("non partita", "gia' inviata", "gia' partita", "Non è partito")
  }
}
