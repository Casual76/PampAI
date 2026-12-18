# F12.pampai.6d · Verifica 2 (Sonnet 5.5)

**Verdetto: NON SI UNISCE.** Le correzioni del giro 1 sono vere nel codice. Quella delle chat vuote (C-1) porta però un
difetto nuovo e serio: la quarta chat nuova in attesa non è più raggiungibile (G2-1).

Ramo `f12/6d-piu-chat`, commit `fe82200b`, `engine/` a `2f13ea06`. Sola lettura: niente Gradle, niente dispositivi,
niente commit. **Tutto quello che segue è letto nel codice e nelle prove, niente è stato eseguito da me.** Le 2.604 prove
verdi e le controprove («rosso senza la correzione») sono quelle del report.

## Rilievi del giro 1

| Rilievo | Esito | Dove, nel codice |
| --- | --- | --- |
| B-1 (Opus e Sonnet): un 429 ferma le altre chat | **Chiuso** per risposta, router e riassunto. Resta un caso stretto: G2-2 | `BudgetLedger.kt:48-51`, `RuntimeBudgetCoordinator.kt:337-346`, `DispatchAudit.kt:82-89`. `WebTools.kt` ripiega già sul motore pubblico |
| C-1 (Opus e Sonnet): chat vuote in cronologia | **Chiuso**, ma porta G2-1 | `PampaiDatabase.kt:191-195`, `ConversationsRepository.kt:866-873`, `ChatViewModel.kt:1185` |
| C-2 Opus, N-5 Sonnet: pallino a mano | **Chiuso** | `AriaDrawer.kt`, `UnreadDot` usa `FluidBadge` |
| C-2 Sonnet, N-11 Opus: servizio senza prove | **Chiuso** | `ParallelRuntimeTest`, col servizio vero. Il motore è un doppio, che aggancia e rilascia i lavori come il vero |
| C-3 Sonnet: 45 s consumati in fila | **Chiuso** | `PermissionGate.kt:56-68`, `MainActivity.kt:102` |
| C-4 Sonnet: errore in secondo piano senza segno | **Chiuso** | `AssistantRuntime.kt:575-590`, `ChatRoute.kt`, `replyNotice` |
| N-1 Opus: avviso perso entro 400 ms | **Chiuso** | `ReplyInbox.kt:44-60`, canale al posto del flusso che perdeva l'evento |
| N-2 Opus: un posto solo per pop-up e voce | **Chiuso** (vedi anche G2-4) | `TurnQueue.kt:18`, `AssistantRuntime.startListening` |
| N-3 Opus: il testo non torna se il controllo fallisce alla partenza | **Lasciato**. Il motivo regge per una chat esistente, non per una chat nuova in attesa: lì è silenzioso (G2-1) | |
| N-4 Opus: `startForeground` saltato | **Chiuso** | `AssistantForegroundService.kt:68-73` |
| N-5 Opus: posto perso senza `attach` | **Chiuso** | `AssistantRuntime.releaseUnattached`, `AssistantForegroundService.kt:88` |
| N-6 Opus: avvio del servizio sotto il lucchetto | **Lasciato**, motivo accettabile: non ho trovato inversioni di lucchetti | |
| N-7 Opus: errori senza traccia | **Chiuso** | `AssistantEngine.launchTitle`, `HistoryViewModel.answeredChats`, senza testi nel registro |
| N-8 Opus, N-3 Sonnet: codice morto | **Chiuso** | `cancel()` del cancello, `locked`, `statusLine`, `failureText`, `busy` tolti; il commento di `PluginOption` è al suo posto |
| N-9 Opus, N-4 Sonnet: riga «altre chat» | **Lasciato**, caso raro, da guardare sul tablet | `ChatRoute.kt`, voce `attesa-chat` |
| N-10 Opus: puntina, data, TalkBack | **Lasciato**, si vede solo sul dispositivo | |
| N-1 Sonnet: ricreazione dell'Activity | **Chiuso** | `MainActivity.kt:346-364` |
| N-2 Sonnet: «Ultima» per data | **Lasciato**, motivo regge: è coerente con «Riprendi l'ultima chat» | |
| N-6 Sonnet: niente titolo da bloccato | **Lasciato**, motivo di riservatezza che regge | |
| N-7 Sonnet: coda solo in memoria | **Lasciato** per la morte del processo. La frase «sarà nel cassetto dal primo turno salvato» nasconde però G2-1 | |

## Rilievi nuovi

### G2-1 · **Bloccante** · La quarta chat nuova in attesa sparisce appena si cambia pagina
- **Dove:** `ChatViewModel.kt:1185` (`submitPrepared` non crea più la riga), `AssistantRuntime.kt:463-471`
  (`selectConversation`), `ChatViewModel.kt:1628` (`newConversation`), `TurnQueue.pending`.
- **Scenario:** tre chat stanno rispondendo. In una chat nuova scrivo «Spiegami le maree»: compare «In coda». Apro
  un'altra chat dal cassetto, dalle recenti o da una notifica, oppure tocco «Nuova chat», oppure chiudo PampAI dalle
  recenti e la riapro. La domanda resta in coda con una chiave provvisoria negativa che **nessun comando può più
  selezionare**: `selectConversation(null)` ne crea sempre una nuova. La cronologia legge solo Room, e non usa la coda.
- **Cosa vede chi usa l'app:** niente nel cassetto, niente nelle recenti, niente nella ricerca. Il testo sembra perso e
  viene facile riscriverlo, pagando due volte. La domanda non si può togliere né fermare (solo «Ferma tutto» dalla
  notifica, che ferma anche le altre tre). Più tardi parte da sola.
- **Peggio se fallisce prima di creare la chat** (controllo delle immagini alla partenza, aiuto per le immagini):
  `result.conversationId` è `-1`, `notifyResult` (`AssistantRuntime.kt:575`) con l'app davanti non fa niente. Domanda e
  allegati spariscono senza avviso, pallino o notifica.
- **È un passo indietro dal giro 1**, dove la riga in Room la rendeva raggiungibile. Il brief chiede che la quarta chat
  mostri «In coda» e che cambiando chat si veda lo stato di quella.
- **Ho provato a smentirlo:** `HistoryViewModel` e il cassetto non leggono `liveTrack`; `queuedBeforeRoomUsesTheNewId`
  conferma che dopo `selectConversation(null)` la chat di prima non è più attiva; `leaveCurrent` non annulla (né salva)
  una chat non temporanea. Le prove `removingFourthLeavesNoChat` e `stoppingFourthLeavesNoChat` restano sulla pagina e
  non cambiano mai chat, quindi non lo vedono. Solo letto.
- **Correzione proposta:** il runtime espone le chat nuove che hanno un turno in coda, in corso o fallito senza id
  (chiave e testo). Cassetto e recenti le mostrano come righe «In coda», e il tocco le riseleziona con un metodo che
  accetta la chiave negativa. In Room non si scrive niente, quindi C-1 resta chiuso. Prova: tre posti pieni, chat nuova
  in attesa, apro un'altra chat, la ritrovo, la riapro, la X rimette il testo nel campo.

### G2-2 · Nota · L'aiuto per le immagini non segue il limite condiviso
- **Dove:** `ModelSelection.kt:163` passa da `budgets.helper`, con scopo `image-helper`. La conversione in errore di
  quota vale solo per `purpose == "chat"` (`RuntimeBudgetCoordinator.kt:341`).
- **Scenario:** la chat B usa un modello senza vista con l'aiuto, e deve ridescrivere un'immagine della storia che non è
  in cache (per esempio dopo un riavvio), mentre la chat A ha appena preso un 429 sullo stesso servizio. B finisce con
  l'errore generico (`AssistantEngine.kt:1309`), com'era B-1.
- Caso stretto: di solito il controllo all'invio riempie già la cache. **Correzione proposta:** dare la causa
  `RateLimited` anche a `image-helper` dentro un turno di chat, oppure scriverlo come limite nel report. Solo letto.

### G2-3 · Nota · Il report dice ancora le cose vecchie
`F6d-report.md:37-43` scrive che pop-up **e voce** hanno un posto in comune, e che una chat nuova «riceve un id prima
dell'attesa per poterla ritrovare nel cassetto». Non è più vero. Il giro 1 dice che prevale lui, ma conviene correggere
quelle righe.

### G2-4 · Nota · Un microfono aperto e chiuso senza domanda zittisce per sempre la risposta a voce
`AssistantRuntime.kt:257-259` (`listen`): ogni ascolto, anche la dettatura del pop-up, azzera `spokenToken`. Se non ne
esce una domanda, la risposta a voce ancora in arrivo nell'app non viene più letta e le sue conferme restano solo sui
tasti. Fermare la voce quando si apre il microfono è giusto; non riprenderla mai può sorprendere. Proposta: accettarlo e
scriverlo, oppure ridare il posto al turno di prima se l'ascolto finisce a vuoto. Solo letto.

### G2-5 · Nota · Due limiti delle prove nuove
- Nessuna prova fa rispondere «sì» **a voce** con due domande a voce insieme: `concurrentVoiceConfirmationsStayPrivate`
  risolve coi tasti. Il controllo sull'id c'è nel codice (`voiceConfirmation.attach`, in `AssistantRuntime`).
- `leavingDuringBatchPostsSystemResult` usa i 400 ms veri: se la macchina si ferma più di tanto prima di
  `appInForeground = false`, cade. Improbabile.

## Le prove nuove
| Prova | Misura il vero? | Cadrebbe senza la correzione? |
| --- | --- | --- |
| `SharedCooldownTest` (3) | Sì: motore, orchestratore, registro Room e due server HTTP veri, orologio del registro finto | Sì (report: controprova fatta) |
| `serviceStartsFourthThenStopsAtLastId` | Servizio e runtime veri, motore finto fedele ad `attach`/`detach` | Sì, senza la raccolta a fine lavoro |
| `eachDialogHasFortyFiveSeconds` | Sì, con tempo virtuale. Il richiamo `shown` di `MainActivity` non è provato | Sì |
| `startupDropsOnlyAbandonedDrafts` | Il repository vero, non l'avvio del runtime. Non prova rami e temporanee | Sì |
| `failedOtherChatNotifiesOnce` | Runtime e `ReplyInbox` veri | Sì |
| `concurrentVoiceConfirmationsStayPrivate` | Cancelli veri, risposta coi tasti (G2-5) | Sì |

`popupWaitsForMicCleanupOnly` misura davvero l'ordine del microfono. La modifica a `UtilityChatsEngineTest` (aspetta la
pulizia d'avvio invece di 50 ms) è giusta: toglie una gara vera e non indebolisce le verifiche.

## Cosa ho controllato e regge
- **Lucchetti:** runtime → `ReplyInbox`, mai al contrario; il microfono è un `Mutex` preso senza lucchetti in mano; la
  risposta a voce rientra nel lucchetto del runtime dallo stesso filo. Il dialogo dei permessi successivo parte quando
  torna quello di prima.
- **Posti:** `stop`, `detach`, `releaseUnattached` e la promozione non ne perdono. «Ferma» ferma solo la sua chat.
- **Soldi:** il diniego per raffreddamento arriva prima dei tetti e non prenota niente. Tetto giornaliero, tetto in
  denaro e «Solo modelli gratuiti» restano controllati a ogni tentativo.
- **Avvio:** processo nuovo → chat nuova; stesso processo ricreato → resta dov'era; notifica o scorciatoia → la loro.
- **Schermo bloccato:** niente avviso dentro l'app e niente recenti; la notifica di avanzamento ha solo il conteggio. La
  notifica della risposta è quella di `main`, non toccata.
- **App chiusa dalle recenti con tre chat:** il servizio resta in primo piano e a fine lavoro manda le notifiche (la
  domanda nuova in attesa è però G2-1).
- **Unione con la .5b (`84350c74`):** le righe aggiunte dalla .5b nei file in comune ci sono tutte; schema Room v17 come
  su `main`, cambiano solo le query di `ConversationDao`; manifest, permessi, Gradle ed `engine` non toccati.
- **`main` nel frattempo è avanzato** (`801ba355`, ritocchi della .5b): l'unione di prova è senza conflitti e senza file
  in comune.
- **Nomi `@Test` nuovi:** tutti sotto i 50 caratteri. `git diff --check` vuoto. `strictToolExecution` nei tre punti.

## Non verificato
- Nessuna build e nessuna prova eseguita.
- Del motore di orchestrazione non ho riletto come attende o ripiega su un limite: mi appoggio a `SharedCooldownTest`.

## Da guardare sul tablet
1. Quarta chat nuova in attesa: cambiare pagina e tornare (dopo la correzione di G2-1).
2. Recenti e pallino: allineamento, data, puntina e «Nuova risposta» con TalkBack.
3. Due chat che chiedono un permesso una dopo l'altra, anche passando per la home.
4. App tolta dalle recenti con tre chat al lavoro, poi le notifiche; «Ferma tutto».
5. Domanda a voce nell'app, poi pop-up mentre risponde: lettura ad alta voce, conferme e microfono.
6. Schermo bloccato: nessun titolo nell'app, nel pop-up e nel pannello delle notifiche.
