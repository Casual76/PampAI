# F12.pampai.1a · Quarto giro (chiusura): i cinque rilievi B1–B5 — brief

**Prima di tutto leggi per intero `docs/piano-4.0/brief-comune.md`**, poi la terza verifica
(`docs/piano-4.0/revisioni/F1a-verifica-3-sol.md`, Sol xhigh su `9534c8e`), e solo se serve
`docs/piano-4.0/F1a-correzioni-3-report.md`.

La terza verifica conferma che il checkpoint prima di Room ora opera solo sulla copia e che nessun percorso pre-Room
apre l'originale in scrittura o sposta/cancella i file. Restano cinque rilievi bloccanti precisi (**B1 grave**, **B2–B5
medi**) più un piccolo irrobustimento di `CopyRegistry.read()`. È un giro chirurgico e conclusivo per chiudere `.1a` e
passare a `.1b`.

## Dove si lavora

- **Worktree:** `D:\t3-worktrees\pampai\f12-1a`, ramo `f12/1a-dati`, a partire da `9534c8e`. Lavori **solo lì**.
- **Non toccare:** `C:\VibeCoded Projects\PampAI` (`main`), `engine/`, lo schema di Room (resta alla versione 7),
  dispositivi o emulatore. Niente push.
- **Primo commit:** salva subito sul ramo `docs/piano-4.0/revisioni/F1a-verifica-3-sol.md` e questo brief
  `docs/piano-4.0/F1a-correzioni-4.md`.

## Le correzioni (B1–B5 + registro)

### 1. B1 · Grave · Un WAL sospetto o rovinato ferma sempre Room (anche a versione già corrente e anche se la grezza fallisce)

In `core-assistant/…/di/DatabaseSafety.kt` e `DatabaseModule.kt`:

- **Controllo dell'intestazione WAL (`checkWalHeader`) prima di ogni apertura o uscita veloce:**
  quando `File(file.path + "-wal").length() > 0L`, verifica l'intestazione del gruppo **prima** del ritorno veloce
  `version == targetVersion || version <= 0 -> NotNeeded` (e prima che `openReadOnly` possa ignorare un WAL rovinato e
  leggere una versione vecchia dal solo file principale).
- **Cosa controlla `checkWalHeader(file)`:**
  - distingue tre esiti: `Ok`, `Damaged(reason)` e `IoError(error)` (un errore di I/O in lettura NON è una corruzione!).
  - File principale: almeno 100 byte, firma `SQLITE_MAGIC`, modo WAL (byte 18 == 2 e byte 19 == 2), dimensione pagina
    valida dai byte 16–17 (`big-endian uint16`, dove `1` vale `65536`, potenza di due in `512..65536`).
  - File `-wal`: almeno 32 byte, magic `0x377f0682` (checksum little-endian) o `0x377f0683` (checksum big-endian),
    versione formato `3007000` (byte 4–7 big-endian), dimensione pagina (byte 8–11 big-endian) uguale a quella del file
    principale, e **checksum dell'intestazione WAL** valido: checksum cumulativo SQLite `(s0, s1)` a 32 bit sui primi 24
    byte (parole da 32 bit in LE se `0x377f0682`, BE se `0x377f0683`; `s0 += x0 + s1; s1 += x1 + s0`) uguale ai due
    interi big-endian ai byte 24–27 (`s0`) e 28–31 (`s1`). Verifica che un WAL reale generato da SQLite nei test passi
    sempre `Ok`!
  - Non rifiutare un WAL solo per frame vecchi o coda non confermata dopo un commit valido (comportamento normale di
    SQLite dopo checkpoint parziali).
- **Esito davanti a un WAL sospetto o illeggibile:**
  - `Damaged(reason)` → tenta `rawCopyOrNull(file, readHeaderVersion(file), now, files)` e restituisce **sempre**
    `BackupResult.Stop(DatabaseProblem.CORRUPT, reason, raw)` — **anche** se la copia grezza fallisce (`raw == null`) e
    **anche** se il file principale è già alla versione corrente (`v7`). Room NON viene mai aperto.
  - `IoError(error)` → restituisce `BackupResult.Stop(transientProblem(error), "controllo WAL non riuscito: …", null)`:
    fermata riprovabile, niente «Ricomincia», Room non viene aperto.
- **Prove (rosse prima su `9534c8e`, verdi dopo):** attraversando **`openDatabase(...)`** (non solo
  `backupBeforeMigration`):
  1. archivio v6 con magic WAL rovinato → `openDatabase` lancia `DatabaseUnavailableException` con `CORRUPT`, i byte di
     `pampai.db` e `-wal` restano identici, la versione resta v6 (nessuna migrazione), c'è la copia grezza;
  2. lo stesso quando la copia grezza fallisce (`DatabaseFiles.copy` lancia `IOException`) → `openDatabase` lancia
     comunque `CORRUPT`, byte originali identici, nessuna migrazione;
  3. archivio già a versione corrente (v7) con magic WAL rovinato → `openDatabase` lancia `CORRUPT`, byte originali
     identici, c'è la copia grezza;
  4. archivio con magic WAL intatto ma checksum dell'intestazione WAL danneggiato (byte 24–31 alterati) → `openDatabase`
     lancia `CORRUPT`, byte originali identici;
  5. errore di I/O leggendo il WAL → fermata riprovabile (`!problem.freshStartOffered`), Room non aperto.

### 2. B2 · Medio · Identità di tentativo in `DataStartupState.Failed` e dialogo di conferma UI

In `core-assistant/…/startup/DataStartup.kt`, `app/…/StartupPage.kt`, `app/…/MainActivity.kt`:

- Aggiungi a `DataStartupState.Failed` un campo `val attempt: Long = 0L`, valorizzato in `DataStartup` con un contatore
  monotono (`AtomicLong(0).incrementAndGet()`) a ogni giro/fallimento. Così due fallimenti consecutivi con lo stesso
  messaggio sono sempre distinti (`!=`) e `StateFlow` non li confla mai.
- In `StartupPage` e `MainActivity`:
  - `StartupScreen.Failed` porta con sé l'istanza (o l'identità `attempt` + riferimento) del `DataStartupState.Failed`
    mostrato.
  - Il dialogo di conferma salva il fallimento esatto per cui è stato aperto (`askingFor: DataStartupState.Failed?`), si
    chiude da solo se lo stato cambia (`askingFor !== currentFailed`), e al «Ricomincia» passa **quel** fallimento a
    `onFreshStart(confirmed)` invece di rileggere uno stato esterno potenzialmente cambiato.
- **Prove (rosse prima, verdi dopo):**
  - due giri consecutivi di `DataStartup` con lo stesso errore producono due `Failed` diversi (`!=`, `attempt` crescente)
    che un collector di `StateFlow` riceve entrambi; `replaceArchive(primo)` risponde `NotOffered`,
    `replaceArchive(secondo)` riesce;
  - prova sulla logica di `StartupScreen` / dialogo che verifica che due tentativi con lo stesso messaggio producono due
    `StartupScreen.Failed` distinti (`!=`).

### 3. B3 · Medio + scelta D3 · Errori nativi SQLite passeggeri e niente «Ricomincia» per le migrazioni fallite

In `core-assistant/…/di/DatabaseSafety.kt`, `DatabaseModule.kt`, `db/DatabaseRecovery.kt`:

- **Errori SQLite passeggeri:**
  - `isBusy(error)`: includi `SQLiteTableLockedException` (oltre a `SQLiteDatabaseLockedException`) e `"table is locked"`.
  - `classify(error, file, targetVersion)` e `transientProblem(error)`: riconosci `SQLiteOutOfMemoryException` (accanto
    a `OutOfMemoryError`) e `SQLiteReadOnlyDatabaseException` come `OPEN_FAILED` (mai `MIGRATION_FAILED` né `CORRUPT`),
    e `SQLiteTableLockedException` come `BUSY`.
- **Decisione esplicita su D3 (scelta dell'orchestratore):**
  - `MIGRATION_FAILED` e `MIGRATION_FAILED_NO_COPY` hanno **`freshStartOffered = false`**: una migrazione sbagliata si
    corregge con un aggiornamento dell'app (come già dice il testo dell'avviso) senza spingere la persona verso un
    archivio vuoto che non ha ancora una UI per riaprire il vecchio.
  - Restano `freshStartOffered = true` **solo** per `CORRUPT`, `ORPHAN_SIDES` e `ARCHIVE_STATE` (cause che un
    aggiornamento non risolve e per cui D6 prevede «Ricomincia»).
- **Prove (rosse prima, verdi dopo):**
  - `SQLiteOutOfMemoryException` su un archivio v6 → `OPEN_FAILED`, `freshStartOffered == false`;
  - `SQLiteTableLockedException` («database table is locked») su un archivio v6 → `BUSY`, `freshStartOffered == false`;
  - `SQLiteReadOnlyDatabaseException` su un archivio v6 → `OPEN_FAILED`, `freshStartOffered == false`;
  - `BUSY` in entrambi i rami di `afterHotJournal` (copia grezza e copia di prova);
  - aggiorna la prova sull'elenco completo di `DatabaseProblem`: solo `{CORRUPT, ORPHAN_SIDES, ARCHIVE_STATE}` offrono
    «Ricomincia».

### 4. B4 · Medio (solo debug) · `KeysImportReceiver`: nessuna scrittura mentre una verifica precedente è ancora viva

In `app/src/debug/…/KeysImportReceiver.kt`:

- **Tieni traccia di ogni verifica finché non è davvero terminata:** non azzerare il riferimento prima che `join()` sia
  finito (usa un insieme/lista di `Job` attivi sotto `queue`, togliendo quelli `isCompleted`). Anche se il chiamante
  viene cancellato durante `join()` o se scadono i `STOP_WAIT_MS` (2 s), il job resta tracciato anche per il broadcast
  successivo.
- **Se una verifica non cooperativa supera `STOP_WAIT_MS`:** il file in chiaro `keys-import.json` è già stato cancellato
  da `erase()` prima di `stopVerification()`, e `finish()` gira subito (niente ANR), ma `import` e `clear` **rifiutano la
  scrittura** con un `Summary(false, …)` chiaro («una verifica delle chiavi di prima è ancora in corso: riprova fra un
  momento»). Così nessuna verifica vecchia può mai segnare verificata una chiave appena salvata o pulita.
- **Prova (rossa prima, verde dopo):**
  - verifica non cooperativa (ignora la cancellazione finché non la sblocca la prova, con `stopWaitMillis` breve in
    test): un secondo `import` o `clear` cancella subito il file, chiude entro il timeout con `ok == false` senza
    scrivere sullo store, e un terzo broadcast prima che la verifica finisca riceve lo stesso rifiuto; appena la verifica
    termina, il broadcast dopo riesce.

### 5. B5 · Medio · Promemoria: confine d'archivio anche su `PendingIntent`, notifiche e ricevitore

In `core-assistant/…/reminders/Reminders.kt` (e se serve `PendingReminders.kt`):

- Aggiungi `const val EXTRA_ARCHIVE = "dev.pampa.pampai.reminder.ARCHIVE"` a `ReminderReceiver`.
- Metti l'archivio in uso in **tutti** i `PendingIntent` creati da `ReminderScheduler` (`ACTION_FIRE`,
  `ACTION_SNOOZED_FIRE`) e da `showReminder` (`ACTION_DONE`, `ACTION_SNOOZE`).
- In `ReminderDoors.onAlarm` (e `ReminderReceiver.onReceive`):
  - passa `intentArchive: String?` (da `intent.getStringExtra(EXTRA_ARCHIVE)`) e `currentArchive: () -> String?` (che
    legge lo stato dell'archivio in uso, null se illeggibile).
  - regola di compatibilità:
    - se `intentArchive != null`: vale solo se `currentArchive() == intentArchive`;
    - se `intentArchive == null` (vecchio `PendingIntent` di una build precedente): vale solo se `currentArchive() ==
      PAMPAI_DB_NAME` (mai su un archivio numerato creato dopo «Ricomincia»).
  - controlla la compatibilità **prima** di toccare `ACTION_DONE` (cancellazione notifica), `reminders()` DAO,
    `PendingReminders` o `ReminderScheduler`, e **ricontrollala dopo `startup()`** (nel caso l'archivio sia cambiato
    mentre si aspettava l'avvio).
  - se l'archivio non coincide (e `currentArchive() != null`): ignora completamente il broadcast (logga e basta: niente
    notifiche, niente DAO, niente `PendingReminders`, niente sveglie).
  - se `currentArchive() == null`: non indovinare l'archivio (non toccare il DAO né scrivere in `PendingReminders`; per
    `FIRE`/`SNOOZED_FIRE` resta il comportamento sicuro di notifica generica + worker se compatibile, oppure gestisci in
    modo coerente e chiaro nel test).
- **Prove (rosse prima, verdi dopo):**
  - broadcast `ACTION_FIRE`, `ACTION_SNOOZED_FIRE`, `ACTION_SNOOZE`, `ACTION_DONE` con `EXTRA_ARCHIVE = "pampai.db"` (e
    anche legacy senza `EXTRA_ARCHIVE`) quando l'archivio attivo è `"pampai-2.db"` e lì esiste un promemoria con lo
    stesso ID 1 → completamente ignorati: nessuna notifica, nessuna chiamata al DAO, nessun salvataggio in
    `PendingReminders`, nessuna sveglia;
  - broadcast con `EXTRA_ARCHIVE = "pampai-2.db"` su `"pampai-2.db"` funziona; broadcast legacy senza `EXTRA_ARCHIVE` su
    `"pampai.db"` continua a funzionare.

### 6. Rifinitura · `CopyRegistry.read()` (coerenza metadati)

In `core-assistant/…/di/DatabaseSafety.kt`:

- Oltre a nome e tipo, `CopyRegistry.read()` verifica che:
  - la versione nel nome (`v<N>` / `vx`) coincida col campo `version` (`vx` solo per `version <= 0`, `v<N>` uguale a
    `N`);
  - la famiglia nel nome (`backup` / `grezza`) coincida col tipo (`controllata` / `grezza`);
  - `sha256` e `source` siano esadecimali a 64 caratteri (o vuoti solo per `grezza`).
- Una prova rapida in `ArchiveNoticesTest` (o `CopyRegistryTest`) che una riga con `pampai.db.v3-backup` e versione `5`,
  o `backup` con tipo `grezza`, o digest non valido fa risultare il registro non valido (`null`).

## Build e verifica finale

- Tutte le build **dalla coda `gradle-slots`** (`gradle_prepare`), da dentro `D:\t3-worktrees\pampai\f12-1a`:
  1. **Prima** commit delle prove rosse su `9534c8e` + lancio mirato per verificare che falliscano davvero sui difetti
     B1–B5.
  2. **Poi** le correzioni + giro intero finale:
     `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva --continue`.
- Controlla gli APK (`app-debug.apk`, `app-prova.apk`): SHA-256, `apksigner verify`, firma identica e diversa dalla
  chiave di debug Android, assenza di `KeysImportReceiver` in `prova`. Non installarli.

## Quando è finita

- Commit puliti sul ramo `f12/1a-dati` (co-autore del tuo modello):
  1. verifica di Sol + questo brief;
  2. prove rosse;
  3. correzioni B1–B5 + registro + eventuali prove verdi aggiuntive;
  4. report finale `docs/piano-4.0/F1a-correzioni-4-report.md` (tabella B1–B5 + registro, esito prove rosse, giro finale
     verde con conteggi per modulo, SHA-256 degli APK, eventuali scelte o limiti).
- Messaggio finale breve con ultimo commit, conteggi prove e SHA-256 degli APK.
