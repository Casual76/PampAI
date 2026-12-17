# F12.pampai.6d · Verifica 1 (Opus, revisore indipendente)

Ramo `f12/6d-piu-chat`, commit `d763a1ef`, base `253c097f`, engine `2f13ea06` (fermo). Sola lettura: niente Gradle, niente
dispositivi, niente commit. Letti il brief comune, `F6d-brief.md`, `F6d-report.md` e tutto il diff (50 file), con i pezzi
non toccati ma coinvolti dalla concorrenza (`RuntimeBudgetCoordinator`, `BudgetLedger`, `SpendCapCoordinator`,
`AiConfirmationGate` dell'engine, `UtilityChats`, `AssistantNotifications`).

## Verdetto: **NON SI UNISCE**

Il grosso regge: la coda (`TurnQueue`) è corretta e tutta sotto un lucchetto solo, i cancelli delle conferme per turno
sono una buona soluzione, la cache in memoria è protetta dalla generazione anche negli errori, il servizio unico gestisce
bene i lavori figli e la chiusura con l'ultimo startId, le riserve di budget erano già transazionali e ora sono provate
con vera concorrenza (`Dispatchers.IO`, barriere). Ma un requisito esplicito del brief, «un 429 in una chat non ferma le
altre», non è soddisfatto, e la prova che dovrebbe coprirlo passa per costruzione (B-1). Due difetti da correggere
(C-1 chat vuote che restano in cronologia, C-2 pallino fuori dal design system) e qualche nota.

## Bloccanti

### B-1 · Un 429 in una chat ferma le altre al giro dopo, con un errore generico
- **Dove**: `core-assistant/.../runtime/RuntimeBudgetCoordinator.kt:367-380` (`afterAttempt` scrive un raffreddamento
  sulla chiave del conto, `quota(provider)` = `"<PROVIDER>/configured-account"`, riga 390); `durable/BudgetLedger.kt:48`
  (`reserve` nega con `COOLDOWN` qualunque esecuzione su quella chiave); `RuntimeBudgetCoordinator.kt:335`
  (`throw ProviderAdmissionDenied(result.reason)`); `ProviderAdmissionDenied` estende `CancellationException`
  (`engine-ai/.../provider/ProviderAttemptLifecycle.kt:59`) e quindi **non** fa failover; `runtime/AssistantEngine.kt:1309-1317`
  lo chiude come `Failed(..., FailureKind.UNKNOWN, ...)`.
- **Scenario**: tre chat lavorano su Groq. La chat A riceve un 429. `afterAttempt` mette in raffreddamento
  `GROQ/configured-account` per il tempo indicato o, se ignoto, 30–60 s. La chat B, che sta usando uno strumento,
  prepara il secondo giro: `beforeAttempt` → `reserve` → `COOLDOWN` → `ProviderAdmissionDenied`. B finisce con «Aria si è
  fermata», tipo `UNKNOWN`: niente `RATE_LIMITED`, niente attesa con il conto, niente passaggio a un altro servizio, niente
  riprovo automatico. Stessa sorte per C. Prima della .6d succedeva solo alla domanda *successiva*; ora interrompe le
  risposte in corso nelle altre chat. È proprio quello che il brief esclude («Un errore 429 o di rete in una chat non
  ferma le altre»).
- **La prova**: `ParallelRuntimeTest.rateLimitStaysInItsOwnChat` (riga 270) pubblica a mano un `Failed(RATE_LIMITED)`
  sul runtime con un `budgets` finto (`mockk(relaxed = true)`, riga 62) e controlla che il `Job` di B resti attivo. Non
  passa né dal registro né dall'orchestratore: risulta verde qualunque cosa faccia il raffreddamento. Il report
  (sezione «Turni, coda e servizio») dice che il raffreddamento «continua a valere per i successivi invii sullo stesso
  conto», ma non dice che chiude come errore generico i turni già partiti nelle altre chat.
- **Correzione proposta**: il raffreddamento va tenuto, perché il limite del conto è comune. Nei turni in primo piano
  la negazione `COOLDOWN` però non va lanciata come `ProviderAdmissionDenied`. Va trasformata nell'errore di quota
  dell'engine (`AiError.RateLimited` con `retryAfterSec = eligibleAt - now`, letto da `ledger.quotaEligibility`), così
  l'orchestratore fa quello che fa con un 429 vero: attende o passa a un altro servizio, e la chat mostra «limite» col
  conto, non un errore generico. In alternativa l'engine potrebbe ignorare il raffreddamento per i turni già partiti,
  ma questa via è più debole. Servono due prove vere. Nella prima due `execute` concorrenti passano dallo stesso
  `RuntimeBudgetCoordinator` con un registro Room in memoria e una rete finta: A riceve 429, B fa un secondo giro e
  non deve finire `UNKNOWN`. La seconda controlla che B passi a un altro servizio se il failover è acceso.

## Da correggere

### C-1 · La chat nuova creata per l'attesa resta vuota in cronologia e fra le recenti
- **Dove**: `feature-assistant/.../chat/ChatViewModel.kt:1185-1204` (`submitPrepared` crea la riga in Room quando i tre
  posti sono pieni); `ChatViewModel.kt:1236` (`unqueue`) e `:1479` (`cancel` → `runtime.takeWaiting()`); `UtilityChats.kt:85-87`
  (una chat senza risposta `DONE` non è «solo comandi», quindi `observeAll` la elenca).
- **Scenario**: tre chat stanno rispondendo. L'utente apre una chat nuova e manda «Spiegami le maree». `submitPrepared`
  crea la conversazione n. 42, intitolata come la domanda, e la mette in attesa. Poi l'utente tocca la X della domanda in
  coda, oppure «Ferma»: il testo torna nel campo ma la riga 42 resta. Lo stesso succede se il processo muore mentre la
  domanda aspetta, perché la coda è solo in memoria. Il risultato è una chat «Spiegami le maree» senza messaggi nel
  cassetto, nelle recenti della pagina vuota, in «Riprendi l'ultima chat» (`lastChatId`) e nella ricerca. Al riavvio
  nessuno la pulisce: `failStale` non tocca le conversazioni senza messaggi e `deleteAbandonedUtilityChats` non la vede.
- **Correzione proposta**: quando l'attesa di una chat creata così finisce senza che il turno parta (X, «Ferma»,
  `cancelBeforeDelete`, cambio di pagina), cancellare la riga se non ha messaggi. All'avvio, accanto a `failStale`,
  togliere le conversazioni non fissate, non temporanee e senza messaggi. Va bene anche escluderle da
  `observeAll`/`latest`, ma allora vanno comunque pulite. Serve una prova: posti pieni, chat nuova in attesa, X →
  nessuna riga nuova in `observeConversations()`.

### C-2 · Il pallino è disegnato a mano: l'engine ha `FluidBadge`
- **Dove**: `feature-assistant/.../history/AriaDrawer.kt:656-660` (`UnreadDot`: `Box(size(9.dp).background(MaterialTheme.colorScheme.primary, CircleShape))`
  con la semantica aggiunta a mano).
- **Problema**: `engine-ui/.../fluid/FluidBadge.kt:147` è proprio «il segno piccolo di "c'è qualcosa"». Senza numero è un
  pallino, prende l'accento del tema e ha già `contentDescription`. La regola del brief è «Design system Fluid, niente
  colori o raggi scritti a mano». Qui misura, forma e colore sono scelti dall'app, e il pallino non segue il vetro né le
  future modifiche del badge dell'engine.
- **Correzione proposta**: `FluidBadge(count = null, contentDescription = "Nuova risposta")` nelle tre righe (cassetto,
  risultati della ricerca, tessere del telefono) e nelle recenti. Le prove sull'etichetta «Nuova risposta» restano
  valide.

## Note

- **N-1 · Avviso perso uscendo entro 400 ms.** `ReplyInbox.complete` (`runtime/ReplyInbox.kt:26-43`) con l'app davanti torna
  `false`, quindi niente notifica di sistema, e rimanda l'avviso di 400 ms. Se nel frattempo si va alla home, il
  raccoglitore di `PampaiRoot.kt:227` (`repeatOnLifecycle(STARTED)`) è fermo e `tryEmit` su un `SharedFlow` senza
  iscritti perde l'evento: resta solo il pallino. Si può ricontrollare `appInForeground` allo scadere della finestra e,
  se l'app non è più davanti, passare alla notifica di sistema.
- **N-2 · Un solo posto per pop-up e voce dell'app.** `TurnQueue.Turn.reserved` (`TurnQueue.kt:18`) vale anche per una
  domanda **a voce nella chat dell'app**. Mentre Aria risponde a quella domanda, `sessionBusy` è vero e il pop-up rifiuta
  testo e voce (`AssistantRuntime.kt:347-349`, `SessionController.startVoice`/`submitIfCurrent(replaceBusy = false)`). Al
  contrario, con una risposta del pop-up in corso `startListening` nell'app esce senza dire niente (`AssistantRuntime.kt:609`).
  È coerente con un cancello vocale unico, ma il brief dice «il pop-up e la voce non restano mai bloccati dalle chat»:
  va almeno annotato. Un'altra strada: dopo la trascrizione la domanda a voce dell'app occupa un posto di chat, e il
  posto riservato resta solo per l'ascolto e per il pop-up.
- **N-3 · Ripetizione del preflight solo nel motore.** Con `QueuedSendAdmission` tolta, un preflight che fallisce
  quando la domanda in coda parte (`AssistantEngine.kt:605`, prima di `createConversation`/`startTurn`) chiude il turno
  `UNKNOWN` senza salvare la domanda né rimetterla nel campo, mentre il testo dice «La bozza è conservata». La cache delle
  interpretazioni delle immagini (`ModelSelection.interpretImages` → `imageCache`) rende il caso raro, ma con più chat
  che consumano il tetto durante l'attesa diventa possibile. Basta rimettere testo e allegati nel campo della chat se il
  fallimento arriva prima di `startTurn`, oppure annotare il limite nel report.
- **N-4 · `startForeground` saltato con `count == 0`** (`AssistantForegroundService.kt:68-72`). Se il turno viene fermato
  fra `startForegroundService` e `onStartCommand`, il servizio si ferma senza essere mai passato in primo piano. Su alcune
  versioni di Android questo provoca il crash «did not then call startForeground». Il rischio c'era già nella base
  (`takePendingRequest() == null` → `stopSelf`), ma ora il caso ha più strade (X, «Ferma», `cancelAll`). È più robusto
  chiamare sempre `startForeground` (con `progress(max(count, 1))`) per gli intent diversi da STOP e poi fermarsi. Da
  verificare sul dispositivo.
- **N-5 · Posto perso se il lavoro non arriva ad `attach`.** `drain` segna il turno come `taken` (`TurnQueue.take`). Se
  `lazyEngine.get()` o `withTurn` lanciano prima di `execute` → `attach`, il turno resta in `running` con `job == null`.
  Nessuno lo chiude, il posto è perso fino alla morte del processo e la notifica di avanzamento non sparisce più. È
  improbabile, ma una chiamata `runtime.detach`/`finish` per token nel `finally` del lavoro del servizio costa poco.
- **N-6 · Avvio del servizio sotto il lucchetto.** `submitIfCurrent` (`AssistantRuntime.kt:355-361`) chiama `enqueue`
  dentro `synchronized(lock)`, e quindi `ContextCompat.startForegroundService` (una chiamata binder),
  `notifications.showNotStarted` e `speaker.stop()` tengono il lucchetto del runtime. Il filo principale ne ha bisogno per
  `refresh`, per i getter e per `takePendingRequest`. Non ho trovato blocchi reciproci, ma conviene spostare l'avvio fuori
  dal `synchronized` esterno, come fa già `submit`.
- **N-7 · Errori senza traccia.** `AssistantEngine.launchTitle` (`catch (_: Exception) {}`) e `PampaiRoot.kt` (`answeredChats`
  → `emptyList()`) ingoiano l'errore senza scrivere nel registro. Il titolo è facoltativo, ma un `Log.w` senza testo
  della chat aiuterebbe la diagnosi. Prima della .6d un errore inatteso del titolo finiva su `runtime.scope`, senza
  gestore: ora il comportamento è migliore, va solo tracciato.
- **N-8 · Codice morto.** `PampaiConfirmationGate.cancel()` (riga 45) non ha più chiamanti: prima lo usava
  `AssistantRuntime.cancel`. Il parametro `locked` di `recentChats` vale sempre `false` in produzione
  (`ChatViewModel.kt:324`) e il blocco è gestito dalla UI con `rememberLocked`: va tolto il parametro, oppure usato.
- **N-9 · Riga d'attesa.** «Aria inizierà appena finirà di rispondere in una delle altre chat.» (`ChatRoute.kt:762-767`)
  compare anche quando la domanda aspetta il pop-up che risponde **nella stessa** conversazione. Il caso è raro e il
  testo resta comprensibile. Il `Text` Material con la tipografia del tema è in linea col resto della pagina.
- **N-10 · Recenti e TalkBack.** Nelle `RecentChats` l'icona della puntina è l'unico segno di «fissata». Se
  `FluidSidebarRow` la tratta come decorativa, TalkBack non dice «Fissata»: il cassetto lo scrive, qui manca. La data è
  `DateFormat.SHORT` («16/12/26»): va confrontata con quella del cassetto. Da verificare sul dispositivo.
- **N-11 · Prove del servizio.** Nessuna prova copre `AssistantForegroundService.drain`: più lavori, promozione alla
  fine di un lavoro, `stopSelfResult` con un avvio in arrivo, `ACTION_STOP`. Le prove del runtime sono sincrone sulla
  coda, quindi buone per l'ordine ma non per i fili. Quelle di budget, gratuiti e cache sono invece concorrenti davvero
  (`Dispatchers.IO`, `CompletableDeferred` come barriera): bene.

## Cosa ho controllato e regge
- **Coda.** Tre posti, FIFO fra le teste ammissibili, una domanda per conversazione anche fra superfici diverse,
  passaggio dalla chiave negativa all'id Room con la coda che segue (`TurnQueue.bind`), posto occupato fino alla
  chiusura su disco di un turno fermato. «Ferma» ferma solo la sua chat e rimette la coda nel campo. `cancelBeforeDelete`
  aspetta la chiusura non cancellabile prima di cancellare.
- **Conferme.** Ogni turno di testo ha il suo `AiConfirmationGate` nel contesto della coroutine. Gli id esposti alla UI
  sono di processo e non possono confermare il turno di un altro. Il cancello condiviso resta solo per la voce (un posto
  solo) e `VoiceConfirmation` non legge più `lastMode`. I permessi Android passano da un dialogo per volta con `Mutex`
  e `compareAndSet`.
- **Cache e memoria.** `closeSession`, `keepCached` e la scrittura dopo il turno sono sincronizzati sull'engine e
  controllano la generazione. I comandi rapidi usano `replace(k, old, new)`. `turnContextsByChat` è indicizzato per chat
  e la lettura viene azzerata al cambio di chat.
- **Soldi.** `BudgetLedger.reserve` è in `withTransaction` e `SpendCapCoordinator.guardReserve` è serializzato da un
  `Mutex`, quindi niente doppio conteggio. `FreeOnlyGuard` è in `beforeAttempt` (prima e dopo la riserva). Le prove
  `parallelTurnsShareMoneyCap`, `twoChatsCompeteForTheLastRequest` e `paidBlockedInThreeParallelChats` sono concorrenti
  davvero.
- **Titolo.** Uno per conversazione (`titles.putIfAbsent`), annullato in `forget`, niente titolo per le domande fatte
  da bloccato.
- **Avvio.** `EntryHolderViewModel.created` funziona per processo nuovo e compito tolto dai recenti, la rotazione è
  conservata, `onNewIntent` non ripassa da lì, `singleTask` è confermato nel manifest. Gli intent espliciti hanno la
  precedenza. Le recenti: al più 5, prima le fissate, niente temporanee né chat di soli comandi (`observeAll`), nascoste
  da bloccato.
- **Notifica e avviso.** La notifica del servizio dice solo «Aria» e il numero di chat. Gli avvisi dentro l'app hanno
  il titolo della chat e mai la risposta, e non compaiono da bloccato. Fuori dall'app la notifica di sempre, con un tag
  per chat.
- **Regole.** Schema Room, manifest, `PampaiDatabase.kt`, `PromptTokenBudgetTest` ed `engine/` invariati.
  `strictToolExecution = true` nei tre punti. `git diff --check` pulito. `AiAssistHost`/`assist/` non toccati.
- **Prove cambiate.** Le modifiche a `SessionDictationRuntimeTest` (lettura di `sessionState`, attesa di Idle dopo il
  richiamo), `ReplyHapticsTest` e `MemoryFixUiTest` (promozione simulata dal runtime finto) sono coerenti col nuovo
  confine. Non nascondono difetti, salvo il limite di N-3.

## Cosa non ho potuto verificare
- Non ho lanciato build né prove (il compito era in sola lettura): mi baso sulle 2.530 prove verdi del report, senza
  ripeterle.
- Nessun dispositivo: aspetto del pallino e delle recenti su telefono e tablet, lettura TalkBack, notifica del servizio e
  notifiche per chat nel pannello di Android, il caso di N-4, la rimozione del compito col servizio vivo.
- Il comportamento reale dell'orchestratore con il raffreddamento a metà turno (B-1) l'ho ricostruito leggendo il codice
  di `RuntimeBudgetCoordinator`, `BudgetLedger` e del ramo d'errore dell'engine, senza una prova che lo esegua.
