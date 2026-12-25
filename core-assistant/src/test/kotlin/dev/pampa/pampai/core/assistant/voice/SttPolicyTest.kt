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

  /** 2.0.1 · G1: il si' vale solo se tutta la frase e' un assenso; il no resta largo; il resto e' «non ho capito». */
  @Test
  fun yesNeedsTheWholeSentence() {
    val yes = listOf(
      "sì", "si", "Sì.", "Sì, grazie", "si grazie", "sì sì", "ok", "Ok Aria", "va bene", "va bene, grazie", "d'accordo", "D’accordo Aria!", "certo",
      "certo che sì", "certo, procedi pure", "sì cancella pure", "sì, chiamala", "vai pure", "ok procedi", "confermo", "sì, per favore", "fallo",
      "sì chiamalo", "ok vai", "sì chiama", "ok chiama", "Sì, chiama pure.", "vai vai", "si chiamalo", "ora sì", "Sì. Grazie.", "Va bene, chiamala pure.",
      "yes", "Yes, please", "yeah", "sure", "go ahead", "do it", "of course", "okay, thank you", "confirm",
    )
    val unclear = listOf(
      "ok ma alle sei", "sì però prima fammi vedere quali", "come si chiama?", "come si chiama", "certo che è tardi", "ma si può fare domani",
      "vai a casa", "ok ma solo quella di ieri", "sì ma domani", "quanti sono?", "si vede?", "esatto quale?", "certo, dopo", "sì, chiama Luca invece",
      "ok aspettiamo", "sicuro?", "sì?", "così così", "silenzio", "grazie Aria", "sì, anzi alle sette", "certo, però cambia il titolo", "sì forse domani",
      "cosa si cancella esattamente?", "si sente bene?", "se si può fare domani", "ok solo quello di oggi", "", "che ore sono", "forse",
      "si chiama", "Si chiama Aria", "si chiama così", "ora si chiama", "certo che si chiama", "si cancella", "ora si cancella", "si cancella subito",
      "si elimina", "si conferma", "ok si chiama", "va bene così", "ok così", "you sure", "Sì? Grazie.", "Sure? Thanks.", "sì chiama Aria",
      "chiama casa", "sì chiama casa", "ok gira qui", "vai dritto", "gira a destra", "metti più alta la radio", "Sì. Chiama anche Luca.", "Ok. Vai.",
      "sì sono in macchina", "aspettavo te, sì",
      "yes but tomorrow", "okay at six", "sure, which one?", "sure?", "what's his name?", "maybe", "yes, call Luke instead",
    )
    val no = listOf(
      "no", "no grazie", "non farlo", "annulla", "aspetta", "ok no", "sì anzi no", "sì però non farlo", "lascia perdere", "ferma", "mai", "si può annullare? no",
      "no aspetta", "no non lui", "Sì. No, aspetta.", "ferma, ho sbagliato",
      "do not", "of course not",
      "no thanks", "don't do it", "Don’t", "cancel", "wait", "never mind", "stop", "yes, no, wait",
    )
    assertTrue("la tavola chiesta: almeno 40 frasi", (yes + unclear + no).toSet().size >= 40)
    val wrong = yes.filter { YesNo.parse(it) != true }.map { "sì: $it" } + unclear.filter { YesNo.parse(it) != null }.map { "non capito: $it" } +
      no.filter { YesNo.parse(it) != false }.map { "no: $it" }
    assertEquals(emptyList<String>(), wrong)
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
