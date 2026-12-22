package dev.pampa.pampai.assist

/**
 * Le azioni di un'altra app che non si possono annullare, dal nome dello strumento: il catalogo dell'app non lo dichiara. Nel
 * dubbio si': un tasto rosso in piu' non fa danni, un'azione definitiva col tasto di sempre si'.
 *
 * Un nome puo' dire due cose («crea e invia»): basta una parola seria. Vale per l'italiano e l'inglese, per i verbi e i
 * sostantivi, e comunque siano unite le parole (`crea_invio`, `crea-invio`, `creaInvio`).
 */
internal object AzioniIrreversibili {
  /** Come cominciano le parole serie: «invi» prende «invia», «inviare», «invio». */
  private val serie = listOf(
    "elimin", "rimuov", "rimoz", "cancell", "svuot", "cestin", "spam", "distrugg", "distruz", "sovrascriv", "sostitu", "azzer", "ripristin",
    "invi", "mand", "inoltr", "spedi", "rispond", "rispost", "pubblic", "condivi", "trasmett", "trasmiss",
    "pagament", "acquist", "bonific", "trasfer", "abbon", "donaz", "prenot", "ordin", "revoc", "disattiv", "disinstall",
    "delet", "remov", "eras", "clear", "empt", "trash", "destroy", "purg", "wip", "overwrit", "replac", "reset", "discard", "truncat",
    "send", "forward", "repl", "publi", "shar", "broadcast", "submit", "invit",
    "payment", "purchas", "transf", "checkout", "order", "subscri", "unsubscri", "donat", "revok", "disabl", "uninstall", "terminat",
  )

  /** Parole troppo corte per valere come inizio: «paga» si', «pagina» no. */
  private val esatte = setOf("paga", "pagare", "compra", "comprare", "firma", "firmare", "chiama", "chiamare", "blocca", "bloccare", "pay", "buy", "sell", "sent", "post", "drop", "sign", "call", "book", "cancel")

  private val annullabili = setOf(
    "crea", "bozza", "prepara", "archivia", "aggiungi", "salva", "segna", "sposta", "etichetta", "rinomina", "create", "append", "rename",
  )

  private val STACCHI = Regex("[^A-Za-z0-9]+|(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")

  fun contiene(strumento: String): Boolean {
    // Fuori dall'alfabeto inglese il nome non si legge: nel dubbio vale come serio.
    if (strumento.any { it.code > 127 }) return true
    val parole = strumento.split(STACCHI).filter { it.isNotEmpty() }.map { it.lowercase() }
    return parole.none { it in annullabili } || parole.any { parola -> parola in esatte || serie.any(parola::startsWith) }
  }
}
