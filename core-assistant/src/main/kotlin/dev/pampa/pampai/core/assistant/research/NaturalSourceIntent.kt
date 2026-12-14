package dev.pampa.pampai.core.assistant.research

/**
 * Le domande in italiano naturale, in prima persona, sui propri dati di scuola e di ascolto: «ho verifiche domani?»,
 * «come sono andato in matematica?», «che orario ho domani?», «quante assenze ho fatto?», «ci sono circolari nuove?»,
 * «ho preso note?», «qual è l'artista che ascolto di più?». Prima [ResearchQuestionPlanner] voleva un verbo
 * («controlla i miei voti»), un possessivo («i miei voti») o il nome dell'app: con queste frasi tornava `null`, e
 * [TurnPrivacy] negava la lettura della fonte collegata che l'utente aveva chiesto.
 *
 * Disciplina (lo stesso spirito di `QuickCommands`: precisione prima della copertura, mancare un colpo costa poco):
 * - **Deterministico**, solo sul testo scritto dall'utente: mai sui risultati degli strumenti o sulle pagine lette.
 * - **Ancorato all'inizio di una frase** (dopo un saluto, «Aria,», «dimmi se», un «domani» davanti): una frase citata,
 *   da tradurre o da correggere non conta. Niente se c'e' linguaggio sul linguaggio ([META]), se ci sono virgolette, se il
 *   testo e' lungo ([MAX_CHARS]) o su piu' righe (un incollato).
 * - **Prima persona e oggetti della scuola**: «ho», «abbiamo», «sono andato», «mi», con verifiche, compiti, materie,
 *   media, orario. Le parole ambigue chiedono un appiglio scolastico o di tempo: «agenda» (puo' essere il calendario
 *   del telefono), «comunicazioni» (Netflix, la banca), «note» (gli appunti, le note musicali), «lezioni» (chitarra).
 * - Chi decide resta [ResearchQuestionPlanner.sourceQuery]: i rifiuti espliciti, i soli dati forniti e i comandi
 *   d'azione vengono prima e vincono sempre.
 *
 * Le aree sono quelle di ClasseViva in PampAI (`cv.grades`, `cv.agenda`, `cv.lessons` per l'orario e le lezioni,
 * `cv.absences`, `cv.communications`, `cv.notes`) e la cronologia degli ascolti di Fluidify.
 */
internal object NaturalSourceIntent {

  /** Oltre questa lunghezza una domanda raramente e' solo una domanda: si lascia alle regole di sempre. */
  private const val MAX_CHARS = 200

  /** Si guardano al piu' le prime frasi: un testo lungo spezzato in tante frasi e' un incollato, non una domanda. */
  private const val MAX_SENTENCES = 3

  /** Linguaggio sul linguaggio: la frase e' un oggetto da tradurre, spiegare, correggere, non una richiesta. */
  private val META = Regex("(?<![\\p{L}\\d])(frase|frasi|traduci|tradurre|traduzione|translate|correggi|correggere|riscrivi|riscrivere|parafras\\p{L}*|significa|significato|vuol dire|sinonim\\p{L}*|esempio|esempi|quiz|indovinello|citazione)(?![\\p{L}\\d])")
  private val QUOTES = Regex("[\"«»“”„]")

  /** Fine di parola che vale uguale sulla JVM delle prove e su Android (ICU): niente `\b` accanto alle lettere accentate. */
  private const val E = "(?![\\p{L}\\d])"
  private const val S = "(?<![\\p{L}\\d])"

  private const val TIME = "oggi|domani|dopodomani|stamattina|stamani|stasera|ieri|l'altro ieri|ieri l'altro" +
    "|luned[iì]'?|marted[iì]'?|mercoled[iì]'?|gioved[iì]'?|venerd[iì]'?|sabato|domenica" +
    "|questa settimana|la settimana prossima|settimana prossima|la prossima settimana|prossima settimana|in settimana" +
    "|questo mese|il mese prossimo|il prossimo mese|questo weekend|nel weekend|nei prossimi giorni|di recente|recentemente|ultimamente"

  private const val SUBJECT = "storia dell'arte|educazione civica|educazione fisica|scienze motorie|scienze naturali|matematica|mate" +
    "|italiano|storia|geostoria|geografia|inglese|francese|spagnolo|tedesco|latino|greco|fisica|chimica|scienze|biologia" +
    "|filosofia|arte|disegno|informatica|ginnastica|motoria|religione|musica|diritto|economia|tecnologia|elettronica" +
    "|elettrotecnica|meccanica|sistemi|telecomunicazioni|epica|letteratura|antologia|grammatica|civica"

  private const val TASK = "compito in classe|compiti in classe|verifica|verifiche|compiti|compito|interrogazione|interrogazioni"

  private const val SCHOOL = "scuola|classe|scolastic\\p{L}*|prof\\p{L}*|registro|classeviva|liceo|istituto|preside|dirigente|bacheca"

  /** Un saluto, il nome, una congiunzione, «dimmi se», un «domani,» davanti: cio' che puo' stare prima della domanda. */
  private const val LEAD = "^(?:(?:ciao|ehi|hey|ei|ok|okay|senti|scusa|allora|buongiorno|buonasera|ah|oh|beh|grazie)(?:\\s+aria)?\\s*,?\\s*|aria\\s*,?\\s*)?" +
    "(?:(?:e|ma|poi|invece|anche|e poi|e invece)\\s+)?" +
    "(?:(?:dimmi|sai dirmi|mi sai dire|mi dici|mi diresti|puoi dirmi|potresti dirmi|vorrei sapere|voglio sapere|fammi sapere|controlla|guarda)\\s+(?:se\\s+)?)?" +
    "(?:(?:per\\s+)?(?:$TIME)\\s*,?\\s+)?(?:io\\s+)?"

  private const val DET = "(?:(?:una|un|delle|dei|degli|altre|altri|nuove|nuovi|la|le|il|i|lo|gli|qualche)\\s+|l')?"

  /** Dopo l'oggetto: la fine della frase, una materia, o un appiglio di tempo o di scuola. */
  private const val ANCHORED = "(?:\\s*$|\\s+(?:di|del|della|dello|dei|delle|in|a|per)\\s+(?:$SUBJECT)$E|.*$S(?:$TIME|$SCHOOL|$SUBJECT)$E)"

  private const val HAVE = "ho|abbiamo|avr[oò]|avremo|c'[eè]|c è|ce|ci sono|ci saranno|ci sar[aà]|devo fare|dobbiamo fare|mi tocca|mi toccano"

  private class Rule(val fields: List<String>, pattern: String, val extra: (String) -> Boolean = { true }) {
    val regex = Regex(pattern)
  }

  private val newness = Regex("$S(?:nuov\\p{L}*|recent\\p{L}*|ultim\\p{L}*|oggi|ieri|settiman\\p{L}*|da leggere|non lett\\p{L}*)$E")
  private val school = Regex("$S(?:$SCHOOL)$E")
  private val timeOrSchool = Regex("$S(?:$TIME|$SCHOOL)$E")
  private fun has(regex: Regex): (String) -> Boolean = { regex.containsMatchIn(it) }

  private val musicHistory = listOf("fluidify.history_artist_counts", "fluidify.history_track_counts", "fluidify.history_aggregate", "fluidify.history_records")

  private val rules = listOf(
    // ── Agenda: verifiche, compiti, interrogazioni ─────────────────────────────────────────────────────────────────
    Rule(listOf("cv.agenda"), "${LEAD}(?:$HAVE)\\s+$DET(?:$TASK)$E(?:\\s+(?:da fare|da consegnare|da studiare|in programma|fissat[ei]|per casa|a casa))?$ANCHORED"),
    Rule(listOf("cv.agenda"), "${LEAD}(?:quando|per quando|che giorno)\\s+(?:ho|abbiamo|avr[oò]|avremo|c'[eè]|ce|ci sono|[eè]|e'|sono|ci sar[aà]|sar[aà]|cade|cadono)\\s+$DET(?:prossim[aeio]\\s+)?(?:$TASK)$E$ANCHORED"),
    Rule(listOf("cv.agenda"), "${LEAD}(?:che|quali|quanti|quante|cosa|che cosa)\\s+(?:$TASK)\\s+(?:$HAVE)$E$ANCHORED"),
    Rule(listOf("cv.agenda"), "${LEAD}(?:cosa|che cosa|che)\\s+ha\\s+(?:assegnato|dato da fare|dato per casa)\\s+(?:il|la|lo)\\s+prof\\p{L}*\\s+(?:di\\s+)?(?:$SUBJECT)$E"),
    // «Agenda» da sola e' anche il calendario del telefono: serve la scuola nella frase.
    Rule(listOf("cv.agenda"), "${LEAD}(?:cosa|che cosa|che)\\s+(?:c'[eè]|c è|ce|ho|abbiamo)\\s+(?:in|nell'|sull'|nella|sulla)\\s*agenda$E", has(school)),
    // ── Voti e media ───────────────────────────────────────────────────────────────────────────────────────────────
    // R-3: solo prima persona con preposizione (niente 3a persona + articolo tipo «com'è andata la storia del Titanic?»).
    Rule(listOf("cv.grades"), "${LEAD}(?:come|com')\\s*(?:sono|son)\\s+andat[oaie]\\s+(?:in|a|nel|nella|nell')\\s*(?:$SUBJECT)(?:\\s+(?:(?:per|di|in)\\s+)?(?:$TIME|quest'anno|a scuola|nell'ultim[ao]\\s+(?:$TASK)|nel\\s+(?:primo|secondo)\\s+(?:quadrimestre|trimestre|pentamestre|periodo)))?\\s*$"),
    Rule(listOf("cv.grades"), "${LEAD}(?:come|com')\\s*(?:sono|son|[eè]|e')\\s+andat[oaie]\\s+(?:(?:in|a|al|alla|all'|nel|nella|nell'|la|il|l'|le|i)\\s*)(?:(?:$TASK)(?:\\s+(?:di\\s+)?(?:$SUBJECT))?|(?:scritto|orale|esame|esami)\\s+(?:di\\s+)?(?:$SUBJECT)|esame\\s+(?:scolastico|di stato|di maturit[àa]))(?:\\s+(?:$TIME|$SCHOOL|quest'anno))?\\s*$"),
    Rule(listOf("cv.grades"), "${LEAD}(?:come|com')\\s*(?:vado|sto andando|sto|me la cavo|me la sto cavando)\\s+(?:in|a)\\s+(?:$SUBJECT)(?:\\s+(?:$TIME|quest'anno|a scuola|nel\\s+(?:primo|secondo)\\s+(?:quadrimestre|trimestre|pentamestre|periodo)))?\\s*$"),
    Rule(listOf("cv.grades"), "${LEAD}(?:quanto|che voto|che voti|quali voti|che valutazione)\\s+(?:ho|abbiamo|avevo)\\s+(?:preso|avuto|fatto|rimediato|beccato)\\s+(?:(?:in|a|al|alla|all'|nel|nella|nell'|di)\\s*)(?:(?:$SUBJECT)$E|(?:$TASK|esame|scritto|orale)$E$ANCHORED)"),
    Rule(listOf("cv.grades"), "${LEAD}(?:che|quale|quali)\\s+medi[ae]\\s+(?:ho|abbiamo|avevo|avr[oò])(?:\\s+(?:in|di|a)\\s+(?:$SUBJECT)$E(?:\\s*(?:,|e)\\s+(?:(?:in|di|a)\\s+)?(?:$SUBJECT)$E)*)?(?:\\s+(?:a scuola|generale|totale|in pagella|quest'anno|nel (?:primo|secondo) (?:quadrimestre|trimestre|pentamestre|periodo)))?\\s*$"),
    Rule(listOf("cv.grades"), "${LEAD}(?:qual\\s*'?\\s*(?:[eè]|e')|quale\\s+(?:[eè]|e')|com'\\s*[eè]|come\\s+[eè]|dimmi)\\s+la\\s+mia\\s+media(?:\\s+(?:in|di|a)\\s+(?:$SUBJECT)$E)?(?:\\s+(?:a scuola|scolastica|generale|totale|dei voti|in pagella|quest'anno|nel (?:primo|secondo) (?:quadrimestre|trimestre|pentamestre|periodo)))?\\s*$"),
    Rule(listOf("cv.grades"), "${LEAD}(?:quanto|che)\\s+ho\\s+di\\s+media(?:\\s+(?:in|a)\\s+(?:$SUBJECT)$E)?(?:\\s+(?:a scuola|quest'anno|nel (?:primo|secondo) (?:quadrimestre|trimestre|pentamestre|periodo)))?\\s*$"),
    // ── Orario e lezioni ───────────────────────────────────────────────────────────────────────────────────────────
    Rule(listOf("cv.lessons"), "${LEAD}(?:che|quale)\\s+orario\\s+(?:ho|abbiamo|avr[oò]|avremo|faccio|facciamo|c'[eè]|ce)(?:\\s+(?:a scuola|di lezione|di scuola))?(?:\\s+(?:per\\s+|di\\s+)?(?:$TIME))?(?:\\s+a scuola)?\\s*$"),
    Rule(listOf("cv.lessons"), "${LEAD}(?:qual\\s*'?\\s*(?:[eè]|e')|quale\\s+(?:[eè]|e')|com'\\s*[eè]|come\\s+[eè]|dimmi|mostrami)\\s+l'orario\\s+(?:(?:di|per|del|della|delle)\\s+)?(?:$TIME|scolastico|lezioni|scuola|classe)(?:\\s+(?:(?:di|per)\\s+)?(?:$TIME))?\\s*$"),
    Rule(listOf("cv.lessons"), "${LEAD}(?:che|quali)\\s+materie\\s+(?:ho|abbiamo|avr[oò]|avremo|faccio|facciamo|ci sono|c'[eè])(?:\\s+a scuola)?(?:\\s+(?:per\\s+|di\\s+)?(?:$TIME))?(?:\\s+a scuola)?\\s*$",
      { Regex("$S(?:ho|abbiamo|avr[oò]|avremo|faccio|facciamo|$TIME)$E").containsMatchIn(it) }),
    Rule(listOf("cv.lessons"), "${LEAD}a che ora\\s+(?:entro|esco|entriamo|usciamo)(?:\\s+(?:a|da)\\s+scuola)?(?:\\s+(?:$TIME))?(?:\\s+(?:a|da)\\s+scuola)?\\s*$", has(timeOrSchool)),
    Rule(listOf("cv.lessons"), "${LEAD}a che ora\\s+(?:inizia|iniziano|finisce|finiscono|comincia|cominciano|entra|esce)\\s+(?:la scuola|le lezioni|scuola|la prima ora|l'ultima ora)(?:\\s+(?:$TIME))?\\s*$"),
    Rule(listOf("cv.lessons"), "${LEAD}a che ora\\s+(?:inizio|finisco|comincio|iniziamo|finiamo|cominciamo)\\s+(?:a\\s+|la\\s+)?scuola(?:\\s+(?:$TIME))?\\s*$"),
    Rule(listOf("cv.lessons"), "${LEAD}(?:cosa|che cosa|che)\\s+(?:abbiamo|ho)\\s+(?:fatto|spiegato|studiato|visto|letto|svolto)\\s+(?:(?:$TIME)\\s+)?(?:in|a|di|nell'ora di|all'ora di|durante l'ora di|alla lezione di|a lezione di)\\s+(?:$SUBJECT)$E"),
    Rule(listOf("cv.lessons"), "${LEAD}(?:cosa|che cosa|che)\\s+(?:abbiamo|ho)\\s+(?:fatto|studiato|svolto)\\s+(?:(?:$TIME)\\s+)?a\\s+scuola(?:\\s+(?:$TIME))?\\s*$", has(Regex("$S(?:$TIME)$E"))),
    Rule(listOf("cv.lessons"), "${LEAD}(?:cosa|che cosa|che)\\s+ha\\s+(?:fatto|spiegato)\\s+(?:il|la|lo)\\s+prof\\p{L}*\\s+(?:di\\s+)?(?:$SUBJECT)$E"),
    Rule(listOf("cv.lessons"), "${LEAD}(?:quali|che)\\s+lezioni\\s+(?:ho|abbiamo|avr[oò]|avremo|ci sono)(?:\\s+a scuola)?(?:\\s+(?:per\\s+|di\\s+)?(?:$TIME))?(?:\\s+a scuola)?\\s*$", has(timeOrSchool)),
    // ── Assenze e ritardi ──────────────────────────────────────────────────────────────────────────────────────────
    Rule(listOf("cv.absences"), "${LEAD}(?:quante|quanti)\\s+(?:ore\\s+di\\s+|giorni\\s+di\\s+)?(?:assenz[ae]|ritard[io]|uscite anticipate|entrate posticipate)\\s+(?:ho|abbiamo|avevo|ho fatto|ho gi[aà] fatto|ho accumulato|mi restano|posso ancora fare|posso fare ancora|posso ancora)$E"),
    Rule(listOf("cv.absences"), "${LEAD}(?:ho|abbiamo)\\s+(?:(?:delle|altre|troppe|molte|tante|ancora)\\s+)?(?:assenze|ritardi|uscite anticipate)\\s+(?:da giustificare|non giustificat\\p{L}*|da firmare|in sospeso)"),
    Rule(listOf("cv.absences"), "${LEAD}(?:ho|abbiamo)\\s+(?:troppe|molte|tante)\\s+(?:assenze|ritardi)\\s*$"),
    // ── Circolari e comunicazioni ──────────────────────────────────────────────────────────────────────────────────
    Rule(listOf("cv.communications"), "${LEAD}(?:ci sono|c'[eè]|c è|ce|ho|abbiamo|sono arrivate|[eè] arrivata|e' arrivata|sono uscite|[eè] uscita|ci sono state)\\s+(?:(?:delle|nuove|nuova|altre|una|qualche|la|le)\\s+)*circolar[ei]$E",
      { newness.containsMatchIn(it) || school.containsMatchIn(it) }),
    Rule(listOf("cv.communications"), "${LEAD}(?:ci sono|c'[eè]|c è|ce|ho|abbiamo|sono arrivate|[eè] arrivata|e' arrivata|sono arrivati|[eè] arrivato|sono uscite|ci sono state)\\s+(?:(?:delle|degli|dei|nuove|nuovi|nuova|nuovo|altre|altri|una|un|qualche|la|le|gli)\\s+)*(?:comunicazion[ei]|avvis[oi])$E", has(school)),
    Rule(listOf("cv.communications"), "${LEAD}(?:quali|che)\\s+(?:circolari|comunicazioni|avvisi)\\s+(?:sono|ci sono|ho|abbiamo|sono arrivate|sono uscite|sono arrivati)$E",
      { school.containsMatchIn(it) || (Regex("${S}circolari$E").containsMatchIn(it) && newness.containsMatchIn(it)) }),
    Rule(listOf("cv.communications"), "${LEAD}(?:cosa|che cosa|che)\\s+(?:c'[eè]|c è|ce)\\s+(?:di nuovo\\s+)?(?:in|nella|sulla)\\s+bacheca$E", has(Regex("$S(?:scuola|registro|classeviva|classe|scolastic\\p{L}*)$E"))),
    // ── Note disciplinari («note» da sole sono anche gli appunti e le note musicali) ──────────────────────────────
    // R-3: niente `.*$TIME` permissivo (evita «ho preso note oggi durante la riunione» / «note ieri su Pampa Notes»).
    Rule(listOf("cv.notes"), "${LEAD}(?:ho|abbiamo)\\s+(?:mai\\s+|gi[aà]\\s+|ancora\\s+)?(?:preso|ricevuto|avuto|beccato|rimediato)\\s+(?:una\\s+nota|(?:(?:delle|altre|nuove|qualche|\\d+)\\s+)?note)(?:\\s+disciplinar\\p{L}*)?(?:\\s+(?:(?:di|in|a|per|con|da)\\s+)?(?:$TIME|$SCHOOL|disciplinar\\p{L}*|$SUBJECT|quest'anno|sul registro|nel registro)){0,2}\\s*$"),
    Rule(listOf("cv.notes"), "${LEAD}(?:ho|abbiamo|ci sono|c'[eè]|ce)\\s+(?:(?:delle|altre|nuove|qualche|una)\\s+)?not[ae]\\s+(?:sul|nel)\\s+registro$E"),
    Rule(listOf("cv.notes"), "${LEAD}(?:ho|abbiamo|quante|quali|che)\\s+(?:.{0,30}\\s)?not[ae]\\s+disciplinar\\p{L}*"),
    Rule(listOf("cv.notes"), "${LEAD}(?:quante|quali|che)\\s+note\\s+(?:ho|abbiamo|avevo)\\s+(?:preso|ricevuto|avuto|beccato|rimediato)(?:\\s+(?:(?:di|in|a|per|con|da)\\s+)?(?:$TIME|$SCHOOL|disciplinar\\p{L}*|$SUBJECT|quest'anno|sul registro|nel registro)){0,2}\\s*$"),
    // ── Ascolti (mai un comando: «metti», «riproduci», «play» li ferma prima il pianificatore) ──────────────────────
    Rule(musicHistory, "${LEAD}(?:qual\\s*'?\\s*(?:[eè]|e')|quale\\s+(?:[eè]|e')|chi\\s+(?:[eè]|e')|quali\\s+sono|chi\\s+sono)\\s+(?:(?:(?:il|la|lo|i|gli|le)\\s+|l')?(?:artista|artisti|cantante|cantanti|canzone|canzoni|brano|brani|album|genere|generi|gruppo|gruppi|band)\\s+che\\s+(?:ascolto|ascoltavo|ho ascoltato)$E|(?:il mio|la mia|i miei|le mie)\\s+(?:artista|artisti|cantante|cantanti|canzone|canzoni|brano|brani|album|genere|generi|gruppo|gruppi|band)\\s+pi[uù]\\s+ascoltat[oaie]$E)"),
    Rule(musicHistory, "${LEAD}(?:quante volte|quanto)\\s+ho\\s+ascoltato$E"),
  )

  /** Le aree che la domanda chiede in modo naturale; vuoto se nessuna regola la riconosce. */
  fun fields(question: String): Set<String> {
    if (question.length > MAX_CHARS || '\n' in question || QUOTES.containsMatchIn(question)) return emptySet()
    val text = question.lowercase().replace('’', '\'').replace('‘', '\'').replace('`', '\'').replace(Regex("\\s+"), " ").trim()
    if (text.isEmpty() || META.containsMatchIn(text)) return emptySet()
    val sentences = text.split(Regex("[?!.;]+")).map { it.trim().trimEnd(',') }.filter { it.isNotEmpty() }.take(MAX_SENTENCES)
    val found = linkedSetOf<String>()
    for (sentence in sentences) for (rule in rules) {
      if (rule.regex.containsMatchIn(sentence) && rule.extra(sentence)) found += rule.fields
    }
    return found
  }
}
