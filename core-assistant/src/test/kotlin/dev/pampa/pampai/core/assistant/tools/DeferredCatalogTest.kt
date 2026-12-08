package dev.pampa.pampai.core.assistant.tools

import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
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
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.prompt.PreRouter
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.2a · Le altre app differite: fuori dal router e da `apri_categoria`, dentro `cerca_strumenti` con le parole del
 * mestiere; i gruppi di casa con le loro parole (anche «email» nei contatti); da bloccato niente da cercare.
 */
class DeferredCatalogTest {

  private object NoCalls : BridgeCalls {
    override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? = null
    override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult = RemoteResult.Done("eco", false, emptyList())
    override suspend fun status(authority: String, jobId: String): RemoteResult = RemoteResult.Error("no")
    override suspend fun cancel(authority: String, jobId: String) = Unit
    override fun readPart(part: RemotePart): ByteArray? = null
  }

  private val host = object : RemoteToolHost<PampaiToolContext> {
    override suspend fun confirm(ctx: PampaiToolContext, toolName: String, text: ConfirmationText): ToolOutput? = null
  }

  private val cv = RemoteCatalog(
    protocol = 1, authority = "dev.antigravity.classevivaexpressive.ai.tools", packageName = "dev.antigravity.classevivaexpressive",
    appId = "dev.antigravity.classevivaexpressive", domain = "cv", appLabel = "ClasseViva Expressive", appVersion = "7.4.0",
    hint = "il registro", vocabulary = listOf("Matematica"),
    categories = listOf(RemoteCategoryInfo("classeviva", "ClasseViva", "il registro elettronico")),
    groups = listOf(RemoteGroupInfo("voti", "grades", "i voti", "classeviva", null, loadsWithCategory = true, action = false)),
    tools = listOf(RemoteToolInfo("voti_media", "voti", "la media", Schema.obj(emptyMap()), needsConfirmation = false, longRunning = false, action = false)),
  )

  private val weather = cv.copy(
    authority = "dev.pampa.fluidweather.ai.tools", packageName = "dev.pampa.fluidweather", appId = "dev.pampa.fluidweather",
    domain = "meteo", appLabel = "Fluid Weather", vocabulary = emptyList(),
    categories = listOf(RemoteCategoryInfo("meteo", "Meteo", "il meteo")),
    groups = listOf(
      RemoteGroupInfo("oggi", "weather", "il meteo di adesso", "meteo", null, loadsWithCategory = true, action = false),
      RemoteGroupInfo("giornaliero", "weather_days", "i prossimi giorni", "meteo", null, loadsWithCategory = false, action = false),
    ),
    tools = listOf(
      RemoteToolInfo("adesso", "oggi", "il meteo adesso", Schema.obj(emptyMap()), needsConfirmation = false, longRunning = false, action = false),
      RemoteToolInfo("giorni", "giornaliero", "le previsioni dei prossimi giorni", Schema.obj(emptyMap()), needsConfirmation = false, longRunning = false, action = false),
    ),
  )

  private fun mounted(): MountedCatalog = RegistryHolder().apply {
    setRemote(listOf(RemoteToolSet.of(NoCalls, cv, host), RemoteToolSet.of(NoCalls, weather, host)))
  }.catalog.value

  @Test fun remoteAppsAreDeferredAndSearchable() {
    val catalog = mounted()
    val registry = catalog.registry
    val remote = registry.groups.filter { it.id.startsWith("cv_") || it.id.startsWith("meteo_") }.toSet()
    assertEquals(remote, registry.deferred)
    assertTrue(registry.searchable)
    assertTrue(registry.homeGroups.none { it in remote })
    assertFalse(catalog.categories.any { it.id == "classeviva" || it.id == "meteo" })
    assertEquals(setOf("classeviva", "meteo"), catalog.deferredCategories.map { it.id }.toSet())
    // Il router vede solo casa; `apri_categoria` le sole aree di PampAI; `cerca_strumenti` nomina le altre app.
    val schema = catalog.router.schema.toString()
    assertFalse(schema.contains("cv_voti"))
    assertTrue(schema.contains("\"orologio\""))
    assertFalse(registry.openCategoryTool.description.contains("classeviva"))
    assertTrue(registry.searchTool.description.contains("ClasseViva") && registry.searchTool.description.contains("Meteo"))
  }

  @Test fun searchFindsAppsByTradeWords() {
    val search = mounted().registry.search
    assertEquals("cv_voti_media", search.find("che media ho in pagella", 3).first().tool.name)
    assertEquals("meteo_adesso", search.find("piove adesso? prendo l'ombrello?", 3).first().tool.name)
    // Le parole del gruppo dei giorni: "sabato" trova le previsioni dei prossimi giorni.
    assertEquals("meteo_giorni", search.find("che tempo fa sabato", 3).first().tool.name)
  }

  @Test fun emailBelongsToDeviceContacts() {
    val catalog = mounted()
    assertTrue(PampaiCategory.DISPOSITIVO.hint.contains("email"))
    val terms = catalog.registry.searchTerms[PampaiGroup.CONTATTI].orEmpty()
    assertTrue(terms.containsAll(listOf("email", "mail", "posta")))
    val hit = catalog.registry.search.find("manda una email a Luca", 3).first()
    assertEquals(PampaiGroup.CONTATTI, hit.tool.group)
    // Tutti i gruppi di casa hanno le loro parole.
    assertTrue(PampaiGroup.entries.all { catalog.registry.searchTerms[it].orEmpty().isNotEmpty() })
  }

  @Test fun reachableAppsLinesAndNamedApp() {
    val catalog = mounted()
    assertEquals(
      listOf(
        "ClasseViva Expressive: voti, medie, compiti, verifiche, assenze, agenda, orario, circolari",
        "Fluid Weather: previsioni di oggi e dei prossimi giorni, pioggia, temperature, allerte",
      ),
      catalog.reachableApps,
    )
    assertTrue(catalog.capabilities.contains("Altre app (con cerca_strumenti): ClasseViva Expressive"))
    // L'app chiamata per nome apre subito il suo gruppo, anche col verdetto incerto.
    val verdict = PreRouter(catalog.preRules).decide("chiedi a ClasseViva e cerca sul web", actionsEnabled = true)
    assertTrue(verdict.named.any { it.id == "cv_voti" })
  }

  @Test fun lockscreenHasNothingToSearch() {
    val locked = mounted().lockscreen
    assertTrue(locked.registry.deferred.isEmpty())
    assertFalse(locked.registry.searchable)
    assertTrue(locked.reachableApps.isEmpty())
    assertTrue(locked.registry.searchTerms.keys.all { it in locked.registry.groups })
    assertTrue(locked.registry.searchTerms.keys.none { it.id.startsWith("cv_") || it == PampaiGroup.CONTATTI })
  }
}
