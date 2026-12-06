# F12.pampai.1a · Quarto giro di correzioni (chiusura B1–B5 + CopyRegistry) — report

Ramo `f12/1a-dati`, worktree `D:\t3-worktrees\pampai\f12-1a`, base `9534c8e`. Brief: `docs/piano-4.0/F1a-correzioni-4.md`. Verifica di riferimento: `docs/piano-4.0/revisioni/F1a-verifica-3-sol.md` (Sol xhigh su `9534c8e`).

## In breve

- **B1–B5 + rifinitura `CopyRegistry.read()` chiusi.** Tabella dettagliata sotto.
- **Prove rosse su `9534c8e` (commit `341fd14`):** eseguite via `gradle-slots` (`pampai-f1a-g4-rosse`): **16 prove fallite** sui difetti B1–B5 e `CopyRegistry` (14 in `core-assistant`, 2 in `app`). La 17ª prova (`WalGuardTest` · errore I/O con `-wal` cartella) era già verde su `9534c8e` perché SQLite su Windows restituiva già un errore riprovabile; il ramo `WalHeaderCheck.IoError` è comunque verificato direttamente nella prova verde aggiunta in `WalGuardTest`.
- **Giro finale verde (`pampai-f1a-g4-tutto-3`, exit 0):** `core-assistant` 455 prove in 72 classi, `feature-assistant` 90 prove in 20 classi, `app` 45 prove in 6 classi — **590 prove in tutto, 0 fallite, 0 errori, 0 saltate**; `assembleDebug` e `assembleProva` riusciti.
- **APK verificati (non installati):**
  - `app-debug.apk`: `cd6d58c5f157b7370fcd23c988a3a0b374a44c352b16f8bdb2f4ad0574db0fe0` (102 176 282 byte)
  - `app-prova.apk`: `6db49e79ada9e0c657faeb113f1faf01a5be889b4ef160e4df6981b93f74fdef` (15 157 194 byte)
  - `apksigner verify` OK su entrambi, firma identica tra `debug` e `prova` e diversa dalla chiave di debug Android; `KeysImportReceiver` assente dal manifest e dai DEX di `prova`.
- **Vincoli rispettati:** nessun file toccato in `C:\VibeCoded Projects\PampAI` (`main`) né in `engine/`, schema Room fermo alla versione 7, nessun dispositivo o emulatore usato, nessun push.

## Commit

| Commit | Contenuto |
|---|---|
| `d815740` | Terza verifica di Sol (`F1a-verifica-3-sol.md`) e brief del quarto giro (`F1a-correzioni-4.md`) |
| `341fd14` | Le prove rosse B1–B5 e `CopyRegistry` sul codice di `9534c8e` |
| `55aacc1` | Correzioni B1–B5, rifinitura `CopyRegistry.read()`, prove verdi aggiuntive e adattamenti (`DataStartupTest`, `CopyRegistryTest`, `StartupScreenTest`) |
| questo | Report finale del quarto giro (`docs/piano-4.0/F1a-correzioni-4-report.md`) |

## Tabella B1–B5 + CopyRegistry

| Rilievo | Difetto (verifica Sol) | Intervento implementato | File | Prove |
|---|---|---|---|---|
| **B1** (Grave) | Un WAL sospetto o rovinato arrivava a Room (in particolare con `Raw`/`Failed`, su versione già corrente v7 o con magic intatto ma checksum danneggiato) | Aggiunto `checkWalHeader(file)` (`WalHeaderCheck.Ok` / `Damaged` / `IoError`) invocato in `backupBeforeMigration` **prima** di `openReadOnly` e del ritorno veloce `version == targetVersion \|\| version <= 0` ogni volta che `-wal` esiste ed è non vuoto o directory. Verifica file principale (≥100 byte, `SQLITE_MAGIC`, pageSize BE uint16 valida in `512..65536` con `1→65536`, modo WAL byte 18–19 == 2) e `-wal` (≥32 byte, magic `0x377f0682`/`0x377f0683`, formato `3007000`, pageSize coincidente, checksum cumulativo SQLite sui primi 24 byte == byte 24–31). `Damaged` tenta `rawCopyOrNull` e restituisce sempre `BackupResult.Stop(CORRUPT, …, raw)` anche se la grezza fallisce o su v7; `IoError` restituisce `Stop(transientProblem(e), …, null)`. Rimossa la vecchia `walTrusted`. | `core-assistant/.../di/DatabaseSafety.kt` | `WalGuardTest` (5 su `openDatabase` + 2 dirette su `checkWalHeader`), `SnapshotCopyTest`, `DatabaseBackupTest`, `DatabaseCorrectionsTest` |
| **B2** (Medio) | Conflazione di `StateFlow` su `Failed` consecutivi con lo stesso testo; dialogo UI non vincolato all'istanza esatta del fallimento | Aggiunto `val attempt: Long = 0L` a `DataStartupState.Failed` con contatore `AtomicLong` monotono in `DataStartup` su tutti i percorsi di fallimento. `StartupScreen.Failed(val state: DataStartupState.Failed)` trasporta istanza e `attempt`. `StartupPage` salva `askingFor: DataStartupState.Failed?`, chiude automaticamente il dialogo se `askingFor !== currentFailed` (`dialogTarget` + `LaunchedEffect`), e passa l'istanza esatta a `onFreshStart(confirmed)` che `MainActivity` gira a `freshStart.get().confirm(confirmed.notice, confirmed)`. | `core-assistant/.../startup/DataStartup.kt`, `app/.../StartupPage.kt`, `app/.../MainActivity.kt` | `FreshStartRaceTest` (`due fallimenti uguali`), `StartupScreenTest` (`due tentativi con lo stesso messaggio`, `dialogTarget si chiude se cambia il fallimento o busy`), `DataStartupTest` |
| **B3 + D3** (Medio) | Errori SQLite nativi passeggeri (`SQLiteOutOfMemoryException`, `SQLiteTableLockedException`, `SQLiteReadOnlyDatabaseException`) finivano in `MIGRATION_FAILED` / `OPEN_FAILED` errato; `MIGRATION_FAILED*` offrivano «Ricomincia» | `isBusy` ora include `SQLiteTableLockedException` e `"table is locked"`. Aggiunti `isOutOfMemory` (`OutOfMemoryError` + `SQLiteOutOfMemoryException`) e `isReadOnly` (`SQLiteReadOnlyDatabaseException`), gestiti prima di `MIGRATION_FAILED` in `classify` e in `transientProblem`. Impostato `freshStartOffered = false` su `MIGRATION_FAILED` e `MIGRATION_FAILED_NO_COPY`: restano `freshStartOffered = true` solo `CORRUPT`, `ORPHAN_SIDES` e `ARCHIVE_STATE`. | `core-assistant/.../di/DatabaseSafety.kt`, `core-assistant/.../di/DatabaseModule.kt`, `core-assistant/.../db/DatabaseRecovery.kt` | `TransientErrorsTest` (6 prove B3/D3 + 9 esistenti) |
| **B4** (Medio, solo debug) | `stopVerification` azzerava il riferimento al `Job` prima di `join()`, perdendolo su timeout o cancellazione del chiamante e permettendo scritture mentre la verifica precedente era ancora viva | Sostituito `verification: Job?` con `activeVerifications: MutableList<Job>` sotto `queue`, rimuovendo i job solo quando `isCompleted == true`. Se `stopVerifications(stopWaitMillis)` trova job ancora attivi dopo il timeout, il file in chiaro è già stato cancellato da `erase()` e `finish()` gira subito, ma `import` e `clear` rifiutano la scrittura con `Summary(false, "una verifica delle chiavi di prima e' ancora in corso: riprova fra un momento")`. Aggiunto parametro `stopWaitMillis: Long = STOP_WAIT_MS` a `process` e `handle`. | `app/src/debug/.../KeysImportReceiver.kt` | `KeysImportOverlapTest` (`verifica non cooperativa - rifiuta scritture finche' non finisce`, inclusa cancellazione chiamante durante `join()`) |
| **B5** (Medio) | `PendingIntent` di sveglie e notifiche portavano solo azione e ID locale, permettendo a vecchie sveglie/notifiche di `pampai.db` di agire su promemoria con lo stesso ID in `pampai-2.db` | Aggiunto `ReminderReceiver.EXTRA_ARCHIVE = "dev.pampa.pampai.reminder.ARCHIVE"`. Inserito l'archivio in uso in tutti i `PendingIntent` di `ReminderScheduler` (`ACTION_FIRE`, `ACTION_SNOOZED_FIRE`) e `showReminder` (`ACTION_DONE`, `ACTION_SNOOZE`). In `ReminderDoors.onAlarm` (e `ReminderReceiver.onReceive`) aggiunti `intentArchive` e `currentArchive` con regola `ArchiveMatch` (`intentArchive != null` richiede uguaglianza esatta; legacy `null` vale solo su `pampai.db`; stato illeggibile `null` non tocca DAO né `PendingReminders` e mostra solo notifica generica + worker per `FIRE`/`SNOOZED_FIRE`). Controllo eseguito **prima** di `ACTION_DONE`/notifiche/DAO/`PendingReminders`/`ReminderScheduler`, **ricontrollato dopo `startup()`** e nel ramo di ripiego (con archivio fissato in `keepPending` e `ReminderScheduler`). | `core-assistant/.../reminders/Reminders.kt`, `core-assistant/.../reminders/PendingReminders.kt` | `ReminderArchiveTest` (6 prove: `PendingIntent`, legacy su `pampai-2.db`, `EXTRA_ARCHIVE` mismatch, match coerenti, cambio archivio durante `startup`, stato illeggibile), `ReminderDoorsTest`, `ReminderSnoozeTest` |
| **CopyRegistry** (Rifinitura) | `CopyRegistry.read()` accettava versione/famiglia incoerenti col nome file e digest arbitrari | Verificata coerenza tra `v<N>`/`vx` e `version` (`vx` solo per `version <= 0`, `v<N>` uguale a `N`, controllata solo `version > 0`), tra famiglia nel nome (`backup`/`grezza`) e tipo (`controllata`/`grezza`), e formato di `sha256` e `source` (esadecimale a 64 caratteri, oppure vuoto solo per `grezza`). | `core-assistant/.../di/DatabaseSafety.kt` | `ArchiveNoticesTest` (`registro con metadati incoerenti - non si legge`), `CopyRegistryTest` |

## Prove rosse sul codice di `9534c8e`

Eseguite sul commit `341fd14` con `pampai-f1a-g4-rosse` via `gradle-slots` (exit 1 in 141 s, picco RAM 3139 MB): **41 prove eseguite nelle 7 classi mirate (31 in `core-assistant`, 10 in `app`), 16 fallite** (tutte e sole le prove nuove/aggiornate sui difetti aperti, con l'eccezione annotata sotto).

| Prova | Rilievo | Esito su `9534c8e` |
|---|---|---|
| `WalGuardTest` · `v6 con magic WAL rovinato - ferma Room e fa grezza` | B1 | **FAIL**: `Room non si e' fermato con CORRUPT: null` (Room si è aperto e ha migrato) |
| `WalGuardTest` · `v6 con WAL rovinato e grezza fallita - ferma comunque` | B1 | **FAIL**: `con grezza fallita Room non si e' fermato con CORRUPT: null` |
| `WalGuardTest` · `v7 con magic WAL rovinato - ferma Room e fa grezza` | B1 | **FAIL**: `su v7 corrente Room non si e' fermato con CORRUPT: null` |
| `WalGuardTest` · `WAL magic intatto e checksum rovinato - ferma Room` | B1 | **FAIL**: `con checksum WAL danneggiato Room non si e' fermato con CORRUPT: null` |
| `WalGuardTest` · `errore I-O leggendo il WAL - fermata riprovabile` | B1 | PASS già su `9534c8e` (su Windows `-wal` directory porta `openReadOnly` a errore riprovabile); la distinzione `IoError` vs `Damaged` in `checkWalHeader` è inoltre coperta da prova diretta dopo il fix |
| `FreshStartRaceTest` · `due fallimenti uguali - distinti in StateFlow e replaceArchive` | B2 | **FAIL**: `due tentativi con lo stesso errore sono uguali: StateFlow li confla` |
| `StartupScreenTest` · `due tentativi con lo stesso messaggio - StartupScreen distinti` | B2 | **FAIL**: `due tentativi con lo stesso messaggio producono lo stesso StartupScreen.Failed` |
| `TransientErrorsTest` · `SQLiteOutOfMemoryException su v6 - OPEN_FAILED` | B3 | **FAIL**: `expected:<OPEN_FAILED> but was:<MIGRATION_FAILED>` |
| `TransientErrorsTest` · `SQLiteTableLockedException su v6 - BUSY` | B3 | **FAIL**: `expected:<BUSY> but was:<MIGRATION_FAILED>` |
| `TransientErrorsTest` · `SQLiteReadOnlyDatabaseException su v6 - OPEN_FAILED` | B3 | **FAIL**: `expected:<OPEN_FAILED> but was:<MIGRATION_FAILED>` |
| `TransientErrorsTest` · `giornale caldo e table locked nella grezza - BUSY` | B3 | **FAIL**: `expected:<BUSY> but was:<OPEN_FAILED>` |
| `TransientErrorsTest` · `giornale caldo e table locked nella prova - BUSY` | B3 | **FAIL**: `expected:<BUSY> but was:<OPEN_FAILED>` |
| `TransientErrorsTest` · `ricomincia solo per le cause che non passano` | D3 | **FAIL**: `expected:<[CORRUPT, ORPHAN_SIDES, ARCHIVE_STATE]> but was:<[CORRUPT, MIGRATION_FAILED, MIGRATION_FAILED_NO_COPY, ORPHAN_SIDES, ARCHIVE_STATE]>` |
| `KeysImportOverlapTest` · `verifica non cooperativa - rifiuta scritture finche' non finisce` | B4 | **FAIL**: `il secondo import doveva essere rifiutato (ok == false): Summary(ok=true, text=caricate: gemini · la verifica arriva nel registro, saved=[GEMINI])` |
| `ReminderArchiveTest` · `PendingIntent di sveglie e notifiche portano l'archivio` | B5 | **FAIL**: `ACTION_FIRE senza EXTRA_ARCHIVE expected:<pampai-2.db> but was:<null>` |
| `ReminderArchiveTest` · `broadcast legacy su archivio nuovo - ignorati tutti e quattro` | B5 | **FAIL**: `un broadcast legacy ha toccato il DAO del nuovo archivio expected:<0> but was:<4>` |
| `ArchiveNoticesTest` · `registro con metadati incoerenti - non si legge` | CopyRegistry | **FAIL**: `v3-backup con versione 5 accettato expected null, but was:<[CopyEntry(...)]>` |

## Giro finale e giri intermedi

Comando finale su `55aacc1` (`pampai-f1a-g4-tutto-3`, via `gradle-slots`):
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva --continue` — **PASS**, exit 0 in 242 s (coda 144 s, picco RAM 2231 MB).

| Modulo | Classi | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 72 | 455 | 0 | 0 | 0 |
| `feature-assistant` | 20 | 90 | 0 | 0 | 0 |
| `app` (debug) | 6 | 45 | 0 | 0 | 0 |
| **Totale** | **98** | **590** | **0** | **0** | **0** |

Rispetto al terzo giro (567 prove): +20 in `core-assistant` (da 435 a 455: 7 in `WalGuardTest`, 6 in `ReminderArchiveTest`, 5 nuove in `TransientErrorsTest`, 1 in `FreshStartRaceTest`, 1 in `ArchiveNoticesTest`) e +3 in `app` (da 42 a 45: 2 in `StartupScreenTest`, 1 in `KeysImportOverlapTest`).

Cronologia di tutti i giri di build del quarto giro:

| Lotto `gradle-slots` | Esito | Dettaglio |
|---|---|---|
| `pampai-f1a-g4-rosse` (`t22w1ae3`) | FAIL (atteso) | 16 prove rosse confermate su `341fd14` (`9534c8e`) |
| `pampai-f1a-g4-tutto-1` (`t234b922`) | FAIL compilazione test | `feature-assistant:testDebugUnitTest`, `app:assembleDebug`, `app:assembleProva` riusciti; 2 errori di compilazione test: `shadowOf(NotificationManager).cancelAll()` è `protected` (corretto chiamando `cancelAll()` direttamente su `NotificationManager`) e parametro `stopWaitMillis` messo dopo la lambda finale `tools` in `KeysImportReceiver.handle` (spostato prima di `tools`) |
| `pampai-f1a-g4-tutto-2` (`t23bbfb1`) | FAIL 2 test in `core-assistant` | `app` 45/0, `feature-assistant` 90/0, `assembleDebug` + `assembleProva` OK; 2 nuovi metodi in `ReminderArchiveTest` superavano la guardia di lunghezza percorso Windows (`dir.path.length + 54 < 260`), con `UninitializedPropertyAccessException` in `@After` perché `@Before` falliva prima di aprire `database`. Nomi accorciati e `::database.isInitialized` aggiunto in `@After` |
| `pampai-f1a-g4-tutto-3` (`t23eddd1`) | **PASS** | Tutti i 590 test verdi (`core-assistant` eseguito per intero; `feature-assistant`, `app` e i due APK UP-TO-DATE dal giro `tutto-2` sugli stessi sorgenti di produzione) |

## Prove esistenti adattate

| Prova | Motivo |
|---|---|
| `DataStartupTest` · `un passo che fallisce non segna fatto, ferma quelli dopo e si ritenta` | Con B2 ogni tentativo produce un `attempt` crescente (`!=` dal precedente): ora verifica `step`, `notice`, `freshStart`, `attempt > 0` e `retry.attempt > state.attempt` |
| `CopyRegistryTest` · `rotazione - solo le controllate del registro` | La riga finta della v1 assente usava digest `"0"` su voce `controllata`, ora rifiutato dalla nuova validazione 64-hex di `CopyRegistry.read()`: aggiornata a `"0".repeat(64)` |
| `StartupScreenTest` · prove esistenti su `StartupScreen.Failed` | `StartupScreen.Failed` ora trasporta direttamente `DataStartupState.Failed` (con `attempt`): aggiornate le aspettative a `StartupScreen.Failed(state)` |
| `TransientErrorsTest` · `ricomincia solo per le cause che non passano` | Aggiornata per la scelta D3: sole `{CORRUPT, ORPHAN_SIDES, ARCHIVE_STATE}` offrono «Ricomincia» |

## Verifica degli APK

| Variante | File | Dimensione | SHA-256 |
|---|---|---:|---|
| `debug` | `D:\pampai-build\f12-1a\app\outputs\apk\debug\app-debug.apk` | 102 176 282 byte | `cd6d58c5f157b7370fcd23c988a3a0b374a44c352b16f8bdb2f4ad0574db0fe0` |
| `prova` | `D:\pampai-build\f12-1a\app\outputs\apk\prova\app-prova.apk` | 15 157 194 byte | `6db49e79ada9e0c657faeb113f1faf01a5be889b4ef160e4df6981b93f74fdef` |

Controlli eseguiti con Android build-tools 37.0.0 (`apksigner`, `aapt2`) e ispezione DEX su `app-prova.apk` (nessuna impronta né segreto stampato):
- `apksigner verify --print-certs`: exit 0 su entrambi; certificati identici tra `debug` e `prova`; certificato diverso dalla chiave di debug Android (`~/.android/debug.keystore`) e senza DN `Android Debug`.
- `aapt2 dump badging`: pacchetto `dev.pampa.pampai.debug`, `versionCode='11'`, `versionName='1.4.0'` (`debug`) e `'1.4.0-prova'` (`prova`).
- `aapt2 dump xmltree` + scansione DEX: `KeysImportReceiver` presente nel manifest `debug`, **assente** sia dal manifest sia dai file `classes*.dex` di `prova`.
- In `app-prova.apk` (R8) sono presenti le stringhe delle nuove difese (`WAL non valido`, `dev.pampa.pampai.reminder.ARCHIVE`) e assenti `moveAside` / `-broken-`.
- Gli APK non sono stati installati su alcun dispositivo o emulatore.

## Scelte, limiti e note

- **B1 · `-wal` come directory:** `backupBeforeMigration` entra in `checkWalHeader` anche quando `wal.exists() && wal.isDirectory` (oltre a `wal.length() > 0L`), così una directory anomala al posto di `-wal` su Windows (dove `File.length()` di una directory è 0) viene comunque intercettata come `WalHeaderCheck.IoError` prima di Room.
- **B5 · stato dell'archivio illeggibile (`currentArchive() == null`):** `ReminderDoors.onAlarm` non indovina mai l'archivio, non tocca DAO né `PendingReminders`, ignora `ACTION_DONE`/`ACTION_SNOOZE` (non potendo verificare a quale archivio appartenga la notifica) e per `ACTION_FIRE`/`ACTION_SNOOZED_FIRE` mantiene il ripiego sicuro (notifica generica + `ReminderRescheduleWorker`).
- **Non verificato:** nessuna prova strumentale Compose su `StartupPage` (la logica di identità e chiusura del dialogo è provata a unità con `startupScreen` e `dialogTarget`) e nessuna prova su dispositivo fisico/emulatore (esclusi dal brief).
- **Difetti engine:** nessun nuovo difetto trovato; resta aperto il difetto noto già segnalato al giro 3 in `engine/engine-ai/.../AiKeyVerifier.kt:175-182`, mitigato in debug dal blocco delle scritture in B4. `engine/` non è stato modificato.
- **Risorse:** nessun dispositivo o emulatore impegnato.
