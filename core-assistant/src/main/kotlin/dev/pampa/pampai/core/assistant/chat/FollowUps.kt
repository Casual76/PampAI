package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.tools.Surface
import java.text.Normalizer

/**
 * F12.pampai.6b3 (§§ 3.1–3.2, DC-2) · I suggerimenti di seguito: **quando** ci sono e **quali** si tengono. Kotlin puro,
 * senza Compose ne' engine vivo: le regole si provano una per una (`FollowUpsTest`).
 *
 * Si guardano in due momenti:
 * - **prima del turno** ([beforeTurn]) solo coi fatti stabili per la conversazione (l'interruttore, la superficie, il modo):
 *   decidono la riga del prompt di sistema, che resta ferma per la conversazione (`PromptBuilder.buildSystem`), e quanti
 *   seguiti chiedere all'engine. Un allegato, una condivisione o il telefono bloccato non la cambiano: una foto mandata a meta'
 *   chat non deve rompere la cache del fornitore;
 * - **dopo il turno** ([afterTurn]) con tutto il resto, che cambia da una domanda all'altra: butta i seguiti che l'engine ha
 *   dato.
 *
 * Sulla R38 (P-46, tappa 8) [AVAILABLE] e' acceso: la riga del prompt, `AskInput.followUps`, la separazione dopo la risposta
 * e l'interruttore nelle impostazioni sono attivi.
 */
object FollowUpPolicy {

  /** Acceso dalla tappa 8 della `.6b3` su R38 (P-46): riga del prompt, `AskInput.followUps`, filtro e interruttore attivi. */
  const val AVAILABLE: Boolean = true

  /** Il tipo dei chip di seguito: `[[segue:…]]` (nella tappa 8 uguale a `ChipParser.FOLLOW_UP_ID` della R38). */
  const val FOLLOW_UP_ID: String = "segue"

  /** Al piu' tanti caratteri per suggerimento (nella tappa 8 uguale a `ChipParser.FOLLOW_UP_MAX_CHARS`). */
  const val MAX_CHARS: Int = 60

  /** Al piu' tre suggerimenti (DC-2: «due o tre»). E' anche quanti se ne chiedono all'engine. */
  const val COUNT: Int = 3

  /** Almeno due: uno solo vale come «nessun passo utile» (DC-2), e non se ne tiene nessuno. */
  const val MIN: Int = 2

  /**
   * Prima del turno: i suggerimenti si chiedono (la riga del prompt, `AskInput.followUps`) solo con [available], con
   * l'interruttore acceso, nella chat di PampAI e scrivendo. **Non prende** allegati, condivisione, altra app, blocco, letture
   * esterne ne' turno privato: quelli cambiano da una domanda all'altra e li guarda [afterTurn].
   */
  fun beforeTurn(enabled: Boolean, surface: Surface, mode: AskMode, available: Boolean = AVAILABLE): Boolean =
    available && enabled && surface == Surface.APP && mode == AskMode.TEXT

  /** I fatti di un turno finito che decidono se i suggerimenti restano ([afterTurn]). */
  data class TurnFacts(
    /** Il telefono era bloccato: niente dati personali, e niente proposte. */
    val locked: Boolean = false,
    /** Il turno ha letto web, schermo, notifiche o un'altra app (`MemoryProvenance.readsExternal`). */
    val externalReads: Boolean = false,
    /** La domanda aveva degli allegati. */
    val attachments: Boolean = false,
    /**
     * C'e' in vista un testo arrivato da «Condividi» e non confermato, di questo messaggio o di uno di prima. Quello che Aria ha
     * letto prima (web, mail, allegati) non conta: un suggerimento parte solo con un tocco, e le protezioni valgono anche dopo.
     */
    val shareUnconfirmed: Boolean = false,
    /** La domanda viene da un'altra app. */
    val fromExternalApp: Boolean = false,
    /** Un turno privato (o una ricerca nelle fonti, che non passa mai di qui). */
    val privateTurn: Boolean = false,
    /** La risposta e' finita bene, con un `Done`: un errore, uno Stop, un comando rapido no. */
    val done: Boolean = true,
  )

  /**
   * Dopo il turno: i suggerimenti dati dall'engine restano solo se c'erano prima ([before], cioe' [beforeTurn]) e il turno non
   * ha niente che li escluda: «mai dopo un turno che ha letto web, schermo, notifiche o allegati, mai a voce, mai dopo un
   * errore» (DC-2, O-5). Il minimo di due lo guarda [clean].
   */
  fun afterTurn(before: Boolean, facts: TurnFacts): Boolean =
    before && facts.done && !facts.locked && !facts.externalReads && !facts.attachments && !facts.shareUnconfirmed &&
      !facts.fromExternalApp && !facts.privateTurn

  /**
   * I nomi propri delle app della tabella di `apri_app` (`Device.KNOWN`): solo quelli, non le parole comuni della stessa
   * tabella («meteo», «musica», «registro», «mappe», «aria»…). «E il meteo di domani?» e' un buon suggerimento.
   */
  val PROPER_APP_NAMES: List<String> = listOf(
    "classeviva", "fluid weather", "fluidweather", "fluid transit", "convert to it", "pampa store", "fluidify", "spotify",
    "pampai", "whatsapp", "telegram", "youtube", "chrome", "maps", "gmail", "instagram",
  )

  private val ADDRESS = Regex("""\b[\p{L}\d-]+\.(it|com|org|net|io|app|dev|eu|info)\b""", RegexOption.IGNORE_CASE)

  /**
   * Quali suggerimenti si tengono, nell'ordine, fra quelli dati dall'engine:
   * - solo `segue` con un testo, rifilato; al piu' [MAX_CHARS] caratteri; una riga, senza caratteri di controllo ne'
   *   invisibili;
   * - niente indirizzi (`://`, `www.`, `@`, una parola che finisce con un dominio), niente `[[` ne' `]]`;
   * - niente nomi di app (O-5): le etichette delle app collegate ([appNames]) e [PROPER_APP_NAMES], come parole intere,
   *   senza distinguere maiuscole e accenti;
   * - non la domanda appena fatta, niente doppioni, al piu' [COUNT];
   * - **almeno [MIN]**: se ne resta uno solo, nessuno.
   */
  fun clean(followUps: List<AnswerChip>, question: String, appNames: Collection<String>): List<AnswerChip> {
    val names = (appNames.map { words(it) } + PROPER_APP_NAMES.map { words(it) }).filter { it.isNotBlank() }.toSet()
    val asked = plain(question)
    val seen = HashSet<String>()
    val kept = followUps.asSequence()
      .filter { it.id == FOLLOW_UP_ID }
      .map { it.value.orEmpty().trim() }
      .filter { it.isNotEmpty() && fits(it) && !hasAddress(it) && "[[" !in it && "]]" !in it }
      .filter { text -> val padded = " ${words(text)} "; names.none { " $it " in padded } }
      .filter { plain(it) != asked && seen.add(plain(it)) }
      .take(COUNT)
      .map { AnswerChip(FOLLOW_UP_ID, it) }
      .toList()
    return if (kept.size < MIN) emptyList() else kept
  }

  /** Una riga sola di al piu' [MAX_CHARS] caratteri, senza controlli, invisibili, segni di direzione o separatori di riga. */
  private fun fits(text: String): Boolean {
    if (text.codePointCount(0, text.length) > MAX_CHARS) return false
    return text.codePoints().noneMatch { cp ->
      when (Character.getType(cp)) {
        Character.CONTROL.toInt(), Character.FORMAT.toInt(), Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt() -> true
        else -> false
      }
    }
  }

  private fun hasAddress(text: String): Boolean =
    "://" in text || "www." in text.lowercase() || "@" in text || ADDRESS.containsMatchIn(text)

  private val WORD_TOKENS = Regex("""[\p{L}\p{N}]+""")
  private val WHITESPACE = Regex("""\s+""")
  private val DIACRITICS = Regex("""\p{M}+""")

  /** Minuscolo, senza accenti, parole intere separate da uno spazio. */
  private fun words(text: String): String =
    WORD_TOKENS.findAll(foldAccents(text.lowercase())).joinToString(" ") { it.value }

  /** Per i doppioni e la domanda: senza distinguere maiuscole e spazi. */
  private fun plain(text: String): String = text.trim().lowercase().replace(WHITESPACE, " ")

  private fun foldAccents(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "")
}
