package dev.pampa.pampai.core.assistant.chat

/**
 * La frase che Aria mette sotto il proprio nome quando la chat e' vuota.
 *
 * Cambia con l'ora — "cosa facciamo questa mattina?" alle otto non e' la stessa cosa a mezzanotte —
 * e cambia fra un'apertura e l'altra, perche' la stessa frase ripetuta ogni volta smette di essere
 * un saluto e diventa un'intestazione.
 *
 * Sta qui e non nella schermata perche' le fasce orarie sono l'unica parte con una risposta giusta
 * e una sbagliata, e si provano senza accendere Compose.
 */
object Greetings {

  /** Le fasce della giornata. I confini sono quelli del parlato, non quelli dell'orologio. */
  enum class Band { NOTTE, MATTINA, MEZZOGIORNO, POMERIGGIO, SERA }

  fun band(hour: Int): Band = when (hour) {
    in 5..11 -> Band.MATTINA
    in 12..13 -> Band.MEZZOGIORNO
    in 14..18 -> Band.POMERIGGIO
    in 19..22 -> Band.SERA
    else -> Band.NOTTE
  }

  /**
   * F12.pampai.6b3 (§ 4, C6) · I due spunti generali della fascia (DC-5): uno dal telefono (che parte subito, senza modello)
   * e uno di curiosita' o scrittura. Il meteo non c'e' piu' qui: e' lo spunto delle app collegate ([fromApps]).
   */
  fun general(band: Band): List<String> = when (band) {
    Band.MATTINA -> listOf("Timer di 10 minuti", "Spiegami un argomento in 5 punti")
    Band.MEZZOGIORNO -> listOf("Timer di 12 minuti per la pasta", "Idee veloci per il pranzo")
    Band.POMERIGGIO -> listOf("Timer di 25 minuti", "Aiutami a scrivere un messaggio")
    Band.SERA -> listOf("Svegliami alle 7", "Consigliami un film")
    Band.NOTTE -> listOf("Svegliami alle 7:30", "Raccontami una curiosità")
  }

  /** Lo spunto delle app collegate, per dominio, nell'ordine in cui si sceglie: vince la prima collegata. */
  val APP_SUGGESTIONS: List<Pair<String, String>> = listOf(
    "meteo" to "Che tempo fa domani?",
    "cv" to "Cosa ho di compiti per domani?",
    "bus" to "Quando passa il prossimo autobus?",
    "mail" to "Riassumi le mail di oggi",
    "fy" to "Cosa ho ascoltato di più questa settimana?",
    "notes" to "Quali note ho scritto ieri?",
    "archive" to "Quali file ho salvato di recente?",
  )

  /** Senza app collegate: una domanda che va col web. */
  const val NO_APPS_SUGGESTION: String = "Che tempo fa oggi?"

  /** Il quarto spunto: riapre l'ultima chat, **senza dire quale** (niente titoli sulla pagina vuota). */
  const val RESUME_LAST: String = "Riprendi l'ultima chat"

  /** Lo spunto delle app collegate ([domains]: i domini dei cataloghi montati), o [NO_APPS_SUGGESTION]. */
  fun fromApps(domains: Collection<String>): String =
    APP_SUGGESTIONS.firstOrNull { (domain, _) -> domain in domains }?.second ?: NO_APPS_SUGGESTION

  /**
   * F12.pampai.6b3 (§ 4, C6) · I suggerimenti della pagina vuota: i due generali della fascia, uno dalle app collegate e, se
   * c'e' una chat da riprendere ([hasLastChat]), «Riprendi l'ultima chat». Nessuna frase usa i ricordi, il profilo o i
   * titoli delle chat.
   */
  fun emptyPage(band: Band, domains: Collection<String>, hasLastChat: Boolean): List<EmptySuggestion> =
    general(band).map { EmptySuggestion.Ask(it) } + EmptySuggestion.Ask(fromApps(domains)) +
      listOfNotNull(EmptySuggestion.ResumeLast.takeIf { hasLastChat })

  fun lines(band: Band): List<String> = when (band) {
    Band.MATTINA -> listOf(
      "Cosa facciamo questa mattina?",
      "Buongiorno. Da dove cominciamo?",
      "Che si fa stamattina?",
      "Giornata lunga? Dimmi pure.",
    )
    Band.MEZZOGIORNO -> listOf(
      "Ora di pranzo. Cosa ti serve?",
      "Pausa. Da dove cominciamo?",
      "Che si fa a quest'ora?",
      "Mezza giornata fatta. Dimmi pure.",
    )
    Band.POMERIGGIO -> listOf(
      "Cosa facciamo questo pomeriggio?",
      "Buon pomeriggio. Da dove cominciamo?",
      "Che si fa nel pomeriggio?",
      "Il grosso è passato. Dimmi pure.",
    )
    Band.SERA -> listOf(
      "Cosa facciamo stasera?",
      "Buonasera. Cosa ti serve?",
      "Che si fa stasera?",
      "Serata tranquilla? Dimmi pure.",
    )
    Band.NOTTE -> listOf(
      // F12.pampai.6b3 (§ 4): «sveglio» presumeva il genere.
      "Ancora in piedi? Dimmi pure.",
      "È tardi. Cosa ti serve?",
      "Notte fonda. Da dove cominciamo?",
      "A quest'ora si fa piano. Che si fa?",
    )
  }

  /**
   * La frase di questa apertura. [pick] e' un numero qualsiasi — nella schermata un casuale tenuto
   * in `remember`, nei test un indice — cosi' la frase resta ferma finche' la pagina resta aperta.
   */
  fun greeting(hour: Int, pick: Long): String {
    val lines = lines(band(hour))
    return lines[(Math.floorMod(pick, lines.size.toLong())).toInt()]
  }
}

/** F12.pampai.6b3 (§ 4) · Un suggerimento della pagina vuota: una domanda da mandare, o «Riprendi l'ultima chat». */
sealed interface EmptySuggestion {
  /** Il testo del tasto. */
  val label: String

  /** Una domanda che parte al tocco (o va nel campo, con Aria al lavoro). */
  data class Ask(val text: String) : EmptySuggestion {
    override val label: String get() = text
  }

  /** Riapre l'ultima chat non temporanea per `updatedAtMillis`, senza dire quale. */
  data object ResumeLast : EmptySuggestion {
    override val label: String get() = Greetings.RESUME_LAST
  }
}
