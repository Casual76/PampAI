# F12.pampai.1a · Le correzioni dopo le due critiche — report

Ramo `f12/1a-dati`, worktree `D:\t3-worktrees\pampai\f12-1a`. Engine non toccato, schema di Room non toccato (resta
la 7), niente dispositivi, niente emulatori, niente push. Le critiche sono `revisioni/F1a-critica-opus.md` e
`revisioni/F1a-critica-sol.md`, il brief `F1a-correzioni.md`.

## In breve

- **Mai un database vuoto al posto di quello vero, mai una tabella cancellata.** Via
  `fallbackToDestructiveMigrationOnDowngrade`. I dati di una PampAI più nuova non si aprono e non si scrivono. Va da
  parte **solo un file davvero rovinato** («corrotto» o «non è un database»); per ogni altro errore (disco pieno, file
  occupato, una migrazione che lancia, la validazione di Room, I/O) il file resta dov'è e l'avvio si ferma con la causa,
  e si può riprovare.
- **L'avvio dei dati dà sempre un esito** e si riprova nello stesso processo; con un file messo da parte è «degradato»
  e i passi «una volta» non girano. Tutte le porte lo rispettano: l'Activity (attesa dopo un secondo, la pagina del
  fallimento con «Riprova»), la sessione dell'assistente, il servizio in primo piano, i ricevitori dei promemoria (un
  worker che riprova), la ricerca (`retry`).
- **Lo spostamento da parte non divide mai il gruppo** (un segno su disco, prima i file accanto, il recupero all'avvio).
- **La copia è controllata davvero**: punto di controllo del WAL, gli stessi byte (SHA-256), `quick_check`, la versione;
  se no una copia grezza a parte. La rotazione tiene due versioni, 30 giorni e sempre la v7.
- **Il lucchetto su file**, i nomi temporanei esclusivi, il **segno del database rovinato dopo l'apertura** e il
  controllo all'avvio.
- **Il caricatore delle chiavi** cancella il file a ogni broadcast e lo controlla, dice «caricata» solo per i salvataggi
  riusciti, e verifica dopo il broadcast.
- Le prove: ogni difetto ha la sua **rossa sul codice di `953c704`** (26 rosse, sotto), verde dopo; le prove che
  promettevano più di quello che provano hanno un nome onesto. Il giro finale: verde, 521 prove senza un fallimento (sotto, «Il giro finale»).

## Commit

| Commit | Cosa |
|---|---|
| `eef90c6` | Le due critiche e il brief delle correzioni |
| `e3146e6` | Le prove rosse, da sole, sulle firme di `953c704` |
| `e097d8f` | Le rosse: nomi corti (il percorso di Windows) e un apostrofo in meno nell'SQL |
| `93dd3f1` | Il database: niente ritorno indietro distruttivo, da parte solo un file rovinato, lo spostamento che non divide il gruppo, la copia controllata, il lucchetto, il segno della rovina dopo l'apertura (punti 1, 2, 4, 5, 6, 7) |
| `09f85a9` | L'avvio dei dati che dà sempre un esito, e tutte le porte (punti 3 e 8) |
| `a3e7bc2` | Il caricatore delle chiavi (punto 9) |
| questo | Il report |

## Il giro finale

Dalla coda `gradle-slots`, sul codice di `a3e7bc2`:
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
:app:assembleProva --continue` → **BUILD SUCCESSFUL**.

| Modulo | Classi | Prove | Fallite |
|---|---|---|---|
| `core-assistant` | 60 | 394 | 0 |
| `feature-assistant` | 20 | 90 | 0 |
| `app` (debug) | 5 | 37 | 0 |

Le tre task delle prove nel giro finale erano `UP-TO-DATE`: Gradle le aveva già eseguite sugli stessi ingressi nei giri
subito prima (`core-assistant` dopo l'ultima correzione delle prove, `app` e `feature-assistant` col codice principale
di adesso), e gli esiti sopra sono quelli. Nel giro finale si sono costruiti i due APK.

I giri prima del verde, per onestà:
1. `core-assistant` non compilava le prove (una prova nuova senza `order`); `app` e `feature-assistant` già verdi.
2. `core-assistant`: 11 fallite su 394, nessuna per il codice dell'app. Cinque prove vecchie di `DatabaseBackupTest`
   fermate dal controllo del percorso; la prova del disco pieno passava solo la 2 → 3 (Room vuole tutto il cammino
   fino alla 7); `DataStartupMarksTest` senza Robolectric (`android.util.Log`); tre prove di `ReminderDoorsTest` e una
   della ricerca per il WorkManager di prova (sotto, «Trovato lavorando»).
3. `core-assistant`: 394 su 394.

## Gli APK

| Variante | File | SHA-256 |
|---|---|---|
| `debug` | `D:\pampai-build\f12-1a\app\outputs\apk\debug\app-debug.apk` (104 565 542 byte) | `822f0f0e0efa8d230470654ff35c1b46336b75ed06b9cf7442f0625678c6cfcb` |
| `prova` | `D:\pampai-build\f12-1a\app\outputs\apk\prova\app-prova.apk` (15 104 718 byte) | `e86965ee7f2badd9b65df76d73422e43b6cd82de43417ee4c9c07e224ca5e579` |

Tutte e due col pacchetto `dev.pampa.pampai.debug`, `versionCode` 11 (`1.4.0` e `1.4.0-prova`), `apksigner verify`
riuscito, la stessa firma nelle due varianti e non la chiave di debug di Android (le impronte le ho solo confrontate).
Nella `prova`, ridotta da R8: `ReminderRescheduleWorker` col costruttore `(Context, WorkerParameters)` che usa
WorkManager, `ReminderWorkerEntryPoint`, `ReminderDoors`, `DatabaseLock`, `StartupPageKt`; altre classi nuove R8 le ha
fuse, ma i loro testi ci sono («aggiorna PampAI», «Sto preparando le conversazioni», «Un attimo, preparo le
conversazioni», «Non riesco ad aprire le conversazioni», il nome del worker, i segni `.corrupt` e `.moving`). Il
caricatore delle chiavi non c'è, né nel manifest né nel codice. Non le ho installate.

## Come ho fatto le rosse

Le prove rosse usano solo le firme che c'erano in `953c704` (`openDatabase`, `backupBeforeMigration`, `moveAside`,
`DatabaseFiles`, `DataStartup`, `KeysImportReceiver.handle`, `ResearchWorkerFactory`), così compilano sul codice
vecchio. Le ho messe in un commit da sole (`e3146e6`), lanciate dalla coda sul codice di `953c704`, e solo dopo ho
copiato il codice nuovo. Le prove che hanno bisogno delle firme nuove (le operazioni guastabili sul file delle chiavi,
le migrazioni iniettate, il worker dei promemoria) sono verdi nuove, e lo dico caso per caso.

**Trovato lavorando: il percorso troppo lungo su Windows.** Al primo giro due rosse del database fallivano per un
motivo che non era il difetto (`Failed(la copia non passa il controllo)` e un'asserzione senza messaggio). Una prova di
diagnosi ha mostrato che da sole quelle copie riuscivano: Robolectric mette **il nome della prova** nel nome della
cartella dei dati, e con i nomi lunghi il file temporaneo della copia arrivava a 264 caratteri, oltre i 259 di Windows,
e SQLite non lo apriva. Ho accorciato i nomi (sotto i 56 caratteri, la descrizione lunga nel KDoc) e messo in `@Before`
un controllo che ferma la prova con un messaggio chiaro se il percorso torna troppo lungo (`e097d8f`; lo stesso
controllo ora è anche in `DatabaseBackupTest` e `DatabaseSafetyTest`). Al secondo giro tutte e 14 le rosse del database fallivano
per il loro difetto. Sul telefono il percorso è corto (`/data/user/0/…/databases/`) e il problema non c'è; il codice
nuovo usa comunque nomi temporanei corti (`pampai.db.v6-backup.0.tmp`).

Le rosse, classe per classe, sul codice di `953c704`: `DatabaseCorrectionsTest` 14 su 14, `DataStartupCorrectionsTest` 6
su 6, `DataStartupWiringTest` 2 (la sessione e il servizio; l'Activity, l'applicazione e i ricevitori erano già verdi,
corretti nella .1a), `ResearchWorkerStartupTest` 1, `KeysImportCorrectionsTest` 3 su 4 (la quarta era verde sul codice
vecchio, ed è sostituita: punto 9). In tutto 26 rosse, ognuna per il suo difetto; dopo le correzioni sono tutte verdi.

**Trovato lavorando: WorkManager resta da una prova all'altra.** Il secondo giro sul codice nuovo ha fatto fallire una prova vecchia
della ricerca (`onDemandInitializationUsesApplicationConfigurationAndCustomFactory`): il WorkManager di prova messo da
`ReminderDoorsTest` è statico, resta nel processo delle prove, e l'inizializzazione a richiesta non leggeva più la
configurazione dell'app. Ora `ReminderDoorsTest` lo toglie in `@After`. Nella stessa classe il worker dei promemoria di
prova trova i dati sempre non pronti (il WorkManager di prova esegue subito quello che si mette in coda), così resta in
coda ed è quello che le prove contano. Nel codice dell'app non c'è niente da cambiare.

## Punto per punto

Le rosse sono quelle del codice di `953c704`, con il messaggio vero dell'asserzione. Le prove dei punti 1, 2, 4, 5 e 7
sono in `core-assistant/src/test/.../di/` (`DatabaseCorrectionsTest` le rosse, `DatabaseSafetyTest` le verdi nuove con
le firme nuove, `DatabaseBackupTest` e `DatabaseDefectsTest` le vecchie aggiornate).

### 1. Niente ritorno indietro distruttivo (Sol G1, Opus G2)

- **Cosa.** Tolto `fallbackToDestructiveMigrationOnDowngrade` (`DatabaseModule.buildDatabase`): nessun
  `fallbackToDestructiveMigration*`. La versione sul disco si legge in sola lettura **col WAL**; se è più nuova di quella
  dell'app, `backupBeforeMigration` risponde `Newer` senza copiare né aprire in scrittura, e `openDatabase` lancia
  `DatabaseUnavailableException(NEWER_DATA)`: «Questi dati sono di una PampAI più nuova: aggiorna PampAI. Non ho toccato
  niente.» L'avvio dei dati finisce in `Failed` con quel testo; l'Activity e la sessione lo mostrano senza toccare un
  DAO. Se Room vedesse lo stesso una versione più alta (un'intestazione vecchia), senza la fallback lancia, e il file
  resta.
- **Rosse.** `dati piu' nuovi col WAL e copia fallita - intatti` (v8 con la versione e due righe solo nel WAL, la copia
  che fallisce per disco pieno): «expected [ricordo confermato…, ricordo nuovo…, altro ricordo nuovo…] but was [errore:
  no such table: ricordi]». `dati piu' nuovi senza WAL - il file resta com'era`: «expected [ricordo di una PampAI piu
  nuova] but was [errore: no such table: ricordi]». Tutte e due: Room aveva cancellato le tabelle.
- **Verdi nuove.** `DatabaseBackupTest` · `dati di una versione piu' nuova - niente copia, apertura ferma`: `Newer(8)`,
  l'eccezione con `NEWER_DATA` e «aggiorna PampAI», il file identico byte per byte, nessuna copia, niente da parte.

### 2. Da parte solo un file davvero rovinato (Opus G1, Sol M2)

- **Cosa.** `isCorruption` guarda tutta la catena delle cause e dice sì solo per `SQLiteDatabaseCorruptException`,
  «file is not a database» e «database disk image is malformed». Solo allora `setAside` (lo spostamento del punto 4) e un
  database nuovo con l'avviso RESET, che ora dice «le ho messe da parte intere, senza cancellare niente». Per tutto il
  resto il database si chiude, il file resta dov'è, e `openDatabase` lancia `DatabaseUnavailableException` con la causa
  (`classify`): `DISK_FULL`, `BUSY`, `NEWER_DATA`, `MIGRATION_FAILED`, `OPEN_FAILED`, ognuna col suo testo, che dice
  di riprovare e che non ho cancellato né toccato niente. `provideDatabase` lancia: Hilt non tiene un singleton che non è nato, e la richiesta dopo ritenta.
  Una migrazione che lancia è già annullata dalla sua transazione, e la copia controllata c'è.
- **Rosse.** `migrazione che lancia - file al suo posto, niente vuoto` (la 2 → 3 su un file che ha già la colonna):
  «expected [Una chat inventata] but was []». `scrittura fallita in migrazione - file al suo posto` (file in sola
  lettura: lo stesso giro di un disco pieno o di un errore di I/O): «expected [Una chat inventata da non perdere] but was
  []». `file occupato - apertura fallita, niente spostato` (un'altra connessione con `locking_mode = EXCLUSIVE` e una
  transazione aperta): «avviso sbagliato: KEPT_IN_PLACE». Le prime due: il file sano messo da parte e un database vuoto.
- **Verdi nuove.** `DatabaseSafetyTest` · `disco pieno nella migrazione - file al suo posto`: una migrazione 2 → 3
  iniettata che lancia `SQLiteFullException`; `DISK_FULL` col testo dello spazio, il file alla v2 con le sue righe,
  niente da parte, nessun avviso, la copia v2 controllata. `schema che Room non valida - file al suo posto`: un file alla
  v7 senza le tabelle di Room; `OPEN_FAILED`, il file con le sue righe, niente da parte. La rossa del disco pieno vero non
  si poteva scrivere sul codice vecchio (le migrazioni non erano un parametro): la sua rossa è quella della scrittura
  fallita, che passa per lo stesso ramo.
- `DatabaseBackupTest` aggiornata: `file rovinato che non si sposta - apertura ferma, file intero` (prima «apertura
  fallita e file bloccato», che si aspettava un database nuovo con l'avviso KEPT_IN_PLACE: ora `KEPT_IN_PLACE` è il
  motivo di un fallimento, e non si apre niente); `file rovinato dopo la copia - da parte, e la copia lo ripristina`
  (prima «una migrazione andata male…»: era un'intestazione azzerata, cioè un file rovinato davvero, e ora il nome lo
  dice).

### 3. «Pronto» solo dopo un'apertura riuscita, e tutte le porte rispettano l'esito (Sol M2, Opus M1, M2, P8, P9)

- **`DataStartup`** (`startup/DataStartup.kt`).
  - `ensureStarted()` non lancia mai: tutto `runSteps` sta in un `try` che arriva a un esito; i segni sono dentro il
    `try`; una `CancellationException` di un passo (un `withTimeout` scaduto) è un passo fallito, e si rilancia solo se
    è cancellato davvero chi chiama (`ensureActive`). Il giro vive nel suo scope: chi chiama può essere cancellato senza
    fermarlo.
  - Un giro alla volta (`Mutex` e un `Deferred`); dopo un `Failed` la chiamata dopo **fa un giro nuovo**, nello stesso
    processo.
  - Gli stati: `NotStarted`, `Running`, `Ready`, `Degraded(motivo)`, `Failed(passo, testo)`; `usable` vuol dire `Ready`
    o `Degraded`. `Degraded`: il database aperto è quello nuovo al posto di uno messo da parte, adesso o in un avvio di
    prima finché l'avviso RESET è aperto (`PampaiDatabase.degradedReason`, un campo in memoria, non schema). Con i dati
    degradati i passi «una volta» non girano e non si segnano.
  - `PreferencesDataStartupMarks.markDone`: un `commit()` falso lancia, e il passo è fallito.
- **Le porte.**
  - `PampaiApplication`: la ricerca programmata parte solo con i dati usabili (aspetta il giro che riesce).
  - `MainActivity`: le pagine solo con i dati usabili; prima una pagina vuota, dopo un secondo «Sto preparando le
    conversazioni…»; con un fallimento «Non riesco ad aprire le conversazioni», la causa e «Riprova», che rifà il giro
    (`StartupPage.kt`, con la scelta della schermata in una funzione pura). Il runtime si tocca solo con i dati usabili.
  - `ReminderReceiver` e `BootReceiver` (`reminders/Reminders.kt`, il lavoro in `ReminderDoors` per provarlo):
    aspettano l'avvio al più 8 s (un broadcast ha i secondi contati: Opus P8), poi passano la mano. All'ora di un
    promemoria senza dati: una notifica «Hai un promemoria ma non riesco a leggerlo adesso: apri PampAI» e
    `ReminderRescheduleWorker` (lavoro unico, backoff esponenziale) che rimette tutte le sveglie appena i dati ci sono,
    e quella scaduta suona di nuovo col suo testo. «Fra 10 min» senza dati mette la sveglia del rinvio senza il database;
    «Fatto» non chiede i dati. Al riavvio senza dati, il worker.
  - `ResearchWorker`: con i dati non usabili `Result.retry()`, e lo scheduler non si tocca.
  - La sessione e il servizio: punto 8.
- **Rosse** (`DataStartupCorrectionsTest`, `ResearchWorkerStartupTest`).
  - `un passo con un withTimeout che scade e' un fallimento, e la chiamata dopo non lancia`: «ensureStarted ha lanciato:
    TimeoutCancellationException».
  - `un segno che non si legge e' un fallimento, non un'eccezione`: «ensureStarted ha lanciato: IllegalStateException:
    preferenze illeggibili (inventato)»; `un segno che non si salva e' un fallimento, non un'eccezione`: «…commit non
    riuscito (inventato)».
  - `dopo un fallimento la chiamata dopo fa un giro nuovo nello stesso processo`: «expected Ready but was
    Failed(step=memoria, notice=database occupato (inventato))».
  - `con il database messo da parte i passi una volta non girano e non si segnano`: «il passo della memoria e' girato sul
    database nuovo expected 0 but was 1»; `con un avviso di database ripartito ancora aperto i passi una volta non
    girano`: «…sul database ripartito da zero expected 0 but was 1».
  - `con l'avvio dei dati fallito il lavoro si rimanda e lo scheduler non si tocca`: «expected Retry but was Failure».
- **Verdi nuove.** `DataStartupMarksTest` · `un commit falso e' un segno non salvato e un passo fallito` (il giro dopo,
  col disco a posto, rifà il passo e lo segna). `ReminderDoorsTest`: la notifica generica e il worker all'ora giusta, lo
  stesso con l'avvio che non finisce in tempo (e un worker solo in coda), la sveglia del rinvio senza database, «Fatto»
  senza dati, il riavvio che passa al worker, il promemoria col suo testo quando i dati ci sono, e il worker che dà
  `retry` finché i dati non ci sono e poi rimette le sveglie. `StartupScreenTest` (app): la scelta della schermata.
- `DataStartupTest` aggiornata: `un passo che fallisce non segna fatto, ferma quelli dopo e si ritenta` diceva «nello
  stesso processo l'esito resta quello»; ora la chiamata dopo rifà il giro.
- **I segni legati al database nella .3** (la richiesta del brief). Conviene. Oggi i segni stanno in un file di
  preferenze a parte, e la regola «degradato» li protegge solo finché l'avviso RESET è aperto: chiuso l'avviso, il
  database nuovo e vuoto passa per «vero», e un passo «una volta» che non si era fatto girerebbe su di lui (e lo
  farebbe una volta sola). Con la v8 della .3 il segno di un passo sui dati dovrebbe stare **dentro** il database che ha
  trasformato (una riga in una tabella dei passaggi, scritta nella stessa transazione del passaggio): un database messo
  da parte si porta via i suoi segni, uno nuovo non ne ha, e una migrazione e il suo segno non possono separarsi. Nel
  file di preferenze resterebbero solo i passi che non riguardano il database.

### 4. `moveAside` che non divide mai il gruppo (Sol G2, Opus P1, P3)

- **Cosa** (`DatabaseSafety.kt`). Prima di toccare un file si scrive in modo atomico il segno `pampai.db.moving` con la
  destinazione, il motivo e l'elenco dei file. Si spostano **prima** `-wal`, `-shm`, `-journal`, **per ultimo** il
  database; un file si rinomina, o si copia, si controllano i byte e solo allora si toglie l'originale. Alla fine si
  toglie il segno. Se un file non si sposta, si rimette tutto com'era (`KeptInPlace`); se nemmeno questo riesce, il segno
  resta (`Incomplete`) e l'apertura si ferma (`KEPT_IN_PLACE`). All'avvio, prima di qualunque apertura,
  `completePendingMove` completa lo spostamento (o lo annulla); se non riesce a fare nessuna delle due, non si apre
  niente. Un `-wal`, `-shm` o `-journal` senza il suo database va da parte (`pampai.db.orphan-<ora>`).
- **Rossa.** `spostamento interrotto - database e WAL mai divisi` (il processo che muore dopo la rinomina 1, 2 e 3, con
  le operazioni sui file finte; poi l'avvio dopo): «il database e il suo WAL si sono divisi: [dopo la rinomina 1:
  [pampai.db, pampai.db.broken-1000]]» — il WAL rimasto accanto al database nuovo.
- **Verdi nuove.** `spostamento bloccato - niente si apre finche' non finisce` (il WAL esce, il database non esce e il
  WAL non rientra: `Incomplete`, il segno resta; l'avvio dopo col disco ancora pieno lancia `KEPT_IN_PLACE` senza aprire
  niente; col disco a posto completa, e il gruppo intero è in `broken-1000` con l'avviso). `un -wal orfano si mette da
  parte, non sul database nuovo`.
- `DatabaseBackupTest`: `un WAL che non si sposta ferma tutto - niente si muove` (prima «il database spostato torna
  indietro se il suo WAL non si sposta»: col nuovo ordine il database non si muove nemmeno). `DatabaseDefectsTest`:
  `nome occupato da una cartella - l'originale non si perde` (prima «se non si riesce né a spostare né a copiare…»: Opus
  P6, il nome occupato ora si salta, e il ramo «né rinominato né copiato» è provato in `DatabaseBackupTest` con le
  operazioni finte).

### 5. La copia controllata davvero (Sol G3, Opus P2, P3, P4, P5, M6)

- **Cosa.** `backupBeforeMigration`:
  - la versione in sola lettura (col WAL); se la sola lettura fallisce e c'è un `-wal` o un `-journal` non vuoto,
    l'intestazione può essere vecchia, e la versione vera la dice la fotografia;
  - la **fotografia**: l'originale aperto con `SQLiteDatabase` in scrittura (un gestore d'errore che non cancella,
    `NO_LOCALIZED_COLLATORS` perché Android non scriva la lingua in `android_metadata`), lo stesso modo di giornale del
    file (un giornale caldo si annulla), `PRAGMA wal_checkpoint(TRUNCATE)`, la lettura di versione e righe, la chiusura;
    poi il controllo che il WAL sia vuoto e il giornale non sia caldo;
  - la copia del **solo file principale** su un nome temporaneo esclusivo; buona solo con **gli stessi byte**
    (SHA-256), `quick_check` = `ok`, la `user_version` giusta, e le righe uguali come prova in più; si ritenta una volta;
  - se c'è già una copia controllata della stessa versione con gli stessi byte: `AlreadyThere`, niente copia nuova;
  - se la fotografia o il controllo non riescono: una **copia grezza** di tutti i file (`pampai.db.v<N>-grezza-<ora>`,
    i byte controllati), che non entra nella rotazione; una grezza con gli stessi byte non si rifà;
  - la rotazione (`pruneCopies`), **fuori** dal giro della copia: si tengono le copie delle ultime due versioni
    diverse, la v7, la `v3-backup` e ogni copia più giovane di 30 giorni;
  - i resti: i temporanei (vecchi e nuovi, anche `.tmp-journal`), i temporanei dei segni, i file accanto di una copia
    senza la loro copia; mai la `v3-backup` coi suoi file.
- **Rosse.**
  - `WAL di soli aggiornamenti - la copia li contiene` (una chat rinominata, una riga di `aria_profile`, l'ora di un
    promemoria, solo nel WAL; una copia che perde il WAL): «expected [Gita inventata al lago (rinominata)] but was [Gita
    inventata al lago]».
  - `giornale caldo - copia dei dati confermati, leggibile`: «expected [50] but was [errore: attempt to write a readonly
    database (code 776 SQLITE_READONLY_ROLLBACK)]».
  - `copia non controllata - le altre non ruotano` (le copie v4 e v5, poi un originale v6 illeggibile): «expected
    [pampai.db.v4-backup] but was []».
  - `stessi byte gia' copiati - nessuna copia doppia`: «expected [pampai.db.v6-backup] but was [pampai.db.v6-backup.2000,
    pampai.db.v6-backup.3000]».
  - `la copia della v7 resta dopo due versioni nuove`: «expected [pampai.db.v7-backup] but was []».
  - `nessuna copia cancellata prima di 30 giorni`: «expected [pampai.db.v4-backup] but was []».
  - `resti di una copia interrotta - tolti, v3 intatta`: «resti rimasti: [pampai.db.v6-backup.tmp-journal,
    pampai.db.v6-backup-wal, pampai.db.v6-backup-shm, pampai.db.v5-backup.2000.tmp-journal]».
- **Verdi nuove.** `DatabaseBackupTest` · `due copie che non passano il controllo - resta la grezza` (prima «una copia
  senza il WAL non passa il controllo…»: dalla correzione si copia solo il file principale, dopo il punto di controllo,
  e il WAL non c'entra più). `DatabaseSafetyTest` · `copia grezza con gli stessi byte - non si rifa'`.
- `DatabaseBackupTest`: `una copia fatta non si sovrascrive, la v3 non si tocca` (prima «si tengono le ultime due
  copie…»: la terza copia con gli stessi byte ora è `AlreadyThere`, e la prima non si toglie prima di 30 giorni);
  `disco pieno nella copia - avviso, e il database si apre`.

### 6. Il lucchetto fra processi (Sol M1)

- **Cosa.** `DatabaseLock.withLock`: un `synchronized` nel processo e un `FileChannel.lock` su `pampai.db.lock`, attorno a
  tutta l'apertura (recupero, controllo, versione, copia, Room). Se il sistema non concede il lucchetto su file si va
  avanti col solo `synchronized`, e il registro lo dice. I nomi temporanei sono esclusivi (`exclusiveTemp`:
  `createNewFile`, e un nome con un file accanto rimasto si salta) e corti; anche i segni si scrivono così.
- **Prove** (verdi nuove: il lucchetto non c'era): `il lucchetto lascia lavorare uno alla volta` (quattro fili),
  `un nome temporaneo con un resto accanto si salta`.

### 7. Il database che si rovina dopo l'apertura (Opus M3, Sol M3)

- **Cosa.** `KeepCorruptOpenHelperFactory`: dopo un'apertura riuscita `onCorruption` scrive il segno `pampai.db.corrupt`
  (atomico) e l'avviso CORRUPTION_SEEN («Ho trovato un problema nei dati salvati: chiudi e riapri PampAI, li controllo
  all'avvio senza cancellare niente»); il file non si tocca. All'avvio, col segno: una copia grezza e `quick_check`;
  `ok` → via il segno e l'avviso; altrimenti da parte (punto 4) con l'avviso RESET. Anche `pampai.db.recovered` si
  scrive in modo atomico, e un avviso meno grave non copre uno più grave.
- **Rossa.** `pagina rovinata dopo l'apertura - segno e file intero` (1500 righe, dieci pagine riempite di byte a caso,
  una query): «manca il segno del database rovinato: [pampai.db]».
- **Verdi nuove.** `segno di rovina e quick_check buono - il segno si toglie` e `pagina rovinata - al riavvio da parte
  intero, con la grezza` (il file rovinato in `broken-3000` con gli stessi byte, la grezza, il database nuovo degradato,
  l'avviso RESET).

### 8. La sessione dell'assistente, il servizio, il cablaggio (Sol M4, Opus M4, P7)

- **Cosa.** `SessionEntryPoint` dà `dataStartup()` e `runtime()`/`conversations()` come `dagger.Lazy`. `PampaiSession`
  crea il `SessionController` solo dopo un avvio usabile; prima la finestra mostra «Un attimo, preparo le
  conversazioni…», con un fallimento il perché, «Chiudi» e «Riprova» (`SessionStartupCard.kt`). Un'apparizione arrivata
  prima aspetta e parte appena il controller c'è; il reindirizzamento all'app guarda il runtime solo con i dati usabili.
  `AssistantForegroundService` prende runtime ed engine pigri: con i dati non usabili non c'è niente da fermare né da
  eseguire (le richieste nascono nel runtime), quindi toglie una notifica di avanzamento rimasta e si ferma.
- **Rosse** (`DataStartupWiringTest`). `la sessione dell'assistente non prende niente che apra il database`: «la sessione
  prende subito, sul filo principale: [runtime(): AssistantRuntime, conversations(): ConversationsRepository]».
  `il servizio in primo piano non inietta niente che apra il database`: «AssistantForegroundService.runtime
  (AssistantRuntime) si inietta sul filo principale…». Verdi già sul codice vecchio: l'Activity, l'applicazione, i
  ricevitori (erano stati corretti nella .1a).
- **Verde nuova.** `il worker dei promemoria non prende niente che apra il database` (`ReminderWorkerEntryPoint`).

### 9. Il caricatore delle chiavi (Sol M5, Opus M5, P10)

- **Cosa** (`app/src/debug/.../KeysImportReceiver.kt`). A ogni broadcast dell'azione, qualunque sia `op` (anche vuota o
  mancante), il file si legge (solo per `import`) e **si cancella prima di tutto**; se non si cancella si svuota, e si
  **controlla** che non ci sia più o sia vuoto: se resta, l'esito è un fallimento che dice di toglierlo con `run-as … rm
  -f`, e non si carica niente. «caricate» elenca solo i salvataggi riusciti, «non salvate» gli altri (col tipo
  dell'errore, mai il valore); l'esito è buono solo se tutti sono salvati. La verifica gira **dopo** `finish()` del
  broadcast, sui servizi salvati in parallelo, ognuno col suo tempo massimo, e va nel registro. Nel KDoc:
  `--include-stopped-packages`, il `run-as … rm -f files/keys-import.json` dopo, sempre, e la strada per la `prova`
  (installare la `debug`, caricare, installare sopra la `prova` con `adb install -r`).
- **Rosse** (`KeysImportCorrectionsTest`). `un'operazione sconosciuta, vuota o mancante cancella comunque il file`: «il
  file delle chiavi e' rimasto con op = [esporta, , null]». `un salvataggio che fallisce per un servizio solo non
  risulta caricato`: «gemini detto caricato: caricate: groq, gemini · verifica: groq verificata, gemini non riuscita
  (IOException)». `una verifica che non risponde non impedisce di salvare gli altri servizi`: «expected
  chiave-di-prova-gemini but was null».
- **Verdi nuove.** `file che non si cancella ne' si svuota - fallimento, niente chiavi` e `file che non si cancella ma si
  svuota - si carica`, con le operazioni sul file guastabili (`ImportFileOps`). La rossa con un file vero non si
  riproduce qui: la prova del primo giro (un file in sola lettura) era **verde** sul codice vecchio, perché su Windows
  `File.delete` toglie da sola la sola lettura. L'ho tolta (avrebbe dato una «rossa prima, verde dopo» falsa) e l'ho
  sostituita con queste due.
- `KeysImportReceiverTest` aggiornata: `import riuscito - chiavi nello store, file sparito, verifica dopo` (la verifica
  non è più nel broadcast: si chiama `verifyAll` sui servizi salvati) e `un'operazione sconosciuta non carica niente e
  cancella il file` (prima «…non tocca niente»: lasciava il file).

### 10. Le prove con nomi onesti (Sol P1, Opus P6)

Rinominate perché dicevano più di quello che provano, o il contrario di quello che ora deve succedere (sopra il
dettaglio): in `DatabaseBackupTest` sei prove, in `DatabaseDefectsTest` una (P6), in `DataStartupTest` una, in
`KeysImportReceiverTest` due. Le prove rosse hanno nomi corti (il limite del percorso, sopra) e la descrizione intera nel
KDoc. Per lo stesso limite ho accorciato altre cinque prove di `DatabaseBackupTest` che dicevano già il vero (la v7 in
WAL, la copia rovinata e la seconda buona, la copia al posto della rinomina, «né rinominato né copiato», gli avvisi): il
controllo del percorso in `@Before` le fermava, e la frase lunga è passata nel KDoc.

## Cosa ho lasciato, e perché

- **Il rinvio di un promemoria senza dati.** «Fra 10 min» con il database non pronto mette la sveglia del rinvio senza
  leggere il promemoria: quando suona, se i dati ci sono, il testo si legge allora; se non ci sono ancora, la notifica è
  quella generica («Hai un promemoria ma non riesco a leggerlo adesso») e il worker rimette le sveglie. Il testo non si
  perde dal database, si perde solo dalla notifica di quel momento.
- **Una notifica doppia possibile.** Se il promemoria suona, si mostra, e poi `fired()` (che segna la volta fatta e
  mette la sveglia della volta dopo) fallisce, il worker rimette le sveglie, e un promemoria con l'ora già passata può
  suonare un'altra volta. Ho preferito due notifiche a nessuna.
- **Niente prove di interfaccia** per la pagina d'attesa dell'Activity e la scheda della sessione: la scelta della
  schermata è in una funzione pura con la sua prova (`StartupScreenTest`), il resto è Compose e si guarda sul telefono
  nella .3.
- **Memoria piena (OOM) durante l'apertura** non provata: passa per lo stesso `catch` di ogni errore che non è una
  corruzione (il file resta, l'avvio fallisce, si riprova), ma non ho scritto la prova.
- **Il caso «più nuovo» con un giornale caldo** è prudente: se la versione si legge solo dopo aver annullato un giornale
  caldo, e risulta più nuova, il giornale è già stato annullato dalla fotografia (è quello che SQLite farebbe comunque
  alla prima apertura, e i dati confermati restano). Non si scrive niente altro e l'avvio si ferma con NEWER_DATA.
- **Il lucchetto su file** ripiega sul solo `synchronized` se il sistema non lo concede (lo dice il registro). Su Android
  `FileChannel.lock` nella cartella dei dati funziona; il ripiego c'è per non bloccare l'avvio su un'eccezione del
  lucchetto.
- **La rossa del disco pieno vero.** Le migrazioni nel codice di `953c704` non erano un parametro, e non si poteva
  iniettarne una che lancia `SQLiteFullException`: la rossa di quel ramo è quella della scrittura fallita (file in sola
  lettura), che passa per lo stesso punto del codice vecchio (il file sano messo da parte). La verde col disco pieno vero
  c'è (`DatabaseSafetyTest`).
- **Il tempo dei ricevitori** (Opus P8): 8 secondi di attesa dentro `goAsync`, poi il worker. Un avvio più lungo di 8
  secondi (una migrazione grossa, il primo avvio dopo l'aggiornamento) dà la notifica generica e il promemoria col suo
  testo arriva dal worker appena i dati ci sono.
- **PA-24** non è toccato: è della .1b.

## Difetti dell'engine

Nessuno trovato: niente di questo giro passa dall'engine (lo store delle chiavi e la verifica si usano come prima).
