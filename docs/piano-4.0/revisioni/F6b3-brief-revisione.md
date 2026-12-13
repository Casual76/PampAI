# Revisione del brief F12.pampai.6b3 «La domanda e lo scorrimento»

- **Cosa ho letto:** `docs/piano-4.0/F6b3-brief.md` (bozza, `main @ 9458644`, 977 righe, tutto), l'estratto
  `D:\pampai-build\engine-anteprima\api-6b3.md` («EST», tutto), la sezione «F12.pampai.6b3» e i §§ 3.3, 3.4, 6 di `piano.md`,
  `03-piano-chat-moderna.md` (C2, C5, C6, C11, § 3), `decisioni-chat-9-12.md`, `aria-minimale.md`, `brief-comune.md`,
  `F6b2-report.md` (§§ 10.10, 11.6, 13.6, 14), `F6b1-report.md` (§ 18.8 e le righe citate) e i verbali di `revisioni/` con
  note per la `.6b3`.
- **Cosa ho controllato nel codice:** l'engine R36 in `engine/` (`9ef28de4`) e il codice di PampAI su `main` (identico a
  `2712adb`: fra `2712adb` e `9458644` cambiano solo documenti). Solo lettura: niente build, niente prove, niente dispositivi.
- **Le citazioni:** tutte le righe della R38 citate dal brief tornano con l'estratto (FFB, FQ, BUB, FAM, CP, ORC, AST, CONV,
  i commit `a6e959b1`, `dc1dc4b6`, `8d491636`, `804d016e`, `a91df67f`). Le righe di PampAI e della R36 che ho controllato
  esistono e dicono quello che il brief dice, salvo i punti sotto. Tutte le classi di prova del § 9 esistono.

## Verdetto: **PRONTO CON CORREZIONI**

Il perimetro è quello del piano (C11, C2, C5, C6, l'ordine sotto la risposta). Niente della `.6c` né della `.8a`. DC-1…DC-4
sono rispettate. Le tappe 1–4 non usano API della R38, e la tappa 5 dice chiaramente di fermarsi. Non c'è niente da rifare.
Ci sono però dieci punti da correggere prima di consegnare il brief. Senza quelle correzioni, chi lo segue alla lettera
rischia:
- di rompere la regola della `.2a` sul prompt fermo;
- di togliere o tenere il recupero di `ChatFollow` in base a prove che non misurano P-67;
- di non poter scrivere metà delle prove del § 9.7;
- di perdere la codina della domanda senza che nessuno lo decida.

---

## Rilievi

### 1. La riga del prompt dipende da fatti che cambiano a ogni domanda — **da correggere**

- **Dove:**
  - § 3.1, righe 396–398: «la regola si guarda due volte: prima del turno, coi fatti (interruttore, superficie, modo, blocco,
    allegati, condivisione, altra app) per decidere `AskInput.followUps` e la riga del prompt»;
  - § 3.3, righe 437–438: `followUps = FollowUpPolicy.beforeTurn(…)` nel `PromptContext`.
- **La prova:**
  - `C/prompt/PromptBuilder.kt:58` dice «[system] fermo per la conversazione», e `:84–86` elenca cosa il prompt di sistema
    non contiene mai: «lo schermo, gli allegati, …, il telefono bloccato»;
  - gli allegati (`history.parts`) e la condivisione non confermata (`isShareUnconfirmed`, `AssistantEngine.kt:689`) cambiano
    da una domanda all'altra nella stessa chat.
  - Così una foto mandata a metà chat toglie la riga e rompe la cache del fornitore due volte: quando la riga sparisce e
    quando torna. Il brief stesso, alle righe 428–430, dice che la riga dipende solo da cose «che cambiano di rado».
  - In più, se la riga c'è e `AskInput.followUps = 0`, il modello scrive i `[[segue:…]]` e nessuno li separa (vedi
    rilievo 6).
- **Correzione:**
  - La riga del prompt e `AskInput.followUps` dipendano solo dai fatti stabili: `AVAILABLE`, l'interruttore,
    `surface == APP` e `mode == TEXT`.
  - Gli allegati, la condivisione, l'altra app, le letture esterne e il turno privato passano tutti nel controllo dopo il
    turno (`afterTurn`), che butta i seguiti.
  - Una prova: nella stessa chat, una domanda con allegato e una senza danno lo stesso prompt di sistema.
- **Sicurezza:** alta.

### 2. La prova che decide P-67 è sbagliata — **da correggere**

- **Dove:** § 2.5, righe 327–332, e § 9.7.8.
- **La prova:**
  - Le prove elencate sono `engineStopKeepsPosition`, `userStopAfterGrowthStays`, `quickTouchDuringDescent` e
    `dragDuringDescentStays` (`ChatFollowTest.kt:186–194`). Tutte passano da `stopDescent`, che controlla
    `log.none { it.startsWith("torna in fondo") }` (`:170`): controllano che il recupero **non** scatti. Col recupero spento
    passano per forza, quindi non dicono niente su P-67.
  - Le prove che misurano il residuo sono `growthDuringAnimatedScrollEndsAtBottom` (`:105–121`) e
    `growthWithKeyboardSlotReachesEnd` (`:123–139`).
  - La prima è proprio il caso «la frase d'errore e due file di tasti» (KDoc a `:101–104`), cioè la domanda E-10.
  - La seconda controlla la riga del registro di PampAI `torna in fondo da distanza=80dp` (`:136`), quindi col recupero
    spento cade sempre.
  - Seguita alla lettera, la regola del brief («se una cade, il recupero resta») lascia sempre il recupero.
- **Correzione:**
  - Per decidere, col recupero spento, servono le due prove di crescita.
  - Nella seconda, al posto della riga del registro si controlla `distance() == 0` e `scroll.follow`.
  - Le quattro prove `stopDescent` restano, ma solo come prove che il recupero non scatta.
  - La crescita va rifatta anche dentro un `fluidChatTurn`, perché ora è quello l'item che cresce.
- **Sicurezza:** alta.

### 3. Metà delle prove del § 9.7 non si possono fare sulla pagina vera, e il brief non dice come farle — **da correggere**

- **Dove:** § 9.7.3–9.7.7, 9.7.10, righe 745–761; § 2.6, righe 346–349.
- **La prova:**
  - Sulla R36 la pagina intera non si pilota in Robolectric: cade in `FluidFollowBottom.jumpToEnd` con
    «performMeasureAndLayout called during measure layout» (`F6b2-report.md:1230`). Per questo `ChatPageTest` ha solo una
    prova sul sorgente (`followBottomRunsOnTheScreenList`, `ChatPageTest.kt:299–308`).
  - Il brief tratta il problema solo per le prove di N-T3 (E-9, § 2.6). Ma la domanda in cima, la domanda lunga, la
    risalita, la pillola, `questionOnTopWithKeyboard` e la rotazione hanno bisogno dello stesso seguito vero.
  - In più Robolectric non fa salire la tastiera (KDoc di `keyboardItemLastAndWithoutSemantics`, `ChatPageTest.kt:311–314`).
    `questionOnTopWithKeyboard` e «la pillola sopra la tastiera» (§ 9.7.6) vanno quindi simulate: con un item di altezza
    fissa come `ChatFollowTest` (`keyboardSlot`, `:69–76`), o con gli inset finti di `ComposerTestHost`.
- **Correzione:** aggiungere al § 9.7 il ripiego già usato per N-T3.
  - Se dopo la tappa 5 la pagina non si pilota, le prove 3–7 e 10 girano su una lista di prova coi pezzi veri:
    `fluidChatTurn`, `FluidFollowBottom`, `ChatJumpButton`, l'item della tastiera di altezza fissa.
  - Una prova sul sorgente controlla che la pagina usi quei pezzi.
  - Il brief scrive anche come si simula la tastiera.
- **Sicurezza:** alta.

### 4. Il tag sul `modifier` non trova la bolla, e la prova del colore non prova niente — **da correggere**

- **Dove:** § 1.1, righe 175–178; § 9.6.4.
- **La prova:**
  - In `FluidUserBubble` il `modifier` va sulla `Column` esterna, `modifier.fillMaxWidth()`, che contiene anche `below`
    (R36 `FluidChatBubbles.kt:148`). La forma visibile è una `Column` interna senza modificatore dell'app (`:152–160`).
    L'estratto non dice che nella R38 sia cambiato (i parametri nuovi sono «aggiunti in coda», EST:109).
  - Un `QUESTION_BUBBLE_TAG` sul `modifier` misura quindi tutta la riga, `below` compreso. Così cadono:
    - `userBubbleSameActionsShapeAndWidth`, che controlla una larghezza ≤ 86 % (`ChatBubblesTest.kt:83–84`);
    - `pencilSitsBelowOnlyOnLastQuestion`, che controlla `pencil.top >= bubble.bottom` (`:129–130`);
    - la misura della matita entro 2 dp dal bordo della bolla (§ 7, nota 17).
  - «Il colore lo leggono da `AriaQuestion.colors()`»: confrontare il colore con la funzione che lo produce è un giro a
    vuoto. Oggi `neutralQuestionKeepsItsSurfaceAboveGlass` legge il colore disegnato attraverso la semantica
    (`AriaUserBubble.kt:65`).
- **Correzione:**
  - La bolla si trova dal nodo che porta le azioni personalizzate (Copia, Modifica e rinvia), cioè la `Column` interna con
    `customActions`, oppure dal genitore del nodo del testo. Se nella R38 non c'è un modo stabile, lo si scrive come nota per
    l'engine.
  - Il colore si misura sui pixel al centro della bolla (`captureToImage`, come le catture del § 1.2).
- **Sicurezza:** alta per la R36; media per la R38, che l'estratto non mostra dentro.

### 5. La codina della domanda sparisce, e il § 11.2 dice che non deve regredire — **da correggere**

- **Dove:**
  - § 1.2, righe 193–195: «se la bolla dell'engine dipinge la codina, bene; se no, è una differenza»;
  - § 13, Q-1 A: «la codina che sporge se l'engine la disegna»;
  - § 11.2, riga 910: «la domanda neutra a destra con la coda».
- **La prova:**
  - L'estratto risponde già: «In tutti gli altri casi la bolla è `background(color, shape)`» (EST:107). Il pennello che
    dipinge oltre l'angolo c'è solo per il vetro (`questionSurface`, con `glass = true`).
  - La codina di oggi è un disegno fuori dalla forma (`questionTail`, `AriaUserBubble.kt:89–103`). Dall'esterno non si
    rifà, perché il `modifier` copre tutta la riga (rilievo 4).
  - Con `TailShape` resta solo l'angolo di 6 dp.
- **Correzione:**
  - Il brief dica che con Q-1 A la codina si perde finché l'engine non la dà.
  - La perdita va scritta come eccezione accettata al § 11.2, con la richiesta all'engine (la «P-…» della codina) fra le
    note per l'engine del § 12.
  - L'orchestratore conferma con Alessio sulle catture del § 1.2. In alternativa si tiene `AriaUserBubble` come ripiego,
    ma questo va contro «niente ripieghi»: va deciso, non lasciato al caso.
- **Sicurezza:** alta che l'engine non la disegni (EST:107). La scheda parla di un «raccordo da 6 dp» (EST:196): è
  ambiguo, quindi lo si ricontrolla nella tappa 5.

### 6. I `segue` possono finire fra i chip d'azione o restare nel testo salvato — **da correggere**

- **Dove:** § 3.5, righe 464–467 (E-5); § 14, E-6; § 9.8.1–2.
- **La prova:**
  - `KnownTypes` contiene `segue` (CP:53) e `AskInput.chipTypes` lo usa di serie (EST:224).
  - `effectiveTypes` «con `followUps > 0` aggiunge sempre `segue`» (EST:252). Con `followUps = 0` l'estratto non dice dove
    finisce un `segue`.
  - Il brief propone di far accettare `segue` ad `AriaChips.accepts` (`C/prompt/AriaChips.kt:16–20`). Ma `accepts` è il
    filtro dei chip d'azione per tutte le superfici (`AssistantEngine.kt:875`).
  - Se con `followUps = 0` il parser mette i `segue` nei `chips`, sull'overlay, a voce o con un allegato un `[[segue:…]]`
    diventa un chip d'azione. `afterTurn` guarda solo `result.followUps`.
  - Le prove guardano solo `followUps` vuoto (§ 9.8.2): non guardano `chips`, né il testo salvato in Room. Per esempio
    `[[segue:Nel mezzo]]` del copione: se resta nel testo, «Copia», «Leggi» e il file di «Condividi» lo portano fuori,
    perché su una risposta riuscita `AriaCopy.of` dà `message.text` così com'è (`F/chat/MarkdownLite.kt:47–50`).
- **Correzione:**
  - Qualunque sia la risposta a E-5 ed E-6, la funzione del § 3.5 dopo l'orchestratore toglie sempre i `segue` da
    `result.chips`.
  - `AriaChips.accepts` accetta `segue` solo se serve davvero (lo dice la prova sul motore vero).
  - § 9.8.1 e § 9.8.2 controllano anche:
    - `chips` senza `segue`, in Room e nel `Done`;
    - il testo salvato senza `[[segue:` fuori dal codice.
- **Sicurezza:** media. Dipende dal codice di `parse`, che l'estratto non mostra.

### 7. Un invio con Aria al lavoro chiama `revealTurn` su un turno che non c'è — **da correggere**

- **Dove:** § 2.3, tabella, riga 291 (invio dal campo) e riga 292 («Modifica e rinvia»); riga 298: «Solo se la domanda è
  stata accettata».
- **La prova:**
  - `ChatViewModel.send` torna `true` anche quando mette la domanda in coda:
    `if (runtime.isBusy) queue.value = queue.value + question` (`ChatViewModel.kt:1084`), poi `return true` (`:1091`).
    `editAndResend` fa lo stesso (`:1745–1747`).
  - Con Aria al lavoro la chiave `turnKey(foglia)` è quella del turno che nascerà dopo la risposta in corso. Con E-1 la
    chiamata aspetta 600 ms e si perde. Se invece `revealTurn` accetta una chiave futura, sposta la lista quando la coda
    parte, anche se chi legge è risalito.
  - Questo va contro la riga della coda (riga 296: «solo se `scroll.following.value` è vero»).
- **Correzione:**
  - All'invio si chiama `revealTurn` solo se la domanda è partita subito, non in coda. Per saperlo, `send` ed
    `editAndResend` dicono se l'hanno messa in coda, oppure si legge `runtime.isBusy` prima.
  - Le domande in coda seguono solo la riga dedicata della tabella.
  - In § 9.7.3 si aggiunge: «un invio con Aria al lavoro non chiama `revealTurn`».
- **Sicurezza:** alta.

### 8. `fluidChatTurn` non ha `contentType` — **da correggere**

- **Dove:** § 2.2, riga 270: «`contentType = "turno"`».
- **La prova:** la firma è `fun LazyListScope.fluidChatTurn(scroll: FluidChatScroll, key: Any, content: @Composable
  ColumnScope.() -> Unit)` (EST:51, FFB:358). Non c'è un parametro `contentType`.
- **Correzione:** togliere `contentType`, o scriverlo come domanda all'engine (E-3). Chi implementa non deve inventarselo.
- **Sicurezza:** alta.

### 9. I due movimenti istantanei «devono essere verdi», ma senza un piano se non lo sono — **da correggere**

- **Dove:** § 2.5, righe 333–336; § 9.7.8.
- **La prova:**
  - Sulla R36 i due casi cadevano perché lo spostamento si chiude fra due campioni (`F6b1-report.md:1134–1148`).
  - L'estratto non dice che la R38 li copra. Aggiunge invece `requestReadingPosition(index, scrollOffset)` che «sospende il
    seguito» (EST:46). Fa pensare che un salto voluto dall'app debba passare di lì.
  - `performScrollToIndex` è l'azione di TalkBack, non dell'app. Il brief non cita `requestReadingPosition`, e non dice cosa
    fare se le due prove restano rosse.
- **Correzione:**
  - Se restano rosse sull'anteprima, si scrivono nel report con il registro, come nota per l'engine accanto a E-10. Non
    bloccano la tappa 7, e restano escluse dal totale come oggi.
  - Nel § 2.5 una riga su `requestReadingPosition`: PampAI non fa salti suoi, quindi oggi non serve. Se un ripiego di
    PampAI salta, passa di lì.
- **Sicurezza:** media.

### 10. Il passo T6 del Tab non distingue la chat fissata dalla più recente — **da correggere**

- **Dove:** § 10.2, T6, riga 837.
- **La prova:**
  - I passi T1–T5 non creano mai una seconda chat: T2 parte da «Chat nuova» (T1), poi T3, T4 e T5 non dicono di aprirne
    un'altra.
  - Se c'è una chat sola, «la prima chat di prova» fissata è anche la più recente, e «apre la più recente, non la fissata»
    passa comunque.
- **Correzione:**
  - Il copione apre una chat nuova almeno una volta, per esempio T3 su una chat nuova.
  - In T6 si fissa quella **più vecchia** e si controlla che «Riprendi» apra l'altra (titolo nella barra o primo
    messaggio nella cattura C13).
- **Sicurezza:** alta.

### 11. Il recupero di `ChatFollow` può tirare giù la domanda in cima — **nota**

- **Dove:** § 2.5; § 9.7.3.
- **La prova:**
  - `FollowAtRestRule.shouldReturn` chiama `list.jumpToEnd()` dopo una discesa che si ferma col seguito acceso
    (`ChatFollow.kt:66–70`, `:143–152`).
  - `revealTurn` è una corsa animata. Se a fine corsa `distanceToEnd()` è sopra 48 dp (per esempio per lo spazio libero o
    per l'item della tastiera), il recupero porta in fondo e la domanda esce dalla cima.
- **Correzione:** le prove della domanda in cima (§ 9.7.3–4, 7) girano con `ChatFollow` così come è nella pagina, recupero
  compreso, finché non si decide se toglierlo. L'ordine lo dice il § 2.5.
- **Sicurezza:** media.

### 12. Il limite «due o tre» di DC-2 non c'è nel filtro — **nota**

- **Dove:** § 3.2, riga 417 (`COUNT = 3`, nessun minimo); § 3.6, righe 480–483.
- **La prova:**
  - DC-2: «due o tre» (`decisioni-chat-9-12.md:10`).
  - Dopo il filtro può restarne uno solo. Con tre chip d'azione se ne vede comunque uno solo (lo dice il brief).
- **Correzione:** decidere e scrivere [O] se uno solo si mostra. Per esempio: meno di due dopo il filtro → nessuno, perché
  vale come «nessun passo utile». La fila corta con tre chip d'azione resta com'è.
- **Sicurezza:** alta che manchi, bassa su cosa sia giusto.

### 13. Le parole «Mostra tutto» vengono da `FluidChatStrings` di serie, non da quelle di PampAI — **nota**

- **Dove:** § 1.1, tabella; § 1.3, righe 209–210.
- **La prova:**
  - La coda passa `strings = AriaChatStrings` (§ 1.6, riga 234; oggi `ChatMessages.kt:241`).
  - `FluidUserBubble` non lo passa: il valore di serie è `FluidChatStrings.of(fluidLanguage())` (EST:123).
  - `AriaChatStrings` (`F/chat/AriaStrings.kt:24–30`) è un'istanza a parte.
- **Correzione:**
  - Aggiungere `strings = AriaChatStrings` alla tabella del § 1.1, per tutti e quattro i punti.
  - La prova legge le parole da `AriaChatStrings`.
- **Sicurezza:** alta.

### 14. `scroll.positioned` non è nell'estratto — **nota**

- **Dove:** § 2.4, riga 311: «`scroll.positioned && !scroll.following.value` (FFB:128; EST:77)».
- **La prova:**
  - Nella R36 è `var positioned by mutableStateOf(…)` (`FluidFollowBottom.kt:116`).
  - L'estratto riporta solo il costruttore (EST:42), non la proprietà. FFB:128 è `following`, non `positioned`.
- **Correzione:** aggiungere `positioned` alla lista delle firme da ricontrollare nella tappa 5 (§ 8, punto 3).
- **Sicurezza:** media. Quasi certamente c'è ancora.

### 15. Il collaudo usa `adb` per cose che `brief-comune.md` non permette, senza dirlo — **nota**

- **Dove:**
  - § 10.2 T0: «solo letture: `animator_duration_scale`…»;
  - § 10.3: E1 «`uiautomator dump`», E5 `animator_duration_scale 0`, E7 «`uiautomator` con un'azione di scorrimento»,
    E8 `wm size` e `wm density`, E9 `pm grant`.
- **La prova:** `brief-comune.md:77–79` dice: «Per aprire app, toccare e catturare si usano gli strumenti dei dispositivi
  di T3 … `adb` solo per installare e leggere i registri».
- **Correzione:**
  - Il § 10 autorizzi per nome i comandi `adb` sull'emulatore (`settings`, `wm`, `pm grant`, `uiautomator dump`).
  - Sul Tab si limita alle sole letture `settings get`.
  - Lo scorrimento senza dito di E7 si fa col comando di `agent-device`, se ce l'ha.
- **Sicurezza:** alta che la regola dica così; i collaudi di prima hanno probabilmente fatto lo stesso.

### 16. Le mutazioni sono undici, e alcune non esistono nella `.6b3-a` — **nota**

- **Dove:** § 9.9, righe 785–789.
- **La prova:** «dieci modifiche», ma l'elenco ne ha undici. Sette di queste richiedono la R38 (dai suggerimenti in avanti,
  `revealTurn`, la pillola, `collapse`).
- **Correzione:**
  - Scrivere «undici».
  - Dire quali valgono per la `.6b3-a`: `originSpoken`, `readAloud`, il filtro dei nomi d'app, la riga del prompt sempre
    accesa (con `AVAILABLE` passato come parametro).
- **Sicurezza:** alta.

### 17. Note dei verbali che il § 7 non nomina — **nota**

- **Dove:** § 7, righe 612–647.
- **La prova:** il § 7 non nomina, né fra le note entrate né fra quelle scartate:
  - dal § 13.6 di `F6b2-report.md`:
    - **N-T3 sul telefono** («va guardato… anche con la tastiera aperta e con Riduci movimento», `:1311–1313`): la `.6b3`
      cambia proprio lo scorrimento, ma nessun passo E o T riguarda la riga che si apre sotto il campo;
    - **N-H al 200 %** («va guardato», `:1317`);
    - **il ritorno di N-E di un passo solo** («da guardare nel collaudo», `:1318–1320`);
  - dal § 11.6 di `F6b2-report.md`:
    - **la nota 4 della verifica 3** (§ 11.6 e § 14);
    - **la notifica «La chat nuova è pronta»** ([O], «da guardare nel collaudo»).
- **Correzione:**
  - N-T3 entra in E6, con la tastiera aperta, e in E5.
  - Le altre vanno nelle scartate col motivo:
    - N-H è del foglio «Seleziona testo», cioè del ripiego di P-43, come N-3;
    - le altre sono della `.6b2`, senza un'etichetta `.6b3`.
- **Sicurezza:** alta.

### 18. Il piano prevede un ripiego per ogni richiesta, il brief no — **nota per l'orchestratore**

- **Dove:** righe 80–81, 122–127, «Non c'è un ripiego sulla R36».
- **La prova:**
  - `piano.md` § 6 (riga 1314 circa): «La chat rifatta (.6b, .6c) ha un ripiego per ogni richiesta, tranne i suggerimenti».
  - La sezione `.6b3` (righe 760–766) descrive i ripieghi di C11 e C2: la pillola con la regola di oggi, la compattazione
    nello slot `below`.
  - La scelta di non farli è una decisione dell'orchestratore del 13/12 che il piano non riporta. Con la `.6b3-a` le prove
    d'uscita del piano su C11 e C2 non si possono passare.
- **Correzione:** fra le cose «per l'orchestratore» del § 12, aggiungere che i §§ 5 e 6 del piano vanno allineati a questa
  decisione.
- **Sicurezza:** alta.

### 19. Piccole imprecisioni nelle citazioni — **nota**

- Riga 59: «Le righe di PampAI sono quelle di `main @ 2712adb`», mentre la base è `db073a8` (riga 7). Il codice è uguale,
  ma conviene scriverlo in un posto solo.
- Righe 323–324: la frase «e la R38 dice di «le risalite anche senza DragInteraction» (EST:287)» è spezzata. Inoltre quella
  frase è il KDoc di una prova (`R38P67FollowInputTest`), non una promessa del CHANGELOG.
- § 9.4.4: `PampaiRoot.kt:499–511` è `F/PampaiRoot.kt` (in `feature-assistant`), non in `app/`.
- § 4, punto 4: «letto dalla lista che c'è già (`observeConversations()`)». Oggi `ChatViewModel` la legge solo una volta
  (`ChatViewModel.kt:1697`) e non la osserva. Per «Riprendi» serve una raccolta nuova del flusso, senza una query nuova:
  va scritto.
- § 3.2: «maps» e «mappe» (Google Maps, `DeviceSupport.kt:56`) mancano dai nomi propri d'app. «Maps» è un nome proprio.
- § 3.6: `Icons.AutoMirrored.Rounded.SubdirectoryArrowRight` **non esiste**. In `material-icons-extended` 1.7.8 (la
  copia nella cache di Gradle) c'è solo `icons/rounded/SubdirectoryArrowRightKt`, senza la versione `AutoMirrored`: così
  non compila. Serve `Icons.Rounded.SubdirectoryArrowRight`, specchiato a mano in RTL (per esempio
  `Modifier.scale(scaleX = -1f, scaleY = 1f)` quando `LayoutDirection.Rtl`).
- **Sicurezza:** alta su tutti i punti. Per l'icona ho controllato la 1.7.8, che è la versione nella cache.

---

## Cosa ho controllato e torna (in breve)

- **R38:** ogni simbolo usato dal brief c'è nell'estratto, con file, riga e commit giusti:
  - `fluidChatTurn`, `revealTurn`, `following`, `jumpToEndAndFollow`, `revealLatest` cambiato, `Saver`, `distanceToEnd`,
    `FluidFollowRule.observe`;
  - `FluidUserBubble` e `FluidQueuedBubble` con i parametri nuovi;
  - `FluidBubbleCollapse()` (6 righe, 400 caratteri, 3 in anteprima), `TailShape`, `neutralColors`, `FluidBubbleColors`,
    `FluidMarkdownOptions(lightweight)`;
  - `AskInput.followUps`, `AskResult.followUps`, `Done.followUps`, `Exchange.followUps`, `ChipParser.FOLLOW_UP_ID` e
    `FOLLOW_UP_MAX_CHARS`, `fluidAssistantMarkdownOptions`, lo slot `below` di `FluidAssistantBubble`.
  - Fanno eccezione i punti 8 e 14.
- **R36:**
  - `ChipParser.extract` conta i chip dopo il filtro, al più tre in tutto (`AiOrchestrator.kt:2216–2235`);
  - quindi l'atteso «sulla R36 solo Apri Meteo» del copione `seguiti` è giusto;
  - le altre righe tornano: `FluidFollowRule.decide` (74–90), il residuo (220–233), le righe di `FluidGlassControls`,
    `FluidScreen` (`contentMaxWidth` nella firma usata da PampAI), `FluidReadingWidth`, `FluidLabels`,
    `FluidSmallAction` (48 dp, icona 18 dp), `FluidTheme.kt:850` (5,5 %).
- **PampAI:** le righe citate tornano:
  - `AssistantEngine`: 568, 592, 773, 811, 862, 875, 892, 899, 926, 1038–1044, 1060, 1310, 1330, 1592, 1615, 1645, 1661;
  - `PromptBuilder`: 16–57, 88, 110, 121–122;
  - `PromptBuilderTest:60–67`;
  - `ConversationsRepository`: 120–139, 452, 491, 787–789, 1006, 1483–1497;
  - `PampaiDatabase`: 87, 196, 206;
  - `ChatRoute`: 230, 298–299, 318, 339, 360, 427–429, 463–473, 521, 526–587, 630–693, 729–730;
  - `ChatMessages`, `AriaUserBubble`, `VersionSwitcher`, `ChatFollow`, `MarkdownLite`;
  - `PampaiSettingsStore`, `AssistantSettingsItems`, `SettingsDirectory`, `Greetings`, `RegistryBuilder`, `DeviceSupport`,
    `MemoryProvenance`;
  - `ScriptedProvider` (`READ_TOOLS` contiene `app_collegate`, che è un lettore esterno);
  - `app/build.gradle:195–212`.
  - `slotKey` e la chiave del turno sono coerenti: le versioni sono sorelle con lo stesso padre.
  - La chiave `"turn-0"` della chat nuova e `FluidChatScrollKeys`, che tiene la stessa lista, stanno insieme.
- **Vincoli:**
  - Room resta v15, con i seguiti in `chipsJson` e `decodeChips` usato solo in `toModel` e `pathExchanges`;
  - la chiave `follow_up_suggestions` non urta `suggestions_seen`;
  - `strictToolExecution = true` resta nei due `AskInput`;
  - niente permessi;
  - niente chiavi vere;
  - il dex ha margine: il metodo più grande di PampAI ha 11.280 unità su 20.000 (`F6b2-report.md:313–316`).
