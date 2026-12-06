# F12.pampai.1a · Secondo giro di correzioni — report

Ramo `f12/1a-dati`, worktree `D:\t3-worktrees\pampai\f12-1a`. Engine non toccato, schema di Room non toccato (resta
la 7), niente dispositivi, niente emulatori, niente push. La verifica è `revisioni/F1a-verifica-sol.md`, il brief
`F1a-correzioni-2.md`.

## In breve

- **La regola nuova vale in ogni ramo.** PampAI non rinomina, non sposta, non tronca e non cancella mai in automatico
  i file di un archivio, cioè il database e i suoi `-wal`, `-shm` e `-journal`.
  - Sono stati tolti `moveAside`, il segno `.moving` e la sua ripresa, lo spostamento dei file accanto orfani e il
    `setAside` dopo `quick_check`.
  - Restano solo tre cose. Le **copie**, verso file nuovi. Le **aperture**, quando tutto è in ordine. Le **fermate**:
    `DataStartup` fallisce con la causa vera e si può riprovare.
- **Un archivio rovinato ferma l'app e offre una scelta.** La pagina del fallimento propone «Ricomincia con un archivio
  nuovo», con un dialogo di conferma.
  - Solo dopo il sì lo stato (`pampai-archivio.txt`, scritto in modo atomico) indica un altro file, per esempio
    `pampai-2.db`.
  - Il vecchio archivio resta dov'era, col suo nome e intero. La storia lo dice.
- **Ogni controllo ha tre esiti:** «integro», «rovinato» (solo se lo dice SQLite) e «controllo non disponibile». Il
  terzo è una fermata riprovabile che non cambia niente.
- **I segni dei passi «una volta»** stanno in `files/pampai-passi.txt`, scritto in modo atomico.
  - La chiave è `<archivio>/<passo>`.
  - In memoria un segno vale solo dopo una scrittura riuscita.
  - Un archivio nuovo rifà i passi.
- **Le copie hanno un registro**, `<archivio>.copie`.
  - La rotazione e il riuso guardano solo le copie controllate del registro. Le grezze, quelle di prima e quelle
    illeggibili non si toccano mai.
  - Il messaggio di una migrazione fallita dice se la copia controllata c'è davvero.
- **Il lucchetto usa `tryLock` per 5 secondi**, poi si ferma con «occupato», che si può riprovare. Mai un giro senza
  lucchetto.
- **I resti si puliscono prima di ogni uscita anticipata**, sotto il lucchetto. Mai la `v3-backup`.
- **I rinvii dei promemoria senza dati** finiscono in un file durevole (`files/promemoria-in-sospeso.txt`, una riga per
  id e azione). Quando i dati tornano, il promemoria arriva col suo testo.
- **Gli avvisi sono alla radice della UI**, sopra tutte le pagine, con il problema di adesso e la storia separati. Gli
  errori dei flussi di Room si gestiscono al confine: la pagina mostra il vuoto e non cade.
- **Il caricatore delle chiavi lavora in fila** (un `Mutex`, dal file alla fine della verifica) e non aspetta più
  l'avvio dei dati.
- **Le prove.**
  - Sedici prove rosse sul codice di `910cc27`: sono nel commit `f3d1d41` (sotto, «Le rosse»). Ora sono tutte verdi.
  - Le prove del disegno vecchio sono state tolte o adattate, ognuna col suo perché.
  - Il giro intero: «Il giro finale».

## Commit

| Commit | Cosa |
|---|---|
| `5e0b3fc` | La verifica di Sol e il brief del secondo giro |
| `f3d1d41` | Le prove rosse, da sole, sul codice di `910cc27` |
| `094121e` | Il database non si tocca mai: lo stato dell'archivio, «Ricomincia», i tre esiti, il registro delle copie, il lucchetto, la pulizia, i segni dei passi e gli avvisi alla radice (punti 1–6, 10 e la parte dell'8 sugli avvisi) |
| `b97f399` | I flussi di Room al confine della UI (punto 8) |
| `b6dd0e1` | I rinvii dei promemoria senza dati (punto 7) |
| `66fa525` | Il caricatore delle chiavi in fila (punto 9) |
| questo | Il report |

## Il giro finale

Dalla coda `gradle-slots`, sul codice che poi è diventato `66fa525` (lo stesso albero, committato dopo il giro):
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
:app:assembleProva --continue` → **BUILD SUCCESSFUL** in 15 min 46 s. Le tre task delle prove sono girate davvero (non
`UP-TO-DATE`).

| Modulo | Classi | Prove | Fallite |
|---|---|---|---|
| `core-assistant` | 66 | 415 | 0 |
| `feature-assistant` | 20 | 90 | 0 |
| `app` (debug) | 6 | 41 | 0 |

Le 16 rosse sono fra queste, verdi: `ArchiveSafetyTest` 11 su 11, `ReminderSnoozeTest` 2 su 2, `DataStartupMarksTest`
3 su 3, `KeysImportOverlapTest` 3 su 3.

I giri prima del verde, per onestà:
1. `core-assistant`: il codice principale compilava, le prove no (un cast perso in `DatabaseSafetyTest`, e
   `DataStartupTest` con la firma vecchia di `DataStartup`).
2. `core-assistant`: 2 fallite su 415, tutte e due prove da adattare al disegno nuovo, nessuna per un difetto del
   codice. `DataStartupTest` cercava i segni senza il nome dell'archivio; `DatabaseCorrectionsTest` «giornale caldo»
   voleva una copia controllata, e con la regola nuova la copia è grezza (sotto, «Le prove tolte o adattate»).
3. Il giro intero, sopra.

## Gli APK

| Variante | File | SHA-256 |
|---|---|---|
| `debug` | `D:\pampai-build\f12-1a\app\outputs\apk\debug\app-debug.apk` (102 176 282 byte) | `19ce008e9d9b7b522e48ab4ffb9cc379ea0291e84f40c957ed0c6bbf0c62d950` |
| `prova` | `D:\pampai-build\f12-1a\app\outputs\apk\prova\app-prova.apk` (15 140 810 byte) | `aa580e5480db2853d0c6cb014bf3ac2192219c9af4a4e3fcf422154a60c06666` |

Tutte e due col pacchetto `dev.pampa.pampai.debug`, `versionCode` 11 (`1.4.0` e `1.4.0-prova`), `apksigner verify`
riuscito, la stessa firma nelle due varianti e non la chiave di debug di Android (le impronte le ho solo confrontate).
Nella `prova`, ridotta da R8: le classi `FreshStart`, `FileDataStartupMarks`, `PendingReminders`, `DatabaseLock`,
`DataNoticesKt`; `CopyRegistry` e `StartupPageKt` R8 le ha fuse, ma i loro testi ci sono («Ricomincia con un archivio
nuovo», `.copie`), come `pampai-archivio.txt`, `pampai-passi.txt`, `promemoria-in-sospeso.txt`, `pampai.db.lock`,
«aggiorna PampAI» e «farne una copia» (la migrazione fallita senza copia). Nessun `-broken-`. Il caricatore delle
chiavi non c'è, né nel manifest né nel codice. Non le ho installate.

## Le rosse

Le prove sono state scritte prima del codice, usando solo le firme che c'erano già, e committate da sole in `f3d1d41`
sopra il codice di `910cc27`. Le ho lanciate dalla coda `gradle-slots` con questo comando:
`:core-assistant:testDebugUnitTest --tests *ArchiveSafetyTest --tests *DataStartupMarksTest --tests *ReminderSnoozeTest
:app:testDebugUnitTest --tests *KeysImportOverlapTest --continue`.

Il risultato: **16 eseguite, 16 fallite** (14 in `core-assistant`, 2 in `app`). Ecco i messaggi su `910cc27`.

| Prova | Difetto | Messaggio su `910cc27` |
|---|---|---|
| `ArchiveSafetyTest` · corruzione - il gruppo resta col suo nome e i suoi byte | regola nuova | «dopo l'apertura: i file del gruppo sono cambiati (cartella: [pampai.db, pampai.db.broken-1000, pampai.db.lock, pampai.db.recovered]) expected:<[pampai.db, pampai.db-wal]> but was:<[pampai.db]>» |
| `ArchiveSafetyTest` · controllo non disponibile - niente si muove | N3 | «dopo il controllo occupato: pampai.db ha cambiato byte» |
| `ArchiveSafetyTest` · segno rimasto al riavvio - archivio intero | N1 | «i byte del file rovinato non ci sono piu' in nessun file: [pampai.db, pampai.db.broken-1000, pampai.db.lock, pampai.db.recovered]» |
| `ArchiveSafetyTest` · copia interrotta e ripresa - il WAL intero resta | N2 | «il WAL doveva cominciare a copiarsi: [pampai.db, pampai.db.broken-1000, pampai.db.lock, pampai.db.recovered]» (vedi la nota sotto) |
| `ArchiveSafetyTest` · lucchetto non ottenuto - niente si apre, niente cambia | N5 | «l'apertura e' andata avanti senza lucchetto: null» |
| `ArchiveSafetyTest` · copie non registrate - non contano, non si tolgono | N7 | «la copia buona della v4 e' stata tolta: [pampai.db, pampai.db.v5-backup, pampai.db.v6-backup]» |
| `ArchiveSafetyTest` · copia non registrata coi byte giusti - non si riusa | N7 | «una copia mai controllata e' stata riusata: AlreadyThere(file=…pampai.db.v5-backup, version=5)» |
| `ArchiveSafetyTest` · migrazione fallita senza copia - nessuna promessa | N8 | «promette una copia che non c'e': Non sono riuscita ad aggiornare … con una copia di sicurezza … (causa: IllegalStateException: migrazione inventata che fallisce)» |
| `ArchiveSafetyTest` · resti alla versione giusta - tolti, v3 intatta | N12 | «resti rimasti: [pampai.db, pampai.db.lock, pampai.db.recovered.3.tmp, pampai.db.v3-backup, pampai.db.v3-backup-journal, pampai.db.v6-backup.0.tmp, pampai.db.v6-backup.0.tmp-journal]» |
| `ArchiveSafetyTest` · problema nuovo dopo uno vecchio - si vede | N10 | «expected:<CORRUPTION_SEEN> but was:<RESET>» |
| `ArchiveSafetyTest` · reset e avviso chiuso - nessun passo sul vuoto | N4 | «il passo «una volta» e' girato su un database che ha preso il posto di quello vero expected:<0> but was:<1>» |
| `DataStartupMarksTest` · scrittura fallita - il segno non vale, nemmeno dopo | N6 | «il segno non salvato vale in memoria: Ready» |
| `ReminderSnoozeTest` · rinvio senza dati, una tantum - arriva col testo | N9 | «il rinvio si e' perso quando i dati sono tornati expected:<1> but was:<0>» |
| `ReminderSnoozeTest` · rinvio senza dati, ricorrente - arriva col testo | N9 | lo stesso messaggio |
| `KeysImportOverlapTest` · import e clear insieme - tutte le chiavi o nessuna | N11 | «chiavi a meta': [OPENROUTER, GEMINI]» |
| `KeysImportOverlapTest` · le chiavi non aspettano l'avvio dei dati | N11 | «il caricatore aspetta ancora l'avvio dei dati: [dataStartup]» |

Due note, per onestà.

- **La rossa di N2 non è fallita sull'asserzione principale**, ma sulla precondizione. La prova voleva che il processo
  morisse a metà della copia del WAL. Su `910cc27`, però, il WAL era già sparito prima che la copia cominciasse.
  - Il codice di prima apriva il file rovinato anche in scrittura (l'apertura di Room). Quando una connessione
    scrivibile si chiude per ultima, SQLite fa il punto di controllo e cancella il WAL. Un WAL con l'intestazione che
    SQLite non riconosce vale per lui «vuoto», e si cancella con tutti i suoi byte.
  - È un difetto peggiore di quello che la prova cercava, ma non è la stessa scena di Sol: il «ritorno» con una copia
    corta non si è potuto mettere in scena.
  - Per questo il codice nuovo guarda ogni archivio prima in sola lettura. Una connessione in sola lettura non fa il
    punto di controllo e non cancella il WAL. Room apre in scrittura solo un archivio che si è già letto.
  - Sul codice nuovo la scena intera gira e passa. La copia grezza muore a metà del WAL, e al riavvio la copia a metà
    non si lascia togliere. Il WAL intero resta, e il gruppo resta col suo nome e i suoi byte.
- **La rossa di N6 è stata scritta su `PreferencesDataStartupMarks`**, le preferenze di Android con un finto che fa come
  `SharedPreferencesImpl`: aggiorna la memoria anche se il disco rifiuta. Nel secondo giro quella classe non c'è più.
  - La stessa scena, con lo stesso nome, ora è su `FileDataStartupMarks`. Il disco che rifiuta è una scrittura
    iniettata che lancia; il riavvio è un `FileDataStartupMarks` nuovo sullo stesso file.

## Punto per punto

### Tabella N1–N12

| | Difetto (Sol) | Com'è adesso | Prove |
|---|---|---|---|
| N1 | Un segno rimasto può cancellare il database appena archiviato | Niente segni, niente spostamenti, niente riprese: un file rovinato resta `pampai.db`, intero, a ogni avvio | rossa «segno rimasto al riavvio»; `DatabaseBackupTest` «file rovinato - apertura ferma, file intero» |
| N2 | Una copia interrotta può prendere il posto dell'originale | Nessuna copia va mai **sopra** un file dell'archivio: le copie vanno in temporanei nuovi (`exclusiveTemp`) e si promuovono solo con un nome libero | rossa «copia interrotta e ripresa» |
| N3 | Un controllo che non parte può far ripartire PampAI vuota | `CorruptionCheck` con tre esiti; il controllo in sola lettura (su una copia di prova se c'è un giornale caldo); «non disponibile» = `BUSY`/`DISK_FULL`/`CHECK_UNAVAILABLE`, senza «Ricomincia» | rossa «controllo non disponibile»; `DatabaseSafetyTest` «segno di rovina e quick_check buono», «pagina rovinata - al riavvio fermata, file intero» |
| N4 | I passi «una volta» dipendono da un avviso | Lo stato dell'archivio (`pampai-archivio.txt`) dice quale file è in uso; la chiave dei segni contiene il suo nome; il banner non decide niente | rossa «reset e avviso chiuso»; `FreshStartTest`; `DataStartupMarksTest` «archivio nuovo - i passi ripartono»; `DataStartupCorrectionsTest` |
| N5 | Il lucchetto può aspettare per sempre o mancare | `tryLock` per 5 s (anche `OverlappingFileLockException` = occupato), poi `BUSY`; un processo solo, scritto nel codice | rossa «lucchetto non ottenuto»; `DatabaseSafetyTest` «il lucchetto si libera anche dopo un errore» |
| N6 | Un commit fallito del segno vale in memoria | `FileDataStartupMarks`: la memoria si aggiorna solo dopo la scrittura atomica riuscita | rossa «scrittura fallita» (riscritta, vedi sopra); «segni illeggibili - il giro si ferma» |
| N7 | Al riuso e alla rotazione basta il nome | Registro delle copie: rotazione e riuso solo sulle copie controllate del registro, coi byte ricontrollati | rosse «copie non registrate», «copia non registrata coi byte giusti»; `CopyRegistryTest` |
| N8 | Precontrollo e avviso dicono più di quello che è provato | `MIGRATION_FAILED` / `MIGRATION_FAILED_NO_COPY` secondo la copia vera; versione ignota con WAL pieno: grezza e fermata; nessuna scrittura sull'originale prima di Room tranne il checkpoint | rossa «migrazione fallita senza copia»; `CopyRegistryTest` «versione ignota col WAL»; `DatabaseCorrectionsTest` «giornale caldo» |
| N9 | Un singolo rinvio può scadere senza il suo testo | `PendingReminders`: id, azione, ora; `rescheduleAll` rimette i rinvii in sospeso | rosse `ReminderSnoozeTest`; `PendingRemindersTest` |
| N10 | La corruzione nuova può restare invisibile | `DatabaseRecovery.notice` (il problema di adesso) e `.history` (la storia) separati; `DataNotices` alla radice; `survivingDatabaseErrors` sui flussi di Room | rossa «problema nuovo dopo uno vecchio»; `DatabaseFlowsTest`; `DatabaseBackupTest` «avvisi» |
| N11 | Il caricatore aspetta il DB e incrocia due operazioni | Fila (`Mutex`) dal file alla verifica; niente `DataStartup` nell'entry point | rosse `KeysImportOverlapTest`; «clear durante la verifica - aspetta la fine» |
| N12 | La pulizia salta gli avvii normali | `removeLeftovers` all'inizio dell'apertura, sotto il lucchetto, prima di ogni uscita; mai `v3-backup` | rossa «resti alla versione giusta»; `DatabaseCorrectionsTest` «resti di una copia interrotta» |

### 1. Via il recupero automatico

Da `DatabaseSafety.kt` e `DatabaseModule.kt` sono usciti `moveAside`, `MoveAsideResult`, il segno `.moving` e la
ripresa (avanti e indietro), lo spostamento degli orfani (`.orphan-…`), il `setAside` dopo `quick_check` e il
`degradedReason`. Con loro sono usciti `DataStartupState.Degraded`, il passo `degraded()` e lo stato «degradato» della
pagina.

Le operazioni sui file (`DatabaseFiles`) si usano ormai solo sui file **nostri**: temporanei, copie e file di stato.

L'apertura (`openDatabase`) gira tutta dentro il lucchetto, in quest'ordine:

1. quale archivio, secondo lo stato;
2. i resti;
3. il segno `.corrupt`;
4. la versione e la copia;
5. Room.

Ogni dubbio è una `DatabaseUnavailableException` con la causa. In particolare:

- un `-wal` o un `-journal` senza il loro database: `ORPHAN_SIDES`, senza toccarli e senza creare un database accanto;
- un database di 0 byte con un WAL o un giornale pieni: copia grezza, poi `ORPHAN_SIDES`. SQLite cancellerebbe il WAL
  accanto a un database vuoto.

Una cosa che SQLite può fare da solo: un'apertura in sola lettura di un archivio in WAL può **creare** una `-shm` (e un
`-wal` vuoto) che non c'erano. Non è una rinomina, uno spostamento, un troncamento o una cancellazione, e non tocca i
byte di nessun file con dati. Le prove confrontano infatti il file principale, il `-wal` e il `-journal`, non la `-shm`.

### 2. Tre esiti per ogni controllo (N3)

`checkMarkedCorruption` restituisce uno di questi esiti.

- `Healthy`: `quick_check` dice «ok» e il segno si toglie.
- `Damaged`: lo dice SQLite, con `quick_check` diverso da «ok», `SQLITE_CORRUPT` o `SQLITE_NOTADB`. L'apertura si ferma
  con `CORRUPT`, che offre «Ricomincia».
- `Unavailable`: il database è occupato, il disco è pieno, c'è un errore di I/O o nessuna risposta. L'apertura si
  ferma con `BUSY`, `DISK_FULL` o `CHECK_UNAVAILABLE`, che offrono solo «Riprova». Il segno resta.

Il controllo è in sola lettura. Con un giornale caldo si fa su una copia di prova in un temporaneo, che poi si toglie.
La stessa distinzione vale per la lettura della versione prima della copia (`stopUnreadable`) e per l'errore di Room
(`classify`).

### 3. Lo stato dell'archivio (N4)

Lo stato sta in `DatabaseArchive.kt`, nel file `pampai-archivio.txt` della cartella dei database. Si scrive in modo
atomico: temporaneo, `fsync`, `Files.move` con `ATOMIC_MOVE`. Le righe sono `in-uso=<file>` e
`da-parte=<file>|<ora>|<perché>`.

- **Senza il file** l'archivio è `pampai.db`.
- **Un file illeggibile non vale mai `pampai.db` in silenzio**, perché dopo un «Ricomincia» quello è l'archivio messo
  da parte. L'apertura si ferma con `ARCHIVE_STATE`, che offre «Ricomincia».
- **`startFreshArchive`**, sotto lo stesso lucchetto, sceglie `pampai-<n>.db` con un nome che nessun file e nessuna
  voce usano. Non apre e non tocca nessun file degli archivi.
- **`FreshStart.confirm`** si può chiamare solo da un avvio fallito. Cambia lo stato e rifà il giro dell'avvio dei
  dati.
- **La pagina** (`StartupPage`) mostra «Ricomincia con un archivio nuovo» solo quando la causa la offre
  (`DatabaseProblem.freshStartOffered`). Il pulsante apre un dialogo che dice il nome del file di adesso e che quello
  resta da parte, intatto.

La storia (`DatabaseRecovery.history`) si legge dallo stato. Chiudere il suo avviso scrive solo `pampai.db.storia-vista`
con l'ora vista; lo stato non cambia.

### 4. I segni dei passi «una volta» (N4, N6)

I segni sono gestiti da `FileDataStartupMarks` nel file `files/pampai-passi.txt`, con righe `<chiave>|<ora>`, scritto
in modo atomico. Il segno entra nella mappa in memoria solo dopo che la scrittura è riuscita. Un file illeggibile fa
fallire il giro: meglio fermarsi che rifare o saltare un passo a caso.

La chiave è `<archivio in uso>/<passo>`. `DataStartup` legge il nome dell'archivio una volta per giro, dopo
l'apertura. Con un archivio nuovo i passi «una volta» ripartono, e quelli dell'archivio vecchio restano suoi.
`PreferencesDataStartupMarks` non c'è più.

### 5. Le copie col registro (N7, N8)

Il registro è `CopyRegistry`, nel file `<archivio>.copie` scritto in modo atomico. Ogni riga ha nome, versione,
SHA-256, «controllata» o «grezza» e ora.

- **La copia controllata.**
  1. La fotografia coerente: in sola lettura, oppure, con un WAL non vuoto, `wal_checkpoint(TRUNCATE)`. È l'unica
     scrittura ammessa sull'originale, e solo su un file che si apre e di cui si sa la versione.
  2. La copia in un temporaneo esclusivo.
  3. I controlli: stessi byte (SHA-256), `quick_check`, `user_version`, stesse righe.
  4. La promozione su un nome libero.
  5. La voce nel registro.

  Se qualcosa non va, si fa una copia **grezza** (byte per byte, il database e i suoi file con dati), annotata come
  «grezza».
- **La rotazione** (`pruneCopies`) guarda solo le copie **controllate del registro** il cui file c'è. Si tengono:
  - le ultime due versioni diverse;
  - la v7;
  - tutto quello che ha meno di 30 giorni (l'ora del registro).

  La `v3-backup` non è nel registro, quindi non si tocca. Una voce senza file esce dal registro. Copie grezze, copie di
  prima, file di altri e copie illeggibili non si toccano e non occupano posti. Con un registro illeggibile non c'è né
  rotazione né riuso, e il registro non si riscrive.
- **Il riuso** vale solo per una copia controllata del registro, della stessa versione, con lo SHA-256 annotato
  **ricontrollato sul file** e senza file accanto con dati.
- **Il messaggio di una migrazione fallita** dipende dalla copia vera:
  - `MIGRATION_FAILED` («…con una copia di sicurezza controllata…») solo dopo `Done` o `AlreadyThere`;
  - altrimenti `MIGRATION_FAILED_NO_COPY` («…ma prima non sono riuscita a farne una copia di sicurezza controllata…»).
- **Quando la versione non si legge** (SQLite non apre il file in sola lettura e non è un giornale caldo), l'apertura
  si ferma. Prima si fa una copia grezza se c'è un WAL o un giornale non vuoti, e mai per `BUSY` o `DISK_FULL`.
- **Un giornale caldo** non si annulla sull'originale prima di Room.
  - Si fa una copia grezza.
  - La versione si legge su una copia di prova.
  - Poi Room apre l'originale e lo annulla, come fa SQLite.
  - La copia è grezza perché i byte di una copia controllata non possono essere quelli dell'originale senza scriverlo
    (vedi «giornale caldo» più sotto).

### 6. Il lucchetto (N5)

`DatabaseLock.withLock(dir)` ha due livelli.

- **Un `synchronized` per il processo.**
- **Un lucchetto sul file `pampai.db.lock`**, uno per cartella e quindi per tutti gli archivi, chiesto con `tryLock`
  ogni 50 ms fino a 5 secondi.
  - `OverlappingFileLockException` conta come «tenuto da un altro».
  - Se il lucchetto non arriva, o il file non si apre, l'apertura si ferma con `BUSY` (o `DISK_FULL`), che si può
    riprovare.

Il KDoc lo scrive in chiaro. **PampAI ha un processo solo.** Il lucchetto su file è per un secondo processo che non
dovrebbe esserci, e **copre la copia e l'apertura**: tutto `openDatabase` e il cambio d'archivio. Le query di Room
dopo l'apertura non passano dal lucchetto: con un processo solo non serve. Il lucchetto non è rientrante.

### 7. I rinvii dei promemoria senza dati (N9)

`PendingReminders` scrive nel file `files/promemoria-in-sospeso.txt`, in modo atomico, righe `id|azione|ora` senza
doppioni per id e azione. Le scritture sono serializzate da un lucchetto per il processo.

- **«Fra 10 min» senza dati** mette la riga e la sveglia.
- **Il rinvio di un ricorrente con i dati** mette anche lui la riga, perché una sveglia sola sparisce con un riavvio.
- **Alla scadenza senza dati** arriva la notifica generica. La riga resta in sospeso con l'ora di adesso, e il worker
  rimette le sveglie quando i dati tornano.
- **`rescheduleAll`** rimette i rinvii in sospeso a `max(ora, adesso + 5 s)` e toglie quelli di un promemoria
  cancellato.
- **Alla scadenza con i dati** il promemoria suona col suo testo e la riga si toglie.
- **`remove` e `reschedule`** tolgono le righe del promemoria.

### 8. Gli avvisi visibili (N10)

`DatabaseRecovery` ha due flussi.

- **`notice`**, il problema di adesso: `CORRUPTION_SEEN` o `BACKUP_FAILED`, nel file `pampai.db.recovered`. Un problema
  sostituisce quello di prima se è grave almeno quanto lui.
- **`history`**, la storia: un archivio messo da parte con «Ricomincia», o l'avviso «ripartite da zero» di una PampAI
  di prima. Un avviso vecchio scritto nel file dei problemi passa in `pampai.db.storia` e non copre più un problema
  nuovo.

`MainActivity` li osserva alla radice con `DataNotices`, sopra tutte le pagine e in due card separate. Il banner della
chat è uscito da `ChatViewModel` e `ChatRoute`.

I flussi di Room della chat, della cronologia, della memoria, dei promemoria, della sessione e dell'uso passano da
`survivingDatabaseErrors`. Un errore va nel registro e la pagina riceve un valore di riserva vuoto; la cancellazione
passa.

### 9. Il caricatore delle chiavi (N11)

- **`KeysImportReceiver.process` lavora in fila**, sotto un `Mutex`, dalla lettura del file alla fine della verifica.
  `handle`, usato dalle prove, prende la stessa fila.
- **`onReceive` non chiama più `ensureStarted`** e `KeysImportEntryPoint` non dà più `DataStartup`: le chiavi stanno in
  un DataStore dell'engine.
- **La verifica è legata alla chiave appena salvata** perché nessun'altra operazione del caricatore può cambiarla
  prima della fine. L'engine verifica la chiave *attuale* del servizio (vedi «Difetti dell'engine»).
- **Il limite che resta.** La verifica viene dopo `finish()`: se Android chiude il processo prima, si perde la
  verifica, non la chiave. La pagina delle chiavi la rifà.

### 10. La pulizia (N12)

`removeLeftovers` è il secondo passo dell'apertura, sotto il lucchetto, prima di ogni uscita anticipata. Pulisce
l'archivio in uso, `pampai.db` e gli archivi messi da parte. `removeDirectoryLeftovers` pulisce i temporanei dello
stato.

Si tolgono solo i resti **nostri**:

- i temporanei delle copie e delle copie di prova, con i loro file accanto;
- i temporanei dei file di stato (`.corrupt`, `.recovered`, `.copie`, `.storia`, `.storia-vista`, `.moving` di prima);
- i file accanto di una copia rimasti senza la loro copia.

Mai la `v3-backup` coi suoi file.

### 11. Le prove

Le rosse sono sopra. Le verdi nuove sono queste.

- **`FreshStartTest`**
  - «Ricomincia»: l'archivio vecchio resta intero col suo nome prima e dopo la scelta e dopo il riavvio. Quello nuovo
    è `pampai-2.db`, il passo «una volta» riparte, la storia lo dice, chiudere l'avviso non cambia lo stato, e il
    riavvio apre ancora `pampai-2.db`.
  - «Ricomincia» rifiutato senza un fallimento.
  - Lo stato illeggibile, e il nome di un archivio nuovo che salta un file già presente.
- **`CopyRegistryTest`**
  - La rotazione con copie controllate, una grezza, una non registrata illeggibile e una voce senza file.
  - Il registro illeggibile.
  - Il riuso solo di una copia registrata e intatta.
  - La versione ignota col WAL pieno: grezza, fermata, nessuna copia nuova a ogni «Riprova».
- **`DataStartupMarksTest`**: un archivio nuovo fa ripartire i passi; segni illeggibili fermano il giro.
- **`PendingRemindersTest`**: niente doppioni, si toglie solo la riga giusta, un file illeggibile non fa cadere niente.
- **`DatabaseFlowsTest`**: la riserva dopo un errore, la cancellazione che passa.
- **`KeysImportOverlapTest`**: «clear durante la verifica - aspetta la fine».
- **`DatabaseSafetyTest`**: il lucchetto si libera anche dopo un errore.
- **`StartupScreenTest`**: «Ricomincia» offerto solo quando la causa lo offre.

## Le prove tolte o adattate, e perché

**Tolte**: provavano lo spostamento da parte, che non c'è più. Quello che dovevano garantire, cioè un gruppo intero,
mai diviso e mai sovrascritto, ora lo garantiscono le prove dell'archivio che resta al suo posto (`ArchiveSafetyTest`).

| Prova | File |
|---|---|
| se non si rinomina - copia, controllo, poi via l'originale | `DatabaseBackupTest` |
| ne' rinominato ne' copiato - tutto al suo posto, intero | `DatabaseBackupTest` |
| un WAL che non si sposta ferma tutto - niente si muove | `DatabaseBackupTest` |
| un originale copiato che non si cancella - tutto torna com'era | `DatabaseBackupTest` |
| spostamento interrotto - database e WAL mai divisi | `DatabaseCorrectionsTest` |
| spostamento bloccato - niente si apre finché non finisce | `DatabaseSafetyTest` |
| nome occupato da una cartella - l'originale non si perde | `DatabaseDefectsTest` |

**Adattate.** L'esito che prima era «da parte e database nuovo» ora è «fermata, file intero».

| Prova | Prima | Ora |
|---|---|---|
| `DatabaseBackupTest` · file rovinato - apertura ferma, file intero (era «file rovinato che non si sposta - …») | `KEPT_IN_PLACE` | `CORRUPT`, file coi suoi byte, nessun avviso |
| `DatabaseBackupTest` · file rovinato dopo la copia - la copia lo ripristina | da parte e vuoto, poi il ripristino | fermata `CORRUPT` col file com'era, poi il ripristino a mano dalla copia |
| `DatabaseBackupTest` · avvisi - il più grave resta, uno di prima si legge | `RESET` vinceva su `BACKUP_FAILED` | fra i problemi vince `CORRUPTION_SEEN`; l'avviso di tre righe di prima va nella storia |
| `DatabaseDefectsTest` · un database rovinato non si cancella e resta al suo posto | messo da parte | fermata, file al suo posto |
| `DatabaseSafetyTest` · un -wal orfano non si tocca, e ci si ferma | WAL orfano messo da parte | `ORPHAN_SIDES`, nessun database creato, WAL intatto |
| `DatabaseSafetyTest` · segno di rovina e quick_check buono | con una copia grezza prima | senza copie (controllo in sola lettura) |
| `DatabaseSafetyTest` · pagina rovinata - al riavvio fermata, file intero | da parte con la grezza | due aperture `CORRUPT`, byte uguali, il segno resta, avviso `CORRUPTION_SEEN` |
| `DatabaseCorrectionsTest` · resti di una copia interrotta - tolti, v3 intatta | pulizia dentro la copia | pulizia all'apertura, sotto il lucchetto (il database inventato non ha lo schema vero: la migrazione dopo fallisce, e non conta) |
| `DatabaseCorrectionsTest` · giornale caldo - copia dei dati confermati, leggibile | `Done`: copia controllata dall'originale aperto in scrittura | `Raw`: file e giornale byte per byte, l'originale non cambia prima di Room; aperta su una sua copia la grezza dà le 50 righe confermate e la versione vecchia |
| `DataStartupCorrectionsTest` · con il database messo da parte i passi una volta non girano | «degradato», i passi fermi | fallimento con «Ricomincia», i passi fermi perché non c'è un database |
| `DataStartupCorrectionsTest` · con un avviso di database ripartito ancora aperto… | l'avviso fermava i passi | l'avviso è storia e non decide: i passi girano una volta col nome dell'archivio, e chiudere l'avviso non li fa ripartire (è proprio N4) |
| `DataStartupTest` (tre punti) e `DataStartupMarksTest` | chiavi senza archivio, preferenze | chiavi `pampai.db/<passo>`, file dei segni |
| `StartupScreenTest` · le pagine vere con i dati pronti o degradati | `Degraded` = pagine | solo `Ready`; più la prova di «Ricomincia» |

## La raccomandazione per la .3

Il primo passo «una volta» vero (memoria e profilo dalle preferenze al database) arriva con la .3 e la v8. Il suo segno
va **nella stessa transazione del passaggio**, in una tabella del database: una riga `(passo, archivio)` scritta con i
dati, nella stessa `withTransaction`. Così:

- il passo e il segno sono atomici: non c'è più la finestra fra «dati scritti» e «segno scritto» che oggi copre solo
  l'idempotenza;
- il segno sta *dentro* l'archivio a cui appartiene: un archivio nuovo non ha segni, uno vecchio riaperto ha i suoi, e
  il nome nella chiave non serve più;
- `pampai-passi.txt` resta per i passi che non toccano il database, o si toglie.

La migrazione 7 → 8 crea la tabella. La copia controllata prima della migrazione c'è già.

## Cosa ho lasciato, e perché

- **Tornare a un archivio messo da parte non è nella UI.** Lo stato lo permette, perché l'archivio vecchio è intero e
  annotato. Ma scegliere quale aprire è una pagina nuova: va in una sottofase con la sua UI.
- **Le cause che offrono «Ricomincia»** sono quelle che «Riprova» non fa passare:
  - `CORRUPT`, detto da SQLite;
  - `MIGRATION_FAILED` e `MIGRATION_FAILED_NO_COPY`;
  - `OPEN_FAILED`, un errore che non è né occupato, né disco pieno, né corruzione;
  - `ORPHAN_SIDES` e `ARCHIVE_STATE`.

  `OPEN_FAILED` è la più larga: un errore di I/O passeggero cade lì. L'ho lasciata con la scelta perché l'archivio
  vecchio resta comunque intero e la scelta è esplicita, ma è un punto da guardare.
- **I passi «una volta» oggi sono zero** (solo l'apertura, che si rifà a ogni giro). La chiave con l'archivio e il
  file dei segni sono pronti per la .3, con la raccomandazione sopra.
- **N9, il tempo del broadcast.** Il limite di 8 secondi copre l'attesa dei dati. Le chiamate al DAO dopo restano fuori,
  ma sono brevi. Il rinvio adesso è durevole: se il processo muore lì, il worker o il riavvio lo rimettono.
- **Le copie non registrate di prima della 4.0** (per esempio una `v6-backup` della .1a) restano dove sono, per sempre,
  finché qualcuno non le toglie a mano. È la regola: niente che il registro non conosca si cancella. Pesano sul disco;
  una pagina per vederle e toglierle è una cosa per dopo.
- **Un registro illeggibile** fa una copia nuova a ogni migrazione tentata, perché non c'è riuso. Succede solo con una
  migrazione che fallisce di continuo, e il registro non si riscrive da solo. Ho preferito una copia in più a una
  cancellazione decisa su un registro che non si legge.

## Difetti dell'engine

L'engine non l'ho toccato. Riporto un difetto, già indicato da Sol in N11.

- `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/keys/AiKeyVerifier.kt:175–182`: `verify(provider)`
  prende il client del servizio, scarica il catalogo e chiama `keys.markVerified(provider, clock())`.
- `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/keys/AiKeyStore.kt:103–106`: `markVerified` segna
  verificata **la chiave che c'è adesso** nello store, non quella con cui il client della verifica è stato creato.

Se la chiave cambia fra la creazione del client e `markVerified`, la chiave nuova risulta verificata con l'esito di
quella vecchia. Nel caricatore delle chiavi non può più succedere, perché la fila tiene ferma la chiave fino alla fine
della verifica. Ma succede con la pagina delle chiavi, se si salva mentre una verifica è in corso.

La correzione è nell'engine: `markVerified(provider, key, at)`, che segna solo se la chiave è ancora quella. Va in una
versione dell'engine.
