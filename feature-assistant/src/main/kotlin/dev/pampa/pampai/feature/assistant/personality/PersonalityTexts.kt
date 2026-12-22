package dev.pampa.pampai.feature.assistant.personality

import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.personality.PersonalityAuthor
import dev.pampa.pampai.core.assistant.personality.PersonalityPolicy
import dev.pampa.pampai.core.assistant.personality.PersonalitySection
import dev.pampa.pampai.core.assistant.personality.PersonalityVersion
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** F12.pampai.20a · Le parole della pagina «La personalità di Aria» e della card in chat, in un posto solo. */
internal object PersonalityTexts {
  const val TITLE = "La personalità di Aria"
  const val SUBTITLE = "Come ti parla. La scrivi tu, e la aggiorna anche lei: ogni cambio resta nella cronologia."
  const val BASE_TITLE = "I punti fermi di Aria"
  const val BASE_DETAIL = "La base: non la cambia nessuna personalità, solo gli aggiornamenti di PampAI."
  const val SOUL_TITLE = "La sua personalità"
  const val SOUL_DETAIL = "Tre parti: il carattere, come parla con te, cosa ha imparato."
  const val SAVE = "Salva"
  const val DOWNLOAD = "Scarica soul.md"
  const val DOWNLOAD_DETAIL = "Il testo della personalità come file Markdown"
  const val RESTORE_DEFAULT = "Torna all'originale"
  const val RESTORE_DEFAULT_DETAIL = "Il testo di partenza di Aria; il tuo resta nella cronologia"
  const val RESTORE_VERSION = "Torna a questa versione"
  const val HISTORY_TITLE = "Cronologia"
  const val READ_ONLY_TITLE = "Cassaforte in sola lettura"
  const val READ_ONLY_MESSAGE = "Puoi leggere la base e il testo predefinito, non salvare modifiche."
  const val RETRY = "Riprova"
  const val CURRENT = "In uso"
  const val SAVED = "Personalità salvata."
  const val UNCHANGED = "Non è cambiato niente."
  const val RESTORED_DEFAULT = "Tornata al testo di partenza."
  const val RESTORED_VERSION = "Tornata alla versione scelta."
  const val LEAVE_TITLE = "Uscire senza salvare?"
  const val LEAVE_MESSAGE = "Quello che hai cambiato nella personalità andrà perso."
  const val LEAVE_STAY = "Resta qui"
  const val LEAVE_CONFIRM = "Esci senza salvare"
  /** Al posto di «Salva» quando la scrittura dura. */
  const val SAVING = "Sto salvando…"
  const val SAVING_TITLE = "Sto ancora salvando"
  const val SAVING_MESSAGE = "Finisco anche se esci. Se però non ci riesco, quello che hai cambiato andrà perso."
  const val SAVING_CONFIRM = "Esci"

  /** Le due domande prima di tornare a un testo di prima. Una bozza non salvata non e' in cronologia: si dice. */
  fun restoreDefaultMessage(unsaved: Boolean): String =
    "Aria torna al testo di partenza. " + if (unsaved) UNSAVED_LOST else "Quello di adesso resta nella cronologia: puoi tornarci quando vuoi."
  fun restoreVersionMessage(unsaved: Boolean): String =
    "La personalità torna com'era in quella versione. " + if (unsaved) UNSAVED_LOST else "Anche questo resta nella cronologia."
  private const val UNSAVED_LOST = "Quello che hai scritto e non hai salvato andrà perso: nella cronologia restano solo i testi salvati."
  const val EXPORT_FAILED = "Non sono riuscita a preparare il file."
  const val CHOOSER = "Scarica soul.md"

  /** La card in chat. */
  const val CARD_TITLE = "Ho cambiato la mia personalità"
  const val CARD_TITLE_UNDONE = "Cambio di personalità annullato"
  const val CARD_UNDO = "Annulla"
  const val CARD_OPEN = "Personalità"

  /** «812 / 1.500». */
  fun counter(length: Int): String = "${format(length)} / ${format(PersonalityPolicy.MAX_SOUL_CHARS)}"

  private fun format(n: Int): String = String.format(Locale.ITALIAN, "%,d", n)

  /** Chi ha fatto la versione: «Tu», «Aria», «Annullato», «Ripristino». */
  fun author(author: PersonalityAuthor): String = when (author) {
    PersonalityAuthor.USER -> "Tu"
    PersonalityAuthor.ARIA -> "Aria"
    PersonalityAuthor.UNDO -> "Annullato"
    PersonalityAuthor.RESTORE, PersonalityAuthor.DEFAULT -> "Ripristino"
    PersonalityAuthor.ORIGINAL -> "Originale"
    PersonalityAuthor.MERGED -> "Versioni vecchie"
  }

  private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ITALIAN)

  fun date(atMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    dateFormat.format(Instant.ofEpochMilli(atMillis).atZone(zone))

  /** Il titolo di una riga della cronologia: «Aria · 14 dic 2026, 18:00». */
  fun versionTitle(version: PersonalityVersion, zone: ZoneId = ZoneId.systemDefault()): String =
    "${author(version.author)} · ${date(version.atMillis, zone)}"

  private fun sectionHeading(argument: String?): String =
    PersonalitySection.fromArgument(argument)?.heading ?: "la personalità"

  /** Il cambio in breve: «prima → dopo», o «Aggiunto in «Con te»: …». */
  fun change(before: String?, after: String?, section: String?): String {
    val b = before.orEmpty().trim()
    val a = after.orEmpty().trim()
    return when {
      b.isEmpty() -> "Aggiunto in «${sectionHeading(section)}»: $a"
      a.isEmpty() -> "Tolto da «${sectionHeading(section)}»: $b"
      else -> "$b → $a"
    }
  }

  /** Il sottotitolo di una riga della cronologia. */
  fun versionSummary(version: PersonalityVersion): String = when (version.author) {
    PersonalityAuthor.ARIA -> listOfNotNull(
      change(version.before, version.after, version.section),
      version.reason?.takeIf { it.isNotBlank() },
      version.source?.let { "Dopo aver letto $it" },
      "annullato".takeIf { version.undone },
    ).joinToString(" · ")
    PersonalityAuthor.USER -> "Scritta da te"
    PersonalityAuthor.UNDO -> "Annullato un cambio di Aria"
    PersonalityAuthor.RESTORE -> "Tornata a una versione di prima"
    PersonalityAuthor.DEFAULT -> "Tornata al testo di partenza"
    PersonalityAuthor.ORIGINAL -> "Il testo di prima dei cambi"
    PersonalityAuthor.MERGED -> "${version.mergedCount} versioni più vecchie accorpate in una"
  }

  /** La riga sotto il titolo della cronologia. */
  fun historyDetail(count: Int, merged: Int): String = buildString {
    append(if (count == 1) "1 versione" else "$count versioni")
    append(", dalla più recente; al più ${PersonalityPolicy.MAX_HISTORY_ENTRIES}")
    if (merged > 0) append(". Le $merged più vecchie sono accorpate")
    append('.')
  }

  /** Il corpo della card in chat: il cambio, il perché, la fonte e l'eventuale nota di stato (es. Stale/NotFound). */
  fun cardLines(notice: PersistedMemoryNotice): List<String> = listOfNotNull(
    change(notice.previousText, notice.text, notice.personalitySection),
    notice.personalityReason?.takeIf { it.isNotBlank() }?.let { "Perché: $it" },
    notice.personalitySource?.takeIf { it.isNotBlank() }?.let { "Dopo aver letto $it" },
    notice.statusNote?.takeIf { it.isNotBlank() },
  )
}
