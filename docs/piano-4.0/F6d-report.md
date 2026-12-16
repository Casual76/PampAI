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
