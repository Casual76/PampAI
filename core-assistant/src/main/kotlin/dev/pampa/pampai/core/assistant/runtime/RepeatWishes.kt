package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.pampa.pampai.core.assistant.receipts.RepeatDoubt
import dev.pampa.pampai.core.assistant.receipts.RepeatWish
import dev.pampa.pampai.core.assistant.tools.Text
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Che cosa vuole la domanda che segue una risposta interrotta, per le azioni che quella aveva gia' mandato. Legge solo le
 * parole della persona, e nel dubbio risponde [RepeatWish.UNCLEAR]: allora decide lei, sul foglio di conferma.
 */
internal object RepeatWishes {

  private val marks = Regex("\\p{M}+")
  private val courtesy = Regex("\\b(?:per favore|per piacere|perfavore|grazie|aria|ok|okay|va bene|dai|si|pure|allora|ora|adesso)\\b")
  private val edges = Regex("^[\\s,;:.!?…]+|[\\s,;:.!?…]+$")

  /** «Continua», «vai avanti con la storia», «finisci la risposta». */
  private val goOn = Regex("^(?:continu\\w*|prosegu\\w*|vai avanti|va avanti|riprend\\w*|finisci\\w*|termin\\w*|complet\\w*|conclud\\w*)\\b(.*)$")
  private val justGo = Regex("^(?:avanti|vai|e|poi|e poi)$")
  private val secondRequest = Regex("[,;:.!?]|\\b(?:e|ed|poi|anche|inoltre|pero|ma|intanto|mentre|invece)\\b")

  /** Cose che si continuano o si finiscono da sole: «termina il timer» e' un ordine, non «vai avanti». */
  private val things = Regex(
    "\\b(?:timer|svegli\\w*|music\\w*|bran\\w*|canzon\\w*|playlist|podcast|video|riproduzion\\w*|promemoria|event\\w*|torcia|luc[ei]|" +
      "volume|chiamat\\w*|messaggi\\w*|mail|email|navigazion\\w*|app)\\b",
  )

  private val again = Regex("\\b(?:di nuovo|nuovamente|ancora una volta|un'? ?altra volta|un'? ?altr[oa])\\b")
  private val act = Regex(
    "\\b(?:accend|spegn|attiv|disattiv|mett|impost|apr|chiud|avvi|lanci|fa(?:i|llo|lla|rlo|rla)\\b|cre|aggiung|mand|invi|chiam|telefon|alz|" +
      "abbass|salv|elimin|cancell|blocc|sblocc|prenot|punta|programm|condivid|riproduc|suon)\\w*",
  )
  private val redo = Regex(
    "\\b(?:riaccend|rispegn|riattiv|riapr|richiud|riavvi|rilanci|rimett|rimand|rinvi|reinvi|reimpost|ricre|rialz|riabbass|riaggiung|" +
      "rifa(?:i|llo|lla|rlo|rla|mmi)\\b)\\w*",
  )
  private val negation = Regex("\\b(?:non|senza|mai|evit\\w*)\\b")

  /** Parole di un testo o di una lettura: con loro «di nuovo» puo' voler dire la storia, non l'azione. */
  private val wordsOrReading = Regex(
    "\\b(?:raccont\\w*|stori[ae]|favol\\w*|poesi\\w*|ricett\\w*|spieg\\w*|rispost\\w*|rispond\\w*|dimmi|dirmi|dici\\w*|scriv\\w*|riscriv\\w*|" +
      "test[oi]|legg\\w*|riassu\\w*|elenc\\w*|continu\\w*|prosegu\\w*|avanti|parl\\w*|paragraf\\w*|punto|parte|fras[ei]|domand\\w*|tradu\\w*|" +
      "descri\\w*|ide[ae]|consigl\\w*|cerc\\w*|controll\\w*|guard\\w*|verific\\w*|calcol\\w*|mostr\\w*)\\b",
  )

  fun of(question: String): RepeatWish {
    val text = Normalizer.normalize(question.lowercase(Locale.ITALIAN), Normalizer.Form.NFD).replace(marks, "").replace('’', '\'')
    val asked = text.replace(courtesy, " ").replace(edges, "").replace(Regex("\\s+"), " ")
    val rest = goOn.find(asked)?.groupValues?.get(1)
    return when {
      justGo.matches(asked) -> RepeatWish.CONTINUE
      rest != null && !secondRequest.containsMatchIn(rest) && !things.containsMatchIn(rest) && !again.containsMatchIn(rest) -> RepeatWish.CONTINUE
      negation.containsMatchIn(text) || wordsOrReading.containsMatchIn(text) -> RepeatWish.UNCLEAR
      redo.containsMatchIn(text) || (again.containsMatchIn(text) && act.containsMatchIn(text)) -> RepeatWish.AGAIN
      else -> RepeatWish.UNCLEAR
    }
  }

  // ── le parole del foglio di conferma ──────────────────────────────────────────────────────────────────────────────

  private val names = mapOf(
    "timer_crea" to "un timer", "sveglia_crea" to "una sveglia", "promemoria_crea" to "un promemoria", "torcia" to "la torcia",
    "evento_crea" to "un evento nel calendario", "messaggio_prepara" to "un messaggio", "email_prepara" to "un'email",
    "chiama" to "una telefonata", "volume" to "il volume", "apri_app" to "aprire un'app", "apri_url" to "aprire un link",
    "musica_riproduci" to "la musica", "condividi" to "una condivisione",
  )

  /** Titolo e dettaglio per una ripetizione dubbia: quale azione, e perche' si chiede. */
  fun confirmation(doubt: RepeatDoubt): Pair<String, String> {
    val name = names[doubt.call.name] ?: doubt.call.name.replace('_', ' ')
    val values = if (AiMemoryPolicy.looksSecret(doubt.call.arguments.toString())) "" else Text.oneLine(values(doubt.call.arguments).joinToString(", "), 120)
    val what = "Azione: $name" + if (values.isEmpty()) "." else " ($values)."
    val why = when {
      !doubt.same -> "Prima che la risposta si fermasse ne avevo già fatta una simile."
      doubt.concluded -> "L'avevo già fatta prima che la risposta si fermasse."
      else -> "Era già partita prima che la risposta si fermasse, e non so com'è finita."
    }
    return (if (doubt.same) "Ripetere questa azione?" else "Fare anche questa azione?") to "$what\n$why"
  }

  private fun values(element: JsonElement): List<String> = when (element) {
    is JsonObject -> element.values.flatMap(::values)
    is JsonArray -> element.flatMap(::values)
    is JsonPrimitive -> listOfNotNull(element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() })
  }
}
