# F12.pampai.6d · Verifica 6 (critico, Claude Opus 5.5)

**Cosa ho guardato:** `e58875fc..0425ceb9`, i sei file di produzione e le prove, più il codice attorno (`AssistantRuntime`,
`TurnQueue`, `AssistantEngine`, `TurnCancellation`, `ConversationsRepository`, `ReplyInbox`, il servizio, `ChatViewModel`,
`ChatRoute`, `ChatComposer`, `HistoryViewModel`, `PampaiRoot`, `DraftHandoffs`).

I rilievi sono stati fissati **prima** di aprire il report e i verbali. Il confronto è in fondo.

## Verdetto: SI UNISCE

Non ho trovato un modo di perdere, raddoppiare o mandare nella chat sbagliata una domanda con «Ferma». In 148 arresti a istanti
diversi, col motore vero e Room, la domanda era sempre in un posto solo. I sette punti sono raggiunti.

Restano due difetti da correggere, con la stessa causa: **una modifica che torna nel campo si mescola con una domanda che ha una
foto, e la foto non parte**. Non bloccano: il testo si vede nel campo con la pillola «Modifico il messaggio», la foto resta
nel vassoio e la versione vecchia si ritrova con le frecce. Però R1 oggi peggiora un caso che prima andava bene. Lo
chiuderei subito, prima o appena dopo l'unione.

## I rilievi

### R1 · Da correggere · «Ferma» su una modifica, con una domanda con foto in coda: la domanda parte senza foto e al posto sbagliato
- **Dove:** `ChatViewModel.kt:1276-1280` e `ChatComposer.kt:190` (il campo diventa una modifica anche se contiene già una domanda
  nuova), `ChatViewModel.kt:1929` (la modifica non porta le foto del vassoio).
- **Scenario:** correggi «Prima» e la rimandi. Mentre Aria pensa, scrivi «Cosa c'è in questa foto?» con una foto: va in coda.
  Tocchi «Ferma», poi Invio.
- **Dimostrato** sulla pagina vera, col motore vero. Nel campo: i due testi e la foto. Parte una richiesta sola,
  `anchor=Edit(1)`, con i due testi e `foto=[]`. La foto resta nel vassoio. La domanda sulla foto diventa una versione di
  un'altra domanda, e Aria risponde senza vedere niente.
- **Prima di questa differenza** (stessa prova su `e58875fc`): la domanda in coda partiva giusta, `Continue` con la sua foto. Si
  perdeva però il testo corretto.
- **Stessa strada, solo letta:** una modifica che non riesce a salvarsi mentre nel campo c'è già una bozza con una foto.

### R2 · Da correggere · «Continua in PampAI» con una modifica nel campo: la foto del pop-up non parte
- **Dove:** `ChatViewModel.kt:1644-1648` (il campo non si svuota più se la chat è già aperta) e, come sopra, la riga 1929.
- **Scenario:** nella chat aperta il campo dice «Modifico il messaggio». Dal pop-up porti nella stessa chat «Cosa c'è in questa
  foto?» con la foto. Il testo si attacca alla modifica. Con Invio parte `Edit(1)` coi due testi e `foto=[]`.
- **Dimostrato** sulla pagina vera. Il punto 3 regge alla lettera: niente si perde, la foto resta nel vassoio. La domanda però
  parte sbagliata.

**Come si chiudono insieme:** `editAndResend` deve mandare le foto del vassoio **insieme** a quelle della domanda di prima, e poi
svuotarlo. Attenzione: `startTurn` con allegati nuovi non ricopia i vecchi, quindi vanno uniti.

**La causa è più vecchia di questa sottofase:** anche su `origin/main`, chi corregge una domanda e aggiunge una foto la vede restare
nel vassoio. Verificato qui (`foto inviate=0 restano=[aggiunta.jpg]`) e letto lì.

### Note
- **R3 · Due domande non partite tornano in ordine invertito** (`ChatViewModel.kt:1260`). Falliscono mentre PampAI è dietro;
  quando torna davanti, nel campo c'è «Seconda» e poi «Prima». Il recupero della prima fa scattare dentro di sé quello della
  seconda, che scrive per primo. Dimostrato due volte, anche uscendo e rientrando davvero nella pagina. **C'era già** su
  `e58875fc`. Niente si perde.
- **R4 · Più di cinque foto fra domanda tornata e pop-up** (`ChatViewModel.kt:1647` e `1280`). Se la bozza del pop-up arriva prima
  del recupero, `take(5)` toglie le ultime senza dirlo. Con 3 + 3 foto ne sparisce una del pop-up. Dimostrato. Nell'altro
  ordine ne restano sei, oltre il limite (solo letto).
- **R5 · Invio nell'istante in cui la chat nuova riceve l'id** (`AssistantRuntime.kt:440`). Se l'id arriva fra la lettura della chat
  e l'invio, la seconda domanda apre una **chat nuova** invece di andare in coda alla prima. Dimostrato sul runtime; col tempo
  vero è successo in un giro su 70 in un lancio e in nessuno negli altri. C'era già.
- **R6 · La versione fermata non si riesce a buttare** (`AssistantEngine.kt:1343-1350`). Se il disco rifiuta la cancellazione, la
  modifica resta nella chat e la sua risposta resta `PENDING` fino al riavvio, quando la pulizia la chiude. Dimostrato con un
  guasto finto. Il testo non si perde. C'era già.

## Le protezioni tolte

Quindici, a gruppi, e le due dubbie da sole. **Quattordici fanno cadere almeno una prova del ramo.**

| Protezione tolta | Prova che cade |
|---|---|
| `questionSaved(token, saved = false)` | `stopWhileSavingReturnsEdit`, `stopWhileThinkingReturnsEdit` |
| `stop` non copre un errore già a schermo | `stopKeepsShownFailureInSavedChat`, `…InNewChat` |
| `turns.forget` prima di cancellare una chat | `deletedChatDropsStoppedEdit` |
| `turns.forget` prima di cancellarle tutte | `deleteAllDropsStoppedEdit` |
| `open` al posto di `active` in `questionSaved` | `stopWhileSavingInSavedChat` |
| La riscrittura di `refresh` dopo il rientro | `recoveryLeavesNoOldState` |
| La notifica tolta cancellando una chat | `deletedChatClearsItsNotification`, `deleteAllClearsNotifications` |
| La notifica tolta per le chat mai salvate | `deleteAllClearsNotifications` |
| Le «Non inviate» fermate nell'elenco | `stopThenFailedWriteInNewChat` |
| La modifica riportata in `backToField` | `failedEditStaysEdit`, `editStoppedBeforeSaveStaysEdit` |
| `draftEdit` azzerato cambiando chat | `returnedEditStaysInItsChat` |
| Il plugin azzerato prima di aprire | `pluginReturnsInSavedChat`, `pluginReturnsInNewChat` |
| Il campo non svuotato dopo `open` nella consegna | `handoffKeepsUnsentQuestion`, `handoffKeepsReturnedQuestion` |
| Una modifica non ne sostituisce un'altra | `returnedEditNeverSwapsTarget` |
| **L'id della chat nuova dato dentro `NonCancellable`** | **nessuna qui**, vedi sotto |

`stopWhileSavingInNewChat` dovrebbe accorgersi dell'ultima. Con l'id rimesso fuori è rimasta verde 50 volte, e poi 300 volte di
fila. Il codice mi sembra giusto così; su questo PC la prova non lo protegge.

## Che cosa ho provato a rompere

| # | Tentativo | Come | Esito |
|---|---|---|---|
| 1 | Modifica di una modifica della **prima** domanda, con foto, doppio «Ferma» a 70 istanti diversi | eseguito, motore vero | regge: sempre in un posto solo, giusta l'ancora, nessun `PENDING`, nessun file orfano o sparito |
| 2 | Chat nuova con foto, «Ferma» a 70 istanti e reinvio immediato | eseguito, motore vero | regge: la pagina riceve l'id e la seconda va nella stessa chat. Una volta R5 |
| 3 | «Ferma» su una modifica e subito una domanda nuova | eseguito, motore vero | regge: la nuova si attacca al ramo di prima, la modifica torna |
| 4 | Modifica al lavoro, domanda con foto in coda, «Ferma», Invio | eseguito, pagina e motore veri | **rotto**, R1 |
| 5 | La stessa prova su `e58875fc` | eseguito | lì la domanda in coda partiva giusta |
| 6 | Pop-up con foto verso la chat aperta, con una modifica nel campo | eseguito, pagina vera | **rotto**, R2 |
| 7 | Modifica semplice con una foto aggiunta | eseguito, pagina vera | la foto non parte (c'era già) |
| 8 | Due domande non partite con la pagina dietro | eseguito, pagina vera | ordine invertito, R3 |
| 9 | Lo stesso, uscendo e rientrando nell'attività | eseguito, pagina vera | ordine invertito, R3 |
| 10 | Tre foto della domanda tornata più tre del pop-up | eseguito, pagina vera | una sparisce, R4 |
| 11 | L'id arriva fra la lettura e l'invio | eseguito, runtime | chat nuova, R5 |
| 12 | Scarto della versione che fallisce sul disco | eseguito, motore vero | `PENDING` fino al riavvio, R6 |
| 13 | «Rigenera» e tutte le sue varianti, fermate mentre Aria pensa | eseguito, motore vero | regge: niente nel campo, risposta di prima intatta |
| 14 | Modifica in una chat temporanea, fermata, poi chat lasciata | eseguito, motore vero | regge: torna, e lasciando la chat sparisce tutto |
| 15 | Allegato da 30 MB più uno già cancellato, «Ferma» in 8 istanti durante la copia | eseguito, motore vero | regge: file originale intatto, nessuna copia rimasta |
| 16 | Modifica salvata, poi errore del servizio | eseguito, motore vero | regge: resta in chat con l'errore, non torna doppia |
| 17 | Modifica fermata da un'altra chat, poi ritorno | eseguito, motore vero | regge: non entra nell'altra chat, torna nella sua |
| 18 | Modifica tornata, poi frecce su un altro ramo e Invio | eseguito, pagina vera | regge: non parte e il testo resta; tornando sul ramo parte giusta |
| 19 | Chat temporanea nuova che non si salva | eseguito, motore vero | resta nella bolla con l'errore (dichiarato) |
| 20 | Quindici protezioni tolte | eseguito | 14 viste, 1 no |
| 21 | Modifica di cui è già arrivato del testo, o che ha già eseguito un'azione | letto, e prova esistente per il testo | regge: resta nella chat, quindi l'azione non si ripete |
| 22 | Risposta tenuta nascosta dalla privacy, poi «Ferma» | letto | regge: a schermo non c'era testo, la modifica torna |
| 23 | Android chiude il servizio mentre Aria pensa a una modifica | letto | regge: torna nella sua chat |
| 24 | Chat cambiata nell'istante del recupero | letto | regge: il runtime ricontrolla la chat; il testo già nel campo si perde (accettato) |
| 25 | Pop-up e voce: possono lasciare domande fra le «Non inviate»? | letto | no, vale solo per la chat dell'app |
| 26 | Rientri a catena in `refresh` | letto | regge: gira sotto lucchetto e finisce |
| 27 | Schema Room, manifest, permessi, `engine`, testi nei registri | differenza letta | nessun cambio |

## Che cosa non ho verificato
- Niente tablet, telefono o emulatore.
- Suite completa, lint e build: ho lanciato solo `ParallelRuntimeTest` e `EmptyPageTest`. Le loro prove del ramo passano tutte
  sul codice pulito. Le 2.746 prove verdi sono del report.
- Il guasto che ha portato l'id dentro `NonCancellable`: non l'ho mai visto.
- R1 e R2 col dito: la pagina è vera, il servizio e il modello sono finti.

## Che cosa guardare sul tablet
1. «Modifica e rinvia», subito «Ferma»: il testo torna con «Modifico il messaggio». Invio: versione 2/2, con la foto di prima.
2. R1: come sopra, ma con una domanda con foto messa in coda prima di «Ferma». Guardare cosa parte e cosa resta nel vassoio.
3. R2: campo in modifica, poi «Continua in PampAI» con una foto nella stessa chat.
4. Chat nuova, «Ferma» appena inviata, più volte: domanda sempre visibile, e il messaggio dopo resta nella stessa chat.
5. Due domande non partite con PampAI dietro: in che ordine tornano.
6. Cancellare una chat, e poi tutte, con le notifiche nella tendina.

Le modifiche di prova sono state tolte tutte. Resta solo questo verbale.

## Confronto col report e coi verbali (letti dopo)

- **R1–R6 e R9 della verifica 5 sono chiusi**, e le prove che li fissano cadono davvero togliendo le correzioni.
- **R1 e R2 di oggi:** il report dice fra i limiti che la modifica tornata «si aggiunge sotto e il campo resta «Modifico il
  messaggio»». Non dice che le foto della domanda già nel campo non partono più. Come limite non basta: va corretto o deciso
  da Alessio.
- **«Il campo … con le loro foto» (R3 del report):** vero finché il campo non è una modifica e le foto sono al massimo cinque.
- **`stopWhileSavingInNewChat` «cadeva fra il giro 12 e il 19»:** qui no, in 300 giri. Forse dipende dalla macchina.
- **Il recupero ripetuto era «ridondante»:** d'accordo. L'ordine invertito di R3 c'è con e senza.
