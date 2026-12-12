# Verifica 4 · F12.pampai.6b1 — correzioni dopo il collaudo sul Tab S9

Revisore: Opus 5.5 (indipendente). Diff: `git diff 4357243..0ba2ed5` (26 file), ramo `f12/6b1-pagina-risposta-aptica`.
Ho letto il codice, le prove, il report (§ 14), il verbale del collaudo visivo e il sottomodulo `engine/`. Non ho lanciato
Gradle.

## In breve

| # | Gravità | Dove | Cosa |
|---|---|---|---|
| B1 | **bloccante** | `ChatFollowRepair.kt:55` | Chi parte dal fondo e scorre in su col dito viene riportato in fondo da solo (la regola DC-1 non regge) |
| C1 | **da correggere** | `ChatFollowRepair.kt` (tutto), `ChatPageTest` | La causa della riga 2 non è quella vera: il ripiego non copre il difetto visto sul Tab |
| C2 | **da correggere** | `ChatMessages.kt:472` | Il conto «Riprovo fra …» con `maxLines = 1` si taglia a metà col testo al 200 % in una riga stretta |
| N1 | nota | `ReplyHaptics.kt`, `ChatViewModel.answeringText` | Nelle risposte corte `ReplyReady` suona **prima** dei tick |
| N2 | nota | `ChatSteps.kt:44` | Anche una risposta che ha ragionato davvero perde «Ci ho lavorato…» |
| N3 | nota | `AnswerHeader.kt:263` | `rememberSteadySteps`: un passo nuovo che cambia parole più spesso di 120 ms non arriva mai |
| N4 | nota | `ChatMessages.kt:299, 569` | L'istante stimato da vivo riparte se la riga si ricompone da zero |
| N5 | nota | `FreeOnlyStartupStep.kt:96`, `ChatViewModel.kt:633` | Leggere e poi scrivere la scelta resta una corsa; la prova del riavvio non prova la causa |
| N6 | nota | `AnswerHeader.kt:234` | `WorkingSteps` col moto a zero: cosa si perde (già dichiarato) |

Fuori perimetro: **tutto a posto.** Nel diff non ci sono `engine/`, il manifest o `PampaiDatabase.kt`, e Room resta alla v14.
L'attesa salvata va nel JSON di `groupsJson`, con un campo facoltativo. I nomi `@Test` nuovi stanno sotto i 50
caratteri: il più lungo ne ha 34.

---

## B1 · bloccante — Il ripiego riporta in fondo chi scorre in su col dito

**Dove:** `feature-assistant/.../chat/ChatFollowRepair.kt:55`, e anche `:60` e `:76`.

**Cosa succede.** `FollowRepairRule` considera «col dito» uno scorrimento solo se `touched` è vero. Però `touched` si
azzera **a ogni campione** con la lista entro 48 dp dal fondo, anche mentre il dito sta ancora trascinando:

```kotlin
if (touched && distance != null && distance <= slackPx) touched = false   // :55
```

Proviamo il caso più comune: la risposta è finita (o sta arrivando) e Alessio, che è in fondo, trascina la lista in su per
rileggere.
1. `DragInteraction.Start` → `onDrag()` → `touched = true`.
2. I primi fotogrammi del trascinamento hanno la lista ancora a pochi pixel dal fondo (meno di 48 dp). Un campione basta,
   e partendo dal fondo ce n'è sempre almeno uno: già il passaggio di `isScrollInProgress` a vero ne produce uno. Quindi
   `touched = false`, **col dito ancora giù**.
3. Il dito supera i 48 dp: l'engine (`FluidFollowRule.decide`, ramo `scrolling`) mette `follow = false`. Il ripiego vede
   il passaggio da vero a falso senza `touched`, quindi `lost = true`.
4. Il dito si alza (o il lancio finisce): `lost && !scrolling && !touched`. Allora `scroll.follow = true` e
   `list.jumpToEnd()`.

**Chi trascina la lista in su partendo dal fondo viene riportato giù in un colpo**, anche a risposta finita e anche senza
nessuna risposta in arrivo. È proprio quello che la DC-1 vieta: il seguito si ferma col dito e non torna da solo.

Ecco la sequenza pura che lo mostra (oggi restituisce `true`, cioè «torna in fondo»):

```kotlin
val r = FollowRepairRule()
r.sample(follow = true,  scrolling = false, distance = 0,   slackPx = 144)
r.onDrag()
r.sample(follow = true,  scrolling = true,  distance = 20,  slackPx = 144)   // touched si azzera qui
r.sample(follow = false, scrolling = true,  distance = 300, slackPx = 144)   // lost = true
r.sample(follow = false, scrolling = false, distance = 600, slackPx = 144)   // → true: in fondo
```

La prova `followLostByEngineScrollIsRestored` non lo vede perché salta da 0 a 900 px in un campione solo.

**Altri scorrimenti dell'utente che non sono un `DragInteraction`** finiscono nello stesso modo: dopo lo scorrimento, di
nuovo in fondo.
- TalkBack («scorri in su», che passa dalla semantica di scorrimento);
- la rotella del mouse o il touchpad sul Tab;
- le frecce o Pagina su della tastiera, e il fuoco che sposta un elemento in vista (`bringIntoView`);
- **il tocco sul titolo della barra**: `FluidScreen` fa `listState.animateScrollToItem(0)` (`FluidScreen.kt:1923`), e la
  chat torna subito in fondo.

**Come correggerlo.** Vedi C1: la regola che propongo lì non ha bisogno di distinguere il dito e non ha questo problema. Se
invece si tiene la strada del dito:
- `touched` si azzera solo a scorrimento **finito** e in fondo (`!scrolling && distance <= slack`), mai durante;
- comunque non basta per TalkBack, la tastiera, il mouse e il titolo.

**Prova da aggiungere** (deve cadere oggi): la sequenza qui sopra nella regola pura. Poi una prova sulla pagina: partire
dal fondo, `performTouchInput { swipeDown(durationMillis = 600) }` lento, aspettare la fine. La lista **non** deve essere
in fondo e `scroll.follow` deve essere falso.

---

## C1 · da correggere — La causa della riga 2 non è quella dichiarata, e il ripiego non la copre

**Dove:** `ChatFollowRepair.kt` (il commento in testa e la regola), `ChatPageTest.followLostByEngineScrollIsRestored`,
report § 14.1 punto 2.

**La causa dichiarata non può succedere così.** Il report dice che, mentre l'engine scorre in fondo (`toEnd` animato),
`FluidFollowRule.decide` riceve `scrolling = true` e spegne il seguito se la risposta cresce di più di 48 dp. Nel codice
dell'engine (`engine-ai-ui/.../FluidFollowBottom.kt:213–236`) però:
- `toEnd` gira **dentro** il `collect` dello `snapshotFlow` (`guarded { list.toEnd(...) }`, `:228`);
- un `Flow` freddo non emette finché il blocco del `collect` non è tornato.

Quindi durante lo scorrimento dell'engine `decide` **non viene chiamata**. L'unico altro scorrimento animato dell'engine
sulla lista è il «torna in cima» (`FluidScreen.kt:1635, 1923`), che è voluto.

**Quello che succede davvero** (dedotto dal codice, come la causa del report, ma senza contraddirlo):
- `toEnd` calcola **all'inizio** quanto scorrere (`animateScrollBy(distanceToEnd())`, `:274`). Se intanto la risposta
  cresce, l'animazione si ferma prima del fondo vero, a una distanza pari alla crescita.
- Subito dopo, `lastDistance = list.distanceToEnd()` (`:229`) assorbe proprio quella distanza.
- Al campione seguente `grew` è falso (la distanza è uguale a `lastDistance`), `newItems` è falso e `follow` è **vero**:
  `decide` sceglie `None`.
- La lista resta sopra il fondo con il seguito **acceso** finché qualcosa non cresce di nuovo. Una risposta fallita non
  cresce più: la seconda fila di tasti resta sotto il campo.

Questo torna con quello che si è visto. Una fila (circa 60 dp) cresce in parte dopo l'animazione e viene inseguita; due
file (circa 110 dp) crescono di più mentre l'animazione è in corso. E torna anche con le due prove sulla pagina che
**passano senza il ripiego**.

**Il ripiego di oggi non scatta in questo caso.** Agisce solo quando vede `follow` passare da vero a falso, e qui `follow`
resta vero. La riga 2 resta quindi probabilmente aperta sul Tab. In più la prova pura costruisce una sequenza
(`decide(scrolling = true, …)` durante `toEnd`) che con questo engine non si presenta.

**Come correggerlo** (risolve anche B1). Una regola sola, senza il dito:

> a scorrimento fermo (`!isScrollInProgress`), con `scroll.positioned`, **`scroll.follow` vero** e
> `distanceToEnd()` nullo o maggiore di 48 dp → `jumpToEnd()` (o `toEnd` animato, se non c'è il moto ridotto).

Questo stato si crea solo quando l'engine perde la crescita:
- ogni scorrimento dell'utente oltre i 48 dp (dito, lancio, TalkBack, tastiera, mouse, titolo) passa da `decide` con
  `scrolling = true` e porta `follow` a falso;
- un dito lasciato entro i 48 dp resta dov'è, perché la regola non scatta sotto lo scarto.

Copre anche il ritorno dalle impostazioni a metà risposta col seguito salvato acceso, che oggi ha lo stesso buco (al
riavvio dell'effetto `lastDistance` parte dalla distanza attuale). Così `DragInteraction`, `touched`, `lost` e `onReveal`
non servono più.

**Prova da aggiungere** (deve cadere senza il ripiego): una pagina in fondo, con `autoAdvance = false`. Arriva un item
nuovo, così l'engine parte con `toEnd` animato. Dopo 2–3 fotogrammi l'ultimo item cresce di circa 110 dp; si avanza fino
alla fine. Il bordo basso di «Dettagli» deve stare sopra il campo e `distanceToEnd()` deve essere 0.

Va corretto anche il report (§ 14.1 punto 2 e § 14.2 punto 2). La richiesta all'engine diventa: «`toEnd` deve inseguire
il fondo che si sposta durante l'animazione, e dopo l'azione `lastDistance` non deve assorbire il residuo». Da aggiungere
alla richiesta di prova P-45.

---

## C2 · da correggere — Il conto si taglia col testo grande in una riga stretta

**Dove:** `ChatMessages.kt:472` (`maxLines = 1`), insieme a `widthIn(min = rememberAutoRetryWidth(style))` (`:475`).

**Cosa succede.** La larghezza minima è giusta: segue la scala del testo, perché `rememberTextMeasurer` cambia con la
densità, ed entra nei vincoli della riga (`widthIn` non supera il massimo che arriva). Ma insieme a `maxLines = 1`, con
il ritaglio di serie, a 200 % su un telefono stretto (360–400 dp, `bodyMedium` circa 28 sp) «Riprovo fra 1 min 14 s» può
superare la larghezza della bolla. Allora si **taglia a metà**, e si perde proprio il numero («Riprovo fra 1 m»). Prima
andava a capo. TalkBack lo legge giusto (`contentDescription`), ma chi vede il testo grande no.

**Come correggerlo:** togliere `maxLines = 1`. La larghezza minima tiene fermo «Annulla» quando la frase sta in una riga,
e se non ci sta la frase va su due righe e «Annulla» scende sotto, nella `FlowRow`. In alternativa `softWrap = true` con
`overflow = TextOverflow.Visible`. Da aggiungere a `FailureRowsTest` un caso a `fontScale = 2f` e 360 dp: la frase
intera deve essere visibile.

Una cosa piccola collegata: su un telefono stretto, a scala normale, la larghezza minima (quella di «1 min 30 s») può
mandare «Annulla» sulla riga sotto anche quando «Riprovo fra 38 s · Annulla» ci starebbe. Resta fermo, quindi va bene, ma
va guardato nel collaudo.

---

## Note

**N1 · `ReplyReady` prima dei tick nelle risposte corte.** Con `replyTextOf(Done)` i tick di una risposta arrivata in un
pezzo solo cadono 250–450 ms **dopo** `Done`, mentre il tracker suona `ReplyReady` subito a `Done`. Quindi si sente prima
il colpo «finita» e poi tre tick «sta scrivendo». La prova `shortReplyWithDoneTicks` lo mostra: `ReplyReady` a 48 ms, i
tick da circa 300 ms. Per le risposte lunghe l'ordine è giusto (`ReplyReady` 4–59 ms dopo l'ultimo tick, come nel
collaudo).

Il doppio conteggio non c'è (`seen` e il conteggio solo dei caratteri in più). Anche gli altri casi vanno:
- dopo «Riduci animazioni» il tick segue `allowsTicks`, come prima;
- una risposta fermata o fallita dà `null`, che fa `reset` e butta i dovuti;
- la rotazione e il ritorno a una risposta finita non vibrano, perché il primo valore si salta (`first → skip`);
- un `Done` grande dopo una risposta lunga dà al più circa tre tick nei 200 ms, gli altri si perdono.

Da guardare sul Tab: se l'ordine si sente, si può ritardare `ReplyReady` finché il ticker non ha più dovuti, oppure
lasciarlo così. Sono decisioni dell'aptica: insieme alla D-4, nella `.6b2`.

**N2 · La risposta che ha ragionato davvero perde il blocco.** `fromRun` dà passi solo per gli strumenti
(`ChatSteps.kt:44`). Il § 4.2 dice di lasciare vuoto il posto per una risposta «senza strumenti **né ragionamento**». Il
run non salva il ragionamento, ma sa se il modello di ragionamento è entrato in gioco (`deepModel`, `tierReached`).
Togliere il passo inventato a tutte le risposte del solo modello risolve la riga 6, ma toglie «Ci ho lavorato 8 s» anche a
chi ha pensato per davvero.
- Proposta: tenere un passo, nella forma `done()`, solo con `tierReached == ModelTier.DEEP`. Altrimenti va scritta nel
  report come decisione per l'orchestratore.
- Oggi in produzione `done()` non incontra mai un passo di pensiero: `finishedStepsReadAsDone` prova una strada che non si
  usa.
- Da guardare sul Tab: a fine risposta l'intestazione passa a `None` e il testo sale di 40 dp con la `SizeTransform`. Era
  così anche su `main`, ma ora capita a quasi tutte le risposte.

**N3 · `rememberSteadySteps` e i passi che cambiano parole spesso.** `LaunchedEffect(steps)` riparte a ogni lista nuova
e confronta sempre con il `settled` vecchio. Un passo **nuovo** le cui parole cambiano più spesso di ogni 120 ms quindi
non arriva mai alla riga. Oggi non succede: `Answering` dà sempre la stessa lista, il conto cambia ogni secondo e PampAI
non passa i riassunti del pensiero. Ma basterebbe un `statusExtra` che si aggiorna spesso.
- Correzione semplice: il ritardo si conta da quando è comparso il passo (chiave sull'identità dell'ultimo passo: tipo,
  icona, app), non da ogni cambio di parole.
- L'ultimo passo non si perde a fine risposta (con `Done` la riga passa ai passi del run) e TalkBack annuncia solo i passi
  fermi, quindi meno annunci: va bene.

**N4 · L'istante stimato da vivo.** `remember(failedLive) { System.currentTimeMillis() }` (`ChatMessages.kt:299, 569`)
riparte se l'item esce di vista e rientra, o se la pagina si ricompone, finché il run non c'è. `LiveBubble` non ha mai il
run. L'effetto è piccolo: la stima si sposta di qualche secondo o minuto e torna giusta appena il run c'è, perché
`run.failure.retryAtMillis` vince. Per il resto va bene:
- i JSON vecchi si leggono (il campo è facoltativo e ha la sua prova);
- il riprovo da solo non guarda `retryAtMillis`, quindi il limite del giorno non lo fa partire;
- la frase da viva e da salvata è la stessa;
- l'aggiornamento ogni minuto si ferma quando l'istante è passato, e fuori schermo non gira.

Due limiti da sapere: l'orologio di parete (se si cambia l'ora del telefono, il conto si sposta) e il minuto non allineato
(«circa 7 min» può restare fino a 60 s di troppo). Si possono accettare.

**N5 · Le scritture della scelta.** `FreeOnlyStartupStep` che rilegge subito prima di scrivere stringe la finestra a pochi
millisecondi, ma leggere e poi scrivere resta una corsa: `setModelStyle` scrive la scelta intera. Gli altri che scrivono
sono `markTipShown`, `AssistantSettingsViewModel.saveModelStyle` e `applyModelStyleNow`. Fra loro il rischio è basso:
dopo «Scegli» lo stile scelto ha `chosen = true`, quindi il consiglio non torna comunque. La strada giusta sarebbe un
`updateModelStyle { it.copy(…) }` atomico nell'engine: da mettere fra le richieste.

`ModelTipTest.tipGoneAfterRestartOnSameStore` passerebbe anche col codice vecchio, che scriveva già `tipShown`. Non prova
la causa vera (la coperta è `FreeOnlyStartupStepTest.tipShownKeptWhileCatalogueLoads`) e nemmeno il `NonCancellable`. Il
`launch(NonCancellable)` in `viewModelScope` funziona (il lavoro non è figlio dello scope), quindi va bene.

**N6 · `WorkingSteps` col moto a zero** (`AnswerHeader.kt:234`). La causa della riga 1 è confermata nell'engine:
`ArrivingLine` mette il testo in `key(text)` con `animateFirst = true` e `FluidTextArrival.Lines`
(`FluidAssistantStatusRow.kt:176–205`). `FluidRevealingText` legge `reducedMotion` (`FluidTextReveal.kt:319`), quindi con
`durationScale = 0` il testo compare intero. Il resto del cambio è a posto:
- `clockScale` resta, e la Perla sta fuori dal sotto-albero, quindi resta animata;
- l'intestazione tiene `liveRegion` e `contentDescription`;
- si perdono la pulsazione del glifo, l'apertura animata della sequenza mentre Aria lavora e la sfocatura dei passi
  nuovi nella sequenza aperta. Il report lo dichiara e lo manda all'engine (§ 14.2 punto 1): giusto come ripiego.

---

## Le prove

- **Riga 1:** le prove misurano il comportamento sui pixel e sulla semantica dell'engine, non sui dettagli.
  `countdownRowNeverEmptiesEachSecond`, `phaseChangeKeepsWords` e `stepOfAnInstantDoesNotFlash` cadono senza la
  correzione, per come sono costruite. `pearlCentredOnStatusRow` misura i centri: bene.
- **Riga 2:** la prova pura prova una sequenza che l'engine non produce (C1) e non prova il dito che parte dal fondo (B1).
  Le due prove sulla pagina passano anche senza il ripiego, come dice il report: oggi sono solo una guardia. Vanno
  aggiunte le due prove di B1 e C1.
- **Riga 3:** `dayReturnCountsFromInstant`, `returnInstantSurvivesSaveAndReload` e `oldFailureJsonWithoutInstantReads`
  vanno bene.
- **Riga 4:** `cancelStaysPutWhileCountdownFalls` va bene, ma solo a 380 dp e a scala normale (vedi C2).
- **Riga 5:** `tipStaysUnderItsAnswerNotTheNext` e `tipShownKeptWhileCatalogueLoads` vanno bene;
  `tipGoneAfterRestartOnSameStore` no (vedi N5).
- **Righe 6 e 7:** vanno bene, ma `finishedStepsReadAsDone` prova una strada che in produzione non si usa più (vedi N2).
- **Tick:** `shortAnswerWithDoneStillTicks`, `finalTextCountsOnlyNewChars` e `shortReplyWithDoneTicks` misurano il
  comportamento e cadono con `Done → null`.

---

## Verdetto: **NON UNISCE**

Il motivo è **B1**: il ripiego del seguito riporta in fondo chi scorre in su partendo dal fondo, cioè il gesto più comune
della chat, e rompe la DC-1. Va rifatto insieme a **C1**, perché la causa vera della riga 2 è un'altra e il ripiego di
oggi non la copre. Con la regola proposta («seguito acceso, fermo, oltre lo scarto → in fondo») si chiudono tutte e due, e
le due prove nuove devono cadere sul codice di oggi.

**C2** è una correzione di una riga. Le note si possono lasciare con una riga nel report: N1 e N3 sono da guardare nel
collaudo, N2 va decisa dall'orchestratore.

Le correzioni delle righe 1, 3, 4, 5, 6, 7 e 19 e quella dei tick, a parte le note, sono giuste e non rompono altro.
