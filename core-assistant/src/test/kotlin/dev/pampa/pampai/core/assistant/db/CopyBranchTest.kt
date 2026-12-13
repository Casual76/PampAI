package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.Exchange
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.ToolOperationRef
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.bridge.SourceBridgeCalls
import dev.pampa.pampai.core.assistant.bridge.SourceFixture
import dev.pampa.pampai.core.assistant.bridge.originalPlaylist
import dev.pampa.pampai.core.assistant.bridge.readSignedPlaylist
import dev.pampa.pampai.core.assistant.bridge.sourceCatalog
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.receipts.PreviousOperationRequiresDecision
import dev.pampa.pampai.core.assistant.receipts.toReceipt
import dev.pampa.pampai.core.assistant.memory.SharedMessageProvenance
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2-bis (§§ 6.1–6.6, 6.8, § 9.5) · «Nuova chat da qui» sul repository vero, con Room in memoria: cosa si copia
 * (solo il ramo mostrato), gli allegati coi file loro, la storia lunga coi riferimenti rifatti, i passaggi senza gettoni, le
 * scritture del registro per linea, la condivisione non confermata, le temporanee con `keep`, la ricerca, gli errori a meta'
 * (anche il disco pieno), il segno del ramo e la chat di partenza rinominata o cancellata. Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CopyBranchTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var repo: ConversationsRepository
  private var clock = 1_000L

  private fun tick(): Long {
    clock += 1_000
    return clock
  }

  private val attachmentsDir get() = File(context.filesDir, "attachments")

  @Before
  fun setUp() {
    attachmentsDir.deleteRecursively()
    context.getSharedPreferences(SharedMessageProvenance.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json { ignoreUnknownKeys = true; encodeDefaults = true }, db)
  }

  @After
  fun tearDown() {
    db.close()
    attachmentsDir.deleteRecursively()
  }

  private suspend fun ask(conversation: Long, text: String, anchor: Anchor = Anchor.Continue, attachments: List<PendingAttachment> = emptyList(), answer: String? = "risposta a $text"): Turn {
    val turn = repo.startTurn(conversation, anchor, text, AskMode.TEXT, attachments, tick())
    if (answer != null) repo.complete(turn.assistantId, answer, emptyList())
    return turn
  }

  private fun photo(bytes: ByteArray = byteArrayOf(1, 2, 3, 4), name: String = "foto-finta.jpg") = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", name, bytes)

  private suspend fun shown(conversation: Long) = repo.observeMessages(conversation).first()

  private fun files(): Set<String> = attachmentsDir.listFiles().orEmpty().map { it.absolutePath }.toSet()

  private suspend fun copied(conversation: Long, answer: Long): Long {
    val result = repo.copyBranch(conversation, answer, tick())
    assertTrue("$result", result is CopyResult.Copied)
    return (result as CopyResult.Copied).conversationId
  }

  private fun log(provider: ProviderId = ProviderId.GROQ) = AiRequestLog(
    tick(), "domanda finta", AskMode.TEXT, provider, "modello-finto", emptyList(), emptyList(), false, emptyList(), 1,
    dev.antigravity.fluidengine.ai.provider.Usage(100, 20, 120, 0.002), 1, "ok", null, null, 0,
  )

  /** § 9.5.1, § 9.5.11–12 · Solo il cammino mostrato, la catena dei padri, la foglia, il titolo e il segno del ramo, le ore. */
  @Test
  fun copiesOnlyTheShownPath() = runBlocking {
    val c = repo.createConversation("Ricetta finta della carbonara", tick())
    repo.rename(c, "Ricetta finta della carbonara", auto = false)
    repo.setPinned(c, true)
    repo.setPlugin(c, "meteo")
    val first = ask(c, "Uno")
    val second = ask(c, "Due", answer = "prima versione di due")
    val sister = ask(c, "Due", anchor = Anchor.Regenerate(second.assistantId), answer = "seconda versione di due")
    ask(c, "Tre")
    repo.selectVersion(c, sister.assistantId, tick())
    db.messages().setMemoryNotices(sister.assistantId, "[{\"id\":\"card-finta\"}]")
    val now = tick()
    val result = repo.copyBranch(c, sister.assistantId, now) as CopyResult.Copied
    val copy = repo.conversation(result.conversationId)!!
    val messages = db.messages().listByConversation(copy.id)
    assertEquals(listOf("Uno", "risposta a Uno", "Due", "seconda versione di due"), messages.map { it.text })
    assertEquals("la catena dei padri", listOf(null) + messages.dropLast(1).map { it.id }, messages.map { it.parentId })
    assertEquals(messages.last().id, db.conversations().get(copy.id)?.activeLeafId)
    assertEquals(listOf("Uno", "risposta a Uno", "Due", "seconda versione di due"), shown(copy.id).map { it.text })
    assertEquals("ore di prima", listOf(first.questionId, first.assistantId, second.questionId, sister.assistantId).map { db.messages().get(it)!!.createdAtMillis }, messages.map { it.createdAtMillis })
    assertNull("le card dei ricordi restano di la'", messages.last().memoryNoticesJson)
    // D-2 · lo stesso titolo, che Aria non rinomina; il ramo.
    assertEquals("Ricetta finta della carbonara", copy.title)
    assertTrue(copy.autoTitled)
    assertEquals(c, copy.forkedFromId)
    assertEquals("Ricetta finta della carbonara", copy.forkedFromTitle)
    assertTrue(copy.isBranch)
    assertFalse("non fissata", copy.pinned)
    assertEquals("meteo", copy.plugin)
    assertEquals(now, copy.createdAtMillis)
    assertEquals(now, copy.updatedAtMillis)
    assertEquals("la copia sta in cima al cassetto", copy.id, repo.observeConversations().first().filter { !it.pinned }.first().id)
    assertEquals(0, result.missingAttachments)
    assertFalse("l'originale non e' un ramo", repo.conversation(c)!!.isBranch)
  }

  /** § 9.5.11 · Non su una risposta fallita, non su un cammino con qualcosa in corso, non su una domanda. */
  @Test
  fun onlyFromAFinishedAnswer() = runBlocking {
    val c = repo.createConversation("Fallita finta", tick())
    val done = ask(c, "Uno")
    val failed = repo.startTurn(c, Anchor.Continue, "Due", AskMode.TEXT, emptyList(), tick())
    repo.fail(failed.assistantId, dev.antigravity.fluidengine.ai.orchestrator.FailureKind.NETWORK, null)
    assertEquals(CopyResult.Failed(CopyFailure.COPY), repo.copyBranch(c, failed.assistantId, tick()))
    assertEquals(CopyResult.Failed(CopyFailure.COPY), repo.copyBranch(c, done.questionId, tick()))
    val d = repo.createConversation("In corso finta", tick())
    val open = repo.startTurn(d, Anchor.Continue, "Uno", AskMode.TEXT, emptyList(), tick())
    assertEquals(CopyResult.Failed(CopyFailure.COPY), repo.copyBranch(d, open.assistantId, tick()))
    assertEquals("nessuna chat nuova", 2, db.conversations().observeCount().first())
  }

  /** § 9.5.2 · Gli scambi salvati coi riferimenti rifatti (`branch()` ritrova il file della copia) e il riassunto del ramo. */
  @Test
  fun recordsAndSummaryFollowTheCopy() = runBlocking {
    val c = repo.createConversation("Storia lunga finta", tick())
    val one = ask(c, "Uno")
    val bytes = byteArrayOf(9, 8, 7, 6, 5)
    val two = ask(c, "Due con foto", attachments = listOf(photo(bytes)))
    repo.saveExchange(c, two.questionId, two.assistantId, Exchange("Due con foto", "risposta a Due con foto", emptyList(), ProviderId.GROQ, clock,
      messages = listOf(dev.antigravity.fluidengine.ai.provider.Message.User(listOf(ContentPart.Text("Due con foto"), ContentPart.Image(bytes, "image/jpeg"))),
        dev.antigravity.fluidengine.ai.provider.Message.Assistant("risposta a Due con foto"))))
    db.branchSummaries().upsert(BranchSummaryEntity(one.assistantId, c, "Riassunto finto", 1, clock, "Uno", true))
    val copy = copied(c, two.assistantId)
    val copyAttachment = db.attachments().listByConversation(copy).single()
    val copyAnswer = shown(copy).last().id
    val record = db.exchangeRecords().get(copyAnswer)!!
    assertEquals(copy, record.conversationId)
    assertEquals("il riferimento e' l'allegato della copia", listOf(copyAttachment.id), ExchangeCodec.refs(record.messagesJson!!).map { it.attachmentId })
    val branch = repo.branch(copy, null)
    val image = branch.exchanges.last().messages.filterIsInstance<dev.antigravity.fluidengine.ai.provider.Message.User>().single().parts
      .filterIsInstance<ContentPart.Image>().single()
    assertArrayEquals("branch() ritrova il file della copia", bytes, image.bytes)
    assertNotNull("il riassunto del ramo vale anche nella copia", branch.summary)
    assertEquals("Riassunto finto", branch.summary!!.text)
    assertEquals(copy, db.branchSummaries().listByConversation(copy).single().conversationId)
  }

  /** § 9.5.3 · File nuovi, percorsi diversi, stessi byte; cancellando una delle due chat i file dell'altra restano. */
  @Test
  fun attachmentsAreCopiedFiles() = runBlocking {
    val c = repo.createConversation("Allegati finti", tick())
    val turn = ask(c, "Guarda", attachments = listOf(photo(byteArrayOf(4, 4, 4)), photo(byteArrayOf(5, 5), "seconda.jpg")))
    val copy = copied(c, turn.assistantId)
    val original = db.attachments().listByConversation(c).sortedBy { it.name }
    val copies = db.attachments().listByConversation(copy).sortedBy { it.name }
    assertEquals(original.map { it.name }, copies.map { it.name })
    original.zip(copies).forEach { (a, b) ->
      assertNotEquals(a.path, b.path)
      assertNotEquals(a.id, b.id)
      assertArrayEquals(File(a.path).readBytes(), File(b.path).readBytes())
      assertEquals(a.bytes, b.bytes)
    }
    repo.delete(c)
    assertTrue("i file della copia restano", copies.all { File(it.path).isFile })
    assertTrue(original.none { File(it.path).exists() })
    // E viceversa.
    val again = copied(copy, shown(copy).last().id)
    repo.delete(again)
    assertTrue("i file della chat di partenza restano", copies.all { File(it.path).isFile })
  }

  /** § 9.5.4 · I passaggi copiati con gettoni e costo a null: i totali non cambiano (solo passaggi e chat contano uno in piu'). */
  @Test
  fun runsCopiedWithoutTokens() = runBlocking {
    val c = repo.createConversation("Costi finti", tick())
    val one = ask(c, "Uno")
    val two = ask(c, "Due")
    repo.addRun(c, one.assistantId, log(), tick(), "ok", null, emptyList(), 120, 8000)
    repo.addRun(c, two.assistantId, log(ProviderId.GEMINI), tick(), "ok", null, emptyList(), 140, 8000)
    repo.associateResearch(two, "lavoro-finto", tick())
    val before = repo.observeTotals().first()
    val copy = copied(c, two.assistantId)
    val after = repo.observeTotals().first()
    assertEquals(before.tokens, after.tokens)
    assertEquals(before.costUsd, after.costUsd, 0.0)
    assertEquals(before.conversations + 1, after.conversations)
    assertEquals("due passaggi, non il segno della ricerca in sospeso", before.runs + 2, after.runs)
    val runs = repo.observeRuns(copy).first()
    assertEquals(listOf(ProviderId.GROQ, ProviderId.GEMINI), runs.map { it.provider })
    assertTrue(runs.all { it.promptTokens == null && it.completionTokens == null && it.costUsd == null })
    assertEquals(listOf(120, 140), runs.map { it.contextTokens })
    assertNotNull(repo.runFor(copy, shown(copy).last().id))
  }

  /** § 9.5.5 · Un turno privato copiato resta fuori dalla storia e dalla ricerca senza i privati, come nell'originale. */
  @Test
  fun privateTurnStaysPrivate() = runBlocking {
    val c = repo.createConversation("Privata finta", tick())
    ask(c, "Domanda pubblica sulla pizza")
    val secret = ask(c, "Domanda privata sul mirtillo", answer = "risposta privata sul mirtillo")
    repo.addFailedRun(c, secret.assistantId, tick(), tick(), "private", null)
    val copy = copied(c, secret.assistantId)
    assertEquals(listOf("Domanda pubblica sulla pizza"), repo.branch(copy, null).exchanges.map { it.question })
    assertEquals(listOf("private"), repo.observeRuns(copy).first().filter { it.messageId == shown(copy).last().id }.map { it.outcome })
    assertTrue(repo.search("mirtillo", includePrivate = false).none { it.conversationId == copy })
    assertTrue("con i privati la copia si trova", repo.search("mirtillo").any { it.conversationId == copy })
  }

  /**
   * § 9.5.6 (§ 6.3b, B2) · Le scritture del registro delle domande copiate, **per linea** e in ogni stato (anche quella di una
   * versione sorella non copiata), coi quattro campi nuovi e il resto uguale. Non le letture, ne' le chiamate ai servizi, ne'
   * i consumi. La card della ricevuta sta sotto la risposta copiata che l'ha fatta, e non sotto una che non l'ha fatta.
   */
  @Test
  fun ledgerWritesCopiedPerLineage() = runBlocking {
    val c = repo.createConversation("Sveglie finte", tick())
    val one = ask(c, "Sveglia alle 7")
    val sister = ask(c, "Sveglia alle 7", anchor = Anchor.Regenerate(one.assistantId), answer = "altra versione")
    val two = ask(c, "Sveglia alle 8")
    repo.selectVersion(c, one.assistantId, tick())
    val shownTwo = ask(c, "Sveglia alle 8 (ramo mostrato)")
    fun write(id: String, lineage: Long, message: Long, state: String, isWrite: Boolean = true) =
      OperationEntity(id, c, lineage.toString(), message, "tentativo-$id", "impronta-$id", "sveglia_imposta", "{\"ora\":\"07:00\"}", isWrite, state, 10, 20, "uscita $id", "{\"esito\":\"$id\"}")
    val rows = listOf(
      write("fatta", one.questionId, one.assistantId, "COMPLETED"),
      write("incerta", one.questionId, one.assistantId, "UNCERTAIN"),
      write("sorella", one.questionId, sister.assistantId, "DISPATCHED"),
      write("lettura", one.questionId, one.assistantId, "ACCEPTED", isWrite = false),
      write("altro-ramo", two.questionId, two.assistantId, "COMPLETED"),
      write("seconda", shownTwo.questionId, shownTwo.assistantId, "PARTIAL"),
    )
    rows.forEach { assertNotEquals(-1L, db.operations().reserve(it)) }
    db.dispatches().insert(DispatchAuditEntity(attemptId = "tentativo-finto", conversationId = c, messageId = one.assistantId, atMillis = 1, provider = "groq", model = "modello-finto", requested = "x", resolved = "x", effective = null, support = "x", adaptation = null))
    val copy = copied(c, shownTwo.assistantId)
    val path = shown(copy)
    val (q1, a1, q2, a2) = path.map { it.id }
    val copiedRows = db.operations().writesOf(copy)
    assertEquals("solo le scritture delle domande copiate, per linea", setOf("fatta", "incerta", "sorella", "seconda"), copiedRows.map { it.outputText!!.removePrefix("uscita ") }.toSet())
    copiedRows.forEach { row ->
      val original = rows.single { it.outputText == row.outputText }
      assertTrue("operationId nuovo", row.operationId !in rows.map { it.operationId })
      assertEquals(copy, row.conversationId)
      assertEquals(original.copy(operationId = row.operationId, conversationId = copy, lineageId = row.lineageId, messageId = row.messageId), row)
    }
    fun rowOf(name: String) = copiedRows.single { it.outputText == "uscita $name" }
    assertEquals(q1.toString(), rowOf("fatta").lineageId)
    assertEquals(a1, rowOf("fatta").messageId)
    assertEquals(a1, rowOf("incerta").messageId)
    assertEquals("la sorella non copiata: la domanda nuova", q1, rowOf("sorella").messageId)
    assertEquals(q2.toString(), rowOf("seconda").lineageId)
    assertEquals(a2, rowOf("seconda").messageId)
    assertTrue("nessuna lettura copiata", db.operations().observe(copy).first().all { it.isWrite })
    assertTrue("niente chiamate ai servizi", path.all { db.dispatches().forMessage(it.id).isEmpty() })
    // Le card: sotto la risposta che l'ha fatta; la scrittura della sorella non mette una card.
    assertEquals(setOf("fatta", "incerta"), path[1].receipts.map { it.text.removePrefix("uscita ") }.toSet())
    assertEquals(setOf("seconda"), path[3].receipts.map { it.text.removePrefix("uscita ") }.toSet())
  }

  /** § 9.5.7 · Una domanda condivisa non confermata resta segnata nella copia; senza il segno la copia non resta. */
  @Test
  fun sharedQuestionStaysGuarded() = runBlocking {
    val c = repo.createConversation("Condivisa finta", tick(), source = "share")
    val one = ask(c, "Testo condiviso finto")
    val two = ask(c, "Domanda mia")
    val provenance = SharedMessageProvenance(context)
    provenance.markShared(c, one.questionId)
    val copy = copied(c, two.assistantId)
    val (q1, _, q2) = shown(copy).map { it.id }
    assertTrue("la domanda condivisa resta condivisa", provenance.isShared(copy, q1))
    assertFalse(provenance.isShared(copy, q2))
    assertEquals("share", repo.conversation(copy)!!.source)
    assertTrue(repo.isFirstUserMessage(copy, q1))
    // Il segno non si scrive: la copia non resta, ne' i suoi file.
    val withPhoto = ask(c, "Con foto", attachments = listOf(photo()))
    val before = files()
    repo.markShared = { _, _ -> false }
    assertEquals(CopyResult.Failed(CopyFailure.COPY), repo.copyBranch(c, withPhoto.assistantId, tick()))
    assertEquals("nessuna chat nuova", listOf(c, copy).sorted(), repo.observeConversations().first().map { it.id }.sorted())
    assertEquals("nessun file nuovo", before, files())
  }

  /**
   * § 9.5.8 (§ 6.6) · La copia di una temporanea e' temporanea; `deleteTemporary(keep)` butta l'originale e tiene la copia
   * (il suo `forkedFromId` va a NULL, «Continuata da» resta); senza `keep`, come prima, se ne vanno tutte.
   */
  @Test
  fun temporaryCopyKeptByKeep() = runBlocking {
    val c = repo.createConversation("Temporanea finta", tick(), temporary = true)
    val turn = ask(c, "Uno")
    val copy = copied(c, turn.assistantId)
    assertTrue(repo.conversation(copy)!!.temporary)
    assertEquals(listOf(c), repo.deleteTemporary(keep = copy))
    assertNull(repo.conversation(c))
    val kept = repo.conversation(copy)!!
    assertNull(kept.forkedFromId)
    assertEquals("Temporanea finta", kept.forkedFromTitle)
    assertEquals(ForkOrigin(null, "Temporanea finta"), ForkOrigin.of(kept) { repo.conversation(it) })
    assertEquals(listOf(copy), repo.deleteTemporary())
    assertNull(repo.conversation(copy))
  }

  /** § 9.5.9 · La ricerca trova la copia col segno del ramo; una copia temporanea no. */
  @Test
  fun searchFindsTheBranch() = runBlocking {
    val c = repo.createConversation("Gatti finti", tick())
    val turn = ask(c, "Come si chiama il gatto zebrato?", answer = "Il gatto zebrato si chiama Ottavio")
    val copy = copied(c, turn.assistantId)
    val hits = repo.search("Ottavio")
    assertTrue(hits.toString(), hits.any { it.conversationId == copy && it.isBranch && it.forkedFromId == c })
    assertTrue(hits.any { it.conversationId == c && !it.isBranch })
    val t = repo.createConversation("Temporanea finta", tick(), temporary = true)
    val temp = ask(t, "Il pesce palla si chiama Gedeone?", answer = "Si', Gedeone")
    val tempCopy = copied(t, temp.assistantId)
    assertTrue(repo.search("Gedeone").none { it.conversationId == tempCopy || it.conversationId == t })
  }

  /** § 9.5.10 · Un errore dentro la transazione: nessuna riga nuova, nessun file nuovo rimasto. */
  @Test
  fun failureMidCopyLeavesNothing() = runBlocking {
    val c = repo.createConversation("Errore finto", tick())
    val turn = ask(c, "Con foto", attachments = listOf(photo()))
    val before = files()
    val messages = db.messages().listByConversation(c).size
    repo.beforeCopyCommit = { throw IllegalStateException("DAO finto che lancia") }
    assertEquals(CopyResult.Failed(CopyFailure.COPY), repo.copyBranch(c, turn.assistantId, tick()))
    assertEquals(listOf(c), repo.observeConversations().first().map { it.id })
    assertEquals(messages, db.messages().listByConversation(c).size)
    assertTrue(db.attachments().listByConversation(c).size == 1)
    assertEquals("nessun file nuovo", before, files())
  }

  /** § 9.5.10 · Il disco pieno a meta' (`ENOSPC`): nessuna riga, nessun file copiato ne' a meta', l'errore «spazio». */
  @Test
  fun fullDiskStopsTheWholeCopy() = runBlocking {
    val c = repo.createConversation("Disco finto", tick())
    val turn = ask(c, "Tre foto", attachments = listOf(photo(byteArrayOf(1)), photo(byteArrayOf(2), "b.jpg"), photo(byteArrayOf(3), "c.jpg")))
    val before = files()
    var copies = 0
    repo.branchFiles = object : BranchFiles {
      override fun usableSpace(dir: File) = Long.MAX_VALUE
      override fun copy(from: File, to: File): Boolean {
        if (++copies == 2) {
          to.writeBytes(byteArrayOf(0))
          throw IOException("write failed: ENOSPC (No space left on device)")
        }
        return BranchFiles.Disk.copy(from, to)
      }
    }
    assertEquals(CopyResult.Failed(CopyFailure.SPACE), repo.copyBranch(c, turn.assistantId, tick()))
    assertEquals(2, copies)
    assertEquals(listOf(c), repo.observeConversations().first().map { it.id })
    assertEquals("nessun file copiato ne' a meta'", before, files())
    // Un altro errore di scrittura: «copia».
    copies = 0
    repo.branchFiles = object : BranchFiles {
      override fun usableSpace(dir: File) = Long.MAX_VALUE
      override fun copy(from: File, to: File): Boolean = throw IOException("errore finto di scrittura")
    }
    assertEquals(CopyResult.Failed(CopyFailure.COPY), repo.copyBranch(c, turn.assistantId, tick()))
    assertEquals(before, files())
  }

  /** § 9.5.10 (§ 6.2.1) · Con lo spazio libero sotto la somma dei byte × 1,1 non comincia nemmeno. */
  @Test
  fun lowSpaceDoesNotStart() = runBlocking {
    val c = repo.createConversation("Spazio finto", tick())
    val turn = ask(c, "Foto", attachments = listOf(photo(ByteArray(1000) { 1 })))
    var copies = 0
    var free = 1_099L
    repo.branchFiles = object : BranchFiles {
      override fun usableSpace(dir: File) = free
      override fun copy(from: File, to: File): Boolean { copies++; return BranchFiles.Disk.copy(from, to) }
    }
    assertEquals(CopyResult.Failed(CopyFailure.SPACE), repo.copyBranch(c, turn.assistantId, tick()))
    assertEquals("non comincia", 0, copies)
    free = 1_100L
    assertTrue(repo.copyBranch(c, turn.assistantId, tick()) is CopyResult.Copied)
  }

  /** § 9.5.10 · Un allegato che non c'e' piu': la copia nasce senza quella riga, il riferimento nel record e' -1, e si conta. */
  @Test
  fun missingFileIsSkippedAndCounted() = runBlocking {
    val c = repo.createConversation("File sparito finto", tick())
    val bytes = byteArrayOf(7, 7, 7)
    val turn = ask(c, "Due foto", attachments = listOf(photo(bytes), photo(byteArrayOf(8, 8), "resta.jpg")))
    repo.saveExchange(c, turn.questionId, turn.assistantId, Exchange("Due foto", "risposta a Due foto", emptyList(), ProviderId.GROQ, clock,
      messages = listOf(dev.antigravity.fluidengine.ai.provider.Message.User(listOf(ContentPart.Text("Due foto"), ContentPart.Image(bytes, "image/jpeg"), ContentPart.Image(byteArrayOf(8, 8), "image/jpeg"))))))
    File(db.attachments().listByConversation(c).single { it.name == "foto-finta.jpg" }.path).delete()
    val result = repo.copyBranch(c, turn.assistantId, tick()) as CopyResult.Copied
    assertEquals(1, result.missingAttachments)
    val rows = db.attachments().listByConversation(result.conversationId)
    assertEquals(listOf("resta.jpg"), rows.map { it.name })
    val record = db.exchangeRecords().get(shown(result.conversationId).last().id)!!
    assertEquals(listOf(-1L, rows.single().id), ExchangeCodec.refs(record.messagesJson!!).map { it.attachmentId })
  }

  /**
   * § 9.5.13 (D-5) · La chat di partenza rinominata: il nome nuovo; la copia rinominata resta un ramo; la chat di partenza
   * cancellata: `forkedFromId` a NULL nella stessa cancellazione, il nome di allora resta; un ramo di un ramo punta al
   * genitore diretto.
   */
  @Test
  fun originRenamedOrDeleted() = runBlocking {
    val c = repo.createConversation("Nome di prima", tick())
    val turn = ask(c, "Uno")
    val copy = copied(c, turn.assistantId)
    repo.rename(c, "Nome nuovo", auto = false)
    assertEquals(ForkOrigin(c, "Nome nuovo"), ForkOrigin.of(repo.conversation(copy)) { repo.conversation(it) })
    repo.rename(copy, "La mia copia", auto = false)
    val renamed = repo.conversation(copy)!!
    assertEquals("La mia copia", renamed.title)
    assertTrue(renamed.isBranch)
    val grandchild = copied(copy, shown(copy).last().id)
    assertEquals("un ramo di un ramo punta al genitore", copy, repo.conversation(grandchild)!!.forkedFromId)
    assertEquals("La mia copia", repo.conversation(grandchild)!!.forkedFromTitle)
    val origins = ForkOrigin.observe(repo.observeConversation(copy), repo::observeConversation)
    assertEquals(ForkOrigin(c, "Nome nuovo"), origins.first())
    repo.delete(c)
    val after = repo.conversation(copy)!!
    assertNull(after.forkedFromId)
    assertEquals("Nome di prima", after.forkedFromTitle)
    assertTrue("resta un ramo", after.isBranch)
    val origin = ForkOrigin.of(after) { repo.conversation(it) }!!
    assertTrue(origin.deleted)
    assertEquals("Nome di prima", origin.shownTitle)
    assertEquals(ForkOrigin(null, "Nome di prima"), origins.first())
    assertEquals(copy, repo.conversation(grandchild)!!.forkedFromId)
    // Un titolo vuoto si mostra «una chat senza titolo».
    assertEquals(ForkOrigin.UNTITLED, ForkOrigin(null, "  ").shownTitle)
  }

  /** Una playlist fatta con Fluidify nella chat [c], dal registro vero: la ricevuta `COMPLETED` col suo `operation.id`. */
  private suspend fun playlistMade(c: Long, turn: Turn): String {
    val call = ToolCall("crea", "fluidify_playlist_create", buildJsonObject { put("account", "alice"); put("name", "Playlist finta") })
    val attempt = OperationLedger(db).attempt(c, turn.questionId.toString(), turn.assistantId, { it == call.name })
    val identity = attempt.prepare(call)
    attempt.onOutput(call, identity, ToolOutput("Playlist finta creata", result = originalPlaylist().copy(outcome = ToolOutcome.COMPLETED, operation = ToolOperationRef(identity.operationId, "fluidify"))))
    return identity.operationId
  }

  /**
   * Giro 2 (verifica 3, rilievo 1) · La ricevuta di una playlist copiata e' della sua riga (`operation.id` = l'id nuovo): toccata
   * nella copia, la card si rilegge legata alla ricevuta (`‹id nuovo›:read:playlist_details`) e resta fatta. L'originale non cambia.
   */
  @Test
  fun copiedPlaylistCardRereads() = runBlocking {
    val c = repo.createConversation("Playlist finta", tick())
    val turn = ask(c, "Fammi una playlist")
    val made = playlistMade(c, turn)
    val copy = copied(c, turn.assistantId)
    val row = db.operations().writesOf(copy).single()
    assertNotEquals(made, row.operationId)
    val receipt = row.toReceipt()
    assertEquals("la ricevuta e' della riga copiata", row.operationId, receipt.result.operation?.id)
    assertEquals("fluidify", receipt.result.operation?.source)
    assertEquals("l'originale non cambia", made, db.operations().get(made)!!.toReceipt().result.operation?.id)
    val fake = SourceFixture()
    val catalog = sourceCatalog()
    val fresh = readSignedPlaylist(SourceBridgeCalls(fake, catalog), catalog.authority, receipt.result, row.operationId)
    assertNull("${fresh.error}", fresh.error)
    assertEquals(ToolOutcome.COMPLETED, fresh.outcome)
    assertTrue("la rilettura legata alla ricevuta: ${fake.invocations}", fake.invocations.any { it.first == "playlist_details" && it.third == "${row.operationId}:read:playlist_details" })
    assertTrue(fake.invocations.none { it.first == "playlist_create" })
  }

  /**
   * Giro 2 (verifica 3, rilievo 1) · Con la ricevuta rifatta la barriera regge: nella copia una nuova `playlist_create` sulla
   * stessa linea si ferma (`PreviousOperationRequiresDecision` sulla riga copiata), la riconciliazione rilegge e la riga resta
   * `COMPLETED`, nessuna riga nuova, la playlist non si rifà.
   */
  @Test
  fun copiedPlaylistStillBlocks() = runBlocking {
    val c = repo.createConversation("Playlist finta", tick())
    val turn = ask(c, "Fammi una playlist")
    playlistMade(c, turn)
    val copy = copied(c, turn.assistantId)
    val row = db.operations().writesOf(copy).single()
    val (question, answer) = shown(copy).map { it.id }
    val fake = SourceFixture()
    val catalog = sourceCatalog()
    val retry = OperationLedger(db).attempt(copy, question.toString(), answer, { it == "fluidify_playlist_create" }, reconcile = { previous ->
      ToolOutput(previous.outputText.orEmpty(), result = readSignedPlaylist(SourceBridgeCalls(fake, catalog), catalog.authority, previous.toReceipt().result, previous.operationId))
    })
    try {
      retry.prepare(ToolCall("di-nuovo", "fluidify_playlist_create", buildJsonObject { put("account", "alice"); put("name", "Playlist finta 2") }))
      fail("la copia rifarebbe la playlist")
    } catch (e: PreviousOperationRequiresDecision) {
      assertEquals(row.operationId, e.previous.operationId)
    }
    val after = db.operations().get(row.operationId)!!
    assertEquals("la rilettura non rovina la ricevuta", "COMPLETED", after.state)
    assertEquals(2, after.toReceipt().result.data!!["items"]!!.jsonArray.size)
    assertEquals(listOf(row.operationId), db.operations().writesOf(copy).map { it.operationId })
    assertTrue(fake.invocations.none { it.first == "playlist_create" })
  }

  /**
   * Giro 2 (verifica 3, nota 2) · La chat si chiude (la coroutine si annulla) appena dopo il commit della copia: la copia resta
   * coi segni della condivisione sulle domande copiate. Qui la domanda condivisa non e' la prima, quindi la guardia vive solo
   * nel segno. Annullata dentro la transazione: o nessuna copia e nessun file, o una copia intera, coi file e il segno.
   */
  @Test
  fun cancelAfterCommitKeepsTheGuard() = runBlocking {
    val c = repo.createConversation("Condivisa finta", tick(), source = "share")
    ask(c, "Domanda mia")
    val shared = ask(c, "Testo condiviso finto", attachments = listOf(photo()))
    val provenance = SharedMessageProvenance(context)
    provenance.markShared(c, shared.questionId)
    lateinit var job: Job
    repo.afterCopyCommit = { job.cancel() }
    job = launch { repo.copyBranch(c, shared.assistantId, tick()) }
    job.join()
    assertTrue(job.isCancelled)
    val copy = repo.observeConversations().first().single { it.forkedFromId == c }.id
    val questions = shown(copy).filter { it.role == MessageRole.USER }.map { it.id }
    assertTrue("la copia resta con la guardia", provenance.isShared(copy, questions[1]))
    assertFalse(provenance.isShared(copy, questions[0]))
    val photoRow = db.attachments().listByConversation(copy).single()
    assertTrue("il file della copia c'e'", File(photoRow.path).exists())
    // Annullata dentro la transazione.
    repo.afterCopyCommit = null
    val before = files()
    lateinit var inner: Job
    repo.beforeCopyCommit = { inner.cancel() }
    inner = launch { repo.copyBranch(c, shared.assistantId, tick()) }
    inner.join()
    repo.beforeCopyCommit = null
    val second = repo.observeConversations().first().filter { it.forkedFromId == c && it.id != copy }
    if (second.isEmpty()) {
      assertEquals("nessun file nuovo", before, files())
    } else {
      val id = second.single().id
      val row = db.attachments().listByConversation(id).single()
      assertTrue("una copia intera ha il suo file", File(row.path).exists())
      assertTrue("e la guardia", provenance.isShared(id, shown(id).filter { it.role == MessageRole.USER }[1].id))
    }
  }

  /**
   * Giro 2 (verifica 3, § 6 «i buchi») · `deleteTemporary` salta una cancellazione che fallisce senza perdere le altre: torna
   * solo gli id davvero cancellati, e quella fallita resta.
   */
  @Test
  fun deleteTemporarySkipsAFailure() = runBlocking {
    val a = repo.createConversation("Temporanea A", tick(), temporary = true)
    val stuck = repo.createConversation("Temporanea che non si cancella", tick(), temporary = true)
    val kept = repo.createConversation("Temporanea tenuta", tick(), temporary = true)
    val d = repo.createConversation("Temporanea D", tick(), temporary = true)
    val plain = repo.createConversation("Chat normale", tick())
    listOf(a, stuck, kept, d, plain).forEach { ask(it, "Uno") }
    val attachments = db.attachments()
    val failing = ConversationsRepository(context, db.conversations(), db.messages(), object : AttachmentDao by attachments {
      override suspend fun listByConversation(conversationId: Long): List<AttachmentEntity> =
        if (conversationId == stuck) throw IllegalStateException("DAO finto che lancia") else attachments.listByConversation(conversationId)
    }, db.runs(), Json { ignoreUnknownKeys = true; encodeDefaults = true }, db)
    assertEquals(listOf(a, d), failing.deleteTemporary(keep = kept).sorted())
    assertNull(repo.conversation(a))
    assertNull(repo.conversation(d))
    assertNotNull("quella fallita resta", repo.conversation(stuck))
    assertNotNull(repo.conversation(kept))
    assertNotNull(repo.conversation(plain))
    assertEquals(listOf(stuck), repo.deleteTemporary(keep = kept))
  }
}
