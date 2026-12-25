package dev.pampa.pampai.core.assistant.voice

import dev.pampa.pampai.core.assistant.settings.SttMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SttPolicyTest {

  @Test
  fun dualNeedsFeedableRecognizerAndKeys() {
    assertEquals(SttMode.DUAL, SttPolicy.resolve(SttMode.DUAL, canBeFed = true, systemAvailable = true, sttKeys = true))
    assertEquals(SttMode.WHISPER, SttPolicy.resolve(SttMode.DUAL, canBeFed = false, systemAvailable = true, sttKeys = true))
    assertEquals(SttMode.SYSTEM, SttPolicy.resolve(SttMode.DUAL, canBeFed = true, systemAvailable = true, sttKeys = false))
    assertEquals(SttMode.WHISPER, SttPolicy.resolve(SttMode.DUAL, canBeFed = false, systemAvailable = false, sttKeys = false))
  }

  @Test
  fun whisperWithoutKeysFallsBackToSystemWhenThereIsOne() {
    assertEquals(SttMode.SYSTEM, SttPolicy.resolve(SttMode.WHISPER, canBeFed = false, systemAvailable = true, sttKeys = false))
    assertEquals(SttMode.WHISPER, SttPolicy.resolve(SttMode.WHISPER, canBeFed = false, systemAvailable = false, sttKeys = false))
    assertEquals(SttMode.WHISPER, SttPolicy.resolve(SttMode.WHISPER, canBeFed = true, systemAvailable = true, sttKeys = true))
  }

  @Test
  fun systemWithoutRecognizerGoesToWhisper() {
    assertEquals(SttMode.SYSTEM, SttPolicy.resolve(SttMode.SYSTEM, canBeFed = false, systemAvailable = true, sttKeys = true))
    assertEquals(SttMode.WHISPER, SttPolicy.resolve(SttMode.SYSTEM, canBeFed = false, systemAvailable = false, sttKeys = true))
  }

  @Test
  fun yesNoUnderstandsShortAnswers() {
    assertTrue(YesNo.parse("Sì")!!)
    assertTrue(YesNo.parse("si, vai")!!)
    assertTrue(YesNo.parse("ok procedi.")!!)
    assertTrue(YesNo.parse("va bene")!!)
    assertFalse(YesNo.parse("No")!!)
    assertFalse(YesNo.parse("no, annulla")!!)
    assertFalse(YesNo.parse("lascia stare")!!)
    assertFalse(YesNo.parse("non farlo")!!)
  }

  /** 2.0.1 · G1: un si' dentro una frase che dice altro non conferma niente. */
  @Test
  fun yesNeedsTheWholeSentence() {
    val notYes = listOf(
      "ok ma alle sei", "sì però prima fammi vedere quali", "come si chiama?", "certo che è tardi", "ma si può annullare?", "vai a casa",
      "ok ma solo quella di ieri", "sì ma domani", "quanti sono?", "si vede?", "esatto quale?", "certo, dopo", "sì, chiama Luca invece", "ok aspettiamo",
      "sicuro?", "giusto?", "così così", "silenzio", "grazie Aria", "sì, anzi alle sette", "certo, però cambia il titolo", "sì forse domani",
      "cosa si cancella esattamente?", "si sente bene?", "se si può fare domani", "sì ma prima fammi vedere quali", "ok solo quello di oggi",
    )
    assertEquals(emptyList<String>(), notYes.filter { YesNo.parse(it) == true })
    val yes = listOf(
      "sì", "si", "Sì.", "Sì, grazie", "sì sì", "ok", "Ok Aria", "va bene", "va bene, grazie", "d'accordo", "D’accordo!", "certo", "certo che sì",
      "sì cancella pure", "sì, chiamala", "vai pure", "ok procedi", "confermo", "sì per favore", "fallo", "perfetto, vai",
    )
    assertEquals(emptyList<String>(), yes.filter { YesNo.parse(it) != true })
    val no = listOf("no", "no grazie", "non farlo", "annulla", "aspetta", "ok no", "sì anzi no", "lascia perdere", "mai")
    assertEquals(emptyList<String>(), no.filter { YesNo.parse(it) != false })
  }

  @Test
  fun yesNoRefusesTheAmbiguous() {
    assertNull(YesNo.parse(""))
    assertNull(YesNo.parse("che ore sono"))
    assertNull(YesNo.parse("forse"))
    // "sì" sotto una frase negativa vince il no: e' la scelta prudente.
    assertFalse(YesNo.parse("sì no aspetta")!!)
  }
}
