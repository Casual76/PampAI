package dev.pampa.pampai.core.assistant.runtime

import dev.pampa.pampai.core.assistant.receipts.RepeatWish
import dev.pampa.pampai.core.assistant.tools.Text

/**
 * Che cosa vuole la domanda che segue una risposta interrotta, per le azioni gia' partite li'. Due elenchi chiusi,
 * confrontati con la frase **intera** senza cortesie e punteggiatura. Tutto il resto, anche se sembra chiaro, chiede: le
 * parole libere non bastano a capirlo («mi fai un altro esempio?» non vuole un altro timer, «riprova» forse vuole la risposta).
 */
internal object RepeatWishes {

  private val goOn = phrases(
    "continua", "vai avanti", "prosegui", "continua la risposta", "finisci la risposta", "completa la risposta", "finisci di rispondere",
    "continua la storia", "continua il racconto", "vai avanti con la storia", "vai avanti con il racconto",
    "continua da dove eri rimasta", "riprendi da dove eri rimasta", "continua da dove ti eri fermata", "riprendi da dove ti eri fermata",
  )
  private val again = phrases("rifallo", "fallo di nuovo", "fallo un'altra volta", "ripeti l'azione", "rifai l'azione")
  private val courtesy = Regex("\\b(?:per favore|per piacere|per cortesia|grazie(?: mille)?|aria|ok|okay|va bene|dai|si|pure|adesso|ora)\\b")

  fun of(question: String): RepeatWish = when {
    // «Rifallo?» e' una domanda, non un ordine.
    '?' in question -> RepeatWish.UNCLEAR
    plain(question) in goOn -> RepeatWish.CONTINUE
    plain(question) in again -> RepeatWish.AGAIN
    else -> RepeatWish.UNCLEAR
  }

  /**
   * Vero se il messaggio salvato [message], letto senza le righe citate («> …»), dice solo di continuare. Di un messaggio salvato
   * non si sa quali parole erano della persona: serve solo a guardare piu' indietro, cioe' a chiedere di piu'. Che cosa vuole la
   * persona lo dice [of], sulle parole di adesso.
   */
  fun mayResume(message: String): Boolean =
    of(message.lineSequence().filterNot { it.startsWith('>') }.joinToString("\n")) == RepeatWish.CONTINUE

  private fun phrases(vararg all: String): Set<String> = all.mapTo(HashSet(), ::words)
  private fun words(text: String): String = Text.normalize(text).replace(Regex("[^a-z0-9]+"), " ").trim()
  private fun plain(question: String): String = words(words(question).replace(courtesy, " "))
}
