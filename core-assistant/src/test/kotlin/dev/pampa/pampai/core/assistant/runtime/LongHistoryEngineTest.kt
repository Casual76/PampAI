package dev.pampa.pampai.core.assistant.runtime

import dev.pampa.pampai.core.assistant.wireText
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.orchestrator.Conversation
import dev.antigravity.fluidengine.ai.orchestrator.Exchange
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.BranchSummaryEntity
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.ExchangeCodec
import dev.pampa.pampai.core.assistant.db.ExchangeRecordEntity
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
 * F12.pampai.2a · La conversazione intera su [AssistantEngine] vero, Room su file e servizio finto: dieci domande e un
 * riavvio, i rami col loro riassunto, i turni privati, i ricordi tolti prima e dopo il riassunto (PA-09, D4 = B, C3), il
 * sigillo, un PDF da 10 MB e una foto in una chat lunga che si riapre. Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LongHistoryEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val opened = mutableListOf<PampaiDatabase>()

  @After fun tearDown() {
    scope.cancel()
    opened.forEach { runCatching { it.close() } }
  }

  @Test fun twoStreamsKeepSeparateCaches() = runBlocking {
    val h = HistoryHarness(context, database("parallel-cache"), scope)
    val ids = listOf(h.newChat(), h.newChat())
    val both = CompletableDeferred<Unit>()
    h.streamHandler = {
      if (h.streamRequests.size == 2) both.complete(Unit)
      withTimeout(10_000) { both.await() }
      listOf(HistoryHarness.text("risposta finta"), HistoryHarness.finish())
    }
    ids.map { id ->
      async(Dispatchers.IO) {
        h.engine.execute(AssistantRequest(id, "traccia-$id", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT), id)
      }
    }.forEach { assertNotNull(it.await().answer) }
    h.settle()
    for (id in ids) {
      val cache = checkNotNull(cached(h.engine, id))
      assertEquals(id, cache.id)
      assertNotNull("lettura del turno $id", h.engine.turnContextsByChat.value[id])
      assertEquals(listOf("traccia-$id"), cache.exchanges.map { it.question })
    }
    assertTrue(h.askInputs.all { it.strictToolExecution })
  }

  private fun database(name: String): PampaiDatabase {
    context.deleteDatabase(name)
    return Room.databaseBuilder(context, PampaiDatabase::class.java, name).build().also { opened += it }
  }

  /** Una finestra piccola: la storia si riassume dopo poche domande lunghe. */
  private val smallWindow = ModelCatalogue(listOf(ModelInfo("chat-finto", "Finto", ModelKind.CHAT, contextWindow = 4_500)), emptyList())

  private val longAnswer = "Una risposta inventata e abbastanza lunga da riempire la finestra piccola del modello. ".repeat(12)

  private fun HistoryHarness.lastUserText(request: dev.antigravity.fluidengine.ai.provider.ChatRequest): String =
    (request.messages.last { it is Message.User } as Message.User).text

  private fun records(db: PampaiDatabase): List<ExchangeRecordEntity> =
    db.openHelper.readableDatabase.query("SELECT messageId, conversationId, messagesJson, fence FROM exchange_records").use { c ->
      buildList { while (c.moveToNext()) add(ExchangeRecordEntity(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3))) }
    }

  private fun summaries(db: PampaiDatabase): List<BranchSummaryEntity> =
    db.openHelper.readableDatabase.query("SELECT coveredMessageId, conversationId, text, exchanges, lastAtMillis, lastQuestion, byModel FROM branch_summaries").use { c ->
      buildList { while (c.moveToNext()) add(BranchSummaryEntity(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3), c.getLong(4), c.getString(5), c.getInt(6) == 1)) }
    }

  @Suppress("UNCHECKED_CAST")
  private fun cached(engine: AssistantEngine, cid: Long): Conversation? {
    val field = AssistantEngine::class.java.getDeclaredField("memoryConversations").apply { isAccessible = true }
    val entry = (field.get(engine) as Map<Long, Any>)[cid] ?: return null
    return entry.javaClass.getDeclaredField("conversation").apply { isAccessible = true }.get(entry) as Conversation
  }

  @Test fun tenQuestionsAndRestartRememberTheFirst() = runBlocking {
    val db = database("storia-dieci.db")
    val h = HistoryHarness(context, db, scope)
    val cid = h.newChat()
    h.streamHandler = { listOf(HistoryHarness.text("Risposta inventata numero ${h.streamRequests.size}."), HistoryHarness.finish()) }
    repeat(10) { i ->
      val question = if (i == 0) "Il mio colore preferito e' il VERDE-ACQUA-17, tienilo a mente" else "Domanda numero ${i + 1} sulla gita finta"
      assertNotNull(h.ask(cid, question).answer)
    }
    // Il prompt di sistema e' lo stesso in tutte e dieci; la prima domanda e' nella decima (niente tetto di 8 scambi).
    assertEquals(1, h.streamRequests.map { (it.messages.first() as Message.System).text }.distinct().size)
    with(h) { assertTrue(streamRequests.last().allText().contains("VERDE-ACQUA-17")) }
    assertEquals(10, records(db).count { it.conversationId == cid && it.messagesJson != null })
    h.settle()

    // Riavvio: un motore nuovo sullo stesso database (memoryConversations vuota).
    val restarted = HistoryHarness(context, db, scope, store = h.store)
    assertNotNull(restarted.ask(cid, "Qual e' il mio colore preferito?").answer)
    val after = restarted.streamRequests.single()
    with(restarted) { assertTrue("la domanda 1 dopo il riavvio", after.allText().contains("VERDE-ACQUA-17")) }
    // La storia riletta da Room e' identica, messaggio per messaggio, a quella che era partita prima del riavvio.
    val before = h.streamRequests.last()
    assertEquals(before.messages, after.messages.subList(0, before.messages.size))
    // E le dieci domande ci sono tutte, nell'ordine.
    val users = after.messages.filterIsInstance<Message.User>().map { it.text }
    assertEquals(11, users.size)
    assertTrue(users[1].startsWith("Domanda numero 2"))
  }

  @Test fun branchSummariesStayOnTheirBranch() = runBlocking {
    val db = database("storia-rami.db")
    val h = HistoryHarness(context, db, scope, catalogue = smallWindow)
    val cid = h.newChat()
    h.streamHandler = { listOf(HistoryHarness.text(longAnswer), HistoryHarness.finish()) }
    for (i in 1..6) assertNotNull(h.ask(cid, "RAMO-A domanda $i").answer)
    assertTrue("la storia si e' riassunta", h.summaryCalls.get() > 0)
    assertTrue(summaries(db).isNotEmpty())
    val all = db.messages().listByConversation(cid)
    val a6 = all.last { it.role == MessageRole.USER.name && it.text == "RAMO-A domanda 6" }
    // «Modifica e rinvia» della sesta domanda: il ramo B, con le sue domande lunghe e i suoi riassunti.
    assertNotNull(h.ask(cid, "RAMO-B domanda 6") { it.copy(anchor = Anchor.Edit(a6.id)) }.answer)
    for (i in 7..9) assertNotNull(h.ask(cid, "RAMO-B domanda $i").answer)
    val branchB = summaries(db).filter { it.text.contains("RAMO-B") }
    assertTrue("il ramo B ha il suo riassunto", branchB.isNotEmpty())
    val bIds = db.messages().listByConversation(cid).filter { it.createdAtMillis >= 0 }.let { list ->
      dev.pampa.pampai.core.assistant.db.MessageTree.subtree(list, list.last { it.text == "RAMO-B domanda 6" }.id)
    }
    assertTrue("un riassunto che parla del ramo B e' legato al ramo B", branchB.all { it.coveredMessageId in bIds })

    // Torna sul ramo A: nessuna parola del ramo B, ne' nella storia ne' nel riassunto.
    h.conversations.selectVersion(cid, a6.id)
    val sent = h.streamRequests.size
    assertNotNull(h.ask(cid, "RAMO-A domanda 7").answer)
    with(h) { assertFalse(streamRequests.drop(sent).any { it.allText().contains("RAMO-B") }) }
    // Anche dopo un riavvio.
    val restarted = HistoryHarness(context, db, scope, store = h.store, catalogue = smallWindow)
    restarted.streamHandler = { listOf(HistoryHarness.text(longAnswer), HistoryHarness.finish()) }
    assertNotNull(restarted.ask(cid, "RAMO-A domanda 8").answer)
    with(restarted) {
      val request = streamRequests.single()
      assertFalse(request.allText().contains("RAMO-B"))
      assertTrue(request.allText().contains("RAMO-A domanda 7"))
    }
    // Rigenera sul ramo A: la storia e' quella sopra la domanda, il riassunto quello del ramo A.
    val lastAnswer = db.messages().listByConversation(cid).last { it.role == MessageRole.ASSISTANT.name }
    assertNotNull(restarted.ask(cid, "RAMO-A domanda 8") { it.copy(anchor = Anchor.Regenerate(lastAnswer.id)) }.answer)
    with(restarted) { assertFalse(streamRequests.last().allText().contains("RAMO-B")) }
  }

  @Test fun discardVersionCleansLongHistory() = runBlocking {
    val db = database("storia-scarta.db")
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val cid = repo.createConversation("versioni", 1)
    val t1 = repo.startTurn(cid, Anchor.Continue, "Domanda finta", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, emptyList(), 10)
    repo.complete(t1.assistantId, "Risposta finta", emptyList())
    val t2 = repo.startTurn(cid, Anchor.Regenerate(t1.assistantId), "Domanda finta", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, emptyList(), 20)
    db.exchangeRecords().upsert(ExchangeRecordEntity(t2.assistantId, cid, "{\"v\":1,\"m\":[]}", null))
    db.branchSummaries().upsert(BranchSummaryEntity(t2.assistantId, cid, "Riassunto della versione buttata", 1, 20, "Domanda finta", true))
    db.exchangeRecords().upsert(ExchangeRecordEntity(t1.assistantId, cid, "{\"v\":1,\"m\":[]}", null))
    assertTrue(repo.discardVersion(t2))
    assertNull(db.exchangeRecords().get(t2.assistantId))
    assertTrue(summaries(db).none { it.coveredMessageId == t2.assistantId })
    assertNotNull("la versione buona resta", db.exchangeRecords().get(t1.assistantId))
    repo.delete(cid)
    assertTrue(records(db).isEmpty())
    assertTrue(summaries(db).isEmpty())
  }

  @Test fun privateTurnStaysOutOfReplayAndSummary() = runBlocking {
    val db = database("storia-privata.db")
    val h = HistoryHarness(context, db, scope, catalogue = smallWindow)
    val privateItem = RetrievedProfile(ProfileItem("p-priv", "cv.grades", "8", "OBSERVATION", "job-1", 1_000L), emptyList(), emptyList())
    h.turnPrivacy = { q -> if (q.contains("PRIVATA")) h.publicTurn(q, profile = listOf(privateItem), block = "Profilo pertinente: voto finto 8") else h.publicTurn(q) }
    h.streamHandler = { req ->
      val private = (req.messages.last { it is Message.User } as Message.User).text.contains("PRIVATA")
      listOf(HistoryHarness.text(if (private) "RISPOSTA-PRIVATA-77" else longAnswer), HistoryHarness.finish())
    }
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Domanda pubblica 1").answer)
    assertNotNull(h.ask(cid, "Domanda PRIVATA sui voti").answer)
    for (i in 2..6) assertNotNull(h.ask(cid, "Domanda pubblica $i").answer)
    val privateAnswer = db.messages().listByConversation(cid).first { it.text == "RISPOSTA-PRIVATA-77" }
    assertNull("nessuno scambio privato in exchange_records", db.exchangeRecords().get(privateAnswer.id))
    assertTrue(records(db).none { it.messagesJson.orEmpty().contains("PRIVATA") })
    assertTrue(summaries(db).none { it.text.contains("PRIVATA") || it.text.contains("voto finto") })
    with(h) {
      val after = streamRequests.dropWhile { !it.allText().contains("Domanda PRIVATA") }.drop(1)
      assertTrue(after.isNotEmpty())
      assertTrue("il turno privato non torna nei turni dopo", after.none { it.allText().contains("PRIVATA") })
    }
    assertTrue(cached(h.engine, cid)?.exchanges.orEmpty().none { it.question.contains("PRIVATA") })
  }

  @Test fun memoryRemovedBeforeSummaryNeverPersisted() = runBlocking {
    val db = database("storia-ricordo-prima.db")
    val h = HistoryHarness(context, db, scope, catalogue = smallWindow)
    h.streamHandler = { listOf(HistoryHarness.text(longAnswer), HistoryHarness.finish()) }
    h.memory.remember(AiMemoryProposal("Il suo gatto si chiama ZEFIRO-42", always = true), AiMemorySource.Manual, confirmed = true)
    val memoryId = h.memory.listAiMemories().single().id
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Domanda 1 sul giardino").answer)
    // Nel turno il ricordo c'e', in coda alla domanda (non nel prompt di sistema).
    val first = h.streamRequests.single()
    assertTrue(h.lastUserText(first).contains("ZEFIRO-42"))
    assertFalse((first.messages.first() as Message.System).text.contains("ZEFIRO-42"))
    // Tolto subito dallo scambio salvato e dalla conversazione in memoria.
    assertTrue(records(db).none { it.messagesJson.orEmpty().contains("ZEFIRO") })
    assertFalse(cached(h.engine, cid)!!.exchanges.toString().contains("ZEFIRO"))
    // Dimenticato a mano PRIMA del riassunto.
    assertTrue(h.memory.forget(memoryId))
    for (i in 2..7) assertNotNull(h.ask(cid, "Domanda $i sul giardino").answer)
    assertTrue("la storia si e' riassunta", h.summaryCalls.get() > 0)
    // D4 = B: a chat aperta il ricordo puo' restare solo nel contesto della domanda di adesso, mai nella storia.
    h.streamRequests.forEach { request ->
      assertFalse("il ricordo e' tornato nella storia", request.messages.dropLast(1).any { m -> m.wireText().contains("ZEFIRO") })
    }
    assertTrue(records(db).none { it.messagesJson.orEmpty().contains("ZEFIRO") })
    assertTrue(summaries(db).none { it.text.contains("ZEFIRO") })
    // Chiusa la conversazione (D4 = B): da qui il ricordo non c'e' piu' in nessun messaggio.
    h.engine.closeConversation(cid)
    val sent = h.streamRequests.size
    assertNotNull(h.ask(cid, "Domanda 8 sul giardino").answer)
    with(h) { assertFalse(streamRequests.drop(sent).any { it.allText().contains("ZEFIRO") }) }
    // E dopo un riavvio.
    val restarted = HistoryHarness(context, db, scope, store = h.store, catalogue = smallWindow)
    restarted.streamHandler = h.streamHandler
    assertNotNull(restarted.ask(cid, "Domanda 9 sul giardino").answer)
    with(restarted) { assertFalse(streamRequests.single().allText().contains("ZEFIRO")) }
  }

  @Test fun memoryRemovedAfterSummaryNeverReturns() = runBlocking {
    val db = database("storia-ricordo-dopo.db")
    val h = HistoryHarness(context, db, scope, catalogue = smallWindow)
    h.streamHandler = { listOf(HistoryHarness.text(longAnswer), HistoryHarness.finish()) }
    h.memory.remember(AiMemoryProposal("La sua bici si chiama ORIONE-9", always = true), AiMemorySource.Manual, confirmed = true)
    val memoryId = h.memory.listAiMemories().single().id
    val cid = h.newChat()
    for (i in 1..7) assertNotNull(h.ask(cid, "Domanda $i sul viaggio").answer)
    // Il riassunto e' stato scritto mentre il ricordo era nel contesto di ogni domanda: non lo contiene.
    assertTrue(h.summaryCalls.get() > 0)
    assertTrue(summaries(db).isNotEmpty())
    assertTrue(summaries(db).none { it.text.contains("ORIONE") })
    assertTrue(h.completeRequests.filter { it.maxOutputTokens != 24 && it.jsonSchema == null }.none { it.messages.wireText().contains("ORIONE") })
    assertTrue(records(db).none { it.messagesJson.orEmpty().contains("ORIONE") })
    // Dimenticato DOPO il riassunto; la conversazione si riapre (chiusa e ripresa).
    assertTrue(h.memory.forget(memoryId))
    h.engine.closeConversation(cid)
    val sent = h.streamRequests.size
    assertNotNull(h.ask(cid, "Domanda 8 sul viaggio").answer)
    with(h) { assertFalse(streamRequests.drop(sent).any { it.allText().contains("ORIONE") }) }
    val restarted = HistoryHarness(context, db, scope, store = h.store, catalogue = smallWindow)
    restarted.streamHandler = h.streamHandler
    assertNotNull(restarted.ask(cid, "Domanda 9 sul viaggio").answer)
    with(restarted) { assertFalse(streamRequests.single().allText().contains("ORIONE")) }
  }

  @Test fun revokedSourceLeavesAnOpenChatAtOnce() = runBlocking {
    val db = database("storia-revoca.db")
    val h = HistoryHarness(context, db, scope)
    val grant = SourceGrant("g-2a", "dev.prova.fonte", "auth.2a", "utente", null, "history_records", null, 1, true, "gen-1", Long.MAX_VALUE)
    db.durable().grant(grant)
    h.memory.remember(
      AiMemoryProposal(
        "Ascolta jazz modale FONTE-REVOCA-5", key = "musica.gusti", always = true, origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence("ev-2a", grant = "g-2a", app = "dev.prova.fonte", field = "musica.gusti")),
      ),
      AiMemorySource.research("dev.prova.fonte", "Fonte di prova"),
      confirmed = true,
    )
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Che musica mi consigli?").answer)
    assertTrue(h.lastUserText(h.streamRequests.single()).contains("FONTE-REVOCA-5"))
    assertTrue(records(db).none { it.messagesJson.orEmpty().contains("FONTE-REVOCA") })
    // C3: la fonte si revoca a chat aperta: dalla domanda dopo il ricordo non c'e' in nessun messaggio, storia compresa.
    h.memory.forgetFromGrant("g-2a")
    db.durable().grant(grant.copy(version = 2, enabled = false, generationProof = null, proofExpiresAt = null))
    val sent = h.streamRequests.size
    assertNotNull(h.ask(cid, "E per studiare?").answer)
    with(h) { assertFalse(streamRequests.drop(sent).any { it.allText().contains("FONTE-REVOCA") }) }
  }

  @Test fun exclusionLeavesAnOpenChatAtOnce() = runBlocking {
    val db = database("storia-esclusione.db")
    val h = HistoryHarness(context, db, scope)
    db.durable().grant(SourceGrant("g-esc", "dev.prova.fonte", "auth.esc", "utente", null, "history_records", null, 1, true, "gen-1", Long.MAX_VALUE))
    h.memory.remember(
      AiMemoryProposal(
        "Ascolta musica da film ESCLUSO-8", key = "musica.gusti", always = true, origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence("ev-esc", grant = "g-esc", app = "dev.prova.fonte", field = "musica.gusti")),
      ),
      AiMemorySource.research("dev.prova.fonte", "Fonte di prova"),
      confirmed = true,
    )
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Che musica mi consigli?").answer)
    assertTrue(h.lastUserText(h.streamRequests.single()).contains("ESCLUSO-8"))
    // C3: un'esclusione a chat aperta toglie il ricordo da tutti i messaggi dalla domanda dopo, storia compresa.
    h.memory.exclude(dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion(key = "musica.gusti"))
    val sent = h.streamRequests.size
    assertNotNull(h.ask(cid, "E per correre?").answer)
    with(h) { assertFalse(streamRequests.drop(sent).any { it.allText().contains("ESCLUSO-8") }) }
    assertTrue(records(db).none { it.messagesJson.orEmpty().contains("ESCLUSO") })
  }

  @Test fun fenceSavedAndRestoredAfterRestart() = runBlocking {
    val db = database("storia-sigillo.db")
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val cid = repo.createConversation("sigillo", 1)
    val turn = repo.startTurn(cid, Anchor.Continue, "Domanda con sigillo", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, emptyList(), 10)
    repo.complete(turn.assistantId, "Risposta col sigillo", emptyList())
    val messages = listOf(Message.User("Domanda con sigillo <tool-sigillo123>dati</tool-sigillo123>"), Message.Assistant("Risposta col sigillo"))
    repo.saveExchange(cid, turn.questionId, turn.assistantId,
      Exchange("Domanda con sigillo", "Risposta col sigillo", emptyList(), ProviderId.GROQ, 11, messages = messages, fence = "sigillo123"))
    // Un repository nuovo sullo stesso file: il sigillo e i messaggi tornano come erano.
    val reopened = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val exchange = reopened.exchanges(cid, null).single()
    assertEquals("sigillo123", exchange.fence)
    assertEquals(messages, exchange.messages)
  }

  @Test fun bigPdfAndPhotoStoredByReferenceOnly() = runBlocking {
    val name = "storia-pdf.db"
    val db = database(name)
    val catalogue = ModelCatalogue(listOf(ModelInfo("chat-finto", "Finto", ModelKind.CHAT, contextWindow = 1_000_000,
      supportsVision = true, supportsDocuments = true, visionVerified = true)), emptyList())
    val h = HistoryHarness(context, db, scope, catalogue = catalogue, providerId = ProviderId.GEMINI)
    val cid = h.newChat()
    val pdf = bigPdf(10 * 1024 * 1024)
    assertNotNull(h.ask(cid, "Riassumi la relazione allegata") { it.copy(attachments = listOf(pdf)) }.answer)
    // Il PDF e' partito intero col primo turno.
    assertTrue(h.streamRequests.first().messages.any { m -> m is Message.User && m.parts.any { it is ContentPart.Document && it.bytes.size == pdf.bytes.size } })
    assertNotNull(h.ask(cid, "E in questa foto?") { it.copy(attachments = listOf(photo())) }.answer)
    for (i in 3..6) assertNotNull(h.ask(cid, "Domanda $i sulla relazione").answer)
    // Dal terzo turno il PDF di prima non torna piu' come file: una riga dice che c'era.
    val third = h.streamRequests[2]
    assertTrue(third.messages.none { m -> m is Message.User && m.parts.any { it is ContentPart.Document } })
    with(h) { assertTrue(third.allText().contains("relazione.pdf")) }
    // Su disco: solo riferimenti, niente base64, righe entro il tetto, un database piccolo.
    val rows = records(db).filter { it.conversationId == cid }
    assertEquals(6, rows.size)
    val base64 = Regex("[A-Za-z0-9+/=]{512,}")
    rows.forEach { row ->
      val text = row.messagesJson.orEmpty()
      assertTrue(text.toByteArray().size <= ExchangeCodec.MAX_EXCHANGE_JSON_BYTES)
      assertFalse("base64 in exchange_records", base64.containsMatchIn(text))
    }
    assertTrue(rows.any { it.messagesJson.orEmpty().contains("\"attachmentRef\"") && it.messagesJson.orEmpty().contains("relazione.pdf") })
    val file = context.getDatabasePath(name)
    val size = file.length() + File(file.path + "-wal").length()
    println("pampai.db di prova dopo un PDF da 10 MB e una foto: $size byte")
    assertTrue("database troppo grande: $size", size < 2 * 1024 * 1024)
    // Riapertura: il motore nuovo ricostruisce la chat senza leggere il PDF (non e' l'ultimo scambio).
    val restarted = HistoryHarness(context, db, scope, store = h.store, catalogue = catalogue, providerId = ProviderId.GEMINI)
    assertNotNull(restarted.ask(cid, "Domanda 7 sulla relazione").answer)
    assertEquals("nessun allegato vecchio riletto dal disco", 0L, restarted.conversations.replayFileBytes.get())
    val reopened = restarted.streamRequests.single()
    assertTrue(reopened.messages.none { m -> m is Message.User && m.hasBinaryParts })
    with(restarted) { assertTrue(reopened.allText().contains("relazione.pdf")) }
    // Il ramo che finisce col PDF (ultimo scambio) lo rilegge, una volta.
    val secondQuestion = db.messages().listByConversation(cid).first { it.text == "E in questa foto?" }
    val upToPdf = restarted.conversations.branch(cid, secondQuestion.id)
    assertEquals(pdf.bytes.size.toLong(), restarted.conversations.replayFileBytes.get())
    assertTrue(upToPdf.exchanges.single().messages.any { m -> m is Message.User && m.parts.any { it is ContentPart.Document && it.bytes.size == pdf.bytes.size } })
  }

  @Test fun fencedErrorNeverPollutesCachedBranch() = runBlocking {
    // B1/B-01: un turno protetto da recinto (ricordi con fonte revocati prima del commit) che riusa la cache
    // non lascia mai lo scambio non salvato nell'istanza condivisa di `memoryConversations`.
    val db = database("storia-fenced-b1.db")
    val h = HistoryHarness(context, db, scope)
    val grant = SourceGrant("g-b1", "dev.prova.fonte", "auth.b1", "utente", null, "history_records", null, 1, true, "gen-1", Long.MAX_VALUE)
    db.durable().grant(grant)
    h.memory.remember(
      AiMemoryProposal(
        "Dato riservato RECINTO-B1", key = "musica.gusti", always = true, origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence("ev-b1", grant = "g-b1", app = "dev.prova.fonte", field = "musica.gusti")),
      ),
      AiMemorySource.research("dev.prova.fonte", "Fonte di prova"),
      confirmed = true,
    )
    val cid = h.newChat()
    // Turno 1: pubblico, finisce in `memoryConversations` su `leaf1`.
    h.streamHandler = { listOf(HistoryHarness.text("Risposta uno."), HistoryHarness.finish()) }
    assertNotNull(h.ask(cid, "Prima domanda pubblica").answer)
    val memField = AssistantEngine::class.java.getDeclaredField("memoryConversations").apply { isAccessible = true }
    val memMap = memField.get(h.engine) as Map<*, *>
    val cachedBefore = memMap[cid]!!
    val cachedConv = cachedBefore.javaClass.getDeclaredField("conversation").apply { isAccessible = true }.get(cachedBefore) as Conversation
    assertEquals(1, cachedConv.exchanges.size)
    // Turno 2a: turno protetto (`sourcedMemoryFenced = true`) a cache viva (`leaf1`): durante lo stream la fonte viene
    // revocata dopo la risposta, cosi' `askWithRequestPreview` termina (accodando lo scambio) ma il controllo post-stream
    // lancia `TurnPrivacyInvalidated` -> l'oggetto in cache resta intatto (`size == 1`) e la voce fenced viene rimossa.
    h.streamHandler = {
      h.memory.forgetFromGrant("g-b1")
      db.durable().grant(grant.copy(version = 2, enabled = false, generationProof = null, proofExpiresAt = null))
      listOf(HistoryHarness.text("RISPOSTA-ABORTITA-B1"), HistoryHarness.finish())
    }
    val failed = h.ask(cid, "DOMANDA-ABORTITA-B1")
    assertEquals(null, failed.answer)
    assertEquals("oggetto in cache mutato dopo risposta abortita", 1, cachedConv.exchanges.size)
    assertNull("voce fenced rimasta in cache dopo invalidazione", memMap[cid])
    // Turno 3: si aggancia con Rigenera allo stesso ramo: nessuno scambio abortito deve apparire mai.
    h.streamHandler = { listOf(HistoryHarness.text("Risposta tre pulita."), HistoryHarness.finish()) }
    val failedAnswer = db.messages().listByConversation(cid).last { it.role == "ASSISTANT" }
    val sentBefore = h.streamRequests.size
    assertNotNull(h.ask(cid, "DOMANDA-ABORTITA-B1") { it.copy(anchor = Anchor.Regenerate(failedAnswer.id)) }.answer)
    val req3 = h.streamRequests.drop(sentBefore).single()
    with(h) {
      assertFalse("lo scambio abortito ha contaminato il ramo", req3.allText().contains("RISPOSTA-ABORTITA-B1"))
    }
    assertEquals(1, req3.messages.count { it is Message.User && it.text.contains("DOMANDA-ABORTITA-B1") })
  }

  @Test fun duplicateAttachmentsAndMissingLastFile() = runBlocking {
    // N6 + NB-03: due allegati identici ottengono 2 attachmentId distinti; se il file dell'ultimo scambio sparisce dal disco
    // il caricamento ripiega pulito su `attachmentEarlier`, e su scambio non fidato omette il nome del file.
    val db = database("storia-duplicati.db")
    val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
    val cid = repo.createConversation("duplicati", 1)
    val p1 = photo()
    val p2 = photo()
    val doc = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "segreto-non-fidato.pdf", "%PDF-1.4\n1 0 obj\nendobj".toByteArray())
    val turn = repo.startTurn(cid, Anchor.Continue, "Due foto e un PDF", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, listOf(p1, p2, doc), 10)
    repo.complete(turn.assistantId, "Visti tutti.", emptyList())
    val part1 = p1.toPart()
    val part2 = p2.toPart()
    val partDoc = doc.toPart()
    val ex = Exchange("Due foto e un PDF", "Visti tutti.", emptyList(), ProviderId.GEMINI, 11,
      messages = listOf(Message.User(listOf(ContentPart.Text("Due foto e un PDF"), part1, part2, partDoc)), Message.Assistant("Visti tutti.")), fence = "f99")
    repo.saveExchange(cid, turn.questionId, turn.assistantId, ex)
    val rec = db.exchangeRecords().listByMessages(listOf(turn.assistantId)).single()
    val refs = ExchangeCodec.refs(rec.messagesJson!!)
    assertEquals(3, refs.size)
    assertEquals(3, refs.map { it.attachmentId }.distinct().size)
    // Cancella i file su disco e rileggi: nessun crash, ripiego testuale e nessun nome file in chiaro (NB-03, fence != null).
    db.attachments().listByMessage(turn.questionId).forEach { File(it.path).delete() }
    val reloaded = repo.branch(cid, null).exchanges.single()
    val userParts = (reloaded.messages.first() as Message.User).parts
    assertTrue(userParts.all { it is ContentPart.Text })
    assertFalse(userParts.joinToString { (it as ContentPart.Text).text }.contains("segreto-non-fidato.pdf"))
  }

  @Test fun ramCacheReleasesOldAttachmentBytes() = runBlocking {
    // NB-10: dopo il turno 2, la `Conversation` in cache RAM non trattiene piu' i byte binari della foto del turno 1.
    val db = database("storia-ram-nb10.db")
    val catalogue = ModelCatalogue(listOf(ModelInfo("chat-finto", "Finto", ModelKind.CHAT, contextWindow = 1_000_000,
      supportsVision = true, supportsDocuments = true, visionVerified = true)), emptyList())
    val h = HistoryHarness(context, db, scope, catalogue = catalogue, providerId = ProviderId.GEMINI)
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Guarda la foto") { it.copy(attachments = listOf(photo())) }.answer)
    assertNotNull(h.ask(cid, "E dimmi di piu'").answer)
    val field = AssistantEngine::class.java.getDeclaredField("memoryConversations").apply { isAccessible = true }
    val map = field.get(h.engine) as Map<*, *>
    val cached = map[cid]!!
    val conv = cached.javaClass.getDeclaredField("conversation").apply { isAccessible = true }.get(cached) as dev.antigravity.fluidengine.ai.orchestrator.Conversation
    assertEquals(2, conv.exchanges.size)
    assertTrue("allegati vecchi ancora in RAM", conv.exchanges[0].attachments.isEmpty())
    assertTrue("parti binarie vecchie ancora in RAM", conv.exchanges[0].messages.none { m -> m is Message.User && m.hasBinaryParts })
  }

  /** Un "PDF" inventato di [size] byte con venti pagine dichiarate e un riempitivo che non e' base64. */
  private fun bigPdf(size: Int): PendingAttachment {
    val head = buildString {
      append("%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n2 0 obj << /Type /Pages /Count 20 >> endobj\n")
      repeat(20) { append("${it + 3} 0 obj << /Type /Page /Parent 2 0 R >> endobj\n") }
    }.toByteArray(Charsets.ISO_8859_1)
    val bytes = ByteArray(size) { i -> if (i < head.size) head[i] else ((i % 23) + 32).toByte() }
    return PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "relazione.pdf", bytes)
  }

  /** L'intestazione di un PNG vero (firma e IHDR) con un po' di dati. */
  private fun photo(): PendingAttachment {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
    out.write(byteArrayOf(0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52))
    fun int(v: Int) = out.write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()))
    int(1600); int(1200)
    out.write(byteArrayOf(8, 2, 0, 0, 0, 0, 0, 0, 0))
    out.write(ByteArray(40_000) { (it % 251).toByte() })
    return PendingAttachment(AttachmentKind.IMAGE, "image/png", "foto.png", out.toByteArray())
  }
}
