package dev.pampa.pampai.core.assistant.assist.imports

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClient
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClientConfig
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportRole
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportSave
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThread
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.AssistExecutor
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistReadiness
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.ExecutorKit
import dev.pampa.pampai.core.assistant.assist.FakeModel
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.assist.files.AssistFileTurns
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_IMPORT
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_TEXT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistImportedThreadDao
import dev.pampa.pampai.core.assistant.db.AssistImportedThreadEntity
import dev.pampa.pampai.core.assistant.db.AssistImportedThreadMeta
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.every
import io.mockk.mockk
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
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
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.19 · `assist_import` (P-04) end-to-end: le conversazioni di ClasseViva in «Dalle app».
 *
 * Il percorso e' quello vero: `AiAssistClient.importChats` dell'engine (piano dei blocchi, SHA-256, nuovi tentativi)
 * -> `ContentProviderClient.call` di Robolectric -> un filo di prova ([ImportWire], che puo' perdere, inghiottire o
 * manomettere un blocco come un Binder che cade) -> il provider dell'engine (`AiAssistHostProvider.call`: cancello delle
 * firme, pacchetto dal sistema, `ScopeImport`, blocco) -> `AiAssistHost.importChats` -> `AiAssistImportInbox` ->
 * [PampaiAssistChatImporter] su Room in WAL. «Continua in PampAI» passa da [AssistFileChatService] e
 * `AssistExecutor` col fornitore finto; le pulizie dal repository e dal coordinatore delle revoche veri.
 *
 * Tutti i dati sono inventati e riconoscibili come tali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistChatImportEndToEndTest {

  /** Il provider dell'engine con la firma e il pacchetto del chiamante comandati dalla prova. */
  class ImportGate : AiAssistHostProvider() {
    override fun host(): AiAssistHost = current!!
    override fun chatImporter(): AiAssistChatImporter? = importer
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = signature
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(caller)
    override fun certificatesOf(packageName: String): Set<String> = emptySet()
    override fun toolsAuthorityOf(packageName: String): String? = null
    override fun labelOf(packageName: String): String = packageName

    companion object {
      @Volatile var current: AiAssistHost? = null
      @Volatile var importer: AiAssistChatImporter? = null
      @Volatile var signature: Int = PackageManager.SIGNATURE_MATCH
      @Volatile var caller: String = CLASSEVIVA
    }
  }

  /**
   * Il filo fra l'app e PampAI, all'autorita' vera `<pacchetto>.ai.assist`: passa le chiamate al provider dell'engine,
   * ricorda blocchi e risposte, e su comando perde un blocco prima o dopo l'ospite, ne inghiotte uno rispondendo
   * «pending» (un buco) o lo cambia in viaggio (manomissione).
   */
  class ImportWire : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
      val inner = gate ?: error("nessun ospite")
      val raw = extras?.getString(KEY_JSON)
      if (method != METHOD_IMPORT || raw == null) return inner.call(method, arg, extras)
      val json = Json.parseToJsonElement(raw).jsonObject
      frames += json
      if (dropBefore(json)) throw IllegalStateException("filo caduto")
      swallow(json)?.let { fake -> return Bundle().apply { putString(KEY_JSON, fake.toString()) } }
      val sent = mutate(json)
      val out = inner.call(method, arg, Bundle().apply { putString(KEY_JSON, sent.toString()) })
      val reply = out.getString(KEY_JSON)!!
      responses += reply
      if (dropAfter(json, Json.parseToJsonElement(reply).jsonObject)) throw IllegalStateException("risposta persa")
      return out
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
      @Volatile var gate: ImportGate? = null
      val frames = CopyOnWriteArrayList<JsonObject>()
      val responses = CopyOnWriteArrayList<String>()
      @Volatile var dropBefore: (JsonObject) -> Boolean = { false }
      @Volatile var dropAfter: (JsonObject, JsonObject) -> Boolean = { _, _ -> false }
      @Volatile var swallow: (JsonObject) -> JsonObject? = { null }
      @Volatile var mutate: (JsonObject) -> JsonObject = { it }

      fun reset() {
        gate = null
        frames.clear()
        responses.clear()
        dropBefore = { false }
        dropAfter = { _, _ -> false }
        swallow = { null }
        mutate = { it }
      }
    }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val toClose = mutableListOf<() -> Unit>()

  @After fun tearDown() {
    toClose.reversed().forEach { runCatching { it() } }
    toClose.clear()
    ImportGate.current = null
    ImportGate.importer = null
    ImportGate.signature = PackageManager.SIGNATURE_MATCH
    ImportGate.caller = CLASSEVIVA
    ImportWire.reset()
  }

  private class Kit(
    val dbName: String,
    val db: PampaiDatabase,
    val store: AssistChatStore,
    val importer: PampaiAssistChatImporter,
    val repo: AssistChatRepository,
    val revocations: AssistRevocationCoordinator,
    val model: FakeModel,
    val host: AiAssistHost,
    val gate: ImportGate,
    val service: AssistFileChatService,
    val ready: AtomicBoolean,
    val dbOpens: AtomicInteger,
  ) {
    fun client(): AiAssistClient =
      AiAssistClient(context(), AiAssistClientConfig(hostPackage = context().packageName, devHostPackage = null, devBuild = false))

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    fun import(vararg threads: AiAssistImportThread, caller: String = CLASSEVIVA): AiAssistImportResult {
      ImportGate.caller = caller
      return runBlocking { client().importChats(threads.toList()) }
    }

    fun call(method: String, json: String): JsonObject {
      val out = gate.call(method, null, Bundle().apply { putString(KEY_JSON, json) })
      return Json.parseToJsonElement(out.getString(KEY_JSON)!!).jsonObject
    }

    fun rowMeta(externalId: String, owner: String = CLASSEVIVA): AssistImportedThreadMeta? =
      runBlocking { db.assistImportedThreads().getMeta(owner, externalId) }

    fun row(externalId: String, owner: String = CLASSEVIVA): AssistImportedThreadEntity? = runBlocking {
      val dao = db.assistImportedThreads()
      val meta = dao.getMeta(owner, externalId) ?: return@runBlocking null
      val json = PampaiAssistChatImporter.readTurnsJson(dao, owner, externalId, meta.turnsChars, meta.turnsBytes)
      AssistImportedThreadEntity(meta.owner, meta.externalId, meta.chatId, meta.title, meta.createdAtMillis, meta.updatedAtMillis, json)
    }

    fun chat(externalId: String, owner: String = CLASSEVIVA): AssistChatEntity? =
      rowMeta(externalId, owner)?.let { runBlocking { db.assistChats().get(it.chatId) } }

    fun turns(chatId: String): List<AssistChatTurnEntity> = runBlocking { db.assistChats().turns(chatId) }

    fun counts(): Triple<Int, Int, Int> = runBlocking {
      val chats = db.assistChats().all().filter { it.sourceKind == ASSIST_SOURCE_IMPORT }
      Triple(
        chats.size,
        chats.sumOf { db.assistChats().countTurns(it.chatId) },
        db.assistImportedThreads().metaByOwner(CLASSEVIVA).size + db.assistImportedThreads().metaByOwner(CLASSEVIVA_DEV).size,
      )
    }
  }

  private fun buildKit(
    ready: Boolean = true,
    dbName: String = "import-19-${UUID.randomUUID()}.db",
    deleteOnClose: Boolean = true,
    clock: () -> Long = System::currentTimeMillis,
    providerId: ProviderId = ProviderId.GROQ,
  ): Kit {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    val db = Room.databaseBuilder(context, PampaiDatabase::class.java, dbName)
      .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
      .build()
    val tempDir = Files.createTempDirectory("import-19").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val readyFlag = AtomicBoolean(ready)
    val dbOpens = AtomicInteger()
    val store = AssistChatStore(
      { dbOpens.incrementAndGet(); db },
      ready = { readyFlag.get() },
      awaitReady = { readyFlag.get() },
      clock = clock,
    )
    val importer = PampaiAssistChatImporter(store, clock = clock)
    val model = FakeModel(providerId)
    val fileTurns = AssistFileTurns(
      chats = store,
      model = { error("PampaiAssistFileModels non serve alle chat importate") },
      providers = { error("i fornitori dei file non servono alle chat importate") },
      pdfPages = { -1 },
    )
    val exec = ExecutorKit(context, db, scope, model = model, files = fileTurns, clock = clock)
    val history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    val storage = PampaiAssistFileStorage(File(tempDir, "files"), pending = store)
    val host = PampaiAssistHosting.build(
      context = context,
      executor = exec.executor,
      history = history,
      ready = { ReadyState(true) },
      devBuild = true,
      texts = AiAssistTextChats(store),
    )
    val repo = AssistChatRepository(store, storage, { host.chatQueue })
    val revocations = AssistRevocationCoordinator(
      host = { host },
      historyStore = history,
      memoryRepository = MemoryRepository(db.memories()),
      revokeGrant = {},
      onForgetChats = { pkg -> repo.deleteAppChats(pkg) },
      onBeginForgetChats = { pkg -> repo.beginOwnerRevoke(pkg) },
      onEndForgetChats = { pkg, allowed -> repo.endOwnerRevoke(pkg, allowed) },
      onBeginClearChats = { pkg -> repo.beginOwnerClear(pkg) },
      onEndClearChats = { pkg -> repo.endOwnerClear(pkg) },
    )
    val service = AssistFileChatService(
      host = { host },
      store = store,
      executor = { exec.executor },
      choose = { error("PampaiAssistFileModels non serve alle chat importate") },
      callerOf = { pkg -> AiAssistCaller(pkg, if (pkg == CLASSEVIVA) "ClasseViva Expressive" else pkg, null) },
      clock = clock,
    )
    ImportGate.current = host
    ImportGate.importer = importer
    ImportGate.caller = CLASSEVIVA
    val gate = Robolectric.buildContentProvider(ImportGate::class.java).create(
      ProviderInfo().apply {
        authority = "${context.packageName}.ai.assist.gate-${UUID.randomUUID()}"
        this.name = ImportGate::class.java.name
        packageName = context.packageName
        exported = true
      },
    ).get()
    ImportWire.gate = gate
    val wireInfo = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist"
      this.name = ImportWire::class.java.name
      packageName = context.packageName
      exported = true
      metaData = Bundle().apply { putInt(META_ASSIST_HOST, 5) }
      applicationInfo = context.applicationInfo
    }
    Robolectric.buildContentProvider(ImportWire::class.java).create(wireInfo).get()
    shadowOf(context.packageManager).addOrUpdateProvider(wireInfo)
    toClose += {
      host.cancelAll()
      scope.cancel()
      db.close()
      if (deleteOnClose) context.deleteDatabase(dbName)
      tempDir.deleteRecursively()
    }
    return Kit(dbName, db, store, importer, repo, revocations, model, host, gate, service, readyFlag, dbOpens)
  }

  // ── le prove ──────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun negotiateAnnouncesImportV1() {
    val k = buildKit()
    val agreed = k.call(METHOD_NEGOTIATE, NEGOTIATE_ALL)
    assertEquals(agreed.toString(), "5", agreed["protocol"]?.jsonPrimitive?.content)
    assertTrue(agreed.toString(), "assist_import" in agreed["capabilities"]!!.jsonArray.map { it.jsonPrimitive.content })
    assertEquals("1", agreed["import"]?.jsonObject?.get("version")?.jsonPrimitive?.content)
    // Senza archivio niente import (e la PampAI di prima risponde import_unsupported).
    ImportGate.importer = null
    val without = k.call(METHOD_NEGOTIATE, NEGOTIATE_ALL)
    assertFalse("assist_import" in without["capabilities"]!!.jsonArray.map { it.jsonPrimitive.content })
    assertNull(without["import"])
    val refused = k.import(thread("senza-archivio"))
    assertEquals(AiAssistError.ImportUnsupported, refused.error?.code)
    assertEquals(Triple(0, 0, 0), k.counts())
  }

  @Test
  fun importsBatchFromClasseViva() {
    val k = buildKit()
    val first = thread("cv-uno", turns = 4).copy(title = "  Verifica\nfinta di storia  ")
    val second = thread("cv-due", turns = 3)
    val result = k.import(first, second)
    assertEquals(listOf("cv-uno", "cv-due"), result.threads.map { it.externalId })
    assertEquals(setOf("cv-uno", "cv-due"), result.confirmedIds)
    assertEquals(2, result.imported)
    assertEquals(0, result.failed)

    val chat = k.chat("cv-uno")!!
    assertEquals(CLASSEVIVA, chat.owner)
    assertEquals(ASSIST_SOURCE_IMPORT, chat.sourceKind)
    assertTrue(chat.text)
    assertTrue(chat.ready)
    assertFalse("strumenti spenti di serie", chat.toolsEnabled)
    assertFalse(chat.untrusted)
    assertEquals("titolo normalizzato dall'engine", "Verifica finta di storia", chat.title)
    assertEquals(2, chat.questions)
    assertEquals(first.createdAtMillis, chat.createdAtMillis)
    assertEquals(first.updatedAtMillis, chat.lastAtMillis)
    assertEquals("3 testo", chat.lastAnswer)
    assertEquals("done", chat.lastOutcome)
    val turns = k.turns(chat.chatId)
    assertEquals(listOf(1, 2), turns.map { it.seq })
    assertEquals(listOf("0 testo", "2 testo"), turns.map { it.question })
    assertEquals(listOf("1 testo", "3 testo"), turns.map { it.answer })
    assertTrue("esito ok -> done", turns.all { it.outcome == "done" })
    assertTrue(turns.all { it.origin == AiAssistChatTurn.OriginApp && !it.untrusted && it.fence == null })
    assertEquals(listOf("r-cv-uno-1", "r-cv-uno-3"), turns.map { it.requestId })

    val row = k.row("cv-uno")!!
    assertEquals("Verifica finta di storia", row.title)
    assertEquals(chat.chatId, row.chatId)
    val stored = PampaiAssistChatImporter.decodeTurns(row.turnsJson)
    assertEquals(first.turns, stored)
    assertTrue("outcome grezzo conservato", stored.all { it.outcome == "ok" })

    // Il filo dispari: l'ultimo User senza risposta.
    val odd = k.turns(k.chat("cv-due")!!.chatId)
    assertEquals(listOf("0 testo", "2 testo"), odd.map { it.question })
    assertEquals(listOf("1 testo", ""), odd.map { it.answer })
    assertEquals(Triple(2, 4, 2), k.counts())
  }

  @Test
  fun replayAndLostAckAreAlreadyImported() {
    val k = buildKit()
    val original = thread("cv-ripeti", turns = 4)
    assertEquals(1, k.import(original).imported)
    val chatId = k.chat("cv-ripeti")!!.chatId

    val replay = k.import(original)
    assertEquals(1, replay.alreadyImported)
    assertEquals(setOf("cv-ripeti"), replay.confirmedIds)

    // La risposta del commit si perde nel filo: l'app riprova da capo con la stessa impronta.
    val lost = AtomicBoolean(false)
    ImportWire.dropAfter = { _, reply ->
      (!lost.get() && reply["status"]?.jsonPrimitive?.content == "imported").also { if (it) lost.set(true) }
    }
    val fresh = thread("cv-persa", turns = 2)
    val afterLoss = k.import(fresh)
    assertTrue("la risposta e' andata persa", lost.get())
    assertEquals(1, afterLoss.alreadyImported)
    assertEquals(setOf("cv-persa"), afterLoss.confirmedIds)

    // Salvato da un'altra strada (la risposta non e' mai arrivata all'app): l'app rimanda e riceve la conferma.
    val direct = thread("cv-diretta")
    assertEquals(AiAssistImportSave.Imported, k.importer.saveComplete(CLASSEVIVA, direct))
    assertEquals(setOf("cv-diretta"), k.import(direct).confirmedIds)

    assertEquals(chatId, k.chat("cv-ripeti")!!.chatId)
    assertEquals("zero turni duplicati", 2, k.turns(chatId).size)
    assertEquals(Triple(3, 4, 3), k.counts())
  }

  @Test
  fun legitUpdatesKeepChatAndTools() = runBlocking {
    val k = buildKit()
    val original = thread("cv-aggiorna", turns = 2)
    assertEquals(1, k.import(original).imported)
    val chatId = k.chat("cv-aggiorna")!!.chatId
    assertTrue(k.store.setToolsEnabled(chatId, true))
    k.store.setSelectedModel(chatId, "groq", "modello-finto")

    // Stesso updatedAt, un turno in piu' in coda: estensione.
    val extension = original.copy(turns = original.turns + AiAssistImportTurn(AiAssistImportRole.User, "2 seguito", 1_002, outcome = null))
    val extended = k.import(extension)
    assertEquals(1, extended.imported)
    val afterExtension = k.chat("cv-aggiorna")!!
    assertEquals(chatId, afterExtension.chatId)
    assertTrue("strumenti conservati", afterExtension.toolsEnabled)
    assertEquals("modello-finto", afterExtension.selectedModel)
    assertEquals(2, k.turns(chatId).size)
    assertEquals("2 seguito", k.turns(chatId).last().question)

    // Il vecchio prefisso dopo l'aggiornamento: gia' conservato.
    assertEquals(1, k.import(original).alreadyImported)

    // Correzione con updatedAt piu' nuovo.
    val corrected = extension.copy(
      updatedAtMillis = extension.updatedAtMillis + 1,
      turns = extension.turns.toMutableList().apply { set(1, get(1).copy(text = "1 corretto")) },
    )
    assertEquals(1, k.import(corrected).imported)
    val afterCorrection = k.chat("cv-aggiorna")!!
    assertEquals(chatId, afterCorrection.chatId)
    assertTrue(afterCorrection.toolsEnabled)
    assertEquals("groq", afterCorrection.selectedProvider)
    assertEquals(corrected.updatedAtMillis, afterCorrection.lastAtMillis)
    assertEquals(listOf("1 corretto", ""), k.turns(chatId).map { it.answer })
    assertEquals(corrected.turns, PampaiAssistChatImporter.decodeTurns(k.row("cv-aggiorna")!!.turnsJson))
    assertEquals(Triple(1, 2, 1), k.counts())
  }

  @Test
  fun conflictsAreRejectedAndKeepData() {
    val k = buildKit()
    val original = thread("cv-conflitto", turns = 4)
    assertEquals(1, k.import(original).imported)
    val updated = original.copy(updatedAtMillis = original.updatedAtMillis + 10, turns = original.turns.map { it.copy(text = it.text + " v2") })
    assertEquals(1, k.import(updated).imported)
    val chatId = k.chat("cv-conflitto")!!.chatId
    val before = k.turns(chatId)
    val rowBefore = k.row("cv-conflitto")!!

    val bornElsewhere = updated.copy(createdAtMillis = updated.createdAtMillis + 1)
    val staleDivergent = original.copy(turns = original.turns.take(3) + original.turns[3].copy(text = "diverso"))
    val shorterNewer = updated.copy(updatedAtMillis = updated.updatedAtMillis + 5, turns = updated.turns.take(2))
    for (candidate in listOf(bornElsewhere, staleDivergent, shorterNewer)) {
      val result = k.import(candidate)
      val single = result.threads.single()
      assertEquals(AiAssistImportStatus.Rejected, single.status)
      assertEquals("conflict", single.error?.reason)
      assertTrue(result.confirmedIds.isEmpty())
    }
    assertEquals(before, k.turns(chatId))
    assertEquals(rowBefore, k.row("cv-conflitto"))
    assertEquals(Triple(1, 2, 1), k.counts())
  }

  @Test
  fun pampaiTurnsAreNeverReplaced() = runBlocking {
    val k = buildKit()
    val original = thread("cv-continua", turns = 2)
    assertEquals(1, k.import(original).imported)
    val chatId = k.chat("cv-continua")!!.chatId
    val outcome = k.service.ask(chatId, "Mi fai un riassunto finto?")
    assertTrue(outcome.toString(), outcome is AssistFileChatService.Outcome.Done)
    val withPampai = k.turns(chatId)
    assertEquals(listOf(AiAssistChatTurn.OriginApp, AiAssistChatTurn.OriginPampai), withPampai.map { it.origin })

    // Lo stesso filo di nuovo: gia' conservato, il turno di PampAI resta.
    assertEquals(1, k.import(original).alreadyImported)
    // Un aggiornamento che sostituirebbe i turni: conflitto, niente si perde.
    val newer = original.copy(updatedAtMillis = original.updatedAtMillis + 1, turns = original.turns + AiAssistImportTurn(AiAssistImportRole.User, "nuovo dall'app", 2_000))
    val refused = k.import(newer)
    assertEquals(AiAssistImportStatus.Rejected, refused.threads.single().status)
    assertEquals("conflict", refused.threads.single().error?.reason)
    assertEquals(withPampai, k.turns(chatId))
    assertEquals(original.turns, PampaiAssistChatImporter.decodeTurns(k.row("cv-continua")!!.turnsJson))
  }

  @Test
  fun multiChunkTamperAndGapNeverPartial() {
    val k = buildKit()
    val large = thread("cv-lungo", turns = 136, content = "🌿\n\t\"\\à".repeat(900))
    val tampered = thread("cv-manomesso", turns = 4)
    val holed = thread("cv-buco", turns = 30, content = "b".repeat(12_000))
    ImportWire.mutate = { json ->
      if (json.id() == "cv-manomesso" && json.index() == 0) {
        val turns = json["turns"]!!.jsonArray
        val changed = JsonObject(turns[0].jsonObject + ("text" to JsonPrimitive("cambiato in viaggio")))
        JsonObject(json + ("turns" to JsonArray(listOf(changed) + turns.drop(1))))
      } else {
        json
      }
    }
    ImportWire.swallow = { json ->
      if (json.id() == "cv-buco" && json.index() == 1) {
        buildJsonObject {
          put("externalId", json.id())
          put("digest", json["digest"]!!.jsonPrimitive.content)
          put("chunkIndex", 1)
          put("status", "pending")
        }
      } else {
        null
      }
    }
    val result = k.import(large, tampered, holed)
    assertEquals(setOf("cv-lungo"), result.confirmedIds)
    assertEquals(AiAssistImportStatus.Rejected, result.threads[1].status)
    assertEquals("invalid_chunk", result.threads[1].error?.reason)
    assertEquals(AiAssistImportStatus.Incomplete, result.threads[2].status)

    val largeFrames = ImportWire.frames.filter { it.id() == "cv-lungo" }
    assertTrue("piu' blocchi", largeFrames.size > 1)
    assertTrue(largeFrames.sumOf { it.toString().encodeToByteArray().size } > 256 * 1024)
    assertTrue(largeFrames.all { it.toString().encodeToByteArray().size <= 256 * 1024 })
    assertTrue(ImportWire.frames.filter { it.id() == "cv-buco" }.maxOf { it.index() } >= 2)

    val row = k.row("cv-lungo")!!
    assertEquals("filo intero, al bit", large.turns, PampaiAssistChatImporter.decodeTurns(row.turnsJson))
    val turns = k.turns(row.chatId)
    assertEquals(68, turns.size)
    assertEquals(large.turns[0].text, turns[0].question)
    assertEquals(large.turns[135].text, turns[67].answer)
    assertNull("niente righe del filo manomesso", k.row("cv-manomesso"))
    assertNull("niente righe del filo col buco", k.row("cv-buco"))
    assertEquals(Triple(1, 68, 1), k.counts())

    // Il filo col buco, rimandato su un filo sano, passa intero.
    ImportWire.swallow = { null }
    ImportWire.mutate = { it }
    assertEquals(setOf("cv-buco"), k.import(holed).confirmedIds)
    assertEquals(holed.turns, PampaiAssistChatImporter.decodeTurns(k.row("cv-buco")!!.turnsJson))
  }

  @Test
  fun orphansAndDuplicatesContinueInPampai() = runBlocking {
    val k = buildKit()
    fun u(t: String, at: Long, outcome: String? = null, req: String? = null) = AiAssistImportTurn(AiAssistImportRole.User, t, at, req, outcome)
    fun a(t: String, at: Long, outcome: String? = null, req: String? = null) = AiAssistImportTurn(AiAssistImportRole.Assistant, t, at, req, outcome)
    val turns = listOf(
      a("Turno-A0 benvenuto finto", 10, outcome = "ok"),
      u("Turno-U1 domanda doppia", 20, req = "dup"),
      a("Turno-A1 risposta doppia", 30, outcome = "Completed", req = "dup"),
      u("Turno-U1 domanda doppia", 20, req = "dup"),
      a("Turno-A1 risposta doppia", 30, outcome = "Completed", req = "dup"),
      u("Turno-U2 domanda senza risposta", 40),
      u("Turno-U3 domanda di fila", 50, outcome = "SUCCESS"),
      a("Turno-A3 risposta", 60),
      a("Turno-A4 risposta orfana", 70, outcome = " done "),
      u("Turno-U6 domanda scaduta", 80),
      a("Turno-A6 risposta a meta", 90, outcome = "Timeout"),
      u("Turno-U5 domanda finale", 100),
    )
    val orphan = AiAssistImportThread("cv-orfani", "", 5, 100, turns)
    assertEquals(1, k.import(orphan).imported)
    val chat = k.chat("cv-orfani")!!
    assertEquals("titolo dalla prima domanda", "Turno-U1 domanda doppia", chat.title)
    assertEquals("N4: solo i turni con domanda utente (esclusi A0 e A4 orfani)", 6, chat.questions)
    assertEquals("", k.row("cv-orfani")!!.title)
    val stored = k.turns(chat.chatId)
    assertEquals(
      listOf(
        "" to "Turno-A0 benvenuto finto",
        "Turno-U1 domanda doppia" to "Turno-A1 risposta doppia",
        "Turno-U1 domanda doppia" to "Turno-A1 risposta doppia",
        "Turno-U2 domanda senza risposta" to "",
        "Turno-U3 domanda di fila" to "Turno-A3 risposta",
        "" to "Turno-A4 risposta orfana",
        "Turno-U6 domanda scaduta" to "Turno-A6 risposta a meta",
        "Turno-U5 domanda finale" to "",
      ),
      stored.map { it.question to it.answer },
    )
    assertEquals(listOf("done", "done", "done", "done", "done", "done", "timeout", "done"), stored.map { it.outcome })
    assertEquals(listOf(10L, 30L, 30L, 40L, 60L, 70L, 90L, 100L), stored.map { it.createdAtMillis })
    assertEquals(turns, PampaiAssistChatImporter.decodeTurns(k.row("cv-orfani")!!.turnsJson))

    // Sol #3 + Opus N1/N2: verifica TUTTI e 3 i percorsi dell'engine (`replay`, `compact`, `shortened`) sullo stesso filo.
    val doneStored = stored.filter { it.outcome == "done" }
    val conv = AssistExecutor.buildTextChatConversation(chat.createdAtMillis, doneStored, ProviderId.GROQ, sourceKind = chat.sourceKind)
    val expectedTokens = listOf("A0", "U1", "A1", "U1", "A1", "U2", "U3", "A3", "A4", "U5")
    fun checkHistoryMessages(label: String, msgs: List<Message>) {
      assertTrue("$label: mai User vuoto: $msgs", msgs.filterIsInstance<Message.User>().none { it.text.isBlank() })
      assertTrue("$label: mai Assistant vuoto: $msgs", msgs.filterIsInstance<Message.Assistant>().none { it.text.isNullOrBlank() && it.toolCalls.isEmpty() })
      val dialog = msgs.filter { it is Message.User || it is Message.Assistant }
      assertTrue("$label: deve iniziare con User e alternare User/Assistant", dialog.size % 2 == 0)
      dialog.forEachIndexed { idx, m ->
        if (idx % 2 == 0) assertTrue("$label: indice pari User", m is Message.User)
        else assertTrue("$label: indice dispari Assistant", m is Message.Assistant)
      }
      val seen = Regex("Turno-([UA]\\d+)").findAll(dialog.joinToString("\n") {
        when (it) {
          is Message.User -> it.text
          is Message.Assistant -> it.text.orEmpty()
          else -> ""
        }
      }).map { it.groupValues[1] }.toList()
      assertEquals("$label: ordine e integrita' turni (timeout escluso)", expectedTokens, seen)
    }
    checkHistoryMessages("replay", HistoryCompactor.replay(conv))
    checkHistoryMessages("compact", HistoryCompactor.compact(conv, budgetTokens = 100_000))
    checkHistoryMessages("shortened", HistoryCompactor.shortened(conv, budgetTokens = 100_000))

    val outcome = k.service.ask(chat.chatId, "Nuova domanda finta per Aria")
    assertTrue(outcome.toString(), outcome is AssistFileChatService.Outcome.Done)
    val request = k.model.requests.last()
    val messages = request.messages
    assertTrue("mai User vuoto: $messages", messages.filterIsInstance<Message.User>().none { it.text.isBlank() })
    assertTrue("mai Assistant vuoto: $messages", messages.filterIsInstance<Message.Assistant>().none { it.text.isNullOrBlank() && it.toolCalls.isEmpty() })
    val sentHistory = messages.filter { it is Message.User || it is Message.Assistant }.dropLast(1)
    checkHistoryMessages("live-ask", sentHistory)
    assertTrue(messages.filterIsInstance<Message.User>().last().text.contains("Nuova domanda finta per Aria"))
    val after = k.turns(chat.chatId)
    assertEquals(9, after.size)
    assertEquals(AiAssistChatTurn.OriginPampai, after.last().origin)
    assertEquals("Nuova domanda finta per Aria", after.last().question)
  }

  @Test
  fun verifiedCallerIsTheOnlyNamespace() {
    val k = buildKit()
    ImportWire.mutate = { json ->
      JsonObject(json + mapOf("callerPackage" to JsonPrimitive("dev.prova.falsa"), "packageName" to JsonPrimitive(CLASSEVIVA_DEV)))
    }
    val same = thread("stesso-id", turns = 2)
    assertEquals(1, k.import(same).imported)
    assertNull(k.row("stesso-id", owner = "dev.prova.falsa"))
    assertNull(k.row("stesso-id", owner = CLASSEVIVA_DEV))
    assertEquals(CLASSEVIVA, k.chat("stesso-id")!!.owner)

    // La stessa id da un'altra app con ScopeImport (la ClasseViva di sviluppo con PampAI di prova): un'altra chat.
    ImportWire.mutate = { it }
    val other = same.copy(title = "Altra app, stesso id")
    assertEquals(1, k.import(other, caller = CLASSEVIVA_DEV).imported)
    val mine = k.chat("stesso-id")!!
    val theirs = k.chat("stesso-id", owner = CLASSEVIVA_DEV)!!
    assertNotEquals(mine.chatId, theirs.chatId)
    assertEquals(CLASSEVIVA_DEV, theirs.owner)
    assertEquals("Altra app, stesso id", theirs.title)
    assertEquals(same.title, mine.title)
  }

  @Test
  fun unauthorizedCallersWriteNothing() {
    val k = buildKit()
    for (stranger in listOf(KEYBOARD, "dev.prova.estranea")) {
      val result = k.import(thread("rifiutato"), caller = stranger)
      assertEquals(stranger, AiAssistError.NotAuthorized, result.threads.single().error?.code)
      assertTrue(result.confirmedIds.isEmpty())
    }
    k.host.setAppConsent(CLASSEVIVA, AiAssistConsentState.Denied)
    val blocked = k.import(thread("rifiutato"))
    assertEquals(AiAssistError.NotAuthorized, blocked.threads.single().error?.code)
    k.host.setAppConsent(CLASSEVIVA, AiAssistConsentState.Allowed)
    ImportGate.signature = PackageManager.SIGNATURE_NO_MATCH
    val wrongSignature = k.import(thread("rifiutato"))
    assertEquals(AiAssistError.NotAuthorized, wrongSignature.error?.code)
    var thrown: Throwable? = null
    try {
      k.call(METHOD_IMPORT, "{}")
    } catch (e: SecurityException) {
      thrown = e
    }
    assertNotNull("firma diversa: SecurityException dal cancello", thrown)
    assertEquals(Triple(0, 0, 0), k.counts())
  }

  @Test
  fun parallelSameThreadCreatesOneChat() = runBlocking {
    val k = buildKit()
    val same = thread("cv-parallelo", turns = 6)
    val results = (1..8).map {
      async(Dispatchers.IO) { k.client().importChats(listOf(same)).threads.single().status }
    }.awaitAll()
    assertTrue(results.toString(), results.all { it == AiAssistImportStatus.Imported || it == AiAssistImportStatus.AlreadyImported })
    assertEquals(results.toString(), 1, results.count { it == AiAssistImportStatus.Imported })

    // E dall'archivio direttamente, da piu' fili Java con lo stesso filo nuovo.
    val other = thread("cv-fili", turns = 4)
    val start = CountDownLatch(1)
    val outcomes = CopyOnWriteArrayList<AiAssistImportSave>()
    val errors = CopyOnWriteArrayList<Throwable>()
    val threads = (1..8).map {
      Thread {
        start.await()
        runCatching { k.importer.saveComplete(CLASSEVIVA, other) }.onSuccess { outcomes += it }.onFailure { errors += it }
      }.also { it.start() }
    }
    start.countDown()
    threads.forEach { it.join(TimeUnit.SECONDS.toMillis(30)) }
    assertTrue(errors.toString(), errors.isEmpty())
    assertEquals(1, outcomes.count { it == AiAssistImportSave.Imported })
    assertEquals(7, outcomes.count { it == AiAssistImportSave.AlreadyImported })
    assertEquals(Triple(2, 5, 2), k.counts())
  }

  @Test
  fun notReadyFailsClosedWithoutLeaks() {
    val k = buildKit(ready = false)
    val result = k.import(thread("cv-freddo"), thread("cv-freddo-2"))
    assertTrue(result.confirmedIds.isEmpty())
    assertTrue(result.threads.all { it.status == AiAssistImportStatus.Incomplete && it.error?.reason == "save_failed" })
    assertEquals("PA-22: nessuna apertura del database a dati freddi", 0, k.dbOpens.get())
    assertTrue(ImportWire.responses.none { it.contains("dati non pronti") || it.contains("IllegalState") })
    // I dati arrivano: lo stesso filo passa.
    k.ready.set(true)
    assertEquals(setOf("cv-freddo"), k.import(thread("cv-freddo")).confirmedIds)
  }

  @Test
  fun corruptRowFailsOnlyThatThread() = runBlocking {
    val k = buildKit()
    k.db.assistChats().upsert(AssistChatEntity("chatRotta01", CLASSEVIVA, ready = true, createdAtMillis = 1_000, text = true, sourceKind = ASSIST_SOURCE_IMPORT, questions = 1))
    k.db.assistImportedThreads().upsert(AssistImportedThreadEntity(CLASSEVIVA, "cv-rotto", "chatRotta01", "Titolo", 1_000, 3_000, "{non e' json"))
    val result = k.import(thread("cv-ok-1"), thread("cv-rotto"), thread("cv-ok-2"))
    assertEquals(setOf("cv-ok-1", "cv-ok-2"), result.confirmedIds)
    assertEquals(AiAssistImportStatus.Incomplete, result.threads[1].status)
    assertEquals("save_failed", result.threads[1].error?.reason)
    assertTrue(ImportWire.responses.none { it.contains("illeggibile") })
    assertEquals("{non e' json", k.row("cv-rotto")!!.turnsJson)
    assertEquals("chatRotta01", k.row("cv-rotto")!!.chatId)
  }

  @Test
  fun guardsRefuseImportDuringClears() {
    val k = buildKit()
    fun refused(id: String, caller: String = CLASSEVIVA) {
      val r = k.import(thread(id), caller = caller)
      assertEquals(id, AiAssistImportStatus.Incomplete, r.threads.single().status)
      assertEquals(id, "save_failed", r.threads.single().error?.reason)
      assertNull(id, k.row(id, owner = caller))
    }
    k.store.beginOwnerRevoke(CLASSEVIVA)
    refused("durante-revoca")
    // Un'altra app non e' toccata dalla revoca di ClasseViva.
    assertEquals(1, k.import(thread("altra-app"), caller = CLASSEVIVA_DEV).imported)
    k.store.endOwnerRevoke(CLASSEVIVA) { false }
    assertEquals("dopo «Dimentica l'app», senza il si', l'import resta ammesso", 1, k.import(thread("dopo-revoca")).imported)

    k.store.beginOwnerClear(CLASSEVIVA)
    refused("durante-togli")
    k.store.endOwnerClear(CLASSEVIVA)
    assertEquals(1, k.import(thread("dopo-togli")).imported)

    k.store.beginAllClear()
    refused("durante-svuota")
    refused("durante-svuota-dev", caller = CLASSEVIVA_DEV)
    k.store.endAllClear()
    assertEquals(1, k.import(thread("dopo-svuota")).imported)
  }

  @Test
  fun forgetAppWindowRefusesImport() = runBlocking {
    val k = buildKit()
    assertEquals(1, k.import(thread("cv-prima")).imported)
    val midResult = AtomicInteger(-1)
    val mid = AtomicBoolean(false)
    val coordinator = AssistRevocationCoordinator(
      host = { k.host },
      historyStore = AssistHistoryStore({ k.db.assistHistory() }, Dispatchers.IO, {}),
      memoryRepository = MemoryRepository(k.db.memories()),
      revokeGrant = {},
      onForgetChats = { pkg ->
        // Fra `forget` e la cancellazione delle chat: un import qui verrebbe confermato e tolto un istante dopo.
        val r = k.client().importChats(listOf(thread("cv-in-mezzo")))
        mid.set(true)
        midResult.set(r.confirmedIds.size)
        k.repo.deleteAppChats(pkg)
      },
      onBeginForgetChats = { pkg -> k.repo.beginOwnerRevoke(pkg) },
      onEndForgetChats = { pkg, allowed -> k.repo.endOwnerRevoke(pkg, allowed) },
    )
    ImportGate.caller = CLASSEVIVA
    coordinator.forgetApp(CLASSEVIVA)
    assertTrue(mid.get())
    assertEquals("nessuna conferma durante «Dimentica l'app»", 0, midResult.get())
    assertNull(k.row("cv-prima"))
    assertNull(k.row("cv-in-mezzo"))
    assertEquals(Triple(0, 0, 0), k.counts())
    // Dopo, l'app puo' importare di nuovo: una chat pulita.
    assertEquals(setOf("cv-in-mezzo"), k.import(thread("cv-in-mezzo")).confirmedIds)
  }

  @Test
  fun cleanupsRemoveImportedRows() = runBlocking {
    val k = buildKit()
    val conversation = k.db.conversations().insert(ConversationEntity(title = "Chat normale finta", createdAtMillis = 1, updatedAtMillis = 1))
    k.db.messages().insert(MessageEntity(conversationId = conversation, role = "USER", text = "Domanda normale finta", status = "DONE", createdAtMillis = 1))
    fun gone(id: String, chatId: String, owner: String = CLASSEVIVA) = runBlocking {
      assertNull(id, k.db.assistImportedThreads().getMeta(owner, id))
      assertNull(id, k.db.assistChats().get(chatId))
      assertEquals(id, 0, k.db.assistChats().countTurns(chatId))
    }

    // Elimina una chat.
    assertEquals(1, k.import(thread("cv-elimina")).imported)
    val first = k.chat("cv-elimina")!!.chatId
    assertTrue(k.repo.deleteChat(first))
    gone("cv-elimina", first)
    val again = k.import(thread("cv-elimina"))
    assertEquals("dopo l'eliminazione una chat pulita", 1, again.imported)
    assertNotEquals(first, k.chat("cv-elimina")!!.chatId)

    // «Togli app»: tutte le chat di ClasseViva, non quelle dell'altra app.
    assertEquals(1, k.import(thread("cv-dev"), caller = CLASSEVIVA_DEV).imported)
    val second = k.chat("cv-elimina")!!.chatId
    k.revocations.clearAppHistory(CLASSEVIVA)
    gone("cv-elimina", second)
    assertNotNull(k.chat("cv-dev", owner = CLASSEVIVA_DEV))
    assertEquals(1, k.import(thread("cv-elimina")).imported)

    // «Dimentica l'app».
    val third = k.chat("cv-elimina")!!.chatId
    k.revocations.forgetApp(CLASSEVIVA)
    gone("cv-elimina", third)
    assertNotNull(k.chat("cv-dev", owner = CLASSEVIVA_DEV))
    assertEquals(1, k.import(thread("cv-elimina")).imported)

    // «Svuota tutto».
    val fourth = k.chat("cv-elimina")!!.chatId
    val dev = k.chat("cv-dev", owner = CLASSEVIVA_DEV)!!.chatId
    assertEquals(2, k.repo.deleteAllChats())
    gone("cv-elimina", fourth)
    gone("cv-dev", dev, owner = CLASSEVIVA_DEV)
    assertEquals(Triple(0, 0, 0), k.counts())
    assertEquals(1, k.import(thread("cv-elimina")).imported)

    // Le chat normali di PampAI restano.
    assertEquals("Chat normale finta", k.db.conversations().get(conversation)?.title)
    assertEquals(1, k.db.messages().listByConversation(conversation).size)
  }

  // ── prove giro 2 (Sol #1–#10 + Opus B1/N1–N5) ─────────────────────────────────────────────────────────────

  @Test
  fun startupDepthStillBlocksImport() = runBlocking {
    val k = buildKit(ready = false)
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val cleanupJob = launch(Dispatchers.IO) {
      k.store.duringStartup {
        entered.complete(Unit)
        release.await()
      }
    }
    withTimeout(5_000L) { entered.await() }
    val during = k.import(thread("cv-durante-avvio"))
    assertTrue("PA-22: nessuna conferma mentre DataStartup e' Running (anche con startupDepth > 0)", during.confirmedIds.isEmpty())
    assertEquals(AiAssistImportStatus.Incomplete, during.threads.single().status)
    assertEquals("save_failed", during.threads.single().error?.reason)
    assertEquals("zero aperture DB dall'import durante avvio", 0, k.dbOpens.get())
    release.complete(Unit)
    cleanupJob.join()

    k.ready.set(true)
    assertEquals(setOf("cv-durante-avvio"), k.import(thread("cv-durante-avvio")).confirmedIds)
  }

  @Test
  fun largeThreadOver2MbReopensAndRetries() = runBlocking {
    // Verifica strutturale reale (B1 / Sol #2 / Opus N-a / G3-02):
    // 1) Nessun metodo del DAO (normale o `suspend` via `Continuation`) deve restituire `AssistImportedThreadEntity`,
    //    senza dipendere da `getAnnotation(Query::class.java)` (che in Room ha retention BINARY/CLASS).
    val daoMethods = AssistImportedThreadDao::class.java.declaredMethods.toList()
    assertTrue("metodi AssistImportedThreadDao rilevati", daoMethods.any { it.name == "getMeta" })
    val entityName = AssistImportedThreadEntity::class.java.name
    val badMethods = daoMethods.filter { m ->
      m.genericReturnType.typeName.contains(entityName) ||
        m.genericParameterTypes.any { t -> t.typeName.contains("Continuation") && t.typeName.contains(entityName) }
    }
    assertTrue("AssistImportedThreadDao non deve restituire AssistImportedThreadEntity: ${badMethods.map { it.name }}", badMethods.isEmpty())

    // Filo valido P-04 > 2,5 MiB con emoji a 4 byte (punti di codice != UTF-16 length) su piu' fette da 200K code points.
    val dbName = "import-19-big-${UUID.randomUUID()}.db"
    val body = "🌿a\n\"\\à".repeat(1_500) // ~10.500 char UTF-16 (~13.500 byte UTF-8)
    val huge = thread("cv-gigante", turns = 220, content = body)
    val encoded = PampaiAssistChatImporter.encodeTurns(huge.turns)
    assertTrue("JSON > 2,5 MiB (${encoded.encodeToByteArray().size} B)", encoded.encodeToByteArray().size > 2_500_000)

    val k1 = buildKit(dbName = dbName, deleteOnClose = false)
    // 2) Legge davvero le stringhe SQL compilate sia nel bytecode del DAO sia nell'implementazione generata da Room KSP:
    //    entrambe devono esporre le 4 SELECT attese, e nella lista proiezioni `SELECT … FROM` sono ammesse solo le
    //    espressioni limitate (`length`/`CAST … AS BLOB` dentro `length`/`instr`/`substr`), mai `*` ne' `turnsJson` nudo
    //    (chiude anche N4-a: `t.turnsJson`, `owner, t.*`, `CAST(turnsJson AS BLOB)` o `turnsJson || ''`).
    fun checkDaoSelects(label: String, clazz: Class<*>) {
      val selects = utf8ConstantsOf(clazz)
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.startsWith("SELECT ", ignoreCase = true) && it.contains("assist_imported_threads", ignoreCase = true) }
        .distinct()
      assertTrue("$label: attese almeno 4 SELECT su assist_imported_threads, trovate ${selects.size}", selects.size >= 4)
      val selectHead = Regex("(?i)^SELECT\\s+(.+?)\\s+FROM\\s+")
      val badSql = selects.filter { sql ->
        val projection = selectHead.find(sql)?.groupValues?.get(1) ?: return@filter true
        val stripped = projection
          .replace(Regex("(?i)length\\s*\\(\\s*CAST\\s*\\(\\s*`?turnsJson`?\\s+AS\\s+BLOB\\s*\\)\\s*\\)"), "<ok>")
          .replace(Regex("(?i)instr\\s*\\(\\s*CAST\\s*\\(\\s*`?turnsJson`?\\s+AS\\s+BLOB\\s*\\)\\s*,\\s*X'00'\\s*\\)"), "<ok>")
          .replace(Regex("(?i)length\\s*\\(\\s*`?turnsJson`?\\s*\\)"), "<ok>")
          .replace(Regex("(?i)substr\\s*\\(\\s*`?turnsJson`?\\s*,\\s*(?::\\w+|\\?|\\d+)\\s*,\\s*(?::\\w+|\\?|\\d+)\\s*\\)"), "<ok>")
        "*" in stripped || stripped.contains("turnsJson", ignoreCase = true)
      }
      assertTrue("$label non deve mai proiettare * o turnsJson intero: $badSql", badSql.isEmpty())
    }
    checkDaoSelects("AssistImportedThreadDao", AssistImportedThreadDao::class.java)
    checkDaoSelects("AssistImportedThreadDao_Impl", k1.db.assistImportedThreads()::class.java)

    assertEquals(1, k1.import(huge).imported)
    val firstChatId = k1.chat("cv-gigante")!!.chatId
    k1.host.cancelAll()
    k1.db.close()

    // Riapre Room dallo stesso file WAL: retry esatto, ACK perso ed estensione rileggono a fette senza CursorWindow > 2 MiB.
    val k2 = buildKit(dbName = dbName, deleteOnClose = true)
    assertEquals(1, k2.import(huge).alreadyImported)
    val extended = huge.copy(
      updatedAtMillis = huge.updatedAtMillis + 10,
      turns = huge.turns + AiAssistImportTurn(AiAssistImportRole.User, "Ultimo turno 🌿", 9_999, outcome = "ok"),
    )
    val lost = AtomicBoolean(false)
    ImportWire.dropAfter = { _, reply ->
      (!lost.get() && reply["status"]?.jsonPrimitive?.content == "imported").also { if (it) lost.set(true) }
    }
    val afterLoss = k2.import(extended)
    assertTrue("ACK perso simulato sul filo > 2,5 MiB", lost.get())
    assertEquals(1, afterLoss.alreadyImported)
    assertEquals(setOf("cv-gigante"), afterLoss.confirmedIds)
    assertEquals(firstChatId, k2.chat("cv-gigante")!!.chatId)
    assertEquals(extended.turns, PampaiAssistChatImporter.decodeTurns(k2.row("cv-gigante")!!.turnsJson))
  }

  @Test
  fun localAskBlocksReplaceAllowsRetry() = runBlocking {
    val k = buildKit()
    val original = thread("cv-corsa-ask", turns = 2)
    assertEquals(1, k.import(original).imported)
    val chatId = k.chat("cv-corsa-ask")!!.chatId

    val modelEntered = CompletableDeferred<Unit>()
    val releaseModel = CompletableDeferred<Unit>()
    k.model.onStream = {
      modelEntered.complete(Unit)
      releaseModel.await()
    }
    val askJob = async(Dispatchers.IO) { k.service.ask(chatId, "Domanda locale in corso") }
    withTimeout(5_000L) { modelEntered.await() }

    // Mentre Aria sta rispondendo alla storia A:
    // 1) il retry esatto resta AlreadyImported;
    assertEquals(1, k.import(original).alreadyImported)
    // 2) una sostituzione/correzione NON puo' confermare ne' riscrivere A con B sotto i piedi di Aria!
    val corrected = original.copy(
      updatedAtMillis = original.updatedAtMillis + 5,
      turns = listOf(original.turns[0], original.turns[1].copy(text = "Risposta B diversa")),
    )
    val mid = k.import(corrected)
    assertTrue("sostituzione non confermata durante domanda locale", mid.confirmedIds.isEmpty())
    assertEquals(AiAssistImportStatus.Incomplete, mid.threads.single().status)
    assertEquals("save_failed", mid.threads.single().error?.reason)
    assertEquals(original.turns, PampaiAssistChatImporter.decodeTurns(k.row("cv-corsa-ask")!!.turnsJson))

    releaseModel.complete(Unit)
    val outcome = askJob.await()
    assertTrue(outcome.toString(), outcome is AssistFileChatService.Outcome.Done)
    // Dopo il commit del turno OriginPampai, la sostituzione diventa Conflict (turni PampAI intatti).
    val after = k.import(corrected)
    assertEquals(AiAssistImportStatus.Rejected, after.threads.single().status)
    assertEquals("conflict", after.threads.single().error?.reason)
    assertEquals(2, k.turns(chatId).size)
    assertEquals(AiAssistChatTurn.OriginPampai, k.turns(chatId).last().origin)
  }

  @Test
  fun clearAppHistoryGuardBlocksDuringHistory() = runBlocking {
    val k = buildKit()
    assertEquals(1, k.import(thread("cv-prima-clear")).imported)
    val inDeleteApp = CompletableDeferred<Unit>()
    val releaseDeleteApp = CompletableDeferred<Unit>()
    val realDao = k.db.assistHistory()
    val gatedDao = object : AssistHistoryDao by realDao {
      override suspend fun deleteByApp(app: String) {
        inDeleteApp.complete(Unit)
        releaseDeleteApp.await()
        realDao.deleteByApp(app)
      }
    }
    val gatedHistory = AssistHistoryStore({ gatedDao }, Dispatchers.IO, {})
    val coord = AssistRevocationCoordinator(
      host = { k.host },
      historyStore = gatedHistory,
      memoryRepository = MemoryRepository(k.db.memories()),
      revokeGrant = {},
      onForgetChats = { pkg -> k.repo.deleteAppChats(pkg) },
      onBeginClearChats = { pkg -> k.repo.beginOwnerClear(pkg) },
      onEndClearChats = { pkg -> k.repo.endOwnerClear(pkg) },
    )
    val clearJob = launch(Dispatchers.IO) { coord.clearAppHistory(CLASSEVIVA) }
    withTimeout(5_000L) { inDeleteApp.await() }
    val during = k.import(thread("cv-in-mezzo-history"))
    assertTrue("nessuna conferma durante assist_history.deleteByApp", during.confirmedIds.isEmpty())
    assertEquals(AiAssistImportStatus.Incomplete, during.threads.single().status)
    assertEquals("save_failed", during.threads.single().error?.reason)
    assertNull(k.rowMeta("cv-in-mezzo-history"))
    releaseDeleteApp.complete(Unit)
    clearJob.join()
    assertNull(k.rowMeta("cv-prima-clear"))
    assertEquals(setOf("cv-in-mezzo-history"), k.import(thread("cv-in-mezzo-history")).confirmedIds)
  }

  @Test
  fun corruptEmptyAndInvalidJsonFailClosed() = runBlocking {
    val k = buildKit()
    val existing = thread("cv-vuoto", turns = 2)
    assertEquals(1, k.import(existing).imported)
    val chatId = k.chat("cv-vuoto")!!.chatId
    val turnsBefore = k.turns(chatId)

    // Caso 1: turnsJson corrotto semanticamente a `[]` (mai trattato come prefisso vuoto da sostituire!).
    k.db.assistImportedThreads().upsert(AssistImportedThreadEntity(CLASSEVIVA, "cv-vuoto", chatId, existing.title, existing.createdAtMillis, existing.updatedAtMillis, "[]"))
    val resEmpty = k.import(existing)
    assertEquals(AiAssistImportStatus.Incomplete, resEmpty.threads.single().status)
    assertEquals("save_failed", resEmpty.threads.single().error?.reason)
    assertTrue(resEmpty.confirmedIds.isEmpty())
    assertEquals(turnsBefore, k.turns(chatId))

    // Caso 2: JSON ben formato ma turno fuori dominio P-04 (testo vuoto / timestamp negativo).
    val badTurn = """[{"role":"user","text":"   ","timestampMillis":100}]"""
    k.db.assistImportedThreads().upsert(AssistImportedThreadEntity(CLASSEVIVA, "cv-vuoto", chatId, existing.title, existing.createdAtMillis, existing.updatedAtMillis, badTurn))
    val resBlank = k.import(existing)
    assertEquals(AiAssistImportStatus.Incomplete, resBlank.threads.single().status)
    assertEquals("save_failed", resBlank.threads.single().error?.reason)
    assertEquals(turnsBefore, k.turns(chatId))

    val negTs = """[{"role":"user","text":"Ciao","timestampMillis":-1}]"""
    k.db.assistImportedThreads().upsert(AssistImportedThreadEntity(CLASSEVIVA, "cv-vuoto", chatId, existing.title, existing.createdAtMillis, existing.updatedAtMillis, negTs))
    val resNeg = k.import(existing)
    assertEquals(AiAssistImportStatus.Incomplete, resNeg.threads.single().status)
    assertEquals("save_failed", resNeg.threads.single().error?.reason)
    assertEquals(turnsBefore, k.turns(chatId))

    // Caso 3 (G2-03): un byte NUL (U+0000) dopo un array JSON valido nasconde una coda corrotta a length()/substr() in SQLite!
    val validJson = PampaiAssistChatImporter.encodeTurns(existing.turns)
    k.db.assistImportedThreads().upsert(AssistImportedThreadEntity(CLASSEVIVA, "cv-vuoto", chatId, existing.title, existing.createdAtMillis, existing.updatedAtMillis, validJson))
    val chatBeforeNul = k.chat("cv-vuoto")!!
    k.db.openHelper.writableDatabase.execSQL(
      "UPDATE assist_imported_threads SET turnsJson = turnsJson || char(0) || 'junk' WHERE owner = ? AND externalId = ?",
      arrayOf(CLASSEVIVA, "cv-vuoto"),
    )
    fun readTurnsBlob(): ByteArray = k.db.openHelper.readableDatabase.query(
      "SELECT CAST(turnsJson AS BLOB) FROM assist_imported_threads WHERE owner = ? AND externalId = ?",
      arrayOf(CLASSEVIVA, "cv-vuoto"),
    ).use { c ->
      assertTrue(c.moveToFirst())
      c.getBlob(0)
    }
    val blobWithNul = readTurnsBlob()
    val metaWithNul = k.rowMeta("cv-vuoto")!!
    assertTrue("G2-03: hasNul deve rilevare U+0000 nella colonna SQLite", metaWithNul.hasNul)
    assertEquals("G2-03: turnsBytes include NUL + coda", validJson.encodeToByteArray().size + 5, metaWithNul.turnsBytes)
    val resNulRetry = k.import(existing)
    assertEquals(AiAssistImportStatus.Incomplete, resNulRetry.threads.single().status)
    assertEquals("save_failed", resNulRetry.threads.single().error?.reason)
    assertTrue(resNulRetry.confirmedIds.isEmpty())
    val extension = existing.copy(turns = existing.turns + AiAssistImportTurn(AiAssistImportRole.User, "nuovo", 4_000, outcome = "ok"))
    val resNulExt = k.import(extension)
    assertEquals(AiAssistImportStatus.Incomplete, resNulExt.threads.single().status)
    assertEquals("save_failed", resNulExt.threads.single().error?.reason)
    assertTrue(resNulExt.confirmedIds.isEmpty())
    assertEquals("assist_chats intatta dopo rifiuto NUL", chatBeforeNul, k.chat("cv-vuoto"))
    assertEquals("turni intatti dopo rifiuto NUL", turnsBefore, k.turns(chatId))
    assertEquals("riga corrotta con NUL non sovrascritta", metaWithNul.turnsBytes, k.rowMeta("cv-vuoto")!!.turnsBytes)
    assertTrue("byte esatti di turnsJson intatti dopo rifiuto NUL", blobWithNul.contentEquals(readTurnsBlob()))

    // Caso 4 (Opus N-b): metadati corrotti (updatedAtMillis < createdAtMillis) -> save_failed a dati intatti.
    k.db.assistImportedThreads().upsert(AssistImportedThreadEntity(CLASSEVIVA, "cv-vuoto", chatId, existing.title, 5_000L, 1_000L, validJson))
    val resBadTime = k.import(existing)
    assertEquals(AiAssistImportStatus.Incomplete, resBadTime.threads.single().status)
    assertEquals("save_failed", resBadTime.threads.single().error?.reason)
    assertEquals(turnsBefore, k.turns(chatId))
  }

  @Test
  fun reopenLostAckAndRollbackOnThirdWrite() = runBlocking {
    // 1) Durevolezza reale dopo chiusura e riapertura Room sul caso di ACK perso dopo il commit.
    val dbName = "import-19-reopen-${UUID.randomUUID()}.db"
    val t = thread("cv-durevole", turns = 4)
    val k1 = buildKit(dbName = dbName, deleteOnClose = false)
    assertEquals(AiAssistImportSave.Imported, k1.importer.saveComplete(CLASSEVIVA, t))
    val savedChatId = k1.chat("cv-durevole")!!.chatId
    k1.host.cancelAll()
    k1.db.close()

    val k2 = buildKit(dbName = dbName, deleteOnClose = true)
    val retry = k2.import(t)
    assertEquals(1, retry.alreadyImported)
    assertEquals(setOf("cv-durevole"), retry.confirmedIds)
    assertEquals(savedChatId, k2.chat("cv-durevole")!!.chatId)
    assertEquals(2, k2.turns(savedChatId).size)

    // 2) Guasto sull'ultima scrittura (assist_imported_threads.upsert): rollback atomico di TUTTE e 3 le tabelle.
    val realDb = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    try {
      val upsertAttempted = AtomicBoolean(false)
      val failingImportedDao = object : AssistImportedThreadDao by realDb.assistImportedThreads() {
        override suspend fun upsert(entity: AssistImportedThreadEntity) {
          upsertAttempted.set(true)
          throw IllegalStateException("guasto disco simulato")
        }
      }
      val spyDb = io.mockk.spyk(realDb) {
        every { assistImportedThreads() } returns failingImportedDao
      }
      val store = AssistChatStore({ spyDb })
      val importer = PampaiAssistChatImporter(store)
      val attempt = runCatching { importer.saveComplete(CLASSEVIVA, thread("cv-rollback", turns = 4)) }
      assertTrue("il guasto e' avvenuto proprio sulla 3a scrittura", upsertAttempted.get())
      assertEquals("guasto disco simulato", attempt.exceptionOrNull()?.message)
      assertTrue("assist_chats vuota dopo rollback", realDb.assistChats().all().isEmpty())
      val turnsLeft = realDb.openHelper.readableDatabase.query("SELECT COUNT(*) FROM assist_chat_turns").use { c ->
        assertTrue(c.moveToFirst())
        c.getLong(0)
      }
      assertEquals("assist_chat_turns vuota dopo rollback", 0L, turnsLeft)
      assertTrue("assist_imported_threads vuota dopo rollback", realDb.assistImportedThreads().metaByOwner(CLASSEVIVA).isEmpty())
    } finally {
      realDb.close()
    }
  }

  @Test
  fun futureSourceClockClampedOnContinue() = runBlocking {
    val now = AtomicLong(100_000L)
    val k = buildKit(clock = { now.get() })
    val futureUpdated = now.get() + 864_000_000L // +10 giorni nel futuro
    // Senza requestId nei turni importati: isola il confronto temporale di fallback in AssistChatStore.older().
    val futureThread = AiAssistImportThread(
      "cv-futuro", "Compiti futuri", 50_000L, futureUpdated,
      listOf(
        AiAssistImportTurn(AiAssistImportRole.User, "Domanda futura", 50_000L, requestId = null, outcome = "ok"),
        AiAssistImportTurn(AiAssistImportRole.Assistant, "Risposta futura", futureUpdated, requestId = null, outcome = "ok"),
      ),
    )
    assertEquals(1, k.import(futureThread).imported)
    val chat = k.chat("cv-futuro")!!
    assertEquals("N5: lastAtMillis limitato all'orologio di PampAI", now.get(), chat.lastAtMillis)
    assertEquals("fotografia conserva updatedAtMillis verbatim", futureUpdated, k.rowMeta("cv-futuro")!!.updatedAtMillis)

    // Continuando in PampAI un istante dopo (con lo stesso clock finto), lastQuestion si aggiorna regolarmente.
    now.addAndGet(5_000L)
    val outcome = k.service.ask(chat.chatId, "Domanda di oggi in PampAI")
    assertTrue(outcome.toString(), outcome is AssistFileChatService.Outcome.Done)
    val updatedChat = k.chat("cv-futuro")!!
    assertEquals("Domanda di oggi in PampAI", updatedChat.lastQuestion)
    assertEquals(now.get(), updatedChat.lastAtMillis)
  }

  @Test
  fun realHostingColdDataStartupNoDbOpen() {
    val startupState = MutableStateFlow<DataStartupState>(DataStartupState.Running)
    val startup = mockk<DataStartup> {
      every { state } returns startupState
      every { usable } answers { startupState.value == DataStartupState.Ready }
    }
    val dbOpens = AtomicInteger()
    val lazyDb = dagger.Lazy<PampaiDatabase> {
      dbOpens.incrementAndGet()
      error("Room non puo' aprirsi prima di DataStartup.Ready")
    }
    val store = AssistChatStore(
      database = { lazyDb.get() },
      ready = { startup.usable },
      awaitReady = { false },
    )
    val importer = PampaiAssistChatImporter(store)
    val tempDir = Files.createTempDirectory("cold-hosting-19").toFile()
    val hosting = PampaiAssistHosting(
      context = context,
      executor = dagger.Lazy { error("executor pigro") },
      history = AssistHistoryStore({ lazyDb.get().assistHistory() }, Dispatchers.IO, {}),
      readiness = AssistReadiness(startupState, MutableStateFlow<Boolean?>(true)),
      variant = PampaiVariant(testBuild = true),
      memoryInbox = dagger.Lazy { error("memoryInbox pigro") },
      dataStartup = startup,
      chats = dagger.Lazy { store },
      storage = dagger.Lazy { PampaiAssistFileStorage(File(tempDir, "files"), pending = store) },
      pdfPages = dagger.Lazy { mockk(relaxed = true) },
      fileModels = dagger.Lazy { mockk(relaxed = true) },
      transcriber = dagger.Lazy { mockk(relaxed = true) },
      audioTemps = dagger.Lazy { mockk(relaxed = true) },
      dictationReceipts = dagger.Lazy { mockk(relaxed = true) },
      importer = dagger.Lazy { importer },
    )
    toClose += { tempDir.deleteRecursively() }
    // 1) Costruzione: 0 aperture DB.
    assertEquals(0, dbOpens.get())
    ImportGate.current = hosting.host
    ImportGate.importer = hosting.chatImporter
    ImportGate.caller = CLASSEVIVA
    val gate = Robolectric.buildContentProvider(ImportGate::class.java).create(
      ProviderInfo().apply {
        authority = "${context.packageName}.ai.assist.cold-${UUID.randomUUID()}"
        name = ImportGate::class.java.name
        packageName = context.packageName
        exported = true
      },
    ).get()
    // 2) Negoziazione: annuncia import v1 con 0 aperture DB.
    val neg = Json.parseToJsonElement(
      gate.call(METHOD_NEGOTIATE, null, Bundle().apply { putString(KEY_JSON, NEGOTIATE_ALL) }).getString(KEY_JSON)!!,
    ).jsonObject
    assertEquals("1", neg["import"]?.jsonObject?.get("version")?.jsonPrimitive?.content)
    assertEquals("negotiate con 0 aperture DB", 0, dbOpens.get())
    // 3) Import a DataStartup non pronto (Running, poi Failed): save_failed con 0 aperture DB.
    assertTrue(runCatching { hosting.chatImporter!!.saveComplete(CLASSEVIVA, thread("cv-cold")) }.isFailure)
    startupState.value = DataStartupState.Failed(step = "database", notice = "archivio non leggibile")
    assertTrue(runCatching { hosting.chatImporter!!.saveComplete(CLASSEVIVA, thread("cv-cold")) }.isFailure)
    assertEquals("nessuna apertura DB con DataStartup Running o Failed", 0, dbOpens.get())
    hosting.host.cancelAll()
  }

  @Test
  fun sec35ToStringHidesImportContent() {
    val turn = AssistChatTurnEntity(
      chatId = "SENT-CHAT", seq = 1, createdAtMillis = 1L, origin = "app",
      question = "SENT-Q", answer = "SENT-A", outcome = "SENT-OUTCOME", untrusted = false, fence = null,
    )
    val entity = AssistImportedThreadEntity("SENT-OWNER", "SENT-EXT", "SENT-CHAT", "SENT-TITLE", 1L, 2L, "SENT-JSON")
    val meta = AssistImportedThreadMeta("SENT-OWNER", "SENT-EXT", "SENT-CHAT", "SENT-TITLE", 1L, 2L, 9, 9, false)
    val combined = listOf(turn.toString(), entity.toString(), meta.toString()).joinToString("\n")
    listOf("SENT-CHAT", "SENT-Q", "SENT-A", "SENT-OUTCOME", "SENT-OWNER", "SENT-EXT", "SENT-TITLE", "SENT-JSON").forEach { s ->
      assertFalse("SEC-35: $s non deve comparire in $combined", s in combined)
    }
  }

  @Test
  fun compactKeepsContentWithLeadingSpaces() {
    // G2-01: una risposta importata con 600 spazi iniziali non diventa mai solo spazi dopo `take(600)` di `compact`,
    // mentre i turni persistiti e `turnsJson` conservano il testo integrale verbatim.
    val k = buildKit()
    val padded = " ".repeat(600) + "risposta-dopo-spazi"
    val t = AiAssistImportThread(
      "cv-spazi", "Titolo spazi", 10L, 40L,
      listOf(
        AiAssistImportTurn(AiAssistImportRole.Assistant, padded, 10L, outcome = "ok"),
        AiAssistImportTurn(AiAssistImportRole.User, "Domanda successiva", 20L, outcome = "ok"),
        AiAssistImportTurn(AiAssistImportRole.Assistant, "Risposta finale", 30L, outcome = "ok"),
      ),
    )
    assertEquals(1, k.import(t).imported)
    val chat = k.chat("cv-spazi")!!
    val storedTurns = k.turns(chat.chatId)
    assertEquals("DB conserva risposta verbatim", padded, storedTurns.first().answer)
    assertEquals("fotografia conserva risposta verbatim", padded, PampaiAssistChatImporter.decodeTurns(k.row("cv-spazi")!!.turnsJson).first().text)

    val conv = AssistExecutor.buildTextChatConversation(chat.createdAtMillis, storedTurns, ProviderId.GROQ, sourceKind = chat.sourceKind)
    val compacted = HistoryCompactor.compact(conv, budgetTokens = 100_000)
    val assistants = compacted.filterIsInstance<Message.Assistant>()
    assertEquals(2, assistants.size)
    assertTrue("G2-01: prima risposta non deve diventare solo spazi dopo take(600)", !assistants[0].text.isNullOrBlank())
    assertTrue("G2-01: contenuto reale preservato", assistants[0].text!!.contains("risposta-dopo-spazi"))
    assertTrue("G2-01: nessun User vuoto", compacted.filterIsInstance<Message.User>().none { it.text.isBlank() })
  }

  @Test
  fun massiveOrphanRunStaysBoundedInBudget() {
    // G2-02 / G3-01 / N3-a: 4.096 turni orfani consecutivi (User o Assistant) restano scambi separati O(N), con
    // prefisso vecchio pre-coperto dal digest locale e tagliati entro il budget token sia in `compact` sia in `shortened`.
    val chunk = "x".repeat(1_900)
    fun assertNoBlanksAndKeepsTail(label: String, msgs: List<Message>, tailMarker: String) {
      assertTrue("$label: nessun User vuoto", msgs.filterIsInstance<Message.User>().none { it.text.isBlank() })
      assertTrue("$label: nessun Assistant vuoto", msgs.filterIsInstance<Message.Assistant>().none { it.text.isNullOrBlank() })
      val lastText = msgs.joinToString("\n") { m ->
        when (m) {
          is Message.User -> m.text
          is Message.Assistant -> m.text.orEmpty()
          else -> ""
        }
      }
      assertTrue("$label: coda piu' recente ($tailMarker) preservata", tailMarker in lastText)
    }

    val userOrphans = List(4_096) { i ->
      AssistChatTurnEntity(
        id = i.toLong() + 1L, chatId = "c-big-u", seq = i + 1, createdAtMillis = i.toLong() + 1L,
        origin = AiAssistChatTurn.OriginApp, question = "U$i-$chunk", answer = "", outcome = "done",
        untrusted = false, fence = null,
      )
    }
    val convU = AssistExecutor.buildTextChatConversation(1L, userOrphans, ProviderId.GROQ, sourceKind = ASSIST_SOURCE_IMPORT)
    assertEquals("4096 scambi separati", 4_096, convU.exchanges.size)
    assertTrue("nessuno scambio gigante", convU.exchanges.all { it.question.length < 2_000 && it.answer.length < 100 })
    assertTrue("G3-02: prefisso vecchio pre-coperto (User)", HistoryCompactor.covered(convU) > 4_000)
    val compactU = HistoryCompactor.compact(convU, budgetTokens = 2_000)
    val shortU = HistoryCompactor.shortened(convU, budgetTokens = 2_000)
    assertTrue("compact User sotto budget (${compactU.size} msg)", compactU.size in 2..8)
    assertTrue("compact User gettoni <= 2000", HistoryCompactor.estimateTokens(compactU) <= 2_000)
    assertTrue("shortened User sotto budget (${shortU.size} msg)", shortU.size in 2..8)
    assertTrue("shortened User gettoni <= 2000", HistoryCompactor.estimateTokens(shortU) <= 2_000)
    assertNoBlanksAndKeepsTail("compactU", compactU, "U4095-")
    assertNoBlanksAndKeepsTail("shortU", shortU, "U4095-")

    val asstOrphans = List(4_096) { i ->
      AssistChatTurnEntity(
        id = i.toLong() + 1L, chatId = "c-big-a", seq = i + 1, createdAtMillis = i.toLong() + 1L,
        origin = AiAssistChatTurn.OriginApp, question = "", answer = "A$i-$chunk", outcome = "done",
        untrusted = false, fence = null,
      )
    }
    val convA = AssistExecutor.buildTextChatConversation(1L, asstOrphans, ProviderId.GROQ, sourceKind = ASSIST_SOURCE_IMPORT)
    assertEquals("4096 scambi separati Assistant", 4_096, convA.exchanges.size)
    assertTrue("nessuno scambio gigante Assistant", convA.exchanges.all { it.answer.length < 2_000 && it.question.length < 100 })
    assertTrue("G3-02: prefisso vecchio pre-coperto (Assistant)", HistoryCompactor.covered(convA) > 4_000)
    val compactA = HistoryCompactor.compact(convA, budgetTokens = 2_000)
    val compactA1k = HistoryCompactor.compact(convA, budgetTokens = 1_000)
    val shortA = HistoryCompactor.shortened(convA, budgetTokens = 2_000)
    // Con budget 2.000 e risposte vecchie accorciate a 600 char, tutte le MAX_PAIRS=8 coppie (~1.895 token) ci stanno.
    assertTrue("compact Assistant entro MAX_PAIRS (${compactA.size} msg)", compactA.size in 2..(2 * HistoryCompactor.MAX_PAIRS))
    assertTrue("compact Assistant gettoni <= 2000", HistoryCompactor.estimateTokens(compactA) <= 2_000)
    assertTrue("compact Assistant 1000 taglia sotto 8 msg (${compactA1k.size} msg)", compactA1k.size in 2..8)
    assertTrue("compact Assistant 1000 gettoni <= 1000", HistoryCompactor.estimateTokens(compactA1k) <= 1_000)
    assertTrue("shortened Assistant sotto budget (${shortA.size} msg)", shortA.size in 2..8)
    assertTrue("shortened Assistant gettoni <= 2000", HistoryCompactor.estimateTokens(shortA) <= 2_000)
    assertNoBlanksAndKeepsTail("compactA", compactA, "A4095-")
    assertNoBlanksAndKeepsTail("compactA1k", compactA1k, "A4095-")
    assertNoBlanksAndKeepsTail("shortA", shortA, "A4095-")
  }

  @Test
  fun massiveOrphansBoundSummaryRequest() = runBlocking {
    // G3-02 (Sol): sul flusso reale di continuazione con `longHistory = true` e provider finto (`complete` + `stream`),
    // un filo P-04 valido da 4.096 orfani (~8 MiB, User o Assistant) non spedisce mai ~8 MB al modello di riepilogo:
    // sia la chiamata `complete` (riepilogo) sia la chiamata `stream` (risposta) restano strettamente limitate.
    val k = buildKit()
    val completeRequests = CopyOnWriteArrayList<ChatRequest>()
    k.model.onComplete = { req -> completeRequests += req }
    val chunk = "x".repeat(1_900)

    fun totalChars(req: ChatRequest): Int = req.messages.sumOf { msg ->
      when (msg) {
        is Message.System -> msg.text.length
        is Message.User -> msg.text.length
        is Message.Assistant -> msg.text?.length ?: 0
        is Message.ToolResult -> msg.content.length
      }
    }

    for ((id, role, prefix) in listOf(
      Triple("cv-sum-u", AiAssistImportRole.User, "U"),
      Triple("cv-sum-a", AiAssistImportRole.Assistant, "A"),
    )) {
      completeRequests.clear()
      val streamBefore = k.model.requests.size
      val turns = List(4_096) { i ->
        AiAssistImportTurn(role, "$prefix$i-$chunk", 1_000L + i, outcome = "ok")
      }
      val t = AiAssistImportThread(id, "Filo lungo $prefix", 1_000L, 5_095L, turns)
      assertEquals(AiAssistImportSave.Imported, k.importer.saveComplete(CLASSEVIVA, t))
      assertTrue("filo entro tetto P-04 8 MiB", k.rowMeta(id)!!.turnsBytes <= 8 * 1024 * 1024)
      val chatId = k.chat(id)!!.chatId

      val outcome = k.service.ask(chatId, "Riassumi l'ultimo turno $prefix")
      assertTrue("esito Done per $id: $outcome", outcome is AssistFileChatService.Outcome.Done)

      assertTrue("G3-02: il riepilogo remoto deve essere eseguito con longHistory=true per $id", completeRequests.isNotEmpty())
      val maxSummaryChars = AssistExecutor.MAX_SUMMARY_INPUT_CHARS + 4_000
      completeRequests.forEach { req ->
        val chars = totalChars(req)
        assertTrue("G3-02: richiesta riepilogo $id troppo grande ($chars char > $maxSummaryChars)", chars <= maxSummaryChars)
      }

      val streamReqs = k.model.requests.drop(streamBefore)
      assertTrue("richiesta chat finale inviata per $id", streamReqs.isNotEmpty())
      streamReqs.forEach { req ->
        val reqChars = totalChars(req)
        assertTrue("G3-02: ogni richiesta stream $id sotto budget ($reqChars char)", reqChars <= 25_000)
      }
      val finalReq = streamReqs.last()
      assertTrue("nessun User vuoto in stream $id", finalReq.messages.filterIsInstance<Message.User>().none { it.text.isBlank() })
      assertTrue("nessun Assistant vuoto in stream $id", finalReq.messages.filterIsInstance<Message.Assistant>().none { it.text.isNullOrBlank() })
      val allFinalText = finalReq.messages.joinToString("\n") { m ->
        when (m) {
          is Message.User -> m.text
          is Message.Assistant -> m.text.orEmpty()
          else -> ""
        }
      }
      assertTrue("coda piu' recente preservata in $id", "${prefix}4095-" in allFinalText)
      assertEquals("tutti i 4.096 turni originali + 1 nuovo in Room per $id", 4_097, k.turns(chatId).size)
    }
  }

  @Test
  fun textChatPreservesContextWithinBudget() = runBlocking {
    // G4-01 (Sol + Opus): una chat di testo `.4c` (`sourceKind = assist_text`, senza import) NON deve mai subire il
    // pre-digest locale a 16.000 caratteri: quando la storia sta nel budget del fornitore, i riferimenti oltre il
    // carattere 400 (o testi incollati da 12.000 char su Gemini) devono arrivare interi al modello con `summary == null`.
    fun messagesText(req: ChatRequest): String = req.messages.joinToString("\n") { m ->
      when (m) {
        is Message.User -> m.text
        is Message.Assistant -> m.text.orEmpty()
        else -> ""
      }
    }

    // 1) Controesempio Groq (Sol): 11 scambi x (450 D + 1.000 R) + 12o scambio (10 + 10) = ~4.655 token <= 5.000 Groq,
    //    ma 11 x 1.474 = 16.214 > MAX_SUMMARY_INPUT_CHARS. Il riferimento al char 800 del 1o turno deve arrivare intero.
    val kGroq = buildKit(providerId = ProviderId.GROQ)
    val groqCompletes = CopyOnWriteArrayList<ChatRequest>()
    kGroq.model.onComplete = { req -> groqCompletes += req }
    val groqChatId = "text-4c-groq"
    kGroq.db.assistChats().upsert(
      AssistChatEntity(
        chatId = groqChatId, owner = KEYBOARD, ready = true, createdAtMillis = 1_000L,
        text = true, untrusted = false, sourceKind = ASSIST_SOURCE_TEXT, title = "Chat .4c Groq", questions = 12,
      ),
    )
    val groqAnswerWithMarker = "a".repeat(790) + "RIF-GROQ-800" + "b".repeat(198)
    assertEquals(1_000, groqAnswerWithMarker.length)
    repeat(11) { i ->
      kGroq.db.assistChats().insertTurn(
        AssistChatTurnEntity(
          chatId = groqChatId, seq = i + 1, createdAtMillis = 1_000L + i,
          origin = AiAssistChatTurn.OriginApp,
          question = "q".repeat(450),
          answer = if (i == 0) groqAnswerWithMarker else "r".repeat(1_000),
          outcome = "done", untrusted = false, fence = null,
        ),
      )
    }
    kGroq.db.assistChats().insertTurn(
      AssistChatTurnEntity(
        chatId = groqChatId, seq = 12, createdAtMillis = 1_012L,
        origin = AiAssistChatTurn.OriginApp, question = "q".repeat(10), answer = "r".repeat(10),
        outcome = "done", untrusted = false, fence = null,
      ),
    )
    val groqConv = AssistExecutor.buildTextChatConversation(
      1_000L, kGroq.turns(groqChatId), ProviderId.GROQ, sourceKind = ASSIST_SOURCE_TEXT,
    )
    assertNull("G4-01: .4c non deve avere summary pre-popolato su Groq", groqConv.summary)
    val groqOutcome = kGroq.service.ask(groqChatId, "Qual era il riferimento?")
    assertTrue("esito Done .4c Groq: $groqOutcome", groqOutcome is AssistFileChatService.Outcome.Done)
    assertTrue("G4-01: nessun riepilogo remoto quando .4c sta nel budget Groq", groqCompletes.isEmpty())
    assertTrue(
      "G4-01: riferimento al char 800 del 1o turno intatto nella richiesta Groq",
      "RIF-GROQ-800" in messagesText(kGroq.model.requests.last()),
    )

    // 2) Controesempio Gemini / finestra ampia (Opus): 1o turno con 12.000 char incollati + 4.000 risposta, 2o turno
    //    200 + 3.000 (~5.500 token << 60.000 Gemini). Tutto il 1o turno deve arrivare intatto senza pre-digest.
    val kGem = buildKit(providerId = ProviderId.GEMINI)
    val gemCompletes = CopyOnWriteArrayList<ChatRequest>()
    kGem.model.onComplete = { req -> gemCompletes += req }
    val gemChatId = "text-4c-gemini"
    kGem.db.assistChats().upsert(
      AssistChatEntity(
        chatId = gemChatId, owner = KEYBOARD, ready = true, createdAtMillis = 2_000L,
        text = true, untrusted = false, sourceKind = ASSIST_SOURCE_TEXT, title = "Chat .4c Gemini", questions = 2,
      ),
    )
    val pasted = "t".repeat(11_900) + "RIF-GEMINI-INCOLLATO" + "t".repeat(80)
    val longAns = "r".repeat(3_900) + "RIF-GEMINI-RISPOSTA" + "r".repeat(81)
    kGem.db.assistChats().insertTurn(
      AssistChatTurnEntity(
        chatId = gemChatId, seq = 1, createdAtMillis = 2_001L,
        origin = AiAssistChatTurn.OriginApp, question = pasted, answer = longAns,
        outcome = "done", untrusted = false, fence = null,
      ),
    )
    kGem.db.assistChats().insertTurn(
      AssistChatTurnEntity(
        chatId = gemChatId, seq = 2, createdAtMillis = 2_002L,
        origin = AiAssistChatTurn.OriginApp, question = "d".repeat(200), answer = "s".repeat(3_000),
        outcome = "done", untrusted = false, fence = null,
      ),
    )
    val gemConv = AssistExecutor.buildTextChatConversation(
      2_000L, kGem.turns(gemChatId), ProviderId.GEMINI, sourceKind = ASSIST_SOURCE_TEXT,
    )
    assertNull("G4-01: .4c non deve avere summary pre-popolato su Gemini", gemConv.summary)
    val gemOutcome = kGem.service.ask(gemChatId, "Cosa dice nel secondo paragrafo?")
    assertTrue("esito Done .4c Gemini: $gemOutcome", gemOutcome is AssistFileChatService.Outcome.Done)
    assertTrue("G4-01: nessun riepilogo remoto quando .4c sta nel budget Gemini", gemCompletes.isEmpty())
    val gemSent = messagesText(kGem.model.requests.last())
    assertTrue("G4-01: testo incollato 12k intatto su Gemini", "RIF-GEMINI-INCOLLATO" in gemSent)
    assertTrue("G4-01: risposta 4k del 1o turno intatta su Gemini", "RIF-GEMINI-RISPOSTA" in gemSent)
  }

  private companion object {
    const val CLASSEVIVA = "dev.antigravity.classevivaexpressive"
    const val CLASSEVIVA_DEV = "dev.antigravity.classevivaexpressive.debug"
    const val KEYBOARD = "dev.pampa.keyboard"
    const val KEY_JSON = "json"
    const val METHOD_IMPORT = "assist_import"
    const val METHOD_NEGOTIATE = "negotiate"
    const val META_ASSIST_HOST = "dev.antigravity.fluidengine.ai.ASSIST_HOST"

    val NEGOTIATE_ALL: String = buildJsonObject {
      put("versions", buildJsonArray { add(JsonPrimitive(5)); add(JsonPrimitive(4)); add(JsonPrimitive(3)) })
      put(
        "capabilities",
        buildJsonArray {
          listOf("assist_files", "assist_history", "assist_dictate", "assist_untrusted", "assist_import").forEach { add(JsonPrimitive(it)) }
        },
      )
    }.toString()

    fun JsonObject.id(): String? = this["externalId"]?.jsonPrimitive?.content
    fun JsonObject.index(): Int = this["chunkIndex"]?.jsonPrimitive?.content?.toInt() ?: -1

    /** Legge le stringhe `CONSTANT_Utf8` dal constant pool di un `.class` (JVMS §4.4, senza dipendenze esterne). */
    fun utf8ConstantsOf(clazz: Class<*>): List<String> {
      val path = clazz.name.replace('.', '/') + ".class"
      val stream = checkNotNull(clazz.classLoader?.getResourceAsStream(path)) { "bytecode non trovato per $path" }
      val out = mutableListOf<String>()
      DataInputStream(stream).use { d ->
        check(d.readInt() == 0xCAFEBABE.toInt()) { "header .class non valido per $path" }
        d.readUnsignedShort() // minor
        d.readUnsignedShort() // major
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
            else -> error("Tag constant pool sconosciuto $tag in $path")
          }
          index++
        }
      }
      return out
    }

    /** Un filo inventato di ClasseViva: domande e risposte alternate, esiti `ok` come nell'engine. */
    fun thread(id: String, turns: Int = 2, content: String = "testo"): AiAssistImportThread =
      AiAssistImportThread(id, "Compiti finti di matematica", 1_000, 3_000, List(turns) { index ->
        val role = if (index % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant
        AiAssistImportTurn(role, "$index $content", 1_000L + index, requestId = "r-$id-$index", outcome = "ok")
      })
  }
}
