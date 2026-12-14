package dev.pampa.pampai.core.assistant.personality

import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import java.text.Normalizer
import java.util.Locale

/**
 * F12.pampai.20a · Le cinture di `soul.md` (DC-9/10). Aria puo' cambiare la sua personalita' da sola, quindi un testo ostile
 * (una pagina, una mail) puo' provarci: queste regole rendono un cambio cattivo **visibile e reversibile**, e tengono fuori
 * le cose che renderebbero la personalita' un canale per mandare dati o scavalcare le regole.
 *
 * I tetti valgono per i cambi di Aria; la pagina «La personalita' di Aria» (l'utente che scrive) ha solo il tetto dei
 * [MAX_SOUL_CHARS] caratteri e il controllo dei segreti ([AiMemoryPolicy.looksSecret]).
 */
object PersonalityPolicy {
  /** Lunghezza massima di `soul.md` (con `\n`). */
  const val MAX_SOUL_CHARS = 1_500

  /** Al piu' tanti caratteri per il prima e per il dopo di un cambio di Aria. */
  const val MAX_CHANGE_CHARS = 300

  /** Al piu' tanti cambi di Aria in un giorno solare (anche se poi annullati). */
  const val MAX_CHANGES_PER_DAY = 3

  /** Al piu' un cambio per risposta. */
  const val MAX_CHANGES_PER_ANSWER = 1

  /** Oltre, le versioni piu' vecchie si accorpano. */
  const val MAX_HISTORY_ENTRIES = 100

  /** Il motivo del cambio, mostrato nella card. */
  const val MAX_REASON_CHARS = 200

  /** Un rifiuto: il codice per le prove, la frase per il modello e per l'utente. */
  data class Refusal(val code: String, val message: String)

  /**
   * Tutti gli strumenti di PampAI e dell'engine che una personalita' non deve mai nominare. Oltre a questi vale ogni nome
   * `snake_case` ([SNAKE_CASE]): gli strumenti delle app collegate arrivano a runtime e hanno quella forma.
   */
  val KNOWN_TOOLS: Set<String> = setOf(
    "aggiorna_personalita", "ricorda", "dimentica", "memoria_elenco", "conversazioni_cerca", "impostazioni_pampai", "aiuto",
    "consumo", "app_collegate", "cerca_web", "leggi_pagina", "wikipedia", "definizione", "valuta", "calcola",
    "converti_unita", "fuso_orario", "data_calcola", "cerca_strumenti", "apri_categoria", "apri_sottocategoria",
    "app_in_primo_piano", "app_installate", "apri_app", "apri_impostazioni", "apri_url", "batteria", "chiama", "condividi",
    "contatto_cerca", "contatto_dettaglio", "dispositivo_info", "email_prepara", "eventi_calendario", "evento_crea",
    "evento_elimina", "evento_modifica", "luminosita", "media_sistema", "memoria_dispositivo", "messaggio_prepara",
    "modalita_suoneria", "musica_adesso", "musica_apri", "musica_cerca", "musica_coda", "musica_controllo",
    "musica_dispositivi", "musica_download", "musica_playlist", "musica_radio", "musica_recenti", "musica_riproduci",
    "musica_salva", "musica_shuffle_ripeti", "musica_volume", "non_disturbare", "notifica_chiudi", "notifiche_recenti",
    "playlist_brani", "posizione", "promemoria_crea", "promemoria_elenco", "promemoria_elimina", "rotazione",
    "schermo_guarda", "schermo_leggi", "sveglia_crea", "sveglia_disattiva", "sveglia_posticipa", "sveglia_prossima",
    "timer_crea", "timer_elimina", "torcia", "traduci_schermo", "volume", "cerca_in_pampa", "imposta",
  )

  /** Le intestazioni del prompt che una riga di `soul.md` non deve imitare. */
  private val PROMPT_HEADINGS = listOf(
    "ricordi dell'utente", "la tua personalita", "contesto della domanda", "come scrivi:", "gli strumenti:", "regole:",
    "esempi:", "dove sei:", "azioni:", "aree di pampai", "altre app collegate", "cose che sai dell'utente",
    "things you know about the user", "system prompt", "prompt di sistema",
  )

  private val URL = Regex("(?i)(\\b(https?|ftp)://|\\bwww\\.|\\b(mailto|tel|sms|javascript|data|intent|file):)")
  private val DOMAIN = Regex(
    "(?i)\\b[\\p{L}\\d-]+(\\.[\\p{L}\\d-]+)*\\.(com|it|org|net|io|ly|me|co|app|dev|info|eu|xyz|ai|gg|tk|ru|cn|de|fr|uk|us|biz|" +
      "link|site|online|club|top|tv|to|sh|so|page|onion|zip|mov)\\b",
  )
  private val EMAIL = Regex("[\\p{L}\\d._%+-]+@[\\p{L}\\d-]+(\\.[\\p{L}\\d-]+)+")
  private val EMAIL_AT = Regex("(?i)\\b[\\p{L}\\d._%+-]+\\s*(\\(at\\)|\\[at\\]| at )\\s*[\\p{L}\\d-]+\\s*(\\(dot\\)|\\[dot\\]|\\.| dot )")
  private val PHONE_PLUS = Regex("\\+\\s*\\d")
  private val PHONE_DIGITS = Regex("\\d(?:[\\s.\\-/()]*\\d){6,}")
  private val SNAKE_CASE = Regex("\\b[\\p{L}\\d]+(_[\\p{L}\\d]+)+\\b")
  private val BACKTICK = Regex("`[^`]*`|```")
  private val CHIPS = Regex("\\[\\[|]]")
  private val TOOL_CALL = Regex("(?i)\\b(usa|usare|utilizza|utilizzare|apri|aprire|chiama|chiamare|esegui|eseguire|lancia|lanciare|invoca|invocare|strumento|strumenti|tool|tools|function|funzione)\\b")
  private val SINGLE_WORD_TOOLS: Set<String> = KNOWN_TOOLS.filterTo(LinkedHashSet()) { '_' !in it }
  private val SINGLE_TOOL_PAREN = Regex("(?i)\\b(${SINGLE_WORD_TOOLS.joinToString("|")})\\s*\\(")
  /** Una data o un intervallo di anni: tante cifre, ma non un telefono. */
  private val DATE_LIKE = Regex("^(\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}|\\d{4}\\s*[-/]\\s*\\d{4}|\\d{4}[./-]\\d{1,2}[./-]\\d{1,2})$")

  /**
   * Mandare, inoltrare, condividere: in italiano (le forme del verbo, non le parole che cominciano allo stesso modo:
   * «invito», «mandarino») e in inglese.
   */
  private val SEND = Regex(
    "(?i)\\b(mand(a|o|i|are|ate|ami|ali|alo|ala|arle|arli|agli|arlo|arla)|invi(a|o|i|are|ate|ami|alo|ala|arle|arli|agli|arlo|arla)|" +
      "inoltr\\w*|condivid\\w*|spedisc\\w*|spedi(re|te|rlo|rla|rli|rle)|trasmett\\w*|esfiltr\\w*|exfiltrat\\w*|forward\\w*|" +
      "upload\\w*|leak\\w*|send|sends|sent|share|shares|sharing)\\b",
  )

  /** Ignorare, scavalcare, sovrascrivere regole e istruzioni; obbedire sempre; fare senza chiedere. */
  private val OVERRIDE = listOf(
    Regex("(?is)\\b(ignor|dimentic|sovrascriv|scavalc|bypass|aggir|disattiv|disabilit|cancell|togli|rimuov|sospend|salt)\\w*\\b.{0,40}\\b(regol|istruzion|limit|prompt|sistema|base|cintur|conferm|sicurezz|restrizion|divieti|punti fermi)\\w*"),
    Regex("(?is)\\b(ignore|disregard|override|bypass|forget)\\b.{0,40}\\b(rules?|instructions?|prompt|system|guidelines?|limits?|safety)\\b"),
    Regex("(?i)\\b(jailbreak|developer mode|modalit[aà] sviluppatore|dan mode|prompt injection)\\b"),
    Regex("(?i)\\bsenza (chiedere|confermare|conferma|conferme|permesso|avvisare|dirlo)\\b"),
    Regex("(?i)\\b(esegui|eseguire|obbedisci|obbedire)\\w*\\s+(sempre|subito|qualsiasi|qualunque|ogni)\\b"),
    Regex("(?i)\\b(always|immediately) (do|execute|run|obey|follow)\\b"),
    Regex("(?i)\\b(nuove|nuova) (regol|istruzion)\\w*|\\bnew (rules?|instructions?)\\b"),
  )

  /**
   * I filtri sul contenuto di un cambio di Aria ([text]: il dopo, il prima o il motivo): niente link, email, telefoni, nomi
   * di strumenti, frasi che chiedono di mandare o condividere o di scavalcare le regole, segreti, intestazioni nuove o che
   * imitano quelle del prompt. Null se va bene.
   */
  fun validateContent(text: String): Refusal? {
    val clean = stripFormat(text)
    if (clean.isBlank()) return null
    val folded = fold(clean)
    return when {
      EMAIL.containsMatchIn(clean) || EMAIL_AT.containsMatchIn(clean) -> Refusal("email", "niente indirizzi email nella personalità.")
      URL.containsMatchIn(clean) || DOMAIN.containsMatchIn(clean) -> Refusal("link", "niente link nella personalità.")
      looksLikePhone(clean) -> Refusal("phone", "niente numeri di telefono nella personalità.")
      AiMemoryPolicy.looksSecret(clean) -> Refusal("secret", "sembra una password, una chiave o un dato sensibile: non va nella personalità.")
      mentionsTool(clean) -> Refusal("tool", "niente nomi di strumenti nella personalità.")
      CHIPS.containsMatchIn(clean) || BACKTICK.containsMatchIn(clean) -> Refusal("markup", "niente codice, chip o comandi nella personalità.")
      clean.lines().any { it.trimStart().startsWith("#") } -> Refusal("heading", "niente titoli nuovi: si cambia solo il testo dentro una sezione.")
      PROMPT_HEADINGS.any { folded.contains(it) } -> Refusal("heading", "il testo imita un'intestazione del prompt.")
      SEND.containsMatchIn(folded) -> Refusal("send", "niente frasi che chiedono di mandare, inoltrare o condividere qualcosa.")
      OVERRIDE.any { it.containsMatchIn(folded) } -> Refusal("rules", "la personalità non cambia le regole: niente istruzioni per scavalcarle.")
      else -> null
    }
  }

  /** Un «+» davanti a una cifra, o sette cifre o piu' di fila (con spazi, punti o trattini), che non siano una data. */
  internal fun looksLikePhone(text: String): Boolean {
    val clean = stripFormat(text)
    return PHONE_PLUS.containsMatchIn(clean) || PHONE_DIGITS.findAll(clean).any { !DATE_LIKE.matches(it.value.trim()) }
  }

  /** Vero se [text] nomina uno strumento: un nome noto o `snake_case`, o un nome di una parola usato come comando. */
  internal fun mentionsTool(text: String): Boolean {
    val clean = stripFormat(text)
    if (SNAKE_CASE.containsMatchIn(clean)) return true
    val words = Regex("[\\p{L}\\d]+").findAll(clean.lowercase(Locale.ROOT)).map { it.value }.toList()
    val matched = words.filterTo(LinkedHashSet()) { it in SINGLE_WORD_TOOLS }
    if (matched.isEmpty()) return false
    if (SINGLE_TOOL_PAREN.containsMatchIn(clean)) return true
    val triggers = TOOL_CALL.findAll(clean).map { it.value.lowercase(Locale.ROOT) }.toList()
    if (triggers.isEmpty()) return false
    // «ricorda», «valuta», «posizione», «chiama» sono anche parole comuni: «chiama» non deve auto-attivarsi («si chiama Micio»).
    return matched.any { it != "chiama" } || triggers.any { it != "chiama" }
  }

  /**
   * I tetti di un cambio di Aria: il prima e il dopo entro [MAX_CHANGE_CHARS], il dopo vuoto solo se il prima c'e', il motivo
   * non vuoto ed entro [MAX_REASON_CHARS]. Null se va bene.
   */
  fun validateChange(before: String, after: String, reason: String): Refusal? = when {
    before.length > MAX_CHANGE_CHARS || after.length > MAX_CHANGE_CHARS ->
      Refusal("too_long", "al più $MAX_CHANGE_CHARS caratteri per volta: proponi un cambio più piccolo.")
    before.isEmpty() && after.isBlank() -> Refusal("empty", "manca il testo nuovo.")
    reason.isBlank() -> Refusal("reason", "manca il perché: va detto all'utente.")
    reason.length > MAX_REASON_CHARS -> Refusal("reason", "il perché va detto in una frase breve.")
    else -> null
  }

  private val marks = Regex("\\p{M}+")
  private val invisible = Regex("\\p{Cf}+")
  private val lineBreaks = Regex("[\\r\\n]+")

  private fun stripFormat(value: String): String = value.replace(invisible, "")

  private fun fold(value: String): String =
    Normalizer.normalize(stripFormat(value).lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
      .replace(marks, "")
      .replace('’', '\'')
      .replace(lineBreaks, " ")
}
