package dev.pampa.pampai.core.assistant.assist

import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteCategoryInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteGroup
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.AiToolWrapper
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.DelegatingAiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.runtime.LockscreenPolicy
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.guardLegacySourceRead
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · La tabella degli strumenti delle domande delle altre app (§ C del brief), una prova per riga, sul
 * catalogo vero di PampAI (gli strumenti locali di serie) con due app collegate finte: chi chiede (`meteo_*`) e un'altra
 * (`bus_*`). Ogni riga si controlla all'ingresso (il catalogo della domanda) **e** in `prepareToolExecution`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistToolTableTest {

  private val apps = TwoApps()
  private val catalog get() = apps.holder.catalog.value

  private fun names(tools: String, untrusted: Boolean = false): Set<String> =
    AssistCatalog.registry(catalog, assistCall(tools = tools, untrusted = untrusted).rules).tools.map { it.name }.toSet()

  /** Il secondo controllo, sul catalogo intero: passa solo cio' che la tabella ammette. */
  private fun prepared(tools: String, untrusted: Boolean, name: String): Boolean {
    val guard = AssistToolGuard(assistCall(tools = tools, untrusted = untrusted).rules, catalog.registry)
    return try {
      runBlocking { guard.prepare(ToolCall("c-1", name, JsonObject(emptyMap()))) }
      true
    } catch (e: AssistToolRefused) {
      false
    }
  }

  private val web = AssistToolTable.WebTools
  private val phone get() = apps.localNames - web

  @Test
  fun noneAdmitsNothing() {
    assertTrue(names(AiAssistRequest.ToolsNone).isEmpty())
    (setOf(CALLER_READ, OTHER_READ) + web).forEach { assertFalse(it, prepared(AiAssistRequest.ToolsNone, false, it)) }
  }

  @Test
  fun callerOnlyAdmitsCallerReads() {
    assertEquals(setOf(CALLER_READ), names(AiAssistRequest.ToolsCallerOnly))
    assertTrue(prepared(AiAssistRequest.ToolsCallerOnly, false, CALLER_READ))
    (CALLER_WRITES + OTHER_READ + web + phone).forEach { assertFalse(it, prepared(AiAssistRequest.ToolsCallerOnly, false, it)) }
  }

  @Test
  fun callerAdmitsReadsOtherAppsAndWeb() {
    val admitted = names(AiAssistRequest.ToolsCaller)
    assertTrue(admitted.toString(), admitted.containsAll(setOf(CALLER_READ, OTHER_READ) + web))
    assertTrue("niente scritture: $admitted", admitted.intersect(CALLER_WRITES + OTHER_WRITES).isEmpty())
    assertTrue("niente telefono ne' memoria (PA-21): ${admitted.intersect(phone)}", admitted.intersect(phone).isEmpty())
    (setOf(CALLER_READ, OTHER_READ) + web).forEach { assertTrue(it, prepared(AiAssistRequest.ToolsCaller, false, it)) }
    (CALLER_WRITES + OTHER_WRITES + phone).forEach { assertFalse(it, prepared(AiAssistRequest.ToolsCaller, false, it)) }
  }

  @Test
  fun untrustedAdmitsOnlyCallerReads() {
    listOf(AiAssistRequest.ToolsCaller, AiAssistRequest.ToolsCallerOnly).forEach { tools ->
      assertEquals(tools, setOf(CALLER_READ), names(tools, untrusted = true))
      assertTrue(prepared(tools, true, CALLER_READ))
      (CALLER_WRITES + OTHER_READ + OTHER_WRITES + web + phone).forEach { assertFalse("$tools $it", prepared(tools, true, it)) }
    }
  }

  @Test
  fun unknownToolIsRefused() {
    assertFalse(prepared(AiAssistRequest.ToolsCaller, false, "strumento_inventato"))
  }

  @Test
  fun writesAreNeverReads() {
    val byName = catalog.registry.tools.associateBy { it.name }
    (CALLER_WRITES + OTHER_WRITES).forEach { assertFalse(it, AssistToolTable.isRead(byName.getValue(it))) }
    assertTrue(AssistToolTable.isRead(byName.getValue(CALLER_READ)))
  }

  @Test
  fun catalogWrapsAdmittedRawTools() {
    val registry = AssistCatalog.registry(catalog, assistCall(tools = AiAssistRequest.ToolsCallerOnly).rules)
    val tool = registry.tools.single()
    assertTrue("ogni strumento della domanda passa da TracedTool: ${tool::class}", tool is TracedTool)
    // L'involucro dice cosa avvolge, fino al RemoteTool grezzo dell'app che chiede (catena di AiToolWrapper).
    var inner: AiTool<*> = tool
    var depth = 0
    while (inner is AiToolWrapper && depth++ < 8) inner = inner.wrapped
    assertTrue("in fondo c'e' il RemoteTool: ${inner::class}", inner is RemoteTool<*>)
    assertSame(apps.callerSet.tools.first { it.name == CALLER_READ }, inner)
  }

  @Test
  fun tracedToolDelegatesForReal() = runBlocking {
    val raw = apps.callerSet.tools.first { it.name == "meteo_invia" }
    val traced = TracedTool(raw, app = "Meteo di prova")
    assertTrue(traced is DelegatingAiTool<*>)
    assertTrue(traced is AiToolWrapper)
    assertSame(raw, (traced as AiToolWrapper).wrapped)
    assertEquals(raw.needsConfirmation, traced.needsConfirmation)
    // describe va all'ospite vero, non a un ripiego dell'involucro.
    val ctx = ExecutorKitContext.context()
    traced.describe(JsonObject(emptyMap()), ctx)
    assertEquals(listOf("invia"), apps.callerBridge.described)
    // run a tre argomenti: l'identita' dell'operazione arriva all'ospite intatta.
    val read = TracedTool(apps.callerSet.tools.first { it.name == CALLER_READ })
    read.run(JsonObject(emptyMap()), ctx, ToolExecution("op-prova-7"))
    assertEquals("leggi" to "op-prova-7", apps.callerBridge.runs.last())
    // run a due argomenti: delega anche lui (una lettura parte con un'identita' nuova).
    read.run(JsonObject(emptyMap()), ctx)
    assertEquals(2, apps.callerBridge.runs.size)
  }

  @Test
  fun guardKeepsSameRegistryForTurn() = runBlocking {
    val call = assistCall(tools = AiAssistRequest.ToolsCaller)
    val registry: ToolRegistry<PampaiToolContext> = AssistCatalog.registry(catalog, call.rules)
    val guard = AssistToolGuard(call.rules, registry)
    val execution = guard.prepare(ToolCall("c-9", OTHER_READ, JsonObject(emptyMap())))
    assertTrue(execution.operationId.isNotBlank())
    try {
      guard.prepare(ToolCall("c-10", "meteo_salva", JsonObject(emptyMap())))
      fail("una scrittura non passa nemmeno in prepareToolExecution")
    } catch (e: AssistToolRefused) {
      assertFalse("nessun testo dell'utente nel rifiuto", e.message.orEmpty().contains("Pisa"))
    }
  }

  // ---- F12.pampai.4a1 · giro 1 di correzioni (C7, C8) ----

  private fun groupInfo(id: String, parent: String? = null, action: Boolean = false) =
    RemoteGroupInfo(id, id, "gruppo $id", "meteo", parent, loadsWithCategory = true, action = action)

  private fun toolInfo(name: String, group: String, action: Boolean = false, confirm: Boolean = false, long: Boolean = false) =
    RemoteToolInfo(name, group, "strumento $name", Schema.obj(emptyMap()), needsConfirmation = confirm, longRunning = long, action = action)

  private fun callerCatalog(groups: List<RemoteGroupInfo>, tools: List<RemoteToolInfo>) = RemoteCatalog(
    protocol = 2, authority = CALLER_AUTH, packageName = CALLER, appId = CALLER, domain = "meteo", appLabel = "Meteo di prova",
    appVersion = "1.0", hint = "prova", vocabulary = emptyList(), categories = listOf(RemoteCategoryInfo("meteo", "Meteo", "prova")),
    groups = groups, tools = tools,
  )

  /** Uno strumento remoto dell'app che chiede, costruito a mano (anche con un gruppo che il catalogo non ha). */
  private fun loose(groups: List<RemoteGroupInfo>, group: String): RemoteTool<PampaiToolContext> {
    val info = toolInfo("leggi_tutto", group)
    val catalog = callerCatalog(groups, listOf(info))
    val mounted = RemoteGroup(id = "meteo_$group", statusKey = group, hint = "", category = null, loadsWithCategory = false, remoteId = group)
    return RemoteTool(FakeBridge(), catalog, info, mounted, ContextHost())
  }

  /** Lo stesso strumento, sotto [layers] involucri. */
  private fun wrapped(tool: AiTool<PampaiToolContext>, layers: Int): AiTool<PampaiToolContext> =
    (1..layers).fold(tool) { inner, _ -> object : DelegatingAiTool<PampaiToolContext>(inner) {} }

  /** Le letture e le scritture di un'app con i gruppi a piu' livelli: un ramo di lettura e uno sotto un gruppo d'azione. */
  private fun nestedHolder(): RegistryHolder {
    val catalog = callerCatalog(
      groups = listOf(groupInfo("base"), groupInfo("azioni", action = true), groupInfo("invio", parent = "azioni"), groupInfo("dettagli", parent = "base")),
      tools = listOf(
        toolInfo("leggi", "base"), toolInfo("leggi_dettagli", "dettagli"), toolInfo("manda_dati", "invio"),
        toolInfo("esporta", "base", action = true), toolInfo("invia_mail", "base", confirm = true), toolInfo("apri_url", "base", confirm = true, action = true),
      ),
    )
    val set = RemoteToolSet.of(FakeBridge(), catalog, ContextHost())
    return RegistryHolder(PampaiVariant.Release).apply { setRemote(listOf(set, apps.otherSet)) }
  }

  @Test
  fun actionParentBlocksChildGroup() {
    val holder = nestedHolder()
    val refused = setOf("meteo_manda_dati", "meteo_esporta", "meteo_invia_mail", "meteo_apri_url")
    val combos = listOf(AiAssistRequest.ToolsCaller to false, AiAssistRequest.ToolsCallerOnly to false, AiAssistRequest.ToolsCaller to true, AiAssistRequest.ToolsCallerOnly to true)
    combos.forEach { (tools, untrusted) ->
      val rules = assistCall(tools = tools, untrusted = untrusted).rules
      val admitted = AssistCatalog.registry(holder.catalog.value, rules).tools.map { it.name }.toSet()
      assertTrue("$tools/$untrusted: $admitted", admitted.containsAll(setOf("meteo_leggi", "meteo_leggi_dettagli")))
      assertTrue("$tools/$untrusted: ${admitted.intersect(refused)}", admitted.intersect(refused).isEmpty())
      val guard = AssistToolGuard(rules, holder.catalog.value.registry)
      refused.forEach { name ->
        try {
          runBlocking { guard.prepare(ToolCall("c-1", name, JsonObject(emptyMap()))) }
          fail("$name passa in prepareToolExecution ($tools/$untrusted)")
        } catch (e: AssistToolRefused) {
          // atteso
        }
      }
    }
  }

  @Test
  fun unknownGroupIsRefused() {
    assertTrue("il caso buono e' una lettura", AssistToolTable.isRead(loose(listOf(groupInfo("base")), "base")))
    assertFalse("gruppo che il catalogo non ha", AssistToolTable.isRead(loose(listOf(groupInfo("base")), "fantasma")))
    assertFalse("gruppo vuoto", AssistToolTable.isRead(loose(listOf(groupInfo("base")), "")))
    assertFalse("padre sconosciuto", AssistToolTable.isRead(loose(listOf(groupInfo("figlio", parent = "assente")), "figlio")))
    val rules = assistCall(tools = AiAssistRequest.ToolsCallerOnly).rules
    assertFalse(AssistToolTable.admits(rules, loose(listOf(groupInfo("base")), "fantasma")))
  }

  @Test
  fun cyclicGroupIsRefused() {
    val cycle = listOf(groupInfo("a", parent = "b"), groupInfo("b", parent = "a"))
    assertFalse(AssistToolTable.isRead(loose(cycle, "a")))
    assertFalse(AssistToolTable.isRead(loose(listOf(groupInfo("solo", parent = "solo")), "solo")))
  }

  @Test
  fun deepWrapperChainIsRefused() {
    val read = apps.callerSet.tools.first { it.name == CALLER_READ }
    assertTrue("tre involucri si attraversano", AssistToolTable.isRead(wrapped(read, 3)))
    assertTrue("otto involucri si attraversano", AssistToolTable.isRead(wrapped(read, 8)))
    assertFalse("oltre il limite: no", AssistToolTable.isRead(wrapped(read, 9)))
    val rules = assistCall(tools = AiAssistRequest.ToolsCallerOnly).rules
    assertFalse(AssistToolTable.admits(rules, wrapped(read, 12)))
  }

  @Test
  fun cyclicWrapperChainIsRefused() {
    val read = apps.callerSet.tools.first { it.name == CALLER_READ }
    val loop = object : AiTool<PampaiToolContext> by read, AiToolWrapper {
      override val wrapped: AiTool<*> get() = this
    }
    assertFalse(AssistToolTable.isRead(loop))
    assertFalse(AssistToolTable.admits(assistCall(tools = AiAssistRequest.ToolsCallerOnly).rules, loop))
  }

  /** Uno strumento locale finto che ricorda cosa gli arriva. */
  private class Recorder(override val name: String, override val group: AiToolGroup = PampaiGroup.ARIA) : AiTool<PampaiToolContext> {
    override val description = "strumento di prova"
    override val parameters = Schema.obj(mapOf("flusso" to Schema.str("quale"), "livello" to Schema.str("quanto")))
    val calls = CopyOnWriteArrayList<String>()

    override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
      calls += "describe"
      return ConfirmationText("Titolo di $name")
    }

    override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
      calls += "run2"
      return ToolOutput("fatto")
    }

    override suspend fun run(args: JsonObject, ctx: PampaiToolContext, execution: ToolExecution): ToolOutput {
      calls += "run3:${execution.operationId}"
      return ToolOutput("fatto")
    }
  }

  @Test
  fun legacyGuardIsWrapper() = runBlocking {
    val ctx = ExecutorKitContext.context()
    val inner = Recorder("musica_coda")
    val guarded = guardLegacySourceRead(inner)
    assertTrue("${guarded::class}", guarded is AiToolWrapper)
    assertSame(inner, (guarded as AiToolWrapper).wrapped)
    assertEquals(inner.name, guarded.name)
    assertEquals("Titolo di musica_coda", guarded.describe(JsonObject(emptyMap()), ctx)?.title)
    val two = guarded.run(JsonObject(emptyMap()), ctx)
    val three = guarded.run(JsonObject(emptyMap()), ctx, ToolExecution("op-legacy"))
    listOf(two, three).forEach { assertEquals("UNSCOPED_LEGACY_SOURCE_READ", it.result?.error?.code) }
    assertEquals("il rifiuto legacy resta: niente run", listOf("describe"), inner.calls)
    val other = Recorder("calcola")
    assertSame("gli altri non si avvolgono", other, guardLegacySourceRead(other))
  }

  @Test
  fun lockedVolumeIsWrapper() = runBlocking {
    val ctx = ExecutorKitContext.context()
    val inner = Recorder("volume", PampaiGroup.SISTEMA)
    val locked = LockscreenPolicy.LockedVolume(inner)
    assertTrue("${locked::class}", (locked as AiTool<*>) is AiToolWrapper)
    assertSame(inner, (locked as AiToolWrapper).wrapped)
    assertFalse("lo schema da bloccato non ha il flusso", locked.spec.toString().contains("flusso"))
    assertEquals("Titolo di volume", locked.describe(JsonObject(emptyMap()), ctx)?.title)
    val ring = JsonObject(mapOf("flusso" to JsonPrimitive("suoneria")))
    assertTrue(locked.run(ring, ctx).text.startsWith("errore"))
    assertTrue(locked.run(ring, ctx, ToolExecution("op-vol-1")).text.startsWith("errore"))
    val media = JsonObject(mapOf("flusso" to JsonPrimitive("media"), "livello" to JsonPrimitive("40")))
    locked.run(media, ctx)
    locked.run(media, ctx, ToolExecution("op-vol-2"))
    assertEquals(listOf("describe", "run2", "run3:op-vol-2"), inner.calls)
  }
}

/** Un contesto degli strumenti qualunque, per chiamare un involucro a mano. */
internal object ExecutorKitContext {
  fun context(): PampaiToolContext {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, dev.pampa.pampai.core.assistant.db.PampaiDatabase::class.java).build()
    val harness = dev.pampa.pampai.core.assistant.memory.EngineHarness(context, db, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO))
    return harness.toolContext(conversationId = -1L)
  }
}
