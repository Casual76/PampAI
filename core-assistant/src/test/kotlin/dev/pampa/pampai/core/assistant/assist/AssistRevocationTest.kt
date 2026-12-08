package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.sqlite.SQLiteException
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.RemoteHost
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.tools.ToolCoverage
import dev.antigravity.fluidengine.ai.tools.ToolFreshness
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.research.ResearchRead
import dev.pampa.pampai.core.assistant.research.ResearchReadPolicy
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.ResearchTransport
import dev.pampa.pampai.core.assistant.research.SourceSelection
import dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · Tabella delle revoche (una prova dedicata per ogni riga + D9/PA-21):
 * - `forgetApp` («Dimentica l'app»): consensi, domande in corso, cronologia senza riapparizione tardiva, hook chat/file,
 *   ricordi proposti e reset blocco memoria; chat normali di PampAI intatte;
 * - `clearAppHistory` («Togli la cronologia»): solo `assist_history` + hook chat/file;
 * - `forgetAppMemories` («Togli i ricordi di quest'app»): solo ricordi dell'app;
 * - `revokeSourceGrant` («Revoca la fonte»): solo `SourceGrant` + ricordi del grant;
 * - D9 (PA-21): consentire «Può proporre ricordi» non espone mai i ricordi personali in `AssistExecutor`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistRevocationTest {

  class Gate : AiAssistHostProvider() {
    override fun host(): AiAssistHost = current!!
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(CALLER)
    override fun toolsAuthorityOf(packageName: String): String? = if (packageName == CALLER) CALLER_AUTH else null
    override fun labelOf(packageName: String): String = CALLER_LABEL

    companion object {
      @Volatile var current: AiAssistHost? = null
    }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var scope: CoroutineScope
  private lateinit var vault: MemoryVault
  private lateinit var memory: MemoryRepository
  private lateinit var history: AssistHistoryStore
  private lateinit var foundation: DurableFoundation
  private lateinit var host: AiAssistHost
  private lateinit var provider: Gate
  private val forgottenChats = CopyOnWriteArrayList<String>()
  private val startedLatch = CountDownLatch(1)
  private var blockExecutor = false
  private lateinit var kit: ExecutorKit

  @Before fun setup() {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    vault = MemoryVault(opener = { AiMemoryBook.open(AiMemoryStore.inMemory(), AiMemoryConfig(autoSave = false)) })
    memory = MemoryRepository(vault, db.memories(), db.durable())
    history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    foundation = DurableFoundation(db)
    kit = ExecutorKit(context, db, scope)
    val data = MutableStateFlow<DataStartupState>(DataStartupState.Ready)
    val enabled = MutableStateFlow<Boolean?>(true)
    val blockingExecutor = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor { call, sink ->
      if (blockExecutor) {
        sink.thinking()
        startedLatch.countDown()
        awaitCancellation()
      } else {
        kit.executor.execute(call, sink)
      }
    }
    host = PampaiAssistHosting.build(context, blockingExecutor, history, AssistReadiness(data, enabled)::state, devBuild = true)
    Gate.current = host
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.revoca"
      name = Gate::class.java.name
      packageName = context.packageName
      exported = true
    }
    provider = Robolectric.buildContentProvider(Gate::class.java).create(info).get()
    forgottenChats.clear()
    blockExecutor = false
  }

  @After fun tearDown() {
    host.cancelAll()
    Gate.current = null
    scope.cancel()
    db.close()
  }

  private fun coordinator() = AssistRevocationCoordinator(
    host = { host },
    historyStore = history,
    memoryRepository = memory,
    revokeGrant = { id ->
      foundation.revoke(id)
      memory.forgetFromGrant(id)
    },
    onForgetChats = { pkg -> forgottenChats += pkg },
  )

  private fun askViaProvider(text: String): JsonObject {
    val json = """{"protocol":3,"task":{"kind":"answer","text":"$text"},"tools":"none","lang":"it","timeoutMillis":30000}"""
    val out = provider.call(Wire.METHOD_ASK, null, Bundle().apply { putString(Wire.KEY_JSON, json) })
    return Json.parseToJsonElement(out.getString(Wire.KEY_JSON)!!).jsonObject
  }

  private fun sampleEntry(id: String, app: String) = AiAssistHistoryEntry(
    requestId = id, app = app, appName = if (app == CALLER) CALLER_LABEL else "Altra App",
    atMillis = System.currentTimeMillis() - 100L, kind = "answer", style = null,
    question = "Domanda di $app", inputChars = 16, pageTitle = null, answer = "Risposta di $app",
    receipts = emptyList(), outcome = AiAssistHistoryEntry.OutcomeDone,
  )

  private suspend fun seedUserChat(): Long {
    val id = db.conversations().insert(ConversationEntity(title = "Chat utente normale", createdAtMillis = 1_000L, updatedAtMillis = 1_000L))
    db.messages().insert(MessageEntity(conversationId = id, role = "USER", text = "Risultato tool di $CALLER nella chat di PampAI", status = "DONE", createdAtMillis = 1_001L))
    return id
  }

  @Test
  fun forgetAppRevokesAllAndKeepsChats() = runBlocking {
    val chatId = seedUserChat()
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    host.setPageConsent(CALLER, AiAssistConsentState.Allowed)
    host.setFileConsent(CALLER, AiAssistConsentState.Allowed)
    history.record(sampleEntry("old-caller", CALLER))
    history.record(sampleEntry("old-other", OTHER))
    history.flush()
    memory.remember(
      AiMemoryProposal("Preferisce le previsioni di Pisa"),
      AiMemorySource.app(CALLER, CALLER_LABEL),
      confirmed = true,
    )
    memory.remember(
      AiMemoryProposal("Ricordo personale dell'utente"),
      AiMemorySource.Manual,
      confirmed = true,
    )
    memory.setAppBlocked(CALLER, true)
    assertTrue(memory.isAppBlocked(CALLER))

    // Avvia una domanda in corso per CALLER che verra' interrotta da forgetApp.
    blockExecutor = true
    val started = askViaProvider("Domanda lunga in corso")
    assertNotNull(started["requestId"])
    assertTrue("la domanda deve entrare nell'esecutore", startedLatch.await(5, TimeUnit.SECONDS))
    assertEquals(1, host.inFlight(CALLER))

    coordinator().forgetApp(CALLER)
    // Aspetta eventuali code tardive di finish() -> history.record() della sessione appena uccisa.
    delay(150)
    history.flush()

    assertEquals(AiAssistConsentState.NotAsked, host.consents.appConsent(CALLER))
    assertEquals(AiAssistConsentState.NotAsked, host.consents.pageConsent(CALLER))
    assertEquals(AiAssistConsentState.NotAsked, host.consents.fileConsent(CALLER))
    assertEquals("domanda in corso fermata subito", 0, host.inFlight(CALLER))
    assertTrue("nessuna voce di CALLER deve restare o riapparire", history.byApp(CALLER).isEmpty())
    assertEquals("le voci di altre app restano", listOf("old-other"), history.byApp(OTHER).map { it.requestId })
    assertEquals("hook chat/file invocato", listOf(CALLER), forgottenChats.toList())
    val remainingMemories = memory.listAiMemories()
    assertTrue("ricordi dell'app rimossi", remainingMemories.none { it.source.app == CALLER })
    assertTrue("ricordi personali intatti", remainingMemories.any { it.text.contains("Ricordo personale") })
    assertFalse("blocco memoria resettato da forgetApp", memory.isAppBlocked(CALLER))
    assertNotNull("chat normale di PampAI intatta", db.conversations().get(chatId))
    assertEquals(1, db.messages().listByConversation(chatId).size)
  }

  @Test
  fun clearHistoryKeepsConsentsAndMemories() = runBlocking {
    val chatId = seedUserChat()
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    host.setPageConsent(CALLER, AiAssistConsentState.Allowed)
    history.record(sampleEntry("h-caller", CALLER))
    history.record(sampleEntry("h-other", OTHER))
    history.flush()
    memory.remember(AiMemoryProposal("Preferisce l'orario serale"), AiMemorySource.app(CALLER, CALLER_LABEL), confirmed = true)

    blockExecutor = true
    askViaProvider("Domanda in corso durante clear")
    assertTrue(startedLatch.await(5, TimeUnit.SECONDS))
    assertEquals(1, host.inFlight(CALLER))

    coordinator().clearAppHistory(CALLER)
    history.flush()

    assertTrue("cronologia dell'app svuotata", history.byApp(CALLER).isEmpty())
    assertEquals(listOf("h-other"), history.byApp(OTHER).map { it.requestId })
    assertEquals(listOf(CALLER), forgottenChats.toList())
    assertEquals("consenso app intatto", AiAssistConsentState.Allowed, host.consents.appConsent(CALLER))
    assertEquals("consenso pagina intatto", AiAssistConsentState.Allowed, host.consents.pageConsent(CALLER))
    assertEquals("domanda in corso intatta", 1, host.inFlight(CALLER))
    assertTrue("ricordi dell'app intatti", memory.listAiMemories().any { it.source.app == CALLER })
    assertNotNull("chat normale intatta", db.conversations().get(chatId))
  }

  @Test
  fun forgetMemoriesKeepsConsentsAndHistory() = runBlocking {
    val chatId = seedUserChat()
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    history.record(sampleEntry("m-caller", CALLER))
    history.flush()
    memory.remember(AiMemoryProposal("Ricordo proposto dall'app"), AiMemorySource.app(CALLER, CALLER_LABEL), confirmed = true)
    memory.remember(AiMemoryProposal("Ricordo manuale utente"), AiMemorySource.Manual, confirmed = true)

    coordinator().forgetAppMemories(CALLER)

    assertTrue("ricordi dell'app rimossi", memory.listAiMemories().none { it.source.app == CALLER })
    assertTrue("ricordo manuale intatto", memory.listAiMemories().any { it.text == "Ricordo manuale utente" })
    assertEquals("consensi Assist intatti", AiAssistConsentState.Allowed, host.consents.appConsent(CALLER))
    assertEquals("cronologia Dalle app intatta", listOf("m-caller"), history.byApp(CALLER).map { it.requestId })
    assertNotNull("chat normale intatta", db.conversations().get(chatId))
  }

  @Test
  fun revokeSourceKeepsAssistAndHistory() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    history.record(sampleEntry("g-caller", CALLER))
    history.flush()
    val grantId = "grant-weather-1"
    foundation.putGrant(
      SourceGrant(
        id = grantId, app = CALLER, authority = CALLER_AUTH, account = "utente-finto",
        student = null, area = "meteo", year = null, enabled = true,
        generationProof = "proof-1", proofExpiresAt = System.currentTimeMillis() + 60_000L,
      ),
    )
    memory.remember(
      AiMemoryProposal(
        text = "Citta abituale Pisa",
        origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence(id = "ev-1", grant = grantId, app = CALLER, field = "meteo.city")),
      ),
      AiMemorySource.research(CALLER, CALLER_LABEL),
      confirmed = true,
    )
    assertTrue(memory.listAiMemories().any { it.text == "Citta abituale Pisa" })

    coordinator().revokeSourceGrant(grantId)

    val grant = foundation.grant(grantId)
    assertNotNull(grant)
    assertFalse("SourceGrant deve essere revocato", grant!!.enabled)
    assertTrue("ricordi del grant rimossi", memory.listAiMemories().none { it.text == "Citta abituale Pisa" })
    assertEquals("consensi Assist intatti", AiAssistConsentState.Allowed, host.consents.appConsent(CALLER))
    assertEquals("cronologia Dalle app intatta", listOf("g-caller"), history.byApp(CALLER).map { it.requestId })
  }

  @Test
  fun memoryProposalAllowanceNeverExposesPersonalMemory() = runBlocking {
    val sentinel = "SENTINELLA-RICORDO-PERSONALE-4A2"
    memory.remember(AiMemoryProposal("L'utente adora $sentinel"), AiMemorySource.Manual, confirmed = true)
    assertTrue(memory.listAiMemories().any { sentinel in it.text })
    // Accende esplicitamente "Puo' proporre ricordi" per CALLER (D9 / PA-21).
    memory.setAppBlocked(CALLER, false)
    assertFalse(memory.isAppBlocked(CALLER))

    val sink = RecordingSink()
    kit.executor.execute(assistCall(text = "Che tempo fa domani?", tools = AiAssistRequest.ToolsNone), sink)

    assertEquals(1, kit.model.requests.size)
    val sentToModel = kit.model.sent(0)
    assertFalse("D9/PA-21: i ricordi personali non entrano mai nel prompt delle app", sentToModel.contains(sentinel))
  }

  // ── K4 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun suspendedRecordBeforeEnqueueNeverReappears() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    val paused = CountDownLatch(1)
    val resume = CountDownLatch(1)
    val armed = AtomicBoolean(true)
    history.beforeEnqueueHook = { entry ->
      if (entry.requestId == "suspended-before-enqueue" && armed.compareAndSet(true, false)) {
        paused.countDown()
        assertTrue(resume.await(5, TimeUnit.SECONDS))
      }
    }
    try {
      // Un callback di sessione passata entra in record(), viene sospeso PRIMA di queue.trySend.
      val lateThread = Thread {
        history.record(sampleEntry("suspended-before-enqueue", CALLER))
      }
      lateThread.start()
      assertTrue("il callback deve fermarsi prima dell'accodamento", paused.await(5, TimeUnit.SECONDS))

      // Nel frattempo forgetApp revoca e completa il DELETE.
      coordinator().forgetApp(CALLER)
      history.flush()

      // Il callback riparte e accoda nella FIFO: NON deve riapparire.
      resume.countDown()
      lateThread.join(5_000L)
      history.flush()
      assertTrue("una voce sospesa prima di trySend non deve mai riapparire dopo forgetApp", history.byApp(CALLER).isEmpty())
    } finally {
      history.beforeEnqueueHook = null
    }
  }

  @Test
  fun clockBackAfterForgetAllowsReauthorizedEntry() = runBlocking {
    val forgetAt = 10_000_000L
    val customCoordinator = AssistRevocationCoordinator(
      host = { host },
      historyStore = history,
      memoryRepository = memory,
      revokeGrant = { foundation.revoke(it) },
      onForgetChats = { forgottenChats += it },
      clock = { forgetAt },
    )
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    history.record(sampleEntry("before-forget", CALLER).copy(atMillis = forgetAt - 500L))
    history.flush()

    customCoordinator.forgetApp(CALLER)
    history.flush()
    assertTrue(history.byApp(CALLER).isEmpty())

    // L'utente ri-autorizza l'app, ma l'orologio di sistema e' tornato indietro di 2 ore.
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    val twoHoursEarlier = forgetAt - 7_200_000L
    history.record(sampleEntry("after-reauth-clock-back", CALLER).copy(atMillis = twoHoursEarlier))
    history.flush()

    assertEquals(
      "una nuova domanda dopo ri-autorizzazione deve salvarsi anche con orologio indietro",
      listOf("after-reauth-clock-back"),
      history.byApp(CALLER).map { it.requestId },
    )
  }

  @Test
  fun lateRecordAfterEndForgetLoggedInDiagnostics() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    coordinator().forgetApp(CALLER)
    history.flush()

    val secretText = "SEGRETO-UTENTE-DIAGNOSTICA-K4"
    val lateEntry = sampleEntry("late-after-end", CALLER).copy(
      atMillis = System.currentTimeMillis() + 5_000L,
      question = secretText,
      answer = "Risposta segreta $secretText",
    )
    history.record(lateEntry)
    history.flush()

    assertTrue("voce tardiva con consenso revocato deve essere scartata", history.byApp(CALLER).isEmpty())
    val diag = history.diagnostics.value
    assertTrue("lo scarto deve essere tracciato in diagnostics", diag.isNotEmpty())
    assertTrue("diagnostics non deve mai contenere testo utente", diag.none { secretText in it })
  }

  // ── K6 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun forgetAppCompletesEvenIfCallerCancelled() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    memory.remember(AiMemoryProposal("Ricordo da rimuovere"), AiMemorySource.app(CALLER, CALLER_LABEL), confirmed = true)
    memory.setAppBlocked(CALLER, true)

    val deleteEntered = CompletableDeferred<Unit>()
    val releaseDelete = CompletableDeferred<Unit>()
    val realDao = db.assistHistory()
    val blockingDao = object : AssistHistoryDao by realDao {
      override suspend fun deleteByApp(app: String) {
        deleteEntered.complete(Unit)
        releaseDelete.await()
        realDao.deleteByApp(app)
      }
    }
    val customHistory = AssistHistoryStore({ blockingDao }, Dispatchers.IO, {})
    val customCoordinator = AssistRevocationCoordinator(
      host = { host },
      historyStore = customHistory,
      memoryRepository = memory,
      revokeGrant = { foundation.revoke(it) },
      onForgetChats = { forgottenChats += it },
    )

    // Simula viewModelScope cancellato mentre deleteByApp e' sospeso.
    val callerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    callerScope.launch { customCoordinator.forgetApp(CALLER) }
    withTimeout(5_000L) { deleteEntered.await() }
    callerScope.cancel()
    releaseDelete.complete(Unit)

    // Attende completamento della revoca resiliente.
    val deadline = System.currentTimeMillis() + 5_000L
    while ((forgottenChats.isEmpty() || memory.listAiMemories().any { it.source.app == CALLER } || memory.isAppBlocked(CALLER)) &&
      System.currentTimeMillis() < deadline
    ) {
      delay(20)
    }

    assertEquals("hook chat/file deve completare anche se il ViewModel muore", listOf(CALLER), forgottenChats.toList())
    assertTrue("ricordi dell'app rimossi anche se il ViewModel muore", memory.listAiMemories().none { it.source.app == CALLER })
    assertFalse("blocco memoria azzerato anche se il ViewModel muore", memory.isAppBlocked(CALLER))
  }

  @Test
  fun forgetAppContinuesAfterDaoFailureAndReports() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    memory.remember(AiMemoryProposal("Ricordo dell'app con errore DAO"), AiMemorySource.app(CALLER, CALLER_LABEL), confirmed = true)
    memory.setAppBlocked(CALLER, true)

    val realDao = db.assistHistory()
    val failingDao = object : AssistHistoryDao by realDao {
      override suspend fun deleteByApp(app: String) {
        throw SQLiteException("disk full")
      }
    }
    val customHistory = AssistHistoryStore({ failingDao }, Dispatchers.IO, {})
    val customCoordinator = AssistRevocationCoordinator(
      host = { host },
      historyStore = customHistory,
      memoryRepository = memory,
      revokeGrant = { foundation.revoke(it) },
      onForgetChats = { forgottenChats += it },
    )

    var thrown: Throwable? = null
    try {
      customCoordinator.forgetApp(CALLER)
    } catch (t: Throwable) {
      thrown = t
    }
    assertNotNull("l'errore parziale deve essere segnalato al chiamante", thrown)
    assertEquals(AiAssistConsentState.NotAsked, host.consents.appConsent(CALLER))
    assertEquals("hook chat/file eseguito comunque", listOf(CALLER), forgottenChats.toList())
    assertTrue("ricordi rimossi comunque dopo SQLiteException", memory.listAiMemories().none { it.source.app == CALLER })
    assertFalse("blocco memoria resettato comunque dopo SQLiteException", memory.isAppBlocked(CALLER))
  }

  // ── K8 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun revokeSourceCallsForgetOnceViaResearchSources() = runBlocking {
    val authGen = AtomicReference("auth-1")
    val clock = object : ResearchClock {
      override fun wall(): Long = 100_000L
      override fun tick(): Long = 100_000L
    }
    val pkg = "dev.pampa.fluidify.prova"
    val authority = "dev.pampa.fluidify.prova.tools"
    val cache = VerifiedSourceReceiptCache(clock)
    val realFoundation = DurableFoundation(db, cache)
    val connections = ResearchConnections(context, realFoundation)
    val spyMemory = spyk(memory)
    val transport = object : ResearchTransport {
      private val remoteHost = RemoteHost(pkg, authority, "fluidify")
      private val leases = mutableMapOf<String, JsonObject>()
      override suspend fun hosts() = listOf(remoteHost)
      override suspend fun typed(host: RemoteHost) = true
      override suspend fun call(host: RemoteHost, tool: String, args: JsonObject): RemoteResult.Done {
        val now = clock.wall()
        val auth = authGen.get()
        fun proof(lease: String): JsonObject = buildJsonObject {
          put("contract", "aria.source-proof"); put("version", 1); put("authority", authority); put("domain", "fluidify")
          put("account", "utente-k8"); put("incarnation", "inc-1"); put("authorization", auth); put("capability", "cap-1")
          put("lease", lease); put("valid", true); put("checkedAtMillis", now); put("expiresAtMillis", now + 30_000L)
          put("scope", leases[lease] ?: ResearchReadPolicy.scope("history_records", buildJsonObject {
            put("account", "utente-k8"); put("from", "1000"); put("until", "2000")
          }))
        }
        val data = when (tool) {
          "source_capabilities" -> buildJsonObject {
            put("contract", "aria.source-proof"); put("version", 1); put("authority", authority); put("domain", "fluidify")
            put("account", "utente-k8"); put("incarnation", "inc-1"); put("authorization", auth); put("ttlMillis", 30_000L)
            put("capability", "cap-1"); put("readTools", buildJsonArray { add(JsonPrimitive("history_records")) })
          }
          "source_lease" -> {
            val leaseId = "lease-$auth"
            leases[leaseId] = ResearchReadPolicy.scope(args["tool"]!!.jsonPrimitive.content, args["arguments"]!!.jsonObject)
            proof(leaseId)
          }
          "source_validate" -> proof(args["lease"]!!.jsonPrimitive.content)
          else -> error("unexpected tool $tool")
        }
        return RemoteResult.Done(
          "ok", false, emptyList(),
          ToolResultDetails(ToolOutcome.COMPLETED, data = data, coverage = ToolCoverage(false), freshness = ToolFreshness(now, now)),
        )
      }
    }
    val realSources = ResearchSources(transport, realFoundation, cache, clock, connections, spyMemory)
    val hosting = mockk<PampaiAssistHosting> { every { this@mockk.host } returns this@AssistRevocationTest.host }
    // Costruttore @Inject di produzione: passa dal vero ResearchSources.revoke!
    val prodCoordinator = AssistRevocationCoordinator(hosting, history, spyMemory, realSources, mockk<dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository>(relaxed = true))

    val read = ResearchRead(
      SourceSelection(pkg, authority, "fluidify", "utente-k8", null, null, "history_records"),
      "history_records",
      buildJsonObject { put("account", "utente-k8"); put("from", "1000"); put("until", "2000") },
    )
    val grant1 = realSources.connect(read)
    assertTrue("ricevuta valida prima della revoca", cache.valid(grant1, clock.wall()))
    spyMemory.remember(
      AiMemoryProposal(
        text = "Memoria vecchia generazione",
        origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence(id = "ev-old", grant = read.grantId, app = pkg, field = "fluidify.history_records")),
      ),
      AiMemorySource.research(pkg, "Fluidify"),
      confirmed = true,
    )

    prodCoordinator.revokeSourceGrant(read.grantId)

    coVerify(exactly = 1) { spyMemory.forgetFromGrant(read.grantId) }
    assertFalse("cache ricevute invalidata", cache.valid(grant1, clock.wall()))
    assertFalse("grant disabilitato", realFoundation.grant(read.grantId)!!.enabled)
    assertTrue("memoria vecchia generazione rimossa", spyMemory.listAiMemories().none { it.text == "Memoria vecchia generazione" })

    // Riconnette la stessa fonte con nuova generazione: i nuovi ricordi restano intatti.
    authGen.set("auth-2")
    val grant2 = realSources.connect(read, reconnect = true)
    assertTrue(grant2.enabled)
    spyMemory.remember(
      AiMemoryProposal(
        text = "Memoria nuova generazione",
        origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence(id = "ev-new", grant = read.grantId, app = pkg, field = "fluidify.history_records")),
      ),
      AiMemorySource.research(pkg, "Fluidify"),
      confirmed = true,
    )
    assertTrue(spyMemory.listAiMemories().any { it.text == "Memoria nuova generazione" })
  }

  @Test
  fun preForgetSessionDroppedAfterReauth() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    // Sessione S1 avviata PRIMA di "Dimentica l'app": registra la generazione pre-revoca all'avvio.
    history.markSessionStarted("req-pre-forget", CALLER)

    // L'utente dimentica l'app e poi la ri-autorizza PRIMA che S1 consegni la sua voce a record().
    coordinator().forgetApp(CALLER)
    history.flush()
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)

    // S1 (iniziata prima della revoca) consegna tardivamente: deve essere scartata anche se il consenso e' gia' Allowed!
    history.record(sampleEntry("req-pre-forget", CALLER))
    history.flush()
    assertTrue("una sessione iniziata prima di Dimentica non deve riapparire dopo ri-autorizzazione", history.byApp(CALLER).isEmpty())

    // Anche una voce fallita/annullata senza esecuzione avviata (cancellata prima di execute) resta scartata finche' il gate e' attivo.
    history.record(sampleEntry("req-unstarted-cancel", CALLER).copy(outcome = "cancelled", answer = ""))
    history.flush()
    assertTrue("una voce non avviata e annullata non deve sbloccare il gate ne' riapparire", history.byApp(CALLER).isEmpty())

    // Una sessione davvero nuova S2 avviata DOPO la ri-autorizzazione si salva regolarmente (e consuma awaitingReauth).
    history.markSessionStarted("req-post-reauth", CALLER)
    history.record(sampleEntry("req-post-reauth", CALLER))
    history.flush()
    assertEquals(listOf("req-post-reauth"), history.byApp(CALLER).map { it.requestId })

    // Anche DOPO che awaitingReauth e' stato rimosso da S2, una voce pre-revoca scaduta prima di execute
    // (senza markSessionStarted, risposta vuota, esito timeout) NON puo' tornare in cronologia (Sol V2).
    history.record(sampleEntry("req-unstarted-after-gate-cleared", CALLER).copy(outcome = "timeout", answer = ""))
    history.flush()
    assertEquals(
      "una voce non avviata e scaduta non deve riapparire nemmeno dopo il primo salvataggio post-riautorizzazione",
      listOf("req-post-reauth"),
      history.byApp(CALLER).map { it.requestId },
    )

    // Invece una sessione nuova S3 entrata in execute che poi fallisce si salva regolarmente.
    history.markSessionStarted("req-post-failed", CALLER)
    history.record(sampleEntry("req-post-failed", CALLER).copy(outcome = "failed", answer = ""))
    history.flush()
    assertEquals(
      setOf("req-post-reauth", "req-post-failed"),
      history.byApp(CALLER).map { it.requestId }.toSet(),
    )
  }

  @Test
  fun hostErrorInForgetAllowsLaterReauth() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    var failHost = true
    val flakyCoordinator = AssistRevocationCoordinator(
      host = {
        if (failHost) throw IllegalStateException("host temporaneamente indisponibile")
        host
      },
      historyStore = history,
      memoryRepository = memory,
      revokeGrant = { foundation.revoke(it) },
      onForgetChats = { forgottenChats += it },
    )
    try {
      flakyCoordinator.forgetApp(CALLER)
      fail("l'errore host deve propagarsi come RevocationPartialException")
    } catch (e: RevocationPartialException) {
      assertTrue(e.failedSteps.any { it.startsWith("host:") })
    }

    // L'host torna disponibile e l'app viene ri-autorizzata: la cronologia non resta muta (Opus R2).
    failHost = false
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    history.markSessionStarted("req-after-host-recovery", CALLER)
    history.record(sampleEntry("req-after-host-recovery", CALLER))
    history.flush()
    assertEquals(listOf("req-after-host-recovery"), history.byApp(CALLER).map { it.requestId })
  }
}
