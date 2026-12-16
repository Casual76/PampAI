# F12.pampai.6d · Più chat insieme e avvio sulle recenti

Ramo `f12/6d-piu-chat`, base `253c097`, sottomodulo `engine` fermo a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`.
Nessun nuovo permesso. Schema Room v16 invariato. Nessuna modifica al prompt, ad `AiAssistHost` o ai suoi limiti.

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
recenti e il suggerimento di ripresa si nascondono sul blocco schermo e nelle temporanee.

## Turni, coda e servizio

- `TurnQueue` riserva fino a tre posti per i testi dell'app e uno condiviso dal pop-up e dalla voce. Una sola
  domanda per conversazione anche fra superfici diverse. FIFO fra le prime domande ammissibili. Una seconda
  domanda nella stessa chat non blocca un'altra chat libera. Il servizio raccoglie i lavori ammessi e alla
  fine di ciascuno raccoglie quelli appena promossi, anche se la UI è stata distrutta.
- Il runtime protegge con lo stesso lock l'ammissione, il proprietario del turno, la coda e il passaggio dalla
  chiave provvisoria all'id Room. Se manca un posto una chat nuova riceve un id prima dell'attesa per poterla
  ritrovare nel cassetto. Il cambio di pagina non sposta la coda nella nuova bozza. La X usa l'id dell'invio,
  anche per due testi uguali. Ferma nella chat restituisce i testi ancora in coda al campo e annulla il lavoro
  di quella chat. Il posto di un lavoro fermato rimane occupato fino alla chiusura del turno su disco.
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

- N-3 Opus e N-7 Sonnet. La coda resta in memoria. Se si cambia pagina, una chat nuova in attesa sarà nel cassetto
  dal primo turno salvato. La morte del processo perde il testo in attesa. Se il secondo controllo delle immagini
  fallisce prima del turno, il testo e gli allegati non vengono ripristinati automaticamente nel campo.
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
