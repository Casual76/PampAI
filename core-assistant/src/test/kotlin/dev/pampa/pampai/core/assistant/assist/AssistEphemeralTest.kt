package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · La strada effimera (§ B.1, C4) attraverso il trasporto vero: un fornitore OpenAI-compatibile vero su
 * un server HTTP locale, lo **stesso** [RuntimeBudgetCoordinator] della chat su un database Room **su file in WAL**.
 * Tre sentinelle riconoscibili, nella domanda, in una riga della pagina e nella risposta del fornitore (anche nel corpo di
 * un errore e in un pezzo interrotto). Dopo una domanda riuscita, fallita, annullata e scaduta, nel database, nel `-wal`,
 * nel `-shm` e in tutti i file dell'app non ce n'e' traccia, **sia con Room aperto sia dopo averlo chiuso**: niente
 * conversazioni, messaggi, passaggi, ricordi, registro «Dalle app» (lo scrive l'ospite, qui non c'e'), consumi col testo,
 * diagnostica o file temporanei. Restano solo i numeri della spesa (`aria_attempts`), che servono al tetto condiviso.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistEphemeralTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val question = "SENTINELLA-DOMANDA-4A1"
  private val pageLine = "SENTINELLA-PAGINA-4A1"
  private val answer = "SENTINELLA-RISPOSTA-4A1"
  private val sentinels = listOf(question, pageLine, answer)

  private fun occurrences(root: File): List<String> = root.walkTopDown().filter { it.isFile }.mapNotNull { file ->
    val bytes = file.readBytes()
    sentinels.firstOrNull { s ->
      indexOf(bytes, s.toByteArray(Charsets.UTF_8)) >= 0 || indexOf(bytes, s.toByteArray(Charsets.UTF_16LE)) >= 0
    }?.let { "${file.absolutePath}: $it" }
  }.toList()

  private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
    outer@ for (i in 0..haystack.size - needle.size) {
      for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
      return i
    }
    return -1
  }

  private enum class Mode { OK, ERROR, HOLD_AFTER_PIECE, HOLD }

  private fun scenario(history: String?) = runBlocking {
    val name = "assist-effimera-${System.nanoTime()}.db"
    val db = Room.databaseBuilder(context, PampaiDatabase::class.java, name)
      .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
      .build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val server = TinyHttpServer()
    val release = CountDownLatch(1)
    val calls = AtomicInteger()
    val modeRef = java.util.concurrent.atomic.AtomicReference(Mode.OK)
    server.handle("/chat/completions") { _, r ->
      calls.incrementAndGet()
      when (modeRef.get()) {
        Mode.OK -> {
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Risposta con $answer\"},\"finish_reason\":null}]}\n\n" +
              "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":4,\"total_tokens\":11}}\n\n" +
              "data: [DONE]\n\n",
          )
        }
        Mode.ERROR -> r.reply(500, "{\"error\":{\"message\":\"errore che ripete $answer\"}}")
        Mode.HOLD_AFTER_PIECE -> {
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write("data: {\"choices\":[{\"delta\":{\"content\":\"Parziale $answer\"},\"finish_reason\":null}]}\n\n")
          release.await(30, TimeUnit.SECONDS)
        }
        Mode.HOLD -> release.await(30, TimeUnit.SECONDS)
      }
    }
    val provider = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova") {
      override val id = ProviderId.GROQ
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
    }
    val ready = ReadyProvider(provider, "modello-esatto", "modello-esatto", "modello-esatto")
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val page = AiAssistPage("Titolo della pagina", listOf("Riga con $pageLine"))
    fun call(tools: String = AiAssistRequest.ToolsCaller) = AiAssistTask.answer("Domanda con $question dentro").let { task ->
      assistCall(task = task, page = page, prompt = AiAssistWriting.promptV3(task, page, untrusted = false), history = history, tools = tools)
    }
    try {
      val kit = ExecutorKit(context, db, scope, providers = { listOf(ready) }, budgets = budgets)
      readable(db).query("PRAGMA journal_mode").use { c -> c.moveToFirst(); assertEquals("wal", c.getString(0).lowercase()) }
      // 1. riuscita: la risposta ripete la sentinella.
      modeRef.set(Mode.OK)
      val sink = RecordingSink()
      kit.executor.execute(call(), sink)
      assertTrue(sink.text, sink.text.contains(answer))
      // 2. fallita: anche il corpo dell'errore del fornitore contiene la sentinella.
      modeRef.set(Mode.ERROR)
      try { kit.executor.execute(call(), RecordingSink()) } catch (_: AiAssistException) { }
      // 3. annullata a meta', dopo un pezzo con la sentinella.
      modeRef.set(Mode.HOLD_AFTER_PIECE)
      val job = launch(Dispatchers.Default) { kit.executor.execute(call(), RecordingSink()) }
      withTimeout(15_000) { while (calls.get() < 3) yield() }
      delay(300)
      job.cancelAndJoin()
      // 4. scaduta: il tempo finisce mentre il fornitore tace.
      modeRef.set(Mode.HOLD)
      try {
        withTimeout(3_000) { kit.executor.execute(call(tools = AiAssistRequest.ToolsNone), RecordingSink()) }
      } catch (_: TimeoutCancellationException) { }
      assertEquals("ogni domanda una chiamata sola", 4, calls.get())
      release.countDown()
      delay(500)
      kit.harness.awaitAfterTurn()

      val r = readable(db)
      listOf(
        "SELECT COUNT(*) FROM conversations",
        "SELECT COUNT(*) FROM messages",
        "SELECT COUNT(*) FROM runs",
        "SELECT COUNT(*) FROM memories",
        "SELECT COUNT(*) FROM assist_history",
      ).forEach { sql -> r.query(sql).use { c -> c.moveToFirst(); assertEquals(sql, 0, c.getInt(0)) } }
      sentinels.forEach { s ->
        r.query("SELECT COUNT(*) FROM usage_events WHERE error LIKE '%$s%' OR model LIKE '%$s%'").use { c -> c.moveToFirst(); assertEquals(s, 0, c.getInt(0)) }
      }
      if (history == AiAssistRequest.HistoryNone) {
        r.query("SELECT COUNT(*) FROM usage_events").use { c -> c.moveToFirst(); assertEquals("con history none neanche i consumi", 0, c.getInt(0)) }
      }
      r.query("SELECT COUNT(*) FROM aria_attempts").use { c -> c.moveToFirst(); assertEquals("la spesa resta contata (solo numeri)", 4, c.getInt(0)) }
      // Con Room aperto: il database, il -wal e il -shm come sono adesso, e tutti gli altri file dell'app.
      val wal = context.getDatabasePath("$name-wal")
      assertTrue("il WAL c'e' mentre Room e' aperto", wal.exists())
      val open = occurrences(context.dataDir)
      assertTrue("con Room aperto la sentinella e' in: $open", open.isEmpty())
    } finally {
      release.countDown()
      server.close()
      scope.cancel()
      db.close()
    }
    // Dopo la chiusura (il WAL puo' essere stato riversato nel file principale): ancora nessuna traccia.
    val closed = occurrences(context.dataDir)
    assertTrue("dopo la chiusura la sentinella e' in: $closed", closed.isEmpty())
    context.deleteDatabase(name)
  }

  private fun readable(db: PampaiDatabase) = db.openHelper.readableDatabase

  @Test
  fun normalAskLeavesNoTrace() {
    scenario(history = null)
  }

  @Test
  fun historyNoneLeavesNoTrace() {
    scenario(history = AiAssistRequest.HistoryNone)
  }
}
