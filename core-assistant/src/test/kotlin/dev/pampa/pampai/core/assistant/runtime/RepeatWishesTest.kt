package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.db.OperationEntity
import dev.pampa.pampai.core.assistant.receipts.RepeatDoubt
import dev.pampa.pampai.core.assistant.receipts.RepeatWish
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Che cosa vuole la domanda dopo una risposta interrotta: due elenchi chiusi, a frase intera; il resto lo decide la persona.
 * Seconda revisione del 22/12: prima si cercavano parole dentro la frase, e «accendila di nuovo», «metti un altro timer» e
 * simili ripartivano da soli insieme a «mi fai un altro esempio?». Ora chiedono tutti.
 */
class RepeatWishesTest {
  private fun check(wish: RepeatWish, vararg questions: String) = questions.forEach { assertEquals(it, wish, RepeatWishes.of(it)) }

  @Test fun pureResume() = check(
    RepeatWish.CONTINUE,
    "Continua", "continua la storia", "Continua, per favore.", "Ok, vai avanti!", "Prosegui", "Aria, continua pure", "continua...", "Sì, continua",
    "Riprendi da dove eri rimasta", "Finisci la risposta", "Dai, continua il racconto, grazie mille",
  )

  @Test fun pureRedo() = check(
    RepeatWish.AGAIN,
    "rifallo", "Rifallo, grazie", "Fallo di nuovo!", "fallo un'altra volta", "Fallo un’altra volta", "Ripeti l'azione", "Ok, rifai l'azione",
  )

  @Test fun everythingElseAsks() = check(
    RepeatWish.UNCLEAR,
    // Le frasi della seconda revisione.
    "Mi fai un altro esempio?", "Continua per altri 10 minuti", "Continua, mi sono perso", "Vai avanti di una traccia",
    "mettine un'altra uguale", "ancora 10 minuti", "sì", "manda anche a Luca",
    // Sembrano chiare, ma dipende da che cosa era partito.
    "Accendila di nuovo", "Riaccendi la luce", "Rimetti il timer", "metti un altro timer", "Manda di nuovo il messaggio", "rifai l'evento",
    // Riprese con qualcosa in più, o che potrebbero parlare della musica.
    "Continua, ma non riaccenderla", "Continua e metti un altro timer", "Continua. Rifallo", "Continua la musica", "Riprendi", "Avanti", "Vai",
    "Vai avanti veloce", "Finisci", "Prosegui con il timer", "Continua a farlo", "Continua fino alle 8", "Non continuare", "Continua?",
    // Rifacimenti con un oggetto, una condizione o un dubbio.
    "Rifalla", "Rifallo più corto", "Rifallo domani", "Non rifallo", "Rifallo?", "Riprova", "Ok, riprova", "Riprova tra 5 minuti", "Riprova la storia", "Riprova e continua",
    "Fallo di nuovo ma in inglese", "Ripeti", "Ripeti la storia", "Ripetimi l'azione del film", "Di nuovo",
    "", "?", "Fatto?", "Accendi la luce", "Raccontami di nuovo la storia", "E poi?", "Dimmi di più",
  )

  private fun row(tool: String, args: String, outcome: ToolOutcome?) = OperationEntity("op-$args", 1, "1", 2, "a", args, tool, args, true, outcome?.name ?: "DISPATCHED", 1, 1)
  private fun call(tool: String, value: String) = ToolCall("c", tool, buildJsonObject { put("valore", value) })

  /** Il foglio dice che cosa era già partito e che cosa partirebbe adesso; mai un segreto. */
  @Test fun theSheetSaysBeforeAndNow() {
    fun sheet(value: String, vararg before: OperationEntity) = RepeatSheet.detail(RepeatDoubt(call("timer_crea", value), before.toList()))
    assertEquals(
      "Prima che la risposta si fermasse era già partito:\n• un timer (10 minuti), già inviato\nAdesso partirebbe:\n• un timer (600 secondi)",
      sheet("600 secondi", row("timer_crea", """{"durata":"10 minuti"}""", ToolOutcome.ACCEPTED)),
    )
    assertTrue(sheet("x", row("timer_crea", "{}", null)).contains("• un timer, ma non so com'è finito"))
    val many = sheet("x", *(1..5).map { row("timer_crea", """{"durata":"$it minuti"}""", ToolOutcome.COMPLETED) }.toTypedArray())
    assertTrue(many, many.contains("e altre 2") && many.contains("(5 minuti), già fatto") && !many.contains("(2 minuti)"))
    val secret = sheet("la password e' parola-di-prova-inventata", row("timer_crea", """{"nota":"la password e' altra-parola-inventata"}""", ToolOutcome.COMPLETED))
    assertFalse(secret, secret.contains("parola-di-prova") || secret.contains("altra-parola"))
    assertTrue(sheet("a".repeat(900)).length < 400)
  }
}
