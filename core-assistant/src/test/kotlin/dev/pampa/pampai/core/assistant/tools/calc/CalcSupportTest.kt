package dev.pampa.pampai.core.assistant.tools.calc

import dev.pampa.pampai.core.assistant.tools.web.Currencies
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcSupportTest {

  @Test
  fun `le unita' si convertono per alias italiani e simboli`() {
    val km = UnitConverter.convert(1500.0, "metri", "km") as UnitConverter.Result.Ok
    assertEquals(1.5, km.value, 1e-9)
    val f = UnitConverter.convert(100.0, "°C", "fahrenheit") as UnitConverter.Result.Ok
    assertEquals(212.0, f.value, 1e-9)
    val lb = UnitConverter.convert(1.0, "kg", "libbre") as UnitConverter.Result.Ok
    assertEquals(2.2046, lb.value, 1e-3)
    val gb = UnitConverter.convert(2048.0, "MB", "GB") as UnitConverter.Result.Ok
    assertEquals(2.0, gb.value, 1e-9)
    assertTrue(UnitConverter.convert(1.0, "kg", "km") is UnitConverter.Result.Incompatible)
    assertTrue(UnitConverter.convert(1.0, "parsec", "km") is UnitConverter.Result.UnknownUnit)
  }

  @Test
  fun `i numeri si scrivono all'italiana e senza zeri inutili`() {
    assertEquals("1,5", 1.5.pretty())
    assertEquals("2", 2.0.pretty())
    assertEquals("0,333333", (1.0 / 3).pretty())
  }

  private fun calcola(expression: String): String = runBlocking {
    CalcolaTool().run(buildJsonObject { put("espressione", expression) }, mockk(relaxed = true)).text
  }

  @Test
  fun `il punto con tre cifre separa le migliaia, gli altri sono decimali`() {
    val cases = mapOf(
      "1.000 * 3" to "3000", "1.500 + 200" to "1700", "12.500,50 * 2" to "25001", "1.000.000 / 4" to "250000", "1.000 + 1.000.000" to "1001000",
      "3.14 * 2" to "6,28", "0.125 * 8" to "1", "3,142 * 2" to "6,284", "2.5 * 2" to "5", "1000.500 * 2" to "2001", "340*0.15" to "51",
      "1,234.50 * 2" to "2469", "20%" to "0,2", "sqrt(1.600)" to "40",
    )
    assertEquals(cases, cases.mapValues { (expression, _) -> calcola(expression).lines().first { it.startsWith("risultato") }.substringAfter(": ") })
  }

  @Test
  fun `lo strumento dice come ha letto le migliaia`() {
    assertTrue(calcola("1.500 * 2").contains("1.500 = 1500"))
    assertTrue(calcola("12.500,50 * 2").contains("12.500,50 = 12500,50"))
    assertTrue(!calcola("1500 * 2,5").contains("numeri letti"))
    assertTrue(calcola("1.50.000 * 2").startsWith("errore"))
  }

  @Test
  fun `le zone si trovano per citta' e per id`() {
    assertEquals("Asia/Tokyo", TimeZones.resolve("Tokyo")?.id)
    assertEquals("America/New_York", TimeZones.resolve("nuova york")?.id)
    assertEquals("Europe/London", TimeZones.resolve("Europe/London")?.id)
    assertNull(TimeZones.resolve("Atlantide"))
  }

  @Test
  fun `le valute si riconoscono per nome e per codice`() {
    assertEquals("USD", Currencies.code("dollari"))
    assertEquals("EUR", Currencies.code("euro"))
    assertEquals("GBP", Currencies.code("gbp"))
    assertEquals("CHF", Currencies.code("franchi svizzeri"))
    assertNull(Currencies.code("conchiglie"))
  }
}
