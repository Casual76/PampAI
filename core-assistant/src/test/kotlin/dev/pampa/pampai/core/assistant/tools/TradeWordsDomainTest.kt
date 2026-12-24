package dev.pampa.pampai.core.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uscita 2.0.0 · Le parole del mestiere si cercano col dominio che l'app dichiara (`domain()` del suo ospite). Fluidify dichiara
 * «fluidify»: con la sigla «fy» le sue parole non si trovavano mai.
 */
class TradeWordsDomainTest {
  @Test fun wordsAreFiledUnderTheDomainTheAppDeclares() {
    assertEquals("ogni app con le parole ha anche la riga", RegistryHolder.TRADE_WORDS.keys, RegistryHolder.TRADE_LINES.keys)
    for (domain in listOf("cv", "meteo", "bus", "convert", "fluidify")) assertTrue(domain, domain in RegistryHolder.TRADE_WORDS)
    assertTrue("playlist" in RegistryHolder.TRADE_WORDS.getValue("fluidify").split(' '))
  }
}
