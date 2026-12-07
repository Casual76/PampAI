package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.BridgeNegotiation
import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteCategoryInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.pampa.pampai.core.assistant.bridge.AssistCallerReadBridgeCalls
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.bridge.prepareHost
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · C3: le fonti protette (ClasseViva Expressive e Fluidify) montate col vero `prepareHost` di PampAI.
 * - ClasseViva che chiede **sui propri dati** legge davvero attraverso il ponte (un canale di sola lettura, senza il
 *   contesto del turno della chat): niente `TURN_READ_CONTEXT_REQUIRED`; le scritture (una nota, `apri`, e una con un
 *   nome nuovo marcata `action` nel catalogo grezzo) non entrano mai, nemmeno in `prepareToolExecution`.
 * - Un'altra app (Fluid Weather) non vede ne' usa mai gli strumenti di ClasseViva o di Fluidify.
 * - La chat di PampAI resta com'era: senza il contesto del turno le letture delle fonti si fermano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistSourcesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @After fun close() {
    scope.cancel()
    db.close()
  }

  private fun info(name: String, group: String, action: Boolean = false) =
    RemoteToolInfo(name, group, "strumento $name", Schema.obj(emptyMap()), needsConfirmation = false, longRunning = false, action = action)

  private fun catalog(packageName: String, authority: String, domain: String, label: String, group: String, tools: List<RemoteToolInfo>) = RemoteCatalog(
    protocol = 2, authority = authority, packageName = packageName, appId = packageName, domain = domain, appLabel = label,
    appVersion = "1.0", hint = "prova", vocabulary = emptyList(), categories = listOf(RemoteCategoryInfo(domain, label, "prova")),
    groups = listOf(RemoteGroupInfo(group, group, "le letture", domain, null, loadsWithCategory = true, action = false)),
    tools = tools,
  )

  /** ClasseViva: una lettura, una scrittura nota (`apri`) e una scrittura con un nome che le regole delle fonti non conoscono. */
  private val cvRaw = catalog(CV, CV_AUTH, "cv", "ClasseViva", "scuola",
    listOf(info("voti", "scuola"), info("apri", "scuola"), info("segna_tutto_letto", "scuola", action = true)))
  private val fluidifyRaw = catalog(FLUIDIFY, FLUIDIFY_AUTH, "fluidify", "Fluidify", "musica", listOf(info("libreria_cerca", "musica")))

  private val apps = TwoApps()
  private val cvBridge = FakeBridge("voti di prova")
  private val fluidifyBridge = FakeBridge("brani di prova")
  private val cv = prepareHost(CV, "ClasseViva", RemoteAvailability.INSTALLED_OK, cvRaw, BridgeNegotiation(), cvBridge, ContextHost(), PampaiVariant.Release)
  private val fluidify = prepareHost(FLUIDIFY, "Fluidify", RemoteAvailability.INSTALLED_OK, fluidifyRaw, BridgeNegotiation(), fluidifyBridge, ContextHost(), PampaiVariant.Release)
  private val holder = RegistryHolder(PampaiVariant.Release).apply {
    setRemote(listOfNotNull(cv.mounted, fluidify.mounted, apps.callerSet), listOfNotNull(cv.assistCaller, fluidify.assistCaller))
  }

  private fun cvCall(tools: String, untrusted: Boolean) =
    assistCall(text = "Che voti ho in matematica?", tools = tools, untrusted = untrusted, caller = CV, callerLabel = "ClasseViva", authority = CV_AUTH)

  private val combos = listOf(
    AiAssistRequest.ToolsCaller to false, AiAssistRequest.ToolsCallerOnly to false,
    AiAssistRequest.ToolsCaller to true, AiAssistRequest.ToolsCallerOnly to true,
  )

  /**
   * `prepareToolExecution` per [name]: di serie sul registro **della domanda** (come in produzione); con [chat] vero sul
   * registro della chat, cioe' anche per un nome che il modello conosce da li'.
   */
  private fun refusedInPrepare(rules: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistToolRules, name: String, chat: Boolean = false): Boolean = try {
    val registry = if (chat) holder.catalog.value.registry else AssistCatalog.registry(holder.catalog.value, rules)
    runBlocking { AssistToolGuard(rules, registry).prepare(ToolCall("c-1", name, JsonObject(emptyMap()))) }
    false
  } catch (e: AssistToolRefused) {
    true
  }

  @Test
  fun classeVivaReadsItsOwnVotes() = runBlocking {
    combos.forEachIndexed { index, (tools, untrusted) ->
      val kit = ExecutorKit(context, db, scope, catalog = { holder.catalog.value })
      kit.model.stream = FakeModel.callThenAnswer("cv_voti", "Hai 8 in matematica.")
      val sink = RecordingSink()
      kit.executor.execute(cvCall(tools, untrusted), sink)
      assertEquals("$tools/$untrusted", "Hai 8 in matematica.", sink.text)
      assertEquals("$tools/$untrusted: la lettura passa davvero dal ponte", index + 1, cvBridge.runs.count { it.first == "voti" })
      val sent = kit.model.sent(1)
      assertTrue("$tools/$untrusted: $sent", sent.contains("voti di prova (voti)"))
      assertFalse("$tools/$untrusted", sent.contains("TURN_READ_CONTEXT_REQUIRED"))
    }
    assertTrue("nessuna scrittura parte", cvBridge.runs.none { it.first != "voti" })
  }

  @Test
  fun classeVivaWritesNeverAdmitted() {
    combos.forEach { (tools, untrusted) ->
      val rules = cvCall(tools, untrusted).rules
      val admitted = AssistCatalog.registry(holder.catalog.value, rules).tools.map { it.name }.toSet()
      assertTrue("$tools/$untrusted: $admitted", "cv_voti" in admitted)
      assertFalse("$tools/$untrusted: $admitted", "cv_apri" in admitted)
      assertFalse("$tools/$untrusted: $admitted", "cv_segna_tutto_letto" in admitted)
      assertTrue(refusedInPrepare(rules, "cv_apri"))
      assertTrue(refusedInPrepare(rules, "cv_segna_tutto_letto"))
      assertFalse(refusedInPrepare(rules, "cv_voti"))
      // Anche dal registro della chat: la scrittura nota non passa la tabella. (La scrittura col nome nuovo li' ha i
      // segni abbassati dalle regole della chat, che restano com'erano: non e' nel catalogo della domanda, e il suo ponte
      // senza il turno della chat non parte comunque.)
      assertTrue(refusedInPrepare(rules, "cv_apri", chat = true))
    }
  }

  @Test
  fun assistSetKeepsRawWriteFlags() {
    assertNotNull("il set dell'assistenza c'e'", cv.assistCaller)
    val assist = cv.assistCaller!!
    val chat = cv.mounted!!
    // Le regole delle fonti abbassano `action` di un nome che non conoscono; il set dell'assistenza tiene il grezzo.
    assertFalse("la chat resta com'era", chat.tools.first { it.name == "cv_segna_tutto_letto" }.isAction)
    assertTrue("il grezzo non si abbassa", assist.tools.first { it.name == "cv_segna_tutto_letto" }.isAction)
    assertTrue(assist.tools.first { it.name == "cv_apri" }.isAction)
    assertTrue(SourceBridgePolicy.protectedSource(assist.catalog))
  }

  @Test
  fun assistBridgeRefusesWrites() = runBlocking {
    val gated = SourceBridgePolicy.catalog(cvRaw, BridgeNegotiation())
    val raw = FakeBridge("voti di prova")
    val bridge = AssistCallerReadBridgeCalls(raw, gated, cvRaw)
    fun failed(result: RemoteResult) = (result as? RemoteResult.Done)?.result?.error != null
    assertTrue(failed(bridge.run(CV_AUTH, "apri", JsonObject(emptyMap()), false, "r-1", "it")))
    assertTrue(failed(bridge.run(CV_AUTH, "segna_tutto_letto", JsonObject(emptyMap()), false, "r-2", "it")))
    assertTrue("mai una chiamata confermata", failed(bridge.run(CV_AUTH, "voti", JsonObject(emptyMap()), true, "r-3", "it")))
    assertTrue("un nome che il catalogo non ha", failed(bridge.run(CV_AUTH, "inventato", JsonObject(emptyMap()), false, "r-4", "it")))
    assertTrue("un'altra autorita'", failed(bridge.run(FLUIDIFY_AUTH, "voti", JsonObject(emptyMap()), false, "r-5", "it")))
    assertNull("niente descrizioni di scritture", bridge.describe(CV_AUTH, "apri", JsonObject(emptyMap()), "it"))
    assertTrue("nessuna di queste arriva all'app", raw.runs.isEmpty())
    assertFalse(failed(bridge.run(CV_AUTH, "voti", JsonObject(emptyMap()), false, "r-6", "it")))
    assertEquals(listOf("voti" to "r-6"), raw.runs.toList())
  }

  @Test
  fun otherAppsNeverSeeSources() {
    listOf(false, true).forEach { untrusted ->
      val rules = assistCall(tools = AiAssistRequest.ToolsCaller, untrusted = untrusted).rules
      val admitted = AssistCatalog.registry(holder.catalog.value, rules).tools.map { it.name }
      assertTrue("$untrusted: $admitted", admitted.none { it.startsWith("cv_") || it.startsWith("fluidify_") })
      assertTrue("$untrusted: $admitted", CALLER_READ in admitted)
      listOf("cv_voti", "fluidify_libreria_cerca").forEach {
        assertTrue("$untrusted $it", refusedInPrepare(rules, it))
        assertTrue("$untrusted $it (registro della chat)", refusedInPrepare(rules, it, chat = true))
      }
    }
  }

  @Test
  fun chatSourceBridgeUnchanged() = runBlocking {
    val ctx = ExecutorKitContext.context()
    val output = cv.mounted!!.tools.first { it.name == "cv_voti" }.run(JsonObject(emptyMap()), ctx)
    assertEquals("la chat senza il turno si ferma come prima", "TURN_READ_CONTEXT_REQUIRED", output.result?.error?.code)
    assertTrue(cvBridge.runs.isEmpty())
  }

  /** C3: Fluidify con negoziazione tipizzata puo' scoprire l'account con `capabilities` e leggere con account coincidente; `cancel` pubblico e' chiuso. */
  @Test
  fun fluidifyCapabilitiesAndTypedRead() = runBlocking {
    val cancelled = CopyOnWriteArrayList<Pair<String, String>>()
    val runs = CopyOnWriteArrayList<String>()
    val proof = ToolResultDetails(
      outcome = ToolOutcome.COMPLETED,
      data = JsonObject(mapOf("source" to JsonPrimitive("spotify"), "account" to JsonPrimitive("acc-1"))),
      sources = listOf(ToolSourceRef(id = "spotify", account = "acc-1")),
    )
    val calls = object : BridgeCalls {
      override suspend fun describe(authority: String, name: String, args: JsonObject, language: String) = null
      override suspend fun status(authority: String, jobId: String) = RemoteResult.Error("none")
      override suspend fun cancel(authority: String, jobId: String) { cancelled += authority to jobId }
      override fun readPart(part: RemotePart): ByteArray? = null
      override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult {
        runs += name
        return when (name) {
          "capabilities" -> RemoteResult.Done("ok", false, emptyList(), proof)
          else -> RemoteResult.Done("brani ($name)", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED))
        }
      }
    }
    val raw = catalog(FLUIDIFY, FLUIDIFY_AUTH, "fluidify", "Fluidify", "musica", listOf(info("capabilities", "musica"), info("history_recent", "musica")))
    val typed = BridgeNegotiation(protocol = 2, capabilities = setOf(BridgeProtocol.CAP_TYPED_RESULTS))
    val gated = SourceBridgePolicy.catalog(raw, typed)
    val bridge = AssistCallerReadBridgeCalls(calls, gated, raw)
    val cap = bridge.run(FLUIDIFY_AUTH, "capabilities", JsonObject(emptyMap()), false, "r-1", "it") as RemoteResult.Done
    assertEquals(ToolOutcome.COMPLETED, cap.result?.outcome)
    assertNull(cap.result?.error)
    val ok = bridge.run(FLUIDIFY_AUTH, "history_recent", JsonObject(mapOf("account" to JsonPrimitive("acc-1"))), false, "r-2", "it") as RemoteResult.Done
    assertEquals("brani (history_recent)", ok.text)
    val wrong = bridge.run(FLUIDIFY_AUTH, "history_recent", JsonObject(mapOf("account" to JsonPrimitive("altro"))), false, "r-3", "it") as RemoteResult.Done
    assertEquals("account_mismatch", wrong.result?.error?.code)
    bridge.cancel(FLUIDIFY_AUTH, "job-estraneo")
    assertTrue("cancel pubblico non passa al delegato", cancelled.isEmpty())
  }

  /** C3 / Promessa 3: anche un'app ordinaria montata da `prepareHost` intercetta e chiude un job inatteso nella stessa coroutine. */
  @Test
  fun ordinaryAppJobStoppedInCaller() = runBlocking {
    val cancelled = CopyOnWriteArrayList<Pair<String, String>>()
    val calls = object : BridgeCalls {
      override suspend fun describe(authority: String, name: String, args: JsonObject, language: String) = null
      override suspend fun status(authority: String, jobId: String) = RemoteResult.Error("none")
      override suspend fun cancel(authority: String, jobId: String) { cancelled += authority to jobId }
      override fun readPart(part: RemotePart): ByteArray? = null
      override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult =
        RemoteResult.Job("job-inatteso")
    }
    val weatherRaw = catalog(CALLER, CALLER_AUTH, "meteo", "Meteo", "meteo", listOf(info("leggi", "meteo")))
    val prepared = prepareHost(CALLER, "Meteo", RemoteAvailability.INSTALLED_OK, weatherRaw, BridgeNegotiation(), calls, ContextHost(), PampaiVariant.Release)
    assertNotNull("anche le app ordinarie hanno il set assistCaller", prepared.assistCaller)
    val out = prepared.assistCaller!!.tools.single().run(JsonObject(emptyMap()), ExecutorKitContext.context())
    assertEquals("ASSIST_READ_ONLY", out.result?.error?.code)
    assertEquals(listOf(CALLER_AUTH to "job-inatteso"), cancelled.toList())
  }

  private companion object {
    const val CV = "dev.antigravity.classevivaexpressive"
    const val CV_AUTH = "dev.antigravity.classevivaexpressive.ai.tools"
    const val FLUIDIFY = "dev.pampa.fluidify"
    const val FLUIDIFY_AUTH = "dev.pampa.fluidify.ai.tools"
  }
}
