# F12.pampai.1a «I dati al sicuro» · critica indipendente (Opus)

Codice guardato: `git diff 3be4f3e..953c704` sul ramo `f12/1a-dati` (worktree `D:\t3-worktrees\pampai\f12-1a`), più
le parti di `main` che servono a capirlo. Ho letto il brief, il brief comune, il report e il piano (PA-14, PA-18, PA-22,
PA-23). Non ho cambiato file, non ho lanciato build né prove: tutti i rilievi vengono dalla lettura del codice. Per
l'open helper di androidx.sqlite 2.6.2 ho guardato il bytecode del jar nella cache di Gradle.

Legenda: **[verificato]** = l'ho visto nel codice riga per riga; **[dedotto]** = ragionamento sul comportamento di
Android, SQLite o Room, che non ho fatto girare.

---

## Gravi

### G1 · Un errore qualsiasi all'apertura sposta da parte un database sano, e l'app riparte vuota

- **Dove:** `core-assistant/.../di/DatabaseModule.kt:102-121` (`openDatabase`, `catch (e: Throwable)` → `moveAside` → `RESET`).
- **Cosa non va [verificato]:** ogni eccezione dell'apertura viene trattata come «database rovinato»: disco pieno
  durante la migrazione (`SQLiteFullException`), un errore di I/O passeggero (`SQLiteDiskIOException`), un
  `OutOfMemoryError` durante una migrazione pesante, un file che per un attimo non si apre. In tutti questi casi i file
  buoni vengono messi da parte (`.broken-<ora>`), si apre un database **vuoto** e l'avviso dice «Non sono riuscita a
  leggere le conversazioni salvate». Il comportamento c'era già prima, ma questa sottofase esiste proprio per questo
  caso, e il brief nomina il disco pieno.
- **Lo scenario:** il telefono di Alessio è quasi pieno e arriva un aggiornamento con una migrazione (dalla .1b in poi ce
  n'è una per sottofase, PA-14). La copia di sicurezza non si fa per lo spazio (avviso `BACKUP_FAILED`), poi la
  migrazione fallisce per lo stesso motivo. Il database viene messo da parte e PampAI riparte vuota. Il giorno dopo lo
  spazio torna, ma nessuno riprova il file originale: le chat restano in `pampai.db.broken-…`. La build vera non è
  `debuggable` e ha `allowBackup="false"`, quindi **non c'è modo di tirarle fuori** senza root e senza una versione nuova
  dell'app che le ripristini. Nessun byte è cancellato, ma per Alessio le chat sono sparite, e l'avviso dà la causa
  sbagliata.
- **[dedotto]:** se la migrazione fallisce davvero col disco pieno dipende da quanto spazio resta (la copia vuole tutto il
  database, la migrazione solo le pagine che cambia). Il caso di `OutOfMemoryError`/I/O non dipende dallo spazio.
- **Cosa proporrei:** spostare da parte solo quando SQLite dice «rovinato» (`SQLiteDatabaseCorruptException`, «file is not
  a database») o quando la migrazione fallisce per un difetto (eccezione della migrazione o della validazione di Room).
  Per gli errori passeggeri (`SQLiteFullException`, `SQLiteDiskIOException`, `SQLiteCantOpenDatabaseException`,
  `OutOfMemoryError`) lasciare i file al loro posto e dare un avviso con la causa vera (per esempio «Spazio quasi finito:
  le conversazioni sono al sicuro, liberane un po' e riapri PampAI»). Si ritenta al prossimo avvio. Aggiungere una prova:
  una migrazione che lancia `SQLiteFullException` non deve spostare niente.

### G2 · Il ritorno indietro: le tabelle si cancellano anche se la copia è fallita, e l'avviso dice il falso

- **Dove:** `DatabaseModule.kt:88-101` e `:134` (`fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)`);
  `DatabaseRecovery.kt:50-52` (testo di `BACKUP_FAILED`); `DatabaseSafety.kt:295-302` (`prune`).
- **Cosa non va [verificato]:**
  1. Se la versione sul disco è **più nuova** e la copia **non riesce** (`BackupResult.Failed`), `openDatabase` registra
     `BACKUP_FAILED` e va avanti: Room cancella tutte le tabelle. Il testo mostrato è «Prima di aggiornare le
     conversazioni salvate non sono riuscita a farne una copia… **Le conversazioni sono al loro posto**»: è falso, sono
     appena state cancellate e non ne esiste nessuna copia.
  2. Se la copia **riesce** (`Done`), nessun avviso: l'app si apre vuota e senza una parola. La copia
     `pampai.db.v<nuova>-backup` è l'unica cosa rimasta, ma `prune` la tratta come tutte le altre e la cancella dopo due
     cambi di versione (tiene le ultime 2 per data). Esempio: v8 (dati veri) → ritorno a 7 (copia v8 buona) → di nuovo 8
     (copia del database 7 vuoto) → 9 (copia dell'8 vuoto): `prune` toglie la copia v8 buona.
- **Lo scenario:** poco probabile sul telefono di Alessio, perché per tornare indietro serve `adb install -d` (il piano
  dice che il ritorno indietro è impossibile). Ma il report presenta la copia «anche per una versione più nuova» proprio
  come la difesa di questo caso, e la difesa ha due buchi: senza copia si cancella lo stesso, con la copia l'utente non
  lo sa e la copia poi ruota via.
- **Cosa proporrei:** quando la versione sul disco è più nuova e la copia non riesce, **non aprire** con Room (niente
  `dropAllTables`). Meglio lasciare l'app senza conversazioni, con un avviso tipo `KEPT_IN_PLACE`, che cancellarle.
  Quando la copia c'è, dare un avviso proprio («Questa versione di PampAI è più vecchia dei tuoi dati: le conversazioni
  sono in una copia»). E una copia fatta prima di un ritorno indietro non si tocca nella rotazione, come la `v3-backup`.
  Aggiungere la prova del giro intero: v8 con righe → app a 7 con la copia che fallisce → le righe ci sono ancora.

---

## Medi

### M1 · Dopo una ripartenza da zero, i passi «una volta» successivi gireranno sul database vuoto e si segneranno fatti

- **Dove:** `core-assistant/.../startup/DataStartup.kt:142-157` (`runSteps`) e `:166-174` (`DatabaseStartupStep`).
- **Cosa non va [verificato]:** `DatabaseStartupStep.run()` fa solo `database.get()`. Non fallisce mai, perché
  `openDatabase` cattura tutto e restituisce un database nuovo e vuoto anche dopo un `RESET` o un `KEPT_IN_PLACE`. Lo
  stato diventa `Ready` e i passi dopo partono.
- **Lo scenario [dedotto, per le sottofasi dopo]:** dalla .3 ci sarà il passo «una volta» che sposta memoria e profilo (è
  il G1 di Opus delle critiche del piano). Se il database è appena ripartito da zero, il passo gira sulle tabelle vuote,
  riesce, e il segno «fatto» va nelle preferenze, **fuori dal database**. Se poi i dati veri si ripristinano da
  `.broken-…` (con una versione correttiva), il passaggio della memoria non girerà mai più su di loro.
- **Cosa proporrei:** il passo del database deve dire com'è andata. Con `RESET` o `KEPT_IN_PLACE`, fallire, o mettere lo
  stato in un `Degraded` che ferma i passi «una volta». Oppure legare i segni «fatto» al database (una tabella dentro il
  database, o una chiave col suo identificativo), così un database diverso rifà i passi.

### M2 · `ensureStarted()` «non lancia mai» non è vero: un'eccezione sbagliata blocca l'avvio per tutto il processo

- **Dove:** `DataStartup.kt:137-157`; i chiamanti in `MainActivity.kt` (`produceState`), `PampaiApplication.kt:44-47` e
  `Reminders.kt` (`BootReceiver`).
- **Cosa non va [verificato]:**
  - `catch (e: CancellationException) { throw e }`: se un passo lancia una `CancellationException` che non viene da una
    cancellazione vera (per esempio un `withTimeout` dentro il passo, che lancia `TimeoutCancellationException`), il
    `Deferred` unico finisce cancellato. Da lì **ogni** `ensureStarted()` del processo lancia `CancellationException`,
    e lo stato resta `Running` per sempre.
  - `marks.isDone`/`markDone` stanno fuori dal `try`: una loro eccezione fa fallire il `Deferred` per sempre.
- **Lo scenario [dedotto]:** oggi l'unico passo vero non usa timeout. Ma quelli in arrivo (D1 in .1b, memoria in .3,
  promemoria in .12) potrebbero usarlo. Le conseguenze: `MainActivity` ha `pampai == null` per sempre, quindi **schermo
  vuoto**; `BootReceiver` non rimette i promemoria, in silenzio; la ricerca programmata non parte. Con un'eccezione
  normale fuori dal `try`, il `launch` di `PampaiApplication` (scope senza gestore) fa cadere l'app a ogni avvio.
- **Cosa proporrei:** rilanciare la `CancellationException` solo se lo scope dell'avvio è davvero cancellato (con
  `ensureActive()`/`isActive`); negli altri casi è un passo fallito. Mettere tutto `runSteps` in un `try` che arrivi
  sempre a `Failed`. Aggiungere una prova: un passo con `withTimeout` che scade dà `Failed`, e la chiamata dopo non
  lancia.

### M3 · Un database che si rovina dopo l'apertura: il file resta, ma nessuno lo sa e nessuno lo sistema

- **Dove:** `DatabaseModule.kt:168-170` (`onCorruption` che scrive solo nel registro).
- **Cosa non va [dedotto, il report lo ammette senza prova]:** prima Android cancellava il file (peggio). Ora il file
  resta, ma la query fallisce e basta: nessun avviso alla UI e nessuna copia. Al prossimo avvio, se la parte rovinata non
  è nell'intestazione né in `room_master_table`, l'apertura **riesce**, quindi niente `moveAside`. L'app resta con le
  query che falliscono (e forse cade, se un `Flow` non cattura l'errore), senza un avviso e senza una strada d'uscita.
- **Cosa proporrei:** in `onCorruption` scrivere un segno su disco (`pampai.db.corrupt`). Al prossimo avvio
  `openDatabase` lo vede, fa una copia controllata a byte, prova `PRAGMA quick_check`, e se serve mette da parte con
  l'avviso. Una prova Robolectric: un database con una pagina di dati rovinata, una query, il segno c'è, il file è intero.

### M4 · La sessione dell'assistente può ancora fare copia e migrazione sul filo principale (difetto residuo del report)

- **Dove:** `app/.../assist/PampaiSession.kt:55` (`entry.runtime()` nel costruttore) e `:80` (`entry.conversations()`).
- **Cosa non va [verificato]:** confermo quello che dice il report. Aggiungo due cose [dedotte]. (a) Non c'è
  un'apertura doppia: il `DoubleCheck` di Dagger mette in fila le due richieste, quindi la sessione **aspetta** quella su
  IO, sul filo principale. Una migrazione lunga diventa un ANR. (b) Se la sessione arriva prima del passo su IO (il
  processo parte e l'utente tiene premuto subito), sono **copia e migrazione** a girare sul filo principale. Un ANR che
  uccide il processo a metà migrazione non perde dati (la migrazione è in una transazione), ma ricomincia a ogni tentativo
  e a ogni giro si rifà la copia intera.
- **Cosa proporrei:** fare in modo che nella .1b, o almeno prima della prima migrazione vera, la sessione mostri «sto
  preparando i dati» finché `DataStartup.state` non è `Ready`, e prenda il runtime solo dopo. Estendere
  `DataStartupWiringTest` a `SessionEntryPoint`.

### M5 · Il caricatore delle chiavi lascia il file con le chiavi in chiaro se l'operazione è sbagliata o non arriva

- **Dove:** `app/src/debug/.../KeysImportReceiver.kt:100-104` (ramo `else`); la prova
  `KeysImportReceiverTest.kt:165-175` fissa proprio questo comportamento («Il file non è stato toccato»).
- **Cosa non va [verificato]:** con `op` sbagliato (`imprt`), mancante (`--es op` dimenticato → `null`) o diverso da
  `import`/`clear`, il file `files/keys-import.json` **resta** sul disco con le chiavi in chiaro. Il brief chiedeva
  «cancella il file sempre, anche se qualcosa va storto». E [dedotto]: il KDoc dice che Android non consegna broadcast a
  un pacchetto «fermo», ma il comando suggerito non usa `--include-stopped-packages`. Dopo un'installazione nuova il
  broadcast si perde in silenzio e il file resta lì finché qualcuno non lo nota.
- **Cosa proporrei:** cancellare il file a **ogni** `onReceive` dell'azione, qualunque sia `op`. Nel KDoc, il broadcast
  con `--include-stopped-packages`, e per l'orchestratore, dopo il broadcast, sempre
  `adb shell run-as dev.pampa.pampai.debug rm -f files/keys-import.json`. Correggere la prova perché il file sparisca
  anche con un `op` sconosciuto.

### M6 · La rotazione «le ultime due» può togliere l'unica copia che serve

- **Dove:** `DatabaseSafety.kt:295-302` (`prune`, solo per data).
- **Cosa non va [verificato]:** le copie servono soprattutto in un caso: una migrazione che **riesce** ma rovina i dati
  (passa la validazione di Room ma perde o sbaglia delle righe, come il passaggio della memoria della .3). In quel caso
  non c'è nessun `.broken-…` e la copia di prima è l'unica fonte. Con PA-14 (una versione di schema per sottofase), due
  aggiornamenti dopo la copia buona non c'è più. Anche un ciclo `KEPT_IN_PLACE` fa una copia nuova (`.v7-backup.<ora>`)
  **a ogni avvio**, e sposta avanti la rotazione.
- **Lo scenario [dedotto]:** Alessio si accorge una settimana dopo che i ricordi sono sbagliati; nel frattempo sono
  arrivati due aggiornamenti con schema nuovo; la copia v7 è già stata cancellata.
- **Cosa proporrei:** tenere le ultime due **versioni diverse** (non due copie della stessa versione), più un'età minima
  (per esempio niente si cancella prima di 30 giorni) o un tetto in byte. La v7 di partenza (quella di prima della 4.0)
  andrebbe tenuta come la `v3-backup`.

---

## Piccoli

- **P1 · `moveAside` sposta prima il database, poi il WAL** (`DatabaseSafety.kt:156-173`, ordine di `SQLITE_SUFFIXES`)
  [verificato l'ordine, dedotto l'effetto]. Se il processo muore fra le due rinomine, resta un `pampai.db-wal` orfano
  accanto al posto dove Room creerà il database nuovo. SQLite può rileggere quel WAL sul database nuovo e mescolare
  pagine vecchie e nuove, e i dati solo nel WAL non sono più accanto al loro `.broken`. La finestra è minima.
  `promote` fa già il contrario (prima i file accanto, il database per ultimo): fare lo stesso in `moveAside`, e
  all'avvio togliere da parte un `-wal`/`-shm` orfano senza database.
- **P2 · Il `catch` del giro di copia copre anche `prune`** (`DatabaseSafety.kt:126-142`) [verificato]. Se `prune`
  lanciasse dopo `promote`, il `catch` cancellerebbe con `deleteAll(target)` la copia **appena controllata e già col suo
  nome**. Oggi è improbabile (`File.delete` non lancia), ma la struttura è fragile: `prune` va messa fuori dal `try`.
- **P3 · I resti di un processo ucciso** [verificato]. `removeLeftovers` non riconosce `.tmp-journal`. Una promozione
  interrotta lascia `pampai.db.vN-backup-wal`/`-shm` senza il database, e né `removeLeftovers` né `prune` li toglieranno.
  Una copia via `moveAside` interrotta lascia un `.broken-…` a metà per sempre. Non si perde niente, si accumulano file.
- **P4 · Il controllo della copia conta solo le righe** quando l'originale si apre (`verifyBackup`, `:258-266`)
  [verificato]. Visto che a quel punto nessuno ha il database aperto, il confronto a byte (`sameBytes`, già scritto) è
  più forte e costa poco: si può farlo **prima** di aprire la copia, e tenere il conteggio come seconda prova.
- **P5 · La versione dall'intestazione può essere vecchia** (`readHeaderVersion`, `:244-252`) [dedotto]. Se l'apertura
  in sola lettura fallisce e l'ultima migrazione sta ancora nel WAL, l'intestazione dà la versione di prima. In un ritorno
  indietro questo vuol dire niente copia prima del `dropAllTables`. È raro: basterebbe considerare «da copiare» anche il
  caso in cui SQLite non apre il file e c'è un `-wal` non vuoto.
- **P6 · La prova rossa di `moveAside` in `DatabaseDefectsTest` diventa verde per un altro motivo**
  (`DatabaseDefectsTest.kt:71-88`) [verificato]. Sul codice nuovo la cartella che occupa `broken-1000` fa scegliere a
  `freeName` il nome `broken-1000-0`, e la rinomina **riesce**: la prova non passa più dal ramo «né rinominato né
  copiato». Quel ramo è provato comunque in `DatabaseBackupTest` con le operazioni finte, ma «rossa prima, verde dopo»
  qui non dimostra la correzione che porta nel nome.
- **P7 · `DataStartupWiringTest` guarda solo `PampaiApplication` e `MainActivity`** [verificato]. `ReminderReceiver`,
  `BootReceiver`, `AssistantForegroundService` e `SessionEntryPoint` restano fuori, e l'elenco dei tipi «senza
  database» è una dichiarazione a mano (per esempio non si accorgerebbe se `RemoteCatalogs` → `RegistryHolder` un domani
  volesse un DAO). Oggi le dipendenze che ho controllato (`RemoteCatalogs`, `RegistryHolder`, `ModelsMaintenance`,
  `PermissionGate`) non toccano il database.
- **P8 · Migrazioni dentro un ricevitore** [dedotto]. Dopo un aggiornamento la prima porta è spesso `BootReceiver`
  (`MY_PACKAGE_REPLACED`), con `goAsync()` e un limite di tempo (circa 60 s in background, 10 s in primo piano per le
  sveglie). Oggi basta e avanza; con il passaggio della memoria della .3 su molti dati, conviene misurarlo o spostare il
  lavoro lungo in un worker.
- **P9 · Schermo vuoto durante la migrazione** (`MainActivity.kt`, `produceState`) [verificato]: il report lo dice.
  Senza un segno di attesa, una migrazione lunga sembra un'app bloccata, e la tentazione è di forzarne la chiusura.
  Basta un «Sto preparando le conversazioni…» quando `state` è `Running` da più di un secondo.
- **P10 · Le chiavi nella variante `prova`** [verificato]. PA-18 dice «un caricamento solo della variante di prova», il
  brief (e il codice) lo mettono solo in `debug`, e la `prova` non è `debuggable` (niente `run-as`). La strada che resta
  per le prove sul tablet: installare la `debug`, caricare le chiavi, installare la `prova` sopra (stesso pacchetto,
  stessa firma, stesso `versionCode`, quindi `adb install -r` tiene i dati). Va scritta nel brief della .17, se no
  qualcuno aggiungerà il caricatore alla `prova`.

---

## Le richieste del compito, una per una

- **R8 e la `prova`:** nessun difetto trovato. La release era già ridotta da R8 con le stesse regole, la `prova` è
  `initWith release` e le classi nuove (`DataStartup`, il `Set` dei passi) sono codice generato da Dagger, senza
  riflessione. Il caricatore delle chiavi e i guasti stanno solo in `src/debug`. `TEST_VARIANT` è giusto nelle tre
  build. Con `minSdk 29` l'icona adattiva basta.
- **Firma:** `prova` eredita la firma della release, la `debug` usa già la chiave vera: le due si installano una sopra
  l'altra (vedi P10). Il pacchetto `.debug` resta separato da quello vero di Alessio.
- **Il ripiego di androidx.sqlite che cancella:** ho controllato il bytecode di `FrameworkSQLiteOpenHelper$OpenHelper.
  innerGetDatabase` (2.6.2): `context.deleteDatabase` si raggiunge solo se `allowDataLossOnRecovery` è vero, anche per un
  errore SQLite in `onOpen`. Il report ha ragione.
- **Nessuno cancella il database altrove:** nel codice dell'app, dei moduli e dell'engine non ci sono altre chiamate a
  `deleteDatabase` né a `getDatabasePath` fuori dai tre file del database.
- **Un processo solo:** nel manifest non c'è `android:process`, quindi le corse fra processi non ci sono. Due avvii nello
  stesso processo li ferma il `Deferred` unico; due richieste del database le mette in fila il `DoubleCheck` di Dagger.
  Non ho trovato un ciclo che porti a un deadlock.
- **I file toccati fuori dalla lista:** il motivo regge per tutti. `MainActivity` iniettava `AssistantRuntime`, che apre
  il database. In `ChatRoute` il banner ha bisogno dei tre testi. Le due prove di research seguono il costruttore nuovo
  di `ResearchWorker`.
- **Le chiavi finte delle prove** (`chiave-di-prova-groq` …) non hanno la forma di una chiave vera, e la prova guarda i
  registri di tutti i tag, eccezioni comprese.

## Cosa va bene

- La **scoperta del terzo difetto** è la cosa più preziosa della sottofase. La lettura della versione col
  `DefaultDatabaseErrorHandler` e l'`onCorruption` di serie cancellavano un database rovinato **prima** di qualunque
  difesa, a ogni avvio, già sul codice di prima (`3be4f3e:DatabaseModule.kt:112`). La correzione è piccola e giusta, e
  ha le sue prove.
- `moveAside` adesso mantiene la promessa nel caso che conta: gli originali si cancellano solo dopo che **tutte** le
  copie hanno gli stessi byte, e un fallimento a metà rimette tutto com'era senza cancellare una copia se l'originale non
  c'è.
- La copia si scrive con un nome temporaneo, si controlla con il WAL compreso, prende il nome vero solo se è buona
  (prima i file accanto, il database per ultimo), e non sovrascrive mai una copia già fatta. Il `-journal` incluso è una
  buona aggiunta.
- `DataStartup` è semplice e corretto per quello che fa oggi: un `Deferred` pigro in uno scope suo, chi chiama può essere
  cancellato senza fermare il giro, i passi in ordine, i segni scritti con `commit`.
- Le operazioni sui file come parametro (`DatabaseFiles`) rendono provabili il disco pieno, la rinomina che fallisce e la
  copia rovinata, su SQLite vero e con un database v7 in WAL.
- Il report è onesto sui limiti (niente dispositivo, la sessione sul filo principale, la corruzione durante le query).
