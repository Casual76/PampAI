# F12.pampai.6d · Verifica 4 (critico, Claude Opus 5.5)

**Cosa ho guardato:** `fa2d81da..c1fe9477`, tutta la differenza, più il codice attorno (`AssistantRuntime`, `TurnQueue`,
`AssistantEngine`, `ChatViewModel`, `ChatRoute`, `ChatFieldRise`, `AriaDrawer`, `HistoryViewModel`, `SessionController`,
`ConversationsRepository`, `AssistantNotifications`).

I rilievi qui sotto sono stati scritti **prima** di aprire il report e i verbali precedenti. Il confronto è in fondo.

## Verdetto: NON SI UNISCE

C'è un bloccante (R1) e ci sono due cose da correggere (R2, R3). Sono tre punti piccoli e circoscritti.

## I rilievi

### R1 · Bloccante · In una chat già salvata, se il controllo iniziale fallisce la domanda sparisce
- **Dove:** `TurnQueue.kt:123-139` (`finish` mette fra le «Non inviate» solo le chat nuove, `turn.newChat`);
  `ChatRoute.kt:744` (la bolla viva si disegna solo con `messages.isEmpty()`); `AssistantRuntime.kt:655`.
- **Scenario:** sei in una chat che ha già dei messaggi. Mandi una domanda, che parte subito o aspetta in coda. Il controllo
  iniziale fallisce prima che la domanda sia scritta in Room: un errore del disco, un modello non più disponibile per le
  immagini della chat, il supporto visivo che non risponde. Il campo è già vuoto. La domanda non è in Room, non è fra le
  «Non inviate», non torna nel campo e la pagina non la mostra. Non si vede nemmeno l'errore.
- **Dimostrato** sulla pagina vera `ChatRoute`, con Room e il runtime veri:
  `live=Failed(question=Prima richiesta, kind=NETWORK…) testo a schermo=0 bozza=null righe=[Vecchia, Fatto] nonInviate=[]`.
- **Perché blocca:** il vincolo è «nessuna domanda persa». Su `main` (`4f29df3a`) la domanda in coda che falliva questo
  controllo tornava nel campo (`QueuedSendAdmission`, `failed = { … backToField(…) }`). Quindi la .6d peggiora.
- **Che cosa c'entra questa differenza:** il buco c'era già in `fa2d81da`. Il punto 2 però aggiunge proprio l'avviso per
  questo caso: il tocco porta in una chat dove non c'è traccia né della domanda né dell'errore. Se invece stai guardando
  quella chat non arriva nessun avviso.
- **Non ho provocato** il guasto dal motore vero: nella prova ho pubblicato `Failed` sul turno, come fa `onAnswerFailure`.
- **Come si chiude:** restituire al campo, o tenere fra le «Non inviate» della sua chat, anche una domanda con
  `conversationId` quando il motore risponde con id `-1`. Serve una prova che cerchi il testo, non solo l'avviso.

### R2 · Da correggere · «Ferma» mentre la chat nasce lascia il doppione che la X non lascia più
- **Dove:** `AssistantRuntime.kt:553-558` (`takeWaiting` restituisce sempre `starting`), chiamata da `ChatViewModel.kt:1476`.
  Il controllo `creatingId != null` è stato aggiunto solo in `unqueue` (riga 563).
- **Scenario:** prima domanda di una chat nuova. `startTurn` ha già scritto in Room, ma il runtime non ha ancora legato l'id:
  in mezzo c'è anche l'indicizzazione della ricerca (`ConversationsRepository.kt:635`). Tocchi «Ferma»: la domanda torna nel
  campo **e** resta in cronologia. Se la rimandi, ci sono due chat con la stessa domanda.
- **Dimostrato** due volte, sul runtime e sulla pagina vera:
  `attiva=null nel campo=1 cronologia=[Prima richiesta] messaggi=[(Prima richiesta, DONE), (, PENDING)]`.
- **Quanto pesa:** la finestra è breve. Però con questa differenza la X su una chat che sta nascendo non c'è più, quindi
  «Ferma» è l'unico tasto rimasto per quel momento: è stata chiusa la strada meno usata.
- **Da guardare insieme:** se l'annullamento arriva durante l'indicizzazione, `startTurn` lancia dopo aver già salvato.
  `run.turn` resta nullo, nessuno chiude la risposta, che resta `PENDING` fino al prossimo avvio. Inoltre il `catch` di
  `startTurn` cancella i file degli allegati di righe che invece ci sono. L'ho letto nel codice, non l'ho eseguito; c'era
  già prima.

### R3 · Da correggere · Toccando le parole dal vivo Aria riprende a leggere la risposta di prima
- **Dove:** `SessionController.kt:553-571` (`commitLiveDictation`) chiude con `runtime.cancelListening(Surface.SESSION)`;
  `AssistantRuntime.kt:939-953` passa da `endListening()` con `spokenToken` ancora vivo. `finishDictation` copre solo le due
  strade in cui il testo arriva dal riconoscitore.
- **Scenario:** Aria sta rispondendo a voce a una domanda. Apri il pop-up, detti, e tocchi le parole che vedi per metterle
  nel campo. Per te la dettatura è riuscita, ma Aria ricomincia a leggere la risposta, **dall'inizio** (il lettore riparte
  con `speaker.restart()`).
- **Dimostrato** sul runtime con la stessa chiamata: attesa nessuna lettura, arrivata «Inizio.».
- **Come si chiude:** un'uscita diversa per «ho preso il testo» rispetto a «ho annullato». L'annullo vero deve continuare a
  riprendere la lettura.

### R4 · Nota · La quarta domanda sale dal campo quando parte, non quando la mandi
- **Dove:** `ChatRoute.kt:459` e `ChatFieldRise.kt:63`. In una chat nuova `anyBusy` è falso, quindi la salita non viene
  armata per la coda.
- **Scenario:** mandi la quarta domanda e la bolla «In coda» compare ferma. Quando si libera un posto, anche minuti dopo,
  quella bolla sparisce e lo stesso testo risale dal campo partendo da trasparente. La salita è una sola, ma arriva al momento
  sbagliato. Dimostrato: in coda `salita=0`, alla promozione `salita=1`. La prova `fourthGoesLiveBeforeSave` fissa proprio
  questo comportamento. C'era già prima, al salvataggio in Room. Decide Alessio guardandola sul telefono.

### R5 · Nota · Un avviso per una chat cancellata
- **Dove:** `AssistantRuntime.kt:655` con `notifyResult`, riga 665 (`conversation(id)?.temporary != false` è vero anche quando
  la chat non c'è più).
- **Scenario:** Aria cancella la cronologia mentre un'altra chat salvata è al controllo iniziale, e quel controllo fallisce
  con l'app in secondo piano. Prima non arrivava niente; ora parte una notifica che apre una chat inesistente. Dimostrato sul
  runtime. È raro, e per le risposte riuscite succedeva già.

### R6 · Nota · Un passaggio con due bolle
- **Dove:** `ChatViewModel.kt:582-593`, coda e stato vivo arrivano da due flussi.
- Alla promozione lo stato passa da `coda=1 viva=Working` prima di `coda=0 viva=Working`. Se un fotogramma cade lì in mezzo,
  la domanda si vede due volte. Non è mai passato da «niente coda, niente bolla», quindi il saluto non lampeggia.

## Le prove nuove: che cosa si può togliere senza che se ne accorgano
Ho tolto insieme due protezioni e ho lanciato `ParallelRuntimeTest` (45), `SessionDictationRuntimeTest` (12) ed `EmptyPageTest`
(30): **tutte verdi**. Non ho rilanciato il resto della suite.
1. **`starting` dentro `takeWaiting`** (`AssistantRuntime.kt:554`). Senza, «Ferma» prima del salvataggio butta la domanda
   invece di ridarla. Nessuna delle 87 prove lo vede. È lo stesso punto di R2: serve una prova prima e una dopo il salvataggio.
2. **`if (token != voiceToken) return` in `finishDictation`** (`AssistantRuntime.kt:288`). Senza, una dettatura vecchia che
   finisce tardi chiuderebbe l'ascolto nuovo.

Dalla sola lettura:
- `savedPreflightFailureNotifies` controlla l'avviso ma non che la domanda si ritrovi: per questo R1 è passato.
- `lateCrossCannotReturnSavedQuestion` prova solo la X, non «Ferma».
- Le prove della pagina saltano il motore: scrivono loro in Room e legano l'id. L'ordine vero di `beginTurn` non è provato lì.

## Che cosa ho provato a rompere

| # | Tentativo | Come | Esito |
|---|---|---|---|
| 1 | Controllo iniziale fallito in una chat salvata: la domanda si ritrova? | eseguito, pagina vera | **rotto**, R1 |
| 2 | «Ferma» fra il salvataggio in Room e il legame dell'id | eseguito, runtime e pagina | **rotto**, R2 |
| 3 | Dettatura chiusa toccando le parole dal vivo | eseguito, runtime | **rotto**, R3 |
| 4 | Quarta chat: la salita all'invio e alla promozione | eseguito, pagina vera | una sola, ma tardi, R4 |
| 5 | Avviso per una chat cancellata nel frattempo | eseguito, runtime | **rotto**, R5 |
| 6 | Promozione: un momento senza coda né bolla (lampo del saluto) | eseguito, stati raccolti | regge; c'è il doppio di R6 |
| 7 | Togliere `starting` da `takeWaiting` | eseguito | nessuna prova se ne accorge |
| 8 | Togliere il controllo del token in `finishDictation` | eseguito | nessuna prova se ne accorge |
| 9 | X prima che esista la riga della chat | letto | regge: il turno è fermato e `startTurn` non scrive |
| 10 | X fra `createConversation` e `preparingConversation` | letto | regge: resta una riga senza messaggi, fuori dalla cronologia e tolta all'avvio |
| 11 | X dopo il legame dell'id | letto | regge: `starting` è nullo e la coda non ha quel token |
| 12 | Seconda domanda nella stessa chat nuova prima dell'id | letto | regge: resta in fila e prende l'id con `bind` |
| 13 | Prima domanda fallita con altre dietro | letto | regge: le altre passano a una chiave nuova, nessuna sovrascrive la bozza |
| 14 | Aria cancella la cronologia con una «Non inviata» aperta sullo schermo | letto | regge: prima si passa a una pagina vuota |
| 15 | Aria cancella la cronologia con una quarta chat ancora in coda | letto | la domanda resta e parte: non si perde. Dalla pagina invece la coda si svuota: i due gesti si comportano in modo diverso |
| 16 | Aria cancella la cronologia e Room fallisce | letto | le «Non inviate» spariscono lo stesso, come dalla pagina |
| 17 | Dettatura riuscita passando da una domanda a voce promossa | letto | regge: `finishDictation` è anche lì |
| 18 | Dettatura riuscita mentre la voce aspetta una conferma | letto | la conferma a voce si perde, il foglio resta: accettabile |
| 19 | Dettatura vuota, fallita o annullata | letto | la lettura riprende, come previsto |
| 20 | Pop-up: controllo iniziale fallito a telefono bloccato | letto | non cambia chi riceve la notifica; ora apre la chat giusta e mostra la domanda, come per le risposte riuscite |
| 21 | Chat temporanea: controllo iniziale fallito | letto | avvisa come una risposta riuscita, niente pallino |
| 22 | App ricreata o rotazione con un turno che lavora senza id | letto | regge: lo stato è nel runtime |
| 23 | Processo ucciso con domande in coda | letto | coda e «Non inviate» sono solo in memoria e si perdono |
| 24 | Addebito doppio fra i due controlli iniziali | letto | regge: la descrizione delle immagini è in cache; se la prima chiamata fallisce non c'è domanda |
| 25 | Testi delle chat nei registri, schema Room, manifest, permessi, `engine` | differenza letta | nessun cambio e nessun testo nuovo nei registri |
| 26 | `lentissimo` nell'app pubblicata | letto | no, vive solo in `diProva` |

## Che cosa non ho potuto verificare
- Niente telefono né emulatore: non ho visto la salita, il passaggio della quarta chat e la voce vera.
- R1 col guasto provocato dal motore vero, e quanto dura davvero la finestra di R2 sul telefono.
- La suite completa, lint e build: ho lanciato solo prove mirate.
- Le righe segnate «letto» sono ragionamenti sul codice, non prove eseguite.

Le modifiche di prova sono state tolte tutte. Resta solo questo verbale.

## Confronto col report e coi verbali precedenti (letti dopo)

- **R1 era già uscito al giro 1** come nota N-3 di Opus («basta rimettere testo e allegati nel campo … oppure annotare il
  limite nel report»). Non risulta corretto né scritto fra i limiti del report. La verifica 3 di Opus (F3-2) dice che la
  domanda «si ritrova solo riaprendo quella chat finché vive il processo»: **non è così**. La prova sulla pagina vera mostra
  zero testo a schermo anche a chat aperta, perché la bolla viva si disegna solo in una chat senza messaggi. Per questo per me
  sale da nota a bloccante. Il caso resta raro: lo stesso controllo è già passato all'invio.
- **R2 è noto** (N3-1 di Opus) e il report lo dichiara come limite per «Ferma». Non sono d'accordo a lasciarlo così: la X su un
  turno che sta nascendo non si vede più, quindi la correzione protegge solo un tocco già in volo, mentre il doppione resta
  raggiungibile dal tasto visibile. Chiudere il caso comune costa poco: in `takeWaiting` usare lo stesso controllo di
  `unqueue`, e lasciare nella chat la domanda già in salvataggio. Se Alessio accetta il limite, da solo non blocca.
- **R3 non c'è** in nessun verbale. Il report dice che «il successo scollega la voce precedente, anche passando dall'ascolto
  alla tastiera»: vero per quelle due strade, non per il tocco sulle parole dal vivo.
- **R4:** la verifica 3 di Opus descriveva già la bolla della coda che compare ferma e quella vera che risale. Per la prima
  domanda è risolto; per la quarta resta. Il report lo racconta come «la quarta passa alla bolla viva alla promozione»,
  senza dire che la salita arriva in quel momento.
- **R5 e R6** non ci sono.
- **D'accordo** col report su N3-2, N3-3 e N3-6: sono scelte dichiarate, non difetti di questa differenza.
- **I cinque obiettivi:** 1 raggiunto (con R4); 2 l'avviso arriva, ma porta dove la domanda non c'è (R1); 3 raggiunto;
  4 raggiunto in due strade su tre (R3); 5 raggiunto per la X, non per «Ferma» (R2).
- Le 2.644 prove verdi sono quelle del report: non le ho rilanciate.
