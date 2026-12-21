package dev.pampa.pampai.core.assistant.db

import dev.antigravity.fluidengine.ai.tools.ToolRegistry

/**
 * Le chat «solo comandi rapidi»: un timer, una sveglia, la torcia, il volume, l'ora. Come in Gemini non riempiono la
 * cronologia: non compaiono nella lista (telefono e cassetto del tablet), non si riaprono come «ultima chat», non entrano
 * nella ricerca, non prendono un titolo dal modello, e quando non sono piu' aperte si cancellano.
 *
 * Non sono le chat temporanee (`conversations.temporary`): niente badge, niente blocco della memoria, e la chat resta
 * normalissima per chi ci sta dentro. Basta un turno sostanziale (una domanda qualunque senza strumenti, uno strumento che
 * non e' di [EPHEMERAL_PHONE_TOOLS], un allegato, un ricordo, una risposta con qualcosa da ritrovare, «Fissa», «Nuova chat da qui») e la chat entra in cronologia
 * con tutta la sua storia, primo turno compreso: la classificazione si ricalcola sempre dai dati, non si scrive mai.
 *
 * **Lo schema di Room resta quello della v15.** La classificazione si legge da colonne che ci sono gia':
 * - un comando rapido ([dev.pampa.pampai.core.assistant.prompt.QuickCommands]) salva il passaggio con
 *   `runs.outcome = 'local'` ([dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME]) da sempre: anche le chat salvate
 *   prima di questa versione si riconoscono;
 * - un turno del modello che ha chiamato solo strumenti di [EPHEMERAL_PHONE_TOOLS] porta la chiave `"phoneUtility":true`
 *   nel JSON di `runs.groupsJson` (lo stesso oggetto che tiene gia' gruppi, modelli e cambi di servizio: una chiave in piu',
 *   nessuna colonna nuova). Le righe salvate prima non l'hanno: quelle chat restano in cronologia, come prima.
 *
 * **Il segno da solo non basta** (revisione del 21/12/2026): dice quali strumenti sono partiti, non che cosa c'e' scritto
 * nella risposta. Un turno del modello e' usa-e-getta solo se anche il testo lo e' ([THROWAWAY_TEXT]). Il controllo sta
 * nella condizione SQL, non solo dove si scrive il segno: vale anche per le chat segnate dalle versioni di prima.
 *
 * Il predicato ([UTILITY_ONLY]) e' SQL puro, dentro le query di Room: chi osserva la lista riceve il cambiamento appena
 * cambia un messaggio, un passaggio, un allegato o la riga della conversazione.
 */
object UtilityChats {

  /**
   * Gli strumenti del modello che sono un gesto usa-e-getta sul telefono, come i comandi rapidi: un'azione o una lettura
   * di un attimo dello stato del telefono, senza contenuti da ritrovare dopo. Un turno del modello che chiama **solo**
   * questi (almeno uno) e' un turno «utility».
   *
   * Mai qui: promemoria, calendario, contatti, messaggi e mail, notifiche lette, meteo, ricerca web, memoria (`ricorda`),
   * ClasseViva e le altre app collegate, la libreria e la ricerca di Fluidify (`musica_riproduci`, `musica_cerca`,
   * `musica_recenti`, ...), la posizione, lo schermo, e `calcola` (dal modello serve spesso a un problema da spiegare;
   * il calcolo secco «quanto fa 25*14» e' il comando rapido `CALC`, che e' utility).
   */
  val EPHEMERAL_PHONE_TOOLS: Set<String> = setOf(
    // Orologio: timer e sveglie.
    "timer_crea", "timer_elimina", "sveglia_crea", "sveglia_prossima", "sveglia_disattiva", "sveglia_posticipa",
    // Impostazioni rapide del telefono.
    "torcia", "volume", "modalita_suoneria", "non_disturbare", "luminosita", "rotazione",
    // Aprire un'app o una pagina delle impostazioni di Android.
    "apri_app", "apri_impostazioni",
    // Lo stato del telefono.
    "batteria",
    // I controlli della riproduzione (pausa, avanti, indietro, volume, casuale): non la scelta di cosa ascoltare.
    "musica_controllo", "musica_volume", "musica_shuffle_ripeti", "media_sistema",
  )

  /**
   * Vero se un turno del modello che ha chiamato gli strumenti [toolNames] e' un gesto usa-e-getta: almeno uno strumento
   * dell'app, e tutti in [EPHEMERAL_PHONE_TOOLS]. Gli strumenti di servizio dell'engine (`apri_categoria`,
   * `cerca_strumenti`, ...) non contano ne' in un senso ne' nell'altro. Nessuno strumento: una risposta del modello, che e'
   * sempre un turno sostanziale.
   */
  fun isEphemeralTurn(toolNames: Collection<String>): Boolean {
    val app = toolNames.filter { it !in ToolRegistry.BUILT_IN }
    return app.isNotEmpty() && app.all { it in EPHEMERAL_PHONE_TOOLS }
  }

  /** La chiave del JSON di `runs.groupsJson` che segna un turno del modello «utility» ([isEphemeralTurn] e [THROWAWAY_TEXT]). */
  const val RUN_MARKER_KEY = "phoneUtility"

  /** Quanto puo' essere lungo, in byte, un testo usa-e-getta: una frase o due («Ho messo la sveglia alle 7:30 di domani.»). */
  const val THROWAWAY_BYTES: Int = 140

  /** Spazi, tabulazioni e a capo: `trim` di SQLite da solo toglie solo gli spazi. */
  private const val BLANKS = "char(32, 9, 10, 13)"

  /**
   * Il testo del messaggio `t` ha qualcosa da ritrovare dopo. Nel dubbio si': meglio una chat in piu' in cronologia che una
   * risposta persa. Conta la lunghezza **in byte** (`length` di un testo si ferma al primo carattere nullo), poi:
   * piu' righe; codice, tabelle, elenchi puntati o numerati; un collegamento o un dominio; un elenco in riga (due o piu'
   * fra virgole, punti e virgola e due punti); una domanda che continua dopo il punto interrogativo.
   * Solo `instr` e `GLOB`, che qui guardano la forma e non cercano parole: la ricerca passa solo dall'indice (F12.pampai.6a).
   */
  private const val WORTH_KEEPING: String =
    "(length(CAST(t.text AS BLOB)) > $THROWAWAY_BYTES" +
      " OR instr(trim(t.text, $BLANKS), char(10)) > 0 OR instr(trim(t.text, $BLANKS), char(13)) > 0" +
      " OR instr(t.text, '`') > 0 OR instr(t.text, '|') > 0 OR instr(t.text, '\u2022') > 0" +
      " OR instr(t.text, '://') > 0 OR instr(t.text, '](') > 0 OR t.text GLOB '*[a-zA-Z0-9].[a-zA-Z][a-zA-Z]*'" +
      " OR (instr(t.text, '1. ') > 0 AND instr(t.text, '2. ') > 0) OR (instr(t.text, '1) ') > 0 AND instr(t.text, '2) ') > 0)" +
      " OR length(t.text) - length(replace(replace(replace(t.text, ', ', ''), '; ', ''), ': ', '')) >= 4" +
      " OR instr(rtrim(t.text, '?!. ' || $BLANKS), '?') > 0)"

  /**
   * La risposta `x` e la sua domanda sono testi usa-e-getta: nessuno dei due ha qualcosa da ritrovare ([WORTH_KEEPING]).
   * Anche la domanda: «Quanta batteria ho? E scrivimi…» chiede piu' di un gesto, qualunque cosa sia tornata.
   */
  const val THROWAWAY_TEXT: String =
    "(NOT EXISTS (SELECT 1 FROM messages t WHERE t.id IN (x.id, x.parentId) AND $WORTH_KEEPING))"

  /**
   * Un passaggio `r` di un gesto usa-e-getta, per la risposta `x`: un comando rapido (`local`, qualunque testo: la risposta
   * la scrive l'app), o un turno del modello riuscito, segnato e con soli testi usa-e-getta ([THROWAWAY_TEXT]).
   * Il JSON lo scrive solo il repository (kotlinx, senza spazi): la chiave fra virgolette e il `true` attaccato non si
   * trovano per caso nel testo di un errore (dentro una stringa JSON le virgolette sono `\"`). `instr` e non `LIKE`: e'
   * il controllo esatto di un segno scritto da noi, non una ricerca nel testo (quella passa solo dall'indice, F12.pampai.6a).
   * `COALESCE`: sempre vero o falso, mai NULL, cosi' anche `NOT` [EPHEMERAL_RUN] e' esatto.
   */
  const val EPHEMERAL_RUN: String =
    "(r.outcome = 'local' OR (r.outcome = 'ok' AND instr(COALESCE(r.groupsJson, ''), '\"$RUN_MARKER_KEY\":true') > 0" +
      " AND $THROWAWAY_TEXT))"

  /**
   * La conversazione `c` e' «solo utility». Tutto deve valere:
   * - non temporanea (le temporanee hanno le loro regole), non fissata, non un ramo («Nuova chat da qui»);
   * - almeno una risposta conclusa (una chat col solo primo turno in corso resta visibile finche' non si sa cos'e');
   * - nessun allegato, nessuna card dei ricordi;
   * - ogni risposta chiusa e' conclusa bene (DONE) con soli passaggi usa-e-getta ([EPHEMERAL_RUN]): una risposta
   *   fallita o fermata, o senza passaggio, rende la chat visibile. Le risposte ancora aperte (PENDING, STREAMING) non
   *   contano qui: un secondo timer chiesto nella stessa chat non la fa lampeggiare in cronologia; una domanda vera la
   *   porta in cronologia quando la sua risposta si conclude. Per cancellare serve invece [ABANDONED_UTILITY].
   */
  const val UTILITY_ONLY: String =
    "(c.`temporary` = 0 AND c.pinned = 0 AND c.forkedFromId IS NULL AND c.forkedFromTitle IS NULL" +
      " AND EXISTS (SELECT 1 FROM messages d WHERE d.conversationId = c.id AND d.role = 'ASSISTANT' AND d.status = 'DONE')" +
      " AND NOT EXISTS (SELECT 1 FROM messages x WHERE x.conversationId = c.id AND (" +
      "(x.memoryNoticesJson IS NOT NULL AND x.memoryNoticesJson NOT IN ('', '[]'))" +
      " OR EXISTS (SELECT 1 FROM attachments a WHERE a.messageId = x.id)" +
      " OR (x.role = 'ASSISTANT' AND x.status NOT IN ('PENDING', 'STREAMING') AND (x.status != 'DONE'" +
      " OR NOT EXISTS (SELECT 1 FROM runs r WHERE r.messageId = x.id AND $EPHEMERAL_RUN)" +
      " OR EXISTS (SELECT 1 FROM runs r WHERE r.messageId = x.id AND NOT $EPHEMERAL_RUN))))))"

  /** [UTILITY_ONLY] e nessun turno in corso: la sola condizione con cui una chat utility si puo' cancellare. */
  const val ABANDONED_UTILITY: String =
    "($UTILITY_ONLY AND NOT EXISTS (SELECT 1 FROM messages o WHERE o.conversationId = c.id AND o.status IN ('PENDING', 'STREAMING')))"
}
