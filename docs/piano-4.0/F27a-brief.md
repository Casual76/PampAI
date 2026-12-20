# F12.pampai.27a · La modifica delle foto per le altre app — brief

**Tre consegne, sei tappe, Room v18.** MyCloud Gallery e Fluid Keyboard mandano ad Aria una foto e
un'istruzione. PampAI restituisce una copia privata. La scelta del servizio e del modello spetta ad Alessio,
anche con un solo modello disponibile. Nessuna domanda di prodotto aperta.

Leggere [regole comuni](brief-comune.md), [piano](piano.md) 166–190, 1164–1231, 1316–1322 e § 8,
[decisioni](richieste/decisioni-9-12.md) A1–A8, D3–D6, E2, E5–E7, G3, G6, H2–H5, **I1–I2**,
[proposta](richieste/proposta-r37-ia.md) P-31a, P-31c, P-32, P-33, P-35 § 6 e § 3.3,
[Allegato A](richieste/assist-image-edit.md) §§ 3–10 e [revisione del brief](revisioni/F27a-brief-revisione-opus.md).
Per il riuso vedere [brief .5a](F5a-brief.md), [report .5a](F5a-report.md), [brief .5b](F5b-brief.md) e
[report .5b](F5b-report.md). Prevalgono le decisioni e il contratto aggiornato.

Worktree `D:\t3-worktrees\pampai\f12-27a`, ramo `f12/27a-modifica-foto`. Codice esaminato a `801ba355`
e `origin/f12/6d-piu-chat@fe4a246a` (solo due verbali in più rispetto a `fe82200b`). Partire dopo l'unione
della .6d, riallineare prima il ramo e verificare schema e punti d'integrazione. Engine in sola lettura
`C:\VibeCoded Projects\PampAI\engine`, `v4.0.0-r38@2f13ea06`. R39 e R40 sono impegni futuri (§ 8).
I riferimenti sono verifiche del sorgente. Le prove indicate qui vanno eseguite da chi implementa.

## 1. Cosa vede Alessio

- **Impostazioni → Modelli → Modifica delle foto.** «Scegli un modello», poi servizio, modello e costo
  indicativo per modifica. La scelta è unica per le due app e distinta da «Supporto per le immagini» della
  chat. Se manca una chiave, «Vai a Chiavi e privacy». Se si sceglie Gemini e la fatturazione è «Non detto»,
  chiedere lì una volta per quella chiave «La fatturazione è attiva?» con «Sì», «No», «Non lo so».
  Annullando non si salva la nuova scelta. «No» rende il modello indisponibile. «Non lo so» conta a pagamento.
  Con «Solo modelli gratuiti» attivo e nessuna opzione idonea, «Nessun modello gratuito modifica le foto».
  «Se lo spegni, anche Aria e la trascrizione potranno usare modelli a pagamento». Mai spegnerlo da soli.
- **Primo consenso.** Un solo foglio per app e foto, o solo per il permesso che manca. Mostrare `step.question`
  **intera**, compresi gli avvisi della tastiera su dettatura e chat. Sotto, un solo paragrafo di PampAI
  se il foglio chiede `image_edit`. Nel testo sostituire i segnaposto con la scelta verificata e con
  «gratuito», «circa 0,04 USD a modifica» o «prezzo non noto». Nella variante di prova il titolo identifica
  **«PampAI di prova»** (A6). Mantenere i tasti del ponte.
  - Gallery — «Ora useresti [servizio e modello], [costo]. Ti chiederemo conferma per ogni modifica a
    pagamento. La copia resta in PampAI al massimo un'ora.»
  - Keyboard — «Ora useresti [servizio e modello], [costo]. Le modifiche che chiedi partono anche se costano.
    Ti chiederemo conferma alla prima modifica con prezzo ignoto, per richieste ravvicinate, in secondo piano
    o con testo non fidato. La copia resta in PampAI al massimo un'ora.»
- **Ogni modifica a pagamento di Gallery**, compresa la prima, ha una conferma distinta. Sulla R38, mentre
  Gallery è davanti, di norma arriva la notifica «Aria aspetta il tuo sì». Toccandola e sbloccando si apre
  «MyCloud Gallery vuole modificare una foto con [servizio e modello]», con la stima oppure «Il prezzo non è
  noto. La modifica può costare». «Modifica» o «Annulla». Nessuna anteprima o istruzione. Il no vale solo
  per quel lavoro. La notifica non autorizza mai una spesa.
- **Prima di iniziare** verificare permesso, notifiche dell'app e canale delle conferme. Se spenti, mostrare
  «Attiva le notifiche di PampAI per confermare le modifiche» e «Attiva le notifiche» nel primo foglio,
  nella riga del modello e nella pagina dell'app. Il tasto chiede il permesso dove possibile o apre le
  impostazioni dell'app o del canale. Ricontrollare al ritorno. Gallery a pagamento resta indisponibile
  con questo motivo già nello scope (§ 5). Non bloccare una richiesta che non richiede il sì.
- **App che usano PampAI → nome app.** «Modifica delle foto» con «Consenti», «Chiedi», «Nega», limite
  modificabile «Fino a 30 modifiche in 24 ore» e per Keyboard «Chiedi di nuovo» accanto ai modelli
  autorizzati a prezzo ignoto. Stessi avvisi attivando da qui. Prima di revocare durante un invio,
  «La modifica si ferma. Se la foto è già partita, il servizio potrebbe addebitartela».
- **Consumi** mostra modifiche per app, servizio e modello, con importi dichiarati, stimati, ignoti o da
  verificare. Nessuna voce in «Dalle app», nei ricordi o nelle chat recenti.

## 2. Cosa riusare

`C`, `F`, `A` indicano `core-assistant`, `feature-assistant` e `app` sotto `src/main/kotlin/dev/pampa/pampai/`
più `core/assistant/`, `feature/assistant/` o niente. `B` è `engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/`,
`H` è `B/AiAssistImageEditHost.kt`, `E` è `engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/`.
Per le prove sostituire `main` con `test` o `testFixtures`. Nell'engine leggere `docs/riferimento/api/ai-bridge.md:658–659,673 ss.`
e `docs/riferimento/moduli/ai-bridge.md:1464–1628,1685–1702`.

| Punto | Punto di integrazione e modifica necessaria |
|---|---|
| Ospite | `A/assist/PampaiAssistHost.kt:22–36`, `A/PampaiApplication.kt:56–68,128–148`, `C/assist/PampaiAssistHosting.kt:139–170,307–320` e `AssistReadiness.kt:28–38`. Aggiungere la parte foto al grafo definitivo dopo `DataStartup.usable` (PA-22), mantenere il provvisorio non pronto. |
| Risultati | `C/assist/transcribe/TranscribeWiring.kt:121–125`, `PampaiResultIndex.kt:13–38` e `PampaiResultProvider.kt:17–25` condividono già il registro P-31a. `core-assistant/src/main/AndroidManifest.xml:37–50` dichiara `dataSync` e `${applicationId}.ai.result`. Nessun altro provider. |
| Consenso | `A/assist/AssistGateActivity.kt:63–95,111–159` scarta `NeedsImageEdit`. Estendere l'attesa dell'ospite completo e il filtro. `B/AiAssistConsent.kt:142–185,374–415,533–590` e `AiAssistConsentNeeds.kt:101–106` offrono deposito, foglio e risposte. |
| Chiavi | `C/db/TranscribeTables.kt:23–126` contiene indice, stato delle chiavi e sì per modello. `C/assist/transcribe/PampaiKeyStates.kt:27–62` e `TranscriptionBilling.kt:18–55` gestiscono revisione e cambio con `KeyStoreWriteLock`. Riutilizzare il foglio di `F/settings/TranscriptionModels.kt:135–179`. |
| Pagine | `F/settings/SettingsRoute.kt:68–85,129–132,220–223`, `SettingsDirectory.kt:116–124,138–146`, `AssistantSettingsItems.kt:164–179`. Riga nel gruppo «Configurazione» di `OVERVIEW` anche senza chiavi. `F/assist/AssistAppsViewModel.kt:120–158,175–209` e `AssistAppsRoute.kt:225–247,394–406` per i permessi. |
| Importi | `C/assist/AssistUsage.kt:15–49` può saltare la scrittura, `C/usage/UsageRepository.kt:97–129,141–177` stima testo e audio e può conservare messaggi del servizio. Scrivere direttamente il consumo foto (§ 5). Correggere `F/usage/UsageViewModel.kt:241–285,300–305` e `UsageRoute.kt:232–244,300–310,374–386,458–466` per non assimilare prezzo ignoto a zero o stima ad addebito. |

**Dopo la .6d** (righe a `fe4a246a`) mantenere indipendenti le tre chat, la quarta in attesa, il posto
della sessione e le conferme per turno (`C/runtime/AssistantRuntime.kt:185–204`, `TurnQueue.kt:13–58`,
`PampaiConfirmationGate.kt:15–43`). Nessuna foto in `ReplyInbox.kt:14–45`, nel conteggio o nel comando
«Ferma» di `C/service/AssistantForegroundService.kt:69–102` e `AssistantNotifications.kt:51–66`.
Condividere solo il coordinamento dei limiti e dei consumi indicato al § 5.

## 3. Un lavoro, dal gesto alla copia

1. **Identità e permessi.** Protocollo 5, `assist_image_edit` v1, `history=none`. Solo Gallery e Keyboard
   con `ScopeImageEdit`, firma e pacchetto unico dall'UID (`B/AiAssistPolicy.kt:41–60,161–190`,
   `AiAssistHostProvider.kt:66–114`). Controllare chiamante prima degli extra anche nel ripiego P-110.
   L'app controlla lo scope e usa `consentIntent(needs)`. In PampAI `callerOf`, `consentHost()`, parte
   presente, `begin` e `answer`. Il no iniziale blocca l'app, a permesso app già dato nega solo il bisogno.
   Indietro o avvio incompleto non decidono. Nessun consenso implicito per file, web o galleria.
2. **Accettazione.** Un `AiAssistImageEditHost` nel grafo, con `ModificaFotoPampai : AiAssistImageEditor`,
   `AiAssistContentFileReader`, `DirectoryAiAssistImageTemps`, codec Android, ricevute, approvazioni e
   lavoro accelerato reali. Passare lo stesso `TranscribeParts.registry`. Lasciare prima la trascrizione,
   che esegue già `sweep(startup=true)` (`B/AiAssistTranscribeHost.kt:52–66`). Se manca il registro o il
   recupero foto fallisce non offrire le foto. Preservare Notes e gli altri ingressi. DAO e codec su IO.
   Dopo i controlli locali (§§ 5 e 8), H 199–284 prenota spazio per il risultato e salva `accepted`.
3. **Lettura immediata.** Copiare foto e maschera entro 60 s in `noBackupFilesDir/image-edit/in/`,
   nomi casuali. R38 controlla proprietario, peso effettivo, formato, misure e selezione. Nessuna rete.
   Solo dopo la lettura parte, se necessaria, l'attesa di `editor.confirm`, fino a 120 s propri.
4. **Posto dopo il sì.** Una modifica alla volta, coda breve fino a 60 s dopo il sì. Una Gallery in attesa
   di conferma non occupa il posto della tastiera. Usare i limiti A5 del ponte, 6 accettazioni al minuto e
   30 nelle ultime 24 ore per app, personalizzabili con `perDay` positivo (H 401–417,428–505). Anche un no
   successivo all'accettazione conta per A5. Nessuna prenotazione di denaro fino all'ammissione del trasporto.
5. **Worker.** Solo con posto ottenuto, `scheduled` e `enqueueUniqueWork` per impronta di archivio, app e
   operazione, `KEEP`, `setExpedited(DROP_WORK_REQUEST)`. Passare solo gli identificativi minimi.
   Rifiuto o mancato avvio entro 10 s → `busy` senza spesa. Ignorare partenze tardive. Prima di Android 12
   fornire `getForegroundInfo`, notifica muta `dataSync` «Aria sta modificando una foto». Il worker verifica
   archivio, dati e ospite del processo. Chiama `runWork(pkg, opId)` una volta e restituisce solo successo
   o fallimento, mai `retry`. Vedere `C/assist/transcribe/TranscribeWorker.kt:49–70,132–165` per Hilt
   e pulizia periodica, senza copiarne la ripresa automatica.
6. **Invio e ritorno.** R38 prepara il ritaglio, chiama `put(editing)` poi `editor.edit(call)`. Applicare § 5.
   Unica `ImageEditRequest` con ID fissato, `call.image`, MIME, `call.prompt` già delimitato se non fidato,
   eventuale `call.mask` nativa e risoluzione supportata. Per la ricomposizione senza maschera nativa
   anteporre «Cambia solo quello che chiede l'istruzione. Lascia il resto identico». Mai ricostruire il testo
   da `call.instruction`. Restituire `AiAssistImageEditOutput` con byte, MIME, servizio, modello e classe di costo,
   omettendo il testo opzionale. Il ponte elimina gli ingressi, ricompone, pubblica, tenta di salvare `done`
   e consegna (H 799–940). Stato, annullamento e pulizia al § 7.

## 4. Il sì e la notifica

| Dopo i permessi per app e foto | Gallery | Keyboard |
|---|---|---|
| Tocco fidato, gratuito | Parte | Parte |
| Tocco fidato, pagato a prezzo noto | Sì ogni volta (A2) | Parte (H2) |
| Prezzo ignoto senza tetto in denaro | Sì ogni volta | Primo sì per servizio e modello (H4) |
| `untrusted` anche gratuito, secondo piano o futuro `touched` | Sì puntuale | Sì puntuale |
| Dalla quarta modifica della tastiera in 5 minuti | Restano A2 e A3 | Sì puntuale finché la finestra non si libera |

Prima i blocchi del § 5. H 446–483,527–562 decide quando chiedere. Un sì puntuale per raffica, origine
o testo non fidato non salva H4. Solo con `unknownPriceFirstTime=true` mostrare «Il prezzo non è noto.
Se consenti, da ora questo modello potrà partire senza chiedertelo e senza un limite di spesa. Puoi cambiare
idea in App che usano PampAI». Tasti «Consenti per questo modello» e «Annulla».

- Attesa cancellabile per app e `opId`, gettone casuale monouso, termine monotono. Non usare il broker
  delle scritture che rifiuta i non fidati (`C/assist/AssistConfirmationBroker.kt:126–132`).
  Provare la finestra se consentito. Se non è visibile entro **400 ms**, o subito se l'apertura è impedita,
  pubblicare una notifica privata per quella richiesta. È la via normale da Gallery sulla R38
  ([avvii Android dallo sfondo](https://developer.android.com/guide/components/activities/secure-bal)).
  A schermo bloccato solo «Apri PampAI». `PendingIntent` interno, esplicito, immutabile e distinto, senza
  tasti di pagamento. Se nessuna via è disponibile chiudere senza invio. Se il blocco arriva a richiesta
  avviata R38 può restituire solo `cancelled` per `confirm=false` (H 460–470).
- Una finestra alla volta. Altre richieste raggiungibili dal proprio avviso entro i 120 s. **Home o cambio
  app ripropongono la notifica**, rotazione riaggancia, Indietro o «Annulla» chiudono con no. Rimozione
  dell'unico avviso senza finestra chiude con no. A scadenza, revoca o riavvio invalidare gli accessi e
  ritirare gli avvisi. Riferimenti .4d in `AssistConfirmationBroker.kt:144–159,188–199,248`,
  `A/assist/AssistConfirmActivity.kt:75–87` e `AndroidAssistConfirmationPresenter.kt:30–106`.
- `AiAssistImageEditApprovals` (`B/AiAssistImages.kt:376–395`, H 471–475,519) usa in memoria «servizio|ID».
  Salvare H4 in `assist_model_approvals` per pacchetto, `service=foto/<provider.id>` e ID intero, con la
  revisione foto corrente. Persistenza prima di restituire vero dal foglio H4. Il successivo `approve`,
  privo di `opId`, è idempotente e non ricrea un sì revocato. Mai salvare da un foglio scaduto. Revoca
  singola confrontando anche `approvedAtMillis`. Cambiare modello e tornare al precedente conserva il suo sì.
- Escludere `foto/` dalla riconciliazione di Notes (`C/assist/transcribe/TranscribeWiring.kt:160–163`,
  anche nella cancellazione per pacchetto) e dall'elenco `TranscriptionSettings.kt:188–199`. Lasciare
  `clearOtherModels` e `clearService` invariati, filtrano per servizio esatto (`C/db/TranscribeTables.kt:108–112`).

## 5. Modello, controlli e soldi

### Una scelta condivisa

- Salvare insieme servizio, ID e revisione in `C/settings/PampaiSettingsStore.kt:45–46,119–125,166,246`.
  Nessuna scelta automatica, nemmeno se il modello sparisce. Un unico risolutore per impostazioni, scope
  e lavoro. `capabilities(caller)` è sincrona. Usare dati locali coerenti e aggiornati, altrimenti
  `not_ready`. Nessun aggiornamento catalogo o verifica chiavi in rete scatenati da scope, consenso o lavoro.
- `ProviderFactory.build(provider, settings)` con chiave verificata e scelta corrente, `ready.catalogue.image`
  e `ready.provider as? ImageEditProvider`. Solo `IMAGE`, ID univoco. Rifiutare catalogo assente o in attesa.
  Nessun client diretto, `forVerification` o riserva. Gemini con `generateContent`. OpenRouter con immagini
  raster in ingresso e uscita, `imageOnly` dal catalogo, politica dati e instradamento scelti (PA-19).
  `E/provider/ProviderFactory.kt:106–132,158–206,361–393`, `ModelCatalog.kt:93–108,150–165,197–216` e
  `OpenRouterProvider.kt:177–187`. Usare `nativeMask` solo per Gemini diretto `gemini-nano-banana-3` nella R38.
- `AiFreeOnly.cost(…, AiKeyUse.Image, …)`. Gemini `free` è indisponibile, elenco gratuito vuoto. `unknown`
  residuo, `billing` e `billing_assumed` contano a pagamento (G3, H5). Una chiave nuova azzera la risposta.
  Groq non modifica foto. Su OpenRouter solo `AiFreeOnly.isFreeImage` con tutte le voci richieste presenti
  e tutte a zero. `:free` da solo non basta (`E/keys/AiModelStyle.kt:315–319,332–368`, `AiSettingsStore.kt:55`).
- Listino datato per modello e misura in `CostTable`. `free` solo se provato, `paid` con stima attendibile,
  `unknown` se manca il prezzo o è variabile. Una chiave a pagamento non rende noto il prezzo. Valore
  osservato e stima non garantiscono un massimo. Mai dedurre token dai byte.

### In che punto fermarsi

Il piano del lavoro resta in memoria per pacchetto e `opId`. Comprende ID esatto, revisioni di scelta,
chiave e consenso, fatturazione, regole dei dati, prezzo mostrato e presenza della selezione. Nessuna
credenziale o contenuto. Scartarlo alla chiusura. Un cambio anche seguito dal ritorno alla scelta precedente
invalida il piano. `capabilities` non riceve `opId`, quindi controlla l'idoneità attuale. Il confronto esatto
per lavoro spetta al deposito. In R38 `spent` indica una spesa possibile, non certifica l'invio.

| Momento | Cosa verificare | Se il controllo fallisce | `spent` R38 |
|---|---|---|---|
| `capabilities` in scope, prima della lettura e nel worker (H 168–173,224–229,799–805) | Prontezza, modello, regola dei gratuiti, prezzo, limiti, attesa del modello e notifiche | `ready=false` e codice specifico. Nessuna rete | Nessun lavoro o `false` |
| `put(accepted)` e sì | Fissare il piano sulla richiesta verificata. Confrontare servizio, modello, costo e revisione del foglio con il piano vivo | Non accettare o non confermare. Nessun sì H4 tardivo | `false` |
| `put(scheduled)` | Stato precedente, lavoro vivo, nessuna revoca | Lanciare, nessun worker | `false` |
| `put(editing)` **prima di scrivere** | Rifare controllo tetti e attesa, confrontare piano, chiave, consensi, servizio, ID e costo della ricevuta con quelli attuali | Lanciare anche per cambio fra modelli pagati dello stesso servizio. H 835–837 dà `failed` generico. Se H stesso si è fermato a 822 può già dare `model_changed` | `false` |
| `beforeAttempt` nel trasporto | Ultimo veto. Lavoro ancora vivo, scelta effettiva, gratuità, tetti e attesa sotto la guardia della prenotazione | Negare la rete e liberare solo l'eventuale riserva propria. Zero consumi | Può essere già `true` |
| `ProviderTransportStart` | Stessa operazione e tentativo, nessuna revoca, registrare la partenza una sola volta | Senza registrazione non partire. Decide il saldo del trasporto | Può essere già `true` |

**Rifiuti nelle capacità**, nell'ordine applicabile. `reason` per le app è una frase fissa senza nome di
servizio o modello, altrimenti `B/AiAssistRedaction.kt:24–28,76–79` può eliminarla. Il rifiuto immediato H 225
porta solo il codice. Il motivo si legge in `assist_scope.imageEdit.reason` (§ 11).

- Dopo la prontezza generale, con «Solo modelli gratuiti» attivo e nessuna scelta gratuita valida,
  `image_free_only` prima della foto e della rete (PA-06, E2). Conservare la scelta salvata. A filtro spento
  se manca un modello idoneo, `image_no_model`. Per la chiave dichiarata gratuita, «La chiave scelta non ha
  la fatturazione». I nomi restano nei campi dedicati e nell'interfaccia di PampAI.
- Prezzo ignoto e tetto **monetario applicabile** → `price_unknown_with_cap` prima della lettura, anche
  con H4. Impostare `spendingCapActive` sul solo denaro. Altrimenti con limite globale del Profilo salvato,
  attivo, scaduto o non ancora iniziato, `not_ready` e «I limiti globali in PampAI non permettono di
  modificare foto». Stessa frase in «Modifica delle foto» con «Vai ai limiti globali» → `ProfilePage.UPDATES`.
  Il foglio richiede token positivi (`F/profile/UpdatesRoute.kt:160–182`), P-33 non fornisce massimi
  verificabili (`E/provider/ProviderAttemptLifecycle.kt:288–304`). Il registro esige una finestra valida
  e, con limiti finiti, massimi provati. Applicare la regola prudente anche al valore speciale `Long.MAX_VALUE`
  se impostato nel Profilo. Escludere tetti di Notes e limiti dei soli aggiornamenti automatici.
- Se AI-06 è esaurito o il modello foto in attesa, `limit_reached`. Leggere finestra e richieste correnti
  (`C/usage/SpendCapCoordinator.kt:252–280,356–371`), anche al cambio giorno o fuso. Evitare letture
  sospese sotto una transazione Room già aperta. All'ultimo posto decide sempre la prenotazione.
- Gallery con costo `paid` o `unknown` e notifiche disabilitate sulla R38 → `not_ready`, motivo del § 1.
  Per i casi conoscibili solo a `confirm`, se manca una superficie per il sì, nessun invio.
  Dopo P-113 consentire il percorso diretto verificato. Mantenere il controllo per i client vecchi.

### Una sola prenotazione, attese separate

1. Aggiungere una via foto a `C/runtime/RuntimeBudgetCoordinator.kt:62–84,103–123,300–401` (.6d).
   Una sola esecuzione interattiva, `jobId=null` e `background=false` anche con origine in secondo piano.
   Usare `reserveGuard` di AI-06 e un solo `ProviderAttemptLifecycle` via `ProviderExecutionContext`.
   Non sovrapporre l'adattatore chat o voce. `C/runtime/FreeOnly.kt:59–72,171–204` verifica la chat.
   Il suo involucro perde l'interfaccia immagini. Ricontrollare la regola foto su `IMAGE_EDIT`, unico
   candidato atteso, nessuno strumento o web. Un invio, 120 s, nessun secondo POST.
2. **Nessun cambio a `BudgetLedger.reserve`.** Usare `quotaKey = foto/<provider.id>/<id modello canonico>`
   sia in `quotaEligibility` sia in `AttemptReservation` e `cooldown`. Identica per le due app sullo stesso
   modello, separata da altri modelli e da `<PROVIDER.name>/configured-account` delle chat. Su 429 salvare
   l'attesa osservata o il ritardo prudente della .6d solo su questa chiave. Nessun rinvio automatico.
   `C/durable/BudgetLedger.kt:36–51,63–109` a `fe4a246a` legge l'attesa per chiave ma somma le richieste
   dell'intera finestra. AI-06 resta condiviso, conta una richiesta per invio e non attiva il tetto in denaro.
   Su 429 Gemini con `unknown` o `billing_assumed` mostrare nella riga foto «Il servizio ha rifiutato la
   modifica. Controlla se la tua chiave ha la fatturazione» e «Vai a Chiavi e privacy». Nessuna diagnosi
   automatica della causa del 429.
3. Nella guardia giornaliera, stessa transazione Room per verificare la ricevuta viva e prenotare con ID
   stabile `foto/<key>`. Chiave primaria già in `aria_attempts`, un solo ID fisico legato in memoria.
   `allowUncappedForeground=true` segue la regola esistente in assenza di limiti del Profilo. Nessun massimo
   inventato. Al passaggio al trasporto aggiornare `dispatchAtMillis` solo se nullo e ancora autorizzato,
   in modo durevole e serializzato con le revoche. Non trattenere blocchi su HTTP.
4. In `afterAttempt` su IO e `NonCancellable` verificare `settlementKey` **prima** di scrivere. Se manca,
   saldo e unica riga `usage_events` nella stessa transazione. Una ripetizione già saldata non inserisce nulla,
   un saldo incompatibile va segnalato. Con `NOT_DISPATCHED` e nessun addebito liberare senza consumo.
   Se `beforeAttempt` fallisce dopo il commit usare `releaseIfReserved` dell'esecuzione esatta, perché
   l'osservatore non ancora ammesso non riceve il saldo (`E/provider/ProviderAttemptLifecycle.kt:181–195,307–335`).
   Intercettare `ProviderAdmissionDenied` e `ProviderObserverFailure` prima di `CancellationException`,
   rilanciare la cancellazione reale. Incertezza o errore di registrazione non autorizzano un nuovo invio.
5. Con risposta o invio possibile, anche se la consegna fallisce, `kind=IMAGE_EDIT`, `callerApp` verificata,
   servizio e modello validati, data, durata, token e limiti disponibili, `conversationId=null`, errore per
   categoria. `usage.costUsd` credibile e **maggiore di zero** prevale anche su Gemini. Uno zero detto dal
   servizio è certo **solo se il modello è provato gratuito**, perché con la chiave propria di un fornitore
   l'addebito arriva da un'altra parte. Altrimenti stima separata o NULL e «Costo non noto». Per un invio
   dubbio «Addebito da verificare».
   Mai convertire una stima in saldo certo del registro. Azzerare i consumi non azzera tetti o ricevute.
   Tradurre in `AiAssistException` solo codici sicuri. Blocco del servizio → `image_refused`, testo solo o
   dati illeggibili → `image_no_result`, 401 → `not_ready`, 429 → `limit_reached` con attesa se nota,
   rete → `failed` o `timeout`. Nessun messaggio grezzo né download da URL suggeriti dal modello.

## 6. Room v18

La v17 ha 39 tabelle (`identityHash 775e29359675037ddfb821a7cba9a3af`). L'indice dei risultati non registra
le fasi precedenti alla pubblicazione. Le ricevute della dettatura non bastano. In `C/db/PampaiDatabase.kt:145–165,524–582`
(v17 anche in .6d, riga 536) aggiungere `AutoMigration(from=17, to=18)`, versione 18 ed entità in
`C/db/ModificheFoto.kt`. PA-14, un solo ramo sullo schema. `T` è TEXT NOT NULL DEFAULT '', `I` è INTEGER
NOT NULL DEFAULT 0, `T?` e `I?` ammettono NULL con DEFAULT NULL. Indicare `@ColumnInfo(defaultValue=…)`.
Scrivere tutti i valori reali, booleani 0/1 e tempi Long in ms, chiavi non vuote.

| Tabella | Aggiunte esatte |
|---|---|
| `assist_image_edit_receipts` | `key T PRIMARY KEY, packageName T, opId T, atMillis I, state T, accepted I, spent I, outcome T?, reason T?, retryAfterMillis I?, resultId T?, expiresAtMillis I?, service T?, model T?, cost T?, mask T?, recompressed I, mime T?, width I?, height I?, sourceKey T?, released I, dispatchAtMillis I?`. Solo indice unico `(packageName,opId)` oltre alla chiave primaria. |
| `assist_image_edit_policy` | `packageName T PRIMARY KEY, perDay INTEGER NOT NULL DEFAULT 30, consentRevision I, revoking I`. Una riga per app. Permessi nel deposito P-31c. |
| `usage_events` | `costSource T?`. NULL per il comportamento precedente. Foto con `dichiarato`, `stimato`, `gratuito`, `ignoto` o `incerto`. Usare `costUsd` esistente, propagare l'origine anche a `UsageEvent` e `toModel()`. |

- I primi 22 campi riproducono `B/AiAssistImageEdit.kt:659–700`, `key` viene dal ponte, `mask` è solo
  il modo. Unica aggiunta alla ricevuta `dispatchAtMillis`. Per il recupero bastano ID derivato e
  `aria_attempts.settlementKey` (`BudgetLedger.kt:142–170`). La revisione viva è nel piano, quella durevole
  nelle regole e nei sì H4. H 251,546,1127 filtra `all()` in memoria. Nessun indice temporale aggiuntivo.
- `put` sincrono e condizionale. **`accepted`, `scheduled` o `editing` sopra una ricevuta chiusa o in revoca
  lanciano**. Esigere inserimento iniziale o predecessore corretto. **`done`, `failed` o aggiornamento
  `released` fuori ordine si ignorano**. Conservare il primo annullamento anche prima di `accepted`,
  la spesa già segnata e `dispatchAtMillis`. Un vero errore di scrittura si segnala. H 275–279,488,836
  prosegue se il deposito tace. H 251,546 tratta un errore di lettura come lista vuota. In quel caso
  bloccare nuove ammissioni e invii fino alla riconciliazione, per non perdere limiti o conferma di raffica.
- Esportare `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/18.json` (41 tabelle),
  lasciare `17.json` intatto. Aggiornare `MigrationsTest.kt:22–34` e la versione corrente in
  `Migration16To17Test.kt:56` mantenendo la prova mirata 16 → 17. Provare `MigrationTestHelper` e apertura
  reale (`C/di/DatabaseModule.kt:121,178–196,235–244`), integrità, indici, chiavi esterne e seconda apertura.
  Riaprire `pampai.db.v17-backup` in sola lettura, verificare versione, dati anche dal WAL e assenza delle
  aggiunte. Distinguere copia verificata, grezza e fallita. Nessun ripristino distruttivo (PA-25).

## 7. Interruzioni, revoca e privacy

| Momento | Azione |
|---|---|
| Prima dell'accettazione | Chiudere le offerte non prese. Registrare l'annullamento anticipato con `accepted=false, spent=false`. A connessione persa chiedere lo stato dello stesso ID. |
| Lettura, sì, coda o `scheduled` | Annullare libera attesa, avviso, spazio e file. Se muore il chiamante proseguire se la sorgente è disponibile, altrimenti `file_unreadable`. Se muore PampAI, `interrupted` senza spesa. |
| `editing`, risposta o consegna | Annullare anche il trasporto. Il chiamante può morire e tornare. Se muore PampAI o riparte il worker, R38 chiude `interrupted` con possibile spesa. Non reinviare, nemmeno senza risposta. |
| `done` valido | `imageEditStatus(opId)` riconsegna al proprietario per il tempo restante. Annullamento tardivo o rilascio eliminano la copia e mantengono il saldo. |

- Prima di esporre grafo e provider e **prima della potatura di H 153–164**, riconciliare il processo precedente.
  Senza prenotazione, nessun consumo. Con riserva aperta e senza `dispatchAtMillis` liberare a zero.
  Con segno e senza saldo chiudere una volta come `MAY_HAVE_DISPATCHED` con rischio conservato. Se saldata
  non riscrivere. Mai ricreare il lavoro. Potare dopo 24 ore solo ricevute concluse e riconciliate.
- Revoca foto, blocco e «Dimentica» in `C/assist/AssistRevocationCoordinator.kt:87–160`. In transazione
  alzare revisione, segnare `revoking=1` e togliere H4. Chiudere fogli e lavori, passare da `setNeedConsent`,
  `setAppConsent` o `forget` e ritirare anche risultati già disponibili. Il no foto usa `apply()`
  (`B/AiAssistConsent.kt:170–184`). Mantenere il blocco fino a persistenza e pulizia verificate. Dopo caduta
  completare il ritiro prima di qualsiasi consegna o nuovo sì. Revocare le sole foto lascia intatti gli altri
  permessi. Nessun rimborso implicito.
- Eliminare gli ingressi fisici a ogni esito e i residui all'avvio. Solo `noBackupFilesDir/results/edit/`,
  tipo `edit`, modo `ttl`, un'ora dalla pubblicazione, senza rinnovo della scadenza. Rifiutare aperture scadute
  anche senza timer. `registry.sweep()` alla pulizia periodica, mai svuotare cartelle vive. Rispettare 64 voci
  e 200 MiB per app, 512 MiB totali, senza espellere copie pagate o trascrizioni vive.
  URI puntuale in sola lettura, controllo UID su apertura, metadati e rinnovo. Un'altra app, anche firmata
  uguale, non legge o ritira il risultato altrui (`B/AiAssistResults.kt:714–773,847–939,976–1015,1196–1229`).
- A4, PA-15, PA-21. Mai `AssistExecutor`, cronologia, indicizzazione, strumenti, posizione o dopo-turno.
  Nessun byte nei Bundle. Niente foto, maschere, istruzioni o frasi del servizio in registri, dati del worker,
  ricevute, consumi, notifiche, diagnostica, stato salvato, `toString` o report. Mai esporre URI, gettoni,
  impronte, ID di lavoro o chiavi nei log. Conservare solo i dati tecnici necessari.

## 8. Ripieghi isolati sulla R38

Richieste accettate dall'engine. Non anticipare le API. All'adozione del relativo tag verificare «Che cosa
cambia per PampAI» e togliere il solo ripiego coperto, mantenendo la prova sul comportamento pubblico.

| File proposto | Sulla R38 | Quando cambia | Prova che resta |
|---|---|---|---|
| `C/assist/foto/ControlliR38.kt` | Doppio controllo locale prima di `editing`, rifiuto generico da `put`. Resta una breve corsa fino alla prenotazione. | P-108, R39-Z. Usare il passaggio prima della rete, identità accettata nella chiamata e spesa solo alla partenza. Veto di PampAI con motivo, per esempio `model_changed`, e `spent=false`. Ricevuta non salvata prima della rete → rifiuto con motivo distinto. Resta il veto economico. | `cambioModelloPrimaDiEditing`, `tettoFinitoInCodaNonRisultaSpeso` |
| `C/assist/foto/RecuperoR38.kt` | Prima di esporre i risultati confrontare indice, file e ricevuta per app, operazione e gettone. Nessun `done` dedotto dal solo file. Ritirare voci orfane certe. Se l'indice è illeggibile preservare i file e bloccare la consegna. | P-109, R39-Z. Abbinamento garantito e recupero per `opId`. H 870–925 e `B/AiAssistResults.kt:598–605,633–651` oggi possono perdere la riconsegna. | `morteFraIndiceERicevuta` |
| `A/assist/IngressoFotoR38.kt` e collegamento in `PampaiAssistHost.kt` | Rifiutare descrittori ambigui e maschere dalla tastiera. Con origine assente trattare come secondo piano. | P-110, R39-Z. Spostare queste verifiche al ponte dopo la prova sul tag. | `mascheraIlleggibileZeroInvii`, `mascheraSoloGalleryEOrigine` |
| `C/assist/foto/LetturaR38.kt` | Avvolgere il lettore, chiudere flusso e descrittore se il trasferimento si ferma o scade (H 634–663). Lasciare la coda al ponte, gestire `busy` e scartare il piano locale alla fine. | P-111, R39-Z. Verificare coda fra app, sorgente ferma e rilascio dell'istruzione. Togliere la protezione locale solo dove il difetto risulta risolto. | `codaESorgenteFerma` |
| `C/assist/foto/ProfiliFotoR38.kt` e copione del § 10 | Misure e proporzioni documentate per modello, nessun parametro inventato. Oggi `ImageEditRequest` offre `size` ma nessun rapporto dei lati. Per il banco usare un client di sviluppo ammesso. | P-112, R40. Usare i profili, le proporzioni e l'app di prova P-32 dopo verifica. | `ritaglioERicomposizionePampai` |

**La selezione non può scomparire.** `B/AiAssistImageEditWire.kt:77–108` trasforma un descrittore incompleto in
`null`. Dopo il parser non si distingue più dalla foto senza selezione. Serve il controllo **prima** del parser.

1. In `A/assist/PampaiAssistHost.kt` intercettare solo `image_edit` nell'[ingresso Android a quattro argomenti](https://developer.android.com/reference/android/content/ContentProvider#call(java.lang.String,java.lang.String,java.lang.String,android.os.Bundle))
   `call(authority,method,arg,extras)` disponibile dal minimo API 29. Il [trasporto Android 10](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-10.0.0_r1/core/java/android/content/ContentProvider.java#452)
   passa da qui. La variante a tre argomenti di `B/AiAssistHostProvider.kt:66` è finale. Prima degli extra
   verificare UID, pacchetto unico, firma ammessa e scope come alle righe 109–114,295–299. Per le richieste
   valide delegare una volta al metodo del ponte con i suoi controlli intatti. Nessun altro metodo cambia.
2. Leggere il JSON originale (`B/AiAssistProtocol.kt:141,185–187,817,839–846`). Se `mask` è presente, anche
   null, esigere oggetto valido di Gallery, URI `content` della sua `.ai.attach` entro 512 caratteri, PNG,
   peso intero positivo entro 4 MiB e misure valide. Rifiutare struttura ambigua, chiavi duplicate o dati
   malformati senza delegare. Per maschera non valida `file_unsupported/mask`. Passare al ponte lo stesso
   messaggio validato, legando il vincolo di selezione a pacchetto e `opId` fino a `put(accepted)`.
   Non sovrascriverlo con duplicati. Se manca la verifica, non accettare il lavoro diretto. Origine mancante o illeggibile
   va resa `background` prima di delegare. Non riscrivere istruzione o `untrusted`.
3. Per errore di lettura o decodifica fermarsi come H 616–623,672–696. Se era attesa una zona e manca
   `call.maskMode`, fermare prima del trasporto. Controllare il modo, perché in `composited` i byte
   `call.mask` sono correttamente nulli (H 943–972). Gallery normalizza una selezione esplicitamente
   totale a foto intera prima dell'invio. Un errore non diventa mai «tutta la foto». Provare con
   `ContentResolver.call`, descrittore rotto e PNG illeggibile, zero POST. La chiamata a tre argomenti di
   `PampaiAssistHostTest.kt:69` da sola non esercita questo ripiego.

**P-113, R39-Z, è un'aggiunta.** Oggi `confirmUri` esiste per Notes (`B/AiAssistTranscribe.kt:334`,
`AiAssistTranscribeHost.kt:362`). Per le foto la nuova apertura diretta si affianca alla notifica, che
**resta** per i client vecchi e se l'apertura fallisce. Preparare subito il controllo della tappa 4.

## 9. Tre consegne e prove

Prove rosse prima del comportamento che proteggono. Ogni tappa si verifica sulla precedente. I nomi negli
elenchi sono i nuovi metodi `@Test`. Un proprietario per volta per schema, manifest, grafo, conti e navigazione.
I conteggi escludono suite esistenti, prove dell'engine e passi manuali.

### Consegna 1 · Tappe 1–3, 42 prove, capacità non pubblica

**1 · Room e ricevute, 8 prove.** File del § 6, `C/assist/foto/RicevuteFoto.kt` e `RegoleFoto.kt`.
Seminare conversazioni con rami, allegati, ricordi, chiave finta, dati e saldo Notes, G2, dettatura e consumi.
In `Migration17To18Test` e prove del deposito verificare copia, transizioni e le due corse con annullamento.
`schema18SoloAggiunte`, `v17ConCopiaEVecchiDati`, `catenaDa7ConRamiEAllegati`, `copiaFallitaNonDiventaValida`,
`ricevutaCompletaETermine`, `accettazioneDopoAnnullamentoLancia`, `invioDopoChiusuraORevocaLancia`,
`esitoTardivoNonSovrascrive`.

**2 · Funzione d'invio e contabilità, 9 prove.** `C/assist/foto/ModelliFoto.kt`, `InvioFoto.kt`,
`ProfiliFotoR38.kt`, `PampaiSettingsStore.kt`, `RuntimeBudgetCoordinator.kt` e `UsageRepository.kt`.
Ingresso di PampAI con piano, modello e byte sintetici. Trasporto finto con risposte e saldi controllabili.
Nessuna dipendenza da `AiAssistImageEditCall` o `AiAssistImageEditConfirmation`, costruttori interni
(`B/AiAssistImageEdit.kt:514,541`). Provare i 429 nei due versi, altro modello disponibile, ultimo posto
condiviso, 401, rifiuto, testo solo, annullamento e caduta tra prenotazione, segno e saldo.
`geminiEOpenRouterUnSoloInvio`, `prezziIncompletiMaiGratis`, `quattroStatiGeminiECambioChiave`,
`erroriESaldoSenzaTesti`, `atteseSeparatePerModelloEChat`, `chatEFotoUltimaRichiesta`, `annulloFraRiservaEInvio`,
`saldoRipetutoUnConsumo`, `invioDubbioNonRiparte`.

**3 · Ospite vero sul banco, 25 prove.** `C/assist/foto/OspiteFoto.kt`, `ModificaFotoPampai.kt`,
`LavoroFoto.kt`, `ConfermeFoto.kt`, `ApprovazioniFoto.kt`, `PampaiAssistHosting.kt`, filtri Notes del § 4 e
ripieghi del § 8. Collegare l'editor alla funzione della tappa 2 con presentatore finto, Room, orologio virtuale
e lavoro controllabile. Verificare l'ordine con sorgente che scade a 60 s, cambio di giorno in coda, letture,
invii e saldi. Stesso ID contemporaneo e worker rilanciato → al più un invio. Nessuna storia anche in errore.
Provare anche perdita di `all()`, pulizia fisica, attesa dietro l'altra app e rilascio del posto dopo stallo.
`tastieraSiNotesNo`, `galleriaPrimoSiPoiOgniSpesa`, `siDopo90Secondi`, `secondaConSiDopo50Secondi`,
`secondaConfermataInCoda50Secondi`, `nonFidataGratisNoSenzaSpesa`, `tastieraLavoraMentreGalleryAspetta`,
`galleriaMuoreERiprendeEntroUnOra`, `soloGratisZeroReteEZeroLetture`, `prezzoIgnotoConTettoPrimaDelFile`,
`limiteGlobaleBloccaLeFoto`, `motivoFatturazioneNelloScope`, `tettoFinitoInCodaNonRisultaSpeso`,
`attesaDelServizioNonRisultaSpesa`, `cambioModelloPrimaDiEditing`, `mascheraIlleggibileZeroInvii`,
`mascheraSoloGalleryEOrigine`, `ritaglioERicomposizionePampai`, `codaESorgenteFerma`, `quotaFinitaOLavoroTardivo`,
`riavvioNeiPuntiDiSpesa`, `morteFraIndiceERicevuta`, `revocaIncompletaAlRiavvio`, `indiceIlleggibileNonSvuotaIFile`,
`senzaReteNessunaModificaParte`.

**Obbligatorio, dal primo critico (N1).** Senza rete nessuna ricevuta passa a `editing` e nessun posto del giorno si
perde. L'engine segna la partenza prima di aprire la connessione, quindi la rete si guarda prima di `put(editing)`.
Se il nome del servizio non si risolve o la connessione è rifiutata, all'engine si può chiedere l'esito «mai partita».
La tappa 3 fa anche partire il rinnovo del catalogo quando `StatoFoto.daRinnovare` lo chiede (`F27a-report.md`).

**Taglio.** Percorso completo sul banco, senza capacità pubblica né tasti inattivi. Nessun invio vero.

### Consegna 2 · Tappe 4–5, 19 prove, esperienza completa su servizi finti

**4 · Fogli e avvisi, 11 prove.** `A/assist/AssistGateActivity.kt`, `ConfermaFotoActivity.kt`, `AvvisiFoto.kt`,
`AssistHostSource.kt`, `A/PampaiApplication.kt`, manifest e `C/assist/AssistRevocationCoordinator.kt`.
Attività interna fuori dai recenti, tocco coperto respinto. Collegare un solo gestore delle attese alla
notifica e, su R39, all'ingresso P-113. Sulla R38 provare il validatore con indirizzi finti, senza esportare
una nuova porta. Su R39 il client apre solo PampAI verificata con firma. All'ingresso verificare anche
l'identità reale del chiamante, firma e corrispondenza con app, operazione, revisione e gettone dell'attesa.
Rifiutare identità non verificabile, indirizzo vecchio o scaduto, già usato o di un altro chiamante.
Un indirizzo valido si consuma atomicamente all'apertura. La rotazione conserva la sessione, Home ripropone
l'accesso interno. **Aprire non è acconsentire**. Solo la risposta esplicita nella schermata di PampAI
può autorizzare. Un accesso non valido non modifica l'attesa legittima. Riprovare col client reale su R39.
`consensoUnicoConAvvisiETitoloProva`, `notificheSpentePrimaDelTocco`, `homeRiproponeLaNotifica`,
`dueFogliRotazioneEScadenza`, `indirizzoVecchioRifiutato`, `indirizzoGiaUsatoRifiutato`,
`indirizzoDiAltraAppRifiutato`, `aprireNonAutorizzaLaSpesa`, `rafficaEOrigineChiedonoIlSi`, `siPuntualeNonSalvaH4`,
`revocaDuranteOgniFase`.

**5 · Impostazioni e consumi, 8 prove.** File del § 2, `F/settings/AssistantSettingsViewModel.kt`,
`ModelliFoto.kt`, `F/usage/UsageAmounts.kt`, `feature-assistant/src/main/res/values/strings.xml:81–90`.
Componenti Fluid, ricerca, larghezza tablet, temi chiaro e scuro, testo al 200% e accessibilità.
Completare `billing_detail` che oggi parla solo di trascrizione. Verificare anche la scelta al riavvio,
revoca del singolo H4, pulizia periodica di Notes e avvisi contemporanei alle chat.
`modelloUnicoSceltoAMano`, `fatturazioneAllaSceltaEAvviso429`, `tettoFotoEStatiDiBlocco`,
`siH4PersistenteSeparatoDaNotes`, `consumiPerAppSenzaZeriFalsi`, `treChatSessioneEFotoIndipendenti`,
`telefonoTabletETestoGrande`, `consumoDiAriaSenzaZeriFalsi`.

**Dal primo critico (N9).** Anche lo strumento «consumo» di Aria (`C/tools/aria/AriaExtraTools.kt:117–118`) somma i costi
ignoti come zero e risponde «0 (piani gratuiti o prezzi non noti)». Deve dire quanti consumi hanno un costo ignoto o da
verificare, senza contarli come zero.

**Taglio.** Tutto collegato sul banco. Nessuna esposizione in distribuzione prima della verifica finale.

### Consegna 3 · Tappa 6, 4 prove e collaudo

**6 · Variante di prova e integrazione.** `app/src/diProva/…/prova/CopioneAi.kt:103–104`,
`ScriptedProvider.kt:155–166,213–224` e se attivo `app/src/debug/…/debug/FaultyProvider.kt:29–35`.
I decoratori `ChatProvider by real` nascondono `ImageEditProvider`. Col copione **acceso** simulare catalogo,
modifica, ritardi, errori, ammissione e saldo senza mai chiamare la rete. Spento, il client è quello reale.
Verificare il grafo a freddo e il caso del secondo UID anche su Android. Completare il § 10.
`copioneFotoSenzaReteConBudget`, `jpeg50MpConMaschera`, `altraAppNonLeggeNeRitiraLaCopia`,
`riavvioConCopiaERilascioDoppio`.

## 10. Collaudo e uscita

- **P-32 § 11 sul banco PampAI.** Tappa 3, casi 9–13 e 16. Verificare Keyboard abilitata e Notes esclusa,
  primo sì e seconda gratuita fidata senza conferma, pagata Gallery sempre confermata, sì dopo 90 s,
  seconda confermata dopo 50 s e seconda già confermata in coda 50 s, `untrusted` gratuita rifiutata con
  `cancelled, spent=false`, Keyboard che finisce mentre Gallery aspetta e riconsegna entro un'ora dopo
  morte di Gallery. Inoltre `image_free_only` con zero letture e zero rete e migrazione con copia.
- **Evitare doppioni.** Per 1–8, 14 e 15 rimandare a `R38P32ImageEditTest.kt:516–638` e mantenere una
  sola prova del percorso PampAI dal ritaglio alla ricomposizione. La 14 dell'engine usa 800×600 e limite
  ridotto. In tappa 6 una sola prova con codec Android reale, JPEG sintetico 8.000×6.250 entro 20 MiB e
  maschera, servizio finto. Misurare memoria Java e nativa, tempi, copia ridotta entro 16 MP e 20 MiB,
  pulizia e assenza di GPS, EXIF e XMP anche nei byte inviati. Le prove R38 di compatibilità, parser e
  composizione restano nell'engine. `R38P32Kit.kt:191–209` usa lavoro finto, non dimostra l'avvio Android.
- **Tab S9** solo nella finestra concordata dall'orchestratore, copione, hash APK e ripristino approvati,
  `--user 0` e dati inventati. Solo `dev.pampa.pampai.debug`, variante `prova` R8 firmata. **Mai aprire,
  interrogare o toccare `dev.pampa.pampai`**, nemmeno per confronto. Mantenere `ProvaWrites`.
  Con copione acceso e Gallery di sviluppo o client P-32 ammesso, provare due processi, prima autorizzazione,
  annullo, notifica spenta e accesa, blocco, Home, rotazione, TalkBack, morte separata di app e ospite,
  worker, revoca, stato, scadenza, UID estraneo e rilascio. Il banco dell'engine non sostituisce Gallery per I2.
- **I2 autorizza un solo invio pagato** da Gallery di sviluppo sul Tab S9, copione spento, immagine quadrata
  inventata, pennello e istruzione breve. Gemini diretto `gemini-3.1-flash-lite-image` a 1K, **circa 0,04 USD**
  ([listino standard](https://aistudio.google.com/docs/pricing#gemini-3.1-flash-lite-image), 0,0336 USD per
  l'uscita più input e testo, stima). Ricontrollare disponibilità e prezzo prima di spendere. Se cambiano,
  chiedere di nuovo il sì. Solo l'orchestratore chiede al momento la chiave con fatturazione attiva tramite
  canale segreto. Mai chiavi vere in chat, codice, file, catture o registri. Verificare consenso, copia, rilascio
  e singolo consumo. **Nessuna ripetizione**, neanche su errore o esito dubbio. Niente altri invii pagati.
- Per chi implementa, solo `gradle-slots` fino a `[gradle-slots] FINE`. Verifica fresca con
  `--rerun --continue --no-build-cache`, `testDebugUnitTest` dei tre moduli, `:app:lintDebug`,
  `:app:assembleDebug`, `:app:verificaMetodiDexDebug` e `:app:assembleProva`. Includere regressioni .6d, Notes, dettatura, import,
  `PromptTokenBudgetTest` e `strictToolExecution` invariati. `git diff --check` pulito. Nel futuro
  `F27a-report.md` separare prove eseguite, riferimenti engine e non verificato, fallimenti, spesa, difetti
  visivi e limiti. Disinstallare solo le varianti di prova installate, ripristinare e restituire il dispositivo.

## 11. Cosa chiedere a Gallery e Keyboard

- APK di sviluppo firmato, pacchetto, versione, SHA-256, commit engine e copione. Vincolare `hostPackage` a
  `dev.pampa.pampai.debug` e `devHostPackage=null` anche per «Apri PampAI». Senza variante di prova fermarsi
  (`B/AiAssistClient.kt:61–75,1317–1329`). Usare `AiAssistClient`, `origin` esplicito, `foreground` solo dal
  gesto, `untrusted` per testo suggerito, dal campo o esterno. Foto statica dritta, sempre ricodificata senza
  posizione né metadati, URI privato monouso in lettura. Se impossibile, non offrire. PampAI ricodifica ancora.
  JPEG, PNG, WebP, HEIC o HEIF, massimo 20 MiB, 50 MP e lato 12.000 px. Istruzione 1–1.000 caratteri.
  Specificare `origin` anche con il client Kotlin, che di serie scrive `foreground` (`B/AiAssistImageEdit.kt:281`).
- Mostrare `status.imageEdit.reason` prima del tocco. `forImageEdit` ricava la frase dal solo codice
  (`B/AiAssistImageEdit.kt:426–435`). Usare `error.message("it")` e `actionFor` con «Apri PampAI»,
  «Aggiorna PampAI», «Attiva le notifiche» o «Vai ai limiti globali» secondo il caso. Con `failed` generico
  «Non è stato possibile completare la modifica». Dire «È cambiato il modello» solo col motivo corrispondente.
  Con `spent=true` e copia mancante «Controlla il risultato. Riprovare potrebbe costare di nuovo».
- Conservare l'`opId` prima del gesto di invio, osservare e riagganciarsi con `imageEditStatus`. Un nuovo ID
  solo su gesto nuovo. Copiare con `AiAssistResultReader.copyTo` verificando autorità, dimensione e SHA-256.
  Su `file_changed` scartare il parziale e rileggere, mai rigenerare. Poi `releaseImageEdit` ripetibile.
- **Gallery** deve aspettarsi l'ID del modello, non una traduzione (scope R38 troncato a 80 caratteri,
  `B/AiAssistImageEditWire.kt:155–156`). P-34, pennello o selezione automatica con avviso E5. PNG grigio o
  alfa 8 bit nelle coordinate mostrate, soglia 128, 4 MiB. Se l'esportazione della zona fallisce fermarsi.
  Avvisare per riduzione, SDR e ricompressione. Verificare `HiddenMask`, gruppi e AppLock prima dell'offerta.
  Escludere Nascosti e visore protetto anche nel dubbio. Al blocco annullare, pulire, rilasciare copie tardive.
  Solo «Salva copia» su scelta dell'utente.
- **Keyboard** solo testo sulla propria copia, senza pennello. Provider proprio per `commitContent` o appunti,
  mai inoltrare l'URI di PampAI. Chiedere attività di prova senza attivare la tastiera vera o usare campi veri.

## 12. Decisioni prese e rischi

I1 impone la scelta manuale. I2 copre il solo invio del § 10. Si parte con la notifica sulla R38.
Restano da misurare sul Tab memoria, proporzioni, avvio del worker e notifiche. Restano possibili il veto
tardivo con `spent=true` e la perdita di una copia durante la scrittura finale. Mai compensare con un reinvio.
Se mancano permesso, integrità della selezione, isolamento o prova di invio unico, non attivare il percorso.
Fuori ricerca, generazione, nano e pubblicazione. La .27b aggiungerà il foglio unico web e immagini, `touched`,
`AiAssistImagesHost` e `startImageEditFor`, una modifica per domanda, con le stesse regole e `sourceKey` già pronta.

## 13. Appunti per la R39 (R39-Z, `24f1422f`, 16/12 sera)

P-108, P-109, P-110, P-111 e P-113 sono consegnate sulla R39-W, da unire nella R39. **Approvata il 16/12 sera** (899 prove
verdi). Il testo completo di adozione arriva con la R39: se qualcosa qui sotto è diverso, vale quello. I difetti erano veri, riprodotti
dall'engine sulla R38.

**Prima di cominciare l'orchestratore decide la base.** Se la R39 è già su `main`, si parte da lì e **non si scrivono**
`ControlliR38.kt`, `RecuperoR38.kt`, `IngressoFotoR38.kt` e `LetturaR38.kt`. Restano le prove del § 8 sul comportamento pubblico.
`ProfiliFotoR38.kt` resta fino alla R40 (P-112).

```kotlin
override suspend fun prepare(call: AiAssistImageEditCall) =
  controlloLocale(call.opId, call.service, call.model, call.cost)   // un errore, oppure null
override fun confirmUri(packageName: String, opId: String) =
  AiAssistImageEdit.newConfirmUri()
```

- **P-108:** i controlli locali (tetto, solo gratuiti, modello cambiato) vanno in `prepare`. Se restano in `edit`, un nostro
  rifiuto continua a risultare come possibile spesa. `edit` usa la scelta già controllata per quel lavoro. Il veto di
  `beforeAttempt` resta l'ultima parola. Ricevuta non scritta → il chiamante riceve `failed` con motivo `not_sent`.
- **P-113:** un'attività per `ACTION_VIEW` su `pampai://image-edit/confirm/`, col gettone nel percorso. Prima
  `AiAssistConsent.callerOf(this, host.policy)`, poi `edits.claimConfirmation(pkg, uri)`: nullo → si chiude il foglio. Se no si
  mostra la domanda di quel lavoro, e `confirm` si risolve **solo** con la risposta dell'utente. Il gettone vale una volta e
  muore con la domanda.
- **Le app** chiamano `client.openImageEditConfirmation(activity, progress)` dal filo principale. `false` vuol dire che resta la
  notifica.
- **Da provare sul tablet:** la nostra attività con le notifiche spente, il ritorno alla galleria, un provider fermo. Per la
  tastiera è incerto, perché è un servizio e non ha un'`Activity` davanti: lo guarda l'engine con loro, e intanto vale la notifica.
- **Consegna in ritardo (nuovo):** il motivo è `delivery_timeout`. La foto c'è ancora e si recupera con lo stesso `opId`, quindi
  **mai proporre «Riprova»**, che potrebbe far pagare due volte: si offre «Controlla il risultato». Un client R38 non conosce
  questo motivo, quindi PampAI e MyCloud Gallery si aggiornano **insieme**. Fluid Keyboard non si aspetta: al 20/12 non chiama ancora la modifica delle foto (corretto dall'engine e riscontrato nel suo `main` `0b7ba4de`). Serve una prova nostra: con
  `delivery_timeout` nessun nuovo invio e la copia si ritrova.
