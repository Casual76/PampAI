package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.net.AiError
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · La strada effimera (§ B.1): con un testo sentinella riconoscibile nella domanda e nella risposta,
 * dopo una domanda riuscita, fallita, annullata e interrotta (tempo scaduto), nel database **su file** (WAL compreso)
 * e in tutti i file dell'app non resta **nessuna** occorrenza: niente conversazioni, messaggi, passaggi, ricordi,
 * consumi col testo, diagnostica o file temporanei. L'unica cosa che il protocollo 3 salva e' la voce di
 * `AiAssistHistoryEntry`, e la salva l'ospite (non l'esecutore): qui non c'e'.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistEphemeralTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val sentinel = "SENTINELLA-4A1-QZX"

  private fun occurrences(root: File, needle: ByteArray): List<String> = root.walkTopDown()
    .filter { it.isFile }
    .filter { file -> file.readBytes().let { bytes -> indexOf(bytes, needle) >= 0 } }
    .map { it.absolutePath }
    .toList()

  private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
    outer@ for (i in 0..haystack.size - needle.size) {
      for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
      return i
    }
    return -1
  }

  private fun scenario(history: String?) = runBlocking {
    val name = "assist-effimera-${System.nanoTime()}.db"
    val db = Room.databaseBuilder(context, PampaiDatabase::class.java, name).build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val kit = ExecutorKit(context, db, scope)
      val question = "Domanda con $sentinel dentro"
      // 1. riuscita: la risposta ripete la sentinella.
      kit.model.stream = { listOf(FakeModel.text("Risposta con $sentinel"), FakeModel.finish()) }
      kit.executor.execute(assistCall(text = question, history = history), RecordingSink())
      // 2. fallita: anche la frase del fornitore contiene la sentinella.
      kit.model.stream = { throw AiError.Server(500, "errore che ripete $sentinel") }
      try { kit.executor.execute(assistCall(text = question, history = history), RecordingSink()) } catch (_: AiAssistException) { }
      // 3. annullata a meta'.
      kit.model.stream = { listOf(FakeModel.text("Parziale $sentinel")) }
      kit.model.onStream = { awaitCancellation() }
      val job = launch(Dispatchers.Default) { kit.executor.execute(assistCall(text = question, history = history), RecordingSink()) }
      withTimeout(10_000) { while (kit.model.requests.size < 3) yield() }
      job.cancelAndJoin()
      // 4. interrotta: il tempo scade mentre lavora.
      try {
        withTimeout(500) { kit.executor.execute(assistCall(text = question, history = history, tools = AiAssistRequest.ToolsNone), RecordingSink()) }
      } catch (_: TimeoutCancellationException) { }
      delay(500)
      kit.harness.awaitAfterTurn()

      val q = "%$sentinel%"
      val readable = db.openHelper.readableDatabase
      listOf(
        "SELECT COUNT(*) FROM conversations",
        "SELECT COUNT(*) FROM messages",
        "SELECT COUNT(*) FROM runs",
        "SELECT COUNT(*) FROM memories",
        "SELECT COUNT(*) FROM assist_history",
        "SELECT COUNT(*) FROM usage_events WHERE error LIKE '$q' OR model LIKE '$q'",
      ).forEach { sql ->
        readable.query(sql).use { c -> c.moveToFirst(); assertEquals(sql, 0, c.getInt(0)) }
      }
      if (history == AiAssistRequest.HistoryNone) {
        readable.query("SELECT COUNT(*) FROM usage_events").use { c -> c.moveToFirst(); assertEquals("con history none neanche i consumi", 0, c.getInt(0)) }
      }
    } finally {
      scope.cancel()
      db.close()
    }
    // Il database chiuso (WAL compreso), le preferenze, i file, la cache: nessuna traccia.
    val found = occurrences(context.dataDir, sentinel.toByteArray(Charsets.UTF_8)) +
      occurrences(context.dataDir, sentinel.toByteArray(Charsets.UTF_16LE))
    assertTrue("la sentinella e' rimasta in: $found", found.isEmpty())
    context.deleteDatabase(name)
  }

  @Test
  fun normalAskLeavesNoTrace() {
    scenario(history = null)
  }

  @Test
  fun historyNoneLeavesNoTrace() {
    scenario(history = AiAssistRequest.HistoryNone)
  }
}
