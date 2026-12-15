# F12.pampai.5a · Verifica 2 (Sonnet) — la trascrizione lunga per Pampa Notes (il motore)

Ramo `f12/5a-trascrizione`, commit `46e96f89` (giro 2; il giro 1 era su `c64ec633`, correzioni = `git diff c640bea4..46e96f89`),
engine `2f13ea06` (sottomodulo pulito). Revisione **in sola lettura**: nessuna build, nessuna prova lanciata, nessun
dispositivo, nessun commit. Letti per intero: `brief-comune.md`, `F5a-brief.md`, i due verbali del giro 1, il report con la
sezione «Correzioni giro 1»; tutto il codice nuovo di PampAI della 5a (lavori, trascrittore, preparatore, codec, eventi,
lavoratore, fogli, ospite, Activity del consenso, coordinatore delle revoche, tabelle Room e `16.json`); le prove citate dalla
tabella dei rilievi che ho aperto una per una (sotto, colonna «La prova fallirebbe senza la correzione?»); nell'engine
`AiAssistTranscribeHost.kt` (attach, accept, save, settleFailure, finish/stripped, sweep, runWorker, step, prepare,
nextAttempt, status), `AiAssistTranscribeJobs.kt` (`AiAssistCloudFailure`), `AiAssistTranscribeSettlement.kt`
(`withoutContent`), `AiAssistConsent.kt` (`begin`, `answer`, `needsOf`), `TranscriptionModels.kt`.

## Verdetto: **SI UNISCE**

Tutti i bloccanti e i «da correggere» dei due verbali del giro 1 sono chiusi nel codice (due solo in parte, vedi tabella:
Astra C-1 e Opus C-3 con un limite noto). Non ho trovato bloccanti nuovi: la nuova forma delle righe in Room (stato piccolo +
pagine da 128 KiB), il collegamento tentativo → richiesta (un solo tentativo fisico, correlato a `executionId`), i risvegli
del lavoratore, la migrazione 15 → 16 rifatta e il foglio del consenso con `needsOf` reggono alla lettura. I punti nuovi sono
quattro «da correggere» (nessuno tocca i soldi o la ripresa) e undici note. Restano da fare, **prima del rilascio e non prima
dell'unione**, le prove sul Tab S9 che il report stesso elenca (codec Android vero, `onTimeout`, lezione da 2 ore, riavvii):
non le ho potute verificare e non sono sostituibili da una lettura.

---

## 1. I rilievi del giro 1

«Prova» = la prova di regressione citata dal report. Ho aperto il corpo di quelle marcate **sì**; per le altre ho letto nome,
firma e le asserzioni che si vedono dal sorgente, e lo dico.

### Verbale Opus

| Sigla | Esito | Dove è chiuso | La prova fallirebbe senza la correzione? |
|---|---|---|---|
| B-1 riga unica oltre la `CursorWindow` | **chiuso** | `TranscribeTables.kt:128-170` (stato piccolo + `assist_transcribe_pieces`, pagine ≤128 KiB), `PampaiTranscribeJobs.kt:54-75` (`read`: testo caricato su richiesta, `DeferredList`), `:88-105` (`append`: pezzi nuovi nella stessa transazione del saldo, `released` → `clearPieces`), `TranscribeJobCodec.kt:55-96` (`body` con elenchi vuoti) | **sì** (`TranscribeAdaptersTest.kt:206` `sixHoursFitCursorWindow`: 36 pezzi × 1500 parole, `body` < 2 MiB, pagine ≤128 KiB, rilettura uguale; asserisce il peso, non la finestra del cursore, ma il vecchio `body` la superava) |
| B-2 il foglio non chiede «trascrivere» | **chiuso** | `AssistGateActivity.kt:62-85`: `needsOf(intent)` letto prima di `forgetExtras()`, filtro sulle capacità offerte, `flow.begin(caller, needs)`; risposta su IO (`:105-115`) | **sì** (`AssistGateActivityTest.kt:88-102`: Activity vera, engine vero, `EXTRA_NEEDS=["transcribe"]`, app nuova / già consentita / no ricordato, secondo intent) |
| B-3 5xx dichiarato «zero» | **chiuso** | `PampaiLongTranscriber.kt:190-213`: lo zero solo con prova (rifiuto 400/401/403/413/429 con risposta ricevuta, o 2xx/429 su servizio gratuito), costo attestato prioritario, il resto `null` → `uncertain_spend`; i pezzi già pagati restano leggibili | **sì** (`TranscribeDurableTest.kt:349` `serverErrorKeepsPaidPiece`: 503 al secondo pezzo, il primo resta nel risultato, spesa 12.000, nessun rinvio) |
| C-1 Groq/Gemini a pagamento saldati a zero | **chiuso** | `PampaiLongTranscriber.kt:105-132` (costo da `TranscriptionModels.cost` con la fatturazione vera), `:244-245` (zero solo se `isFree()`), `PampaiTranscribeJobs.kt:230` e `:285-295` (`known`), `:311-314` (`isFree`) | sì (`:408`, `:448` aperte: `Billing`/`BillingAssumed` su Groq e Gemini, 2xx illeggibile) |
| C-2 ospite una volta sola, lavoratore perde i lavori | **chiuso** (resta N-1) | `PampaiAssistHosting.kt:138-160` (il grafo si ricompone quando i dati diventano usabili), `AssistFileCleanup.kt:73-79` (l'avvio non costruisce più l'ospite), `PampaiApplication.kt:127-133`, `TranscribeWorker.kt:66-67` (`retry()` senza ospite) | **sì** (`TranscribeWorkerTest.kt:141` `startupCleanupDoesNotFreezeTheGraph`: DataStartup vero + `AssistFileCleanupStartupStep` + `TranscribeWiring.create` vero; `:171`, `:186`) |
| C-3 ultimo pezzo che avanza di 1 ms | **chiuso, con un limite** | `AndroidTranscribeCodec.kt:141-150`, `PampaiTranscribeTemps.kt:103-117`: niente più `start + 1`; la coda misurata corregge la durata entro 2 s, oltre è `audio_unreadable` **prima di ogni invio** (l'engine invia solo a `audioReleased`, `AiAssistTranscribeHost.kt:1105-1137`), quindi nessuna spesa persa | sì per la logica (`noSyntheticTailOrDeclaredDuration`); il codec Android vero **non è eseguito** da nessuna prova |
| C-4 foglio della fatturazione sulla chiave sbagliata | **chiuso** | `TranscribeWiring.kt:41-71` (la pausa fissa fornitore, modello, revisione, impronta derivata), `PampaiTranscribeJobs.kt:129-132,173-178`, `TranscribeChoices.kt:74-85,132-142` (ricontrollo sotto `KeyStoreWriteLock`, risveglio di tutte le pause sulla stessa chiave) | prove lette per nome (`billingLockedToAskedKeyAndDecision`, `billingTargetSurvivesReorderAndRestart`) |
| C-5 «processo fermato» non ferma l'engine | **chiuso** | `TranscribeKit.kt:236-273`: `restart()` chiude e riapre Room su disco, rifà adattatori e ospite, cartella dei risultati con nome nuovo (le mappe statiche dell'engine sono per cartella) | **sì** (`TranscribeDurableTest.kt:140-168` `onlyRoomBeforeAndAfterDispatch`: marcatore scritto / non scritto, esito `uncertain_spend` / `not_dispatched`, nessun rinvio) |
| C-6 «Non chiedere più» resta dopo la revoca | **chiuso** | `PampaiTranscribeJobs.kt:170` (`consent_revoked` → `deleteFor`), `AssistRevocationCoordinator.kt:103-118` (`retire`), `TranscribeWiring.kt:139-143` (`reconcile` toglie i sì con revisione vecchia), `AssistantSettingsViewModel.kt:203-210` (cambio modello → `clearService`) | prove lette per nome (`modelChangeAndRevocationForgetYes`, `changingSttClearsApprovalOnEverySwitch`) |
| C-7 foglio del prezzo incompleto | **chiuso** | `TranscribeChoices.kt:54-73` (durata, spesa precedente, stima o «prezzo non noto», frase del primo uso), `TranscribeChoiceActivity.kt:49-80` (`FluidAlert` + `FluidCheckbox` separata dal «Trascrivi»; la casella solo con prezzo ignoto) | prove lette per nome |
| C-8 risveglio «subito» perso, etichetta sbagliata | **chiuso** (restano N-4, N-5) | `TranscribeWorker.kt:138-161` (nome per risveglio/scadenza/rete, ripiego a 5 s se il lavoro con quel nome gira già), `:63-77` (pacchetto nell'input, etichetta dal lavoro vivo) | **sì** (`TranscribeWorkerTest.kt` `wakeBypassesDelayedAndOfflineWork`: 4 richieste distinte; `workerRetriesFailedReread`) ma non prova «quale parte e quando» |

Note Opus: N-1, N-4, N-6, N-7, N-8, N-10, N-11, N-12 verificate nel codice (filtro `isFree`, query per servizio con `LIMIT 5`, due
canali `MIN`/`DEFAULT`, indirizzo opaco, Fluid, KDoc). N-2, N-3, N-5, N-9: restano come il report dice (da misurare / di prodotto).

### Verbale Astra

| Sigla | Esito | Dove | Prova fallirebbe senza la correzione? |
|---|---|---|---|
| B-1 l'avvio ordinario esclude la trascrizione | **chiuso** | stesso insieme di Opus C-2; `PampaiResultProvider.kt:15-25` costruisce il grafo se manca | **sì** (`startupCleanupDoesNotFreezeTheGraph` usa il grafo vero) |
| B-2 consenso perso | **chiuso** | come Opus B-2 | **sì** |
| B-3 addebito + quota → ripaga lo stesso pezzo | **chiuso** | `PampaiLongTranscriber.kt:157-213` (un solo tentativo fisico: `SettlementCapture` correla `executionId`; la prova di mancato invio prevale sul marcatore anche con cancellazione; HTTP, stato applicativo, termine e costo insieme in `AiAssistCloudFailure.response`). L'engine su costo > 0 chiude `failed` e non ripete (`AiAssistTranscribeHost.kt:1576-1585`) | **sì** (`TranscribeDurableTest.kt:386` `paidQuotaKeepsCostAndNeverRetries`: 7 micro, una sola chiamata anche dopo `restart`; `:367` 413 fatturato; `:432` mancato invio provato + cancellazione) |
| B-4 Groq/Gemini fatturati a zero | **chiuso** | come Opus C-1 | sì |
| B-5 fatturazione sulla chiave sbagliata | **chiuso** | come Opus C-4 | prove lette per nome |
| B-6 «Non chiedere più» scrive prima della verifica | **chiuso** | `PampaiTranscribeJobs.kt:107-127` + `:169` (il sì nasce **nella transazione** della ripresa accettata, solo se decisione, modelli e revisione coincidono), `TranscribeChoices.kt:117-131`, `:123-126` | prove lette per nome (`lateTapCannotApproveNewQuote`, `approvalAndWakeRollBackTogether`) |
| B-7 codec AAC in attesa di una seconda fine del flusso | **chiuso** (non provato su `MediaCodec`) | `AndroidTranscribeCodec.kt:281-287` (un solo drenaggio dopo l'EOS), `:356-378` (`CodecDeadline`: 5 s senza progresso, 110 s in tutto, fine AAC entro 5 s, `ensureActive`) | sì per `CodecDeadline` (estratto, `aacEndImmediateDeferredOrAbsent`); il flusso `MediaCodec` reale no |
| B-8 quattro ore di parole | **chiuso** | come Opus B-1 | sì (`sixHoursPartialFromDiskThenCancel`, `TranscribeDurableTest.kt:284`: 37 pezzi, riavvio, parziale da disco = 54.000 parole, annullamento → nessuna pagina) |
| B-9 seguiti e risvegli | **chiuso** (restano N-4, N-5) | `TranscribeWorker.kt:63-93` (rilettura che fallisce → `retry`, `.result.get()` sugli accodamenti, `retry` senza ospite), `:120-132` (lavoro periodico di riconciliazione), `:165-178` (`plan` con tre corsie indipendenti) | sì (`workerRetriesFailedReread`, `absentHostMustRetry`, `offlineDoesNotDelayLocalWork`) |
| C-1 riserva di un'ora | **parziale** | `PampaiTranscribeEvents.kt:125-165` conta gli intervalli fra gli eventi di schermo, su orologio monotono, totale persistente: corretto **a processo vivo**. A processo morto il tempo non si accredita (il report lo dice, § «Note dei revisori e limiti») | sì per il conteggio; **vedi C-2 sotto**: in produzione la riserva rischia di non scattare mai |
| C-2 notifica che sparisce / schermata vuota | **chiuso** (resta C-4) | `PampaiTranscribeEvents.kt:27-50` (`ChoiceAddress` anche per `budget`/`uri_lost`/`charge_unresolved`), `:85-99` (riscontro per decisione), `:196-213` (`setAutoCancel(false)`, `setOngoing(true)`), `TranscribeChoices.kt:91-99` | prove lette per nome (`noticeRecoversAndEndsWithPause`, `backClosesWithoutAnswering`) |
| C-3 pulizia durevole | **chiuso** | `TranscribeWorker.kt:68` (`host.sweep()` a ogni giro, anche senza lavori vivi), `:120-132` | **sì** (`TranscribeWorkerTest.kt` `periodicSweepRetiresLastResult`: a 7 giorni contenuto, pagine e indice spariti; a 30 giorni la ricevuta) |
| C-4 termine originale e doppia prenotazione | **chiuso** | `PampaiTranscribeJobs.kt:153-155` (`check(clock() < previous.expiresAt)` al marcatore), `:172-183` (proroga non applicata se il termine vecchio è passato durante il commit), `:219-223` (idempotente solo per la stessa prenotazione aperta), `:260` | prove lette per nome (`oldDeadlineWinsAtCommit`, `cannotReopenSettledAttempt`: la seconda l'ho letta, fallirebbe con l'`upsert` di prima) |
| C-5 foglio sempre «prezzo sconosciuto» | **chiuso** | come Opus C-7 | prove lette per nome |
| C-6 revoca dalle impostazioni | **chiuso** (resta N-2) | `AssistAppsViewModel.kt:155-170` (azione asincrona su IO via `AssistRevocationCoordinator.changeAppConsent`; `setBlocked(true)` ≡ `setAppConsent(Denied)`: confrontato con `AiAssistHost.kt:329`), `AssistAppsRoute.kt:114-123` (avviso con numero e spesa), `AssistRevocationCoordinator.kt:87-118` | prove lette per nome |
| C-7 indirizzo della conferma | **chiuso** | `PampaiTranscribeEvents.kt:27-50` (`pampai://transcribe/confirm/<pacchetto>/<lavoro>/<decisione>`, parse stretto), `app/.../AndroidManifest.xml:194-196` (`android:permission` di firma sull'Activity, nessun `BROWSABLE`), `TranscribeChoiceActivity.kt:28-37` (scope della tabella, `callingPackage`), `PendingIntent` esplicito e immutabile | prove lette per nome |
| C-8 integrità del pezzo e durata | **chiuso** | `PampaiTranscribeTemps.kt:84-117` (peso, impronta, contenitore, durata, coda), `PampaiLongTranscriber.kt:145` e `PampaiTranscribeTemps.kt:185-187` (peso + SHA-256 prima di ogni invio e di ogni `split`) | **sì** (`TranscribeDurableTest.kt:487`, `:500`: pezzo mancante/alterato → nessuna chiamata, spesa 0) |
| C-9 errori e importi | **chiuso** | `PampaiLongTranscriber.kt:203-212` (`language_unsupported` distinto), `PampaiTranscribeJobs.kt:285-295` e `TranscribeTables.kt:210-227,240-243` (`chargedMicros` nullo ≠ zero, `tariffSample` solo da successi con costo attestato) | prove lette per nome |

Altro controllato e a posto: la prova della scadenza non confonde più `state` e `reason` (Astra § copertura 17); nessun file
con `strictToolExecution` o con il prompt è cambiato nel diff; nessun `uses-permission` nuovo (il tipo `dataSync` e il permesso
`FOREGROUND_SERVICE_DATA_SYNC` ci sono già in `core-assistant/src/main/AndroidManifest.xml:5-6,40`); nei log solo nomi di
eccezioni, `TranscribePieceEntity` non è una `data class` (il suo `toString` non stampa i byte), `toString` di lavoro, foglio,
indirizzo e bersaglio ripuliti.

---

## 2. Regressioni cercate

- **Soldi.** Nessuna regressione trovata. `reserve` ricontrolla tetti, `charge_unresolved` (ora con `isFree()`, quindi anche con
  chiave Groq a pagamento) e termine in una transazione e non scrive se rifiuta; `settle` non perde il costo attestato; un
  importo ignoto resta ignoto (`chargedMicros = null`, `committed`/`spent` usano la prenotazione, `unpriced` blocca i tetti).
  I due `check` dentro `put` (`:143-144`, `:149-150`) sono quelli del contratto dell'engine, non nuovi.
- **Ripresa.** Il pezzo pagato non si ripaga e l'incerto non si ripete: letti sia il ramo `MAY_HAVE_DISPATCHED` che il ramo
  «solo Room» (`onlyRoomBeforeAndAfterDispatch`). La lettura pigra delle pagine è coerente col contatore della riga (`:70`,
  taglio a `chunksDone`), quindi uno snapshot vecchio non vede pezzi nuovi.
- **Room v16 e migrazione.** `16.json` (hash `9c29d339…`, 39 entità) combacia colonna per colonna con le entità Kotlin che ho
  riletto (`TranscribeTables.kt`): `assist_transcribe_pieces` con chiave a cinque colonne, `segmentCount`, `tariffSample`,
  `consentRevision`, tutti i `defaultValue`. `Migration15To16Test` ora riempie anche `attachments`, un ramo fratello e la
  stringa `chiave-di-prova-groq`, e scrive/rilegge una pagina. Nessun `fallbackToDestructiveMigration` (vedi N-8).
- **Sì e revoca.** `changeAppConsent` → `retire` su IO; `forgetApp` chiama `retire` in un `try` a parte; il `Denied` da
  `setBlocked` passa dalla stessa strada. Il foglio del consenso non scrive più il sì a mano nelle prove di integrazione
  (`TranscribeKit.kt:270-273` lo fa solo al primo avvio, una volta).
- **Privacy.** Nessun testo, titolo o cartella in notifiche, log, `toString`, «Dalle app» o consumi. Le notifiche portano il
  nome dell'app e la frase dell'engine. Il foglio mostra la durata dell'audio, solo dentro l'Activity.
- **Concorrenza.** Ordine dei lucchi: `KeyStoreWriteLock.mutex` → `synchronized(jobs)` (in `answer`); il codice che prende
  prima il monitor non prende il mutex (`setSttModel` prende il mutex e poi solo Room): nessun ciclo trovato. `rememberOnConfirmation`
  è rientrante sul monitor dei lavori e `remembering` è usato solo sotto di esso.

---

## 3. Difetti nuovi

### Bloccanti
Nessuno.

### Da correggere

**C-1 · Il giro periodico (ogni 15 minuti) chiede il servizio in primo piano anche con soli lavori in pausa o in attesa.**
- Dove: `TranscribeWorker.kt:69-80` (`live` = qualunque lavoro non finito; `setForeground` e `runWorker` per tutti). Il lavoro
  periodico parte da `:120-132`.
- Scenario: un lavoro è fermo in `price_confirm`, `words_quota`, `uncertain_spend` o `waiting_quota` fino a 7 giorni. A ogni
  giro (periodico, ogni risveglio dei timer) PampAI prova `setForeground` e mostra, dove Android lo permette (app visibile,
  Android ≤ 11, esenzioni), «PampAI trascrive per <app>» per un `runWorker()` che non fa niente; dove Android lo nega, l'eccezione
  è assorbita e si paga solo il tentativo. Sulle versioni con il tetto delle 6 ore per `dataSync` (Android 15) ogni giro
  inutile consuma un po' di quel tetto.
- Correzione: chiamare `setForeground` solo se almeno un lavoro è eseguibile (`reason == null`, o `waiting_network` con rete, o
  una scadenza già passata), dopo `host.sweep()`; con soli lavori in pausa fare solo `sweep`, `reconcile` e `plan`. Prova: un
  lavoro in `price_confirm` e un giro → nessuna richiesta di primo piano.

**C-2 · La riserva di un'ora «di schermo acceso» non accumula con il processo morto: in produzione può non scattare mai.**
- Dove: `PampaiTranscribeEvents.kt:125-145` (`PampaiScreenTime`: `on = interactive()` e `last = elapsed()` alla costruzione; il
  tempo fra due processi non entra nel totale), registrazione del ricevitore solo in `forApp` (`:150-164`).
- Scenario: Notes non legge una pausa `price_confirm` (`ui.choices = app`). Il processo di PampAI viene ucciso dopo il giro; la
  persona usa il telefono per tre ore; il giro periodico riparte con un processo nuovo, `millis()` non accredita le tre ore
  e `pauseScreenMillis` resta lontano da +3.600.000 ms. La notifica di riserva (P-36 § 4, prova 14) non arriva; il lavoro scade a
  7 giorni. Il report lo ammette come limite, ma `p14OneNoticeAfterHourOfScreen` lo prova solo a processo vivo, e la riserva è il
  paracadute che P-36 chiede.
- Correzione: scelta di prodotto da fare con l'orchestratore. Se non c'è un modo di avere lo storico dello schermo, almeno
  (a) scrivere nel report/nella skill che la riserva funziona solo a processo vivo, (b) una prova «processo ucciso» che documenti
  il comportamento reale, (c) valutare un ripiego prudente (all'avvio del processo, se lo schermo è acceso e lo era anche
  all'ultima osservazione salvata con orario, accreditare l'intervallo con un tetto per giro) e misurarlo sul Tab S9.

**C-3 · `consentHost()` aspetta tutto l'avvio dei dati e annulla il foglio se i dati non sono usabili; prima il foglio per la pagina e per i file funzionava comunque.**
- Dove: `PampaiApplication.kt:63-65` (`if (dataStartup.ensureStarted().usable) assistHosting.host else null`),
  `AssistGateActivity.kt:44-48` (`null` → `RESULT_CANCELED`).
- Scenario: (1) primo avvio dopo l'aggiornamento 15 → 16: `ensureStarted()` esegue copia `v15-backup` e migrazione; l'Activity
  trasparente non mostra niente per quel tempo, e Notes aspetta senza risposta. (2) Con `DataStartup` in errore (archivio
  rovinato, avvio da ripetere) una richiesta di consenso solo per la pagina o i file torna `RESULT_CANCELED` invece del foglio:
  Notes lo legge come «annullato», non come «non pronto». Il sì è solo in `SharedPreferences`, non serve Room.
- Correzione: aspettare i dati solo se la richiesta contiene `transcribe` (`needsOf` si legge prima, in `onCreate`); altrimenti
  usare `assistHost()` come prima. Con i dati non usabili e `transcribe` richiesto, mostrare il foglio senza `transcribe` oppure
  rispondere con un esito che Notes distingua da un annullamento. Prova: Activity con `ensureStarted()` lento e con avvio fallito.

**C-4 · La riconciliazione ripubblica l'avviso che la persona ha tolto a mano, ad ogni giro.**
- Dove: `PampaiTranscribeEvents.kt:102-118` (`reconcile`): un avviso non più attivo in `activeNotifications` toglie la
  preferenza e subito dopo `waiting.forEach { notifyChoice }` lo rimette; `reconcile` gira a ogni `doWork` (`TranscribeWorker.kt:82`).
  L'avviso è `setOngoing(true)` (`:210`), ma da Android 14 le persone possono scartare anche quelli.
- Scenario: pausa `price_confirm` con `ui.choices = pampai`; la persona scarta l'avviso; dopo al più 15 minuti (o al giro
  successivo) torna, e così per 7 giorni. P-36 § 8 e la prova 14 chiedono **una** notifica per pausa.
- Correzione: distinguere «tolto dal sistema perché è passato un riavvio» da «scartato dalla persona»: tenere in preferenze il
  tag e un contatore di pubblicazioni per decisione, e ripubblicare solo se il tag non è attivo **e** non è stato già pubblicato
  per questa decisione, oppure solo dopo un avvio del telefono (confronto con `elapsedRealtime`/`bootCount`). Prova che conta le
  chiamate a `notify` su due giri con l'avviso scartato in mezzo.

### Note

- **N-1** `PampaiAssistHosting.kt:153` (`current()`): dal filo principale il grafo si costruisce con `runBlocking(Dispatchers.IO)`
  tenendo il monitor di `PampaiAssistHosting`. Il blocco ora è una volta sola (a dati usabili) ma comprende `TranscribeWiring.create`,
  l'`attach` dell'engine (`jobs.all()`, `registry.sweep`, `temps.cleanOrphans` che cancella cartelle) e, alla prima volta, la
  pulizia di avvio di `AiAssistHost.init` (`AiAssistHost.kt:286`). Chi arriva dal filo principale (per esempio `openChat` in
  `AssistGateActivity.kt:49`) può aspettare. Meglio: dal filo principale non costruire, restituire il grafo di prima e far
  nascere l'ospite completo da `TranscribeWorker.start`. Il passaggio dal grafo senza trascrizione a quello con trascrizione
  rifà anche `AiAssistHost.init` (pulizia dei temporanei audio e chiusura delle ricevute di dettatura non finite): corretto solo
  se nessuna dettatura può essere stata accettata prima, il che oggi vale perché `AssistReadiness` non è pronto; da non
  rompere.
- **N-2** `AssistRevocationCoordinator.kt:87-90,103-118`: `parts()` fa `checkNotNull`; con la trascrizione assente (fabbrica che
  fallisce, grafo non ancora pronto) `changeAppConsent` cambia il sì e **poi** lancia dal `finally`: l'interfaccia dice «Non sono
  riuscito ad aggiornare il permesso» a cosa già fatta; `forgetApp` lo annota come errore `transcribe`. Senza parti non c'è niente
  da ritirare adesso (l'engine ritira alla prossima `attach` per la revisione diversa): tornare `null` e programmare un `reconcile`.
- **N-3** (limite dell'engine, da portare all'orchestratore) `PampaiLongTranscriber.kt:206-209`: un 5xx, 408 o errore di rete dopo
  la partenza è sempre «incerto», anche su un servizio dichiarato gratuito (`isFree()`), dove un addebito non può esserci. L'engine
  non ha un esito «senza costo, riprova da solo»: un `refused` non di quota chiude `failed` e butta tutto (`settleFailure`,
  `AiAssistTranscribeHost.kt:1576-1585`). Quindi un 503 di Groq gratuito ferma il lavoro in `uncertain_spend` e chiede a Notes/alla
  persona, e con `onUnknownCharge = continue` il pezzo diventa un buco `unresolved` senza nessun tentativo. PampAI non può
  fare meglio senza che l'engine offra quel percorso. Richiesta: un `AiAssistCloudFailure` che dica «certamente a costo zero,
  transitorio» con ripresa automatica del solo pezzo.
- **N-4** `TranscribeWorker.kt:151-160` e l'engine (`AiAssistTranscribeHost.kt:79` in `attach`, `:283-290` in `accept`, `:606` in
  `wake`): `events.enqueue` ora **propaga** gli errori di WorkManager (e `getWorkInfosForUniqueWork(...).get()` e
  `.result.get()` bloccano dentro il monitor dei lavori). Se WorkManager lancia dopo il commit di Room in `accept`, Notes
  riceve un errore ma la riga resta accettata e l'avvio periodico la riprenderà e la pagherà. Stesso discorso per
  `notifyChoice` (`PampaiTranscribeEvents.kt:95-97`, `check(commit())`), che l'engine non protegge in `sweep`
  (`AiAssistTranscribeHost.kt:1084`). Correzione: dentro `PampaiTranscribeEvents.enqueue/notifyChoice` assorbire e contare l'errore
  (il lavoro periodico riconcilia già), lasciando la propagazione solo a `TranscribeWorker.start`.
- **N-5** `TranscribeWorker.kt:150,159`: il risveglio `rete` (nome `…-rete`, `KEEP`) chiamato **dal lavoratore `rete` stesso**
  mentre gira non accoda niente (il lavoro in corso conta come esistente); se la rete cade di nuovo nello stesso giro, il lavoro
  riparte solo col giro periodico (≥ 15 minuti). Correzione: stesso ripiego del «subito» (nome con orario) per `network`.
- **N-6** Costo della lettura: `transcribe_status` dell'engine fa `j.chunks.count{…}` e `lastOrNull()` (`AiAssistTranscribeHost.kt:358-359`),
  e `DeferredList` (`PampaiTranscribeJobs.kt:49-52`) a quel punto carica e interpreta **tutte** le pagine del lavoro, sotto il
  monitor. Per 2 ore sono circa 1,3 MB di JSON a ogni lettura di Notes, per 6 ore circa 4 MB. Funziona, ma conviene una colonna
  `chunksDone` già disponibile (c'è) usata per `size`, e un elenco che conti gli stati senza interpretare il testo, oppure una
  nota all'engine perché usi `receipt`/`parts` invece di `chunks` per lo stato.
- **N-7** Da misurare sul Tab S9 (codec, non eseguito da nessuna prova):
  `AndroidTranscribeCodec.kt:60-69` il `CodecDeadline` nasce **prima** di `setDataSource` e `seekTo`, ma `progress()` si chiama solo
  dopo il primo input: un `seekTo` lento su un MP3/ADTS senza indice in una registrazione lunga, o un fd di un provider cloud,
  può superare i 5 s di «nessun progresso» e dare `audio_unreadable`; `:216-222` il ricampionatore mette ogni campione in un
  `ArrayList<Short>` (circa 9,6 milioni di oggetti per pezzo da 10 minuti); `PampaiTranscribeTemps.kt:142-148` nel `split` la
  seconda metà chiede `to = length` esatta e `check(end == to)`: se il file M4A decodificato è anche solo di pochi campioni più
  corto, la divisione fallisce in silenzio (`runCatching` → vuoto) e il 413 non si recupera.
- **N-8** Dispositivi di prova che hanno già aperto il ramo a `c64ec633`: hanno già `PAMPAI_DB_VERSION = 16` con l'identità
  `3e085f25…`, il nuovo `16.json` ha `9c29d339…`; senza `fallbackToDestructiveMigration` (`DatabaseModule.kt:240`) Room non apre
  il file. Disinstallare `dev.pampa.pampai.debug` prima (regola del brief comune). Nessun problema per `main`, dove la v16 non c'è.
- **N-9** `PampaiLongTranscriber.kt:145` + `TranscribeDurableTest.kt:487`: un pezzo mancante o alterato dopo il rilascio
  dell'URI dà sempre `AiAssistNotDispatched`; l'engine mette il lavoro in `not_ready` e a ogni giro lo riprova, senza un esito
  definitivo, fino ai 7 giorni (poi `failed/expired` col parziale). Va bene per un fallimento raro, ma Notes vede «non pronto» per
  una settimana. Una riga nel report o un `audio_unreadable` finale dopo N tentativi.
- **N-10** `AssistFileCleanup.kt:73-79`: con `startup && fresh` la pulizia di avvio dipende ora dalla nascita dell'ospite. Se il
  primo ospite nasce quando i dati non sono usabili (`current()` → `make(null)`), la sua pulizia in `init` fallisce in silenzio
  (`runCatching`, niente Room) e non si ripete se la nascita completa poi non riesce mai nello stesso processo; resta il giro
  giornaliero. Caso raro, da dire.
- **N-11** Prove: `TranscribeKit` costruisce l'ospite con `PampaiAssistHosting.build` e il consenso a mano al primo avvio; le prove
  che toccano davvero `current()` sono solo `startupCleanupDoesNotFreezeTheGraph` e `hostUpgradesAfterDataStartup`
  (quest'ultima con un grafo finto). `sixHoursFitCursorWindow` asserisce il peso di `body`, non una lettura con finestra da 2 MiB.
  Va bene per l'unione; aggiungere una prova con SQLite nativo se si vuole la garanzia sulla finestra.

### Richieste all'orchestratore (per l'engine)
1. `AiAssistCloudFailure` per «transitorio a costo zero provato» con ripresa del solo pezzo (N-3).
2. Esporre il servizio della pausa `key_billing` (già nel report, § «Room e indicazioni per Notes»): oggi PampAI ricostruisce la
   scelta dell'engine (`TranscribeWiring.kt:44-71`), che va tenuta uguale a `options()`/`approval()` (`AiAssistTranscribeHost.kt:233-298`).
3. Lo stato dei lavori senza leggere i testi (N-6).

---

## 4. Cosa non ho potuto verificare

- Nessuna build, nessuna prova eseguita (sola lettura): gli esiti 1.385 + 766 + 153 prove verdi, lint, assemble e dex sono
  quelli del report (`f5a-g1-finale2`); non li ho riletti negli XML.
- Il codec Android vero (`AndroidTranscribeCodec`): letto, mai eseguito. Tempi assoluti, ritardo d'innesco dell'AAC, `seekTo` su
  file lunghi, divisione dopo 413 (N-7), file VBR, durata dell'intestazione sbagliata.
- `onTimeout` di `SystemForegroundService` e il rifiuto del primo piano su Android 12+: la ripresa è provata solo da Room, non
  dal sistema; WorkManager 2.12 non l'ho ispezionato in questo giro.
- Il conteggio dello schermo con processo morto (C-2), la ripubblicazione dell'avviso (C-4) e `setForeground` (C-1): letti, non
  riprodotti.
- Il lato Notes (campanello, `<queries>`, `consentIntent(needs)`), l'ordine di installazione per il permesso di firma, Binder fra
  processi, la coppia di APK firmata `pampa.jks`.
- Un possibile ciclo di dipendenze Hilt dentro `current()` mentre il filo principale tiene il monitor (`PampaiAssistHosting.kt:143`
  e `:153`): non ho trovato un percorso, ma non ho seguito tutti i `Lazy` (`AssistChatStore`, `PampaiAssistFileStorage`, modelli).
- Se Groq, OpenRouter e Mistral fatturano un 5xx: non verificato (come nel giro 1); il codice ora lo tratta come incerto.
- Il comportamento della `CursorWindow` in Robolectric (se la finestra da 2 MiB è davvero applicata dalla SQLite nativa).
