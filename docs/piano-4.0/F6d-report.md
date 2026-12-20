# F12.pampai.6d · Più chat insieme e avvio sulle recenti

Ramo `f12/6d-piu-chat`, base `253c097`, sottomodulo `engine` fermo a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`.
Nessun nuovo permesso. Dopo l'integrazione con la .5b lo schema Room è la v17 di `main`.
Nessuna modifica al prompt, ad `AiAssistHost` o ai suoi limiti.

## Commit

| Commit | Intervento |
| --- | --- |
| `ceb417b` | Prime prove rosse del runtime e della pagina vuota, prove concorrenti di budget, gratuiti e cache |
| `7b095c0` | Primo ingresso del compito in una chat nuova, con precedenza alle richieste esplicite |
| `548cc21` | Richieste dei permessi Android in fila, con il risultato legato alla richiesta |
| `57eb2a1` | Tre posti per le chat, uno per pop-up e voce, servizio unico, conferme e avvisi |
| `a26a94b` | Stato della sessione, microfono e modello del pop-up |
| `76201b2` | Coda della chat, contatore per conversazione, vita della cache e titolo |
| `8a00014` | Recenti, pallino, avviso Fluid e spiegazione dell'attesa |
| `c47e0c8` | Rimozione della vecchia coda del composer e attesa della chiusura prima di eliminare una chat |
| `4753d5d` | Riprovo automatico per turno, ammissione del microfono e protezione anche col blocco semplice |
| `6cc480e` | Stato dei passi al rientro e doppi del runtime per aptica e bozza condivisa |
| `ea1718a` | Attesa deterministica di Idle dopo il richiamo di dettatura |

## Avvio e schermate

Il primo `onCreate` di un nuovo `EntryHolderViewModel` genera una richiesta di chat nuova quando manca una
destinazione esplicita. Vale anche se il servizio tiene vivo il processo dopo la rimozione del compito. Il ritorno
nello stesso compito e la rotazione conservano la selezione. Le aperture per id, l'ultima chat, la condivisione,
il passaggio dal pop-up e le altre destinazioni esplicite seguono il percorso di ingresso esistente.

Sotto la Perla e i suggerimenti la pagina usa le righe Fluid, nella larghezza di lettura della chat. Prende fino
a cinque voci dalla cronologia filtrata da Room (`UtilityChats` e temporanee escluse), prima le fissate, poi le
altre, con data decrescente in ciascun gruppo. «Riprendi l'ultima chat» segue la data a prescindere dalle
fissate. «Tutte le chat» richiama la stessa azione del menu, pagina sul telefono e cassetto sul tablet. Le
recenti e il suggerimento di ripresa si nascondono sul blocco schermo e nelle temporanee. Sopra queste cinque
voci compaiono anche le domande di chat nuove in attesa di salvataggio o non inviate.

## Turni, coda e servizio

- `TurnQueue` riserva fino a tre posti alle chat dell'app e un altro al pop-up. Il microfono è unico e
  l'ascolto non occupa posti. La domanda trascritta usa il posto della sua superficie. Una sola
  domanda per conversazione anche fra superfici diverse. FIFO fra le prime domande ammissibili. Una seconda
  domanda nella stessa chat non blocca un'altra chat libera. Il servizio raccoglie i lavori ammessi e alla
  fine di ciascuno raccoglie quelli appena promossi, anche se la UI è stata distrutta.
- Il runtime protegge con lo stesso lock l'ammissione, il proprietario del turno, la coda e il passaggio dalla
  chiave provvisoria all'id Room. La chiave identifica la pagina nel cassetto e nelle recenti finché il
  motore salva il primo messaggio. Cambiare pagina lascia la coda dov'era. La X usa l'id dell'invio,
  anche per due testi uguali. Ferma nella chat annulla il lavoro di quella chat, e i testi ancora
  in coda restano lì come bolle. Il posto di un lavoro fermato rimane occupato fino alla chiusura del turno su disco.
- Un solo `AssistantForegroundService`, con lavori figli sotto `SupervisorJob`. La notifica di avanzamento
  mostra solo Aria e il conteggio dei turni attivi. L'azione globale è esplicita («Ferma tutto»).
  L'ultimo startId decide la chiusura. Un errore di rete o 429 resta nel suo turno. Il raffreddamento della
  quota del servizio, quando dovuto, continua a valere per i successivi invii sullo stesso conto.
- `ReplyInbox` conserva gli id non letti in memoria fino all'apertura. Raggruppa le risposte vicine in 400 ms
  ed esclude le chat già riaperte. Un avviso Fluid con «Apri» porta alla conversazione, quello plurale conta le
  chat e apre la cronologia. Il pallino ha l'etichetta «Nuova risposta» anche nelle tessere del telefono, nella
  ricerca e nelle recenti. Fuori dall'app rimane la notifica di sistema con le preferenze esistenti e un tag
  distinto per chat per non sovrascrivere una risposta con l'altra.

## Concorrenza e riservatezza

| Area | Protezione |
| --- | --- |
| Budget e spesa | `RuntimeBudgetCoordinator.foreground` crea un id, un contesto del trasporto e i modelli serviti per esecuzione. La riserva è già transazionale in `BudgetLedger`. `SpendCapCoordinator.guardReserve` serializza cambio di giorno, aggiornamento del limite e riserva. Nessun contatore parallelo aggiunto. Due tentativi sull'ultimo posto producono un solo invio. Anche il tetto monetario con tariffa finta verificata ammette un solo tentativo. |
| Solo modelli gratuiti | `FreeOnlyGuard` continua a proteggere ogni trasporto. Tre chat con modello a pagamento non effettuano invii a pagamento. Le scelte viaggiano nella richiesta accodata. Il selettore del pop-up legge solo il modello della sessione. |
| Cache e memoria di turno | Copia della conversazione per id e foglia. Pubblicazione della copia e dei ricordi di sessione sotto controllo di generazione, sincronizzato con la chiusura anche in errore e su annullamento. I comandi locali sostituiscono solo la copia letta. Il contatore del contesto è indicizzato per chat. |
| Ricordi | Estrattore per turno, provenienza e controlli sul ramo attivo, scritture protette dal mutex di `AiMemoryBook`, avvisi e outbox per messaggio. Restano le esclusioni per blocco, chat temporanea, contenuti esterni e privati. |
| Titolo | Una sola generazione concorrente per conversazione, cancellata quando la si dimentica. Rilettura prima della richiesta e UPDATE condizionato già presente in Room. Nessuna richiesta di titolo per una domanda dal blocco. |
| Consumi e ricevute | Sink per richiesta e inserimento di un evento per chiamata. Gli id di esecuzione e tentativo del budget rimangono distinti. `LedgerAttempt` è creato per conversazione, domanda e risposta. Le letture in attesa di commit e le tracce sono locali al turno. |
| Conferme e permessi | Cancello Fluid di testo per turno nel contesto coroutine, id univoci per la UI, cancello della voce riservato alla voce. Le richieste dei permessi Android condividono il solo dialogo di sistema senza sostituire la richiesta in attesa. |
| Schermo bloccato | La sessione conserva la decisione al momento della domanda, il catalogo ristretto e il preflight senza storia sbloccata. Stato del pop-up e ascolto separati dalla chat. |
| Altre app | Invariati il percorso effimero e le sue conferme autonome. Restano `strictToolExecution = true` e la validazione stretta dei comandi rapidi. |

## Prove e fallimenti intermedi

Tutte le build dalla coda della VM con `-Ppampai.buildRoot=/home/builder/pampai-build/f6d --no-daemon --no-watch-fs --max-workers=2`.
I servizi delle prove sono finti. I controlli delle garanzie già presenti (riserve, modelli gratuiti, isolamento
della storia) erano verdi prima delle modifiche che le utilizzano.

| Lotto | Esito |
| --- | --- |
| `rosso` | Falliti i sette casi iniziali di `ParallelRuntimeTest` (tre posti, FIFO, stop, 429, pop-up, dettatura e id tardivo) e `recentOpensPinnedChat`. Verde il tetto giornaliero. |
| `rosso2` | Ancora i sette casi e la recente, più conteggio nella notifica, tre casi di `ReplyInboxTest`, cinque recenti e blocco, avviso e tocco, primo ingresso. In totale 11 fallimenti nel nucleo, 3 nell'interfaccia, 1 nell'app. |
| `nucleo` | 27 su 28 verdi. Timeout atteso su `confirmationsBelongToTheirTurns` prima dei cancelli separati. |
| `insieme` | Errore di compilazione delle prove del nucleo per l'import rimosso di `flow.first`, poi ripristinato. Con `--continue` passano 133 prove dell'interfaccia e 10 dell'app. |
| `guardie` | Cinque rossi nel nucleo. Due richieste di titolo invece di una, titolo dal blocco, lettura del contesto persa, errore della chat eliminata rimasto in memoria, dialoghi dei permessi sovrapposti. Rosso nell'interfaccia su `recentPageStartsAtGreeting` perché il seguito del fondo spostava il saluto sopra la barra. |
| `verifica` | PASS in 486 s dopo 147 s di coda. 38 prove del nucleo, 10 dell'interfaccia e 10 dell'app, assemble e guardia dex. |
| `finale` | Primo giro completo fresco, 1.474 s. Nucleo 1.550/1.550, app 172/172, interfaccia 804/808. In `AnswerEndTest`, `toolReturnBeforeRun` e `toolReturnBeforeDone` misuravano uno spostamento di 2 dp. `ReplyHapticsTest.queuedQuestionKeepsBothEnds` attendeva il preflight nel ViewModel e `MemoryFixUiTest.c11SharedDraftKeepsShareOnRelease` non simulava la coda del runtime. Lint, assemble, dex e le due prove del prompt sono passati. |
| `ritorno` | PASS in 116 s. Ripetute con `--rerun` tutte e quattro le prove cadute, 4/4 verdi. |
| `finale2` | Secondo giro completo fresco, 636 s. Interfaccia 808/808, app 172/172, lint, assemble, dex e prompt verdi. Nucleo 1.549/1.550. In `SessionDictationRuntimeTest.failureGoesToCallbackWithItsKind` il test è ripreso dopo il callback ma prima di Idle e ha letto Listening. |

## Cambi alle prove precedenti

- La vecchia prova della pagina vuota escludeva tutti i titoli. Ora esclude ancora i ricordi, verifica i titoli
  delle recenti e il tocco, e controlla che non appaiano a schermo bloccato.
- Le prove di dettatura e i doppi del pop-up osservano ora la sessione. La prova del pop-up occupato riguarda
  il suo posto. La prova della pulizia delle utility ferma per id la chat lasciata.
- Le prove di scorrimento e invio simulano esplicitamente la promozione della coda da parte del runtime.
  Le prove dell'anello leggono la misura per id. Rimangono i controlli sul contenuto del prompt.
- I tre casi di `TextAdmissionOwnershipTest` legati alla vecchia classe `QueuedSendAdmission` sono stati
  riscritti sul confine di preflight ancora in produzione. La coda effettiva ora è provata sul runtime vero
  (`queuedItemsStayWithTheirChat`, `queuedBeforeRoomUsesTheNewId`, `stopDoesNotFreeSlotBeforeCleanup` e
  `sameChatWaitsWithoutBlockingOthers`). Il servizio ripete il preflight nel motore prima di scrivere il turno.
- File di raccordo oltre a quelli elencati nel brief. `MainActivity` distingue il compito nuovo, `PermissionGate`
  protegge il dialogo unico, `PampaiSession`, `SessionOverlay` e `ExactModelPicker` usano lo stato specifico del
  pop-up. `PampaiConfirmationGate` e `VoiceConfirmation` separano le conferme. `AssistantNotifications` prepara
  la notifica senza contenuti. Le fixture seguono le nuove proprietà.
- Rimaste invariate le due prove di posizione di `AnswerEndTest`. Lo stato Idle prodotto dal filtro quando
  si visita un'altra pagina non conclude più il passaggio degli strumenti della chat nascosta. Nelle prove di
  aptica e bozza condivisa il runtime finto segnala la promozione o restituisce il messaggio in attesa allo stop.
  Restano le verifiche di entrambi i segnali di fine e della provenienza dopo il reinvio.
- La dettatura pubblica Idle dopo il richiamo, come verifica `noSpeechAndFailureRunBeforeIdle`. Le due prove
  che attendevano solo il richiamo (errore e silenzio) ora attendono esplicitamente anche Idle entro cinque
  secondi. Nessun ritardo fisso e nessun cambio al contratto della voce.

## Verifica finale

Codice verificato su `ea1718a`. Il commit successivo contiene solo questo report. Lotto `pampai-6d-finale3`
del 16 dicembre 2026, PASS, 402 s, attesa 0 s, posto 1 rilasciato. Prima dell'avvio sono state rimosse e
controllate vuote le tre cartelle `<modulo>/test-results/testDebugUnitTest` sotto la radice dedicata.
Tutti i 319 file XML sono successivi alla pulizia. Gli elementi `testcase` corrispondono ai totali delle suite.

```text
:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun :app:lintDebug --rerun :app:assembleDebug --rerun
:app:verificaMetodiDexDebug --rerun --continue -Ppampai.buildRoot=/home/builder/pampai-build/f6d
--no-daemon --no-watch-fs --max-workers=2
```

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 183 | 1.550 | 0 | 0 | 0 |
| feature-assistant | 113 | 808 | 0 | 0 | 0 |
| app | 23 | 172 | 0 | 0 | 0 |
| **Totale** | **319** | **2.530** | **0** | **0** | **0** |

- `PromptTokenBudgetTest` invariato, 2/2 verdi (`typicalTwoToolQuestionGrowsAtMost25` e `resourceSizesWithinBudget`).
- `lintDebug` superato con 0 errori, 42 avvisi e 1 suggerimento. `assembleDebug` superato.
- `verificaMetodiDexDebug` superato. Metodo massimo di PampAI 11.453 unità su 20.000, intero APK 28.949 su 60.000.
- Lunghezza massima dei nomi nuovi di prova 39 caratteri. `git diff --check origin/main..HEAD` senza rilievi.
- Nessuna modifica ai manifest, alle esportazioni Room, a `PampaiDatabase.kt`, a `PromptTokenBudgetTest` o al riferimento di `engine`.
  La verifica è sulla variante debug e non comprende la firma tra app.

## Limiti e risorse

Nessun telefono, tablet o emulatore acquisito. Nessuna prova con chiavi o servizi reali, nessuna installazione.
Restano da collaudare su dispositivo l'aspetto e la lettura TalkBack, la rimozione del compito con servizio vivo
e le notifiche nel pannello di Android. Il runtime, la coda e i pallini sono di processo. Dopo la morte del processo
le chat salvate sono rilette da Room. Nessun difetto dell'engine rilevato e nessuna modifica richiesta all'engine.

## Correzioni giro 1

I verbali di Opus e Sonnet si riferiscono a `d763a1e`. Dopo l'allineamento a `958e942`, il merge `256aa43` ha incluso
`origin/main` a `ff78acd` senza conflitti. La correzione della verifica dei conteggi della copia (`3c8c21f`, merge
`f415215`) era già nella storia. Il solo file aggiunto dal merge è l'aggiornamento dello stato.
Le indicazioni di questo giro sostituiscono quelle del primo report su coda, voce, avvio e avvisi.

| Sigla | Correzione | Prova | Commit |
| --- | --- | --- | --- |
| B-1 Opus e Sonnet | Il registro conserva il blocco del conto e restituisce il tempo residuo nella stessa transazione. Il client della chat consegna il limite all'orchestratore. | `SharedCooldownTest`, con due esecuzioni concorrenti, Room e due servizi HTTP locali | `c538b10`, `4f646ff` |
| C-1 Opus e Sonnet | Fino alla partenza basta la chiave provvisoria. Le query della cronologia, della ripresa, del conteggio e della ricerca escludono le chat senza messaggi. All'avvio la pulizia ricontrolla la condizione nella transazione di cancellazione. Risparmia fissate e rami, le temporanee hanno già la loro pulizia. | `removingFourthLeavesNoChat`, `stoppingFourthLeavesNoChat`, `emptyDraftNeverEntersHistory`, `startupDropsOnlyAbandonedDrafts` | `1f40067`, `4f646ff` |
| C-2 Opus, N-5 Sonnet | `FluidBadge(count = null)` in cassetto, ricerca, tessere e recenti. | `unreadUsesFluidDotSize` controlla la misura del tema e «Nuova risposta». `recentPageStartsAtGreeting` verifica il pallino nella pagina. | `c221ab2` |
| C-2 Sonnet, N-11 Opus | Il servizio reale riceve più avvii. Tre lavori si sospendono e il completamento di uno avvia il quarto senza una nuova chiamata della UI. Ferma tutto svuota la fila. | `serviceStartsFourthThenStopsAtLastId`, `serviceStopDiscardsFourth`. Il servizio Robolectric è collegato con `buildService`, con iniezione manuale al posto di Hilt. Il motore finto aggancia e rilascia lavori reali. | `d39684a` |
| C-3 Sonnet | Un permesso per volta. La finestra di 45 s parte quando l'Activity lancia il dialogo. L'attesa di presentazione ha un limite separato di 120 s nel caso l'Activity sparisca. | `eachDialogHasFortyFiveSeconds` e `timeoutStartsAtSystemDialog`, con tempo virtuale | `dd09005` |
| C-4 Sonnet, N-1 Opus | Anche i fallimenti lasciano il pallino. L'avviso distingue successi, errori ed esiti misti. Dopo 400 ms le chat non riaperte passano alla notifica di sistema se PampAI è uscita. | `failedOtherChatNotifiesOnce`, `failedAndMixedNotices`, `leavingDuringBatchPostsSystemResult`, `burstCoalescesAndSkipsOpened` | `6236eed` |
| N-2 Opus | Il microfono può partire con tre chat al lavoro. A trascrizione finita la domanda dell'app usa un posto di chat e il pop-up mantiene il suo posto. Ogni turno ha il proprio cancello. Solo l'ultimo turno vocale può parlare e ricevere un sì a voce. | `appVoiceReplyLeavesPopupFree`, `transcribedQuestionUsesAChatSlot`, `concurrentVoiceConfirmationsStayPrivate`, `popupWaitsForMicCleanupOnly` | `59ca9f0`, `e5faed6` |
| N-4 e N-5 Opus | Ogni avvio da `startForegroundService` chiama `startForeground` anche a fila già vuota. STOP arriva da `getService`. Il servizio libera per token il lavoro preso e mai agganciato. | `stoppedBeforeStartStillEntersForeground`, `serviceReleasesUnattachedTurn` | `26a94d5` |
| N-1 Sonnet | Un marcatore di processo nello stato salvato del compito distingue una ricreazione da un nuovo processo. Restano prioritarie le aperture esplicite. | `restoredTaskKeepsChatOnlyInSameProcess`, `newTaskAndLiveTask`, `notificationTargetWinsOnLaunch` | `e48d474`, `e0b5fc5` |
| N-7, N-8 Opus e N-3 Sonnet | Avvisi diagnostici senza testi né eccezioni per titolo e lettura delle chat. Rimossi `statusLine`, `failureText` dalle notifiche, `HistoryViewModel.busy`, `recentChats.locked` e il delegato `cancel` senza utenti di produzione. Ripristinato il commento di `PluginOption`. | `titleFailureLoggedWithoutContent`, `missingTitlesLoggedWithoutContent`, `lockedEntryHidesTitles`, `recentFivePinnedFirst`, `TracedToolSafetyTest` | `a48b664`, `59ca9f0` |

### Dettagli delle prove

- `ProviderAttemptLifecycle.kt:327–333` dell'engine trasforma un errore ordinario di `beforeAttempt` in
  `ProviderObserverFailure`. Perciò il diniego attraversa quel confine portando con sé `AiError.RateLimited`.
  Solo il client della chat lo riconverte, per completamento e flusso. Il codice HTTP rimane nullo perché il
  tentativo locale non è partito. Nessuna nuova spesa per il tentativo rifiutato. Restano definitivi i dinieghi di
  budget e selezione. Ricerca durevole e trascrizione conservano le proprie regole. Nessuna modifica richiesta all'engine.
- La prova precedente `rateLimitStaysInItsOwnChat` resta un controllo di isolamento dello stato. In quella nuova il
  motore e l'orchestratore sono reali. La seconda chat riceve una chiamata a uno strumento quando la prima ha
  già registrato il 429. Si controllano anche invii e registrazioni dei tentativi.
- Il primo test sul servizio mostrava già la promozione normale. Il guasto prima di `attach` lasciava invece
  la quarta chat in coda. La [documentazione Android sui servizi in primo piano](https://developer.android.com/develop/background-work/services/fgs/troubleshooting)
  conferma il rischio di `ForegroundServiceDidNotStartInTimeException` quando manca la promozione.
- La prova della voce che aspettava il pop-up è stata aggiornata perché adesso la trascrizione dell'app entra nella
  fila della sua chat. Il blocco delle recenti è verificato sulla pagina vera, dove si legge lo stato del dispositivo.
  La prova dell'avviso di successo controlla l'esclusione degli annullamenti. I fallimenti hanno una prova dedicata.

### Note rimaste e scostamenti

- N-3 Opus e N-7 Sonnet. La coda resta in memoria. Alla morte del processo si perdono testo e allegati in attesa.
  Il giro 2 ha corretto il rientro e il recupero del primo invio fallito delle chat nuove.
- N-6 Opus. `submitIfCurrent` mantiene l'avvio del servizio sotto il lucchetto del runtime. Nessun blocco reciproco osservato.
- N-9 e N-10 Opus, N-4 e N-5 Sonnet. Resta il caso della spiegazione «altre chat» quando si aspetta il pop-up nella
  stessa conversazione. Da verificare sul dispositivo la lettura TalkBack di riga, puntina e pallino, la data e
  l'allineamento sul telefono e sul tablet. Nessuna nuova regione viva per la fila.
- N-2 e N-6 Sonnet. «Ultima» segue la data anche con chat fissate. Per riservatezza non si genera un titolo dal
  modello per una domanda fatta a schermo bloccato. Può rimanere il titolo troncato.
- Nessun dispositivo o emulatore acquisito, nessuna installazione e nessuna chiave reale. La verifica del servizio
  e del ciclo di vita è su JVM e Robolectric. Restano da collaudare la rimozione del compito, il dialogo dei permessi
  e le notifiche su Android fisico.

### Prove intermedie e controprove

Le prime prove sono in `d39684a`. Tutti i lotti sono passati da `gradle-slots` nella radice dedicata `f6d`.

| Lotto | Esito |
| --- | --- |
| `rosso` | 6 su 22 fallite. Pop-up, tempo dei permessi, mancato avviso di errore e uscita durante i 400 ms. Le due prove di rete si fermavano già sulla prima chat perché il server rispondeva come a un flusso anche alle chiamate preliminari. Distinte le risposte HTTP, poi attesa la chiusura di entrambe le chat prima di chiudere Room. |
| `rosso2` | Nel nucleo errore di compilazione per il nome della proprietà Robolectric, corretto in `stopSelfResultId`. Nell'interfaccia rosse X, Ferma e misura del pallino (3 su 16). Nell'app rossa la ricreazione nello stesso processo (1 su 11). |
| `rosso3` | Nucleo 13 su 31 fallite. Entrambe le prove di rete ora arrivano alla seconda chat, che restituisce `UNKNOWN`. Rossi anche voce e conferme, avvio senza turni, guasto prima di attach, due casi del permesso, due casi di avviso, due casi di cronologia e traccia del titolo. Interfaccia 5 su 18 fallite, per X, Ferma, pallino, testo di errore e traccia dei titoli. |
| `mirate` | Nucleo 85/85 e app 11/11. Interfaccia 17/19. Passando al runtime vero nelle due prove di X e Ferma, il doppio dell'altoparlante non esponeva flussi reali per i segni della voce e lo stato di lettura. Riparata la fixture in `4f646ff`. |
| `controprova` | 7 su 7 rosse come atteso. Tolto temporaneamente il passaggio dal diniego al limite, falliscono ripiego, attesa residua e riprovo. Tolta la raccolta a fine lavoro, il quarto turno non parte. Ripristinata la creazione anticipata, X e Ferma lasciano un id. Queste tre modifiche di prova sono state rimosse prima della corsa completa. Il settimo caso ha rilevato una sovrapposizione fra chiusura del microfono della conferma e dettatura del pop-up. Ora i due ascolti usano lo stesso mutex. |

In `SharedCooldownTest` l'orologio del registro permette di far trascorrere 45 o 119 dei 120 secondi indicati dal
servizio. Si controllano i 75 secondi residui, il passaggio al servizio di riserva e, con un solo secondo residuo,
lo stato `WaitingRateLimit` seguito da una risposta effettiva sul servizio iniziale.

### Prima verifica completa del giro 1

Lotto `pampai-6d-g1-finale` su `e5faed6`, 1.283 s dopo 143 s di coda. Interfaccia 813/813, app 173/173,
nucleo 1.566/1.567. Unico errore in `UtilityChatsEngineTest.inFlightUtilityChatProtectedFromCleanup` alla riga 170.
La prova scriveva due chat dopo un ritardo fisso di 50 ms, mentre la pulizia del runtime poteva ancora intervenire.
In `7275ea7` attende il vero `preflight`, che aspetta la conclusione della pulizia prima di proseguire.
Invariati gli assert sulle chat da preservare e da eliminare. Superati assemble, verifica dex e lint.
Lint segnalava 44 avvisi e 1 suggerimento. Due avvisi `VisibleForTests` riguardavano il valore di serie di
`SavedStateHandle`. Prima della partenza del lotto successivo `e0b5fc5` ha lasciato la costruzione esplicita solo
nelle prove. In produzione lo stato salvato arriva dalla factory di Android.

La richiesta `pampai-6d-g1-finale2` è scaduta in coda, prima di eseguire Gradle (codice 75, rinnovo assente per
302 s). Dopo una nuova pulizia degli XML, il lotto `pampai-6d-g1-finale3` su `e0b5fc5` è passato in 646 s
dopo 411 s di coda. Verificati 320 XML nuovi, 1.567 prove del nucleo, 813 dell'interfaccia e 173 dell'app.
Tutte le 2.553 prove sono passate, comprese le tre di `SharedCooldownTest`. Lint senza errori, 42 avvisi e un
suggerimento. Superati anche assemblaggio e controllo DEX.

### Integrazione con la .5b

Durante i lavori `origin/main` è avanzato a `bc53583`, includendo la .5b e Room v17. Il secondo merge
`84350c7` conserva interamente lo schema di `main`. Il solo conflitto era nei commenti di due prove di
`SessionDictationRuntimeTest`. Entrambi i rami aspettavano già Idle. Restano entrambi i commenti, le due attese
e la lettura di `sessionState` della .6d. Rispetto a `origin/main`, in `PampaiDatabase.kt` cambiano solo i
predicati e le query di `ConversationDao`. Nessuna differenza nelle esportazioni Room, nei manifest, nel riferimento
di `engine` o in `PromptTokenBudgetTest`.

### Verifica finale del giro 1

Codice verificato su `84350c7447de0dad02feab68528f1262f6476866` con `origin/main` a `bc53583`.
Il commit successivo contiene solo l'aggiornamento del report. Lotto `pampai-6d-g1-integrazione`
del 16 dicembre 2026, PASS, 1.355 s dopo 31 s di coda, posto 5 rilasciato.
Prima dell'avvio sono state svuotate e controllate le tre cartelle
`<modulo>/test-results/testDebugUnitTest` della radice dedicata. Tutti i 324 XML sono successivi alla
pulizia. La somma degli elementi `testcase` coincide con i totali delle suite in ciascun modulo.

```text
:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun :app:lintDebug --rerun :app:assembleDebug --rerun
:app:verificaMetodiDexDebug --rerun --continue -Ppampai.buildRoot=/home/builder/pampai-build/f6d
--no-daemon --no-watch-fs --max-workers=2
```

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 187 | 1.601 | 0 | 0 | 0 |
| feature-assistant | 114 | 829 | 0 | 0 | 0 |
| app | 23 | 174 | 0 | 0 | 0 |
| **Totale** | **324** | **2.604** | **0** | **0** | **0** |

- `SharedCooldownTest` 3/3, `ParallelRuntimeTest` 27/27, `Migration16To17Test` 2/2, `PromptTokenBudgetTest` 2/2.
  I tre punti di `strictToolExecution = true` restano presenti.
- `lintDebug` superato con 0 errori, 42 avvisi e 1 suggerimento. `assembleDebug` superato.
- `verificaMetodiDexDebug` superato. Metodo massimo di PampAI 11.529 unità su 20.000, intero APK 28.949 su 60.000.
- Lunghezza massima dei nomi nuovi di prova 39 caratteri. `git diff --check origin/main..HEAD` senza rilievi.

## Correzioni giro 2

Base dei verbali `fe82200b`. Dopo il fast-forward a `fe4a246a`, il merge `455cedd` ha incorporato `origin/main`
a `801ba355` senza conflitti. Le prime prove sono in `7bd03a2` e `031f6a9`. I lotti di questo giro hanno usato
`gradle-slots` sulla VM con la radice dedicata `/home/builder/pampai-build/f6d` e due worker.

### La quarta chat

In cima al cassetto, anche nella pagina Conversazioni del telefono, e sopra le cinque recenti salvate, una
`FluidSidebarRow` mostra l'inizio della domanda e «In coda». Il tocco apre la pagina con la bolla, la X e
«Ferma». La ricerca nel cassetto confronta anche l'anteprima in memoria. Fissa, Rinomina ed Elimina agiscono
solo sulle chat salvate. Le nuove righe restano fuori da Room, dall'indice su disco e da «Riprendi l'ultima chat».

La chiave negativa appartiene al processo. Ogni pagina ha la sua anche quando due domande sono identiche.
Il primo messaggio rende visibile la chat in Room. Durante la scrittura il runtime comunica l'id in preparazione
per escludere un doppione se Room emette per prima. Al cambio di chiave le liste aspettano la nuova lettura
prima di sostituire la riga. L'id reale segue solo la pagina che stava mostrando la domanda. Un tocco in transito
può ancora risolvere la vecchia chiave. Quando Aria finisce altrove, il pallino appartiene alla chat salvata.

Se il controllo iniziale fallisce, «Non inviata» resta nella lista. Il runtime conserva la richiesta con i byte
degli allegati fuori dalla cache delle dodici risposte. `ReplyInbox` usa la chiave della pagina per l'avviso Fluid
o per la notifica di sistema, secondo visibilità e preferenze. Solo la notifica di una «Non inviata» di una chat nuova omette
il testo della domanda: quella di una risposta, o di una domanda non partita in una chat salvata, lo mostra. Tornando
sulla pagina si recuperano nel campo testo, allegati, provenienza di Condividi e opzioni della domanda. La pagina
già visibile recupera la bozza direttamente. La X e «Ferma» restituiscono la domanda anche durante il controllo.
Il cambio di pagina annulla la temporanea in attesa, che rimane fuori dalle liste. Al riavvio la pulizia delle
temporanee resta separata da quella delle bozze abbandonate.

Se c'erano più domande nella stessa chat nuova e la prima fallisce prima di creare la chat, la prima rimane
recuperabile come «Non inviata». Le successive proseguono insieme con una nuova chiave, così non sovrascrivono
il testo e gli allegati della prima. Dopo il recupero si applica il comportamento ordinario del campo.

### Rilievi e prove

| Rilievo | Causa e intervento | Prove | Commit |
| --- | --- | --- | --- |
| G2-1, N2-5 | Le liste vedevano solo Room e la chiusura del turno scartava gli allegati. Ora il runtime espone le righe provvisorie, conserva le richieste fallite e indirizza gli avvisi. Cassetto e recenti usano la stessa selezione e nascondono i testi sul blocco. | `fourthReopensFromDrawer`, `fourthReopensFromRecent`, `twoNewChatsThenStopAll`, `removeDuringPreflightRestoresQuestion`, `promotedDraftBindsWithoutStealingFocus`, `openedDraftFollowsItsFirstMessage`, `oneRowThroughoutFirstSave`, `failedDraftHasNoticeAndFile`, `failedDraftPostsAddressedResult`, `unsentNotificationOpensDraftOnce`, `failedRowRestoresTextAndAttachment`, `lockedDrawerHidesDrafts`, `lockedEntryHidesTitles`, `leavingTemporaryDropsQueuedDraft` | `8347228`, `3fee462`, `f5ab61f`, `29b7241`, `93d0ec3`, `27d7bfa` |
| C2-1 | Solo una nuova domanda a voce fermava la lettura. Il runtime segue anche la chiave della chat letta, compreso il primo id assegnato. Un invio scritto lì ferma la lettura. Un'altra chat la lascia proseguire. | `writtenQuestionStopsOwnReading`, `popupTextStopsOwnReading` | `0e3f9e6` |
| C2-2 | Un risultato tardivo lasciava occupato il microfono. Se il gettone è corrente e la chiave è cambiata si scarta il testo e si torna a riposo. Prima di eliminare si annulla e si attende la chiusura dell'ascolto interessato. | `lateSpeechDoesNotBlockPopup`, `deleteStopsOnlyItsMicrophone`, `deleteAllStopsMicrophone` | `0e3f9e6` |
| G2-4 | L'ascolto azzerava la voce del turno in corso. Ora la sospende durante la cattura e ripristina stato e conferma del turno ancora valido se non parte una domanda. | `emptyDictationRestoresVoice`, `popupWaitsForMicCleanupOnly` | `0e3f9e6` |
| G2-2, N2-1 | Lo scopo `image-helper` perdeva la politica della chat. Eredita la gestione del limite dal chiamante e consegna `RATE_LIMITED` con servizio e attesa anche prima dell'orchestratore. Il controllo separato della bozza e i lavori durevoli conservano i loro dinieghi. | `imageHelperInheritsChatLimitOnly` con HTTP locale, 429, registro Room, 75 s residui e un solo invio | `8f122ca`, `1929082` |
| N2-2 | Il tentativo rifiutato in locale aggiungeva un errore ai Consumi. Si esclude il limite senza chiamata HTTP né uso, conservando il caso dei gratuiti. | `secondRoundWaitsThenRetries` confronta registro, chiamate e Consumi | `8f122ca`, `93d0ec3`, `bc0718d` |
| N2-3 | Il diniego locale interrompeva il titolo come un annullamento. Solo per `COOLDOWN`, a lavoro ancora attivo, si segnala il tentativo senza contenuto e si prova il servizio successivo già ammesso. | `titleSkipsServiceCoolingDown` con due servizi HTTP locali | `8f122ca` |
| G2-5, N2-6 | Mancavano il «sì» trascritto e la ripresa contemporanea di tre chat. La prova della pulizia non comprendeva copie, temporanee e allegati. L'uscita dall'app dipendeva dal tempo reale. Ora l'orologio della finestra di 400 ms è virtuale. | `spokenYesConfirmsOnlyLatestTurn`, `threeResumeOnceWithinDailyCap`, `startupDropsOnlyAbandonedDrafts`, `leavingDuringBatchPostsSystemResult` | `7bd03a2`, `f5ab61f` |
| G2-3 | La sezione iniziale descriveva posti e assegnazione dell'id superati. Aggiornate le sezioni «Avvio e schermate», «Turni, coda e servizio» e la nota sul giro 1. | Rilettura rispetto a `TurnQueue`, `AssistantRuntime` e `AssistantEngine.beginTurn` | `091a955f` |
| N2-7 | Mancavano i ritocchi della .5b. Integrati prima delle correzioni. Dopo le prove è arrivato solo un aggiornamento dello stato del piano. | Suite dei tre moduli sulla base unita e confronto dei file dopo l'ultimo merge | `455cedd`, `be2b9c7a` |

### Limiti e verifiche sul tablet

- N2-4 resta aperto. Il dialogo riceve i suoi 45 s dalla presentazione, ma il tempo totale dello strumento include
  la fila. Con due permessi molto lenti il terzo può scadere prima di apparire. Alzare i 90 s comuni cambierebbe
  il limite degli altri strumenti e del pop-up. Serve una decisione sulla gestione del tempo di attesa dei permessi.
- La coda, i fallimenti senza chat e i pallini sono di processo. Android può perdere tutte queste informazioni
  quando termina il processo. Le chat salvate restano in Room. `submitIfCurrent` conserva il lucchetto all'avvio
  del servizio. Resta invariato il trattamento di un controllo fallito in una chat che esiste già.
- Nessun dispositivo o emulatore acquisito, nessuna installazione e nessuna chiave reale. Resta da controllare la
  ricreazione reale dell'Activity con stato salvato da Android (N2-6). Provare «Non conservare le attività», il
  ritorno al compito e la rimozione dai recenti con servizio vivo.
- Sul tablet riempire i tre posti e lasciare in coda due chat nuove. Riaprirle da entrambe le liste, togliere la
  prima con la X, osservare il passaggio della seconda a chat salvata e il pallino. Controllare scorrimento,
  allineamento e lettura TalkBack di stato, data, puntina e pallino. Ripetere con «Ferma tutto», una temporanea,
  lo schermo bloccato e una foto rifiutata. Toccare sia l'avviso nell'app sia la notifica Android.
- Provare la lettura interrotta da un testo nella stessa chat e nel pop-up, una dettatura vuota, la cancellazione
  a microfono aperto, due conferme vocali e tre richieste di permesso lente con rotazione.

### Prove intermedie e controprove del giro 2

| Lotto | Esito |
| --- | --- |
| `rosso` | La compilazione si è fermata su un import di `fail` mancante in `ParallelRuntimeTest`, poi corretto. |
| `rosso2` | Sul codice precedente sono cadute 8 prove su 41 nel nucleo. Lettura nell'app e nel pop-up, dettatura vuota, cancellazione singola e risultato tardivo, aiuto immagini, titolo sotto limite e doppio errore nei Consumi. Nell'interfaccia sono fallite le due aperture della quarta chat, nell'app il passaggio della chiave dalla notifica. |
| `mirate` | Errore di compilazione nella notifica. La chiamata `apply` risolveva un metodo di Android. Il riepilogo condizionale ora usa `also` in `f5ab61f`. |
| `mirate2` | Nucleo 62/62 e app 12/12. Errore di compilazione della prova di blocco del cassetto. Il metodo Robolectric è `setKeyguardLocked`, corretto in `29b7241`. |
| `interfaccia` | 24/24 verdi in `EmptyPageTest`, compresa la X della bolla Fluid dopo la riapertura dalle recenti. |
| `controprova` | Cadute tutte e 16 le prove selezionate, 12 nel nucleo e 4 nell'interfaccia. Le modifiche temporanee a sette file Kotlin sono state rimosse e il confronto con Git ha confermato il ripristino. |

Ogni prova di comportamento aggiunta o estesa ha mostrato il difetto sul codice precedente o togliendo la
protezione corrispondente. Non tutte le garanzie erano assenti all'inizio del giro. In particolare il «sì» a
voce, la ripresa delle tre chat, la pulizia e l'annullamento dell'ascolto con «Cancella tutto» funzionavano già.
Per le 16 controprove ho controllato i singoli fallimenti negli XML.

- Alterando la risposta della voce, il «sì» ha prodotto un rifiuto. Lasciando acceso il microfono, la cancellazione
  globale è rimasta in attesa. Ignorando il passaggio in secondo piano è mancata la notifica alla scadenza
  della finestra virtuale. Togliendo la conversione del limite per la chat, nessuna delle tre è entrata in attesa.
  Allargando la pulizia delle bozze alle temporanee è mancata la riga da preservare.
- Saltando le chiavi provvisorie in «Ferma tutto», la quarta chat è partita. Invertendo il controllo sulla pagina,
  il nuovo id ha rubato la selezione a chi era altrove e ha lasciato senza id chi era rimasto. Senza la chiave
  della bozza sono mancati sia l'avviso sia la notifica indirizzata. Senza il recupero del ViewModel il campo era vuoto.
- Senza il filtro dell'id in preparazione c'erano due righe. Senza controllo del blocco si leggeva la domanda nel
  cassetto. Saltando l'annullamento della temporanea, liberare un posto la faceva partire.
- Due controlli più stretti in `93d0ec3` hanno trovato altri due problemi. La X durante il controllo lasciava
  lo stato «Fermata» dopo il rilascio del lavoro. `27d7bfa` scarta quel risultato e limita il passaggio tardivo
  all'id alle nuove chat dell'app che vanno in cronologia. Il controllo immagini fuori dal turno poteva lasciare
  nei Consumi il diniego locale grezzo. `bc0718d` esclude anche quello. La prova distingue il 429 HTTP dai due
  dinieghi locali sul registro vero.

### File di raccordo

Oltre a chat, cassetto, runtime e relative prove, in questo giro sono cambiati `MainActivity.kt` e
`MainEntryTest.kt` per l'ingresso dalla notifica, `AssistantForegroundService.kt` e `AssistantNotifications.kt`
per la consegna, `UsageRepository.kt` per i Consumi, `UtilityChatsTest.kt` per la pulizia e questo report.
Il merge della .5b è separato. Nessuna modifica allo schema v17, al manifest, ai permessi, a `engine` R38,
a `PromptTokenBudgetTest` o ai tre punti di `strictToolExecution = true`.

### Prima suite completa del giro 2

Lotto `pampai-6d-g2-finale` su `27d7bfa`, durata 1.728 s dopo 670 s di coda. Controllati 324 XML nuovi.
Nucleo 1.616/1.617, interfaccia 840/840, app 175/175. Passati assemblaggio, verifica DEX e lint con
0 errori, 42 avvisi e 1 suggerimento. Un solo fallimento in `FreeOnlyTest` sul modello a pagamento per le
immagini. La guardia bloccava l'invio, ma l'aiuto convertiva in `AssistantFailure` anche il rifiuto di «Solo
modelli gratuiti». In `1929082` la conversione di G2-2 e N2-1 si applica al solo limite locale condiviso,
senza codice HTTP e senza `freeModelCap`. La prova preesistente è invariata.

### Verifica finale del giro 2

Lotto `pampai-6d-g2-finale2` del 16 dicembre 2026 su `192908222b1e143456027927e4dbb729eca1d35c`.
PASS in 1.259 s dopo 1.332 s di coda, posto 2 rilasciato. Prima di rilanciare ho eliminato i vecchi XML nelle
tre cartelle dedicate e verificato che fossero vuote. Tutti i 324 XML sono successivi alla pulizia. Gli
elementi `testcase` coincidono con i conteggi delle suite. Il successivo merge `be2b9c7a` da `origin/main`
a `4f29df3a` ha aggiornato unicamente `STATO.md`. Rispetto al codice verificato cambiano solo i due documenti.

```text
:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun :app:lintDebug --rerun :app:assembleDebug --rerun
:app:verificaMetodiDexDebug --rerun --max-workers=2 -Ppampai.buildRoot=/home/builder/pampai-build/f6d
--no-daemon --no-watch-fs --continue
```

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 187 | 1.617 | 0 | 0 | 0 |
| feature-assistant | 114 | 840 | 0 | 0 | 0 |
| app | 23 | 175 | 0 | 0 | 0 |
| **Totale** | **324** | **2.632** | **0** | **0** | **0** |

- `FreeOnlyTest` 18/18, `SharedCooldownTest` 6/6, `ParallelRuntimeTest` 40/40, `EmptyPageTest` 24/24,
  `MainEntryTest` 12/12, `Migration16To17Test` e `PromptTokenBudgetTest` 2/2 ciascuna.
- `lintDebug` superato con 0 errori, 42 avvisi e 1 suggerimento. `assembleDebug` e `verificaMetodiDexDebug`
  superati. Metodo massimo di PampAI 11.529 unità su 20.000, intero APK 28.949 su 60.000.
- Il nome di prova più lungo aggiunto in questo giro misura 38 caratteri. `git diff --check origin/main..HEAD`
  senza rilievi. Nessuna modifica richiesta all'engine.

## Correzioni giro 3

Base `fa2d81da`, stesso codice di `1e78916a`. Prove in `3a15cd7`, `4409127` e `104640f`. Prima delle
correzioni sono caduti gli undici casi in tabella. Il controllo `savedChatRisesOnSave` era già verde
una volta fatto avanzare il looper insieme all'orologio Compose. Dopo le correzioni, 80/80 nel lotto mirato.

| Punto | Causa e correzione | Prove rosse sulla base | Commit |
| --- | --- | --- | --- |
| R3-1, F3-1, R3-5 | Il campo contava fra le attese anche il turno già al lavoro senza id. Ora sale una volta la bolla viva con lo stato di Aria. La quarta passa alla bolla viva alla promozione. Nelle liste resta una riga apribile senza dicitura fino al salvataggio. | `firstSendAfterLaunch`, `newChatRisesOnce`, `fourthGoesLiveBeforeSave`, `runningChatInDrawer`, `runningChatInRecent` | `11cc133` |
| N3-1 | Una X già in consegna poteva riportare nel campo la domanda appena scritta. Dall'id in preparazione in poi il tocco tardivo viene ignorato. | `lateCrossCannotReturnSavedQuestion` | `11cc133` |
| F3-2 | Se il controllo fallisce senza id, la chat salvata riceve notifica e pallino tramite l'id della richiesta. | `savedPreflightFailureNotifies` | `d25d3aa` |
| N3-4 | La cancellazione di Aria lasciava le bozze in memoria. Ora usa la stessa pulizia di righe e pallini del cassetto. | `ariaClearsUnsentAndUnread` | `d10c915` |
| R3-2, N3-5 | La dettatura ripristinava la lettura sospesa anche dopo aver ricevuto testo. Il successo scollega la voce precedente, anche passando dall'ascolto alla tastiera. Dopo un ascolto vuoto la lettura può ripartire dall'inizio. | `dictationStopsPreviousVoice`, `redirectedDictationStopsVoice` | `62d546f` |
| Copione | `lentissimo` usa `LONG_TEXT` in pezzi da 12 caratteri ogni 400 ms, solo in debug e prova. Tre flussi simultanei sullo stesso orologio virtuale completano 331 pezzi ciascuno in 132,4 s totali. | `verySlowChatsOverlap` | `dd77a94` |

Robolectric usa `ChatRoute`, ViewModel, runtime e Room in memoria. Il servizio resta fermo dopo l'invio.
La prova pilota scritture e passaggio dell'id, controlla il movimento con `FieldRiseRemaining` e tiene
aperta la stessa sottoscrizione in `oneRowThroughoutFirstSave`. Nessun collaudo fisico sul tablet.

- N3-1, qui «Ferma» conservava una piccola finestra fra restituzione e salvataggio. Non era un limite accettabile: chiusa nel giro 4 (R2).
- N3-2, «Ferma tutto» continua a scartare le domande mai partite, come prima.
- N3-3/R3-3, aprire una «Non inviata» la trasferisce nel campo. Come le altre bozze si perde cambiando chat.
- N3-6/R3-4, se la prima fallisce prima di creare la chat, le successive proseguono insieme a parte per preservare la prima.
- N2-4, con tre permessi in fila il terzo può scadere prima di apparire. Il limite comune degli strumenti resta invariato.

### Verifica del giro 3

Lotto `pampai-6d-g3-finale` su `dd77a947`, 16 dicembre 2026. Stesso comando del giro 2, sei task con
`--rerun`, due worker e radice `/home/builder/pampai-build/f6d`. XML azzerati prima del lotto, verificati
data e numero di `testcase` di ogni file. Dopo 551 s di coda il lotto è partito sul posto 2.
Il terminale ha chiuso il runner prima di Gradle. Per questo `gradle-slots` riporta «abbandonato».
Il registro del demone `daemon-1076072.out.log` riporta `BUILD SUCCESSFUL in 17m 36s`.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 187 | 1.622 | 0 | 0 | 0 |
| feature-assistant | 114 | 846 | 0 | 0 | 0 |
| app | 23 | 176 | 0 | 0 | 0 |
| **Totale** | **324** | **2.644** | **0** | **0** | **0** |

`lintDebug` ha dato 0 errori, 42 avvisi e 1 suggerimento. `assembleDebug` e `verificaMetodiDexDebug`
superati. Massimi di 11.529/20.000 unità per PampAI e 28.949/60.000 nell'APK. Verificata la presenza
di `lentissimo` nel DEX debug. In `src/main` 32 righe aggiunte e 17 tolte, in `src/diProva` 5 e 1.

## Correzioni giro 4

Base `ca5b3a0`, stesso codice di `c1fe9477`. Le prove del verbale sono in `3bb1f13`, gli aggiustamenti in `f9a77e0`.
Tutte le prove in tabella cadono su `c1fe9477`, tranne quelle segnate «guardia» o «nuova». Una prova «guardia» era già
verde: l'ho fatta cadere togliendo la riga che protegge. Una prova «nuova» controlla codice che prima non c'era.

| Punto | Causa e correzione | Prove | Commit |
| --- | --- | --- | --- |
| R1 | Se il controllo iniziale falliva, il motore tornava `-1` e la domanda spariva. Le «Non inviate» valevano solo per le chat nuove. Ora valgono anche per quelle salvate: la coda tiene domanda, allegati, opzioni e motivo finché il testo non torna nel campo. (Giro 5: la pagina però perdeva il plugin e l'aggancio di una modifica.) Vale anche per un errore nel registro dei consumi o in Room. | `savedFailuresWaitInTheirChat`, `savedFailuresPostNotification`, `commandChatFailureIsAnnounced`, `failedWriteKeepsQuestion`, `failedBudgetKeepsQuestion` (motore vero), `savedFailureReturnsToField`, `savedFailureWaitsInItsChat` (testo a schermo). Guardie: `deletedChatDropsItsUnsent`, `regenerateNeverReturnsToField` | `53be758` |
| R2 | «Ferma» restituiva la domanda e, nello stesso istante, Room poteva scriverla. Ora decide il lucchetto del runtime: prima della scrittura la domanda torna nel campo e non si scrive, dopo resta nella chat e il campo resta vuoto. (Giro 5: non era vero per una modifica, che dopo veniva buttata, né se la scrittura non riusciva.) Confermati i due sospetti sull'indicizzazione: la risposta restava `PENDING` e il `catch` di `startTurn` cancellava i file di righe già scritte. La scrittura ora arriva in fondo anche se si ferma. | `stopBeforeSaveInSavedChat`, `stopWhileSavingInNewChat`, `stopWhileSavingInSavedChat`, `stopBeforeWriteNeverSavesToo`, `stopWhileSavingLeavesFieldEmpty`. Già verdi: `stopBeforeSaveInNewChat`, `stopBeforeSaveFillsField` | `c1549d5` |
| R3 | Il tocco sulle parole dal vivo passava dalla stessa strada dell'annullamento, che fa ripartire la lettura. Ora ha la sua. | `takenWordsKeepPreviousVoiceQuiet`. Guardia: `cancelledWordsResumePreviousVoice` | `a26f94b` |
| R4 | La salita aspettava la bolla viva anche per la quarta domanda. Ora sale la bolla «In coda», all'invio. | `fourthGoesLiveBeforeSave`, `riseClaimsOnlyFirstNewQuestion` (fissavano il vecchio comportamento) | `a1a525f` |
| R5 | L'avviso non guardava se la chat esiste ancora. | `deletedChatGetsNoNotice` | `fa92bc1` |
| R6 | Coda e stato vivo arrivano da due flussi. La domanda già viva si toglie dalla coda mostrata. | Guardia: il controllo «in coda e viva insieme» in `fourthGoesLiveBeforeSave` | `5af11c3` |
| Guardie | `starting` dentro `takeWaiting` e il controllo del token in `finishDictation`. | `stopBeforeSaveInNewChat`, `stopBeforeSaveInSavedChat`, `lateDictationLeavesNewOneOpen` | `3bb1f13` |
| A | Vedi sotto. | `firstQuestionNeverBlinks` (Room, runtime e motore veri; da sola vede solo la metà in `throttledState`, le altre due le guarda il giro 5). Nuova: `savedBubbleContinuesLiveRise` | `30dcd90` |
| B | L'avviso in basso evita solo i pezzi che si fanno conoscere, e il nostro campo non lo faceva. Ora lo fanno il campo e «Impostazioni», con `fluidNotificationAvoidance` dell'engine. | `replyNoticeLeavesFieldFree`. Guardia: `replyNoticeLeavesSettingsFree` | `350f28e` |
| C | Testo semplice nella notifica, notifica tolta quando la sua chat si apre, sezione «In attesa» sopra le fissate. | `waitingChatsHaveTheirSection`. Nuove: `resultIsPlainAndGoesWithItsChat`, `openedChatClearsItsNotification`, `returningToChatClearsItsNotification` | `a2cda6b`, `5441cf4` |
| Copione | `controllo` fa fallire una volta l'avvio della prossima domanda, poi lascia passare. Solo in debug e prova, nessuna riga in `src/main`. | Nuova: `nextQuestionCannotWriteOnlyOnce` | `0e4399f` |

### Il lampeggio della prima domanda (A)

La causa è nostra, non dell'engine. Quando la chat nuova riceve l'id di Room, il runtime cambia insieme la chat aperta,
la risposta viva e la coda. La pagina però li riceve da flussi diversi. Per uno stato la chat era già quella nuova e la
risposta viva portava ancora la pagina senza id: il filtro in `ChatViewModel.state` la scartava, i messaggi non
erano ancora letti, e la pagina si credeva vuota. La pagina iniziale tornava, la bolla viva si smontava, la lista
ripartiva da capo e la salita, già spesa, non si rifaceva. Lo stesso buco c'era nell'ordine inverso, in `throttledState`:
l'ha trovato la prova col motore vero dopo la prima correzione.

Ora `LiveTrack` porta anche la chiave che la pagina aveva alla partenza della domanda, e `PageId.isSame` riconosce la
stessa pagina nei due ordini. La salita è una sola: la riga salvata la continua dal punto e dalla velocità della
bolla viva. Nella chat nuova sale solo la domanda, come nelle chat salvate, e lo stato di Aria si vede dal primo
fotogramma. Prima saliva da trasparente tutto il turno: è la spiegazione più probabile dei primi 0,22 s bianchi, da
confermare sul tablet.

### La fila Copia, Leggi, Rigenera (D)

Non è un difetto. Dalla `.6b2` la riga parte chiusa sotto ogni risposta riuscita, anche l'ultima, e un tocco la apre
(`piano.md:738`, `F6b2-brief.md:150`, passo 1 del collaudo `.6b2`). Il codice è lo stesso su `origin/main`. La frase
«sempre sotto l'ultima» è del piano precedente (`piano-aggiornamento-chat-moderna.md:174`). Il chip resta fuori dalla riga, sempre visibile.

### Richiesta all'engine

`FluidNotification` non ha un tocco su tutta la card. «Apri» resta quindi un tasto largo quanto l'avviso. Testo pronto:

> **`FluidNotification.onClick: (() -> Unit)? = null`** · Un avviso che porta da qualche parte («Aria ha risposto in …») si
> tocca dove capita. Con `onClick` il tocco su tutta la card esegue il richiamo una volta e chiude l'avviso con
> `ActionPerformed`. I gesti di trascinamento e la × restano come sono. TalkBack legge la card come un pulsante, con
> un'etichetta passata dall'app. Senza tasti in linea la card resta bassa, e si può ancora scegliere `placement = Bottom`.

### Cosa resta

- La prima domanda di una chat **temporanea** nuova, se non parte, resta nella sua bolla con l'errore: il testo non torna nel campo.
- «Rigenera» che fallisce prima di partire non mostra il motivo. La domanda è già nella chat e non si perde.
- Le domande non partite vivono in memoria: se Android chiude l'app si perdono. Come le altre bozze, il testo tornato nel campo si perde cambiando chat (N3-3).
- «Ferma tutto» continua a scartare le domande mai partite (N3-2).
- «Modifica e rinvia» non partita tornava come bozza normale, senza le foto: chiuso nel giro 5.
- Un errore che non viene da un servizio dice solo «Qualcosa è andato storto.».
- `controllo` blocca la scrittura subito prima della domanda, non il controllo stesso. L'effetto per chi usa l'app è lo stesso.
- Niente è stato visto su un dispositivo: lampeggio, posizione dell'avviso e copione vanno riguardati sul Tab S9.

### Verifica del giro 4

Lotto `pampai-6d-g4-finale` su `c28215e`, 16 dicembre 2026. Stesso comando del giro 2, sei task con `--rerun`, due worker e
radice `/home/builder/pampai-build/f6d`. PASS in 944 s dopo 1.053 s di coda. XML azzerati prima del lotto, controllati data e
numero di `testcase` di ogni file. Dopo il lotto cambia solo questo documento.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 187 | 1.638 | 0 | 0 | 0 |
| feature-assistant | 115 | 858 | 0 | 0 | 0 |
| app | 24 | 177 | 0 | 0 | 0 |
| **Totale** | **326** | **2.673** | **0** | **0** | **0** |

`lintDebug` ha dato 0 errori, 42 avvisi e 1 suggerimento, come nel giro 3. `assembleDebug` e `verificaMetodiDexDebug` superati.
In `src/main` 215 righe aggiunte e 72 tolte, in `src/diProva` 32 e 1. Schema Room, manifest, permessi, `engine`,
`PromptTokenBudgetTest` e `strictToolExecution` non sono toccati. Il nome di prova più lungo aggiunto misura 36 caratteri.

## Il permesso delle notifiche

Base `713bd88c`. PampAI aveva `POST_NOTIFICATIONS` nel manifest e lo controllava, ma non lo chiedeva mai.

**Decisione di Alessio (16 dicembre 2026): «Quando serve davvero».** La prima volta che si esce da PampAI mentre Aria sta
rispondendo, al ritorno una riga in chat chiede se avvisare. Un no vale per sempre. Una riga nelle impostazioni permette di
accendere le notifiche dopo. Niente richiesta nell'accoglienza.

**Decisione di Alessio (17 dicembre 2026): «Si fa sentire, se sei via da un po'».** La risposta suona o vibra se arriva almeno 20
secondi dopo che si è usciti. Prima resta silenziosa.

Questa sezione descrive il codice dopo la revisione in `revisioni/F6d-verifica-permesso-opus.md`.

### I testi

| Dove | Testo |
| --- | --- |
| In chat, in fondo all'ultimo turno. Nella chat nuova, fra il saluto e le recenti | «Vuoi che ti avvisi quando ho finito?», tasti «Sì, avvisami» e «No» |
| Impostazioni, pagina dei permessi, «Dati e funzioni del telefono» | «Notifiche», con «Spente · Per le risposte di Aria, le conferme e i promemoria.» oppure «Attive · …» |
| La stessa riga con «Notifiche delle risposte» spenta | «Attive · Gli avvisi delle risposte sono spenti. Per riaccenderli, chiedilo ad Aria.» |
| La stessa riga con il solo canale «Risposte di Aria» spento | «Attive · Gli avvisi delle risposte sono spenti nelle impostazioni di Android.» |
| Il tasto della riga | «Consenti», o «Apri le impostazioni» se il dialogo di Android non può comparire |
| «Accessi speciali», prima «Notifiche e musica» | «Notifiche delle altre app e musica» |
| Canale nuovo in Android | «Risposte di Aria», «Quando Aria ha risposto o si è fermata. Suona solo se sei via da un po'.» |

### Com'è fatto

- **L'uscita.** La decide `MainActivity.onStop`, e solo con almeno una risposta di chat in corso (`AssistantRuntime.chatAnswering`).
  Il solo pop-up non conta. Una rotazione si riconosce da `isChangingConfigurations`. Un foglio aperto da PampAI (file,
  foto, fotocamera, scanner) si riconosce perché passa da `startActivityForResult`. Un permesso chiesto da Aria si riconosce da
  `pendingPermissionId`. I dialoghi dei permessi e il pop-up di norma lasciano PampAI visibile, quindi `onStop` non arriva.
- **La riga.** `AlertsOffer` la tiene in memoria e la mostra solo con gli avvisi spenti, «Notifiche delle risposte» accesa e
  nessuna risposta già data. Si conta dopo 600 ms con la pagina davanti e la metà della riga sopra il campo. Sta sempre in
  fondo all'ultimo turno della chat aperta. Vista, finisce alla prossima uscita da PampAI, qualunque sia. Può tornare una volta sola, alla
  prossima uscita con una risposta in corso.
- **«Sì» e «Consenti».** Aprono il dialogo di Android. «Già negato» non si riconosce più dal tempo. Si confronta
  `shouldShowRequestPermissionRationale` prima e dopo: se cambia è un rifiuto vero, il primo o il secondo, e si salva. Se è falso
  prima e dopo non c'è stato né un sì né un rifiuto, e si aprono le impostazioni delle notifiche di PampAI. Se è vero prima e dopo, il
  dialogo si è visto ed è stato chiuso: non succede altro, e la riga resta. Con un rifiuto già salvato si va subito alle impostazioni.
- **«No» e il rifiuto di Android.** Restano nel DataStore (`alerts_answer`), con il numero di volte in cui la riga si è vista
  (`alerts_offers`). Chiudere il dialogo senza scegliere non è mai un no.
- **L'avanzamento.** Si rimanda a ogni ritorno nella chat e a ogni uscita con una risposta in corso. Così ricompare anche se le
  notifiche si accendono dalle impostazioni e si va subito a Home. Non serve più ricordare se si sono «appena accese».
- **Il suono.** Le risposte e gli errori («Aria si è fermata», «La domanda non è partita») stanno sul canale nuovo
  `aria_risposte`, di importanza normale. L'avanzamento resta su `aria`, basso e muto. I 20 secondi si contano da quando PampAI non è più
  visibile, con `elapsedRealtime`. Dopo un suono le altre risposte restano mute per 30 secondi, o finché non si torna in PampAI. Chi aveva spento «Aria» in Android trova spento anche il
  canale nuovo. Promemoria, conferme e trascrizioni non cambiano.
- **Le impostazioni.** Lo stato si rilegge da Android a ogni ritorno. La riga e la proposta in chat guardano il canale delle
  risposte, o «Aria» finché quello nuovo non è nato.

### Dopo il critico

| Punto | Correzione | Prove che cadono sul codice di prima |
| --- | --- | --- |
| R1 | La volta si conta nella riga, quando è davvero a schermo. | `readTextDoesNotMove` (cambiata), `queuedQuestionDoesNotCount`, `briefReturnDoesNotCount`, `rowBehindFieldDoesNotCount` |
| R2 | Niente soglia di tempo: se nessuno ha scelto si aprono le impostazioni. | `silentRefusalAlwaysOpensSettings` (a 700 ms non si apriva niente), `silentRefusalOpensSettings` |
| R3 | Solo un rifiuto vero è un no. | `closedDialogIsNeverNo` |
| R4 | L'avanzamento si rimanda anche all'uscita. | `leavingRenewsProgress` |
| R7 | Una frase sola per risposte, conferme e promemoria. Con il solo canale delle risposte spento la riga non dice «Spente». | Le prove di `AlertsPermissionRowTest` che leggono il testo, `blockedRepliesChannelIsTold` |
| R8 | Il suono dopo 20 secondi. Codice nuovo: prima non c'era niente da far cadere. | `ReplySoundTest` (11 prove), `runtimeTellsWhoMaySound`, cadute togliendo il codice |
| R9 | Restano protette il canale spento, i dati non pronti, un foglio che ne apre un altro, la rotazione sotto il dialogo, la chat chiusa subito dopo il «No» e il secondo rifiuto. | `blockedRepliesChannelIsTold`, `unreadyDataDoesNothing`, `secondPickerDoesNotEither`, `rotationUnderDialogKeepsRefusal`, `noSurvivesClosingChat`, `secondRefusalIsRefusalToo`: cadono togliendo la protezione |

**Tolto:** il legame fra riga e chat (`Row.page`, `opened()`, la raccolta nel ViewModel), la soglia di mezzo secondo, il flusso con lo
stato del permesso, il valore di `refresh()` e il conto in `ChatRoute`. La riga non finisce più cambiando chat: segue l'utente fino
alla prossima uscita, sempre come una volta sola.

**Restano così:** R5, la seconda richiesta di permesso che Android rifiuta mentre ce n'è già una aperta (succedeva già col microfono), e
R6, Home premuto dal selettore dei file, che non conta come uscita.

### Dopo la seconda verifica

Rilievi in `revisioni/F6d-verifica-permesso2-opus.md`.

| Punto | Correzione | Prove che cadono sul codice di prima |
| --- | --- | --- |
| R1 | Tornando in PampAI finisce anche la pausa di 30 secondi fra due suoni. | `newExitAfterSoundSounds` |
| R2 | La riga non ricorda più il turno: `turn-0` è uguale in ogni chat. Sta sempre in fondo all'ultimo. | `otherChatShowsItAtTheBottom` |
| R3 | Ogni uscita vera chiude una riga già vista, anche se Aria non sta rispondendo. | `ignoredRowComesBackOnce` |
| R5 | Le impostazioni aperte da «Sì» sono un foglio di PampAI, come la scelta dei file: andarci non spende la seconda volta. | `settingsTripIsNotLeaving` |

**R4, prove vere.** `rotationUnderDialogKeepsRefusal` ricrea davvero la pagina e lo conta. `progressIsAlwaysMuted` guarda la notifica e non il
canale. Nuove: `soundStartsAtTwentySeconds` (19,9 e 20,0 secondi, con il telefono che dorme), `updatedNotificationSoundsToo`,
`popupNotStartedStaysSilent`, `rowAboveThePageDoesNotCount`, `pageBehindDoesNotCount`. `closeRepliesSoundOnce` ora prova anche 29,9 e 30,0
secondi. Le nove protezioni scoperte dal critico sono state tolte di nuovo: ognuna fa cadere almeno una prova.

Poiché la riga sta sempre in fondo, una domanda nuova se la porta dietro. Prima restava sotto il suo turno.

**Restano così**, e si guardano con Alessio: «Aria» ridotto a icona a mano non rende mute le risposte; la riga si conta anche se la copre una foto a
tutto schermo o il pop-up; una domanda nata nel pop-up e continuata in PampAI può far comparire la riga, ma la sua risposta resta muta.

### Prove

Le 48 prove della prima versione sono diventate 77. Nella prima versione, con le funzioni svuotate ne cadevano 38 su 47, e altre 8
togliendo i soli controlli. Due non sono mai cadute: `dialogOnTopDoesNot`, che fissa un comportamento di Android (con un dialogo sopra
`onStop` non arriva), e `popupNeverAsks`, che controlla che il codice del pop-up non usi la richiesta.

| Richiesta | Prove |
| --- | --- |
| Uscita con una risposta in corso e ritorno | `homeDuringReplyOffers`, `leavingWithoutPermissionOffers`, `rowAfterReturnWithFinishedReply`, `rowWhileStillAnswering` |
| Senza risposte in corso | `homeWithoutRepliesOnlyEndsRow`, `onlyChatRepliesCountAsAnswering` |
| Permesso già dato, «Notifiche delle risposte» spenta | `permissionAlreadyGivenNeverOffers`, `repliesSwitchedOffNeverOffer`, `allowedOrSwitchedOffShowsNothing` |
| Rotazione, dialoghi, foglio dei file | `rotationDoesNot`, `dialogOnTopDoesNot`, `permissionInProgressDoesNot`, `filePickerDoesNotThenHomeDoes` |
| Schermo bloccato e pop-up | `lockedScreenHidesItUntilUnlock`, `popupNeverAsks` |
| «No» dopo il riavvio | `noSurvivesRestart` (DataStore vero), `noIsTheLastWord` |
| Rifiuto di Android | `androidRefusalIsNeverAskedAgain`, `secondRefusalIsRefusalToo`, `silentRefusalAlwaysOpensSettings`, `refusalLeadsToAndroidSettings` |
| Permesso durante una risposta | `permissionDuringReplyDelivers`, `yesAsksAndroidAndRowGoes` |
| Impostazioni al ritorno da Android | `rowFollowsAndroidOnReturn` |
| 19 e 21 secondi | `nineteenSecondsIsSilent`, `twentyOneSecondsSounds`, `onlyReturningResetsTheCount` |
| Due risposte vicine | `closeRepliesSoundOnce`, `silentReplyKeepsTheSound` |
| Canale vecchio spento, aggiornamento, avanzamento muto | `blockedOldChannelStaysRespected`, `updateKeepsOldChannel`, `laterBlockOnlyMutesProgress`, `progressIsAlwaysMuted` |
| Il testo che si legge, il campo, 200 %, tablet, TalkBack | `readTextDoesNotMove`, `bottomReaderSeesRowAboveField`, `largeTextKeepsButtonsWhole`, `tabletKeepsReadingColumn`, `talkBackReadsQuestionAndButtons` |

In `permissionDuringReplyDelivers` la notifica della risposta arrivava già prima, perché il permesso si rilegge a ogni avviso. È
nuovo il ritorno immediato di quella di avanzamento, ed è quello che fa cadere la prova.

### Limiti

- Chi è fermo in fondo a una chat più alta dello schermo vede il testo salire dell'altezza della riga al ritorno: la pagina segue il fondo.
  Chi legge più su non vede spostarsi niente, ma trova la riga solo scendendo.
- Aprire un link o un'altra app da PampAI conta come uscita. Conta anche spegnere lo schermo: la riga aspetta lo sblocco.
- Se Android chiude l'app prima del ritorno, la riga non compare. Può nascere all'uscita successiva.
- Uscire da PampAI mentre è aperto un foglio (per esempio dalla scelta dei file) non conta.
- Se Android non ha mai negato e il primo dialogo si chiude con Indietro, si aprono le impostazioni delle notifiche. Dall'app quel caso è
  uguale a un «già negato» senza dialogo, e così «Sì» fa sempre qualcosa. Non si salva nessun no.
- Le risposte a una domanda del pop-up restano mute: il pop-up può essere ancora a schermo.
- Se PampAI si chiude e riparte senza essere mai aperta, le risposte restano mute.
- Uscita e ritorno sono provati in due pezzi: `MainActivity` vera con il runtime finto, e la pagina della chat vera con l'uscita
  data a mano. Il dialogo di Android è finto in tutte le prove.

### Da guardare sul Tab S9

1. Notifiche spente e mai chieste. Fai una domanda lunga (`lentissimo`), premi Home e torna: la riga c'è, sopra il campo.
2. «Sì, avvisami», poi consenti: la riga sparisce e l'avanzamento compare nella tendina. Esci: arriva «Aria ha risposto».
3. Da capo, ma nega nel dialogo. Esci e torna con un'altra risposta in corso: niente riga. In impostazioni c'è «Apri le impostazioni».
4. Ruota, apri la scelta dei file e il pop-up mentre Aria risponde: la riga non compare.
5. Ignora la riga ed esci senza domande in corso: al ritorno non c'è più. Torna una volta, dopo un'uscita con Aria al lavoro, poi basta. Apri un'altra chat lunga: la riga è in fondo. Se risali in una chat lunga e non la vedi, non si consuma.
6. Accendi e spegni le notifiche da Android: la riga «Notifiche» cambia al ritorno.
7. La stessa riga in verticale, a schermo diviso e con il testo al massimo.
8. Dopo un suono apri PampAI, esci di nuovo e aspetta un'altra risposta per più di 20 secondi: si sente anche quella. Esci con una risposta che dura più di 20 secondi: si sente. Con una più breve no. Due risposte vicine: un suono solo.
9. Nelle impostazioni di Android ci sono «Aria» e «Risposte di Aria». Spegni solo il secondo: la riga in PampAI lo dice.
10. Chiudi il dialogo con Indietro, e poi ruota il tablet con il dialogo aperto: «Sì» e «Consenti» aprono sempre qualcosa.

### Verifica

Prima versione: lotto `pampai-6d-avvisi-finale`, 2.721 prove verdi.

Dopo il critico: lotto `pampai-6d-g5-finale2` su `be905e8`, 17 dicembre 2026, con dentro anche il giro 5. Stesso comando del giro 4, sei
task con `--rerun` e due worker. PASS in 487 s. XML svuotati prima e numero di `testcase` controllato in ogni file.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 189 | 1.677 | 0 | 0 | 0 |
| feature-assistant | 117 | 903 | 0 | 0 | 0 |
| app | 25 | 187 | 0 | 0 | 0 |
| **Totale** | **331** | **2.767** | **0** | **0** | **0** |

Il lotto precedente, sullo stesso codice, aveva una prova rossa: `cropDialogCancelConfirmWorksInModalRoot` di `CropOnlyTest`, scaduta dopo
10 secondi di attesa. Riguarda il ritaglio delle foto, che questo lavoro non tocca, e la macchina era molto carica. Da sola è passata
tre volte su tre, e poi nella suite completa. Resta una prova che può scadere sotto carico.

`lintDebug` ha dato 0 errori, 42 avvisi e 1 suggerimento, come nel giro 5. `assembleDebug` e `verificaMetodiDexDebug` superati, con massimi
di 11.529/20.000 e 28.949/60.000. In `src/main` la prima versione aggiungeva 406 righe e ne toglieva 14. Le correzioni al permesso ne aggiungono 78 e ne
tolgono 84, il suono ne aggiunge 60 e ne toglie 16. Manifest, schema Room, `engine`, prompt e `strictToolExecution` non sono
toccati. Niente è stato visto su un dispositivo.

Dopo la seconda verifica: lotto `pampai-6d-g6-finale2` su `2eb85489`, 17 dicembre 2026, stesso comando. PASS in 327 s.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 189 | 1.683 | 0 | 0 | 0 |
| feature-assistant | 117 | 911 | 0 | 0 | 0 |
| app | 25 | 187 | 0 | 0 | 0 |
| **Totale** | **331** | **2.781** | **0** | **0** | **0** |

Lint, `assembleDebug` e guardia dex come prima: 0 errori, 42 avvisi, 11.529/20.000 e 28.949/60.000. In `src/main` 31 righe aggiunte e 32 tolte.

**Prova instabile.** Anche in questo giro il primo lotto aveva una sola rossa, ancora `cropDialogCancelConfirmWorksInModalRoot`: in due lotti completi su
quattro la foto da ritagliare non è pronta entro 10 secondi. Di solito è pronta in mezzo secondo. Ripetendo solo le classi vicine, otto volte
con `AlertsOfferUiTest` e tre senza, è sempre passata, una volta in 8 secondi. La causa non è stata trovata. Né la prova né il ritaglio
sono cambiati qui, e un'attesa troppo corta c'era già stata (`f75dca5`). Va guardata a parte.

## Correzioni giro 5

Base `ca54c33`, poi rebase su `e58875f` (il permesso delle notifiche). Rilievi in `revisioni/F6d-verifica5-opus.md`.

**La regola per «Ferma» (R1 e R2).** Quando un turno si chiude conta dov'è la domanda, non se qualcuno ha toccato «Ferma». Se non
è in Room e nessuno l'ha ripresa, è una «Non inviata» e torna nel campo quando la sua chat è davanti (`TurnQueue.Turn.lost`).
Il motore dice quando la domanda entra in Room e, per una modifica buttata, quando ne esce. Un errore già a schermo non si copre.

**La regola per il recupero (R3, R4, R9).** Prima si svuota, poi si apre. Aprire può già riportare una domanda, quindi dopo non si
azzera più niente. Nel runtime, se il recupero rientra in `refresh()`, la traccia si riscrive dopo coi valori nuovi.

| «Ferma» arriva | Domanda in chat nuova | Domanda in chat salvata | Modifica |
| --- | --- | --- | --- |
| prima del salvataggio | campo | campo | campo, come modifica |
| durante il salvataggio | resta in chat, «Fermata» | resta in chat, «Fermata» | campo, come modifica; la versione si butta |
| dopo, senza testo di Aria | resta in chat | resta in chat | campo, come modifica; la versione si butta |
| dopo, con del testo | resta in chat | resta in chat | resta in chat, versione a metà |
| la scrittura non riesce, o l'errore è già a schermo | «Non inviata», poi campo | «Non inviata», poi campo | «Non inviata», poi campo come modifica |

| Punto | Correzione | Prove che cadono sul codice di prima |
| --- | --- | --- |
| R1 | La versione buttata restituisce la domanda. | `stopWhileSavingReturnsEdit`, `stopWhileThinkingReturnsEdit`, `editStoppedWhileThinkingStaysEdit`. Guardie: `stopAfterTextKeepsEdit`, `deletedChatDropsStoppedEdit`, `deleteAllDropsStoppedEdit` |
| R2 | Vedi la regola. | `stopThenFailedWriteInSavedChat`, `stopThenFailedWriteInNewChat`, `stopKeepsShownFailureInSavedChat`, `stopKeepsShownFailureInNewChat` |
| R3 | «Continua in PampAI» aggiunge la sua bozza a quello che c'è, foto comprese. Vale anche se la chat è già aperta e la domanda è tornata un attimo prima. | `handoffKeepsUnsentQuestion`. Guardia: `handoffKeepsReturnedQuestion` |
| R4 | Il plugin si azzera prima di aprire, e solo cambiando chat. | `pluginReturnsInSavedChat`, `pluginReturnsInNewChat` |
| R9 | Vedi la regola. | `recoveryLeavesNoOldState` |
| R5 | Il campo riprende la modifica: al rinvio è di nuovo una versione, e il motore ricopia le foto. | `failedEditStaysEdit`, `editStoppedBeforeSaveStaysEdit`. Nuove: `returnedEditStaysInItsChat`, `returnedEditNeverSwapsTarget` |
| R6 | Cancellare una chat, o tutte, toglie anche la notifica. | `deletedChatClearsItsNotification`, `deleteAllClearsNotifications` |
| Nuovo | `stopWhileSavingInNewChat` cadeva una volta ogni tanto, e aveva ragione: uscendo dalla scrittura l'annullamento può scattare prima che la pagina riceva l'id. La domanda era in Room, ma la pagina restava su una chat senza id. Ora l'id si dà insieme alla scrittura. | `stopWhileSavingInNewChat`, allora ripetuta 50 volte: cadeva solo a caso. Ora c'è una prova che cade sempre, vedi «Rifinitura dopo la verifica 6» |

**Protezioni scoperte.** Le ho tolte e la prova è caduta ogni volta. Le tre metà del lampeggio le ho tolte in lanci diversi:

| Protezione | Prova |
| --- | --- |
| `turn.kept` quando Android rifiuta il servizio | `refusedServiceLeavesOneCopy` |
| `takeUnless { it.kept }` in `failUnsaved` | `errorAfterSaveIsNotUnsent` |
| Il ritorno del plugin | `pluginReturnsInSavedChat`, `pluginReturnsInNewChat` |
| Lampeggio: `isSame` in `ChatViewModel.state` | `newIdKeepsLiveAndQueue` (bolla viva) |
| Lampeggio: `isSame` per la coda | `newIdKeepsLiveAndQueue` (bolla in coda) |
| Lampeggio: l'id scritto dopo la traccia | `newIdArrivesAfterItsTrack` |

Nessuna delle tre è ridondante. Lo era il recupero ripetuto in fondo a `recoverUnsent`: tolto, e `savedFailureWaitsInItsChat` vede
ancora tornare due domande.

### Restano come sono

- R7: «Ferma tutto» scarta le domande che non avevano cominciato a salvarsi. Decide Alessio.
- R8: il testo tornato nel campo si perde cambiando chat, come ogni bozza.
- R10: se apri la chat mentre la notifica sta uscendo, può comparire subito dopo.
- R11: l'avviso con un campo molto alto si guarda sul tablet.
- Se nel campo c'è già del testo, la modifica che torna si aggiunge sotto e il campo resta «Modifico il messaggio». Un tocco sulla pillola la toglie e lascia il testo.
- Dopo «Ferma» da un'altra chat o dalla notifica, una domanda non salvata aspetta nella sua chat senza pallino né avviso.

### Verifica del giro 5

Lotto `pampai-6d-g5-finale` su `71ab2f9`, 17 dicembre 2026, dopo il rebase sul permesso delle notifiche. Stesso comando del
giro 4, sei task con `--rerun`, due worker e radice `/home/builder/pampai-build/f6d-g5`. PASS in 761 s. XML svuotati prima, data
e numero di `testcase` controllati in ogni file. Dopo il lotto cambia solo questo documento.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 188 | 1.667 | 0 | 0 | 0 |
| feature-assistant | 117 | 895 | 0 | 0 | 0 |
| app | 25 | 184 | 0 | 0 | 0 |
| **Totale** | **330** | **2.746** | **0** | **0** | **0** |

`lintDebug` ha dato 0 errori, 42 avvisi e 1 suggerimento, come nel giro 4. `assembleDebug` e `verificaMetodiDexDebug` superati, con
massimi di 11.529/20.000 e 28.949/60.000. In `src/main` 68 righe aggiunte e 28 tolte, in sei file. Schema Room, manifest,
permessi, `engine`, prompt e `strictToolExecution` non sono toccati. Il nome di prova più lungo aggiunto misura 33 caratteri.
Niente è stato visto su un dispositivo.

## Rifinitura dopo la verifica 6

Base `2561173`, con dentro le correzioni al permesso delle notifiche. Rilievi in `revisioni/F6d-verifica6-opus.md`.

| Punto | Correzione | Prove che cadono sul codice di prima |
| --- | --- | --- |
| R1 e R2 | «Modifica e rinvia» manda anche le foto del vassoio, dopo quelle della domanda di prima, e svuota il vassoio. Una foto che la domanda ha già non parte due volte. | `stoppedEditSendsQueuedPhoto`, `handoffPhotoLeavesWithEdit`, `editPhotosRespectLimit` |
| R3 | Due domande non partite tornano nell'ordine in cui sono state scritte. È una riga: il recupero parte in una coroutine, così il secondo aspetta il primo. | `unsentReturnInWrittenOrder` |

- **Limite di allegati.** Resta 5 e conta vecchie e nuove insieme. Se si supera, la modifica non parte, un avviso lo dice e testo e foto restano nel campo.
- **Nel motore.** Gli allegati di una modifica ora sono solo quelli nuovi: si aggiungono ai vecchi, prima li sostituivano. Nessuno nell'app usava la sostituzione. Per questo è cambiata l'attesa di una prova già esistente in `ConversationsTreeRepositoryTest` («modifica e rinvia crea una domanda sorella con le copie degli allegati»), che cade anche lei sul codice di prima.
- **Guardia sul motore.** `editSendsOldAndNewPhotos` controlla che al modello arrivino tutte e due le foto. Cade rimettendo la riga di prima in `AssistantEngine`; non l'ho lanciata su tutto il codice di prima.
- **Modifica senza foto nuove.** Invariata: la coprono `editStoppedBeforeSaveStaysEdit`, `editStoppedWhileThinkingStaysEdit` e `failedEditStaysEdit`, non toccate.

**L'id dato dentro `NonCancellable`.** Ora lo protegge `stopAtEndOfSaveStillBindsId`, che sostituisce le 50 ripetizioni. Il guasto
nasce solo se, quando la scrittura finisce, un suo lavoro interno è ancora aperto: capita con la transazione di Room, per un istante.
La prova tiene aperto quel lavoro apposta e tocca «Ferma» lì. Con l'id fuori dalla protezione è caduta 40 volte su 40, con la
protezione 0 su 40.

`newIdKeepsLiveAndQueue` è caduta una volta per un difetto suo: chiudeva Room mentre la pagina leggeva ancora. Ora usa l'archivio
finto delle altre prove, e cade ancora togliendo ciascuna delle due protezioni che controlla.

### Restano dalla verifica 6

- R4: più di cinque foto fra domanda tornata e pop-up: secondo l'ordine, le ultime si perdono senza avviso o ne restano sei.
- R5: un invio nell'istante esatto in cui la chat nuova riceve l'id può aprire un'altra chat.
- R6: se il disco rifiuta di buttare la versione fermata, la sua risposta resta in attesa fino al riavvio.

### Verifica della rifinitura

Lotto `pampai-6d-g5b-finale` su `d94fad5`, 17 dicembre 2026, dopo il rebase: la suite gira sui due lavori insieme. Stesso comando
del giro 5. PASS in 543 s. XML svuotati prima, data e numero di `testcase` controllati in ogni file. Dopo il lotto cambia solo
questo documento.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 189 | 1.679 | 0 | 0 | 0 |
| feature-assistant | 117 | 907 | 0 | 0 | 0 |
| app | 25 | 187 | 0 | 0 | 0 |
| **Totale** | **331** | **2.773** | **0** | **0** | **0** |

Sono le 2.767 di prima più 6 nuove. `lintDebug` ha dato 0 errori, 42 avvisi e 1 suggerimento. `assembleDebug` e
`verificaMetodiDexDebug` superati, con massimi di 11.529/20.000 e 28.949/60.000. In `src/main` 18 righe aggiunte e 9 tolte, in tre
file. Schema Room, manifest, permessi, `engine`, prompt e `strictToolExecution` non sono toccati. Il nome di prova più lungo
aggiunto misura 27 caratteri. Niente è stato visto su un dispositivo.

## La domanda che spariva sul Tab S9

Rilievo 1 di `revisioni/F6d-qa-tabs9-2.md`: una domanda non partita spariva, 3 volte su 3, e solo nella R8.

> Questa sezione è del primo giro (`b3a7ebdb`). Il ritorno da solo nel campo e il cursore in fondo non ci sono più: vale
> «La domanda non partita resta nella chat», più sotto. Restano la causa, `OnScreen`, `onCleared` e `ChatPageKeys`.

**Causa.** Per un attimo possono esserci due `MainActivity` nello stesso processo. La nuova fa `onStart` e scrive «davanti», poi la
vecchia fa `onStop` e scrive «dietro». Era un solo vero/falso, e restava falso fino al primo Home e ritorno. Il registro `events`
del Tab lo mostra alle 14:04:30: `clear-task-all`, `on_start` della nuova alle .503, `on_stop` della vecchia alle .891.

**R8 non c'entra.** Il suo bytecode è giusto e la debug perde la domanda allo stesso modo. Nel collaudo la debug aveva avuto una sola
Activity.

### Quando capita

| Caso | Esito di prima | Come lo so |
| --- | --- | --- |
| Indietro e riapertura entro mezzo secondo, con PampAI aperta da un'altra app | persa | provato con `am start`. Per notifica, scorciatoia e condivisione è ragionato: Android chiude l'Activity allo stesso modo |
| Indietro e riapertura con PampAI aperta dall'icona | a posto | provato sull'icona vera: Indietro la manda dietro e l'Activity resta una |
| Un'altra app o un lanciatore che apre PampAI con `CLEAR_TASK` mentre è davanti | persa | provato |
| Aggiornamento con PampAI davanti, e poi riapertura | dipende | sul Tab è successo. Sull'emulatore `install -r` seguito da una sola apertura non lo fa. Chi ha mandato il secondo avvio sul Tab non si sa |
| Scheda tolta dalle recenti con una risposta in corso, e riapertura subito | non si sa | non provato: sull'emulatore il gesto non ha tolto la scheda |
| Rotazione e cambio di tema | a posto | provato: Android ferma la vecchia prima di creare la nuova. `recreate()` fa la stessa strada (ragionato) |
| Condivisione con PampAI davanti | a posto | provato: arriva in `onNewIntent` |

PampAI non usa mai `CLEAR_TASK` e `singleTask` è rispettato: due Activity insieme sono un comportamento lecito di Android.

### Correzione

- **`OnScreen`** tiene chi è a schermo, uno per uno: chi si ferma toglie solo sé stesso. Lo usano `appInForeground`, `chatVisible` e
  `PermissionGate.handlerAttached`, che avevano tutti lo stesso difetto. Così tornano giusti pallino, notifica di sistema, suono dopo
  20 secondi, avviso nell'app e dialogo dei permessi. `TurnQueue` non legge nessuno di questi segni.
- **L'Activity vecchia che finisce** non chiude più la chat aperta nella nuova, non cancella la sua temporanea e non fa nascere la riga «Vuoi
  che ti avvisi». Gli avvisi «Aria ha risposto» li prende solo un'Activity ripresa.

Con un ritocco dello stesso collaudo:

- **Pagina vuota per 76 ms** quando parte la quarta. Non erano coda e bolla viva su due flussi: nei fotogrammi del Tab sparisce anche il
  campo. La schermata non si disegna finché una lista nuova non è in fondo, e una chat nuova teneva la sua lista solo se prima dell'id si
  era vista la bolla viva. La quarta esce dalla coda e finisce in Room fra due fotogrammi, quindi la lista si rifaceva. Ora decide la
  pagina del runtime (`ChatPageKeys`).

### Prove

Sull'emulatore Android 17, a 1600 × 2560. «Persa» vuol dire né nel campo, né nella chat, né un avviso, con la notifica di sistema della chat aperta.

| Copione `controllo` | debug prima | R8 prima | debug dopo | R8 dopo |
| --- | --- | --- | --- | --- |
| Appena aperta, mai Home (installazione pulita) | nel campo | nel campo | 2/2 | 10/10 |
| Dopo `install -r` con l'app davanti, mai Home | nel campo | nel campo | 1/1 | 1/1 |
| Dopo Home e ritorno | nel campo | nel campo | 2/2 | 10/10 |
| Dopo `am start --activity-clear-task` | **persa** | **persa** | 2/2 | 10/10 |
| Dopo Indietro e riapertura veloce | **persa** | **persa** | 2/2 | 10/10 |

Le colonne «prima» sono di una prova per caso in una chat salvata, sugli APK `3cefa530`. Le colonne «dopo» sono metà chat salvate e metà chat
nuove, tranne `install -r` (una salvata). Nei giri R8 «dopo» il registro `events` mostra 10 volte l'`onStop` della vecchia dopo l'`onStart` della nuova. Su Android 15 la sequenza
del Tab con R8 era a posto anche prima. Una domanda fallita mentre PampAI si chiudeva ha lasciato il pallino, e aprendo la sua chat il testo era nel campo.

Ho tolto le protezioni una alla volta o a gruppi, e le prove cadono:

| Protezione tolta | Prove che cadono |
| --- | --- |
| Un posto per ciascuno in `OnScreen` | `oldActivityRemovesOnlyItself`, `oldActivityStopsAfterNew` |
| `onCleared` che si ferma se c'è una nuova Activity | `oldPageRemovesOnlyItself` |
| `ChatPageKeys` | `queuedQuestionKeepsList`, `otherChatHasItsOwnList` |

`otherChatHasItsOwnList` copre un difetto vicino che c'era già: aprendo un'altra chat durante una risposta appena partita, quella ereditava la lista
della pagina di prima.

**Pagina vuota: non vista sull'emulatore**, né con gli APK di prima (debug e R8) né con la debug corretta, un video ciascuno. La correzione poggia sui fotogrammi del Tab e sulla prova rossa. Da confermare sul Tab.

### Verifica

Lotto `pampai-6d-r8-finale` su `b3a7ebdb`, 17 dicembre 2026, sul PC, con `--rerun`. Dopo il lotto cambia solo questo documento.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 189 | 1.684 | 0 | 0 | 0 |
| feature-assistant | 118 | 920 | 0 | 0 | 0 |
| app | 25 | 190 | 0 | 0 | 0 |
| **Totale** | **332** | **2.794** | **0** | **0** | **0** |

Il lotto finisce in errore solo per i lint di `core-assistant` (2) e `feature-assistant` (5): sono i 7 errori già noti, corretti su
`fix/prova-ritaglio`, e nessuno sta nelle righe toccate qui. `:app:lintDebug` ha 0 errori. `assembleDebug`, `assembleProva` e la guardia dex delle due
varianti sono passati (massimi 11.529/20.000 e 28.949/60.000). Schema Room, manifest, permessi, `engine`, prompt e `strictToolExecution` non sono toccati.

### Restano

- Riaperta da fuori con `CLEAR_TASK`, PampAI parte da una chat nuova e non da quella che era aperta, come dopo ogni chiusura.
- Da guardare sul Tab S9: `controllo` dopo `am start --activity-clear-task`, e la quarta domanda fotogramma per fotogramma.

## La domanda non partita resta nella chat

Dopo la verifica 7 (`revisioni/F6d-verifica7-opus.md`). La domanda non partita usciva da sola da un posto sicuro ed entrava in uno che si
svuota. Ora **resta nella sua chat come bolla finché non decide Alessio**, e nel campo non entra più niente da solo.

### Cosa si vede

- In fondo alla chat c'è la domanda, con sotto «Non è partita» e il motivo, il tasto **«Riprova»** e la **X**, che TalkBack legge «Riporta nel campo».
- Dopo «Ferma» prima del salvataggio c'è «Fermata». Vale anche per le domande in coda, che prima tornavano nel campo.
- Una modifica dice «La modifica non è partita». «Riprova» rimanda la modifica, la X la riapre. La domanda di prima resta com'era.
- Più domande non partite: una bolla ciascuna, in ordine d'invio. Intanto si scrive e si manda la prossima.
- Una chat mai salvata resta nel cassetto, e aprendola c'è la bolla. Le domande dopo la prima restano con lei: prima finivano in un'altra chat.
- Se la chat non è davanti ci sono pallino, notifica o avviso breve, come prima. Se è davanti ci sono la bolla, il colpo e la frase di TalkBack.

### Com'è fatto

- La bolla la tiene `TurnQueue.unsent`, in memoria. Si toglie con «Riprova», con la X o cancellando la chat. Se Android rifiuta il servizio, resta.
- **La X toglie la bolla e scrive nel campo in un passo solo**, dopo il testo che c'è già. Se gli allegati superano il limite non succede
  niente, e un avviso lo dice. Prima quelli in più si perdevano.
- **X mentre una richiesta da fuori cambia chat.** Il campo si svuota solo in `clearComposer()` e in `onCleared()`. Prima di svuotarlo tutti e due
  guardano se una domanda ripresa con la X è ancora intera lì dentro: se c'è, torna bolla nella **sua** chat. Non serve un fotogramma in
  mezzo, perché la X e lo svuotamento usano lo stesso campo sullo stesso filo. Se è stata mandata, cambiata o cancellata è una bozza come le altre.
- **«Davanti» va da `onResume` a `onPause`**, prima andava da `onStart` a `onStop`. Quello che fallisce fra la pausa e l'arresto ora viene
  detto (nota 4). Il dialogo dei permessi resta legato a `onStart` e `onStop`.
- **Testo condiviso.** `draft` e la bozza passata dal pop-up si tolgono dal loro posto solo se contengono ancora il testo appena messo
  (`compareAndSet`) e se il campo è ancora quello della pagina.
- **Scrivere subito dopo «Invia»** (nota 6, 4 righe): nel campo resta solo quello scritto dopo.
- **Il campo** (`AssistantComposer.kt`) è identico a `3cefa530`. Dopo la X il cursore sta all'inizio, come su `main`.
- Coda, bolle e turno al lavoro si leggono insieme dalla stessa traccia: una domanda non si vede due volte e non manca per un fotogramma.
- **Chat di soli comandi.** Il cassetto non le elenca, e una bolla rimasta lì era salva ma irraggiungibile. L'ha fatto notare
  `inFlightUtilityChatProtectedFromCleanup`, caduta nella prima suite completa. Ora hanno la riga «Non inviata» finché la bolla c'è.

Tolti: `recoverUnsent`, `paused`, `onActivityPaused/Resumed`, `LifecycleResumeEffect`, l'avviso «è tornata nel campo», `takeWaiting`, `takeBack`,
`LiveTrack.starting`, il doppio giro di `refresh()`, lo spostamento delle domande successive in un'altra chat, `ComposerField`,
`QueuedQuestion.asRequest` e i sei campi di `QueuedQuestion` rimasti senza lettori.

### Righe

In `src/main`, rispetto a `0b926d06`: **+270 −267**. Di codice sono **due in meno**, i commenti cinque in più. Nel conto ci sono le 41 righe
nette della bolla nuova in `ChatMessages.kt`: senza, sarebbero 38 in meno. Non è «meno» come chiesto, è pari con una cosa in più a schermo.

### Prove

Le prove del critico, adattate al disegno nuovo, sul codice di prima (`0b926d06`) cadono in 6 su 7: `reentryFromOtherChat`, `reentryFromNewChat`,
`reentryFromShare`, `failureWhileTyping`, `letterAndDeleteInOneFrame`, `typingRightAfterSend`. `reentryFromIcon` passava anche prima. Il testo
condiviso perso non si riproduce in Robolectric: lo copre l'emulatore.

Ho tolto le protezioni, e le prove cadono:

| Protezione tolta | Prove che cadono |
| --- | --- |
| La traccia vale sulla risposta viva rimasta indietro (due rami, uno alla volta) | `newQuestionIsAlwaysInOnePlace`, `savedQuestionIsAlwaysInOnePlace` |
| La domanda mandata esce da quelle riprese con la X | `sentQuestionNeverComesBackTwice` |
| La X rifiuta gli allegati oltre il limite | `crossRefusesTooManyPhotos` |
| La domanda ripresa torna bolla quando il campo si svuota o l'Activity finisce | `takenBackSurvivesOutsideRequest`, `closingPagePutsQuestionBack` |
| L'errore diventa bolla subito, non alla chiusura del turno | `failureMovesQuestionAtOnce` e le due `stopKeepsShownFailure…` |
| «Ferma» lascia la bolla subito | le due `stopBeforeSave…`, `stopBeforeWriteNeverSavesToo`, `removeDuringPreflightRestoresQuestion` |
| La bolla segue la chat quando prende l'id | `bubbleFollowsItsChat` |
| Di una temporanea lasciata non resta niente | `temporaryBubbleEndsWithItsChat` |
| «Davanti» finisce con la pausa | `pausedIsNoLongerInFront` e altre 7 di `LeavingAppTest` |
| Alla ripresa si segna vista la pagina | `failureUnderDialogIsTold` |
| Riga nel cassetto per le chat di soli comandi | `commandChatWithBubbleHasItsRow`, `commandChatFailureIsAnnounced` |

**App vera**, emulatore Android 17, copione `controllo`. La domanda parte, si va alla Home, fallisce dietro e si rientra. «A posto» vuol dire: il
segno c'è, il campo ha solo quello che deve avere, e nella sua chat la bolla ha motivo, «Riprova» e X.

| Si rientra da | debug | R8 |
| --- | --- | --- |
| Icona | 5/5 | 5/5 |
| «Nuova chat» | 5/5 | 5/5 |
| «Condividi», col testo condiviso nel campo | 5/5 | 20/20 |
| Avviso di un'altra chat | 5/5 | 5/5 |
| `am start --activity-clear-task`, poi una domanda che non parte | 5/5 | 5/5 |

Tre giri li ho rifatti, e il motivo era nel mio script:

- «Nuova chat» in debug, quinta volta: Home è arrivato 2 secondi dopo il fallimento, quindi niente notifica, com'è giusto. Lo script prendeva da lì
  l'id della chat e non l'ha aperta.
- «Avviso» in debug: le bolle c'erano 5 volte su 5, ma lo script cercava la domanda dell'altra chat, scorsa in alto.
- «Condividi» in R8, quarta volta su 5: lo strumento che legge lo schermo si è bloccato 17 secondi e la lettura era vuota. Non prova che il
  testo ci fosse, quindi ho reso la lettura robusta e l'ho rifatto 20 volte.

A mano, in R8: «Domani voglio uscire» già scritto e la X danno le due frasi, la prima intera. Aprendo subito un'altra chat da fuori, la bolla è di nuovo
nella sua chat e il campo è vuoto. «Riprova» la manda e arriva la risposta. Il gesto dell'assistente dentro PampAI resta nella chat aperta, da
dietro apre il pop-up.

Catture della bolla, una fallita e una fermata, in debug e R8: telefono (1080 × 2400) e tablet (1600 × 2560, 340 dpi), chiaro e scuro, testo al 100 e al 200 %.
Niente tagliato. L'albero di accessibilità ha domanda, motivo, «Riprova» e «Riporta nel campo» in quest'ordine: la voce di TalkBack non l'ho ascoltata.
I rientri della debug sono su `4e6f74fe`: dopo cambiano solo 4 dp sotto la bolla.

### Verifica

Su `36f81e58`, 17 dicembre 2026, sul PC, con `--rerun`. Dopo cambia solo questo documento.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 189 | 1.689 | 0 | 0 | 0 |
| feature-assistant | 118 | 934 | 0 | 0 | 0 |
| app | 25 | 191 | 0 | 0 | 0 |
| **Totale** | **332** | **2.814** | **0** | **0** | **0** |

La tabella mette insieme due lotti. Nel completo (`pampai-6d-bolla-finale3`) ne è caduta una su 2.814,
`OpenRouterSttSettingsTest.sttChoicePersistsAcrossRecreation`: Windows ha trovato il suo file temporaneo «utilizzato da un altro processo». Ho rifatto
l'intero modulo (`pampai-6d-interfaccia`), 934 su 934. Il completo di prima, su `4e6f74fe`, era 2.814 su 2.814.

Lint: 0 errori in `app`, 2 in `core-assistant` e 5 in `feature-assistant`. Sono i 7 già noti, corretti su `fix/prova-ritaglio`. Guardia dex passata
nelle due varianti, massimi 11.529/20.000 e 28.949/60.000. Schema Room, manifest, permessi, `engine`, prompt e `strictToolExecution` non sono toccati.

| APK | Byte | SHA-256 |
| --- | ---: | --- |
| `app-debug-36f81e58.apk` | 193.071.499 | `da2e2b0c54bce700e9291882ea2111c2ebbc72097ca88b7bb5c917c07a91f78a` |
| `app-prova-36f81e58.apk` (R8) | 65.601.441 | `89c2d71e9e5184fdc099bbacae8e3613f0fc0c41bc2eb913ec126e65a2ab422c` |

### Restano

- **Le bolle stanno in memoria.** Se Android chiude il processo si perdono, come prima il testo nel campo. Per salvarle serve lo schema di Room.
- Dopo la X il cursore sta all'inizio del testo, come deciso.
- Riaperta da fuori con `CLEAR_TASK`, PampAI parte da una chat nuova. La bolla resta nella sua chat.
- Di una chat temporanea, lasciata la pagina, non resta niente: nemmeno la bolla.
- `ChatShareTest.shareSendsTheWholeChatReadOnly` è caduta una volta nella prima suite completa («una cartella sola», ne ha trovate due) ed è
  passata nelle cinque esecuzioni dopo. Il secondo tocco arriva quando il primo file è già pronto. Né la prova né «Condividi» sono toccati qui.

## Dopo la verifica 8

Rilievi e note di `revisioni/F6d-verifica8-opus.md`. Il disegno della bolla resta com'è.

### Cosa cambia

- **Le domande riprese con la X le tiene il runtime** (`TurnQueue.held`), legate alla loro chat come le bolle. Prima le teneva solo la
  schermata.
  - **Rilievo 2.** Una chat cancellata, tutte cancellate, o una temporanea lasciata: le sue domande riprese se ne vanno con lei. Niente può
    rimetterle come bolla.
  - **Nota 4b.** Se la chat prende l'id, la domanda ripresa la segue, come le bolle e le domande in coda.
  - La chat di una domanda ripresa è protetta dalla pulizia delle chat di soli comandi, finché la domanda è nel campo.
- **Rilievo 1. Una strada sola per uscire dal campo** (`ChatViewModel.leaveField`):
  - all'invio escono solo le domande riprese che il testo mandato contiene intere;
  - un suggerimento non manda le loro foto, che restano nel vassoio;
  - una domanda cambiata a mano porta con sé le sue foto;
  - prima che «Modifica» riscriva il campo (`ComposerState.startEditing`), quello che veniva da una bolla torna bolla, foto comprese.

  Ho cercato gli altri punti che toccano il campo:
  - «Condividi», il pop-up e il suggerimento con Aria al lavoro aggiungono testo in fondo;
  - un link incollato si aggiunge sulla stessa riga, e da lì la domanda conta come cambiata;
  - il tasto che toglie la modifica svuota il campo solo se contiene ancora il messaggio di prima, che è già nella chat.
- **Rilievo 3.** Una domanda a voce rifiutata da Android resta come bolla nella sua chat, nuova o salvata. Nel pop-up e con «Rigenera»
  l'errore torna a vedersi com'era su `0b926d06`: `427eaea7` l'aveva nascosto anche lì.
- **Nota 4a, fatta in un altro modo.** Le domande riprese si salvano insieme al campo (`SavedStateHandle`). Se Android distrugge
  l'Activity, la domanda torna bolla; quando Android la ricrea, la riprende nel campo con le sue foto. Mentre l'Activity non c'è, la domanda è
  al sicuro nella sua chat, anche se poi l'Activity non torna più. Saltare la bolla solo per l'Activity che tornerà avrebbe voluto sapere
  «finisce davvero» proprio nel momento in cui `onCleared` arriva prima della pagina.
- **Nota 4f.** La riga «Non inviata» ha lo stesso menu delle altre righe (pressione lunga, tasto «…», TalkBack) con solo «Elimina», e la
  stessa conferma: «Eliminare la domanda?». Toglie solo la domanda che la riga mostra: se nella stessa chat ce n'è un'altra, la riga mostra
  quella. Le righe in coda e le chat salvate restano come sono.
- **Nota 4g.** `onCleared` guarda se c'è un'altra pagina della chat viva (`AssistantRuntime.pageAlive`), anche se un dialogo la copre.
  La temporanea aperta lì non si cancella.
- **Note 4c, 4d e 4e** restano come sono:
  - con la X durante una modifica, la domanda si accoda al testo della modifica;
  - dopo la X il cursore sta all'inizio;
  - una bolla in una chat salvata non si vede dal cassetto.

### Righe

In `src/main`, rispetto a `4dfd87c3`: **+140 −49**, di codice **+60**. Rispetto a `0b926d06`, l'intera F6d: +385 −291.

| Punto | Righe nette, circa |
| --- | ---: |
| Rilievo 1: invio, suggerimento con foto, «Modifica» | 22 |
| Rilievo 2: le riprese nel runtime (con la 4b) | 20 |
| Rilievo 3: la voce rifiutata | 2 |
| Nota 4a | 6 |
| Nota 4f: «Elimina» sulla riga, con la conferma condivisa | 22 |
| Nota 4g | 4 |

### Prove

`TakenBackTest` raccoglie le prove del critico. Restano le sue sette rosse:
- le due `crossThenDelete…`;
- `crossThenSuggestionThenLeave`;
- `crossThenEditLastMessage`;
- le due `spokenRefused…`;
- la 4b, ora `crossBeforeIdFollowsItsChat`.

Aggiungo `suggestionLeavesPhotos`, `editReturnsPhotosToo`, `recreatedActivityHasItOnce`, `coveredNewPageKeepsItsTemporaryChat`. Nel runtime ci
sono `forgottenChatTakesHeldQuestions`, `deletedRowTakesOneQuestion`, `refusedWithoutBubbleShowsError` e `temporaryHeldQuestionEndsToo`. Nella
pagina c'è `unsentRowHasDelete`.

Le prove del critico, sul codice di adesso, prima di cambiarle: 11 su 12 verdi. Restava `fuzzDelete`, seme 28: X, poi «elimina» sulla chat della
domanda, poi «Nuova chat». Il gioco cercava ancora quella domanda, che adesso per scelta se ne va con la chat. Nella versione tenuta, cancellare
una chat smette di seguire anche le sue domande riprese. In più ci sono quattro mosse: un suggerimento, «Modifica» col campo pieno, l'Activity
ricreata da Android, «Elimina» su una riga. Sono 120 sequenze a semi fissi: 1001–1040 su una pagina, 5001–5040 con due Activity, 1–40 con le
cancellazioni.

Ho tolto le protezioni a gruppi, e le prove cadono:

| Protezione tolta | Prove che cadono |
| --- | --- |
| Le foto restano col suggerimento; la ripresa dopo la ricreazione; `pageAlive`; la 4b; «Elimina» solo quella | `suggestionLeavesPhotos`, `recreatedActivityHasItOnce`, `coveredNewPageKeepsItsTemporaryChat`, `crossBeforeIdFollowsItsChat`, `deletedRowTakesOneQuestion`, i tre giochi |
| Le foto tornano con la bolla; escono solo le domande mandate; la chat dimenticata se le porta via; la voce resta bolla | `editReturnsPhotosToo`, `crossThenSuggestionThenLeave`, `crossThenDelete…`, `forgottenChatTakesHeldQuestions`, `spokenRefused…`, `refusedWithoutBubbleShowsError`, i tre giochi |
| «Modifica» rimette la bolla; la chat è protetta finché la domanda è nel campo | `crossThenEditLastMessage`, `editReturnsPhotosToo`, `inFlightUtilityChatProtectedFromCleanup`, i tre giochi |
| La temporanea lasciata con la domanda nel campo | `temporaryHeldQuestionEndsToo`, aggiunta dopo: prima nessuna prova la vedeva da sola |

**App vera**, R8 `45347653`, emulatore Android 17:

| Caso della verifica 8 | Esito |
| --- | --- |
| 4 · X, poi «Elimina» la chat, poi «Nuova chat» | 3/3: niente riga, conferma «Eliminare la conversazione?» |
| 5 · X, poi «Elimina tutto» | 3/3: cassetto vuoto |
| 6 · X in una chat nuova, poi un suggerimento, poi «Nuova chat» | 3/3: il suggerimento parte, la domanda resta nel campo e poi torna bolla nella chat nata col suggerimento |
| 7 · X, poi «Modifica», poi un'altra chat | 3/3: bolla subito, e ancora lì al ritorno |
| 4f · «Elimina» su una riga «Non inviata» | 3/3: menu con solo «Elimina», conferma «Eliminare la domanda?», le chat salvate restano |
| Rientri: icona, «Nuova chat», «Condividi», avviso di un'altra chat | 3/3 ciascuno |

Due «avviso» li ho rifatti: la lettura dello schermo arrivava a metà del cambio di pagina, e la bolla era già nella sua chat. La nota 4a
sull'emulatore non l'ho provata: lì le Opzioni sviluppatore sono spente e non le ho accese. `settings put global always_finish_activities`
non basta, l'Activity non si distruggeva. La copre `recreatedActivityHasItOnce`.

### Verifica

Lotto `pampai-6d-otto-finale` su `45347653`, 17 dicembre 2026, con `--rerun`. Dopo cambia solo questo documento.

| Modulo | XML | Prove | Fallite | Errori | Saltate |
| --- | ---: | ---: | ---: | ---: | ---: |
| core-assistant | 189 | 1.693 | 0 | 0 | 0 |
| feature-assistant | 119 | 949 | 0 | 0 | 0 |
| app | 25 | 191 | 0 | 0 | 0 |
| **Totale** | **333** | **2.833** | **0** | **0** | **0** |

Lint: 0 errori in `app`, i soliti 2 in `core-assistant` e 5 in `feature-assistant`. Guardia dex passata nelle due varianti. Schema Room,
manifest, permessi, `engine`, prompt e `strictToolExecution` non sono toccati.

| APK | Byte | SHA-256 |
| --- | ---: | --- |
| `app-debug-45347653.apk` | 193.079.311 | `9e2c6697f55aa2355b4923f854ef60d7810b00a895a6bda9df04f60335aec360` |
| `app-prova-45347653.apk` (R8) | 65.601.443 | `bcb81316a999db757cb7261448038f68e345bcf27f6aabf5c85e1ded30a83e98` |

### Restano

- Se Android distrugge l'Activity e la scheda poi si chiude dalle recenti, il testo del campo si perde come ogni bozza: la domanda però è
  rimasta bolla nella sua chat.

## La notifica della domanda non partita

`AssistantNotifications.showNotStarted`, chiamata quando Android non lascia partire il servizio.

- **La domanda resta come bolla** (a voce, o rimandata con «Riprova»): «È rimasta nella chat: tocca Riprova quando vuoi.». Il tocco apre
  quella chat, anche una nuova senza id: la chiave provvisoria la riconosce il runtime dello stesso processo, come per le altre notifiche.
  La notifica ha il segno della chat, quindi se ne va quando la chat si apre, quando «Riprova» la fa partire e quando la riga si elimina.
- **Pop-up, e domande che restano nel campo:** la frase di prima, e il tocco apre PampAI.
- Il runtime sa se la domanda è rimasta guardando le bolle e le domande riprese (`TurnQueue.stays`). Per «Riprova» la bolla torna al suo
  posto subito dopo il rifiuto, e in quel momento è fra le riprese.

In `src/main` +15 −9. Prove: `notStartedPointsToItsBubble` (testo, chat aperta dal tocco, via con la chat; senza bolla la frase di prima),
`refusedRetryKeepsTheBubble` (chat salvata e chat nuova), `retrySendsTheSameRequest` e `deletedRowTakesOneQuestion` (la notifica se ne va).
Sul codice di prima non compilano, perché il parametro della chat non c'era. Così ho tolto le righe nuove a due gruppi: cadono
`retrySendsTheSameRequest` e `refusedRetryKeepsTheBubble`, poi `deletedRowTakesOneQuestion` e `notStartedPointsToItsBubble`.

Lotto `pampai-6d-notifica-finale` su `357cd79b`, con `--rerun`: core-assistant 1.694, feature-assistant 949, app 191, in tutto **2.834 su
2.834**. Lint come prima (0 errori in `app`, i soliti 7 negli altri due), guardia dex passata.

| APK | Byte | SHA-256 |
| --- | ---: | --- |
| `app-debug-357cd79b.apk` | 193.079.907 | `377658c3431d61f6e70772a2b666e23135f5f94a5262bfe8043e6496cf9725ef` |
| `app-prova-357cd79b.apk` (R8) | 65.601.448 | `30771563c319708e7b5a041cc234304b674374bc63f742eae7d4b965145b4f52` |

La notifica a schermo non l'ho vista sull'emulatore: il rifiuto di Android lì non si ottiene a comando.

## Dopo la verifica 9

Rilievi 1 e 2 di `revisioni/F6d-verifica9-opus.md`, e la nota 3c. Le altre note restano come sono.

- **Pillole (rilievo 1).** «Cerca sul web» e «Pensa più a fondo» di una domanda ripresa con la X sono sue, come le foto.
  - Se la domanda è ancora intera nel campo e parte un'altra cosa (un suggerimento), questa parte senza le sue pillole e non le spegne.
  - Tornata bolla, per esempio prima di «Modifica», la domanda si porta via le sue pillole, ma **solo se è ancora intera nel campo**: la
    modifica parte senza. Una domanda ripresa e poi corretta a mano è una bozza come le altre (verifica 10, nota 1).
  - Le pillole accese a mano valgono come prima. Se però la domanda ripresa ha la stessa pillola, non si distingue chi l'ha accesa, e vale
    come sua.
- **Notifica (rilievo 2).** Ogni strada che toglie una bolla passa da `TurnQueue.unbubble`, che avvisa il runtime, e il runtime toglie la
  notifica di quella chat. Sono «Riprova», la X, «Elimina», la chat cancellata, la temporanea lasciata e la pulizia. Non vale con due bolle
  rifiutate nella stessa chat (la notifica è una per chat), né col segno provvisorio di una chat che poi prende il suo id (verifica 10).
  - Ne viene la nota 3g: «Elimina» non apre più la chat per finta, quindi il pallino di una risposta resta.
  - Il segno della notifica è quello della chat (nota 3h): togliendo una bolla se ne va anche l'avviso di una risposta della stessa chat.
    Succede solo con una chat di soli comandi, perché le altre si aprono per toccare la bolla.
- **Nota 3c.** Il testo ora dice «È rimasta nella chat: tocca Riprova quando vuoi. Se non la trovi, chiedimelo di nuovo.»: dopo la morte
  del processo la bolla non c'è più, e la frase lo ammette senza logica nuova.

In `src/main` +23 −16. In tutta la F6d, rispetto a `0b926d06`: +409 −302.

**Prove.** Le prove del critico sono in `BubbleEdgesTest`, 9 su 11:
- tolta `closedAppForgetsTemporaryBubble` (nota 3b), che resta com'è;
- tolta `popupRefusedState`, che chiede il contrario di quello che si è voluto.

Le altre quattro rosse sul codice di prima ora sono verdi: `suggestionLeavesPills`, `editAfterCrossLeavesPills`,
`temporaryLeftTakesNotificationToo`, `deleteUnsentKeepsUnreadReply`. Il gioco del critico, 550 semi, passa tutto; l'ho fatto girare una volta
senza tenerlo sul ramo. Ho tolto le protezioni a due gruppi, e le prove cadono:
- primo gruppo: le pillole del suggerimento e la notifica di `unbubble` (`suggestionLeavesPills`, `temporaryLeftTakesNotificationToo`,
  `retrySendsTheSameRequest`, `deletedRowTakesOneQuestion`);
- secondo gruppo: le pillole di `leaveField` (`editAfterCrossLeavesPills`, `suggestionLeavesPills`).

**Nota 3a, chiusa dopo** (`11f46e39`). La voce passa dalla stessa strada del suggerimento (`staying`, `trayWithout`). Se nel campo c'è una
domanda ripresa, la domanda a voce parte senza le sue foto, che restano nel vassoio. `voiceAfterCrossLeavesPhoto` cade sul codice di
prima e passa adesso.

Lotto `pampai-6d-nove-finale` su `4c275499`, con `--rerun`: core-assistant 1.694, feature-assistant 957, app 191, in tutto **2.842 su
2.842**. Lint come prima (0 errori in `app`, i soliti 7 negli altri due), guardia dex passata.

| APK | Byte | SHA-256 |
| --- | ---: | --- |
| `app-debug-4c275499.apk` | 193.082.363 | `718c41534e5c46e2680907c7d0637f70c76190a05843a46b9a5d6e456891f55e` |
| `app-prova-4c275499.apk` (R8) | 65.617.828 | `9d3ab488783aa9c3195a81eca75268cc52194d9a13dd8fe0cf2c699fa2813f14` |

Lotto `pampai-6d-voce-finale` su `11f46e39`, con `--rerun` dei moduli toccati: feature-assistant **958 su 958**, app **191 su 191**. Lint come
prima, guardia dex passata.

| APK | Byte | SHA-256 |
| --- | ---: | --- |
| `app-debug-11f46e39.apk` | 193.082.627 | `07e0166ed515a9cc629f4adbeed705780e2cc295719d445a119dac93b2bc5b47` |
| `app-prova-11f46e39.apk` (R8) | 65.617.819 | `96bd66ed4d18140d3a83f21c56091efef8326715608b6a3a5f04c6c97a1ecea6` |

## Verifica 10 e decisioni

`revisioni/F6d-verifica10-opus.md`: **SI UNISCE**, solo note (30 tentativi, 20 eseguiti; 550 + 600 semi casuali verdi). Decisioni
dell'orchestratore, 18/12:
- **Nota 1.** Una domanda ripresa con la X e poi corretta a mano è una bozza come le altre: foto e pillole vanno con la bozza, e «Modifica»
  di un altro messaggio la sostituisce come succede su `main` a ogni bozza. Salvare le bozze è un lavoro a parte, già proposto ad Alessio.
- **Note 2 e 3.** Restano come sono: chiedono due rifiuti di Android nella stessa chat, una chat di soli comandi o una gara di pochi
  istanti.

## Terzo collaudo del 18 dicembre e verifica del ritaglio

Il [verbale del Tab S9](revisioni/F6d-qa-tabs9-3.md) chiude il difetto di riapertura di ieri in debug e in prova R8.
Sul PC sono stati confrontati gli SHA-256 dei due APK di `11f46e39` e i 4.511 campioni di ciascuna traccia.
La quarta domanda cambia stato fra due fotogrammi consecutivi a 40,673267 e 40,704200 secondi. Il massimo intervallo
tra due fotogrammi della registrazione è 47,678 ms. Nei fotogrammi registrati il campo rimane visibile.

La scheda del permesso si riferisce all'ultima risposta. In presenza di domande non partite viene prima delle loro
bolle, come in `03-icona.png`. La riga delle chat salvate differisce dall'anteprima di una domanda priva di una chat
salvata. Gli snapshot incompleti non bastano a stabilire che cosa annunci TalkBack. Da verificare separatamente.

Il controllo del ritaglio `3cefa530..60e43b46` approva la gestione del file temporaneo e le correzioni di lint.
Prima dell'unione resta da verificare un'interazione della .6d con il vassoio. Dopo la X un ritaglio cambia oggetto,
ma l'esclusione per suggerimenti e voce si basa sugli oggetti della domanda ripresa. La prova sul tablet non include
questo caso.

## Riservatezza delle foto dopo la X · 18 dicembre 2026

Base `f3c440791556a227f15cc55e20ca2ed5a6c53155` su `f12/6d-piu-chat`, allineata con avanzamento lineare. Engine R38
`2f13ea06` in sola lettura.

### Riproduzione

`557ea464` aggiunge solo prove. Con la X il campo riprendeva una domanda non partita o in attesa. Il ritaglio
sostituiva la foto nel vassoio, mentre `TurnQueue.held` aveva ancora l'originale. Quindi `trayWithout` escludeva
l'oggetto sbagliato. La prova legge la richiesta che il servizio avrebbe preso dal runtime.

Sul codice della base sono cadute **10 prove su 34**. In `TakenBackTest` sono nove.

- Il ritaglio è partito con il suggerimento, con la voce, con «Modifica» di un altro messaggio e con un suggerimento
  dopo l'eliminazione della chat. Con due X, una dalla bolla e una dalla coda, al file libero si è aggiunto un ritaglio.
- Dopo due ritagli e il cambio di chat, e dopo la ricreazione dell'Activity, è tornata la foto sbagliata.
  «Riprova» ha inviato anche l'originale tolto volontariamente.
- Un ritaglio durante il controllo preliminare ha lasciato partire la richiesta con i byte precedenti.

La decima, `EmptyPageTest.matchingSuggestionLeavesCropAndPillsInField`, tocca il suggerimento sulla pagina Compose
con lo **stesso testo** della domanda ripresa. È partita la foto. Il solo confronto fra testi non distingue quel
tocco da Invio nel campo.

### Correzione

- `c4ae5dde`. Ritaglio e rimozione aggiornano la richiesta nel runtime sotto lo stesso lucchetto della X.
  Servono il gettone della domanda ancora nel campo e l'oggetto che occupava quel posto. Restano id, esito, ordine,
  altre foto e opzioni. File distinti con nome e byte uguali restano distinti. Il campo usa la richiesta aggiornata
  e salva solo i gettoni nel `SavedStateHandle`. Può togliere dal vassoio anche gli allegati che il runtime ha già
  dimenticato cancellando la chat. La rimozione volontaria sostituisce per le foto il comportamento della nota 3c
  della verifica 10. Per le pillole la decisione resta quella di prima.
- La pagina segnala al ViewModel il tocco su un suggerimento della pagina vuota, un seguito o la domanda sul luogo.
  Come la voce, questi invii lasciano nel campo foto e pillole della domanda ancora intera, anche a parità di testo.
  Prima di consegnare la richiesta al runtime si controlla che gli allegati preparati siano ancora nel vassoio.
- `802ee084`. Ho trovato un secondo passaggio da proteggere. Correggendo a mano la domanda, mandandola e
  riprendendola dopo un altro errore, la stessa foto era ancora associata al primo gettone. Un altro ritaglio
  partiva col suggerimento. Ora l'invio che usa la foto chiude il vecchio legame, anche per voce e modifica.
- `5a8a139fc7e837adc17f1766cf021dc4516ffd98`. Con il caricamento del modello sospeso, togliere la foto bloccava
  già l'invio finale, ma il motore riceveva ancora l'originale per il controllo preliminare. Ora la presenza nel
  vassoio si verifica anche prima di quel controllo, che può coinvolgere il supporto visivo.

**Resta la regola della verifica 10, nota 1.** Se la persona cambia il testo a mano e la domanda non è più intera,
la bozza usa le sue foto e pillole come prima. Anche il tocco su un suggerimento può quindi mandarle.
`manuallyChangedDraftKeepsCropAndPills` lo verifica. Se si cancella la chat, il campo scarta foto e pillole ancora
legate ai gettoni cancellati, anche dopo una correzione del testo. «Modifica» di un altro messaggio rimette in bolla
la domanda ancora intera con l'ultimo ritaglio. Il motore ricopia come prima gli allegati già salvati della modifica.

### Prove sulla VM

Ogni lotto ha usato `gradle-slots` nel worktree `/home/builder/pampai-f12-6d`, con `--rerun` per ciascun
task di test, `--continue --no-daemon --no-watch-fs --max-workers=2 -Ppampai.buildRoot=/home/builder/pampai-build/f6d`.
Righe finali `FINE` e conteggi dagli XML, con il prefisso comune `pampai-6d-riservatezza-`.

| Lotto | Codice | Esito | Durata |
| --- | --- | --- | ---: |
| `rosso` | `557ea464` | FAIL, 10 su 34 fallite | 418 s |
| `verde` | `c4ae5dde` | PASS, stesse 34 su 34 | 152 s |
| `secondax` | `c4ae5dde` con `cropAfterCorrectedResendBelongsToSecondCross` | FAIL, 1 su 1 fallita | 59 s |
| `confine` | `802ee084` | PASS, 231 su 231 | 242 s |
| `preflight` | `802ee084` con `removalBeforeModelLoadsSkipsPreflight` | FAIL, 1 su 1 fallita | 69 s |
| `finale` | `5a8a139f` | PASS, 232 su 232 | 178 s |

Gli 11 XML freschi dell'ultimo lotto contano **232 superate, 0 fallite, 0 errori, 0 saltate**. Tutti i posti sono
stati rilasciati. In `core-assistant` sono `ParallelRuntimeTest` (93, compreso il cambio di id con il ritaglio e
il rifiuto di modifiche tardive) e `StrictToolExecutionTest` (5). In `feature-assistant` sono `TakenBackTest` (26),
`BubbleEdgesTest` (9), `EmptyPageTest` (72), `WebPillVmTest` (8), `ChatTurnsTest` (4), `VoicePreparationTest` (3),
`FollowUpsUiTest` (7), `SendAdmissionTest` (1) e `TextAdmissionOwnershipTest` (4).
`git diff --check` pulito rispetto a `f3c44079`.

### Limiti

- Prove JVM e Robolectric con Room di prova, byte inventati, motore o provider finti e trascrizione simulata. Nessun dispositivo,
  servizio IA in rete, chiave o dato reale. La ricreazione riproduce il salvataggio, la chiusura del ViewModel e il ripristino
  nello stesso processo. Dopo la morte del processo le bolle in memoria restano perse come prima.
- Il controllo blocca l'uso dei vecchi byte prima di iniziare la preparazione e prima della consegna. Non può ritirare
  una richiesta già partita verso il supporto visivo. La modifica riguarda gli allegati del vassoio e lascia invariata
  la gestione del file temporaneo. Nessuna unione con `fix/prova-ritaglio`.
- Solo il gruppo mirato, come concordato. Lotto completo, lint, APK e controllo dex dopo l'unione. Nessun difetto
  dell'engine rilevato. Nessuna modifica a Room, permessi, prompt, piano o stato.

## Foto della X e letture del supporto visivo · 18 dicembre 2026

Worktree `/home/builder/pampai-f12-6d`, ramo `f12/6d-piu-chat`. Dopo il controllo degli esiti e il fetch ho
avanzato da `0c91fb04` in due passi lineari, prima a `353c25401b48468329eb9ebec623e727b25a3d9f` (sole prove),
poi a `a2ac0d2f95d0508592c07399ffab5e142a69fd38`. Engine R38 `2f13ea06` in sola lettura.

### La foto ripresa con la X aspetta Invio

La decisione di Alessio supera la nota 1 della verifica 10 per gli invii indipendenti. Anche quando si riscrive
il testo, la voce e i suggerimenti lasciano nella bozza gli allegati della X. Le due prove
`TakenBackTest.editedCropStaysWithDraftOn*` fallivano sulle foto partite con la voce (riga 428) e col suggerimento
(riga 405). A `a2ac0d2f` sono passate entrambe senza modifiche, comprese le verifiche di testo, pillole, ritaglio
e Invio.

`0db56b0f` copre anche «Annulla» quando il testo della modifica è quello del messaggio e il campo si svuota.

- Se la X riprende direttamente una modifica con lo stesso testo, la foto rimane protetta. Entrambe le prove
  passavano già.
- Se si corregge a mano una domanda ripresa, poi si apre «Modifica» su un altro messaggio e si annulla, il
  ritaglio rimaneva nel vassoio ma perdeva il gettone. Due prove rosse hanno trovato sia il ritaglio sia il file
  libero nell'invio indipendente.
- `0ef34bb9` conserva il gettone finché gli allegati della bozza corretta restano nel campo riscritto. Le domande
  ancora intere tornano in bolla come prima. In tutti e quattro i casi solo il file libero parte con la voce o il
  suggerimento. Invio a campo vuoto consegna l'ultimo ritaglio una volta sola.

### Supporto visivo durante la preparazione

`797bcbe3` aggiunge `VisualAdmissionTest`. Ogni caso crea una selezione con cache vuota e una chat in Room senza
foto nella cronologia. A e B sono byte diversi con lo stesso nome. Il ViewModel riceve il vassoio tramite
`DraftHandoff`. Il motore finto inoltra il controllo al runtime vero. Il provider finto registra le immagini
all'ingresso di ogni `complete` e, separatamente, al trasporto simulato. Una barriera trattiene la risposta su A
finché la prova ha compiuto l'azione. Si leggono anche la richiesta pronta per il servizio e la fila in attesa.

| Azione mentre A è in corso | Chiamate prima | Chiamate dopo | Consegna al servizio dopo | In attesa dopo |
| --- | --- | --- | --- | --- |
| Invio, tolgo B | A, B | A | nessuna | 0 |
| Invio, sostituisco B con B2 | A, B | A | nessuna | 0 |
| Modifica, sostituisco B con B2 | A, B | A | nessuna | 0 |
| Voce, tolgo B | A, B | A | nessuna, nessun ascolto | 0 |
| Cambio chat e torno, elimino la chat o fermo l'invio | A, B | A | nessuna | 0 |
| Spengo Aria | A, B | A | nessuna | 0 |
| Nessuna modifica | A, B | A, B | una con A e B | 0 |

Prima della correzione la fila era vuota anche nei casi difettosi. A parte l'invio senza modifiche, solo spegnendo
Aria si vedeva anche una consegna al servizio. Per gli altri casi la perdita di riservatezza avveniva prima.
Con la correzione, rimozione e sostituzione lasciano il testo e rispettivamente A oppure A e B2 nel campo, senza
riprovare da sole. «Modifica» conserva il riferimento al messaggio. A parità di bozza il nuovo controllo della richiesta
consegnata riusa la cache.

Due ulteriori sospensioni coprono i confini. Togliendo B durante la costruzione del secondo provider, solo A
raggiunge `complete`. Togliendo B fra l'ingresso in `complete` di A e il suo trasporto, il provider vede A ma al
trasporto non arriva nulla.

### Correzione e verifiche dei costi

- `6c3d50876851f01b44d19fdea3f5ff70cb7c4c58` limita il controllo alla coroutine della preparazione in
  `SendAdmission`. Il ViewModel verifica generazione, chat, consenso e vassoio acquisito. «Modifica» considera
  tutto il vassoio prima della deduplicazione con la storia. Anche la voce usa il controllo, prima di ascoltare.
  «Rigenera» verifica la sua generazione senza usare le foto del campo.
- `AssistantRuntime.preflight` e `preflightAssistantRequest` ricontrollano dopo le attese di avvio, bilancio e
  cronologia. La cache controlla ogni immagine sotto il mutex. `ModelSelection` verifica di nuovo dopo la lettura
  delle impostazioni e la costruzione del provider, e prima della chiamata. Rilegge l'abilitazione di Aria dalle
  stesse impostazioni usate per ciascuna descrizione. Restano modello esplicito, vincolo sui gratuiti, audit e
  conteggio. `ProviderTransportStart` di R38 verifica ogni tentativo prima di HTTP e conserva l'eventuale
  osservatore del chiamante. Una bozza cambiata fa rifiutare l'invio senza svuotare il campo. Le altre cancellazioni
  si propagano. La richiesta in coda non trattiene riferimenti al campo.
- `fb0a243c3887a7b0af4b18837baba426e1992f9d` prova l'attesa sulla cache occupata da un'altra chat. La prima
  lettura della bozza invalidata non parte. La chat concorrente finisce e la sua descrizione resta disponibile.
  La prova sul trasporto di R38 revoca la bozza subito dopo la prenotazione in Room, con tetto di una richiesta.
  Il server locale riceve zero chiamate e il registro segna `NOT_DISPATCHED`, zero richieste e zero token.
  Una preparazione valida usa il posto e chiama l'osservatore ereditato una sola volta. La successiva si ferma
  con `CAP_EXCEEDED`.

### Esiti sulla VM

Tutti i lotti sono passati da `gradle-slots` nel worktree sopra, prefisso `pampai-6d-visivo-`, con
`--rerun` per ogni task di test e `--continue --no-daemon --no-watch-fs --max-workers=2 -Ppampai.buildRoot=/home/builder/pampai-build/f6d`.
Durate dalle righe `FINE`, attesa esclusa.

| Lotto | Codice | Esito | Durata |
| --- | --- | --- | ---: |
| `x-rosso` | `353c2540` | FAIL, 2 su 2 fallite | 72 s |
| `x-verde` | `a2ac0d2f` | PASS, stesse 2 su 2 | 84 s |
| `annulla-rosso` | `a2ac0d2f` con le prove di `0db56b0f` | FAIL, 2 su 4 fallite | 80 s |
| `supporto-rosso` | prima versione del banco | FAIL, 11 su 11 per un errore del banco | 63 s |
| `supporto-rosso2` | prove di `797bcbe3` sulla produzione di `a2ac0d2f` | FAIL, 10 su 11 fallite, passa l'invio invariato | 64 s |
| `verde` | produzione di `6c3d5087` | PASS, 11 visive e 8 sulla X | 114 s |
| `confine` | `fb0a243c` | PASS, 312 su 312 | 144 s |

Nel primo `supporto-rosso` mancava la risposta simulata a `AiKeyStore.anyVerified`. Il runtime si fermava in
costruzione con `MockKException`, prima di ogni chiamata. Ho aggiunto lo stato finto del servizio e ripetuto
tutte le prove prima di cambiare la produzione.

I 19 XML freschi di `confine` contano **312 superate, 0 fallite, 0 errori, 0 saltate**.

- In `core-assistant` sono 156. `ParallelRuntimeTest` (93), `StrictToolExecutionTest` (5), `ModelSelectionTest`
  (11), `RuntimeBudgetIntegrationTest` (17), `FreeOnlyTest` (18), `DynamicImagePolicyTest` (1),
  `ImageProvenanceTest` (2) e `LockscreenPolicyTest` (9).
- In `feature-assistant` sono 156. `TakenBackTest` (32), `VisualAdmissionTest` (11), `BubbleEdgesTest` (9),
  `EmptyPageTest` (72), `WebPillVmTest` (8), `ChatTurnsTest` (4), `VoicePreparationTest` (3),
  `FollowUpsUiTest` (7), `SendAdmissionTest` (1), `TextAdmissionOwnershipTest` (4) e `SessionAdmissionTest` (5).

### Limiti e risorse

- La richiesta per A già partita non si può ritirare. Restano le consuete regole della cache in memoria e del
  cambio di chat. Nessun salvataggio nuovo delle bozze. I controlli della chat terminano prima che la richiesta
  passi al runtime per l'esecuzione. Il pop-up continua a usare la sua ammissione.
- Solo JVM e Robolectric con dati inventati, provider finti e server HTTP di prova su loopback per il bilancio.
  Nessun dispositivo, servizio IA in rete, dato o chiave reale. Tutti i posti Gradle rilasciati. Nessun difetto
  dell'engine rilevato. Nessuna modifica allo schema, al prompt, ai permessi, al piano o allo stato.
- `git diff --check` pulito da `0c91fb04`. Nessuna unione con `fix/prova-ritaglio`. Lotto completo, lint, APK e
  controllo dex restano per l'unione.

## Unione del 18 dicembre

Il controllo del ritaglio ha approvato la durata del file temporaneo. La [verifica 11](revisioni/F6d-verifica11-astra.md)
ha approvato la prima correzione della X e individuato il rischio di leggere una foto già rimossa.
La [verifica 12](revisioni/F6d-verifica12-astra.md) ha approvato anche la correzione del controllo visivo
e il comportamento della bozza corretto secondo la decisione di Alessio.

Sulla VM sono stati combinati `c0426cbf` e `60e43b46` nell'albero
`f7534de85e55389485a04b2084164f2acf8163e7`. In locale, `03adcb23` ha integrato la .6d
con i due verbali finali e `a9058c3a` ha integrato il ritaglio e le correzioni di lint.
Il confronto Git tra l'albero collaudato e il risultato locale mostra solo differenze in
`docs/piano-4.0`. L'engine è R38 `2f13ea06`.

| Modulo | XML nuovi | Prove riuscite | Errori lint | Avvisi lint |
|---|---:|---:|---:|---:|
| core-assistant | 189 | 1.697 | 0 | 46 |
| feature-assistant | 121 | 990 | 0 | 39 |
| app | 25 | 191 | 0 | 42 |
| Totale | 335 | 2.878 | 0 | 127 |

Nessun test saltato o fallito. Inclusi `TakenBackTest` (32), `VisualAdmissionTest` (11),
`CropOnlyTest` (4) e `StrictToolExecutionTest` (5). Entrambi i lotti Gradle hanno restituito
`FINE PASS`, in 1.041 e 661 secondi. Passati anche `lintVitalProva` e i controlli dex.
La variante debug pesa 193.547.424 byte e la prova R8 65.552.560. I massimi dei metodi
PampAI sono 11.529 e 6.332 unità su 20.000. Prove e registri della VM si trovano in
`/home/builder/pampai-build/f6d-integrazione-c0426cbf-60e43b46-0IUGQoqB/`.

Il [collaudo del tablet](revisioni/F6d-qa-tabs9-3.md) riguarda `11f46e39`.
Le modifiche successive alle foto sono state provate con dati simulati sulla VM.
Gli APK della VM hanno firma di sviluppo. Nessun aggiornamento dell'app personale in questo passaggio.
Una chiamata già partita per la prima foto non si può ritirare. Restano le tre note della verifica 12
su conteggio degli annullamenti locali, spegnimento tardivo di Aria e opzioni di una seconda X.
