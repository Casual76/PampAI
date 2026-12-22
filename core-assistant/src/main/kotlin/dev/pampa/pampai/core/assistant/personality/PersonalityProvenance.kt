package dev.pampa.pampai.core.assistant.personality

import dev.pampa.pampai.core.assistant.memory.MemoryProvenance
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import java.text.Normalizer
import java.util.Locale

/**
 * F12.pampai.20a · Da dove viene un cambio di personalita' (DC-18, DC-9/10).
 *
 * - **Mail ricevute e messaggi scritti da altri** (Pampa Mail, le notifiche, lo schermo, un testo condiviso senza conferma):
 *   Aria non ne impara, **salvo** che sia l'utente a chiederlo in questa domanda
 *   ([userExplicitlyRequestedPersonalityChange], che legge solo la domanda dell'utente, mai il testo degli strumenti).
 * - **Le altre letture** (il web, le app collegate, il calendario…): il cambio passa le cinture, ma la card dice sempre da
 *   dove viene ([Reading.label]), cosi' «Annulla» e' a un tocco con la fonte sotto gli occhi.
 */
object PersonalityProvenance {

  enum class Kind {
    /** Nessuna lettura esterna nel turno. */
    NONE,

    /** Una lettura esterna che non e' una mail o un messaggio di altri: il cambio porta la fonte. */
    EXTERNAL,

    /** Mail ricevute, notifiche, messaggi, lo schermo o un testo condiviso: serve la richiesta esplicita (DC-18). */
    OTHERS_MESSAGES,
  }

  /** Cosa ha letto il turno e come dirlo nella card («una pagina web», «Pampa Mail»). */
  data class Reading(val kind: Kind, val label: String?)

  /** Come si chiama il testo di un'altra app arrivato con una condivisione o una selezione. */
  const val SHARED_TEXT = "un testo condiviso"

  /** Il pacchetto di Pampa Mail: tutto quello che legge e' posta. */
  const val MAIL_PACKAGE = "dev.pampa.mail"

  /** Gli strumenti di PampAI che portano dentro messaggi scritti da altri (notifiche, schermo con le chat). */
  val OTHERS_READERS: Set<String> = setOf("notifiche_recenti", "schermo_leggi", "schermo_guarda", "traduci_schermo")

  // «impostazioni» non e' posta: leggere o cambiare le proprie impostazioni non porta testo di altri.
  private val OTHERS_NAMES = Regex("(?i)(mail|(?<!im)posta|messagg|sms|chat|whatsapp|telegram|inbox|notific|conversa(zione|tion)_|thread)")

  /** Vero se lo strumento [name] (con l'app [app]) legge mail ricevute o messaggi scritti da altri. */
  fun readsOthersMessages(name: String, app: String?): Boolean =
    name in OTHERS_READERS || app == MAIL_PACKAGE ||
      (app != null && (app.contains("mail", ignoreCase = true) || app.contains("posta", ignoreCase = true))) ||
      (name != "conversazioni_cerca" && OTHERS_NAMES.containsMatchIn(name))

  /**
   * F12.pampai.20a (N1) · Se uno scambio precedente ancora nella finestra di storia ha letto mail o messaggi di altri
   * (`Message.ToolResult`), torna la sua etichetta («una mail», «le notifiche», «lo schermo», «dei messaggi»); altrimenti
   * null. Copre le chiamate ritardate al turno dopo con `longHistory = true`.
   */
  fun priorOthersLabel(toolNames: List<String>): String? {
    val hit = toolNames.lastOrNull { readsOthersMessages(it, app = null) } ?: return null
    return when {
      Regex("(?i)(mail|posta)").containsMatchIn(hit) -> "una mail"
      hit == "notifiche_recenti" || hit.contains("notific") -> "le notifiche"
      hit.startsWith("schermo") || hit == "traduci_schermo" -> "lo schermo"
      else -> "dei messaggi"
    }
  }

  /**
   * Classifica le letture del turno ([traces], nell'ordine in cui sono finite), un input non fidato ([untrustedInput]:
   * un testo condiviso senza conferma) ed eventuali letture di mail/messaggi rimaste negli scambi precedenti in finestra
   * ([priorOthersSource], N1). [appLabel] da' il nome di un'app collegata dal suo pacchetto.
   */
  fun classify(
    traces: List<PampaiToolTrace>,
    untrustedInput: Boolean,
    priorOthersSource: String? = null,
    appLabel: (String) -> String? = { null },
  ): Reading {
    val others = traces.lastOrNull { readsOthersMessages(it.name, it.app) }
    if (others != null) return Reading(Kind.OTHERS_MESSAGES, othersLabel(others, appLabel))
    if (untrustedInput) return Reading(Kind.OTHERS_MESSAGES, SHARED_TEXT)
    if (!priorOthersSource.isNullOrBlank()) return Reading(Kind.OTHERS_MESSAGES, priorOthersSource)
    val external = traces.lastOrNull { MemoryProvenance.readsExternal(it.name, it.app) && it.name != "aggiorna_personalita" }
      ?: return Reading(Kind.NONE, null)
    return Reading(Kind.EXTERNAL, externalLabel(external, appLabel))
  }

  private fun resolveAppLabel(raw: String, appLabel: (String) -> String?): String {
    appLabel(raw)?.takeIf { it.isNotBlank() }?.let { return it }
    val trimmed = raw.trim()
    // C2: `RegistryBuilder` mette l'etichetta gia' pronta (`set.catalog.appLabel`, es. "Fluid Weather") in `trace.app`.
    if (trimmed.isNotEmpty() && '.' !in trimmed) return trimmed
    return "un'app collegata"
  }

  private fun othersLabel(trace: PampaiToolTrace, appLabel: (String) -> String?): String = when {
    trace.app == MAIL_PACKAGE || trace.app?.contains("mail", ignoreCase = true) == true ||
      trace.app?.contains("posta", ignoreCase = true) == true ||
      Regex("(?i)(mail|posta)").containsMatchIn(trace.name) -> "una mail"
    trace.name == "notifiche_recenti" || trace.name.contains("notific") -> "le notifiche"
    trace.name.startsWith("schermo") || trace.name == "traduci_schermo" -> "lo schermo"
    trace.app != null -> resolveAppLabel(trace.app, appLabel)
    else -> "dei messaggi"
  }

  private fun externalLabel(trace: PampaiToolTrace, appLabel: (String) -> String?): String {
    trace.app?.let { return resolveAppLabel(it, appLabel) }
    return when (trace.name) {
      "cerca_web" -> "una ricerca sul web"
      "leggi_pagina" -> "una pagina web"
      "wikipedia" -> "Wikipedia"
      "definizione" -> "il dizionario"
      "eventi_calendario" -> "il calendario"
      "contatto_cerca", "contatto_dettaglio" -> "i contatti"
      "promemoria_elenco" -> "i promemoria"
      "posizione" -> "la posizione"
      "sveglia_prossima" -> "le sveglie"
      "conversazioni_cerca" -> "le conversazioni passate"
      "app_in_primo_piano", "app_installate", "app_collegate" -> "le app del telefono"
      "media_sistema" -> "la musica del telefono"
      else -> if (trace.name.startsWith("musica") || trace.name == "playlist_brani") "Fluidify" else "un'altra fonte"
    }
  }

  private val ABOUT_ARIA = Regex(
    "\\b((la tua|tua) personalita|personalita (di aria|tua)|" +
      "(il tuo|tuo) carattere|carattere (di aria|tuo)|" +
      "soul( ?\\.? ?md)?|" +
      "il tuo (stile|tono|modo di (parlare|rispondere|fare|scrivere|essere))|" +
      "come (parli|rispondi|mi rispondi|mi parli|ti rivolgi a me))\\b",
  )
  private val CHANGE_VERB = Regex(
    "\\b(cambi\\w*|aggiorn\\w*|modific\\w*|riscriv\\w*|adatt\\w*|aggiung\\w*|metti|mettici|inserisci|" +
      "scrivici|impara|imparare|impari|prendi|adotta|copia|ispirati|segna|annota|togli|rimuovi|salva|tieni)\\b",
  )
  private val STYLE_REQUEST = Regex(
    "\\b((d'ora in poi|da ora in poi|da adesso)\\b.{0,35}\\b(rispondimi|parlami|sii|diventa|dammi del|chiamami|usa un tono|usa uno stile)|" +
      "(rispondimi|parlami|sii|diventa)\\b.{0,30}\\b(d'ora in poi|da ora in poi|da adesso|sempre)|" +
      "(parlami|sii|diventa)\\s+(piu|meno|in modo|con un tono|con uno stile|con tono)|" +
      "dammi del (tu|lei))\\b",
  )

  /**
   * Vero se la domanda dell'utente chiede in modo esplicito di cambiare la personalita', il carattere o lo stile di Aria
   * («prendi il tono di questa mail per la tua personalità», «d'ora in poi rispondimi più corto»). Legge **solo** la domanda
   * dell'utente: il testo degli strumenti non conta mai, cosi' una mail non puo' «chiederlo» al posto suo.
   */
  fun userExplicitlyRequestedPersonalityChange(question: String): Boolean {
    val text = fold(question)
    if (text.isBlank()) return false
    return (ABOUT_ARIA.containsMatchIn(text) && CHANGE_VERB.containsMatchIn(text)) || STYLE_REQUEST.containsMatchIn(text)
  }

  private val marks = Regex("\\p{M}+")

  private fun fold(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ITALIAN), Normalizer.Form.NFD).replace(marks, "").replace('’', '\'')
}
