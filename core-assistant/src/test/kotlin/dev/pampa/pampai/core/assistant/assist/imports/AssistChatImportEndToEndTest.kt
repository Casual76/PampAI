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
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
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
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.AssistImportedThreadEntity
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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

    fun row(externalId: String, owner: String = CLASSEVIVA): AssistImportedThreadEntity? =
      runBlocking { db.assistImportedThreads().get(owner, externalId) }

    fun chat(externalId: String, owner: String = CLASSEVIVA): AssistChatEntity? =
      row(externalId, owner)?.let { runBlocking { db.assistChats().get(it.chatId) } }

    fun turns(chatId: String): List<AssistChatTurnEntity> = runBlocking { db.assistChats().turns(chatId) }

    fun counts(): Triple<Int, Int, Int> = runBlocking {
      val chats = db.assistChats().all().filter { it.sourceKind == ASSIST_SOURCE_IMPORT }
      Triple(chats.size, chats.sumOf { db.assistChats().countTurns(it.chatId) }, db.assistImportedThreads().byOwner(CLASSEVIVA).size + db.assistImportedThreads().byOwner(CLASSEVIVA_DEV).size)
    }
  }

  private fun buildKit(ready: Boolean = true): Kit {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    val name = "import-19-${UUID.randomUUID()}.db"
    val db = Room.databaseBuilder(context, PampaiDatabase::class.java, name)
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
    )
    val importer = PampaiAssistChatImporter(store)
    val model = FakeModel()
    val fileTurns = AssistFileTurns(
      chats = store,
      model = { error("PampaiAssistFileModels non serve alle chat importate") },
      providers = { error("i fornitori dei file non servono alle chat importate") },
      pdfPages = { -1 },
    )
    val exec = ExecutorKit(context, db, scope, model = model, files = fileTurns)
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
    )
    val service = AssistFileChatService(
      host = { host },
      store = store,
      executor = { exec.executor },
      choose = { error("PampaiAssistFileModels non serve alle chat importate") },
      callerOf = { pkg -> AiAssistCaller(pkg, if (pkg == CLASSEVIVA) "ClasseViva Expressive" else pkg, null) },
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
      context.deleteDatabase(name)
      tempDir.deleteRecursively()
    }
    return Kit(db, store, importer, repo, revocations, model, host, gate, service, readyFlag, dbOpens)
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

    val outcome = k.service.ask(chat.chatId, "Nuova domanda finta per Aria")
    assertTrue(outcome.toString(), outcome is AssistFileChatService.Outcome.Done)
    val request = k.model.requests.last()
    val messages = request.messages
    assertTrue("mai User vuoto: $messages", messages.filterIsInstance<Message.User>().none { it.text.isBlank() })
    assertTrue("mai Assistant vuoto: $messages", messages.filterIsInstance<Message.Assistant>().none { it.text.isNullOrBlank() && it.toolCalls.isEmpty() })
    val history = messages.mapNotNull { m ->
      when (m) {
        is Message.User -> m.text.takeIf { "Turno-" in it }?.let { "U:" + it.substringAfter("Turno-").substringBefore(' ') }
        is Message.Assistant -> m.text?.takeIf { "Turno-" in it }?.let { "A:" + it.substringAfter("Turno-").substringBefore(' ') }
        else -> null
      }
    }
    assertEquals(listOf("A:A0", "U:U1", "A:A1", "U:U1", "A:A1", "U:U2", "U:U3", "A:A3", "A:A4", "U:U5"), history)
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
      assertNull(id, k.db.assistImportedThreads().get(owner, id))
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

    /** Un filo inventato di ClasseViva: domande e risposte alternate, esiti `ok` come nell'engine. */
    fun thread(id: String, turns: Int = 2, content: String = "testo"): AiAssistImportThread =
      AiAssistImportThread(id, "Compiti finti di matematica", 1_000, 3_000, List(turns) { index ->
        val role = if (index % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant
        AiAssistImportTurn(role, "$index $content", 1_000L + index, requestId = "r-$id-$index", outcome = "ok")
      })
  }
}
