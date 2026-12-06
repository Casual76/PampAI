package dev.pampa.pampai.core.assistant.bridge

import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.BridgeNegotiation
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteCategoryInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import java.util.Collections
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PA-24 (risposta D7 = B) · Nella PampAI di prova le scritture verso le app vere sono spente: non si offrono al modello (il
 * set montato da `RemoteCatalogs` e' senza di loro) e, chiamate lo stesso, non partono (le chiamate del set montato passano
 * dalla guardia, con l'errore «spento nella PampAI di prova»). Le letture restano; le app `.debug`/`.dev` e la galleria
 * dell'engine restano intere; la PampAI vera non cambia. Rosse sul codice di prima (il set si montava sempre intero).
 */
class ProvaWritesTest {

  /** Il ponte finto: registra cosa parte davvero verso l'app. */
  private class Recorder : BridgeCalls {
    val runs = Collections.synchronizedList(mutableListOf<String>())
    override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? = "Conferma" to name
    override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult {
      runs += name
      return RemoteResult.Done("fatto: $name", false, emptyList())
    }
    override suspend fun status(authority: String, jobId: String): RemoteResult = RemoteResult.Error("nessun lavoro")
    override suspend fun cancel(authority: String, jobId: String) = Unit
    override fun readPart(part: RemotePart): ByteArray? = null
  }

  private val host = object : RemoteToolHost<Unit> {
    override suspend fun confirm(ctx: Unit, toolName: String, text: ConfirmationText): ToolOutput? = null
  }

  private val test = PampaiVariant(testBuild = true)

  private fun tool(name: String, group: String = "tempo", action: Boolean = false, confirm: Boolean = false, longRunning: Boolean = false) =
    RemoteToolInfo(name, group, "strumento $name", Schema.obj(emptyMap()), needsConfirmation = confirm, longRunning = longRunning, action = action)

  /** Un'app collegata con una lettura e quattro modi di scrivere (azione, conferma, gruppo d'azione, lavoro lungo). */
  private fun catalog(packageName: String) = RemoteCatalog(
    protocol = 1,
    authority = "$packageName.ai.tools",
    packageName = packageName,
    appId = packageName,
    domain = "meteo",
    appLabel = "Meteo di prova",
    appVersion = "1.0",
    hint = "il meteo",
    vocabulary = emptyList(),
    categories = listOf(RemoteCategoryInfo("meteo", "Meteo", "il meteo")),
    groups = listOf(
      RemoteGroupInfo("tempo", "hourly", "le previsioni", "meteo", null, loadsWithCategory = true, action = false),
      RemoteGroupInfo("luoghi", "places", "i luoghi", "meteo", null, loadsWithCategory = false, action = true),
    ),
    tools = listOf(
      tool("previsioni"),
      tool("luogo_salva", action = true),
      tool("avviso_invia", confirm = true),
      tool("preferito", group = "luoghi"),
      tool("mappe_scarica", longRunning = true),
    ),
  )

  private val reads = setOf("meteo_previsioni")
  private val all = setOf("meteo_previsioni", "meteo_luogo_salva", "meteo_avviso_invia", "meteo_preferito", "meteo_mappe_scarica")

  private fun offered(packageName: String, variant: PampaiVariant) =
    mount(Recorder(), catalog(packageName), host, variant).tools.map { it.name }.toSet()

  @Test fun `offerta - nella build di prova un'app vera monta solo le letture`() {
    assertEquals(reads, offered("dev.pampa.fluidweather", test))
  }

  @Test fun `offerta - le app debug e dev e la galleria dell'engine restano intere`() {
    for (packageName in listOf("dev.pampa.fluidweather.debug", "dev.pampa.fluidweather.dev", "dev.antigravity.fluidglass", "dev.antigravity.fluidglass.debug")) {
      assertEquals(packageName, all, offered(packageName, test))
    }
  }

  @Test fun `offerta - la PampAI vera monta tutto`() {
    assertEquals(all, offered("dev.pampa.fluidweather", PampaiVariant.Release))
  }

  /**
   * Chiamare uno strumento lo stesso: con un set intero sopra le chiamate del set montato (per esempio un registry vecchio).
   * Come l'orchestratore, con l'identita' dell'operazione: dalla 4.0 una scrittura del ponte senza identita' non parte
   * (`RemoteTools.kt:103`, «operation identity required for writes»).
   */
  private fun runAll(packageName: String, variant: PampaiVariant): Pair<Recorder, Map<String, String>> = runBlocking {
    val recorder = Recorder()
    val full = catalog(packageName)
    val set = RemoteToolSet.of(mountedCalls(recorder, full, variant), full, host)
    recorder to set.tools.associate { it.name to it.run(buildJsonObject {}, Unit, ToolExecution("op-${it.name}")).text }
  }

  @Test fun `esecuzione diretta - una scrittura verso un'app vera non parte, la lettura si`() {
    val (recorder, outputs) = runAll("dev.pampa.fluidweather", test)
    assertEquals("parte solo la lettura", listOf("previsioni"), recorder.runs.toList())
    for (name in all - reads) {
      assertTrue("$name: ${outputs[name]}", outputs.getValue(name).contains(ProvaWrites.OFF))
    }
    assertFalse(outputs.getValue("meteo_previsioni").contains(ProvaWrites.OFF))
  }

  @Test fun `esecuzione diretta - verso un'app debug e nella PampAI vera le scritture partono`() {
    assertEquals(5, runAll("dev.pampa.fluidweather.debug", test).first.runs.size)
    assertEquals(5, runAll("dev.antigravity.fluidglass", test).first.runs.size)
    assertEquals(5, runAll("dev.pampa.fluidweather", PampaiVariant.Release).first.runs.size)
  }

  @Test fun `esecuzione diretta - un nome che il catalogo non conosce conta come scrittura`() = runBlocking {
    val recorder = Recorder()
    val calls = mountedCalls(recorder, catalog("dev.pampa.fluidweather"), test)
    val result = calls.run("dev.pampa.fluidweather.ai.tools", "sconosciuto", buildJsonObject {}, true, "r1", "it")
    assertTrue(recorder.runs.isEmpty())
    assertTrue(result is RemoteResult.Done && result.text.contains(ProvaWrites.OFF))
  }

  @Test fun `C5 - nuovo tool di scrittura su cv o fluidify assente da SourceBridgePolicy viene bloccato in offerta ed esecuzione`() = runBlocking {
    for ((pkg, domain, readTool, newWriteTool) in listOf(
      listOf("dev.antigravity.classevivaexpressive", "cv", "voti_elenco", "nota_nuova_scrittura"),
      listOf("dev.pampa.fluidify", "fluidify", "ascolti_stato", "coda_salva_nuova"),
    )) {
      val raw = RemoteCatalog(
        protocol = 2,
        authority = "$pkg.ai.tools",
        packageName = pkg,
        appId = pkg,
        domain = domain,
        appLabel = "App $domain",
        appVersion = "2.0",
        hint = domain,
        vocabulary = emptyList(),
        categories = listOf(RemoteCategoryInfo(domain, domain, domain)),
        groups = listOf(RemoteGroupInfo("base", "base", "base", domain, null, loadsWithCategory = true, action = false)),
        tools = listOf(
          tool(readTool, group = "base", action = false, confirm = false),
          tool(newWriteTool, group = "base", action = true, confirm = true),
        ),
      )
      val recorder = Recorder()
      val (mounted, app) = prepareHost(pkg, raw.appLabel, RemoteAvailability.INSTALLED_OK, raw, BridgeNegotiation(), recorder, host, test)
      val names = mounted!!.tools.map { it.name }.toSet()
      assertEquals("$domain deve offrire solo la lettura", setOf("${domain}_$readTool"), names)
      assertEquals("$domain toolCount deve escludere le scritture", 1, app.toolCount)

      val gated = SourceBridgePolicy.catalog(raw, BridgeNegotiation())
      val guarded = mountedCalls(recorder, gated, test, raw = raw)
      val res = guarded.run(raw.authority, newWriteTool, buildJsonObject {}, true, "op-$domain", "it")
      assertTrue("$domain: nessuna chiamata deve attraversare il ponte", recorder.runs.isEmpty())
      assertTrue("$domain: atteso rifiuto PA-24, avuto $res", res is RemoteResult.Done && res.text.contains(ProvaWrites.OFF))
    }
  }

  @Test fun `C5 - gruppo padre con action=true blocca i tool dei sottogruppi`() = runBlocking {
    val nested = RemoteCatalog(
      protocol = 1,
      authority = "dev.pampa.fluidweather.ai.tools",
      packageName = "dev.pampa.fluidweather",
      appId = "dev.pampa.fluidweather",
      domain = "meteo",
      appLabel = "Meteo di prova",
      appVersion = "1.0",
      hint = "il meteo",
      vocabulary = emptyList(),
      categories = listOf(RemoteCategoryInfo("meteo", "Meteo", "il meteo")),
      groups = listOf(
        RemoteGroupInfo("tempo", "hourly", "le previsioni", "meteo", null, loadsWithCategory = true, action = false),
        RemoteGroupInfo("azioni_padre", "actions", "azioni", "meteo", null, loadsWithCategory = false, action = true),
        RemoteGroupInfo("avvisi_figlio", "alerts", "avvisi", "meteo", "azioni_padre", loadsWithCategory = false, action = false),
      ),
      tools = listOf(
        tool("previsioni", group = "tempo"),
        tool("avviso_figlio", group = "avvisi_figlio", action = false, confirm = false),
      ),
    )
    assertTrue("un sottogruppo sotto un gruppo action=true deve contare come scrittura", ProvaWrites.writes(nested, "avviso_figlio"))
    val recorder = Recorder()
    val set = mount(recorder, nested, host, test)
    assertEquals(setOf("meteo_previsioni"), set.tools.map { it.name }.toSet())
    val direct = mountedCalls(recorder, nested, test).run(nested.authority, "avviso_figlio", buildJsonObject {}, true, "op-parent", "it")
    assertTrue(recorder.runs.isEmpty())
    assertTrue(direct is RemoteResult.Done && direct.text.contains(ProvaWrites.OFF))
  }

  @Test fun `C5 - tool con gruppo mancante o sconosciuto conta come scrittura`() {
    val orphan = catalog("dev.pampa.fluidweather").copy(
      tools = listOf(tool("previsioni", group = "tempo"), tool("orfano", group = "gruppo_inesistente")),
    )
    assertTrue("un tool con gruppo inesistente nel catalogo deve contare come scrittura", ProvaWrites.writes(orphan, "orfano"))
  }

  @Test fun `C5 - ConnectedApp toolCount esclude le scritture bloccate nella build di prova`() {
    val full = catalog("dev.pampa.fluidweather")
    val (_, testApp) = prepareHost(full.packageName, full.appLabel, RemoteAvailability.INSTALLED_OK, full, BridgeNegotiation(), Recorder(), host, test)
    assertEquals("nella build di prova toolCount deve contare solo le letture montate", 1, testApp.toolCount)

    val (_, releaseApp) = prepareHost(full.packageName, full.appLabel, RemoteAvailability.INSTALLED_OK, full, BridgeNegotiation(), Recorder(), host, PampaiVariant.Release)
    assertEquals("in release toolCount conta tutti gli strumenti", 5, releaseApp.toolCount)
  }
}
