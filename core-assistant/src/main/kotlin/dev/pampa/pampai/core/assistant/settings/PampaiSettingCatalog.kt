package dev.pampa.pampai.core.assistant.settings

/**
 * F12.pampai.20b · Le due classi dei cambi fatti da Aria dalla chat (A3, DC-8, DC-20).
 *
 * - [IMMEDIATE] «Subito, con Annulla»: nessuna domanda prima, una card con Annulla dopo.
 * - [CONFIRM_TAP] «Con un tocco»: soldi, chiavi, cancellazioni chieste dall'utente, permessi. Partono solo dopo il tocco nel
 *   foglio di conferma delle azioni (`PampaiConfirmationGate`, mai saltato dalle azioni fidate).
 * - [CONDITIONAL]: la classe dipende dal valore (accendere «Solo modelli gratuiti» e' sicuro, spegnerlo no; un modello
 *   gratuito o gia' pagato parte subito, uno nuovo a pagamento su OpenRouter chiede il tocco).
 */
enum class SettingClass { IMMEDIATE, CONFIRM_TAP, CONDITIONAL }

/**
 * Una voce del catalogo: la stessa per la lettura (`impostazioni_pampai`) e per la scrittura (`imposta`).
 *
 * @property key il valore esatto dell'`enum` di `imposta`.
 * @property title il nome leggibile (card, foglio di conferma, «Cosa ho cambiato»).
 * @property section dove sta: `servizi`, `modelli`, `voce`, `chat`, `azioni`, `aspetto`, `memoria`, `notifiche`, `permessi`,
 *   `chiavi`, `cancellazioni`.
 * @property aliases le parole con cui l'utente la chiama.
 * @property allowedValues i valori ammessi, in chiaro per il modello.
 * @property reversible vero per tutte le preferenze; falso per le aperture di pagina e le cancellazioni.
 */
data class SettingEntry(
  val key: String,
  val title: String,
  val section: String,
  val aliases: List<String>,
  val allowedValues: String,
  val settingClass: SettingClass,
  val reversible: Boolean = true,
)

/**
 * F12.pampai.20b · **Il catalogo unico** delle impostazioni di PampAI che Aria puo' leggere e cambiare dalla chat (piano §
 * `F12.pampai.20b`, brief § 2). Un solo elenco: `impostazioni_pampai` lo legge per dire cosa c'e' e come si chiama, `imposta`
 * ne prende le chiavi per il suo schema stretto (PA-03) e la classe di ogni cambio.
 */
object PampaiSettingCatalog {

  /** Le sezioni, nell'ordine in cui `impostazioni_pampai` le legge. */
  val SECTIONS: List<String> =
    listOf("servizi", "modelli", "voce", "chat", "azioni", "aspetto", "memoria", "notifiche", "permessi", "chiavi", "cancellazioni")

  /** La chiave speciale di `imposta` con `azione = "annulla"`: l'ultimo cambio di questa chat. */
  const val LAST = "ultimo"

  private const val ON_OFF = "on / off"

  val entries: List<SettingEntry> = listOf(
    // ── Classe A · Subito, con Annulla ──────────────────────────────────────────────────────────────────────────────
    SettingEntry("come_risponde", "Come risponde", "chat",
      listOf("rispondimi più corto", "dammi del tu", "come mi parli", "tono", "stile"),
      "una preferenza breve (es. \"risposte più brevi\"); \"togli: ‹riga›\" per toglierne una", SettingClass.IMMEDIATE),
    SettingEntry("suggerimenti", "Suggerimenti dopo la risposta", "chat",
      listOf("suggerimenti", "domande per continuare", "proposte"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("aptica", "Aptica dell'app", "aspetto",
      listOf("aptica", "vibrazione dell'app", "feedback aptico"),
      "on / off, oppure leggera / normale / forte (o un numero da 0.5 a 2.0)", SettingClass.IMMEDIATE),
    SettingEntry("vibrazione_mentre_scrive", "Vibrazione mentre scrive", "chat",
      listOf("vibrazione mentre scrivi", "vibra mentre scrive", "tick mentre scrive"), "auto / on / off", SettingClass.IMMEDIATE),
    SettingEntry("lettura_risposte", "Lettura ad alta voce", "voce",
      listOf("leggi le risposte", "lettura ad alta voce", "parla ad alta voce"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("motore_voce", "Motore della voce", "voce",
      listOf("motore voce", "chi legge", "voce di sistema"), "sistema / gemini / groq", SettingClass.IMMEDIATE),
    SettingEntry("voce_lettura", "Voce di lettura", "voce",
      listOf("voce di lettura", "voce", "cambia voce"),
      "Kore, Puck, Zephyr, Charon, Fenrir, Leda, Aoede, Orus, oppure predefinita", SettingClass.IMMEDIATE),
    SettingEntry("riconoscimento_vocale", "Riconoscimento vocale", "voce",
      listOf("riconoscimento vocale", "dettatura", "whisper"), "doppio / whisper / sistema", SettingClass.IMMEDIATE),
    SettingEntry("parti_in_testo", "Apri con la tastiera", "voce",
      listOf("apri con la tastiera", "parti in testo", "scrivere invece di parlare"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("servizio", "Servizio", "servizi",
      listOf("usa gemini", "usa groq", "usa openrouter", "cambia servizio"),
      "groq / gemini / openrouter (ambito chat = questa chat, predefinito = di serie)", SettingClass.IMMEDIATE),
    SettingEntry("modello", "Modello", "modelli",
      listOf("cambia modello", "usa il modello", "modello"),
      "l'id o il nome di un modello del catalogo dei servizi verificati (ambito chat o predefinito)", SettingClass.CONDITIONAL),
    SettingEntry("ordine_servizi", "Ordine dei servizi", "servizi",
      listOf("ordine dei servizi", "prima gemini", "priorità"), "un elenco separato da virgole, es. gemini,groq,openrouter",
      SettingClass.IMMEDIATE),
    SettingEntry("riserva_automatica", "Riserva automatica", "servizi",
      listOf("riserva automatica", "failover", "passa a un altro servizio"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("ragionamento", "Ragionamento", "modelli",
      listOf("ragionamento", "impegno", "pensa di più"), "auto / basso / medio / alto", SettingClass.IMMEDIATE),
    SettingEntry("comandi_rapidi", "Comandi rapidi", "azioni",
      listOf("comandi rapidi", "comandi offline"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("oggi", "Cosa mostra «Oggi»", "chat",
      listOf("oggi", "pagina oggi", "riepilogo di oggi"),
      "meteo, trasporti, calendario, scuola (con azione imposta / aggiungi / togli), oppure nessuno / tutto / predefinito",
      SettingClass.IMMEDIATE),
    SettingEntry("ricerca_web_servizio", "Ricerca sul web del servizio", "servizi",
      listOf("ricerca web del servizio", "cerca col servizio"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("ricorda_da_solo", "Ricorda da solo", "memoria",
      listOf("ricorda da solo", "salva i ricordi da sola", "memoria automatica"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("notifiche_risposte", "Notifiche delle risposte", "notifiche",
      listOf("notifiche delle risposte", "avvisami quando rispondi"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("tema", "Tema", "aspetto",
      listOf("tema scuro", "tema chiaro", "tema nero", "amoled"), "sistema / chiaro / scuro / nero (amoled)", SettingClass.IMMEDIATE),
    SettingEntry("azioni", "Azioni sul telefono e nelle app", "azioni",
      listOf("azioni", "accendi le azioni", "spegni le azioni"), ON_OFF, SettingClass.IMMEDIATE),
    SettingEntry("azioni_fidate", "Azioni fidate", "azioni",
      listOf("azioni fidate", "senza chiedermelo", "non chiedere conferma"),
      "il nome di uno strumento con azione aggiungi / togli (\"nessuna\" con togli per svuotare)", SettingClass.IMMEDIATE),
    SettingEntry("politica_dati_openrouter", "Politica dei dati di OpenRouter", "servizi",
      listOf("politica dei dati", "dati openrouter", "privacy openrouter"), "account / nega", SettingClass.IMMEDIATE),
    // ── Classe B · Con un tocco ─────────────────────────────────────────────────────────────────────────────────────
    SettingEntry("solo_gratuiti", "Solo modelli gratuiti", "modelli",
      listOf("solo gratuiti", "solo modelli gratuiti", "niente costi"), "on (subito) / off (con un tocco)", SettingClass.CONDITIONAL),
    SettingEntry("tetto_spesa", "Tetto giornaliero di richieste", "servizi",
      listOf("tetto di spesa", "limite giornaliero", "tetto"), "un numero da 1 a 100000, oppure nessuno", SettingClass.CONFIRM_TAP),
    SettingEntry("chiavi", "Chiavi dei servizi", "chiavi",
      listOf("chiavi api", "aggiungi una chiave", "togli la chiave"),
      "aggiungi / cambia / togli: Aria non vede mai la chiave, apre la pagina", SettingClass.CONFIRM_TAP, reversible = false),
    SettingEntry("cancella_chat", "Cancella una chat", "cancellazioni",
      listOf("cancella questa chat", "elimina la conversazione"), "corrente, oppure l'id della chat", SettingClass.CONFIRM_TAP,
      reversible = false),
    SettingEntry("cancella_cronologia", "Cancella la cronologia", "cancellazioni",
      listOf("cancella tutte le chat", "svuota la cronologia"), "tutto", SettingClass.CONFIRM_TAP, reversible = false),
    SettingEntry("cancella_ricordi", "Cancella tutti i ricordi", "cancellazioni",
      listOf("dimentica tutto", "cancella i ricordi"), "tutto", SettingClass.CONFIRM_TAP, reversible = false),
    SettingEntry("cancella_dalle_app", "Cancella «Dalle app»", "cancellazioni",
      listOf("cancella dalle app", "cronologia delle app"), "tutto, oppure il nome di un'app", SettingClass.CONFIRM_TAP,
      reversible = false),
    SettingEntry("consenso_app", "Consenso di un'app", "permessi",
      listOf("blocca l'app", "consenti all'app", "consensi"), "‹app›:consenti / blocca / chiedi / dimentica",
      SettingClass.CONFIRM_TAP),
    SettingEntry("permesso_android", "Permesso di Android", "permessi",
      listOf("permesso", "dai il permesso", "permessi di android"),
      "microfono, calendario, contatti, posizione, chiamate, notifiche, accesso_notifiche, non_disturbare, " +
        "impostazioni_sistema, assistente", SettingClass.CONFIRM_TAP, reversible = false),
  )

  private val byKey: Map<String, SettingEntry> = entries.associateBy { it.key }

  /** Le chiavi del catalogo, nell'ordine: l'`enum` di `imposta` (piu' [LAST]). */
  val keys: List<String> = entries.map { it.key }

  fun find(key: String?): SettingEntry? = key?.let { byKey[it] }

  fun inSection(section: String): List<SettingEntry> = entries.filter { it.section == section }

  /** I titoli per una chiave, anche dopo che e' uscita dal catalogo (la cronologia dei cambi resta leggibile). */
  fun titleOf(key: String): String = byKey[key]?.title ?: key
}
