# F12.pampai.1a · Terzo giro di correzioni — report

Ramo `f12/1a-dati`, worktree `D:\t3-worktrees\pampai\f12-1a`. Brief: `docs/piano-4.0/F1a-correzioni-3.md`. Verifica:
`docs/piano-4.0/revisioni/F1a-verifica-2-neon.md` (Gemini 4 Neon, su `4bf90a1`).

## In breve

- **D1–D8 chiusi.** Tabella sotto.
- **D2 come l'hai scelto:** l'originale non si apre mai in scrittura prima di Room. Nessuna eccezione resta. La strada
  regge: non sono tornato al checkpoint sull'originale.
- **Le rosse:** 16 prove nuove (15 in `core-assistant`, 1 in `app`), tutte rosse sul codice di `4bf90a1` (commit
  `01c788c`, prima delle correzioni). Messaggi sotto. Una di queste, «pagina interna rovinata», rovinava una pagina che
  per SQLite restava sana, per via dell'`auto_vacuum` di Android: ne ho corretto la fixture, vedi «Le prove adattate».
- **Il giro finale è verde:** `core-assistant` 435 prove, `feature-assistant` 90, `app` 42, tutte passate;
  `assembleDebug` e `assembleProva` riusciti. Per arrivarci sono serviti cinque giri, raccontati sotto.
- **Gli APK:** `app-debug.apk` `b808aa5694f14a60e9c9b442cd881e178c3a72f37c0dc18b0bfa13bb9e2911c4`,
  `app-prova.apk` `a1a050105fdec0a91049e2e4b0962b32058bfd2a2fa5560436a50aaa7925bfce`. Firmati tutti e due, con la
  stessa firma, che non è la chiave di debug di Android.
- **Schema fermo alla 7.** Niente engine, niente dispositivi né emulatore, niente push.
- **Due scelte da guardare** (sezione «Le scelte»): per D3 «Ricomincia» resta anche per quattro cause che non sono
  passeggere, oltre alla corruzione; per D8 i rinvii dei promemoria sono legati all'archivio, non ripuliti.
- **Un difetto dell'engine**, non toccato: `AiKeyVerifier.verify` segna verificata la chiave **attuale** del servizio
  (`engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/keys/AiKeyVerifier.kt:175-182`). Il caricatore lo
  aggira fermando la verifica prima di ogni scrittura (D4).

## Commit

| Commit | Cosa |
|---|---|
| `b0d75a1` | La verifica di Neon e il brief del terzo giro |
| `01c788c` | Le prove rosse, da sole, sul codice di `4bf90a1` |
| `0caa7b2` | Le correzioni D1–D8, con le prove verdi nuove, le due prove adattate e la fixture corretta di una rossa |
| questo | Il report |

## Il giro finale

`pampai-f1a-g3-tutto-3`, dalla coda, sul codice di `0caa7b2`:
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva --continue`.
**PASS**, exit 0.

| Modulo | Classi | Prove | Fallite |
|---|---|---|---|
| `core-assistant` | 70 | 435 | 0 |
| `feature-assistant` | 20 | 90 | 0 |
| `app` (debug) | 6 | 42 | 0 |

Nessuna prova saltata. Rispetto al secondo giro:
- `core-assistant` passa da 415 a 435 prove: le 15 rosse e le 5 verdi nuove;
- `app` passa da 41 a 42: la rossa di D4.

In questo giro `core-assistant` ha rifatto tutte le prove. I test di `feature-assistant` e `app` e i due APK erano
UP-TO-DATE: li aveva fatti `tutto-2` con gli stessi ingressi, perché da lì in poi sono cambiate solo prove di
`core-assistant`.

I giri prima:

| Giro | Esito | Cosa è successo |
|---|---|---|
| `tutto-1` | non compila | `PendingReminders.kt:33`: `runCatching` nel costruttore secondario passa dal `this` implicito, che lì non c'è ancora. Corretto con una funzione del companion |
| `tutto-2` | 2 fallite su 435 in `core-assistant`; `feature-assistant` 90/0, `app` 42/0, APK fatti | `SnapshotCopyTest` «pagina interna rovinata» (la fixture, sotto); `TransientErrorsTest` «segno di corruzione e archivio occupato nel controllo», nome troppo lungo per la guardia sui percorsi di Windows (208 + 54 ≥ 260): accorciato |
| `fixture` | 1 fallita su 13 | La precondizione nuova: per SQLite la pagina rovinata non lo era |
| `diag` | 1 fallita su 3 | La diagnosi: la radice dei ricordi stava anche nel WAL |
| `tutto-3` | **verde** | Il giro sopra |

## Gli APK

| Variante | File | SHA-256 |
|---|---|---|
| `debug` | `D:\pampai-build\f12-1a\app\outputs\apk\debug\app-debug.apk` (102 176 282 byte) | `b808aa5694f14a60e9c9b442cd881e178c3a72f37c0dc18b0bfa13bb9e2911c4` |
| `prova` | `D:\pampai-build\f12-1a\app\outputs\apk\prova\app-prova.apk` (15 140 820 byte) | `a1a050105fdec0a91049e2e4b0962b32058bfd2a2fa5560436a50aaa7925bfce` |

Tutte e due hanno:
- il pacchetto `dev.pampa.pampai.debug`, `versionCode` 11 (`1.4.0` e `1.4.0-prova`);
- `apksigner verify` riuscito;
- la stessa firma nelle due varianti, che non è la chiave di debug di Android. Le impronte le ho solo confrontate.

Nella `prova`, ridotta da R8:
- **le classi** `FreshStart`, `FileDataStartupMarks`, `PendingReminders`, `DatabaseLock`, `OpenArchives` e
  `DataNoticesKt` ci sono. `CopyRegistry`, `StartupPageKt` e `ArchiveInUseException` R8 le ha fuse, come nel secondo
  giro per le prime due;
- **i testi** ci sono: «Ricomincia con un archivio nuovo», `.copie`, `pampai-archivio.txt`, `pampai-passi.txt`,
  `promemoria-in-sospeso.txt` e `pampai.db.lock`. Ci sono anche i nuovi: «SQLite riconosce» (il WAL non riconosciuto),
  «Nel frattempo e' cambiato qualcosa» (il doppio sì), «quick_check senza risposta», «non so quale archivio» (i rinvii)
  e «la sveglia del promemoria» (`AlarmManager`);
- **quello che non deve esserci** non c'è: niente `-broken-` e niente `moveAside`. Il caricatore delle chiavi non c'è,
  né nel manifest né nel codice, e nessuna chiave di prova.

Non le ho installate.

## Le rosse

Lanciate dalla coda (`pampai-f1a-g3-rosse`) sul commit `01c788c`: il codice di `4bf90a1` più le sole prove nuove, con
le firme che c'erano già. **16 eseguite, 16 fallite** (`core-assistant` 15 su 15, `app` 1 su 4 della classe: le altre
tre erano già verdi).

| Prova | Difetto | Messaggio su `4bf90a1` |
|---|---|---|
| `FreshStartRaceTest` · ricomincia e un giro insieme - un archivio solo | D1 | «l'archivio aperto non e' quello dello stato (aperto pampai.db, nello stato pampai-2.db) expected:<pampai[-2].db> but was:<pampai[].db>» |
| `FreshStartRaceTest` · doppio si' - un archivio nuovo solo | D1 | «piu' di un archivio nuovo: ArchiveState(inUse=pampai-3.db, setAside=[… pampai.db …, … pampai-2.db …])» |
| `FreshStartRaceTest` · archivio aperto - lo stato non cambia sotto Room | D1 | «lo stato e' cambiato con l'archivio aperto: ArchiveState(inUse=pampai-2.db, setAside=[… pampai.db …])» |
| `SnapshotCopyTest` · WAL sano - copia controllata, originale intatto | D2 | «dopo la copia: i file del gruppo sono cambiati (cartella: [pampai.db, pampai.db.copie, pampai.db.v6-backup]) expected:<[, -wal]> but was:<[]>» |
| `SnapshotCopyTest` · WAL con l'intestazione rovinata - byte intatti e grezza | D2 | «dopo la preparazione: i file del gruppo sono cambiati (…) expected:<[, -wal]> but was:<[]>» |
| `SnapshotCopyTest` · pagina interna rovinata e WAL pieno - byte intatti e grezza | D2 | lo stesso messaggio |
| `TransientErrorsTest` · apertura non riuscita - solo riprova | D3 | «un'apertura non riuscita offre un archivio nuovo (OPEN_FAILED)» |
| `TransientErrorsTest` · giornale caldo e I-O nella grezza - solo riprova | D3 | «un errore di I/O offre un archivio nuovo (OPEN_FAILED)» |
| `TransientErrorsTest` · giornale caldo e disco pieno nella prova - solo riprova | D3 | «expected:<DISK_FULL> but was:<OPEN_FAILED>» |
| `TransientErrorsTest` · I-O nella migrazione - solo riprova | D3 | «un errore di I/O offre un archivio nuovo (MIGRATION_FAILED)» |
| `TransientErrorsTest` · memoria finita - solo riprova | D3 | «la memoria finita offre un archivio nuovo (OPEN_FAILED)» |
| `KeysImportOverlapTest` · secondo broadcast durante una verifica lenta - subito | D4 | «il secondo broadcast aspetta la verifica di rete» |
| `ArchiveNoticesTest` · avviso dell'archivio di prima - non sul nuovo | D5 | «l'avviso dell'archivio messo da parte si vede su quello nuovo: RecoveryNotice(…, kind=CORRUPTION_SEEN) expected null» |
| `ArchiveNoticesTest` · stato illeggibile - gli archivi di prima nella storia | D6 | «expected:<[pampai.db, pampai-2.db]> but was:<[]>» |
| `ArchiveNoticesTest` · registro con righe strane - non si legge | D8 | «un quarto campo sconosciuto passa per «grezza» expected null, but was:<[CopyEntry(name=pampai.db.v6-backup, …, verified=false, …)]>» |
| `ArchiveNoticesTest` · rinvio dell'archivio di prima - non sul nuovo | D8 | «un rinvio dell'archivio di prima vale su quello nuovo expected:<[]> but was:<[Entry(id=5, action=…SNOOZED_FIRE, atMillis=9000)]>» |

Nelle tre di `SnapshotCopyTest` il `-wal` dell'originale sparisce: è il checkpoint di `takeSnapshot` sul file vero.
Nella prima la copia viene comunque bene; nelle altre due il WAL rovinato o il file rovinato vengono toccati prima di
ogni controllo.

## Punto per punto

### Tabella D1–D8

| | Difetto (Neon) | Com'è adesso | Prove |
|---|---|---|---|
| D1 | «Ricomincia» non è in fila con l'avvio: il singleton di Room può restare su un archivio mentre lo stato ne dice un altro | `DataStartup.replaceArchive`, dentro il `gate` dei giri: controllo del fallimento visto (la stessa istanza, al passo del database, che offre «Ricomincia»), stato a `Running`, cambio d'archivio e avvisi, giro nuovo finito **prima** di rilasciare il lucchetto. `FreshStart.confirm` passa solo da lì. Ultima guardia sotto `DatabaseLock`: `startFreshArchive` si rifiuta se Room ha un archivio aperto (`OpenArchives`). Nella UI i pulsanti si spengono durante il cambio | rosse `FreshStartRaceTest` (3); `FreshStartTest` |
| D2 | `takeSnapshot` apre l'originale in scrittura per il checkpoint prima di sapere se è sano | La fotografia è in sola lettura. Col WAL pieno si copiano i byte del gruppo (`""`, `-wal`, `-shm` se c'è), si confrontano (SHA-256), si controlla la copia in sola lettura, si fa il checkpoint **della copia** e si ricontrolla. Un WAL che SQLite non riconosce (intestazione o firma) va subito in una copia grezza. Una copia coi byte dell'originale che SQLite dice rovinata ferma l'apertura (`CORRUPT`) con la grezza | rosse `SnapshotCopyTest` (3); `DatabaseCorrectionsTest`, `DatabaseBackupTest`, `CopyRegistryTest` |
| D3 | Errori passeggeri che offrono «Ricomincia» | `OPEN_FAILED` non offre più. I/O e memoria finita (anche in migrazione) sono `OPEN_FAILED`; `afterHotJournal` distingue `DISK_FULL` e `BUSY` nei due `catch`; `quick_check` vuoto è `CHECK_UNAVAILABLE` | rosse `TransientErrorsTest` (5); verdi nuove: lucchetto che non si apre, disco pieno e archivio occupato nel controllo del segno, `quick_check` vuoto, l'elenco intero delle cause che offrono |
| D4 | Il caricatore delle chiavi tiene il lucchetto durante 20 s di rete | Nella fila solo file e chiavi; `finish()` subito dopo. La verifica gira fuori dalla fila, in un lavoro solo, che si ferma (`cancel` e `join`, al massimo 2 s) prima di ogni `import` o `clear` | rossa «secondo broadcast durante una verifica lenta»; «clear durante la verifica - la verifica si ferma» (adattata) |
| D5 | L'avviso di un archivio di prima si vede su quello nuovo | Ogni avviso ha il nome del suo archivio (quinta riga del file); quello di un altro archivio non si mostra | rossa «avviso dell'archivio di prima» |
| D6 | Con lo stato illeggibile si perde l'elenco «da parte» | `startFreshArchive` con lo stato illeggibile ricostruisce l'elenco dagli archivi `pampai*.db` presenti, in ordine di modifica, e sceglie un nome libero | rossa «stato illeggibile» |
| D7 | I/O sul filo principale in `MainActivity`; `reload` doppia | `archiveName` tutto su IO (anche la costruzione di `FreshStart`); via `notices?.reload()`, che `confirm` fa già su IO | nessuna prova (UI) |
| D8 | Il registro delle copie accetta righe strane; i rinvii non sono dell'archivio; errori di `AlarmManager` assorbiti | `CopyRegistry.read` vuole un nome di copia valido e `controllata`/`grezza`, se no il registro non vale (niente riuso né rotazione). I rinvii hanno il nome dell'archivio; `rescheduleAll` toglie quelli degli altri. Gli errori di `AlarmManager` vanno nel registro | rosse «registro con righe strane», «rinvio dell'archivio di prima» |

### D1 · «Ricomincia» in fila con l'avvio

`DataStartup.replaceArchive(seen, change)` (`startup/DataStartup.kt`) fa tutto dentro il `gate`:

1. aspetta il giro in corso, se sta finendo;
2. va avanti solo se l'ultimo giro è finito **proprio** nel fallimento `seen` (la stessa istanza che la pagina
   mostrava), al passo del database (`DATABASE_STEP`) e con una causa che offre «Ricomincia». Se no torna `NotOffered`
   e non cambia niente;
3. porta lo stato a `Running`;
4. fa `change`: `startFreshArchive`, poi `recovery.dismiss()` e `recovery.reload()`. Se lancia, torna il fallimento
   di prima (`Refused`) e niente è cambiato;
5. fa il giro nuovo e lo aspetta, sempre dentro il lucchetto.

Chi chiede l'avvio intanto (il worker, la sessione, «Riprova») aspetta il lucchetto e trova l'archivio nuovo già
aperto. Un secondo tocco ha in mano un fallimento che non è più l'ultimo: `NotOffered`, e la pagina dice «Nel frattempo
è cambiato qualcosa». Un giro riuscito intanto: `NotOffered` con `Ready`, e la pagina sparisce da sola.

**Il singleton non resta mai sull'archivio sbagliato.** Il fallimento al passo del database vuol dire che Room non ha
aperto niente: il `@Provides` che lancia non va nella cache di Hilt. Come ultima guardia, sotto `DatabaseLock`,
`startFreshArchive` lancia `ArchiveInUseException` se Room ha un archivio aperto (`OpenArchives`: un
`WeakReference` al database e `isOpen`, annotato dall'apertura).

**La UI.** `MainActivity` tiene `switching`: «Riprova» e «Ricomincia» si spengono (`StartupPage(busy = …)`), il
dialogo non si apre e un secondo tocco non parte. `confirm(seen.notice, seen)` passa il fallimento che la pagina
mostrava.

**Prove** (`FreshStartRaceTest`, su file veri e con `DataStartup` vero): un `ensureStarted()` che arriva **dentro** il
cambio (dalla lambda della cartella di `FreshStart`), un secondo `confirm` nello stesso punto, e `startFreshArchive`
con l'archivio aperto.

### D2 · La fotografia senza scrivere l'originale

`copyBeforeMigration` (`di/DatabaseSafety.kt`), in quest'ordine, sotto il lucchetto:

1. **Il WAL è uno che SQLite riconosce?** (`walTrusted`: il file è in modo WAL, byte 18 e 19 a 2, e il `-wal` comincia
   con `0x377f0682` o `0x377f0683`). Se no, i byte vanno in una copia **grezza**: SQLite quel WAL lo scarterebbe, e il
   controllo su una copia direbbe «sano» un archivio che ha perso dei dati.
2. **La fotografia, in sola lettura** (`takeSnapshot`): la versione e le righe di ogni tabella, lette attraverso il
   WAL. Una connessione in sola lettura non fa il checkpoint. Se SQLite dice «rovinato»: grezza e fermata.
3. **Riuso:** una copia controllata del registro fatta dagli stessi byte (l'impronta del gruppo, `groupDigest`).
4. **La copia**, fino a due tentativi, in un temporaneo solo suo:
   - senza un WAL con dati (`plainCopy`): il file, lo SHA-256, il controllo;
   - con un WAL con dati (`walCopy`): i byte di ogni file del gruppo, confrontati uno per uno; il controllo della
     copia in sola lettura (`quick_check`, versione, righe); il checkpoint **della copia**
     (`wal_checkpoint(TRUNCATE)`); il controllo di nuovo, sulla copia consolidata.
5. **Gli esiti.** Una copia buona prende il nome vero (`pampai.db.v6-backup`) e va nel registro col suo SHA-256 e
   l'impronta dell'originale (`source`, sesto campo). Una copia coi byte dell'originale che SQLite dice rovinata vuol
   dire un originale rovinato: grezza e `Stop(CORRUPT)`, senza migrare. Ogni altro errore: la grezza.

**L'originale non si scrive mai.** La sola scrittura sul file vero resta quella di Room. Le connessioni in sola lettura
possono creare un `-shm`: è ammesso, come scrive la verifica di Neon nel suo censimento.

**Prove.** `SnapshotCopyTest`, con una v6 da 300 righe e una tabella che sta solo nel WAL:
- WAL sano: copia controllata con la tabella del WAL;
- WAL con l'intestazione rovinata: copia grezza;
- pagina interna rovinata e WAL pieno: copia grezza. Il codice ferma anche l'apertura (`Stop(CORRUPT)`), ma la prova
  controlla solo i byte e la grezza, come chiedeva il brief.

In tutte e tre i byte di `pampai.db` e del suo `-wal` restano identici, e nelle ultime due la grezza ha i byte di
entrambi.

Rispetto al secondo giro cambiano due esiti:
- un originale che SQLite dice rovinato ora **ferma** l'apertura. Prima la copia che non passava il controllo, per
  qualunque motivo, finiva in una grezza e l'apertura andava avanti;
- un WAL non riconosciuto dà subito la grezza (prima si faceva il checkpoint, e SQLite lo scartava in silenzio).

### D3 · Niente «Ricomincia» per gli errori passeggeri

- `DatabaseProblem.OPEN_FAILED` ha `freshStartOffered = false`.
- `classify` (`di/DatabaseModule.kt`): `OutOfMemoryError` ed errori di I/O (`isIoError`: `SQLiteDiskIOException`,
  `SQLiteCantOpenDatabaseException`, `IOException`) diventano `OPEN_FAILED` **prima** di `MIGRATION_FAILED`. Una
  migrazione che fallisce per il disco o la memoria non è una migrazione sbagliata.
- `stopUnreadable` e i due `catch` di `afterHotJournal` usano `transientProblem`: `DISK_FULL`, `BUSY`, altrimenti
  `OPEN_FAILED`. Solo `isCorruption` dà `CORRUPT`.
- `corruptionCheckOf`: una risposta vuota di `quick_check` è `Unavailable(CHECK_UNAVAILABLE)`.
- Lo stato dell'archivio che non si legge per un errore di I/O è `CHECK_UNAVAILABLE`. Quello che si legge ma non ha
  senso (`InvalidArchiveState`) resta `ARCHIVE_STATE`.

**Prove:** le cinque rosse, più cinque verdi nuove in `TransientErrorsTest`:
- il lucchetto che non si apre dà `BUSY`;
- il controllo del segno di corruzione col disco pieno dà `DISK_FULL`;
- lo stesso controllo con l'archivio occupato dà `BUSY`;
- il `quick_check` vuoto dà `CHECK_UNAVAILABLE`;
- l'elenco intero delle cause che offrono «Ricomincia».

### D4 · Il caricatore delle chiavi

`KeysImportReceiver.process` (`app/src/debug`):

- nella fila (`queue`) stanno solo `work`, cioè la lettura e la cancellazione del file e le scritture delle chiavi, e
  l'esito ad adb;
- `finish()` è nel `finally`, subito dopo;
- la verifica parte in `verifications`, uno scope fuori dalla fila, e il suo `Job` resta in `verification`;
- `work` chiama `stopVerification()` prima di `import` e prima di `clear`: `cancel`, poi `join` per al massimo
  `STOP_WAIT_MS` = 2 s. Se non si ferma lo scrive nel registro e va avanti.

**Prova:** un `import` con la verifica appesa alla rete per sempre, poi un secondo broadcast. Il secondo chiude entro
2 s, il file in chiaro è già sparito, e la verifica vecchia non scrive niente dopo.

**Il difetto dell'engine.** `AiKeyVerifier.verify`
(`engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/keys/AiKeyVerifier.kt:175-182`) prende il client
della chiave attuale, aspetta la rete e poi fa `keys.markVerified(provider, clock())`, che segna la chiave **attuale**.
Se intanto la chiave è cambiata, la nuova risulta verificata con l'esito della vecchia. L'engine non l'ho toccato. Nel
caricatore la verifica si ferma prima di ogni scrittura: una chiamata sospesa sulla rete si ferma alla cancellazione, e
dopo la rete `verify` chiama altre funzioni sospese (`catalogs.save`, `settings.markModelsRefreshed`) prima di
`markVerified`. Resta un caso stretto: una verifica che non si ferma in 2 s (una chiamata che non ascolta la
cancellazione) e poi arriva a `markVerified`. La correzione vera è nell'engine:
`verify` dovrebbe segnare la chiave che ha verificato, per esempio confrontandola prima di scrivere.

### D5 · L'avviso legato all'archivio

`RecoveryNotice` ha `archive`, la quinta riga del file dell'avviso. `report` lo etichetta con l'archivio in uso;
`readProblem` mostra solo l'avviso dell'archivio in uso. Un avviso senza la quinta riga (scritto prima di questo giro),
o uno stato che non si legge, lo lasciano vedere com'era prima: meglio un avviso di troppo che uno nascosto. Così, se il processo muore fra `startFreshArchive` e `recovery.dismiss()`, il banner `CORRUPTION_SEEN`
dell'archivio di prima non compare su quello nuovo: resta la storia, che dice dov'è.

### D6 · Lo stato illeggibile

`startFreshArchive` (`db/DatabaseArchive.kt`): se lo stato non si legge, l'elenco «da parte» sono gli archivi
`pampai*.db` presenti nella cartella, in ordine di ultima modifica, e il nome nuovo è libero rispetto a tutti. Prova:
`pampai.db` e `pampai-2.db` presenti, lo stato illeggibile: l'archivio nuovo è `pampai-3.db`, e da parte ci sono gli
altri due.

### D7 · `MainActivity`

`archiveName` si legge in `withContext(Dispatchers.IO)`, anche la costruzione di `FreshStart`, che porta con sé
`DatabaseRecovery`, che legge dei file. Tolta la `notices?.reload()` dopo `confirm`: la fa già `confirm`, su IO. Senza
prova: non ci sono prove Compose della pagina, e la garanzia contro il doppio sì sta in `DataStartup`, che è provato.

### D8 · Il registro, i rinvii, `AlarmManager`

- **`CopyRegistry.read`.** Accetta righe di 5 o 6 campi. Il nome dev'essere quello di una copia
  (`<archivio>.v<n|x>-backup…` o `-grezza…`, senza suffissi laterali) e il tipo `controllata` o `grezza`. Se no,
  lancia: il registro non vale, quindi niente riuso né rotazione, come per un registro illeggibile.
- **I rinvii in sospeso.** Le righe sono `id|azione|ora|archivio`; quelle di tre campi (secondo giro) valgono
  `pampai.db`. `all`, `put` e `remove` lavorano sull'archivio in uso, e `rescheduleAll` toglie le righe degli altri
  archivi (`forgetOtherArchives`).
- **`AlarmManager`.** `schedule` e `scheduleSnooze` scrivono l'errore nel registro (`Log.w`).

## Le scelte

1. **D3: per quali cause «Ricomincia».** Il brief dice «solo per una corruzione confermata da SQLite». La verifica di
   Neon chiede di toglierlo agli errori passeggeri, ed è fatto. Restano offerte quattro cause che non sono passeggere:
   - `MIGRATION_FAILED` e `MIGRATION_FAILED_NO_COPY`: una migrazione che con questa PampAI non riesce. Gli errori di I/O
     e la memoria finita durante la migrazione ora sono `OPEN_FAILED`;
   - `ORPHAN_SIDES`: dei file accanto che non tornano;
   - `ARCHIVE_STATE`: uno stato dell'archivio che si legge ma non ha senso.

   Riprovare non le fa passare. Senza «Ricomincia» PampAI resterebbe sulla pagina del fallimento per sempre, e l'unica
   uscita sarebbe cancellare i dati dell'app, cioè tutto. D6 stesso presuppone «Ricomincia» con lo stato illeggibile.
   L'archivio vecchio resta intero, e il dialogo chiede conferma.

   Se vuoi la regola alla lettera è una riga per causa in `DatabaseProblem`. La prova «ricomincia solo per le cause che
   non passano» fissa l'elenco di adesso: va cambiata insieme.

   C'è un rischio che conosco. Una migrazione sbagliata si corregge con un aggiornamento, ma dopo «Ricomincia»
   l'aggiornamento non riapre l'archivio messo da parte: manca ancora una UI per riaprirlo, come scritto nel report del
   secondo giro.
2. **D8: i rinvii legati all'archivio, non ripuliti.** Il brief dava le due strade. Legarli tiene i rinvii anche se il
   processo muore durante il cambio: quelli dell'archivio di prima non valgono comunque, e `rescheduleAll` li toglie al
   giro dopo.
3. **D2: un WAL non riconosciuto dà la grezza, non la fermata.** I suoi byte restano nella grezza. Room poi apre
   l'originale e SQLite scarta quel WAL, come avrebbe fatto comunque. Non c'è niente che SQLite possa leggerci.

## Le prove adattate, e perché

| Prova | Prima | Adesso | Perché |
|---|---|---|---|
| `KeysImportOverlapTest` · clear durante la verifica | «aspetta la fine»: eventi `salvata groq`, `verificata groq`, `tolta …` | «la verifica si ferma»: `salvata groq`, `tolta …` | D4: la verifica non è più nella fila; il `clear` la ferma prima di scrivere |
| `DatabaseCorrectionsTest` · WAL di soli aggiornamenti | ogni copia del `-wal` diventa vuota: la copia controllata doveva accorgersene e rifarsi sull'originale consolidato | solo la **prima** copia del `-wal` diventa vuota; la prova controlla che sia successo, e che la seconda copia (buona) abbia gli aggiornamenti | D2: non si consolida più l'originale, quindi la copia viene dai byte del gruppo. Una copia che perde sempre il WAL ora finisce, giustamente, in una grezza |

**Una rossa corretta dopo, nella fixture.** `SnapshotCopyTest` «pagina interna rovinata e WAL pieno», nel primo giro
completo col codice nuovo, è fallita con «manca la copia grezza»: c'era una copia controllata (`pampai.db.v6-backup`), cioè
SQLite non vedeva la pagina rovinata. L'ho capito con una corsa di diagnosi, che ha dato:
- radice dei ricordi alla pagina 4;
- pagine nel WAL `[1, 2, 4, 5, 30]`;
- per SQLite, `quick_check=[ok]` e 300 ricordi.

Android costruisce SQLite con l'`auto_vacuum`. Creare la tabella `note` (nella fixture, dopo il checkpoint) sposta la
pagina 5 dei ricordi in fondo (alla 30) e riscrive nel WAL la loro radice e la pagina ptrmap. La radice rovinata nel
file principale era quindi coperta da quella buona nel WAL: per SQLite l'archivio era sano, e «Done» era l'esito
giusto. Il codice non c'entrava.

Ora la prova rovina una pagina dei ricordi che il WAL non ha (`pagesInWal`, il numero in testa a ogni frame), in mezzo
al file. Una precondizione (`damagedForSqlite`, su una copia del gruppo) controlla che SQLite veda davvero il danno.
`walV6` è rimasta quella del commit delle rosse.

Il messaggio rosso su `4bf90a1` («dopo la preparazione: i file del gruppo sono cambiati») viene dal primo controllo, e
la pagina scelta non lo cambia: il checkpoint vecchio sull'originale svuota comunque il `-wal`. La rossa però non l'ho
rilanciata sul codice vecchio con la pagina nuova.

`DatabaseBackupTest` «due copie che non passano il controllo» l'avevo segnato da adattare. Col disegno finale non serve:
la copia rovinata non passa il confronto dei byte al primo file, e le copie verso `-backup` restano due.

## Quello che non ho fatto

- Niente prove Compose per i pulsanti spenti (D7 e la UI di D1).
- Niente fsync della cartella dopo le rinomine atomiche: Neon lo nota al punto 3, ma non è fra D1–D8.
- Le prove di Neon al punto 6 («limiti minori nelle prove esistenti») non sono fra D1–D8 e restano com'erano.
