# F12.pampai.6d · Verifica 1 (Sonnet 5.5)

**Verdetto: NON SI UNISCE** (1 bloccante, 4 da correggere, 7 note).

Revisione indipendente, solo lettura, del commit `d763a1ef` (ramo `f12/6d-piu-chat`, base `253c097f`, `engine/` a `2f13ea06` mai toccato).
Ho letto: `brief-comune.md`, `F6d-brief.md`, `F6d-report.md`, l'intero `AssistantRuntime.kt`, `TurnQueue.kt`, `ReplyInbox.kt`, il servizio e le notifiche, `RuntimeBudgetCoordinator`, `BudgetLedger`, `SpendCapCoordinator`, `PermissionGate`, la parte toccata di `AssistantEngine.kt`, `ChatViewModel.kt`, `ChatRoute.kt`, `PampaiRoot.kt`, `MainActivity.kt`, il cassetto, il pop-up (`SessionController`, `PampaiSession`) e le prove nuove o cambiate. Non ho lanciato Gradle (vedi «Non verificato»).

Cosa tiene, in breve: schema Room e manifest invariati (`git diff --name-only` non li contiene); `PromptTokenBudgetTest` e `strictToolExecution` intatti (la prova `twoStreamsKeepSeparateCaches` lo controlla); le prenotazioni dei soldi sono davvero atomiche (`BudgetLedger.reserve` in una transazione Room, `SpendCapCoordinator.guardReserve` sotto `syncLock`) e le prove `parallelTurnsShareMoneyCap`, `twoChatsCompeteForTheLastRequest`, `paidBlockedInThreeParallelChats` usano Room vero e `Dispatchers.IO`, non serializzano per caso; lo stato dell'engine è indicizzato per conversazione (`memoryConversations`, `sessionMemories`, `afterTurnRuns`, `titles`, `turnContexts`); `git diff --check` è vuoto.

---

## Bloccanti

### B-1 · Un 429 in una chat fa fallire in volo le altre chat che usano lo stesso servizio
Il brief dice due volte che «un errore 429 o di rete in una chat non ferma le altre». Col codice com'è, la ferma.

- `RuntimeBudgetCoordinator.kt:367-380` (`afterAttempt`): a ogni 429 scrive un raffreddamento su `ledger.cooldown(quota(provider), …)`. La chiave è `"<SERVIZIO>/configured-account"` (`:390`): **una sola per servizio, per tutto il processo**, non per chat.
- `BudgetLedger.kt:48`: ogni `reserve` successivo con la stessa chiave risponde `deny("COOLDOWN")`, e `Adapter.beforeAttempt` (`RuntimeBudgetCoordinator.kt:335`) lo trasforma in `ProviderAdmissionDenied("COOLDOWN")`.
- `ProviderAdmissionDenied` estende `CancellationException` apposta per non fare failover (`engine/engine-ai/.../ProviderAttemptLifecycle.kt:57-59`), e l'orchestratore la rilancia (`AiOrchestrator.kt:1536`, `:1666`). Il motore la prende in `AssistantEngine.kt:1309-1318` e chiude il turno come `Failed(UNKNOWN)`: «Qualcosa è andato storto», senza ripiego.
- Prima della 6d i turni erano uno alla volta e un 429 fra turni diversi toccava al massimo l'invio successivo. Ora la chat B, a metà strada (secondo giro di strumenti, o un ripiego), fa un nuovo tentativo sullo stesso servizio mentre il raffreddamento della chat A è attivo, e muore.

Scenario concreto (il più probabile per Alessio: modelli gratuiti, stesso servizio per tutte le chat): tre chat insieme su Groq. La chat 1 prende un 429 con attesa di 30–60 s. Le chat 2 e 3 hanno ciascuna un giro di strumenti da fare: al tentativo successivo il registro nega per «COOLDOWN» e le due chat finiscono con l'errore generico, perdendo il lavoro dopo il primo giro. Il rapporto non nomina questo caso: dice solo che il raffreddamento «continua a valere per i successivi invii sullo stesso conto» (`F6d-report.md:48-49`), che riguarda gli invii nuovi, non i turni già avviati.

La prova che dovrebbe coprirlo non lo copre: `ParallelRuntimeTest.rateLimitStaysInItsOwnChat` (`:270-282`) pubblica a mano un `Failed` sul runtime con un motore finto e `budgets = mockk(relaxed = true)` (`:62`), quindi il registro non c'è. `SpendCapTest`, `BudgetLedgerTest` e `FreeOnlyTest` non provano il 429.

Correzione proposta (scegliere e dichiarare):
1. Prima di tutto una prova rossa sul registro vero: due esecuzioni concorrenti sullo stesso servizio, la prima registra un 429 (cooldown), la seconda ha ancora un tentativo da fare; deve ripiegare su un altro servizio o aspettare, non finire in `Failed(UNKNOWN)`.
2. In `Adapter.beforeAttempt`, se il diniego è `COOLDOWN` e c'è già un tentativo di questa stessa esecuzione, non lanciare `ProviderAdmissionDenied`: o l'esecuzione aspetta l'`eligibleAt` (con lo stato «aspetto il servizio», che il motore già ha: `WaitingRateLimit`), o l'engine trasforma il diniego in un fallimento `RATE_LIMITED` che passa dal failover. In alternativa, se si vuole tenere il raffreddamento per servizio, il motore deve saltare i servizi in raffreddamento *prima* di scegliere il tentativo. Se serve una modifica all'engine, è una richiesta P-xx, non una modifica qui.
3. Se invece si decide di accettare il comportamento, va scritto nel rapporto come limite noto e bisogna togliere la frase del brief sulle prove; ma è una scelta di Alessio, non del revisore.

Confidenza: ho letto tutto il percorso nel codice (registro → coordinatore → engine → orchestratore) ma **non l'ho eseguito**. Se un'esecuzione mostra che l'orchestratore salta i servizi in raffreddamento prima del tentativo (non l'ho trovato: `grep -i cooldown` in `engine-ai` e nel resto di `core-assistant` fuori da `durable/`, `RuntimeBudgetCoordinator` e `research/` non dà niente), B-1 scende a C.

---

## Da correggere

### C-1 · Chat vuote «fantasma» lasciate dalla creazione anticipata
`ChatViewModel.kt:1185-1205` (`submitPrepared`): con i tre posti pieni e una chat nuova, crea la riga Room *prima* di accodare, così la si trova nel cassetto. Ma se poi la persona toglie la domanda dalla coda (`unqueue`, `:1236`) o preme «Ferma» (`cancel`, `:1479`, che chiama `takeWaiting()` e rimette il testo nel campo), la riga resta: zero messaggi, titolo uguale alla domanda troncata.
- Non è nascosta: `UtilityChats.UTILITY_ONLY` (`UtilityChats.kt:85-93`) richiede almeno una risposta `DONE`, quindi `observeAll()` (`PampaiDatabase.kt:200`) la elenca. Compare nel cassetto, e compare nelle **recenti** della pagina vuota (la lista della stessa sottofase) con un titolo che porta il testo di una domanda mai inviata.
- Nessuna pulizia la tocca: `deleteTemporary` riguarda solo le temporanee, `deleteAbandonedUtilityChats` solo le chat utility. Vale anche se il processo muore mentre la domanda aspetta (in coda ma non nel disco).
- Correzione: dove la domanda esce dalla coda senza partire (`unqueue`, `cancel`/`takeWaiting`, il `finally` del servizio se `attach` fallisce) cancellare la riga se la creò `submitPrepared` e non ha messaggi; oppure far ignorare alle query e alle recenti le conversazioni senza messaggi. Prova: coda a tre posti, quarta chat nuova, «Ferma» → `conversations.observeConversations()` non contiene la riga.

### C-2 · Il servizio, cioè il pezzo che fa partire la quarta chat, non ha nessuna prova
`AssistantForegroundService.drain` (`:77-96`) è il punto in cui «finita una, parte la quarta» diventa vero: il contatore `workers`, la ripresa nel `finally`, `stopIfIdle`, il «Ferma tutto», `onTimeout`. Il rapporto (`F6d-report.md:41-42`) lo dichiara («alla fine di ciascuno raccoglie quelli appena promossi, anche se la UI è stata distrutta»), ma l'unico test che nomina la classe è `DataStartupWiringTest.kt:75`, che guarda solo che non apra il database. `ParallelRuntimeTest.next()` (`:77-83`) fa a mano `takePendingRequest` + `attach`: prova la coda, non il raccoglitore.
Se una promozione non viene raccolta, la quarta chat resta «In coda» per sempre senza errori. Correzione: una prova Robolectric con `Robolectric.buildService` e un motore finto che blocca tre lavori, ne accoda un quarto, ne sblocca uno e verifica che il quarto parta; lo stesso per `ACTION_STOP` e per `stopSelfResult` con un `startId` più recente.

### C-3 · La richiesta del permesso conta il tempo di attesa dentro i 45 secondi
`PermissionGate.kt:54-67`: `withTimeoutOrNull(timeoutMillis) { dialogs.withLock { … } }`. Il timeout comprende l'attesa del lucchetto. Con due chat che chiedono un permesso, la seconda ha già consumato il tempo che la persona passa sul primo dialogo: se ci mette 30 s, alla seconda ne restano 15 per vedere e rispondere al suo; se ce ne mette 45, la seconda risponde «permesso mancante» **senza che il dialogo sia mai comparso**. Correzione: far partire il timeout dentro il lucchetto (`dialogs.withLock { withTimeoutOrNull(timeoutMillis) { … } }`) e tenere un tetto separato, più largo, per l'attesa in fila. La prova `twoPermissionsWaitForOwnResult` (`ParallelRuntimeTest.kt:111-125`) usa 3 s e risolve subito, quindi non lo vede.

### C-4 · Un turno che fallisce in secondo piano non lascia nessun segno finché l'app è davanti
`AssistantRuntime.notifyResult` (`:539-545`): pallino e avviso solo con `result.answer != null`; con un fallimento (429, rete) in una chat che non è quella aperta e l'app in primo piano, `return !appInForeground` dà falso: niente pallino, niente avviso, niente notifica. La persona scopre l'errore solo riaprendo la chat. Il brief chiede il pallino per «una chat che ha finito di rispondere»; un turno finito male è finito. Con tre chat insieme e il B-1 sopra, il caso diventa frequente. Correzione: pallino anche per `Failed` (non per `Cancelled`), con avviso «Aria non è riuscita a rispondere in «titolo»» o lo stesso avviso unico; oppure scegliere di no e scriverlo nel rapporto. È una decisione di prodotto, non un bug certo: la segno C perché il rapporto non la nomina.

---

## Note

- **N-1 · `EntryHolderViewModel.created` (`MainActivity.kt:347-353`) apre la chat nuova anche quando l'Activity è stata ricreata dal sistema col processo vivo** (memoria scarsa, «non conservare le attività»): il ViewModel è nuovo e `created` torna falso, anche se il compito era vivo e il servizio sta rispondendo. Il brief dice «compito vivo → la chat di prima». `MainEntryTest.newTaskAndLiveTask` prova la rotazione (stesso ViewModel) e il processo nuovo, non questo caso. Se si vuole, distinguere con `savedInstanceState != null && runtime.activeConversationId != null`. Impatto basso.
- **N-2 · Il rapporto di `ChatViewModel.openLast()` cambia da «la prima della lista» (fissate prime) a `conversations.latest()`** (`ChatViewModel.kt:1832-1834`, `ConversationsRepository.kt:527`). Se `latest()` è per data è coerente con «Riprendi l'ultima chat», ma la scorciatoia «Ultima» cambia comportamento per chi ha chat fissate, e il rapporto non lo dice.
- **N-3 · Codice morto lasciato dalla sottofase**: `AssistantNotifications.statusLine` (`:138`) e `failureText` (`:155`) non hanno più chiamanti (il testo di avanzamento ora è solo il conteggio); `HistoryViewModel.busy` (`HistoryViewModel.kt:63`) è riscritta su `runningCount` ma nessuno la legge; `recentChats(…, locked)` (`ChatViewModel.kt:95`) ha un parametro `locked` che l'app non usa mai (la UI nasconde l'elenco da sé con `rememberLocked`): la regola è in due posti e solo uno è quello vero. Inoltre il commento KDoc di `PluginOption` (`:93`) ora precede `recentChats`, non la sua classe.
- **N-4 · `ChatRoute.kt:763-767`**: il testo di attesa «Aria inizierà appena finirà di rispondere in una delle altre chat.» compare anche quando l'attesa è per il posto del pop-up/voce (le domande a voce dell'app usano il posto riservato) e non per «le altre chat». Nessun `Modifier` di padding né semantica di regione viva: su TalkBack la riga non viene annunciata. Verificare l'allineamento col fumetto «In coda» sul dispositivo.
- **N-5 · `UnreadDot` (`AriaDrawer.kt:655-659`)** usa una misura scritta a mano (9 dp) e `CircleShape`; i colori sono del tema (bene). Non so se `FluidSidebarRow` unisce le semantiche dei figli: se non le unisce, TalkBack legge «Nuova risposta» come nodo a parte invece di aggiungerlo al titolo della riga. Da vedere con TalkBack acceso.
- **N-6 · Titolo automatico da bloccato**: `AssistantEngine.kt:1277` aggiunge `!locked` alla condizione del titolo. È una scelta prudente (nessuna richiesta di titolo con domanda e risposta sbloccate), ma cambia il «lo schermo bloccato come oggi» del brief: una chat nata dal pop-up sul blocco resta col titolo troncato per sempre. Va dichiarato nel rapporto come scostamento, non nelle «prove».
- **N-7 · La coda in attesa vive solo in memoria**: se il processo muore con una domanda in attesa del posto, il testo è perso (è già uscito dal campo). Prima della 6d la coda stava nel ViewModel e si perdeva allo stesso modo, quindi non è una regressione, ma ora la riga Room anticipata (C-1) resta senza domanda.

---

## Cose controllate e a posto (per non rifarle)

- **Posti**: `TurnQueue.promote` tiene il FIFO fra i capifila ammissibili, una sola domanda per conversazione, posto riservato condiviso da pop-up e voce; `stop` non libera il posto finché il lavoro non chiude (`finish` via `detach`), salvo quando il lavoro non è ancora stato agganciato. `bind` sposta anche le domande in attesa sulla chiave nuova. Il runtime protegge tutto sotto `lock`. Non ho trovato inversioni di lucchetto (runtime → `ReplyInbox`, mai al contrario).
- **Soldi**: tetto giornaliero, tetto in denaro, ultimo posto: una sola prenotazione vince (transazione Room + `syncLock`); «Solo modelli gratuiti» è controllato a ogni tentativo e due volte (prima e dopo la prenotazione); nessun contatore parallelo. I rilasci a zero in `NonCancellable` coprono la cancellazione fra commit e ritorno.
- **Cache e titolo**: `closeSession` ora toglie anche la copia in memoria sotto `@Synchronized`, `keepCached` e la pubblicazione in `finishTurn` controllano la generazione sotto lo stesso lucchetto; il titolo ha un solo lavoro per conversazione (`titles.putIfAbsent`). `copyConversation` lavora su una copia, quindi due chat non si mescolano; la prova `twoStreamsKeepSeparateCaches` costringe i due flussi a sovrapporsi.
- **Conferme**: un cancello per turno di testo (`TurnGate`), id univoci di processo, cancello comune solo per la voce; `VoiceConfirmation` ascolta il cancello comune, che ora non riceve conferme di testo.
- **Cancellazione di una chat che risponde**: `cancelBeforeDelete` annulla, aspetta la chiusura su disco, poi dimentica; le domande in attesa di quella chat vengono tolte da `TurnQueue.stop`.
- **Avvio**: `entryOf` e `created` separano processo nuovo, rotazione e notifiche; `PampaiRoot` usa `fromNotice` senza toccare la coda degli ingressi; le recenti: 5, fissate prima, niente temporanee né utility (la query `observeAll` le esclude), niente col blocco (`rememberLocked`, `EmptyPageTest.lockedEntryHidesTitles`).
- **Avviso**: `ReplyInbox` unisce le risposte entro 400 ms, `open` toglie dalla finestra una chat riaperta; con più chat esce un solo avviso plurale («Aria ha risposto in N chat», «Tutte le chat»); la notifica di avanzamento dice solo il numero (`progress(count)`); la notifica di sistema fuori dall'app resta quella di oggi, una per chat (tag `chat-<id>`).
- **Schema, permessi, prompt**: invariati.

---

## Non verificato

- **Nessuna esecuzione**: non ho lanciato Gradle né le 2.530 prove (revisione di sola lettura, e le build stanno nella coda). La tabella di `F6d-report.md:126-131` è un'affermazione del rapporto, non mia. In particolare non ho riprodotto B-1: l'ho trovato leggendo il percorso.
- **Interfaccia**: aspetto delle recenti e del pallino, tablet nella larghezza di lettura (`fluidReadingWidth(PampaiReadingWidth)` è sul contenitore della lista, `ChatRoute.kt:653`, ma non ho visto la pagina), TalkBack, scorrimento della pagina vuota con `hasRecent` (il saluto non ha più lo spazio che lo centra), rotazione.
- **Android vero**: compito rimosso con servizio vivo, `startForeground` quando `runningCount == 0` (percorso identico a prima, ma ora più raggiungibile con le promozioni), notifiche nel pannello, comportamento di `ForegroundServiceDidNotStartInTimeException` sul secondo `startForegroundService` in corsa.
- **Engine**: ho letto solo `ProviderAttemptLifecycle.kt` e i punti di cattura di `AiOrchestrator.kt` per B-1, non l'intero orchestratore né `FailoverPolicy`.
- **Altre superfici che usano il cancello di processo** (`AssistToolContexts`, `PampaiToolContext`): ho visto che ripiegano sul cancello comune fuori da un turno, non ho provato se qualche percorso lo usa ancora da una coroutine che non eredita `TurnGate` (`runtime.scope.launch` non lo eredita).
