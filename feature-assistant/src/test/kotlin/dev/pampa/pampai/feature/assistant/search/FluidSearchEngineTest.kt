package dev.pampa.pampai.feature.assistant.search

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportRole
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportTurn
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_IMPORT
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.AssistImportedThreadEntity
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.search.PampaiSearchCorpus
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import dev.pampa.pampai.core.assistant.search.PampaiSearchIndex
import dev.pampa.pampai.core.assistant.search.PampaiSearchKinds
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.aria.ConversazioniCercaTool
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6a · La ricerca di PampAI sull'indice vero di `engine-search` (`FluidSearchIndex.inMemory`: SQLite FTS4,
 * l'italiano, gli errori di battitura) e Room vero: conversazioni, privacy, temporanee, cancellazioni, e «Dalle app»
 * con un filo importato oltre 2 MiB letto solo dall'inizio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FluidSearchEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var backends: FluidPampaiSearchBackends
  private lateinit var engine: PampaiSearchIndex
  private lateinit var repo: ConversationsRepository
  private var clock = 50_000L

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    backends = FluidPampaiSearchBackends.inMemory()
    engine = PampaiSearchIndex({ db }, backends)
    val lazyEngine = dagger.Lazy<PampaiSearchEngine> { engine }
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db, lazyEngine)
  }

  @After
  fun tearDown() {
    runBlocking { PampaiSearchCorpus.entries.forEach { backends.open(it).index.close() } }
    db.close()
    File(context.filesDir, "attachments").deleteRecursively()
  }

  private fun tick(): Long = (clock + 1_000).also { clock = it }

  private suspend fun chat(title: String, question: String, answer: String, temporary: Boolean = false): Pair<Long, Long> {
    val id = repo.createConversation(title, tick(), temporary = temporary)
    val turn = repo.startTurn(id, Anchor.Continue, question, AskMode.TEXT, emptyList(), tick())
    repo.complete(turn.assistantId, answer, emptyList())
    return id to turn.assistantId
  }

  private suspend fun count(corpus: PampaiSearchCorpus): Int {
    engine.flush()
    return backends.open(corpus).index.count()
  }

  @Test
  fun fts4FindsTitleBodyAndTypos() = runBlocking {
    val (meeting, _) = chat("Riunione di lunedì", "Prepari l'ordine del giorno?", "Certo: bilancio, preventivo del tetto e ferie.")
    chat("Ricetta", "Come si fa il ragù?", "Soffritto, carne e pomodoro.")
    assertEquals(meeting, repo.search("riunone").first().conversationId)
    assertEquals(meeting, repo.search("lunedi").first().conversationId)
    assertTrue(repo.search("preventivi").single().snippet.contains("preventivo"))
    assertEquals(meeting, repo.search("bil").first().conversationId)
    assertTrue(repo.search("zanzibar").isEmpty())
  }

  /** Ritocchi .6a (collaudo Tab S9): le evidenze di FTS4 (`FluidSearchSnippet.highlights`) arrivano nel risultato. */
  @Test
  fun fts4HitCarriesHighlights() = runBlocking {
    chat("Gita", "Quanto ci vuole da Firenze a Lucca?", "Circa quattro ore lungo la ciclabile della Lucchesia.")
    val hit = repo.search("ciclabile").single()
    val words = hit.snippetHighlights.map { hit.snippet.substring(it.first, it.last + 1).lowercase() }
    assertTrue("evidenze: $words in «${hit.snippet}»", words.isNotEmpty() && words.all { it.startsWith("ciclabil") })
  }

  @Test
  fun fts4SkipsTemporaryAndPrivate() = runBlocking {
    chat("Segreta", "parola segretissima", "risposta segretissima", temporary = true)
    val (visit, answer) = chat("Visita", "quando ho la visita cardiologica?", "La visita cardiologica e' martedi'.")
    repo.addFailedRun(visit, answer, tick(), tick(), "private", null)
    chat("Pubblica", "un consiglio sulla visita sportiva", "Serve il certificato.")
    assertTrue(repo.search("segretissima").isEmpty())
    assertTrue(repo.search("cardiologica").any { it.conversationId == visit })
    assertTrue(repo.search("cardiologica", includePrivate = false).isEmpty())
    assertEquals(setOf("Pubblica"), repo.search("visita", includePrivate = false).map { it.conversationTitle }.toSet())
    // 4 messaggi: le due conversazioni non temporanee.
    assertEquals(4, count(PampaiSearchCorpus.Conversations))
    val ctx = mockk<PampaiToolContext>()
    every { ctx.conversations } returns repo
    every { ctx.zone } returns java.time.ZoneId.of("Europe/Rome")
    val out = ConversazioniCercaTool().run(buildJsonObject { put("testo", "visita") }, ctx).text
    assertFalse(out, out.contains("martedi"))
    assertTrue(out, out.contains("Pubblica"))
  }

  @Test
  fun fts4RemovesOnDeleteAndDiscard() = runBlocking {
    val (a, answer) = chat("Gita", "dove andiamo in gita?", "Al lago di Garda.")
    val (b, _) = chat("Cena", "cosa cucino stasera?", "Risotto allo zafferano.")
    val retry = repo.startTurn(a, Anchor.Edit(db.messages().get(answer)!!.parentId!!), "e in montagna?", AskMode.TEXT, emptyList(), tick())
    assertEquals(a, repo.search("montagna").single().conversationId)
    // Una domanda della persona non si scarta: resta anche nella ricerca, finche' non elimina la chat.
    assertFalse(repo.discardVersion(retry))
    assertEquals(a, repo.search("montagna").single().conversationId)
    repo.delete(a)
    assertTrue(repo.search("montagna").isEmpty())
    assertTrue(repo.search("garda").isEmpty())
    assertEquals(b, repo.search("zafferano").single().conversationId)
    repo.deleteAll()
    assertTrue(repo.search("zafferano").isEmpty())
    assertEquals(0, count(PampaiSearchCorpus.Conversations))
  }

  @Test
  fun fts4FromAppsHistoryAndRemoval() = runBlocking {
    engine.syncAll()
    val history = AssistHistoryStore(dagger.Lazy { db.assistHistory() }, dagger.Lazy<PampaiSearchEngine> { engine })
    fun entry(id: String, app: String, question: String) = AiAssistHistoryEntry(
      requestId = id, app = app, appName = "App", atMillis = tick(), kind = "answer", style = null, question = question,
      inputChars = question.length, pageTitle = null, answer = "Fatto.", receipts = emptyList(), outcome = AiAssistHistoryEntry.OutcomeDone,
    )
    history.record(entry("m1", "dev.pampa.mail", "riassumi la mail del notaio"))
    history.record(entry("n1", "dev.pampa.notes", "riordina la lista della spesa"))
    history.flush()
    assertEquals("m1", engine.searchFromApps("notaio", 5).single().key)
    // Nell'indice di «Dalle app» solo i suoi tipi: una conversazione non c'e'.
    chat("Notaio", "domanda al notaio", "risposta")
    assertTrue(engine.searchFromApps("notaio", 5).all { it.kind == PampaiSearchKinds.AssistHistory })
    history.deleteApp("dev.pampa.mail")
    assertTrue(engine.searchFromApps("notaio", 5).isEmpty())
    history.clear()
    assertTrue(engine.searchFromApps("spesa", 5).isEmpty())
    assertEquals(0, count(PampaiSearchCorpus.FromApps))
  }

  @Test
  fun fts4IndexesImportOver2MbSafely() = runBlocking {
    engine.syncAll()
    val body = "🌿a\n\"\\à".repeat(1_500)
    val turns = List(220) { i ->
      AiAssistImportTurn(if (i % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant, (if (i == 0) "Pagella di Anselmo. " else "$i ") + body, 1_000L + i)
    }
    // La fotografia P-04 com'e' salvata (`PampaiAssistChatImporter.encodeTurns`, interno a :core-assistant).
    val json = buildJsonArray {
      turns.forEach { t ->
        add(buildJsonObject { put("role", if (t.role == AiAssistImportRole.User) "user" else "assistant"); put("text", t.text); put("timestampMillis", t.timestampMillis) })
      }
    }.toString()
    assertTrue(json.encodeToByteArray().size > 2_500_000)
    db.assistChats().upsert(AssistChatEntity(chatId = "imp-1", owner = "dev.pampa.classeviva", ready = true, createdAtMillis = 1_000, text = true, sourceKind = ASSIST_SOURCE_IMPORT, title = "Compiti di Anselmo"))
    db.assistImportedThreads().upsert(AssistImportedThreadEntity("dev.pampa.classeviva", "cv-1", "imp-1", "Compiti di Anselmo", 1_000, 3_000, json))
    engine.indexAssistImport("imp-1")
    val hit = engine.searchFromApps("pagella", 5).single()
    assertEquals(PampaiSearchKinds.AssistImport to "imp-1", hit.kind to hit.key)
    // Ricostruito da capo: la proiezione `substr` regge la riga oltre i 2 MiB della CursorWindow.
    backends.open(PampaiSearchCorpus.FromApps).deleteAll()
    engine.syncAll()
    assertEquals("imp-1", engine.searchFromApps("anselmo", 5).single().key)
    val stored = backends.open(PampaiSearchCorpus.FromApps).index.search("anselmo").hits.single().fields
    assertTrue("solo l'inizio della fotografia", stored.getValue("body").length <= PampaiSearchIndex.ImportExcerptChars)
    db.assistChats().delete("imp-1")
    engine.removeAssistChat("imp-1")
    assertTrue(engine.searchFromApps("pagella", 5).isEmpty())
  }

  @Test
  fun idsPageThroughBrowse() = runBlocking {
    val backend = backends.open(PampaiSearchCorpus.Conversations)
    backend.put(
      List(1_203) { i ->
        dev.pampa.pampai.core.assistant.search.PampaiSearchDocument(
          id = "chat:7:$i", kind = PampaiSearchKinds.Chat, fields = mapOf("title" to "t", "body" to "testo $i"),
          timestamp = i.toLong(), attributes = mapOf("conversationId" to setOf(if (i % 2 == 0) "7" else "8")),
        )
      },
    )
    assertEquals(1_203, backend.ids(PampaiSearchKinds.Chat).size)
    assertEquals(602, backend.ids(PampaiSearchKinds.Chat, mapOf("conversationId" to setOf("7"))).size)
  }

  @Test
  fun fts4LongTitleChatDoesNotStarveOthers() = runBlocking {
    // B2 su FTS4 vero: 40 messaggi col titolo corrispondente + altra chat con match nel corpo, limit = 8 -> entrambe trovate.
    val longId = repo.createConversation("Vacanze in montagna", tick())
    repeat(20) { i ->
      val t = repo.startTurn(longId, Anchor.Continue, "Domanda $i senza la parola", AskMode.TEXT, emptyList(), tick())
      repo.complete(t.assistantId, "Risposta $i normale", emptyList())
    }
    val (otherId, _) = chat("Progetti", "Che facciamo ad agosto?", "Prenotiamo le vacanze in Sicilia.")
    val hits = repo.search("vacanze", limit = 8)
    assertEquals(setOf(longId, otherId), hits.map { it.conversationId }.toSet())
    assertEquals(1, hits.count { it.conversationId == longId })
    // E se nella stessa chat un messaggio matcha titolo+corpo e altri solo titolo, esce solo quello col corpo.
    val mixedId = repo.createConversation("Esame", tick())
    val m1 = repo.startTurn(mixedId, Anchor.Continue, "Come preparo l'esame di storia?", AskMode.TEXT, emptyList(), tick())
    repo.complete(m1.assistantId, "Fai uno schema cronologico.", emptyList())
    val m2 = repo.startTurn(mixedId, Anchor.Continue, "Che ore sono?", AskMode.TEXT, emptyList(), tick())
    repo.complete(m2.assistantId, "Le quattro.", emptyList())
    val mixedHits = repo.search("esame", limit = 10)
    assertEquals(listOf(m1.userId), mixedHits.map { it.messageId })
  }

  @Test
  fun fts4ClearsRecentsOnForgetClearAndRebuild() = runBlocking {
    // B4: meta['recents'] azzerato su «Dimentica l'app» / «Togli la cronologia», «Svuota tutto» e rebuild («Ricomincia»).
    engine.syncAll()
    val appsIndex = backends.open(PampaiSearchCorpus.FromApps).index
    val history = AssistHistoryStore(dagger.Lazy { db.assistHistory() }, dagger.Lazy<PampaiSearchEngine> { engine })
    fun entry(id: String, app: String, q: String) = AiAssistHistoryEntry(
      requestId = id, app = app, appName = "App", atMillis = tick(), kind = "answer", style = null, question = q,
      inputChars = q.length, pageTitle = null, answer = "Ok", receipts = emptyList(), outcome = AiAssistHistoryEntry.OutcomeDone,
    )
    history.record(entry("r1", "dev.pampa.mail", "notaio"))
    history.flush()
    appsIndex.addRecent("notaio")
    assertEquals(listOf("notaio"), appsIndex.recents())
    history.deleteApp("dev.pampa.mail")
    engine.flush()
    assertTrue("deleteApp deve azzerare recents", appsIndex.recents().isEmpty())

    history.record(entry("r2", "dev.pampa.notes", "spesa"))
    history.flush()
    appsIndex.addRecent("spesa")
    assertEquals(listOf("spesa"), appsIndex.recents())
    history.clear()
    engine.flush()
    assertTrue("clear deve azzerare recents", appsIndex.recents().isEmpty())

    appsIndex.addRecent("archivio precedente")
    assertEquals(listOf("archivio precedente"), appsIndex.recents())
    backends.open(PampaiSearchCorpus.FromApps).deleteAll()
    engine.syncAll()
    assertTrue("rebuild deve azzerare recents", appsIndex.recents().isEmpty())
  }

  @Test
  fun fts4HugeImportFindsLocalContinuation() = runBlocking {
    // B3 su FTS4 vero: filo importato > 2,5 MiB + 70 turni dell'app + turno locale PampAI («Continua in PampAI»).
    engine.syncAll()
    val body = "🌿a\n\"\\à".repeat(1_500)
    val turns = List(220) { i ->
      AiAssistImportTurn(if (i % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant, (if (i == 0) "Pagella di Anselmo. " else "$i ") + body, 1_000L + i)
    }
    val json = buildJsonArray {
      turns.forEach { t ->
        add(buildJsonObject { put("role", if (t.role == AiAssistImportRole.User) "user" else "assistant"); put("text", t.text); put("timestampMillis", t.timestampMillis) })
      }
    }.toString()
    assertTrue(json.encodeToByteArray().size > 2_500_000)
    db.assistChats().upsert(AssistChatEntity(chatId = "imp-b3", owner = "dev.pampa.classeviva", ready = true, createdAtMillis = 1_000, text = true, sourceKind = ASSIST_SOURCE_IMPORT, title = "Compiti di Anselmo"))
    db.assistImportedThreads().upsert(AssistImportedThreadEntity("dev.pampa.classeviva", "cv-b3", "imp-b3", "Compiti di Anselmo", 1_000, 3_000, json))
    repeat(70) { i ->
      db.assistChats().insertTurn(AssistChatTurnEntity(chatId = "imp-b3", seq = i, createdAtMillis = tick(), origin = "app", question = "app q $i", answer = "app a $i", outcome = "ok", untrusted = false, fence = null))
    }
    db.assistChats().insertTurn(AssistChatTurnEntity(chatId = "imp-b3", seq = 70, createdAtMillis = tick(), origin = "pampai", question = "preparami l'interrogazione di geografia", answer = "Ecco le domande.", outcome = "done", untrusted = false, fence = null))
    engine.indexAssistImport("imp-b3")
    assertEquals("imp-b3", engine.searchFromApps("interrogazione", 5).single().key)
    assertEquals("imp-b3", engine.searchFromApps("pagella", 5).single().key)
  }
}
