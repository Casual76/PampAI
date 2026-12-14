package dev.pampa.pampai.core.assistant.personality

import kotlinx.serialization.Serializable

/**
 * F12.pampai.20a · Le tre sezioni canoniche di `soul.md`: [argument] e' il valore del parametro `parte` di
 * `aggiorna_personalita`, [heading] il titolo `## …` nel file.
 */
enum class PersonalitySection(val argument: String, val heading: String) {
  CARATTERE("carattere", "Il mio carattere"),
  CON_TE("con_te", "Con te"),
  IMPARATO("imparato", "Cose che ho imparato"),
  ;

  companion object {
    fun fromArgument(value: String?): PersonalitySection? = entries.firstOrNull { it.argument == value?.trim() }
  }
}

/** Chi ha fatto una versione di `soul.md`, per la cronologia («Tu», «Aria», «Annullato», «Ripristino»…). */
enum class PersonalityAuthor {
  /** Il testo di partenza (o quello trovato su disco prima della prima modifica). */
  ORIGINAL,

  /** L'utente, scrivendo nella pagina «La personalità di Aria». */
  USER,

  /** Aria, con `aggiorna_personalita`. */
  ARIA,

  /** «Annulla» dalla card della chat. */
  UNDO,

  /** «Torna a questa versione». */
  RESTORE,

  /** «Torna all'originale». */
  DEFAULT,

  /** Le versioni piu' vecchie accorpate oltre le [PersonalityPolicy.MAX_HISTORY_ENTRIES]. */
  MERGED,
}

/**
 * Una versione di `soul.md` nella cronologia (`soul-history.json`): il testo intero dopo il cambio, e per i cambi di Aria
 * il prima e il dopo del pezzo, il motivo e la fonte. Il testo intero rende ogni versione ripristinabile da sola.
 */
@Serializable
data class PersonalityVersion(
  val id: String,
  val atMillis: Long,
  val author: PersonalityAuthor,
  /** `soul.md` intero dopo questa versione. */
  val text: String,
  /** Per i cambi di Aria: `soul.md` intero subito prima, per un «Annulla» esatto. */
  val previousText: String? = null,
  /** La sezione toccata (`PersonalitySection.argument`), per i cambi di Aria. */
  val section: String? = null,
  val before: String? = null,
  val after: String? = null,
  val reason: String? = null,
  /** «una pagina web», «Fluid Weather»…: da dove viene il cambio di Aria, se da una lettura. */
  val source: String? = null,
  /** Vero dopo «Annulla» su un cambio di Aria. */
  val undone: Boolean = false,
  /** Per [PersonalityAuthor.UNDO] e [PersonalityAuthor.RESTORE]: la versione di riferimento. */
  val restoredFrom: String? = null,
  /** Per [PersonalityAuthor.MERGED]: quante versioni sono state accorpate qui. */
  val mergedCount: Int = 0,
)

/** Il contenuto di `soul-history.json`: il testo corrente, le versioni e il registro dei cambi di Aria per il tetto del giorno. */
@Serializable
internal data class PersonalityHistoryFile(
  val format: Int = 1,
  val current: String,
  val versions: List<PersonalityVersion> = emptyList(),
  /** Gli istanti dei cambi applicati da Aria (anche se poi annullati): il tetto di [PersonalityPolicy.MAX_CHANGES_PER_DAY]. */
  val ariaChanges: List<Long> = emptyList(),
)

/** Lo stato della personalita' per la pagina e per il motore. */
data class PersonalitySnapshot(
  /** La base (`base.md`), in sola lettura. */
  val baseText: String,
  /** `soul.md` corrente (o il predefinito, in sola lettura, se la cassaforte non si legge). */
  val soulText: String,
  /** Vero se `soul.md` e' uguale al testo di partenza. */
  val isDefault: Boolean,
  /** Le versioni, dalla piu' recente alla piu' vecchia (al piu' [PersonalityPolicy.MAX_HISTORY_ENTRIES]). */
  val history: List<PersonalityVersion>,
  /** Non nullo se la cassaforte non si legge: si legge, non si salva. */
  val readOnlyProblem: String?,
  /** Quanti cambi di Aria ci sono stati oggi (nel fuso del telefono). */
  val dailyAriaChangesUsed: Int,
  /** Vero dopo il primo caricamento (riuscito o no). */
  val loaded: Boolean = true,
) {
  /** Quante versioni vecchie sono state accorpate (0 se nessuna). */
  val mergedVersions: Int get() = history.filter { it.author == PersonalityAuthor.MERGED }.sumOf { it.mergedCount }
}

/** L'esito di un salvataggio dell'utente, di «Torna a questa versione» o di «Torna all'originale». */
sealed interface PersonalityWriteResult {
  data class Saved(val versionId: String, val soul: String) : PersonalityWriteResult
  data class Unchanged(val soul: String) : PersonalityWriteResult
  data class Refused(val code: String, val message: String) : PersonalityWriteResult
}

/** L'esito di un cambio di Aria con `aggiorna_personalita`. */
sealed interface PersonalityApplyResult {
  data class Applied(
    val versionId: String,
    val previousSoul: String,
    val newSoul: String,
    val section: PersonalitySection,
    val beforeExcerpt: String,
    val afterExcerpt: String,
    val reason: String,
    val sourceLabel: String?,
  ) : PersonalityApplyResult

  data class Refused(val code: String, val userSafeMessage: String) : PersonalityApplyResult
}

/** L'esito di «Annulla» sulla card della chat. */
sealed interface PersonalityUndoResult {
  data class Undone(val versionId: String, val soul: String) : PersonalityUndoResult
  data object AlreadyUndone : PersonalityUndoResult
  data class Stale(val message: String) : PersonalityUndoResult
  data object NotFound : PersonalityUndoResult
  data class Refused(val code: String, val message: String) : PersonalityUndoResult
}
