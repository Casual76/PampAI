package dev.pampa.pampai.core.assistant.assist

import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolWrapper
import dev.antigravity.fluidengine.ai.tools.DelegatingAiTool
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.TracedTool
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
