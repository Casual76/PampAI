package dev.pampa.pampai.core.assistant.voice

import dev.pampa.pampai.core.assistant.settings.SttMode

/**
 * Quale ascolto si puo' fare davvero, dato cosa chiede l'utente e cosa offre il telefono. Puro,
 * cosi' si prova sulla JVM: e' la tabella delle degradazioni della decisione "STT doppio".
 *
 * Due catture concorrenti sono impossibili (Android da' il microfono a una sola app): il doppio
 * esiste solo se il riconoscitore on-device accetta l'audio da un tubo (Android 13+).
 */
object SttPolicy {

  fun resolve(requested: SttMode, canBeFed: Boolean, systemAvailable: Boolean, sttKeys: Boolean): SttMode = when (requested) {
    SttMode.DUAL -> when {
      canBeFed && sttKeys -> SttMode.DUAL
      sttKeys -> SttMode.WHISPER
      systemAvailable -> SttMode.SYSTEM
      else -> SttMode.WHISPER
    }
    SttMode.WHISPER -> if (sttKeys || !systemAvailable) SttMode.WHISPER else SttMode.SYSTEM
    SttMode.SYSTEM -> if (systemAvailable) SttMode.SYSTEM else SttMode.WHISPER
  }
}

/**
 * "Si'" e "no" detti a voce, per le conferme. Non sono simmetrici: per il no basta una parola in mezzo alla frase, il si'
 * vale solo se **tutta** la frase e' un assenso (2.0.1, G1). Prima bastava che ci fosse «si», «ok» o «certo»: «ok ma alle
 * sei» e «come si chiama?» confermavano l'azione, anche una cancellazione senza ritorno.
 */
object YesNo {
  /** Le parole che da sole vogliono dire si'. */
  private val yes = setOf(
    "si", "ok", "okay", "okey", "vai", "conferma", "confermo", "confermato", "certo", "certamente", "procedi", "esatto", "vabene", "daccordo",
    "affermativo", "fallo", "falla", "assolutamente", "perfetto", "volentieri", "ovviamente",
    "yes", "yeah", "yep", "sure", "confirm", "confirmed", "goahead", "doit", "ofcourse", "alright", "absolutely",
  )

  /** Le parole che accompagnano un si' senza cambiarlo: la cortesia, il nome di Aria, il verbo dell'azione ripetuto. */
  private val around = setOf(
    "grazie", "mille", "aria", "pure", "dai", "bene", "prego", "perfavore", "perpiacere", "subito", "adesso", "ora", "cosi", "e", "tranquilla",
    "cancella", "cancellalo", "cancellala", "cancellali", "cancellale", "elimina", "eliminalo", "eliminala", "eliminali", "eliminale",
    "chiama", "chiamalo", "chiamala", "chiamali", "chiamale", "manda", "mandalo", "mandala", "invia", "invialo", "inviala", "crea", "crealo", "creala",
    "aggiungi", "aggiungilo", "aggiungila", "metti", "mettilo", "mettila", "dimentica", "dimenticalo", "dimenticala", "dimenticali", "dimenticale",
    "spegni", "spegnila", "spegnilo", "accendi", "accendilo", "accendila",
    "please", "thanks", "thank", "you",
  )
  private val no = setOf("no", "annulla", "ferma", "fermati", "lascia", "niente", "non", "nope", "negativo", "aspetta", "stop", "mai", "dont", "cancel", "wait", "never")

  /** Quante frasi dicono qualcosa, oltre alla cortesia. */
  private fun sentences(text: String): Int = text.split(Regex("[.!?;…]+")).count { s -> words(s).any { it !in around } }

  /** Vero per si', falso per no, null se non si capisce. */
  fun parse(text: String): Boolean? {
    val said = words(text)
    if (said.isEmpty()) return null
    if (said.any { it in no }) return false
    // «Sicuro?», «sure?»: chi chiede non ha ancora detto si'. E con due frasi non si sa a chi parlava (il passeggero, la
    // radio): si richiede. La cortesia dopo il punto («Sì. Grazie.») non conta come un'altra frase.
    if (text.trimEnd().endsWith('?') || sentences(text) > 1) return null
    return if (said.any { it in yes } && said.all { it in yes || it in around }) true else null
  }

  private fun words(text: String): List<String> = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    .replace(Regex("\\bva bene\\b"), "vabene").replace(Regex("\\bd accordo\\b"), "daccordo").replace(Regex("\\bcerto che si\\b"), "certo")
    .replace(Regex("\\bper (favore|piacere)\\b"), "per$1").replace(Regex("\\bgo ahead\\b"), "goahead").replace(Regex("\\bdo it\\b"), "doit")
    .replace(Regex("\\bof course\\b"), "ofcourse").replace(Regex("\\ball right\\b"), "alright").replace(Regex("\\bdon t\\b"), "dont")
    .split(" ").filter { it.isNotEmpty() }
}
