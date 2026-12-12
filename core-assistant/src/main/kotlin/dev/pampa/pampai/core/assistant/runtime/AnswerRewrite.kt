package dev.pampa.pampai.core.assistant.runtime

/**
 * F12.pampai.6b2 (§ 5.2) · Le varianti di «Rigenera ▾»: una riga nel contesto in coda alla domanda (`AskInput.turnContext`),
 * mai nel prompt di sistema (resta identico byte per byte, la regola della `.2a`). Nessuna cambia modello o livello (DC-3:
 * niente «Pensa di più», niente profondo). [label] e' la voce del menu, [line] la riga per il modello [O].
 */
enum class AnswerRewrite(val label: String, val line: String) {
  SHORTER("Più breve", "Riscrivi la tua risposta di prima più breve: tieni l'essenziale, circa la metà."),
  LONGER("Più dettagliata", "Riscrivi la tua risposta di prima più dettagliata: aggiungi spiegazioni ed esempi utili, senza ripeterti."),
  SIMPLER("Più semplice", "Riscrivi la tua risposta di prima più semplice: parole comuni, frasi corte, niente gergo."),
  FORMAL("Più formale", "Riscrivi la tua risposta di prima con un tono più formale, adatto a un messaggio di lavoro."),
}
