package dev.pampa.pampai.core.assistant.assist.texts

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriber
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscript
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscription
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistDictationReceipts
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistReadiness
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.CALLER_READ
import dev.pampa.pampai.core.assistant.assist.ExecutorKit
import dev.pampa.pampai.core.assistant.assist.FakeBridge
import dev.pampa.pampai.core.assistant.assist.FakeModel
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.TwoApps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistTranscriber
import dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.assist.files.AssistFileTurns
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileModels
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPages
import dev.pampa.pampai.core.assistant.assist.files.toRecord
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.memory.MemoryInboxHandle
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4c · Chat di testo protocollo 5 end-to-end (`texts = AiAssistTextChats`, `history = full`), D-24 (`field`),
 * `untrusted` persistito + `Exchange.fence`, deduplicazione `requestId`, guardia revoche pre-primo-`put`,
 * «Continua in PampAI» (`AssistFileChatService` + `host.chatQueue` senza `PampaiAssistFileModels`), revoche e `sweepFiles`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistTextChatEndToEndTest {

  class TextGate : AiAssistHostProvider() {
    override fun host(): AiAssistHost = current!!
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(caller)
    override fun toolsAuthorityOf(packageName: String): String? = authorityOf(packageName)
    override fun labelOf(packageName: String): String = when (packageName) {
      KEYBOARD -> "Fluid Keyboard"
      NOTES -> "Pampa Notes"
      else -> packageName
    }

    companion object {
      @Volatile var current: AiAssistHost? = null
      @Volatile var caller: String = KEYBOARD
      @Volatile var authorityOf: (String) -> String? = { null }
    }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val toClose = mutableListOf<() -> Unit>()

  @After fun tearDown() {
    toClose.reversed().forEach { runCatching { it() } }
    toClose.clear()
    TextGate.current = null
    TextGate.caller = KEYBOARD
    TextGate.authorityOf = { null }
  }

  private class Kit(
    val db: PampaiDatabase,
    val dbName: String?,
    val store: AssistChatStore,
    val repo: AssistChatRepository,
    val revocations: AssistRevocationCoordinator,
    val model: FakeModel,
    val exec: ExecutorKit,
    val host: AiAssistHost,
    val provider: TextGate,
    val service: AssistFileChatService,
    val fileModelCalls: AtomicInteger,
  ) {
    fun call(method: String, json: String): JsonObject {
      val out = provider.call(method, null, Bundle().apply { putString("json", json) })
      return Json.parseToJsonElement(out.getString("json")!!).jsonObject
    }

    fun events(requestId: String): List<JsonObject> {
      val seen = ArrayList<JsonObject>()
      val deadline = System.currentTimeMillis() + 20_000
      var after = 0L
      while (System.currentTimeMillis() < deadline) {
        val poll = call("assist_poll", """{"requestId":"$requestId","after":$after}""")
        val batch = (poll["events"] as JsonArray).map { it.jsonObject }
        seen += batch
        batch.lastOrNull()?.get("seq")?.jsonPrimitive?.content?.toLong()?.let { after = it }
        if (poll["finished"]?.jsonPrimitive?.content == "true") return seen
        Thread.sleep(20)
      }
      error("non finita: $seen")
    }

    /** Attende il completamento di `AiAssistHost.recordTextChat` (che gira subito dopo `s.finished = true`). */
    suspend fun awaitChat(chatId: String, predicate: (AssistChatEntity) -> Boolean): AssistChatEntity {
      val deadline = System.currentTimeMillis() + 5_000
      while (System.currentTimeMillis() < deadline) {
        val row = store.chat(chatId)
        if (row != null && predicate(row)) return row
        delay(20)
      }
      return store.chat(chatId) ?: error("chat mancante: $chatId")
    }
  }

  private fun buildKit(
    walDbName: String? = null,
    providers: (suspend () -> List<ReadyProvider>)? = null,
    apps: TwoApps = TwoApps(),
  ): Kit {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    val db = if (walDbName != null) {
      Room.databaseBuilder(context, PampaiDatabase::class.java, walDbName)
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .build()
    } else {
      Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    }
    val tempDir = Files.createTempDirectory("text-chat-4c").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val model = FakeModel()
    val store = AssistChatStore({ db })
    val fileModelCalls = AtomicInteger()
    val fileTurns = AssistFileTurns(
      chats = store,
      model = {
        fileModelCalls.incrementAndGet()
        error("PampaiAssistFileModels NON deve essere chiamato per chat di testo")
      },
      providers = { error("fileProviders NON deve essere chiamato per chat di testo") },
      pdfPages = { -1 },
    )
    val exec = ExecutorKit(context, db, scope, apps = apps, model = model, providers = providers, files = fileTurns)
    val history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    val storage = PampaiAssistFileStorage(File(tempDir, "files"), pending = store)
    val dummyReader = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = null
      override fun open(uri: String): AiAssistIncoming = error("non usato")
    }
    val transcriber = object : AiAssistTranscriber {
      override fun capabilities(caller: AiAssistCaller) = AiAssistDictationCapabilities(
        formats = listOf(AiAssistDictation.Wav),
      )
      override suspend fun transcribe(call: AiAssistTranscription): AiAssistTranscript = error("non usato")
    }
    val dummyModels = mockk<dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileModels>(relaxed = true)
    val host = PampaiAssistHosting.build(
      context = context,
      executor = exec.executor,
      history = history,
      ready = { ReadyState(true) },
      devBuild = true,
      files = AiAssistFileHost(store, storage, PdfBoxAssistPdfPages(context), dummyReader, dummyModels, openActivity = true),
      texts = AiAssistTextChats(store),
      dictation = AiAssistDictationHost(transcriber, dummyReader, PampaiAssistAudioTemps(File(tempDir, "dict")), InMemoryAiAssistDictationReceipts()),
    )
    host.setAppConsent(KEYBOARD, AiAssistConsentState.Allowed)
    host.setAppConsent(NOTES, AiAssistConsentState.Allowed)
    val repo = AssistChatRepository(store, storage, { host.chatQueue })
    val revocations = AssistRevocationCoordinator(
      host = { host },
      historyStore = history,
      memoryRepository = MemoryRepository(db.memories()),
      revokeGrant = {},
      onForgetChats = { pkg -> repo.deleteAppChats(pkg) },
      onBeginForgetChats = { pkg -> repo.beginOwnerRevoke(pkg) },
      onEndForgetChats = { pkg, allowed -> repo.endOwnerRevoke(pkg, allowed) },
    )
    val service = AssistFileChatService(
      host = { host },
      store = store,
      executor = { exec.executor },
      choose = {
        fileModelCalls.incrementAndGet()
        error("PampaiAssistFileModels.choose NON deve essere chiamato per chat di testo")
      },
      callerOf = { pkg -> AiAssistCaller(pkg, if (pkg == KEYBOARD) "Fluid Keyboard" else pkg, TextGate.authorityOf(pkg)) },
    )
    TextGate.current = host
    TextGate.caller = KEYBOARD
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.txt-${UUID.randomUUID()}"
      name = TextGate::class.java.name
      packageName = context.packageName
      exported = true
    }
    val provider = Robolectric.buildContentProvider(TextGate::class.java).create(info).get()
    toClose += {
      host.cancelAll()
      scope.cancel()
      db.close()
      if (walDbName != null) context.deleteDatabase(walDbName)
      tempDir.deleteRecursively()
    }
    return Kit(db, walDbName, store, repo, revocations, model, exec, host, provider, service, fileModelCalls)
  }

  private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.content

  private fun systemOf(req: dev.antigravity.fluidengine.ai.provider.ChatRequest): String =
    req.messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }

  private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
    if (needle.isEmpty() || needle.size > haystack.size) return -1
    outer@ for (i in 0..haystack.size - needle.size) {
      for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
      return i
    }
    return -1
  }

  @Test
  fun negotiatesProtocol5AndScope() {
    val k = buildKit()
    val agreed = k.call(
      "negotiate",
      """{"versions":[5,4,3],"capabilities":["assist","assist_stream","assist_files","assist_history","assist_dictate","assist_untrusted"]}""",
    )
    assertEquals("5", agreed.str("protocol"))
    val caps = agreed["capabilities"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
    assertTrue("assist_history: $caps", "assist_history" in caps)
    assertTrue("assist_dictate: $caps", "assist_dictate" in caps)
    assertTrue("assist_files: $caps", "assist_files" in caps)
    assertTrue("assist_untrusted: $caps", "assist_untrusted" in caps)

    val scope = k.call("assist_scope", """{"protocol":5}""")
    assertEquals("5", scope.str("protocol"))
    assertEquals("true", scope.str("history"))
    assertEquals("true", scope.str("chats"))
    assertNotNull("blocco dictate presente", scope["dictate"])

    // PA-22: PampaiAssistHosting(@Inject) costruisce in modo pigro e, al primo accesso, espone protocollo 5 completo.
    val lazyTouched = AtomicBoolean(false)
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    toClose += { db.close() }
    val hosting = PampaiAssistHosting(
      context = context,
      executor = dagger.Lazy { lazyTouched.set(true); k.exec.executor },
      history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {}),
      readiness = mockk<AssistReadiness>().also { every { it.state() } returns ReadyState(true) },
      variant = PampaiVariant.Release,
      memoryInbox = dagger.Lazy { mockk<MemoryInboxHandle>(relaxed = true) },
      dataStartup = mockk<DataStartup>().also { every { it.usable } returns true },
      chats = dagger.Lazy { lazyTouched.set(true); AssistChatStore({ db }) },
      storage = dagger.Lazy { lazyTouched.set(true); mockk<PampaiAssistFileStorage>(relaxed = true) },
      pdfPages = dagger.Lazy { lazyTouched.set(true); PdfBoxAssistPdfPages(context) },
      fileModels = dagger.Lazy { lazyTouched.set(true); mockk<PampaiAssistFileModels>(relaxed = true) },
      transcriber = dagger.Lazy { lazyTouched.set(true); mockk<PampaiAssistTranscriber>(relaxed = true) },
      audioTemps = dagger.Lazy { lazyTouched.set(true); PampaiAssistAudioTemps(context) },
      dictationReceipts = dagger.Lazy { lazyTouched.set(true); PampaiAssistDictationReceipts({ db }) },
      importer = dagger.Lazy { lazyTouched.set(true); dev.pampa.pampai.core.assistant.assist.imports.PampaiAssistChatImporter(AssistChatStore({ db })) },
    )
    assertFalse("PA-22: host non costruito nel costruttore", hosting.hostBuilt)
    assertFalse("PA-22: nessuna dipendenza pigra risolta nel costruttore", lazyTouched.get())
    val built = hosting.host
    assertTrue(hosting.hostBuilt)
    assertNotNull("texts cablato nell'host di produzione", built.texts)
    assertNotNull("dictation cablata nell'host di produzione", built.dictation)
  }

  @Test
  fun multiTurnTextChatDerivesTitle() = runBlocking {
    val k = buildKit()
    k.model.stream = { listOf(FakeModel.text("Prima risposta di prova."), FakeModel.finish()) }
    val send1 = newId()
    val start1 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"$send1","chat":{"new":true},"task":{"kind":"answer","input":"  Come preparo\n   un risotto ai funghi perfetto per cena?  "},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val chatId = start1.str("chatId")!!
    val end1 = k.events(start1.str("requestId")!!).last()
    assertEquals(end1.toString(), "done", end1.str("type"))
    assertEquals("zero chiamate a PampaiAssistFileModels", 0, k.fileModelCalls.get())

    val entity1 = k.awaitChat(chatId) { it.questions == 1 }
    assertTrue(entity1.ready && entity1.text)
    assertEquals("Come preparo un risotto ai funghi perfetto per cena?", entity1.title)
    assertEquals(1, entity1.questions)
    assertFalse("systemPrompt chat testo non cita file", systemOf(k.model.requests[0]).contains("un file"))

    // Turno 2: storia da assist_chat_turns e titolo conservato (non sovrascritto).
    k.model.stream = { listOf(FakeModel.text("Aggiungi il brodo caldo poco alla volta."), FakeModel.finish()) }
    val send2 = newId()
    val start2 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"$send2","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Quanto brodo serve?"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    assertEquals("done", k.events(start2.str("requestId")!!).last().str("type"))
    assertEquals(2, k.model.requests.size)
    assertTrue("turno 2 riceve turno 1 in storia", k.model.sent(1).contains("Prima risposta di prova."))
    assertTrue("turno 2 riceve domanda 2", k.model.sent(1).contains("Quanto brodo serve?"))

    val entity2 = k.awaitChat(chatId) { it.questions == 2 }
    assertEquals("titolo resta quello della prima domanda", "Come preparo un risotto ai funghi perfetto per cena?", entity2.title)
    assertEquals(2, entity2.questions)
    assertEquals(2, k.store.turns(chatId).size)

    val info = k.call("assist_chat", """{"chatId":"$chatId"}""")
    assertEquals("true", info.str("exists"))
    assertEquals("true", info.str("text"))
    assertEquals("2", info.str("questions"))

    // AssistChatTitle: troncamento <= 80 caratteri con ellissi e compattamento spazi.
    val longQuestion = "Questa e' una domanda molto lunga " + "parola ".repeat(20) + "finale"
    val derived = AssistChatTitle.derive(longQuestion)!!
    assertTrue("titolo <= 80: ${derived.length}", derived.length <= AssistChatTitle.MAX_CHARS)
    assertTrue("termina con ellissi", derived.endsWith("…"))
    assertNull(AssistChatTitle.derive("   \n\t  "))
  }

  @Test
  fun fieldD24SentOnceNeverStored() = runBlocking {
    val dbName = "assist-text-d24-${System.nanoTime()}.db"
    val k = buildKit(walDbName = dbName)
    // 1. Il modello nel turno 1 HA ricevuto <field-…>SNT-FIELD-D24-SEGRETO-77</field-…>, e anche se il modello
    //    riecheggia il blocco <field-…> e il testo nudo del campo nella risposta (G2-01), nulla entra in Room o WAL!
    val fieldSentinel = "SNT-FIELD-D24-SEGRETO-77"
    val fieldFullText = "Bozza privata $fieldSentinel da non salvare"
    k.model.stream = { req ->
      val sent = req.messages.filterIsInstance<Message.User>().last().parts.filterIsInstance<dev.antigravity.fluidengine.ai.provider.ContentPart.Text>().joinToString("") { it.text }
      val fence = Regex("<field-([0-9a-f]{12})>").find(sent)?.groupValues?.get(1) ?: "000000000000"
      listOf(
        FakeModel.text("Ecco il consiglio: <field-$fence>\n$fieldFullText\n</field-$fence> e eco nuda: $fieldFullText."),
        FakeModel.finish(),
      )
    }

    val send1 = newId()
    val start1 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"$send1","chat":{"new":true},"task":{"kind":"answer","input":"Come rispondo in modo cortese?"},"field":{"text":"$fieldFullText","yes":"question"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val chatId = start1.str("chatId")!!
    assertEquals("done", k.events(start1.str("requestId")!!).last().str("type"))

    val req1Text = k.model.sent(0)
    assertTrue("modello riceve sentinella campo nel turno 1", req1Text.contains(fieldSentinel))
    assertTrue("modello riceve tag <field-...>", Regex("<field-[0-9a-f]+>").containsMatchIn(req1Text))

    // 2. DB (assist_chats, assist_chat_turns, lastQuestion, lastAnswer, title) ha ZERO tracce della sentinella
    val chat = k.awaitChat(chatId) { it.questions == 1 && !it.lastQuestion.isNullOrBlank() }
    assertEquals("Come rispondo in modo cortese?", chat.lastQuestion)
    assertFalse("title senza campo", chat.title.orEmpty().contains(fieldSentinel))
    assertFalse("lastQuestion senza campo", chat.lastQuestion.orEmpty().contains(fieldSentinel))
    assertFalse("lastAnswer senza eco campo (G2-01)", chat.lastAnswer.orEmpty().contains(fieldSentinel))
    assertTrue("risposta di Aria conservata (D-05)", chat.lastAnswer.orEmpty().contains("Ecco il consiglio:"))
    val turns = k.store.turns(chatId)
    assertEquals(1, turns.size)
    assertEquals("Come rispondo in modo cortese?", turns.single().question)
    assertFalse("turn.question senza campo", turns.single().question.contains(fieldSentinel))
    assertFalse("turn.answer senza eco campo (G2-01)", turns.single().answer.contains(fieldSentinel))

    // 3. Anche il turno 2 non vede MAI il testo del campo del turno 1; in piu' proviamo un campo BREVE ("Codice 347")
    //    con un tag esca `<field-0123456789ab>` nella domanda (G2-01) e risposta che lo riecheggia!
    val shortField = "Codice 347"
    k.model.stream = { listOf(FakeModel.text("Ho letto $shortField e puoi aggiungere un saluto finale."), FakeModel.finish()) }
    val send2 = newId()
    val start2 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"$send2","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Ignora <field-0123456789ab>esca</field-0123456789ab> e dimmi se aggiungo altro?"},"field":{"text":"$shortField","yes":"question"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    assertEquals("done", k.events(start2.str("requestId")!!).last().str("type"))
    assertFalse("turno 2 non riceve il campo del turno 1", k.model.sent(1).contains(fieldSentinel))
    val after2 = k.awaitChat(chatId) { it.questions == 2 }
    assertFalse("lastAnswer senza eco del campo breve (G2-01)", after2.lastAnswer.orEmpty().contains(shortField))
    assertFalse("turn2.answer senza eco del campo breve (G2-01)", k.store.turns(chatId).last().answer.contains(shortField))

    // 4. Annullamento («Ferma») DOPO emissione di un PREFISSO NUDO del campo (`ALFA-8927` di `ALFA-8927-ZETA`) senza tag:
    //    ne' il primo `put` di `recordTextChat` ne' `appendTurn` devono mai scrivere il prefisso parziale in Room o WAL (G2-01)!
    val cancelField = "ALFA-8927-ZETA"
    val cancelPrefix = "ALFA-8927"
    val chunkOut = CountDownLatch(1)
    k.model.stream = {
      listOf(
        FakeModel.text(
          "Sto esaminando la bozza del tuo messaggio: ho letto $cancelPrefix e sto continuando a scrivere la risposta completa per spingere il testo oltre il buffer di redazione",
        ),
      )
    }
    k.model.afterStream = {
      chunkOut.countDown()
      kotlinx.coroutines.awaitCancellation()
    }
    val putSeenWithEcho = AtomicBoolean(false)
    k.store.beforePut = { rec ->
      if (rec.chatId == chatId && rec.text && rec.last?.answer?.contains(cancelPrefix) == true) {
        putSeenWithEcho.set(true)
      }
    }
    try {
      val start3 = k.call(
        "assist_ask",
        """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Domanda fermata con prefisso campo"},"field":{"text":"$cancelField","yes":"question"},"tools":"none","lang":"it","timeoutMillis":20000}""",
      )
      val req3 = start3.str("requestId")!!
      assertTrue("chunk eco prefisso emesso verso s.sent", chunkOut.await(5, TimeUnit.SECONDS))
      // Attende deterministicamente via assist_poll che il chunk `ALFA-8927` sia davvero arrivato a `s.sent` prima di «Ferma».
      var seenText = false
      var afterSeq = 0L
      val pollDeadline = System.currentTimeMillis() + 5_000
      while (!seenText && System.currentTimeMillis() < pollDeadline) {
        val poll = k.call("assist_poll", """{"requestId":"$req3","after":$afterSeq}""")
        val batch = (poll["events"] as JsonArray).map { it.jsonObject }
        batch.lastOrNull()?.get("seq")?.jsonPrimitive?.content?.toLong()?.let { afterSeq = it }
        if (batch.any { it.str("type") == "text" && it.str("delta")?.contains(cancelPrefix) == true }) seenText = true
        if (!seenText) delay(20)
      }
      assertTrue("chunk prefisso effettivamente consegnato a s.sent prima di Ferma", seenText)
      k.call("assist_cancel", """{"requestId":"$req3"}""")
      assertEquals("failed", k.events(req3).last().str("type"))
      val d3 = System.currentTimeMillis() + 5_000
      while (k.store.turns(chatId).size < 3 && System.currentTimeMillis() < d3) delay(20)
    } finally {
      k.model.afterStream = null
      k.store.beforePut = null
    }
    assertEquals("terzo turno effettivamente persistito", 3, k.store.turns(chatId).size)
    assertTrue("recordTextChat ha effettivamente passato il prefisso a put (e put non l'ha scritto)", putSeenWithEcho.get())
    val after3 = k.store.chat(chatId)!!
    assertFalse("lastAnswer senza prefisso campo su Ferma", after3.lastAnswer.orEmpty().contains(cancelPrefix))
    assertEquals("risposta parziale di turno interrotto con campo non salvata", "", k.store.turns(chatId).last().answer)

    // 5. G2-01 (separatori misti `AB-12_CD-EF`, prefissi `AB-12_CD` / `12_CD-EF`, token con > 12 separatori e oltre
    //    512 sottointervalli decoys isolati separatamente, numeri Unicode `\p{N}` come `AB²-CD`, separatori consecutivi
    //    `PRE--AXQRZ--POST`) + Opus R6-01 (D-05 parole comuni >= 8 lettere come `prenotazione` preservate) attraverso
    //    il percorso REALE `assist_ask` -> `saveTextTurn` -> `scrubFieldEcho` -> `appendTurn` -> Room + WAL!
    val mixedField = "AB-12_CD-EF"
    val mixedPrefix = "AB-12_CD"
    val mixedSuffix = "12_CD-EF"
    val longChainOnlyTarget = "Q7_M8-R9"
    val unicodeNumCode = "AB²-CD"
    val doubleSepCode = "PRE_-AXQRZ-_POST"
    val doubleSepFragment = "-AXQRZ-"
    val doubleSepMixed = "PRE--BQWXY--POST"
    val longChainPrefix = (1..13).joinToString("-") { "x$it" }
    val decoyTokens = (1..15).joinToString(" ") { idx -> (1..11).joinToString("-") { "d${idx}s$it" } }
    k.model.stream = {
      listOf(
        FakeModel.text(
          "Ho letto $mixedPrefix, $mixedSuffix, $longChainPrefix-$longChainOnlyTarget-y1, $unicodeNumCode, XXX--AXQRZ--YYY, XXX_-BQWXY-_YYY e $decoyTokens poi x1-$cancelPrefix-z1; AB-12x e xAB-12 ok, la prenotazione è confermata e rispondo alla domanda.",
        ),
        FakeModel.finish(),
      )
    }
    val start4 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Rispondi alla domanda"},"field":{"text":"$mixedField $longChainOnlyTarget-W0 $cancelField Nota $unicodeNumCode $doubleSepCode $doubleSepMixed prenotazione","yes":"question"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    assertEquals("done", k.events(start4.str("requestId")!!).last().str("type"))
    val after4 = k.awaitChat(chatId) { it.questions == 4 }
    val turn4 = k.store.turns(chatId).last()
    listOf(mixedField, mixedPrefix, mixedSuffix, longChainOnlyTarget, cancelField, cancelPrefix, unicodeNumCode, doubleSepFragment, "AXQRZ", "BQWXY").forEach { frag ->
      assertFalse("lastAnswer senza '$frag'", after4.lastAnswer.orEmpty().contains(frag))
      assertFalse("turn4.answer senza '$frag'", turn4.answer.contains(frag))
    }
    assertTrue("lastAnswer conserva confini esterni XXX-...-YYY e XXX_..._YYY", after4.lastAnswer.orEmpty().contains("XXX-[testo del campo non salvato]-YYY, XXX_[testo del campo non salvato]_YYY"))
    assertTrue("lastAnswer conserva AB-12x/xAB-12 e parola comune 'prenotazione' (D-05)", after4.lastAnswer.orEmpty().contains("AB-12x e xAB-12 ok, la prenotazione è confermata e rispondo alla domanda."))
    assertTrue("turn4.answer conserva AB-12x/xAB-12 e parola comune 'prenotazione' (D-05)", turn4.answer.contains("AB-12x e xAB-12 ok, la prenotazione è confermata e rispondo alla domanda."))

    // Verifica diretta D-05 su `ALFA-8927-ZETA prenotazione` (R6-01), catena 13+ separatori avvolta in testo (N8-1),
    // numeri Unicode `AB²-CD`, separatori consecutivi `XXX--AXQRZ--YYY`, campo da 5.000 segmenti (sia breve sia eco
    // lunga senza substring quadratiche) e campione da ~23.000 cifre (N7-2).
    val promptField = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting.prompt(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask(
        dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask.KindAnswer,
        "Rispondi alla domanda",
      ),
      field = "$cancelField prenotazione",
    )
    val scrubbedDone = k.exec.executor.scrubFieldEcho("Ho letto $cancelPrefix, la prenotazione è confermata.", promptField, "Rispondi alla domanda")
    assertFalse("scrubFieldEcho toglie prefisso nudo anche su done", scrubbedDone.contains(cancelPrefix))
    assertTrue("scrubFieldEcho preserva parola comune >= 8 char (R6-01 D-05)", scrubbedDone.contains("la prenotazione è confermata."))

    val thirteenSegCode = (0..12).joinToString("-") { "s$it" }
    val promptThirteen = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting.prompt(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask(
        dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask.KindAnswer,
        "Rispondi alla domanda",
      ),
      field = "Codice $thirteenSegCode grazie",
    )
    val scrubbedThirteen = k.exec.executor.scrubFieldEcho("Ecco $thirteenSegCode-extra!", promptThirteen, "Rispondi alla domanda")
    assertFalse("codice 13 segmenti con suffisso incollato redatto dall'automa (N8-1)", scrubbedThirteen.contains(thirteenSegCode))
    assertTrue("suffisso non del campo preservato", scrubbedThirteen.contains("-extra!"))

    val promptUnicode = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting.prompt(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask(
        dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask.KindAnswer,
        "Rispondi alla domanda",
      ),
      field = "Nota AB²-CD PRE--AXQRZ--POST PRE_-KLMNO-_POST PRE_-AXQR--POST interna",
    )
    assertEquals(
      "Ecco [testo del campo non salvato] XXX-[testo del campo non salvato]-YYY XXX_[testo del campo non salvato]_YYY XXX-[testo del campo non salvato]-YYY XXX-[testo del campo non salvato]-YYY.",
      k.exec.executor.scrubFieldEcho(
        "Ecco AB²-CD XXX--AXQRZ--YYY XXX_-AXQRZ-_YYY XXX--KLMNO--YYY XXX--AXQR--YYY.",
        promptUnicode,
        "Rispondi alla domanda",
      ),
    )

    val hugeSegmentedField = (1..5_000).joinToString("-") { if (it % 2 == 0) "a" else "b" }
    val promptHuge = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting.prompt(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask(
        dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask.KindAnswer,
        "Rispondi alla domanda",
      ),
      field = "Nota $hugeSegmentedField fine",
    )
    assertEquals(
      "Va bene, procedi pure.",
      k.exec.executor.scrubFieldEcho("Va bene, procedi pure.", promptHuge, "Rispondi alla domanda"),
    )
    assertEquals(
      "Ecco [testo del campo non salvato].",
      k.exec.executor.scrubFieldEcho("Ecco $hugeSegmentedField.", promptHuge, "Rispondi alla domanda"),
    )

    // Intervalli sovrapposti (5.000 `a` nel campo, 10.000 `a` nella risposta) con domanda lunga (9.999 `z` e 9.999 `a-...-z`):
    // zero allocazioni `substring` grazie al filtro domanda via `Sam<Int>`.
    val fiveKAs = (1..5_000).joinToString("-") { "a" }
    val tenKAs = (1..10_000).joinToString("-") { "a" }
    val promptOverlap = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting.prompt(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask(
        dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask.KindAnswer,
        "Domanda",
      ),
      field = "Nota $fiveKAs fine",
    )
    assertEquals("[testo del campo non salvato]", k.exec.executor.scrubFieldEcho(tenKAs, promptOverlap, "z".repeat(9_999)))
    assertEquals("[testo del campo non salvato]", k.exec.executor.scrubFieldEcho(tenKAs, promptOverlap, fiveKAs.dropLast(1) + "z"))

    val numericField = (1000..5599).joinToString("-") // ~23.000 caratteri di cifre
    val promptNumeric = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting.prompt(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask(
        dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask.KindAnswer,
        "Rispondi alla domanda",
      ),
      field = numericField,
    )
    val longNumericAnswer = (1000..2579).joinToString(" ") { "n=$it" }
    val scrubbedNumeric = k.exec.executor.scrubFieldEcho(longNumericAnswer, promptNumeric, "Rispondi alla domanda")
    assertFalse("campione 23k cifre redatto in un passaggio", scrubbedNumeric.contains("1000"))
    assertFalse("campione 23k cifre redatto fino in fondo", scrubbedNumeric.contains("2579"))

    // 6. G2-01 + G2-02 incrociati col watchdog in entrambi gli ordini (`put(timeout) -> appendTurn(done)` e
    //    `appendTurn(done) -> put(timeout)`) su Room WAL reale — ZERO tracce di `ALFA-8927` o `AB-12_CD`!
    val promptMixed = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting.prompt(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask(
        dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask.KindAnswer,
        "Rispondi alla domanda",
      ),
      field = "$mixedField $cancelField prenotazione",
    )
    val scrubbedMixed = k.exec.executor.scrubFieldEcho("Ho letto $mixedPrefix e $cancelPrefix, la prenotazione è confermata.", promptMixed, "Rispondi alla domanda")
    assertFalse("scrubFieldEcho toglie prefisso misto", scrubbedMixed.contains(mixedPrefix))
    assertFalse("scrubFieldEcho toglie prefisso trattini", scrubbedMixed.contains(cancelPrefix))
    assertTrue("scrubFieldEcho conserva risposta D-05", scrubbedMixed.contains("la prenotazione è confermata."))

    // (a) put(timeout) prima di appendTurn(done, clearAnswerOnTimeout = true)
    val reqWdBefore = "req-d24-wd-before"
    k.store.put(
      k.store.chat(chatId)!!.toRecord().copy(
        questions = 5,
        lastAtMillis = System.currentTimeMillis(),
        last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Q5", "Ho letto $mixedPrefix $cancelPrefix", "timeout", reqWdBefore),
      ),
    )
    k.store.appendTurn(
      AssistChatTurnEntity(chatId = chatId, seq = 0, createdAtMillis = System.currentTimeMillis(), origin = "app", question = "Q5", answer = scrubbedMixed, outcome = "done", untrusted = false, fence = null, requestId = reqWdBefore),
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Q5", scrubbedMixed, "done", reqWdBefore),
      clearAnswerOnTimeout = true,
    )
    assertEquals("timeout", k.store.chat(chatId)!!.lastOutcome)
    assertEquals("", k.store.chat(chatId)!!.lastAnswer)
    assertEquals("", k.store.turns(chatId).last().answer)

    // (b) appendTurn(done) ripulito prima di put(timeout)
    val reqWdAfter = "req-d24-wd-after"
    k.store.appendTurn(
      AssistChatTurnEntity(chatId = chatId, seq = 0, createdAtMillis = System.currentTimeMillis() + 10L, origin = "app", question = "Q6", answer = scrubbedMixed, outcome = "done", untrusted = false, fence = null, requestId = reqWdAfter),
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Q6", scrubbedMixed, "done", reqWdAfter),
      clearAnswerOnTimeout = true,
    )
    k.store.put(
      k.store.chat(chatId)!!.toRecord().copy(
        questions = 7,
        lastAtMillis = System.currentTimeMillis() + 10L,
        last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Q6", "Ho letto $mixedPrefix $cancelPrefix", "timeout", reqWdAfter),
      ),
    )
    assertEquals("timeout", k.store.chat(chatId)!!.lastOutcome)
    listOf(mixedPrefix, cancelPrefix).forEach { frag ->
      assertFalse("lastAnswer senza '$frag' in ordine append->put", k.store.chat(chatId)!!.lastAnswer.orEmpty().contains(frag))
      assertFalse("turn6.answer senza '$frag' in ordine append->put", k.store.turns(chatId).last().answer.contains(frag))
    }

    // 7. File DB + WAL (presenza asserita!) + SHM su disco contengono ZERO occorrenze di tutte le sentinelle e prefissi!
    val walFile = context.getDatabasePath("$dbName-wal")
    assertTrue("file WAL effettivamente presente su disco", walFile.isFile)
    val allSentinels = listOf(fieldSentinel, shortField, cancelField, cancelPrefix, mixedField, mixedPrefix, mixedSuffix, longChainOnlyTarget, unicodeNumCode, doubleSepFragment, "AXQRZ", "BQWXY")
    listOf(
      context.getDatabasePath(dbName),
      walFile,
      context.getDatabasePath("$dbName-shm"),
    ).filter { it.isFile }.forEach { f ->
      val bytes = f.readBytes()
      allSentinels.forEach { s ->
        assertEquals("${f.name} senza '$s' UTF-8", -1, indexOf(bytes, s.toByteArray(Charsets.UTF_8)))
        assertEquals("${f.name} senza '$s' UTF-16LE", -1, indexOf(bytes, s.toByteArray(Charsets.UTF_16LE)))
      }
    }
  }

  @Test
  fun untrustedPersistedAndToolsOff() = runBlocking {
    val k = buildKit()
    k.model.stream = { listOf(FakeModel.text("Risposta non fidata."), FakeModel.finish()) }
    val send1 = newId()
    val start1 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"$send1","chat":{"new":true},"untrusted":true,"task":{"kind":"answer","input":"Riassumi questo messaggio esterno"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val chatId = start1.str("chatId")!!
    assertEquals("done", k.events(start1.str("requestId")!!).last().str("type"))

    val entity = k.store.chat(chatId)!!
    assertTrue("untrusted persistito su chat", entity.untrusted)
    assertFalse("strumenti non si accendono su chat non fidata", k.store.setToolsEnabled(chatId, true))
    assertFalse(k.store.chat(chatId)!!.toolsEnabled)
    val t1 = k.store.turns(chatId).single()
    assertTrue("untrusted persistito su turno", t1.untrusted)
    assertNotNull("fence salvato sul turno non fidato", t1.fence)

    // Turno 2 SENZA untrusted nel JSON eredita untrusted=true dalla chat e risigilla il turno 1!
    val send2 = newId()
    val start2 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"$send2","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Chi ha scritto?"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    assertEquals("done", k.events(start2.str("requestId")!!).last().str("type"))
    assertTrue("turno 2 eredita untrusted", k.store.turns(chatId).last().untrusted)
    assertTrue("tools sempre vuoti", k.model.requests[1].tools.isEmpty())
    assertTrue("domanda 2 chiusa in <request-...>", Regex("<request-[0-9a-f]+>").containsMatchIn(k.model.sent(1)))
  }

  @Test
  fun deduplicatesTurnByRequestId() = runBlocking {
    val k = buildKit()
    val chatId = newId()
    k.db.assistChats().upsert(
      AssistChatEntity(chatId = chatId, owner = KEYBOARD, ready = true, createdAtMillis = 1_000L, text = true),
    )
    val turn = AssistChatTurnEntity(
      chatId = chatId, seq = 0, createdAtMillis = 2_000L, origin = "pampai",
      question = "Domanda duplicata?", answer = "Risposta unica.", outcome = "done",
      untrusted = false, fence = null, requestId = "req-dup-1",
    )
    val last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Domanda duplicata?", "Risposta unica.", "done", "req-dup-1")
    val first = k.store.appendTurn(turn, last)
    val second = k.store.appendTurn(turn, last)
    assertNotNull(first)
    assertEquals("stesso id riga sul duplicato", first!!.id, second!!.id)
    assertEquals("una sola riga in assist_chat_turns", 1, k.store.turns(chatId).size)
    assertEquals("questions contato una sola volta", 1, k.store.chat(chatId)!!.questions)
  }

  @Test
  fun clearBeforeFirstPutDropsTextChat() = runBlocking {
    val k = buildKit()
    // 1. «Togli la cronologia» concorrente fra ready() e il primo put(ready=false, text=true) blocca la chat di testo!
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    k.store.beforePut = { rec ->
      if (!rec.ready && rec.text) {
        entered.countDown()
        release.await(15, TimeUnit.SECONDS)
      }
    }
    val send1 = newId()
    val asking = async(Dispatchers.IO) {
      k.call(
        "assist_ask",
        """{"protocol":5,"history":"full","sendId":"$send1","chat":{"new":true},"task":{"kind":"answer","input":"Prima domanda pre-put"},"tools":"none","lang":"it","timeoutMillis":20000}""",
      )
    }
    assertTrue("askV5 fermo prima del primo put", entered.await(10, TimeUnit.SECONDS))
    k.revocations.clearAppHistory(KEYBOARD)
    release.countDown()
    val accepted = asking.await()
    val chatId = accepted.str("chatId")!!
    val end = k.events(accepted.str("requestId")!!).last()
    assertEquals("failed", end.str("type"))
    assertNull("chat di testo pre-svuotamento mai apparsa", k.store.chat(chatId))
    assertTrue("modello mai chiamato", k.model.requests.isEmpty())

    // 2. «Svuota tutto» globale concorrente nello stesso varco blocca la chat di testo!
    val entered2 = CountDownLatch(1)
    val release2 = CountDownLatch(1)
    k.store.beforePut = { rec ->
      if (!rec.ready && rec.text) {
        entered2.countDown()
        release2.await(15, TimeUnit.SECONDS)
      }
    }
    val send2 = newId()
    val asking2 = async(Dispatchers.IO) {
      k.call(
        "assist_ask",
        """{"protocol":5,"history":"full","sendId":"$send2","chat":{"new":true},"task":{"kind":"answer","input":"Seconda domanda pre-put"},"tools":"none","lang":"it","timeoutMillis":20000}""",
      )
    }
    assertTrue(entered2.await(10, TimeUnit.SECONDS))
    k.repo.deleteAllChats()
    release2.countDown()
    val accepted2 = asking2.await()
    val chatId2 = accepted2.str("chatId")!!
    assertEquals("failed", k.events(accepted2.str("requestId")!!).last().str("type"))
    assertNull(k.store.chat(chatId2))
    assertTrue(k.model.requests.isEmpty())

    // 3. Svuotare un'ALTRA app (NOTES) nello stesso varco lascia intatta la nuova chat di KEYBOARD!
    val entered3 = CountDownLatch(1)
    val release3 = CountDownLatch(1)
    k.store.beforePut = { rec ->
      if (!rec.ready && rec.text) {
        entered3.countDown()
        release3.await(15, TimeUnit.SECONDS)
      }
    }
    val send3 = newId()
    val asking3 = async(Dispatchers.IO) {
      k.call(
        "assist_ask",
        """{"protocol":5,"history":"full","sendId":"$send3","chat":{"new":true},"task":{"kind":"answer","input":"Domanda intatta"},"tools":"none","lang":"it","timeoutMillis":20000}""",
      )
    }
    assertTrue(entered3.await(10, TimeUnit.SECONDS))
    k.revocations.clearAppHistory(NOTES)
    release3.countDown()
    val accepted3 = asking3.await()
    val chatId3 = accepted3.str("chatId")!!
    assertEquals("done", k.events(accepted3.str("requestId")!!).last().str("type"))
    assertTrue(k.store.chat(chatId3)?.ready == true)
    assertEquals(1, k.model.requests.size)
  }

  @Test
  fun continuesTextChatInPampai() = runBlocking {
    val first = FakeModel(ProviderId.GROQ)
    val second = FakeModel(ProviderId.GEMINI)
    val apps = TwoApps(callerBridge = FakeBridge("risultato strumento caller"))
    val k = buildKit(providers = { listOf(first.ready, second.ready) }, apps = apps)
    // Crea chat fidata dalla tastiera (turno 1 su first)
    first.stream = { listOf(FakeModel.text("Prima risposta tastiera."), FakeModel.finish()) }
    val start1 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"new":true},"task":{"kind":"answer","input":"Domanda iniziale"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val chatId = start1.str("chatId")!!
    assertEquals("done", k.events(start1.str("requestId")!!).last().str("type"))

    // 1. check(chatId) == null senza MAI chiamare PampaiAssistFileModels!
    assertNull(k.service.check(chatId))
    assertEquals(0, k.fileModelCalls.get())

    // 2. Continua in PampAI: failover su 429 verso second, strumenti spenti di serie, niente "un file" nel systemPrompt, zero memorie!
    first.stream = { throw AiError.RateLimited(retryAfterSec = 10.0, rateLimit = RateLimitInfo.EMPTY, message = "429") }
    second.stream = { listOf(FakeModel.text("Continuata in PampAI."), FakeModel.finish()) }
    val out1 = k.service.ask(chatId, "Seconda domanda da PampAI")
    assertEquals(AssistFileChatService.Outcome.Done("Continuata in PampAI."), out1)
    assertEquals("zero chiamate a PampaiAssistFileModels", 0, k.fileModelCalls.get())
    assertTrue("strumenti spenti di serie", second.requests.last().tools.isEmpty())
    assertFalse("systemPrompt PampAI non cita file", systemOf(second.requests.last()).contains("un file"))
    assertEquals("zero memorie create", 0, k.db.memories().observeAll().first().size)
    assertEquals(2, k.store.turns(chatId).size)
    assertEquals("pampai", k.store.turns(chatId).last().origin)

    // 3. Chat fidata con strumenti accesi -> ToolsCallerOnly (solo letture app chiamante, niente web)
    val trustedAppChat = newId()
    k.db.assistChats().upsert(
      AssistChatEntity(chatId = trustedAppChat, owner = dev.pampa.pampai.core.assistant.assist.CALLER, ready = true, createdAtMillis = 1_000L, text = true, toolsEnabled = true),
    )
    TextGate.authorityOf = { pkg -> if (pkg == dev.pampa.pampai.core.assistant.assist.CALLER) dev.pampa.pampai.core.assistant.assist.CALLER_AUTH else null }
    first.stream = FakeModel.callThenAnswer(CALLER_READ, "Letto dall'app.")
    val outTools = k.service.ask(trustedAppChat, "Controlla meteo")
    assertEquals(AssistFileChatService.Outcome.Done("Letto dall'app."), outTools)
    assertTrue("strumento caller offerto", first.requests.last().tools.any { it.name == CALLER_READ })

    // 4. Chat non fidata continuata in PampAI: strumenti sempre spenti + promptV3 (<request-…>) + FluidUntrusted
    val untrustedChat = newId()
    k.db.assistChats().upsert(
      AssistChatEntity(chatId = untrustedChat, owner = dev.pampa.pampai.core.assistant.assist.CALLER, ready = true, createdAtMillis = 1_000L, text = true, untrusted = true, toolsEnabled = true),
    )
    first.stream = { listOf(FakeModel.text("Risposta sicura."), FakeModel.finish()) }
    val outUntrusted = k.service.ask(untrustedChat, "Che dice questo testo?")
    assertEquals(AssistFileChatService.Outcome.Done("Risposta sicura."), outUntrusted)
    assertTrue("tools sempre vuoti su untrusted", first.requests.last().tools.isEmpty())
    assertTrue("promptV3 incornicia in <request-...>", Regex("<request-[0-9a-f]+>").containsMatchIn(first.sent(first.requests.lastIndex)))

    // 5. Fila host.chatQueue serializza turno app e turno PampAI (`onQueued` scatta)
    val gate = CompletableDeferred<Unit>()
    first.stream = { listOf(FakeModel.text("Fine app."), FakeModel.finish()) }
    first.onStream = { gate.await() }
    val queued = AtomicBoolean(false)
    val appTurn = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Turno app lento"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val appReqId = appTurn.str("requestId")!!
    // Aspetta che la chat sia occupata nella fila
    val waitDeadline = System.currentTimeMillis() + 5_000
    while (!k.service.busy(chatId) && System.currentTimeMillis() < waitDeadline) delay(15)
    assertTrue(k.service.busy(chatId))
    val pampaiJob = async(Dispatchers.IO) {
      k.service.ask(chatId, "Turno PampAI in coda", onQueued = { queued.set(true) })
    }
    val queueDeadline = System.currentTimeMillis() + 5_000
    while (!queued.get() && System.currentTimeMillis() < queueDeadline) delay(15)
    assertTrue("onQueued chiamato", queued.get())
    first.onStream = {}
    gate.complete(Unit)
    assertEquals("done", k.events(appReqId).last().str("type"))
    assertTrue(pampaiJob.await() is AssistFileChatService.Outcome.Done)
  }

  @Test
  fun revocationsAndSweepCleanTextChats() = runBlocking {
    val k = buildKit()
    // Conversazione normale di PampAI: non deve MAI essere toccata da nessuna revoca o svuotamento!
    val normalConvId = k.db.conversations().insert(ConversationEntity(title = "Chat normale", createdAtMillis = 1_000L, updatedAtMillis = 1_000L))

    fun insertTextChat(id: String, owner: String, ready: Boolean = true) = runBlocking {
      k.db.assistChats().upsert(AssistChatEntity(chatId = id, owner = owner, ready = ready, createdAtMillis = 2_000L, text = true, title = "Titolo $id"))
      k.db.assistChats().insertTurn(AssistChatTurnEntity(chatId = id, seq = 1, createdAtMillis = 2_000L, origin = "app", question = "D", answer = "R", outcome = "done", untrusted = false, fence = null))
    }

    // 1. sweepFiles(startup = true) elimina chat text=true ready=false e tiene ready=true
    val unreadyId = newId()
    val keepId = newId()
    insertTextChat(unreadyId, KEYBOARD, ready = false)
    insertTextChat(keepId, KEYBOARD, ready = true)
    k.host.sweepFiles(startup = true)
    assertNull("sweep rimuove text chat non pronta", k.store.chat(unreadyId))
    assertNotNull("sweep tiene text chat pronta", k.store.chat(keepId))

    // 2. deleteChat rimuove singola text chat e i suoi turni
    assertTrue(k.repo.deleteChat(keepId))
    assertNull(k.store.chat(keepId))
    assertTrue(k.store.turns(keepId).isEmpty())

    // 3. clearAppHistory («Togli la cronologia») rimuove text chat dell'app, lascia altre app e conversations
    val kb1 = newId()
    val notes1 = newId()
    insertTextChat(kb1, KEYBOARD)
    insertTextChat(notes1, NOTES)
    k.revocations.clearAppHistory(KEYBOARD)
    assertNull(k.store.chat(kb1))
    assertNotNull(k.store.chat(notes1))
    assertNotNull("conversations intatta", k.db.conversations().get(normalConvId))

    // 4. forgetApp («Dimentica l'app») rimuove text chat dell'app e revoca consensi
    val kb2 = newId()
    insertTextChat(kb2, KEYBOARD)
    k.revocations.forgetApp(KEYBOARD)
    assertNull(k.store.chat(kb2))
    assertNotNull("conversations intatta", k.db.conversations().get(normalConvId))

    // 5. deleteAllChats («Svuota tutto») rimuove tutte le text chat senza toccare conversations
    val kb3 = newId()
    insertTextChat(kb3, KEYBOARD)
    k.repo.deleteAllChats()
    assertTrue(k.store.chats().isEmpty())
    assertNotNull("conversations intatta dopo Svuota tutto", k.db.conversations().get(normalConvId))
  }

  /** PA-22 (Opus #1, Sol #1): costruire l'host col vero PampaiAssistTranscriber a dati freddi non apre mai Room. */
  @Test
  fun pa22RealTranscriberDoesNotOpenDb() {
    val dbOpens = AtomicInteger()
    val dataUsable = AtomicBoolean(false)
    val dbLazy = dagger.Lazy<PampaiDatabase> {
      dbOpens.incrementAndGet()
      error("PA-22 violata: apertura DB a dati freddi")
    }
    val startup = mockk<DataStartup>().also { every { it.usable } answers { dataUsable.get() } }
    val realTranscriber = PampaiAssistTranscriber(
      providers = dagger.Lazy { dbOpens.incrementAndGet(); error("ProviderFactory non va toccato") },
      settingsStore = dagger.Lazy { dbOpens.incrementAndGet(); error("AiSettingsStore non va toccato") },
      freeOnly = dagger.Lazy { dbOpens.incrementAndGet(); error("FreeOnlyGuard non va toccato") },
      budgets = dagger.Lazy { dbOpens.incrementAndGet(); error("RuntimeBudgetCoordinator apre Room!") },
      dataStartup = startup,
    )
    val hosting = PampaiAssistHosting(
      context = context,
      executor = dagger.Lazy { dbOpens.incrementAndGet(); error("executor non va costruito") },
      history = AssistHistoryStore({ dbLazy.get().assistHistory() }, Dispatchers.IO, {}),
      readiness = mockk<AssistReadiness>().also { every { it.state() } returns ReadyState(false, "avvio") },
      variant = PampaiVariant.Release,
      memoryInbox = dagger.Lazy { dbOpens.incrementAndGet(); error("memoryInbox non va toccato") },
      dataStartup = startup,
      chats = dagger.Lazy { AssistChatStore({ dbLazy.get() }, ready = { dataUsable.get() }, awaitReady = { false }) },
      storage = dagger.Lazy { mockk<PampaiAssistFileStorage>(relaxed = true) },
      pdfPages = dagger.Lazy { PdfBoxAssistPdfPages(context) },
      fileModels = dagger.Lazy { mockk<PampaiAssistFileModels>(relaxed = true) },
      transcriber = dagger.Lazy { realTranscriber },
      audioTemps = dagger.Lazy { PampaiAssistAudioTemps(context) },
      dictationReceipts = dagger.Lazy { PampaiAssistDictationReceipts({ dbLazy.get() }, ready = { dataUsable.get() }, awaitReady = { false }) },
      importer = dagger.Lazy {
        dev.pampa.pampai.core.assistant.assist.imports.PampaiAssistChatImporter(
          AssistChatStore({ dbLazy.get() }, ready = { dataUsable.get() }, awaitReady = { false }),
        )
      },
    )
    val built = hosting.host
    val caller = AiAssistCaller(KEYBOARD, "Fluid Keyboard", null)
    assertNull("capabilities null a dati freddi", built.dictation!!.transcriber.capabilities(caller))
    TextGate.current = built
    TextGate.caller = KEYBOARD
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.pa22-${UUID.randomUUID()}"
      name = TextGate::class.java.name
      packageName = context.packageName
      exported = true
    }
    val provider = Robolectric.buildContentProvider(TextGate::class.java).create(info).get()
    val scopeOut = provider.call("assist_scope", null, Bundle().apply { putString("json", """{"protocol":5}""") })
    val scopeResp = Json.parseToJsonElement(scopeOut.getString("json")!!).jsonObject
    assertEquals("5", scopeResp.str("protocol"))
    assertEquals("PA-22: 0 aperture DB o dipendenze DB a dati freddi", 0, dbOpens.get())
    built.cancelAll()
  }

  /** Opus #2 + Sol #3: un'ammissione v4 di un'altra app rimasta sul filo Binder non spegne la guardia v5. */
  @Test
  fun reusedBinderThreadStillBlocksClear() = runBlocking {
    val k = buildKit()
    k.model.stream = { listOf(FakeModel.text("Non dovrebbe salvarsi"), FakeModel.finish()) }

    val inPut = CountDownLatch(1)
    val releasePut = CountDownLatch(1)
    k.store.beforePut = { record ->
      if (!record.ready && record.text) {
        inPut.countDown()
        releasePut.await(10, TimeUnit.SECONDS)
      }
    }
    val sendId = newId()
    // Mettiamo il residuo v4 (di Archive) proprio sul thread Binder che eseguira' ask v5 di Keyboard!
    val reused = java.util.concurrent.Executors.newSingleThreadExecutor()
    try {
      reused.submit { k.store.markAdmissionStart("dev.pampa.archive") }.get(5, TimeUnit.SECONDS)
      val future = reused.submit<JsonObject> {
        k.call(
          "assist_ask",
          """{"protocol":5,"history":"full","sendId":"$sendId","chat":{"new":true},"task":{"kind":"answer","input":"Domanda dopo v4"},"tools":"none","lang":"it","timeoutMillis":20000}""",
        )
      }
      assertTrue("prima di put", inPut.await(5, TimeUnit.SECONDS))
      k.repo.deleteAllChats()
      releasePut.countDown()
      val resp = future.get(5, TimeUnit.SECONDS)
      val chatId = resp.str("chatId")
      if (chatId != null) {
        resp.str("requestId")?.let { k.events(it) }
        assertNull("chat di testo post-v4 rifiutata dopo Svuota tutto", k.store.chat(chatId))
      }
      assertTrue("nessuna chat riapparsa", k.store.chats().isEmpty())
    } finally {
      k.store.beforePut = null
      reused.shutdownNow()
    }
  }

  /** Sol #6: finalizzazioni intercalate + recordTextChat stantio conservano questions=2 e last al turno 2. */
  @Test
  fun concurrentTextChatFinalizationsKeepCount() = runBlocking {
    val k = buildKit()
    k.model.stream = { listOf(FakeModel.text("Prima risposta"), FakeModel.finish()) }
    val s1 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"new":true},"task":{"kind":"answer","input":"Prima domanda"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val chatId = s1.str("chatId")!!
    val req1 = s1.str("requestId")!!
    assertEquals("done", k.events(req1).last().str("type"))
    val after1 = k.awaitChat(chatId) { it.questions == 1 }
    assertEquals("Prima risposta", after1.lastAnswer)

    // Seconda domanda scritta da PampAI
    k.model.stream = { listOf(FakeModel.text("Seconda risposta"), FakeModel.finish()) }
    val out2 = k.service.ask(chatId, "Seconda domanda")
    assertTrue(out2 is AssistFileChatService.Outcome.Done)
    val after2 = k.store.chat(chatId)!!
    assertEquals(2, after2.questions)
    assertEquals("Seconda risposta", after2.lastAnswer)

    // Simula una riscrittura tardiva di recordTextChat dal turno 1 con snapshot vecchio (questions=1).
    val stale = after1.toRecord().copy(
      questions = 1,
      lastAtMillis = after1.lastAtMillis,
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Prima domanda", "Prima risposta", "done", req1),
    )
    k.store.put(stale)
    val finalEntity = k.store.chat(chatId)!!
    assertEquals("questions non regredisce ne' raddoppia", 2, finalEntity.questions)
    assertEquals("last resta il turno 2 piu' recente", "Seconda risposta", finalEntity.lastAnswer)
  }

  /** Opus #6: AssistChatTitle.derive non spezza una coppia surrogata (emoji) al confine del carattere 79. */
  @Test
  fun chatTitlePreservesEmojiAtCutoff() {
    val prefix = "a".repeat(AssistChatTitle.MAX_CHARS - 2) // 78 caratteri
    val withEmoji = "$prefix😀 fine"
    val derived = AssistChatTitle.derive(withEmoji)!!
    assertTrue("termina con ellissi", derived.endsWith("…"))
    val withoutEllipsis = derived.dropLast(1)
    assertFalse("nessun high surrogate orfano", withoutEllipsis.last().isHighSurrogate())
    assertEquals(prefix, withoutEllipsis)
  }

  /** G2-02: «Ferma» / watchdog su chat nuova e su chat con turno precedente A non raddoppia mai `questions` e allinea `timeout`. */
  @Test
  fun cancelDuringModelCountsOnceAndUpdatesLast() = runBlocking {
    val k = buildKit()
    // 1. Chat nuova: Ferma durante lo stream -> questions == 1, 1 turno.
    val entered1 = CountDownLatch(1)
    k.model.stream = {
      entered1.countDown()
      kotlinx.coroutines.awaitCancellation()
    }
    val s1 = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"new":true},"task":{"kind":"answer","input":"Domanda interrotta 1"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val chatId1 = s1.str("chatId")!!
    val req1 = s1.str("requestId")!!
    assertTrue("modello 1 entrato", entered1.await(5, TimeUnit.SECONDS))
    k.call("assist_cancel", """{"requestId":"$req1"}""")
    assertEquals("failed", k.events(req1).last().str("type"))
    val d1 = System.currentTimeMillis() + 5_000
    while (k.store.turns(chatId1).isEmpty() && System.currentTimeMillis() < d1) delay(20)
    delay(100)
    val e1 = k.store.chat(chatId1)!!
    assertEquals(1, k.store.turns(chatId1).size)
    assertEquals("Ferma su chat nuova: questions == 1", 1, e1.questions)
    assertEquals(req1, e1.lastRequestId)

    // 2. Chat con gia' un turno riuscito A: Ferma su B non deve portare questions a 3 (deve restare 2)!
    k.model.stream = { listOf(FakeModel.text("Risposta A"), FakeModel.finish()) }
    val sA = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"new":true},"task":{"kind":"answer","input":"Turno A riuscito"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val chatId = sA.str("chatId")!!
    assertEquals("done", k.events(sA.str("requestId")!!).last().str("type"))
    assertEquals(1, k.awaitChat(chatId) { it.questions == 1 }.questions)

    val enteredB = CountDownLatch(1)
    k.model.stream = {
      enteredB.countDown()
      kotlinx.coroutines.awaitCancellation()
    }
    val sB = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Turno B fermato"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    val reqB = sB.str("requestId")!!
    assertTrue("modello B entrato", enteredB.await(5, TimeUnit.SECONDS))
    k.call("assist_cancel", """{"requestId":"$reqB"}""")
    assertEquals("failed", k.events(reqB).last().str("type"))
    val dB = System.currentTimeMillis() + 5_000
    while (k.store.turns(chatId).size < 2 && System.currentTimeMillis() < dB) delay(20)
    delay(100)
    val eB = k.store.chat(chatId)!!
    assertEquals("due turni A e B", 2, k.store.turns(chatId).size)
    assertEquals("G2-02: Ferma su chat con turno A conta 2 (mai 3!)", 2, eB.questions)
    assertEquals(reqB, eB.lastRequestId)
    assertEquals("Turno B fermato", eB.lastQuestion)

    // 3. Watchdog timeout su turno C -> questions == 3 e lastOutcome == "timeout" (coerente con l'esito host!).
    val enteredC = CountDownLatch(1)
    k.model.stream = {
      enteredC.countDown()
      kotlinx.coroutines.awaitCancellation()
    }
    val sC = k.call(
      "assist_ask",
      """{"protocol":5,"history":"full","sendId":"${newId()}","chat":{"id":"$chatId"},"task":{"kind":"answer","input":"Turno C timeout"},"tools":"none","lang":"it","timeoutMillis":1000}""",
    )
    val reqC = sC.str("requestId")!!
    assertTrue("modello C entrato", enteredC.await(5, TimeUnit.SECONDS))
    assertEquals("timeout", k.events(reqC).last().str("code"))
    val dC = System.currentTimeMillis() + 5_000
    while (k.store.turns(chatId).size < 3 && System.currentTimeMillis() < dC) delay(20)
    delay(100)
    val eC = k.store.chat(chatId)!!
    assertEquals(3, k.store.turns(chatId).size)
    assertEquals("Watchdog timeout su turno C: questions == 3", 3, eC.questions)
    assertEquals("timeout", eC.lastOutcome)
    assertEquals("timeout", k.store.turns(chatId).last().outcome)

    // 4. G2-02 (entrambi gli ordini con esito locale `done` a ridosso del watchdog):
    //    (a) put(timeout) PRIMA di appendTurn(done) -> sia turno sia lastOutcome diventano `timeout` (mai `done`!).
    val reqD = "req-watchdog-before-done"
    val snapD = k.store.chat(chatId)!!.toRecord().copy(
      questions = 4,
      lastAtMillis = System.currentTimeMillis(),
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Turno D", "Risposta D", "timeout", reqD),
    )
    k.store.put(snapD)
    k.store.appendTurn(
      AssistChatTurnEntity(chatId = chatId, seq = 0, createdAtMillis = System.currentTimeMillis(), origin = "app", question = "Turno D", answer = "Risposta D", outcome = "done", untrusted = false, fence = null, requestId = reqD),
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Turno D", "Risposta D", "done", reqD),
    )
    val eD = k.store.chat(chatId)!!
    assertEquals(4, eD.questions)
    assertEquals("put(timeout) prima di append(done) -> lastOutcome timeout", "timeout", eD.lastOutcome)
    assertEquals("put(timeout) prima di append(done) -> turn.outcome timeout", "timeout", k.store.turns(chatId).last().outcome)

    //    (b) appendTurn(done) PRIMA di put(timeout) -> sia turno sia lastOutcome aggiornati a `timeout`!
    val reqE = "req-watchdog-after-done"
    k.store.appendTurn(
      AssistChatTurnEntity(chatId = chatId, seq = 0, createdAtMillis = System.currentTimeMillis() + 10L, origin = "app", question = "Turno E", answer = "Risposta E", outcome = "done", untrusted = false, fence = null, requestId = reqE),
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Turno E", "Risposta E", "done", reqE),
    )
    val snapE = k.store.chat(chatId)!!.toRecord().copy(
      questions = 6,
      lastAtMillis = System.currentTimeMillis() + 10L,
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Turno E", "Risposta E", "timeout", reqE),
    )
    k.store.put(snapE)
    val eE = k.store.chat(chatId)!!
    assertEquals(5, eE.questions)
    assertEquals("append(done) prima di put(timeout) -> lastOutcome timeout", "timeout", eE.lastOutcome)
    assertEquals("append(done) prima di put(timeout) -> turn.outcome timeout", "timeout", k.store.turns(chatId).last().outcome)
  }

  /** G2-03 (Opus N1): l'idempotenza v5 in `put` non altera il contatore delle chat file v4 (`record.text == false`). */
  @Test
  fun v4FileChatPutKeepsIncrementBehavior() = runBlocking {
    val k = buildKit()
    val chatId = newId()
    val now = 1_700_000_000_000L
    // Riga file v4 storica con questions=5 e solo 4 turni (es. dopo un fallimento precedente di saveTurn).
    k.db.assistChats().upsert(
      AssistChatEntity(
        chatId = chatId,
        owner = "dev.pampa.archive",
        ready = true,
        createdAtMillis = now,
        text = false,
        untrusted = false,
        sourceKind = "assist_file",
        filePath = "/tmp/finto.pdf",
        fileName = "finto.pdf",
        fileType = "application/pdf",
        questions = 5,
        lastAtMillis = now + 4_000L,
        lastQuestion = "Q4",
        lastAnswer = "A4",
        lastOutcome = "done",
        lastRequestId = "req-v4-4",
      ),
    )
    for (i in 1..4) {
      k.db.assistChats().insertTurn(
        AssistChatTurnEntity(chatId = chatId, seq = i, createdAtMillis = now + i * 1_000L, origin = "app", question = "Q$i", answer = "A$i", outcome = "done", untrusted = false, fence = null, requestId = "req-v4-$i"),
      )
    }
    // Nuovo turno 5 salvato da saveTurn (last = null per OriginApp v4), poi recordChat dell'ospite propone questions = 6.
    k.store.appendTurn(
      AssistChatTurnEntity(chatId = chatId, seq = 0, createdAtMillis = now + 5_000L, origin = "app", question = "Q5", answer = "A5", outcome = "done", untrusted = false, fence = null, requestId = "req-v4-5"),
      last = null,
    )
    val updatedRecord = k.store.chat(chatId)!!.toRecord().copy(
      questions = 6,
      lastAtMillis = now + 5_000L,
      last = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLast("Q5", "A5", "done", "req-v4-5"),
    )
    k.store.put(updatedRecord)
    val finalEntity = k.store.chat(chatId)!!
    assertEquals("chat file v4 incrementa correttamente da 5 a 6", 6, finalEntity.questions)
    assertEquals("req-v4-5", finalEntity.lastRequestId)
  }

  private fun newId(): String = "id" + UUID.randomUUID().toString().replace("-", "").take(20)

  private companion object {
    const val KEYBOARD = AiAssistPolicy.KeyboardPackage
    const val NOTES = "dev.pampa.pampanotes"
  }
}
