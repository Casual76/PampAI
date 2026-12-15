# F12.pampai.5a · Verifica 2 (Opus) — la trascrizione lunga per Pampa Notes (il motore)

Ramo `f12/5a-trascrizione`, commit `46e96f89`, base del giro `c640bea4`, engine `2f13ea06` (R38, invariato). Revisione
in sola lettura: niente Gradle, nessuna prova lanciata, nessun dispositivo. Letti: `brief-comune.md`, `F5a-brief.md`, i due
verbali del giro 1, la sezione «Correzioni giro 1» del report, tutto `git diff c640bea4..46e96f89` (43 file) e per intero i
file di produzione toccati (`PampaiTranscribeJobs`, `TranscribeJobCodec`, `TranscribeTables`, `PampaiLongTranscriber`,
`TranscribeWiring`, `TranscribeChoices`, `TranscribeWorker`, `PampaiTranscribeEvents`, `PampaiTranscribeTemps`,
`AndroidTranscribeCodec`, `PampaiAssistHosting`, `AssistGateActivity`, `TranscribeChoiceActivity`,
`AssistRevocationCoordinator`). Nell'engine: `AiAssistTranscribeHost` (capabilities, options, approval, confirmPrice,
billingChanged, cancel, finish, removeRevoked, sweep, runWorker, step, status, save), `withoutContent`, `AiAssistConsent`
(`needsOf`, `begin`, revisioni), `AiAssistHost` (stato in memoria, `init`, `setAppConsent`), `ProviderAttemptLifecycle`
(`ProviderWireAttempt`, `ProviderTransportStart`, `ProviderAdmissionDenied`), le `transcribe` di Gemini e Groq, `AiKeyStore`.
Le prove le ho lette, non eseguite. `origin/main` è a `307ccc15`: dopo `5c15c529` cambia solo `docs/`, quindi nessun conflitto
col codice e Room su `main` resta alla v15.

## Verdetto: **SI UNISCE**

Tutti i 20 rilievi bloccanti o «da correggere» del giro 1 (Opus B-1…B-3 e C-1…C-8, Astra B-1…B-9 e C-1…C-9) sono chiusi
nel codice. Per quelli che pesano di più (soldi, Room, consenso, ripresa) la prova citata fallirebbe sul codice del giro 1.
Non trovo bloccanti nuovi.

Due correzioni hanno però portato difetti nuovi, da sistemare con un micro-delta. Nessuno dei due perde testo già pagato o
espone dati.

- **C-1.** Dopo l'avvio dei dati, il grafo dell'ospite può essere sostituito con un altro `AiAssistHost` nello stesso
  processo.
- **C-2.** I risvegli «pronti» hanno un nome diverso per ogni secondo, quindi durante un invio lungo si accumulano lavoratori
  che girano a vuoto ogni 5 secondi.

Il resto (pagine Room, migrazione 15 → 16 rifatta, collegamento tentativo → richiesta al servizio, foglio del consenso,
revoca) regge.

---

## 1. I rilievi del giro 1

Righe riferite a `46e96f89`. I file di core senza percorso stanno in
`core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/transcribe/`.

### Opus

| Sigla | Esito | Dove è chiuso | La prova fallirebbe senza? |
|---|---|---|---|
| B-1 riga oltre la `CursorWindow` | **chiuso** | `db/TranscribeTables.kt:161-170` (pagine da 128 KiB), `PampaiTranscribeJobs.kt:54-105` (stato piccolo, pagine solo quando serve il testo), `:342` (corpo senza testi) | Sì: `sixHoursFitCursorWindow` (corpo < 2 MiB, pagine ≤ 128 KiB) con 36 pezzi da 1.500 parole. Sul giro 1 il corpo superava i 3 MB. Resta il peso in memoria, vedi N-1. |
| B-2 il foglio non chiede «trascrivere» | **chiuso** | `app/.../AssistGateActivity.kt:62-77`: `needsOf` prima di `forgetExtras`, filtro sulle parti offerte, `begin(caller, needs)` | Sì: `notesNewNeed` (app già consentita, `EXTRA_NEEDS=["transcribe"]`): sul giro 1 l'Activity rispondeva `Decided` senza il bisogno. |
| B-3 5xx come rifiuto a costo zero | **chiuso** | `PampaiLongTranscriber.kt:204-212`: solo 400/401/403/413/429 o la lingua sono rifiuti, un 5xx senza importo dà `chargedMicros = null`, quindi spesa incerta | Sì: `serverErrorKeepsPaidPiece` (503 al secondo pezzo: `uncertain_spend`, il primo pezzo resta nel parziale, 12.000 micro). |
| C-1 Groq e Gemini fatturati saldati a zero | **chiuso** | `PampaiLongTranscriber.kt:111-118` (costo con la fatturazione vera), `:244-245` (zero solo se gratuito), `PampaiTranscribeJobs.kt:290-295` (stima ≠ addebito) | Sì: `billedKeysUseActualThenEstimatedCost`, `billedParseIsNotFree`. |
| C-2 ospite senza trascrizione per tutto il processo | **chiuso, con un difetto nuovo** | `PampaiAssistHosting.kt:140-160` (nessuna assenza fissata), `TranscribeWorker.kt:67` (`retry`), `PampaiApplication.kt:131-133` (grafo su IO a dati pronti) | Sì: `startupCleanupDoesNotFreezeTheGraph`, `hostUpgradesAfterDataStartup`, `absentHostMustRetry`. La sostituzione del grafo porta però C-1. |
| C-3 avanzamento di 1 ms in coda | **chiuso** | `AndroidTranscribeCodec.kt:140-150` (niente `start + 1`), `PampaiTranscribeTemps.kt:112-116` (tolleranza di 2 s, altrimenti `audio_unreadable`) | Sì: `noSyntheticTailOrDeclaredDuration`. Il fallimento arriva prima di ogni invio, perché la spedizione parte solo ad audio rilasciato (`AiAssistTranscribeHost.kt:1197`). |
| C-4 foglio della fatturazione sulla chiave sbagliata | **chiuso** (resta un'imitazione, N-10) | `TranscribeWiring.kt:44-80` (bersaglio fissato con la pausa, impronta e revisione), `TranscribeChoices.kt:74-85,132-141`, `PampaiTranscribeJobs.kt:173-179` | Sì: `billingLockedToAskedKeyAndDecision`, `billingTargetSurvivesReorderAndRestart`. |
| C-5 «processo fermato» che non ferma niente | **chiuso** | `TranscribeKit.kt:236-250`: Room su disco chiusa e riaperta, cartella dei riscontri nuova (le mappe statiche dell'engine cambiano chiave) | Sì: `onlyRoomBeforeAndAfterDispatch` (`assertFalse(old.isOpen)`, riga `dispatched` → `uncertain`, zero rinvii). |
| C-6 «Non chiedere più» sopravvive alla revoca | **chiuso** | `PampaiTranscribeJobs.kt:170`, `TranscribeWiring.kt:120-124,139-142` (revisione del consenso nel sì), `AssistRevocationCoordinator.kt:103-111,157`, `AssistantSettingsViewModel.setSttModel` | Sì: `modelChangeAndRevocationForgetYes`, `changingSttClearsApprovalOnEverySwitch`. |
| C-7 foglio del prezzo incompleto | **chiuso** | `TranscribeChoices.kt:54-73` (durata, spesa già fatta, stima o frase del primo uso), `app/.../TranscribeChoiceActivity.kt:75-78` (casella vera, solo a prezzo ignoto) | Sì: `knownQuoteShowsMoneyAndDuration`, `priceSheetShowsChoicesAndAnswers`. |
| C-8 risveglio `KEEP` perso, seguito senza pacchetto | **chiuso, con un difetto nuovo** | `TranscribeWorker.kt:138-161` (nomi per scadenza, `subito` e rete separati), `:148` (pacchetto) | Sì: `wakeBypassesDelayedAndOfflineWork`, `offlineDoesNotDelayLocalWork`. I nomi per secondo portano però C-2. |

Note del giro 1: N-1 (`isFree` nel deposito), N-6 (due canali, MIN e DEFAULT), N-7 (`confirmUri` con pacchetto e
decisione), N-11 (coda vera) e N-12 (KDoc) sono chiusi. N-2, N-3 e N-9 restano da misurare o da concordare (vedi N-5 e N-9).
N-5 resta per la .5b.

### Astra

| Sigla | Esito | Dove è chiuso | La prova fallirebbe senza? |
|---|---|---|---|
| B-1 avvio ordinario senza trascrizione | **chiuso, con C-1** | come Opus C-2, più `AssistFileCleanup.kt:74-78` (la pulizia di avvio non costruisce l'ospite) | Sì: `startupCleanupDoesNotFreezeTheGraph` usa i passi veri di `DataStartup`. |
| B-2 consenso perso dall'Activity | **chiuso** | come Opus B-2, più `PampaiApplication.kt:63-65` (`consentHost` su IO a dati pronti) | Sì: `notesFirstConsent`, `notesNewNeed`, `notesRemembersDenial`, `fileConsentNeedsFileHost`. |
| B-3 addebito con quota, 413 fatturato, prova di mancato invio | **chiuso** | `PampaiLongTranscriber.kt:157-213`: un solo tentativo fisico (`beforeAttempt` legato a `executionId` e modello, `:270-274`), importo attestato prioritario (`:202,206`), `NOT_DISPATCHED` prima del marcatore (`:192-193`), riscontro salvato dentro `withContext` (`:166-184`) | Sì: `paidQuotaKeepsCostAndNeverRetries` (il caso da 7 micro-unità: una chiamata, quota tenuta, 7 micro nel registro), `billed413CannotSplitPaidAudio`, `provenNoSendBeatsMarkerEvenOnCancel`. Gemini non ripiega su un altro modello con `longJob` (`GeminiProvider.kt:286`), quindi il vincolo di un solo tentativo non blocca richieste legittime. |
| B-4 Groq e Gemini fatturati a zero | **chiuso** | come Opus C-1 | Sì, come sopra. |
| B-5 dichiarazione su un'altra chiave | **chiuso** | `TranscribeChoices.kt:110-141` (sotto `KeyStoreWriteLock` e il monitor dei lavori; ricontrollo di lavoro, decisione e bersaglio), `PampaiKeyStates.kt:54-58`, `TranscribeWiring.kt:145-153` (scrittura solo se la chiave è ancora quella e ancora `unknown`, poi risveglio dei lavori che aspettano la stessa chiave) | Sì: `billingLockedToAskedKeyAndDecision`, `billingSheetNoLetsJobRun`. |
| B-6 «Non chiedere più» scritto prima della verifica | **chiuso** | `PampaiTranscribeJobs.kt:107-127`: il sì permanente nasce nella transazione del `put` che chiude proprio quella pausa `price_confirm`. `TranscribeChoices.kt:117-127`: la proposta mostrata deve coincidere con quella corrente. | Sì: `lateTapCannotApproveNewQuote`, `approvalAndWakeRollBackTogether`. |
| B-7 seconda attesa della fine AAC | **chiuso** | `AndroidTranscribeCodec.kt:281-287,300-318,355-378`: l'EOS lo legge solo `finish`, con 5 s senza progresso, 5 s per la fine e 110 s in tutto | Sì: `aacEndImmediateDeferredOrAbsent` (sul `CodecDeadline` estratto). Il codec vero resta non eseguito. |
| B-8 quattro ore oltre la riga | **chiuso** | come Opus B-1 | Sì, come sopra. |
| B-9 seguiti dietro un'attesa lunga | **chiuso, con C-2** | come Opus C-8, più `TranscribeWorker.kt:63-93` (`retry` su ogni errore e rilettura dopo il giro) | Sì: `workerRetriesFailedReread`, `workerRunsHostUntilDone`. |
| C-1 un'ora di schermo misurata male | **chiuso** | `PampaiTranscribeEvents.kt:123-165` (intervalli monotoni sugli eventi di schermo, totale salvato), `TranscribeWorker.kt:171-172` (timer sul residuo) | Sì: `screenTimeCountsOnlyWhileOn`, `p14OneNoticeAfterHourOfScreen` (59, 60, 61 min). |
| C-2 avviso che sparisce o schermata vuota | **chiuso** (con un effetto collaterale, N-3) | `PampaiTranscribeEvents.kt:76-99,196-213` (avviso persistente per decisione, segnato solo se pubblicato), `TranscribeChoices.kt:91-98` (budget, URI, addebito), `TranscribeChoiceActivity.kt:55` (Indietro non risponde) | Sì: `noticeRecoversAndEndsWithPause`, `backClosesWithoutAnswering`. |
| C-3 nessuna pulizia durevole | **chiuso** | `TranscribeWorker.kt:120-132` (periodico ogni 15 min senza rete), `:68` (`sweep`) | Sì: `periodicSweepRetiresLastResult`. |
| C-4 termine e doppia prenotazione | **chiuso** | `PampaiTranscribeJobs.kt:207-223` (generazione, stato, tentativo, termine e corpo dentro la transazione; ripetizione solo identica), `:172-183` (nessuna proroga dopo la scadenza) | Sì: `oldDeadlineWinsAtCommit`, `cannotReopenSettledAttempt`, `wrongGenerationCannotReserve`. |
| C-5 ogni conferma come prezzo sconosciuto | **chiuso** | come Opus C-7, foglio Fluid (`FluidAlert`, `FluidCheckbox`) | Sì, come sopra. |
| C-6 revoca dalle impostazioni sul filo principale | **chiuso** (un caso limite in N-7) | `AssistRevocationCoordinator.kt:87-119` (su IO, avviso con numero e spesa, ritiro verificato), `AssistAppsViewModel.kt` (`runAsyncAction`), `AssistAppsRoute.kt` (avviso prima di togliere) | Sì: `warnBeforeStoppingTranscription`, `settingsRetirePartialAndKeepLateCharge`. |
| C-7 collegamento senza app proprietaria | **chiuso** | `app/src/main/AndroidManifest.xml:195` (permesso di firma), `PampaiTranscribeEvents.kt:27-49` (indirizzo per app, lavoro e decisione, lettura severa), `TranscribeChoiceActivity.kt:30-37` | Sì: `confirmUriParsedStrictly`, `foreignAddressShowsNothing`. Per Notes vedi N-9. |
| C-8 integrità e durata del pezzo | **chiuso** | `AndroidTranscribeCodec.kt:28-32,380-395` (contenitore), `PampaiTranscribeTemps.kt:84-90,185-187`, `PampaiLongTranscriber.kt:145` (peso e SHA-256 prima della rete), `:132` (anche prima di dividere) | Sì: `corruptPieceNeverReachesProvider`, `missingPieceAfterReleaseStopsBeforeCloud`. |
| C-9 lingua e importi | **chiuso** | `PampaiLongTranscriber.kt:203,211` (`language_unsupported` resta se il rifiuto è certo e gratuito), `db/TranscribeTables.kt:226,240-243` (`tariffSample`), `PampaiTranscribeJobs.kt:290-295` | Sì: `languageRefusalKept`, `observedPriceFromChargedPiecesOnly`, `unknownAmountCannotSeedPriceOrCap`. |

## 2. Regressioni: cosa ho controllato e regge

- **Righe Room.** Lo stato sta nel corpo senza testi (`PampaiTranscribeJobs.kt:342`). Le pagine si scrivono nella stessa
  transazione del saldo (`:140-184`) e si tolgono col rilascio (`:89-91`) e con `remove` (`:198`). `withoutContent`
  dell'engine mette `released = true` (`AiAssistTranscribeSettlement.kt:43-48`), quindi ogni spoglio passa da
  `clearPieces`. Un `put` con elenchi più corti di quelli salvati fallisce col `check` di `:95` e non sovrascrive niente.
  `append` scrive un pezzo solo quando l'engine aggiunge pezzo e segmenti insieme (`AiAssistTranscribeHost.kt:1518,1836`),
  quindi non c'è collisione di chiave primaria.
- **Migrazione 15 → 16.** La v16 non è su `main` (`PAMPAI_DB_VERSION = 15` a `307ccc15`), quindi rifarla senza una v17 va
  bene. In `16.json` le sette tabelle nuove hanno default sulle colonne facoltative e nessuna chiave esterna. Hash
  `9c29d339af990b7858b60f145c1d2819`, come nel report. La prova scrive e rilegge anche una pagina (`Migration15To16Test`).
  Una sola avvertenza, N-12.
- **Soldi.** Il collegamento tentativo → richiesta al servizio è stretto: `beforeAttempt` accetta un solo tentativo fisico
  con lo stesso `executionId`, fornitore e modello. Un secondo tentativo interno del trasporto viene negato prima della rete.
  La prova di mancato invio vince sul marcatore. L'importo attestato vince su tutto. Un'assenza di importo resta ignota, mai
  zero, salvo un servizio davvero gratuito. Le osservazioni di prezzo vengono solo da successi con prova
  (`tariffSample`). Il minimo di 10 s di Groq vale sia nella stima sia nell'osservazione (`TranscribeWiring.kt:163`).
- **Ripresa.** Il periodico ricostruisce da Room, e il lavoratore fa `retry` senza ospite e su ogni errore. Le prove di
  arresto ora chiudono Room e cambiano la cartella dei riscontri.
- **Sì e revoca.** Il sì per modello porta la revisione del consenso, che R38 alza al «no» e a «Dimentica»
  (`AiAssistConsent.kt:150-200`). La riconciliazione cancella i sì vecchi. `retire` verifica che non resti nessun lavoro
  dell'app non rilasciato, e la revoca annulla e spoglia anche i lavori `done` (`cancel` → `finish` → `withoutContent`).
- **Privacy.** Le notifiche portano solo il nome dell'app dalla tabella. `BillingTarget`, `ChoiceAddress` e `Sheet` hanno
  un `toString` ripulito. Le pagine stanno nel database privato. Nei log nuovi ci sono solo nomi di eccezioni.
- **Concorrenza.** `TranscribeChoices.answer` prende `KeyStoreWriteLock` e poi il monitor dei lavori. Nessun altro punto
  prende i due in ordine inverso: `AiKeyStore.setBilling` non usa quel lucchetto, e le impostazioni lo prendono senza il
  monitor. Non vedo stalli.

---

## 3. Difetti nuovi

### Bloccanti

Nessuno.

### Da correggere

#### C-1 · Dopo l'avvio dei dati il grafo può cambiare: due `AiAssistHost` nello stesso processo

- **Dove:** `core-assistant/.../assist/PampaiAssistHosting.kt:140-160`. Una prova vede l'aggiornamento ma non lo stato:
  `TranscribeWorkerTest.hostUpgradesAfterDataStartup` (`:171-185`).
- **Cosa succede:** `current()` rifà il grafo tutte le volte che i dati sono pronti e il grafo attuale non ha la
  trascrizione. Se la costruzione completa fallisce, viene pubblicato un ospite leggero (`built ?: old ?: make(null)`).
  Al prossimo accesso si riprova, e se va bene nasce un **secondo** `AiAssistHost`. Basta un errore in
  `TranscribeWiring.create` (preso da `runCatching` in `transcriptionFactoryOf`, `:234-244`) o un'eccezione in `attach`
  (`jobs.all()` di Room).

  Finché i dati non sono pronti non succede niente: `AssistReadiness` risponde «si sta avviando» e sull'ospite leggero non
  nasce nessuna domanda. Dopo l'avvio invece l'ospite leggero è pronto e serve Archive, la tastiera e Notes. Lo stato in
  memoria dell'engine è per ospite (`AiAssistHost.kt:246-262`: `sessions`, `sent` dei `sendId`, `chatQueue`, `starts`,
  `importInbox`, `revokedCount`). Inoltre l'`init` del nuovo ospite (`AiAssistHost.kt:283-297`) rifà
  `sweepFiles(startup = true)` e chiude come interrotte le dettature accettate e non finite.
- **Scenario:** subito dopo l'avvio, la prima costruzione completa incontra un errore passeggero (Room occupato, un errore
  di I/O nei risultati). La tastiera comincia una dettatura e Archive una chat coi file sull'ospite leggero. Al tocco
  successivo di Notes la costruzione riesce e nasce il nuovo ospite. Da quel momento:
  - la ricevuta della dettatura in corso diventa `interrupted`;
  - i temporanei della chat in attesa spariscono;
  - `assist_cancel` e `assist_status` non trovano più la domanda, che continua a spendere fino in fondo;
  - un nuovo tentativo con lo stesso `sendId` non viene riconosciuto e riparte (seconda spesa).

  Con un errore che non passa (una riga di lavoro illeggibile in `attach`), ogni accesso a `host` rifà invece tutta la
  costruzione: da ogni chiamata del provider e da ogni schermata. Sul filo principale passa per `runBlocking` (`:153`).
- **Correzione proposta:** cambiare grafo solo se quello vecchio è nato **prima** che i dati fossero pronti, cioè quando non
  può avere sessioni. Dopo l'avvio, se la costruzione completa fallisce, si tiene l'ospite leggero per tutto il processo. Il
  lavoratore fa già `retry`, e la trascrizione torna al prossimo processo. In alternativa si fanno pochi tentativi con
  attesa **prima** di pubblicare qualunque grafo dopo l'avvio. In ogni caso va chiesta all'engine una `attach` tardiva delle
  parti, che toglie il problema alla radice.

  La prova: costruzione che fallisce una volta dopo l'avvio, una domanda aperta sull'ospite leggero, poi un nuovo accesso.
  La domanda si deve ancora annullare e lo stesso `sendId` non deve ripartire. Se si sceglie di tenere l'ospite leggero,
  l'ospite deve restare lo stesso oggetto.

#### C-2 · I risvegli «pronti» hanno un nome per ogni secondo: si accumulano lavoratori a vuoto ogni 5 s

- **Dove:** `core-assistant/.../transcribe/TranscribeWorker.kt:138-161` (nome
  `trascrizione-<impronta>-<secondo della scadenza>`) con `:165-177` (`ready` → `RUNNABLE_DELAY` di 5 s) e `:81-85`.
- **Cosa succede:** ogni giro che trova un lavoro con `reason == null` mette in coda un seguito a 5 s con un nome
  **unico**, quindi `KEEP` non lo unisce mai a un altro. Si apre una nuova catena a ogni giro del periodico (ogni 15 min)
  e a ogni `enqueue(subito)` dell'engine arrivato mentre un lavoratore gira. La catena principale resta.

  Le catene in più trovano la corsia degli invii occupata: `step()` risponde `false` subito
  (`AiAssistTranscribeHost.kt:1119`) e `runWorker()` risponde `true` (`:1098`). Allora rimettono in coda un altro +5 s, e
  non si fermano finché il lavoro resta pronto. Nel giro 1 c'era una sola catena `APPEND_OR_REPLACE`.
- **Scenario:** 24 ore di audio con Gemini o Mistral, circa 145 pezzi da 30-60 s l'uno, quindi ore di invio. Dopo N
  quarti d'ora girano N+1 lavoratori, ciascuno ogni 5 s circa. Ognuno fa `setForeground`, `sweep` e due `jobs.all()`, e
  WorkManager scrive una `WorkSpec` nuova a ogni giro (circa 720 all'ora per catena, tolte solo dopo un giorno). Non
  c'è doppia spesa, perché la corsia degli invii è una sola, ma ci sono risvegli, batteria e un database di WorkManager che
  cresce. `wakeBypassesDelayedAndOfflineWork` conta 4 lavori e non vede il fenomeno.
- **Correzione proposta:** per il risveglio «pronto» usare un nome stabile per lavoro (per esempio `…-pronto`). Se ce n'è
  già uno in coda, `KEEP`. Il seguito breve va messo solo se nessun altro lavoratore di quel lavoro è `RUNNING`, oppure solo
  dal giro che ha davvero lavorato (ha preparato o ha inviato). I nomi a tempo vanno tenuti per i timer veri. La prova: tre
  giri del periodico durante un invio lungo, al massimo un seguito «pronto» in coda.

### Note

- **N-1 · Stato e avanzamento caricano tutte le parole.** In ogni pagina l'intestazione del pezzo (stato e tempi) sta
  insieme ai segmenti e alle parole (`TranscribeJobCodec.kt:192-202`). Così ogni `transcribe_status`
  (`AiAssistTranscribeHost.kt:360`: `j.chunks.count { … }`) e ogni evento di avanzamento con un ascoltatore (`:562-563`)
  decodificano tutte le pagine del lavoro. Con 24 ore sono circa 13 MB di JSON e qualche decina di MB di oggetti a ogni
  lettura, sotto il monitor dei lavori. Il giro 1 era peggio (tutto a ogni `all()`), quindi non è una regressione, ma
  la C1 delle 24 ore va misurata sul Tab S9. Rimedio economico: pagine dei pezzi (con il testo, circa 9 KB ogni 10 minuti)
  separate dalle pagine di segmenti e parole, con `chunks` e `segments` caricati ciascuno per conto suo.
- **N-2 · Contenuto pigro fuori dalla transazione.** `DeferredList` (`PampaiTranscribeJobs.kt:49-75`) legge le pagine
  quando qualcuno tocca il contenuto, dal filo e nel momento di chi lo tocca. Se nel frattempo il lavoro viene rilasciato, il
  `check` di `:70` lancia dentro l'engine. Oggi quasi tutti i lettori stanno sotto il monitor, quindi il rischio è basso.
  Basta scriverlo nel KDoc.
- **N-3 · L'avviso torna dopo che la persona l'ha tolto.** `reconcile` (`PampaiTranscribeEvents.kt:102-117`) ripubblica
  ogni avviso che non è più attivo, cioè ogni 15 minuti dopo uno scorrimento (su Android 14 gli avvisi `ongoing` si tolgono).
  `ai-bridge.md:1035` dice «una volta». Con un `setDeleteIntent` che segna lo scarto della decisione, l'avviso si
  ripubblica solo dopo un riavvio.
- **N-4 · Primo piano anche coi lavori in pausa.** `TranscribeWorker.kt:69-79` chiama `setForeground` se c'è un lavoro vivo,
  anche se tutti aspettano una scelta. Così il periodico mostra «PampAI trascrive per Notes» ogni 15 minuti, per giorni.
  Il primo piano serve solo con un lavoro pronto o in preparazione. Il periodico ogni 15 minuti gira anche per chi non usa
  Notes: costa poco, ma si può allungare quando non ci sono lavori.
- **N-5 · Limite fisso di 110 s per pezzo.** `AndroidTranscribeCodec.kt:367` mette il limite a 110 s per pezzo, mentre il
  ricampionatore mette ogni campione in una scatola (`ArrayList<Short>`, `:216`): 9,6 milioni di allocazioni per 10
  minuti. Su un telefono lento un pezzo può superare sempre il limite e il lavoro non parte mai. Conviene un `ShortArray`
  e un limite proporzionale alla durata. Da misurare sul Tab S9 e su un telefono più lento, insieme a O N-2 (aliasing,
  ritardo AAC).
- **N-6 · Il foglio del consenso ora aspetta l'avvio dei dati per tutte le app.** `PampaiApplication.kt:63-65` vale anche
  per Archive e la tastiera. Alla prima apertura dopo l'aggiornamento (copia `v15-backup` e migrazione) l'Activity
  trasparente non mostra niente per qualche secondo. Con l'avvio fallito il foglio è rifiutato anche per pagina e file.
  È accettabile, ma va scritto.
- **N-7 · Revoca con la trascrizione assente.** `AssistRevocationCoordinator.kt:87-90` fa `checkNotNull` sulle parti della
  trascrizione. Se la trascrizione non c'è (C-1, avvio fallito), `changeAppConsent` mostra «Non sono riuscito ad aggiornare
  il permesso» anche se il permesso è già salvato. Meglio saltare il ritiro e lasciarlo al prossimo `sweep`.
- **N-8 · Invalidazione dei sì.** `approved()` cancella come effetto collaterale i sì degli altri modelli, per tutte le app
  (`TranscribeWiring.kt:120-124`). Un passaggio A → B → A fatto da uno stile (`applyModelStyle`), che non passa da
  `setSttModel`, senza un controllo nel mezzo lascia valido il sì per A. Il caso è piccolo, ma la frase del report
  («invalida anche A → B → A») vale solo per la scelta diretta del modello.
- **N-9 · Il permesso di firma ora protegge anche il foglio.** `AndroidManifest.xml:195`. Notes deve dichiarare
  `uses-permission` per ogni variante di PampAI e prendere la `SecurityException` quando apre `confirmUri`. Se Notes è stata
  installata prima di PampAI non ha il permesso finché non si aggiorna (O N-9 del giro 1). Ora questo blocca anche il
  collegamento alla conferma, non solo il campanello. Va detto a Notes e scritto nella skill.
- **N-10 · Bersaglio di `key_billing` imitato.** `TranscribeWiring.kt:44-71` rifà la scelta di `options()` e `approval()`
  dell'engine. Oggi coincide (ordinamento stabile, stessi filtri), ma è una copia. Resta la richiesta all'engine di mettere il
  servizio nella pausa.
- **N-11 · Rifiuto permanente con un tetto.** `PampaiTranscribeJobs.kt:246-248`: quando la .5b introdurrà i tetti, una sola
  riga passata `charged` senza importo né stima rifiuterà per sempre ogni trascrizione a pagamento dell'app o della
  cartella. Da decidere con la .5b (per esempio con una stima a posteriori o un sì esplicito).
- **N-12 · Hash della v16 cambiato.** Dal giro 1 l'hash della v16 è cambiato (`3e085f25…` → `9c29d339…`). Il report dice che
  nessuna build è stata installata. Se una build di `c64ec633` fosse su un telefono, Room non aprirebbe il database:
  conviene confermarlo prima di installare questa.
- **N-13 · La prova delle sei ore non legge da una `CursorWindow` vera.** `sixHoursFitCursorWindow` misura le dimensioni ma
  non legge da una finestra di 2 MiB. Con pagine da 128 KiB va bene così.

## 4. Cosa non ho potuto verificare

- Nessuna build e nessuna prova eseguita. Gli esiti della sezione «Verifiche del giro 1» (2.304 prove verdi, lint,
  assemble, dex) li prendo come scritti. Per i rilievi chiusi ho controllato per lettura che le prove citate esistano, che
  passino dalla strada corretta e che, sul codice del giro 1, fallirebbero.
- Il codec Android vero: EOS su un encoder reale, il limite di 110 s, VBR e WebM, la seconda metà di uno `split` (che
  richiede `end == to` dopo una ricodifica AAC).
- WorkManager reale: quante catene di C-2 restano vive, il tempo del primo piano, `onTimeout`, Doze.
- Il comportamento dei servizi veri (Groq, Gemini, OpenRouter, Mistral) su 5xx, 429 e 413 con costo. Ho solo controllato che
  le `transcribe` di Gemini e Groq facciano una sola richiesta HTTP con `longJob`.
- Il lato Notes: `uses-permission` per ogni variante, `consentIntent(needs)`, l'apertura di `confirmUri`, la ricezione del
  campanello.
- Quanto spesso una costruzione completa fallisce davvero dopo l'avvio (C-1): l'ho ricavato dal codice, non l'ho misurato.
