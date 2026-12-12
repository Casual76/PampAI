# Verifica 1 · F12.pampai.6b1 «La pagina, la risposta e l'aptica» — Opus (correttezza e robustezza)

- **Cosa ho rivisto:** il diff `origin/main...f12/6b1-pagina-risposta-aptica` alla punta `bad30f9` (54 file, +4.730/−574,
  sette commit di codice più il report), contro `F6b1-brief.md` (tutto, § 13 compreso), `decisioni-chat-9-12.md` (DC-1,
  DC-1b), `brief-comune.md` e `F6b1-report.md`. Ho letto anche il codice dell'engine R36 dove il ramo ci si appoggia
  (`FluidScreen.kt`, `FluidHapticTrace.kt`, `FluidAssistantHaptics.kt`, `FluidAssistantOverlay.kt`) e il runtime di PampAI
  (`AssistantRuntime.selectConversation/reset`, `AssistantEngine` sul fallimento, `OperationLedger`).
- **Il mio taglio:** correttezza e robustezza. L'esperienza e il collaudo li guarda l'altro revisore.
- **Cosa non ho fatto:** nessuna build, nessuna prova lanciata, nessun dispositivo. I conteggi delle prove li prendo dal
  report.

## Verdetto: **SI UNISCE**

Non ho trovato bloccanti. Le parti rischiose sono fatte bene: il riprovo da solo passa davvero dalla strada di «Riprova»
(`regenerateNow`), non parte mai dopo un'azione (il registro delle operazioni scrive la ricevuta **prima** di eseguire uno
strumento che scrive, `AssistantEngine.kt:631`, quindi il controllo sulle ricevute regge) e si ferma dove deve; il tracker
dell'aptica sta nel `ChatViewModel` e il primo stato non suona; il taglio di «Rigenera» non passa da `AnimatedContent`; la
chat nuova usa gli stessi pezzi; la tastiera è l'ultimo item misurato; i vetri della radice tengono le tre garanzie; il
registro `AriaHaptics` è acceso solo con `BuildConfig.TEST_VARIANT` e non scrive testo della chat.

I rilievi qui sotto sono tutti **non bloccanti**. I numeri 1 e 2 conviene chiuderli prima dell'unione, perché costano
poche righe e toccano proprio quello che il pacchetto promette; gli altri possono andare nella `.6b2`.

---

## Rilievi

### 1. Ruotare il tablet cancella il riprovo da solo — **non bloccante** (da chiudere prima dell'unione)

- **Dove:** `feature-assistant/.../chat/ChatRoute.kt:136–142` e `ChatViewModel.kt:750`.
- **Il problema:** `MainActivity` non dichiara `configChanges` (`app/src/main/AndroidManifest.xml:40`), quindi una
  rotazione ricrea l'attività. `ChatRoute` chiama `viewModel.onChatHidden()` sia su `ON_STOP` sia in `onDispose`, e
  `onChatHidden()` ora fa anche `retryClock.cancel()`. Risultato: «Riprovo fra 75 s · Annulla» sparisce in silenzio alla
  rotazione (o col cambio chiaro/scuro, o allargando la finestra sul Tab S9), e la domanda non viene più riprovata, perché
  il suo id è già in `retriedQuestions`. Il brief (§ 6.3) ferma il conto solo con Annulla, una domanda nuova, l'uscita dalla
  chat o un tocco su «Riprova»: la rotazione non c'è. È proprio il caso dello «stato perso alla rotazione».
- **La correzione:** in `ChatRoute` non chiamare `onChatHidden()` (o almeno non cancellare il conto) quando l'attività
  cambia configurazione (`(context as? Activity)?.isChangingConfigurations == true`). In alternativa: in `onChatHidden()`
  metti il conto in pausa invece di cancellarlo, e cancellalo solo da `open`, `newConversation` e
  `leaveCurrent`. Serve una prova: conto avviato, `onChatHidden()` con la configurazione che cambia, poi `onChatVisible()`:
  il conto c'è ancora e a zero riprova una volta.

### 2. La frase del limite breve dice «riprova» mentre sotto PampAI dice «Riprovo» — **non bloccante** (da chiudere prima dell'unione)

- **Dove:** `core-assistant/.../chat/AriaFailures.kt:139–140`; la riga del conto in `ChatMessages.kt` (`FailureActionRow`).
- **Il problema:** col copione `limite` la bolla mostra insieme «Groq è al limite per un minuto: riprova fra 75 s.» (ferma
  a 75) e sotto «Riprovo fra 74 s… 73 s…». Sono due numeri diversi nello stesso momento, e una frase dice alla persona di
  riprovare mentre l'altra dice che lo fa PampAI. Il brief (§ 0 e tabella del § 6.1) per il limite breve scrive «… riprovo
  fra 75 s»; la stessa frase va poi anche nella notifica, dove nessun conto c'è.
- **La correzione:** quando il conto è partito per quella risposta, la frase del fallimento non ridice l'attesa (per
  esempio «Groq è al limite per un minuto.»), e il numero lo dà solo la riga che conta. Quando il conto non c'è (la chat
  era dietro, oppure un'azione) resta «riprova fra N s». In pratica `AriaFailures.text` prende un parametro
  `autoRetrying: Boolean`, e `AssistantMessage` lo passa con `autoRetry != null`. Una prova in `AutoRetryTest`: col conto
  attivo nella bolla compare un numero solo.

### 3. Il taglio di «Rigenera» ricrea la risposta precedente quando parte la domanda dopo — **non bloccante**

- **Dove:** `feature-assistant/.../chat/VersionSwitcher.kt:108` (`if (reducedMotion || cut)`), con
  `ChatRoute.kt:413` (`cut = message.id == liveId`).
- **Il problema:** `cut` vale `true` per **ogni** risposta viva, non solo per quella di «Rigenera». Quando parte la domanda
  dopo, `liveId` passa alla risposta nuova e quella di prima esce dal ramo `key(message.id) { … }` per entrare in
  `AnimatedContent`: tutto il contenuto si ricompone da capo. Il report lo sa (§ 8.1, «si ricrea una volta, senza
  movimento»), ma ci sono effetti che il report non dice. Si perde lo stato ricordato dentro la bolla: il blocco «Ci ho
  lavorato N s» aperto si richiude, le immagini si ricaricano, la regola dei 400 ms di `rememberAnswerHeader` riparte. E
  succede proprio mentre la lista scorre verso la domanda nuova. In più, dopo un riavvio dell'app (`state.live` nullo)
  «Rigenera» può mostrare per un fotogramma l'inizio del crossfade, prima che `liveId` si risolva.
- **La correzione:** rendi il taglio «appiccicoso» per id: `val cutIds = remember { mutableSetOf<Long>() }`, con
  `if (cut) cutIds += message.id`, e il ramo senza `AnimatedContent` resta finché il posto mostra quell'id. Le frecce ‹ ›
  cambiano id e tornano al crossfade da sole. Così il contenuto non si ricrea a metà conversazione.

### 4. «Dalle app» vibra anche con la pagina dietro — **non bloccante**

- **Dove:** `feature-assistant/.../assist/AssistFileChatRoute.kt:153–157`.
- **Il problema:** il colpo di fine domanda nasce da `LaunchedEffect(state.busy)` senza cancello del ciclo di vita.
  Questa pagina nasce da un'altra app, e chi l'ha aperta spesso torna là mentre Aria risponde: la composizione resta viva
  e alla fine `haptics.play(...)` parte con la pagina in `STOPPED`. Il brief (§ 7.3 e § 8, «visto con la pagina aperta»)
  vuole quei momenti solo in primo piano. Android di solito scarta la vibrazione di un'app in secondo piano, ma il registro
  `AriaHaptics` la conta lo stesso e falsa il collaudo (passo 8).
- **La correzione:** suona solo se `LocalLifecycleOwner.current.lifecycle.currentState.isAtLeast(RESUMED)`, come fa
  `ReplyHaptics`, e aggiorna `wasBusy` in ogni caso. Una prova in `AssistChatAlignTest`: con la pagina in `CREATED` il
  passaggio di `busy` a falso non lascia niente nel `FluidHapticTrace`.

### 5. Il consiglio del modello segue la persona in tutte le conversazioni — **non bloccante**

- **Dove:** `feature-assistant/.../chat/ChatViewModel.kt:564–575` (`tipHere`) e `ChatMessages.kt` (`modelTipMessageId`).
- **Il problema:** comparso una volta, `tipHere` resta `true` per tutta la vita del `ChatViewModel`, che è quello della
  home e vale per tutte le conversazioni. La card quindi si sposta sotto l'ultima risposta di **ogni** chat che la persona
  apre, finché non la tocca o finché il processo non muore. Il brief (§ 5.2) chiede «una volta»: la scelta «resta per
  questa visita» va bene, ma la visita è della chat aperta, non di tutta la sessione. Il consiglio compare anche nelle
  chat temporanee (manca il controllo).
- **La correzione:** azzera `tipHere` in `open()` e `newConversation()` (`tipShown` è già salvato, quindi non ricompare),
  e niente consiglio con `state.temporary`. Una prova in `ModelTipTest`: comparso nella chat A, aprendo la B non c'è.

### 6. Il riprovo da solo sceglie «l'ultima risposta fallita» senza controllare che sia quella appena fallita — **non bloccante**

- **Dove:** `ChatViewModel.kt:509`.
- **Il problema:** `observeMessages(id).first().lastOrNull { ASSISTANT && FAILED }` può restituire una risposta fallita
  **vecchia** se quella appena fallita non risulta `FAILED` su disco. Per esempio se `closeFailed` non va a buon fine,
  oppure se la risposta è chiusa come `CANCELLED`/`DONE` da un altro percorso. In quel caso il conto partirebbe sotto una
  risposta di prima e «Riprova» rigenererebbe quella, aprendo un ramo nuovo nella conversazione. Oggi l'engine chiude il
  messaggio prima di pubblicare `Failed` (`AssistantEngine.kt:830–831`), quindi il caso è raro, ma la protezione costa una
  riga.
- **La correzione:** prendi l'ultimo messaggio dell'assistente (`lastOrNull { it.role == ASSISTANT }`) e vai avanti solo
  se è `FAILED`.

### 7. Il «Sì» di un'azione che poi fallisce zittisce l'azione fidata dopo — **non bloccante**

- **Dove:** `ChatViewModel.kt:589`, `:649` e `resolve` (`:828` circa).
- **Il problema:** il «Sì» aumenta `confirmedActions`, e il contatore scende solo quando arriva una ricevuta **riuscita**
  (`COMPLETED`/`ACCEPTED`). Se l'azione confermata finisce `FAILED` o `UNCERTAIN`, il contatore resta a 1: un'azione
  fidata riuscita più avanti **nella stessa domanda** non suona `ActionConfirmed`. Il conto è per quantità e non per
  operazione, quindi non lega il «Sì» alla sua azione.
- **La correzione:** fai scendere il contatore anche per una ricevuta nuova della stessa domanda che non è riuscita. Meglio
  ancora: ricorda l'id dell'operazione della conferma (`PendingConfirmation` ha la chiamata) e salta solo quella.

### 8. Il tracker dell'aptica regge solo grazie a `runtime.reset()` in `open()` — **non bloccante** (robustezza)

- **Dove:** `ChatViewModel.kt:617` (il tracker riceve `ownedState`).
- **Il problema:** `ownedState` diventa `Idle` quando la conversazione mostrata non è quella che possiede lo stato
  (`owns`, `:1213`). Il tracker dell'engine rimette `answered = false` a ogni stato che non è `Done`
  (`FluidAssistantHaptics.kt:58`) e suona `Error` a ogni `Failed`. Oggi non si rivibra tornando in una chat solo perché
  `open()` chiama `runtime.reset()` subito dopo `selectConversation()` (`ChatViewModel.kt:979–980`), sullo stesso filo:
  il raccoglitore non vede mai «Idle → Done di nuovo». Basta che un domani qualcuno apra una conversazione senza
  `reset()` (una notifica, l'overlay che passa la mano), o che lo stato arrivi da un altro filo, e tornando nella chat si
  sente `ReplyReady` o `Error`. È la promessa «nessuna vibrazione ripetuta tornando nella chat».
- **La correzione:** dai al tracker solo i cambi dello stato del runtime **per la stessa conversazione**. Un modo: quando
  cambia `liveTrack.app`, il primo stato posseduto dopo il cambio passa in silenzio (come il primo stato alla nascita del
  ViewModel). Una prova in `ChatHapticsTest`: `Done` in A, poi B, poi di nuovo A senza `reset()`: niente `ReplyReady`.

### 9. Alcune prove nuove leggono il sorgente invece di provare il comportamento — **non bloccante**

- **Dove:** `ChatPageTest.kt:89–137` (`titleIsInlineNewChatHasNone` in parte, `followBottomRunsOnTheScreenList`,
  `keyboardItemLastAndWithoutSemantics`, `rootGlassKeepsItsThreeGuarantees`), `AutoRetryTest.kt:206–212`
  (`retriedAskKeepsStrictToolExecution`), `UiCorrectionsTest.kt:73` e seguenti.
- **Il problema:** queste prove cercano stringhe dentro i file `.kt` (`"regenerateNow(message)" in vm`,
  `"strictToolExecution = true," in ask`, la regola dei vetri in `PampaiRoot`). Passano anche se il comportamento si
  rompe, e cadono per un rinomina innocuo. Per § 9.1.3–5 il report spiega bene perché Robolectric non ce la fa, e lì il
  collaudo è la prova vera. Ma § 9.1.5 (la riga dei controlli porta in cima e **stacca** il seguito) non ha nessuna prova,
  nemmeno strutturale. Per il riprovo «con `strictToolExecution`» basterebbe il servizio finto che registra l'`AskInput`.
  In `UiCorrectionsTest` le tre prove cambiate cercano ora `"Modello: ${modelName(model, emptyMap())}"`: dicono ancora che
  il chip apre il foglio, ma non più che `groq / text-fixture` è sparito. Quella garanzia sta solo in `ModelWordsTest`, e va
  bene così, purché lì ci sia un `assertDoesNotExist` sul codice.
- **La correzione:** in `AutoRetryTest`, fai scrivere a `ChatVmFixture` l'`AskInput` (o la `AssistantRequest`) che riceve
  e controlla `strictToolExecution`/`Anchor.Regenerate` sull'oggetto. Per la radice dei vetri basta una prova Compose che
  legga `LocalGlassBackdrop` dentro il cassetto e dentro un modale. Le altre restano strutturali, col collaudo (passi 1–2)
  come prova vera, come dice il report.

### 10. Una KDoc spostata in `RegistryBuilder.kt` — **non bloccante** (nit)

- **Dove:** `core-assistant/.../tools/RegistryBuilder.kt:32–44`.
- **Il problema:** le due funzioni nuove sono finite fra la KDoc «Un catalogo montato: …» e `class MountedCatalog`, quindi
  quella KDoc resta orfana e la classe perde la sua documentazione.
- **La correzione:** sposta `toolApp`/`appPackage` sotto la classe (o sopra la KDoc).

---

## Controlli fatti, senza rilievi

**Gli errori a parole (§ 6).** `AriaFailures` è la sola tabella. La chat, la riga di stato e la notifica passano tutte da
lì: `AssistantNotifications.failureText`/`resultFailureText` e `AssistantTexts.failure`. Nessuna frase contiene
`providerMessage`. L'ordine di `limitCase` è quello del § 6.1: prima `freeModelCap`, poi Gemini sempre «non noto», poi le
parole del giorno, oltre 15 minuti, le parole del minuto. Per una risposta salvata l'attesa riletta dal messaggio serve
solo a scegliere il caso, e nella frase non ricompare. «Usa ‹servizio›» esclude chi ha fallito e chi è già stato
provato, e rispetta «Solo modelli gratuiti».

**Il riprovo da solo (§ 6.3).** `AutoRetryPolicy` dà 61–90 s, oppure fino a 90 s dopo due attese dell'engine, solo per il
limite breve o di tipo non noto. `LiveQuestionFacts` conta le attese anche se lo `StateFlow` salta degli stati. Il primo
stato non riprova (`previous?.isBusy == true`). Un'azione si riconosce da una ricevuta, da uno strumento azione o da una
conferma chiesta: il registro scrive la ricevuta prima di eseguire lo strumento, quindi la cosa regge anche se uno stato
`Working` va perso. A zero c'è il ricontrollo di `chatVisible`, della conversazione e di `!isBusy`. Il conto si ferma con
`send`, `editAndResend`, `regenerate`, `open` (se cambia conversazione), `newConversation`, `onChatHidden` e con ogni
stato al lavoro. Il `WaitTick` suona a ogni secondo.

**L'aptica (§ 7).** `ReplyTicker` è puro. Tiene il tetto di 84 ms, perde i tick in eccesso (scadenza 40 ms, fermo entro
circa 490 ms), conta i code point senza spazi né segni che si combinano, e non entra mai in un ciclo stretto:
`nextWakeAt` tiene conto del cancello. `runReplyTicks` dorme fino al prossimo tick e non lavora a ogni fotogramma.
`ReplyHaptics` raccoglie gli eventi solo in `RESUMED` e lascia i tick ai cancelli del § 7.3. DC-1b c'è
(`TypingHaptics.allowsTicks`, chiave assente = `Auto`, la riga mostra lo stato effettivo e scrive `On`/`Off`). Il
`SharedFlow` degli eventi non ha memoria, quindi chi non ascolta li perde. Nessun doppio `ActionConfirmed` con l'engine:
nella R36 lo suona solo l'overlay (`FluidAssistantOverlay.kt:376`). `AriaHapticLog` sta dentro `PampaiTheme`, come vuole
`ProvideFluidHapticTrace`, e scrive solo il nome dell'evento e l'esito.

**La pagina (§ 1).** Con `FluidToolbarTitleMode.Inline` la schermata non aggiunge l'item del titolo
(`FluidScreen.kt:1389, 1835`), quindi gli indici restano quelli della chat. `LocalFluidCanvasBackdrop` arriva al
contenuto come canvas, mai come corpo (`FluidScreen.kt:1752`), quindi `AriaUserBubble` non si campiona da sola. Il
composer nell'`overlay` misura la sua altezza **senza** l'IME (`onSizeChanged` dopo `imePadding`). L'item `"tastiera"`
è l'ultimo e non ha semantica. Il `drawWithContent` legge `scroll.positioned` solo nel disegno. Le tre garanzie di
`PampaiRoot` reggono: il cassetto rifrange `chatStack`, il menu rifrange `drawerBackdrop`, e sulle altre pagine vale la
pagina davanti.

**Le bolle, il testo e la chat nuova (§§ 2–4).** `AriaUserBubble` ha `ContinuousCornerShape(22, 22, 6, 22)`, il vetro
solo col canvas e da Android 12, opaca senza; con l'aurora ricampiona ogni 100 ms. La matita sta in `below`, solo
sull'ultima domanda. `LiveBubble` usa gli stessi pezzi dei messaggi salvati, con chiave `"live"`, la stessa `answerOutcome`
e la stessa `answerSwitchLine`. `AriaMarkdown.shown` taglia il `[[` aperto solo mentre il testo arriva, e il testo salvato
non cambia. `ResponseBody` usa le stesse regole. C'è al più una Perla animata, quella dello stato `Status`. I passi vivi
non ricompongono a ogni pezzo: `distinctUntilChanged` sulla lista uguale.

**Il modello in parole (§ 5).** Il chip e il foglio usano `FluidModelWords` con le stringhe italiane, e il codice
`provider/model` sta solo in coda alla riga piccola. `applyModelStyleNow` è una funzione sola, usata dalle impostazioni e
dalla chat.

**«Dalle app» (§ 8).** La risposta è `FluidRevealingText(AnnotatedString(text))` in testo semplice, senza link attivi
(`assistAnswerHasNoLinks` controlla le `LinkAnnotation`). Tag ed etichette sono invariati.

**Regole dell'engine.** Nessun `RoundedCornerShape`, nessun colore scritto a mano (solo `Color.Transparent` per la linea
del vetro e il nero del visore, che c'era già), il movimento da `FluidMotion`, il vetro sul contenitore.

**Guardie.** Nel diff non ci sono `engine/` (il sottomodulo è a `9ef28de4`), `engine.properties`, `piano.md`, `STATO.md`,
i manifest o gli schemi Room. Room resta a `PAMPAI_DB_VERSION` senza migrazioni: la query nuova `countAnswers` legge
soltanto. Nessun permesso nuovo. Le 89 righe `@Test` nuove hanno tutte il nome sotto i 50 caratteri (la più lunga ne ha
41). I copioni stanno solo in `app/src/diProva`, senza rete e senza chiavi.

**Privacy.** Nel logcat c'è solo `AriaHaptics` (`t=…`, `evento=…`, `esito=…`), e solo con `TEST_VARIANT`. Nessun altro
`Log` nel diff. Il testo dei servizi non arriva mai alla persona né al risultato della notifica.
