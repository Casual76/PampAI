# F12.pampai.6d · Verifica 5 (critico, Claude Opus 5.5)

**Cosa ho guardato:** `c1fe9477..294c904c`, tutta la differenza, più il codice attorno (`AssistantRuntime`, `TurnQueue`,
`AssistantEngine`, `ConversationsRepository`, `ChatViewModel`, `ChatRoute`, `ChatFieldRise`, `AriaDrawer`, `HistoryViewModel`,
`SessionController`, `AssistantNotifications`, il servizio, l'host degli avvisi dell'engine). Il ramo intanto è a `713bd88c`,
che aggiunge solo un documento.

I rilievi sono stati fissati **prima** di aprire il report e i verbali. Il confronto è in fondo.

## Verdetto: NON SI UNISCE

Il punto 2 non è raggiunto: ci sono due modi di toccare «Ferma» mentre la domanda si salva che la fanno sparire dal campo
**e** dalla cronologia (R1 e R2). Il punto 1 ha tre buchi più piccoli (R3, R4, R5). Il resto regge: dove ho provato a rompere
il doppio invio, lo scambio fra chat, la pagina vuota e la salita della bolla, non ci sono riuscito.

## I rilievi

### R1 · Bloccante · «Ferma» mentre si salva una «Modifica e rinvia»: la correzione sparisce
- **Dove:** `AssistantEngine.kt:636-646` (la scrittura arriva in fondo, poi il turno si ferma), `AssistantEngine.kt:1343-1346`
  (`closeCancelledTurn` con `run.anchor !is Anchor.Continue`), `ConversationsRepository.kt:681-717` (`discardVersion` cancella
  anche la riga della domanda nuova).
- **Scenario:** correggi una domanda, la rimandi e tocchi «Ferma» mentre Room la scrive. Il runtime dice «si sta salvando,
  resta nella chat» e non la rimette nel campo. Subito dopo la chiusura del turno la cancella da Room, perché è una versione
  senza risposta. Il testo corretto non c'è più da nessuna parte. Non serve nessun guasto.
- **Dimostrato** col motore vero e Room: `campo=[] nonInviate=null righe=[Prima, Fatto]`.
- **Perché blocca:** è la frase del punto 2, «o torna nel campo, o resta in cronologia, mai nessuna», col caso «Modifica e
  rinvia». La finestra del salvataggio è breve, più lunga con gli allegati da ricopiare.
- **Da chiudere insieme:** lo stesso succede anche **dopo** il salvataggio, finché Aria pensa e non ha scritto una parola.
  Lì la finestra dura secondi. C'era già prima (la versione fermata si butta apposta), ma il testo si perde lo stesso.
  Dimostrato su `closeCancelledTurn`.
- **Come si chiude:** quando la versione viene buttata, restituire il testo al campo; oppure tenerla in cronologia.

### R2 · Bloccante · «Ferma» mentre si salva, e il salvataggio poi non riesce: la domanda sparisce
- **Dove:** `TurnQueue.kt:167-179` (`stop` mette lo stato a `Cancelled`) e `TurnQueue.kt:137` (`finish` tiene fra le «Non
  inviate» solo lo stato `Failed`). In mezzo, `publish` scarta l'errore perché il turno è fermato (`AssistantRuntime.kt:469`).
- **Scenario:** il disco è lento o bloccato. La domanda resta lì, tocchi «Ferma» proprio perché non succede niente. Il campo
  resta vuoto («si sta salvando»). Poi la scrittura fallisce. La domanda non è nel campo, non è in Room, non è fra le «Non
  inviate», e nessun avviso lo dice.
- **Dimostrato** due volte col motore vero, Room occupata e scrittura che fallisce, in una chat salvata e in una nuova:
  `campo=[] nonInviate=null cronologia=[Prima, Fatto] stato=Cancelled(question=domanda)`.
- **Stessa radice, altro istante:** l'errore è già pubblicato ma il posto non è ancora chiuso (in mezzo si scrive il registro
  dei consumi), c'è una seconda domanda in fila e quindi il tasto «Ferma» c'è. Tocchi: torna la seconda, la prima si perde.
  Dimostrato sul runtime: `campo=[dopo] nonInviate=null`.
- **Per le chat nuove peggiora:** dalla lettura di `c1fe9477`, «Ferma» restituiva sempre la domanda della chat nuova, quindi
  in questo caso non si perdeva.
- **Come si chiude:** in `finish`, un turno che era in salvataggio e non è `kept` torna fra le «Non inviate» anche se è stato
  fermato; `stop` non deve coprire un `Failed` già pubblicato.

### R3 · Da correggere · «Continua in PampAI» butta la domanda non partita della stessa chat
- **Dove:** `ChatViewModel.kt:1616`, `open(target); clearComposer()`.
- **Scenario:** nella chat A una domanda non è partita e aspetta che tu torni. Dal pop-up porti una bozza nella chat A.
  Aprendo la chat la domanda torna nel campo, e la riga dopo svuota il campo per mettere la bozza del pop-up. La domanda è già
  stata tolta dalle «Non inviate»: non c'è più.
- **Dimostrato** sulla pagina vera: `campo=Bozza del pop-up traccia=false`.
- **Come si chiude:** svuotare prima di aprire, oppure recuperare dopo la consegna.

### R4 · Da correggere · Il plugin scelto non torna quando riapri la chat
- **Dove:** `ChatViewModel.kt:1715-1721`. `selectConversation` fa scattare subito il recupero, che rimette il plugin; la riga
  dopo lo azzera (`plugin.value = null`). Per le chat nuove vale la stessa cosa alla riga 1717.
- **Dimostrato** sulla pagina vera: testo, foto, «Pensa più a fondo» e «Cerca sul web» tornano; il plugin atteso `PRODUTTIVITA`,
  arrivato `null`. Se rimandi, la domanda parte senza. Il punto 1 chiede anche le opzioni.
- Con la chat già davanti il plugin non passa da questa strada.

### R5 · Da correggere · Una modifica non partita torna come domanda nuova e senza la sua foto
- **Dove:** `ChatViewModel.kt:1250-1258` (`backToField` non guarda `request.anchor`).
- **Scenario:** correggi «Cosa vedi?», che ha una foto. Non parte, il testo torna nel campo. Rimandi: diventa una domanda
  nuova in fondo alla chat, non una versione, e la foto non c'è.
- **Dimostrato** due volte sulla pagina vera: al reinvio atteso `Edit(1)`, arrivato `Continue`; allegati attesi 1, arrivati 0.
- Il report lo dichiara fra i limiti. Il punto 1 però dice «testo, allegati e opzioni». Se Alessio lo accetta, non blocca.

### R6 · Da correggere · La notifica di una chat cancellata resta nella tendina
- **Dove:** `AssistantRuntime.kt:651-658` (`forgetConversation` toglie il pallino ma non la notifica); lo stesso per «Elimina
  tutte».
- **Scenario:** arriva «Aria ha risposto». Apri PampAI dall'icona, non dalla notifica, e cancelli quella chat dal cassetto.
  La notifica, con un pezzo della risposta, resta lì e apre una chat che non c'è più. Il punto 7 dice «nessuna notifica per
  una chat cancellata»: è coperto solo il caso in cui la risposta arriva dopo la cancellazione.
- **Dimostrato** sul runtime: `cancelResult(9)` non viene mai chiamata. Basta usare `chatOpened(id)` al posto di `replies.open(id)`.

### Note
- **R7 · «Ferma tutto» butta le domande mai partite**, in coda o in partenza, anche quando Android chiude il servizio per
  tempo scaduto. Dimostrato. È una scelta dichiarata (N3-2) e una prova la fissa. Resta in contrasto con «nessuna domanda
  persa»: decide Alessio.
- **R8 · La domanda tornata nel campo si perde cambiando chat**, come ogni bozza (dichiarato, N3-3). Vale anche se tocchi
  un'altra chat nell'istante del fallimento: l'avviso dice «è tornata nel campo», ma quel campo è già stato svuotato.
  Dimostrato sulla pagina vera.
- **R9 · Stato vecchio nel runtime.** Il recupero gira dentro `refresh()` e poi `refresh()` finisce di scrivere i valori di
  prima: `runtime.state` resta `Failed` mentre `liveTrack.live` è `Idle`. Dimostrato. Non ho trovato un effetto visibile,
  perché la pagina legge `liveTrack`. È la stessa rientranza che causa R4.
- **R10 · Gara fra notifica e apertura.** `deliverResult` decide sotto lucchetto ma pubblica dopo una lettura sospesa delle
  impostazioni. Se apri la chat proprio lì, la notifica compare dopo. Solo letto.
- **R11 · Avviso e campo molto alto.** L'host degli avvisi ignora un pezzo più alto di mezza finestra. In orizzontale, con
  foto e più righe, l'avviso può ancora coprire il campo. Solo letto.

## Le prove nuove: che cosa si può togliere senza che se ne accorgano
Ho tolto 32 protezioni, a gruppi, e ripetuto quelle dubbie. **Ventuno fanno cadere almeno una prova.** Le altre:

| Protezione tolta | Dove | Prova che se ne accorge |
|---|---|---|
| `turn.kept = true` quando Android rifiuta il servizio: senza, la domanda resta nel campo e torna una seconda volta | `AssistantRuntime.kt:452` | **nessuna** |
| `takeUnless { it.kept }` in `failUnsaved`: senza, un errore dopo il salvataggio diventa «non partita» nello stato vivo | `AssistantRuntime.kt:512` | **nessuna** |
| Il ritorno del plugin | `ChatViewModel.kt:1235` | **nessuna**: per questo R4 è passato |
| Il titolo di una chat di soli comandi nell'avviso | `HistoryViewModel.kt:82` | **nessuna** |
| `isSame` in `ChatViewModel.state`, la prima metà della cura del lampeggio | `ChatViewModel.kt:607` | **nessuna** da sola, in 4 lanci su 4 |
| L'id scritto dopo la traccia in `refresh` | `AssistantRuntime.kt:253` | **nessuna** da sola |
| `isSame` per la coda | `ChatViewModel.kt:627` | **nessuna** da sola |
| Il recupero ripetuto in fondo a `recoverUnsent` | `ChatViewModel.kt:1242` | nessuna, ma sembra ridondante: la traccia nuova rilancia il recupero |
| `ensureActive` dopo il salvataggio | `AssistantEngine.kt:646` | nessuna: il turno si ferma comunque alla sospensione dopo |
| L'indicizzazione fuori dal `catch` di `startTurn` | `ConversationsRepository.kt:640` | nessuna da sola: la copre anche `NonCancellable` |
| La salita ferma con «Riduci movimento» attivato a metà | `ChatFieldRise.kt:128` | nessuna |

Con tutte e undici tolte insieme ho lanciato i pacchetti interi `runtime`, `db`, `service` di `core-assistant` e `chat`,
`history`, `session` di `feature-assistant`: cade **solo** `firstQuestionNeverBlinks`, per la somma delle tre protezioni del
lampeggio. Prese una per volta le tre protezioni non hanno una guardia.

## Che cosa ho provato a rompere

| # | Tentativo | Come | Esito |
|---|---|---|---|
| 1 | «Ferma» mentre si salva una «Modifica e rinvia» | eseguito, motore vero | **rotto**, R1 |
| 2 | «Ferma» su una modifica già salvata, prima della prima parola | eseguito | **rotto**, R1 (c'era già) |
| 3 | «Ferma» mentre si salva, poi la scrittura fallisce, chat salvata | eseguito, motore vero | **rotto**, R2 |
| 4 | Lo stesso in una chat nuova | eseguito, motore vero | **rotto**, R2 |
| 5 | «Ferma» fra l'errore pubblicato e la chiusura del posto | eseguito, runtime | **rotto**, R2 |
| 6 | «Continua in PampAI» verso la chat con la domanda non partita | eseguito, pagina vera | **rotto**, R3 |
| 7 | Tutte le opzioni tornano riaprendo la chat | eseguito, pagina vera | **rotto** per il plugin, R4; le altre tornano |
| 8 | Modifica non partita e rimandata: è ancora una versione? | eseguito, pagina vera | **rotto**, R5 |
| 9 | Modifica non partita di una domanda con foto | eseguito, pagina vera | **rotto**, R5 |
| 10 | Chat cancellata con la notifica già nella tendina | eseguito, runtime | **rotto**, R6 |
| 11 | «Ferma tutto» con una domanda in partenza e una in coda | eseguito, runtime | le perde, R7 (dichiarato) |
| 12 | Altra chat toccata appena la domanda torna nel campo | eseguito, pagina vera | la perde, R8 (dichiarato) |
| 13 | Recupero dentro l'aggiornamento della traccia | eseguito, runtime | stato vecchio, R9 |
| 14 | Cambio pagina fra l'errore e la chiusura del posto, poi ritorno | eseguito, pagina vera | regge: pallino, campo giusto, nessuna bolla vecchia |
| 15 | Doppio «Ferma» e X insieme | eseguito, runtime | regge: una copia sola |
| 16 | «Ferma» e subito lo stesso invio | eseguito, runtime | regge: parte una volta, dopo la chiusura del primo |
| 17 | Due chat falliscono insieme | eseguito, runtime | regge: ognuna riprende la sua |
| 18 | Parole dettate prese dopo una risposta a voce | eseguito, runtime | regge: la lettura non riparte |
| 19 | 32 protezioni tolte | eseguito | 21 viste, 11 no, vedi sopra |
| 20 | «Ferma» prima che il servizio prenda il turno | letto | regge: torna nel campo, `attach` rifiuta |
| 21 | Fallimento della prima con altre in fila nella stessa chat salvata | letto, e prove esistenti | regge: le altre partono, nessuna copre la bozza |
| 22 | «Rigenera» fermata o fallita prima del salvataggio | letto, e prova esistente | regge: niente torna nel campo, la domanda è già in Room |
| 23 | Chat cancellata mentre la domanda si salva | letto | regge: la cancellazione aspetta la fine del turno |
| 24 | Riga della chat creata e poi «Ferma» | letto | regge: resta una riga senza messaggi, tolta all'avvio |
| 25 | Chat temporanea nuova che non parte | letto | la domanda resta nella bolla con l'errore (dichiarato) |
| 26 | Pop-up e voce: domanda del pop-up fra le «Non inviate» della chat | letto | regge: vale solo per la chat dell'app |
| 27 | Riprovo da solo su una risposta vecchia dopo un fallimento prima del salvataggio | letto | regge: parte solo se l'ultima risposta è fallita e l'errore è un limite |
| 28 | Rotazione o pagina ricreata con una domanda non partita | letto | regge: sta nel runtime finché la pagina non torna davanti |
| 29 | Processo ucciso con domande non partite o in coda | letto | si perdono (dichiarato); la notifica apre la chat senza testo |
| 30 | Cassetto chiuso: «Impostazioni» sposta l'avviso? | letto nell'engine | regge: i pezzi fuori dalla colonna dell'avviso non contano |
| 31 | `controllo` nell'app pubblicata | letto | no, vive solo in `diProva` |
| 32 | Schema Room, manifest, permessi, `engine`, testi nei registri | differenza letta | nessun cambio, nessun testo di chat nei registri |

## Che cosa non ho potuto verificare
- Niente tablet, telefono o emulatore: lampeggio, salita, avviso, notifiche e voce vera non li ho visti.
- Quanto dura sul tablet la finestra del salvataggio di R1 e R2. Nelle prove l'ho tenuta aperta io.
- Suite completa, lint e build: ho lanciato prove mirate e i sei pacchetti detti sopra. Le 2.673 prove verdi sono del report.
  Sul codice pulito ho rilanciato da sola `EmptyPageTest`: 37 su 37.
- Che R2 sia un peggioramento per le chat nuove: letto in `c1fe9477`, non rieseguito lì.
- Le righe segnate «letto» sono ragionamenti sul codice.

## Che cosa guardare sul tablet
1. Prima domanda di una chat nuova, più volte: niente saluto che torna, niente pagina bianca, una salita sola.
2. «Modifica e rinvia» e subito «Ferma», prima della prima parola: dov'è finito il testo corretto?
3. Copione `controllo` in una chat salvata: testo, foto e opzioni nel campo, avviso leggibile (dura 3,5 s per due frasi).
   Ripetere con un plugin scelto e da un'altra chat.
4. Con `controllo` attivo, «Ferma» mentre la domanda è ferma.
5. Quarta chat: la bolla «In coda» sale all'invio e non risale alla partenza.
6. «Aria ha risposto in …» col campo basso, con foto e più righe, con la tastiera, in orizzontale, e col cassetto aperto.
7. Notifica senza segni; aprire PampAI dall'icona, cancellare quella chat e guardare la tendina.
8. Pop-up: parole dal vivo toccate mentre Aria leggeva, poi annullo.

Le modifiche di prova sono state tolte tutte. Resta solo questo verbale.

## Confronto col report e coi verbali precedenti (letti dopo)

- **R1, R2, R3, R4 e R6 non ci sono** né nel report né nei verbali.
- **Non sono d'accordo con la riga R2 del report:** «prima della scrittura la domanda torna nel campo e non si scrive, dopo
  resta nella chat». Non vale per una modifica, che dopo viene cancellata, né se la scrittura fallisce.
  `stopWhileSavingInSavedChat` prova solo una domanda normale e una scrittura che riesce.
- **Non sono d'accordo con la riga R1 del report** dove dice che la coda tiene «opzioni»: le tiene, ma la pagina perde il
  plugin. `savedFailuresWaitInTheirChat` guarda allegati, profondità e provenienza, non il plugin né la pagina.
- **R5** è dichiarato fra i limiti. Lo tengo «da correggere» perché il punto 1 nomina gli allegati.
- **R7, R8 e la morte del processo** sono dichiarati: per me sono decisioni di Alessio, non difetti di questa differenza.
- **«Guardia»:** il report dà `firstQuestionNeverBlinks` come prova del lampeggio. Lo vede se manca la protezione di
  `throttledState`, non se manca quella di `ChatViewModel.state`, che il report indica come causa.
- **Rispetto alla verifica 4:** chiusi R3, R4, R5 e R6 di quel verbale. R1 è chiuso per il caso comune. R2 è chiuso per il
  doppione, e lascia i due casi opposti, in cui la domanda sparisce.
- **Gli otto obiettivi:** 1 raggiunto in parte (R3, R4, R5); 2 no (R1, R2); 3, 4, 5 e 8 sì nelle prove; 6 sì nelle prove, con
  R11 da guardare; 7 in parte (R6).
