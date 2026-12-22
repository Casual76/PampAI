package dev.pampa.pampai.core.assistant.prompt

import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.tools.ACTIONS_OFF
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.Text
import dev.pampa.pampai.core.assistant.tools.calc.ItalianNumbers
import dev.pampa.pampai.core.assistant.tools.device.Durations
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * I comandi che non hanno bisogno di un modello: "timer di 10 minuti", "accendi la torcia",
 * "che ore sono". Riconosciuti qui, con regole a frase intera, vanno dritti allo strumento e la
 * risposta e' un modello di frase: niente rete, niente chiavi, niente attesa.
 *
 * La regola d'oro e' la precisione, non la copertura: una frase che si capisce solo a meta' (o
 * che chiede due cose, o un ragionamento, o che si puo' leggere in due modi) torna `null` e la
 * domanda prende la strada normale. Sbagliare qui vuol dire fare una cosa che l'utente non ha
 * chiesto; mancare un colpo costa solo un secondo in piu'.
 *
 * Dove c'e' testo libero (l'etichetta del timer, il nome dell'app) passano solo parole corte e semplici: il resto della
 * frase potrebbe essere una seconda richiesta, che cosi' andrebbe persa.
 */
object QuickCommands {

  enum class Kind { TIMER, ALARM, NEXT_ALARM, TORCH, VOLUME, RINGER, DND, OPEN_APP, BATTERY, TIME, DATE, CALC, MUSIC }

  /**
   * Un comando riconosciuto: lo strumento da chiamare (null per quelli che si rispondono da soli,
   * come l'ora) e i suoi argomenti, gia' nella forma che lo strumento si aspetta.
   */
  data class Match(val kind: Kind, val tool: String?, val args: Map<String, String> = emptyMap()) {
    /** Vero se lo strumento cambia qualcosa sul telefono: rifarlo due volte non e' innocuo. */
    val acts: Boolean get() = kind in ACTIONS
  }

  /**
   * Com'e' andato un comando rapido dopo lo strumento. Le due strade sono separate apposta: chi
   * chiama non deve mai mandare al modello un comando che ha gia' fatto qualcosa, perche' il
   * modello lo rifarebbe (due timer, due brani saltati).
   */
  sealed interface Outcome {
    /** Fatto, o risposto: questa e' la risposta, e la domanda finisce qui. */
    data class Answer(val text: String) : Outcome

    /**
     * Lo strumento non ha fatto niente (un errore, le azioni spente, una conferma negata): il
     * modello, se c'e', sa spiegare cosa fare; senza modello (nessuna chiave) basta [fallback].
     */
    data class NotDone(val fallback: String) : Outcome
  }

  /** Le frasi piu' lunghe di cosi' raramente sono solo un comando. */
  private const val MAX_CHARS = 70

  private val END = charArrayOf('?', '!', '.', ' ')

  /** Parole che legano due richieste o chiedono un ragionamento: con queste decide il modello. */
  private val compound = Regex("\\b(poi|dopo|anche|inoltre|oppure|se|quando|perche|come mai|ma|pero|invece|mentre|finche|appena)\\b")

  private val politePrefix = Regex("^(?:(?:ehi|ei|hey|ok|ciao)\\s+)?(?:aria\\s+)?(?:(?:per favore|per piacere|per cortesia|perfavore)\\s+)?(?:(?:puoi|potresti|riesci a|mi puoi|me lo|dai|vorrei|voglio)\\s+)?(?:mi\\s+)?")
  /** Una richiesta detta come domanda: "mi metti...?", "puoi...?". */
  private val asksToDo = Regex("^(?:(?:ehi|ei|hey|ok|ciao)\\s+)?(?:aria\\s+)?(?:mi\\s+|me lo\\s+|puoi|potresti|riesci)")
  private val vocative = Regex("^(?:(?:ehi|ei|hey|ok|ciao)\\s+)?aria\\s*,\\s*", RegexOption.IGNORE_CASE)
  private val politeSuffix = Regex("\\s+(?:per favore|per piacere|per cortesia|perfavore|grazie(?:\\s+mille)?|aria|subito|dai)$")

  // La cortesia separata da una virgola e' cortesia, non una seconda richiesta: "accendi la
  // torcia, grazie" e' un comando solo. Ogni altra virgola resta un segnale per il modello.
  private val courtesyTail = Regex("\\s*,\\s*(?:grazie(?:\\s+mille)?|per favore|per piacere|per cortesia|perfavore|dai|aria)$", RegexOption.IGNORE_CASE)
  private val courtesyHead = Regex("^(?:per favore|per piacere|per cortesia|perfavore)\\s*,\\s*", RegexOption.IGNORE_CASE)

  // Segni dentro la frase che la dividono in due: con loro decide il modello. Restano "7.15", "1:30" e "H&M".
  private val inner = Regex("[?!;()\"«»“”…–—\\n]|[.:+&/-](?=\\s)|(?<=\\s)[.:+&/-]")

  /**
   * Il verbo di una domanda cortese: "mi dici che ore sono", "sai dirmi che giorno e'". Vale solo
   * davanti alle domande chiuse (ora, data, batteria, sveglia): "sai accendere la torcia?" chiede
   * se Aria ne e' capace, e quella la lascia al modello.
   */
  private val askLead = Regex("^(?:sai dirmi|sapresti dirmi|sai dire|sapresti dire|dici|diresti|dimmi|dirmi|dire|sai|sapresti)\\s+")

  // Le durate: "10 minuti", "un'ora e mezza", "1 ora e 30", "45 secondi", "1:30". Dopo la "e" solo un'unita' piu' piccola:
  // "10 minuti e 5 minuti" sono due timer, "10 minuti e 30" non si sa.
  private const val AMOUNT = "\\d+(?:[.,]\\d+)?\\s*"
  private const val MINUTES = "(?:minuti|minuto|min|m)"
  private const val SECONDS = "(?:\\s+e\\s+(?:$AMOUNT|un\\s+)(?:secondi|secondo|sec|s))?"
  private const val DURATION = "(?:\\d{1,2}:\\d{2}(?::\\d{2})?" +
    "|(?:$AMOUNT|un'|una?\\s+|mezz['\\s]|mezza\\s+)(?:ore|ora)(?:\\s+e\\s+\\d{1,2}|(?:\\s+e\\s+(?:mezz[oa]|(?:$AMOUNT|un\\s+)$MINUTES))?$SECONDS)" +
    "|${AMOUNT}h(?:\\s+e\\s+$AMOUNT$MINUTES)?$SECONDS" +
    "|(?:$AMOUNT|un\\s+)(?:minuti|minuto)(?:\\s+e\\s+mezzo|$SECONDS)" +
    "|$AMOUNT(?:min|m)$SECONDS" +
    "|(?:$AMOUNT|un\\s+)(?:secondi|secondo|sec|s))"

  private val timer = Regex(
    "^(?:(?:impost\\w*|mett\\w*|avvi\\w*|fai partire|far partire|fammi partire|cre\\w*|parti con|sett\\w*|fammi)\\s+)?(?:un\\s+|il\\s+)?(?:timer|conto alla rovescia|countdown)\\s+(?:di\\s+|da\\s+|per\\s+)?($DURATION)(?:\\s+per\\s+(.+))?$",
  )
  private val timerTail = Regex("^(?:(?:impost\\w*|mett\\w*|avvi\\w*|fai partire|cre\\w*)\\s+)?($DURATION)\\s+di\\s+timer$")

  private const val ARTICLE = "(?:la |il |lo |le |i |gli |un |una |l['\\s]|un')"

  /**
   * L'etichetta di un timer: una parola ("la pasta"), due ("le uova sode"), due con una preposizione ("la pasta al forno"), o un
   * verbo col suo nome ("fare la doccia"). Quelle che dicono un momento o un'altra richiesta le scarta [timerLabel].
   */
  private val label = Regex("^($ARTICLE)?([a-z]{2,20}(?: (?:(?:di|del|dello|della|dei|degli|delle|al|allo|alla|ai|alle|in|nel|nella) )?[a-z]{2,20})?)$")
  private val verbLabel = Regex("^[a-z]{1,17}(?:[aei]re|rre|[aei]rmi) $ARTICLE[a-z]{2,20}$")

  /** Un ordine ad Aria, anche con un pronome attaccato ("dimmi", "chiamare", "ricordarmelo"): in un'etichetta e' una seconda richiesta. */
  private const val ORDERS = "chiam|telefon|mand|invi|scriv|rispond|avvis|avvert|ricord|spieg|mostr|trov|cerc|chied|calcol|traduc|riassum|raccont|suggeri|" +
    "consigli?|apr|chiud|accend|spegn|alz|abbass|togl|aggiung|cancell|elimin|annull|ferm|blocc|ripet|svegli?|riproduc|impost"
  private const val PRONOUN = "(?:mi|ti|ci|vi|lo|la|li|le|ne|gli|(?:me|te|ce|glie)l[oaie])"
  private val order = Regex("^(?:(?:$ORDERS)(?:[aeio]|sci|[aei]re|(?:[aei]r?|sci)$PRONOUN)?|leggi(?:mi)?|dire|dir$PRONOUN|d[ia]mmi|fammi|[a-z]*[aeir](?:me|te|ce|glie)l[oaie])$")

  /** Una cosa che si chiede ad Aria ("per la ricetta"), una parola di domanda o di cortesia. */
  private val asked = ("chi cosa che quanto quanta quanti quante quale quali dove come favore cortesia piacere ricetta ricette storia storie meteo notizie musica " +
    "canzone canzoni foto messaggio messaggi domanda risposta informazioni info ingredienti dosi calorie istruzioni consigli idee aiuto traduzione significato " +
    "timer sveglia promemoria volume torcia").split(' ').toSet()

  /** Da soli e senza articolo sono una persona ("per te"), non un'etichetta. */
  private val pronouns = "me te noi voi lui lei loro tutti tutto questo questa quello quella".split(' ').toSet()

  /** Una parola che da sola dice quando. Un numero in lettere puo' essere un'ora ("per le sette"). */
  private val whenWord = Regex(
    "oggi|ieri|domani|dopodomani|domattina|stamattina|stamani|stamane|stasera|stanotte|mattin[ao]|mattinata|pomeriggio|sera|serata|notte|giorno|mezzogiorno|mezzanotte" +
      "|mezz[ao]|quart[oi]|primo|circa|am|pm|lun(?:edi)?|mar(?:tedi)?|mer(?:coledi)?|gio(?:vedi)?|ven(?:erdi)?|sab(?:ato)?|dom(?:enica)?" +
      "|gen(?:naio)?|feb(?:braio)?|marzo|apr(?:ile)?|mag(?:gio)?|giu(?:gno)?|lug(?:lio)?|ago(?:sto)?|set(?:t|tembre)?|ott(?:obre)?|nov(?:embre)?|dic(?:embre)?" +
      "|(?:(?:vent|trent|quarant|cinquant)[ai]?)?(?:un[oa]|due|tre|quattro|cinque|sei|sette|otto|nove)|venti|trenta|quaranta|cinquanta" +
      "|dieci|undici|dodici|tredici|quattordici|quindici|sedici|diciassette|diciotto|diciannove",
  )

  /** I momenti che non dicono un giorno o un'ora precisi. */
  private val vagueTimes = ("ora ore adesso subito dopo prima presto tardi sempre ancora nuovo settimana settimane mese mesi anno weekend minuto minuti alba tramonto " +
    "natale vigilia capodanno epifania pasqua pasquetta ferragosto prossimo prossima").split(' ').toSet()

  private const val CLOCK = "(\\d{1,2}(?:[:.]\\d{2})?(?:\\s+e\\s+(?:mezza|mezzo|un quarto))?|mezzogiorno|mezzanotte)"
  private const val DAY = "(?:domani mattina|domattina|domani)"
  private const val DAY_PART = "(del mattino|di mattina|della mattina|del pomeriggio|di pomeriggio|di sera|della sera|stasera|di notte|della notte|stanotte)"
  private val alarm = Regex(
    "^(?:svegliami|(?:impost\\w*|mett\\w*|cre\\w*|punt\\w*|sett\\w*)\\s+(?:una\\s+|la\\s+)?sveglia|sveglia)(?:\\s+$DAY)?\\s+(?:alle|per le|a le|all')\\s*$CLOCK(?:\\s+$DAY_PART)?(?:\\s+$DAY)?$",
  )
  private val morningDay = Regex("\\b(domattina|domani mattina)\\b")
  private val tomorrowWord = Regex("\\b(domani|domattina)\\b")

  private val nextAlarm = Regex(
    "^(?:a che ora (?:e|suona|ho) la (?:mia )?(?:prossima )?sveglia|quando suona la (?:mia )?(?:prossima )?sveglia|(?:ho|c e|c'e) (?:una |delle |la )?svegli[ae](?: (?:per )?domani| impostat[ae])?|(?:qual e |dimmi )?(?:la )?prossima sveglia)$",
  )

  // Solo la torcia chiamata per nome: "la luce", "la lampada", "il flash" possono essere la luce
  // di casa, una lampada smart o il flash della fotocamera, e li' decide il modello.
  private val torch = Regex("^(accend\\w*|attiv\\w*|speg\\w*|disattiv\\w*)\\s+(?:la\\s+)?torcia(?:\\s+del telefono)?$")
  private val torchState = Regex("^torcia\\s+(on|off|accesa|spenta)$")

  private val volumeStep = Regex("^(alz\\w*|abbass\\w*|aument\\w*|diminui\\w*)\\s+(?:un po'?\\s+)?(?:il\\s+)?volume(?:\\s+(?:della musica|dei media|dei contenuti multimediali))?(?:\\s+un po'?)?$")
  private val volumeLevel = Regex("^(?:(?:mett\\w*|impost\\w*|port\\w*)\\s+)?(?:il\\s+)?volume\\s+(?:a|al|allo)\\s+(\\d{1,3}|massimo|zero|minimo)(?:\\s*(?:percento|per cento))?$")
  private val volumeShort = Regex("^volume\\s+(su|giu|piu|meno|\\d{1,3})$")

  // La suoneria solo con un verbo e un oggetto: "in silenzioso" o "la vibrazione" da soli sono
  // un frammento (la risposta a una domanda di prima, un pezzo di frase), non un ordine. E niente
  // "togli la vibrazione": dal silenzioso riaccenderebbe la suoneria, e non e' detto che lo voglia.
  private const val SILENT = "(?:silenzioso|modalita silenziosa|modalita silenzioso)"
  private const val VIBRATE = "(?:vibrazione|modalita vibrazione)"
  private val ringer = Regex(
    "^(?:metti|mettimi|imposta)\\s+(?:il\\s+telefono\\s+|il\\s+cellulare\\s+)?(?:in|a)\\s+($SILENT|$VIBRATE)$" +
      "|^(?:attiva|metti|imposta)\\s+(?:la|il)\\s+($SILENT|$VIBRATE)$" +
      "|^(togli(?:\\s+il)?\\s+silenzioso|disattiva\\s+il\\s+silenzioso|riattiva\\s+la\\s+suoneria)$",
  )

  private val dnd = Regex("^(attiv\\w*|accend\\w*|mett\\w*|disattiv\\w*|speg\\w*|togli\\w*)\\s+(?:il\\s+|la\\s+modalita\\s+)?non disturbare$")

  private val openApp = Regex("^(?:apri|aprimi|aprire|apra|lancia|lanciami|lanciare|avvia|avviami|avviare)\\s+(?:l'app\\s+|l app\\s+|app\\s+|l'applicazione\\s+|la\\s+|il\\s+|lo\\s+|l')?([a-z0-9][a-z0-9 .'-]{1,28})$")

  /** Parole che dicono "non un'app": una pagina, un link, un file, un contatto. */
  private val notAnApp = Regex("\\b(pagina|sito|link|file|documento|foto|immagine|chat|conversazione|messaggio|mail|email|notific\\w*|impostazion\\w*|impostazioni|porta|finestra|questo|questa|quello|quella|http|www|un|una|il mio|la mia|mappa di|ultima|ultimo|musica|timer|sveglia|canzone|brano|playlist|radio|torcia|volume)\\b")

  private val battery = Regex("^(?:quanta\\s+)?batteria(?:\\s+(?:ho|mi resta|mi rimane|rimasta|c e|c'e|residua))?$|^quanta batteria (?:ho|mi (?:e |resta |rimane )?(?:rimasta)?|c'e|c e|resta|rimane)$|^(?:a )?quanto (?:sta|e|ho) (?:la )?batteria$|^(?:livello|stato) (?:della )?batteria$|^(?:quanto e|a che punto e) carico il telefono$")

  private val time = Regex("^(?:che ore sono|che ora e|che ora sono|l'ora|l ora|ora esatta|che ore si sono fatte)$")
  private val date = Regex("^(?:che giorno e(?: oggi)?|oggi che giorno e|che data e(?: oggi)?|qual e la data di oggi|quanti ne abbiamo(?: oggi)?|che giorno e della settimana|la data di oggi|che giorno siamo(?: oggi)?)$")

  // La musica solo con un nome che dica "musica": "la prossima", "salta", "pausa" da soli in una
  // conversazione sono la prossima domanda di un quiz o una pausa dallo studio, non un brano.
  private const val TRACK = "(?:la musica|la canzone|il brano|la traccia|questa canzone|questo brano)"
  private val musicPause = Regex("^(?:metti\\s+)?in\\s+pausa\\s+$TRACK$|^(?:ferma|stoppa|interrompi)\\s+$TRACK$|^pausa\\s+$TRACK$")
  private val musicPlay = Regex("^(?:riprendi|fai ripartire|riparti con|rimetti)\\s+$TRACK$")
  private val musicNext = Regex("^(?:(?:metti|passa a|passa alla|vai alla|vai al)\\s+)?(?:la\\s+|il\\s+)?(?:prossim[oa]|successiv[oa])\\s+(?:canzone|brano|traccia)$|^(?:canzone|brano|traccia)\\s+successiv[oa]$|^(?:salta|cambia)\\s+(?:questa\\s+|questo\\s+)?(?:canzone|brano|traccia)$")
  private val musicPrevious = Regex("^(?:(?:metti|torna a|torna alla|torna al|vai alla|vai al)\\s+)?(?:la\\s+|il\\s+)?(?:canzone|brano|traccia)\\s+(?:precedente|di prima)$")

  private val calcPrefix = Regex("^(?:quanto fa|quanto e|calcola|calcolami|fammi il calcolo|risultato di)\\s+", RegexOption.IGNORE_CASE)
  private val calcBody = Regex("^[0-9+\\-*/x×÷^().,%\\s]+$")
  private val twoSums = Regex("[,.]\\s|\\d\\s+(?!\\d{3}(?!\\d))\\d")
  private val strongOperator = Regex("[+*×÷^]|\\d\\s*x\\s*\\d")

  /**
   * La domanda e' un comando rapido? `null` = no, se ne occupa il modello. [now] serve alle
   * sveglie: "svegliami domani alle 11" detto alle 10 non si puo' fare con l'app Orologio (che
   * imposta la prossima occorrenza di quell'ora, cioe' oggi), quindi lo decide il modello.
   * [isApp] dice se un'app installata si chiama proprio cosi': senza, un nome di piu' parole
   * ("spotify jazz") va al modello.
   */
  fun match(question: String, now: LocalTime = LocalTime.now(), isApp: (String) -> Boolean = { false }): Match? {
    // "Aria, ..." e' un vocativo, non una seconda richiesta: la virgola dopo il nome non conta.
    var raw = question.trim().trimEnd(*END).replace(vocative, "")
    repeat(2) { raw = raw.replace(courtesyTail, "").trimEnd(*END) }
    raw = raw.replace(courtesyHead, "")
    if (raw.isEmpty() || raw.length > MAX_CHARS || raw.contains('\n')) return null
    calc(raw)?.let { return it }
    if (raw.contains(',') || inner.containsMatchIn(raw)) return null
    // Le lettere che la pulizia butterebbe via possono essere il resto della richiesta.
    if (raw.any { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }) return null
    val text = clean(raw) ?: return null
    // Le domande chiuse prima delle parole che legano: sono frasi intere senza pezzi liberi, e in
    // "quando suona la sveglia" il "quando" e' la domanda, non un secondo pezzo.
    closedQuestion(text)?.let { return it }
    if (compound.containsMatchIn(text)) return null

    timer.find(text)?.let { m ->
      val seconds = Durations.parseSeconds(m.groupValues[1])?.takeIf { it in 1..24 * 3600 } ?: return null
      val args = mutableMapOf("durata" to m.groupValues[1])
      m.groupValues[2].trim().takeIf { it.isNotEmpty() }?.let { words ->
        // "Timer di 10 minuti per la pasta?" chiede se bastano; "mi metti un timer...?" e' cortesia.
        if (question.trim().endsWith('?') && !asksToDo.containsMatchIn(Text.normalize(question))) return null
        args["etichetta"] = asWritten(raw, timerLabel(words) ?: return null)
      }
      return Match(Kind.TIMER, "timer_crea", args).takeIf { seconds > 0 }
    }
    timerTail.find(text)?.let { m ->
      Durations.parseSeconds(m.groupValues[1])?.takeIf { it in 1..24 * 3600 } ?: return null
      return Match(Kind.TIMER, "timer_crea", mapOf("durata" to m.groupValues[1]))
    }
    alarm.find(text)?.let { m ->
      val at = alarmTime(m.groupValues[1], m.groupValues[2], morningDay.containsMatchIn(text)) ?: return null
      // Mezzanotte di domani e' l'inizio o la fine? Come per gli strumenti, non si indovina.
      if (tomorrowWord.containsMatchIn(text) && (at.isAfter(now) || m.groupValues[1] == "mezzanotte")) return null
      return Match(Kind.ALARM, "sveglia_crea", mapOf("ora" to at.toString()))
    }

    torch.find(text)?.let { m ->
      val on = m.groupValues[1].startsWith("acc") || m.groupValues[1].startsWith("attiv")
      return Match(Kind.TORCH, "torcia", mapOf("stato" to if (on) "on" else "off"))
    }
    torchState.find(text)?.let { m ->
      return Match(Kind.TORCH, "torcia", mapOf("stato" to if (m.groupValues[1] in setOf("on", "accesa")) "on" else "off"))
    }

    volumeStep.find(text)?.let { m ->
      val up = m.groupValues[1].startsWith("alz") || m.groupValues[1].startsWith("aument")
      return Match(Kind.VOLUME, "volume", mapOf("livello" to if (up) "su" else "giu"))
    }
    volumeLevel.find(text)?.let { m ->
      val level = when (val v = m.groupValues[1]) {
        "massimo" -> "massimo"
        "zero", "minimo" -> "muto"
        else -> v.toIntOrNull()?.takeIf { it in 0..100 }?.toString() ?: return null
      }
      return Match(Kind.VOLUME, "volume", mapOf("livello" to level))
    }
    volumeShort.find(text)?.let { m ->
      val level = when (val v = m.groupValues[1]) {
        "su", "piu" -> "su"
        "giu", "meno" -> "giu"
        else -> v.toIntOrNull()?.takeIf { it in 0..100 }?.toString() ?: return null
      }
      return Match(Kind.VOLUME, "volume", mapOf("livello" to level))
    }

    ringer.find(text)?.let { m ->
      val phrase = m.groupValues[1].ifEmpty { m.groupValues[2] }.ifEmpty { m.groupValues[3] }
      val mode = when {
        phrase.startsWith("togli") || phrase.startsWith("disattiva") || phrase.startsWith("riattiva") -> "normale"
        phrase.contains("vibrazione") -> "vibrazione"
        else -> "silenzioso"
      }
      return Match(Kind.RINGER, "modalita_suoneria", mapOf("modo" to mode))
    }

    dnd.find(text)?.let { m ->
      val verb = m.groupValues[1]
      val on = verb.startsWith("attiv") || verb.startsWith("accend") || verb.startsWith("mett")
      return Match(Kind.DND, "non_disturbare", mapOf("stato" to if (on) "on" else "off"))
    }

    if (musicPause.matches(text)) return Match(Kind.MUSIC, "musica_controllo", mapOf("azione" to "pausa"))
    if (musicPlay.matches(text)) return Match(Kind.MUSIC, "musica_controllo", mapOf("azione" to "riproduci"))
    if (musicNext.matches(text)) return Match(Kind.MUSIC, "musica_controllo", mapOf("azione" to "avanti"))
    if (musicPrevious.matches(text)) return Match(Kind.MUSIC, "musica_controllo", mapOf("azione" to "indietro"))

    openApp.find(text)?.let { m ->
      val name = m.groupValues[1].trim()
      if (notAnApp.containsMatchIn(name) || name.split(' ').size > 3) return null
      if (' ' in name && !isApp(name)) return null
      return Match(Kind.OPEN_APP, "apri_app", mapOf("nome" to name))
    }
    return null
  }

  /** L'etichetta scritta dopo "per", senza l'articolo. `null` se dice un momento, o se puo' essere un'altra richiesta. */
  private fun timerLabel(words: String): String? {
    val short = label.find(words)
    val name = short?.groupValues?.get(2) ?: words.takeIf { verbLabel.matches(it) } ?: return null
    // In mezzo c'e' solo una preposizione o un articolo.
    val ends = name.split(' ', '\'').let { listOf(it.first(), it.last()) }
    if (short != null && short.groupValues[1].isEmpty() && name in pronouns) return null
    return name.takeIf { ends.none { word -> word in asked || order.matches(word) || saysWhen(word) } }
  }

  /**
   * Vero se [word] e' un giorno, un mese, un'ora o una parte del giorno, anche in lettere: un timer "per lunedi'" o "per le sette"
   * non deve partire adesso.
   */
  private fun saysWhen(word: String): Boolean = word in vagueTimes || whenWord.matches(word)

  /** [name] con gli accenti della persona: "tè verde", non "te verde". */
  private fun asWritten(raw: String, name: String): String =
    raw.split(Regex("[\\s'’]+")).windowed(name.count { it == ' ' } + 1).lastOrNull { Text.normalize(it.joinToString(" ")) == name }
      ?.joinToString(" ")?.lowercase(Locale.ITALIAN) ?: name

  /** Le domande a frase chiusa: che ore sono, che giorno e', quanta batteria, quando suona la sveglia. */
  private fun closedQuestion(text: String): Match? {
    for (candidate in listOf(text, text.replace(askLead, ""))) {
      if (nextAlarm.matches(candidate)) return Match(Kind.NEXT_ALARM, "sveglia_prossima")
      if (time.matches(candidate)) return Match(Kind.TIME, null)
      if (date.matches(candidate)) return Match(Kind.DATE, null)
      if (battery.matches(candidate)) return Match(Kind.BATTERY, "batteria")
    }
    return null
  }

  /**
   * L'ora di una sveglia, solo se non ci sono dubbi. "Alle 3" sono le 3 o le 15? Da 1 a 11,
   * senza "di mattina", "di pomeriggio", "di sera", "di notte" (o "domattina") e senza una forma
   * a 24 ore ("07:00", "15", "mezzogiorno"), lo decide il modello, che vede la conversazione e
   * puo' chiedere: una sveglia sbagliata di dodici ore e' peggio di un secondo di attesa.
   */
  private fun alarmTime(clock: String, said: String, morning: Boolean): LocalTime? {
    val part = listOf("mattin", "pomeriggio", "sera", "notte").firstOrNull { it in said } ?: if (morning) "mattin" else null
    // "Domattina alle 7 di sera" si contraddice: meglio chiedere.
    if (morning && part != "mattin") return null
    if (part == null && clock.takeWhile { it.isDigit() } in doubtfulHours) return null
    return Dates.parseTime((if (clock.startsWith("mezz")) clock else "alle $clock") + (part?.let { " di ${if (it == "mattin") "mattina" else it}" } ?: ""))
  }

  private val doubtfulHours = (1..11).map { it.toString() }.toSet()

  /** "quanto fa 12*7", "15% di 80" no (lo fa il modello), "3 + 4" si'. */
  private fun calc(raw: String): Match? {
    val prefixed = calcPrefix.find(raw)
    val body = (if (prefixed != null) raw.substring(prefixed.range.last + 1) else raw).trim().trimEnd('=').trim()
    if (body.isEmpty() || !calcBody.matches(body) || body.none { it.isDigit() }) return null
    // Senza "quanto fa" serve un operatore che non si confonda con una data (12/05) o un numero (-3).
    // "2+2, 3+3" e "2+2 5+5" sono due conti; "1 000 + 5" resta uno.
    if (twoSums.containsMatchIn(body)) return null
    if (prefixed == null && !strongOperator.containsMatchIn(body)) return null
    if (prefixed != null && body.none { it in "+-*/x×÷^%" }) return null
    // Due passaggi: in "2x3x4" il secondo "x" condivide la cifra con il primo match.
    val expression = body.replace(Regex("(\\d)\\s*x\\s*(\\d)"), "$1*$2").replace(Regex("(\\d)\\s*x\\s*(\\d)"), "$1*$2")
    // "1.000 * 3": il punto delle migliaia si toglie qui, cosi' la risposta mostra il numero come e' stato letto. Se un
    // numero si puo' leggere in due modi ("1.500 * 0.15"), decide il modello.
    val numbers = ItalianNumbers.read(expression)?.takeIf { !it.doubtful } ?: return null
    return Match(Kind.CALC, "calcola", mapOf("espressione" to numbers.shown))
  }

  private fun clean(raw: String): String? {
    var text = Text.normalize(raw).replace(" :", ":")
    text = text.replace(politePrefix, "").trim()
    repeat(2) { text = text.replace(politeSuffix, "").trim() }
    return text.takeIf { it.isNotEmpty() }
  }

  private val hhmm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

  /** A dispatched action is never retried by falling through to the model. Typed evidence
   * owns its wording: an accepted clock intent does not prove a running timer or deadline. */
  fun outcome(match: Match, output: ToolOutput, now: ZonedDateTime): Outcome {
    val result = output.result ?: return outcome(match, output.text, now)
    if (!match.acts) return outcome(match, output.text, now)
    val fallback = when (result.outcome) {
      ToolOutcome.ACCEPTED -> "Comando inviato; esito non ancora verificato."
      ToolOutcome.COMPLETED -> "Operazione completata."
      ToolOutcome.PARTIAL -> "Operazione completata solo in parte. Non la ripeto automaticamente."
      ToolOutcome.UNCERTAIN -> "Comando inviato, ma esito non verificabile. Non lo ripeto automaticamente."
      ToolOutcome.ERROR -> result.error?.message ?: "Operazione non riuscita."
    }
    return Outcome.Answer(output.text.trim().ifBlank { fallback })
  }

  /**
   * Com'e' finito il comando, dal risultato dello strumento ([output], null per quelli senza).
   *
   * La garanzia: [Outcome.NotDone] solo quando lo strumento **non** ha fatto niente (un `errore:`,
   * le azioni spente, nessuna riga "fatto"). Un'azione riuscita e' sempre un [Outcome.Answer],
   * anche se la frase su misura non viene: allora basta la riga "fatto" dello strumento, o
   * "Fatto.". Mandarla al modello vorrebbe dire rifarla.
   */
  fun outcome(match: Match, output: String?, now: ZonedDateTime): Outcome {
    val text = output?.trim().orEmpty()
    if (match.tool != null && (text.isEmpty() || text.startsWith("errore") || !text.contains(':'))) return Outcome.NotDone(failure(text))
    val lines = text.lines().mapNotNull { line ->
      val i = line.indexOf(':')
      if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
    }.toMap()
    if (match.acts) {
      // Un'azione riuscita lo dice con la riga "fatto": senza (azioni spente, permesso mancante,
      // conferma negata) non e' successo niente, e la frase la scrive il modello.
      val done = lines["fatto"] ?: return Outcome.NotDone(failure(text))
      return Outcome.Answer(actionReply(match, lines, now) ?: done.takeIf { it.isNotBlank() }?.let { sentence(it) } ?: DONE)
    }
    // Una lettura non cambia niente: se la risposta non si compone, rifarla col modello e' innocuo.
    return readReply(match, lines, now)?.let { Outcome.Answer(it) } ?: Outcome.NotDone(failure(text))
  }

  /** La frase di risposta, o `null` se lo strumento non ha fatto niente (vedi [outcome]). */
  fun reply(match: Match, output: String?, now: ZonedDateTime): String? = (outcome(match, output, now) as? Outcome.Answer)?.text

  private fun actionReply(match: Match, lines: Map<String, String>, now: ZonedDateTime): String? = when (match.kind) {
    Kind.TIMER -> Durations.parseSeconds(match.args["durata"])?.let { seconds ->
      val label = match.args["etichetta"]?.let { " per $it" } ?: ""
      "Richiesta timer di ${Durations.label(seconds)}$label inviata a Orologio. Avvio e scadenza non verificabili."
    }
    Kind.ALARM -> match.args["ora"]?.let { at ->
      Dates.parseTime(at)?.let { time ->
        val next = now.toLocalDate().atTime(time).let { if (it.isAfter(now.toLocalDateTime())) "oggi" else "domani" }
        "Sveglia impostata alle $at ($next)."
      }
    }
    Kind.OPEN_APP -> lines["fatto"]?.removePrefix("aperta ")?.takeIf { it.isNotBlank() }?.let { "Apro $it." }
    Kind.VOLUME -> lines["fatto"]?.takeIf { it.isNotBlank() }?.let { sentence(it.replace("volume media", "volume")) }
    Kind.MUSIC -> {
      val track = lines["brano"]?.substringBefore(" · ")?.let { " — $it" } ?: ""
      when (match.args["azione"]) {
        "pausa" -> "Musica in pausa."
        "riproduci" -> "Riprendo la musica$track."
        "avanti" -> "Brano successivo$track."
        "indietro" -> "Brano precedente$track."
        else -> null
      }
    }
    else -> null
  }

  private fun readReply(match: Match, lines: Map<String, String>, now: ZonedDateTime): String? = when (match.kind) {
    Kind.TIME -> "Sono le ${now.format(hhmm)}."
    Kind.DATE -> "Oggi è ${dayName(now.dayOfWeek)} ${now.dayOfMonth} ${now.month.getDisplayName(TextStyle.FULL, Locale.ITALIAN)} ${now.year}."
    Kind.NEXT_ALARM -> lines["prossima sveglia"]?.let { next ->
      if (next == "nessuna impostata") "Non hai sveglie impostate." else "La prossima sveglia suona ${pretty(next, now)}, fra ${lines["fra"] ?: "poco"}."
    }
    Kind.BATTERY -> lines["batteria"]?.let { level ->
      val state = lines["stato"]?.takeIf { it != "sconosciuto" }?.let { ", $it" } ?: ""
      "Batteria al $level$state."
    }
    Kind.CALC -> lines["risultato"]?.let { result -> "${match.args["espressione"]?.replace("*", " × ")?.replace("/", " ÷ ")} = **$result**" }
    else -> null
  }

  /**
   * Cosa dire quando lo strumento non ha fatto niente e non c'e' un modello a spiegarlo (nessuna
   * chiave, nessuna rete): il testo per il modello, ripulito dai chip e dalle istruzioni per lui.
   */
  private fun failure(output: String): String = when {
    output == ACTIONS_OFF -> "Le azioni sono disattivate: si riattivano nelle impostazioni di PampAI."
    output.startsWith("errore") -> output.removePrefix("errore").trimStart(':', ' ').replace(Regex("\\s*\\[\\[[^\\]]*]]"), "").trim()
      .takeIf { it.isNotEmpty() }?.let { "Non ci sono riuscita: ${it.trimEnd('.')}." } ?: FAILED
    else -> FAILED
  }

  private const val DONE = "Fatto."
  private const val FAILED = "Non ci sono riuscita."

  private val ACTIONS = setOf(Kind.TIMER, Kind.ALARM, Kind.TORCH, Kind.VOLUME, Kind.RINGER, Kind.DND, Kind.OPEN_APP, Kind.MUSIC)

  /** "lunedi'" -> "lunedì": nelle frasi per l'utente, l'accento vero. */
  private fun dayName(day: java.time.DayOfWeek): String = Dates.longDay(day).trimEnd('\'').let { if (it.endsWith("di")) it.dropLast(1) + "ì" else it }

  /** "2026-09-28 (lun) 07:00" -> "domani alle 07:00" / "lunedì 28 alle 07:00". */
  private fun pretty(label: String, now: ZonedDateTime): String {
    val date = runCatching { java.time.LocalDate.parse(label.take(10)) }.getOrNull() ?: return label
    val clock = label.takeLast(5)
    return when (date) {
      now.toLocalDate() -> "oggi alle $clock"
      now.toLocalDate().plusDays(1) -> "domani alle $clock"
      else -> "${dayName(date.dayOfWeek)} ${date.dayOfMonth} alle $clock"
    }
  }

  private fun sentence(text: String): String = text.replaceFirstChar { it.uppercase() }.let { if (it.endsWith('.')) it else "$it." }
}
