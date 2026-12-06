# F12.pampai.1a · I dati al sicuro — brief

**Prima di tutto leggi per intero `docs/piano-4.0/brief-comune.md`** (le regole comuni), poi questo brief. Il piano è
`docs/piano-4.0/piano.md`: ti servono il § 2.1 («Le difese di oggi, com'erano davvero»), le decisioni PA-02, PA-14,
PA-18, PA-22, PA-23 e la sottofase «F12.pampai.1» (punti 1–4 e 10). Le due critiche che hanno trovato i problemi sono in
`docs/piano-4.0/revisioni/` (rilievi G1, G2, M5 di Opus; G1 di Sol).

## Dove si lavora

- **Worktree: `D:\t3-worktrees\pampai\f12-1a`**, ramo `f12/1a-dati` (nato da `main`). Lavori **solo lì**: la cartella
  `C:\VibeCoded Projects\PampAI` è `main` e non si tocca.
- `local.properties` è già pronto in quel worktree (firma `pampa.*`, e `pampai.buildRoot` su `D:/pampai-build/f12-1a`):
  non stamparlo, non copiarlo, non cambiarlo.
- L'engine resta la 3.0.4 del fork (`engine/` a `4e8c1dc`): **non si tocca**. Il passaggio alla 4.0 è la .1b, dopo di te.

## Il contesto in due righe

PampAI tiene sul telefono chat, memoria, profilo, promemoria e consumi di Alessio, e il backup di Android è spento
(`allowBackup="false"`). Nelle prossime sottofasi il database Room passerà dalla v7 a versioni nuove: oggi la copia di
sicurezza prima di una migrazione si fa **solo** dalla versione 3, e se l'apertura fallisce l'app riparte vuota. Questa
sottofase mette i dati al sicuro **prima** di qualunque cambio di schema, e prepara gli attrezzi per provare tutto senza
mai toccare la PampAI vera di Alessio.

## Cosa fare

1. **Unire il contatore del contesto.** `git merge --no-ff lavoro/contesto-anello` (commit `b6244f2`, due commit sopra
   `9a435ae`, scelti da Alessio il 29/11). `main` ha sopra solo documenti: non ti aspetti conflitti nel codice. Le sue
   prove devono restare verdi.

2. **La copia di sicurezza vera** (`core-assistant/…/di/DatabaseModule.kt`, oggi `backupBeforeMigration` a :106–125 e
   `moveAside` a :128–143):
   - prima che Room apra il database, se la versione sul disco (`user_version`, letta come oggi) è **più vecchia** di
     quella dell'app (`PAMPAI_DB_VERSION`, oggi 7), si fa la copia `pampai.db.v<versione>-backup` (più `-wal` e `-shm`
     se ci sono). Per la versione 3 il nome resta `pampai.db.v3-backup`, come oggi: la regola nuova lo generalizza;
   - la copia si **controlla** dopo averla scritta (si apre in sola lettura e si rilegge `user_version`, e i dati nel WAL
     ci sono); una copia che non passa il controllo si toglie e si ritenta una volta;
   - si tengono le **ultime due** copie del nuovo schema; `pampai.db.v3-backup`, se c'è, non si tocca;
   - se la copia non si riesce a fare (disco pieno), si registra un avviso per la UI (`DatabaseRecovery`) e si va avanti
     come oggi;
   - **`moveAside`**: oggi, se rinominare fallisce, copia e poi cancella l'originale anche se la copia è fallita
     (:136–139). Mai più: l'originale si cancella solo dopo una copia controllata; se non si può né rinominare né
     copiare, l'originale resta dov'è e l'avviso lo dice;
   - rendi le funzioni provabili (per esempio la versione di destinazione e le operazioni sui file come parametri).

3. **Il primo accesso al database fuori dal filo principale.** Oggi il database si apre subito, quando Hilt lo inietta
   (`DatabaseModule.kt:40–56`): se lo inietta qualcosa di `PampaiApplication` (`researchScheduler`, `remoteCatalogs`,
   `modelsMaintenance`…), apertura e migrazione girano sul filo principale; dalla .4a potrebbe farlo anche il provider
   dell'ospite, su un filo di Binder. Guarda chi lo inietta per primo e rendi pigro (`dagger.Lazy`/`Provider`) quello
   che serve, così la prima apertura avviene dentro l'avvio dei dati (punto 4), su IO. Conserva la regola di oggi:
   l'apertura avviene in **un punto solo**, dove un errore di migrazione si vede.

4. **L'avvio unico dei dati** (PA-22), lo scheletro:
   - un `DataStartup` (singleton in `core-assistant`) con `suspend fun ensureStarted()`: gira **una volta per processo**,
     sotto un lucchetto, anche se lo chiamano in tanti insieme; esegue in ordine dei **passi** idempotenti (un'interfaccia,
     registrati con Hilt), ognuno col suo segno «fatto» salvato, e dà uno stato osservabile (in corso / pronto / fallito
     con l'avviso);
   - il primo passo è l'apertura del database (copia, migrazione, apertura) su IO; per ora non ci sono altri passi veri
     (la .1b aggiunge la preferenza di «Solo modelli gratuiti», la .3 la memoria e il profilo, la .12 i promemoria):
     mettine uno di prova solo nei test;
   - lo chiamano tutte le porte da cui parte il processo: `PampaiApplication.onCreate` (in background), il
     `BootReceiver`, i worker (`ResearchWorker`) e i ricevitori dei promemoria prima di lavorare; la .4a lo chiamerà dal
     provider dell'ospite;
   - prove: due chiamate insieme eseguono i passi una volta sola; un passo che fallisce non segna «fatto» e si ritenta
     al prossimo avvio; il database si apre fuori dal filo principale.

5. **La variante «prova»** (PA-23), in `app/build.gradle`:
   - un tipo di build `prova` come la `release` (`initWith release`: R8 acceso, risorse ridotte, `proguard-rules.pro`),
     col pacchetto `dev.pampa.pampai.debug` (`applicationIdSuffix '.debug'`), `versionNameSuffix '-prova'`, la stessa
     firma della release (`pampa.jks` se c'è, se no quella di debug come oggi), non `debuggable`;
     `matchingFallbacks = ['release']` dove serve per i moduli;
   - il nome «PampAI debug» come la build `debug` (la stessa risorsa, senza copiarla due volte);
   - **un'icona riconoscibile come diversa** per `debug` e `prova` (per esempio lo sfondo dell'icona adattiva di un
     altro colore ben visibile): due icone uguali si confondono, ed è già successo. Nella .6 l'icona vera diventerà la
     Perla di Aria e questa si rifarà;
   - un campo `BuildConfig.TEST_VARIANT` vero in `debug` e `prova`, falso in `release`;
   - le regole di R8: la `prova` deve compilare e il suo APK deve contenere quello che serve a Hilt, Room,
     kotlinx.serialization, WorkManager e ai provider; se mancano regole, aggiungile a `proguard-rules.pro` (valgono
     anche per la release).

6. **Il caricatore delle chiavi di prova** (PA-18), solo nella build `debug` (`app/src/debug/`, come `FaultReceiver`):
   - un ricevitore `KeysImportReceiver`, azione `dev.pampa.pampai.debug.KEYS`, `exported="true"` con
     `android:permission="android.permission.DUMP"` (lo manda solo la shell di adb, come il ricevitore dei guasti);
   - `op=import`: legge `files/keys-import.json` dalla cartella dell'app (l'orchestratore lo scrive con
     `adb shell run-as dev.pampa.pampai.debug sh -c 'cat > files/keys-import.json'` passando il file su stdin, così la
     chiave non compare mai in una riga di comando), con un oggetto `{"groq": "…", "gemini": "…", "openrouter": "…"}`
     (anche solo alcuni); salva le chiavi con la stessa strada dell'onboarding (`AiKeyStore` dell'engine) e poi le fa
     verificare come fa l'app; **cancella il file sempre**, anche se qualcosa va storto; nei registri solo quali servizi
     ha caricato, mai i valori;
   - `op=clear`: toglie tutte le chiavi;
   - il KDoc spiega l'uso come quello di `FaultReceiver`;
   - prove (Robolectric): il file sparisce dopo un import riuscito e dopo uno fallito (JSON rotto); nessun valore nei
     registri; `clear` toglie tutto. **Le chiavi finte delle prove non hanno la forma di una chiave vera**: testi come
     `chiave-di-prova-groq`.

## Cosa non fare

- Niente engine nuovo, niente `strictToolExecution`, `RECORD_AUDIO`, stili, «Solo modelli gratuiti», lingua, deprecati:
  sono della .1b.
- Niente cambi allo schema di Room (la versione resta 7) e niente migrazioni nuove.
- Niente emulatore e niente dispositivi: il giro della variante `prova` sull'emulatore lo fa l'orchestratore dopo.
- Niente push, niente modifiche a `main` o ad altri worktree.

## Le build

Dalla coda `gradle-slots` (vedi il brief comune), lanciate **da dentro il worktree**. Prima una build mirata, poi alla
fine il giro intero:
`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva`.
Stima onesta (il giro intero di PampAI dura sui 15–25 minuti a PC libero).

## Quando è finita

- Le prove di oggi verdi (con quelle dell'anello: 331 in `core-assistant` e 80 in `feature-assistant` sul ramo
  dell'anello, più le 16 di `app`), e le prove nuove verdi; per ogni difetto corretto (la copia solo dalla v3, `moveAside`
  che cancella) una prova **rossa sul codice di prima** e verde dopo.
- `:app:assembleDebug` e `:app:assembleProva` riusciti; dimmi dove sono gli APK e il loro SHA-256.
- Il report in `docs/piano-4.0/F1a-report.md` nel ramo, come dice il brief comune (commit, prove ed esiti, ogni
  fallimento, scostamenti, difetti dell'engine trovati, cosa non hai verificato).
- Commit in italiano sul ramo `f12/1a-dati`, con `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
