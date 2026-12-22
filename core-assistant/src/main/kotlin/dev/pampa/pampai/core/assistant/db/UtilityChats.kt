package dev.pampa.pampai.core.assistant.db

/**
 * Le chat «solo comandi rapidi»: un timer, una sveglia, la torcia, il volume, l'ora. Come in Gemini non riempiono la
 * cronologia: non compaiono nella lista (telefono e cassetto del tablet), non si riaprono come «ultima chat», non entrano
 * nella ricerca, non prendono un titolo dal modello, e quando non sono piu' aperte si cancellano.
 *
 * Non sono le chat temporanee (`conversations.temporary`): niente badge, niente blocco della memoria, e la chat resta
 * normalissima per chi ci sta dentro. Basta un turno sostanziale (una risposta del modello, un allegato, un ricordo, «Fissa»,
 * «Nuova chat da qui») e la chat entra in cronologia con tutta la sua storia, primo turno compreso: la classificazione si
 * ricalcola sempre dai dati, non si scrive mai.
 *
 * **Usa e getta e' solo un turno `local`** (revisione del 22/12/2026): un comando rapido
 * ([dev.pampa.pampai.core.assistant.prompt.QuickCommands]) riconosciuto ed eseguito dall'app, con la risposta scritta
 * dall'app; il suo passaggio ha `runs.outcome = 'local'` ([dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME]).
 * Una risposta del modello non lo e' mai, qualunque strumento abbia chiamato e per quanto sia breve: dagli strumenti o dalla
 * lunghezza non si capisce se c'e' qualcosa da ritrovare. Il segno `phoneUtility`, che le versioni installate fino al
 * 21/12/2026 scrivevano nel JSON di `runs.groupsJson`, non vale piu': quelle chat tornano in cronologia. Lo schema di Room
 * non cambia.
 *
 * Una rete in piu': alla pulizia si rilegge anche la domanda. Se diceva altro oltre al comando
 * ([dev.pampa.pampai.core.assistant.prompt.QuickCommands.isWhole]) la chat resta, e il segno `kept` nel JSON del passaggio la
 * riporta in cronologia.
 *
 * Il predicato ([UTILITY_ONLY]) e' SQL puro, dentro le query di Room: chi osserva la lista riceve il cambiamento appena
 * cambia un messaggio, un passaggio, un allegato o la riga della conversazione.
 */
object UtilityChats {

  /**
   * La conversazione `c` e' «solo utility». Tutto deve valere:
   * - non temporanea (le temporanee hanno le loro regole), non fissata, non un ramo («Nuova chat da qui»);
   * - almeno una risposta conclusa (una chat col solo primo turno in corso resta visibile finche' non si sa cos'e');
   * - nessun allegato, nessuna card dei ricordi;
   * - ogni risposta chiusa e' conclusa bene (DONE) con soli passaggi `local`, senza il segno `kept`: una risposta fallita o
   *   fermata, o senza passaggio, rende la chat visibile. Le risposte ancora aperte (PENDING, STREAMING) non contano qui: un secondo timer
   *   chiesto nella stessa chat non la fa lampeggiare in cronologia; una domanda vera la porta in cronologia quando la sua
   *   risposta si conclude. Per cancellare serve invece [ABANDONED_UTILITY].
   */
  const val UTILITY_ONLY: String =
    "(c.`temporary` = 0 AND c.pinned = 0 AND c.forkedFromId IS NULL AND c.forkedFromTitle IS NULL" +
      " AND EXISTS (SELECT 1 FROM messages d WHERE d.conversationId = c.id AND d.role = 'ASSISTANT' AND d.status = 'DONE')" +
      " AND NOT EXISTS (SELECT 1 FROM messages x WHERE x.conversationId = c.id AND (" +
      "(x.memoryNoticesJson IS NOT NULL AND x.memoryNoticesJson NOT IN ('', '[]'))" +
      " OR EXISTS (SELECT 1 FROM attachments a WHERE a.messageId = x.id)" +
      " OR (x.role = 'ASSISTANT' AND x.status NOT IN ('PENDING', 'STREAMING') AND (x.status != 'DONE'" +
      " OR NOT EXISTS (SELECT 1 FROM runs r WHERE r.messageId = x.id AND r.outcome = 'local')" +
      " OR EXISTS (SELECT 1 FROM runs r WHERE r.messageId = x.id AND (r.outcome != 'local' OR instr(COALESCE(r.groupsJson, ''), '\"kept\":true') > 0)))))))"

  /** [UTILITY_ONLY] e nessun turno in corso: la sola condizione con cui una chat utility si puo' cancellare. */
  const val ABANDONED_UTILITY: String =
    "($UTILITY_ONLY AND NOT EXISTS (SELECT 1 FROM messages o WHERE o.conversationId = c.id AND o.status IN ('PENDING', 'STREAMING')))"
}
