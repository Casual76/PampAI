package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Le versioni sul repository vero, con Room in memoria: domande, "rigenera", "modifica e rinvia",
 * le frecce, la storia per il modello, le versioni buttate, la cancellazione.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConversationsTreeRepositoryTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var repo: ConversationsRepository
  private var clock = 1_000L

  private fun tick(): Long {
    clock += 1_000
    return clock
  }

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json { ignoreUnknownKeys = true; encodeDefaults = true }, db)
  }

  @After
  fun tearDown() {
    db.close()
    File(context.filesDir, "attachments").deleteRecursively()
  }

  private suspend fun ask(conversation: Long, text: String, anchor: Anchor = Anchor.Continue, attachments: List<PendingAttachment> = emptyList(), answer: String? = "risposta a $text"): Turn {
    val turn = repo.startTurn(conversation, anchor, text, AskMode.TEXT, attachments, tick())
    if (answer != null) repo.complete(turn.assistantId, answer, emptyList())
    return turn
  }

  private suspend fun shown(conversation: Long) = repo.observeMessages(conversation).first()

  private suspend fun activeLeaf(conversation: Long) = db.conversations().get(conversation)?.activeLeafId

  private fun photo() = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto.jpg", byteArrayOf(1, 2, 3, 4))

  @Test fun `replay uses target branch not later images and retains earlier image for text replay`() = runBlocking {
    val c = repo.createConversation("branch", tick())
    val a = ask(c, "A")
    ask(c, "B image", attachments = listOf(photo()))
    val aContext = repo.replayContext(c, Anchor.Regenerate(a.assistantId), emptyList())
    assertTrue(aContext.first.isEmpty()); assertTrue(aContext.second.isEmpty())
    val d = repo.createConversation("earlier", tick())
    ask(d, "U1 image", attachments = listOf(photo()))
    val u2 = ask(d, "U2 text")
    ask(d, "later")
    val before = repo.replayContext(d, Anchor.Regenerate(u2.assistantId), emptyList())
    assertTrue(before.first.single().attachments.isNotEmpty())
    val turn = repo.startTurn(d, Anchor.Regenerate(u2.assistantId), "", AskMode.TEXT, emptyList(), tick())
    val dispatched = repo.exchanges(d, turn.questionId, 8)
    assertEquals(before.first.map { it.copy(attachments = emptyList()) }, dispatched.map { it.copy(attachments = emptyList()) })
    val beforeImage = before.first.single().attachments.single() as dev.antigravity.fluidengine.ai.provider.ContentPart.Image
    val sentImage = dispatched.single().attachments.single() as dev.antigravity.fluidengine.ai.provider.ContentPart.Image
    assertArrayEquals(beforeImage.bytes, sentImage.bytes)
  }

  @Test fun `silent discard retains cancelled version with reserved write before output`() = runBlocking {
    val c = repo.createConversation("write", tick())
    val original = ask(c, "create")
    val turn = ask(c, "", Anchor.Regenerate(original.assistantId), answer = null)
    val ledger = dev.pampa.pampai.core.assistant.receipts.OperationLedger(db)
    val call = dev.antigravity.fluidengine.ai.provider.ToolCall("one", "write", kotlinx.serialization.json.buildJsonObject {})
    val ex = ledger.attempt(c, turn.questionId.toString(), turn.assistantId, { true }).prepare(call)
    repo.discardVersion(turn)
    assertEquals(MessageStatus.CANCELLED, repo.message(turn.assistantId)!!.status)
    assertEquals(ex.operationId, db.operations().forMessage(turn.assistantId).single().operationId)
    try { ledger.attempt(c, turn.questionId.toString(), turn.assistantId + 1, { true }).prepare(call.copy(id = "retry")); throw AssertionError("second write") }
    catch (_: dev.pampa.pampai.core.assistant.receipts.PreviousOperationRequiresDecision) { }
  }

  @Test
  fun `le domande si attaccano in fondo al ramo mostrato`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    val first = ask(c, "uno")
    assertNull(first.historyLeafId)
    assertNull(first.previousLeafId)
    val second = ask(c, "due")
    assertEquals(first.assistantId, second.historyLeafId)
    assertEquals(first.assistantId, second.previousLeafId)
    assertEquals(listOf(first.userId, first.assistantId, second.userId, second.assistantId), shown(c).map { it.id })
    assertEquals(second.assistantId, activeLeaf(c))
    assertEquals(listOf(null, first.userId, first.assistantId, second.userId), shown(c).map { it.parentId })
  }

  @Test
  fun `rigenera aggiunge una sorella alla risposta e le frecce passano da un ramo all'altro`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    val first = ask(c, "uno")
    val second = ask(c, "due")
    val again = ask(c, "due", Anchor.Regenerate(second.assistantId), answer = "un'altra risposta")
    assertNull(again.userId)
    assertEquals(second.userId, again.questionId)
    assertEquals(first.assistantId, again.historyLeafId)
    assertEquals(second.assistantId, again.previousLeafId)

    val now = shown(c)
    assertEquals(listOf(first.userId, first.assistantId, second.userId, again.assistantId), now.map { it.id })
    assertEquals(Version(2, 2, second.assistantId, null), now.last().version)
    assertNull(now.first().version)

    // La freccia indietro: si torna alla prima risposta, e poi di nuovo alla seconda.
    repo.selectVersion(c, second.assistantId, now = tick())
    assertEquals(second.assistantId, shown(c).last().id)
    assertEquals(Version(1, 2, null, again.assistantId), shown(c).last().version)
    repo.selectVersion(c, again.assistantId, now = tick())
    assertEquals(again.assistantId, shown(c).last().id)

    // Rigenerare una risposta in mezzo apre un ramo nuovo senza toccare quelli sotto.
    val third = ask(c, "tre")
    val middle = ask(c, "due", Anchor.Regenerate(again.assistantId), answer = "terza versione")
    assertEquals(listOf(first.userId, first.assistantId, second.userId, middle.assistantId), shown(c).map { it.id })
    assertEquals(3, shown(c).last().version?.count)
    // Tornando sulla versione con il seguito, si riapre fino in fondo.
    repo.selectVersion(c, again.assistantId, now = tick())
    assertEquals(listOf(first.userId, first.assistantId, second.userId, again.assistantId, third.userId, third.assistantId), shown(c).map { it.id })
  }

  @Test
  fun `modifica e rinvia crea una domanda sorella con le copie degli allegati`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    val first = ask(c, "cosa c'e' in questa foto?", attachments = listOf(photo()))
    val edited = ask(c, "cosa c'e' in questa immagine?", Anchor.Edit(first.userId!!))
    assertNull(edited.historyLeafId)

    val now = shown(c)
    assertEquals(listOf(edited.userId, edited.assistantId), now.map { it.id })
    assertEquals(Version(2, 2, first.userId, null), now.first().version)
    // L'allegato e' un file nuovo, con gli stessi byte: cancellare un ramo non tocca l'altro.
    val original = repo.message(first.userId!!)!!.attachments.single()
    val copy = now.first().attachments.single()
    assertNotEquals(original.path, copy.path)
    assertArrayEquals(File(original.path).readBytes(), File(copy.path).readBytes())
    assertEquals(4, repo.pendingAttachmentsOf(edited.userId!!).single().bytes.size)

    // Un "modifica" con allegati nuovi li aggiunge a quelli di prima.
    val other = PendingAttachment(AttachmentKind.DOCUMENT, "text/plain", "nota.txt", "ciao".toByteArray())
    val withNew = ask(c, "e questa?", Anchor.Edit(first.userId!!), attachments = listOf(other))
    assertEquals(listOf(original.name, "nota.txt"), repo.message(withNew.userId!!)!!.attachments.map { it.name })
    val (_, sent) = repo.replayContext(c, Anchor.Edit(first.userId!!), listOf(other))
    assertEquals(listOf(original.name, "nota.txt"), sent.map { it.name })
  }

  /**
   * F12.pampai.6b3 (§ 3.4, § 9.3.4) · I suggerimenti di seguito stanno nella colonna dei chip (Room resta v15), come chip
   * `segue`: letti, vanno in `followUps` e non fra i `chips`; `complete` li riscrive tutti nello stesso JSON; la storia per il
   * modello non li mette fra i chip.
   */
  @Test fun followUpsApartFromActionChips() = runBlocking {
    val c = repo.createConversation("seguiti", tick())
    val turn = ask(c, "che tempo fa", answer = null)
    val apri = dev.antigravity.fluidengine.ai.orchestrator.AnswerChip("apri", "Meteo")
    // A mano, come lo scrivera' la R38: un `apri` e due `segue`.
    db.messages().complete(
      turn.assistantId, "Sole tutto il giorno.",
      """[{"id":"apri","value":"Meteo"},{"id":"segue","value":"E domani?"},{"id":"segue","value":"Fammi un esempio"}]""",
      MessageStatus.DONE.name,
    )
    val answer = shown(c).last()
    assertEquals(listOf(apri), answer.chips)
    assertEquals(listOf("E domani?", "Fammi un esempio"), answer.followUps.map { it.value })
    val exchangeBefore = repo.exchanges(c, null, limit = 8).single()
    assertEquals(listOf(apri), exchangeBefore.chips)
    assertEquals(listOf("E domani?", "Fammi un esempio"), exchangeBefore.followUps.map { it.value })
    val seguiti = listOf("Altro?", "E poi?").map { dev.antigravity.fluidengine.ai.orchestrator.AnswerChip("segue", it) }
    repo.complete(turn.assistantId, "Sole tutto il giorno.", listOf(apri), seguiti)
    val raw = checkNotNull(db.messages().get(turn.assistantId)?.chipsJson)
    assertTrue(raw, "\"apri\"" in raw && "Altro?" in raw && "E poi?" in raw)
    assertEquals(listOf(apri), shown(c).last().chips)
    assertEquals(seguiti, shown(c).last().followUps)
    val exchangeAfter = repo.exchanges(c, null, limit = 8).single()
    assertEquals(listOf(apri), exchangeAfter.chips)
    assertEquals(seguiti, exchangeAfter.followUps)
    // Senza seguiti, la colonna e' quella di prima.
    repo.complete(turn.assistantId, "Sole tutto il giorno.", listOf(apri))
    assertEquals(emptyList<dev.antigravity.fluidengine.ai.orchestrator.AnswerChip>(), shown(c).last().followUps)
  }

  @Test
  fun `la storia per il modello e' solo il cammino sopra la domanda`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    ask(c, "uno")
    val second = ask(c, "due")
    ask(c, "tre")
    // Rigenerando la risposta a "due", la storia e' solo "uno": ne' la risposta vecchia ne' "tre".
    val again = ask(c, "due", Anchor.Regenerate(second.assistantId), answer = null)
    assertEquals(listOf("uno"), repo.exchanges(c, again.questionId, limit = 8).map { it.question })
    // Un ramo nuovo dopo una modifica: la storia e' quella del ramo, non delle altre versioni.
    repo.complete(again.assistantId, "altra", emptyList())
    val fourth = ask(c, "quattro", answer = null)
    assertEquals(listOf("uno" to "risposta a uno", "due" to "altra"), repo.exchanges(c, fourth.questionId, limit = 8).map { it.question to it.answer })
    // Senza domanda: tutto il cammino attivo, con le sole risposte concluse.
    assertEquals(listOf("uno", "due"), repo.exchanges(c, null, limit = 8).map { it.question })
  }

  @Test
  fun `una risposta rigenerata e fermata senza testo si butta, una domanda modificata mai`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    ask(c, "uno")
    val second = ask(c, "due")
    val before = shown(c).map { it.id }

    val regenerated = ask(c, "due", Anchor.Regenerate(second.assistantId), answer = null)
    repo.addFailedRun(c, regenerated.assistantId, 0, 1, "cancelled", null)
    repo.discardVersion(regenerated)
    assertEquals(before, shown(c).map { it.id })
    assertEquals(second.assistantId, activeLeaf(c))
    assertNull(db.messages().get(regenerated.assistantId))
    assertTrue(db.runs().listByConversation(c).none { it.messageId == regenerated.assistantId })

    // Una modifica fermata: la domanda nuova resta, col suo allegato e la risposta fermata.
    val withPhoto = ask(c, "tre", attachments = listOf(photo()))
    val edited = ask(c, "tre bis", Anchor.Edit(withPhoto.userId!!), answer = null)
    val copied = repo.message(edited.userId!!)!!.attachments.single().path
    assertFalse(repo.discardVersion(edited))
    assertTrue(File(copied).exists())
    assertEquals("tre bis", db.messages().get(edited.userId!!)!!.text)
    assertEquals(edited.assistantId, activeLeaf(c))
    assertTrue(File(repo.message(withPhoto.userId!!)!!.attachments.single().path).exists())

    // Una versione che ha gia' detto qualcosa resta.
    val partial = ask(c, "tre", Anchor.Regenerate(withPhoto.assistantId), answer = null)
    repo.updatePartial(partial.assistantId, "Allora, ")
    repo.cancel(partial.assistantId, "Allora, ")
    repo.discardVersion(partial)
    assertEquals(partial.assistantId, activeLeaf(c))
  }

  @Test
  fun `le scritture di una colonna sola non riportano indietro la foglia scelta`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    val first = ask(c, "uno")
    val again = ask(c, "uno", Anchor.Regenerate(first.assistantId), answer = null)
    // Mentre la versione nuova sta ancora rispondendo, l'utente torna alla prima.
    repo.selectVersion(c, first.assistantId, now = tick())
    repo.setLoadedGroups(c, listOf("meteo"))
    repo.complete(again.assistantId, "finita", emptyList())
    repo.fail(again.assistantId, FailureKind.NETWORK, null)
    repo.touch(c, tick(), null)
    assertEquals(first.assistantId, activeLeaf(c))
    assertEquals(listOf("meteo"), repo.conversation(c)!!.loadedGroups)
    // "fail" senza parziale tiene il testo che c'era.
    assertEquals("finita", db.messages().get(again.assistantId)!!.text)
  }

  @Test
  fun `un risultato della ricerca in un altro ramo diventa il ramo mostrato`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    val first = ask(c, "uno")
    val hidden = ask(c, "parola rara", answer = "ecco")
    val edited = ask(c, "altro", Anchor.Edit(hidden.userId!!))
    assertTrue(shown(c).none { it.id == hidden.userId })
    assertEquals(c, repo.activateMessage(hidden.userId!!, now = tick()))
    assertEquals(listOf(first.userId, first.assistantId, hidden.userId, hidden.assistantId), shown(c).map { it.id })
    assertNull(repo.activateMessage(9_999))
    assertNotEquals(edited.assistantId, activeLeaf(c))
  }

  @Test
  fun `cancellare una conversazione porta via tutti i rami e i file`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    val first = ask(c, "uno", attachments = listOf(photo()))
    val edited = ask(c, "uno bis", Anchor.Edit(first.userId!!))
    ask(c, "uno", Anchor.Regenerate(first.assistantId))
    val files = listOf(first.userId!!, edited.userId!!).flatMap { repo.message(it)!!.attachments.map { a -> a.path } }
    assertEquals(2, files.size)
    files.forEach { assertTrue(File(it).exists()) }
    repo.delete(c)
    assertNull(repo.conversation(c))
    assertTrue(db.messages().listByConversation(c).isEmpty())
    assertTrue(db.attachments().listByConversation(c).isEmpty())
    files.forEach { assertFalse(File(it).exists()) }
  }

  @Test
  fun `rigenera o modifica su un messaggio che non c'e' falliscono senza lasciare niente`() = runBlocking {
    val c = repo.createConversation("prova", tick())
    ask(c, "uno")
    val before = db.messages().listByConversation(c).size
    val failures = listOf(Anchor.Regenerate(9_999), Anchor.Edit(9_999)).map { anchor ->
      runCatching { repo.startTurn(c, anchor, "x", AskMode.TEXT, listOf(photo()), tick()) }.exceptionOrNull()
    }
    failures.forEach { assertTrue(it is IllegalArgumentException) }
    assertEquals(before, db.messages().listByConversation(c).size)
    assertTrue(File(context.filesDir, "attachments").listFiles().orEmpty().isEmpty())
  }

  /**
   * F12.pampai.6b2 (N-15) · Una risposta fallita senza testo, poi «Riprova» riuscito: il tentativo fallito non e' una
   * versione, e la risposta si mostra senza frecce (prima «2/2»). Anche due tentativi falliti di fila se ne vanno insieme.
   */
  @Test fun failedEmptyAttemptIsNoVersion() = runBlocking {
    val c = repo.createConversation("riprova", tick())
    val first = ask(c, "domanda", answer = null)
    repo.fail(first.assistantId, FailureKind.RATE_LIMITED, null)
    repo.addFailedRun(c, first.assistantId, tick(), tick(), "error", "429")
    val second = ask(c, "", Anchor.Regenerate(first.assistantId), answer = null)
    repo.fail(second.assistantId, FailureKind.NETWORK, "")
    val third = ask(c, "", Anchor.Regenerate(second.assistantId))
    assertEquals(listOf(first.assistantId, second.assistantId).sorted(), repo.dropEmptyFailedSiblings(c, third.assistantId).sorted())
    val path = shown(c)
    assertEquals(listOf("domanda", "risposta a "), path.map { it.text })
    assertNull("nessuna freccia", path.last().version)
    assertTrue(db.runs().listByConversation(c).none { it.messageId == first.assistantId })
  }

  /** F12.pampai.6b2 (N-15) · Restano: un tentativo con del testo, uno con una scrittura nel registro, e niente se e' fallita. */
  @Test fun attemptsWithTextOrWriteStay() = runBlocking {
    val c = repo.createConversation("restano", tick())
    val first = ask(c, "domanda", answer = null)
    repo.fail(first.assistantId, FailureKind.NETWORK, "mezza risposta")
    val second = ask(c, "", Anchor.Regenerate(first.assistantId), answer = null)
    val ledger = dev.pampa.pampai.core.assistant.receipts.OperationLedger(db)
    val call = dev.antigravity.fluidengine.ai.provider.ToolCall("uno", "sveglia_imposta", kotlinx.serialization.json.buildJsonObject {})
    ledger.attempt(c, second.questionId.toString(), second.assistantId, { true }).prepare(call)
    repo.fail(second.assistantId, FailureKind.NETWORK, null)
    val retry = ask(c, "", Anchor.Regenerate(second.assistantId), answer = null)
    repo.fail(retry.assistantId, FailureKind.NETWORK, null)
    assertTrue("una risposta fallita non toglie niente", repo.dropEmptyFailedSiblings(c, retry.assistantId).isEmpty())
    val done = ask(c, "", Anchor.Regenerate(retry.assistantId))
    assertEquals(listOf(retry.assistantId), repo.dropEmptyFailedSiblings(c, done.assistantId))
    assertEquals("2 versioni restano: il testo a meta' e la scrittura, piu' la riuscita", 3, shown(c).last().version?.count)
  }

  /**
   * Giro 1 di correzioni (nota 7) · Un tentativo tolto se ne va coi **file** dei suoi allegati, non solo con le righe; e il suo
   * limite del giorno (Groq, «requests per day») resta sulla corsa della risposta riuscita, dove lo legge «Usa ‹servizio›».
   * Un limite al minuto no: passa.
   */
  @Test fun droppedAttemptKeepsDayLimitOnly() = runBlocking {
    val c = repo.createConversation("limite", tick())
    val first = ask(c, "domanda", answer = null)
    repo.fail(first.assistantId, FailureKind.RATE_LIMITED, null)
    repo.addFailedRun(c, first.assistantId, tick(), tick(), "failed", "429",
      failure = FailureDetail(dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ, dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED, 429,
        "Rate limit reached for model `modello-di-prova` on requests per day (RPD): Limit 1000, Used 1000, Requested 1."))
    val file = File(context.filesDir, "attachments/tentativo-inventato.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
    db.attachments().insert(AttachmentEntity(messageId = first.assistantId, kind = AttachmentKind.IMAGE.name, mime = "image/png", name = "tentativo.png", path = file.path, bytes = 3))
    val second = ask(c, "", Anchor.Regenerate(first.assistantId), answer = null)
    repo.fail(second.assistantId, FailureKind.RATE_LIMITED, null)
    repo.addFailedRun(c, second.assistantId, tick(), tick(), "failed", "429",
      failure = FailureDetail(dev.antigravity.fluidengine.ai.provider.ProviderId.OPENROUTER, dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED, 429,
        "Rate limit exceeded: free-models-per-min."))
    val done = ask(c, "", Anchor.Regenerate(second.assistantId))
    repo.addFailedRun(c, done.assistantId, tick(), tick(), "ok", null)
    assertEquals(2, repo.dropEmptyFailedSiblings(c, done.assistantId).size)
    assertFalse("il file del tentativo tolto", file.exists())
    assertTrue(db.attachments().listByMessages(listOf(first.assistantId)).isEmpty())
    val kept = repo.observeRuns(c).first().single { it.messageId == done.assistantId }
    assertEquals("il limite del giorno resta, quello al minuto no", listOf(dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ), kept.dayLimitedBefore)
  }

  /**
   * Giro 1 di correzioni (rilievo 4) · Il testo da riscrivere con una variante ([ConversationsRepository.rewriteSourceOf]):
   * c'e' per una risposta riuscita qualunque, **non** per un turno privato o di ricerca, uno scambio col sigillo, una risposta
   * non riuscita o di un'altra conversazione. Se una di queste righe si toglie, la prova cade.
   */
  @Test fun rewriteSourceSkipsPrivateAndFenced() = runBlocking {
    val c = repo.createConversation("varianti", tick())
    val plain = ask(c, "uno")
    assertEquals("risposta a uno", repo.rewriteSourceOf(c, plain.assistantId))
    listOf("private", "research", "privacy_invalidated").forEach { outcome ->
      val turn = ask(c, outcome)
      repo.addFailedRun(c, turn.assistantId, tick(), tick(), outcome, null)
      assertNull("turno $outcome", repo.rewriteSourceOf(c, turn.assistantId))
    }
    val fenced = ask(c, "sigillo")
    db.exchangeRecords().upsert(ExchangeRecordEntity(fenced.assistantId, c, null, "sigillo-inventato"))
    assertNull("scambio col sigillo", repo.rewriteSourceOf(c, fenced.assistantId))
    val stopped = ask(c, "fermata", answer = null)
    repo.cancel(stopped.assistantId, "mezza risposta")
    assertNull("risposta fermata", repo.rewriteSourceOf(c, stopped.assistantId))
    val failed = ask(c, "fallita", answer = null)
    repo.fail(failed.assistantId, FailureKind.NETWORK, "mezza risposta")
    assertNull("risposta fallita", repo.rewriteSourceOf(c, failed.assistantId))
    val other = repo.createConversation("altra", tick())
    assertNull("un'altra conversazione", repo.rewriteSourceOf(other, plain.assistantId))
    assertNull("la domanda non e' una risposta", repo.rewriteSourceOf(c, plain.questionId))
  }
}
