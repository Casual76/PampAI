package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.pampa.pampai.core.assistant.receipts.RepeatDoubt
import dev.pampa.pampai.core.assistant.receipts.RepeatWish
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Che cosa vuole la domanda dopo una risposta interrotta: nel dubbio decide la persona. */
class RepeatWishesTest {
  private fun check(wish: RepeatWish, vararg questions: String) = questions.forEach { assertEquals(it, wish, RepeatWishes.of(it)) }

  @Test fun goingOnIsNotRepeating() = check(
    RepeatWish.CONTINUE,
    "Continua", "continua la storia", "Continua, per favore.", "Ok, vai avanti!", "Prosegui con il racconto", "Riprendi da dove eri rimasta",
    "Finisci la risposta", "Avanti", "E poi?", "Vai", "Aria, continua pure", "continua...",
  )

  @Test fun askingAgainIsExplicit() = check(
    RepeatWish.AGAIN,
    "Accendila di nuovo", "Riaccendi la luce", "Rifallo", "Rimetti il timer", "metti un altro timer", "Spegnila un'altra volta",
    "Manda di nuovo il messaggio", "Aprila ancora una volta", "rifai l'evento",
  )

  @Test fun everythingElseIsUnclear() = check(
    RepeatWish.UNCLEAR,
    "", "Sì", "Fatto?", "Accendi la luce", "Raccontami di nuovo la storia", "Rifai la storia", "Non accenderla di nuovo",
    "Continua, ma non riaccenderla", "Continua e metti un altro timer", "Continua la storia e poi spegni tutto", "E poi metti un timer",
    "Termina il timer", "Continua la musica", "Cerca di nuovo", "Accendila di nuovo e cerca una ricetta", "Dimmi di più", "Riprova",
    "Perché si è spenta?", "Ripeti", "Spiegami meglio il punto 2",
  )

  /** Il foglio dice quale azione e perche' si chiede; mai un segreto. */
  @Test fun theSheetSaysWhich() {
    fun doubt(name: String, value: String, same: Boolean = true, concluded: Boolean = true) =
      RepeatWishes.confirmation(RepeatDoubt(ToolCall("c", name, buildJsonObject { put("valore", value) }), same, concluded))
    assertEquals("Ripetere questa azione?" to "Azione: un timer (10 minuti).\nL'avevo già fatta prima che la risposta si fermasse.", doubt("timer_crea", "10 minuti"))
    assertTrue(doubt("cv_apri", "x", concluded = false).second.startsWith("Azione: cv apri (x).\nEra già partita"))
    assertEquals("Fare anche questa azione?", doubt("timer_crea", "5 minuti", same = false).first)
    assertFalse(doubt("nota_finta", "la password e' parola-di-prova-inventata").second.contains("parola-di-prova"))
    assertTrue(doubt("nota_finta", "a".repeat(900)).second.length < 260)
  }
}
