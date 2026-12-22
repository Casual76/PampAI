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

  /** Un messaggio salvato si legge senza le righe citate, che non decidono mai niente. */
  @Test fun aSavedMessageMayBeAResume() {
    for (text in listOf("Continua la storia", "Continua la storia\n\n> Nella casa viveva un gufo.", "Continua, per favore\n\n> Uno\n>\n> Due?\n>\n> […]", "> Prima il testo\n\nVai avanti"))
      assertTrue(text, RepeatWishes.mayResume(text))
    for (text in listOf("> Continua la storia", "Riassumi questo testo:\n\n> Continua", "Rifallo\n\n> Continua", "", ">", "Continua > poi"))
      assertFalse(text, RepeatWishes.mayResume(text))
  }

  private fun row(tool: String, args: String, outcome: ToolOutcome?, at: Long = 1) = OperationEntity("op-$args", 1, "1", 2, "a", args, tool, args, true, outcome?.name ?: "DISPATCHED", at, at)
  private fun call(tool: String, vararg args: Pair<String, String>) = ToolCall("c", tool, buildJsonObject { args.forEach { (key, value) -> put(key, value) } })

  /** Il foglio dice che cosa era già partito e che cosa partirebbe adesso; «era già partito» solo se è certo. */
  @Test fun theSheetSaysBeforeAndNow() {
    fun sheet(duration: String, vararg before: OperationEntity) = RepeatSheet.detail(RepeatDoubt(call("timer_crea", "durata" to duration), before.toList()))
    val sent = row("timer_crea", """{"durata":"600 secondi","etichetta":"PAROLA-PRIVATA"}""", ToolOutcome.ACCEPTED)
    val unknown = row("timer_crea", """{"durata":"5 min"}""", null)
    assertEquals(
      "Prima che la risposta si fermasse era già partito:\n• un timer (10 minuti), già inviato\nAdesso partirebbe:\n• un timer (1 ora e 30 minuti)", sheet("1 ora e 30", sent),
    )
    assertEquals(
      "Prima che la risposta si fermasse forse era già partito:\n• un timer (5 minuti), ma non so com'è finito\nAdesso partirebbe:\n• un timer", sheet("x", unknown),
    )
    assertEquals(
      "Prima che la risposta si fermasse era già partito:\n• un timer (10 minuti), già inviato\nForse era già partito anche:\n• un timer (5 minuti), ma non so com'è finito",
      RepeatSheet.already(RepeatDoubt(call("timer_crea"), listOf(sent, unknown))),
    )
    val many = sheet("x", *(1..5).map { row("timer_crea", """{"durata":"$it minuti"}""", ToolOutcome.COMPLETED) }.toTypedArray())
    assertTrue(many, many.contains("e altre 2") && many.contains("(5 minuti), già fatto") && !many.contains("(2 minuti)"))
  }

  /** Di ogni azione i campi che si riconoscono, riscritti dall'app; il testo libero mai, neanche con un campo dal nome giusto. */
  @Test fun theSheetShowsOnlyKnownFields() {
    val secret = "Codice del portone di prova 4821"
    fun shown(tool: String, known: Set<String>, vararg args: Pair<String, String>) =
      RepeatSheet.detail(RepeatDoubt(call(tool, *args), listOf(row(tool, "{}", ToolOutcome.COMPLETED))), known).substringAfter("Adesso partirebbe:\n• ")
    assertEquals("un promemoria (alle 18:30)", shown("promemoria_crea", emptySet(), "testo" to secret, "quando" to "alle 18:30"))
    assertEquals("una sveglia (alle 07:00)", shown("sveglia_crea", emptySet(), "ora" to "07:00", "etichetta" to secret))
    assertEquals("la torcia (accendere)", shown("torcia", emptySet(), "stato" to "on"))
    assertEquals("il volume (40%)", shown("volume", emptySet(), "livello" to "40"))
    assertEquals("un messaggio (Persona Inventata)", shown("messaggio_prepara", setOf("Persona Inventata"), "contatto" to "Persona Inventata", "testo" to secret))
    assertEquals("un messaggio", shown("messaggio_prepara", emptySet(), "contatto" to "Persona Inventata", "numero" to "0000000", "testo" to secret))
    assertEquals("aprire un'app (Maps)", shown("apri_app", setOf("Maps"), "nome" to "Maps"))
    val fields = listOf("testo", "titolo", "note", "durata", "durata_minuti", "ora", "quando", "inizio", "stato", "modo", "livello", "azione", "contatto", "a", "nome", "url", "mai_visto")
    fields.forEach { field -> shown("promemoria_crea", emptySet(), field to secret).let { assertFalse("$field: $it", it.contains("portone") || it.contains("4821")) } }
  }

  /** «Domani» detto un altro giorno: il foglio mostra il giorno di allora, non quello di adesso. */
  @Test fun theSheetReadsDaysFromWhenTheyWereSaid() {
    val zone = java.time.ZoneId.systemDefault()
    val said = java.time.LocalDate.of(2026, 3, 2).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    val text = RepeatSheet.already(RepeatDoubt(call("promemoria_crea"), listOf(row("promemoria_crea", """{"quando":"domani alle 18"}""", ToolOutcome.COMPLETED, said))))
    assertTrue(text, text.contains("martedì 3 marzo 2026 alle 18:00"))
  }

  /** La risposta dell'app a un comando rapido fermo: non è partito, e perché. */
  @Test fun theAppSaysWhyACommandDidNotStart() {
    val sent = RepeatDoubt(call("timer_crea"), listOf(row("timer_crea", """{"durata":"10 minuti"}""", ToolOutcome.ACCEPTED)))
    val unknown = RepeatDoubt(call("timer_crea"), listOf(row("timer_crea", "{}", null)))
    val refused = RepeatSheet.refusal(sent, asked = false)
    assertTrue(refused, refused.startsWith("Non è partito niente.") && refused.contains("era già partito questo comando: un timer (10 minuti).") && !refused.contains("forse"))
    assertTrue(RepeatSheet.refusal(unknown, asked = false).contains("forse era già partito questo comando: un timer."))
    assertTrue(RepeatSheet.refusal(sent, asked = true).startsWith("Non è partito"))
  }

  /** Dalla terza revisione: un codice dentro un testo libero non arriva sul foglio. */
  @Test fun reviewSheetDoorCode() {
    val marker = "4821"
    val sample = "Codice del portone di prova $marker"
    val output = RepeatSheet.detail(RepeatDoubt(call("promemoria_crea", "valore" to sample, "testo" to sample),
      listOf(row("promemoria_crea", """{"testo":"$sample"}""", ToolOutcome.COMPLETED))))
    assertFalse("visibile nel foglio: ${output.split(marker).size - 1} volte", output.contains(marker))
  }
}
