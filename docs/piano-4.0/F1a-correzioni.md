# F12.pampai.1a · Le correzioni dopo le due critiche — brief

Le due critiche sono in `docs/piano-4.0/revisioni/F1a-critica-sol.md` e `F1a-critica-opus.md`: **leggile per intero**.
Qui ci sono le scelte dell'orchestratore su come correggere. Le regole restano quelle di `brief-comune.md` e di
`F1a-brief.md`; lo schema di Room resta alla versione 7; l'engine non si tocca.

**Il principio, che vale sopra tutto:** davanti a un problema col database, PampAI **non apre mai un database vuoto al
posto di quello di Alessio** e **non cancella mai tabelle**, salvo il solo caso di un file davvero rovinato, che va da
parte intero. Meglio un'app che si ferma e lo dice, che un'app che riparte vuota.

## Le correzioni

1. **Niente ritorno indietro distruttivo** (Sol G1, Opus G2). Via `fallbackToDestructiveMigrationOnDowngrade`. Se la
   versione sul disco è più nuova di quella dell'app: non si apre e non si scrive niente; `DataStartup` finisce in un
   fallimento riconoscibile («questi dati sono di una PampAI più nuova: aggiorna PampAI»), e la UI lo mostra senza toccare
   i DAO. Prova con un file vero a una versione più alta (anche col WAL), con la copia che fallisce: i dati restano
   leggibili.

2. **Da parte solo un file davvero rovinato** (Opus G1, Sol M2). `moveAside` e il database nuovo solo per una corruzione
   vera (`SQLiteDatabaseCorruptException`, «file is not a database»). Per tutto il resto (disco pieno, errori di I/O,
   file occupato, memoria finita, una migrazione che lancia, la validazione di Room) il file **resta dov'è**, nessun
   database nuovo, `DataStartup` fallisce con la causa giusta e si può riprovare. Una migrazione fallita è già annullata
   dalla sua transazione: la copia controllata c'è, il file resta. L'avviso dice la causa vera, non «ripartita da zero».
   Prove: disco pieno durante la migrazione, una migrazione che lancia, un file occupato: in tutti il file resta e niente
   riparte vuoto.

3. **«Pronto» solo dopo un'apertura riuscita, e tutte le porte rispettano l'esito** (Sol M2, Opus M1, M2, P9).
   - `ensureStarted()` **non lancia mai**: tutto `runSteps` dentro un `try` che arriva sempre a un esito; una
     `CancellationException` si rilancia solo se lo scope dell'avvio è davvero cancellato (`ensureActive`), se no è un
     passo fallito (un `withTimeout` che scade dentro un passo); i segni dentro il `try`; un `commit()` che torna falso
     è un fallimento.
   - Un fallimento **si può riprovare** nello stesso processo (una chiamata dopo un fallimento fa un giro nuovo), così la
     UI può avere «Riprova».
   - Se l'apertura ha messo da parte un file o ha trovato un avviso di recupero aperto, lo stato è «degradato»: i passi
     «una volta» **non girano e non si segnano** (dalla .3 c'è il passaggio della memoria, che non deve girare sulle
     tabelle vuote). Scrivi nel report se conviene legare i segni al database nella .3 (che porta la v8).
   - `MainActivity`: «Sto preparando le conversazioni…» se l'avvio dura più di un secondo; la pagina del fallimento con la
     causa e «Riprova», senza toccare i DAO.
   - `BootReceiver` e `ReminderReceiver`: con un fallimento non perdono i promemoria in silenzio (per esempio un lavoro di
     WorkManager che riprova a rimetterli); `ResearchWorker` con un fallimento rimanda (`retry`).
   - Prove: un passo con `withTimeout` che scade dà un fallimento e la chiamata dopo non lancia; un'eccezione dei segni;
     lo stato degradato che ferma i passi «una volta».

4. **`moveAside` che non divide mai il gruppo** (Sol G2, Opus P1, P3).
   - Prima di spostare si scrive su disco un segno dell'operazione (scrittura atomica: file temporaneo e rinomina) con
     l'elenco dei file; si spostano **prima i file accanto** (`-wal`, `-shm`, `-journal`) e **per ultimo** il database;
     alla fine si toglie il segno.
   - All'avvio, prima di qualunque apertura, se il segno c'è si **completa** lo spostamento (o si rimette tutto com'era)
     finché il gruppo è intero; un `-wal`, `-shm` o `-journal` rimasto senza il suo database si mette da parte, così
     SQLite non lo attacca a un database nuovo.
   - Se lo spostamento non si può completare, non si apre un database nuovo: fallimento con l'avviso.
   - Prove: interruzione dopo ogni singola rinomina (con le operazioni sui file finte), ripristino che fallisce anche lui,
     un `-wal` orfano.

5. **La copia controllata davvero** (Sol G3, Opus P4, P5, M6, P2).
   - Una fotografia coerente: si apre l'originale con `SQLiteDatabase` (prima di Room, sotto il lucchetto del punto 6), si
     fa `PRAGMA wal_checkpoint(TRUNCATE)` così il file principale contiene tutto, si copia il file principale, e la copia
     è buona solo se **i byte sono uguali** all'originale (SHA-256) **e** `PRAGMA quick_check` sulla copia dice `ok` **e**
     `user_version` è quella attesa. Il conteggio delle righe resta come prova in più, mai da sola.
   - Se il punto di controllo non si può fare (file rovinato o occupato), la copia si fa lo stesso, grezza (tutti i file),
     ma si chiama in modo diverso (per esempio `-grezza`), **non entra nella rotazione** e non fa mai cancellare una copia
     controllata.
   - Se l'apertura in sola lettura fallisce e c'è un `-wal` non vuoto, la versione dell'intestazione può essere vecchia:
     si copia comunque.
   - **La rotazione**: si tengono le copie controllate delle ultime **due versioni diverse**, nessuna copia controllata si
     cancella prima di 30 giorni, **la copia della v7 (l'ultima prima della 4.0) si tiene sempre**, come la `v3-backup`;
     se c'è già una copia controllata della stessa versione con gli stessi byte, non se ne fa un'altra (niente copie a
     ogni avvio).
   - `prune` fuori dal `try` del giro di copia (una sua eccezione non deve cancellare la copia appena fatta).
   - Fra i resti da pulire anche `-journal`, `.tmp-journal` e i file accanto di una promozione interrotta; mai la
     `v3-backup`.
   - Prove: un WAL con **soli aggiornamenti** a righe che esistono già (una chat modificata, una riga di `aria_profile`,
     l'ora di un promemoria): la copia li contiene; un `-journal` attivo; una copia che non passa il controllo non fa
     ruotare; la v7 che resta dopo due versioni nuove.

6. **Un lucchetto fra processi** (Sol M1). L'app ha un processo solo, ma il lucchetto costa poco: un `FileChannel.lock`
   su `pampai.db.lock` attorno a lettura della versione, copia, apertura e recupero; nomi temporanei esclusivi
   (`createTempFile` o simili).

7. **Il database che si rovina dopo l'apertura** (Opus M3, Sol M3). In `onCorruption`: un segno su disco
   (`pampai.db.corrupt`, scrittura atomica) e l'avviso alla UI («ho trovato un problema nei dati: chiudi e riapri
   PampAI»). Al prossimo avvio, col segno: copia grezza a byte, `PRAGMA quick_check`; se non va, da parte col suo avviso;
   se va, via il segno. Anche il segno `.recovered` si scrive in modo atomico. Prova Robolectric: una pagina di dati
   rovinata, una query, il segno c'è e il file è intero.

8. **La sessione dell'assistente** (Sol M4, Opus M4). `PampaiSession` prende il runtime e i DAO solo dopo che
   `DataStartup` è pronto; prima mostra uno stato «un attimo…», con un fallimento il messaggio. Estendi
   `DataStartupWiringTest` a `SessionEntryPoint`, ai ricevitori e al servizio in primo piano (Opus P7).

9. **Il caricatore delle chiavi** (Sol M5, Opus M5, P10).
   - Il file si cancella a **ogni** `onReceive` dell'azione, qualunque sia `op` (anche mancante o sbagliato); dopo si
     controlla che non ci sia più (o che sia vuoto): se resta, l'esito è un fallimento chiaro.
   - L'esito dice «caricata» solo per i salvataggi riusciti, servizio per servizio.
   - La verifica di rete fuori dal tempo del broadcast (`goAsync` e un lavoro breve, o la verifica la fa l'app dopo): un
     servizio lento non deve impedire di salvare gli altri.
   - Nel KDoc: il broadcast con `--include-stopped-packages`, e dopo, sempre, `run-as … rm -f files/keys-import.json`; e la
     strada per le prove sulla variante `prova` (che non ha il caricatore): installare la `debug`, caricare le chiavi,
     installare sopra la `prova` (stesso pacchetto, firma e `versionCode`: `install -r` tiene i dati).
   - Prove: `op` sconosciuto e mancante (il file sparisce), cancellazione e svuotamento che falliscono tutti e due, un
     salvataggio che fallisce per un servizio solo.

10. **Le prove con nomi onesti** (Sol P1, Opus P6). Le prove che oggi provano meno di quello che dice il nome si chiamano
    per quello che provano; le prove vere dei casi sopra si aggiungono. Per ogni difetto corretto, la prova rossa sul
    codice di `953c704` e verde dopo.

## Cosa non fare

- Niente cambi allo schema (resta la 7), niente engine, niente dispositivi o emulatori, niente push.
- Le scritture spente verso le app vere (PA-24, Sol M6) sono della .1b: non qui.

## Quando è finita

Il giro intero verde (`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest
:app:assembleDebug :app:assembleProva`), le rosse prima, gli APK con lo SHA-256, e il report delle correzioni in
`docs/piano-4.0/F1a-correzioni-report.md`: punto per punto cosa hai fatto, con quale prova, e cosa hai lasciato col
motivo. Fai il commit anche delle due critiche (`docs/piano-4.0/revisioni/F1a-critica-*.md`) e di questo brief.
