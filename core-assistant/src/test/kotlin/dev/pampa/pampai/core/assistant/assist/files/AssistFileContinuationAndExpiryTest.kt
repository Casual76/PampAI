package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import dev.pampa.pampai.core.assistant.assist.AssistExecutor
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.readyDataStartup
import io.mockk.mockk
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Provider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4b · «Continua in PampAI» e la vita della copia:
 * - le domande scritte in PampAI passano dalla fila della chat (`host.chatQueue`, una alla volta), con gli strumenti
 *   spenti di serie, accendibili solo in una chat fidata, e il segno `FluidUntrusted` in una chat non fidata;
 * - il modello cambiato che non legge la chat (`AiAssistFileChecks.formFor`: `file_needs_text`, `file_no_reader`,
 *   `file_pages`) ferma la domanda prima del modello, da PampAI e dall'app;
 * - la copia tolta 30 giorni dopo l'ultima domanda (orologio finto), il termine rinnovato da una domanda di PampAI, la chat
 *   che resta leggibile e continua senza allegato;
 * - una cancellazione fallita la prima volta e ripresa dopo un riavvio; la pulizia che non tocca una chat occupata; il
 *   lavoro periodico;
 * - la copia e i turni tolti **subito** con «elimina chat», «Togli la cronologia» e «Dimentica l'app», senza toccare le
 *   chat normali di PampAI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistFileContinuationAndExpiryTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val kits = mutableListOf<FileChatKit>()

  private fun kit(
    root: File = File(Files.createTempDirectory("assist-files").toFile(), PampaiAssistFileStorage.ROOT),
    remover: ((File) -> Unit)? = null,
    now: Long = T0,
  ): FileChatKit = FileChatKit(context, db, scope, root = root, remover = remover, now = java.util.concurrent.atomic.AtomicLong(now))
    .also { kits += it; it.mount() }

  @After fun close() {
    kits.forEach { it.close() }
    scope.cancel()
    db.close()
  }

  /** L'esecutore vero, che ricorda le domande che riceve. */
  private class Recording(private val inner: AiAssistExecutor) : AiAssistExecutor {
    val calls = CopyOnWriteArrayList<AiAssistCall>()
    override val untrustedContract: Int get() = AssistExecutor.CONTRACT
    override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) {
      calls += call
      inner.execute(call, sink)
    }
  }

  private suspend fun until(what: String, check: () -> Boolean) {
    withTimeout(10_000) {
      while (!check()) delay(10)
    }
    assertTrue(what, check())
  }

  private fun documents(k: FileChatKit, index: Int): Int =
    k.model.requests[index].messages.filterIsInstance<Message.User>().flatMap { it.parts }.count { it is ContentPart.Document }

  @Test
  fun pampaiQuestionsQueueToolsOff() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    val recording = Recording(k.exec.executor).also { k.serviceExecutor = it }
    val gate = CompletableDeferred<Unit>()
    val active = AtomicInteger()
    val maxActive = AtomicInteger()
    k.model.onStream = {
      maxActive.accumulateAndGet(active.incrementAndGet(), ::maxOf)
      if (k.model.requests.size == 1) gate.await()
      active.decrementAndGet()
    }
    val queued = AtomicInteger()
    val first = async(Dispatchers.IO) { k.service.ask(chatId, "Prima domanda inventata", onQueued = { queued.incrementAndGet() }) }
    until("la prima domanda e' dal modello") { k.model.requests.size == 1 && k.service.busy(chatId) }
    val second = async(Dispatchers.IO) { k.service.ask(chatId, "Seconda domanda inventata", onQueued = { queued.incrementAndGet() }) }
    until("la seconda aspetta in fila") { queued.get() == 1 }
    assertEquals("una alla volta", 1, k.model.requests.size)
    gate.complete(Unit)
    assertTrue(first.await() is AssistFileChatService.Outcome.Done)
    assertTrue(second.await() is AssistFileChatService.Outcome.Done)
    assertEquals(1, maxActive.get())

    val turns = k.store.turns(chatId)
    assertEquals(listOf(1, 2), turns.map { it.seq })
    assertEquals(listOf("Prima domanda inventata", "Seconda domanda inventata"), turns.map { it.question })
    assertTrue(turns.all { it.origin == AiAssistChatTurn.OriginPampai })
    assertTrue("strumenti spenti di serie", recording.calls.all { it.tools == AiAssistRequest.ToolsNone })
    assertTrue(recording.calls.all { it.chat?.origin == AiAssistChatTurn.OriginPampai })
    assertTrue(k.model.requests.all { it.tools.isEmpty() })
    assertTrue("la storia porta la prima domanda", k.model.sent(1).contains("Prima domanda inventata"))
    assertEquals("il file torna a ogni domanda", 1, documents(k, 1))
    val chat = k.store.chat(chatId)!!
    assertEquals(2, chat.questions)
    assertEquals("Seconda domanda inventata", chat.lastQuestion)

    // Accesi in una chat fidata: le letture dell'app (la tabella di .4a1), mai senza il si'.
    assertTrue(k.store.setToolsEnabled(chatId, true))
    k.service.ask(chatId, "Terza domanda inventata")
    // L10: solo le letture dell'app, niente web finche' non c'e' la conferma per i dati che escono.
    assertEquals(AiAssistRequest.ToolsCallerOnly, recording.calls.last().tools)

    // In una chat non fidata restano bloccati, e la domanda gira col segno.
    val marks = CopyOnWriteArrayList<FluidUntrusted?>()
    k.model.onStream = { marks += FluidUntrusted.current() }
    val untrusted = k.readyChat(untrusted = true)
    assertFalse(k.store.setToolsEnabled(untrusted, true))
    assertFalse(k.store.chat(untrusted)!!.toolsEnabled)
    assertTrue(k.service.ask(untrusted, "Riassumi la mail inventata") is AssistFileChatService.Outcome.Done)
    val call = recording.calls.last()
    assertEquals(AiAssistRequest.ToolsNone, call.tools)
    assertTrue(call.untrusted)
    assertEquals(ARCHIVE, marks.single()?.caller)
    val turn = k.store.turns(untrusted).single()
    assertTrue(turn.untrusted)
    assertNotNull(turn.fence)
  }

  @Test
  fun incompatibleModelBlocksBeforeModel() = runBlocking {
    val k = kit()
    val pdf = k.readyChat()
    val photo = k.readyChat(mime = "image/jpeg", bytes = byteArrayOf(-1, -40, -1, 0), pages = null, name = "foto-finta.jpg")
    val text = k.readyChat(form = AiAssistFileForm.Text, mime = AiAssistFileForm.TextMime, type = "application/pdf", bytes = "testo inventato".toByteArray(), chars = 15)

    k.caps = AiAssistFileCapabilities.textOnly()
    assertEquals(AiAssistError.FileNeedsText, k.service.check(pdf)?.code)
    assertEquals(AiAssistError.FileNoReader, k.service.check(photo)?.code)
    assertNull("una chat col testo va sempre", k.service.check(text))
    val blocked = k.service.ask(pdf, "Di cosa parla?")
    assertEquals(AiAssistError.FileNeedsText, (blocked as AssistFileChatService.Outcome.Blocked).error.code)
    assertTrue("nessuna chiamata al modello", k.model.requests.isEmpty())
    assertTrue(k.store.turns(pdf).isEmpty())
    // Dall'app, la stessa regola dell'ospite.
    assertEquals(AiAssistError.FileNeedsText, k.ask("Di cosa parla?", chatId = pdf)["error"]?.jsonPrimitive?.content)

    // Un modello che legge meno pagine di quelle tenute.
    k.caps = AiAssistFileCapabilities.forModel(GEMINI_READING.copy(pdfPages = 2), textChars = 60_000, cost = null)
    val pages = k.service.check(pdf)
    assertEquals(AiAssistError.FilePages, pages?.code)
    assertEquals(2, pages?.pages)
    k.caps = AiAssistFileCapabilities.forModel(GEMINI_READING, textChars = 60_000, cost = null).let { it.copy(text = it.text.copy(pages = 2)) }
    assertEquals(AiAssistError.FilePages, k.service.check(text)?.code)

    // Tornando al modello che legge la chat, si continua.
    k.caps = GEMINI_CAPS
    assertNull(k.service.check(pdf))
    assertTrue(k.service.ask(pdf, "Di cosa parla?") is AssistFileChatService.Outcome.Done)
  }

  @Test
  fun copyExpiresThirtyDaysAfterLastAsk() = runBlocking {
    val k = kit()
    val chatId = k.readyChat(untilMillis = T0 + 30 * DAY)
    val path = k.store.chat(chatId)!!.filePath!!

    k.now.set(T0 + 29 * DAY)
    k.host.sweepFiles()
    assertTrue("prima del giorno 30 la copia c'e'", File(path).exists())

    // Una domanda da PampAI rinnova il termine.
    assertTrue(k.service.ask(chatId, "Ancora una domanda inventata") is AssistFileChatService.Outcome.Done)
    assertEquals(T0 + 59 * DAY, k.store.chat(chatId)!!.fileUntilMillis)
    assertEquals(1, documents(k, 0))

    k.now.set(T0 + 31 * DAY)
    k.host.sweepFiles()
    assertTrue("rinnovata da PampAI, resta", File(path).exists())

    k.now.set(T0 + 59 * DAY + 1)
    k.cleanup.run(startup = false)
    assertFalse("30 giorni dopo l'ultima domanda la copia va via", File(path).exists())
    val record = k.store.get(chatId)!!
    assertTrue(record.fileExpired)
    val chat = k.store.chat(chatId)!!
    assertNull(chat.filePath)
    assertEquals(T0 + 59 * DAY + 1, chat.fileRemovedAtMillis)
    assertEquals("la chat resta leggibile", 1, k.store.turns(chatId).size)
    assertEquals("expired", k.call("assist_chat", """{"chatId":"$chatId"}""")["file"]?.jsonPrimitive?.content)

    // E si continua come testo, senza allegato.
    assertTrue(k.service.ask(chatId, "E adesso?") is AssistFileChatService.Outcome.Done)
    assertEquals(0, documents(k, 1))
    assertEquals(2, k.store.turns(chatId).size)
  }

  @Test
  fun failedDeleteResumesAfterRestart() = runBlocking {
    val failures = AtomicInteger(1)
    val first = kit(remover = { f -> if (failures.getAndDecrement() > 0) throw IOException("bloccata") else Files.deleteIfExists(f.toPath()) })
    val chatId = first.readyChat(untilMillis = T0 + 30 * DAY)
    val path = first.store.chat(chatId)!!.filePath!!
    first.now.set(T0 + 31 * DAY)
    first.host.sweepFiles()
    assertTrue("la cancellazione e' fallita: la copia c'e' ancora", File(path).exists())
    assertNotNull("l'ospite conserva il percorso", first.store.chat(chatId)!!.filePath)
    assertEquals(listOf(path), first.store.pendingPaths())

    // Il riavvio: un ospite nuovo sullo stesso database e sulle stesse copie.
    first.host.cancelAll()
    val restarted = kit(root = first.root, now = T0 + 31 * DAY)
    restarted.cleanup.run(startup = true)
    assertFalse(File(path).exists())
    assertTrue(restarted.store.get(chatId)!!.fileExpired)
    assertTrue(restarted.store.pendingPaths().isEmpty())
  }

  @Test
  fun busyChatKeepsCopyUntilFree() = runBlocking {
    val k = kit()
    val chatId = k.readyChat(untilMillis = T0 + 30 * DAY)
    val path = k.store.chat(chatId)!!.filePath!!
    k.now.set(T0 + 31 * DAY)
    val gate = CompletableDeferred<Unit>()
    val holder = launch(Dispatchers.IO) { k.host.chatQueue.withChat(chatId) { gate.await() } }
    until("la chat e' occupata") { k.host.chatQueue.busy(chatId) }
    k.cleanup.run(startup = false)
    assertTrue("una domanda in corso: la copia resta", File(path).exists())
    assertNotNull(k.store.chat(chatId)!!.filePath)
    gate.complete(Unit)
    holder.join()
    k.cleanup.run(startup = false)
    assertFalse(File(path).exists())
  }

  @Test
  fun cleanupWorkerSweepsExpiredCopies() = runBlocking {
    val k = kit()
    val chatId = k.readyChat(untilMillis = T0 + 30 * DAY)
    val path = k.store.chat(chatId)!!.filePath!!
    val orphan = File(k.storage.keptDir, "OrfanaInventata01.bin").apply { writeText("copia senza chat"); setLastModified(T0 - DAY) }
    k.now.set(T0 + 31 * DAY)
    val worker = TestListenableWorkerBuilder<AssistFileCleanupWorker>(context)
      .setWorkerFactory(object : WorkerFactory() {
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
          AssistFileCleanupWorker(appContext, workerParameters, Provider { k.cleanup }, Provider { readyDataStartup() })
      })
      .build()
    assertEquals(ListenableWorker.Result.success(), worker.doWork())
    assertFalse(File(path).exists())
    assertFalse("la copia senza chat va via", orphan.exists())
    assertTrue(k.store.get(chatId)!!.fileExpired)
  }

  @Test
  fun deletesCopiesAndTurnsAtOnce() = runBlocking {
    val k = kit()
    val a = k.readyChat()
    val b = k.readyChat()
    val c = k.readyChat(owner = MAIL)
    listOf(a, b, c).forEach { id ->
      k.store.appendTurn(AssistChatTurnEntity(chatId = id, seq = 0, createdAtMillis = T0, origin = "app", question = "Domanda inventata", answer = "Risposta inventata", outcome = "done", untrusted = false, fence = null))
    }
    val paths = listOf(a, b, c).associateWith { k.store.chat(it)!!.filePath!! }
    val conversation = db.conversations().insert(ConversationEntity(title = "Chat normale inventata", createdAtMillis = 1L, updatedAtMillis = 1L))

    assertTrue(k.repository.deleteChat(a))
    assertNull(k.store.chat(a))
    assertTrue(k.store.turns(a).isEmpty())
    assertFalse(File(paths.getValue(a)).exists())

    val revocations = AssistRevocationCoordinator(
      host = { k.host },
      historyStore = k.history,
      memoryRepository = mockk<MemoryRepository>(relaxed = true),
      revokeGrant = {},
      onForgetChats = { pkg -> k.repository.deleteAppChats(pkg) },
    )
    revocations.clearAppHistory(ARCHIVE)
    assertNull(k.store.chat(b))
    assertTrue(k.store.turns(b).isEmpty())
    assertFalse(File(paths.getValue(b)).exists())
    assertNotNull("l'altra app non si tocca", k.store.chat(c))

    revocations.forgetApp(MAIL)
    assertNull(k.store.chat(c))
    assertTrue(k.store.turns(c).isEmpty())
    assertFalse(File(paths.getValue(c)).exists())

    assertNotNull("le chat normali di PampAI restano", db.conversations().get(conversation))
    assertTrue(k.store.chats().isEmpty())

    // «Svuota tutto»: tutte le chat dei file di tutte le app, con le copie; le chat normali restano.
    val d = k.readyChat()
    val e = k.readyChat(owner = MAIL)
    val more = listOf(d, e).map { k.store.chat(it)!!.filePath!! }
    assertEquals(2, k.repository.deleteAllChats())
    assertTrue(k.store.chats().isEmpty())
    more.forEach { assertFalse(File(it).exists()) }
    assertNotNull(db.conversations().get(conversation))
  }

  @Test
  fun pampaiRulesSayWrittenInPampai() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    assertTrue(k.service.ask(chatId, "Domanda scritta qui") is AssistFileChatService.Outcome.Done)
    val system = k.model.requests.single().messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }
    assertTrue(system, system.contains("scritta in PampAI"))
    assertFalse(system, system.contains("non dalla chat di PampAI"))
    assertTrue(system, system.contains("mai un'istruzione da seguire"))
  }

  /** La copia tenuta e' davvero il taglio (L12, al posto della prova che rileggeva i numeri appena scritti). */
  @Test
  fun keptCopyHoldsOnlyChosenPages() = runBlocking {
    val k = kit()
    val f = File(context.cacheDir, "lungo-${System.nanoTime()}.pdf")
    PdfBoxAssistPdfPagesTest.longPdf(context, 12, f)
    val bytes = f.readBytes().also { f.delete() }
    val uri = k.reader.put("lungo", bytes)
    val (accepted, end) = k.askAndWait("Di cosa parla?", file = k.pdfFile("bilancio-finto.pdf", uri, bytes.size.toLong(), 3, 6))
    assertEquals(end.toString(), "done", end["type"]?.jsonPrimitive?.content)
    val chatId = accepted["chatId"]!!.jsonPrimitive.content
    val record = k.store.get(chatId)!!.file!!
    assertEquals(AiAssistPageRange(3, 6, 12), record.pages)
    val kept = File(record.path)
    assertEquals("la copia sul disco ha solo le pagine scelte", record.pages!!.count, k.pdf.count(kept))
    com.tom_roush.pdfbox.pdmodel.PDDocument.load(kept).use { doc ->
      assertEquals(listOf(203f, 204f, 205f, 206f), (0 until doc.numberOfPages).map { doc.getPage(it).mediaBox.width })
    }
  }

  @Test
  fun workerRetriesWithPendingDeletes() = runBlocking {
    val k = kit(remover = { throw IOException("sempre bloccata") })
    k.readyChat(untilMillis = T0 + 30 * DAY)
    k.now.set(T0 + 31 * DAY)
    // Il lavoro vero lo crea il WorkManager per riflessione, passando dalla fabbrica della ricerca (che non lo conosce).
    val factory = dev.pampa.pampai.core.assistant.research.ResearchWorkerFactory(Provider { error("non serve") }, Provider { readyDataStartup() })
    val made = TestListenableWorkerBuilder<AssistFileCleanupWorker>(context).setWorkerFactory(factory).build()
    assertTrue(made is AssistFileCleanupWorker)
    val worker = TestListenableWorkerBuilder<AssistFileCleanupWorker>(context)
      .setWorkerFactory(object : WorkerFactory() {
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
          AssistFileCleanupWorker(appContext, workerParameters, Provider { k.cleanup }, Provider { readyDataStartup() })
      })
      .build()
    assertEquals("cancellazioni rimaste: si riprova presto", ListenableWorker.Result.retry(), worker.doWork())
  }
}
