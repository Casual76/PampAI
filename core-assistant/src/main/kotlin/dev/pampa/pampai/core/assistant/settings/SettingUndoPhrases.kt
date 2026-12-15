package dev.pampa.pampai.core.assistant.settings

import java.text.Normalizer
import java.util.Locale

/**
 * F12.pampai.20b · Le frasi brevi di annullamento puro («annulla», «torna indietro», «rimetti com'era»…): dette subito dopo un
 * cambio di impostazione, l'engine annulla davvero senza chiamare il modello. Solo la frase intera, con al piu' un «Aria»,
 * un «ok» o un «per favore» intorno: «annulla la sveglia» o «annulla l'iscrizione» passano al modello come sempre.
 */
object SettingUndoPhrases {
  private val PHRASES: Set<String> = setOf(
    "annulla", "annulla tutto", "torna indietro", "rimetti com era", "rimetti come era", "rimetti come prima",
    "annulla il cambio", "annulla l ultimo cambio", "annulla i cambi", "annulla il cambiamento",
  )
  private val FILLERS: List<String> = listOf("aria", "ok", "okay", "no", "anzi", "scusa", "per favore", "grazie", "dai", "ehi")

  fun matches(question: String): Boolean {
    var text = normalize(question)
    if (text.isEmpty() || text.length > 60) return false
    var changed = true
    while (changed) {
      changed = false
      for (filler in FILLERS) {
        if (text.startsWith("$filler ")) {
          text = text.removePrefix("$filler ").trim()
          changed = true
        }
        if (text.endsWith(" $filler")) {
          text = text.removeSuffix(" $filler").trim()
          changed = true
        }
      }
    }
    return text in PHRASES
  }

  private fun normalize(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
      .replace(Regex("\\p{M}+"), "")
      .replace(Regex("[^a-z0-9]+"), " ")
      .trim()
      .replace(Regex(" +"), " ")
}
