# F12.pampai.1a «I dati al sicuro» · Seconda verifica indipendente

Ho verificato il secondo giro di correzioni (`910cc27..4bf90a1`) nel worktree `D:\t3-worktrees\pampai\f12-1a` (ramo `f12/1a-dati`), in sola lettura: nessuna modifica al codice, nessuna build, nessun dispositivo o rete.

In tutto il rapporto distinguo:
- **Verificato nel codice**: letto direttamente nei sorgenti o nei manifest del worktree.
- **Dedotto**: effetto previsto a runtime nello scenario descritto, senza esecuzione di codice in questa verifica.
- **Archivio**: esiti salvati su disco da giri precedenti (XML di prova e APK in `D:\pampai-build\f12-1a`).

---

## Quadro dei punti 1–4

| Punto | Esito | Evidenza (`file:riga`, verificato nel codice) |
|---|---|---|
| **1. La regola nuova è rispettata ovunque?** | **A metà** (una violazione prima di Room) | Spariti `moveAside`, `.moving`, riprese, `.orphan-` e `setAside`. Nessun `deleteDatabase` né `fallbackToDestructiveMigration*` nei moduli `core-assistant`, `app` e `feature-assistant`. Tutte le cancellazioni e rinomine toccano solo file nostri (temporanei, copie controllate registrate, segni e file di stato). **Eccezione:** `takeSnapshot` apre l'originale in `OPEN_READWRITE | ENABLE_WRITE_AHEAD_LOGGING` e fa `PRAGMA wal_checkpoint(TRUNCATE)` dopo la sola lettura di `user_version`, senza verificare prima che database e `-wal` siano sani (**D2**). `DatabaseSafety.kt:329-337`, `DatabaseSafety.kt:478-493`, `DatabaseSafety.kt:709-760`, `DatabaseModule.kt:130-209`. |
| **2. N1–N12 e punti del brief** | **A metà** (8 chiusi, 3 a metà, 1 con difetto nuovo) | Chiusi: N1, N2, N5, N6, N7 (con nota minore D8), N9 (con nota minore D8), N10 (con nota minore D5), N12. A metà: N3 (`OPEN_FAILED`, `afterHotJournal` e `quick_check` vuoto → **D3**), N8 (`takeSnapshot` → **D2**), N11 (`Mutex` tenuto per 20 s di rete → **D4**). N4 chiuso su stato e segni, ma aperto dalla corsa di `FreshStart.confirm` (**D1**). Tabella completa sotto. |
| **3. Flusso «Ricomincia con un archivio nuovo»** | **A metà** (grave corsa di concorrenza) | Parte solo dopo il sì esplicito nel dialogo (`StartupPage.kt:97-122`, `MainActivity.kt:144-150`). Il nuovo nome è scritto prima di creare il file con `writeAtomically` (temporaneo esclusivo + `fd.sync()` + `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`, senza `fsync` della cartella padre) (`DatabaseArchive.kt:77-89`, `DatabaseSafety.kt:210-224`). I segni dei passi «una volta» ripartono grazie alla chiave `<archivio>/<passo>` (`DataStartup.kt:238-242`). **Difetti:** `FreshStart.confirm` non si coordina con il `Mutex` di `DataStartup` né blocca doppi tocchi, permettendo uno split-brain fra il singleton Room in RAM e `pampai-archivio.txt` (**D1**); se il processo muore fra `startFreshArchive` e `recovery.dismiss()` resta il banner `CORRUPTION_SEEN` dell'archivio vecchio (**D5**); su `pampai-archivio.txt` illeggibile si perde la lista `da-parte` (**D6**). |
| **4. Registro delle copie e rotazione** | **Chiuso** (con una piccola mancanza di validazione) | `CopyRegistry` (`<archivio>.copie`) scritto in modo atomico (`DatabaseSafety.kt:252-284`). `pruneCopies` conta e cancella solo le voci `verified = true` presenti nel registro; protegge `v3`, `v7` (`LAST_VERSION_BEFORE_4_0`), le ultime due versioni diverse verificate e tutte le copie più giovani di 30 giorni (`KEEP_COPIES_MILLIS`) (`DatabaseSafety.kt:745-760`). `reusableCopy` riusa solo una copia controllata del registro ricontrollando SHA-256 sul file e assenza di laterali con dati (`DatabaseSafety.kt:532-540`). Un registro illeggibile ferma rotazione e riuso senza riscriversi (`DatabaseSafety.kt:266-269, 277, 533, 747`). Nota minore: `CopyRegistry.read()` non valida `parts[3]` né `parts[0]` (**D8**). |

---

## Censimento completo delle operazioni su file del database (punto 1)

Verificato nel codice cercando in `core-assistant/src/main`, `app/src/main`, `app/src/debug` e `feature-assistant/src/main` ogni uso di `SQLiteDatabase`, `Room.databaseBuilder`, `getDatabasePath`, `deleteDatabase`, `renameTo`, `Files.move`, `Files.delete`, `FileOutputStream`, `RandomAccessFile`, `.delete(`, `writeAtomically`, `openDatabase`, `openReadOnly` e `fallbackToDestructive*`.

| Punto nel codice | Cosa fa | Esito rispetto alla regola nuova |
|---|---|---|
| `DatabaseSafety.kt:669-670` (`openReadOnly`) | `SQLiteDatabase.openDatabase(..., OPEN_READONLY \| NO_LOCALIZED_COLLATORS, KeepFileOnCorruption)` usato in `backupBeforeMigration` (riga 330), `takeSnapshot` senza WAL (riga 479), `verifyCopy` (riga 514), `checkMarkedCorruption` (riga 620), `readFacts` (riga 645), `readVersion` (riga 661). | **Ammesso.** Non scrive né cancella l'originale; al più SQLite crea `-shm` (e un `-wal` vuoto) in modalità WAL senza alterare i byte con dati. |
| `DatabaseSafety.kt:379-392` (`onTrialCopy`) | Copia `source` + laterali in `exclusiveTemp` (`*.prova.<n>.tmp`), apre la copia in `OPEN_READWRITE \| NO_LOCALIZED_COLLATORS` con `KeepFileOnCorruption`, legge e cancella la sola copia nel `finally`. Chiamato da `afterHotJournal` (su `raw`) e `checkMarkedCorruption` (su `file`). | **Ammesso.** Non apre mai l'originale in scrittura. |
| `DatabaseSafety.kt:478-493` (`takeSnapshot`) | Quando `0 < version < targetVersion` e `-wal` ha lunghezza > 0, apre l'originale con `OPEN_READWRITE \| NO_LOCALIZED_COLLATORS \| ENABLE_WRITE_AHEAD_LOGGING` e fa `PRAGMA wal_checkpoint(TRUNCATE)`. | **Viola la precondizione «solo con file sano» (D2).** Prima di questo passo è stato letto solo `user_version` (pagina 1): né `quick_check`, né `PRAGMA journal_mode`, né l'intestazione del `-wal` sono stati controllati, e non esiste ancora alcuna copia grezza. |
| `DatabaseModule.kt:171-183, 199-209, 237-278` (Room + `KeepCorruptOpenHelperFactory`) | Apre l'archivio scelto in `writableDatabase`, senza `fallbackToDestructiveMigration*`, con `onCorruption` sostituito per non cancellare mai il file (lascia `<nome>.corrupt` solo dopo `opened = true`). | **Ammesso** come apertura normale. Nota (dedotta): se Room apre il file in scrittura e poi fallisce in validazione schema o migrazione, `database.close()` (`DatabaseModule.kt:175`) chiude l'ultima connessione scrivibile e SQLite può eseguire il checkpoint implicito del WAL (conservando i dati confermati, ma cambiando i byte del gruppo). |
| `DatabaseSafety.kt:430-457` (`copyBeforeMigration`), `561-587` (`rawCopy`), `763-770` (`deleteGroup`/`deleteSides`) | Copia in `exclusiveTemp`, controlla, rinomina su nome libero (`freeName`) e cancella solo il temporaneo o i laterali vuoti del temporaneo. | **Ammesso.** Nessuna rinomina o cancellazione tocca mai i file dell'archivio. |
| `DatabaseSafety.kt:709-732` (`removeLeftovers`, `removeDirectoryLeftovers`) | Cancella temporanei `*.tmp*` delle copie/prove/stati e laterali orfani di copie (`$name.v...-backup/grezza...-wal/-shm/-journal` senza file principale). Salta sempre `$name.v3-backup*`. | **Ammesso.** Le regex richiedono un punto letterale dopo il nome dell'archivio (`$escaped\.`), quindi non possono mai combaciare con `pampai.db`, `pampai.db-wal`, `pampai.db-shm`, `pampai.db-journal` né con altri `pampai-<n>.db`. |
| `DatabaseSafety.kt:745-760` (`pruneCopies`) | Cancella solo file elencati in `<nome>.copie` con `verified = true`, fuori da v3, v7, ultime 2 versioni e ultimi 30 giorni. | **Ammesso** (con nota minore **D8**: `CopyRegistry.read()` non valida che `parts[0]` sia un nome di copia dentro `dir`). |
| `DatabaseSafety.kt:169` (`DatabaseLock`), `210-224` (`writeAtomically`), `DatabaseModule.kt:143`, `DatabaseRecovery.kt:175, 237`, `DatabaseArchive.kt:88` | Toccano solo `pampai.db.lock`, file di stato (`pampai-archivio.txt`, `.copie`, `pampai-passi.txt`, `promemoria-in-sospeso.txt`) e segni/avvisi (`.corrupt`, `.recovered`, `.storia`, `.storia-vista`). | **Ammesso.** Nessun file dell'archivio. |
| `KeysImportReceiver.kt:280-289`, `ConversationsRepository.kt:391, 702, 729, 752, 774`, `DualSttEngine.kt:260`, `AttachmentFiles.kt:20` | File di importazione chiavi (`files/keys-import.json`), allegati delle chat, audio temporanei. | **Ammesso.** Fuori dalla cartella dei database. |

---

## Verifica di N1–N12 e dei punti del brief `F1a-correzioni-2.md`

| Sigla | Esito | Verifica nel codice |
|---|---|---|
| **N1** · Segno `.moving` che cancella l'archivio | **Chiuso** | `moveAside`, `.moving` e la ripresa non esistono più (`DatabaseSafety.kt`, `DatabaseModule.kt`). Un file rovinato resta al suo posto. |
| **N2** · Copia interrotta che sostituisce l'originale | **Chiuso** | Tolto `putBack`; le copie usano `exclusiveTemp` e `freeName` su nomi nuovi (`DatabaseSafety.kt:231-238, 442-443, 575-580`). |
| **N3** · Controllo non disponibile scambiato per danno | **A metà** | `checkMarkedCorruption` distingue `Healthy`, `Damaged`, `Unavailable` e lavora in sola lettura o su copia di prova (`DatabaseSafety.kt:615-630`). Ma: `lines.isEmpty()` va ancora in `Damaged` (`DatabaseSafety.kt:621`), `OPEN_FAILED` offre «Ricomincia» anche su I/O/OOM (`DatabaseRecovery.kt:114`, `DatabaseSafety.kt:347`, `DatabaseModule.kt:193`), e `afterHotJournal` non distingue `DISK_FULL`/`BUSY` su `onTrialCopy` (`DatabaseSafety.kt:369`) → **D3**. |
| **N4** · Passi «una volta» legati a un avviso | **A metà** (aperto da D1) | Stato separato in `pampai-archivio.txt` (`DatabaseArchive.kt:30-63`), chiavi `<archivio>/<passo>` (`DataStartup.kt:238-242`), `dismissHistory()` scrive solo `.storia-vista` (`DatabaseRecovery.kt:181-191`). Ma la corsa in `FreshStart.confirm` può disallineare stato su disco e singleton Room in RAM → **D1**. |
| **N5** · Lucchetto bloccante o saltato | **Chiuso** | `DatabaseLock.withLock` usa `synchronized` + `tryLock` per 5 s (trattando `OverlappingFileLockException` come occupato) e ferma con `BUSY`/`DISK_FULL` se non lo ottiene; mai un giro senza lucchetto (`DatabaseSafety.kt:163-200`). Verificato nei manifest: nessun `android:process`, l'app ha un solo processo. |
| **N6** · Segno fallito letto come fatto in RAM | **Chiuso** | `FileDataStartupMarks` scrive in `files/pampai-passi.txt` con `writeAtomically` e aggiorna `done` in memoria solo dopo scrittura riuscita (`DataStartup.kt:110-148`). File illeggibile fa fallire il giro (`DataStartup.kt:127-131`). Raccomandazione per la .3 presente nel report (`F1a-correzioni-2-report.md:394-406`). |
| **N7** · Riuso e rotazione dal solo nome | **Chiuso** (nota D8) | `CopyRegistry`, `pruneCopies` e `reusableCopy` usano solo copie controllate registrate e ricontrollano SHA-256 sul file (`DatabaseSafety.kt:252-284, 532-540, 745-760`). Piccola lacuna di validazione in lettura → **D8**. |
| **N8** · Precontrollo e avviso troppo ottimisti | **A metà** | Risolti `MIGRATION_FAILED` vs `MIGRATION_FAILED_NO_COPY` (`DatabaseModule.kt:168, 178`), versione ignota con WAL pieno → copia grezza e `Stop` (`DatabaseSafety.kt:342-353`), giornale caldo su copia di prova (`DatabaseSafety.kt:359-392`). Resta `takeSnapshot` che fa checkpoint senza controllo di integrità → **D2**. |
| **N9** · Rinvio promemoria perso senza dati | **Chiuso** (nota D8) | `PendingReminders` (`files/promemoria-in-sospeso.txt`, atomico, dedup per `(id, action)`) salvato su `ACTION_SNOOZE` senza dati, su `snooze` di ricorrenti e mantenuto su `ACTION_SNOOZED_FIRE` senza dati; `rescheduleAll` rimette i rinvii (anche di una tantum già disabilitati) e toglie solo quelli cancellati (`PendingReminders.kt:21-73`, `Reminders.kt:132-174, 284-321`). Note minori: errori di `AlarmManager` ancora assorbiti (`Reminders.kt:193, 207`) e file non legato all'archivio → **D8**. |
| **N10** · Avviso di corruzione invisibile | **Chiuso** (nota D5) | `DatabaseRecovery.notice` e `history` separati (`DatabaseRecovery.kt:157-170, 212-227`); `DataNotices` alla radice in `MainActivity.kt:132`; `survivingDatabaseErrors` (`DatabaseFlows.kt:15-19`) applicato ai flussi Room di chat, cronologia, memoria, promemoria, uso e sessione (`ChatViewModel.kt:279`, `HistoryViewModel.kt:33`, `MemoryViewModel.kt:31,36`, `UsageViewModel.kt:82`, `SessionController.kt:93,97`), mentre `ProfileViewModel.kt:56-86` catturava già gli errori. Resta il caso minore di morte durante `FreshStart` → **D5**. |
| **N11** · Caricatore chiavi lento e non serializzato | **A metà** | Tolto `DataStartup` da `KeysImportEntryPoint` (`KeysImportReceiver.kt:330-335`) e verificato che `AiKeyStore`, `AiKeyVerifier`, `ProviderFactory` e `FaultInjector` non dipendono da `PampaiDatabase` (`AssistantModule.kt:40-86`). `Mutex` serializza `import` e `clear`, **ma** bloccare il `Mutex` durante `verifyAll` (fino a 20 s) blocca `finish()` ed `erase()` di un secondo broadcast → **D4**. |
| **N12** · Pulizia dei resti saltata | **Chiuso** | `removeLeftovers` e `removeDirectoryLeftovers` girano al passo 2 di `openLocked`, sotto `DatabaseLock`, prima di ogni uscita anticipata, proteggendo `v3-backup` (`DatabaseModule.kt:130-136`, `DatabaseSafety.kt:709-732`). |

---

## Difetti nuovi o aperti

### D1 · Grave · Corsa fra «Ricomincia con un archivio nuovo» e `DataStartup`: split-brain e app vuota al riavvio

- **Verificato nel codice.**
  - `FreshStart.kt:44-59`: `confirm` controlla `if (startup.state.value !is DataStartupState.Failed)` (riga 46) fuori da qualsiasi lock condiviso con `DataStartup`. Poi chiama `startFreshArchive(dir(), reason, now())` (riga 48), che prende solo `DatabaseLock` (`DatabaseArchive.kt:77`), e infine `startup.ensureStarted()` (riga 57).
  - `DataStartup.kt:191, 207-215`: `DataStartup` serializza le proprie esecuzioni con un `private val gate = Mutex()`, che `FreshStart` non vede e non acquisisce.
  - `DatabaseModule.kt:56-58`: `provideDatabase` è un `@Singleton` Hilt: la prima apertura riuscita fissa l'istanza di `PampaiDatabase` (e il suo nome di file) per l'intera durata del processo.
  - `StartupPage.kt:99, 115-118` e `MainActivity.kt:144-150`: confermare nel dialogo chiude subito il dialogo (`asking = false`) ma non disabilita «Ricomincia con un archivio nuovo», mentre lo stato di `DataStartup` resta `Failed` fino a riga 57 di `FreshStart.kt`.
- **Scenario concreto (dedotto).**
  - *Caso A (con un worker o la sessione):* l'avvio fallisce per un errore che offre «Ricomincia» (es. `OPEN_FAILED`). Alessio conferma «Ricomincia» e `confirm` supera riga 46. Prima che `confirm` prenda `DatabaseLock`, `ReminderRescheduleWorker`, `ResearchWorker`, `PampaiSession.onShow` o un tocco su «Riprova» chiama `dataStartup.ensureStarted()`, ottiene `DatabaseLock`, apre **`pampai.db`** (che stavolta riesce) e lo fissa nel `@Singleton` Hilt. Rilasciato il lucchetto, `confirm` esegue `startFreshArchive` scrivendo `in-uso=pampai-2.db` in `pampai-archivio.txt`, poi chiama `ensureStarted()` che torna subito `Ready` (sul singleton già aperto su `pampai.db`). Per tutta la sessione Alessio scrive in `pampai.db`; al riavvio successivo PampAI apre **`pampai-2.db` vuota** e tutto ciò che ha scritto sembra sparito (e non c'è UI per tornare indietro).
  - *Caso B (doppio tocco su «Ricomincia»):* la prima `confirm` scrive `pampai-2.db` e lancia `ensureStarted()` (che apre `pampai-2.db` nel singleton Hilt); la seconda `confirm` (già oltre riga 46) prende poi `DatabaseLock` e scrive `in-uso=pampai-3.db`, `da-parte=pampai-2.db`. In RAM l'app scrive su `pampai-2.db`, su disco lo stato punta a `pampai-3.db`: al riavvio PampAI riparte vuota su `pampai-3.db`.
- **Proposta.** Mettere il cambio d'archivio dentro un metodo di `DataStartup` protetto da `gate.withLock`: dentro il `Mutex`, verificare che l'ultimo giro sia terminato in `Failed` con `freshStart == true` e `step == "database"`, portare subito `stateFlow` a `Running`, eseguire `startFreshArchive`, aggiornare `recovery` e avviare il nuovo `runSteps()` prima di rilasciare `gate`. Nella UI disabilitare i pulsanti durante il cambio. Aggiungere prove di concorrenza (`confirm` contro `ensureStarted` e doppio `confirm`).

### D2 · Grave · `takeSnapshot` apre l'originale in scrittura e fa `wal_checkpoint(TRUNCATE)` senza verificare prima che il database e il `-wal` siano sani

- **Verificato nel codice.**
  - `DatabaseSafety.kt:329-337`: prima di chiamare `copyBeforeMigration`, l'unico controllo sull'originale è `openReadOnly(file).use { it.version }` (riga 330), che legge solo `user_version` (pagina 1).
  - `DatabaseSafety.kt:478-493`: se `File(file.path + "-wal").length() > 0L`, `takeSnapshot` apre `file` con `OPEN_READWRITE | NO_LOCALIZED_COLLATORS | ENABLE_WRITE_AHEAD_LOGGING` ed esegue `PRAGMA wal_checkpoint(TRUNCATE)` prima che esista alcuna copia (né controllata né grezza).
- **Scenario concreto (dedotto, coerente col comportamento SQLite descritto in `F1a-correzioni-2-report.md:127-129`).**
  - *Sottocaso 1 (WAL con intestazione rovinata o DB in modalità giornale con `-wal` rimasto accanto, durante un passaggio di versione come v6→v7 o il futuro v7→v8):* `openReadOnly(file).use { it.version }` riesce leggendo la versione da pagina 1 (SQLite ignora un `-wal` con intestazione non riconosciuta). `takeSnapshot` apre in `OPEN_READWRITE | ENABLE_WRITE_AHEAD_LOGGING`, fa `wal_checkpoint(TRUNCATE)` e chiude: SQLite **tronca/cancella il `-wal` con tutti i suoi byte** prima che sia mai stata fatta una copia grezza.
  - *Sottocaso 2 (pagina interna B-tree rovinata + `-wal` pieno durante un passaggio di versione):* `openReadOnly` legge pagina 1 senza accorgersi del danno; `takeSnapshot` consolida il `-wal` nel file già rovinato e svuota `-wal`. Solo dopo, `verifyCopy` fallisce `quick_check` e ripiega su `rawCopy`, quando i byte originali di `file` e `-wal` sono ormai stati modificati.
  - Nota: oggi lo schema è fermo alla v7, quindi questo ramo non scatta per chi è già alla v7, ma scatta subito per chi aggiorna da v1–v6 alla v7 e scatterà per tutti al passaggio v7→v8 della sottofase .3.
- **Proposta.** Prima di aprire in `OPEN_READWRITE` in `takeSnapshot`, verificare in sola lettura che `PRAGMA journal_mode` sia `"wal"`, che i primi 4 byte del `-wal` abbiano la firma WAL di SQLite (`0x377f0682` o `0x377f0683`) e che `PRAGMA quick_check` restituisca `["ok"]`. Se uno di questi controlli non passa, non aprire in scrittura: fare subito una copia grezza (e fermarsi con `CORRUPT`/`ORPHAN_SIDES` se `quick_check` rileva danno o il `-wal` non torna). Aggiungere una prova con v6 + `-wal` dall'intestazione rovinata e una con v6 + pagina interna rovinata + `-wal` pieno.

### D3 · Medio · Errori passeggeri (`OPEN_FAILED`, `DISK_FULL`/`BUSY` in `afterHotJournal`, `quick_check` senza risposta) offrono «Ricomincia con un archivio nuovo»

- **Verificato nel codice.**
  - `DatabaseRecovery.kt:114`: `DatabaseProblem.OPEN_FAILED` ha `freshStartOffered = true`, pur dicendo nel testo solo «riprova».
  - `DatabaseSafety.kt:347`: in `stopUnreadable`, qualsiasi errore di `openReadOnly` non classificato come `CORRUPT`/`BUSY`/`DISK_FULL` (es. `SQLiteDiskIOException` passeggero o `SQLiteCantOpenDatabaseException`) diventa `OPEN_FAILED`.
  - `DatabaseSafety.kt:363, 369`: in `afterHotJournal`, il secondo `catch` (`onTrialCopy`, riga 369) controlla solo `isCorruption(e)` e trasforma anche `DISK_FULL` o `BUSY` in `OPEN_FAILED` (`freshStartOffered = true`); il primo `catch` (riga 363) non controlla `isBusy(e)`.
  - `DatabaseModule.kt:193, 195`: in `classify`, `OutOfMemoryError` ed errori di I/O generici diventano `OPEN_FAILED` (`freshStartOffered = true`).
  - `DatabaseSafety.kt:621`: in `checkMarkedCorruption`, se `PRAGMA quick_check` torna lista vuota (`"nessuna risposta"`), restituisce `CorruptionCheck.Damaged` (`CORRUPT`, `freshStartOffered = true`) invece di `Unavailable(CHECK_UNAVAILABLE)`, contro il punto 2 del brief (`F1a-correzioni-2.md:27-29`).
- **Scenario concreto (dedotto).** A fronte di un errore temporaneo (disco pieno durante la copia di prova di un giornale caldo, I/O momentaneo, poca RAM), PampAI offre «Ricomincia con un archivio nuovo». Il file vecchio resta intatto su disco, ma oggi non esiste alcuna UI per riaprirlo (`F1a-correzioni-2-report.md:410`): se Alessio conferma, resta su un archivio vuoto per un guasto che sarebbe passato riprovando.
- **Proposta.** In `afterHotJournal` gestire `isDiskFull` e `isBusy` in entrambi i `catch`; in `checkMarkedCorruption` trattare `lines.isEmpty()` come `CorruptionCheck.Unavailable(DatabaseProblem.CHECK_UNAVAILABLE, ...)`; impostare `freshStartOffered = false` su `OPEN_FAILED` (o separare un eventuale errore permanente di schema da I/O/OOM).

### D4 · Medio · `KeysImportReceiver.process` tiene il `Mutex` durante 20 s di verifica di rete: un secondo broadcast rischia ANR e lascia il file in chiaro più a lungo

- **Verificato nel codice.**
  - `KeysImportReceiver.kt:87, 99, 137-146`: `onReceive` chiama `goAsync()`, ma `process` esegue `work(...)`, `finish()` e `verifyAll(..., timeoutMillis = 20_000L)` tutti dentro lo stesso `queue.withLock`.
  - `KeysImportReceiver.kt:162-169`: la cancellazione del file in chiaro `files/keys-import.json` (`erase`) è dentro `work(...)`, quindi attende anch'essa il `Mutex`.
- **Scenario concreto (dedotto).** Parte `op=import`: salva le chiavi, chiude il suo `PendingResult` e avvia `verifyAll`, tenendo bloccato `queue` fino a 20 secondi se un servizio non risponde. Se intanto arriva un secondo broadcast (`op=clear`, o un nuovo `op=import` con un nuovo `keys-import.json`), questo resta fermo su `queue.withLock`: non cancella il file in chiaro e non chiama `pending.finish()` entro i ~10 secondi concessi da Android ai `BroadcastReceiver` (ANR / timeout del broadcast). Il ricevitore vive solo in `src/debug`, quindi non tocca i dati reali in `prova`/release, ma riguarda il punto 9 (N11).
- **Proposta.** Non tenere il `Mutex` durante l'attesa di rete: leggere/cancellare il file e salvare/svuotare lo store sotto `Mutex` (pochi millisecondi), chiudere `finish()`, e lanciare `verifyAll` fuori dal `Mutex` su un `Job` cancellabile/tracciato (cancellando la verifica precedente prima di ogni nuova scrittura, così nessuna verifica vecchia può completare dopo un `clear`/`import` successivo).

### D5 · Piccolo · Morte del processo durante `FreshStart`: il vecchio avviso `CORRUPTION_SEEN` resta visibile sul nuovo archivio sano

- **Verificato nel codice.**
  - `DatabaseRecovery.kt:153, 252-253`: `problemFile` è sempre `pampai.db.recovered`, senza il nome dell'archivio.
  - `FreshStart.kt:48-56`: `startFreshArchive` scrive `pampai-archivio.txt` prima di `recovery.dismiss()` (riga 55).
  - `DatabaseModule.kt:139-145`: al riavvio su `pampai-2.db`, manca `pampai-2.db.corrupt`, quindi `checkMarkedCorruption` torna `None` e non pulisce `CORRUPTION_SEEN`.
- **Scenario concreto (dedotto).** Se il processo muore tra `startFreshArchive` e `recovery.dismiss()`, al riavvio sull'archivio nuovo e sano compare comunque la card rossa urgente «Ho trovato un problema nei dati: chiudi e riapri PampAI», che non scompare chiudendo e riaprendo l'app. Nessun rischio per i byte.
- **Proposta.** Annotare il nome dell'archivio nell'avviso `problemFile` (o ignorare in `DatabaseRecovery` i problemi di un archivio diverso da `inUse`).

### D6 · Piccolo · «Ricomincia» da stato `ARCHIVE_STATE` azzera la storia `da-parte`

- **Verificato nel codice.** `DatabaseArchive.kt:78, 87`: se `readArchiveState(dir)` lancia, `current` è `null` e `previous` diventa `emptyList()`. Il nuovo `pampai-archivio.txt` viene scritto senza righe `da-parte`, e `DatabaseRecovery.readHistory()` (`DatabaseRecovery.kt:246`) non mostra alcuna card «Archivio nuovo».
- **Scenario concreto (dedotto).** I file degli archivi precedenti restano salvi sul disco (`DatabaseArchive.kt:83` salta tutti i nomi già esistenti), ma sparisce l'elenco in `pampai-archivio.txt` e l'utente non vede il promemoria di dove sono rimaste le vecchie conversazioni.
- **Proposta.** Quando `readArchiveState` fallisce, popolare `previous` con gli archivi `pampai*.db` già presenti in `dir`.

### D7 · Piccolo · I/O su disco sul filo principale in `MainActivity`

- **Verificato nel codice.**
  - `MainActivity.kt:123-125`: `produceState` (su `Dispatchers.Main`) chiama `freshStart.get().archiveInUse()`, costruendo `FreshStart` e quindi `DatabaseRecovery` (il cui `init` legge e sposta file su disco a `DatabaseRecovery.kt:160-164`) sul filo principale se non era ancora stato inizializzato.
  - `MainActivity.kt:148`: dopo `withContext(Dispatchers.IO) { freshStart.get().confirm(reason) }` (che chiama già `recovery.reload()` su IO a `FreshStart.kt:56`), richiama `notices?.reload()` di nuovo sul filo principale.
- **Scenario concreto (dedotto).** Letture brevi su disco sul filo principale (StrictMode / micro-scatti UI); nessun effetto sui dati.
- **Proposta.** Avvolgere `freshStart.get().archiveInUse()` in `withContext(Dispatchers.IO)` a riga 124 e togliere la chiamata ridondante a riga 148.

### D8 · Piccolo · Validazione incompleta di `CopyRegistry.read()`, `PendingReminders` non legato all'archivio ed errori `AlarmManager` assorbiti

- **Verificato nel codice.**
  - `DatabaseSafety.kt:263`: `CopyRegistry.read()` usa `parts[3] == "controllata"` (un quarto campo corrotto non lancia `IOException`, diventa silenziosamente `verified = false`) e non controlla che `parts[0]` inizi con `"$name."` senza separatori di percorso.
  - `PendingReminders.kt:25, 64` e `Reminders.kt:167-173`: le righe `id|azione|ora` non portano il nome dell'archivio; `ReminderScheduler` (`Reminders.kt:193, 207`) assorbe ancora eventuali errori di `AlarmManager` con `runCatching`.
- **Scenario concreto (dedotto).** Un registro copie danneggiato nel solo quarto campo non attiva il blocco completo della rotazione per il resto del file (anche se quella voce diventa `verified = false` e non viene cancellata). Dopo un «Ricomincia», se l'utente crea subito un promemoria che ottiene lo stesso `id` di un vecchio rinvio in sospeso prima che giri `rescheduleAll()`, il vecchio rinvio può far suonare il promemoria nuovo.
- **Proposta.** In `CopyRegistry.read()` accettare solo `"controllata"`/`"grezza"` e validare `parts[0]`; ripulire `PendingReminders` su `FreshStart` (o aggiungere il nome dell'archivio) e loggare almeno gli errori di `AlarmManager`.

---

## Le prove (punto 6)

- **Archivio verde verificato (da esecuzioni precedenti).** Gli XML in `D:\pampai-build\f12-1a` riportano: `core-assistant` 66 classi / 415 prove / 0 fallite, `feature-assistant` 20 / 90 / 0, `app` 6 / 41 / 0. Gli SHA-256 di `app-debug.apk` (`19ce008e…0c62d950`) e `app-prova.apk` (`aa580e54…60c06666`) coincidono con `F1a-correzioni-2-report.md:84-85`. Nota: `gradle_history` del server `gradle-slots` non riporta build registrate in questo momento, quindi l'esito del giro Gradle resta confermato dagli XML e dagli APK locali, non dal registro del demone.
- **Rosse → verdi credibili.** Dal confronto `git diff f3d1d41..4bf90a1` (verificato nel codice): `ArchiveSafetyTest.kt` (11 prove) e `ReminderSnoozeTest.kt` (2 prove) **non sono stati modificati di una sola riga** dopo il commit rosso `f3d1d41`, e in `KeysImportOverlapTest.kt` sono rimaste intatte le 2 prove rosse con l'aggiunta di una terza prova. Solo `DataStartupMarksTest.kt` è stato riscritto su `FileDataStartupMarks`, come dichiarato nel report.
- **Cosa le prove provano davvero, e cosa manca:**
  - `ArchiveSafetyTest.kt`, `FreshStartTest.kt`, `CopyRegistryTest.kt` e `DataStartupMarksTest.kt` coprono bene il percorso lineare: file rovinato intatto, controllo occupato, lucchetto occupato, copia interrotta a metà WAL, «Ricomincia» con riavvio e passi che ripartono, rotazione con copie non registrate/grezze/illeggibili e registro illeggibile, scrittura fallita dei segni.
  - **Mancano prove per gli scenari che possono ancora perdere dati o violare la regola:**
    1. **Corsa su `FreshStart.confirm`** contro `DataStartup.ensureStarted()` o doppio `confirm` (**D1**, scenario di app vuota al riavvio).
    2. **Migrazione (`version < targetVersion`) con `-wal` corrotto o pagina B-tree interna rovinata + `-wal` pieno** (**D2**, scenario che oggi fa troncare/modificare `-wal` da `takeSnapshot`).
    3. **`afterHotJournal` con `DISK_FULL`/`BUSY` in `onTrialCopy`** e verifica esplicita di `freshStartOffered == false` per `BUSY`/`CHECK_UNAVAILABLE` su `checkMarkedCorruption` (**D3**).
    4. **Secondo broadcast `KeysImportReceiver.process` durante una verifica lenta** (controllando `finish()` ed `erase()` senza attendere i 20 s di rete, **D4**).
    5. **Morte del processo tra `startFreshArchive` e `recovery.dismiss()`** con `CORRUPTION_SEEN` presente (**D5**).
    6. **Limiti minori nelle prove esistenti:** `DatabaseFlowsTest.kt` prova solo `survivingDatabaseErrors` su un `flow` sintetico (non `DataNotices` né un ViewModel reale); `ReminderSnoozeTest.kt:111` chiama `repository.rescheduleAll()` direttamente invece di passare da `ReminderRescheduleWorker.doWork()`; `KeysImportOverlapTest.kt:130-134` controlla solo le firme di `KeysImportEntryPoint`, non un `DataStartup` realmente bloccato.

---

## Verdetto

**No: `4bf90a1` non va unito a `main` così com'è.**

Il cambio di strada è netto e sano (il vecchio recupero distruttivo è sparito del tutto e la base su stato atomico, registro copie, lucchetto, segni su file, promemoria in sospeso e avvisi alla radice è solida). **Si può unire a `main` dopo aver chiuso:**
1. **D1 (grave):** serializzare `FreshStart.confirm` dentro il `Mutex` (`gate`) di `DataStartup` (e bloccare i doppi tocchi in UI), con prova di concorrenza contro `ensureStarted()` e doppio `confirm`.
2. **D2 (grave):** in `takeSnapshot`, verificare in sola lettura `journal_mode == wal`, firma WAL e `quick_check == ok` prima di aprire l'originale in `OPEN_READWRITE` per il checkpoint (altrimenti copia grezza senza scrivere l'originale), con prove dedicate su `-wal` danneggiato e pagina interna rovinata.
3. **D3 (medio):** togliere `freshStartOffered = true` dagli errori passeggeri (`OPEN_FAILED`, `DISK_FULL`/`BUSY` in `afterHotJournal`, `quick_check` senza risposta).
4. **D4 (medio, consigliato prima del merge):** non tenere il `Mutex` di `KeysImportReceiver` durante la verifica di rete di 20 s, così un secondo broadcast cancella subito il file e chiude `finish()` senza ANR.

D5–D8 sono rifiniture piccole e non bloccanti, ma veloci da sistemare nello stesso giro.
