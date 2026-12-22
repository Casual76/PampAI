package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
import dev.pampa.pampai.core.assistant.search.PampaiSearchAttributes
import dev.pampa.pampai.core.assistant.search.PampaiSearchBackends
import dev.pampa.pampai.core.assistant.search.PampaiSearchCorpus
import dev.pampa.pampai.core.assistant.search.PampaiSearchIndex
import dev.pampa.pampai.core.assistant.search.PampaiSearchKinds
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Le chat «solo comandi rapidi» ([UtilityChats]) sul repository vero, con Room in memoria e la ricerca vera: fuori dalla
 * cronologia, dall'ultima chat, dalla ricerca e dal conteggio; dentro di nuovo, con tutta la storia, appena un turno e'
 * sostanziale; cancellate solo quando sono state lasciate. Lo schema resta quello della v15.
 *
 * Fino al 21/12/2026 era usa e getta anche un turno del modello coi soli strumenti del telefono, prima qualunque (scelta del
 * 14/12), poi coi soli testi brevi. Cosi' si perdevano risposte brevi ma vere («Il codice del portone e' 4821»). Dal 22/12
 * lo e' solo un comando rapido `local`: le prove che volevano il contrario sono state girate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UtilityChatsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var backends: PampaiSearchBackends
  private lateinit var search: PampaiSearchIndex
  private lateinit var repo: ConversationsRepository
  private var clock = 10_000L

  private fun tick(): Long = (clock + 1_000).also { clock = it }

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    backends = PampaiSearchBackends.inMemory()
    search = PampaiSearchIndex({ db }, backends)
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(),
      Json { ignoreUnknownKeys = true; encodeDefaults = true }, db, { search })
  }

  @After
  fun tearDown() {
    db.close()
    File(context.filesDir, "attachments").deleteRecursively()
  }

  // ── i turni, come li salva l'engine ──────────────────────────────────────────────────────────────────────────────

  private fun log(question: String) = AiRequestLog(clock, question, AskMode.TEXT, ProviderId.GROQ, "chat-finto", emptyList(), emptyList(),
    false, emptyList(), 1, null, 1, "ok", null, null, 0)

  private fun trace(name: String) = PampaiToolTrace(name, "{}", 5, ok = true, chars = 10, preview = "fatto")

  /** Un comando rapido (`QuickCommands`): risposta locale e passaggio `local`, come `answerLocally`. */
  private suspend fun quick(cid: Long, question: String, answer: String = "Fatto: $question."): Turn {
    val turn = repo.startTurn(cid, Anchor.Continue, question, AskMode.TEXT, emptyList(), tick())
    repo.atomically {
      repo.complete(turn.assistantId, answer, emptyList())
      repo.addFailedRun(cid, turn.assistantId, clock, clock, LOCAL_OUTCOME, null)
      repo.touch(cid, clock, null)
    }
    return turn
  }

  /** Un turno del modello riuscito che ha chiamato [tools] (anche nessuno), come `commitTurn`. */
  private suspend fun model(cid: Long, question: String, tools: List<String>, answer: String = "Risposta a $question.",
    attachments: List<PendingAttachment> = emptyList()): Turn {
    val turn = repo.startTurn(cid, Anchor.Continue, question, AskMode.TEXT, attachments, tick())
    repo.atomically {
      repo.complete(turn.assistantId, answer, emptyList())
      repo.addRun(cid, turn.assistantId, log(question), clock, "ok", null, tools.map { trace(it) }, null, null)
      repo.touch(cid, clock, ProviderId.GROQ)
    }
    return turn
  }

  private suspend fun chat(title: String): Long = repo.createConversation(title, tick())

  private suspend fun listed(): List<Long> = repo.observeConversations().first().map { it.id }

  private suspend fun indexedMessages(cid: Long): Set<Long> {
    search.flush()
    return backends.open(PampaiSearchCorpus.Conversations)
      .ids(PampaiSearchKinds.Chat, mapOf(PampaiSearchAttributes.ConversationId to setOf(cid.toString())))
      .map { it.substringAfterLast(':').toLong() }.toSet()
  }

  private suspend fun found(query: String): Set<Long> = repo.search(query).map { it.conversationId }.toSet()

  // ── le prove ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun quickTimerChatHiddenEverywhere() = runBlocking {
    val normal = chat("Fotosintesi")
    model(normal, "spiegami la fotosintesi", emptyList())
    val timer = chat("timer di 5 minuti")
    quick(timer, "timer di 5 minuti per la pasta")

    assertTrue(repo.isUtilityOnly(timer))
    assertEquals(listOf(normal), listed())
    // L'ultima chat e «Riprendi l'ultima chat» non la riaprono, anche se e' la piu' recente.
    assertEquals(normal, repo.latest()?.id)
    assertEquals(1, repo.observeTotals().first().conversations)
    assertTrue(indexedMessages(timer).isEmpty())
    assertTrue(found("pasta").isEmpty())
    // Per id resta normalissima: chi ci sta dentro la vede, senza badge temporanea.
    assertFalse(repo.conversation(timer)!!.temporary)
    assertEquals(2, repo.observeMessages(timer).first().size)
  }

  /** Al contrario del 14/12: una risposta del modello resta, qualunque strumento abbia chiamato. */
  @Test fun modelAnswerIsNeverThrowaway() = runBlocking {
    val torch = chat("puoi accendere la torcia?")
    model(torch, "puoi accendere un attimo la torcia?", listOf("torcia"), "Fatto.")
    val timer = chat("mettimi un timer")
    model(timer, "mettimi un timer per la pasta di 8 minuti per favore", listOf("apri_categoria", "timer_crea"))
    val volume = chat("alza il volume")
    model(volume, "alza un po' il volume dei media", listOf("volume", "musica_volume"))

    assertEquals(setOf(torch, timer, volume), listed().toSet())
    assertEquals(volume, repo.latest()?.id)
    listOf(torch, timer, volume).forEach { assertFalse("$it", repo.isUtilityOnly(it)); assertEquals(2, indexedMessages(it).size) }
    assertEquals(setOf(torch), found("torcia"))
    assertEquals(setOf(timer), found("pasta"))
    assertTrue(repo.deleteAbandonedUtilityChats().isEmpty())
  }

  @Test fun substantiveToolsKeepChatVisible() = runBlocking {
    val reminder = chat("ricordami la spesa")
    model(reminder, "ricordami di fare la spesa alle 18", listOf("promemoria_crea"))
    val weather = chat("meteo")
    model(weather, "che tempo fa domani a Firenze?", listOf("meteo_adesso"))
    val plain = chat("ciao")
    model(plain, "chi ha scritto i Promessi sposi?", emptyList())
    val mixed = chat("timer e web")
    model(mixed, "metti un timer e cerca la ricetta della carbonara", listOf("timer_crea", "cerca_web"))
    val calc = chat("percentuale")
    model(calc, "un treno va a 80 km/h: in quanto fa 200 km?", listOf("calcola"))

    assertEquals(setOf(reminder, weather, plain, mixed, calc), listed().toSet())
    listOf(reminder, weather, plain, mixed, calc).forEach { assertFalse("$it", repo.isUtilityOnly(it)) }
    assertEquals(setOf(mixed), found("carbonara"))
    assertEquals(setOf(plain), found("Promessi"))
  }

  @Test fun promotedChatReturnsWithFirstTurn() = runBlocking {
    val cid = chat("timer di 10 minuti")
    val first = quick(cid, "timer di 10 minuti")
    assertTrue(listed().isEmpty())
    // Un secondo comando rapido nella stessa chat: ancora fuori.
    quick(cid, "accendi la torcia")
    assertTrue(repo.isUtilityOnly(cid))
    // Mentre una domanda vera e' in corso la chat non lampeggia in cronologia, e non si puo' buttare.
    val open = repo.startTurn(cid, Anchor.Continue, "e intanto: come si cucina il risotto?", AskMode.TEXT, emptyList(), tick())
    assertTrue(listed().isEmpty())
    assertTrue(repo.deleteAbandonedUtilityChats().isEmpty())
    repo.complete(open.assistantId, "Il risotto si tosta prima...", emptyList())
    repo.addRun(cid, open.assistantId, log("risotto"), tick(), "ok", null, emptyList(), null, null)
    repo.touch(cid, clock, ProviderId.GROQ)

    assertFalse(repo.isUtilityOnly(cid))
    assertEquals(listOf(cid), listed())
    assertEquals(cid, repo.latest()?.id)
    // Tutta la storia, primo turno compreso, sullo schermo e nella ricerca.
    val messages = repo.observeMessages(cid).first()
    assertEquals(6, messages.size)
    assertEquals("timer di 10 minuti", messages.first().text)
    assertTrue(first.userId!! in indexedMessages(cid))
    assertEquals(messages.map { it.id }.toSet(), indexedMessages(cid))
    assertEquals(setOf(cid), found("timer"))
    assertEquals(setOf(cid), found("risotto"))
  }

  /** F12.pampai.20b · Una chat con una card «Ho cambiato un'impostazione» resta in cronologia, anche dopo l'«annulla» locale. */
  @Test fun settingChangeCardKeepsChatListed() = runBlocking {
    val cid = chat("spegni i suggerimenti")
    val turn = model(cid, "spegni i suggerimenti dopo la risposta", listOf("imposta"))
    val card = PersistedMemoryNotice(
      id = "setting-c1", kind = PersistedMemoryNotice.KIND_SETTING_CHANGED, text = "Ho spento i suggerimenti", atMillis = clock,
      settingChangeId = "c1", settingKey = "suggerimenti", settingBefore = "Acceso", settingAfter = "Spento",
    )
    assertTrue(repo.appendMemoryNotices(turn.assistantId, listOf(card)))
    // L'«annulla» detto subito dopo e' una risposta locale: la chat non diventa «solo comandi rapidi».
    quick(cid, "annulla", "Fatto, ho annullato il cambio.")
    assertFalse(repo.isUtilityOnly(cid))
    assertEquals(listOf(cid), listed())
    assertEquals(setOf(cid), found("suggerimenti"))
    val saved = repo.message(turn.assistantId)!!.memoryNotices.single()
    assertTrue(saved.isSettingChange)
    assertEquals("c1", saved.settingChangeId)
  }

  @Test fun settingCardOnTorchTurnIsVisible() = runBlocking {
    val cid = chat("torcia e tema")
    val turn = quick(cid, "accendi la torcia")
    assertTrue(listed().isEmpty())
    val card = PersistedMemoryNotice(id = "setting-c2", kind = PersistedMemoryNotice.KIND_SETTING_CHANGED, text = "Ho messo il tema scuro",
      atMillis = clock, settingChangeId = "c2")
    assertTrue(repo.appendMemoryNotices(turn.assistantId, listOf(card)))
    assertEquals(listOf(cid), listed())
  }

  @Test fun pinnedUtilityChatIsVisible() = runBlocking {
    val cid = chat("sveglia alle 7")
    quick(cid, "svegliami alle 7")
    assertTrue(listed().isEmpty())
    repo.setPinned(cid, true)
    assertEquals(listOf(cid), listed())
    assertTrue(indexedMessages(cid).isNotEmpty())
    assertEquals(setOf(cid), found("svegliami"))
    // Tolta dalle fissate torna «solo comandi rapidi».
    repo.setPinned(cid, false)
    assertTrue(listed().isEmpty())
    assertTrue(indexedMessages(cid).isEmpty())
  }

  @Test fun attachmentOrMemoryCardMakesItVisible() = runBlocking {
    val attached = chat("foto e torcia")
    val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto.jpg", byteArrayOf(1, 2, 3))
    model(attached, "accendi la torcia, ti mando la foto", listOf("torcia"), attachments = listOf(photo))
    val remembered = chat("sveglia per l'esame")
    val turn = quick(remembered, "svegliami alle 7")
    assertEquals(listOf(attached), listed())
    val notice = PersistedMemoryNotice(id = "n1", kind = "SAVED", memoryId = "m1", text = "Domani ha l'esame di guida", atMillis = clock)
    assertTrue(repo.appendMemoryNotices(turn.assistantId, listOf(notice)))
    assertEquals(setOf(attached, remembered), listed().toSet())
    assertTrue(turn.userId!! in indexedMessages(remembered))
  }

  @Test fun failedTurnKeepsChatVisible() = runBlocking {
    val cid = chat("timer")
    val turn = repo.startTurn(cid, Anchor.Continue, "metti un timer di 5 minuti", AskMode.TEXT, emptyList(), tick())
    repo.fail(turn.assistantId, FailureKind.NETWORK, null)
    assertEquals(listOf(cid), listed())
    // Una chat appena nata, col primo turno ancora in corso: visibile finche' non si sa cos'e'.
    val fresh = chat("in corso")
    repo.startTurn(fresh, Anchor.Continue, "accendi la torcia", AskMode.TEXT, emptyList(), tick())
    assertTrue(fresh in listed())
    assertFalse(repo.isUtilityOnly(fresh))
  }

  @Test fun emptyDraftNeverEntersHistory() = runBlocking {
    val cid = chat("domanda abbandonata")
    assertTrue(listed().isEmpty())
    assertNull(repo.latest())
    assertEquals(0, repo.observeTotals().first().conversations)
    assertFalse(cid in db.conversations().searchableIds())
    assertTrue(found("abbandonata").isEmpty())
    repo.startTurn(cid, Anchor.Continue, "domanda ora inviata", AskMode.TEXT, emptyList(), tick())
    assertEquals(listOf(cid), listed())
    assertEquals(cid, repo.latest()?.id)
    assertTrue(cid in db.conversations().searchableIds())
  }

  @Test fun startupDropsOnlyAbandonedDrafts() = runBlocking {
    val empty = chat("domanda abbandonata")
    val pinned = chat("fissata").also { repo.setPinned(it, true) }
    val temporary = repo.createConversation("temporanea", tick(), temporary = true)
    val origin = chat("origine")
    val answer = model(origin, "prova", emptyList()).assistantId
    val copy = (repo.copyBranch(origin, answer, tick()) as CopyResult.Copied).conversationId
    val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto.jpg", byteArrayOf(1, 2, 3))
    val files = chat("solo allegato")
    val question = repo.startTurn(files, Anchor.Continue, "", AskMode.TEXT, listOf(photo), tick()).questionId
    val active = chat("turno iniziato")
    repo.startTurn(active, Anchor.Continue, "domanda", AskMode.TEXT, emptyList(), tick())
    repo.failStale()
    assertNull(repo.conversation(empty))
    assertNotNull(repo.conversation(pinned))
    assertTrue(repo.conversation(temporary)!!.temporary)
    assertEquals(origin, repo.conversation(copy)!!.forkedFromId)
    assertEquals(2, db.messages().listByConversation(copy).size)
    assertNotNull(repo.conversation(files))
    assertEquals("foto.jpg", db.attachments().listByMessage(question).single().name)
    assertEquals(active, repo.latest()?.id)
  }

  @Test fun cleanupDropsOnlyAbandonedUtility() = runBlocking {
    val abandoned = chat("timer vecchio")
    quick(abandoned, "timer di 3 minuti")
    val active = chat("torcia aperta")
    quick(active, "accendi la torcia")
    val overlay = chat("volume dall'overlay")
    quick(overlay, "alza il volume")
    val torch = chat("torcia chiesta al modello")
    model(torch, "mi accendi un attimo la torcia?", listOf("torcia"), "Fatto.")
    val streaming = chat("timer e poi")
    quick(streaming, "timer di 1 minuto")
    val second = repo.startTurn(streaming, Anchor.Continue, "che ore sono?", AskMode.TEXT, emptyList(), tick())
    repo.updatePartial(second.assistantId, "Sono")
    val normal = chat("normale")
    model(normal, "riassumi la rivoluzione francese", emptyList())
    val pinned = chat("fissata")
    quick(pinned, "che ore sono")
    repo.setPinned(pinned, true)
    val temporary = repo.createConversation("temporanea", tick(), temporary = true)
    quick(temporary, "timer di 2 minuti")

    val deleted = repo.deleteAbandonedUtilityChats(keep = listOf(active, overlay))

    assertEquals(listOf(abandoned), deleted)
    assertNull(repo.conversation(abandoned))
    assertTrue(db.messages().listByConversation(abandoned).isEmpty())
    assertTrue(db.runs().listByConversation(abandoned).isEmpty())
    listOf(active, overlay, streaming, normal, pinned, temporary, torch).forEach { assertTrue("$it", repo.conversation(it) != null) }
    // Lasciata anche quella aperta (e finita la risposta in corso), la pulizia successiva le prende.
    repo.complete(second.assistantId, "Sono le 3.", emptyList())
    repo.addFailedRun(streaming, second.assistantId, clock, tick(), LOCAL_OUTCOME, null)
    assertEquals(listOf(active, streaming), repo.deleteAbandonedUtilityChats(keep = listOf(overlay)))
    assertEquals(listOf(normal, pinned, torch).toSet(), listed().toSet())
  }

  /**
   * La rete (seconda revisione del 22/12): una versione di prima ha preso una richiesta mista per un timer. La domanda dice
   * altro oltre al comando, quindi la chat non si butta e torna in cronologia; i comandi interi se ne vanno come sempre.
   */
  @Test fun mixedQuestionIsKeptAndComesBack() = runBlocking {
    val mixed = listOf("Timer di 10 minuti per la pasta e dimmi la ricetta", "metti un timer di 5 minuti per la pasta dimmi se basta", "annulla")
      .map { question -> chat("mista").also { quick(it, question) } }
    val second = chat("timer").also { quick(it, "timer di 3 minuti"); quick(it, "timer di 3 minuti per chiamare il dentista di Luca") }
    val whole = listOf("Timer di 12 minuti per la pasta, grazie", "svegliami domani alle 7 di mattina", "apri google maps", "Che ore sono?")
      .map { question -> chat("intera").also { quick(it, question) } }
    assertTrue(listed().isEmpty())
    assertEquals(whole, repo.deleteAbandonedUtilityChats())
    assertEquals((mixed + second).toSet(), listed().toSet())
    assertEquals(setOf(mixed[0]), found("ricetta"))
    assertEquals(second, repo.latest()?.id)
    // Il passaggio si legge come prima, e un'altra pulizia non le tocca.
    assertEquals(LOCAL_OUTCOME, repo.observeRuns(mixed[0]).first().single().outcome)
    assertTrue(repo.deleteAbandonedUtilityChats().isEmpty())
  }

  /** R-2 (parte 1) · Se il 2o turno su una chat utility fallisce o viene fermato, entra in cronologia e nella ricerca. */
  @Test fun failedSecondTurnPromotesAndIndexesAll() = runBlocking {
    val failedChat = chat("timer e poi rete giu")
    val q1 = quick(failedChat, "timer di 4 minuti per il te")
    assertTrue(indexedMessages(failedChat).isEmpty())
    val t2 = repo.startTurn(failedChat, Anchor.Continue, "spiegami la fotosintesi clorofilliana", AskMode.TEXT, emptyList(), tick())
    assertTrue("mentre e' in corso resta fuori dall'indice", indexedMessages(failedChat).isEmpty())
    repo.fail(t2.assistantId, FailureKind.NETWORK, null)
    assertFalse(repo.isUtilityOnly(failedChat))
    assertTrue(failedChat in listed())
    assertTrue(q1.userId!! in indexedMessages(failedChat))
    assertEquals(setOf(failedChat), found("fotosintesi"))
    assertEquals(setOf(failedChat), found("timer"))

    val cancelledChat = chat("torcia e poi stop")
    quick(cancelledChat, "accendi la torcia")
    val c2 = repo.startTurn(cancelledChat, Anchor.Continue, "riassumi la divina commedia", AskMode.TEXT, emptyList(), tick())
    repo.cancel(c2.assistantId, "Nel mezzo del cammin")
    assertFalse(repo.isUtilityOnly(cancelledChat))
    assertEquals(setOf(cancelledChat), found("commedia"))
    assertEquals(setOf(cancelledChat), found("torcia"))
  }

  /** R-2 (parte 2) · Rimuovere i fratelli falliti vuoti che riportano la chat a utility svuota anche l'indice. */
  @Test fun droppedFailedSiblingClearsUtilityIndex() = runBlocking {
    val cid = chat("timer ritentato")
    quick(cid, "timer di 2 minuti")
    val failed = repo.startTurn(cid, Anchor.Continue, "spegni la torcia", AskMode.TEXT, emptyList(), tick())
    repo.fail(failed.assistantId, FailureKind.NETWORK, null)
    assertFalse(repo.isUtilityOnly(cid))
    assertTrue(indexedMessages(cid).isNotEmpty())
    // Rigenera riesce come comando utility: finche' il fratello fallito c'e' la chat e' ancora visibile; poi viene potato.
    val retry = repo.startTurn(cid, Anchor.Regenerate(failed.assistantId), "spegni la torcia", AskMode.TEXT, emptyList(), tick())
    repo.atomically {
      repo.complete(retry.assistantId, "Torcia spenta.", emptyList())
      repo.addFailedRun(cid, retry.assistantId, clock, tick(), LOCAL_OUTCOME, null)
    }
    val dropped = repo.dropEmptyFailedSiblings(cid, retry.assistantId)
    assertEquals(listOf(failed.assistantId), dropped)
    assertTrue(repo.isUtilityOnly(cid))
    assertTrue("indice svuotato dopo la retrocessione a utility", indexedMessages(cid).isEmpty())
  }

  /** N-1 · Un turno del modello con uno strumento effimero fallito (`ok = false`) resta visibile in cronologia. */
  @Test fun failedToolTraceDoesNotHideChat() = runBlocking {
    val cid = chat("torcia senza permesso")
    val turn = repo.startTurn(cid, Anchor.Continue, "accendi la torcia", AskMode.TEXT, emptyList(), tick())
    repo.atomically {
      repo.complete(turn.assistantId, "Non posso accendere la torcia: fotocamera occupata.", emptyList())
      repo.addRun(cid, turn.assistantId, log("accendi la torcia"), tick(), "ok", null,
        listOf(PampaiToolTrace("torcia", "{}", 5, ok = false, chars = 18, preview = "errore")), null, null)
      repo.touch(cid, clock, ProviderId.GROQ)
    }
    assertFalse(repo.isUtilityOnly(cid))
    assertEquals(listOf(cid), listed())
  }

  // ── una risposta del modello non e' mai usa e getta (revisione del 22/12) ─────────────────────────────────────────

  /** Il segno com'era scritto dalle versioni installate fino al 21/12, nello stesso posto del JSON. */
  private suspend fun markedByOldVersion(turn: Turn) {
    val run = db.runs().listByConversation(turn.conversationId).single { it.messageId == turn.assistantId }
    db.runs().updateGroups(run.id, run.groupsJson!!.replaceFirst("{", "{\"phoneUtility\":true,"))
    assertTrue("\"phoneUtility\":true" in db.runs().listByConversation(turn.conversationId).single { it.id == run.id }.groupsJson!!)
  }

  private val short = listOf(
    "Accendi la torcia e ricordami il codice del portone" to "Il codice del portone è 4821",
    "Metti un timer e dimmi se posso prenderli insieme" to "Sì, puoi prenderli insieme",
    "quanta batteria ho?" to "Hai l'80% di batteria.",
    "accendi la torcia" to "Fatto.",
  )

  /** Risposte brevi ma vere, col segno delle versioni di prima e senza: restano dappertutto, e la pulizia non le tocca. */
  @Test fun shortRealAnswersAreKept() = runBlocking {
    val old = short.map { (question, answer) -> chat(question).also { markedByOldVersion(model(it, question, listOf("torcia"), answer)) } }
    val new = short.map { (question, answer) -> chat(question).also { model(it, question, listOf("timer_crea"), answer) } }
    search.syncAll()
    assertEquals((old + new).toSet(), listed().toSet())
    assertEquals(new.last(), repo.latest()?.id)
    assertEquals(setOf(old[0], new[0]), found("portone"))
    assertEquals(emptyList<Long>(), repo.deleteAbandonedUtilityChats())
    (old + new).forEach { assertEquals(2, repo.observeMessages(it).first().size) }
  }

  /**
   * L'aggiornamento: la versione di prima teneva fuori dall'indice le chat segnate. All'avvio di questa tornano in cronologia e
   * si trovano, senza chiedere una ricostruzione a mano.
   */
  @Test fun chatsHiddenByOldVersionComeBack() = runBlocking {
    val visible = chat("Fotosintesi")
    model(visible, "spiegami la fotosintesi", emptyList())
    val hidden = chat("portone")
    markedByOldVersion(model(hidden, short[0].first, listOf("torcia"), short[0].second))
    search.syncAll()
    val index = backends.open(PampaiSearchCorpus.Conversations)
    index.delete(index.ids(PampaiSearchKinds.Chat, mapOf(PampaiSearchAttributes.ConversationId to setOf(hidden.toString()))))
    val restarted = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(),
      Json { ignoreUnknownKeys = true; encodeDefaults = true }, db, { PampaiSearchIndex({ db }, backends) })
    assertEquals(setOf(hidden, visible), restarted.observeConversations().first().map { it.id }.toSet())
    assertEquals(hidden, restarted.latest()?.id)
    assertEquals(setOf(hidden), restarted.search("portone").map { it.conversationId }.toSet())
    // Il passaggio col segno si legge come prima: strumenti, servizio, gruppi.
    assertEquals(listOf("torcia"), restarted.observeRuns(hidden).first().single().tools.map { it.name })
    assertTrue(restarted.deleteAbandonedUtilityChats().isEmpty())
  }

  @Test fun markerIsNoLongerWritten() = runBlocking {
    val cid = chat("segno")
    model(cid, "accendi la torcia", listOf("torcia"), "Fatto.")
    assertFalse("phoneUtility" in db.runs().listByConversation(cid).single().groupsJson!!)
  }

  @Test fun mixedTurnsKeepWholeChat() = runBlocking {
    val cid = chat("piu' turni")
    quick(cid, "timer di 5 minuti")
    assertTrue(repo.isUtilityOnly(cid))
    val answer = model(cid, "quanta batteria ho?", listOf("batteria"), "Hai l'80% di batteria.")
    quick(cid, "accendi la torcia")
    assertFalse(repo.isUtilityOnly(cid))
    assertTrue(repo.deleteAbandonedUtilityChats().isEmpty())
    assertEquals(cid, repo.latest()?.id)
    assertEquals(6, indexedMessages(cid).size)
    // Anche se la risposta del modello sta su un'altra versione, fuori dal ramo mostrato.
    val again = repo.startTurn(cid, Anchor.Edit(answer.questionId), "che ore sono", AskMode.TEXT, emptyList(), tick())
    repo.complete(again.assistantId, "Sono le 10.", emptyList())
    repo.addFailedRun(cid, again.assistantId, clock, tick(), LOCAL_OUTCOME, null)
    assertFalse(repo.isUtilityOnly(cid))
    assertTrue(repo.deleteAbandonedUtilityChats().isEmpty())
  }

  /** I comandi rapidi locali restano usa-e-getta: la risposta e' una frase fatta dell'app, qualunque forma abbia. */
  @Test fun quickCommandsStayThrowaway() = runBlocking {
    val cid = chat("comando")
    quick(cid, "che ore sono?", "Sono le 10:00.\nOggi e' lunedi', 21 dicembre, " + "festa. ".repeat(40))
    assertTrue(repo.isUtilityOnly(cid))
    assertEquals(listOf(cid), repo.deleteAbandonedUtilityChats())
  }

  /** Mille comandi rapidi e una risposta vera: elenco, ultima chat e pulizia guardano la chat giusta. */
  @Test fun largeHistoryIsSortedOut() = runBlocking {
    val quick = (1..1005).map { chat("orologio $it").also { id -> quick(id, "timer") } }
    val kept = chat("breve")
    markedByOldVersion(model(kept, short[1].first, listOf("batteria"), short[1].second))
    assertEquals(listOf(kept), listed())
    assertEquals(kept, repo.latest()?.id)
    assertEquals(quick, db.conversations().abandonedUtilityIds())
  }

  // ── la pulizia e una chat riaperta nel frattempo ─────────────────────────────────────────────────────────────────

  @Test fun releaseIsAskedLastAndRespected() = runBlocking {
    val reopened = chat("riaperta")
    quick(reopened, "timer di 3 minuti")
    val gone = chat("lasciata")
    quick(gone, "accendi la torcia")
    val asked = mutableListOf<Long>()
    val deleted = repo.deleteAbandonedUtilityChats(release = { id -> asked += id; id != reopened }, restore = { asked += -it })
    assertEquals(listOf(gone), deleted)
    assertEquals("nessuna resa: una non presa, l'altra cancellata", listOf(reopened, gone), asked)
    assertEquals(2, repo.observeMessages(reopened).first().size)
  }

  /** Se la cancellazione non riesce la chat, gia' consegnata, si rende. */
  @Test fun failedDeletionGivesTheChatBack() = runBlocking {
    val cid = chat("non si cancella")
    quick(cid, "timer di 3 minuti")
    db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fermo BEFORE DELETE ON conversations BEGIN SELECT RAISE(ABORT, 'prova'); END")
    val restored = mutableListOf<Long>()
    assertTrue(repo.deleteAbandonedUtilityChats(restore = { restored += it }).isEmpty())
    assertEquals(listOf(cid), restored)
    assertEquals("la transazione e' tornata indietro", 2, repo.observeMessages(cid).first().size)
  }
}
