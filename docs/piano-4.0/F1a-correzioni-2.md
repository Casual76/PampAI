# F12.pampai.1a · Secondo giro di correzioni: una strada più semplice — brief

La verifica indipendente (`docs/piano-4.0/revisioni/F1a-verifica-sol.md`, **leggila per intera**) dice che `910cc27`
non si può unire: N1, N2 e N3 possono ancora cancellare byte recuperabili o far aprire un database vuoto, e i medi N4–N12
sono reali. Il motivo di fondo è che il recupero automatico (spostare i file, riprendere uno spostamento interrotto,
decidere da solo che un file è rovinato) ha troppi casi limite. **Si cambia strada, non si rattoppa.**

## La regola nuova

**PampAI non rinomina, non sposta, non tronca e non cancella mai in automatico i file del database di Alessio**
(`pampai.db` e i suoi `-wal`, `-shm`, `-journal`). Mai, in nessun ramo. Fa solo:
- **copie** (verso file nuovi, temporanei e poi promossi), per sicurezza;
- **aperture**, quando tutto è in ordine;
- **fermate**, quando qualcosa non è in ordine: `DataStartup` fallisce con la causa vera e si può riprovare.

Se il database è davvero rovinato (o non si apre per una causa che non passa), l'app **si ferma e lo dice**, e offre
**una scelta esplicita della persona**: «Ricomincia con un archivio nuovo: le conversazioni di prima restano da parte,
intatte». Solo dopo quel sì PampAI usa **un altro nome di file** (per esempio `pampai-2.db`), scritto in modo durevole
in un piccolo file di stato; l'archivio vecchio **resta dov'è, con lo stesso nome, intero**, e la pagina lo dice. Nessuna
rinomina dei file vecchi, quindi niente gruppi divisi, niente segni `.moving`, niente riprese.

## Cosa fare

1. **Togli il recupero automatico**: `moveAside`, il segno dell'operazione e la sua ripresa, lo spostamento dei
   laterali orfani, il `setAside` dopo `quick_check`. Al loro posto la fermata e la scelta esplicita sopra. Anche un
   `-wal` o `-shm` «orfano» non si tocca: se c'è un dubbio, fermata.
2. **Tre esiti distinti per ogni controllo** (N3): «integro», «rovinato», «controllo non disponibile» (occupato, I/O,
   disco pieno, nessuna risposta). Solo «rovinato», confermato da SQLite, porta alla pagina con la scelta; tutto il resto è
   una fermata riprovabile che non cambia niente.
3. **Il nome del database in uso** in un file di stato piccolo, scritto in modo atomico e durevole (temporaneo, `fsync`,
   rinomina): quale file è l'archivio in uso e, se c'è stato un «ricomincia», quale è quello messo da parte e quando.
   Questo stato, non il banner, dice che l'archivio è nuovo (N4): chiudere il banner non lo cancella.
4. **I segni dei passi «una volta» legati all'archivio in uso** (N4, N6): la chiave del segno contiene il nome
   dell'archivio (un archivio nuovo rifà i passi); i segni stanno in un file loro scritto in modo atomico, e in memoria un
   segno vale solo **dopo** una scrittura riuscita (non `SharedPreferences.commit()` + `contains`). Scrivi nel report la
   raccomandazione per la .3 (segni nella stessa transazione del passaggio, quando c'è la v8).
5. **Le copie con un registro** (N7, N8):
   - ogni copia si scrive in un temporaneo e si promuove col suo nome solo dopo i controlli (byte uguali, `quick_check`,
     `user_version`), e si annota in un **registro delle copie** (file atomico: nome, versione, SHA-256, «controllata» o
     «grezza», data);
   - la rotazione conta e cancella **solo** le copie controllate del registro; tutto il resto non si tocca mai e non
     occupa i posti; restano le regole di prima (ultime due versioni diverse, 30 giorni, v7 e v3 sempre);
   - il riuso di una copia («stessi byte, non la rifaccio») solo per una copia controllata del registro;
   - il messaggio di una migrazione fallita dice se c'è davvero una copia controllata;
   - versione ignota con un `-wal` non vuoto: copia grezza e fermata, senza aprire in scrittura;
   - il checkpoint (`wal_checkpoint(TRUNCATE)`) è l'unica scrittura ammessa sull'originale prima dell'apertura, e solo se
     il file si apre e la versione è nota; se non si può fare, copia grezza.
6. **Il lucchetto** (N5): `tryLock` con un tempo massimo; se non si ottiene, fermata riprovabile, mai un giro senza
   protezione. Scrivi nel codice e nel report che l'app ha un processo solo e che il lucchetto copre copia e apertura.
7. **I promemoria rinviati senza dati** (N9): il rinvio «Fra 10 min» quando i dati non sono pronti si salva in un lavoro
   durevole con id, azione e orario, senza doppioni, così quando i dati tornano arriva il promemoria giusto col suo
   testo. Prova: rinvio senza dati, scadenza senza dati, dati che tornano, consegna del testo (una tantum e ricorrente).
8. **L'avviso di corruzione visibile** (N10): osservato alla radice della UI, sopra le pagine che usano Room, con gli
   errori dei flussi di Room gestiti al confine (niente processo che cade, niente UI ferma); il problema di adesso e la
   storia dei recuperi si mostrano separati.
9. **Il caricatore delle chiavi** (N11): le operazioni in fila (un `Mutex`), le chiavi salvate senza aspettare
   `DataStartup` (l'`AiKeyStore` è un DataStore, non dipende da Room), la verifica legata alla chiave che si è appena
   salvata (o fatta dall'app più tardi, con un esito a parte). Prova: `import` e `clear` sovrapposti, avvio dei dati
   bloccato.
10. **La pulizia dei temporanei** (N12) prima delle uscite anticipate, sotto il lucchetto, mai la `v3-backup`.
11. **Le prove**, rosse sul codice di `910cc27` dove il difetto c'era:
    - nessun file del gruppo originale cambia di nome o di byte (oltre al checkpoint consentito) in **nessuno** dei rami:
      corruzione, controllo non disponibile, lucchetto non ottenuto, copia interrotta a metà, riavvio a metà;
    - «ricomincia» solo dopo la scelta: l'archivio vecchio resta intero col suo nome, quello nuovo ha un altro nome, i
      segni dei passi ripartono, dopo un riavvio si apre ancora quello nuovo;
    - la rotazione con copie non registrate o illeggibili accanto a copie buone;
    - le prove di N9, N10, N11.

## Cosa resta uguale

Niente ritorno distruttivo (già fatto), «pronto» solo dopo un'apertura riuscita, `ensureStarted` che non lancia, la
sessione dell'assistente che aspetta, la classificazione degli errori, la fotografia coerente con il controllo a byte.
Schema fermo alla 7, niente engine, niente dispositivi, niente push.

## Quando è finita

Il giro intero verde, le rosse prima, gli APK con lo SHA-256, il report `docs/piano-4.0/F1a-correzioni-2-report.md`
punto per punto (con la tabella N1–N12), e il commit della verifica di Sol e di questo brief.
