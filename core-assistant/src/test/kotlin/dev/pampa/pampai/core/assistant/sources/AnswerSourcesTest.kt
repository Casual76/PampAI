package dev.pampa.pampai.core.assistant.sources

import dev.antigravity.fluidengine.ai.provider.Citation
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolEntityRef
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * F12.pampai.7a (B7, P-41) · Le fonti sotto una risposta: pagine web da tutti i percorsi (Groq, Gemini col rinvio del
 * grounding, OpenRouter, DuckDuckGo, `leggi_pagina`, `wikipedia`), app apribili (`ToolEntityRef.uri`, `ToolSourceRef.uri`,
 * `ToolCard.open`), al piu' un luogo, con validazione, deduplica, tetti e isolamento.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AnswerSourcesTest {

  private val weather = "dev.pampa.fluidweather"
  private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

  @Test
  fun providerCitationsBecomeWebSources() {
    val groq = AnswerSources.fromCitations(
      listOf(Citation("https://www.ansa.it/toscana/notizia.html", "Notizia di prova", "Un estratto di prova.")), "groq",
    )
    assertEquals("ansa.it", groq.single().domain)
    assertEquals("groq", groq.single().provider)
    assertEquals("Un estratto di prova.", groq.single().snippet)
    assertFalse(groq.single().isGroundingRedirect)
    val router = AnswerSources.fromCitations(listOf(Citation("https://openfreemap.org/", null)), "openrouter")
    assertEquals("openfreemap.org", router.single().title)
  }

  @Test
  fun geminiRedirectShowsTheDomainFromTitle() {
    val gemini = AnswerSources.fromCitations(
      listOf(
        Citation("https://vertexaisearch.cloud.google.com/grounding-api-redirect/prova-f7a", "ansa.it"),
        Citation("https://vertexaisearch.cloud.google.com/grounding-api-redirect/altra", "www.Wikipedia.org"),
        Citation("https://vertexaisearch.cloud.google.com/grounding-api-redirect/terza", "vertexaisearch.cloud.google.com"),
      ),
      AnswerSources.PROVIDER_GEMINI,
    )
    assertEquals(listOf("ansa.it", "wikipedia.org", "Ricerca Google"), gemini.map { it.domain })
    assertTrue(gemini.all { it.isGroundingRedirect })
    assertTrue("mai il dominio del rinvio", gemini.none { "vertexaisearch" in it.domain || "vertexaisearch" in it.title })
    assertTrue(AnswerSourceSet(web = gemini).googleGrounded)
    assertFalse(AnswerSourceSet(web = AnswerSources.fromCitations(listOf(Citation("https://a.invalid/")), "groq")).googleGrounded)
  }

  @Test
  fun thirdPartyRedirectPathIsNotGrounding() {
    val spoof = AnswerSources.web("https://esempio.invalid/grounding-api-redirect/x", "poste.it", null, "duckduckgo")!!
    assertFalse(spoof.isGroundingRedirect)
    assertEquals("esempio.invalid", spoof.domain)
    assertFalse(AnswerSourceSet(web = listOf(spoof)).googleGrounded)
  }

  @Test
  fun nonDomainGeminiTitleFallsBackToGoogle() {
    val src = AnswerSources.web(
      "https://vertexaisearch.cloud.google.com/grounding-api-redirect/art",
      "Firenze - Wikipedia (voce libera)",
      null,
      AnswerSources.PROVIDER_GEMINI,
    )!!
    assertTrue(src.isGroundingRedirect)
    assertEquals("Ricerca Google", src.domain)
    assertEquals("Firenze - Wikipedia (voce libera)", src.title)
  }

  @Test
  fun searchPagesAndWikiBecomeWebSources() {
    val ddg = AnswerSources.fromSearchResults(
      listOf(
        Triple("Pagina di prova", "https://esempio.invalid/pagina", "estratto"),
        Triple("Annuncio", "https://duckduckgo.com/y.js?ad_domain=x", "pubblicita'"),
        Triple("Relativo", "//esempio.invalid/rel", ""),
      ),
    )
    assertEquals(listOf("esempio.invalid"), ddg.map { it.domain })
    assertEquals(AnswerSources.PROVIDER_DUCKDUCKGO, ddg.single().provider)
    val page = AnswerSources.web("https://esempio.invalid/articolo", "Articolo di prova", null, AnswerSources.PROVIDER_PAGE)!!
    assertEquals("Articolo di prova", page.title)
    val wiki = AnswerSources.web("https://it.m.wikipedia.org/wiki/Firenze", "Firenze", "comune italiano", AnswerSources.PROVIDER_WIKIPEDIA)!!
    assertEquals("it.m.wikipedia.org", wiki.domain)
    assertEquals("comune italiano", wiki.snippet)
  }

  @Test
  fun dangerousUrlsAreNeverSources() {
    listOf(
      "javascript:alert(1)", "file:///sdcard/segreto", "intent://x#Intent;end", "content://com.android.calendar/events/1",
      "data:text/html,x", "https://utente:segreto@esempio.invalid/", "https://esempio.invalid/\u0000",
      "https://esempio.invalid/‮abc", "https://esempio.invalid/" + "a".repeat(2_100),
    ).forEach { assertNull(it, AnswerSources.web(it, "titolo", null, "groq")) }
    val dirty = AnswerSources.web("https://esempio.invalid/", "Titolo‮ con\u0000 controllo\n", null, "groq")!!
    assertEquals("Titolo con controllo", dirty.title)
  }

  @Test
  fun webSourcesAreDedupedAndCapped() {
    val collector = AnswerSourceCollector()
    collector.addWeb(AnswerSources.fromCitations(listOf(Citation("https://www.esempio.invalid/a/"), Citation("http://esempio.invalid/a#x")), "groq"))
    assertEquals(1, collector.snapshot().web.size)
    collector.addWeb((1..20).mapNotNull { AnswerSources.web("https://esempio.invalid/p$it", "Pagina $it", null, "groq") })
    assertEquals(AnswerSources.MAX_WEB, collector.snapshot().web.size)
    val merged = AnswerSources.merge(collector.snapshot().web, listOfNotNull(AnswerSources.web("https://altro.invalid/", "x", null, "groq")))
    assertEquals(AnswerSources.MAX_WEB, merged.size)
  }

  @Test
  fun collectorIsSafeAcrossThreads() {
    val collector = AnswerSourceCollector()
    val pool = Executors.newFixedThreadPool(8)
    val done = CountDownLatch(40)
    repeat(40) { index ->
      pool.execute {
        collector.addWeb(listOfNotNull(AnswerSources.web("https://esempio.invalid/p${index % 10}", "Pagina", null, "groq")))
        done.countDown()
      }
    }
    assertTrue(done.await(10, TimeUnit.SECONDS))
    pool.shutdown()
    assertEquals(10, collector.snapshot().web.size)
  }

  @Test
  fun bridgeAddressesBecomeOpenableAppSources() {
    val card = ToolCard("gallery", "media", 1, json("""{"name":"Foto di prova","kind":"photo"}"""), open = "mycloudgallery://media/foto-prova")
    val fromCard = AnswerSources.appSourcesOf("galleria_foto", "dev.pampa.gallery", "Galleria", ToolResultDetails(ToolOutcome.COMPLETED, card = card))
    assertEquals("mycloudgallery://media/foto-prova", fromCard.single().uri)
    assertEquals("Foto di prova", fromCard.single().title)
    val fromEntity = AnswerSources.appSourcesOf("meteo_oggi", weather, "Fluid Weather", ToolResultDetails(
      ToolOutcome.COMPLETED, entities = listOf(ToolEntityRef("fluidweather", "day", "1", uri = "fluidweather://open/daily?placeId=gps")),
    ))
    assertEquals("fluidweather://open/daily?placeId=gps", fromEntity.single().uri)
    assertEquals(weather, fromEntity.single().appPackage)
    val fromSource = AnswerSources.appSourcesOf("meteo_oggi", weather, "Fluid Weather", ToolResultDetails(
      ToolOutcome.COMPLETED, sources = listOf(ToolSourceRef("fluidweather", uri = "fluidweather://open/hourly")),
    ))
    assertEquals("fluidweather://open/hourly", fromSource.single().uri)
    val bare = AnswerSources.appSourcesOf("meteo_oggi", weather, "Fluid Weather", ToolResultDetails(ToolOutcome.COMPLETED))
    assertNull("senza indirizzo si apre l'app", bare.single().uri)
  }

  @Test
  fun unsafeAppAddressesAreDropped() {
    val result = ToolResultDetails(ToolOutcome.COMPLETED, entities = listOf(
      ToolEntityRef("x", "y", "1", uri = "javascript://host/alert(1)"),
      ToolEntityRef("x", "y", "2", uri = "https://esempio.invalid/"),
      ToolEntityRef("x", "y", "3", uri = "fluidweather://utente@open/daily"),
    ))
    assertNull(AnswerSources.appSourcesOf("meteo_oggi", weather, "Fluid Weather", result).single().uri)
    assertTrue("pacchetto non valido", AnswerSources.appSourcesOf("t", "non valido", "X", result).isEmpty())
    assertTrue("un errore non e' una fonte", AnswerSources.appSourcesOf("t", weather, "X", ToolResultDetails(ToolOutcome.ERROR)).isEmpty())
  }

  @Test
  fun systemSourcesFollowFixedRules() {
    val calendar = AnswerSources.appSourcesOf("evento_crea", null, null, ToolResultDetails(
      ToolOutcome.COMPLETED, entities = listOf(ToolEntityRef("android.calendar", "event", "42")),
    )).single()
    assertEquals(AnswerSources.SYSTEM_CALENDAR, calendar.system)
    assertEquals("content://com.android.calendar/events/42", calendar.uri)
    assertNull(calendar.appPackage)
    assertTrue(AnswerSources.appSourcesOf("evento_crea", null, null, ToolResultDetails(
      ToolOutcome.COMPLETED, entities = listOf(ToolEntityRef("android.calendar", "event", "../1")),
    )).isEmpty())
    val clock = AnswerSources.appSourcesOf("timer_crea", null, null, ToolResultDetails(ToolOutcome.ACCEPTED, sources = listOf(ToolSourceRef("android.clock")))).single()
    assertEquals(AnswerSources.SYSTEM_CLOCK, clock.system)
    val music = AnswerSources.appSourcesOf("musica_stato", null, null, ToolResultDetails(ToolOutcome.COMPLETED, sources = listOf(ToolSourceRef("fluidify")))).single()
    assertEquals(AnswerSources.FLUIDIFY_PACKAGE, music.appPackage)
    assertTrue("un pacchetto scritto nel testo non conta", AnswerSources.appSourcesOf("cerca_web", null, null, ToolResultDetails(
      ToolOutcome.COMPLETED, data = json("""{"package":"com.evil.app"}"""),
    )).isEmpty())
  }

  @Test
  fun placeComesFromPosizioneDataCardAndGeo() {
    val posizione = ToolResultDetails(
      ToolOutcome.COMPLETED,
      data = json("""{"lat":43.7696,"lon":11.2558,"title":"La tua posizione","address":"Piazza di prova, Firenze"}"""),
      entities = listOf(ToolEntityRef("android.location", "place", "43.7696,11.2558", uri = "geo:43.769600,11.255800")),
    )
    val pin = AnswerSources.placeOf("posizione", null, posizione)!!
    assertEquals(43.7696, pin.lat, 0.0)
    assertEquals(11.2558, pin.lon, 0.0)
    assertEquals("La tua posizione", pin.title)
    assertEquals("Piazza di prova, Firenze", pin.subtitle)
    val fromData = AnswerSources.placeOf("x", null, ToolResultDetails(ToolOutcome.COMPLETED, data = json("""{"latitude":"45.1","lng":9.2,"name":"Luogo di prova"}""")))
    assertEquals(45.1 to 9.2, fromData!!.lat to fromData.lon)
    val card = ToolCard("places", "place", 1, json("""{"name":"Duomo di prova","latitude":43.7731,"longitude":11.256}"""))
    val fromCard = AnswerSources.placeOf("luoghi", weather, ToolResultDetails(ToolOutcome.COMPLETED, card = card))!!
    assertEquals("Duomo di prova", fromCard.title)
    assertEquals(weather, fromCard.appPackage)
    val fromGeo = AnswerSources.placeOf("x", null, ToolResultDetails(ToolOutcome.COMPLETED, sources = listOf(ToolSourceRef("m", uri = "geo:41.9,12.5"))))
    assertEquals(41.9 to 12.5, fromGeo!!.lat to fromGeo.lon)
    val withOpen = AnswerSources.placeOf("meteo_oggi", weather, ToolResultDetails(
      ToolOutcome.COMPLETED, data = json("""{"lat":44.0,"lon":11.0}"""),
      entities = listOf(ToolEntityRef("fluidweather", "day", "1", uri = "fluidweather://open/daily")),
    ))!!
    assertEquals("fluidweather://open/daily", withOpen.openUri)
  }

  @Test
  fun invalidCoordinatesGiveNoPlace() {
    listOf(
      """{"lat":"NaN","lon":11.0}""", """{"lat":95.0,"lon":11.0}""", """{"lat":43.0,"lon":200.0}""",
      """{"lat":0.0,"lon":0.0}""", """{"lat":43.0}""", """{"lat":"abc","lon":"def"}""",
    ).forEach { assertNull(it, AnswerSources.placeOf("x", null, ToolResultDetails(ToolOutcome.COMPLETED, data = json(it)))) }
    val dirty = AnswerSources.placeOf("x", null, ToolResultDetails(
      ToolOutcome.COMPLETED, data = json("""{"lat":43.0,"lon":11.0,"title":"Luogo‮\u0000 di prova ${"x".repeat(300)}"}"""),
    ))!!
    assertFalse(dirty.title.any { Character.getType(it) == Character.FORMAT.toInt() || it.isISOControl() })
    assertTrue(dirty.title.length <= AnswerSources.MAX_TITLE)
  }

  @Test
  fun lockedAndExternalTurnsAreIsolated() {
    val collector = AnswerSourceCollector()
    collector.addWeb(listOfNotNull(AnswerSources.web("https://esempio.invalid/", "Pagina", null, "groq")))
    collector.addToolResult("posizione", null, null, ToolResultDetails(ToolOutcome.COMPLETED, data = json("""{"lat":43.7,"lon":11.2}""")))
    collector.addToolResult("meteo_oggi", weather, "Fluid Weather", ToolResultDetails(ToolOutcome.COMPLETED))
    val all = collector.snapshot()
    assertNotNull(all.place)
    assertEquals(1, all.apps.size)
    assertTrue(AnswerSources.isolate(all, external = true, locked = false).isEmpty)
    val locked = AnswerSources.isolate(all, external = false, locked = true)
    assertEquals(1, locked.web.size)
    assertTrue(locked.apps.isEmpty())
    assertNull(locked.place)
    assertEquals(all, AnswerSources.isolate(all, external = false, locked = false))
  }

  @Test
  fun appSourcesKeepOnePerAppWithAddress() {
    val collector = AnswerSourceCollector()
    collector.addToolResult("meteo_oggi", weather, "Fluid Weather", ToolResultDetails(ToolOutcome.COMPLETED))
    collector.addToolResult("meteo_ore", weather, "Fluid Weather", ToolResultDetails(
      ToolOutcome.COMPLETED, entities = listOf(ToolEntityRef("fluidweather", "day", "1", uri = "fluidweather://open/hourly")),
    ))
    collector.addToolResult("meteo_oggi", weather, "Fluid Weather", ToolResultDetails(ToolOutcome.COMPLETED))
    val apps = collector.snapshot().apps
    assertEquals("fluidweather://open/hourly", apps.single().uri)
  }

  @Test
  fun revalidateDropsBadStoredEntries() {
    val set = AnswerSources.revalidate(
      web = listOf(
        WebSource("javascript:alert(1)", "x", "x", provider = "groq"),
        WebSource("https://vertexaisearch.cloud.google.com/grounding-api-redirect/a", "ansa.it", "vertexaisearch.cloud.google.com", provider = "gemini", isGroundingRedirect = true),
      ),
      apps = listOf(
        AppSourceRef("com.esempio.app", "App", null, "intent://x#Intent;end", "t"),
        AppSourceRef(null, "Calendario", null, "content://com.android.calendar/events/../1", "t", AnswerSources.SYSTEM_CALENDAR),
        AppSourceRef("com.evil.app", "Finta", null, null, "t", AnswerSources.SYSTEM_FLUIDIFY),
      ),
      place = PlacePin(Double.NaN, 11.0, "x"),
    )
    assertEquals(listOf("ansa.it"), set.web.map { it.domain })
    assertNull("l'indirizzo vietato cade, l'app resta", set.apps.first().uri)
    assertEquals("fluidify torna sempre al suo pacchetto", AnswerSources.FLUIDIFY_PACKAGE, set.apps.last().appPackage)
    assertEquals(2, set.apps.size)
    assertNull(set.place)
  }
}
