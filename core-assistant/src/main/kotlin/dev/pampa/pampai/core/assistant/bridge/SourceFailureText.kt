package dev.pampa.pampai.core.assistant.bridge

/**
 * La frase in italiano di una lettura (o di un lavoro) fermata da una fonte collegata ([sourceFailure]): e' il testo che
 * il modello riceve come risultato dello strumento, e quindi quello che puo' finire, ripetuto, nella risposta all'utente.
 * Prima era il codice stesso (`PERSONAL_SOURCE_INTENT_REQUIRED`, `TURN_HAS_NO_PRIVATE_SCOPE`...) e il modello lo
 * ripeteva in chat. Il codice resta, strutturato, in `ToolError.code` per chi lo controlla (le prove della privacy del
 * turno, il registro delle operazioni); nel testo mai.
 *
 * Le frasi parlano come Aria all'utente: dicono cosa non e' successo, perche' in parole semplici, e cosa si puo' fare.
 */
internal object SourceFailureText {

  /** Il nome della pagina delle fonti nell'app (`Fonti collegate`). */
  private const val SOURCES_PAGE = "Fonti collegate"

  private val texts: Map<String, String> = mapOf(
    "PERSONAL_SOURCE_INTENT_REQUIRED" to
      "Non ho letto questa fonte personale: la domanda non chiede in modo esplicito i dati che contiene. Se ti servono, " +
      "chiedimeli direttamente, per esempio «che voti ho preso in matematica?» o «cosa ho ascoltato di recente?».",
    "TURN_HAS_NO_PRIVATE_SCOPE" to
      "Non ho letto questa fonte personale: la sezione che servirebbe per questa domanda non è collegata o non è abilitata. " +
      "Puoi attivarla in $SOURCES_PAGE e poi richiedermelo.",
    "SOURCE_SCOPE_REQUIRED_OR_AMBIGUOUS" to
      "Non ho fatto questa lettura: non corrisponde alla sezione autorizzata per questa domanda, oppure account, studente o " +
      "anno da usare non sono univoci. Va letta solo la sezione che serve alla richiesta; se manca, si sceglie in $SOURCES_PAGE.",
    "SOURCE_SCOPE_CHANGED_OR_EXCLUDED" to
      "Non ho letto questa fonte: le sue autorizzazioni sono cambiate o la sezione è stata esclusa. Puoi controllarle in $SOURCES_PAGE.",
    "TURN_READ_CONTEXT_REQUIRED" to
      "Questa fonte personale si legge solo dentro una domanda fatta in chat: qui non l'ho letta.",
    "UNBOUND_SOURCE_JOB" to
      "Questa operazione non appartiene a questa fonte o a questa conversazione: non posso seguirla.",
    "SOURCE_AUTHORITY_MISMATCH" to
      "La richiesta non corrisponde all'app collegata: non l'ho inviata.",
    "invalid_capabilities" to
      "Non riesco a verificare l'account dell'app collegata: non ho letto niente. Controlla l'accesso nell'app e riprova.",
    "account_mismatch" to
      "L'account indicato non è quello collegato all'app: non ho letto niente.",
    "invalid_tracks" to
      "Non ho aggiunto il brano alla playlist: l'indirizzo Spotify non esiste o non è valido. Controlla il link e riprova.",
  )

  /** Quando la fonte non dice di piu': mai il codice. */
  private const val GENERIC = "La fonte collegata non ha permesso questa lettura in questo momento: non ho letto niente."

  /** La frase di [code]: una nota, o quella generica. Mai il codice. */
  fun of(code: String): String = texts[code] ?: GENERIC
}
