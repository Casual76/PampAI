package dev.pampa.pampai.core.assistant.search

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportRole
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThread
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportTurn
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.imports.PampaiAssistChatImporter
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_TEXT
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.ConversationDao
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MessageDao
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.aria.ConversazioniCercaTool
import io.mockk.every
import io.mockk.mockk
import java.io.DataInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
 * F12.pampai.6a · La ricerca di PampAI derivata da Room ([PampaiSearchIndex]) con l'indice puro Kotlin
 * ([InMemorySearchBackend]) e Room vero: titolo e testo con gli errori di battitura, mai le temporanee, mai i turni
 * privati per `conversazioni_cerca`, le cancellazioni subito fuori dall'indice, «Dalle app» (anche un filo importato
 * oltre 2 MiB letto a pezzi), e nessun `LIKE` rimasto sui messaggi. Le stesse prove con `FluidSearchIndex` vero stanno
 * in `:feature-assistant` (`FluidSearchEngineTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaiSearchIndexTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var backends: PampaiSearchBackends
  private lateinit var engine: PampaiSearchIndex
  private lateinit var repo: ConversationsRepository
  private var clock = 10_000L

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    backends = PampaiSearchBackends.inMemory()
    engine = PampaiSearchIndex({ db }, backends)
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db, { engine })
  }

  @After
  fun tearDown() {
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

  private suspend fun docs(corpus: PampaiSearchCorpus): Int {
    engine.flush()
    return backends.open(corpus).count()
  }

  @Test
  fun findsTitleBodyAndTypos() = runBlocking {
    val (meeting, _) = chat("Riunione di lunedì", "Prepari l'ordine del giorno?", "Certo: bilancio, preventivo del tetto e ferie.")
    chat("Ricetta", "Come si fa il ragù?", "Soffritto, carne e pomodoro.")
    // Il titolo (anche senza l'accento), una parola del testo, un errore di battitura, l'inizio di una parola.
    assertEquals(meeting, repo.search("lunedi").first().conversationId)
    assertTrue(repo.search("preventivo").single().snippet.contains("preventivo"))
    assertEquals(meeting, repo.search("riunone").first().conversationId)
    assertEquals(meeting, repo.search("prev").first().conversationId)
    assertTrue(repo.search("zanzibar").isEmpty())
    // Una parola solo nel titolo: un risultato per conversazione, non uno per messaggio.
    assertEquals(1, repo.search("riunione").size)
  }

  /** Ritocchi .6a (collaudo Tab S9): le parole trovate arrivano al cassetto come intervalli dentro il pezzo ripulito. */
  @Test
  fun snippetHighlightsReachSearchHit() = runBlocking {
    chat("Riunione", "Prepari l'ordine del giorno?", "Certo: bilancio, preventivo del tetto e ferie.")
    val hit = repo.search("preventivo").single()
    assertEquals(listOf("preventivo"), hit.snippetHighlights.map { hit.snippet.substring(it.first, it.last + 1) })
    // Ripulendo il pezzo («…» e spazi ai bordi) gli intervalli si spostano con lui; quelli tagliati cadono.
    val (clean, moved) = cleanSnippet("… il preventivo\ndel tetto…", listOf(5..14, 24..25))
    assertEquals("il preventivo del tetto", clean)
    assertEquals(listOf(3..12), moved)
  }

  @Test
  fun temporaryChatsNeverIndexed() = runBlocking {
    chat("Segreta", "parola segretissima", "risposta segretissima", temporary = true)
    chat("Normale", "ciao", "ciao a te")
    engine.syncAll()
    assertTrue(repo.search("segretissima").isEmpty())
    assertTrue(repo.search("Segreta").isEmpty())
    // Nell'indice ci sono solo i due messaggi della conversazione normale.
    assertEquals(2, docs(PampaiSearchCorpus.Conversations))
    // Anche una scrittura segnata a mano sulla temporanea non la fa entrare.
    db.conversations().temporaryIds().forEach { engine.indexConversation(it) }
    assertEquals(2, docs(PampaiSearchCorpus.Conversations))
  }

  @Test
  fun privateTurnsHiddenFromToolSearch() = runBlocking {
    val (id, answer) = chat("Visita", "quando ho la visita cardiologica?", "La visita cardiologica e' martedi'.")
    repo.addFailedRun(id, answer, tick(), tick(), "private", null)
    val (research, researchAnswer) = chat("Ricerca", "cerca il referto cardiologico", "Referto cardiologico trovato.")
    repo.addFailedRun(research, researchAnswer, tick(), tick(), "research", null)
    val (invalid, invalidAnswer) = chat("Annullata", "il cardiologo di prima", "Il cardiologo di prima e' Rossi.")
    repo.addFailedRun(invalid, invalidAnswer, tick(), tick(), "privacy_invalidated", null)
    chat("Pubblica", "un consiglio cardiologico generale", "Muoversi ogni giorno.")
    // Il cassetto vede la storia; lo strumento no: ne' la risposta privata ne' la sua domanda.
    assertTrue(repo.search("cardiologica").any { it.conversationId == id })
    val forTool = repo.search("cardiologico", includePrivate = false) + repo.search("cardiologica", includePrivate = false) +
      repo.search("cardiologo", includePrivate = false)
    assertEquals(setOf("Pubblica"), forTool.map { it.conversationTitle }.toSet())
    val ctx = mockk<PampaiToolContext>()
    every { ctx.conversations } returns repo
    every { ctx.zone } returns java.time.ZoneId.of("Europe/Rome")
    val out = ConversazioniCercaTool().run(buildJsonObject { put("testo", "cardiologica") }, ctx).text
    assertFalse(out, out.contains("martedi"))
    assertFalse(out, out.contains("[$id]"))
  }

  @Test
  fun deleteAndDeleteAllLeaveNoDocuments() = runBlocking {
    val (a, _) = chat("Gita", "dove andiamo in gita?", "Al lago di Garda.")
    val (b, _) = chat("Cena", "cosa cucino stasera?", "Risotto allo zafferano.")
    assertEquals(4, docs(PampaiSearchCorpus.Conversations))
    repo.delete(a)
    assertTrue(repo.search("garda").isEmpty())
    assertEquals(2, docs(PampaiSearchCorpus.Conversations))
    assertEquals(b, repo.search("zafferano").single().conversationId)
    repo.deleteAll()
    assertTrue(repo.search("zafferano").isEmpty())
    assertEquals(0, docs(PampaiSearchCorpus.Conversations))
  }

  @Test
  fun discardVersionAndRenameUpdateAtOnce() = runBlocking {
    val (id, answer) = chat("Viaggio", "un treno per Bari?", "Alle 7 da Bologna.")
    val retry = repo.startTurn(id, Anchor.Regenerate(answer), "", AskMode.TEXT, emptyList(), tick())
    repo.updatePartial(retry.assistantId, "")
    assertTrue(repo.discardVersion(retry))
    assertEquals(2, docs(PampaiSearchCorpus.Conversations))
    repo.rename(id, "Trasferta pugliese", auto = false)
    assertEquals(id, repo.search("pugliese").single().conversationId)
    assertTrue(repo.search("pugliese").single().conversationTitle == "Trasferta pugliese")
  }

  @Test
  fun indexesAfterTransactionCommit() = runBlocking {
    // La risposta conclusa dentro una transazione (come `TurnPrivacy.commit`), su un database vero in WAL: l'indice la
    // rilegge dopo il commit, non la riga di prima.
    val name = "search-wal-${java.util.UUID.randomUUID()}.db"
    val fileDb = Room.databaseBuilder(context, PampaiDatabase::class.java, name)
      .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING).build()
    try {
      val fileEngine = PampaiSearchIndex({ fileDb }, PampaiSearchBackends.inMemory())
      val fileRepo = ConversationsRepository(context, fileDb.conversations(), fileDb.messages(), fileDb.attachments(), fileDb.runs(), Json, fileDb, { fileEngine })
      fileEngine.syncAll()
      val id = fileRepo.createConversation("Transazione", tick())
      val turn = fileRepo.startTurn(id, Anchor.Continue, "una domanda", AskMode.TEXT, emptyList(), tick())
      fileDb.withTransaction {
        fileRepo.complete(turn.assistantId, "una risposta irripetibile", emptyList())
        fileRepo.addFailedRun(id, turn.assistantId, tick(), tick(), "ok", null)
        // Se il lavoratore rileggesse adesso, vedrebbe la risposta ancora in attesa.
        Thread.sleep(300)
      }
      assertEquals(turn.assistantId, fileRepo.search("irripetibile").single().messageId)
    } finally {
      fileDb.close()
      context.deleteDatabase(name)
    }
  }

  @Test
  fun noLikeQueryLeftForMessages() {
    val daoMethods = MessageDao::class.java.declaredMethods.map { it.name }
    assertFalse("MessageDao.search (LIKE) deve sparire: $daoMethods", "search" in daoMethods)
    val like = Regex("(?i)\\bLIKE\\b")
    listOf(MessageDao::class.java, ConversationDao::class.java, db.messages()::class.java, db.conversations()::class.java).forEach { clazz ->
      val sql = utf8ConstantsOf(clazz).filter { it.contains("SELECT", ignoreCase = true) }
      assertTrue("${clazz.simpleName}: niente LIKE nelle query ($sql)", sql.none { like.containsMatchIn(it) })
    }
    // Nemmeno nel sorgente: nessuna stringa SQL di PampaiDatabase.kt contiene LIKE.
    val source = File("src/main/kotlin/dev/pampa/pampai/core/assistant/db/PampaiDatabase.kt").readText()
    assertFalse("nessun LIKE nelle query di PampaiDatabase.kt", Regex("(?i)\"[^\"\n]*\\bLIKE\\b").containsMatchIn(source))
  }

  /** Le stringhe `CONSTANT_Utf8` di un `.class` (le query SQL di Room ci stanno intere). */
  private fun utf8ConstantsOf(clazz: Class<*>): List<String> {
    val path = clazz.name.replace('.', '/') + ".class"
    val out = mutableListOf<String>()
    DataInputStream(checkNotNull(clazz.classLoader?.getResourceAsStream(path))).use { d ->
      check(d.readInt() == 0xCAFEBABE.toInt())
      d.readUnsignedShort()
      d.readUnsignedShort()
      val count = d.readUnsignedShort()
      var index = 1
      while (index < count) {
        when (val tag = d.readUnsignedByte()) {
          1 -> out += d.readUTF()
          3, 4, 9, 10, 11, 12, 17, 18 -> d.readInt()
          5, 6 -> {
            d.readLong()
            index++
          }
          7, 8, 16, 19, 20 -> d.readUnsignedShort()
          15 -> {
            d.readByte()
            d.readUnsignedShort()
          }
          else -> error("tag $tag")
        }
        index++
      }
    }
    return out
  }

  @Test
  fun syncRebuildsWhatWasMissed() = runBlocking {
    // Scritture fatte prima che la ricerca parta (e un indice rimasto indietro): la prima ricerca rifa' tutto da Room.
    chat("Bolletta", "quanto pago di luce?", "Novanta euro a bimestre.")
    assertEquals(1, repo.search("bimestre").size)
    backends.open(PampaiSearchCorpus.Conversations).deleteAll()
    engine.syncAll()
    assertEquals(1, repo.search("bimestre").size)
  }

  // ── «Dalle app» ────────────────────────────────────────────────────────────────────────────────────────────

  private fun historyStore() = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {}, 256, { engine })

  private fun entry(id: String, app: String, question: String, answer: String, untrusted: Boolean = false) = AiAssistHistoryEntry(
    requestId = id, app = app, appName = "App $app", atMillis = tick(), kind = "answer", style = null, question = question,
    inputChars = question.length, pageTitle = null, answer = answer, receipts = emptyList(), outcome = AiAssistHistoryEntry.OutcomeDone,
    untrusted = untrusted,
  )

  @Test
  fun historyEntriesIndexedAndRemoved() = runBlocking {
    engine.syncAll()
    val history = historyStore()
    history.record(entry("r1", "dev.pampa.mail", "riassumi la mail del notaio", "Il rogito e' giovedi'.", untrusted = true))
    history.record(entry("r2", "dev.pampa.mail", "traduci il preventivo", "The quote is ready."))
    history.record(entry("r3", "dev.pampa.notes", "riordina la lista della spesa", "Latte, pane, uova."))
    history.flush()
    val hit = engine.searchFromApps("notaio", 10).single()
    assertEquals(PampaiSearchKinds.AssistHistory to "r1", hit.kind to hit.key)
    assertTrue("una voce non fidata resta non fidata", hit.untrusted)
    assertEquals("r3", engine.searchFromApps("spesa", 10).single().key)
    history.delete("r3")
    assertTrue(engine.searchFromApps("spesa", 10).isEmpty())
    history.deleteApp("dev.pampa.mail")
    assertTrue(engine.searchFromApps("notaio", 10).isEmpty())
    assertTrue(engine.searchFromApps("preventivo", 10).isEmpty())
    history.record(entry("r4", "dev.pampa.notes", "un promemoria per la palestra", "Fatto."))
    history.flush()
    assertEquals("r4", engine.searchFromApps("palestra", 10).single().key)
    history.clear()
    assertTrue(engine.searchFromApps("palestra", 10).isEmpty())
    assertEquals(0, docs(PampaiSearchCorpus.FromApps))
  }

  @Test
  fun chatsAndHugeImportIndexedSafely() = runBlocking {
    engine.syncAll()
    val store = AssistChatStore({ db }, search = { engine })
    // Una chat di testo con un turno.
    db.assistChats().upsert(AssistChatEntity(chatId = "c-text", owner = "dev.pampa.mail", ready = true, createdAtMillis = tick(), text = true, sourceKind = ASSIST_SOURCE_TEXT, title = "Bozza per il condominio"))
    store.appendTurn(AssistChatTurnEntity(chatId = "c-text", seq = 0, createdAtMillis = tick(), origin = "app", question = "scrivi all'amministratore", answer = "Gentile amministratore, ...", outcome = "done", untrusted = false, fence = null))
    assertEquals("c-text", engine.searchFromApps("amministratore", 10).single().key)
    assertEquals("c-text", engine.searchFromApps("condominio", 10).single().key)
    // Un filo importato oltre 2,5 MiB: si indicizza leggendo solo l'inizio della fotografia (mai CursorWindow).
    val body = "🌿a\n\"\\à".repeat(1_500)
    val turns = List(220) { i ->
      AiAssistImportTurn(if (i % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant, (if (i == 0) "Pagella di Anselmo. " else "$i ") + body, 1_000L + i, requestId = "r-$i", outcome = "ok")
    }
    val thread = AiAssistImportThread("cv-gigante", "Compiti di Anselmo", 1_000, 3_000, turns)
    assertTrue(PampaiAssistChatImporter.encodeTurns(turns).encodeToByteArray().size > 2_500_000)
    val importer = PampaiAssistChatImporter(store)
    importer.saveComplete("dev.pampa.classeviva", thread)
    val imported = engine.searchFromApps("pagella", 10).single()
    assertEquals(PampaiSearchKinds.AssistImport, imported.kind)
    assertEquals("Compiti di Anselmo", imported.title)
    // Anche rifacendo tutto da capo: la proiezione leggera regge la riga gigante.
    engine.syncAll()
    backends.open(PampaiSearchCorpus.FromApps).deleteAll()
    engine.syncAll()
    assertEquals(imported.key, engine.searchFromApps("anselmo", 10).single().key)
    // Toglierla la toglie subito dall'indice (come la cascata di F12.pampai.19).
    store.deleteChatRow(imported.key)
    store.deleteChatRow("c-text")
    assertTrue(engine.searchFromApps("pagella", 10).isEmpty())
    assertTrue(engine.searchFromApps("condominio", 10).isEmpty())
    assertEquals(0, docs(PampaiSearchCorpus.FromApps))
  }

  @Test
  fun importTextsReadsTruncatedExcerpt() {
    val json = PampaiAssistChatImporter.encodeTurns(
      listOf(
        AiAssistImportTurn(AiAssistImportRole.User, "Ciao \"Aria\"\nè lunedì 🌿", 1),
        AiAssistImportTurn(AiAssistImportRole.Assistant, "Risposta lunga che si taglia", 2),
      ),
    )
    val cut = json.substring(0, json.indexOf("che si"))
    assertEquals(listOf("Ciao \"Aria\"\nè lunedì 🌿", "Risposta lunga "), PampaiSearchIndex.importTexts(cut))
    assertEquals(listOf("Ciao \"Aria\"\nè lunedì 🌿", "Risposta lunga che si taglia"), PampaiSearchIndex.importTexts(json))
  }

  @Test
  fun titleMatchLongChatDoesNotStarveOthers() = runBlocking {
    // B2: una chat lunga (44 messaggi) col titolo corrispondente non deve esaurire i posti di `limit = 8` e nascondere altre chat.
    val longId = repo.createConversation("Vacanze estive", tick())
    repeat(22) { i ->
      val turn = repo.startTurn(longId, Anchor.Continue, "Domanda generica $i", AskMode.TEXT, emptyList(), tick())
      repo.complete(turn.assistantId, "Risposta generica $i", emptyList())
    }
    val (otherId, _) = chat("Altro", "Dove andiamo?", "Organizziamo le vacanze in Sicilia.")
    val hits = repo.search("vacanze", limit = 8)
    assertEquals(setOf(longId, otherId), hits.map { it.conversationId }.toSet())
    assertEquals(1, hits.count { it.conversationId == longId })
  }

  @Test
  fun titleAndBodyMatchEmitsNoExtraTitleHit() = runBlocking {
    // B2: se nella stessa conversazione un messaggio matcha titolo+corpo, gli altri messaggi solo-titolo non escono.
    val id = repo.createConversation("Vacanze", tick())
    val t1 = repo.startTurn(id, Anchor.Continue, "Come organizzo le vacanze al mare?", AskMode.TEXT, emptyList(), tick())
    repo.complete(t1.assistantId, "Scegli prima le date.", emptyList())
    val t2 = repo.startTurn(id, Anchor.Continue, "Porto l'ombrello?", AskMode.TEXT, emptyList(), tick())
    repo.complete(t2.assistantId, "Dipende dal meteo.", emptyList())
    val hits = repo.search("vacanze", limit = 10)
    assertEquals(listOf(t1.userId), hits.map { it.messageId })
  }

  @Test
  fun mixedPrivateTitleHiddenFromToolSearch() = runBlocking {
    // NB6: conversazione nata con una prima domanda privata (autoTitled = false) seguita da un turno pubblico.
    val id = repo.createConversation("visita cardiologica urgente", tick())
    val t1 = repo.startTurn(id, Anchor.Continue, "visita cardiologica urgente", AskMode.TEXT, emptyList(), tick())
    repo.complete(t1.assistantId, "Chiedi al medico di base.", emptyList())
    repo.addFailedRun(id, t1.assistantId, tick(), tick(), "private", null)
    val t2 = repo.startTurn(id, Anchor.Continue, "che tempo fa domani?", AskMode.TEXT, emptyList(), tick())
    repo.complete(t2.assistantId, "Soleggiato tutto il giorno.", emptyList())
    assertTrue(repo.search("cardiologica", includePrivate = false).isEmpty())
    val publicHits = repo.search("soleggiato", includePrivate = false)
    assertEquals(1, publicHits.size)
    assertFalse(publicHits.single().conversationTitle.contains("cardiologica", ignoreCase = true))
  }

  @Test
  fun hugeImportKeepsLocalFollowUpTurns() = runBlocking {
    // B3: filo importato con > 64 turni dell'app e fotografia > 32 KB, seguito da un turno locale «Continua in PampAI».
    engine.syncAll()
    val store = AssistChatStore({ db }, search = { engine })
    val bigText = "contenuto scolastico ripetuto ".repeat(30)
    val turns = List(140) { i ->
      AiAssistImportTurn(
        if (i % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant,
        (if (i == 0) "Pagella iniziale. " else "Turno $i: ") + bigText,
        1_000L + i,
        requestId = "imp-r-$i",
        outcome = "ok",
      )
    }
    val importer = PampaiAssistChatImporter(store)
    importer.saveComplete("dev.pampa.classeviva", AiAssistImportThread("cv-b3", "Storia", 1_000, 3_000, turns))
    val chatId = db.assistChats().all().single().chatId
    // Inseriamo anche 70 turni `origin = "app"` prima della continuazione locale per coprire il taglio `LIMIT 64`.
    repeat(70) { i ->
      db.assistChats().insertTurn(
        AssistChatTurnEntity(chatId = chatId, seq = i, createdAtMillis = tick(), origin = "app", question = "app q $i", answer = "app a $i", outcome = "ok", untrusted = false, fence = null),
      )
    }
    store.appendTurn(
      AssistChatTurnEntity(chatId = chatId, seq = 70, createdAtMillis = tick(), origin = "pampai", question = "fammi una sintesi per interrogazione", answer = "Ecco la sintesi di storia.", outcome = "done", untrusted = false, fence = null),
    )
    assertEquals(chatId, engine.searchFromApps("interrogazione", 10).single().key)
    assertEquals(chatId, engine.searchFromApps("pagella", 10).single().key)
    // Anche dopo ricostruzione completa da Room.
    backends.open(PampaiSearchCorpus.FromApps).deleteAll()
    engine.syncAll()
    assertEquals(chatId, engine.searchFromApps("interrogazione", 10).single().key)
  }

  @Test
  fun stagingUnreadyAssistChatNotIndexed() = runBlocking {
    engine.syncAll()
    db.assistChats().upsert(
      AssistChatEntity(chatId = "staging-1", owner = "dev.pampa.archive", ready = false, createdAtMillis = tick(), text = false, title = "Segreto in preparazione"),
    )
    engine.indexAssistChat("staging-1")
    assertTrue(engine.searchFromApps("preparazione", 10).isEmpty())
    assertEquals(0, docs(PampaiSearchCorpus.FromApps))
    db.assistChats().upsert(
      AssistChatEntity(chatId = "staging-1", owner = "dev.pampa.archive", ready = true, createdAtMillis = tick(), text = false, title = "Segreto pronto"),
    )
    engine.indexAssistChat("staging-1")
    assertEquals("staging-1", engine.searchFromApps("pronto", 10).single().key)
  }

  @Test
  fun workerSurvivesLocalCancellation() = runBlocking {
    // NB-1/NB1: una CancellationException spuria dal backend non deve uccidere il lavoratore della coda.
    val base = PampaiSearchBackends.inMemory()
    val throwOnce = AtomicBoolean(true)
    val flaky = PampaiSearchBackends { corpus ->
      val delegate = base.open(corpus)
      object : PampaiSearchBackend by delegate {
        override suspend fun put(documents: List<PampaiSearchDocument>) {
          if (corpus == PampaiSearchCorpus.Conversations && documents.isNotEmpty() && throwOnce.compareAndSet(true, false)) {
            throw CancellationException("cancellazione locale simulata")
          }
          delegate.put(documents)
        }
      }
    }
    val resilient = PampaiSearchIndex({ db }, flaky)
    val flakyRepo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db, { resilient })
    resilient.syncAll()
    val id1 = flakyRepo.createConversation("Prima", tick())
    val t1 = flakyRepo.startTurn(id1, Anchor.Continue, "domanda che provoca annullo", AskMode.TEXT, emptyList(), tick())
    flakyRepo.complete(t1.assistantId, "risposta prima", emptyList())
    val id2 = flakyRepo.createConversation("Seconda", tick())
    val t2 = flakyRepo.startTurn(id2, Anchor.Continue, "domanda successiva viva", AskMode.TEXT, emptyList(), tick())
    flakyRepo.complete(t2.assistantId, "risposta sopravvissuta", emptyList())
    // Il lavoratore deve essere ancora vivo e rispondere subito.
    assertEquals(id2, flakyRepo.search("sopravvissuta").single().conversationId)
  }
}
