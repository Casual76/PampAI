package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
}
