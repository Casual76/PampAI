package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistOrigin
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · Domande in sottofondo (`AiAssistOrigin.Background`, P-16):
 * - senza consenso `Allowed` vengono rifiutate subito (`consent_required` / `not_authorized`) senza finestre ne' chiamate;
 * - con consenso `Allowed` passano dallo stesso `RuntimeBudgetCoordinator` (compreso il blocco al 100%), salvano
 *   `origin = background` in `assist_history` e `callerApp` in `usage_events`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistBackgroundOriginTest {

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
  private lateinit var server: TinyHttpServer
  private val calls = AtomicInteger()
  private lateinit var coordinator: RuntimeBudgetCoordinator
  private lateinit var spendCap: SpendCapCoordinator
  private lateinit var history: AssistHistoryStore
  private lateinit var host: AiAssistHost
  private lateinit var provider: Gate

  @Before fun setup() {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    server = TinyHttpServer()
    calls.set(0)
    server.handle("/chat/completions") { _, r ->
      calls.incrementAndGet()
      r.begin(200, mapOf("Content-Type" to "text/event-stream"))
      r.write(
        "data: {\"choices\":[{\"delta\":{\"content\":\"Riepilogo mattutino: sole su Pisa.\"},\"finish_reason\":null}]}\n\n" +
          "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":8,\"completion_tokens\":6,\"total_tokens\":14}}\n\n" +
          "data: [DONE]\n\n",
      )
    }
    val fakeProvider = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova") {
      override val id = ProviderId.GROQ
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
    }
    val ready = ReadyProvider(fakeProvider, "modello-bg", "modello-bg", "modello-bg")
    coordinator = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    spendCap = SpendCapCoordinator(PampaiSettingsStore(context), coordinator, { db.durable() })
    val kit = ExecutorKit(context, db, scope, providers = { listOf(ready) }, budgets = coordinator)
    history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    val data = MutableStateFlow<DataStartupState>(DataStartupState.Ready)
    val enabled = MutableStateFlow<Boolean?>(true)
    host = PampaiAssistHosting.build(context, kit.executor, history, AssistReadiness(data, enabled)::state, devBuild = true)
    Gate.current = host
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.bg"
      name = Gate::class.java.name
      packageName = context.packageName
      exported = true
    }
    provider = Robolectric.buildContentProvider(Gate::class.java).create(info).get()
  }

  @After fun tearDown() {
    runBlocking { runCatching { spendCap.setDailyRequestCap(null) } }
    host.cancelAll()
    Gate.current = null
    scope.cancel()
    server.close()
    db.close()
  }

  private fun call(method: String, json: String): JsonObject {
    val out = provider.call(method, null, Bundle().apply { putString(Wire.KEY_JSON, json) })
    return Json.parseToJsonElement(out.getString(Wire.KEY_JSON)!!).jsonObject
  }

  private fun askBackground(text: String): JsonObject = call(
    Wire.METHOD_ASK,
    """{"protocol":3,"task":{"kind":"answer","text":"$text"},"tools":"none","lang":"it","origin":"background","timeoutMillis":20000}""",
  )

  private fun events(requestId: String): List<JsonObject> {
    val seen = ArrayList<JsonObject>()
    val deadline = System.currentTimeMillis() + 20_000
    var after = 0L
    while (System.currentTimeMillis() < deadline) {
      val poll = call(Wire.METHOD_POLL, """{"requestId":"$requestId","after":$after}""")
      val batch = (poll["events"] as JsonArray).map { it.jsonObject }
      seen += batch
      batch.lastOrNull()?.get("seq")?.jsonPrimitive?.content?.toLong()?.let { after = it }
      if (poll["finished"]?.jsonPrimitive?.content == "true") return seen
      Thread.sleep(20)
    }
    error("la domanda in sottofondo non e' finita: $seen")
  }

  @Test
  fun backgroundNeedsExistingConsent() {
    // NotAsked -> consent_required, zero chiamate al modello.
    val notAsked = askBackground("Riepilogo meteo del mattino")
    assertEquals(AiAssistError.ConsentRequired, notAsked["error"]?.jsonPrimitive?.content)
    assertEquals(0, calls.get())

    // Denied -> not_authorized, zero chiamate al modello.
    host.setAppConsent(CALLER, AiAssistConsentState.Denied)
    val denied = askBackground("Riepilogo meteo del mattino")
    assertEquals(AiAssistError.NotAuthorized, denied["error"]?.jsonPrimitive?.content)
    assertEquals(0, calls.get())
  }

  @Test
  fun backgroundAllowedRespectsCapAndMarksOrigin() = runBlocking {
    host.setAppConsent(CALLER, AiAssistConsentState.Allowed)
    spendCap.setDailyRequestCap(1)

    // Prima domanda in sottofondo: riesce, salva origin = background e callerApp nei consumi.
    val first = askBackground("Riepilogo meteo del mattino")
    assertNull(first.toString(), first["error"])
    val req1 = first["requestId"]!!.jsonPrimitive.content
    val ev1 = events(req1)
    assertEquals(Wire.TYPE_DONE, ev1.last()["type"]?.jsonPrimitive?.content)
    assertEquals(1, calls.get())

    val deadline = System.currentTimeMillis() + 5_000
    while (history.all().isEmpty() && System.currentTimeMillis() < deadline) {
      history.flush()
      delay(20)
    }
    val saved = history.all().single()
    assertEquals(AiAssistOrigin.Background, saved.origin)
    assertEquals(CALLER, saved.app)

    val usageRepo = UsageRepository(db.usageEvents())
    var usageRows = usageRepo.observeSince(0L).first()
    val usageDeadline = System.currentTimeMillis() + 3_000
    while (usageRows.isEmpty() && System.currentTimeMillis() < usageDeadline) {
      delay(20)
      usageRows = usageRepo.observeSince(0L).first()
    }
    assertEquals(1, usageRows.size)
    assertEquals(CALLER, usageRows.single().callerApp)

    // Seconda domanda in sottofondo: fermata al 100% del tetto PRIMA della rete con limit_reached.
    val second = askBackground("Secondo riepilogo")
    assertNull(second.toString(), second["error"])
    val ev2 = events(second["requestId"]!!.jsonPrimitive.content)
    val failed = ev2.last()
    assertEquals("failed", failed["type"]?.jsonPrimitive?.content)
    assertEquals(AiAssistError.LimitReached, failed["code"]?.jsonPrimitive?.content)
    assertEquals("zero chiamate HTTP al 100% del tetto", 1, calls.get())
  }
}
