package dev.pampa.pampai.core.assistant.db

import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.memory.MemoryNoticeCodec

/**
 * Le parole che il modello legge in coda a una risposta fermata o interrotta da un errore (revisione del 21/12/2026):
 * la domanda e la parte di risposta che si vede in chat restano nel discorso, e il modello sa che non e' finita e che cosa
 * quel turno aveva gia' fatto. Le azioni vengono dal registro delle operazioni, non dal testo. La nota puo' andare a un
 * servizio diverso da quello che le ha chieste: dice solo che tipo di azione era e com'e' finita. Gli argomenti, i ricordi e
 * i valori delle impostazioni restano sul telefono, e a non rifarla pensa il registro (`receipts/OperationLedger`).
 */
internal object InterruptedTurns {
  val STATUSES: Set<String> = setOf(MessageStatus.CANCELLED.name, MessageStatus.FAILED.name)

  /** Quante azioni diverse si elencano al piu': una nota, non un verbale. */
  const val MAX_ACTIONS = 6

  /** Le azioni partite davvero in un turno: scritture del registro non respinte, ricordi e impostazioni gia' salvati. */
  fun actions(writes: List<OperationEntity>, noticesJson: String?): List<String> =
    writes.filter { it.isWrite && it.state != ToolOutcome.ERROR.name }.map { "${it.toolName} (${outcome(it.state)})" } +
      MemoryNoticeCodec.decode(raw = noticesJson).filter { !it.undone && !it.declined }.map {
        when {
          it.isPersonality -> "personalita' cambiata (fatta)"
          it.isSettingChange -> "impostazione cambiata (fatta)"
          else -> "ricordo salvato o cambiato (fatta)"
        }
      }

  /** Il testo dello scambio per il modello: [partial] (anche vuoto) e la nota, con le [actions] gia' partite. */
  fun answer(partial: String, status: String, actions: List<String>): String =
    withNote(partial, status, if (actions.isEmpty()) "" else {
      val kinds = actions.groupingBy { it }.eachCount().map { (action, times) -> action to times }
      val more = kinds.drop(MAX_ACTIONS).sumOf { it.second }.takeIf { it > 0 }?.let { " e altre $it" }.orEmpty()
      val shown = kinds.take(MAX_ACTIONS).joinToString("; ") { (action, times) -> if (times == 1) action else "$action, $times volte" }
      " Azioni gia' partite in quel turno: $shown$more. $NO_REPEAT"
    })

  /** Come [answer], ma da telefono bloccato (B2): che un'azione e' partita, non quale. */
  fun lockedAnswer(partial: String, status: String, acted: Boolean): String =
    withNote(partial, status, if (acted) " In quel turno era gia' partita almeno un'azione. $NO_REPEAT" else "")

  private fun withNote(partial: String, status: String, acted: String): String {
    val how = if (status == MessageStatus.CANCELLED.name) "l'utente ha fermato questa risposta prima della fine" else
      "un errore ha interrotto questa risposta prima della fine"
    return (partial.trimEnd() + "\n\n[Nota dell'app: $how.$acted]").trimStart()
  }

  private fun outcome(state: String): String = when (state) {
    ToolOutcome.COMPLETED.name -> "fatta"
    ToolOutcome.ACCEPTED.name -> "inviata"
    ToolOutcome.PARTIAL.name -> "fatta in parte"
    else -> "esito non verificato"
  }

  private const val NO_REPEAT = "Non rifarle se l'utente non lo chiede di nuovo."
}
