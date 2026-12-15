# NON SI UNISCE

## F12.pampai.5a · Prima verifica indipendente Astra · 15 dicembre 2026

**I due blocchi da risolvere per primi sono indipendenti.** All’avvio ordinario PampAI costruisce l’ospite senza trascrizione. Anche facendo nascere l’ospite completo, l’Activity del consenso perde la richiesta di Notes. Il banco di prova aggira entrambi i punti. Dopo il loro sblocco restano percorsi che possono ripagare un pezzo, autorizzare il modello o la chiave sbagliati e perdere la ripresa.

Ho esaminato `f12/5a-trascrizione` a `c64ec633b6027868ab2a1f06b0488bf5f9103edb` in `D:\t3-worktrees\pampai\f12-5a`, con il sottomodulo `engine` a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`. Ho mantenuto la base richiesta `5c15c529` anche se il riferimento locale `origin/main` indica ora `0898fec3`. Il diff effettivo comprende 38 file, 8.058 inserimenti e 12 cancellazioni. `git diff --check 5c15c529..c64ec633` è pulito. Nessuna modifica al codice o all’engine, nessun commit.

**Metodo.** Ho seguito i percorsi di produzione e confrontato i contratti con i test. I casi descritti sono deduzioni dal codice, salvo dove indico una misura o un controllo eseguito. Ho controllato in memoria gli schemi, il DDL con SQLite, la dimensione del JSON sintetico e il bytecode locale di WorkManager. Non ho lanciato Gradle né usato dispositivi.

**Riferimenti.** Le righe sono quelle dello snapshot sopra. I nomi dei file Kotlin sono univoci nei percorsi seguenti.

- `Pampai…`, `Transcribe…` e `AndroidTranscribeCodec` della trascrizione si trovano in `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/transcribe/`. Le prove corrispondenti sono in `src/test`. Gli altri file di core sono nelle cartelle `assist`, `assist/files`, `db`, `di`, `usage` e `startup` dello stesso modulo.
- Le Activity sono in `app/src/main/kotlin/dev/pampa/pampai/assist/`. `AssistApps…` è in `feature-assistant/…/assist/`. `ScriptedProvider` è in `app/src/diProva/…/prova/`.
- `AiAssist…` è in `engine/engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/`. `R38P36aCrossTest` è nel corrispondente `src/crossTest`. Fornitori, trasporto e chiavi sono in `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/`. `ai-bridge.md` è in `engine/skill/fluid-engine/references/moduli/`.

## Bloccanti

### B-1 · L’avvio ordinario esclude la trascrizione per tutto il processo

`PampaiApplication.kt:120–129`, `DataStartup.kt:97,205–206,287–305,321,368–371`, `AssistFileCleanup.kt:60–76,125–139`, `PampaiAssistHosting.kt:68,134–177,235–254`, `TranscribeWorker.kt:58–62,85–92`, `PampaiResultProvider.kt:15–18`.

1. `ensureStarted()` mette lo stato in `Running` e attende i passi. Fra questi, a ogni avvio, c’è la pulizia dei file. La pulizia richiama `hosting.host` anche quando l’ospite è nuovo. `if (!fresh)` condiziona solo la seconda chiamata a `sweepFiles`.
2. Il singleton inizializza `hostLazy` su IO. La factory attende fino a 4 s che **lo stesso avvio** raggiunga `Ready` o `Failed`. L’avvio deve prima ricevere il ritorno di questa funzione. Scaduto il tempo la factory dà `null`, `make(null)` riesce e il `lazy` ne conserva il risultato. Una prima apertura dal filo principale durante l’avvio salta perfino l’attesa.
3. Una volta pronti i dati, il provider restituisce ancora quell’ospite. Manca `assist_transcribe`, il provider dei risultati risponde `result_gone` e un worker risvegliato da Android trova `deps.host() == null` e termina con `success()`. Anche un errore temporaneo di `attach` lascia lo stesso esito. Nell’avvio ordinario si aggiunge l’attesa anche alle persone che non usano Notes.

**Correzione.** Separare la pulizia iniziale dall’accesso all’ospite definitivo, completare l’inizializzazione su IO appena i dati sono utilizzabili e mantenere un unico grafo condiviso da provider, fogli e worker. Evitare di memorizzare l’assenza temporanea. In caso di indisponibilità il worker deve riprogrammare il lavoro. Provare sia avvio da Application sia avvio da WorkManager con i passi veri, senza `PampaiAssistHosting.build` manuale. Verificare anche la riapertura di un risultato preesistente.

### B-2 · Notes non può dare il sì a «trascrivere» nella schermata reale

`AssistGateActivity.kt:50–66,84–87,116–118`, `AiAssistClient.kt:766–775`, `AiAssistConsent.kt:520–521,533–558,576–591,638–644`, `AiAssistConsentNeeds.kt:123–128`, `AiAssistHost.kt:530–537`, `AiAssistTranscribeHost.kt:137–148`.

Il client mette `transcribe` in `EXTRA_NEEDS`. L’Activity legge solo `wantsPage` e `wantsFile`, scarta gli extra e invoca la forma a due booleani. Se Notes è nuova vede solo il consenso generale. Se è già consentita, il flusso può finire senza mostrare alcuna domanda. In entrambi i casi `transcribe` resta `NotAsked` e il tentativo successivo riceve ancora `consent_required`. La persistenza del no nel registro è corretta (`AiAssistConsent.kt:162–175`), ma la schermata non può raccoglierlo per questo bisogno.

**Correzione.** Dopo la verifica del chiamante, leggere `needsOf(intent)` prima di distruggere gli extra, mantenere i controlli sulle capacità effettivamente offerte e usare `begin(caller, needs)`. Gestire l’errore di salvataggio e le operazioni bloccanti fuori dal filo UI. Provare l’Intent di Notes con app nuova e già autorizzata, il rifiuto ricordato e una richiesta successiva. `TranscribeKit.kt:199–217` preconcede entrambi i sì ad ogni riavvio.

### B-3 · Una risposta con addebito e quota può far pagare di nuovo lo stesso pezzo

`PampaiLongTranscriber.kt:147–195,237–243`, `ProviderAttemptLifecycle.kt:181–202,218–241`, `TranscriptionCodec.kt:23–30,80–84`, `OpenRouterProvider.kt:318–323`, `AiAssistTranscribeHost.kt:1556–1585,1771–1793`, `AiAssistTranscribeJobs.kt:106–132`.

C’è già un caso esatto in `R38P36aCrossTest.kt:235–275`. Una risposta HTTP 200 contiene un errore applicativo 429, `usage.cost = 0.000007` e un’attesa di 70 s. P-37 conserva tutti i dati e l’engine si aspetta 7 micro-unità e la quota insieme. L’adattatore legge il costo, poi per `RateLimited` restituisce sempre `refused(429, eligible)`, cioè zero. Con `onWordsQuota = wait` il ponte entra in `waiting_quota`. Alla scadenza lo stesso pezzo è ancora il prossimo da inviare. Il registro e `budget_status` hanno perso il primo addebito. Anche un 413 con costo può provocare due nuovi invii delle metà.

Lo stesso problema si manifesta in altre direzioni. Un 408 o un 5xx privo di prova economica diventa un rifiuto gratuito (`AiErrorMapper.kt:43`, `PampaiLongTranscriber.kt:185–186`). L’assenza di un importo non prova lo zero. Dopo il marcatore, un diniego documentato `NOT_DISPATCHED` può invece diventare incerto perché si guarda il booleano locale. Una cancellazione che sopraggiunge al ritorno da `withContext` può perdere la prova già raccolta da `afterAttempt`. Il trasporto segna la possibilità d’invio **dopo** il callback, con un’ulteriore verifica nel mezzo.

**Correzione.** Correlare il tentativo fisico e l’`executionId`. Dare precedenza alla certezza del trasporto e all’importo attestato anche per eccezioni e cancellazione. Trasferire insieme HTTP, stato applicativo, costo e termine con `AiAssistCloudFailure.response`. Solo un rifiuto accertato senza costo autorizza il recupero automatico. Usare `AiAssistNotDispatched` se provato e preservare il dubbio negli altri casi. Riprodurre il caso da 7 micro-unità sull’adattatore PampAI, anche dopo riavvio, verificando una chiamata fisica, quota conservata e nessun reinvio.

### B-4 · Groq e Gemini fatturati vengono saldati a zero

`PampaiLongTranscriber.kt:94–121,174–191,221–229`, `TranscriptionModels.kt:12–23`, `AiSettingsStore.kt:40,52`, `AiAssistTranscribe.kt:181–200`, `AiAssistTranscribeHost.kt:1795–1804`, `PampaiTranscribeJobs.kt:124–135`, `TranscribeWiring.kt:106–113`.

Con `whisper-large-v3` o `gemini-3.5-transcribe` e chiave `Billing` o `BillingAssumed`, il codice calcola il costo del modello simulando una chiave `Free`. Il servizio porta `cost = free` e perde anche un’eventuale tariffa osservata. Il ponte distingue la fatturazione e può chiedere conferma, ma al successo `piece` mette **0** prima ancora di leggere `usage.costUsd`. Anche un 2xx illeggibile viene dichiarato gratuito. Con «Solo gratuiti» spento e un sì esplicito, un costo di 0,006 USD diventa quindi zero in ricevuta, registro e budget. Non si impara la tariffa per il lavoro seguente. Senza importo attestato viene simulata la stessa certezza.

**Correzione.** Usare lo stato effettivo di chiave e modello, lasciare `Ask` alla domanda e distinguere gratuito, pagato, stimato e ignoto. Un importo positivo attestato prevale. Uno zero va giustificato. Provare entrambi i servizi con `Billing` e `BillingAssumed`, prezzo presente e assente, errore di parsing, conferma e secondo lavoro con tetto. Il filtro del ponte e quello del fornitore restano utili a scelta stabile (`AiAssistTranscribeHost.kt:237–246,1372–1378`, `ProviderFactory.kt:333–344`).

### B-5 · La dichiarazione di fatturazione può finire su un’altra chiave

`TranscribeChoices.kt:34–43,64–75,97–114`, `TranscribeWiring.kt:89–98`, `AiKeyStore.kt:263–271,293–310`, `AiAssistTranscribeHost.kt:232–246,297–298,629–631,1204`.

Il foglio conserva solo il fornitore. L’impronta è presa quando si risponde. Si apre la domanda per la chiave A, la si sostituisce con B fatturata e si tocca «No» sul vecchio foglio. Il salvataggio confronta B con B e classifica B come gratuita. Può così passare il filtro «Solo gratuiti» senza che la persona abbia risposto per B. Il lucchetto serializza la scrittura, senza collegarla alla domanda. Un foglio vecchio può anche sovrascrivere una dichiarazione già resa altrove.

Inoltre la ricerca del fornitore prende il primo `Unknown` globale, **poi** verifica se la domanda è applicabile. Con Mistral prima di Groq, «Solo gratuiti» spento e richiesta di parole, il ponte può selezionare Groq per la precisione e il foglio fermarsi su Mistral con fornitore nullo. L’esito `false` del salvataggio è ignorato. Più lavori fermi sulla stessa chiave non vengono risvegliati insieme.

**Correzione.** Legare la domanda alla selezione effettiva del ponte, all’impronta acquisita all’apertura, alla revisione e alla decisione. Se necessario, esporre il fornitore della pausa come dato interno dell’engine. Verificare sotto il lucchetto che sia ancora la stessa domanda aperta e la chiave non sia stata già dichiarata. Solo dopo un salvataggio riuscito rivalutare i lavori interessati. Provare sostituzione A→B, due fogli, due lavori e selezione con servizi misti.

### B-6 · «Non chiedere più» scrive prima della verifica e può autorizzare un altro modello

`TranscribeChoices.kt:48–63,97–113`, `TranscribeWiring.kt:39–42,74`, `AiAssistTranscribeHost.kt:297–311,614–625`, `TranscribeTables.kt:91–112`, `AssistRevocationCoordinator.kt:86–144`.

Il foglio mostra la proposta A, ma al tocco rilegge la proposta corrente B e ne scrive subito l’approvazione permanente. Solo dopo passa il vecchio `decisionId` a `confirmPrice`, che lo scarta. Due risposte in ritardo sulla stessa decisione, con una nuova pausa di prezzo dopo il cambio del modello, bastano a produrre questo ordine. Il lavoro successivo può usare B senza una conferma per B. Anche un errore fra le due scritture lascia il sì permanente. `.isSuccess` considera riuscito anche un ritorno senza effetto dell’engine.

Inoltre il passaggio A→B→A riattiva il vecchio sì e «Dimentica l’app» non richiama `modelApprovals().deleteFor`. La chiave composta separa correttamente i modelli, ma manca l’azzeramento previsto in `proposta-r37-ia.md:1420–1424`. Il controllo nelle impostazioni è della .5b.

**Correzione.** Fissare nel foglio la proposta mostrata. Vincolare l’approvazione alla transizione effettivamente accettata per app, generazione, decisione, servizio e modello, con scrittura atomica o riconciliazione che in dubbio richieda un nuovo sì. Invalidare il consenso permanente al cambio previsto e quando si dimentica l’app. Provare espressamente la doppia risposta e l’errore fra conferma e persistenza.

### B-7 · Il codec AAC può aspettare per sempre una seconda fine del flusso

`AndroidTranscribeCodec.kt:103–128,243–251,266–304,307–312`, `PampaiTranscribeTemps.kt:91–113,119–149`, `AiAssistTranscribeHost.kt:1147–1150,1178–1188,1283–1294`.

`finish()` chiama `flush(true)`, che accoda la fine del flusso e fa già `drain(false)`. Se l’encoder rende il buffer EOS in questa prima lettura, la riga 300 lo consuma e ritorna senza ricordarlo. `finish()` entra poi in `drain(true)`. Da quel momento ogni `INFO_TRY_AGAIN_LATER` ripete il ciclo senza limite né controllo di cancellazione. Il timeout della coroutine non interrompe da solo quel ciclo sincrono. Durante uno split dopo 413 il problema è più esteso perché `split` esegue `runBlocking` mentre il ponte detiene il monitor dei lavori. Anche stato e annullamento possono restare in attesa.

**Correzione.** Un solo drenaggio finale, con stato EOS persistente, verifiche cooperative e scadenza monotona anche sulle attese di input. Evitare elaborazioni lunghe sotto il monitor. Provare EOS immediato, differito e mai ricevuto, con annullamento e rilascio del codec. Il difetto è nel controllo di flusso. Non ho misurato quanto spesso un encoder reale restituisca subito EOS.

### B-8 · Quattro ore di parole possono rendere illeggibile l’intera coda Room

`TranscribeJobCodec.kt:48–67,177–202`, `TranscribeTables.kt:145,151–160`, `PampaiTranscribeJobs.kt:36–44,81,176`, `DatabaseModule.kt:235–245,274`, `AiAssistTranscribeHost.kt:55–79,1051–1058`.

Tutti i pezzi, i testi, i segmenti e le parole crescono in una sola colonna `body`. `get` e `all` fanno `SELECT *` tramite SQLite di Android. Il progetto ha già affrontato la finestra da 2 MiB in `db/AssistImportedThreads.kt:89–93,121–130` e `db/LongHistory.kt:130`. Qui manca la lettura a sezioni.

**Misura indipendente.** Ho serializzato in memoria il solo elenco compatto di parole ASCII con gli stessi tre campi obbligatori di `TranscribeJobCodec.kt:198–200`. Per 36.000 parole «parola», con inizio `i × 400` ms e fine `inizio + 375` ms, sono **2.176.444 byte** in quattro ore, già oltre 2.097.152 senza contare i testi duplicati. In 24 ore diventano 13.336.444 byte. Il limite concreto dipende dalla finestra del dispositivo. Su una finestra da 2 MiB la lettura di quella riga può fallire dopo aver già pagato i pezzi. Anche l’avvio e lo stato di altri lavori passano da `all()`. Il test di 25 minuti produce appena sei parole.

**Correzione.** Tenere stato e contabilità piccoli, usare blocchi di dimensione limitata per contenuto e tempi riferiti alla generazione del lavoro, oppure leggere a sezioni come nell’import. Garantire la stessa transazione per pezzo e saldo, evitare di materializzare le altre trascrizioni per un controllo di budget. Provare rilettura, secondo lavoro, parziale, annullamento e riavvio sopra i 2 MiB.

### B-9 · La continuazione di un lavoro pronto può restare dietro ore di attesa o andare persa

`TranscribeWorker.kt:58–77,97–142`, `PampaiTranscribeEvents.kt:44–46`, `AiAssistTranscribeHost.kt:575–607,1090–1104`.

Ogni nuovo lavoro ha il proprio `KEEP`, ma tutti i seguiti usano la stessa catena `trascrizione-seguito` con `APPEND_OR_REPLACE`. A perde l’URI e accoda un riesame fra sei ore. B parte, consuma il primo giro e ha ancora pezzi pronti. Il seguito di B da cinque secondi è dipendente dal riesame di A. Lo stesso accade dietro un vincolo di rete. Una pausa finisce così per trattenere il lavoro successivo. Inoltre `waiting_network` prevale su ogni scadenza e riserva, anche per altre app o altri lavori.

Se dopo `runWorker() == true` fallisce la rilettura di Room, viene usato un elenco vuoto e il giro termina con successo. Gli errori di accodamento sono assorbiti e non si attende l’esito dell’`Operation`. Anche un arresto fra registrazione in Room e accodamento lascia il recupero a un futuro avvio dell’ospite. Il test `TranscribeWorkerTest.kt:59–69` conta le richieste, senza verificare quale possa effettivamente partire e quando.

**Correzione.** Separare i risvegli immediati e quelli soggetti alla rete dalle scadenze locali, con una pianificazione che possa anticipare un timer e riconcili periodicamente Room. Mantenere l’esclusione degli invii nell’ospite. Verificare l’avvenuta pianificazione e ritentare la lettura in caso di errore, partendo sempre dalla riga durevole. Provare la sequenza A/B con WorkManager, un guasto di lettura dopo il giro e un riavvio.

## Da correggere

### C-1 · La riserva di un’ora non misura un’ora di schermo

`PampaiTranscribeEvents.kt:66–93`, `TranscribeWorker.kt:100–102,133–142`, `AiAssistTranscribeHost.kt:1080–1085`, `TranscribeChoicesTest.kt:45–54,283–304`, `TranscribeWorkerTest.kt:104–119`.

Con schermo sempre acceso, una sola pausa senza altri eventi e giri puntuali ogni 30 minuti, ogni campione aggiunge al massimo 15 minuti. Dopo un’ora il contatore ne ha 30. Inversamente, se lo schermo è acceso solo agli estremi, accredita minuti spenti. Il test forza sei intervalli da 15 minuti, cioè 90 minuti, e conta le notifiche ancora visibili con lo stesso ID. Non misura né la prima soglia né il numero di pubblicazioni.

**Correzione.** Accumulare gli intervalli effettivi di schermo attivo, conservare il totale e gestire riavvio e periodi senza osservatore. Riprogrammare il tempo residuo indipendentemente dalla rete. Provare 59, 60 e 61 minuti, schermo alternato e lettura di Notes prima della soglia. Contare le chiamate a `notify`.

### C-2 · La notifica può sparire prima della decisione o aprire una schermata vuota

`PampaiTranscribeEvents.kt:52–55,135–170`, `TranscribeChoiceActivity.kt:40–46,82–91`, `TranscribeChoices.kt:50–51,100–113,130`, `AiAssistTranscribeHost.kt:510–521,548–551,1081–1084`.

`setAutoCancel(true)` toglie l’avviso al tocco. Chi torna indietro lascia la pausa segnata come già notificata, senza un nuovo avviso. Con notifiche disabilitate o pubblicazione fallita il flag è già scritto. Inoltre `uri_lost`, `budget` e `charge_unresolved` possono arrivare a `notifyChoice` ma sono esclusi da `REASONS`. Il relativo tocco chiude l’Activity. Infine la cancellazione per il solo ID del lavoro può rimuovere l’avviso di una nuova decisione. La risposta in uno scope di processo, dopo `finish()`, non garantisce il salvataggio prima della morte del processo.

**Correzione.** Rendere recuperabili le pause dal lavoro, differenziare le destinazioni, tenere l’avviso fino alla risposta confermata e associarlo alla specifica decisione. Verificare l’esito della pubblicazione e riconciliare avvisi dopo annullamento, revoca o risposta di Notes. Provare Indietro, permesso assente, errore di scrittura e due pause consecutive.

### C-3 · Manca una pulizia durevole dopo la fine del lavoro

`TranscribeWorker.kt:73–77,133–135`, `AssistFileCleanup.kt:71–89,172–177`, `AiAssistHost.kt:966–983`, `AiAssistTranscribeHost.kt:1050–1076,1098`, `AiAssistResults.kt:1118–1124`.

Terminato l’ultimo lavoro, `runWorker` restituisce falso. La pulizia giornaliera chiama `sweepFiles` per le chat. I timer dell’indice agiscono sul file dei risultati, mentre il testo, il vocabolario e l’URI sono anche in Room. Se Notes non rilascia e non arrivano altre chiamate, nel medesimo processo manca un giro garantito a 7 giorni per togliere il contenuto e a 30 per ritirare la ricevuta. A processo spento non rimane un risveglio dedicato. L’accesso tramite il ponte ricontrolla la scadenza, ma ciò non stabilisce quando si cancellano i dati.

**Correzione.** Aggiungere una chiamata periodica durevole a `AiAssistTranscriptionHost.sweep()` dopo l’avvio dei dati, con recupero degli errori. Provare l’ultimo lavoro concluso senza `release` e senza nuove richieste, verificando corpo, indice, file e ricevuta alle due scadenze.

### C-4 · Il deposito omette il termine originale e accetta una seconda prenotazione dello stesso tentativo

`PampaiTranscribeJobs.kt:41–58,75–101,124–135`, `AiAssistTranscribeJobs.kt:333–357`, `ai-bridge.md:1127–1129,1180–1185`, `AiAssistTranscribeHost.kt:472–483,522–546,1249–1277`.

Le due scritture sono transazionali, ma `clock()` serve a datare le righe. Manca il controllo del termine precedente nella transazione di prenotazione e avanzamento. Se Room attende oltre la scadenza, registra una proroga e il processo si ferma appena dopo il commit, il controllo dell’engine al ritorno non avviene. Alla ripartenza si vede il nuovo termine. Inoltre `reserve` esclude il medesimo `attemptId` dai conti e fa `upsert` anche se la riga era già liquidata. L’engine normalmente genera ID nuovi e serializza gli invii. Non ho osservato una duplicazione da collisione casuale.

**Correzione.** Verificare nella transazione generazione, stato, tentativo corrente e termine della riga precedente. Se è scaduta, conservare il pezzo e il saldo senza prorogare. Rendere la prenotazione idempotente solo per l’identico tentativo ancora aperto, impedendo di riaprire un saldo. Provare commit a cavallo della scadenza, errore dopo commit e duplicati.

### C-5 · Il foglio presenta ogni conferma come prezzo sconosciuto

`TranscribeChoices.kt:55–63`, `TranscribeChoiceActivity.kt:58–79`, `AiAssistTranscribeHost.kt:297–311,617–623`, `AiAssistTranscribe.kt:434–438`, `ai-bridge.md:1084–1088`, `proposta-r37-ia.md:1418–1424`.

Anche con `quote.estimatedMicros` valorizzato il testo afferma che il prezzo è sconosciuto. Manca la durata disponibile e, dopo un ripiego, mancano spesa già sostenuta e stima residua. «Non chiedere più» è un pulsante che autorizza subito, anziché una casella separata dal sì. L’avviso sulla spesa senza limite c’è nel testo dell’engine (`AiAssistTexts.kt:161–162`). L’Activity usa `android.app.AlertDialog` come `AssistConfirmActivity.kt:99–115`, ma non usa componenti Fluid come richiesto in `F5a-brief.md:82`.

**Correzione.** Distinguere preventivo noto e ignoto, mostrare la durata se disponibile, importi e valuta solo nel foglio, conferma separata dalla casella G2. Conservare le protezioni sui tocchi e verificare il ramo con preventivo già calcolato e addebiti precedenti.

### C-6 · La revoca dalle impostazioni può lasciare file e stato in sospeso

`AssistAppsRoute.kt:169–196,314–321`, `AssistAppsViewModel.kt:131–145,155–169,208–217`, `AiAssistHost.kt:317–325,370–391`, `AiAssistTranscribeHost.kt:932–959`, `DatabaseModule.kt:235–245`, `TranscribeKit.kt:141`.

Il blocco dell’app parte dalla UI con `runSyncAction` sul filo chiamante. Il ponte invalida il consenso e chiede l’interruzione dell’invio, poi `removeRevoked` percorre `jobs.all()`. Il DAO sincrono su Room di produzione non ammette il filo principale. Il ponte assorbe l’eccezione della parte. Il cambio di revisione continua a impedire nuovi invii, ma la pulizia delle righe, dei temporanei e la ricevuta `consent_revoked` possono aspettare un altro giro. Il test abilita `allowMainThreadQueries()`. Manca anche l’avviso preventivo con numero di lavori e spesa previsto da P-36 § 11. Le impostazioni specifiche sono pianificate nella .5b.

**Correzione.** Eseguire la revoca durevole su IO, verificare il ritiro e riprenderlo se incompleto. Provare la UI vera con Room senza deroga, un invio e un parziale aperti. Conservare l’addebito e togliere l’accesso al contenuto. Aggiungere l’avviso prima dell’azione.

### C-7 · Il collegamento alla conferma non identifica l’app proprietaria

`app/src/main/AndroidManifest.xml:190–207`, `TranscribeChoiceActivity.kt:31–46,74–86`, `TranscribeChoices.kt:48–57,132–135`, `AiAssistTranscribeJobs.kt:383–392`, `AiAssistPolicy.kt:42–47,161,173`.

L’Activity esportata non richiede un permesso. Un’app che conosce un indirizzo valido può chiedere di aprire il foglio anche per un lavoro altrui. La schermata valida lo schema, l’host, il percorso e la forma dell’ID, poi prende la prima pausa con quell’ID da tutte le app. Il pacchetto della risposta viene da quella riga. In produzione la tabella abilita soltanto Notes, mentre in sviluppo sono ammesse anche varianti. Due lavori omonimi possono quindi essere confusi. La scelta richiede comunque un tocco nel foglio di PampAI. Non ho trovato una risposta automatica dall’Intent né una consegna del testo al chiamante.

**Correzione.** Limitare l’ingresso ai client autorizzati compatibili con le varianti, collegare l’apertura ad app, lavoro e decisione, rifiutare i casi ambigui e usare una destinazione interna esplicita per la notifica propria. `confirmUri(packageName, jobId)` è ridefinibile. Concordare la forma con Notes. Il permesso del campanello non protegge automaticamente l’Activity.

### C-8 · Integrità del pezzo e durata reale restano senza verifica prima dell’invio

`PampaiTranscribeTemps.kt:78–113,157–163`, `AndroidTranscribeCodec.kt:25–36,50–56,93–128`, `PampaiLongTranscriber.kt:134–152`, `AiAssistTranscribeHost.kt:1156–1166`, `ai-bridge.md:1007–1013`.

Il preparatore restituisce il MIME dichiarato e accetta la durata dichiarata quando non trova quella nell’intestazione. Il codec seleziona la prima traccia audio e forza un avanzamento minimo di un millisecondo anche senza campioni sufficienti. Un file privo di durata con durata dichiarata troppo breve può essere troncato e risultare completo. Inoltre il peso e lo SHA-256 del pezzo vengono salvati, ma dopo un arresto l’invio verifica soltanto `isFile`. Un pezzo privato danneggiato o troncato è ancora candidabile alla spesa.

**Correzione.** Controllare compatibilità del contenitore e durata effettiva, gestire esplicitamente EOF prematuro e zero campioni, convalidare peso e impronta dei pezzi rimasti prima della rete. Ripreparare soltanto la parte non pagata se possibile. Provare sorgente senza durata, file alterato a peso invariato e pezzo mancante dopo il rilascio dell’URI.

### C-9 · Alcuni errori e importi perdono il loro significato

`TranscriptionCodec.kt:33–45`, `PampaiLongTranscriber.kt:174–195`, `AiAssistTranscribeSettlement.kt:15–20`, `AiAssistTranscribeHost.kt:1576–1585,1797–1804`, `PampaiTranscribeJobs.kt:124–135`, `TranscribeWiring.kt:102–113`.

P-37 traduce il rifiuto della lingua in `BadRequest(..., "language_unsupported")`. PampAI lo riduce a 400 generico. Notes riceve `failed` e perde l’azione di scelta della lingua. Separatamente, un successo senza `usage.cost` produce nel ponte un incremento basato sulla prenotazione, eventualmente zero con costo ignoto. Il DAO lo salva sempre come `chargedMicros`. Quando è positivo, `observedPrice` lo riusa come se fosse una nuova osservazione del fornitore. Così una stima può alimentare le successive e un importo ignoto non è distinguibile dallo zero nel registro per tentativo.

**Correzione.** Conservare l’errore di lingua quando il rifiuto è certo e senza costo. Registrare la provenienza dell’importo, mantenere il costo ignoto distinto e apprendere la tariffa soltanto da importi attestati. Provare prima risposta prezzata e seconda senza costo, poi riavvio e confronto tra registro, stima e ricevuta.

## Note

### N-1 · Room v16, migrazione e copia preventiva

`PampaiDatabase.kt:521–555,574–580`, `TranscribeTables.kt:23–56,64–111,119–163,172–235`, `Migration15To16Test.kt:42–101,103–148,177–223`, `DatabaseModule.kt:180,235–245`, `DatabaseSafety.kt:513–522`.

Ho confrontato i JSON esportati. Le 32 entità precedenti e le viste sono identiche. Le 6 entità aggiunte portano il totale a 38, con 6 indici secondari, nessuna nuova chiave esterna e nessuna colonna nullable priva di default. `16.json` ha identity hash `3e085f25c0ca843a6bc4c1ddba463b8d`. I file 7–15 normalizzati LF corrispondono alla base e agli hash della prova. Ho creato in SQLite in memoria lo schema 15, inserito una conversazione inventata e applicato le sole nuove istruzioni di creazione di tabelle e indici esportate. La riga è rimasta, `integrity_check` ha dato `ok` e `foreign_key_check` zero righe. Questo controllo non esegue il codice generato da Room.

La prova di migrazione verifica righe di sei tabelle e usa `MigrationTestHelper`. Quella di backup passa davvero da `DatabaseModule.provideDatabase` e riapre la copia v15 controllando versione, riga e assenza di `assist_transcribe_jobs`. Non esegue tutto `DataStartup`. `MigrationsTest.kt:26–34` ha l’elenco automatico riportato a mano su entrambi i lati, quindi da solo non prova l’annotazione. Da aggiungere rami fratelli, allegati e valore chiaramente fittizio simile a una chiave come da brief comune. L’assenza di cascata conserva correttamente la spesa dopo il rilascio. Richiede però pulizie esplicite per le altre tabelle, in particolare B-6 e C-3.

### N-2 · Risultati, notifiche e privacy

`core-assistant/src/main/AndroidManifest.xml:5–6,22–26,37–49`, `app/src/main/AndroidManifest.xml:34`, `PampaiResultIndex.kt:18–38`, `PampaiResultProvider.kt:14–19`, `AiAssistResults.kt:123–130,976–989,1196–1229,1253–1293`, `AiAssistTranscribeJobs.kt:386–392`, `PampaiTranscribeEvents.kt:106–150`.

L’indice conserva i campi del registro comune. Quando il grafo esiste, il provider usa lo stesso registro, è privato, ammette concessioni per URI e apre in sola lettura dopo verifica di UID, permesso e scadenza. La dichiarazione di firma `${applicationId}.permission.TRANSCRIPTION` limita i destinatari del campanello, che è indirizzato al pacchetto e porta solo ID e stato. Nessun `uses-permission` aggiunto nel diff. Da verificare nella coppia di APK la richiesta del permesso da parte di Notes e il rinnovo del permesso sul risultato dopo riavvio.

Nei nuovi log ho trovato solo tipi di errore. Nessun testo o titolo della registrazione nella notifica né percorso diretto verso `assist_history` o `usage_events`. Il testo vive nel corpo privato del lavoro, soggetto a C-3. Il servizio usa frase generica, canale silenzioso e barra indeterminata. Nei seguiti manca `KEY_PACKAGE` e viene usato il pacchetto di PampAI come ripiego (`TranscribeWorker.kt:62–63,118–125`), quindi si può leggere «un’app Pampa» invece del nome di Notes. Passare l’etichetta verificata del lavoro effettivo. Il canale usa `IMPORTANCE_LOW`, mentre P-36 § 8 indica importanza minima. Verificare il comportamento effettivo del servizio sul sistema previsto.

### N-3 · Servizio in primo piano e ripresa

`core-assistant/build.gradle:56–57`, `TranscribeWorker.kt:58–83`, `AiAssistTranscribeHost.kt:67–79,1194–1210,1353–1407,1848–1885`.

Ho ispezionato il bytecode locale di `androidx.work:work-runtime:2.12.0`. `SystemForegroundService.onTimeout(int,int)` delega al dispatcher. `SystemForegroundDispatcher.onTimeout` confronta il tipo, chiama `stopForegroundWork` e poi `stop`. `WorkerWrapper` distingue lo stop di sistema e ripristina lo stato del lavoro interrotto. La delega a WorkManager per `dataSync` è motivata. Non occorre trasferire qui `onDeviceTimeout` del nano. Resta necessario provare che il worker reale si fermi e recuperi da Room anche con B-1 e B-7 risolti.

Il ponte serializza preparazione e invio con mutex distinti. Sul normale checkpoint sceglie `chunks.size` e, con marcatore durevole privo di prova successiva, tratta il pezzo come incerto e applica `stop` o `continue`. Non ho trovato una ripetizione automatica di un pezzo già salvato `done`. Il pericolo di B-3 avviene prima che si registri l’esito corretto.

### N-4 · Tetto giornaliero e variante di prova

`TranscribeWiring.kt:69–79`, `PampaiLongTranscriber.kt:147–153`, `PampaiAssistTranscriber.kt:163–169`, `UsageRoute.kt:225–243`, `F5a-report.md:204–208`, `ScriptedProvider.kt:186–223`, `CopioneAi.kt:79–95`.

Il registro della trascrizione non passa per il contatore giornaliero AI-06. Anche se la schermata dice che ogni tentativo conta, un pezzo può partire con il contatore pieno. Il brief prescrive i tetti della trascrizione e lascia aperta questa interazione. Rendere esplicita la decisione di prodotto e allineare controllo, testo e prova prima dell’uscita. Il copione distingue `longJob` e dettatura e produce parole sintetiche. Il ramo di errore lancia prima del marcatore e da solo non simula un servizio che ha ricevuto l’audio.

`AssistExecutor.kt:358–392` conserva `strictToolExecution = true`. Non risultano nuovi `AskInput`, modifiche al prompt o ai due test richiesti nel diff. I risultati numerici delle suite sono dichiarati dall’implementatore.

## Verifica dei sei rilievi attribuiti all’engine

I sei punti sono in `F5a-report.md:213–229` (§ 7). Il § 9 contiene le richieste all’orchestratore.

| Punto | Riscontro e azione |
|---|---|
| 1 · Avvio | Confermato il comportamento sincrono di `AiAssistHost.kt:281–284` e `AiAssistTranscribeHost.kt:52–79`. Richiede il deposito pronto. La dipendenza circolare è di PampAI. Il ripiego permanente è inadeguato, vedi B-1. |
| 2 · Impronta | `AiAssistFileOffers.kt:33–50` è interno. `PampaiTranscribeTemps.kt:205–227` coincide per finestre, ordine e lunghezza. La verifica del ponte avviene anche in `AiAssistTranscribeJobs.kt:15–35` quando l’impronta è disponibile. È una duplicazione da tenere allineata. Aggiungere una prova con un’offerta vera, perché il test locale ripete la formula. |
| 3 · Codec | `FluidAudioWriters.kt:149` è interno. `AiAssistTranscribeJobs.kt:54–68` e `ai-bridge.md:1007–1013` affidano il codec a PampAI. L’assenza di un’implementazione pubblica è un limite di riuso. Il ripiego attuale richiede B-7 e C-8. |
| 4 · Client | `AiAssistTranscribeWire.kt:5` è interno. `AiAssistClient.kt:188–214` ha costruttore primario interno e costruttore Android pubblico. `AiAssistTranscribeClient.kt:41–67,73–75,98–113` espone le operazioni. Il JSON manuale è utile per il banco, ma va completato con il client pubblico e il lettore. |
| 5 · Indirizzo | Il valore di serie in `AiAssistTranscribeJobs.kt:383` omette l’app. Il metodo riceve il pacchetto ed è ridefinibile. L’ID è dato dal client e validato per forma (`AiAssistTranscribe.kt:106–108`). Il rischio non si riduce alla probabilità di collisione del generatore. Vedi C-7. |
| 6 · Parole e riserva | Con sole alternative `word`, `segmentOption` cerca un servizio con precisione diversa e `continue_without_words` può finire in `waiting_quota` (`AiAssistTranscribeHost.kt:749–765,1758–1768`). È riproducibile per lettura e merita chiarimento su come presentare l’opzione. Non forzare un altro servizio a pagamento. La notifica di riserva è invece esplicitamente richiesta in P-36 §§ 4, 8 e 15.14 (`proposta-r37-ia.md:1373–1381,1478–1484,1578–1584`). Le prove 6 e 7 riguardano il caso letto. La misurazione di PampAI resta difettosa, vedi C-1. |

## Copertura verificata per lettura delle prove

Ho escluso le prove 1–4 e 15 come richiesto. I nomi delle prove P-36 sono riconoscibili e sotto i 50 caratteri. Salvo diversa indicazione, le righe della tabella si riferiscono a `TranscribeChoicesTest.kt`. «Coperta» significa che il sorgente contiene un controllo pertinente nel banco indicato. Nessun test Kotlin è stato eseguito in questa revisione.

| P-36 § 15 | Riscontro |
|---|---|
| 5 | **Parziale**, righe 63–84 e `TranscribeChoicesSheetTest.kt:50–64`. Il primo lavoro è solo. All’arrivo del secondo ha già finito. Si cambia fornitore da Mistral a OpenRouter. Manca il cambio di modello dello stesso fornitore con un lavoro davvero in coda, oltre al tocco vecchio. |
| 6 | Righe 86–101. Verifica lettura prima della riserva, annullamento, spesa zero e nessuna chiamata. Il foglio è coperto separatamente in `TranscribeChoicesSheetTest.kt:66–74`. |
| 7 | **Parziale**, righe 103–141. Controlla attesa e altro servizio, assenza del nano e avvisi dopo lettura. Non sceglie `continue_without_words`. |
| 8 | Righe 143–169. Controlla incerto, blocco di altro lavoro pagato, riavvio del grafo e passaggio a gratuito. Manca la verifica che, presa la decisione, riparta anche il lavoro bloccato. |
| 9 | Righe 171–185. Controlla `unresolved`, inizio e numero di chiamate, senza identificare i file inviati o verificare la fine dell’intervallo. |
| 10 | Righe 187–205. Verifica entrambi gli ordini dei tetti, la valuta e l’assenza di chiamate. |
| 11 | `TranscribeWorkerTest.kt:92–102` verifica la notifica costruita con etichetta fissa, senza testo e numeri. Manca il seguito WorkManager e la verifica del canale sul sistema. |
| 12 | Righe 207–223. Rifiuto e ripiego verificati su servizi finti. Il prezzo del secondo è inserito dal banco. Aggiungere conteggio aperture e verifica col catalogo effettivo. |
| 13 | **Parziale**, righe 225–281 e `TranscribeChoicesSheetTest.kt:34–40,76–89`. Gli stati vengono assegnati dal test. `askBilling` e `setBilling` sono sostituiti. Con «Non lo so» il test arriva alla richiesta di prezzo, senza mai confermare e saldare. Mancano B-4 e B-5. |
| 14 | **Insufficiente**, righe 45–54,283–304. Verifica conteggi finali con spazzate manuali. Non dimostra soglia reale né pubblicazione unica, vedi C-1. |
| 16 | Righe 306–322. Osserva il progresso del secondo lavoro e quello prioritario del primo dopo la scelta nel ponte. Non attraversa la catena di B-9. |
| 17 | **Asserzione inefficace**, righe 324–344. Al giorno 8 confronta `state` con `expired`, che è un `reason`. Anche `failed/expired` passa. La verifica finale può leggere un lavoro già scaduto al giorno 8. Verificare stato ancora vivo, `expiresAt` spostato e poi scadenza esatta, intervalli mancanti, testo conservato e file audio eliminati. |
| 18 | **Parziale**, righe 346–361. I 15.000 micro sono controllati, ma `TranscribeKit.kt:314–324` semina la tariffa e il finto restituisce proprio quella. Nessuna verifica della cartella, apprendimento dal primo uso, chiave fatturata, risposta con costo e quota o costo assente. |
| 19 | Righe 363–375. Controlla origine dal servizio e lingua richiesta con risposte sintetiche. Parser reale del fornitore e nano fuori dalla prova. |

### Allegato B § 10 e altre prove del brief

- **Processo e ripresa.** `TranscribeKit.kt:137–142,198–217` mantiene Room in memoria, gli stessi oggetti e la JVM. `TranscribeDurableTest.kt:93–112` ricrea il grafo fra pezzi gratuiti oppure **prima del primo passo** di preparazione. `:114–133` cancella cooperativamente il passo col timeout, lasciando al ponte la possibilità di liquidarlo prima del riavvio. Riprovare su deposito riaperto con righe ferme prima e dopo il marcatore, pezzo pagato già concluso e checkpoint parziale. Contare ID e intervalli dei pezzi.
- **URI e taglio.** `TranscribeDurableTest.kt:60–91` toglie l’accesso prima della prima apertura e cambia il peso. `TranscribeTempsTest.kt:55–126` copre separatamente tagli, checkpoint, divisione e impronta. Mancano perdita dopo un taglio persistito, rinnovo con impronta diversa a pari peso nel percorso completo, vero M4A con indice in fondo, revoca dopo `audioReleased` e 413 attraverso il trasporto. Il codec del banco scrive byte sintetici (`TranscribeKit.kt:80–96`).
- **Annullamento e revoca.** `TranscribeDurableTest.kt:135–163` annulla prima del primo passo e fra due passi, revoca dopo la preparazione. Mancano annullamento mentre il trasporto ha già inviato, risposta fatturata tardiva, ritiro del parziale già aperto, lavoro terminato e ogni pausa. Controllare anche la seconda chiamata e la pulizia del relativo avviso.
- **Risultato e privacy.** `TranscribeKit.kt:303–312` apre il registro direttamente. `TranscribeDurableTest.kt:41–58,165–181` controlla tempi assoluti, parser e storia vuota, ma non il provider Android, l’UID estraneo, la lettura dopo 10 minuti, il rinnovo, il rilascio, l’alterazione del file o l’apertura da Notes. `TranscribeAdaptersTest.kt:61–77` cerca «parola» in un JSON che in quel caso non ha parole. La prova seguente conferma giustamente che il JSON privato le contiene. Inserire sentinelle in testo e cartella e controllare i veri `toString`, log e notifiche.
- **Protocollo e trasporto.** `TranscribeGate` fissa firma e pacchetto, `FakeStt` chiama manualmente il marcatore e non consegna un `ProviderSettlement` (`TranscribeKit.kt:67–72,100–115`). Mancano in questo delta i casi di scope assente, doppio ID e conflitto, tutti i rifiuti prima dell’apertura, limiti degli eventi, errori applicativi con costo, precisione mista e cambio di servizio senza parole. `TranscribeDurableTest.kt:197–205` usa Groq gratuito, non conta gli invii e accetta qualunque stato diverso da `done`. Non dimostra un 5xx gratuito o l’assenza di reinvii. `TranscribeAdaptersTest.kt:164` confronta una revisione con un’altra aumentata di 100, senza provare l’indipendenza fra chiavi.
- **Lavoratore e fogli.** `TranscribeWorkerTest.kt:71–90` inietta l’ospite pronto. `TranscribeChoiceActivityTest.kt:33–50,104–116` usa un foglio finto e verifica la risoluzione di un URI e un percorso diverso. Non verifica la provenienza o l’omonimia. `CopioneTrascrizioneTest.kt:35–65` esercita il fornitore di prova direttamente. Ripetere i controlli con l’avvio reale e un ciclo oltre il limite di un giro. Il requisito di prove inizialmente rosse è dichiarato mancato in `F5a-report.md:198–200`.

## Cosa resta non verificato

Non ho eseguito build, lint, test JVM/Robolectric, migrazioni generate, backup fisico, chiamate cloud, codec Android, Binder fra processi, gesti, riavvio di sistema o timeout sul dispositivo. Non ho verificato gli XML o gli APK della build descritta in `F5a-report.md:148–186`. I risultati di quella build restano dichiarazioni del report. La compatibilità completa con Notes, il sigillo delle varianti e la lezione di due ore restano da dimostrare. Le impostazioni della .5b, P-40 e il nano sono esclusi da questo verdetto.

Per il prossimo giro partirei dal test a freddo con i passi reali, dal consenso tramite Activity e dal caso P-37 con addebito e 429. Sono i tre controlli che distinguono più rapidamente il percorso distribuito dal banco attuale.
