# F12.pampai.1a · I dati al sicuro — report

Ramo `f12/1a-dati`, worktree `D:\t3-worktrees\pampai\f12-1a`. Engine non toccato (`engine/` resta a `4e8c1dc`),
schema di Room non toccato (resta la versione 7), niente dispositivi, niente push.

## In breve

- Prima di una migrazione si fa sempre una **copia controllata** del database (non più solo dalla versione 3); se
  l'apertura fallisce, i file si mettono da parte **senza mai cancellare l'originale** prima di averne una copia
  identica.
- Trovato e corretto un **terzo difetto**, più grave dei due delle critiche: davanti a un file rovinato Android
  **cancellava il database** da solo, per due strade (la lettura della versione prima della copia, già nel codice di
  prima, e l'`onCorruption` di serie di Room), e l'app ripartiva vuota senza copia e senza avviso.
- Il database si apre in **un punto solo**, dentro il nuovo **avvio unico dei dati** (`DataStartup`), su IO e non più
  sul filo principale.
- La variante **`prova`** (release ridotta da R8 col pacchetto `.debug`) compila; debug e prova hanno un'icona da
  cantiere arancio, ben diversa da quella vera.
- Il **caricatore delle chiavi di prova** c'è solo nella build `debug`; il file con le chiavi si cancella sempre.
- Prove del giro finale tutte verdi: `core-assistant` 356 su 356, `feature-assistant` 90 su 90, `app` 25 su 25;
  `assembleDebug` e `assembleProva` riusciti. Ogni difetto corretto ha la sua prova rossa prima della correzione
  (come, sotto in «Prove ed esiti»).

## Commit

| Commit | Contenuto |
|---|---|
| `3be4f3e` | Unito `lavoro/contesto-anello` (`git merge --no-ff`, nessun conflitto). |
| `6c779fa` | Le due prove rosse delle critiche (`DatabaseDefectsTest`) sul codice di prima; `moveAside` diventa `internal` per poterla provare. |
| `b42fa02` | Il database al sicuro: copia vera, `moveAside` sicura, il file rovinato che resta, i tre tipi di avviso. |
| `2a171fc` | `DataStartup` e il database aperto fuori dal filo principale; le porte lo chiamano. |
| `b98cb67` | La variante `prova`, il nome e l'icona delle build di prova, `BuildConfig.TEST_VARIANT`. |
| `3c1f7a1` | `KeysImportReceiver` con le sue prove. |
| (l'ultimo) | Questo report. |

## Cosa del brief è coperto, e come l'ho provato

### 1. Il contatore del contesto

Unito con `git merge --no-ff lavoro/contesto-anello` (`3be4f3e`), senza conflitti. Le sue prove sono nel giro finale e
sono verdi.

### 2. La copia di sicurezza vera (`di/DatabaseSafety.kt`, `di/DatabaseModule.kt`)

- **Quando.** `backupBeforeMigration` legge `user_version` (in sola lettura, o dall'intestazione se SQLite non apre il
  file) e fa la copia quando la versione sul disco è **diversa** da `PAMPAI_DB_VERSION` (più vecchia: migrazione; più
  nuova: vedi gli scostamenti). Il nome è `pampai.db.v<versione>-backup`, con `-wal`, `-shm` e `-journal` se ci sono;
  per la 3 resta `pampai.db.v3-backup`.
- **Il controllo.** La copia si scrive su un nome temporaneo (`….tmp`), si apre in sola lettura e si confronta con
  l'originale: la stessa `user_version` e lo stesso numero di righe in ogni tabella, **WAL compreso** (le righe che
  stanno solo nel WAL devono esserci). Se l'originale non si apre, si confrontano l'intestazione e i byte. Una copia
  che non passa si toglie e si ritenta **una volta**; solo una copia buona prende il nome vero (prima i file accanto,
  il database per ultimo).
- **Quante.** Si tengono le **ultime due**; `pampai.db.v3-backup` non si tocca mai; una copia già fatta non si
  sovrascrive (la nuova prende il nome `….v<N>-backup.<ora>`).
- **Disco pieno.** Niente copia: un avviso «Copia di sicurezza non riuscita» in `DatabaseRecovery` e si va avanti come
  prima. Un avviso di questo tipo non copre un avviso più grave già aperto.
- **`moveAside`.** Per ogni file (database, `-wal`, `-shm`, `-journal`) prova a rinominarlo; se non si può, lo copia e
  controlla che la copia abbia gli stessi byte. Gli originali si cancellano **solo alla fine**, quando tutti hanno una
  copia identica. Se un file non si sposta né si copia, o un originale copiato non si cancella, **tutto torna com'era**
  (le copie a metà si tolgono, solo se l'originale c'è ancora con gli stessi byte) e l'avviso «Conversazioni non
  leggibili» dice che il database è rimasto al suo posto. Prima, in quel caso, l'originale si cancellava anche con la
  copia fallita.
- **Il terzo difetto (trovato lavorando).** Un file rovinato non arrivava mai a `moveAside`: lo cancellava Android,
  e l'apertura «riusciva» su un database nuovo e vuoto. L'app ripartiva vuota, senza copia e senza avviso. Le strade
  erano due, tutte e due davanti a SQLite che dice «corrotto» («file is not a database»):
  1. **la lettura della versione prima della copia.** Apriva il file in sola lettura senza gestore d'errore, quindi con
     `DefaultDatabaseErrorHandler`, che cancella il file. Era già così nel codice di prima (`DatabaseModule.kt:112` su
     `3be4f3e`), a ogni avvio. Ora le letture passano da `openReadOnly` (`DatabaseSafety.kt`), con un gestore che lo
     scrive nel registro e basta;
  2. **l'open helper di Room.** Android chiama `onCorruption` del suo callback, e quello di serie di
     `SupportSQLiteOpenHelper.Callback` (Room non lo ridefinisce) cancella il file con WAL e giornale. Ora
     `KeepCorruptOpenHelperFactory` (`DatabaseModule.kt`) passa a Room il suo open helper di sempre, con un
     `onCorruption` che lo scrive nel registro e basta. Vale anche per un file rovinato scoperto durante una query:
     l'errore va a chi l'ha fatta, ma il file resta.

  Ora l'errore arriva a `openDatabase`, che mette i file da parte e lo dice alla UI. Ho controllato anche il ripiego di
  `FrameworkSQLiteOpenHelper` (androidx.sqlite 2.6.2), che dopo due aperture fallite può chiamare
  `context.deleteDatabase`: lo fa solo con `allowDataLossOnRecovery` acceso, e Room non lo accende. Una prova
  diagnostica temporanea (un errore SQLite in `onOpen`) lo conferma: il file resta. Collegato al G1 di Opus: il
  passaggio della memoria della .3 avrebbe girato su una tabella vuota anche in questo caso.
- **Provabili.** `backupBeforeMigration(file, versioneDestinazione, ora, operazioniSuiFile, quante)`,
  `moveAside(file, ora, operazioniSuiFile)` e `openDatabase(context, recovery, versioneDestinazione, operazioniSuiFile,
  ora)`. Le operazioni sui file (`DatabaseFiles`: rinominare, copiare, cancellare) si sostituiscono nelle prove per
  simulare il disco pieno, un file che non si rinomina, una copia rovinata. Le firme di prima restano.
- **`DatabaseRecovery`.** Tre tipi di avviso (`RESET` «Conversazioni ripartite da zero», `KEPT_IN_PLACE`
  «Conversazioni non leggibili», `BACKUP_FAILED` «Copia di sicurezza non riuscita»), ognuno col suo titolo e testo,
  che `ChatRoute` mostra. Il file `.recovered` ha una riga in più col tipo; uno scritto dalla versione di prima si legge
  ancora (vale `RESET`).

Prove: `DatabaseDefectsTest` (4), `KeepCorruptOpenHelperTest` (1) e `DatabaseBackupTest` (14), Robolectric con
SQLite vero, righe inventate ma realistiche (conversazioni, messaggi, ricordi, una riga che sembra una chiave ma non ne
ha la forma), database in WAL con righe solo nel WAL:

- un database rovinato non si cancella, si mette da parte (dall'apertura di sempre, `provideDatabase`);
- leggere la versione prima della copia non cancella un file rovinato;
- l'open helper di Room lascia un file rovinato com'era, byte per byte, e l'apertura fallisce;
- una v7 in WAL: la copia ha anche le righe che stanno solo nel WAL;
- una copia senza il WAL non passa il controllo: si toglie, si ritenta una volta e si dice;
- una copia rovinata si toglie e la seconda, buona, prende il nome vero;
- disco pieno: niente copia, un avviso per la UI e il database si apre lo stesso;
- una versione più nuova di quella dell'app si copia prima che Room cancelli tutto;
- alla versione dell'app, o senza database, non si copia niente;
- si tengono le ultime due copie, una copia fatta non si sovrascrive, la v3 non si tocca;
- `moveAside`: se rinominare non si può si copia, si controlla e solo allora si cancella; né rinominato né copiato:
  l'originale resta intero e senza copie a metà; il database spostato torna indietro se il suo WAL non si sposta; un
  originale copiato che non si cancella: tutto torna com'era;
- apertura fallita e file bloccato: l'avviso dice che è rimasto al suo posto;
- una migrazione andata male e il ripristino dalla copia (il giro intero: copia, migrazione rotta, file da parte,
  avviso, e la copia si riapre con tutte le righe);
- un avviso «copia non riuscita» non copre uno più grave, e un avviso del formato di prima si legge ancora.

### 3. Il primo accesso al database fuori dal filo principale

Chi apriva il database all'iniezione, sul filo principale:

- `PampaiApplication.researchScheduler` (`ResearchScheduler` → `DurableFoundation` → `PampaiDatabase`), iniettato in
  `super.onCreate()`: era lui il primo, a ogni avvio del processo;
- `MainActivity.runtime` (`AssistantRuntime` → `ConversationsRepository` → DAO);
- `ReminderReceiver` e `BootReceiver` (`ReminderRepository` → `ReminderDao`).

Ora sono `dagger.Lazy` e si toccano solo dopo `ensureStarted()`. `ResearchWorkerFactory` aveva già un `Provider`.
L'apertura resta in **un punto solo** (`DatabaseModule.provideDatabase` → `openDatabase`), chiamato la prima volta dal
passo «database» di `DataStartup`, su IO. Se qualcuno lo chiede comunque sul filo principale, il registro lo dice
(`PampaiDatabase`: «il database si apre sul filo principale»).

Prove: `DataStartupTest` «il database si apre fuori dal filo principale» (il passo vero, col database vero, apre il
database su un filo che non è quello principale); `DataStartupWiringTest` (in `app`) controlla per riflessione che i
campi iniettati in `PampaiApplication` e `MainActivity` siano solo di tipi che non aprono il database, o pigri.

### 4. L'avvio unico dei dati (`startup/DataStartup.kt`)

- `DataStartup`, singleton di `core-assistant`, con `suspend fun ensureStarted()`: un solo lavoro (`Deferred`) per
  processo, nel suo scope su IO; chi chiama mentre gira aspetta lo stesso giro, chi chiama dopo ha subito l'esito, e
  se chi chiama viene cancellato il giro va avanti.
- I passi (`DataStartupStep`: `key`, `order`, `once`, `run`) si registrano con `@Binds @IntoSet` e girano in ordine. Il
  segno «fatto» dei passi `once` sta in un file di preferenze suo (`pampai_avvio_dati`, scritto con `commit`), fuori dal
  database. Un passo che fallisce non segna niente, ferma quelli dopo e si ritenta al prossimo avvio del processo.
- Lo stato si osserva (`state`: non partito, in corso, pronto, fallito con il passo e l'avviso).
- Il primo passo è `DatabaseStartupStep` (copia, migrazione, apertura); si rifà a ogni processo. Nessun altro passo
  vero: quello di prova sta solo nei test.
- Lo chiamano: `PampaiApplication.onCreate` (in background, e solo dopo parte la ricerca programmata), `MainActivity`
  (le pagine si disegnano dopo; il runtime si tocca solo dopo), `BootReceiver`, `ReminderReceiver`, `ResearchWorker`,
  e il caricatore delle chiavi.

Prove (`DataStartupTest`, Robolectric): due chiamate insieme eseguono i passi una volta sola; i passi girano in ordine;
un passo fallito non segna «fatto», ferma quelli dopo e al processo dopo si ritenta; un passo «per processo» si rifà
ogni volta; i segni restano su disco fra un processo e l'altro; il database si apre fuori dal filo principale.

### 5. La variante `prova` (`app/build.gradle`)

- `prova { initWith release; applicationIdSuffix '.debug'; versionNameSuffix '-prova'; debuggable false;
  matchingFallbacks = ['release'] }`: R8, risorse ridotte, le stesse regole e la stessa firma della release.
- Il nome «PampAI debug» è la stessa risorsa per debug e prova: spostata da `src/debug/res` a `src/diProva/res`, che
  entrambe usano (`sourceSets`), senza copie.
- L'icona di debug e prova: sfondo arancio da cantiere a strisce diagonali al posto dell'ametista, e un triangolo
  bianco accanto alla lettera di sempre (che non è copiata: il primo piano la riusa e ci mette sopra il segno).
- `BuildConfig.TEST_VARIANT`: vero in debug e prova, falso in release.
- R8: **nessuna regola aggiunta**, perché non ne manca nessuna. La `prova` compila (`minifyProvaWithR8` senza classi
  mancanti), e nel suo APK ho controllato:
  - manifest: pacchetto `dev.pampa.pampai.debug`, versione `1.4.0-prova`, `debuggable` falso, nome «PampAI debug»,
    l'icona adattiva che punta al primo piano e allo sfondo da cantiere;
  - classi presenti (con `apkanalyzer`; `-dontobfuscate` lascia i nomi): il grafo di Hilt
    (`DaggerPampaiApplication_HiltComponents_SingletonC$SingletonCImpl`, `PampaiApplication_GeneratedInjector`),
    `PampaiDatabase_Impl` e `WorkDatabase_Impl` (Room), `ResearchWorker` e `ResearchWorkerFactory`, `DataStartup`,
    `DatabaseStartupStep` e `PreferencesDataStartupMarks`, `BootReceiver` e `ReminderReceiver`, `FileProvider` e
    `InitializationProvider`, 16 classi `$$serializer` di kotlinx.serialization. Ci sono anche le stringhe delle due
    correzioni del file rovinato: R8 ha unito `KeepCorruptOpenHelperFactory` a un'altra classe, ma il codice c'è;
  - `KeysImportReceiver` e `FaultReceiver` **non ci sono**, né nel manifest né nel codice;
  - firma: la stessa di `debug`, e non è la chiave di debug di Android: è la chiave vera, come la release (non ho
    stampato l'impronta).

  Che il codice ridotto **funzioni** si vede solo facendolo girare: è il giro sull'emulatore dell'orchestratore.

### 6. Il caricatore delle chiavi di prova (`app/src/debug/…/KeysImportReceiver.kt`)

- Azione `dev.pampa.pampai.debug.KEYS`, `exported="true"` con `android:permission="android.permission.DUMP"`, solo nel
  manifest di `src/debug`. Il KDoc spiega l'uso come quello di `FaultReceiver` (scrivere il file con `run-as` da stdin,
  i due broadcast, il registro).
- `op=import`: legge `files/keys-import.json` (al massimo 16 KB) e **lo cancella nel `finally`**, prima di tutto il
  resto; se Android non lo lascia cancellare, lo svuota. Poi salva ogni chiave con `AiKeyStore.set` e la verifica con
  `AiKeyVerifier.verify`, come l'onboarding; un servizio che non risponde non ferma gli altri. Prima di toccare le
  chiavi chiama `DataStartup.ensureStarted()`, come ogni porta.
- `op=clear`: toglie la chiave di ogni servizio (e un file rimasto).
- Nel registro (tag `KeysImport`) e nella risposta ad adb: solo i nomi dei servizi e l'esito («verificata», «non
  valida», «non verificata»), mai un valore. Degli errori si scrive solo il tipo, perché il messaggio di un JSON rotto
  ripete il testo.

Prove (`KeysImportReceiverTest`, Robolectric, con l'`AiKeyStore` vero dell'engine su un file suo e una cifratura
finta): import riuscito (il file sparisce, le chiavi arrivano, si verificano); JSON rotto (il file sparisce, nessuna
chiave); lo store che non si raggiunge (il file sparisce lo stesso); voci sconosciute o non di testo ignorate; senza
file non fa niente; `clear` toglie tutto; un'operazione sconosciuta non tocca niente. In ognuna, nessun registro di
nessun tag contiene un pezzo di chiave. Le chiavi finte sono testi come `chiave-di-prova-groq`.

## Prove ed esiti

### Le rosse sul codice di prima

- **Giro rosso** (`6c779fa`, codice di prima più le sole prove; `:core-assistant:testDebugUnitTest --tests
  *DatabaseDefectsTest`, 245 s): 2 prove, **2 fallite**, come dovevano:
  - «prima di una migrazione la copia si fa anche da una versione diversa dalla 3»: `AssertionError: nessuna copia:
    [pampai.db]`;
  - «se non si riesce né a spostare né a copiare, l'originale non si perde»: `AssertionError: l'originale e' sparito:
    [pampai.db.broken-1000]`.
- **Il file rovinato**, in tre passi:
  - giro 2 (copia e `moveAside` nuove, nessuna delle due correzioni): 3 prove fallite, tutte per questo difetto:
    `DatabaseDefectsTest` «un database rovinato non si cancella, si mette da parte» (`il file rovinato e' stato
    cancellato: [pampai.db]`); `DatabaseBackupTest` «una migrazione andata male e il ripristino dalla copia»
    (`expected:<RESET> but was:<null>`: nessun avviso, il file era stato sostituito in silenzio); `DatabaseBackupTest`
    «apertura fallita e file bloccato» (`l'originale non c'e' piu'`);
  - giro 3 e giro diagnostico (corretto l'open helper di Room, non ancora la lettura della versione): le stesse 3
    prove ancora rosse, con gli stessi messaggi. La prova diagnostica temporanea (tolta prima del commit) ha mostrato
    chi cancellava. Con il callback di serie, l'open helper da solo e Room di serie cancellano il file
    (`W/SupportSQLite: deleting the database file`); Room con `KeepCorruptOpenHelperFactory` no
    (`file=[diagnosi-c.db] esiste=true rovinato=true`). Quindi il file lo cancellava prima la lettura della versione.
    Il caso dell'open helper da solo, col callback di serie, è la prova rossa di `KeepCorruptOpenHelperTest`: lo stesso
    file, la stessa apertura, e il file sparisce;
  - giro rosso 2 (tutto corretto tranne il gestore della lettura in sola lettura, rimesso a `null` come nel codice di
    prima): `DatabaseDefectsTest` 4 prove, **2 fallite**: «un database rovinato non si cancella, si mette da parte»
    (`il file rovinato e' stato cancellato: [pampai.db]`) e «leggere la versione prima della copia non cancella un file
    rovinato» (`il file rovinato e' stato cancellato: []`). `KeepCorruptOpenHelperTest` verde. Poi il gestore è tornato
    al suo posto.

### Gli altri fallimenti nei giri intermedi

- Giro 2: in `app` la classe `KeysImportReceiverTest` non partiva (`Method un'operazione sconosciuta non tocca niente()
  should be void`): l'ultima riga della prova restituiva un `Boolean`. Errore mio nella prova, corretto.
- Giro 2: tutte le altre prove di `core-assistant` (354 meno le 3 qui sopra) e di `app` verdi.
- Giro 3: `core-assistant` 354 prove, 3 fallite (le tre del file rovinato, sopra); `feature-assistant` 90 su 90; `app`
  25 su 25; `assembleDebug` e `assembleProva` riusciti.

### Il giro finale

Giro 4, dalla coda `gradle-slots` e dal worktree:
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
:app:assembleProva --continue`, **BUILD SUCCESSFUL** in 532 s.

| Modulo | Prove | Fallite | Note |
|---|---|---|---|
| `core-assistant` | 356 | 0 | le 331 dell'anello più 25 nuove: `DatabaseBackupTest` 14, `DataStartupTest` 6, `DatabaseDefectsTest` 4, `KeepCorruptOpenHelperTest` 1 |
| `feature-assistant` | 90 | 0 | il brief ne aspettava 80; non ho toccato le sue prove |
| `app` | 25 | 0 | le 16 di `FaultInjectorTest`, più `KeysImportReceiverTest` 7 e `DataStartupWiringTest` 2 |

Nessuna prova saltata. `assembleDebug` e `assembleProva` riusciti.

## Scostamenti, col motivo

- **La copia si fa anche quando la versione sul disco è più nuova** di quella dell'app (il brief dice «più vecchia»).
  In quel caso Room cancella tutte le tabelle (`fallbackToDestructiveMigrationOnDowngrade`): è proprio il ritorno
  indietro del G2 di Opus, e senza copia le conversazioni si perdono. La regola resta «una copia ogni volta che la
  versione cambia».
- **Anche il `-journal`** si copia e si sposta (il brief dice `-wal` e `-shm`): se il database non è in WAL, il giornale
  di una transazione a metà fa parte dei dati.
- **Il terzo difetto** (il file rovinato cancellato da Android) non era nel brief: l'ho corretto perché è lo stesso
  rischio del punto 2, il database cancellato senza copia. Ha le sue prove rosse.
- **`KeepCorruptOpenHelperFactory` è un open helper di Room fatto da noi**, sottile: passa tutto al callback di Room
  tranne `onCorruption`. Se una versione futura di Room cambia il callback, la prova `KeepCorruptOpenHelperTest` e
  quelle del giro intero lo dicono.
- **File toccati fuori dalla lista del brief:**
  - `MainActivity.kt`: iniettava `AssistantRuntime`, che apre il database sul filo principale;
  - `feature-assistant/…/chat/ChatRoute.kt` (6 righe): il banner usa titolo e testo dell'avviso;
  - `ResearchConsumerTest.kt` e `ResearchSchedulerTest.kt` (una riga ciascuna): `ResearchWorker` ha un argomento in
    più (`DataStartup`);
  - `app/build.gradle`: oltre alla variante, le dipendenze di prova Robolectric in `app` e
    `unitTests.includeAndroidResources` (servono al caricatore delle chiavi).
- **`strings.xml` di debug** non è più in `src/debug/res`: è in `src/diProva/res` con l'icona, così debug e prova usano
  la stessa risorsa.
- **Le pagine dell'app aspettano l'avvio dei dati**: il primo fotogramma vuoto (che c'era già, per leggere le
  impostazioni) dura un attimo di più, e dopo un aggiornamento con migrazione dura quanto la migrazione.

## Difetti residui e richieste all'orchestratore

- **`PampaiSession` prende il runtime sul filo principale** (`app/src/main/kotlin/dev/pampa/pampai/assist/PampaiSession.kt:55`,
  `entry.runtime()` nel costruttore). Se il processo parte dal gesto dell'assistente, l'applicazione avvia
  `DataStartup` in background, ma la sessione chiede `AssistantRuntime` subito: o aspetta sul lucchetto di Dagger che
  l'apertura finisca, o apre lei il database, sul filo principale. Non l'ho cambiato: la sessione usa il runtime in
  modo sincrono in `onShow`, e farla aspettare vuol dire rivedere il flusso dell'overlay (.8). Il registro lo segnala
  con la riga «il database si apre sul filo principale».
- **`AssistantForegroundService`** inietta `AssistantRuntime` (`core-assistant/…/service/AssistantForegroundService.kt:32`)
  ma parte solo dal runtime, cioè dopo l'app o la sessione: non è una porta da cui parte il processo, e non chiama
  `DataStartup`. Se diventerà una porta, andrà aggiunto.
- **Il provider dell'ospite** (.4a) dovrà chiamare `ensureStarted()` e rispondere «non pronta» finché lo stato non è
  `Ready`: lo stato c'è già.
- **Nessun difetto dell'engine trovato.**

## Gli APK

Dal giro 4, nella cartella di build del worktree:

| Variante | File | SHA-256 |
|---|---|---|
| `debug` | `D:\pampai-build\f12-1a\app\outputs\apk\debug\app-debug.apk` (101 MB) | `78071db2a54b36223e92ae7f5121d39ab9dbb3a5808f802ca5e5034b263c264a` |
| `prova` | `D:\pampai-build\f12-1a\app\outputs\apk\prova\app-prova.apk` (15 MB) | `5698c6a9bb2d275b7f08cacd068d2f7693b52d385819ce4d6e518b16418c1959` |

Tutte e due col pacchetto `dev.pampa.pampai.debug`, `versionCode` 11 e la stessa firma (`apksigner verify` riuscito).
Il caricatore delle chiavi c'è solo nella `debug`. Non le ho installate.

## Cosa non ho verificato

- Nessuna prova strumentata e nessun dispositivo, come dice il brief: la variante `prova` non l'ho installata né
  aperta; il giro sull'emulatore è dell'orchestratore. Che il codice ridotto da R8 funzioni (Hilt, Room, la
  serializzazione, WorkManager, i provider) l'ho controllato solo guardando dentro l'APK, non facendolo girare.
- Che l'applicazione vera non apra il database sul filo principale l'ho provato solo con il controllo per riflessione
  dei campi iniettati e con la riga di registro: nessuna prova avvia il grafo di Hilt intero.
- `KeysImportReceiver` l'ho provato chiamando `handle` direttamente: il broadcast vero da adb, il permesso `DUMP` e
  `run-as` non li ho provati.
- Il disco pieno vero: l'ho simulato con le operazioni sui file finte.
- Le prove rosse dei difetti le ho fatte girare sul codice di prima per i due delle critiche (`6c779fa`). Per il file
  rovinato le ho fatte girare sul codice nuovo con la correzione tolta (giro 2, giro rosso 2) e con la diagnosi:
  non sul codice di `3be4f3e`, dove la lettura della versione è la stessa (`DatabaseModule.kt:112`).
- Un file rovinato **dopo** l'apertura, durante una query: lo copre `KeepCorruptOpenHelperFactory` (lo stesso
  `onCorruption`), ma non ho una prova di quel caso.
- L'icona l'ho controllata solo leggendo gli XML e guardando che l'APK li contenga, non a schermo.

## Risorse

Nessun emulatore, nessun dispositivo. Build solo dalla coda `gradle-slots`, lanciate dal worktree. `local.properties`
non stampato, non copiato, non cambiato.
