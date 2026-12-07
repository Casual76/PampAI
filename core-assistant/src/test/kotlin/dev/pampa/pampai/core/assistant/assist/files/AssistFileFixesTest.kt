package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRedaction
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.pampa.pampai.core.assistant.assist.FakeBridge
import dev.pampa.pampai.core.assistant.assist.FakeModel
import dev.pampa.pampai.core.assistant.assist.appSet
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4b · Correzioni giro 1 (`L2–L10`, prove di `L12`): le corse fra revoche e file in arrivo, il taglio del PDF
 * controllato prima del modello, `last` che non torna indietro ed e' redatto, una sola decisione del modello per domanda,
 * i turni salvati onestamente, le eliminazioni lontano dal filo principale e durevoli, PA-22 sulle letture in tempo reale,
 * i gettoni del file, il termine della copia solo dopo un invio vero, la copia scaduta che non blocca la chat, la pulizia
 * che non lascia righe stantie, gli strumenti accesi senza il web.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistFileFixesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val kits = mutableListOf<FileChatKit>()
  private var server: TinyHttpServer? = null

  private fun kit(
    remover: ((File) -> Unit)? = null,
    providers: (suspend () -> List<ReadyProvider>)? = null,
    budgets: RuntimeBudgetCoordinator? = null,
  ): FileChatKit = FileChatKit(context, db, scope, providers = providers, budgets = budgets, remover = remover, now = AtomicLong(T0))
    .also { kits += it; it.mount() }

  @After fun close() {
    kits.forEach { it.close() }
    server?.close()
    scope.cancel()
    db.close()
  }

  private suspend fun until(what: String, check: suspend () -> Boolean) {
    withTimeout(10_000) {
      while (!check()) delay(10)
    }
    assertTrue(what, check())
  }

  private fun documents(k: FileChatKit, index: Int): Int =
    k.model.requests[index].messages.filterIsInstance<Message.User>().flatMap { it.parts }.count { it is ContentPart.Document }

  private fun pdfBytes(pages: Int): ByteArray {
    val f = File(context.cacheDir, "lungo-${System.nanoTime()}.pdf")
    PdfBoxAssistPdfPagesTest.longPdf(context, pages, f)
    return f.readBytes().also { f.delete() }
  }

  private fun copies(k: FileChatKit): List<File> = k.storage.keptDir.listFiles()?.filter { it.isFile }.orEmpty()

  /** Una domanda nuova dall'app con un file di testo, ferma dentro `keep` finche' la prova non la lascia andare. */
  private fun heldNewChat(k: FileChatKit): Triple<String, String, CountDownLatch> {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    k.beforeKeep = {
      entered.countDown()
      release.await(15, TimeUnit.SECONDS)
    }
    val text = "Nota inventata da leggere."
    val uri = k.reader.put("nota", text.toByteArray())
    val accepted = k.ask("Di cosa parla?", file = k.textFile("nota-finta.txt", uri, text.toByteArray().size.toLong(), type = "text/plain"))
    val chatId = accepted["chatId"]!!.jsonPrimitive.content
    assertTrue("la copia e' ferma dentro keep", entered.await(10, TimeUnit.SECONDS))
    return Triple(chatId, accepted["requestId"]!!.jsonPrimitive.content, release)
  }

  // ── L2 · revoche contro i file in arrivo ─────────────────────────────────────────────────────────────────

  @Test
  fun forgetDuringKeepDropsChatAndCopy() = runBlocking {
    val k = kit()
    val (chatId, _, release) = heldNewChat(k)
    k.revocations.forgetApp(ARCHIVE)
    release.countDown()
    until("la domanda ha lasciato la chat") { !k.host.chatQueue.busy(chatId) }
    assertNull("la chat dimenticata non torna", k.store.chat(chatId))
    assertTrue("nessuna chat dell'app", k.store.chatsOf(ARCHIVE).isEmpty())
    assertTrue("la copia va via subito", copies(k).isEmpty())
    assertTrue("nessuna chiamata al modello", k.model.requests.isEmpty())
  }

  @Test
  fun clearHistoryDuringKeepDropsChat() = runBlocking {
    val k = kit()
    val (chatId, _, release) = heldNewChat(k)
    val clearing = async(Dispatchers.IO) { k.revocations.clearAppHistory(ARCHIVE) }
    until("la cancellazione e' partita") { k.store.acceptedGeneration(ARCHIVE) > 0L }
    release.countDown()
    clearing.await()
    until("la domanda ha lasciato la chat") { !k.host.chatQueue.busy(chatId) }
    assertNull(k.store.chat(chatId))
    assertTrue(copies(k).isEmpty())
    assertTrue("una chat tolta non arriva al modello", k.model.requests.isEmpty())
  }

  @Test
  fun deleteAllDuringKeepDropsChat() = runBlocking {
    val k = kit()
    val (chatId, _, release) = heldNewChat(k)
    val clearing = async(Dispatchers.IO) { k.repository.deleteAllChats() }
    until("«Svuota tutto» e' partito") { k.store.acceptedGeneration(ARCHIVE) > 0L }
    release.countDown()
    clearing.await()
    until("la domanda ha lasciato la chat") { !k.host.chatQueue.busy(chatId) }
    assertNull(k.store.chat(chatId))
    assertTrue(k.store.chats().isEmpty())
    assertTrue(copies(k).isEmpty())
    assertTrue(k.model.requests.isEmpty())
  }

  /** L2/R1: chat ammessa in `AiAssistHost.sessions` ma ferma prima del primo `put(ready=false)` durante «Togli la cronologia». */
  @Test
  fun clearHistoryBeforeFirstPutDropsChat() = runBlocking {
    val k = kit()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    k.store.beforePut = { rec ->
      if (!rec.ready) {
        entered.countDown()
        release.await(15, TimeUnit.SECONDS)
      }
    }
    val text = "Nota inventata pre-put."
    val uri = k.reader.put("preput1", text.toByteArray())
    val asking = async(Dispatchers.IO) {
      k.ask("Di cosa parla?", file = k.textFile("preput1.txt", uri, text.toByteArray().size.toLong(), type = "text/plain"))
    }
    assertTrue("askChat fermo prima del primo put", entered.await(10, TimeUnit.SECONDS))
    assertEquals("sessione gia' ammessa nell'ospite", 1, k.host.inFlight(ARCHIVE))
    assertTrue("nessuna riga ancora in Room", k.store.chatsOf(ARCHIVE).isEmpty())
    // «Togli la cronologia» gira e finisce PRIMA che il primo `put(ready=false)` entri nel monitor.
    k.revocations.clearAppHistory(ARCHIVE)
    release.countDown()
    val accepted = asking.await()
    val chatId = accepted["chatId"]!!.jsonPrimitive.content
    val end = k.events(accepted["requestId"]!!.jsonPrimitive.content).last()
    assertEquals("failed", end["type"]?.jsonPrimitive?.content)
    assertNull("la chat pre-svuotamento non appare", k.store.chat(chatId))
    assertTrue(k.store.chatsOf(ARCHIVE).isEmpty())
    assertTrue(copies(k).isEmpty())
    assertTrue(k.model.requests.isEmpty())
  }

  /** L2/R1: stesso varco pre-primo-`put` durante «Svuota tutto» globale. */
  @Test
  fun deleteAllBeforeFirstPutDropsChat() = runBlocking {
    val k = kit()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    k.store.beforePut = { rec ->
      if (!rec.ready) {
        entered.countDown()
        release.await(15, TimeUnit.SECONDS)
      }
    }
    val text = "Nota inventata globale."
    val uri = k.reader.put("preput2", text.toByteArray())
    val asking = async(Dispatchers.IO) {
      k.ask("Di cosa parla?", file = k.textFile("preput2.txt", uri, text.toByteArray().size.toLong(), type = "text/plain"))
    }
    assertTrue(entered.await(10, TimeUnit.SECONDS))
    assertEquals(1, k.host.inFlight(ARCHIVE))
    k.repository.deleteAllChats()
    release.countDown()
    val accepted = asking.await()
    val chatId = accepted["chatId"]!!.jsonPrimitive.content
    k.events(accepted["requestId"]!!.jsonPrimitive.content)
    assertNull("la chat pre-svuotamento globale non appare", k.store.chat(chatId))
    assertTrue(k.store.chats().isEmpty())
    assertTrue(copies(k).isEmpty())
    assertTrue(k.model.requests.isEmpty())
  }

  /** L2/R1: svuotare un'altra app (MAIL) durante il varco pre-primo-`put` di ARCHIVE non tocca ARCHIVE. */
  @Test
  fun otherAppClearKeepsPendingNewChat() = runBlocking {
    val k = kit()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    k.store.beforePut = { rec ->
      if (!rec.ready) {
        entered.countDown()
        release.await(15, TimeUnit.SECONDS)
      }
    }
    val text = "Nota di Archive intatta."
    val uri = k.reader.put("preput3", text.toByteArray())
    val asking = async(Dispatchers.IO) {
      k.ask("Di cosa parla?", file = k.textFile("preput3.txt", uri, text.toByteArray().size.toLong(), type = "text/plain"))
    }
    assertTrue(entered.await(10, TimeUnit.SECONDS))
    k.revocations.clearAppHistory(MAIL)
    release.countDown()
    val accepted = asking.await()
    val chatId = accepted["chatId"]!!.jsonPrimitive.content
    val end = k.events(accepted["requestId"]!!.jsonPrimitive.content).last()
    assertEquals("done", end["type"]?.jsonPrimitive?.content)
    assertTrue(k.store.chat(chatId)?.ready == true)
    assertEquals(1, k.model.requests.size)
  }

  // ── L3 · il taglio del PDF controllato prima del modello ─────────────────────────────────────────────────

  @Test
  fun uncutPdfIsUnreadableBeforeModel() = runBlocking {
    val k = kit()
    // Seconda linea di difesa nell'esecutore se una riga gia' corrotta in Room avesse 12 pagine invece di 3..6.
    val appChat = k.readyChat(bytes = pdfBytes(12), pages = AiAssistPageRange(3, 6, 12), bypassStoreValidation = true)
    val (_, end) = k.askAndWait("Di cosa parla?", chatId = appChat)
    assertEquals(end.toString(), AiAssistError.FileUnreadable, end["code"]?.jsonPrimitive?.content)
    assertTrue("zero chiamate al modello", k.model.requests.isEmpty())
    assertNull("il PDF intero sparisce subito da Room", k.store.chat(appChat)?.filePath)
    assertTrue("il PDF intero sparisce subito dal disco", copies(k).isEmpty())
    // Percorso PampAI: stessa difesa e pulizia immediata.
    val pampaiChat = k.readyChat(bytes = pdfBytes(12), pages = AiAssistPageRange(3, 6, 12), bypassStoreValidation = true)
    val outcome = k.service.ask(pampaiChat, "E da qui?")
    assertEquals(AiAssistError.FileUnreadable, (outcome as AssistFileChatService.Outcome.Failed).code)
    assertTrue(k.model.requests.isEmpty())
    assertNull(k.store.chat(pampaiChat)?.filePath)
    assertTrue(copies(k).isEmpty())
  }

  /** L3/R2: P-27a lascia il PDF intero da 12 pagine E il modello cambia a solo testo durante la ricezione: rifiutato al commit. */
  @Test
  fun uncutPdfRejectedAtCommitWithTextModel() = runBlocking {
    val k = kit()
    val full12 = pdfBytes(12)
    val uri = k.reader.put("lungo12", full12)
    k.beforeKeepFile = { temp ->
      // Simula P-27a (sostituzione fallita: il temporaneo conserva tutte le 12 pagine) + modello divenuto incompatibile.
      temp.writeBytes(full12)
      k.caps = AiAssistFileCapabilities.textOnly()
    }
    val (accepted, end) = k.askAndWait(
      "Di cosa parlano le pagine 3-6?",
      file = k.pdfFile("lungo12.pdf", uri, full12.size.toLong(), from = 3, to = 6),
    )
    val chatId = accepted["chatId"]!!.jsonPrimitive.content
    assertEquals(end.toString(), AiAssistError.FileUnreadable, end["code"]?.jsonPrimitive?.content)
    assertTrue("la copia intera va via subito dal disco", copies(k).isEmpty())
    assertTrue("zero chiamate al modello", k.model.requests.isEmpty())
    until("il PDF intero non entra mai in Room e la riga in attesa sparisce") { k.store.chat(chatId) == null }
  }

  // ── L4 · `last` che non torna indietro, redatto ───────────────────────────────────────────────────────────

  @Test
  fun lateAppFinishKeepsNewerLast() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    k.store.appendTurn(
      AssistChatTurnEntity(chatId = chatId, seq = 0, createdAtMillis = T0, origin = "app", question = "Domanda dall'app", answer = "Risposta all'app", outcome = "done", untrusted = false, fence = null, requestId = "reqAppInventata01"),
    )
    assertTrue(k.service.ask(chatId, "Domanda scritta dopo") is AssistFileChatService.Outcome.Done)
    val newer = k.store.turns(chatId).last()
    // L'ospite finisce adesso la domanda dell'app (fuori dalla fila): rilegge, conta, riscrive `last`.
    val record = k.store.get(chatId)!!
    k.store.put(
      record.copy(
        questions = record.questions + 1,
        lastAtMillis = k.now.get() + 1_000,
        last = AiAssistChatLast("Domanda dall'app", "Risposta all'app", "done", requestId = "reqAppInventata01"),
      ),
    )
    val chat = k.store.chat(chatId)!!
    assertEquals("l'ultima resta quella piu' nuova", newer.requestId, chat.lastRequestId)
    assertEquals("Domanda scritta dopo", chat.lastQuestion)
    assertEquals("il conto non si perde", 2, chat.questions)
  }

  /** L4/R3: una chiusura app priva di riga di turno (insert turno fallito) con orario successivo non retrocede `last`. */
  @Test
  fun failedInsertAppFinishKeepsNewerLast() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    assertTrue(k.service.ask(chatId, "Turno persistito piu' nuovo") is AssistFileChatService.Outcome.Done)
    val before = k.store.chat(chatId)!!
    assertEquals("Turno persistito piu' nuovo", before.lastQuestion)
    // Turno A dall'app senza riga in `assist_chat_turns` ma con `lastAtMillis` piu' avanti.
    k.store.put(
      k.store.get(chatId)!!.copy(
        questions = before.questions + 1,
        lastAtMillis = T0 + 60_000L,
        last = AiAssistChatLast("Domanda app fallita su Room", "", AiAssistError.Failed, "reqAppSenzaTurno01"),
      ),
    )
    val after = k.store.chat(chatId)!!
    assertEquals("last resta sul turno persistito", "Turno persistito piu' nuovo", after.lastQuestion)
    assertEquals(before.lastRequestId, after.lastRequestId)
  }

  @Test
  fun pampaiLastAnswerIsRedacted() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    val marker = "token: FintoMarcatore0123456789Abc"
    k.model.stream = { listOf(FakeModel.text("Ecco il codice $marker"), FakeModel.finish()) }
    assertTrue(k.service.ask(chatId, "Qual e' il codice?") is AssistFileChatService.Outcome.Done)
    val answer = k.store.chat(chatId)!!.lastAnswer.orEmpty()
    assertFalse(answer, answer.contains("FintoMarcatore0123456789Abc"))
    assertTrue(answer, answer.contains(AiAssistRedaction.Hidden))
    assertFalse(k.store.get(chatId)!!.last!!.answer.contains("FintoMarcatore0123456789Abc"))
  }

  // ── L5 · una sola decisione del modello ───────────────────────────────────────────────────────────────────

  @Test
  fun serviceDecidesModelOnce() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    // Il modello cambia fra un controllo e l'altro: la prima decisione legge il PDF, le dopo solo testo.
    k.choose = { if (k.choices.get() == 1) GEMINI_CAPS else AiAssistFileCapabilities.textOnly() }
    assertTrue(k.service.ask(chatId, "Di cosa parla?") is AssistFileChatService.Outcome.Done)
    assertEquals("una decisione per domanda", 1, k.choices.get())
    assertEquals(1, documents(k, 0))
  }

  @Test
  fun executorRechecksItsOwnChoice() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    // L'ospite controlla con un modello che legge il PDF; quello che PampAI usera' davvero no.
    k.choose = { AiAssistFileCapabilities.textOnly() }
    val (_, end) = k.askAndWait("Di cosa parla?", chatId = chatId)
    assertEquals(end.toString(), AiAssistError.FileNeedsText, end["code"]?.jsonPrimitive?.content)
    assertTrue("bloccata prima del trasporto", k.model.requests.isEmpty())
  }

  // ── L6 · turni salvati onestamente ────────────────────────────────────────────────────────────────────────

  @Test
  fun planFailureSavesFailedTurn() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    File(k.store.chat(chatId)!!.filePath!!).delete()
    val (_, end) = k.askAndWait("Di cosa parla?", chatId = chatId)
    assertEquals(end.toString(), AiAssistError.FileExpired, end["code"]?.jsonPrimitive?.content)
    val turn = k.store.turns(chatId).single()
    assertEquals(AiAssistError.FileExpired, turn.outcome)
    assertEquals("Di cosa parla?", turn.question)
    assertTrue(k.model.requests.isEmpty())
  }

  @Test
  fun turnWriteFailureIsNotSuccess() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    db.openHelper.writableDatabase.execSQL(
      "CREATE TRIGGER turno_rotto_finto BEFORE INSERT ON assist_chat_turns BEGIN SELECT RAISE(ABORT, 'guasto inventato'); END",
    )
    try {
      val outcome = k.service.ask(chatId, "Domanda inventata")
      assertTrue("$outcome", outcome is AssistFileChatService.Outcome.PersistenceFailed)
      assertEquals("il fornitore non si richiama", 1, k.model.requests.size)
      val chat = k.store.chat(chatId)!!
      assertEquals("niente successo contato", 0, chat.questions)
      assertNull(chat.lastQuestion)
    } finally {
      db.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS turno_rotto_finto")
    }
  }

  // ── L7 · eliminazioni lontano dal filo principale e durevoli; PA-22 ──────────────────────────────────────

  @Test
  fun deletesRunOffMainAndDurably() = runBlocking {
    val onMain = AtomicInteger()
    val k = kit(remover = { f ->
      if (Looper.myLooper() == Looper.getMainLooper()) onMain.incrementAndGet()
      Files.deleteIfExists(f.toPath())
    })
    val a = k.readyChat()
    // Dal filo principale (come un ViewModel): la copia si toglie altrove.
    assertTrue(Looper.myLooper() == Looper.getMainLooper())
    assertTrue(k.repository.deleteChat(a))
    assertEquals("nessuna cancellazione sul filo principale", 0, onMain.get())

    val b = k.readyChat()
    val c = k.readyChat()
    val gate = CompletableDeferred<Unit>()
    val holder = launch(Dispatchers.IO) { k.host.chatQueue.withChat(b) { gate.await() } }
    until("la chat e' occupata") { k.host.chatQueue.busy(b) }
    val page = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    page.launch { k.repository.deleteAllChats() }
    delay(300)
    // La pagina si chiude mentre «Svuota tutto» aspetta la chat occupata.
    page.cancel()
    gate.complete(Unit)
    holder.join()
    until("«Svuota tutto» finisce anche a pagina chiusa") { k.store.chats().isEmpty() }
    assertNull(k.store.chat(c))
    assertTrue(copies(k).isEmpty())
  }

  @Test
  fun observeWaitsForDataStartup() = runBlocking {
    val opened = AtomicInteger()
    val usable = AtomicBoolean(false)
    val started = CompletableDeferred<Unit>()
    val store = AssistChatStore(
      database = { opened.incrementAndGet(); db },
      ready = { usable.get() },
      awaitReady = { millis -> withTimeoutOrNull(millis) { started.await(); true } ?: false },
    )
    val first = async(Dispatchers.IO) { store.observeChats().first() }
    val turns = async(Dispatchers.IO) { store.observeTurns("chatInventataPa22").first() }
    delay(300)
    assertEquals("niente database prima dell'avvio dei dati", 0, opened.get())
    usable.set(true)
    started.complete(Unit)
    assertTrue(first.await().isEmpty())
    assertTrue(turns.await().isEmpty())
    assertTrue(opened.get() > 0)
  }

  // ── L8 · i gettoni del file e il termine della copia ──────────────────────────────────────────────────────

  private fun usage(prompt: Int, answer: String = "Risposta breve."): suspend (ChatRequest) -> List<ChatDelta> = {
    listOf(FakeModel.text(answer), ChatDelta.Finish(FinishReason.STOP, Usage(prompt, 20, prompt + 20), RateLimitInfo.EMPTY))
  }

  @Test
  fun textFileTokensExcludeTheFile() = runBlocking {
    val k = kit()
    val text = "Riga inventata del verbale. ".repeat(900).take(24_000)
    val chatId = k.readyChat(
      form = AiAssistFileForm.Text, mime = AiAssistFileForm.TextMime, type = "text/plain",
      bytes = text.toByteArray(), pages = null, chars = text.length, name = "verbale-finto.txt",
    )
    // 6.000 gettoni del file (24.000 caratteri) e circa 1.000 del resto.
    k.model.stream = usage(7_000)
    assertTrue(k.service.ask(chatId, "Riassumi") is AssistFileChatService.Outcome.Done)
    val tokens = k.store.chat(chatId)!!.fileTokens
    assertTrue("il file non si sottrae da se': $tokens", tokens != null && tokens in 6_000..7_000)
  }

  @Test
  fun originalFileTokensIgnoreNewTurn() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    // Una risposta lunga: la storia di prima della domanda e' vuota, il nuovo scambio non conta.
    k.model.stream = usage(2_000, answer = "Risposta inventata lunga. ".repeat(800))
    assertTrue(k.service.ask(chatId, "Di cosa parla?") is AssistFileChatService.Outcome.Done)
    val tokens = k.store.chat(chatId)!!.fileTokens
    assertTrue("la correzione non sottrae la risposta appena scritta: $tokens", tokens != null && tokens in 1_000..2_000)
  }

  @Test
  fun blockedAskDoesNotRenewCopy() = runBlocking {
    val calls = AtomicInteger()
    val http = TinyHttpServer().also { server = it }
    http.handle("/chat/completions") { _, r ->
      calls.incrementAndGet()
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
      r.write(
        "data: {\"choices\":[{\"delta\":{\"content\":\"Risposta inventata.\"},\"finish_reason\":null}]}\n\n" +
          "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":8,\"completion_tokens\":6,\"total_tokens\":14}}\n\n" +
          "data: [DONE]\n\n",
      )
    }
    val provider = object : OpenAiCompatProvider(AiHttp("fixture"), http.base, "chiave-di-prova") {
      override val id = ProviderId.GROQ
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
    }
    val ready = ReadyProvider(provider, "modello-file", "modello-file", "modello-file")
    val coordinator = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCap = SpendCapCoordinator(PampaiSettingsStore(context), coordinator, { db.durable() })
    val k = kit(providers = { listOf(ready) }, budgets = coordinator)
    try {
      spendCap.setDailyRequestCap(1)
      val chatId = k.readyChat(
        form = AiAssistFileForm.Text, mime = AiAssistFileForm.TextMime, type = "text/plain",
        bytes = "Testo inventato.".toByteArray(), pages = null, chars = 16, name = "testo-finto.txt",
      )
      assertTrue(k.service.ask(chatId, "Cosa dice?") is AssistFileChatService.Outcome.Done)
      assertEquals(T0 + 30 * DAY, k.store.chat(chatId)!!.fileUntilMillis)
      k.now.set(T0 + 2 * DAY)
      val blocked = k.service.ask(chatId, "E poi?")
      assertEquals(AiAssistError.LimitReached, (blocked as AssistFileChatService.Outcome.Failed).code)
      assertEquals(1, calls.get())
      assertEquals("un tentativo fermato dal tetto non rinnova la copia", T0 + 30 * DAY, k.store.chat(chatId)!!.fileUntilMillis)
    } finally {
      spendCap.setDailyRequestCap(null)
    }
  }

  /** L8/R6: in una chat lunga, se il riepilogo storia risponde ma la chiamata col file fallisce, la copia non si rinnova. */
  @Test
  fun summaryReplyAloneNeverRenewsCopy() = runBlocking {
    val k = kit()
    val chatId = k.readyChat(untilMillis = T0 + 30 * DAY)
    val filler = "Scambio di cronologia molto lungo inventato per forzare la compattazione. ".repeat(90)
    repeat(28) { idx ->
      k.store.appendTurn(
        AssistChatTurnEntity(
          chatId = chatId, seq = 0, createdAtMillis = T0 + idx, origin = "pampai",
          question = "Domanda $idx $filler", answer = "Risposta $idx $filler",
          outcome = "done", untrusted = false, fence = null, requestId = "reqLong$idx",
        ),
      )
    }
    k.now.set(T0 + 3 * DAY)
    k.model.onStream = { throw AiError.RateLimited(60.0, RateLimitInfo.EMPTY, message = "limite") }
    val outcome = k.service.ask(chatId, "Domanda che innesca il riepilogo")
    assertTrue("il riepilogo storia ha chiamato davvero complete()", k.model.completes.get() >= 1)
    assertEquals(AiAssistError.LimitReached, (outcome as AssistFileChatService.Outcome.Failed).code)
    assertEquals("la sola risposta del riepilogo non rinnova la copia", T0 + 30 * DAY, k.store.chat(chatId)!!.fileUntilMillis)
  }

  /** L8/R6: con storia compattata, la correzione di `fileTokens` sottrae solo i caratteri effettivamente inviati. */
  @Test
  fun compactedHistoryCorrectsFileTokens() = runBlocking {
    val k = kit()
    val chatId = k.readyChat(untilMillis = T0 + 30 * DAY)
    val filler = "Scambio di cronologia molto lungo inventato per forzare la compattazione. ".repeat(90)
    repeat(28) { idx ->
      k.store.appendTurn(
        AssistChatTurnEntity(
          chatId = chatId, seq = 0, createdAtMillis = T0 + idx, origin = "pampai",
          question = "Domanda $idx $filler", answer = "Risposta $idx $filler",
          outcome = "done", untrusted = false, fence = null, requestId = "reqCompact$idx",
        ),
      )
    }
    // La storia grezza in Room supera 30.000 gettoni; quella compattata inviata al modello ne porta pochi migliaia.
    // Restituendo `sentChars/4 + 1500` come promptTokens, il vecchio codice azzerava la correzione; il nuovo salva ~1500.
    k.model.stream = { req ->
      val sentChars = req.messages.sumOf { msg ->
        when (msg) {
          is Message.System -> msg.text.length
          is Message.User -> msg.text.length
          is Message.Assistant -> msg.text?.length ?: 0
          is Message.ToolResult -> msg.content.length
        }
      }
      val promptTokens = sentChars / 4 + 1_500
      listOf(FakeModel.text("Risposta compattata."), ChatDelta.Finish(FinishReason.STOP, Usage(promptTokens, 20, promptTokens + 20), RateLimitInfo.EMPTY))
    }
    assertTrue(k.service.ask(chatId, "Sintesi?") is AssistFileChatService.Outcome.Done)
    assertTrue("la storia e' stata compattata", k.model.completes.get() >= 1)
    val tokens = k.store.chat(chatId)!!.fileTokens
    assertTrue("gettoni del file corretti anche con storia compattata: $tokens", tokens != null && tokens in 1_200..1_800)
  }

  /** L8/R6: file di testo con riepilogo + `forceFinal` (ultimo Message.User e' il prompt finale): rinnova e corregge gettoni. */
  @Test
  fun textFileForceFinalStillRenewsAndCorrects() = runBlocking {
    val k = kit()
    val body = "Contenuto del documento testuale inventato per la verifica forceFinal. ".repeat(120)
    val chatId = k.readyChat(
      form = AiAssistFileForm.Text, mime = AiAssistFileForm.TextMime, type = "text/plain",
      bytes = body.toByteArray(), pages = null, chars = body.length, untilMillis = T0 + 30 * DAY,
      name = "verbale-force-final.txt",
    )
    val filler = "Scambio di cronologia molto lungo inventato per forzare la compattazione. ".repeat(90)
    repeat(28) { idx ->
      k.store.appendTurn(
        AssistChatTurnEntity(
          chatId = chatId, seq = 0, createdAtMillis = T0 + idx, origin = "pampai",
          question = "Domanda $idx $filler", answer = "Risposta $idx $filler",
          outcome = "done", untrusted = false, fence = null, requestId = "reqForce$idx",
        ),
      )
    }
    k.now.set(T0 + 3 * DAY)
    // Dopo il riepilogo storia avanza l'orologio dell'esecutore dentro la riserva finale (forceFinal = true).
    k.model.onComplete = { k.execClock.addAndGet(110_000L) }
    var sawTrailingForceFinal = false
    k.model.stream = { req ->
      val userMsgs = req.messages.filterIsInstance<Message.User>()
      sawTrailingForceFinal = userMsgs.size >= 2 && !userMsgs.last().text.contains("Contenuto del documento testuale")
      val sentChars = req.messages.sumOf { msg ->
        when (msg) {
          is Message.System -> msg.text.length
          is Message.User -> msg.text.length
          is Message.Assistant -> msg.text?.length ?: 0
          is Message.ToolResult -> msg.content.length
        }
      }
      val nonFileChars = (sentChars - body.length).coerceAtLeast(0)
      val promptTokens = nonFileChars / 4 + 2_100
      listOf(FakeModel.text("Risposta finale."), ChatDelta.Finish(FinishReason.STOP, Usage(promptTokens, 20, promptTokens + 20), RateLimitInfo.EMPTY))
    }
    assertTrue(k.service.ask(chatId, "Riassumi subito") is AssistFileChatService.Outcome.Done)
    assertTrue("il riepilogo ha girato", k.model.completes.get() >= 1)
    assertTrue("forceFinal ha accodato un secondo Message.User finale", sawTrailingForceFinal)
    assertEquals("copia rinnovata anche con forceFinal", T0 + 33 * DAY, k.store.chat(chatId)!!.fileUntilMillis)
    val tokens = k.store.chat(chatId)!!.fileTokens
    assertTrue("gettoni corretti anche con forceFinal: $tokens", tokens != null && tokens in 1_800..2_400)
  }

  /** L9/R7: copia sparita dal disco guarisce in Room anche quando il modello attuale non legge il PDF originale. */
  @Test
  fun missingCopyHealsBeforeIncompatibleModel() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    File(k.store.chat(chatId)!!.filePath!!).delete()
    // L'ospite accetta con capacita' originali, ma l'esecutore sceglie un modello solo testo (incompatibile col PDF).
    k.choose = { AiAssistFileCapabilities.textOnly() }
    val (_, end) = k.askAndWait("Di cosa parla?", chatId = chatId)
    assertEquals(AiAssistError.FileExpired, end["code"]?.jsonPrimitive?.content)
    assertNull("la riga guarisce prima di formFor", k.store.chat(chatId)?.filePath)
    assertTrue(k.model.requests.isEmpty())
  }

  /** R3: senza alcun provider verificato su file Original, `service.ask` da' NotReady (non FileNeedsText) e `check` null. */
  @Test
  fun noVerifiedModelReturnsNotReadyOnOriginal() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    k.caps = null
    assertNull("senza modello pronto, check non mostra switch di formato", k.service.check(chatId))
    val outcome = k.service.ask(chatId, "Di cosa parla?")
    assertEquals(AiAssistError.NotReady, (outcome as AssistFileChatService.Outcome.Failed).code)
    assertTrue(k.model.requests.isEmpty())
  }

  // ── L9 · copia scaduta o sparita, pulizia, lavoro periodico ───────────────────────────────────────────────

  @Test
  fun missingCopyHealsNextQuestion() = runBlocking {
    val k = kit()
    val chatId = k.readyChat()
    File(k.store.chat(chatId)!!.filePath!!).delete()
    k.service.ask(chatId, "Di cosa parla?")
    val chat = k.store.chat(chatId)!!
    assertNull("la copia sparita si segna subito", chat.filePath)
    assertEquals(T0, chat.fileRemovedAtMillis)
    assertTrue(k.service.ask(chatId, "E adesso?") is AssistFileChatService.Outcome.Done)
    assertEquals("si continua senza allegato", 0, documents(k, k.model.requests.size - 1))
  }

  @Test
  fun expiredCopyIsMarkedOnAsk() = runBlocking {
    val k = kit()
    val chatId = k.readyChat(untilMillis = T0 + DAY)
    val path = k.store.chat(chatId)!!.filePath!!
    k.now.set(T0 + 2 * DAY)
    assertTrue(k.service.ask(chatId, "Ancora qui?") is AssistFileChatService.Outcome.Done)
    assertEquals(0, documents(k, 0))
    val chat = k.store.chat(chatId)!!
    assertNull("scaduta: la riga lo dice subito, senza aspettare la pulizia", chat.filePath)
    assertEquals(T0 + 2 * DAY, chat.fileRemovedAtMillis)
    assertFalse(File(path).exists())
  }

  @Test
  fun cleanupNeverLeavesStaleCopyRow() = runBlocking {
    val failures = AtomicInteger(1)
    val k = kit(remover = { f -> if (failures.getAndDecrement() > 0) throw IOException("bloccata") else Files.deleteIfExists(f.toPath()) })
    val chatId = k.readyChat(untilMillis = T0 + 30 * DAY)
    val path = k.store.chat(chatId)!!.filePath!!
    k.now.set(T0 + 31 * DAY)
    k.cleanup.run(startup = false)
    assertEquals("riga e disco dicono la stessa cosa", File(path).exists(), k.store.chat(chatId)!!.filePath != null)
    k.cleanup.run(startup = false)
    assertFalse(File(path).exists())
    assertNull(k.store.chat(chatId)!!.filePath)
    assertTrue(k.store.get(chatId)!!.fileExpired)
  }

  // ── L10 · strumenti accesi senza il web ───────────────────────────────────────────────────────────────────

  @Test
  fun trustedToolsNeverReachTheWeb() = runBlocking {
    val k = kit()
    // R9: monta una lettura reale dell'app proprietaria (`archivio_leggi`) e una scrittura (`archivio_salva`),
    // accanto ai tool locali reali (inclusi `cerca_web` e `leggi_pagina`).
    val archiveAuth = "$ARCHIVE.ai.tools"
    val archiveSet = appSet(ARCHIVE, archiveAuth, "archivio", ARCHIVE_LABEL, FakeBridge("doc archivio"))
    k.exec.apps.holder.setRemote(listOf(archiveSet, k.exec.apps.callerSet, k.exec.apps.otherSet))
    val serviceWithAuth = AssistFileChatService(
      host = { k.host },
      store = k.store,
      executor = { k.serviceExecutor },
      choose = { chatId -> k.turns.model(chatId) },
      callerOf = { pkg -> AiAssistCaller(pkg, ARCHIVE_LABEL, "$pkg.ai.tools") },
      clock = { k.now.get() },
    )
    val chatId = k.readyChat()
    assertTrue(k.store.setToolsEnabled(chatId, true))
    assertTrue(serviceWithAuth.ask(chatId, "Cerca qualcosa sul file") is AssistFileChatService.Outcome.Done)
    val names = k.model.requests.single().tools.map { it.name }
    assertTrue("la lettura dell'app proprietaria passa con ToolsCallerOnly: $names", "archivio_leggi" in names)
    assertFalse("le scritture restano fuori: $names", "archivio_salva" in names)
    listOf("cerca_web", "leggi_pagina").forEach { assertFalse("$it senza conferma: $names", it in names) }
  }
}
