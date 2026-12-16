# F12.pampai.6d · Verifica 2 (Opus, revisore indipendente)

Ramo `f12/6d-piu-chat`, commit `fe82200b`, giro 1 a `d763a1ef`, `engine` fermo a `2f13ea06`. Ho letto i due verbali del
giro 1, il brief, il report, i quindici commit delle correzioni uno per uno, il merge `84350c74` e i pezzi dell'engine
coinvolti. Niente Gradle, niente dispositivi, niente commit.

## Verdetto: **SI UNISCE**

Nessun bloccante. B-1 è chiuso nel punto giusto. La pulizia all'avvio cancella solo chat senza nessun messaggio. Restano
**due rilievi da correggere**, entrambi sulla voce e già presenti nel codice del giro 1 (non li hanno portati le
correzioni), e sette note. Consiglio di chiudere i due «da correggere» prima dell'unione: sono poche righe.

Dove scrivo «letto» ho seguito il codice senza eseguirlo. Dove scrivo «provato» dico come.

## I rilievi del giro 1

| Rilievo | Esito | Dove | La prova cadrebbe senza la correzione? |
| --- | --- | --- | --- |
| **B-1** Opus e Sonnet, limite condiviso | **Chiuso** per la chat. Resta un caso laterale (N2-1). | `BudgetLedger.kt:48-51`, `RuntimeBudgetCoordinator.kt:337-346`, `DispatchAudit.kt:67-89` | Sì. Senza la causa il diniego resta un annullamento e `onAnswerCancelled` chiude `UNKNOWN`. `SharedCooldownTest` usa registro Room, orchestratore e due server HTTP veri. |
| **C-1** Opus e Sonnet, chat vuote | **Chiuso** | `ChatViewModel.submitPrepared`, `PampaiDatabase.kt:191-195`, `ConversationsRepository.failStale` | Sì, per X, «Ferma», cronologia e pulizia. Copertura incompleta sulle esclusioni (N2-6). |
| **C-2** Opus, N-5 Sonnet, pallino | **Chiuso** | `AriaDrawer.kt:658` | Sì, `unreadUsesFluidDotSize` confronta la misura del tema. |
| **C-2** Sonnet, N-11 Opus, servizio senza prove | **Chiuso** | `ParallelRuntimeTest`, `ServiceRun` | Sì. Il servizio è quello vero, il motore è finto ma aggancia e rilascia lavori reali. |
| **C-3** Sonnet, 45 s dei permessi | **Chiuso** nel cancello. Resta il tetto dello strumento (N2-4). | `PermissionGate.kt:56-70`, `MainActivity.showPermission` | Sì, entrambe le prove usano il tempo virtuale. |
| **C-4** Sonnet, errore in secondo piano | **Chiuso** | `AssistantRuntime.kt:572`, `ReplyInbox.kt`, `replyNotice` | Sì. |
| **N-1** Opus, avviso perso entro 400 ms | **Chiuso** | `ReplyInbox.complete` | Sì, `leavingDuringBatchPostsSystemResult`. |
| **N-2** Opus, posto di pop-up e voce | **Chiuso** | `TurnQueue.kt:17-18`, `AssistantRuntime.withTurn` | Sì per posti e conferme private. Il «sì» detto a voce non ha una prova (N2-6). |
| **N-4** Opus, `startForeground` saltato | **Chiuso** | `AssistantForegroundService.kt:68-73` | Sì, `stoppedBeforeStartStillEntersForeground`. |
| **N-5** Opus, posto perso prima di `attach` | **Chiuso** | `AssistantRuntime.kt:453`, `AssistantForegroundService.kt:88` | Sì, `serviceReleasesUnattachedTurn`. |
| **N-7** Opus, errori senza traccia | **Chiuso** | `AssistantEngine.launchTitle` e `autoTitle`, `HistoryViewModel.answeredChats` | Sì, e le prove controllano che il testo non esca. |
| **N-8** Opus, N-3 Sonnet, codice morto | **Chiuso** | | Non serve una prova. |
| **N-1** Sonnet, ricreazione nello stesso processo | **Chiuso** | `MainActivity.kt:360` | Sì, ma con uno stato salvato creato a mano (N2-6). |
| **N-3** Opus, N-7 Sonnet, coda in memoria | **Dichiarato, non chiuso** | report, «Note rimaste» | Vedi N2-5. |
| **N-6, N-9, N-10** Opus, **N-2, N-4, N-6** Sonnet | **Dichiarati nel report** | report, «Note rimaste» | Accettabili. |

## Punti controllati uno a uno

### Il limite condiviso (B-1)
- **Il percorso.** Il registro nega e calcola l'attesa residua nella stessa transazione. `beforeAttempt` mette
  `AiError.RateLimited` come causa del diniego. L'engine lascia passare il diniego com'è, perché è un annullamento, e
  `reportChatLimit` lo riconverte fuori dal client. La guardia dei gratuiti sta dentro quel client e rilancia tutto ciò
  che non è `selection_changed`, quindi non lo mangia.
- **Router di stadio 1 e riassunto** passano dallo stesso client: anche loro vedono un limite, non una chiusura.
- **Rifiuti definitivi.** La conversione richiede motivo `COOLDOWN`, scopo `chat` e nessuna ricerca durevole. `FREE_ONLY`,
  `CAP_EXCEEDED`, `MONEY_CAP_EXCEEDED`, `MODEL_NOT_ALLOWED` e gli altri restano `ProviderAdmissionDenied`.
- **Soldi.** Il diniego arriva prima di `dao.reserve`: nessuna riga, quindi niente da rilasciare. Non è nemmeno fra gli
  osservatori ammessi, quindi `afterAttempt` non parte e il blocco non si allunga da solo.
- **Tre chat che ripartono insieme.** Ognuna aspetta l'attesa residua arrotondata per eccesso, quindi nessuna si sveglia
  in anticipo. Se una prende un altro 429 le altre vedono il nuovo residuo. L'engine si ferma a due attese, e
  `BudgetLedger.cooldown` tiene sempre la scadenza più lontana: nessun giro infinito.
- **Ricerca durevole, trascrizione lunga, dettatura, altre app, titolo e ricordi** usano un altro scopo, o un lavoro con
  `lease`: comportamento invariato.
- **Riprovo automatico dopo un'azione.** Ora il fallimento è `RATE_LIMITED`, quindi il riprovo può entrare in gioco fra 61
  e 90 s. `considerAutoRetry` (`ChatViewModel.kt:711`) lo ferma se la risposta ha ricevute, se c'è stata una conferma o se
  ha lavorato uno strumento che scrive. Le ricevute sono lette da Room: il blocco regge anche cambiando chat a metà. I
  fatti dal vivo sono separati per turno. Dentro lo stesso turno l'attesa ripete solo la chiamata al modello, non gli
  strumenti.

### La pulizia all'avvio
**Non ho trovato un modo per farle cancellare una chat con contenuto.** Il predicato chiede: non temporanea, non fissata,
nessuna origine di copia e nessun messaggio.

- **Provato** il predicato su SQLite con sette casi (vuota, temporanea, fissata, copia, copia con l'origine cancellata e
  titolo vuoto, domanda in corso, solo allegato): seleziona soltanto la vuota.
- **Chat appena creata mentre parte la prima domanda.** L'unico punto che crea una chat è `AssistantEngine.beginTurn`, e
  prima chiama `preflight`, che fa `startupCleanup.join()` (`AssistantRuntime.kt:351`). Vale anche per la voce, che passa
  dallo stesso metodo. La pulizia gira una volta sola per processo.
- **Copia «Nuova chat da qui».** Riga e messaggi nascono nella stessa transazione, e il titolo d'origine non è mai nullo.
- **«Dalle app» e ClasseViva** stanno in tabelle loro. Nessun altro punto del codice inserisce righe in `conversations`.
- **Solo allegati.** Gli allegati pendono da un messaggio, quindi la riga esiste già. **Solo bozza:** il testo del campo
  non è in Room e non crea una chat.
- **Transazione.** La condizione è riletta dentro la transazione che cancella. Gli altri dati legati alla chat sono
  cancellati esplicitamente. Le due tabelle con chiave esterna hanno la cascata.

### Voce e microfono
- Il mutex del microfono copre solo `stt.listen`. La risposta alla conferma si dà dopo averlo lasciato, quindi non si
  incrocia col lucchetto del runtime. Errore e annullamento lo liberano.
- Il «sì» vale solo se l'identificativo è ancora quello della conferma dell'ultimo turno vocale, ricontrollato sotto il
  lucchetto. Un nuovo ascolto annulla la conferma a voce e lascia i tasti.

### Servizio
- Ogni avvio non STOP arriva a `startForeground`, anche con i dati non pronti. STOP arriva da `getService`.
- `releaseUnattached` sta nel `finally` e non tocca un turno agganciato o già fermato. Dopo ogni lavoro `drain` raccoglie i
  promossi, e un avvio in arrivo fa fallire `stopSelfResult` sul numero vecchio. Nessuna quarta chat ferma per sempre.

### Regole
- Schema Room, manifest, permessi, `PromptTokenBudgetTest` e puntatore dell'`engine` identici a `main`. I tre
  `strictToolExecution = true` ci sono ancora. `git diff --check` vuoto.
- Il nome `@Test` più lungo fra i nuovi è di 39 caratteri. Nei registri aggiunti non c'è testo delle chat.
- **Merge `84350c74`.** Provato rifacendolo con `git merge-tree`: l'unica differenza è la risoluzione dei commenti in
  `SessionDictationRuntimeTest`. Nessun pezzo perso.

## Rilievi nuovi

### C2-1 · Da correggere · Aria continua a leggere la risposta vecchia quando scrivi una domanda nuova
- **Dove:** `AssistantRuntime.kt:404`, `if (request.mode == AskMode.VOICE) speaker.stop()`.
- **Scenario:** fai una domanda a voce e Aria legge una risposta lunga. Mentre legge scrivi «E domani?» e invii. La voce
  continua con la risposta di prima. Lo stesso succede nel pop-up.
- **Perché:** su `main` lo stop valeva per ogni domanda. `ChatViewModel.kt:1174` conta ancora su quello: il commento dice
  «la voce la ferma il runtime a ogni richiesta che parte». Ma `silenceReading` esce subito se la lettura non è partita
  dal tasto «Leggi».
- **Ho provato a smentirlo** cercando altri stop all'invio: `SessionController.askPrepared` non ne ha, e lo stato vocale
  resta su «fatto», quindi nemmeno il lettore si ferma. Solo letto.
- **Correzione:** fermare la voce anche per una domanda scritta nella stessa chat del turno che sta parlando. Una domanda
  in un'altra chat può lasciarla finire. Serve una prova: risposta a voce conclusa, domanda scritta nella stessa chat →
  `speaker.stop()`.

### C2-2 · Da correggere · Un ascolto finito dopo che la chat è sparita lascia il pop-up «occupato»
- **Dove:** `AssistantRuntime.kt:381`. Se la chiave della chat è cambiata, `enqueue` torna `false` e lascia `voiceState`
  su «Ascolto» o «Trascrivo».
- **Scenario:** tocchi il microfono in una chat e, mentre ascolta, la cancelli dal cassetto (o «Cancella tutto»).
  `HistoryViewModel.delete` (riga 123) seleziona una chat nuova ma non ferma l'ascolto. A trascrizione finita il testo si
  butta, ma `sessionBusy` (riga 361) resta vero.
- **Effetto:** il pop-up rifiuta il testo («Invio sospeso») e il suo microfono non parte. `cancelListening` non aiuta,
  perché il lavoro è già concluso. Si sblocca solo usando il microfono dell'app o chiudendo il processo. Va contro «il
  pop-up e la voce non restano mai bloccati».
- **Ho provato a smentirlo:** aprire un'altra chat o «Nuova chat» passano da `leaveCurrent`, che ferma l'ascolto. Il caso
  resta quindi raro e legato alla cancellazione. Solo letto: non ho verificato che il cassetto si apra durante l'ascolto.
- **Correzione:** quando il gettone è ancora quello ma la chiave no, rimettere `voiceState` a riposo e aggiornare. In più,
  fermare l'ascolto in `cancelBeforeDelete` e `cancelAllBeforeDelete` se è di quella chat. Serve una prova: ascolto, cambio
  di chiave, risultato → `sessionBusy` falso.

### Note

- **N2-1 · L'aiuto per le immagini non ha il nuovo trattamento.** `RuntimeBudgetCoordinator.kt:294` usa lo scopo
  `image-helper`. Se uno strumento restituisce un'immagine a metà turno e il servizio dell'aiuto è in attesa per colpa di
  un'altra chat, il turno finisce ancora `UNKNOWN`. Le immagini mandate dalla persona di solito sono già in memoria dal
  controllo iniziale, quindi il caso è stretto. Va corretto o dichiarato nel report.
- **N2-2 · Un limite locale si vede nei Consumi come errore.** L'orchestratore registra un evento anche per il tentativo
  mai partito, e la pagina può mostrare un errore in più. Nessun costo e nessun effetto sui tetti: il conto del giorno
  esclude gli errori e il tetto usa il registro.
- **N2-3 · Titolo sotto limite.** Se il primo servizio è in attesa, il titolo non prova gli altri e non lascia traccia. Si
  ritenta al turno successivo, perché `autoTitled` resta falso.
- **N2-4 · Tre permessi in fila.** L'orchestratore dà allo strumento 90 s in tutto (`AssistantEngine.kt:1588`), attesa
  della fila compresa. Due dialoghi lenti ci stanno appena. Il terzo può scadere senza comparire. Con due chat la
  correzione vale.
- **N2-5 · Una chat nuova in attesa non si raggiunge se cambi pagina.** Finché non parte non è nel cassetto, e la X e
  «Ferma» non sono più a portata. Se il suo controllo iniziale fallisce non c'è né pallino né avviso, perché non ha ancora
  un numero. È lo scambio scelto per chiudere C-1, ed è dichiarato in parte. Conviene farlo sapere ad Alessio.
- **N2-6 · Prove che mancano.** Il «sì» detto a voce che risolve la conferma giusta. Tre chat che ripartono insieme dopo
  l'attesa. La pulizia d'avvio su una copia e su una temporanea (`startupDropsOnlyAbandonedDrafts` guarda solo vuota,
  fissata e attiva). L'apertura vera dell'Activity con lo stato salvato creato da Android, dopo `e0b5fc56`.
- **N2-7 · `main` è andato avanti** a `801ba355` (ritocchi della .5b). Provato con `git merge-tree`: si unisce senza
  conflitti. La suite però va rilanciata sul risultato.

## Cosa non ho potuto verificare
- Non ho eseguito prove né build. Le 2.604 prove verdi e le controprove sono quelle del report.
- C2-1 e C2-2 vengono dalla lettura del codice, non da un'esecuzione.
- Il comportamento con servizi e limiti reali.

## Cosa guardare sul tablet
1. **Primo avvio dopo l'aggiornamento:** l'app si apre, le chat ci sono tutte, comprese le fissate e le copie.
2. **«Non conservare le attività» acceso:** esci e rientra, la chat resta quella. Togli PampAI dai recenti e riaprila: chat
   nuova con le recenti.
3. **Domanda a voce, e mentre Aria legge una domanda scritta** (C2-1), nell'app e nel pop-up.
4. **Microfono acceso, cassetto aperto, chat cancellata**, poi il pop-up (C2-2).
5. **Conferma a voce** con un'altra chat al lavoro: «sì» deve valere per l'azione giusta.
6. **Due chat che chiedono un permesso**, anche girando il tablet col dialogo aperto.
7. **Quattro domande insieme**, poi «Ferma» dalla notifica: niente chiusure improvvise e notifica tolta.
8. **TalkBack** su pallino, puntina e riga d'attesa. Aspetto delle recenti nella larghezza di lettura.
