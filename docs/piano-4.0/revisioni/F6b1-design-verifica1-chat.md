# F6b1 · ramo `design/aria-minimale` · verifica 1, lato chat

Intervallo `cf8bae2..c200040` (escluso il merge di documenti `d762b09`). Lavoro solo di lettura: niente build, niente
prove eseguite, niente dispositivo. Le righe si riferiscono a `c200040`.

## Verdetto: **UNISCE**

Nessun rilievo bloccante. Il rilievo 1 è da correggere prima del collaudo sul telefono, perché cambia un comportamento
della .6b1. Gli altri sono note.

Controlli senza rilievi:

- **Room e permessi.** Nessun file di `core-assistant/` o di `app/` è cambiato. Lo schema Room resta alla v14, e manifest
  e permessi sono invariati. L'unico asset nuovo è `licenses/lobe-icons.txt`.
- **Bozza e modifica.**
  - `composerEpoch` è salvato in `SavedStateHandle` e la bozza usa `key(epoch)`, quindi la bozza di una chat non passa a
    un'altra.
  - La modifica salva solo gli id e si ricollega alla domanda con `Edit.resolve`. Aprire le impostazioni durante una
    modifica non trasforma più la correzione in una domanda nuova.
  - Se la domanda non è più nel ramo visibile, l'invio si ferma e la bozza resta nel campo.
- **Cronologia.**
  - La pagina intera e il cassetto si scambiano quando cambia la larghezza (`HistoryLayoutEffect`).
  - Un risultato arrivato in ritardo non cambia la chat, grazie al controllo `currentBackStackEntry === historyEntry`.
  - I risultati di ricerca delle chat cancellate vengono filtrati, sia nell'elenco sia in `openHit`.
- **Menu «+».**
  - Si chiude quando cambia la chat: `remember(composer)` dipende dalla generazione della bozza.
  - Il popover è parallelo, quindi la bozza resta in vista e accessibile.
  - Il primo tocco fuori dal menu viene consumato e non invia (c'è una prova su Invio).
  - La larghezza di 356 dp viene ridotta dall'engine ai margini della finestra.
- **Invio.** Il disco è di 34 dp, l'area di tocco resta di 48 dp. `fluidPressable` usa `clickable`, quindi l'etichetta
  viene unita al tasto e il tasto è raggiungibile da tastiera.
- **Riduci animazioni.** È rispettato in tutte le animazioni nuove: comparsa, unione del campo con il microfono, tinta,
  rotazione del «+», pagine del menu, barra del contesto e riga delle azioni.
- **Regressioni della .6b1.** Le vibrazioni (`ReplyHaptics`), il seguito dello scorrimento (`ChatFollow`), la riga di
  stato e i tasti degli errori non sono cambiati. La riga delle azioni nascosta vale solo per le risposte concluse,
  riuscite e senza versioni, come chiesto da Alessio.

---

## Rilievi

### 1. Sul telefono, aprire «Conversazioni» ferma la chat e cancella il riprovo automatico (**da correggere**)

- **Dove**:
  - `PampaiRoot.kt:248-252` e `262-285`: sul telefono la cronologia ora è una rotta del `NavHost`.
  - `chat/ChatRoute.kt:138-148`: l'osservatore `ON_STOP` sul ciclo di vita della voce del back stack.
  - `chat/ChatViewModel.kt:995-1001`: `onChatHidden`.
- **Cosa succede.**
  - Nella .6b1 il telefono apriva il cassetto sopra la Home, senza navigare.
  - Ora `navigate(Routes.History)` porta la voce Home a `CREATED` quando la transizione finisce (`FluidNavHost` chiama
    `onTransitionComplete`). Scatta `ON_STOP`, quindi `onChatHidden(changing = false)`.
  - Le conseguenze sono quattro: `retryClock.cancel()` (non `hold()`), `queuedAdmission.cancel()`,
    `voicePreparation.cancel()` e `textPreparationGeneration++`.
  - Al ritorno, `onChatVisible()` chiama `retryClock.resume()`, che dopo un `cancel()` non fa nulla.
- **Scenario.**
  1. Aria risponde con un limite temporaneo. Sotto la risposta compare «Riprovo fra 40 s · Annulla».
  2. Alessio tocca la freccia per guardare un'altra chat, non la apre e torna indietro.
  3. Il conto è sparito e la domanda non verrà riprovata da sola.
  4. Sul tablet, con il cassetto, lo stesso gesto lascia il conto attivo. Lo stesso gesto ha quindi esiti diversi sui due
     dispositivi.
- **Correzione possibile.** Trattare la rotta `History` come il cambio di configurazione, cioè con `hold()` invece di
  `cancel()`, oppure non fermare la chat quando la rotta in cima è `Routes.History`.
- **Prova mancante.** `historyBackKeepsDraftButNewChatClearsIt` controlla solo la bozza, non il conto né la coda.
- **Sicurezza: alta.** La catena è letta nel codice. Che la voce scenda a `CREATED` l'ho dedotto da `FluidNavHost.kt:228`
  e dal comportamento standard di Navigation, senza eseguirlo.

### 2. Il pannello del «+» o del contesto può coprire la bozza in orizzontale con la tastiera aperta (**nota**)

- **Dove**: `chat/ComposerPopover.kt:56-73`, in particolare la riga 62.
- **Cosa succede.** Se sopra la barra mancano almeno 2 × 48 dp fino a `safeTop`, il pannello si appoggia sopra il tasto
  «+» (`button.top`) invece che sopra la barra (`bar.top`). Siccome il «+» sta in fondo alla riga (`Alignment.Bottom`),
  con quattro righe di bozza il pannello finisce sopra le prime righe del testo.
- **Scenario.** Telefono in orizzontale, circa 360 dp di altezza, tastiera aperta di circa 180 dp e quattro righe di bozza.
  Il bordo alto della barra cade intorno a 60-90 dp, sotto la soglia di 40 + 96 dp. Il «+» apre il pannello sopra le
  righe che Alessio sta scrivendo. Lo spazio manca davvero, ma la richiesta era che la bozza restasse in vista.
- **Prova.** `raisedComposerKeepsMenuAboveField` simula con `lift = 24` su 340 dp, senza tastiera (Robolectric non ha IME).
  In quella geometria passa dal ramo `bar.top`. Il caso con la tastiera non è verificato, anche se il documento
  `aria-menu-impostazioni.md` lo dà per provato («pannello sopra quattro righe di bozza in orizzontale»).
- **Sicurezza: media.** È un calcolo fatto leggendo il codice, da confermare sul telefono.

### 3. Il pannello del contesto non si chiude quando cambia la chat (**nota**)

- **Dove**: `chat/ContextRing.kt:132` e `146-149`.
- **Cosa succede.** `open` è un `remember` senza chiave. Il menu «+» invece dipende dalla generazione della bozza.
- **Scenario.** Il pannello del contesto è aperto e arriva una richiesta da fuori: una notifica o la scorciatoia
  «Ultima» porta un'altra conversazione con messaggi. L'anello resta composto, quindi il pannello resta aperto e mostra
  i numeri della nuova chat senza che Alessio l'abbia chiesto.
- **Gravità bassa.** Con il dito non si può cambiare chat a pannello aperto, perché il primo tocco fuori lo chiude.
- **Sicurezza: media.** Il codice è letto. Lo scenario della notifica con l'app davanti è dedotto.

### 4. Le prove nuove non misurano tutto quello che dicono (**nota**)

- **`ChatPageTest.kt:110` `editingSurvivesHistoryAndSettings`.**
  - Prova solo andata e ritorno del `Saver` di `ComposerState`.
  - Non apre le impostazioni e non torna indietro con `ChatRoute`.
  - Non verifica che l'invio chiami `editAndResend` invece di `send`.
- **`ChatPageTest.kt:125` `historyBackKeepsDraftButNewChatClearsIt`.** Non prova la scelta di un'altra conversazione
  dalla pagina, cioè la generazione che cambia mentre la Home è sotto.
- **`ChatPageTest.kt:166` `composerLeavesRoomForHomeGesture`.**
  - Gira in una finestra senza barre di sistema, quindi verifica solo 12 + 8 dp.
  - Non verifica l'unione `navigationBars ∪ mandatorySystemGestures` né lo spazio a tastiera aperta.
  - Il documento lo dichiara.
- **Comportamenti senza prova:**
  - la tinta di tutta la barra quando c'è da inviare, anche con i soli allegati, e il ritorno neutro;
  - l'apertura della riga delle azioni con un tocco del dito (esiste solo la prova con la tastiera fisica);
  - un link o un chip dentro la risposta che non deve aprire la riga, chiesto in `aria-minimale.md`;
  - il ritiro dell'etichetta del «+» quando il menu è aperto (rilievo 5).
- **Sicurezza: alta.** Ho letto le prove.

### 5. Accessibilità del «+» e dei pannelli paralleli (**nota**)

- **Dove**:
  - `chat/ChatComposer.kt:309-318`: il «+»;
  - `chat/ComposerPopover.kt:74-83`: i pannelli.
- **Etichetta.** A menu aperto il «+» ruota e diventa la chiusura, ma l'etichetta resta «Allega o scegli» e non c'è uno
  stato «aperto». TalkBack non dice che lo stesso tasto adesso chiude.
- **Ordine dei pannelli.** I pannelli sono in modalità `Parallel`, lasciano il fuoco nel campo e la pagina resta
  accessibile. Il loro contenuto vive nell'host alla radice, quindi arriva per ultimo nell'ordine di lettura e nel
  giro con Tab. Scenario: chi usa TalkBack apre il «+», sente il titolo del pannello e scorre a destra. Arriva al campo e
  agli altri elementi della pagina prima di Fotocamera, Foto e File.
- **Tocco consumato.** Con TalkBack, il doppio tocco su un elemento fuori dal pannello viene consumato per chiuderlo, come
  il primo tocco fuori.
- **Sicurezza: bassa-media.** L'ordine è dedotto dalla struttura e non è verificato con TalkBack.

### 6. Il comando del modello nella barra in alto è alto 46 dp (**nota**, confine con l'altro revisore)

- **Dove**:
  - `chat/AssistantControls.kt:28`: `heightIn(min = FluidMetrics.GlassButtonLens)`, cioè 46 dp;
  - `chat/ExactModelPicker.kt:118-122`.
- **Cosa succede.** Nel riquadro della barra `width = 108/156 dp` (`ChatRoute.kt:371-379`), il tocco verticale è di
  46 dp. Al 200% il nome si riduce a pochi caratteri con i puntini. TalkBack riceve comunque il nome intero.
- **Sicurezza: bassa.** Non ho verificato se l'elemento della barra dell'engine aggiunge un'area di tocco intorno.

### 7. Due tocchi rapidi su Invio annullano l'invio appena partito (**nota**, c'era già nella .6b1)

- **Dove**: `chat/ChatComposer.kt:283` e `294`, insieme a `AssistantComposer.kt:272-273`.
- **Cosa succede.** Il primo tocco avvia la preparazione e il comando diventa Stop nello stesso punto. Il secondo tocco
  arriva sullo stesso bersaglio, che ora ha la stessa identità per scelta, e chiama `preparation?.cancel()`. La domanda
  non parte e la bozza resta.
- **Perché è solo una nota.** Nella .6b1 succedeva lo stesso con il tasto Stop separato, e non si perde testo. Il
  bersaglio fisso lo rende più probabile con chi tocca due volte per abitudine.
- **Sicurezza: media.** Dipende da quanto dura `send`, cioè `preflight`.

### 8. La freccia della chat e il gesto Indietro vanno in direzioni opposte (**nota**, di progetto)

- **Dove**: `chat/ChatRoute.kt:366`.
- **Cosa succede.** Sulla Home la freccia «indietro» (`ArrowBackIosNew`, «Conversazioni») apre la cronologia, mentre il
  gesto Indietro di sistema esce dall'app. Nella pagina Conversazioni, invece, Indietro torna alla chat.
- **Scenario.** Alessio vede la freccia, usa il gesto Indietro aspettandosi le conversazioni ed esce da PampAI.
- **Non è un difetto del codice.** Lo segnalo perché il brief chiede di controllare il gesto Indietro predittivo.

### 9. La risposta intera diventa un solo elemento per TalkBack (**nota**)

- **Dove**: `chat/ChatMessages.kt:334-344`.
- **Cosa succede.** `Modifier.clickable` su tutta la `FluidAssistantBubble` unisce i discendenti che non sono tasti. Lo
  conferma la correzione in `ModelTip.kt`, che ha dovuto aggiungere `mergeDescendants` per restare separato.
- **Effetto.** Testo, passaggi, note dei ricordi e riga di stato della risposta vengono letti come un blocco unico con
  l'azione «Mostra azioni». La lettura per paragrafi resta possibile con la granularità di TalkBack, ma il nodo è molto
  lungo nelle risposte estese.
- **Sicurezza: media.** È dedotto dalla semantica standard di `clickable`. Non ho controllato com'era già fatta la bolla
  dell'engine.

---

## Cosa non ho potuto verificare

- La resa reale del margine di 20 dp con gli inset dell'S25.
- La tastiera vera e il gesto Indietro predittivo.
- Il contrasto della tinta al 16% sul vetro in movimento.
- L'ordine di TalkBack.

Servono il telefono o l'emulatore, esclusi da questo incarico.
