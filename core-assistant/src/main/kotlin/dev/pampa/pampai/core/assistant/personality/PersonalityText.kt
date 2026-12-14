package dev.pampa.pampai.core.assistant.personality

import java.text.Normalizer
import java.util.Locale

/**
 * F12.pampai.20a · Il testo di `soul.md`: tre sezioni canoniche (`## Il mio carattere`, `## Con te`, `## Cose che ho
 * imparato`), sempre in quest'ordine, con `\n` e senza spazi in fondo alle righe.
 */
object PersonalityText {

  /** `\n`, niente spazi in fondo alle righe, niente righe vuote in testa e in coda. */
  fun normalize(text: String): String =
    text.replace("\r\n", "\n").replace('\r', '\n').lines().joinToString("\n") { it.trimEnd() }.trim()

  /**
   * Le tre sezioni di [text]. Le righe prima del primo titolo vanno nel carattere; un titolo canonico ripetuto unisce le
   * sue righe; un titolo che non e' canonico (`# …`, `### …`) diventa una riga normale, senza i cancelletti: nel prompt
   * nessuna riga di `soul.md` puo' fingersi un titolo nuovo.
   */
  fun sections(text: String): Map<PersonalitySection, String> {
    val bodies = PersonalitySection.entries.associateWith { StringBuilder() }
    var current = PersonalitySection.CARATTERE
    for (raw in normalize(text).lines()) {
      val heading = headingOf(raw)
      if (heading != null) {
        current = heading
        continue
      }
      val line = if (raw.trimStart().startsWith("#")) raw.trimStart().trimStart('#').trim() else raw
      val body = bodies.getValue(current)
      if (body.isNotEmpty()) body.append('\n')
      body.append(line)
    }
    return bodies.mapValues { (_, body) -> collapseBlankLines(body.toString()).trim() }
  }

  /** Il testo con le tre sezioni nell'ordine canonico, una riga vuota fra una e l'altra. */
  fun render(sections: Map<PersonalitySection, String>): String = PersonalitySection.entries.joinToString("\n\n") { section ->
    val body = sections[section].orEmpty().trim()
    if (body.isEmpty()) "## ${section.heading}" else "## ${section.heading}\n$body"
  }

  /** [text] riscritto con le tre sezioni canoniche (la «normalizzazione pulita» di un salvataggio dell'utente). */
  fun canonicalize(text: String): String = render(sections(text))

  /** Vero se [text] ha gia' le tre sezioni canoniche, ognuna una volta sola. */
  fun hasCanonicalSections(text: String): Boolean {
    val found = normalize(text).lines().mapNotNull(::headingOf)
    return found.size == PersonalitySection.entries.size && found.toSet().size == PersonalitySection.entries.size
  }

  /** Solo «Il mio carattere», per il telefono bloccato: le altre sezioni possono parlare dell'utente. */
  fun characterOnly(text: String): String {
    val body = sections(text)[PersonalitySection.CARATTERE].orEmpty()
    val heading = "## ${PersonalitySection.CARATTERE.heading}"
    return if (body.isEmpty()) heading else "$heading\n$body"
  }

  /** L'esito di [replaceInSection]. */
  sealed interface Edit {
    data class Done(val text: String) : Edit
    data object NotFound : Edit
    data object Ambiguous : Edit
  }

  /**
   * Sostituisce [before] con [after] nella sola sezione [section] di [text] (canonicalizzato). Con [before] vuoto [after]
   * si aggiunge in coda alla sezione, su una riga sua; con [after] vuoto la frase si toglie. [before] deve comparire una
   * volta sola nella sezione: niente cambi fuori sezione e niente intestazioni toccate.
   */
  fun replaceInSection(text: String, section: PersonalitySection, before: String, after: String): Edit {
    val all = sections(text).toMutableMap()
    val body = all[section].orEmpty()
    val cleanAfter = normalize(after)
    val updated = if (before.isEmpty()) {
      if (body.isEmpty()) cleanAfter else "$body\n$cleanAfter"
    } else {
      val first = body.indexOf(before)
      if (first < 0) return Edit.NotFound
      if (body.indexOf(before, first + before.length) >= 0) return Edit.Ambiguous
      body.substring(0, first) + cleanAfter + body.substring(first + before.length)
    }
    all[section] = tidy(updated)
    return Edit.Done(render(all))
  }

  private fun tidy(body: String): String =
    collapseBlankLines(body.lines().joinToString("\n") { it.replace(Regex(" {2,}"), " ").trimEnd() }).trim()

  private fun collapseBlankLines(text: String): String = text.replace(Regex("\n{3,}"), "\n\n")

  private fun headingOf(line: String): PersonalitySection? {
    val t = line.trim()
    if (!t.startsWith("##") || t.startsWith("###")) return null
    val title = fold(t.removePrefix("##").trim())
    return PersonalitySection.entries.firstOrNull { fold(it.heading) == title }
  }

  private val marks = Regex("\\p{M}+")

  private fun fold(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ITALIAN), Normalizer.Form.NFD).replace(marks, "").replace(Regex("\\s+"), " ").trim()
}
