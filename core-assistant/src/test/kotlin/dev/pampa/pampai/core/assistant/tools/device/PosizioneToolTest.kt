package dev.pampa.pampai.core.assistant.tools.device

import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.debug.ProvaPlace
import dev.pampa.pampai.core.assistant.debug.ProvaPlaceSource
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.7a · `posizione` restituisce, oltre al testo di sempre, il risultato tipizzato per la cartolina della mappa:
 * coordinate, titolo, indirizzo, precisione e l'entita' `android.location`/`place` col `geo:` sicuro. Il luogo fisso delle
 * prove vale solo nelle build di prova (`diProva`), mai in `release`. Coordinate di prova pubbliche (una piazza), nessun GPS.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PosizioneToolTest {

  private val piazza = ProvaPlace(43.7696, 11.2558, "Piazza della Signoria, Firenze", "Piazza della Signoria, Firenze")

  private fun context(testBuild: Boolean): PampaiToolContext = mockk(relaxed = true) {
    every { variant } returns PampaiVariant(testBuild = testBuild)
  }

  /** Senza luogo fisso si va al permesso vero, negato dal contesto finto: un errore, nessun luogo. */
  private fun assertNoPlace(result: ToolResultDetails?) {
    assertEquals(ToolOutcome.ERROR, result?.outcome)
    assertTrue(result!!.entities.isEmpty())
    assertNull(result.data)
  }

  @Test
  fun detailsCarryCoordinatesAndSafeGeo() {
    val result = PosizioneTool().details(43.7696, 11.2558, "La tua posizione", "Via di prova 1, Firenze", 12)!!
    assertEquals(ToolOutcome.COMPLETED, result.outcome)
    val data = result.data!!
    assertEquals(43.7696, data["lat"]!!.jsonPrimitive.double, 0.0)
    assertEquals(11.2558, data["lon"]!!.jsonPrimitive.double, 0.0)
    assertEquals("La tua posizione", data["title"]!!.jsonPrimitive.content)
    assertEquals("Via di prova 1, Firenze", data["address"]!!.jsonPrimitive.content)
    assertEquals(12, data["accuracyMeters"]!!.jsonPrimitive.int)
    val entity = result.entities.single()
    assertEquals(AnswerSources.LOCATION_SOURCE, entity.source)
    assertEquals("place", entity.type)
    assertEquals("geo:43.769600,11.255800?q=43.769600,11.255800", entity.uri)
  }

  @Test
  fun invalidCoordinatesGiveNoDetails() {
    val tool = PosizioneTool()
    assertNull("la sentinella 0,0", tool.details(0.0, 0.0, "x", null, 5))
    assertNull(tool.details(91.0, 11.0, "x", null, 5))
    assertNull(tool.details(Double.NaN, 11.0, "x", null, 5))
    assertFalse("indirizzo vuoto omesso", tool.details(43.7, 11.2, "x", " ", 5)!!.data!!.containsKey("address"))
  }

  @Test
  fun provaPlaceAnswersOnlyInTestBuilds() = runBlocking {
    var asked = 0
    val tool = PosizioneTool { asked++; piazza }
    val output = tool.run(JsonObject(emptyMap()), context(testBuild = true))
    assertTrue(output.text.contains("coordinate: 43.76960, 11.25580"))
    assertEquals("geo:43.769600,11.255800?q=43.769600,11.255800", output.result!!.entities.single().uri)
    assertEquals(1, asked)

    val release = tool.run(JsonObject(emptyMap()), context(testBuild = false))
    assertEquals("in release il luogo fisso non si chiede mai", 1, asked)
    assertNoPlace(release.result)
  }

  @Test
  fun registryWiresProvaPlaceOnlyInTestBuilds() = runBlocking {
    val source = ProvaPlaceSource { piazza }
    fun posizione(variant: PampaiVariant) =
      RegistryHolder(variant, setOf(source)).catalog.value.registry.tools.single { it.name == "posizione" }

    val prova = posizione(PampaiVariant(testBuild = true)).run(JsonObject(emptyMap()), context(testBuild = true))
    assertEquals("Piazza della Signoria, Firenze", prova.result!!.data!!["title"]!!.jsonPrimitive.content)

    // Anche con un contesto «di prova», un catalogo release non consulta mai le sorgenti del luogo fisso.
    val release = posizione(PampaiVariant.Release).run(JsonObject(emptyMap()), context(testBuild = true))
    assertNoPlace(release.result)
  }
}
