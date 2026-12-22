package dev.pampa.pampai.core.assistant.db

/**
 * Le chat «solo comandi rapidi»: un timer, una sveglia, la torcia, il volume, l'ora. Come in Gemini non riempiono la
 * cronologia: non compaiono nella lista (telefono e cassetto del tablet), non si riaprono come «ultima chat» e non prendono un
 * titolo dal modello. **Restano sul telefono** (revisione del 22/12/2026): l'app non le cancella mai da sola, si trovano con
 * la ricerca, e se ne vanno solo se la persona le elimina. Prima si cancellavano uscendo, in base a un'ipotesi su che cosa
 * diceva la domanda: ogni ipotesi sbagliata perdeva una richiesta vera.
 *
 * Non sono le chat temporanee (`conversations.temporary`): niente badge, niente blocco della memoria, e la chat resta
 * normalissima per chi ci sta dentro. Basta un turno che contiene altro (una risposta del modello, un allegato, un ricordo,
 * «Fissa», «Nuova chat da qui») e la chat entra in lista con tutta la sua storia, primo turno compreso.
 *
 * Fuori dalla lista ci sta solo chi ha una **prova** ([PROOF]) per ogni turno: il motore la scrive quando un comando
 * ([dev.pampa.pampai.core.assistant.prompt.QuickCommands]) riconosciuto a frase intera e' riuscito. Senza prova, come le
 * righe delle versioni di prima, la chat si vede. Lo schema di Room non cambia.
 *
 * La condizione e' una sola, [UTILITY_ONLY], in SQL dentro le query di Room: chi osserva la lista riceve il cambiamento appena
 * cambia un messaggio, un passaggio, un allegato o la riga della conversazione. Per mostrare anche queste chat basta che
 * diventi sempre falsa (`"(0)"`).
 */
object UtilityChats {

  /** La prova di un comando rapido riuscito, sul suo passaggio `r`: risposta scritta dall'app e il segno `quick`. */
  private const val PROOF = "(r.outcome = 'local' AND instr(COALESCE(r.groupsJson, ''), '\"quick\":true') > 0)"

  /**
   * La conversazione `c` ha solo comandi rapidi. Tutto deve valere:
   * - non temporanea (le temporanee hanno le loro regole), non fissata, non un ramo («Nuova chat da qui»);
   * - almeno una risposta conclusa (una chat col solo primo turno in corso resta visibile finche' non si sa cos'e');
   * - nessun allegato, nessuna card dei ricordi;
   * - ogni risposta chiusa e' conclusa bene (DONE) e ogni suo passaggio ha la [PROOF]: una risposta fallita o fermata, o senza
   *   passaggio, rende la chat visibile. Le risposte ancora aperte (PENDING, STREAMING) non contano: un secondo timer chiesto
   *   nella stessa chat non la fa lampeggiare in lista; una domanda vera ce la porta quando la sua risposta si conclude.
   */
  const val UTILITY_ONLY: String =
    "(c.`temporary` = 0 AND c.pinned = 0 AND c.forkedFromId IS NULL AND c.forkedFromTitle IS NULL" +
      " AND EXISTS (SELECT 1 FROM messages d WHERE d.conversationId = c.id AND d.role = 'ASSISTANT' AND d.status = 'DONE')" +
      " AND NOT EXISTS (SELECT 1 FROM messages x WHERE x.conversationId = c.id AND (" +
      "(x.memoryNoticesJson IS NOT NULL AND x.memoryNoticesJson NOT IN ('', '[]'))" +
      " OR EXISTS (SELECT 1 FROM attachments a WHERE a.messageId = x.id)" +
      " OR (x.role = 'ASSISTANT' AND x.status NOT IN ('PENDING', 'STREAMING') AND (x.status != 'DONE'" +
      " OR NOT EXISTS (SELECT 1 FROM runs r WHERE r.messageId = x.id)" +
      " OR EXISTS (SELECT 1 FROM runs r WHERE r.messageId = x.id AND NOT $PROOF))))))"
}
