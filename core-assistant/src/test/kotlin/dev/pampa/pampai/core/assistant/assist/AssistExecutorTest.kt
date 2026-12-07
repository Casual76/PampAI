package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.Exchange
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.tools.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · L'esecutore delle domande delle altre app (§ B e § D del brief), col fornitore finto: la superficie
 * ASSIST, gli eventi sul sink (mai `status`), il turno incorniciato una volta sola dall'engine, gli errori come codici
 * (il 429 e' `limit_reached`), l'annullamento che si ferma subito, niente spesa incerta ripetuta, niente storia fra due
 * domande, e il contratto delle domande non fidate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistExecutorTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @After fun close() {
    scope.cancel()
    db.close()
  }

  private fun kit(apps: TwoApps = TwoApps()) = ExecutorKit(context, db, scope, apps)

  private suspend fun refusal(block: suspend () -> Unit): AiAssistError {
    try {
      block()
    } catch (e: AiAssistException) {
      return e.error
    }
    fail("doveva finire con un codice")
    error("irraggiungibile")
  }

  @Test
  fun answerStreamsThinkingToolText() = runBlocking {
    val kit = kit()
    kit.model.stream = FakeModel.callThenAnswer(CALLER_READ, "Domani sole a Pisa.")
    val sink = RecordingSink()
    kit.executor.execute(assistCall(), sink)
    assertEquals("Domani sole a Pisa.", sink.text)
    assertTrue(sink.events.toString(), "thinking" in sink.events)
    assertTrue(sink.events.toString(), "tool:$CALLER_READ:$CALLER:Meteo di prova" in sink.events)
    assertFalse("mai il deprecato status", "status" in sink.events)
    assertFalse("nessuna ricevuta senza azioni", "receipt" in sink.events)
    assertEquals(listOf(CALLER_READ.removePrefix("meteo_")), kit.apps.callerBridge.runs.map { it.first })
  }

  @Test
  fun contextIsAssistSurface() = runBlocking {
    val kit = kit()
    kit.model.stream = FakeModel.callThenAnswer(CALLER_READ, "Fatto.")
    kit.executor.execute(assistCall(), RecordingSink())
    val ctx = kit.apps.callerHost.seen.first()
    assertEquals(Surface.ASSIST, ctx.surface)
    assertTrue(ctx.fromExternalApp)
    assertTrue(ctx.temporary)
    assertFalse("nessuna azione in .4a1", ctx.actionsEnabled)
    assertFalse(ctx.untrustedInput)
    assertNull("niente schermo (PA-21)", ctx.screen)
    assertFalse(ctx.locked)
  }

  @Test
  fun untrustedMarksToolContext() = runBlocking {
    val kit = kit()
    kit.model.stream = FakeModel.callThenAnswer(CALLER_READ, "Fatto.")
    kit.executor.execute(assistCall(untrusted = true, tools = AiAssistRequest.ToolsCallerOnly), RecordingSink())
    assertTrue(kit.apps.callerHost.seen.first().untrustedInput)
  }

  @Test
  fun noPersonalMemoryInPrompt() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Il colore preferito e' il verde-sentinella-42", createdAtMillis = 1L, sourceConversationId = null))
    val kit = kit()
    kit.executor.execute(assistCall(), RecordingSink())
    assertFalse(kit.model.sent(0).contains("verde-sentinella-42"))
  }

  @Test
  fun turnFramedOnceByEngine() = runBlocking {
    val kit = kit()
    val page = AiAssistPage("Previsioni di Pisa", listOf("Domani: 24 gradi"))
    val task = AiAssistTask.answer("Mi serve l'ombrello?")
    val prompt = AiAssistWriting.promptV3(task, page, untrusted = false)
    kit.executor.execute(assistCall(text = task.text, page = page, prompt = prompt), RecordingSink())
    val request = kit.model.requests.first()
    val users = request.messages.filterIsInstance<Message.User>().map { it.text }
    assertTrue("la domanda e' il turno dell'engine, com'e': $users", users.any { it.startsWith(prompt.user) })
    // La pagina e' incorniciata una volta sola, nel messaggio della domanda; le regole dell'engine nel sistema nominano il
    // segno, ma PampAI non aggiunge nessun'altra cornice (ne' nella domanda ne' nel sistema).
    val tag = Regex("<page-${prompt.fence}>")
    assertEquals("una cornice sola nella domanda", 1, tag.findAll(users.joinToString("\n")).count())
    val all = kit.model.sent(0)
    val engine = tag.findAll(prompt.system + "\n" + prompt.user).count()
    assertEquals("nessuna cornice in piu' di quelle dell'engine", engine, tag.findAll(all).count())
    val system = request.messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }
    assertTrue("le regole della pagina dell'engine nel sistema", system.contains(prompt.system!!))
  }

  @Test
  fun rateLimitIsLimitReached() = runBlocking {
    val kit = kit()
    kit.model.stream = { throw AiError.RateLimited(retryAfterSec = 30.0, rateLimit = RateLimitInfo.EMPTY, message = "troppe richieste") }
    val error = refusal { kit.executor.execute(assistCall(), RecordingSink()) }
    assertEquals(AiAssistError.LimitReached, error.code)
    assertEquals("nessuna attesa ne' riprova", 1, kit.model.requests.size)
  }

  @Test
  fun failureHidesRawMessage() = runBlocking {
    val kit = kit()
    kit.model.stream = { throw AiError.Server(500, "segreto-del-fornitore") }
    val error = refusal { kit.executor.execute(assistCall(), RecordingSink()) }
    assertEquals(AiAssistError.Failed, error.code)
    assertFalse(error.toString().contains("segreto-del-fornitore"))
    kotlinx.coroutines.delay(300)
    val rows = db.usageEvents().observeSince(0L).first()
    assertTrue(rows.isNotEmpty())
    rows.forEach { row ->
      assertNull("nessuna conversazione", row.conversationId)
      assertFalse("solo un codice, niente frase del fornitore", row.error.orEmpty().contains("segreto"))
    }
  }

  @Test
  fun brokenStreamIsNotRetried() = runBlocking {
    val kit = kit(TwoApps())
    // Il primo pezzo arriva, poi la rete cade: la spesa e' incerta e non si ripete da sola.
    kit.model.stream = { listOf(FakeModel.text("Domani ")) }
    kit.model.failAfter = { AiError.Network("rete giu' a meta'") }
    val error = refusal { kit.executor.execute(assistCall(tools = AiAssistRequest.ToolsNone), RecordingSink()) }
    assertEquals(AiAssistError.Failed, error.code)
    assertEquals(1, kit.model.requests.size)
    assertEquals("nessuna richiesta intera di riserva", 0, kit.model.completes.get())
  }

  @Test
  fun cancelStopsAtOnce() = runBlocking {
    val kit = kit()
    kit.model.onStream = { awaitCancellation() }
    val job = launch(Dispatchers.Default) { kit.executor.execute(assistCall(), RecordingSink()) }
    withTimeout(10_000) { while (kit.model.requests.isEmpty()) yield() }
    withTimeout(5_000) { job.cancelAndJoin() }
    assertTrue(job.isCancelled)
    assertEquals(1, kit.model.requests.size)
    assertEquals(0, kit.model.completes.get())
  }

  @Test
  fun historyNoneWritesNoUsage() = runBlocking {
    val kit = kit()
    kit.executor.execute(assistCall(history = AiAssistRequest.HistoryNone), RecordingSink())
    kit.model.stream = { throw AiError.Server(500, "errore") }
    refusal { kit.executor.execute(assistCall(history = AiAssistRequest.HistoryNone), RecordingSink()) }
    // Le scritture dei consumi vanno in coda su IO: si lascia loro il tempo di arrivare, se ci fossero.
    kotlinx.coroutines.delay(300)
    assertEquals(0, db.usageEvents().observeSince(0L).first().size)
  }

  @Test
  fun freshConversationEachCall() = runBlocking {
    val kit = kit()
    kit.executor.execute(assistCall(text = "Prima domanda sul vento"), RecordingSink())
    kit.executor.execute(assistCall(text = "Seconda domanda sul mare"), RecordingSink())
    assertTrue(kit.model.sent(1).contains("Seconda domanda sul mare"))
    assertFalse("nessuna storia fra due domande", kit.model.sent(1).contains("Prima domanda sul vento"))
  }

  @Test
  fun toolImagesNeverReachModel() = runBlocking {
    val image = RemotePart(RemotePart.KIND_IMAGE, "content://prova/foto", "image/png", "foto.png")
    val kit = kit(TwoApps(callerBridge = FakeBridge("radar di prova", listOf(image))))
    kit.model.stream = FakeModel.callThenAnswer(CALLER_READ, "Ecco il radar.")
    kit.executor.execute(assistCall(), RecordingSink())
    assertTrue(kit.model.requests.size >= 2)
    kit.model.requests.forEach { request ->
      val parts = request.messages.filterIsInstance<Message.User>().flatMap { it.parts }
      assertTrue("niente immagini degli strumenti verso il modello", parts.none { it is ContentPart.Image })
    }
  }

  @Test
  fun declaresUntrustedContract() {
    assertEquals(Wire.UNTRUSTED_CONTRACT, kit().executor.untrustedContract)
  }

  @Test
  fun neverTouchesChatRuntime() {
    val forbidden = setOf(AssistantRuntime::class.java, AssistantEngine::class.java, ConversationsRepository::class.java)
    AssistExecutor::class.java.declaredConstructors.forEach { constructor ->
      constructor.parameterTypes.forEach { type -> assertFalse("${type.simpleName} nell'esecutore", type in forbidden) }
    }
    AssistExecutor::class.java.declaredFields.forEach { field -> assertFalse(field.name, field.type in forbidden) }
  }

  @Test
  fun exchangeFenceRestored() {
    val fenced = Exchange("<request-abc123>ciao</request-abc123>", "risposta", emptyList(), ProviderId.GROQ, 1L,
      messages = listOf(Message.User("<request-abc123>ciao</request-abc123>")), fence = "abc123")
    assertEquals("abc123", AssistExchanges.restore(fenced, untrusted = true).fence)
    assertEquals(fenced.messages, AssistExchanges.restore(fenced, untrusted = true).messages)
    val bare = fenced.copy(fence = null)
    val restored = AssistExchanges.restore(bare, untrusted = true)
    assertTrue("senza sigillo i messaggi grezzi non tornano", restored.messages.isEmpty())
    assertFalse("senza sigillo la domanda grezza non torna", restored.question.contains("ciao"))
    assertEquals("la risposta resta", "risposta", restored.answer)
    assertEquals(bare, AssistExchanges.restore(bare, untrusted = false))
  }

  @Test
  fun appsRunInParallel() = runBlocking {
    val kit = kit()
    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    kit.model.onStream = { gate.await() }
    val first = async(Dispatchers.Default) { RecordingSink().also { kit.executor.execute(assistCall(text = "Prima app"), it) } }
    val second = async(Dispatchers.Default) { RecordingSink().also { kit.executor.execute(assistCall(text = "Seconda app"), it) } }
    withTimeout(10_000) { while (kit.model.requests.size < 2) yield() }
    gate.complete(Unit)
    assertEquals("Risposta di prova.", first.await().text)
    assertEquals("Risposta di prova.", second.await().text)
  }
}
