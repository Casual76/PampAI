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

  private fun converti(value: kotlinx.serialization.json.JsonPrimitive): String = runBlocking {
    ConvertiUnitaTool().run(buildJsonObject { put("valore", value); put("da", "m"); put("a", "km") }, mockk(relaxed = true)).text
  }

  private fun valuta(value: kotlinx.serialization.json.JsonPrimitive): String = runBlocking {
    dev.pampa.pampai.core.assistant.tools.web.ValutaTool().run(buildJsonObject { put("importo", value); put("da", "euro"); put("a", "euro") }, mockk(relaxed = true)).text
  }

  @Test
  fun `unita' e valute leggono i numeri come calcola`() {
    fun text(raw: String) = kotlinx.serialization.json.JsonPrimitive(raw)
    val cases = mapOf("1.000" to "1000", "1,5" to "1,5", "12.500,50" to "12500,5", "1500" to "1500", "-3.14" to "-3,14", "1,500" to "1,5", "0.125" to "0,125")
    for ((raw, read) in cases) {
      assertTrue("$raw: ${converti(text(raw))}", converti(text(raw)).contains("da: $read m"))
      if (raw != "0.125") assertTrue("$raw: ${valuta(text(raw))}", valuta(text(raw)).contains("risultato: $read EUR"))
    }
    assertTrue(converti(text("1.000")).contains("1.000 = 1000"))
    assertTrue(valuta(text("1,500")).contains("1,500 = 1,5"))
    assertTrue("un numero JSON non ha dubbi", converti(kotlinx.serialization.json.JsonPrimitive(1.609)).contains("da: 1,609 m"))
    for (raw in listOf("1.50.000", "boh", "", "1 000", "10 o 20")) {
      assertTrue(raw, converti(text(raw)).startsWith("errore"))
      assertTrue(raw, valuta(text(raw)).startsWith("errore"))
    }
  }

  @Test
  fun `un numero che si legge in due modi e' sempre spiegato`() {
    val comma = calcola("1,500 * 2")
    assertTrue(comma, comma.contains("risultato: 3") && comma.contains("1,500 = 1,5"))
    assertTrue("il punto non deve sembrare delle migliaia: $comma", comma.contains("espressione: 1,500 * 2"))
    val mixed = calcola("1.500 * 0.15")
    assertTrue(mixed, mixed.contains("risultato: 225") && mixed.contains("1.500 = 1500"))
    val english = calcola("1,234.50 * 2")
    assertTrue(english, english.contains("1,234.50 = 1234,5"))
    for (plain in listOf("1500 * 2", "3,14 * 2", "2.5 * 2")) assertTrue(plain, !calcola(plain).contains("numeri letti"))
  }

  @Test
  fun `i conti fra date non cambiano giorno in silenzio`() {
    fun data(vararg pairs: Pair<String, String>) = runBlocking {
      DataCalcolaTool().run(buildJsonObject { pairs.forEach { (key, value) -> put(key, value) } }, mockk(relaxed = true) { io.mockk.every { today } returns java.time.LocalDate.of(2026, 12, 21) }).text
    }
    for (bad in listOf("31 febbraio", "il 29 febbraio 2027", "dal 5 al 10", "boh", "venerdì 8 mattina", "8.05 pm", "8.05 pm di sabato", "10.05 di lunedì", "2–6 gennaio", "23.12")) {
      assertTrue(bad, data("data" to bad).startsWith("errore"))
      assertTrue(bad, data("data" to "oggi", "a" to bad).startsWith("errore"))
    }
    assertTrue(data("data" to "mercoledì alle 8.05").contains("2026-12-23"))
  }

  @Test
  fun `le istruzioni al modello dicono tutte la stessa cosa`() {
    val error = calcola("2 +")
    assertTrue(error, error.contains("usa la virgola per i decimali"))
    val words = CalcolaTool().description + CalcolaTool().parameters + error
    assertTrue(words, !words.contains("il punto per i decimali") && !words.contains("0.15"))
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
